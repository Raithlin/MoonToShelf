// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.Book
import za.co.raithlin.moontoshelf.ui.*

@RunWith(AndroidJUnit4::class)
class JournalHeaderUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyQueueHasNoReviewSectionOrLectureHeader() {
        compose.setContent { Journal() }
        listOf("Needs review (0)", "Nothing waiting for review", "LOCAL READING JOURNAL",
            "A moment to reflect", "Your reading dates are confirmed by you and can be edited.").forEach {
            compose.onNodeWithText(it, substring = true).assertDoesNotExist()
        }
        compose.onNodeWithText("Your library").assertIsDisplayed()
    }

    @Test fun receiverIndicatorStaysVisibleWhenJournalScrolls() {
        compose.setContent { Journal(books = (1L..8L).map { Book(it, "Synthetic book $it", filename = "$it.epub") }) }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Take your journal with you"))
        compose.onNodeWithContentDescription("Receiver stopped").assertIsDisplayed().performClick()
        compose.onNodeWithText("Local receiver").assertIsDisplayed()
    }

    @Test fun runningIndicatorOpensSettingsWithoutChangingReceiver() = checkIndicator(ReceiverUiState(running = true), "Running")
    @Test fun stoppedIndicatorOpensSettingsWithoutChangingReceiver() = checkIndicator(ReceiverUiState(), "Stopped")
    @Test fun errorOverridesRunningAndPersistsInSettings() = checkIndicator(ReceiverUiState(running = true, error = "Synthetic receiver error"), "Error")

    private fun checkIndicator(receiver: ReceiverUiState, label: String) {
        compose.setContent { Journal(receiver) }
        val description = "Receiver ${label.lowercase()}"
        compose.onNodeWithContentDescription(description).assertIsDisplayed().assertHasClickAction()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        compose.onNodeWithText(label).assertIsDisplayed()
        val title = compose.onNodeWithText("MoonToShelf").fetchSemanticsNode().boundsInRoot
        val indicator = compose.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot
        assertTrue("Receiver belongs to the right of the title", indicator.left >= title.right)
        compose.onNodeWithContentDescription(description).performClick()
        compose.onNodeWithText("Local receiver").assertIsDisplayed()
        compose.onNodeWithContentDescription(description).assertIsDisplayed()
        receiver.error?.let { compose.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test fun primaryEditionActionDisclosesOnlineLookupAndCallsOnlyNativeCallback() {
        val book = Book(9901, "Synthetic native lookup", "Synthetic author", isbn = "9780306406157", filename = "private.epub")
        var selected: Book? = null
        compose.setContent { Journal(books = listOf(book), onFindEdition = { selected = it }) }
        compose.runOnIdle { assertNull(selected) }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("Show actions for ${book.title}"))
        compose.onNodeWithContentDescription("Show actions for ${book.title}").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("Find edition for ${book.title}"))
        compose.onNodeWithText("Open Library search sends the title and author online").assertExists()
        compose.onNodeWithContentDescription("Find edition for ${book.title}").performClick()
        compose.runOnIdle { assertEquals(book, selected) }
        compose.onNodeWithText("Search terms").assertDoesNotExist()
    }

    @Composable private fun Journal(receiver: ReceiverUiState = ReceiverUiState(), books: List<Book> = emptyList(),
        onFindEdition: (Book) -> Unit = {}) {
        MoonToShelfApp(books = books, receiver = receiver, settings = SettingsUiState(), message = null, busy = false,
            onReceiverEnabledChange = { fail("Indicator must not change receiver state") },
            onSaveSettings = { _, _, _, _ -> }, onCopyEndpoint = {},
            onCopyPassword = { fail("Indicator must not read credentials") }, onImportEpub = {}, onAddBook = { _, _, _, _ -> },
            onStartBook = { _, _ -> }, onConfirm = { _, _, _, _ -> }, onEditTitle = { _, _, _ -> },
            onMatchIsbn = { _, _ -> }, onCorrectBook = { _, _, _, _, _ -> },
            onEditMetadata = { _, _, _, _, _, _, _, _ -> }, onApplyFilenameHints = { _, _ -> },
            onExport = {}, onDismissMessage = {}, onViewLicences = {},
            onSearchGoodreads = { _, _ -> fail("Native action must not open the browser"); false },
            onFindEdition = onFindEdition)
    }
}
