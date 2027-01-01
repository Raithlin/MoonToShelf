package za.co.raithlin.moontoshelf

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class JournalUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun journalSettingsAndManualBookEntryUseRealRepository() {
        compose.onNodeWithText("MoonToShelf").assertExists()
        compose.onNodeWithText("By Metcalfe Software").assertExists()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithContentDescription("Enable local receiver").assertExists()
        compose.onNodeWithText("Save settings").performScrollTo().assertExists()
        compose.onNodeWithText("Journal").performClick()
        compose.onNodeWithText("Add a book manually").performScrollTo().performClick()
        val title = "Synthetic UI book ${UUID.randomUUID()}"
        compose.onNodeWithText("Title (required)").performTextInput(title)
        compose.onNodeWithText("Moon+ filename (required)").performTextInput("ui-${UUID.randomUUID()}.epub")
        compose.onNodeWithText("Add book").performClick()
        compose.waitUntil(10_000) {
            (compose.activity.application as MoonToShelfApplication).repository.books.value.any { it.title == title }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title))
        compose.onNodeWithText(title).assertIsDisplayed()
    }
}
