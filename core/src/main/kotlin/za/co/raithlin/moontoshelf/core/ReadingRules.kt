// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.time.LocalDate
import java.time.format.DateTimeParseException

object ReadingRules {
    internal fun checkedDate(value: String, today: LocalDate): LocalDate {
        require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value)) { "Expected an ISO date" }
        val date = try { LocalDate.parse(value) } catch (_: DateTimeParseException) {
            throw IllegalArgumentException("Invalid calendar date")
        }
        require(date <= today) { "Reading dates cannot be in the future" }
        return date
    }

    private fun version(book: Book): Long {
        require(book.version in 1 until Long.MAX_VALUE) { "Invalid or exhausted book version" }
        return book.version + 1
    }

    /** Explicit correction of the current summary; the repository retains its audit history. */
    fun correct(book: Book, status: ReadingStatus, startedOn: String?, endedOn: String?, today: LocalDate = LocalDate.now()): Book {
        require(status != ReadingStatus.REVIEW) { "Review is not a confirmed status" }
        val start = startedOn?.let { checkedDate(it, today) }
        val end = endedOn?.let { checkedDate(it, today) }
        if (status == ReadingStatus.UNSTARTED) {
            require(start == null && end == null) { "Unstarted books cannot have reading dates" }
            return book.copy(status = status, startedOn = null, lastStartedOn = null,
                stoppedOn = null, completedOn = null, version = version(book))
        }
        require(start != null) { "An explicit start date is required" }
        val resume = if (book.lastStartedOn != null && book.lastStartedOn != book.startedOn) book.lastStartedOn else startedOn
        val latest = resume?.let { checkedDate(it, today) }
        require(latest == null || start <= latest) { "Start follows latest resume" }
        if (status == ReadingStatus.READING) {
            require(end == null) { "Reading books cannot have a stop date" }
        } else {
            require(end != null) { "An explicit stop date is required" }
            require(end >= start && (latest == null || end >= latest)) { "Stop precedes start or resume" }
        }
        return book.copy(status = status, startedOn = startedOn, lastStartedOn = resume,
            stoppedOn = endedOn, completedOn = if (status == ReadingStatus.COMPLETED) endedOn else null,
            version = version(book))
    }

    fun start(book: Book, date: String, today: LocalDate = LocalDate.now()): Book {
        require(book.status == ReadingStatus.UNSTARTED || book.status == ReadingStatus.PAUSED) {
            "Only unstarted or paused books can be started"
        }
        val start = checkedDate(date, today)
        for (previous in listOfNotNull(book.startedOn, book.lastStartedOn, book.stoppedOn)) {
            require(start >= checkedDate(previous, today)) { "Start precedes existing reading history" }
        }
        return book.copy(
            status = ReadingStatus.READING,
            startedOn = book.startedOn ?: date,
            lastStartedOn = date,
            stoppedOn = null,
            completedOn = null,
            version = version(book),
        )
    }

    fun confirm(book: Book, status: ReadingStatus, date: String?, today: LocalDate = LocalDate.now()): Book {
        require(book.status == ReadingStatus.READING || book.status == ReadingStatus.REVIEW) {
            "Only reading or review books can be confirmed"
        }
        require(status in setOf(ReadingStatus.READING, ReadingStatus.COMPLETED, ReadingStatus.PAUSED, ReadingStatus.DNF)) {
            "Unsupported confirmation status"
        }
        if (status == ReadingStatus.READING) {
            return book.copy(status = status, version = version(book))
        }
        requireNotNull(date) { "A confirmed stop date is required" }
        val stop = checkedDate(date, today)
        for (start in listOfNotNull(book.startedOn, book.lastStartedOn)) {
            require(stop >= checkedDate(start, today)) { "Stop precedes start or resume" }
        }
        return book.copy(
            status = status,
            stoppedOn = date,
            completedOn = if (status == ReadingStatus.COMPLETED) date else null,
            version = version(book),
        )
    }
}
