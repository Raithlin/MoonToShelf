// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.net.URLEncoder

enum class BookSearchDestination { GOODREADS, WEB }

/** Browser search suggestions only: neither edition identification nor a network client. */
object GoodreadsSearch {
    const val MAX_QUERY_LENGTH = 1000

    /** Preserve every term for editing, even when the suggestion exceeds the URL limit. */
    fun queryFor(book: Book): String = normalize("${book.title} ${book.author}")

    fun url(query: String, destination: BookSearchDestination = BookSearchDestination.GOODREADS): String {
        require(validCharacters(query)) { "Search query contains unsupported characters" }
        val normalized = normalize(query)
        require(normalized.isNotEmpty()) { "Enter a title or author to search" }
        require(normalized.length <= MAX_QUERY_LENGTH) { "Search query must be at most $MAX_QUERY_LENGTH characters" }
        val search = when (destination) {
            BookSearchDestination.GOODREADS -> normalized
            BookSearchDestination.WEB -> "site:goodreads.com/book/show $normalized"
        }
        val encoded = URLEncoder.encode(search, "UTF-8")
        return when (destination) {
            BookSearchDestination.GOODREADS -> "https://www.goodreads.com/search?q=$encoded&search_type=books"
            BookSearchDestination.WEB -> "https://duckduckgo.com/?q=$encoded"
        }
    }

    private fun normalize(value: String): String = value.map {
        if (it.isWhitespace()) ' ' else it
    }.joinToString("").trim().replace(Regex(" +"), " ")

    private fun validCharacters(value: String): Boolean {
        var i = 0
        while (i < value.length) {
            val character = value[i]
            if (character.isHighSurrogate()) {
                if (i + 1 >= value.length || !value[i + 1].isLowSurrogate()) return false
                i += 2
                continue
            }
            if (character.isLowSurrogate()) return false
            if (character.isISOControl() && character !in "\t\n\r") return false
            i++
        }
        return true
    }
}
