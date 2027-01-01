// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.BookSearchDestination

/** Platform intent construction only; never launches a browser or makes a request. */
@RunWith(AndroidJUnit4::class)
class GoodreadsBrowserTest {
    @Test fun platformSelectorTargetsBrowserWhilePreservingViewUri() {
        for (destination in BookSearchDestination.entries) {
            val intent = GoodreadsBrowser.intent("Synthetic café &/# +", destination)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals("https", intent.data?.scheme)
            assertEquals(if (destination == BookSearchDestination.GOODREADS) "www.goodreads.com" else "duckduckgo.com", intent.data?.host)
            assertNull(intent.data?.fragment)
            assertEquals(if (destination == BookSearchDestination.GOODREADS) "Synthetic café &/# +" else "site:goodreads.com/book/show Synthetic café &/# +", intent.data?.getQueryParameter("q"))
            assertNull(intent.`package`)
            assertNull(intent.component)
            assertNull(intent.extras)
            assertEquals(0, intent.flags)
            val selector = requireNotNull(intent.selector)
            assertEquals(Intent.ACTION_MAIN, selector.action)
            assertEquals(setOf(Intent.CATEGORY_APP_BROWSER), selector.categories)
            assertNull(selector.data)
            assertNull(selector.`package`)
            assertNull(selector.component)
            // Android's parcel round-trip must retain both the URI and selector.
            val parcel = android.os.Parcel.obtain()
            try {
                intent.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                val restored = Intent.CREATOR.createFromParcel(parcel)
                assertEquals(intent.data, restored.data)
                assertEquals(Intent.ACTION_VIEW, restored.action)
                assertEquals(Intent.ACTION_MAIN, restored.selector?.action)
                assertEquals(setOf(Intent.CATEGORY_APP_BROWSER), restored.selector?.categories)
            } finally { parcel.recycle() }
        }
    }

    @Test fun invalidQueryIsRejectedBeforeAnIntentCanBeReturned() {
        for (query in listOf("", "a".repeat(1001), "bad\u0000")) {
            assertThrows(IllegalArgumentException::class.java) {
                GoodreadsBrowser.intent(query, BookSearchDestination.GOODREADS)
            }
        }
    }
}
