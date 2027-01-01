package za.co.raithlin.moontoshelf

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import za.co.raithlin.moontoshelf.core.Book
import za.co.raithlin.moontoshelf.core.CatalogueEdition
import za.co.raithlin.moontoshelf.core.CatalogueIsbns
import za.co.raithlin.moontoshelf.core.CsvExports
import za.co.raithlin.moontoshelf.core.Isbn
import za.co.raithlin.moontoshelf.core.FilenameMetadata
import za.co.raithlin.moontoshelf.core.PositionParser
import za.co.raithlin.moontoshelf.core.ReadingRules
import za.co.raithlin.moontoshelf.core.ReadingStatus
import java.security.MessageDigest
import java.time.Instant
import org.json.JSONObject

class ReadingRepository(context: Context, name: String = "journal.db") : SQLiteOpenHelper(context, name, null, 3) {
    private val mutableBooks = MutableStateFlow<List<Book>>(emptyList())
    val books = mutableBooks.asStateFlow()

    init { refresh() }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE books (
            id INTEGER PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL,
            isbn TEXT NOT NULL, filename TEXT NOT NULL UNIQUE, status TEXT NOT NULL,
            started_on TEXT, last_started_on TEXT, stopped_on TEXT, completed_on TEXT,
            percentage TEXT, last_received_at TEXT, version INTEGER NOT NULL,
            series_title TEXT, series_number TEXT)""")
        db.execSQL("""CREATE TABLE observations (
            id INTEGER PRIMARY KEY, book_id INTEGER NOT NULL REFERENCES books(id),
            digest TEXT NOT NULL, received_at TEXT NOT NULL, file_id TEXT, locator TEXT,
            percentage TEXT, parse_error TEXT, UNIQUE(book_id, digest))""")
        db.execSQL("""CREATE TABLE decisions (
            id INTEGER PRIMARY KEY, book_id INTEGER NOT NULL REFERENCES books(id),
            recorded_at TEXT NOT NULL, status TEXT NOT NULL, confirmed_date TEXT,
            before_state TEXT, after_state TEXT)""")
    }

    override fun onConfigure(db: SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        require(oldVersion in 1..2 && newVersion == 3) { "Unsupported database migration" }
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE decisions ADD COLUMN before_state TEXT")
            db.execSQL("ALTER TABLE decisions ADD COLUMN after_state TEXT")
        }
        db.execSQL("ALTER TABLE books ADD COLUMN series_title TEXT")
        db.execSQL("ALTER TABLE books ADD COLUMN series_number TEXT")
    }

    @Synchronized fun add(title: String, author: String, isbn: String, filename: String): Book {
        var id = 0L
        transaction {
            val metadata = checkedMetadata(Book(0, "", filename = ""), title, author, isbn, filename)
            val existing = books.value.firstOrNull { it.filename == metadata.filename }
            if (existing != null) {
                val observed = readableDatabase.rawQuery("SELECT 1 FROM observations WHERE book_id=? LIMIT 1", arrayOf(existing.id.toString())).use { it.moveToFirst() }
                val hints = FilenameMetadata.suggest(existing.filename)
                val placeholder = existing.title == existing.filename.substringBeforeLast('.') &&
                    existing.author.isEmpty() && existing.seriesTitle == null && existing.seriesNumber == null
                val generated = placeholder || (hints != null && existing.title == hints.title &&
                    existing.author == hints.author && existing.seriesTitle == hints.seriesTitle &&
                    existing.seriesNumber == hints.seriesNumber)
                val edited = readableDatabase.rawQuery(
                    "SELECT 1 FROM decisions WHERE book_id=? AND status IN ('METADATA_CORRECTED','METADATA_ENRICHED','FILENAME_HINTS_APPLIED','METADATA_ADDED') LIMIT 1",
                    arrayOf(existing.id.toString())
                ).use { it.moveToFirst() }
                require(observed && generated && !edited && existing.isbn.isEmpty()) { "That filename is already in the library" }
                val enriched = checkedMetadata(existing, title, author, isbn, filename).copy(version = nextVersion(existing))
                write(enriched)
                decision(existing.id, "METADATA_ENRICHED", null, existing, enriched)
                id = existing.id
            } else {
                id = writableDatabase.insertOrThrow("books", null, values(metadata))
                // Recognised filenames can otherwise resemble untouched receive-created hints.
                if (FilenameMetadata.suggest(metadata.filename) != null) {
                    decision(id, "METADATA_ADDED", null, after = metadata.copy(id = id))
                }
            }
        }
        return books.value.first { it.id == id }
    }

    private fun checkedMetadata(book: Book, title: String, author: String, isbn: String, filename: String): Book {
        val cleanFilename = checkedText(filename, "Filename", true)
        require(!cleanFilename.contains('/') && !cleanFilename.contains('\\')) { "Enter a filename, not a path" }
        return book.copy(title = checkedText(title, "Title", true), author = checkedText(author, "Author"),
            isbn = Isbn.normalize(isbn).orEmpty(), filename = cleanFilename)
    }

    private fun nextVersion(book: Book): Long {
        require(book.version in 1 until Long.MAX_VALUE) { "Invalid or exhausted book version" }
        return book.version + 1
    }

    @Synchronized fun editMetadata(snapshot: Book, title: String, author: String, isbn: String, filename: String,
        seriesTitle: String? = snapshot.seriesTitle, seriesNumber: String? = snapshot.seriesNumber): Unit = transaction {
        val current = current(snapshot)
        val updated = checkedSeries(checkedMetadata(current, title, author, isbn, filename), seriesTitle, seriesNumber)
            .copy(version = nextVersion(current))
        require(books.value.none { it.id != current.id && it.filename == updated.filename }) { "That filename is already in the library" }
        write(updated)
        decision(current.id, "METADATA_CORRECTED", null, current, updated)
    }

    @Synchronized fun applyEdition(snapshot: Book, edition: CatalogueEdition, isbn: String) {
        val selected = Isbn.canonical(isbn)
        require(selected != null && selected in CatalogueIsbns.choices(edition.isbns)) {
            "Choose an ISBN from this catalogue edition"
        }
        val current = current(snapshot)
        val authors = edition.authors.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
        editMetadata(snapshot, edition.title, authors.ifEmpty { current.author }, selected,
            current.filename, current.seriesTitle, current.seriesNumber)
    }

    private fun checkedSeries(book: Book, title: String?, number: String?): Book {
        val cleanTitle = title?.let { checkedText(it, "Series") }?.takeIf { it.isNotEmpty() }
        val cleanNumber = number?.let { checkedText(it, "Series number") }?.takeIf { it.isNotEmpty() }
        require(cleanNumber == null || (cleanTitle != null && cleanNumber.length <= 20 &&
            Regex("[0-9]+(?:\\.[0-9]+)?").matches(cleanNumber))) { "Enter a numeric series number with a series title" }
        return book.copy(seriesTitle = cleanTitle, seriesNumber = cleanNumber)
    }

    @Synchronized fun applyFilenameHints(snapshot: Book): Unit = transaction {
        val current = current(snapshot)
        val hints = FilenameMetadata.suggest(current.filename) ?: throw IllegalArgumentException("No supported filename hints")
        val updated = checkedSeries(current.copy(title = hints.title,
            author = hints.author.takeIf { it.isNotBlank() } ?: current.author),
            hints.seriesTitle ?: current.seriesTitle, hints.seriesNumber ?: current.seriesNumber)
            .copy(version = nextVersion(current))
        write(updated)
        decision(current.id, "FILENAME_HINTS_APPLIED", null, current, updated)
    }

    @Synchronized fun correct(snapshot: Book, status: ReadingStatus, startedOn: String?, endedOn: String?): Unit = transaction {
        val current = current(snapshot)
        val updated = ReadingRules.correct(current, status, startedOn, endedOn)
        if (updated.status == ReadingStatus.READING) proposeOtherReading(current.id)
        write(updated)
        decision(current.id, "CORRECTION_CONFIRMED", endedOn, current, updated)
    }

    private fun proposeOtherReading(id: Long) {
        books.value.filter { it.status == ReadingStatus.READING && it.id != id }.forEach {
            val updated = it.copy(status = ReadingStatus.REVIEW, version = nextVersion(it))
            write(updated)
            decision(it.id, "REVIEW_PROPOSED", null, it, updated)
        }
    }

    @Synchronized fun start(snapshot: Book, date: String) = transaction {
        val current = current(snapshot)
        val started = ReadingRules.start(current, date)
        proposeOtherReading(current.id)
        write(started)
        decision(current.id, "START_CONFIRMED", date)
    }

    @Synchronized fun confirm(snapshot: Book, status: ReadingStatus, date: String?) = transaction {
        val updated = ReadingRules.confirm(current(snapshot), status, date)
        write(updated)
        decision(updated.id, status.name, if (status == ReadingStatus.READING) null else date)
    }

    @Synchronized fun match(snapshot: Book, isbn: String) = transaction {
        val current = current(snapshot)
        val updated = current.copy(isbn = Isbn.normalize(isbn).orEmpty(), version = nextVersion(current))
        write(updated)
        decision(current.id, "EDITION_CONFIRMED", null, current, updated)
    }

    @Synchronized fun observe(path: String, payload: String, receivedAtMillis: Long) = transaction {
        require(path.endsWith(".po", ignoreCase = true)) { "Not a position file" }
        val filename = path.substringAfterLast('/').dropLast(3)
        require(filename.isNotBlank() && filename.length <= 500) { "Unsupported position filename" }
        var book = books.value.firstOrNull { it.filename == filename }
        if (book == null) {
            val hints = FilenameMetadata.suggest(filename)
            val initial = Book(id = 0, title = hints?.title ?: filename.substringBeforeLast('.'),
                author = hints?.author.orEmpty(), filename = filename,
                seriesTitle = hints?.seriesTitle, seriesNumber = hints?.seriesNumber)
            val id = writableDatabase.insertOrThrow("books", null, values(initial))
            book = initial.copy(id = id)
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val existing = readableDatabase.rawQuery("SELECT id FROM observations WHERE book_id=? AND digest=?", arrayOf(book.id.toString(), digest))
            .use { it.moveToFirst() }
        val position = try { PositionParser.parse(payload) } catch (_: IllegalArgumentException) { null }
        val received = Instant.ofEpochMilli(receivedAtMillis).toString()
        if (!existing) writableDatabase.insertOrThrow("observations", null, ContentValues().apply {
            put("book_id", book.id); put("digest", digest); put("received_at", received)
            put("file_id", position?.fileId); put("locator", position?.locator)
            put("percentage", position?.percentage?.toPlainString())
            put("parse_error", if (position == null) "Unsupported Moon+ position format" else null)
        })
        write(book.copy(percentage = position?.percentage?.toPlainString(), lastReceivedAt = received, version = nextVersion(book)))
    }

    @Synchronized fun observationCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM observations", null).use {
        it.moveToFirst(); it.getInt(0)
    }
    @Synchronized fun libraryBackup(): String {
        val db = readableDatabase
        db.beginTransaction()
        try {
            val content = LibraryBackup.export(db)
            db.setTransactionSuccessful()
            return content
        } finally { db.endTransaction() }
    }

    @Synchronized fun restoreLibraryBackup(content: String): Unit {
        val rows = LibraryBackup.validate(content)
        transaction { LibraryBackup.restore(writableDatabase, rows) }
    }

    @Synchronized fun goodreadsCsv() = CsvExports.goodreads(books.value)
    @Synchronized fun readingLogCsv() = CsvExports.readingLog(books.value)

    private fun current(snapshot: Book): Book {
        val current = books.value.firstOrNull { it.id == snapshot.id } ?: error("Book not found")
        require(current.version == snapshot.version) { "This book changed. Review its latest observation and try again." }
        return current
    }
    private fun state(book: Book): String = JSONObject().apply {
        put("id", book.id)
        values(book).valueSet().forEach { entry -> put(entry.key, entry.value ?: JSONObject.NULL) }
        put("first_received_at", book.firstReceivedAt ?: JSONObject.NULL)
    }.toString()

    private fun decision(id: Long, status: String, date: String?, before: Book? = null, after: Book? = null) {
        writableDatabase.insertOrThrow("decisions", null, ContentValues().apply {
            put("book_id", id); put("recorded_at", Instant.now().toString()); put("status", status); put("confirmed_date", date)
            put("before_state", before?.let { state(it) }); put("after_state", after?.let { state(it) })
        })
    }
    private fun write(book: Book) {
        check(writableDatabase.update("books", values(book), "id=?", arrayOf(book.id.toString())) == 1) { "Local book update failed" }
    }
    private fun transaction(action: () -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try { action(); db.setTransactionSuccessful() } finally { db.endTransaction(); refresh() }
    }
    private fun refresh() {
        // Insertion order establishes the first receipt even if the wall clock moves backwards.
        mutableBooks.value = readableDatabase.rawQuery("""SELECT books.*,
            (SELECT received_at FROM observations WHERE book_id=books.id ORDER BY id LIMIT 1) AS first_received_at
            FROM books ORDER BY books.id""", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(fromCursor(cursor)) }
        }
    }
    private fun values(book: Book) = ContentValues().apply {
        put("title", book.title); put("author", book.author); put("isbn", book.isbn); put("filename", book.filename)
        put("status", book.status.name); put("started_on", book.startedOn); put("last_started_on", book.lastStartedOn)
        put("stopped_on", book.stoppedOn); put("completed_on", book.completedOn); put("percentage", book.percentage)
        put("last_received_at", book.lastReceivedAt); put("version", book.version)
        put("series_title", book.seriesTitle); put("series_number", book.seriesNumber)
    }
    private fun fromCursor(cursor: Cursor): Book {
        fun text(name: String): String? = cursor.getColumnIndexOrThrow(name).let { if (cursor.isNull(it)) null else cursor.getString(it) }
        return Book(id = cursor.getLong(cursor.getColumnIndexOrThrow("id")), title = text("title")!!,
            author = text("author")!!, isbn = text("isbn")!!, filename = text("filename")!!,
            status = ReadingStatus.valueOf(text("status")!!), startedOn = text("started_on"), lastStartedOn = text("last_started_on"),
            stoppedOn = text("stopped_on"), completedOn = text("completed_on"), percentage = text("percentage"),
            lastReceivedAt = text("last_received_at"), version = cursor.getLong(cursor.getColumnIndexOrThrow("version")),
            seriesTitle = text("series_title"), seriesNumber = text("series_number"), firstReceivedAt = text("first_received_at"))
    }
    private fun checkedText(text: String, label: String, required: Boolean = false): String {
        require(text.length <= 500 && !text.contains('\u0000')) { "$label is invalid or too long" }
        val clean = text.trim()
        require(!required || clean.isNotEmpty()) { "$label is required" }
        return clean
    }
}
