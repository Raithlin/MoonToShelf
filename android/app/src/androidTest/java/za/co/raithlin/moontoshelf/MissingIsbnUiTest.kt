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
import za.co.raithlin.moontoshelf.ui.*

@RunWith(AndroidJUnit4::class)
class MissingIsbnUiTest {
    @get:Rule val compose = createComposeRule()
    private val fixture = Book(9801, "Synthetic unmapped book", filename = "synthetic.epub")
    private val isbn = "9780306406157"
    private fun reveal(text: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
    }
    private fun click(text: String) { reveal(text); compose.onNodeWithText(text).performClick() }

    @Test fun missingIsbnHasTextCueAndEditionLookupOpenByDefault() {
        var selected: Book? = null
        compose.setContent { Journal(fixture, onFind = { selected = it }) }
        reveal("Missing ISBN")
        compose.onNodeWithText("Missing ISBN").assertIsDisplayed()
        compose.onNodeWithText("Not ready for Goodreads export").assertExists()
        compose.runOnIdle { assertNull(selected) }
        click("Find edition")
        compose.runOnIdle { assertEquals(fixture, selected) }
    }

    @Test fun mappedBookHasNoMissingCueAndActionsStartCollapsed() {
        compose.setContent { Journal(fixture.copy(isbn = isbn)) }
        compose.onNodeWithText("Missing ISBN").assertDoesNotExist()
        compose.onNodeWithText("Not ready for Goodreads export").assertDoesNotExist()
        reveal("Actions")
        compose.onNodeWithContentDescription("Show actions for ${fixture.title}").assertExists()
        compose.onNodeWithText("Find edition").assertDoesNotExist()
    }

    @Test fun hidingMissingActionsSurvivesUploadsAndRestorationButNewlyClearedIsbnReopens() {
        var book by mutableStateOf(fixture)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Journal(book) }
        click("Hide actions")
        compose.runOnIdle { book = book.copy(version = 2) }
        restoration.emulateSavedInstanceStateRestore()
        reveal("Actions")
        compose.onNodeWithText("Find edition").assertDoesNotExist()
        compose.onNodeWithText("Missing ISBN").assertExists()
        compose.runOnIdle { book = book.copy(isbn = isbn, version = 3) }
        reveal("Actions")
        compose.onNodeWithText("Find edition").assertDoesNotExist()
        compose.runOnIdle { book = book.copy(isbn = "", version = 4) }
        reveal("Find edition")
        compose.onNodeWithContentDescription("Hide actions for ${book.title}").assertExists()
    }

    @Test fun successfulEditionEventClosesActionsOnlyOnceAndRemovesMissingCue() {
        var book by mutableStateOf(fixture)
        var applied by mutableStateOf(emptyMap<Long, Long>())
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Journal(book, applied) }
        reveal("Find edition")
        compose.runOnIdle {
            book = book.copy(title = "Selected edition title", author = "Selected author", isbn = isbn, version = 2)
            applied = mapOf(book.id to book.version)
        }
        reveal("Actions")
        compose.onNodeWithText("Missing ISBN").assertDoesNotExist()
        compose.onNodeWithText("Not ready for Goodreads export").assertDoesNotExist()
        compose.onNodeWithText("Selected edition title").assertExists()
        compose.onNodeWithText("Selected author").assertExists()
        compose.onNodeWithText("ISBN: $isbn").assertExists()
        compose.onNodeWithText("Find edition").assertDoesNotExist()
        click("Actions")
        compose.runOnIdle { book = book.copy(version = 3) }
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Journal").performClick()
        restoration.emulateSavedInstanceStateRestore()
        reveal("Find edition")
        compose.onNodeWithContentDescription("Hide actions for ${book.title}").assertExists()
    }

    @Test fun unsuccessfulSaveAndUnrelatedUploadWithoutSuccessEventLeaveActionsOpen() {
        var book by mutableStateOf(fixture)
        var attempts = 0
        compose.setContent { Journal(book, onFind = { attempts++ }) }
        click("Find edition")
        compose.runOnIdle { book = book.copy(version = 2) }
        reveal("Find edition")
        compose.onNodeWithContentDescription("Hide actions for ${book.title}").assertExists()
        compose.onNodeWithText("Missing ISBN").assertExists()
        compose.runOnIdle { assertEquals(1, attempts) }
    }

    @Composable private fun Journal(book: Book, applied: Map<Long, Long> = emptyMap(), onFind: (Book) -> Unit = {}) {
        MoonToShelfApp(books = listOf(book), receiver = ReceiverUiState(), settings = SettingsUiState(), message = null, busy = false,
            onReceiverEnabledChange = {}, onSaveSettings = { _, _, _, _ -> }, onCopyEndpoint = {}, onCopyPassword = {},
            onImportEpub = {}, onAddBook = { _, _, _, _ -> }, onStartBook = { _, _ -> },
            onConfirm = { _, _, _, _ -> }, onEditTitle = { _, _, _ -> }, onMatchIsbn = { _, _ -> },
            onCorrectBook = { _, _, _, _, _ -> }, onEditMetadata = { _, _, _, _, _, _, _, _ -> },
            onApplyFilenameHints = { _, _ -> }, onExport = {}, onDismissMessage = {}, onViewLicences = {},
            onFindEdition = onFind, editionAppliedVersions = applied)
    }
}
