package za.co.raithlin.moontoshelf

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.Book
import za.co.raithlin.moontoshelf.core.ReadingStatus
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BookControlsUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val repository get() = (compose.activity.application as MoonToShelfApplication).repository
    private fun clickControl(description: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(description))
        compose.onNodeWithContentDescription(description).performClick()
    }
    private fun fixture(reading: Boolean = false): Book {
        val filename = "synthetic_filename_${UUID.randomUUID()}.epub"
        val book = repository.add(filename.removeSuffix(".epub"), "", "", filename)
        if (reading) repository.start(book, LocalDate.now().toString())
        return repository.books.value.first { it.id == book.id }
    }

    @Test fun bookTitleCanBeEditedDirectlyWithoutChangingItsFilenameOrReadingRecord() {
        val book = fixture()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(book.title))
        compose.waitForIdle()
        if (compose.onAllNodesWithContentDescription("Hide actions for ${book.title}").fetchSemanticsNodes().isEmpty()) {
            clickControl("Show actions for ${book.title}")
        }
        clickControl("Edit title for ${book.title}")
        compose.onNodeWithText("Book title").performTextClearance()
        compose.onNodeWithText("Book title").performTextInput("A checked synthetic title")
        compose.onNodeWithText("Save title").performClick()
        compose.waitUntil(10_000) { repository.books.value.first { it.id == book.id }.title == "A checked synthetic title" }
        val saved = repository.books.value.first { it.id == book.id }
        assertEquals(book.filename, saved.filename)
        assertEquals(book.status, saved.status)
        assertEquals(book.startedOn, saved.startedOn)
        assertEquals(book.lastReceivedAt, saved.lastReceivedAt)
        compose.onNodeWithText("Save title").assertDoesNotExist()
    }

    @Test fun statusControlsCanBeMinimisedAndCloseAfterAnExplicitConfirmation() {
        val book = fixture(reading = true)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(book.title))
        compose.waitForIdle()
        if (compose.onAllNodesWithContentDescription("Hide actions for ${book.title}").fetchSemanticsNodes().isEmpty()) {
            clickControl("Show actions for ${book.title}")
        }
        val controls = "Status controls for ${book.title}"
        compose.onNodeWithContentDescription(controls).assertDoesNotExist()
        clickControl("Show status controls for ${book.title}")
        compose.onNode(hasText("Still reading") and hasAnyAncestor(hasContentDescription(controls))).performScrollTo().performClick()
        assertEquals(book.version, repository.books.value.first { it.id == book.id }.version)
        compose.onNodeWithText("Confirm still reading").performScrollTo().performClick()
        compose.waitUntil(10_000) { repository.books.value.first { it.id == book.id }.version > book.version }
        compose.onNodeWithContentDescription(controls).assertDoesNotExist()
        assertEquals(ReadingStatus.READING, repository.books.value.first { it.id == book.id }.status)
        clickControl("Show status controls for ${book.title}")
        clickControl("Hide status controls for ${book.title}")
        compose.onNodeWithContentDescription(controls).assertDoesNotExist()
        compose.onNodeWithContentDescription("Show status controls for ${book.title}").assertExists()
    }
}
