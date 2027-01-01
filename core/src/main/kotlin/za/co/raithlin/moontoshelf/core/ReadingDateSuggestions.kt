// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class StartDateSuggestion(val date: LocalDate, val fromFirstReceipt: Boolean)

/** Receipt dates are editable suggestions, never evidence of a reading decision. */
object ReadingDateSuggestions {
    fun start(book: Book, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): StartDateSuggestion {
        val firstDate = if (book.status == ReadingStatus.UNSTARTED) {
            try { book.firstReceivedAt?.let { Instant.parse(it).atZone(zone).toLocalDate() } }
            catch (_: DateTimeException) { null }
        } else null
        return if (firstDate != null && firstDate <= today) StartDateSuggestion(firstDate, true)
        else StartDateSuggestion(today, false)
    }
}
