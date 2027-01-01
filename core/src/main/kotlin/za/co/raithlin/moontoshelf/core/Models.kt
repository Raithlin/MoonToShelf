// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.math.BigDecimal

enum class ReadingStatus { UNSTARTED, READING, REVIEW, COMPLETED, PAUSED, DNF }

data class Book(
    val id: Long,
    val title: String,
    val author: String = "",
    val isbn: String = "",
    val filename: String,
    val status: ReadingStatus = ReadingStatus.UNSTARTED,
    val startedOn: String? = null,
    val lastStartedOn: String? = null,
    val stoppedOn: String? = null,
    val completedOn: String? = null,
    val percentage: String? = null,
    val lastReceivedAt: String? = null,
    val version: Long = 1,
    val seriesTitle: String? = null,
    val seriesNumber: String? = null,
    val firstReceivedAt: String? = null,
)

/** A position observation, not evidence of a reading event or its time. */
data class Position(val fileId: String, val locator: String, val percentage: BigDecimal)

object PositionParser {
    private val format = Regex("([0-9]+)\\*([0-9]+@[0-9]+#[0-9]+):([0-9]+(?:\\.[0-9]+)?)%")

    fun parse(payload: String): Position {
        fun invalid(): Nothing = throw IllegalArgumentException("Unsupported Moon+ position payload")
        if (payload.length > 4096 || payload.toByteArray(Charsets.UTF_8).size > 4096) invalid()
        val match = format.matchEntire(payload) ?: invalid()
        val percentage = match.groupValues[3].toBigDecimalOrNull() ?: invalid()
        if (percentage < BigDecimal.ZERO || percentage > BigDecimal("100")) invalid()
        // Preserve the numeric file ID verbatim: it is opaque, not an epoch time.
        return Position(match.groupValues[1], match.groupValues[2], percentage)
    }
}
