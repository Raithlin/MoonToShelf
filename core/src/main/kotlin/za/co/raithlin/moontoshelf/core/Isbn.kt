// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

/** Checksum validation only; a valid ISBN does not verify a book's edition. */
object Isbn {
    fun normalize(value: String): String? {
        if (value.isBlank()) return null
        val isbn = value.filterNot { it == '-' || it.isWhitespace() }.uppercase(java.util.Locale.ROOT)
        val valid = when {
            Regex("[0-9]{9}[0-9X]").matches(isbn) ->
                isbn.mapIndexed { i, c -> (10 - i) * if (c == 'X') 10 else c.digitToInt() }.sum() % 11 == 0
            Regex("97[89][0-9]{10}").matches(isbn) ->
                isbn.mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum() % 10 == 0
            else -> false
        }
        require(valid) { "Invalid ISBN" }
        return isbn
    }

    fun canonical(value: String): String? {
        val isbn = normalize(value) ?: return null
        if (isbn.length == 13) return isbn
        val prefix = "978" + isbn.take(9)
        val sum = prefix.mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum()
        return prefix + ((10 - sum % 10) % 10)
    }
}
