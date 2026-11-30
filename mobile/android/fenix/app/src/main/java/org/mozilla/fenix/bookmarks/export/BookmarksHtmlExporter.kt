/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.bookmarks.export

import mozilla.appservices.places.BookmarkRoot
import mozilla.components.concept.storage.BookmarkNode
import mozilla.components.concept.storage.BookmarkNodeType
import mozilla.components.concept.storage.BookmarksStorage
import java.io.OutputStream
import java.io.Writer

/**
 * Writes bookmarks as a Netscape bookmark file (`NETSCAPE-Bookmark-file-1`), the HTML format that
 * Firefox, Chrome and other browsers import and export.
 */
internal object BookmarksHtmlExporter {

    /**
     * Exports the whole bookmark tree from [storage] into [output] and closes it.
     *
     * @param rootTitles Display names for the built-in root folders, keyed by their stored title
     * ("mobile", "menu", "toolbar", "unfiled").
     * @return The number of exported bookmarks, or a failure if the tree could not be read or written.
     */
    suspend fun export(
        storage: BookmarksStorage,
        output: OutputStream,
        rootTitles: Map<String, String>,
    ): Result<Int> = runCatching {
        output.use { stream ->
            val root = storage.getTree(BookmarkRoot.Root.id, recursive = true).getOrThrow()
                ?: error("Bookmarks root not found")
            stream.bufferedWriter(Charsets.UTF_8).use { writer -> write(root, writer, rootTitles) }
        }
    }

    /** Writes [root] and its descendants to [writer] and returns the number of bookmarks written. */
    internal fun write(root: BookmarkNode, writer: Writer, rootTitles: Map<String, String>): Int {
        writer.write(HEADER)
        writer.write("<DL><p>\n")
        var count = 0
        root.children.orEmpty()
            .sortedBy { ROOT_ORDER.indexOf(it.guid).let { index -> if (index < 0) Int.MAX_VALUE else index } }
            .forEach { child ->
                if (child.children.isNullOrEmpty()) return@forEach
                val title = rootTitles[child.title] ?: child.title.orEmpty()
                count += writeFolder(child, title, writer, depth = 1, isToolbar = child.guid == BookmarkRoot.Toolbar.id)
            }
        writer.write("</DL><p>\n")
        return count
    }

    private fun writeFolder(
        folder: BookmarkNode,
        title: String,
        writer: Writer,
        depth: Int,
        isToolbar: Boolean = false,
    ): Int {
        val indent = INDENT.repeat(depth)
        writer.write("$indent<DT><H3${dates(folder)}")
        if (isToolbar) writer.write(" PERSONAL_TOOLBAR_FOLDER=\"true\"")
        writer.write(">${escape(title)}</H3>\n")
        writer.write("$indent<DL><p>\n")
        var count = 0
        folder.children.orEmpty().forEach { child ->
            count += writeNode(child, writer, depth + 1)
        }
        writer.write("$indent</DL><p>\n")
        return count
    }

    private fun writeNode(node: BookmarkNode, writer: Writer, depth: Int): Int {
        val indent = INDENT.repeat(depth)
        return when (node.type) {
            BookmarkNodeType.FOLDER -> writeFolder(node, node.title.orEmpty(), writer, depth)
            BookmarkNodeType.SEPARATOR -> {
                writer.write("$indent<HR>\n")
                0
            }
            BookmarkNodeType.ITEM -> {
                val url = node.url
                // place: URLs are Firefox-internal saved queries and mean nothing to other browsers.
                if (url.isNullOrBlank() || url.startsWith("place:")) {
                    0
                } else {
                    val title = node.title.takeUnless { it.isNullOrBlank() } ?: url
                    writer.write("$indent<DT><A HREF=\"${escape(url)}\"${dates(node)}>${escape(title)}</A>\n")
                    1
                }
            }
        }
    }

    private fun dates(node: BookmarkNode): String {
        val added = node.dateAdded / MILLIS_PER_SECOND
        val modified = node.lastModified / MILLIS_PER_SECOND
        return buildString {
            if (added > 0) append(" ADD_DATE=\"$added\"")
            if (modified > 0) append(" LAST_MODIFIED=\"$modified\"")
        }
    }

    /** Escapes text for HTML element content and double-quoted attribute values. */
    internal fun escape(text: String): String = buildString(text.length) {
        for (char in text) {
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(char)
            }
        }
    }

    private const val INDENT = "    "
    private const val MILLIS_PER_SECOND = 1000L

    private val ROOT_ORDER = listOf(
        BookmarkRoot.Mobile.id,
        BookmarkRoot.Toolbar.id,
        BookmarkRoot.Menu.id,
        BookmarkRoot.Unfiled.id,
    )

    // Same preamble as Firefox desktop, including the CSP that keeps scripts from running if the
    // file is opened in a browser.
    private val HEADER = """
        <!DOCTYPE NETSCAPE-Bookmark-file-1>
        <!-- This is an automatically generated file.
             It will be read and overwritten.
             DO NOT EDIT! -->
        <META HTTP-EQUIV="Content-Type" CONTENT="text/html; charset=UTF-8">
        <meta http-equiv="Content-Security-Policy" content="default-src 'self'; script-src 'none'; img-src data: *; object-src 'none'"></meta>
        <TITLE>Bookmarks</TITLE>
        <H1>Bookmarks</H1>

    """.trimIndent()
}
