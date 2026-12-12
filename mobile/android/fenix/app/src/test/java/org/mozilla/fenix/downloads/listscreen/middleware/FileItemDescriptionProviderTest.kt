/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.downloads.listscreen.middleware

import android.content.res.Configuration
import io.mockk.mockk
import java.util.Locale
import kotlinx.coroutines.test.runTest
import mozilla.components.browser.state.state.content.DownloadState
import mozilla.components.feature.downloads.DownloadEstimator
import mozilla.components.feature.downloads.FileSizeFormatter
import mozilla.components.support.test.robolectric.testContext
import mozilla.components.support.utils.FakeDateTimeProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.fenix.R
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileItemDescriptionProviderTest {
    private val context =
        testContext.createConfigurationContext(
            Configuration(testContext.resources.configuration).apply {
                setLocale(Locale.forLanguageTag("ru"))
            }
        )
    private val provider =
        DefaultFileItemDescriptionProvider(
            context = context,
            fileSizeFormatter =
                object : FileSizeFormatter {
                    override fun formatSizeInBytes(sizeInBytes: Long) = "$sizeInBytes B"
                },
            downloadEstimator = DownloadEstimator(FakeDateTimeProvider(currentTime = 10_000)),
            publicSuffixList = mockk(),
        )
    private val download =
        DownloadState(
            url = "https://example.com/file",
            directoryPath = "/downloads",
            status = DownloadState.Status.DOWNLOADING,
            contentLength = 1000,
            currentBytesCopied = 500,
            createdTime = 10_000,
        )

    @Test
    fun `WHEN bytes are arriving but no ETA can be calculated THEN show only progress`() = runTest {
        assertEquals("500 B / 1000 B", provider.getDescription(download))
    }

    @Test
    fun `WHEN the active download has no bytes yet THEN show its initial progress`() = runTest {
        assertEquals("0 B / 1000 B", provider.getDescription(download.copy(currentBytesCopied = 0)))
    }

    @Test
    fun `WHEN an ETA is known THEN keep showing time remaining`() = runTest {
        assertEquals(
            context.getString(
                R.string.download_item_in_progress_description_2,
                "500 B",
                "1000 B",
                "10s",
            ),
            provider.getDescription(download.copy(createdTime = 0)),
        )
    }

    @Test
    fun `WHEN the download is actually paused THEN keep the paused label`() = runTest {
        assertEquals(
            context.getString(R.string.download_item_paused_description, "500 B", "1000 B"),
            provider.getDescription(download.copy(status = DownloadState.Status.PAUSED)),
        )
    }
}
