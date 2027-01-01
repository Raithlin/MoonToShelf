// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.Book
import za.co.raithlin.moontoshelf.ui.*

@RunWith(AndroidJUnit4::class)
class FeedbackUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun operationFeedbackIsConsumedAndCanBeRepeatedWithoutAPersistentBanner() {
        var message by mutableStateOf<String?>("Synthetic feedback")
        var consumed = 0
        compose.setContent {
            TestJournal(message = message, onDismissMessage = { consumed++; message = null })
        }
        compose.runOnIdle { assertEquals(1, consumed) }
        compose.onNodeWithText("Dismiss message").assertDoesNotExist()
        compose.onNodeWithText("Synthetic feedback").assertDoesNotExist()
        compose.runOnIdle { message = "Synthetic feedback" }
        compose.runOnIdle { assertEquals(2, consumed) }
        // This checks consumption and Compose content, not Android's toast duration.
    }

    @Test fun filenamePreviewDoesNotApplyOrCloseUntilExplicitSuccessfulSave() {
        val filename = "OceanofPDF.com_Eragon_-_Christopher_Paolini.epub"
        var book by mutableStateOf(Book(id = 9001, title = "My edited title", isbn = "9780306406157", filename = filename))
        var applied = 0
        var saved: (() -> Unit)? = null
        compose.setContent {
            TestJournal(books = listOf(book), onApply = { _, onSaved -> applied++; saved = onSaved })
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("Show actions for ${book.title}"))
        compose.onNodeWithContentDescription("Show actions for ${book.title}").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Use filename suggestions"))
        compose.onNodeWithText("Use filename suggestions").performClick()
        compose.onNodeWithText("Title: Eragon").assertExists()
        compose.runOnIdle { assertEquals(0, applied) }
        compose.onNodeWithText("Apply suggestions").performClick()
        compose.runOnIdle {
            assertEquals(1, applied)
            book = book.copy(version = book.version + 1)
        }
        compose.onNodeWithText("Apply suggestions").assertExists()
        compose.runOnIdle { saved!!.invoke() }
        compose.onNodeWithText("Apply suggestions").assertDoesNotExist()
        compose.runOnIdle { assertEquals("My edited title", book.title); assertEquals(filename, book.filename) }
    }

    @Test fun previewKeepsExistingAuthorAndSeriesWhenHintsDoNotSupplyThem() {
        val book = Book(id = 9003, title = "Edited title", author = "Checked author", isbn = "9780306406157", filename = "OceanOfPDF.com_A_Long_Synthetic_Title.epub",
            seriesTitle = "Checked cycle", seriesNumber = "7")
        compose.setContent { TestJournal(books = listOf(book)) }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("Show actions for ${book.title}"))
        compose.onNodeWithContentDescription("Show actions for ${book.title}").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Use filename suggestions"))
        compose.onNodeWithText("Use filename suggestions").performClick()
        compose.onNodeWithText("Author: Checked author").assertExists()
        compose.onNodeWithText("Series: Checked cycle").assertExists()
        compose.onNodeWithText("Series number: 7").assertExists()
    }

    @Test fun seriesIsEditableValidatedAndBlankFieldsClearIt() {
        val book = Book(id = 9002, title = "Synthetic book", isbn = "9780306406157", filename = "synthetic.epub", seriesTitle = "Old series", seriesNumber = "2")
        val changes = mutableListOf<Pair<String?, String?>>()
        compose.setContent {
            TestJournal(books = listOf(book), onEdit = { _, _, _, _, _, series, number, _ -> changes += series to number })
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("Show actions for ${book.title}"))
        compose.onNodeWithContentDescription("Show actions for ${book.title}").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Edit details / edition"))
        compose.onNodeWithText("Edit details / edition").performClick()
        compose.onNodeWithText("Series").performScrollTo().performTextReplacement("Checked series")
        compose.onNodeWithText("Series number (e.g. 3)").performScrollTo().performTextReplacement("3.5")
        compose.onNodeWithText("Save details").performClick()
        compose.runOnIdle { assertEquals(listOf("Checked series" to "3.5"), changes) }
        compose.onNodeWithText("Series number (e.g. 3)").performScrollTo().performTextReplacement("not a number")
        compose.onNodeWithText("Save details").performClick()
        compose.runOnIdle { assertEquals(1, changes.size) }
        compose.onNodeWithText("Series number (e.g. 3)").performScrollTo().performTextReplacement("3")
        compose.onNodeWithText("Series").performScrollTo().performTextClearance()
        compose.onNodeWithText("Save details").performClick()
        compose.runOnIdle { assertEquals(1, changes.size) }
        compose.onNodeWithText("Series number (e.g. 3)").performScrollTo().performTextClearance()
        compose.onNodeWithText("Save details").performClick()
        compose.runOnIdle { assertEquals(null to null, changes.last()); assertEquals(2, changes.size) }
    }

    @Composable
    private fun TestJournal(
        books: List<Book> = emptyList(), message: String? = null,
        onDismissMessage: () -> Unit = {}, onApply: (Book, () -> Unit) -> Unit = { _, _ -> },
        onEdit: (Book, String, String, String, String, String?, String?, () -> Unit) -> Unit = { _, _, _, _, _, _, _, _ -> }
    ) {
        MoonToShelfApp(
            books = books, receiver = ReceiverUiState(), settings = SettingsUiState(), message = message, busy = false,
            onReceiverEnabledChange = {}, onSaveSettings = { _, _, _, _ -> }, onCopyEndpoint = {}, onCopyPassword = {},
            onImportEpub = {}, onAddBook = { _, _, _, _ -> }, onStartBook = { _, _ -> },
            onConfirm = { _, _, _, _ -> }, onEditTitle = { _, _, _ -> }, onMatchIsbn = { _, _ -> },
            onCorrectBook = { _, _, _, _, _ -> }, onEditMetadata = onEdit,
            onApplyFilenameHints = onApply, onExport = {}, onDismissMessage = onDismissMessage, onViewLicences = {}
        )
    }
}
