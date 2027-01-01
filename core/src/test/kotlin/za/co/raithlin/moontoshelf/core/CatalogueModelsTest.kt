// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import org.junit.Assert.*
import org.junit.Test

class CatalogueModelsTest {
    @Test fun aliasesAreCanonicalDistinctChoicesNotAnArbitraryFirstIsbn() {
        assertEquals(listOf("9780375840548", "9781428709546"), CatalogueIsbns.choices(
            listOf("0375840540", "9780375840548", "1428709541", "9781428709546")))
    }
    @Test fun invalidAndUnavailableIdentifiersDoNotBecomeChoices() {
        assertEquals(emptyList<String>(), CatalogueIsbns.choices(listOf("", "invalid", "9780375840549")))
        assertEquals(listOf("9780306406157"), CatalogueIsbns.choices(listOf("0-306-40615-2", "9780306406157")))
    }
    @Test fun metadataDoesNotImplyAnIsbnOrReadingEvent() {
        val edition = CatalogueEdition("/books/OL1M", "Title", listOf("Author"))
        assertTrue(edition.isbns.isEmpty())
        assertNull(edition.coverId)
        assertEquals(0, CatalogueWork("/works/OL1W", "Title", emptyList()).editionCount)
        assertFalse(CataloguePage(listOf(edition), 0, false).hasMore)
    }
}
