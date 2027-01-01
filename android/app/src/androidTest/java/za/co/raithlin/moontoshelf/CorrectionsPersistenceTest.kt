package za.co.raithlin.moontoshelf

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.ReadingStatus
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CorrectionsPersistenceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun fixture(test: (ReadingRepository, String) -> Unit) {
        val name = "correction-${UUID.randomUUID()}.db"
        try { ReadingRepository(context, name).use { test(it, name) } }
        finally { context.deleteDatabase(name) }
    }
    private fun rejects(action: () -> Unit) { assertThrows(IllegalArgumentException::class.java) { action() } }
    private fun audit(repository: ReadingRepository, status: String): Pair<JSONObject, JSONObject> =
        repository.readableDatabase.rawQuery("SELECT before_state,after_state FROM decisions WHERE status=? ORDER BY id DESC LIMIT 1", arrayOf(status)).use {
            assertTrue(it.moveToFirst()); JSONObject(it.getString(0)) to JSONObject(it.getString(1))
        }

    @Test fun correctionsRetainAuditRejectStaleAndSurviveReopen() = fixture { r, name ->
        val b = r.add("Synthetic", "Author", "0441172717", "synthetic.epub")
        r.start(b, "2026-01-01")
        r.confirm(r.books.value.single(), ReadingStatus.COMPLETED, "2026-01-10")
        val done = r.books.value.single()
        r.correct(done, ReadingStatus.COMPLETED, "2026-01-02", "2026-01-09")
        val states = audit(r, "CORRECTION_CONFIRMED")
        assertEquals("2026-01-10", states.first.getString("completed_on"))
        assertEquals("2026-01-09", states.second.getString("completed_on"))
        rejects { r.correct(done, ReadingStatus.UNSTARTED, null, null) }
        r.correct(r.books.value.single(), ReadingStatus.READING, "2026-01-02", null)
        assertNull(r.books.value.single().completedOn)
        r.correct(r.books.value.single(), ReadingStatus.UNSTARTED, null, null)
        assertNull(r.books.value.single().startedOn)
        assertEquals(5, r.readableDatabase.rawQuery("SELECT COUNT(*) FROM decisions", null).use { it.moveToFirst(); it.getInt(0) })
        ReadingRepository(context, name).use { assertEquals(r.books.value, it.books.value) }
    }

    @Test fun metadataCanBeCorrectedClearedAndEnrichedWithoutLosingHistory() = fixture { r, _ ->
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 1000)
        val placeholder = r.books.value.single()
        r.start(placeholder, "2026-01-01")
        val before = r.books.value.single()
        val enriched = r.add("Checked title", "Checked author", "0441172717", "synthetic.epub")
        assertEquals(before.id, enriched.id); assertEquals(before.startedOn, enriched.startedOn)
        assertEquals(before.status, enriched.status); assertEquals(1, r.observationCount())
        audit(r, "METADATA_ENRICHED")
        rejects { r.add("Another", "", "", "synthetic.epub") }
        r.match(enriched, "0306406152")
        r.match(r.books.value.single(), "")
        assertEquals("", r.books.value.single().isbn)
        audit(r, "EDITION_CONFIRMED")
        rejects { r.editMetadata(enriched, "Stale", "", "", "renamed.epub") }
        val other = r.add("Other", "", "", "other.epub")
        val current = r.books.value.first { it.id == enriched.id }
        rejects { r.editMetadata(current, "Title", "", "", other.filename) }
        rejects { r.editMetadata(current, " ", "", "", "renamed.epub") }
        rejects { r.editMetadata(current, "Title", "", "123", "renamed.epub") }
        rejects { r.editMetadata(current, "Title", "", "", "../renamed.epub") }
        r.editMetadata(current, "Corrected", "Author", "0306406152", "renamed.epub")
        assertEquals(1, r.observationCount()); audit(r, "METADATA_CORRECTED")
    }

    @Test fun repeatedOldPayloadStillUpdatesLatestReceiptSnapshot() = fixture { r, _ ->
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 1000)
        r.observe("synthetic.epub.po", "1*2@3#4:20%", 2000)
        val second = r.books.value.single()
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 3000)
        val third = r.books.value.single()
        assertEquals("10", third.percentage)
        assertEquals("1970-01-01T00:00:03Z", third.lastReceivedAt)
        assertEquals(second.version + 1, third.version)
        assertEquals(2, r.observationCount())
        assertEquals(ReadingStatus.UNSTARTED, third.status); assertNull(third.startedOn)
    }

    @Test fun correctingToReadingProposesReviewAndPreservesExistingDecision() = fixture { r, _ ->
        val a = r.add("A", "", "", "a.epub")
        r.start(a, "2026-01-01")
        val b = r.add("B", "", "", "b.epub")
        r.correct(b, ReadingStatus.READING, "2026-01-02", null)
        assertEquals(ReadingStatus.REVIEW, r.books.value.first { it.id == a.id }.status)
        r.readableDatabase.rawQuery("SELECT status FROM decisions ORDER BY id", null).use {
            val statuses = mutableListOf<String>(); while (it.moveToNext()) statuses.add(it.getString(0))
            assertEquals(listOf("START_CONFIRMED", "REVIEW_PROPOSED", "CORRECTION_CONFIRMED"), statuses)
        }
    }

    @Test fun migratesVersionOneWithoutReplacingRowsAndAddsNullableAuditStates() {
        val name = "migration-${UUID.randomUUID()}.db"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                db.execSQL("CREATE TABLE books (id INTEGER PRIMARY KEY,title TEXT NOT NULL,author TEXT NOT NULL,isbn TEXT NOT NULL,filename TEXT NOT NULL UNIQUE,status TEXT NOT NULL,started_on TEXT,last_started_on TEXT,stopped_on TEXT,completed_on TEXT,percentage TEXT,last_received_at TEXT,version INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE observations (id INTEGER PRIMARY KEY,book_id INTEGER NOT NULL REFERENCES books(id),digest TEXT NOT NULL,received_at TEXT NOT NULL,file_id TEXT,locator TEXT,percentage TEXT,parse_error TEXT,UNIQUE(book_id,digest))")
                db.execSQL("CREATE TABLE decisions (id INTEGER PRIMARY KEY,book_id INTEGER NOT NULL REFERENCES books(id),recorded_at TEXT NOT NULL,status TEXT NOT NULL,confirmed_date TEXT)")
                db.execSQL("INSERT INTO books VALUES (7,'Synthetic','Author','','synthetic.epub','COMPLETED','2026-01-01','2026-01-01','2026-01-10','2026-01-10','100','2026-01-10T00:00:00Z',5)")
                db.execSQL("INSERT INTO observations VALUES (11,7,'digest','2026-01-10T00:00:00Z','opaque','locator','100',NULL)")
                db.execSQL("INSERT INTO decisions VALUES (13,7,'2026-01-10T00:00:00Z','COMPLETED','2026-01-10')")
                db.version = 1
            }
            ReadingRepository(context, name).use { r ->
                assertEquals(3, r.readableDatabase.version)
                assertNull(r.books.value.single().seriesTitle)
                assertNull(r.books.value.single().seriesNumber)
                assertEquals(7L, r.books.value.single().id); assertEquals(1, r.observationCount())
                r.readableDatabase.rawQuery("SELECT before_state,after_state FROM decisions WHERE id=13", null).use {
                    assertTrue(it.moveToFirst()); assertTrue(it.isNull(0)); assertTrue(it.isNull(1))
                }
                r.correct(r.books.value.single(), ReadingStatus.COMPLETED, "2026-01-01", "2026-01-09")
                val states = audit(r, "CORRECTION_CONFIRMED")
                assertEquals(5L, states.first.getLong("version")); assertEquals(6L, states.second.getLong("version"))
                assertEquals("2026-01-10", states.first.getString("completed_on"))
            }
        } finally { context.deleteDatabase(name) }
    }
}
