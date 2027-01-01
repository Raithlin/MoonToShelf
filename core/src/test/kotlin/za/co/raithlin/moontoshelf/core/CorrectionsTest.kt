// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CorrectionsTest {
    private val today = LocalDate.of(2026, 12, 31)
    private val done = Book(1, "Synthetic", filename = "synthetic.epub", status = ReadingStatus.COMPLETED,
        startedOn = "2026-12-01", lastStartedOn = "2026-12-01", stoppedOn = "2026-12-20", completedOn = "2026-12-20",
        percentage = "100", lastReceivedAt = "2026-12-21T00:00:00Z", version = 8)

    private fun correct(book: Book, status: ReadingStatus, start: String?, end: String?): Book =
        ReadingRules.correct(book, status, start, end, today)

    @Test fun correctsCompletedDateAndFirstStartTogetherWithoutChangingObservations() {
        val fixed = correct(done, ReadingStatus.COMPLETED, "2026-12-02", "2026-12-19")
        assertEquals("2026-12-02", fixed.lastStartedOn)
        assertEquals("2026-12-19", fixed.completedOn)
        assertEquals(9L, fixed.version)
        assertEquals(done.percentage, fixed.percentage)
        assertEquals(done.lastReceivedAt, fixed.lastReceivedAt)
        assertEquals("2026-12-20", done.completedOn)
    }
    @Test fun correctsWrongStatusAndClearsCurrentDatesWhenUnstarted() {
        val reading = correct(done, ReadingStatus.READING, done.startedOn, null)
        assertNull(reading.completedOn); assertNull(reading.stoppedOn)
        val reset = correct(done, ReadingStatus.UNSTARTED, null, null)
        assertNull(reset.startedOn); assertNull(reset.lastStartedOn); assertNull(reset.stoppedOn); assertNull(reset.completedOn)
        for (status in listOf(ReadingStatus.PAUSED, ReadingStatus.DNF)) {
            val fixed = correct(done, status, done.startedOn, "2026-12-19")
            assertEquals(status, fixed.status); assertNull(fixed.completedOn)
        }
    }
    @Test fun preservesRealResumeAndEnforcesBothDateBoundaries() {
        val resumed = done.copy(lastStartedOn = "2026-12-10")
        assertEquals("2026-12-10", correct(resumed, ReadingStatus.COMPLETED, "2026-12-03", "2026-12-11").lastStartedOn)
        assertThrows(IllegalArgumentException::class.java) { correct(resumed, ReadingStatus.COMPLETED, "2026-12-11", "2026-12-20") }
        assertThrows(IllegalArgumentException::class.java) { correct(resumed, ReadingStatus.COMPLETED, "2026-12-01", "2026-12-09") }
    }
    @Test fun rejectsMissingInvalidFutureAndIncompatibleDates() {
        for (date in listOf("2026-2-01", "2026-02-30", "2027-01-01", "2026-12-01Z")) {
            assertThrows(IllegalArgumentException::class.java) { correct(done, ReadingStatus.COMPLETED, date, "2026-12-20") }
            assertThrows(IllegalArgumentException::class.java) { correct(done, ReadingStatus.COMPLETED, done.startedOn, date) }
        }
        assertThrows(IllegalArgumentException::class.java) { correct(done.copy(status = ReadingStatus.UNSTARTED), ReadingStatus.READING, null, null) }
        assertThrows(IllegalArgumentException::class.java) { correct(done, ReadingStatus.REVIEW, done.startedOn, null) }
        assertThrows(IllegalArgumentException::class.java) { correct(done, ReadingStatus.COMPLETED, done.startedOn, null) }
        assertThrows(IllegalArgumentException::class.java) { correct(done, ReadingStatus.READING, done.startedOn, "2026-12-20") }
        assertThrows(IllegalArgumentException::class.java) { correct(done, ReadingStatus.COMPLETED, "2026-12-21", "2026-12-20") }
    }
}
