/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.feature.downloads

import mozilla.components.concept.fetch.Client
import mozilla.components.concept.fetch.Headers
import mozilla.components.concept.fetch.Request
import mozilla.components.support.base.log.logger.Logger
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong

/**
 * Downloads a large file over several connections at once, the way download managers do.
 *
 * The response that started the download keeps serving the first part. The other parts are fetched
 * with `Range` requests made like a resumed download (same URL, cookies, referrer and private mode)
 * and written at their offsets in the same file. Every part response must be `206` with the expected
 * start and total length, so a file that changed on the server is never stitched together.
 *
 * When the download is paused or a part fails after its retries, the file is cut back to the
 * contiguous prefix that is complete and that length is reported, so the ordinary single-connection
 * resume continues from there.
 *
 * @param client The client used for the extra connections.
 * @param requestForRange Builds the request for a `Range` header value.
 * @param isActive Whether the download should keep going; false once paused or cancelled.
 * @param onProgress Receives the total number of bytes written, always from the calling thread.
 */
internal class SegmentedDownload(
    private val client: Client,
    private val requestForRange: (String) -> Request,
    private val isActive: () -> Boolean,
    private val onProgress: (Long) -> Unit,
) {
    private val logger = Logger("SegmentedDownload")

    /** Outcome of a segmented download. */
    sealed interface Result {
        /** Every byte is in place. */
        data object Completed : Result

        /**
         * The download stopped early; the file now holds exactly [completeBytes] valid bytes.
         *
         * @property completeBytes Length of the contiguous complete prefix.
         */
        data class Stopped(val completeBytes: Long) : Result
    }

    private class Segment(val start: Long, val end: Long) {
        val written = AtomicLong(0)
        val length: Long get() = end - start
        val isComplete: Boolean get() = written.get() == length
    }

    private val total = AtomicLong(0)

    /**
     * Runs the download. [primary] is the body of the original full response and is read only for
     * the first part.
     */
    fun run(primary: InputStream, channel: FileChannel, contentLength: Long): Result {
        val count = (contentLength / SEGMENT_TARGET_SIZE).toInt().coerceIn(MIN_SEGMENTS, MAX_SEGMENTS)
        val segments = List(count) { i -> Segment(contentLength * i / count, contentLength * (i + 1) / count) }
        logger.debug("Downloading $contentLength bytes in $count parts")

        val executor = Executors.newFixedThreadPool(count - 1)
        try {
            val futures: List<Future<*>> = segments.drop(1).map { segment ->
                executor.submit(Runnable { fetchWithRetries(segment, channel, contentLength) })
            }

            copyRange(primary, channel, segments.first())

            while (futures.any { !it.isDone }) {
                onProgress(total.get())
                Thread.sleep(PROGRESS_INTERVAL_MS)
            }
            futures.forEach { runCatching { it.get() } }
        } finally {
            executor.shutdownNow()
        }

        onProgress(total.get())
        if (segments.all { it.isComplete }) {
            return Result.Completed
        }

        var prefix = 0L
        for (segment in segments) {
            prefix += segment.written.get()
            if (!segment.isComplete) break
        }
        channel.truncate(prefix)
        logger.debug("Stopped with $prefix contiguous bytes")
        return Result.Stopped(prefix)
    }

    private fun fetchWithRetries(segment: Segment, channel: FileChannel, contentLength: Long) {
        repeat(MAX_ATTEMPTS) {
            if (segment.isComplete || !isActive()) return
            val from = segment.start + segment.written.get()
            try {
                client.fetch(requestForRange("bytes=$from-${segment.end - 1}")).use { response ->
                    val range = parseContentRange(response.headers)
                    if (response.status != PARTIAL_CONTENT || range == null || range.start != from ||
                        range.totalLength != contentLength
                    ) {
                        throw IOException("Unexpected response for part at $from: ${response.status}")
                    }
                    response.body.useStream { stream -> copyRange(stream, channel, segment) }
                }
            } catch (e: IOException) {
                logger.warn("Part at $from failed", e)
            }
        }
    }

    private fun copyRange(stream: InputStream, channel: FileChannel, segment: Segment) {
        val buffer = ByteArray(BUFFER_SIZE)
        while (!segment.isComplete && isActive()) {
            val wanted = minOf(buffer.size.toLong(), segment.length - segment.written.get()).toInt()
            val read = stream.read(buffer, 0, wanted)
            if (read == -1) return

            val data = ByteBuffer.wrap(buffer, 0, read)
            var position = segment.start + segment.written.get()
            while (data.hasRemaining()) {
                position += channel.write(data, position)
            }
            segment.written.addAndGet(read.toLong())
            total.addAndGet(read.toLong())
        }
    }

    companion object {
        private const val SEGMENT_TARGET_SIZE = 4L * 1024 * 1024
        private const val MIN_SEGMENTS = 2

        // Gecko allows six connections per server, the same budget as a page load.
        private const val MAX_SEGMENTS = 6
        private const val MAX_ATTEMPTS = 3
        private const val BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_INTERVAL_MS = 500L
        private const val PARTIAL_CONTENT = 206

        /** Below this size one connection is fast enough and parts would only add requests. */
        internal const val MIN_SIZE = 8L * 1024 * 1024

        /**
         * Returns the file channel behind [outStream] if it supports writing at arbitrary offsets,
         * which pipes from some document providers do not.
         */
        fun seekableChannel(outStream: OutputStream): FileChannel? {
            val channel = (outStream as? FileOutputStream)?.channel ?: return null
            return runCatching {
                channel.position(channel.position())
                channel.size()
                channel
            }.getOrNull()
        }

        /** Whether a fresh (not resumed) download with these response [headers] can be split. */
        fun canSplit(status: Int, headers: Headers, contentLength: Long?): Boolean {
            val encoding = headers["Content-Encoding"]
            return status == OK &&
                contentLength != null && contentLength >= MIN_SIZE &&
                headers["Accept-Ranges"]?.trim().equals("bytes", ignoreCase = true) &&
                (encoding == null || encoding.equals("identity", ignoreCase = true))
        }

        private const val OK = 200
    }
}
