/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.bookmarks.export

import mozilla.appservices.places.BookmarkRoot
import mozilla.components.concept.storage.BookmarkNode
import mozilla.components.concept.storage.BookmarkNodeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringWriter

class BookmarksHtmlExporterTest {

    private fun node(
        type: BookmarkNodeType,
        guid: String,
        title: String? = null,
        url: String? = null,
        children: List<BookmarkNode>? = null,
    ) = BookmarkNode(type, guid, null, null, title, url, 1_700_000_000_000L, 0L, children)

    private fun export(root: BookmarkNode): Pair<String, Int> {
        val writer = StringWriter()
        val count = BookmarksHtmlExporter.write(root, writer, mapOf("mobile" to "Mobile bookmarks"))
        return writer.toString() to count
    }

    @Test
    fun `escapes markup in titles and urls`() {
        val root = node(
            BookmarkNodeType.FOLDER,
            BookmarkRoot.Root.id,
            children = listOf(
                node(
                    BookmarkNodeType.FOLDER,
                    BookmarkRoot.Mobile.id,
                    title = "mobile",
                    children = listOf(
                        node(
                            BookmarkNodeType.ITEM,
                            "a",
                            title = "<script>alert(1)</script>",
                            url = "https://example.com/?a=1&b=\"2\"",
                        ),
                    ),
                ),
            ),
        )

        val (html, count) = export(root)

        assertEquals(1, count)
        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))
        assertTrue(html.contains("HREF=\"https://example.com/?a=1&amp;b=&quot;2&quot;\""))
        assertTrue(html.contains("ADD_DATE=\"1700000000\""))
        assertTrue(html.contains("<H3 ADD_DATE=\"1700000000\">Mobile bookmarks</H3>"))
        assertTrue(html.contains("script-src 'none'"))
    }

    @Test
    fun `skips place urls and empty roots and marks the toolbar`() {
        val root = node(
            BookmarkNodeType.FOLDER,
            BookmarkRoot.Root.id,
            children = listOf(
                node(BookmarkNodeType.FOLDER, BookmarkRoot.Menu.id, title = "menu", children = emptyList()),
                node(
                    BookmarkNodeType.FOLDER,
                    BookmarkRoot.Toolbar.id,
                    title = "toolbar",
                    children = listOf(
                        node(BookmarkNodeType.ITEM, "q", title = "Recent", url = "place:sort=8"),
                        node(BookmarkNodeType.SEPARATOR, "s"),
                        node(BookmarkNodeType.ITEM, "b", url = "https://mozilla.org/"),
                    ),
                ),
            ),
        )

        val (html, count) = export(root)

        assertEquals(1, count)
        assertFalse(html.contains("place:"))
        assertFalse(html.contains(">menu<"))
        assertTrue(html.contains("PERSONAL_TOOLBAR_FOLDER=\"true\""))
        assertTrue(html.contains("<HR>"))
        assertTrue(html.contains(">https://mozilla.org/</A>"))
    }
}
