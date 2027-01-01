// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

/** Editable filename suggestions only; never edition or reading-event evidence. */
data class FilenameHints(
    val title: String,
    val author: String = "",
    val seriesTitle: String? = null,
    val seriesNumber: String? = null,
)

object FilenameMetadata {
    private val prefix = Regex("^_?OceanOfPDF\\.com_", RegexOption.IGNORE_CASE)
    private val series = Regex("^(.+?)_(The_(?:[^_]+_){0,30}(?:Cycle|Series|Saga|Trilogy|Chronicles))_([0-9]+(?:\\.[0-9]+)?)$", RegexOption.IGNORE_CASE)
    private fun clean(value: String) = value.split('_').filter { it.isNotBlank() }.joinToString(" ") { it.trim() }

    fun suggest(filename: String): FilenameHints? {
        if (filename.length > 500 || filename.any { it == '/' || it == '\\' || it.isISOControl() }) return null
        val matched = prefix.find(filename) ?: return null
        var body = filename.substring(matched.value.length)
        if (body.endsWith(".epub", ignoreCase = true)) body = body.dropLast(5)
        if (body.isBlank()) return null
        val separator = body.indexOf("_-_")
        if (separator >= 0) {
            // Multiple separators are ambiguous rather than permission to guess.
            if (body.indexOf("_-_", separator + 3) >= 0) return FilenameHints(clean(body))
            val rawTitle = body.substring(0, separator)
            val title = clean(rawTitle)
            val author = clean(body.substring(separator + 3))
            if (title.isEmpty() || author.isEmpty()) return null
            val match = series.matchEntire(rawTitle)
            if (match != null && match.groupValues[3].length <= 20) {
                return FilenameHints(clean(match.groupValues[1]), author, clean(match.groupValues[2]), match.groupValues[3])
            }
            return FilenameHints(title, author)
        }
        val tokens = body.split('_').filter { it.isNotBlank() }
        return if (tokens.size == 3) FilenameHints(clean(tokens[0]), clean(tokens.drop(1).joinToString("_")))
        else clean(body).takeIf { it.isNotEmpty() }?.let { FilenameHints(it) }
    }
}
