// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.*
import za.co.raithlin.moontoshelf.ui.EditionPicker

/** Explicit synthetic catalogue responses; these tests never contact a live service. */
@RunWith(AndroidJUnit4::class)
class EditionPickerUiTest {
    @get:Rule val compose = createComposeRule()
    private val fixture = Book(9001, "Synthetic title", "Synthetic author", filename = "synthetic.epub")
    private val work = CatalogueWork("/works/synthetic", "Synthetic work", listOf("Synthetic author"))
    private val single = "9780306406157"
    private val other = "9780140328721"
    private val writes = mutableListOf<String>()
    private val selectedEditions = mutableListOf<CatalogueEdition>()
    private var dismissed = false
    private class FakeCatalogue(val work: CatalogueWork) : EditionCatalogue {
        var fail = false
        var paginate = false
        var additionalWorks = emptyList<CatalogueWork>()
        val workOffsets = mutableListOf<Int>()
        val editionOffsets = mutableListOf<Int>()
        val queries = mutableListOf<String>()
        var rows = listOf(CatalogueEdition("/books/synthetic", "Synthetic edition", listOf("Edition author", "Second edition author"), isbns = listOf("9780306406157")))
        override suspend fun search(query: String, offset: Int): CataloguePage<CatalogueWork> {
            queries += query
            workOffsets += offset
            if (fail) error("Synthetic failure")
            val result = if (offset == 0) work else work.copy(key = "/works/second", title = "Second synthetic work")
            val page = if (offset == 0) listOf(result) + additionalWorks else listOf(result)
            return CataloguePage(page, offset, paginate && offset == 0)
        }
        override suspend fun editions(work: CatalogueWork, offset: Int): CataloguePage<CatalogueEdition> {
            editionOffsets += offset
            val result = if (offset == 0) rows else rows.map { it.copy(key = "/books/second", title = "Second synthetic edition") }
            return CataloguePage(result, offset, paginate && offset == 0)
        }
        override suspend fun cover(id: Long): Bitmap? = null
    }
    private fun show(fake: FakeCatalogue, current: State<Book> = mutableStateOf(fixture), saved: Boolean = false) {
        compose.setContent {
            MaterialTheme {
                EditionPicker(current.value, fake, false, { dismissed = true }) { _, edition, isbn, onSaved ->
                    selectedEditions += edition
                    writes += isbn
                    if (saved) onSaved()
                }
            }
        }
    }
    private fun editions() {
        compose.onNodeWithText("Show editions").performScrollTo().performClick()
        compose.onNodeWithText("Synthetic edition").assertExists()
    }
    private fun nextPage() {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Next page"))
        compose.onNodeWithText("Next page").assertIsDisplayed().performClick()
    }
    @Test fun browsingNeverWritesAndSingleIsbnRequiresExplicitAction() {
        show(FakeCatalogue(work))
        editions()
        compose.runOnIdle { assertTrue(writes.isEmpty()) }
        compose.onNodeWithText("Use ISBN $single").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(single), writes); assertFalse(dismissed)
            assertEquals("Synthetic edition", selectedEditions.single().title)
            assertEquals(listOf("Edition author", "Second edition author"), selectedEditions.single().authors)
            assertEquals(listOf(single), selectedEditions.single().isbns) }
        compose.onNodeWithText("Search terms").assertExists() // Failed persistence never calls onSaved.
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("Use ISBN $single") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Use ISBN $single").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(single, single), writes) }
    }
    @Test fun multipleIsbnsRequireAChoice() {
        val fake = FakeCatalogue(work)
        fake.rows = listOf(CatalogueEdition("/books/multi", "Synthetic edition", emptyList(), isbns = listOf(single, other)))
        show(fake)
        editions()
        compose.runOnIdle { assertTrue(writes.isEmpty()) }
        compose.onNodeWithText("Use ISBN $other").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(other), writes); assertEquals(fake.rows.single(), selectedEditions.single()) }
    }
    @Test fun noIsbnCannotBeImported() {
        val fake = FakeCatalogue(work)
        fake.rows = listOf(CatalogueEdition("/books/none", "Synthetic edition", emptyList()))
        show(fake)
        editions()
        compose.onNodeWithText("No valid ISBN available").performScrollTo().assertExists()
        compose.onNodeWithText("Use ISBN").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(writes.isEmpty()) }
    }
    @Test fun errorCanRetryAndCancelWithoutWriting() {
        val fake = FakeCatalogue(work).apply { fail = true }
        show(fake)
        compose.onNodeWithText("Could not load catalogue results. Try again.").assertExists()
        compose.runOnIdle { fake.fail = false }
        compose.onNodeWithText("Retry").performScrollTo().performClick()
        compose.onNodeWithText("Synthetic work").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(dismissed); assertTrue(writes.isEmpty()) }
    }
    @Test fun laterUploadDoesNotResetEditedQueryOrTriggerSearch() {
        val fake = FakeCatalogue(work)
        val current = mutableStateOf(fixture)
        show(fake, current)
        compose.onNodeWithText("Search terms").performTextReplacement("Edited synthetic terms")
        compose.runOnIdle { current.value = fixture.copy(version = 2) }
        compose.onNodeWithText("Search terms").assertTextContains("Edited synthetic terms")
        compose.runOnIdle { assertEquals(listOf("Synthetic title Synthetic author"), fake.queries) }
    }
    @Test fun paginationUsesReturnedOffsetsAndBackReturnsToWorksWithoutWriting() {
        val fake = FakeCatalogue(work).apply { paginate = true }
        show(fake)
        nextPage()
        compose.onNodeWithText("Second synthetic work").assertExists()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onAllNodesWithText("Show editions")[0].performClick()
        nextPage()
        compose.onNodeWithText("Second synthetic edition").assertExists()
        compose.onNodeWithText("Back to works").performClick()
        compose.onNodeWithText("Synthetic work").assertExists()
        compose.runOnIdle {
            assertEquals(listOf(0, 1, 0), fake.workOffsets)
            assertEquals(listOf(0, 1), fake.editionOffsets)
            assertTrue(writes.isEmpty())
        }
    }
    @Test fun paginationReachesAnInitiallyUncomposedButtonWithoutWriting() {
        val fake = FakeCatalogue(work).apply {
            paginate = true
            additionalWorks = (1..20).map {
                work.copy(key = "/works/synthetic-$it", title = "Synthetic work $it")
            }
        }
        show(fake)
        compose.onNodeWithText("Next page").assertDoesNotExist()
        nextPage()
        compose.onNodeWithText("Second synthetic work").assertExists()
        compose.runOnIdle {
            assertEquals(listOf(0, 21), fake.workOffsets)
            assertTrue(writes.isEmpty())
        }
    }
    @Test fun savedCallbackDismissesOnlyAfterExplicitImport() {
        show(FakeCatalogue(work), saved = true)
        editions()
        compose.onNodeWithText("Use ISBN $single").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(dismissed); assertEquals(listOf(single), writes) }
    }
}
