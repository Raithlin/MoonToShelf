// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.CatalogueWork

@RunWith(AndroidJUnit4::class)
class OpenLibraryCatalogueTest {
    private val coverSource = "https://covers.openlibrary.org/b/id/15253655-M.jpg?default=false"
    private val archiveCover = "https://archive.org/download/m_covers_0015/m_covers_0015_25.zip/0015253655-M.jpg"
    private val storedCover = "https://ia801601.us.archive.org/view_archive.php?archive=/32/items/m_covers_0015/m_covers_0015_25.zip&file=0015253655-M.jpg"

    @Test fun observedCoverStorageRedirectsAreAllowedAndBounded() {
        val source = CoverRedirectPolicy.initial(coverSource)
        val archive = CoverRedirectPolicy.next(source, archiveCover, 0)
        assertEquals(archiveCover, archive.toString())
        assertEquals(storedCover, CoverRedirectPolicy.next(archive, storedCover, 1).toString())
        val europeanCover = storedCover.replace("ia801601.us", "ia800001.eu")
        assertEquals(europeanCover, CoverRedirectPolicy.next(archive, europeanCover, 1).toString())
        assertEquals(coverSource, CoverRedirectPolicy.next(source, "/b/id/15253655-M.jpg?default=false", 0).toString())
        assertEquals(coverSource, CoverRedirectPolicy.next(source, coverSource, 2).toString())
        assertThrows(IllegalArgumentException::class.java) { CoverRedirectPolicy.next(source, archiveCover, 3) }
        assertThrows(IllegalArgumentException::class.java) { CoverRedirectPolicy.next(source, null, 0) }
        assertThrows(IllegalArgumentException::class.java) { CoverRedirectPolicy.next(source, "", 0) }
    }

    @Test fun coverRedirectsRejectUnsafeOriginsAndNonCoverStorage() {
        val source = CoverRedirectPolicy.initial(coverSource)
        for (target in listOf(
            archiveCover.replace("archive.org", "archive.org.evil.invalid"),
            archiveCover.replace("https:", "http:"),
            archiveCover.replace("archive.org", "user@archive.org"),
            archiveCover.replace("archive.org", "archive.org:8443"),
            "$archiveCover#fragment",
            "https://archive.org/download/protected-book/book.pdf",
            "https://archive.org/download/m_covers_0015/book.mp3",
            storedCover.replace("ia801601.us", "evil.us"),
            storedCover.replace("m_covers_0015", "protected_book"),
            "$storedCover&other=untrusted",
            "https://openlibrary.org/search.json?q=cover"
        )) assertThrows(target, IllegalArgumentException::class.java) { CoverRedirectPolicy.next(source, target, 0) }
        for (initial in listOf(archiveCover, "https://covers.openlibrary.org/anything", "$coverSource#fragment")) {
            assertThrows(IllegalArgumentException::class.java) { CoverRedirectPolicy.initial(initial) }
        }
    }

    private val work = CatalogueWork("/works/OL1W", "Example", listOf("Actual author"))
    @Test fun absentEditionAuthorsNeverInheritKnownWorkAuthors() {
        val bytes = editionPage("""{"key":"/books/OL1M","title":"Example","isbn_13":["9780375840548"]}""")
        assertTrue(OpenLibraryJson.editions(bytes, work, 0).items.single().authors.isEmpty())
    }

    private fun editionPage(vararg entries: String) =
        """{"size":${entries.size},"entries":[${entries.joinToString(",") }]}""".toByteArray()

    @Test fun editionIdentifiersRemainMultipleCanonicalChoices() {
        val page = OpenLibraryJson.editions("""{"size":1,"entries":[{"key":"/books/OL1M","title":"Example","isbn_13":["9780375840548","9781428709546"],"isbn_10":["0375840540"],"languages":[{"key":"/languages/eng"}]}]}""".toByteArray(), work, 0)
        assertEquals(listOf("9780375840548", "9781428709546"), page.items.single().isbns)
        assertTrue(page.items.single().authors.isEmpty())
        assertNull(page.items.single().coverId)
        assertFalse(page.hasMore)
    }
    @Test fun selectedEditionReferencesResolveDistinctNamesAndCacheAcrossPages() = runBlocking {
        val body = editionPage(
            """{"key":"/books/OL1M","title":"First","authors":[{"key":"/authors/OL2A"},{"author":{"key":"/authors/OL3A"}},{"key":"/authors/OL2A"}]}""",
            """{"key":"/books/OL2M","title":"Second","authors":[{"key":"/authors/OL3A"}]}""")
        assertEquals(mapOf("/books/OL1M" to listOf("/authors/OL2A", "/authors/OL3A"),
            "/books/OL2M" to listOf("/authors/OL3A")), OpenLibraryJson.editionAuthorKeys(body))
        assertTrue(OpenLibraryJson.editions(body, work, 0).items.all { it.authors.isEmpty() })
        val calls = mutableListOf<String>()
        val client = OpenLibraryCatalogue { url, _ ->
            calls += url
            when (url) {
                OpenLibraryJson.editionsUrl(work, 0) -> body
                "https://openlibrary.org/authors/OL2A.json" -> """{"key":"/authors/OL2A","name":"Edition author"}""".toByteArray()
                "https://openlibrary.org/authors/OL3A.json" -> """{"key":"/authors/OL3A","name":"Coauthor"}""".toByteArray()
                else -> error("Unexpected URL")
            }
        }
        repeat(2) {
            val editions = client.editions(work).items
            assertEquals(listOf("Edition author", "Coauthor"), editions[0].authors)
            assertEquals(listOf("Coauthor"), editions[1].authors)
        }
        assertEquals(4, calls.size)
        assertEquals(1, calls.count { it == "https://openlibrary.org/authors/OL2A.json" })
        assertEquals(1, calls.count { it == "https://openlibrary.org/authors/OL3A.json" })
    }

    @Test fun missingPartialOrUnavailableAuthorsKeepIsbnEditionsAndDoNotCacheFailures() = runBlocking {
        val body = editionPage(
            """{"key":"/books/OL1M","title":"First","isbn_13":["9780375840548"],"authors":[{"key":"/authors/OL2A"},{"key":"/authors/OL3A"}]}""",
            """{"key":"/books/OL2M","title":"Second"}""")
        var authorCalls = 0
        val client = OpenLibraryCatalogue { url, _ ->
            when (url) {
                OpenLibraryJson.editionsUrl(work, 0) -> body
                "https://openlibrary.org/authors/OL2A.json" -> """{"key":"/authors/OL2A","name":"Known"}""".toByteArray()
                "https://openlibrary.org/authors/OL3A.json" -> { authorCalls++; throw java.io.IOException("Unavailable") }
                else -> error("Unexpected URL")
            }
        }
        repeat(2) {
            val page = client.editions(work)
            assertEquals(2, page.items.size)
            assertTrue(page.items.all { it.authors.isEmpty() })
            assertEquals(listOf("9780375840548"), page.items.first().isbns)
        }
        assertEquals(2, authorCalls)
        val unavailable = OpenLibraryCatalogue { url, _ -> if (url == OpenLibraryJson.editionsUrl(work, 0)) body else null }
        assertTrue(unavailable.editions(work).items.all { it.authors.isEmpty() })
    }

    @Test fun unsafeOrMalformedAuthorReferencesNeverFetch() = runBlocking {
        for (ref in listOf(
            """{"key":"https://evil.invalid/authors/OL2A"}""",
            """{"key":"/authors/../OL2A"}""", """{"key":"/works/OL2W"}""",
            """{"key":"/authors/OL2A?redirect=evil"}""", """{"key":42}""",
            """{"author":{"key":"//evil.invalid/OL2A"}}""", "null")) {
            val body = editionPage("""{"key":"/books/OL1M","title":"Example","authors":[{"key":"/authors/OL1A"},$ref]}""")
            assertTrue(OpenLibraryJson.editionAuthorKeys(body).getValue("/books/OL1M").isEmpty())
            var calls = 0
            val client = OpenLibraryCatalogue { url, _ ->
                calls++
                assertEquals(OpenLibraryJson.editionsUrl(work, 0), url)
                body
            }
            assertTrue(client.editions(work).items.single().authors.isEmpty())
            assertEquals(1, calls)
        }
    }

    @Test fun authorResponseMustMatchKeyAndHaveCleanName() {
        for (body in listOf(
            """{"key":"/authors/OL3A","name":"Wrong author"}""",
            """{"name":"No key"}""", """{"key":"/authors/OL2A","name":"  "}""",
            """{"key":"/authors/OL2A","name":"Bad\nname"}""",
            """{"key":"/authors/OL2A","name":"${"x".repeat(501)}"}""")) {
            assertThrows(IllegalArgumentException::class.java) { OpenLibraryJson.authorName(body.toByteArray(), "/authors/OL2A") }
        }
        assertEquals("Edition author", OpenLibraryJson.authorName(
            """{"key":"/authors/OL2A","name":" Edition author "}""".toByteArray(), "/authors/OL2A"))
    }

    @Test fun invalidAuthorResponsesKeepEditionWithoutWorkFallback() = runBlocking {
        val body = editionPage("""{"key":"/books/OL1M","title":"Example","isbn_13":["9780375840548"],"authors":[{"key":"/authors/OL2A"}]}""")
        for (response in listOf("bad", """{"key":"/authors/OL3A","name":"Wrong"}""",
            """{"key":"/authors/OL2A","name":""}""")) {
            val client = OpenLibraryCatalogue { url, _ ->
                if (url == OpenLibraryJson.editionsUrl(work, 0)) body else response.toByteArray()
            }
            val edition = client.editions(work).items.single()
            assertTrue(edition.authors.isEmpty())
            assertEquals(listOf("9780375840548"), edition.isbns)
        }
    }

    @Test fun authorFailuresDoNotSwallowCancellation() = runBlocking {
        val body = editionPage("""{"key":"/books/OL1M","title":"Example","authors":[{"key":"/authors/OL2A"}]}""")
        val cancelled = OpenLibraryCatalogue { url, _ ->
            if (url == OpenLibraryJson.editionsUrl(work, 0)) body else throw kotlinx.coroutines.CancellationException("cancelled")
        }
        try { cancelled.editions(work); fail("Cancellation must propagate") }
        catch (_: kotlinx.coroutines.CancellationException) { /* Expected. */ }
    }

    @Test fun authorRequestsAreBoundedPerPageAndPartialListsStayEmpty() = runBlocking {
        val refs = (1..21).joinToString(",") { """{"key":"/authors/OL${it}A"}""" }
        val body = editionPage("""{"key":"/books/OL1M","title":"Example","authors":[$refs]}""")
        val requests = mutableListOf<String>()
        val client = OpenLibraryCatalogue { url, _ ->
            if (url == OpenLibraryJson.editionsUrl(work, 0)) body else {
                requests += url
                val key = url.removePrefix("https://openlibrary.org").removeSuffix(".json")
                """{"key":"$key","name":"Author"}""".toByteArray()
            }
        }
        assertTrue(client.editions(work).items.single().authors.isEmpty())
        assertEquals(20, requests.size)
        assertEquals(20, requests.distinct().size)
    }

    @Test fun invalidSchemasFailInsteadOfLookingLikeNoResults() {
        for (body in listOf("bad", "{}", "{\"numFound\":1,\"docs\":{}}", "{\"numFound\":1,\"docs\":[{\"key\":\"/works/OL1W\",\"title\":42}]}")) {
            assertThrows(IllegalArgumentException::class.java) { OpenLibraryJson.search(body.toByteArray(), 0) }
        }
        assertThrows(IllegalArgumentException::class.java) { OpenLibraryJson.search(ByteArray(2 * 1024 * 1024 + 1), 0) }
    }
    @Test fun safeFixedPathsAndEncodedQuery() {
        val url = OpenLibraryJson.searchUrl("a &q=evil/# café", 20)
        assertTrue(url.startsWith("https://openlibrary.org/search.json?q=a+%26q%3Devil%2F%23+caf%C3%A9&"))
        assertThrows(IllegalArgumentException::class.java) { OpenLibraryJson.editionsUrl(work.copy(key = "/works/../evil"), 0) }
        assertThrows(IllegalArgumentException::class.java) { OpenLibraryJson.searchUrl("test", 10001) }
    }
    @Test fun paginationAndMissingMetadata() {
        val page = OpenLibraryJson.search("""{"numFound":2,"docs":[{"key":"/works/OL1W","title":"Example"}]}""".toByteArray(), 0)
        assertTrue(page.hasMore)
        assertTrue(page.items.single().authors.isEmpty())
        assertNull(page.items.single().coverId)
        val edition = OpenLibraryJson.editions("""{"size":1,"entries":[{"key":"/books/OL1M","title":"Example","isbn_10":["bad"],"covers":[-1]}]}""".toByteArray(), work, 0).items.single()
        assertTrue(edition.isbns.isEmpty())
        assertNull(edition.coverId)
    }
    @Test fun oversizedCoverIsAPlaceholderAndCancellationPropagates() = runBlocking {
        val oversized = OpenLibraryCatalogue { _, _ -> ByteArray(1024 * 1024 + 1) }
        assertNull(oversized.cover(1))
        val cancelled = OpenLibraryCatalogue { _, _ -> throw kotlinx.coroutines.CancellationException("cancelled") }
        try { cancelled.cover(1); fail("Cancellation must propagate") }
        catch (_: kotlinx.coroutines.CancellationException) { /* Expected. */ }
    }
    @Test fun schemaRejectsWrongTypesAndTooManyResults() {
        for (entry in listOf("{\"key\":\"/books/OL1M\",\"title\":\"Example\",\"isbn_13\":[42]}",
            "{\"key\":\"https://evil.invalid/OL1M\",\"title\":\"Example\"}")) {
            assertThrows(IllegalArgumentException::class.java) {
                OpenLibraryJson.editions("{\"size\":1,\"entries\":[$entry]}".toByteArray(), work, 0)
            }
        }
        val docs = List(21) { "{\"key\":\"/works/OL1W\",\"title\":\"Example\"}" }.joinToString(",")
        assertThrows(IllegalArgumentException::class.java) {
            OpenLibraryJson.search("{\"numFound\":21,\"docs\":[$docs]}".toByteArray(), 0)
        }
    }
    @Test fun constructorIsOfflineAndInvalidCoverDoesNotFetch() = runBlocking {
        var calls = 0
        val client = OpenLibraryCatalogue { _, _ -> calls++; error("Unexpected request") }
        assertNull(client.cover(-1))
        assertEquals(0, calls)
    }
}
