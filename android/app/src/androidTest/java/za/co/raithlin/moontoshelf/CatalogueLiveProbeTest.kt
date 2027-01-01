// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Opt-in public-metadata integration probe, never a personal-library mutation. */
@RunWith(AndroidJUnit4::class)
class CatalogueLiveProbeTest {
    @Test fun publicCatalogueEditionAndCoverCanPopulateASyntheticRecordsMetadata() = runBlocking {
        assumeTrue("Opt-in network probe", InstrumentationRegistry.getArguments().getString("liveCatalogueProbe") == "true")
        val catalogue = OpenLibraryCatalogue()
        val works = catalogue.search("Eragon Christopher Paolini")
        val work = works.items.firstOrNull { it.title.equals("Eragon", ignoreCase = true) && it.authors.any { author -> author.contains("Paolini") } }
        assertNotNull("Live search must return the requested work", work)
        val editions = catalogue.editions(work!!)
        val edition = editions.items.firstOrNull { it.isbns.isNotEmpty() && it.authors.isNotEmpty() }
        assertNotNull("Live editions must expose a valid ISBN and resolved edition author", edition)
        // An explicit choice for this synthetic probe, not an automatic personal-book match.
        val chosenIsbn = edition!!.isbns.first()
        val coverId = edition.coverId ?: work.coverId
        assertNotNull("The sample catalogue entry should have a cover", coverId)
        assertNotNull("The sample cover should decode on Android", catalogue.cover(coverId!!))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "live-catalogue-probe-${UUID.randomUUID()}.db"
        try {
            ReadingRepository(context, name).use { repository ->
                val before = repository.add("Synthetic catalogue probe", "Synthetic author", "", "synthetic-catalogue-probe.epub")
                repository.applyEdition(before, edition, chosenIsbn)
                val after = repository.books.value.single()
                assertEquals(chosenIsbn, after.isbn)
                assertEquals(before.copy(title = edition.title, author = edition.authors.joinToString(", ").ifBlank { before.author },
                    isbn = chosenIsbn, version = after.version), after)
            }
        } finally { context.deleteDatabase(name) }
    }
}
