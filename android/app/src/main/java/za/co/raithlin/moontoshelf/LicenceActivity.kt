// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

class LicenceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val names = assets.list("licenses").orEmpty().sorted()
        setContent {
            var selected by remember { mutableStateOf<String?>(null) }
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.statusBarsPadding().navigationBarsPadding()) {
                        item { Text("Licences and privacy", style = MaterialTheme.typography.headlineMedium) }
                        item { Text("MoonToShelf · ${stringResource(R.string.publisher_name)}") }
                        item { Text("Original code: GPL-3.0-or-later. Third-party components retain their own licences. This is a beta tester build, not an F-Droid release.") }
                        item { Text("Books and reading records stay in private app storage. Credentials are encrypted with Android Keystore. Cloud backup and device-transfer copying are excluded. CSV export is user-selected; it is not a full database backup. No analytics, automatic Goodreads updates or active upstream relay.") }
                        item { Text("Optional edition search opens your browser only when you choose a search. The displayed search terms are sent to Goodreads, or to DuckDuckGo for web search, and may remain in browser history. No edition is matched automatically; return to confirm its ISBN. The app does not access browser cookies or Goodreads credentials.") }
                        item { Text("In-app edition lookup uses Open Library (Internet Archive). Choosing Find edition sends the title/author query to its catalogue; visible cover images are requested from its cover service. Use ISBN imports the selected edition's title, available author and chosen ISBN locally. Sync identity, series and reading history are retained. Catalogue records can be incomplete or incorrect: check publisher, format and date. Searches do not send reading history, sync filenames or receiver credentials.") }
                        item { TextButton(onClick = { finish() }) { Text("Back to journal") } }
                        names.forEach { name -> item {
                            TextButton(onClick = { selected = if (selected == name) null else name }) { Text(name) }
                            if (selected == name) {
                                val text = remember(name) { assets.open("licenses/$name").bufferedReader().use { it.readText() } }
                                SelectionContainer { Text(text, style = MaterialTheme.typography.bodySmall) }
                            }
                        } }
                    }
                }
            }
        }
    }
}
