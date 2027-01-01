// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.time.LocalDate

object CsvExports {
    private fun cell(value: String): String {
        // Spreadsheet formula detection must also consider leading whitespace.
        val first = value.trimStart().firstOrNull()
        val safe = if (first in listOf('=', '+', '-', '@') || value.startsWith('\t') ||
            value.startsWith('\r') || value.startsWith('\n')) "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else safe
    }

    private fun csv(rows: List<List<String>>): String =
        rows.joinToString(separator = "\r\n", postfix = "\r\n") { row -> row.joinToString(",") { cell(it) } }

    private fun validIsbn(value: String): String? = try { Isbn.normalize(value) } catch (_: IllegalArgumentException) { null }

    fun goodreads(books: List<Book>): String {
        val normalized = books.map { validIsbn(it.isbn) }
        val canonical = normalized.map { it?.let(Isbn::canonical) }
        // Count every copy, even copies whose status is not eligible for export.
        val counts = canonical.filterNotNull().groupingBy { it }.eachCount()
        val rows = mutableListOf(listOf("Title", "Author", "ISBN", "Shelves", "Date Read"))
        books.forEachIndexed { index, book ->
            val isbn = normalized[index] ?: return@forEachIndexed
            val key = canonical[index] ?: return@forEachIndexed
            if (counts[key] != 1) return@forEachIndexed
            val shelf: String
            val date: String
            when (book.status) {
                ReadingStatus.READING -> { shelf = "currently-reading"; date = "" }
                ReadingStatus.COMPLETED -> {
                    val confirmed = book.completedOn ?: return@forEachIndexed
                    try { ReadingRules.checkedDate(confirmed, LocalDate.now()) } catch (_: IllegalArgumentException) {
                        return@forEachIndexed
                    }
                    shelf = "read"
                    date = confirmed.replace('-', '/')
                }
                else -> return@forEachIndexed
            }
            rows.add(listOf(book.title, book.author, isbn, shelf, date))
        }
        return csv(rows)
    }

    fun readingLog(books: List<Book>): String {
        val rows = mutableListOf(listOf(
            "ID", "Title", "Author", "ISBN", "Filename", "Status", "Started On", "Last Started On",
            "Stopped On", "Completed On", "Last Received At (receipt time, not reading time)", "Percentage", "Version", "Series", "Series Number",
        ))
        books.forEach { book ->
            rows.add(listOf(
                book.id.toString(), book.title, book.author, book.isbn, book.filename, book.status.name,
                book.startedOn.orEmpty(), book.lastStartedOn.orEmpty(), book.stoppedOn.orEmpty(),
                book.completedOn.orEmpty(), book.lastReceivedAt.orEmpty(), book.percentage.orEmpty(), book.version.toString(),
                book.seriesTitle.orEmpty(), book.seriesNumber.orEmpty(),
            ))
        }
        return csv(rows)
    }
}
