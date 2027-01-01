// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.Book
import za.co.raithlin.moontoshelf.core.BookSearchDestination
import za.co.raithlin.moontoshelf.core.GoodreadsSearch
import za.co.raithlin.moontoshelf.ui.*

@RunWith(AndroidJUnit4::class)
class GoodreadsSearchUiTest {
    @get:Rule val compose = createComposeRule()
    private val fixture = Book(9001, "Synthetic title", "Synthetic author", isbn = "9780306406157", filename = "not_search_terms.epub")
    private val searches = mutableListOf<Pair<String, BookSearchDestination>>()
    private var opened = true

    private fun clickAction(description: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(description))
        compose.onNodeWithContentDescription(description).performClick()
    }
    private fun openSearch() {
        clickAction("Show actions for ${fixture.title}")
        clickAction("Search Goodreads in browser for ${fixture.title}")
    }

    @Test fun actionsHideSearchAndOnlyExplicitProviderButtonsLaunchEditedTerms() {
        compose.setContent { Journal(fixture) }
        compose.onNodeWithText("Search Goodreads in browser").assertDoesNotExist()
        openSearch()
        compose.onNodeWithText("Search terms").assertTextContains("Synthetic title Synthetic author")
        compose.onNodeWithText("Search terms").assert(hasText("Synthetic title Synthetic author"))
        compose.onNodeWithText("Search terms").assert(hasText("not_search_terms", substring = true).not())
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(searches.isEmpty()) }
    }

    @Test fun editedQueryRoutesBothProvidersWithoutMutatingBooks() {
        compose.setContent { Journal(fixture) }
        openSearch()
        compose.onNodeWithText("Search terms").performTextReplacement("  Checked edition  ")
        compose.onNodeWithText("Search Goodreads").performClick()
        compose.onNodeWithText("Search terms").assertDoesNotExist()
        clickAction("Search Goodreads in browser for ${fixture.title}")
        compose.onNodeWithText("Search terms").performTextReplacement("Other edition")
        compose.onNodeWithText("Search web").performClick()
        compose.runOnIdle {
            assertEquals(listOf("Checked edition" to BookSearchDestination.GOODREADS,
                "Other edition" to BookSearchDestination.WEB), searches)
        }
    }

    @Test fun providerButtonsAndCancelHaveSeparateTouchTargets() {
        compose.setContent { Journal(fixture) }
        openSearch()
        val controls = listOf("Search Goodreads", "Search web", "Cancel").map {
            compose.onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        controls.forEachIndexed { index, bounds ->
            controls.drop(index + 1).forEach { other -> assertFalse("Search controls must not overlap", bounds.overlaps(other)) }
        }
    }

    @Test fun failureRetainsDialogAndCancelDoesNotLaunchAgain() {
        opened = false
        compose.setContent { Journal(fixture) }
        openSearch()
        compose.onNodeWithText("Search web").performClick()
        compose.onNodeWithText("Search terms").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Search terms").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, searches.size) }
    }

    @Test fun invalidQueriesCannotLaunchAndCancelDoesNotSearch() {
        compose.setContent { Journal(fixture) }
        openSearch()
        listOf("   \n  ", "x".repeat(GoodreadsSearch.MAX_QUERY_LENGTH + 1)).forEach { invalid ->
            compose.onNodeWithText("Search terms").performTextReplacement(invalid)
            compose.onNodeWithText("Search Goodreads").assertIsNotEnabled()
            compose.onNodeWithText("Search web").assertIsNotEnabled()
        }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(searches.isEmpty()) }
    }

    @Test fun editsAndOpenDialogSurviveUploadAndSavedStateRestoration() {
        var book by mutableStateOf(fixture)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Journal(book) }
        openSearch()
        compose.onNodeWithText("Search terms").performTextReplacement("My checked terms")
        compose.runOnIdle { book = book.copy(version = 2, lastReceivedAt = "2026-12-01T12:00:00Z") }
        compose.onNodeWithText("Search terms").assertTextContains("My checked terms")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Search terms").assertTextContains("My checked terms")
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(searches.isEmpty()) }
    }

    @Composable private fun Journal(book: Book) {
        MoonToShelfApp(books = listOf(book), receiver = ReceiverUiState(), settings = SettingsUiState(), message = null, busy = false,
            onReceiverEnabledChange = {}, onSaveSettings = { _, _, _, _ -> }, onCopyEndpoint = {}, onCopyPassword = {},
            onImportEpub = {}, onAddBook = { _, _, _, _ -> fail("Search must not add a book") },
            onStartBook = { _, _ -> fail("Search must not start reading") },
            onConfirm = { _, _, _, _ -> fail("Search must not confirm reading") },
            onEditTitle = { _, _, _ -> fail("Search must not edit title") },
            onMatchIsbn = { _, _ -> fail("Search must not match an ISBN") },
            onCorrectBook = { _, _, _, _, _ -> fail("Search must not correct reading") },
            onEditMetadata = { _, _, _, _, _, _, _, _ -> fail("Search must not edit metadata") },
            onApplyFilenameHints = { _, _ -> fail("Search must not apply hints") },
            onExport = {}, onDismissMessage = {}, onViewLicences = {},
            onSearchGoodreads = { query, destination -> searches += query to destination; opened })
    }
}
