// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import za.co.raithlin.moontoshelf.ui.MoonToShelfApp
import za.co.raithlin.moontoshelf.ui.EditionPicker
import za.co.raithlin.moontoshelf.core.PendingExportStore
import za.co.raithlin.moontoshelf.core.LibraryBackupIo
import za.co.raithlin.moontoshelf.core.BookSearchDestination

class MainActivity : ComponentActivity() {
    private val applicationStore get() = application as MoonToShelfApplication
    private val message = mutableStateOf<String?>(null)
    private val busy = mutableStateOf(false)
    private val draft = mutableStateOf<EpubDraft?>(null)
    private val editionBookId = mutableStateOf<Long?>(null)
    private val editionAppliedVersions = mutableStateMapOf<Long, Long>()
    private val catalogue by lazy { OpenLibraryCatalogue() }
    private var pendingExportId: String? = null
    private var pendingBackupId: String? = null
    private val exportStore by lazy { PendingExportStore(filesDir.toPath().resolve("pending-exports")) }
    private val backupStore by lazy { PendingExportStore(filesDir.toPath().resolve("pending-library-backups")) }
    private val saveLibraryBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val identifier = pendingBackupId
        pendingBackupId = null
        if (uri == null) {
            if (identifier != null) lifecycleScope.launch(Dispatchers.IO) { runCatching { backupStore.discard(identifier) } }
        } else if (identifier == null) {
            message.value = "The backup could not be recovered. The selected file may be empty; export again before changing installations."
        } else lifecycleScope.launch {
            busy.value = true
            try {
                withContext(Dispatchers.IO) {
                    val output = contentResolver.openOutputStream(uri) ?: error("Could not open backup destination")
                    output.use { backupStore.writeTo(identifier, it) }
                    val expected = java.security.MessageDigest.getInstance("SHA-256")
                    java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(), expected).use {
                        backupStore.writeTo(identifier, it)
                    }
                    val saved = contentResolver.openInputStream(uri)?.use { LibraryBackupIo.read(it) }
                        ?: error("Could not verify saved backup")
                    val actual = java.security.MessageDigest.getInstance("SHA-256").digest(saved.toByteArray(Charsets.UTF_8))
                    require(java.security.MessageDigest.isEqual(expected.digest(), actual)) { "Saved backup verification failed" }
                    backupStore.discard(identifier)
                }
                message.value = "Library backup saved and verified. Keep it private and outside app storage before changing installations."
            } catch (_: Exception) {
                message.value = "Could not verify the backup. The file may be incomplete; do not change installations until a backup is saved and verified."
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { runCatching { backupStore.discard(identifier) } }
                busy.value = false
            }
        }
    }
    private val chooseLibraryBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Library restored. Set up the receiver and Moon+ credentials again.") {
            require(!ReceiverService.state.value.running) { "Stop the receiver before restoring a library" }
            val content = contentResolver.openInputStream(uri)?.use { LibraryBackupIo.read(it) }
                ?: throw IllegalArgumentException("Could not open the selected backup")
            applicationStore.repository.restoreLibraryBackup(content)
        }
    }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) receiver(true) else message.value = "Notification permission is needed for the visible receiver service. You can still use your journal."
    }
    private val chooseEpub = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lifecycleScope.launch {
            busy.value = true
            try {
                draft.value = withContext(Dispatchers.IO) { EpubMetadata.read(this@MainActivity, uri) }
            } catch (error: IllegalArgumentException) { message.value = error.message }
            catch (_: Exception) { message.value = "Could not inspect the selected EPUB. Use manual entry instead." }
            finally { busy.value = false }
        }
    }
    private val saveCsv = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val identifier = pendingExportId
        pendingExportId = null
        if (uri == null) {
            if (identifier != null) lifecycleScope.launch(Dispatchers.IO) { runCatching { exportStore.discard(identifier) } }
        } else if (identifier == null) {
            message.value = "The export could not be recovered. The selected file may be empty; please export again."
        } else lifecycleScope.launch {
            busy.value = true
            try {
                withContext(Dispatchers.IO) {
                    val output = contentResolver.openOutputStream(uri) ?: error("Could not open the selected destination")
                    output.use { exportStore.writeTo(identifier, it) }
                    exportStore.discard(identifier)
                }
                message.value = "CSV saved. Nothing was uploaded to Goodreads."
            } catch (_: Exception) {
                message.value = "Could not finish the export. The selected file may be incomplete; please export again."
            } finally { busy.value = false }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingExportId = savedInstanceState?.getString("pending-export-id")
        pendingBackupId = savedInstanceState?.getString("pending-backup-id")
        val keepCsv = setOfNotNull(pendingExportId)
        val keepBackups = setOfNotNull(pendingBackupId)
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { exportStore.prune(keepCsv) }
            runCatching { backupStore.prune(keepBackups) }
        }
        editionBookId.value = savedInstanceState?.let { if (it.containsKey("edition-book-id")) it.getLong("edition-book-id") else null }
        setContent {
            val books by applicationStore.repository.books.collectAsStateWithLifecycle()
            val receiverState by ReceiverService.state.collectAsStateWithLifecycle()
            var settings by remember { mutableStateOf(applicationStore.settings.snapshot()) }
            val displayReceiver = receiverState.copy(endpoint = if (receiverState.running) receiverState.endpoint else "http://127.0.0.1:${settings.port}/dav")
            MoonToShelfApp(
                books = books, receiver = displayReceiver, settings = settings, message = message.value, busy = busy.value,
                onReceiverEnabledChange = { enabled ->
                    if (enabled && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else receiver(enabled)
                },
                onSaveSettings = { port, url, user, password ->
                    work("Settings saved. Upstream forwarding remains unavailable in this foundation.", after = { settings = applicationStore.settings.snapshot() }) {
                        require(!ReceiverService.state.value.running || port == settings.port) { "Stop the receiver before changing its port" }
                        applicationStore.settings.save(port, url, user, password)
                    }
                },
                onCopyEndpoint = { copy("MoonToShelf endpoint", displayReceiver.endpoint.trimEnd('/'), sensitive = false) },
                onCopyPassword = {
                    try { copy("Receiver password", applicationStore.settings.receiverPassword(), sensitive = true) }
                    catch (_: Exception) { message.value = "Could not read the receiver credential. No password was copied." }
                },
                onImportEpub = { chooseEpub.launch(arrayOf("application/epub+zip", "application/octet-stream")) },
                onAddBook = { title, author, isbn, filename ->
                    work("Book added locally. It has not been marked started.") { applicationStore.repository.add(title, author, isbn, filename) }
                },
                onStartBook = { book, date -> work("Reading start confirmed. Other active books are waiting for review.") { applicationStore.repository.start(book, date) } },
                onConfirm = { book, status, date, onSaved -> work("Decision saved locally. Nothing was sent to Goodreads.", after = onSaved) { applicationStore.repository.confirm(book, status, date) } },
                onEditTitle = { book, title, onSaved ->
                    work("Book title saved. Sync identity and reading history are unchanged.", after = onSaved) {
                        applicationStore.repository.editMetadata(book, title, book.author, book.isbn, book.filename)
                    }
                },
                onMatchIsbn = { book, isbn -> work("Edition ISBN confirmed locally.") { applicationStore.repository.match(book, isbn) } },
                onCorrectBook = { book, status, start, end, onSaved ->
                    work("Correction saved with its prior state in local history.", after = onSaved) {
                        applicationStore.repository.correct(book, status, start, end)
                    }
                },
                onEditMetadata = { book, title, author, isbn, filename, seriesTitle, seriesNumber, onSaved ->
                    work("Book details corrected with a local audit record.", after = onSaved) {
                        applicationStore.repository.editMetadata(book, title, author, isbn, filename, seriesTitle, seriesNumber)
                    }
                },
                onApplyFilenameHints = { book, onSaved ->
                    work("Filename suggestions applied. Check the title, author and series.", after = onSaved) {
                        applicationStore.repository.applyFilenameHints(book)
                    }
                },
                onExport = { goodreads -> export(goodreads) },
                onDismissMessage = { message.value = null },
                onViewLicences = { startActivity(Intent(this, LicenceActivity::class.java)) },
                onSearchGoodreads = { query, destination -> searchGoodreads(query, destination) },
                onFindEdition = { book -> editionBookId.value = book.id },
                editionAppliedVersions = editionAppliedVersions,
                onExportLibrary = { exportLibraryBackup() },
                onRestoreLibrary = { chooseLibraryBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            )
            books.firstOrNull { it.id == editionBookId.value }?.let { book ->
                EditionPicker(book, catalogue, busy.value, onDismiss = { editionBookId.value = null },
                    onSelectEdition = { snapshot, edition, isbn, onSaved ->
                        work("Edition title, author and ISBN saved. Reading history is unchanged.", after = {
                            applicationStore.repository.books.value.firstOrNull { it.id == snapshot.id }?.let {
                                editionAppliedVersions[it.id] = it.version
                            }
                            onSaved()
                            editionBookId.value = null
                        }) { applicationStore.repository.applyEdition(snapshot, edition, isbn) }
                    })
            }
            draft.value?.let { metadata ->
                EpubConfirmation(metadata, busy.value, onDismiss = { draft.value = null }) { title, author, isbn, filename ->
                    work("EPUB details saved locally. No reading dates were inferred.", after = { draft.value = null }) {
                        applicationStore.repository.add(title, author, isbn, filename)
                    }
                }
            }
        }
    }

    private fun searchGoodreads(query: String, destination: BookSearchDestination): Boolean {
        return try {
            startActivity(GoodreadsBrowser.intent(query, destination))
            true
        } catch (_: ActivityNotFoundException) {
            message.value = "No browser is available. You can still enter the edition ISBN manually."
            false
        } catch (_: SecurityException) {
            message.value = "Android blocked opening the browser. No book details were changed."
            false
        } catch (_: IllegalArgumentException) {
            message.value = "Check the search terms before opening the browser."
            false
        }
    }

    private fun receiver(enabled: Boolean) {
        try {
            val intent = Intent(this, ReceiverService::class.java).setAction(if (enabled) ReceiverService.ACTION_START else ReceiverService.ACTION_STOP)
            if (enabled) ContextCompat.startForegroundService(this, intent) else startService(intent)
        } catch (_: Exception) { message.value = "Could not change receiver state. Keep the app open and try again." }
    }
    private fun export(goodreads: Boolean) {
        lifecycleScope.launch {
            busy.value = true
            try {
                pendingExportId = withContext(Dispatchers.IO) {
                    val csv = if (goodreads) applicationStore.repository.goodreadsCsv() else applicationStore.repository.readingLogCsv()
                    exportStore.prepare(csv)
                }
                saveCsv.launch(if (goodreads) "moontoshelf-goodreads.csv" else "moontoshelf-reading-log.csv")
            } catch (_: Exception) { message.value = "Could not prepare the CSV. No file has been saved." }
            finally { busy.value = false }
        }
    }
    private fun exportLibraryBackup() {
        if (busy.value) return
        lifecycleScope.launch {
            busy.value = true
            var prepared: String? = null
            try {
                pendingBackupId = withContext(Dispatchers.IO) {
                    backupStore.prepare(applicationStore.repository.libraryBackup()).also { prepared = it }
                }
                saveLibraryBackup.launch("moontoshelf-library-backup.json")
                prepared = null // Ownership passes to the document-result callback.
            } catch (_: Exception) {
                pendingBackupId = null
                message.value = "Could not prepare the library backup. No successful backup has been confirmed."
            } finally {
                prepared?.let { id ->
                    withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { runCatching { backupStore.discard(id) } }
                }
                busy.value = false
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pending-export-id", pendingExportId)
        outState.putString("pending-backup-id", pendingBackupId)
        editionBookId.value?.let { outState.putLong("edition-book-id", it) }
        super.onSaveInstanceState(outState)
    }
    private fun work(success: String, after: () -> Unit = {}, action: () -> Unit) {
        if (busy.value) return
        lifecycleScope.launch {
            busy.value = true
            try { withContext(Dispatchers.IO) { action() }; after(); message.value = success }
            catch (error: IllegalArgumentException) { message.value = error.message ?: "Please check the entered values." }
            catch (_: Exception) { message.value = "The local operation failed. No successful save has been confirmed." }
            finally { busy.value = false }
        }
    }
    private fun copy(label: String, value: String, sensitive: Boolean) {
        val clip = ClipData.newPlainText(label, value)
        if (sensitive) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        message.value = if (sensitive) "Receiver password copied to the sensitive clipboard. Paste it only into Moon+ setup." else "Receiver endpoint copied. Use it without a trailing slash."
    }
}

@Composable
private fun EpubConfirmation(metadata: EpubDraft, busy: Boolean, onDismiss: () -> Unit, onAdd: (String, String, String, String) -> Unit) {
    var title by remember(metadata) { mutableStateOf(metadata.title) }
    var author by remember(metadata) { mutableStateOf(metadata.author) }
    var filename by remember(metadata) { mutableStateOf(metadata.filename) }
    var isbn by remember(metadata) { mutableStateOf(metadata.isbnCandidates.singleOrNull().orEmpty()) }
    var confirmed by remember(metadata) { mutableStateOf(false) }
    MaterialTheme {
        AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text("Confirm EPUB details") }, text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 430.dp)) {
                item { Text("Metadata is a suggestion, not edition verification. Only these details are saved; the temporary EPUB copy is deleted after inspection.") }
                if (metadata.publisher.isNotBlank()) item { Text("Publisher in EPUB: ${metadata.publisher}") }
                item { OutlinedTextField(title, { title = it }, label = { Text("Title") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(author, { author = it }, label = { Text("Author") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(filename, { filename = it }, label = { Text("Moon+ filename") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                metadata.isbnCandidates.forEach { candidate -> item { TextButton(onClick = { isbn = candidate; confirmed = false }) { Text("Candidate ISBN: $candidate") } } }
                if (metadata.isbnCandidates.isEmpty()) item { Text("No valid ISBN found. Leave it blank to keep this book pending for Goodreads export.") }
                item { OutlinedTextField(isbn, { isbn = it; confirmed = false }, label = { Text("Exact edition ISBN (optional)") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                if (isbn.isNotBlank()) item {
                    Row { Checkbox(checked = confirmed, onCheckedChange = { confirmed = it }); Text("I checked that this ISBN belongs to this exact edition.") }
                }
            }
        }, confirmButton = {
            TextButton(onClick = { onAdd(title, author, isbn, filename) }, enabled = !busy && title.isNotBlank() && filename.isNotBlank() && (isbn.isBlank() || confirmed)) { Text("Add book") }
        }, dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } })
    }
}
