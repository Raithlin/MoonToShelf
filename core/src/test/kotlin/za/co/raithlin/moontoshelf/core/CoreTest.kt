// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private val today = LocalDate.of(2026, 12, 31)
    private fun book(id: Long = 1, status: ReadingStatus = ReadingStatus.UNSTARTED) =
        Book(id, "Book", filename = "book.epub", status = status)

    private fun rejects(block: () -> Unit) {
        assertThrows(IllegalArgumentException::class.java) { block() }
    }

    @Test fun positionsAreObservationsOnly() {
        for (percent in listOf("0", "100", "23.45")) {
            val p = PositionParser.parse("00099999999999999999999999*12@3#4:$percent%")
            assertEquals("00099999999999999999999999", p.fileId)
            assertEquals("12@3#4", p.locator)
            assertEquals(BigDecimal(percent), p.percentage)
        }
        assertEquals(ReadingStatus.UNSTARTED, book().status)
    }

    @Test fun parserRejectsMalformedAndOversizedPayloadsWithoutEcho() {
        for (payload in listOf("1*2@3#4:-1%", "1*2@3#4:101%", "1*2@3#4:NaN%",
            "1*2@3#4:1e1%", "1*2@3#4:.5%", "1*2@3#4:1.%", "1*2@3#4:10%\n",
            "x*2@3#4:10%", "1*2@3#4:10%secret", "1".repeat(4097), "\uD800")) {
            val e = assertThrows(IllegalArgumentException::class.java) { PositionParser.parse(payload) }
            assertEquals("Unsupported Moon+ position payload", e.message)
        }
        assertEquals(4096, ("1".repeat(4085) + "*2@3#4:100%").toByteArray().size)
        PositionParser.parse("1".repeat(4085) + "*2@3#4:100%")
        rejects { PositionParser.parse("1".repeat(4086) + "*2@3#4:100%") }
    }

    @Test fun isbnChecksumsAndCanonicalEquivalence() {
        assertNull(Isbn.normalize("  "))
        assertEquals("0306406152", Isbn.normalize("0-306-40615-2"))
        assertEquals("9780306406157", Isbn.canonical("0306406152"))
        assertEquals(Isbn.canonical("0306406152"), Isbn.canonical("9780306406157"))
        assertEquals("080442957X", Isbn.normalize("0 8044 2957 x"))
        for (bad in listOf("0306406153", "9780306406158", "123", "ISBN 0306406152", "1234567890128")) {
            rejects { Isbn.normalize(bad) }
        }
    }

    @Test fun startResumeAndConfirmedDatesAreExplicit() {
        val started = ReadingRules.start(book(), "2026-12-01", today)
        assertEquals(2L, started.version)
        assertEquals(ReadingStatus.READING, started.status)
        assertEquals("2026-12-01", started.startedOn)
        val paused = ReadingRules.confirm(started, ReadingStatus.PAUSED, "2026-12-05", today)
        val resumed = ReadingRules.start(paused, "2026-12-10", today)
        assertEquals("2026-12-01", resumed.startedOn)
        assertEquals("2026-12-10", resumed.lastStartedOn)
        assertNull(resumed.stoppedOn)
        assertEquals(4L, resumed.version)
        rejects { ReadingRules.confirm(resumed, ReadingStatus.COMPLETED, "2026-12-09", today) }
        rejects { ReadingRules.start(paused, "2026-12-04", today) }
        val done = ReadingRules.confirm(resumed, ReadingStatus.COMPLETED, "2026-12-11", today)
        assertEquals("2026-12-11", done.completedOn)
        assertEquals("2026-12-11", done.stoppedOn)
        assertEquals(5L, done.version)
    }

    @Test fun rejectsInvalidTransitionsAndDates() {
        for (date in listOf("2026-2-01", "2026-02-30", "2027-01-01", "2026-12-01Z")) {
            rejects { ReadingRules.start(book(), date, today) }
        }
        rejects { ReadingRules.start(book(status = ReadingStatus.READING), "2026-12-01", today) }
        rejects { ReadingRules.confirm(book(), ReadingStatus.COMPLETED, "2026-12-01", today) }
        val review = book(status = ReadingStatus.REVIEW).copy(startedOn = "2026-12-01", lastStartedOn = "2026-12-01")
        rejects { ReadingRules.confirm(review, ReadingStatus.COMPLETED, null, today) }
        rejects { ReadingRules.confirm(review, ReadingStatus.UNSTARTED, null, today) }
        val reading = ReadingRules.confirm(review, ReadingStatus.READING, "unused", today)
        assertEquals(ReadingStatus.READING, reading.status)
        assertNull(reading.stoppedOn)
        assertEquals(2L, reading.version)
        assertEquals("2026-12-01", reading.lastStartedOn)
    }

    @Test fun mutationsIncrementVersionsWithoutChangingObservations() {
        val original = book().copy(version = 41, percentage = "100", lastReceivedAt = "2026-12-30T12:00:00Z")
        val started = ReadingRules.start(original, "2026-12-01", today)
        assertEquals(42L, started.version)
        assertEquals("100", started.percentage)
        assertEquals(original.lastReceivedAt, started.lastReceivedAt)
        assertEquals(ReadingStatus.UNSTARTED, original.status)
        assertEquals(41L, original.version)
        val dnf = ReadingRules.confirm(started, ReadingStatus.DNF, "2026-12-02", today)
        assertNull(dnf.completedOn)
        assertEquals("2026-12-02", dnf.stoppedOn)
        rejects { ReadingRules.start(original.copy(version = Long.MAX_VALUE), "2026-12-01", today) }
    }

    @Test fun goodreadsIncludesOnlyUnambiguousValidEligibleBooks() {
        val good = book().copy(isbn = "0-306-40615-2", status = ReadingStatus.COMPLETED, completedOn = "2026-12-01")
        assertEquals("Title,Author,ISBN,Shelves,Date Read\r\nBook,,0306406152,read,2026/12/01\r\n", CsvExports.goodreads(listOf(good)))
        val duplicate = good.copy(id = 2, isbn = "9780306406157", status = ReadingStatus.PAUSED)
        assertEquals("Title,Author,ISBN,Shelves,Date Read\r\n", CsvExports.goodreads(listOf(good, duplicate)))
        for (status in listOf(ReadingStatus.UNSTARTED, ReadingStatus.REVIEW, ReadingStatus.PAUSED, ReadingStatus.DNF)) {
            assertEquals(1, CsvExports.goodreads(listOf(good.copy(status = status))).split("\r\n").size - 1)
        }
        for (isbn in listOf("", "invalid")) assertFalse(CsvExports.goodreads(listOf(good.copy(isbn = isbn))).contains("Book"))
        assertFalse(CsvExports.goodreads(listOf(good.copy(completedOn = null))).contains("Book"))
        assertTrue(CsvExports.goodreads(listOf(good.copy(status = ReadingStatus.READING))).contains("currently-reading,"))
    }

    @Test fun csvEscapesFormulaeQuotesCommasAndNewlines() {
        val b = book().copy(title = "  =SUM(1,2)", author = "A \"quote\"\nnext", isbn = "0306406152", status = ReadingStatus.READING)
        assertTrue(CsvExports.goodreads(listOf(b)).contains("\"'  =SUM(1,2)\",\"A \"\"quote\"\"\nnext\""))
        val log = CsvExports.readingLog(listOf(b.copy(lastReceivedAt = "2026-12-30T12:00:00Z", percentage = "100")))
        assertTrue(log.contains("Last Received At (receipt time, not reading time)"))
        assertTrue(log.contains("2026-12-30T12:00:00Z,100"))
        assertTrue(CsvExports.readingLog(ReadingStatus.entries.mapIndexed { i, status -> book(i.toLong(), status) }).contains("DNF"))
    }
}
