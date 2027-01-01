// SPDX-License-Identifier: GPL-3.0-or-later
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
class FirstReceiptPersistenceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun fixture(test: (ReadingRepository, String) -> Unit) {
        val name = "first-receipt-${UUID.randomUUID()}.db"
        try { ReadingRepository(context, name).use { test(it, name) } }
        finally { context.deleteDatabase(name) }
    }

    @Test fun firstReceiptIsStableAcrossLatestUploadsAndDuplicates() = fixture { r, name ->
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 1000)
        val first = r.books.value.single()
        assertEquals("1970-01-01T00:00:01Z", first.firstReceivedAt)
        assertEquals(first.firstReceivedAt, first.lastReceivedAt)
        r.observe("synthetic.epub.po", "1*2@3#4:100%", 2000)
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 3000)
        val latest = r.books.value.single()
        assertEquals(first.copy(percentage = "10", lastReceivedAt = "1970-01-01T00:00:03Z", version = first.version + 2), latest)
        assertEquals(2, r.observationCount())
        assertEquals(ReadingStatus.UNSTARTED, latest.status)
        assertNull(latest.startedOn); assertNull(latest.lastStartedOn)
        assertNull(latest.stoppedOn); assertNull(latest.completedOn)
        ReadingRepository(context, name).use { assertEquals(latest, it.books.value.single()) }
    }

    @Test fun clockRollbackUsesInsertionOrderPerBookNotMinimumTimestamp() = fixture { r, name ->
        r.observe("other.epub.po", "1*2@3#4:10%", 500)
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 3000)
        r.observe("synthetic.epub.po", "1*2@3#4:20%", 1000)
        val book = r.books.value.single { it.filename == "synthetic.epub" }
        assertEquals("1970-01-01T00:00:03Z", book.firstReceivedAt)
        assertEquals("1970-01-01T00:00:01Z", book.lastReceivedAt)
        ReadingRepository(context, name).use { assertEquals(book, it.books.value.single { b -> b.id == book.id }) }
    }

    @Test fun manualBookHasNoReceiptUntilUploadAndExplicitChangesPreserveIt() = fixture { r, _ ->
        val manual = r.add("Synthetic", "Author", "0306406152", "synthetic.epub")
        assertNull(manual.firstReceivedAt); assertNull(manual.lastReceivedAt)
        r.observe("synthetic.epub.po", "1*2@3#4:100%", 1000)
        val received = r.books.value.single()
        assertEquals(manual.copy(percentage = "100", lastReceivedAt = "1970-01-01T00:00:01Z",
            firstReceivedAt = "1970-01-01T00:00:01Z", version = manual.version + 1), received)
        r.editMetadata(received, "Edited", received.author, received.isbn, received.filename)
        val edited = r.books.value.single()
        assertEquals(received.copy(title = "Edited", version = received.version + 1), edited)
        r.readableDatabase.rawQuery("SELECT before_state,after_state FROM decisions WHERE status='METADATA_CORRECTED'", null).use {
            assertTrue(it.moveToFirst())
            for (column in 0..1) assertEquals(received.firstReceivedAt,
                JSONObject(it.getString(column)).getString("first_received_at"))
        }
        r.start(edited, "2026-01-01")
        val started = r.books.value.single()
        assertEquals(edited.copy(status = ReadingStatus.READING, startedOn = "2026-01-01",
            lastStartedOn = "2026-01-01", version = edited.version + 1), started)
        r.correct(started, ReadingStatus.UNSTARTED, null, null)
        assertEquals(started.copy(status = ReadingStatus.UNSTARTED, startedOn = null,
            lastStartedOn = null, version = started.version + 1), r.books.value.single())
    }

    @Test fun existingVersionThreeRowsProjectRetainedObservationsWithoutSchemaChanges() = fixture { r, name ->
        val manual = r.add("Existing", "", "", "existing.epub")
        r.writableDatabase.execSQL("INSERT INTO observations (id,book_id,digest,received_at) VALUES (11,?,'first','2026-12-02T00:00:00Z')", arrayOf(manual.id))
        r.writableDatabase.execSQL("INSERT INTO observations (id,book_id,digest,received_at) VALUES (12,?,'later','2026-12-01T00:00:00Z')", arrayOf(manual.id))
        ReadingRepository(context, name).use { reopened ->
            assertEquals(3, reopened.readableDatabase.version)
            assertEquals(manual.copy(firstReceivedAt = "2026-12-02T00:00:00Z"), reopened.books.value.single())
            reopened.readableDatabase.rawQuery("PRAGMA table_info(books)", null).use { columns ->
                while (columns.moveToNext()) assertNotEquals("first_received_at", columns.getString(columns.getColumnIndexOrThrow("name")))
            }
        }
    }
}
