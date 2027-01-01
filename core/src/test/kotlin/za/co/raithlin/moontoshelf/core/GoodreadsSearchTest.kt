// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.*
import org.junit.Test

class GoodreadsSearchTest {
    @Test fun queryUsesOnlyDisplayTitleAndAuthor() {
        val book = Book(1, "  Synthetic\n title\u00a0", author = " Author\t Name ",
            filename = "private-file.epub", isbn = "0306406152", seriesTitle = "Private series")
        assertEquals("Synthetic title Author Name", GoodreadsSearch.queryFor(book))
        assertEquals("Synthetic title", GoodreadsSearch.queryFor(book.copy(author = "")))
        assertEquals("Author Name", GoodreadsSearch.queryFor(book.copy(title = "")))
    }

    @Test fun goodreadsUrlHasAnExactFixedOriginAndBooksSearch() {
        assertEquals("https://www.goodreads.com/search?q=Synthetic+title&search_type=books",
            GoodreadsSearch.url(" Synthetic\n title "))
    }

    @Test fun unicodeAndQueryInjectionRemainOneEncodedValue() {
        val query = "日本語 café 📚 &q=other/#fragment+https://evil.invalid"
        for (destination in BookSearchDestination.entries) {
            val uri = URI(GoodreadsSearch.url(query, destination))
            assertEquals("https", uri.scheme)
            assertNull(uri.rawFragment)
            assertNull(uri.userInfo)
            assertEquals(-1, uri.port)
            val pairs = uri.rawQuery.split('&')
            val decoded = URLDecoder.decode(pairs.first().removePrefix("q="), "UTF-8")
            if (destination == BookSearchDestination.GOODREADS) {
                assertEquals("www.goodreads.com", uri.host)
                assertEquals("/search", uri.path)
                assertEquals(query, decoded)
                assertEquals(listOf("search_type=books"), pairs.drop(1))
            } else {
                assertEquals("duckduckgo.com", uri.host)
                assertEquals("/", uri.path)
                assertEquals("site:goodreads.com/book/show $query", decoded)
                assertEquals(1, pairs.size)
            }
        }
    }

    @Test fun emptyOverlongControlsAndMalformedUnicodeAreRejectedWithoutEchoingInput() {
        val invalid = listOf("", " \t\n\u00a0", "a".repeat(1001), "secret\u0000", "secret\u007f", "secret\u0085", "bad\uD800", "bad\uDC00")
        for (query in invalid) {
            for (destination in BookSearchDestination.entries) {
                val error = assertThrows(IllegalArgumentException::class.java) { GoodreadsSearch.url(query, destination) }
                assertFalse(error.message.orEmpty().contains("secret"))
            }
        }
    }

    @Test fun boundAppliesToNormalisedUserQueryBeforeWebPrefix() {
        assertEquals(1000, GoodreadsSearch.MAX_QUERY_LENGTH)
        for (destination in BookSearchDestination.entries) {
            assertTrue(GoodreadsSearch.url("a".repeat(1000), destination).isNotBlank())
        }
        assertEquals("a b", GoodreadsSearch.queryFor(Book(1, "a" + " ".repeat(1100) + "b", filename = "unused")))
        val oversized = Book(1, "a".repeat(600), author = "b".repeat(500), filename = "unused")
        assertEquals(oversized.title + " " + oversized.author, GoodreadsSearch.queryFor(oversized))
        assertEquals("", GoodreadsSearch.queryFor(oversized.copy(title = "", author = "")))
    }
}
