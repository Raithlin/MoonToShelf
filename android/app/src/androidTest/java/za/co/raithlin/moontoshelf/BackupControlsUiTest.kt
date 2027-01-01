// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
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
class BackupControlsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun exportRequiresExplicitActionEvenForAnEmptyLibrary() {
        var exports = 0
        compose.setContent { Journal(onExportLibrary = { exports++ }) }
        scrollTo("Export library backup")
        compose.runOnIdle { assertEquals(0, exports) }
        compose.onNodeWithText("Export library backup").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, exports) }
    }

    @Test fun backupAndCsvCallbacksRemainSeparate() {
        var backups = 0
        val csv = mutableListOf<Boolean>()
        compose.setContent { Journal(books = listOf(book), onExport = { csv += it }, onExportLibrary = { backups++ }) }
        scrollTo("Export Goodreads CSV")
        compose.onNodeWithText("Export Goodreads CSV").performClick()
        scrollTo("Export reading log")
        compose.onNodeWithText("Export reading log").performClick()
        compose.runOnIdle { assertEquals(listOf(true, false), csv); assertEquals(0, backups) }
        scrollTo("Export library backup")
        compose.onNodeWithText("Export library backup").performClick()
        compose.runOnIdle { assertEquals(listOf(true, false), csv); assertEquals(1, backups) }
    }

    @Test fun restoreInEmptyStoppedLibraryRequiresConfirmationAndCancelDoesNothing() {
        var restores = 0
        compose.setContent { Journal(onRestoreLibrary = { restores++ }) }
        scrollTo("Restore library backup")
        compose.onNodeWithText("Restore library backup").assertIsEnabled().performClick()
        compose.onNode(isDialog()).assertExists()
        compose.onNode(hasText("Restore library backup") and hasAnyAncestor(isDialog())).assertExists()
        compose.onNode(hasText("private book metadata", substring = true) and hasAnyAncestor(isDialog())).assertExists()
        compose.onNode(hasText("only into an empty library", substring = true) and hasAnyAncestor(isDialog())).assertExists()
        compose.onNodeWithText("Choose backup").assertIsEnabled()
        compose.runOnIdle { assertEquals(0, restores) }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, restores) }
        compose.onNodeWithText("Restore library backup").performClick()
        compose.onNodeWithText("Choose backup").performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, restores) }
    }

    @Test fun nonEmptyLibraryDisablesRestoreButNotExport() {
        compose.setContent { Journal(books = listOf(book)) }
        scrollTo("Restore library backup")
        compose.onNodeWithText("Restore library backup").assertIsNotEnabled()
        scrollTo("Export library backup")
        compose.onNodeWithText("Export library backup").assertIsEnabled()
    }

    @Test fun runningReceiverDisablesRestoreButNotExport() {
        compose.setContent { Journal(receiver = ReceiverUiState(running = true)) }
        scrollTo("Restore library backup")
        compose.onNodeWithText("Restore library backup").assertIsNotEnabled()
        scrollTo("Export library backup")
        compose.onNodeWithText("Export library backup").assertIsEnabled()
    }

    @Test fun busyDisablesBothBackupActions() {
        compose.setContent { Journal(busy = true) }
        scrollTo("Export library backup")
        compose.onNodeWithText("Export library backup").assertIsNotEnabled()
        scrollTo("Restore library backup")
        compose.onNodeWithText("Restore library backup").assertIsNotEnabled()
    }

    @Test fun confirmationRechecksReceiverState() {
        val receiver = mutableStateOf(ReceiverUiState())
        compose.setContent { Journal(receiver = receiver.value) }
        scrollTo("Restore library backup")
        compose.onNodeWithText("Restore library backup").performClick()
        compose.runOnIdle { receiver.value = ReceiverUiState(running = true) }
        compose.onNodeWithText("Choose backup").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").performClick()
    }

    @Test fun footerExplainsPrivacyAndSafeMigration() {
        compose.setContent { Journal() }
        listOf("book metadata, reading history and audits", "plaintext private JSON", "No book files, credentials or settings",
            "CSV is not a migration backup", "Stop the receiver first", "Do not uninstall the old app").forEach {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(it, substring = true))
            compose.onNodeWithText(it, substring = true).assertExists()
        }
    }

    private fun scrollTo(label: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
    }

    private val book = Book(9901, "Synthetic backup book", isbn = "9780306406157", filename = "synthetic.epub")

    @Composable private fun Journal(books: List<Book> = emptyList(), receiver: ReceiverUiState = ReceiverUiState(),
        busy: Boolean = false, onExport: (Boolean) -> Unit = { fail("Backup must not invoke CSV export") },
        onExportLibrary: () -> Unit = {}, onRestoreLibrary: () -> Unit = { fail("Restore must require explicit confirmation") }) {
        MoonToShelfApp(books = books, receiver = receiver, settings = SettingsUiState(), message = null, busy = busy,
            onReceiverEnabledChange = { fail("Backup must not change the receiver") },
            onSaveSettings = { _, _, _, _ -> }, onCopyEndpoint = {}, onCopyPassword = {},
            onImportEpub = {}, onAddBook = { _, _, _, _ -> }, onStartBook = { _, _ -> },
            onConfirm = { _, _, _, _ -> }, onEditTitle = { _, _, _ -> }, onMatchIsbn = { _, _ -> },
            onCorrectBook = { _, _, _, _, _ -> }, onEditMetadata = { _, _, _, _, _, _, _, _ -> },
            onApplyFilenameHints = { _, _ -> }, onExport = onExport, onDismissMessage = {}, onViewLicences = {},
            onExportLibrary = onExportLibrary, onRestoreLibrary = onRestoreLibrary)
    }
}
