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
import za.co.raithlin.moontoshelf.core.ReadingStatus
import za.co.raithlin.moontoshelf.ui.*
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class StartDateUiTest {
    @get:Rule val compose = createComposeRule()
    private fun click(text: String) {
        // Re-anchor after disclosure/status changes alter virtualised item heights.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).performClick()
    }
    private fun fixture() = Book(id = 8001, title = "Synthetic start", isbn = "9780306406157", filename = "synthetic.epub",
        firstReceivedAt = "2026-01-02T12:00:00Z", lastReceivedAt = "2026-01-10T12:00:00Z")

    @Test fun firstSyncIsSuggestedButOnlyExplicitStartCommitsIt() {
        val starts = mutableListOf<String>()
        compose.setContent { Journal(fixture()) { _, date -> starts += date } }
        compose.onNodeWithText("Start reading").assertDoesNotExist()
        compose.onNodeWithText("Edit title").assertDoesNotExist()
        compose.onNodeWithText("Correct status / dates").assertDoesNotExist()
        compose.onNodeWithText("Edit details / edition").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("Show actions for Synthetic start"))
        compose.onNodeWithText("File: synthetic.epub").assertExists()
        click("Actions")
        compose.onNodeWithContentDescription("Hide actions for Synthetic start").assertExists()
        compose.onNodeWithText("Suggested start date: 2026-01-02 · first sync").assertExists()
        compose.onNodeWithText("Started on").assertDoesNotExist()
        compose.runOnIdle { assertTrue(starts.isEmpty()) }
        click("Start reading")
        compose.runOnIdle { assertEquals(listOf("2026-01-02"), starts) }
    }

    @Test fun editedDateSurvivesBackgroundUploadAndActionsCollapse() {
        var book by mutableStateOf(fixture().copy(firstReceivedAt = null))
        val starts = mutableListOf<String>()
        compose.setContent { Journal(book) { _, date -> starts += date } }
        click("Actions")
        click("Change date")
        compose.onNodeWithText("Started on").performScrollTo().performTextReplacement("2026-01-03")
        compose.runOnIdle { book = book.copy(version = book.version + 1, firstReceivedAt = "2026-01-02T12:00:00Z", lastReceivedAt = "2026-02-01T12:00:00Z") }
        compose.onNodeWithText("Chosen start date: 2026-01-03").assertExists()
        click("Hide actions")
        compose.onNodeWithText("Start reading").assertDoesNotExist()
        click("Actions")
        compose.onNodeWithText("Chosen start date: 2026-01-03").assertExists()
        click("Start reading")
        compose.runOnIdle { assertEquals(listOf("2026-01-03"), starts) }
    }

    @Test fun pausedBookSuggestsTodayRatherThanOriginalFirstSync() {
        val starts = mutableListOf<String>()
        compose.setContent { Journal(fixture().copy(status = ReadingStatus.PAUSED, startedOn = "2026-01-02")) { _, date -> starts += date } }
        click("Actions")
        compose.onNodeWithText("Suggested resume date: ${LocalDate.now()} · today").assertExists()
        compose.runOnIdle { assertTrue(starts.isEmpty()) }
        click("Resume reading")
        compose.runOnIdle { assertEquals(listOf(LocalDate.now().toString()), starts) }
    }

    @Test fun oldStartEditIsNotRestoredAsAResumeDateAfterActionsWereHidden() {
        var book by mutableStateOf(fixture())
        val starts = mutableListOf<String>()
        compose.setContent { Journal(book) { _, date -> starts += date } }
        click("Actions")
        click("Change date")
        compose.onNodeWithText("Started on").performScrollTo().performTextReplacement("2026-01-03")
        click("Hide actions")
        compose.runOnIdle { book = book.copy(status = ReadingStatus.PAUSED, startedOn = "2026-01-02", lastStartedOn = "2026-01-02", version = book.version + 1) }
        click("Actions")
        compose.onNodeWithText("Suggested resume date: ${LocalDate.now()} · today").assertExists()
        click("Resume reading")
        compose.runOnIdle { assertEquals(listOf(LocalDate.now().toString()), starts) }
    }

    @Test fun invalidEditedDateCannotStart() {
        compose.setContent { Journal(fixture()) { _, _ -> fail("Invalid date must not be submitted") } }
        click("Actions")
        click("Change date")
        compose.onNodeWithText("Started on").performScrollTo().performTextReplacement("2026-02-30")
        compose.onNodeWithText("Start reading").assertIsNotEnabled()
    }

    @Composable private fun Journal(book: Book, onStart: (Book, String) -> Unit) {
        MoonToShelfApp(books = listOf(book), receiver = ReceiverUiState(), settings = SettingsUiState(), message = null, busy = false,
            onReceiverEnabledChange = {}, onSaveSettings = { _, _, _, _ -> }, onCopyEndpoint = {}, onCopyPassword = {},
            onImportEpub = {}, onAddBook = { _, _, _, _ -> }, onStartBook = onStart,
            onConfirm = { _, _, _, _ -> }, onEditTitle = { _, _, _ -> }, onMatchIsbn = { _, _ -> },
            onCorrectBook = { _, _, _, _, _ -> }, onEditMetadata = { _, _, _, _, _, _, _, _ -> },
            onApplyFilenameHints = { _, _ -> }, onExport = {}, onDismissMessage = {}, onViewLicences = {})
    }
}
