// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ReadingDateSuggestionsTest {
    private val today = LocalDate.of(2026, 12, 31)
    private val utc = ZoneId.of("UTC")
    private val book = Book(1, "Synthetic", filename = "synthetic.epub",
        firstReceivedAt = "2026-12-01T23:30:00Z", lastReceivedAt = "2026-12-30T00:00:00Z")

    @Test fun firstReceiptUsesTheSelectedLocalTimeZoneNotLatestReceipt() {
        assertEquals(StartDateSuggestion(LocalDate.of(2026, 12, 1), true), ReadingDateSuggestions.start(book, utc, today))
        assertEquals(StartDateSuggestion(LocalDate.of(2026, 12, 2), true),
            ReadingDateSuggestions.start(book, ZoneId.of("Africa/Johannesburg"), today))
    }

    @Test fun missingInvalidOrFutureReceiptFallsBackToToday() {
        for (receipt in listOf(null, "", "invalid", "2026-02-30T00:00:00Z", "2027-01-01T00:00:00Z")) {
            assertEquals(StartDateSuggestion(today, false), ReadingDateSuggestions.start(book.copy(firstReceivedAt = receipt), utc, today))
        }
        // Future is judged by local date, not UTC date or the receipt instant alone.
        assertEquals(StartDateSuggestion(today, false), ReadingDateSuggestions.start(
            book.copy(firstReceivedAt = "2026-12-31T23:30:00Z"), ZoneId.of("Africa/Johannesburg"), today))
        assertEquals(StartDateSuggestion(today, true), ReadingDateSuggestions.start(
            book.copy(firstReceivedAt = "2026-12-31T23:30:00Z"), utc, today))
    }

    @Test fun pausedResumeNeverReusesFirstReceipt() {
        val paused = book.copy(status = ReadingStatus.PAUSED, startedOn = "2026-12-02",
            lastStartedOn = "2026-12-02", stoppedOn = "2026-12-10")
        assertEquals(StartDateSuggestion(today, false), ReadingDateSuggestions.start(paused, utc, today))
        val resumed = ReadingRules.start(paused, today.toString(), today)
        assertEquals(paused.startedOn, resumed.startedOn)
        assertEquals(today.toString(), resumed.lastStartedOn)
        assertEquals(paused.firstReceivedAt, resumed.firstReceivedAt)
    }

    @Test fun suggestionDoesNotConfirmStartOrChangeAnyBookFields() {
        val before = book.copy()
        val suggestion = ReadingDateSuggestions.start(book, utc, today)
        assertEquals(before, book)
        assertEquals(ReadingStatus.UNSTARTED, book.status)
        assertNull(book.startedOn); assertNull(book.lastStartedOn); assertNull(book.completedOn)
        val explicitlyStarted = ReadingRules.start(book, suggestion.date.toString(), today)
        assertEquals(ReadingStatus.READING, explicitlyStarted.status)
        assertEquals(suggestion.date.toString(), explicitlyStarted.startedOn)
        assertEquals(book.firstReceivedAt, explicitlyStarted.firstReceivedAt)
    }
}
