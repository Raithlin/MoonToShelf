// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.Book
import za.co.raithlin.moontoshelf.core.ReadingRules
import za.co.raithlin.moontoshelf.core.ReadingStatus
import za.co.raithlin.moontoshelf.ui.*
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ReviewCueUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pendingReviewHasCountBadgeAndReasonUntilItsStatusIsConfirmed() {
        val start = LocalDate.now().minusDays(1).toString()
        var book by mutableStateOf(Book(9501, "Synthetic pending review", filename = "synthetic.epub",
            status = ReadingStatus.REVIEW, startedOn = start, lastStartedOn = start))
        compose.setContent {
            MoonToShelfApp(
                books = listOf(book), receiver = ReceiverUiState(), settings = SettingsUiState(), message = null, busy = false,
                onReceiverEnabledChange = {}, onSaveSettings = { _, _, _, _ -> }, onCopyEndpoint = {}, onCopyPassword = {},
                onImportEpub = {}, onAddBook = { _, _, _, _ -> }, onStartBook = { _, _ -> },
                onConfirm = { snapshot, status, date, onSaved -> book = ReadingRules.confirm(snapshot, status, date); onSaved() },
                onEditTitle = { _, _, _ -> }, onMatchIsbn = { _, _ -> }, onCorrectBook = { _, _, _, _, _ -> },
                onEditMetadata = { _, _, _, _, _, _, _, _ -> }, onApplyFilenameHints = { _, _ -> },
                onExport = {}, onDismissMessage = {}, onViewLicences = {},
            )
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Needs review (1)"))
        compose.onNodeWithText("Needs review (1)").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Status confirmation needed"))
        compose.onNodeWithText("Status confirmation needed").assertIsDisplayed()
        compose.onNodeWithText("Another book was marked as being read. Confirm this book’s status.").assertExists()
        val controls = "Status controls for Synthetic pending review"
        compose.onNode(hasText("Still reading") and hasAnyAncestor(hasContentDescription(controls))).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(ReadingStatus.REVIEW, book.status) }
        compose.onNodeWithText("Confirm still reading").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(ReadingStatus.READING, book.status) }
        compose.onNodeWithText("Needs review (0)").assertDoesNotExist()
        compose.onNodeWithText("Needs review (1)").assertDoesNotExist()
        compose.onNodeWithText("Nothing waiting for review", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Status confirmation needed").assertDoesNotExist()
    }
}
