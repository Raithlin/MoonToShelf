// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import android.app.Activity
import android.app.Instrumentation
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class GoodreadsSearchActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun openSearch(title: String) {
        val actions = "Show actions for $title"
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title))
        if (compose.onAllNodesWithContentDescription("Hide actions for $title").fetchSemanticsNodes().isEmpty()) {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(actions))
            compose.onNodeWithContentDescription(actions).performClick()
        }
        val search = "Search Goodreads in browser for $title"
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(search))
        compose.onNodeWithContentDescription(search).performClick()
    }

    @Test fun realActivityDispatchesSearchWithoutChangingTheBook() {
        val repository = (compose.activity.application as MoonToShelfApplication).repository
        val identifier = UUID.randomUUID().toString()
        val title = "Synthetic lookup $identifier"
        val before = repository.add(title, "Synthetic Author", "", "synthetic-lookup-$identifier.epub")
        var captured: Intent? = null
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action == Intent.ACTION_VIEW && intent.data?.host == "www.goodreads.com") {
                    captured = Intent(intent)
                    return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
                return null
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            openSearch(title)
            compose.onNodeWithText("Search Goodreads").performClick()
            compose.runOnIdle {
                assertNotNull("Activity must dispatch the search", captured)
                assertEquals("$title Synthetic Author", captured!!.data!!.getQueryParameter("q"))
                assertEquals(before, repository.books.value.single { it.id == before.id })
            }
        } finally { instrumentation.removeMonitor(monitor) }
    }

    @Test fun unavailableBrowserKeepsTheSearchEditableWithoutChangingTheBook() {
        val repository = (compose.activity.application as MoonToShelfApplication).repository
        val identifier = UUID.randomUUID().toString()
        val title = "Synthetic unavailable browser $identifier"
        val before = repository.add(title, "Synthetic Author", "", "synthetic-no-browser-$identifier.epub")
        var attempts = 0
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action == Intent.ACTION_VIEW && intent.data?.host == "www.goodreads.com") {
                    attempts++
                    throw ActivityNotFoundException("Synthetic missing-browser regression")
                }
                return null
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            openSearch(title)
            compose.onNodeWithText("Search Goodreads").performClick()
            compose.onNodeWithText("Search Goodreads").assertExists()
            compose.runOnIdle {
                assertEquals(1, attempts)
                assertEquals(before, repository.books.value.single { it.id == before.id })
            }
        } finally { instrumentation.removeMonitor(monitor) }
    }
}
