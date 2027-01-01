// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import android.content.Intent
import android.net.Uri
import za.co.raithlin.moontoshelf.core.BookSearchDestination
import za.co.raithlin.moontoshelf.core.GoodreadsSearch

/** Constructs an intent only. The caller handles launch failures and user feedback. */
object GoodreadsBrowser {
    fun intent(query: String, destination: BookSearchDestination): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(GoodreadsSearch.url(query, destination))).apply {
            // setSelector controls resolution without replacing the VIEW URI sent to the browser.
            // https://developer.android.com/reference/android/content/Intent#setSelector(android.content.Intent)
            selector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
        }
}
