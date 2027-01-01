// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.InvocationTargetException

@RunWith(AndroidJUnit4::class)
class LibraryBackupPreflightTest {
    private val empty = """{"format":"MoonToShelf-library-backup","formatVersion":1,"schemaVersion":3,"books":[],"observations":[],"decisions":[]}"""
    private fun book(): JSONObject = JSONObject().apply {
        put("id", 1); put("title", "Synthetic"); put("author", "Author"); put("isbn", "")
        put("filename", "synthetic.epub"); put("status", "UNSTARTED"); put("version", 1)
        listOf("started_on", "last_started_on", "stopped_on", "completed_on", "percentage",
            "last_received_at", "series_title", "series_number").forEach { put(it, JSONObject.NULL) }
    }
    private fun backup(row: JSONObject) = JSONObject(empty).apply { getJSONArray("books").put(row) }.toString()
    // Exercise the existing lexical preflight directly: rejection must happen before
    // the whole-document JSONTokener decoder, not merely during later row checks.
    private fun preflight(content: String) {
        val type = Class.forName("za.co.raithlin.moontoshelf.LibraryBackup\$Grammar")
        val parser = type.getDeclaredConstructor(String::class.java).apply { isAccessible = true }.newInstance(content)
        try { type.getDeclaredMethod("check").apply { isAccessible = true }.invoke(parser) }
        catch (failure: InvocationTargetException) { throw failure.targetException }
    }
    @Test fun preflightRejectsWrongShapesAndUnknownFieldsBeforeDecoding() {
        listOf(empty.replace("\"books\":[]", "\"books\":[null]"),
            empty.replace("\"books\":[]", "\"books\":{}"),
            empty.replace("\"books\":[]", "\"books\":[],\"extra\":[]"),
            backup(book().put("title", org.json.JSONArray())),
            backup(book().put("extra", "unexpected")),
            backup(book().put("id", "1")),
            backup(book().put("id", 1.5)),
            backup(book().put("title", true)),
            backup(book().put("author", JSONObject.NULL)),
            backup(book()).replace("\"title\":\"Synthetic\"", "\"title\":\"Synthetic\",\"title\":\"Duplicate\""),
            backup(book().put("title", "x".repeat(501))),
            backup(book().put("percentage", "€".repeat(1366)))) .forEach {
            assertThrows(IllegalArgumentException::class.java) { preflight(it) }
        }
    }
    @Test fun preflightRejectsExcessRowsBeforeReadingTheirContents() {
        val row = """{"id":1,"book_id":1,"recorded_at":"","status":"","confirmed_date":null,"before_state":null,"after_state":null}"""
        val rows = List(100_000) { row }.joinToString(",")
        preflight(empty.replace("\"decisions\":[]", "\"decisions\":[$rows]"))
        assertThrows(IllegalArgumentException::class.java) {
            preflight(empty.replace("\"decisions\":[]", "\"decisions\":[$rows,$row]"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            preflight(backup(book()).replace("\"decisions\":[]", "\"decisions\":[$rows]"))
        }
    }
    @Test fun maximumVersionIsNotRestorableButSqliteRowIdsRemainCompatible() {
        assertEquals(1, LibraryBackup.validate(backup(book())).getValue("books").size)
        assertEquals(Long.MAX_VALUE, LibraryBackup.validate(backup(book().put("id", Long.MAX_VALUE)))
            .getValue("books").single().getAsLong("id"))
        assertThrows(IllegalArgumentException::class.java) {
            LibraryBackup.validate(backup(book().put("version", Long.MAX_VALUE)))
        }
    }
    @Test fun validEscapedStringsAndEmptyLibraryStillPassPreflight() {
        preflight(empty)
        preflight(backup(book().put("title", "Escaped \\" + "\n€")))
        assertTrue(LibraryBackup.validate(empty).values.all { it.isEmpty() })
    }
    @Test fun nestedAuditObjectsKeepTheirGenericContractAndStrictGrammar() {
        val decision = JSONObject().apply {
            put("id", 1); put("book_id", 1); put("recorded_at", "2026-01-01T00:00:00Z")
            put("status", "METADATA_CORRECTED"); put("confirmed_date", JSONObject.NULL)
            put("before_state", JSONObject.NULL)
            put("after_state", """{"custom":{"items":[null,true,1,"text"]}}""")
        }
        fun content() = JSONObject(backup(book())).apply { getJSONArray("decisions").put(decision) }.toString()
        assertEquals(1, LibraryBackup.validate(content()).getValue("decisions").size)
        listOf("""{"nested":{"key":1,"key":2}}""", "{\"nested\":".repeat(34) + "null" + "}".repeat(34)).forEach {
            decision.put("after_state", it)
            assertThrows(IllegalArgumentException::class.java) { LibraryBackup.validate(content()) }
        }
    }
}
