// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import za.co.raithlin.moontoshelf.EditionCatalogue
import za.co.raithlin.moontoshelf.core.*

private data class CatalogueRequest(val query: String, val work: CatalogueWork?, val offset: Int, val attempt: Int = 0)

/** Mount only following an explicit Find edition action; mounting performs the initial search. */
@Composable
fun EditionPicker(
    book: Book,
    catalogue: EditionCatalogue,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSelectEdition: (Book, CatalogueEdition, String, () -> Unit) -> Unit,
) {
    var query by rememberSaveable(book.id) { mutableStateOf(GoodreadsSearch.queryFor(book)) }
    var request by remember(book.id, catalogue) {
        mutableStateOf(CatalogueRequest(GoodreadsSearch.queryFor(book), null, 0))
    }
    var works by remember(book.id, catalogue) { mutableStateOf(emptyList<CatalogueWork>()) }
    var editions by remember(book.id, catalogue) { mutableStateOf(emptyList<CatalogueEdition>()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var nextOffset by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    val latestBusy by rememberUpdatedState(busy)
    val scope = rememberCoroutineScope()
    val disabled = busy || saving

    LaunchedEffect(request, catalogue) {
        loading = true
        failed = false
        hasMore = false
        try {
            if (request.work == null) {
                val page = catalogue.search(request.query, request.offset)
                currentCoroutineContext().ensureActive()
                works = if (request.offset == 0) page.items else (works + page.items).distinctBy { it.key }
                nextOffset = page.offset + page.items.size
                hasMore = page.hasMore && page.items.isNotEmpty()
            } else {
                val page = catalogue.editions(requireNotNull(request.work), request.offset)
                currentCoroutineContext().ensureActive()
                editions = if (request.offset == 0) page.items else (editions + page.items).distinctBy { it.key }
                nextOffset = page.offset + page.items.size
                hasMore = page.hasMore && page.items.isNotEmpty()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            failed = true
        } finally {
            // A cancelled, older request must not clear the replacement request's loading state.
            if (currentCoroutineContext().isActive) loading = false
        }
    }

    fun useIsbn(edition: CatalogueEdition, isbn: String) {
        if (latestBusy || saving) return
        saving = true // Synchronous guard before the parent has recomposed with busy=true.
        onSelectEdition(book, edition, isbn) { onDismiss() }
        scope.launch {
            delay(600)
            while (latestBusy) delay(100)
            saving = false // No onSaved means the picker stays open, permitting a deliberate retry.
        }
    }

    Dialog(onDismissRequest = { if (!disabled) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().padding(12.dp).widthIn(max = 640.dp).fillMaxHeight(0.94f), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp).imePadding()) {
                Text("Find edition", style = MaterialTheme.typography.headlineSmall)
                Text("Open Library · title/author query sent on search; only visible covers requested", style = MaterialTheme.typography.bodySmall)
                Text("Catalogue metadata is from Open Library, not Goodreads.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(query, { query = it }, label = { Text("Search terms") }, enabled = !disabled,
                    modifier = Modifier.fillMaxWidth(), maxLines = 3)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(enabled = !disabled && query.isNotBlank() && query.length <= GoodreadsSearch.MAX_QUERY_LENGTH,
                        onClick = {
                            works = emptyList(); editions = emptyList()
                            request = CatalogueRequest(query.trim(), null, 0, request.attempt + 1)
                        }) { Text("Search") }
                    if (request.work != null) TextButton(enabled = !disabled, onClick = {
                        editions = emptyList()
                        request = CatalogueRequest(request.query, null, 0, request.attempt + 1)
                    }) { Text("Back to works") }
                }
                Text(if (book.isbn.isBlank()) "No ISBN saved locally." else "Current saved ISBN: ${book.isbn}")
                Text("Use ISBN updates the local title, author and ISBN from the selected edition. If its author is unavailable, your existing author is kept. Reading history, sync filename and series stay unchanged.", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (request.work == null) {
                        items(works, key = { it.key }) { work ->
                            Column {
                                CatalogueCover(work.coverId, work.title, catalogue)
                                Text(work.title, style = MaterialTheme.typography.titleMedium)
                                Text(work.authors.joinToString(", ").ifBlank { "Author unavailable" })
                                TextButton(enabled = !disabled && !loading, onClick = {
                                    editions = emptyList()
                                    request = CatalogueRequest(request.query, work, 0)
                                }) { Text("Show editions") }
                            }
                        }
                    } else {
                        items(editions, key = { it.key }) { edition ->
                            Column {
                                CatalogueCover(edition.coverId, edition.title, catalogue)
                                Text(edition.title, style = MaterialTheme.typography.titleMedium)
                                Text(edition.authors.joinToString(", ").ifBlank { "Author unavailable" })
                                Text("Publisher: ${edition.publishers.joinToString(", ").ifBlank { "unavailable" }}")
                                Text("Published: ${edition.published ?: "unavailable"}")
                                Text("Format: ${edition.format ?: "unavailable"}")
                                Text("Languages: ${edition.languages.joinToString(", ").ifBlank { "unavailable" }}")
                                val choices = CatalogueIsbns.choices(edition.isbns)
                                if (choices.isEmpty()) {
                                    Text("No valid ISBN available")
                                    TextButton(onClick = {}, enabled = false) { Text("Use ISBN") }
                                } else {
                                    if (choices.size > 1) Text("Choose the ISBN printed in your edition:")
                                    choices.forEach { isbn ->
                                        TextButton(enabled = !disabled, onClick = { useIsbn(edition, isbn) }) { Text("Use ISBN $isbn") }
                                    }
                                }
                            }
                        }
                    }
                    if (loading) item { Text("Loading catalogue…"); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    if (failed) item {
                        Text("Could not load catalogue results. Try again.")
                        TextButton(enabled = !disabled, onClick = { request = request.copy(attempt = request.attempt + 1) }) { Text("Retry") }
                    }
                    if (!loading && !failed && (if (request.work == null) works.isEmpty() else editions.isEmpty())) {
                        item { Text(if (request.work == null) "No works found. Edit the search terms and try again." else "No editions found for this work.") }
                    }
                    if (hasMore && !loading) item {
                        TextButton(enabled = !disabled, onClick = { request = request.copy(offset = nextOffset) }) { Text("Next page") }
                    }
                }
                TextButton(enabled = !disabled, onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun CatalogueCover(id: Long?, title: String, catalogue: EditionCatalogue) {
    var bitmap by remember(id, catalogue) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(id, catalogue) {
        bitmap = null
        if (id != null) {
            try {
                val result = catalogue.cover(id)
                currentCoroutineContext().ensureActive()
                bitmap = result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { /* Optional cover failure does not prevent choosing an ISBN. */ }
        }
    }
    val cover = bitmap
    if (cover == null) Text("Cover unavailable", modifier = Modifier.heightIn(min = 48.dp))
    else Image(cover.asImageBitmap(), "Cover of $title", Modifier.size(72.dp, 96.dp), contentScale = ContentScale.Fit)
}
