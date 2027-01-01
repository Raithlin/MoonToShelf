// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import za.co.raithlin.moontoshelf.core.Isbn
import za.co.raithlin.moontoshelf.core.ReadingStatus
import java.time.Instant
import java.time.LocalDate

/** Library rows only: no settings, credentials, book files or raw position payloads. */
internal object LibraryBackup {
    const val MAX_BYTES = 16 * 1024 * 1024
    private const val MAX_ROWS = 100_000
    private val columns = linkedMapOf(
        "books" to listOf("id", "title", "author", "isbn", "filename", "status", "started_on",
            "last_started_on", "stopped_on", "completed_on", "percentage", "last_received_at", "version", "series_title", "series_number"),
        "observations" to listOf("id", "book_id", "digest", "received_at", "file_id", "locator", "percentage", "parse_error"),
        "decisions" to listOf("id", "book_id", "recorded_at", "status", "confirmed_date", "before_state", "after_state")
    )
    private val statuses = ReadingStatus.entries.map { it.name }.toSet()
    private val decisionStatuses = statuses + setOf("METADATA_CORRECTED", "METADATA_ENRICHED",
        "FILENAME_HINTS_APPLIED", "METADATA_ADDED", "CORRECTION_CONFIRMED", "REVIEW_PROPOSED",
        "START_CONFIRMED", "EDITION_CONFIRMED")
    private val required = setOf("id", "book_id", "title", "author", "isbn", "filename", "status",
        "version", "digest", "received_at", "recorded_at")
    private val integerColumns = setOf("id", "book_id", "version")

    fun export(db: SQLiteDatabase): String {
        val root = JSONObject().put("format", "MoonToShelf-library-backup")
            .put("formatVersion", 1).put("schemaVersion", 3)
        var count = 0
        var bytes = root.toString().toByteArray(Charsets.UTF_8).size
        columns.forEach { (table, fields) ->
            val rows = JSONArray()
            db.query(table, fields.toTypedArray(), null, null, null, null, "id").use { cursor ->
                while (cursor.moveToNext()) {
                    require(++count <= MAX_ROWS) { "Library backup has too many rows" }
                    val row = JSONObject()
                    fields.forEachIndexed { index, field ->
                        row.put(field, if (cursor.isNull(index)) JSONObject.NULL else if (field in integerColumns)
                            cursor.getLong(index) else cursor.getString(index))
                    }
                    bytes += row.toString().toByteArray(Charsets.UTF_8).size + 1
                    require(bytes <= MAX_BYTES) { "Library backup exceeds 16 MiB" }
                    rows.put(row)
                }
            }
            root.put(table, rows)
        }
        val result = root.toString()
        // Validate our own output too: never create a backup that cannot be restored.
        validate(result)
        return result
    }

    fun validate(content: String): Map<String, List<ContentValues>> {
        require(content.length <= MAX_BYTES && content.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Library backup exceeds 16 MiB" }
        try {
            val root = strictObject(content)
            keys(root, setOf("format", "formatVersion", "schemaVersion") + columns.keys)
            require(root.get("format") == "MoonToShelf-library-backup") { "Unsupported library backup format" }
            require(integer(root.get("formatVersion")) == 1L && integer(root.get("schemaVersion")) == 3L) { "Unsupported library backup version" }
            var count = 0
            val ids = mutableMapOf<String, Set<Long>>()
            val filenames = mutableSetOf<String>()
            val digests = mutableSetOf<Pair<Long, String>>()
            val result = linkedMapOf<String, List<ContentValues>>()
            columns.forEach { (table, fields) ->
                val array = root.get(table)
                require(array is JSONArray) { "Expected library table array" }
                count += array.length()
                require(count <= MAX_ROWS) { "Library backup has too many rows" }
                val tableIds = mutableSetOf<Long>()
                val rows = ArrayList<ContentValues>(array.length())
                for (index in 0 until array.length()) {
                    val row = array.get(index)
                    require(row is JSONObject) { "Expected library row object" }
                    keys(row, fields.toSet())
                    val values = ContentValues()
                    fields.forEach { field ->
                        val value = row.get(field)
                        if (value === JSONObject.NULL) {
                            require(field !in required) { "Null required library field" }
                            values.putNull(field)
                        } else if (field in integerColumns) {
                            val number = integer(value)
                            require(number > 0 && (field != "version" || number < Long.MAX_VALUE)) {
                                "Library IDs must be positive and versions incrementable"
                            }
                            values.put(field, number)
                        } else {
                            require(value is String) { "Expected library text field" }
                            val limit = if (field in setOf("before_state", "after_state")) 16 * 1024 else
                                if (field in setOf("title", "author", "filename", "isbn", "series_title")) 500 else 4096
                            val opaque = field in setOf("file_id", "locator", "parse_error", "percentage")
                            require(value.length <= limit && (opaque || '\u0000' !in value)) { "Invalid or oversized library text" }
                            if (opaque || field in setOf("before_state", "after_state")) {
                                require(value.toByteArray(Charsets.UTF_8).size <= limit) { "Oversized library text" }
                            }
                            values.put(field, value)
                        }
                    }
                    require(tableIds.add(values.getAsLong("id"))) { "Duplicate library row ID" }
                    fun text(field: String): String? = values.getAsString(field)
                    if (table == "books") {
                        // A received '.epub.po' legitimately creates an empty display title.
                        // Restore stored data, rather than applying manual-editor rules.
                        val filename = text("filename")!!
                        require(filename.isNotBlank() && '/' !in filename && '\\' !in filename && filenames.add(filename)) { "Invalid or duplicate filename" }
                        require(text("status") in statuses) { "Invalid reading status" }
                        Isbn.normalize(text("isbn")!!)
                        listOf("started_on", "last_started_on", "stopped_on", "completed_on").forEach { field -> text(field)?.let(::date) }
                        text("last_received_at")?.let { Instant.parse(it) }
                    } else {
                        val bookId = values.getAsLong("book_id")
                        require(bookId in ids.getValue("books")) { "Dangling library book reference" }
                        if (table == "observations") {
                            val digest = text("digest")!!
                            require(Regex("[0-9a-fA-F]{64}").matches(digest) && digests.add(bookId to digest)) { "Invalid or duplicate observation digest" }
                            Instant.parse(text("received_at")!!)
                        } else {
                            require(text("status") in decisionStatuses) { "Invalid decision status" }
                            Instant.parse(text("recorded_at")!!)
                            text("confirmed_date")?.let(::date)
                            listOf("before_state", "after_state").forEach { field -> text(field)?.let { strictObject(it, audit = true) } }
                        }
                    }
                    rows.add(values)
                }
                ids[table] = tableIds
                result[table] = rows
            }
            return result
        } catch (_: Exception) {
            // Do not expose contents, filenames or audit data through diagnostics.
            throw IllegalArgumentException("Malformed or unsupported library backup")
        }
    }

    fun restore(db: SQLiteDatabase, rows: Map<String, List<ContentValues>>) {
        columns.keys.forEach { table ->
            require(db.rawQuery("SELECT 1 FROM $table LIMIT 1", null).use { !it.moveToFirst() }) {
                "Restore requires a completely empty library"
            }
        }
        rows.forEach { (table, records) -> records.forEach { db.insertOrThrow(table, null, it) } }
    }

    private fun date(value: String) {
        require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value)) { "Invalid library date" }
        LocalDate.parse(value)
    }
    private fun integer(value: Any): Long {
        require(value is Int || value is Long) { "Expected library integer" }
        return (value as Number).toLong()
    }
    private fun keys(value: JSONObject, expected: Set<String>) {
        require(value.keys().asSequence().toSet() == expected) { "Unsupported library fields" }
    }
    private fun strictObject(content: String, audit: Boolean = false): JSONObject {
        // Android's JSONTokener is deliberately lenient. Check RFC JSON grammar,
        // duplicate keys, nesting and trailing data before using it as a decoder.
        Grammar(content).let { if (audit) it.checkAudit() else it.check() }
        val result = JSONTokener(content).nextValue()
        require(result is JSONObject) { "Expected JSON object" }
        return result
    }

    private class Grammar(private val input: String) {
        private var at = 0
        private var rows = 0
        private fun whitespace() { while (at < input.length && input[at] in " \t\r\n") at++ }
        fun check() {
            objectFields(setOf("format", "formatVersion", "schemaVersion") + columns.keys) { field ->
                when (field) {
                    in columns -> {
                        require(take('['))
                        if (!take(']')) {
                            do {
                                require(++rows <= MAX_ROWS) { "Library backup has too many rows" }
                                objectFields(columns.getValue(field).toSet()) { column -> fieldValue(column) }
                            } while (take(','))
                            require(take(']'))
                        }
                    }
                    "format" -> string(500)
                    else -> number()
                }
            }
            end()
        }
        fun checkAudit() { require(take('{')); at--; value(0); end() }
        private fun end() { whitespace(); require(at == input.length) { "Trailing JSON data" } }
        private fun objectFields(expected: Set<String>, field: (String) -> Unit) {
            require(take('{'))
            val names = mutableSetOf<String>()
            if (!take('}')) {
                do {
                    // Refuse extra keys before allocating their names or values.
                    require(names.size < expected.size)
                    val name = string(32)
                    require(name in expected && names.add(name)); require(take(':'))
                    field(name)
                } while (take(','))
                require(take('}'))
            }
            require(names == expected)
        }
        private fun number(incrementable: Boolean = false) {
            whitespace()
            val start = at
            if (at < input.length && input[at] == '-') at++
            while (at < input.length && input[at] in '0'..'9') {
                require(at - start < 20); at++
            }
            val token = input.substring(start, at)
            require(Regex("-?(?:0|[1-9][0-9]*)").matches(token))
            val number = token.toLong()
            require(number > 0 && (!incrementable || number < Long.MAX_VALUE))
        }
        private fun fieldValue(field: String) {
            whitespace()
            if (input.startsWith("null", at)) {
                require(field !in required); at += 4
            } else if (field in integerColumns) number(incrementable = field == "version")
            else {
                val limit = if (field in setOf("before_state", "after_state")) 16 * 1024 else
                    if (field in setOf("title", "author", "filename", "isbn", "series_title")) 500 else 4096
                val text = string(limit)
                val opaque = field in setOf("file_id", "locator", "parse_error", "percentage")
                require(opaque || '\u0000' !in text)
                if (opaque || field in setOf("before_state", "after_state")) {
                    require(text.toByteArray(Charsets.UTF_8).size <= limit)
                }
            }
        }
        private fun take(c: Char): Boolean {
            whitespace()
            return if (at < input.length && input[at] == c) { at++; true } else false
        }
        private fun string(limit: Int = 16 * 1024): String {
            whitespace()
            val start = at
            require(at < input.length && input[at++] == '"')
            var length = 0
            while (at < input.length) {
                val c = input[at++]
                if (c == '"') return JSONTokener(input.substring(start, at)).nextValue() as String
                require(++length <= limit) { "Oversized JSON string" }
                require(c >= ' ')
                if (c == '\\') {
                    require(at < input.length)
                    val escaped = input[at++]
                    require(escaped in "\"\\/bfnrtu")
                    if (escaped == 'u') {
                        require(at + 4 <= input.length && input.substring(at, at + 4).all { it in "0123456789abcdefABCDEF" })
                        at += 4
                    }
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }
        private fun value(depth: Int) {
            require(depth <= 32) { "JSON nesting too deep" }
            whitespace(); require(at < input.length)
            when (input[at]) {
                '{' -> {
                    at++
                    val names = mutableSetOf<String>()
                    if (!take('}')) {
                        do {
                            require(names.size < 4096) { "Too many JSON object keys" }
                            require(names.add(string())); require(take(':')); value(depth + 1)
                        } while (take(','))
                        require(take('}'))
                    }
                }
                '[' -> {
                    at++
                    if (!take(']')) {
                        do { value(depth + 1) } while (take(','))
                        require(take(']'))
                    }
                }
                '"' -> { string() }
                else -> {
                    val start = at
                    while (at < input.length && input[at] !in " \t\r\n,]}:") at++
                    val token = input.substring(start, at)
                    require(token in setOf("true", "false", "null") ||
                        Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?").matches(token))
                }
            }
        }
    }
}
