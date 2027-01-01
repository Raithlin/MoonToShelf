package za.co.raithlin.moontoshelf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.ReadingStatus
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FilenameHintsPersistenceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val filename = "_OceanOfPDF.com_Brisingr_The_Inheritance_Cycle_3_-_Christopher_Paolini.epub"
    private fun fixture(test: (ReadingRepository, String) -> Unit) {
        val name = "filename-hints-${UUID.randomUUID()}.db"
        try { ReadingRepository(context, name).use { test(it, name) } }
        finally { context.deleteDatabase(name) }
    }
    private fun rejects(action: () -> Unit) { assertThrows(IllegalArgumentException::class.java) { action() } }

    @Test fun receiveHintsCanBeEditedAndUploadsAndReopenPreserveEdits() = fixture { r, name ->
        r.observe("$filename.po", "1*2@3#4:100%", 1000)
        val initial = r.books.value.single()
        assertEquals("Brisingr", initial.title); assertEquals("Christopher Paolini", initial.author)
        assertEquals("The Inheritance Cycle", initial.seriesTitle); assertEquals("3", initial.seriesNumber)
        assertEquals(filename, initial.filename); assertEquals("", initial.isbn)
        assertEquals(ReadingStatus.UNSTARTED, initial.status); assertNull(initial.startedOn); assertNull(initial.completedOn)
        r.editMetadata(initial, "Manual title", "Manual author", "0306406152", filename, "Manual series", "2.5")
        rejects { r.applyFilenameHints(initial) }
        r.observe("$filename.po", "1*2@3#4:20%", 2000)
        val edited = r.books.value.single()
        assertEquals("Manual title", edited.title); assertEquals("Manual author", edited.author)
        assertEquals("Manual series", edited.seriesTitle); assertEquals("2.5", edited.seriesNumber)
        assertEquals("0306406152", edited.isbn)
        ReadingRepository(context, name).use { assertEquals(edited, it.books.value.single()) }
        rejects { r.add("Import", "Author", "", filename) }
    }

    @Test fun untouchedHintsCanBeExplicitlyEnrichedByImportWithoutLosingHistory() = fixture { r, _ ->
        r.observe("$filename.po", "1*2@3#4:20%", 1000)
        r.start(r.books.value.single(), "2026-01-01")
        val before = r.books.value.single()
        val imported = r.add("Confirmed title", "Confirmed author", "0306406152", filename)
        assertEquals(before.id, imported.id); assertEquals(before.startedOn, imported.startedOn)
        assertEquals(before.status, imported.status); assertEquals(before.percentage, imported.percentage)
        assertEquals(before.lastReceivedAt, imported.lastReceivedAt); assertEquals(1, r.observationCount())
        assertEquals(before.seriesTitle, imported.seriesTitle)
        rejects { r.add("Duplicate", "", "", filename) }
    }

    @Test fun explicitHintsAreVersionCheckedAndAuditedWithoutChangingHistory() = fixture { r, _ ->
        val manual = r.add("Manual", "Author", "0306406152", filename)
        r.start(manual, "2026-01-01")
        r.observe("$filename.po", "1*2@3#4:45%", 1000)
        val before = r.books.value.single()
        r.applyFilenameHints(before)
        val after = r.books.value.single()
        assertEquals(before.copy(title = "Brisingr", author = "Christopher Paolini", seriesTitle = "The Inheritance Cycle", seriesNumber = "3", version = before.version + 1), after)
        rejects { r.applyFilenameHints(before) }
        r.readableDatabase.rawQuery("SELECT before_state,after_state FROM decisions WHERE status='FILENAME_HINTS_APPLIED'", null).use {
            assertTrue(it.moveToFirst())
            assertEquals("Manual", JSONObject(it.getString(0)).getString("title"))
            assertEquals("The Inheritance Cycle", JSONObject(it.getString(1)).getString("series_title"))
        }
    }

    @Test fun partialHintsDoNotEraseKnownAuthorSeriesOrEdition() = fixture { r, _ ->
        val b = r.add("Original", "Known author", "0306406152", "OceanOfPDF.com_A_Long_Title_With_Words.epub")
        r.editMetadata(b, b.title, b.author, b.isbn, b.filename, "Known series", "2")
        r.applyFilenameHints(r.books.value.single())
        val after = r.books.value.single()
        assertEquals("A Long Title With Words", after.title)
        assertEquals("Known author", after.author); assertEquals("Known series", after.seriesTitle)
        assertEquals("2", after.seriesNumber); assertEquals("0306406152", after.isbn)
    }

    @Test fun manuallyAddedMatchingHintsCannotBeMistakenForReceivePlaceholder() = fixture { r, _ ->
        r.add("Brisingr", "Christopher Paolini", "", filename)
        r.observe("$filename.po", "1*2@3#4:10%", 1000)
        rejects { r.add("Overwrite", "", "", filename) }
    }

    @Test fun seriesValidationClearingAndOldCallersPreserveFields() = fixture { r, _ ->
        r.observe("$filename.po", "1*2@3#4:10%", 1000)
        val b = r.books.value.single()
        for ((title, number) in listOf(null to "3", "Series" to "IV", "Series" to "1e3", "Series" to "1".repeat(21), "S".repeat(501) to "1")) {
            rejects { r.editMetadata(b, b.title, b.author, b.isbn, b.filename, title, number) }
        }
        r.editMetadata(b, "Edited", b.author, b.isbn, b.filename)
        assertEquals("3", r.books.value.single().seriesNumber)
        val edited = r.books.value.single()
        r.editMetadata(edited, edited.title, edited.author, edited.isbn, edited.filename, " ", " ")
        assertNull(r.books.value.single().seriesTitle); assertNull(r.books.value.single().seriesNumber)
    }

    @Test fun migrationsFromOneAndTwoRetainRowsAndDoNotApplyHints() {
        for (version in listOf(1, 2)) {
            val name = "series-migration-${UUID.randomUUID()}.db"
            try {
                context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                    db.execSQL("CREATE TABLE books (id INTEGER PRIMARY KEY,title TEXT NOT NULL,author TEXT NOT NULL,isbn TEXT NOT NULL,filename TEXT NOT NULL UNIQUE,status TEXT NOT NULL,started_on TEXT,last_started_on TEXT,stopped_on TEXT,completed_on TEXT,percentage TEXT,last_received_at TEXT,version INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE observations (id INTEGER PRIMARY KEY,book_id INTEGER NOT NULL REFERENCES books(id),digest TEXT NOT NULL,received_at TEXT NOT NULL,file_id TEXT,locator TEXT,percentage TEXT,parse_error TEXT,UNIQUE(book_id,digest))")
                    db.execSQL("CREATE TABLE decisions (id INTEGER PRIMARY KEY,book_id INTEGER NOT NULL REFERENCES books(id),recorded_at TEXT NOT NULL,status TEXT NOT NULL,confirmed_date TEXT${if (version == 2) ",before_state TEXT,after_state TEXT" else ""})")
                    db.execSQL("INSERT INTO books VALUES (7,'Manual','Author','0306406152',?,'COMPLETED','2026-01-01','2026-01-01','2026-01-10','2026-01-10','100','2026-01-10T00:00:00Z',5)", arrayOf(filename))
                    db.execSQL("INSERT INTO observations VALUES (11,7,'digest','receipt','opaque','locator','100',NULL)")
                    db.execSQL("INSERT INTO decisions (id,book_id,recorded_at,status,confirmed_date) VALUES (13,7,'receipt','COMPLETED','2026-01-10')")
                    db.version = version
                }
                ReadingRepository(context, name).use { r ->
                    assertEquals(3, r.readableDatabase.version)
                    val b = r.books.value.single()
                    assertEquals(7L, b.id); assertEquals("Manual", b.title); assertEquals("Author", b.author)
                    assertEquals("0306406152", b.isbn); assertEquals(filename, b.filename)
                    assertEquals("2026-01-01", b.startedOn); assertEquals("2026-01-01", b.lastStartedOn)
                    assertEquals("2026-01-10", b.stoppedOn); assertEquals("2026-01-10", b.completedOn)
                    assertEquals(ReadingStatus.COMPLETED, b.status); assertEquals("100", b.percentage)
                    assertEquals("2026-01-10T00:00:00Z", b.lastReceivedAt); assertEquals(5L, b.version)
                    assertNull(b.seriesTitle); assertNull(b.seriesNumber); assertEquals(1, r.observationCount())
                    r.readableDatabase.rawQuery("SELECT id,before_state,after_state FROM decisions", null).use {
                        assertTrue(it.moveToFirst()); assertEquals(13L, it.getLong(0)); assertTrue(it.isNull(1)); assertTrue(it.isNull(2))
                    }
                }
            } finally { context.deleteDatabase(name) }
        }
    }
}
