// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LibraryBackupPersistenceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun fixture(test: (ReadingRepository, ReadingRepository) -> Unit) {
        val names = List(2) { "backup-${UUID.randomUUID()}.db" }
        try { ReadingRepository(context, names[0]).use { source ->
            ReadingRepository(context, names[1]).use { target -> test(source, target) }
        } } finally { names.forEach { context.deleteDatabase(it) } }
    }
    private fun seed(r: ReadingRepository) {
        r.add("Synthetic", "Author", "0306406152", "synthetic.epub")
        r.observe("synthetic.epub.po", "1*2@3#4:10%", 3000)
        r.observe("synthetic.epub.po", "unsupported synthetic position", 1000)
        val b = r.books.value.single()
        r.editMetadata(b, "Edited", b.author, b.isbn, b.filename, "Series", "2.5")
        r.start(r.books.value.single(), "2026-01-01")
        r.writableDatabase.execSQL("UPDATE books SET isbn='0-306-40615-2'")
    }
    @Test fun roundTripPreservesEveryStoredColumnAndDerivedFirstReceipt() = fixture { source, target ->
        seed(source)
        val content = source.libraryBackup()
        target.restoreLibraryBackup(content)
        assertEquals(content, target.libraryBackup())
        assertEquals("1970-01-01T00:00:03Z", target.books.value.single().firstReceivedAt)
        assertEquals("0-306-40615-2", target.books.value.single().isbn)
        assertEquals("Series", target.books.value.single().seriesTitle)
        assertEquals(3, target.readableDatabase.version)
        ReadingRepository(context, java.io.File(target.readableDatabase.path).name).use { reopened ->
            assertEquals(content, reopened.libraryBackup())
            assertEquals(target.books.value, reopened.books.value)
        }
        assertEquals(setOf("format", "formatVersion", "schemaVersion", "books", "observations", "decisions"),
            JSONObject(content).keys().asSequence().toSet())
    }
    @Test fun nonemptyRestoreRefusesWithoutChangingAnyRows() = fixture { source, target ->
        seed(source); seed(target)
        val before = target.libraryBackup()
        assertThrows(IllegalArgumentException::class.java) { target.restoreLibraryBackup(source.libraryBackup()) }
        assertEquals(before, target.libraryBackup())
    }
    @Test fun orphanHistoryAlsoMakesLibraryNonempty() = fixture { source, target ->
        seed(source)
        val db = target.writableDatabase
        db.setForeignKeyConstraintsEnabled(false)
        db.execSQL("INSERT INTO observations(id,book_id,digest,received_at) VALUES(9,99,?,?)",
            arrayOf("a".repeat(64), "2026-01-01T00:00:00Z"))
        db.execSQL("INSERT INTO decisions(id,book_id,recorded_at,status) VALUES(8,99,?,'READING')",
            arrayOf("2026-01-01T00:00:00Z"))
        repeat(2) { attempt ->
            assertThrows(IllegalArgumentException::class.java) { target.restoreLibraryBackup(source.libraryBackup()) }
            assertTrue(target.books.value.isEmpty())
            db.rawQuery("SELECT id,book_id FROM decisions", null).use {
                assertTrue(it.moveToFirst()); assertEquals(8L, it.getLong(0)); assertEquals(99L, it.getLong(1))
                assertFalse(it.moveToNext())
            }
            if (attempt == 0) {
                assertEquals(1, target.observationCount())
                db.delete("observations", null, null)
            }
        }
    }
    @Test fun receivedEmptyTitleAndOpaqueFieldsRoundTripWithoutNormalisation() = fixture { source, target ->
        source.observe(".epub.po", "000123*2@3#4:10%", 1000)
        assertEquals("", source.books.value.single().title)
        source.writableDatabase.execSQL("UPDATE observations SET file_id=?, locator=?",
            arrayOf("000123".repeat(600), "  opaque\\locator\u0000  "))
        val content = source.libraryBackup()
        target.restoreLibraryBackup(content)
        assertEquals(content, target.libraryBackup())
        assertEquals(source.books.value, target.books.value)
    }
    @Test fun databaseFailureRollsBackEveryInsertedTable() = fixture { source, target ->
        seed(source)
        target.writableDatabase.execSQL("""CREATE TRIGGER reject_restore BEFORE INSERT ON decisions
            BEGIN SELECT RAISE(ABORT, 'Synthetic restore failure'); END""")
        val empty = target.libraryBackup()
        assertThrows(android.database.sqlite.SQLiteException::class.java) {
            target.restoreLibraryBackup(source.libraryBackup())
        }
        assertEquals(empty, target.libraryBackup())
        assertTrue(target.books.value.isEmpty())
    }
    @Test fun totalRowsAndUtf8BytesAreBounded() = fixture { source, target ->
        val tooMany = JSONObject(source.libraryBackup()).put("observations", org.json.JSONArray().apply {
            repeat(100_001) { put(JSONObject.NULL) }
        }).toString()
        val empty = target.libraryBackup()
        listOf(tooMany, "€".repeat(16 * 1024 * 1024 / 3 + 1)).forEach {
            assertThrows(IllegalArgumentException::class.java) { target.restoreLibraryBackup(it) }
            assertEquals(empty, target.libraryBackup())
        }
    }
    @Test fun malformedInputsLeaveAllTablesEmpty() = fixture { source, target ->
        seed(source)
        val valid = source.libraryBackup()
        val mutations = listOf<(JSONObject) -> Unit>(
            { it.put("formatVersion", 2) }, { it.put("schemaVersion", 4) },
            { it.put("credential", "forbidden") },
            { it.getJSONArray("books").getJSONObject(0).put("id", "1") },
            { it.getJSONArray("books").getJSONObject(0).put("id", java.math.BigInteger("9223372036854775808")) },
            { it.getJSONArray("books").getJSONObject(0).put("title", JSONObject.NULL) },
            { it.getJSONArray("books").put(it.getJSONArray("books").getJSONObject(0)) },
            { it.getJSONArray("books").getJSONObject(0).put("version", 0) },
            { it.getJSONArray("books").getJSONObject(0).put("status", "UNKNOWN") },
            { it.getJSONArray("books").getJSONObject(0).put("filename", "../bad") },
            { it.getJSONArray("books").getJSONObject(0).put("started_on", "2026-02-30") },
            { it.getJSONArray("books").getJSONObject(0).put("isbn", "123") },
            { it.getJSONArray("observations").getJSONObject(0).put("book_id", 999) },
            { it.getJSONArray("observations").getJSONObject(0).put("digest", "bad") },
            { it.getJSONArray("observations").getJSONObject(0).put("received_at", "yesterday") },
            { it.getJSONArray("observations").put(it.getJSONArray("observations").getJSONObject(0)) },
            { it.getJSONArray("decisions").getJSONObject(0).put("status", "UNKNOWN") },
            { it.getJSONArray("decisions").getJSONObject(0).put("before_state", "not json") },
            { it.getJSONArray("books").getJSONObject(0).put("title", "x".repeat(501)) }
        )
        val empty = target.libraryBackup()
        val invalid = mutations.map { change -> JSONObject(valid).also(change).toString() } +
            listOf(valid + " {}", valid.dropLast(1), " ".repeat(16 * 1024 * 1024 + 1),
                valid.replace("\"formatVersion\":1", "\"formatVersion\":1,\"formatVersion\":1"),
                valid.replace("\"formatVersion\":1", "\"formatVersion\":1.0"))
        invalid.forEach { content ->
            assertThrows(IllegalArgumentException::class.java) { target.restoreLibraryBackup(content) }
            assertEquals(empty, target.libraryBackup())
            assertTrue(target.books.value.isEmpty())
        }
    }
}
