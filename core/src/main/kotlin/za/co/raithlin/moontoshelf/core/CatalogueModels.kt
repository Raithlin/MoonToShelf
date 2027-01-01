// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

data class CatalogueWork(val key: String, val title: String, val authors: List<String>, val coverId: Long? = null, val editionCount: Int = 0)
data class CatalogueEdition(
    val key: String, val title: String, val authors: List<String>,
    val publishers: List<String> = emptyList(), val published: String? = null,
    val format: String? = null, val languages: List<String> = emptyList(),
    val coverId: Long? = null, val isbns: List<String> = emptyList(),
)
data class CataloguePage<T>(val items: List<T>, val offset: Int, val hasMore: Boolean)

/** Checksum-valid choices, not evidence that any particular edition is correct. */
object CatalogueIsbns {
    fun choices(raw: List<String>): List<String> = raw.mapNotNull {
        try { Isbn.canonical(it) } catch (_: IllegalArgumentException) { null }
    }.distinct()
}
