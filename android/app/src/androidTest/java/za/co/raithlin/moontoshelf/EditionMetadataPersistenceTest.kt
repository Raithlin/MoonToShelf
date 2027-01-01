package za.co.raithlin.moontoshelf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.CatalogueEdition
import za.co.raithlin.moontoshelf.core.ReadingStatus
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EditionMetadataPersistenceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun fixture(test: (ReadingRepository, String) -> Unit) {
        val name = "edition-metadata-${UUID.randomUUID()}.db"
        try { ReadingRepository(context, name).use { test(it, name) } }
        finally { context.deleteDatabase(name) }
    }
    private fun edition(title: String = " Catalogue title ", authors: List<String> = listOf(" First Author ", " ", "Second Author"),
        isbns: List<String> = listOf("0441172717")) =
        CatalogueEdition("/books/synthetic", title, authors, isbns = isbns)

    private fun decisions(r: ReadingRepository): List<List<String?>> =
        r.readableDatabase.rawQuery("SELECT status,before_state,after_state FROM decisions ORDER BY id", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add((0..2).map { if (cursor.isNull(it)) null else cursor.getString(it) }) }
        }

    private fun rejectsUnchanged(r: ReadingRepository, action: () -> Unit) {
        val books = r.books.value
        val audit = decisions(r)
        val observations = r.observationCount()
        assertThrows(IllegalArgumentException::class.java) { action() }
        assertEquals(books, r.books.value)
        assertEquals(audit, decisions(r))
        assertEquals(observations, r.observationCount())
    }

    @Test fun importsThreeFieldsAsOneAuditedChangeAndPreservesHistoryAcrossReopen() = fixture { r, name ->
        val initial = r.add("Local title", "Local author", "0306406152", "synthetic.epub")
        r.editMetadata(initial, initial.title, initial.author, initial.isbn, initial.filename, "Local series", "2.5")
        r.start(r.books.value.single(), "2026-01-01")
        r.confirm(r.books.value.single(), ReadingStatus.COMPLETED, "2026-01-10")
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 1000)
        r.observe("synthetic.epub.po", "1*2@3#4:20%", 2000)
        val before = r.books.value.single()
        val priorAudit = decisions(r)
        r.applyEdition(before, edition(), "9780441172719")
        val after = r.books.value.single()
        assertEquals(before.copy(title = "Catalogue title", author = "First Author, Second Author",
            isbn = "9780441172719", version = before.version + 1), after)
        assertEquals("1970-01-01T00:00:01Z", after.firstReceivedAt)
        assertEquals("1970-01-01T00:00:02Z", after.lastReceivedAt)
        assertEquals(2, r.observationCount())
        val audit = decisions(r)
        assertEquals(priorAudit, audit.dropLast(1))
        assertEquals(priorAudit.size + 1, audit.size)
        assertEquals("METADATA_CORRECTED", audit.last()[0])
        val old = JSONObject(audit.last()[1]!!)
        val new = JSONObject(audit.last()[2]!!)
        assertEquals(before.title, old.getString("title"))
        assertEquals(before.author, old.getString("author"))
        assertEquals(before.isbn, old.getString("isbn"))
        assertEquals(after.title, new.getString("title"))
        assertEquals(after.author, new.getString("author"))
        assertEquals(after.isbn, new.getString("isbn"))
        assertEquals(before.version, old.getLong("version"))
        assertEquals(after.version, new.getLong("version"))
        val metadataKeys = setOf("title", "author", "isbn", "version")
        old.keys().forEach { key -> if (key !in metadataKeys) assertEquals(key, old.get(key), new.get(key)) }
        ReadingRepository(context, name).use { reopened ->
            assertEquals(listOf(after), reopened.books.value)
            assertEquals(audit, decisions(reopened))
            assertEquals(2, reopened.observationCount())
        }
        r.observe("synthetic.epub.po", "1*2@3#4:30%", 3000)
        val uploaded = r.books.value.single()
        assertEquals(after.copy(percentage = "30", lastReceivedAt = "1970-01-01T00:00:03Z",
            version = after.version + 1), uploaded)
        assertEquals(audit, decisions(r))
        assertEquals(3, r.observationCount())
    }

    @Test fun acceptsCanonicalAliasesAndExplicitChoiceAmongSeveralIsbns() = fixture { r, _ ->
        val initial = r.add("Local", "Author", "", "synthetic.epub")
        val multiple = edition(isbns = listOf("0441172717", "9780441172719", "0-306-40615-2", "invalid"))
        r.applyEdition(initial, multiple, "0-306-40615-2")
        assertEquals("9780306406157", r.books.value.single().isbn)
        r.applyEdition(r.books.value.single(), multiple, "0-441-17271-7")
        assertEquals("9780441172719", r.books.value.single().isbn)
        r.applyEdition(r.books.value.single(), edition(isbns = listOf("9780441172719")), "0441172717")
        assertEquals("9780441172719", r.books.value.single().isbn)
    }

    @Test fun rejectsStaleSnapshotsAndInvalidSelectionsOrMetadataWithoutPartialChanges() = fixture { r, _ ->
        val stale = r.add("Local", "Author", "", "synthetic.epub")
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 1000)
        rejectsUnchanged(r) { r.applyEdition(stale, edition(), "0441172717") }
        val current = r.books.value.single()
        rejectsUnchanged(r) { r.applyEdition(current, edition(), "0306406152") }
        rejectsUnchanged(r) { r.applyEdition(current, edition(), "123") }
        rejectsUnchanged(r) { r.applyEdition(current, edition(), "") }
        rejectsUnchanged(r) { r.applyEdition(current, edition(isbns = emptyList()), "0441172717") }
        rejectsUnchanged(r) { r.applyEdition(current, edition(title = " \t "), "0441172717") }
        rejectsUnchanged(r) { r.applyEdition(current, edition(title = "x".repeat(501)), "0441172717") }
        rejectsUnchanged(r) { r.applyEdition(current, edition(authors = listOf("bad\u0000author")), "0441172717") }
        rejectsUnchanged(r) { r.applyEdition(current, edition(authors = listOf("x".repeat(501))), "0441172717") }
    }

    @Test fun missingCatalogueAuthorsPreserveKnownAuthor() = fixture { r, _ ->
        val before = r.add("Local", "Known author", "", "synthetic.epub")
        r.applyEdition(before, edition(authors = emptyList()), "0441172717")
        assertEquals("Known author", r.books.value.single().author)
        r.applyEdition(r.books.value.single(), edition(authors = listOf(" ", "\t")), "0441172717")
        assertEquals("Known author", r.books.value.single().author)
    }

    @Test fun receiveThenSelectedMetadataCannotBeOverwrittenByLaterMetadataImport() = fixture { r, _ ->
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 1000)
        // Matching the receive-created title with no authors reproduces generated-looking metadata.
        r.applyEdition(r.books.value.single(), edition(title = "synthetic", authors = emptyList()), "0441172717")
        val selected = r.books.value.single()
        r.match(selected, "")
        // Clearing an ISBN through the existing manual contract must not remove edit provenance.
        rejectsUnchanged(r) { r.add("Later import", "Other author", "0306406152", "synthetic.epub") }
        assertEquals("synthetic", r.books.value.single().title)
        assertEquals("", r.books.value.single().author)
        assertEquals("", r.books.value.single().isbn)
    }
}
