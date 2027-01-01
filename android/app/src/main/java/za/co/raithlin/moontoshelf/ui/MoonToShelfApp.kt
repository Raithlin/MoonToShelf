// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.ui

import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import za.co.raithlin.moontoshelf.core.FilenameMetadata
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import za.co.raithlin.moontoshelf.core.Book
import za.co.raithlin.moontoshelf.core.BookSearchDestination
import za.co.raithlin.moontoshelf.core.GoodreadsSearch
import za.co.raithlin.moontoshelf.R
import za.co.raithlin.moontoshelf.core.ReadingStatus
import za.co.raithlin.moontoshelf.core.Isbn
import za.co.raithlin.moontoshelf.core.ReadingRules
import za.co.raithlin.moontoshelf.core.ReadingDateSuggestions

data class ReceiverUiState(val running: Boolean = false, val endpoint: String = "", val uploads: Long = 0, val error: String? = null)
data class SettingsUiState(val port: Int = 8765, val localUsername: String = "moontoshelf", val upstreamUrl: String = "", val upstreamUser: String = "", val hasUpstreamPassword: Boolean = false)

private val Paper = Color(0xFFF6F3EB)
private val Forest = Color(0xFF294E3C)
private val Ink = Color(0xFF242E28)
private val Cream = Color(0xFFFFFDF7)
private val JournalColours = lightColorScheme(
    primary = Forest, onPrimary = Cream, background = Paper, onBackground = Ink,
    surface = Cream, onSurface = Ink, surfaceVariant = Color(0xFFE9EDE3),
    onSurfaceVariant = Color(0xFF51594F), outline = Color(0xFF858D7F),
    error = Color(0xFF813B29)
)

@Composable
fun MoonToShelfApp(
    books: List<Book>, receiver: ReceiverUiState, settings: SettingsUiState,
    message: String?, busy: Boolean,
    onReceiverEnabledChange: (Boolean) -> Unit,
    onSaveSettings: (Int, String, String, String) -> Unit,
    onCopyEndpoint: () -> Unit, onCopyPassword: () -> Unit,
    onImportEpub: () -> Unit, onAddBook: (String, String, String, String) -> Unit,
    onStartBook: (Book, String) -> Unit,
    onConfirm: (Book, ReadingStatus, String?, () -> Unit) -> Unit,
    onEditTitle: (Book, String, () -> Unit) -> Unit,
    onMatchIsbn: (Book, String) -> Unit,
    onCorrectBook: (Book, ReadingStatus, String?, String?, () -> Unit) -> Unit,
    onEditMetadata: (Book, String, String, String, String, String?, String?, () -> Unit) -> Unit,
    onApplyFilenameHints: (Book, () -> Unit) -> Unit,
    onExport: (Boolean) -> Unit, onDismissMessage: () -> Unit, onViewLicences: () -> Unit,
    onSearchGoodreads: (String, BookSearchDestination) -> Boolean = { _, _ -> false },
    onFindEdition: (Book) -> Unit = {},
    editionAppliedVersions: Map<Long, Long> = emptyMap(),
    onExportLibrary: () -> Unit = {},
    onRestoreLibrary: () -> Unit = {}
) {
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val journalScroll = rememberLazyListState()
    val settingsScroll = rememberLazyListState()
    LaunchedEffect(settingsOpen) {
        if (settingsOpen) settingsScroll.scrollToItem(0)
    }
    var adding by remember { mutableStateOf(false) }
    var correcting by remember { mutableStateOf<Book?>(null) }
    var editing by remember { mutableStateOf<Book?>(null) }
    OperationFeedback(message, receiver.error, onDismissMessage)
    MaterialTheme(colorScheme = JournalColours) {
        Scaffold(containerColor = Paper, topBar = {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("MoonToShelf", fontFamily = FontFamily.Serif,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).semantics { heading() })
                    ReceiverIndicator(receiver) { settingsOpen = true }
                }
                Text(stringResource(R.string.app_description), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.publisher_credit), style = MaterialTheme.typography.labelSmall, color = Forest)
                HorizontalDivider(color = Ink)
            }
        }, bottomBar = {
            NavigationBar(containerColor = Cream) {
                NavigationBarItem(selected = !settingsOpen, onClick = { settingsOpen = false },
                    icon = { Text("J", fontFamily = FontFamily.Serif) }, label = { Text("Journal") })
                NavigationBarItem(selected = settingsOpen, onClick = { settingsOpen = true },
                    icon = { Text("S", fontFamily = FontFamily.Serif) }, label = { Text("Settings") })
            }
        }) { padding ->
            LazyColumn(
                state = if (settingsOpen) settingsScroll else journalScroll,
                modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (busy) item {
                    LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Working" })
                    Text("Working…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (settingsOpen) {
                    item { ReceiverSettings(receiver, settings, busy, onReceiverEnabledChange, onSaveSettings, onCopyEndpoint, onCopyPassword, onViewLicences) }
                } else {
                    val reviewBooks = books.filter { it.status == ReadingStatus.REVIEW }
                    if (reviewBooks.isNotEmpty()) item { SectionTitle("Needs review (${reviewBooks.size})") }
                    items(reviewBooks, key = { "review-${it.id}" }) { book ->
                        BookPanel(book, busy, onEditTitle, onApplyFilenameHints, onSearchGoodreads, reviewNotice = true, onFindEdition = onFindEdition, closeActionsVersion = editionAppliedVersions[book.id]) {
                            StatusSection(book, busy, onConfirm)
                            EditBookActions(busy, { onDismissMessage(); correcting = book }, { onDismissMessage(); editing = book })
                        }
                    }
                    item {
                        SectionTitle("Your library")
                        Spacer(Modifier.height(12.dp))
                        Action("Import EPUB", !busy, onImportEpub)
                        TextButton(onClick = { adding = true }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Add a book manually") }
                        Text("EPUB selection inspects local metadata. Find edition offers optional native Open Library lookup; Goodreads browser search is a separate backup.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (books.isEmpty()) item { Text("Your library is empty. Import an EPUB or add its details to begin.") }
                    items(books, key = { "library-${it.id}" }) { book ->
                        BookPanel(book, busy, onEditTitle, onApplyFilenameHints, onSearchGoodreads, onFindEdition = onFindEdition, closeActionsVersion = editionAppliedVersions[book.id]) {
                            if (book.status == ReadingStatus.UNSTARTED || book.status == ReadingStatus.PAUSED) {
                                StartForm(book, busy, onStartBook)
                            }
                            if (book.status == ReadingStatus.READING) {
                                Text("Only you can confirm a reading outcome.", style = MaterialTheme.typography.bodySmall)
                                StatusSection(book, busy, onConfirm)
                            }
                            if (book.isbn.isNullOrBlank()) MatchForm(book, busy, onMatchIsbn)
                            EditBookActions(busy, { onDismissMessage(); correcting = book }, { onDismissMessage(); editing = book })
                        }
                    }
                    item {
                        SectionTitle("Take your journal with you")
                        Text("Export files for your own records or a deliberate Goodreads import. Nothing is sent to Goodreads automatically.")
                        Spacer(Modifier.height(12.dp))
                        Surface(color = Color(0xFFF4ECD9)) {
                            Text("Before importing: review and re-import behaviour is unverified. Preservation of existing ratings, reviews, custom shelves and reading history has not been established. Check the file and back up your Goodreads library first.", Modifier.padding(16.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        Action("Export Goodreads CSV", !busy && books.isNotEmpty()) { onExport(true) }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { onExport(false) }, enabled = !busy && books.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Export reading log") }
                    }
                    item {
                        LibraryBackupPanel(books.isEmpty(), receiver.running, busy, onExportLibrary, onRestoreLibrary)
                    }
                }
                item { Text("On this device. Your decisions remain yours.", style = MaterialTheme.typography.bodySmall) }
            }
        }
        if (adding) AddBookDialog(busy, { adding = false }, onAddBook)
        correcting?.let { snapshot ->
            key(snapshot.id, snapshot.version) {
                CorrectionDialog(snapshot, busy, { correcting = null }) { status, start, end ->
                    onCorrectBook(snapshot, status, start, end) { correcting = null }
                }
            }
        }
        editing?.let { snapshot ->
            key(snapshot.id, snapshot.version) {
                MetadataDialog(snapshot, busy, { editing = null }) { title, author, isbn, filename, seriesTitle, seriesNumber ->
                    onEditMetadata(snapshot, title, author, isbn, filename, seriesTitle, seriesNumber) { editing = null }
                }
            }
        }
    }
}

@Composable
private fun LibraryBackupPanel(emptyLibrary: Boolean, receiverRunning: Boolean, busy: Boolean,
    onExportLibrary: () -> Unit, onRestoreLibrary: () -> Unit) {
    var confirmingRestore by remember { mutableStateOf(false) }
    val canRestore = emptyLibrary && !busy && !receiverRunning
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Library backup and restore")
        Text("Back up book metadata, reading history and audits as plaintext private JSON, saved where you choose. No book files, credentials or settings are included.",
            style = MaterialTheme.typography.bodySmall)
        Text("CSV is not a migration backup. Backup and restore happen only when you choose; the app makes no network request.",
            style = MaterialTheme.typography.bodySmall)
        Text("Do not uninstall the old app until you have verified that your backup is saved outside private app storage.",
            style = MaterialTheme.typography.bodySmall)
        Action("Export library backup", !busy, onExportLibrary)
        Text("Restore only into an empty library. Stop the receiver first.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { confirmingRestore = true }, enabled = canRestore,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Restore library backup") }
    }
    if (confirmingRestore) AlertDialog(
        onDismissRequest = { confirmingRestore = false },
        title = { Heading("Restore library backup") },
        text = {
            Text("Choose a trusted library backup. It contains private book metadata, reading history and audits in plaintext JSON. Restore is allowed only into an empty library with the receiver stopped; it does not merge libraries or restore book files, credentials or settings.")
        },
        confirmButton = {
            TextButton(onClick = {
                if (canRestore) {
                    confirmingRestore = false
                    onRestoreLibrary()
                }
            }, enabled = canRestore, modifier = Modifier.heightIn(min = 48.dp)) { Text("Choose backup") }
        },
        dismissButton = {
            TextButton(onClick = { confirmingRestore = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        })
}

@Composable
private fun ReceiverIndicator(receiver: ReceiverUiState, onOpenSettings: () -> Unit) {
    val label = when {
        receiver.error != null -> "Error"
        receiver.running -> "Running"
        else -> "Stopped"
    }
    val colour = if (receiver.running && receiver.error == null) Forest else JournalColours.error
    TextButton(onClick = onOpenSettings,
        colors = ButtonDefaults.textButtonColors(contentColor = colour),
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics {
            contentDescription = "Receiver ${label.lowercase()}"
        }) {
        Text("●", modifier = Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun OperationFeedback(message: String?, receiverError: String?, onConsumed: () -> Unit) {
    val context = LocalContext.current
    val consume by rememberUpdatedState(onConsumed)
    var toast by remember(context) { mutableStateOf<Toast?>(null) }
    LaunchedEffect(context, message) {
        if (message != null) {
            toast?.cancel()
            toast = Toast.makeText(context, message, Toast.LENGTH_SHORT).also { it.show() }
            consume()
        }
        // Acknowledgement changes message to null; do not cancel its native fade.
    }
    LaunchedEffect(context, receiverError) {
        if (receiverError != null) {
            toast?.cancel()
            toast = Toast.makeText(context, receiverError, Toast.LENGTH_SHORT).also { it.show() }
        }
    }
    DisposableEffect(context) { onDispose { toast?.cancel() } }
}

@Composable
private fun FilenameSuggestions(book: Book, busy: Boolean, onApply: (Book, () -> Unit) -> Unit) {
    val hints = remember(book.filename) { FilenameMetadata.suggest(book.filename) }
    var preview by remember(book.id) { mutableStateOf<Book?>(null) }
    if (hints != null && (book.title != hints.title ||
            (hints.author.isNotBlank() && book.author != hints.author) ||
            (hints.seriesTitle != null && (book.seriesTitle != hints.seriesTitle || book.seriesNumber != hints.seriesNumber)))) {
        TextButton(onClick = { preview = book }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Use filename suggestions")
        }
    }
    preview?.let { snapshot ->
        val proposed = FilenameMetadata.suggest(snapshot.filename) ?: return@let
        AlertDialog(onDismissRequest = { if (!busy) preview = null }, title = { Heading("Filename suggestions") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("These are editable filename hints, not verified book or edition metadata. Applying replaces the title and any suggested author or series; existing author and series are kept where no hint is supplied. Use Edit details / edition afterwards to correct them. The ISBN, sync filename and reading record stay unchanged.")
                Text("Current title: ${snapshot.title}")
                Text("Title: ${proposed.title}")
                Text("Author: ${proposed.author.ifBlank { snapshot.author }.ifBlank { "None" }}")
                Text("Series: ${proposed.seriesTitle ?: snapshot.seriesTitle ?: "None"}")
                Text("Series number: ${(if (proposed.seriesTitle != null) proposed.seriesNumber else snapshot.seriesNumber) ?: "None"}")
            } },
            confirmButton = { TextButton(onClick = { onApply(snapshot) { preview = null } }, enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp)) { Text("Apply suggestions") } },
            dismissButton = { TextButton(onClick = { preview = null }, enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } })
    }
}

@Composable
private fun Heading(text: String, large: Boolean = false) {
    Text(text, fontFamily = FontFamily.Serif,
        style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() })
}

@Composable
private fun SectionTitle(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(8.dp))
        Heading(text)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun Action(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(label) }
}

private fun ReadingStatus.label(): String = when (this) {
    ReadingStatus.UNSTARTED -> "Not started"
    ReadingStatus.READING -> "Still reading"
    ReadingStatus.REVIEW -> "Needs review"
    ReadingStatus.COMPLETED -> "Completed"
    ReadingStatus.PAUSED -> "Paused"
    ReadingStatus.DNF -> "Did not finish"
}

@Composable
private fun BookPanel(book: Book, busy: Boolean, onEditTitle: (Book, String, () -> Unit) -> Unit,
    onApplyFilenameHints: (Book, () -> Unit) -> Unit,
    onSearchGoodreads: (String, BookSearchDestination) -> Boolean,
    reviewNotice: Boolean = false, onFindEdition: (Book) -> Unit = {}, closeActionsVersion: Long? = null,
    content: @Composable ColumnScope.() -> Unit) {
    var editingTitle by remember(book.id) { mutableStateOf(false) }
    val missingIsbn = book.isbn.isBlank()
    var actionsExpanded by rememberSaveable(book.id) { mutableStateOf(reviewNotice || missingIsbn) }
    var previouslyMissingIsbn by rememberSaveable(book.id) { mutableStateOf(missingIsbn) }
    var handledCloseVersion by rememberSaveable(book.id) { mutableLongStateOf(0L) }
    LaunchedEffect(missingIsbn) {
        if (missingIsbn && !previouslyMissingIsbn) actionsExpanded = true
        previouslyMissingIsbn = missingIsbn
    }
    // Only a committed edition operation closes Actions, never an unrelated upload.
    LaunchedEffect(closeActionsVersion) {
        if (closeActionsVersion != null && closeActionsVersion != handledCloseVersion) {
            actionsExpanded = false
            handledCloseVersion = closeActionsVersion
        }
    }
    var searchOpen by rememberSaveable(book.id) { mutableStateOf(false) }
    // Keep edits outside the disclosure and independent of upload-driven versions.
    var searchQuery by rememberSaveable(book.id) { mutableStateOf(GoodreadsSearch.queryFor(book)) }
    val actionState = rememberSaveableStateHolder()
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (reviewNotice && book.status == ReadingStatus.REVIEW) {
                Surface(color = Color(0xFFFFE6AA), shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Status confirmation needed", style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() })
                        Text("Another book was marked as being read. Confirm this book’s status.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Heading(book.title.ifBlank { "Untitled book" })
            if (!book.author.isNullOrBlank()) Text(book.author.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!book.seriesTitle.isNullOrBlank()) Text("Series: ${book.seriesTitle}${book.seriesNumber?.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()}", style = MaterialTheme.typography.bodySmall)
            if (missingIsbn) {
                Surface(color = Color(0xFFFFE6AA), shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Missing ISBN", style = MaterialTheme.typography.titleSmall)
                        Text("Not ready for Goodreads export", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text(book.status.label(), color = Forest, style = MaterialTheme.typography.labelLarge)
            if (!book.isbn.isNullOrBlank()) Text("ISBN: ${book.isbn}", style = MaterialTheme.typography.bodySmall)
            if (!book.filename.isNullOrBlank()) Text("File: ${book.filename}", style = MaterialTheme.typography.bodySmall)
            if (book.percentage != null) Text("Last observed progress: ${book.percentage}% · not proof of completion", style = MaterialTheme.typography.bodySmall)
            if (!book.lastReceivedAt.isNullOrBlank()) Text("Last sync: ${book.lastReceivedAt}", style = MaterialTheme.typography.bodySmall)
            if (!book.startedOn.isNullOrBlank()) Text("Confirmed start: ${book.startedOn}", style = MaterialTheme.typography.bodySmall)
            if (!book.lastStartedOn.isNullOrBlank() && book.lastStartedOn != book.startedOn) Text("Last confirmed start / resume: ${book.lastStartedOn}", style = MaterialTheme.typography.bodySmall)
            if (!book.stoppedOn.isNullOrBlank()) Text("Confirmed stop: ${book.stoppedOn}", style = MaterialTheme.typography.bodySmall)
            if (!book.completedOn.isNullOrBlank()) Text("Confirmed completion: ${book.completedOn}", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { actionsExpanded = !actionsExpanded }, enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).semantics {
                    contentDescription = "${if (actionsExpanded) "Hide" else "Show"} actions for ${book.title}"
                }) { Text(if (actionsExpanded) "Hide actions" else "Actions") }
            if (actionsExpanded) actionState.SaveableStateProvider("actions-${book.status}-${book.lastStartedOn.orEmpty()}") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { editingTitle = true }, enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Edit title for ${book.title}" }) { Text("Edit title") }
                    FilenameSuggestions(book, busy, onApplyFilenameHints)
                    Text("Open Library search sends the title and author online", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { onFindEdition(book) }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                            contentDescription = "Find edition for ${book.title}"
                        }) { Text("Find edition") }
                    TextButton(onClick = { searchOpen = true }, enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp).semantics {
                            contentDescription = "Search Goodreads in browser for ${book.title}"
                        }) { Text("Search Goodreads in browser") }
                    content()
                }
            }
        }
    }
    if (searchOpen) EditionSearchDialog(searchQuery, { searchQuery = it }, { searchOpen = false }) { query, destination ->
        if (onSearchGoodreads(query, destination)) searchOpen = false
    }
    if (editingTitle) {
        var title by remember(book.id) { mutableStateOf(book.title) }
        AlertDialog(onDismissRequest = { if (!busy) editingTitle = false }, title = { Text("Edit book title") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("The filename is a starting hint. Editing the title keeps the original sync filename and reading record.")
                OutlinedTextField(title, { title = it }, label = { Text("Book title") }, enabled = !busy, modifier = Modifier.fillMaxWidth())
            } }, confirmButton = { TextButton(onClick = {
                onEditTitle(book, title.trim()) { editingTitle = false }
            }, enabled = !busy && title.isNotBlank()) { Text("Save title") } },
            dismissButton = { TextButton(onClick = { editingTitle = false }, enabled = !busy) { Text("Cancel") } })
    }
}

@Composable
private fun EditionSearchDialog(query: String, onQueryChange: (String) -> Unit, onDismiss: () -> Unit,
    onSearch: (String, BookSearchDestination) -> Unit) {
    val terms = query.trim().replace(Regex("\\s+"), " ")
    val error = when {
        terms.isEmpty() -> "Enter a title or author to search."
        query.length > GoodreadsSearch.MAX_QUERY_LENGTH -> "Use at most ${GoodreadsSearch.MAX_QUERY_LENGTH} characters."
        else -> null
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Heading("Search Goodreads in browser") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Opens your browser. Goodreads search sends these terms to Goodreads; web search sends them to DuckDuckGo to find Goodreads pages. Return here to confirm the exact edition ISBN. Nothing is matched or changed automatically.")
                OutlinedTextField(query, onQueryChange, label = { Text("Search terms") },
                    modifier = Modifier.fillMaxWidth(), isError = error != null,
                    supportingText = { Text(error ?: "${query.length}/${GoodreadsSearch.MAX_QUERY_LENGTH} characters · title and author only by default") })
            }
        }, confirmButton = {
            Column {
                TextButton(onClick = { onSearch(terms, BookSearchDestination.GOODREADS) }, enabled = error == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Search Goodreads") }
                TextButton(onClick = { onSearch(terms, BookSearchDestination.WEB) }, enabled = error == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Search web") }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Cancel") }
            }
        })
}

private fun validDate(value: String): Boolean = try {
    value.length == 10 && LocalDate.parse(value).toString() == value
} catch (_: Exception) { false }

private fun suggestedDate(book: Book): String = book.lastReceivedAt?.take(10)
    ?.takeIf(::validDate) ?: LocalDate.now().toString()

@Composable
private fun DateField(value: String, onChange: (String) -> Unit, label: String, enabled: Boolean) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true,
        supportingText = { Text("YYYY-MM-DD · editable; confirm the actual reading date") },
        isError = !validDate(value), enabled = enabled, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun StatusSection(book: Book, busy: Boolean, onConfirm: (Book, ReadingStatus, String?, () -> Unit) -> Unit) {
    var expanded by remember(book.id) { mutableStateOf(book.status == ReadingStatus.REVIEW) }
    TextButton(onClick = { expanded = !expanded }, enabled = !busy,
        modifier = Modifier.heightIn(min = 48.dp).semantics {
            contentDescription = "${if (expanded) "Hide" else "Show"} status controls for ${book.title}"
        }) { Text(if (expanded) "Hide status controls" else "Change status") }
    if (expanded) Column(Modifier.semantics { contentDescription = "Status controls for ${book.title}" }) {
        ReviewForm(book, busy) { snapshot, status, date ->
            onConfirm(snapshot, status, date) { expanded = false }
        }
    }
}

@Composable
private fun ReviewForm(book: Book, busy: Boolean, onConfirm: (Book, ReadingStatus, String?) -> Unit) {
    var outcome by remember(book.id, book.version) { mutableStateOf(ReadingStatus.COMPLETED) }
    var date by remember(book.id, book.version) { mutableStateOf(suggestedDate(book)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Text("What happened with this book?", style = MaterialTheme.typography.titleSmall)
        listOf(ReadingStatus.COMPLETED, ReadingStatus.READING, ReadingStatus.PAUSED, ReadingStatus.DNF).forEach { status ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .selectable(selected = outcome == status, enabled = !busy, role = Role.RadioButton, onClick = { outcome = status }),
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = outcome == status, onClick = null, enabled = !busy)
                Spacer(Modifier.width(12.dp))
                Text(status.label())
            }
        }
        if (outcome != ReadingStatus.READING) {
            Text("${if (book.lastReceivedAt?.take(10)?.let(::validDate) == true) "Suggested from latest sync" else "Suggested for today"}; edit if needed.", style = MaterialTheme.typography.bodySmall)
            DateField(date, { date = it }, if (outcome == ReadingStatus.COMPLETED) "Completion date" else "Stopped on", !busy)
        } else Text("Still reading leaves dates unchanged; the date field is not used.", style = MaterialTheme.typography.bodySmall)
        Action("Confirm ${outcome.label().lowercase()}", !busy && (outcome == ReadingStatus.READING || validDate(date))) {
            onConfirm(book, outcome, date.takeUnless { outcome == ReadingStatus.READING })
        }
    }
}

@Composable
private fun StartForm(book: Book, busy: Boolean, onStart: (Book, String) -> Unit) {
    val resume = book.status == ReadingStatus.PAUSED
    val suggestion = ReadingDateSuggestions.start(book)
    var chosenDate by rememberSaveable(book.id, book.status) { mutableStateOf<String?>(null) }
    var editingDate by rememberSaveable(book.id, book.status) { mutableStateOf(false) }
    val date = chosenDate ?: if (resume) LocalDate.now().toString() else suggestion.date.toString()
    val label = if (resume) "resume" else "start"
    Text(if (chosenDate != null) "Chosen $label date: $date"
        else "Suggested $label date: $date · ${if (!resume && suggestion.fromFirstReceipt) "first sync" else "today"}",
        style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { editingDate = !editingDate }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(if (editingDate) "Hide date editor" else "Change date")
    }
    if (editingDate) DateField(date, { chosenDate = it }, if (resume) "Resumed on" else "Started on", !busy)
    Action(if (resume) "Resume reading" else "Start reading", !busy && validDate(date)) { onStart(book, date) }
}

@Composable
private fun MatchForm(book: Book, busy: Boolean, onMatch: (Book, String) -> Unit) {
    var expanded by remember(book.id, book.version) { mutableStateOf(false) }
    var isbn by remember(book.id, book.version) { mutableStateOf("") }
    var confirmed by remember(book.id, book.version) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (expanded) "Cancel ISBN matching" else "Match an ISBN once") }
    if (expanded) {
        Text("Check the exact edition yourself. A valid ISBN checksum does not prove an edition match. This mapping is one-time.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(isbn, { isbn = it; confirmed = false }, label = { Text("Edition ISBN") }, enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(confirmed, enabled = !busy, role = Role.Checkbox, onClick = { confirmed = !confirmed }), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(confirmed, onCheckedChange = null, enabled = !busy)
            Spacer(Modifier.width(8.dp))
            Text("I confirm this ISBN belongs to this exact edition")
        }
        Action("Confirm ISBN match", !busy && confirmed && isbn.isNotBlank()) { onMatch(book, isbn.trim()) }
    }
}

@Composable
private fun ReceiverSettings(receiver: ReceiverUiState, settings: SettingsUiState, busy: Boolean,
    onReceiver: (Boolean) -> Unit, onSave: (Int, String, String, String) -> Unit,
    onCopyEndpoint: () -> Unit, onCopyPassword: () -> Unit, onViewLicences: () -> Unit) {
    var port by remember(settings.port) { mutableStateOf(settings.port.toString()) }
    var url by remember(settings.upstreamUrl) { mutableStateOf(settings.upstreamUrl) }
    var user by remember(settings.upstreamUser) { mutableStateOf(settings.upstreamUser) }
    // Deliberately not rememberSaveable: credentials must not enter saved instance state.
    var password by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Settings", large = true)
        SectionTitle("Local receiver")
        Text("The receiver is loopback only: for apps on this device. Optional native Open Library lookup sends the title and author online. The separate browser backup sends your chosen search terms to Goodreads or DuckDuckGo.")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (receiver.running) "Receiver running" else "Receiver stopped", Modifier.weight(1f))
            Switch(checked = receiver.running, onCheckedChange = onReceiver, enabled = !busy,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = "Enable local receiver" })
        }
        receiver.error?.let { Text(it, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (receiver.endpoint.isNotBlank()) {
            Text(receiver.endpoint.trimEnd('/'), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onCopyEndpoint, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Copy endpoint") }
        }
        Text("Receiver username: ${settings.localUsername}")
        Text("The receiver password is never shown here. Copy it only when setting up Moon+ Reader.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onCopyPassword, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Copy receiver password") }
        OutlinedTextField(port, { port = it }, label = { Text("Local port") }, enabled = !busy && !receiver.running,
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
            supportingText = { Text("Stop the receiver before changing its port.") })
        SectionTitle("Upstream passthrough")
        Text("Upstream passthrough not active in this foundation", color = MaterialTheme.colorScheme.error)
        Text("These are configuration drafts only. Saving them does not enable forwarding or make a network request.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(url, { url = it }, label = { Text("Upstream URL") }, enabled = !busy, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(user, { user = it }, label = { Text("Upstream username") }, enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text("Upstream password") }, enabled = !busy, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            supportingText = { Text(if (settings.hasUpstreamPassword) "A password is stored. Leave blank to retain it." else "No upstream password stored.") },
            modifier = Modifier.fillMaxWidth())
        Action("Save settings", !busy && port.toIntOrNull() != null) {
            port.toIntOrNull()?.let { onSave(it, url.trim(), user, password); password = "" }
        }
        TextButton(onClick = onViewLicences, modifier = Modifier.heightIn(min = 48.dp)) { Text("Licences and privacy") }
    }
}

@Composable
private fun EditBookActions(busy: Boolean, onCorrect: () -> Unit, onEdit: () -> Unit) {
    TextButton(onClick = onCorrect, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Correct status / dates") }
    TextButton(onClick = onEdit, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Edit details / edition") }
}

@Composable
private fun FormMessage(message: String?) {
    if (message != null) Text(message, color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun CorrectionDialog(book: Book, busy: Boolean, onDismiss: () -> Unit,
    onSave: (ReadingStatus, String?, String?) -> Unit) {
    var status by remember(book.id, book.version) { mutableStateOf(book.status.takeUnless { it == ReadingStatus.REVIEW } ?: ReadingStatus.READING) }
    var start by remember(book.id, book.version) { mutableStateOf(book.startedOn.orEmpty()) }
    var end by remember(book.id, book.version) { mutableStateOf(if (book.status == ReadingStatus.COMPLETED) book.completedOn.orEmpty() else book.stoppedOn.orEmpty()) }
    var error by remember(book.id, book.version) { mutableStateOf<String?>(null) }
    val needsStart = status != ReadingStatus.UNSTARTED
    val needsEnd = status in listOf(ReadingStatus.COMPLETED, ReadingStatus.PAUSED, ReadingStatus.DNF)
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Heading("Correct status / dates") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text(book.title) }
                item { Text("Choose the actual status yourself; it is never inferred from progress. Corrections are recorded in local history, not sent to Goodreads.") }
                items(listOf(ReadingStatus.UNSTARTED, ReadingStatus.READING, ReadingStatus.PAUSED, ReadingStatus.COMPLETED, ReadingStatus.DNF)) { choice ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(status == choice, enabled = !busy,
                        role = Role.RadioButton, onClick = { status = choice; error = null }), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(status == choice, onClick = null, enabled = !busy)
                        Spacer(Modifier.width(8.dp))
                        Text(choice.label())
                    }
                }
                if (needsStart) item { DateField(start, { start = it; error = null }, "Started on (required)", !busy) }
                if (needsEnd) item { DateField(end, { end = it; error = null }, if (status == ReadingStatus.COMPLETED) "Completed on (required)" else "Stopped on (required)", !busy) }
                if (status == ReadingStatus.UNSTARTED) item { Text("Warning: Not started clears the current reading dates. It does not delete the audit history.", color = MaterialTheme.colorScheme.error) }
                if (status == ReadingStatus.READING) item { Text("Still reading requires a start date. No end date will be saved.") }
                item { FormMessage(error) }
            }
        }, confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val startedOn = start.takeIf { needsStart && it.isNotBlank() }
                val endedOn = end.takeIf { needsEnd && it.isNotBlank() }
                try {
                    ReadingRules.correct(book, status, startedOn, endedOn)
                    error = null
                    onSave(status, startedOn, endedOn)
                } catch (invalid: IllegalArgumentException) {
                    error = invalid.message ?: "Check the reading dates."
                }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Confirm correction") }
        }, dismissButton = { TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } })
}

@Composable
private fun MetadataDialog(book: Book, busy: Boolean, onDismiss: () -> Unit,
    onSave: (String, String, String, String, String?, String?) -> Unit) {
    var title by remember(book.id, book.version) { mutableStateOf(book.title) }
    var author by remember(book.id, book.version) { mutableStateOf(book.author) }
    var filename by remember(book.id, book.version) { mutableStateOf(book.filename) }
    var isbn by remember(book.id, book.version) { mutableStateOf(book.isbn) }
    var seriesTitle by remember(book.id, book.version) { mutableStateOf(book.seriesTitle.orEmpty()) }
    var seriesNumber by remember(book.id, book.version) { mutableStateOf(book.seriesNumber.orEmpty()) }
    var editionChecked by remember(book.id, book.version) { mutableStateOf(false) }
    var error by remember(book.id, book.version) { mutableStateOf<String?>(null) }
    val changedIsbn = isbn.isNotBlank() && runCatching { Isbn.normalize(isbn) != Isbn.normalize(book.isbn) }.getOrDefault(true)
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Heading("Edit details / edition") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Text("Edits are recorded in local history. A filename must be unique; books are never silently merged.") }
                item { OutlinedTextField(title, { title = it }, label = { Text("Title (required)") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(author, { author = it }, label = { Text("Author") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(seriesTitle, { seriesTitle = it; error = null }, label = { Text("Series") },
                    supportingText = { Text("Optional; leave blank to clear the series.") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(seriesNumber, { seriesNumber = it; error = null }, label = { Text("Series number (e.g. 3)") },
                    supportingText = { Text("Optional decimal, at most 20 characters; requires a series.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(filename, { filename = it }, label = { Text("Moon+ filename (required)") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(isbn, { isbn = it; editionChecked = false; error = null }, label = { Text("Edition ISBN (optional)") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { Text("An empty ISBN clears the mapping and excludes this book from Goodreads export. EPUB metadata and a valid checksum do not prove an exact-edition match. Use Find edition under Actions for optional native Open Library lookup, or Search Goodreads in browser as a separate backup; nothing is matched automatically.") }
                if (changedIsbn) item {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(editionChecked, enabled = !busy, role = Role.Checkbox,
                        onClick = { editionChecked = !editionChecked }), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(editionChecked, onCheckedChange = null, enabled = !busy)
                        Spacer(Modifier.width(8.dp))
                        Text("I checked that this ISBN belongs to this exact edition")
                    }
                }
                item { FormMessage(error) }
            }
        }, confirmButton = {
            TextButton(enabled = !busy && title.isNotBlank() && filename.isNotBlank() && (!changedIsbn || editionChecked), onClick = {
                try {
                    val normalised = Isbn.normalize(isbn).orEmpty()
                    error = null
                    val series = seriesTitle.trim().takeIf { it.isNotEmpty() }
                    val number = seriesNumber.trim().takeIf { it.isNotEmpty() }
                    require(number == null || (series != null && number.length <= 20 && Regex("[0-9]+(?:\\.[0-9]+)?").matches(number))) {
                        "A series number must be a decimal of at most 20 characters and requires a series."
                    }
                    onSave(title.trim(), author.trim(), normalised, filename.trim(), series, number)
                } catch (invalid: IllegalArgumentException) { error = invalid.message ?: "Invalid ISBN" }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Save details") }
        }, dismissButton = { TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } })
}

@Composable
private fun AddBookDialog(busy: Boolean, onDismiss: () -> Unit, onAdd: (String, String, String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var isbn by remember { mutableStateOf("") }
    var filename by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Heading("Add a book") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Text("Add only what you know. No ISBN or reading dates are assumed.") }
                item { OutlinedTextField(title, { title = it }, label = { Text("Title (required)") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(author, { author = it }, label = { Text("Author (optional)") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(isbn, { isbn = it }, label = { Text("ISBN (optional)") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(filename, { filename = it }, label = { Text("Moon+ filename (required)") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { FormMessage(error) }
            }
        }, confirmButton = {
            TextButton(onClick = {
                try {
                    val normalised = Isbn.normalize(isbn).orEmpty()
                    error = null
                    onAdd(title.trim(), author.trim(), normalised, filename.trim())
                    onDismiss()
                } catch (invalid: IllegalArgumentException) { error = invalid.message ?: "Invalid ISBN" }
            },
                enabled = !busy && title.isNotBlank() && filename.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Add book") }
        }, dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        })
}
