// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URI
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import za.co.raithlin.moontoshelf.core.*

interface EditionCatalogue {
    suspend fun search(query: String, offset: Int = 0): CataloguePage<CatalogueWork>
    suspend fun editions(work: CatalogueWork, offset: Int = 0): CataloguePage<CatalogueEdition>
    suspend fun cover(id: Long): Bitmap?
}

/** No requests occur at construction; all endpoints have fixed, validated origins. */
class OpenLibraryCatalogue internal constructor(private val fetch: suspend (String, Int) -> ByteArray?) : EditionCatalogue {
    constructor() : this({ url, limit -> boundedGet(url, limit) })

    private val authorNames = LinkedHashMap<String, String>()

    override suspend fun search(query: String, offset: Int): CataloguePage<CatalogueWork> = withContext(Dispatchers.IO) {
        val url = OpenLibraryJson.searchUrl(query, offset)
        metadata { OpenLibraryJson.search(fetch(url, JSON_LIMIT) ?: invalid(), offset) }
    }
    override suspend fun editions(work: CatalogueWork, offset: Int): CataloguePage<CatalogueEdition> = withContext(Dispatchers.IO) {
        val url = OpenLibraryJson.editionsUrl(work, offset)
        val (page, references) = metadata {
            val bytes = fetch(url, JSON_LIMIT) ?: invalid()
            OpenLibraryJson.editions(bytes, work, offset) to OpenLibraryJson.editionAuthorKeys(bytes)
        }
        // Resolve outside metadataLock: each optional request uses the same global throttle.
        val names = mutableMapOf<String, String>()
        val keys = page.items.flatMap { references[it.key].orEmpty() }.distinct()
        var requests = 0
        for (key in keys) {
            currentCoroutineContext().ensureActive()
            val cached = synchronized(authorNames) { authorNames[key] }
            if (cached != null) { names[key] = cached; continue }
            if (requests >= MAX_AUTHOR_REQUESTS) continue
            requests++
            val name = try {
                metadata {
                    OpenLibraryJson.authorName(fetch(OpenLibraryJson.authorUrl(key), JSON_LIMIT) ?: invalid(), key)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            if (name != null) {
                names[key] = name
                synchronized(authorNames) {
                    authorNames[key] = name
                    if (authorNames.size > MAX_CACHED_AUTHORS) authorNames.remove(authorNames.keys.first())
                }
            }
        }
        page.copy(items = page.items.map { edition ->
            val authors = references[edition.key].orEmpty()
            edition.copy(authors = if (authors.isNotEmpty() && authors.all { names.containsKey(it) }) authors.map { names.getValue(it) } else emptyList())
        })
    }
    override suspend fun cover(id: Long): Bitmap? = withContext(Dispatchers.IO) {
        if (id <= 0) return@withContext null
        coverSlots.withPermit {
            try {
                val bytes = fetch("https://covers.openlibrary.org/b/id/$id-M.jpg?default=false", COVER_LIMIT) ?: return@withPermit null
                require(bytes.size <= COVER_LIMIT)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth !in 1..2048 || bounds.outHeight !in 1..2048 || bounds.outWidth.toLong() * bounds.outHeight > 4_000_000) return@withPermit null
                currentCoroutineContext().ensureActive()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        }
    }
    private suspend fun <T> metadata(block: suspend () -> T): T = metadataLock.withLock {
        val wait = nextMetadata - SystemClock.elapsedRealtime()
        if (wait > 0) delay(wait)
        nextMetadata = SystemClock.elapsedRealtime() + 1000
        try { block() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { invalid() }
    }
    companion object {
        private val metadataLock = Mutex()
        private var nextMetadata = 0L
        private val coverSlots = Semaphore(3)
        private const val MAX_AUTHOR_REQUESTS = 20
        private const val MAX_CACHED_AUTHORS = 128
        internal const val JSON_LIMIT = 2 * 1024 * 1024
        private const val COVER_LIMIT = 1024 * 1024
        private suspend fun boundedGet(address: String, limit: Int): ByteArray? {
            var url = URL(address)
            require(url.protocol == "https" && url.host in setOf("openlibrary.org", "covers.openlibrary.org") && url.port == -1 && url.userInfo == null && url.ref == null)
            val isCover = url.host == "covers.openlibrary.org"
            if (isCover) url = CoverRedirectPolicy.initial(address)
            var redirects = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val connection = url.openConnection() as HttpURLConnection
                try {
                    connection.instanceFollowRedirects = false
                    connection.useCaches = false
                    connection.connectTimeout = 10_000
                    connection.readTimeout = 15_000
                    connection.setRequestProperty("User-Agent", "MoonToShelf/0.1.6 (Metcalfe Software; edition lookup)")
                    connection.setRequestProperty("Accept", if (isCover) "image/jpeg" else "application/json")
                    // Fresh requests at every hop: never propagate session headers.
                    connection.setRequestProperty("Cookie", "")
                    connection.setRequestProperty("Authorization", "")
                    connection.setRequestProperty("Referer", "")
                    val status = connection.responseCode
                    currentCoroutineContext().ensureActive()
                    if (isCover && status in setOf(301, 302, 303, 307, 308)) {
                        url = CoverRedirectPolicy.next(url, connection.getHeaderField("Location"), redirects)
                        redirects++
                        continue
                    }
                    if (status == 404 && isCover) return null
                    require(status == 200 && connection.contentLengthLong <= limit)
                    if (isCover) require(connection.contentType?.substringBefore(';')?.trim()?.equals("image/jpeg", ignoreCase = true) == true)
                    return connection.inputStream.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            require(output.size() + read <= limit)
                            output.write(buffer, 0, read)
                        }
                        output.toByteArray()
                    }
                } finally { connection.disconnect() }
            }
        }
    }
}

/** Only public Open Library cover storage, never arbitrary Internet Archive items. */
internal object CoverRedirectPolicy {
    private val coverPath = Regex("/b/id/[1-9][0-9]*-M[.]jpg")
    private val storageHost = Regex("ia[0-9]+[.](us|eu)[.]archive[.]org")
    private val downloadPath = Regex("/download/m_covers_[0-9]+/m_covers_[0-9]+_[0-9]+[.]zip/[0-9]+-M[.]jpg")
    private val archiveQuery = Regex("archive=/[0-9]+/items/m_covers_[0-9]+/m_covers_[0-9]+_[0-9]+[.]zip&file=[0-9]+-M[.]jpg")

    fun initial(address: String): URL {
        val uri = parse(address)
        require(uri.host == "covers.openlibrary.org" && allowed(uri))
        return uri.toURL()
    }

    /** redirectsFollowed is zero before the first redirect; a fourth hop fails. */
    fun next(current: URL, location: String?, redirectsFollowed: Int): URL {
        require(redirectsFollowed in 0 until 3 && !location.isNullOrBlank())
        val source = parse(current.toString())
        require(allowed(source))
        val target = source.resolve(parse(location))
        require(allowed(target))
        return target.toURL()
    }

    private fun parse(value: String): URI = try { URI(value) }
        catch (e: java.net.URISyntaxException) { throw IllegalArgumentException("Invalid cover location", e) }

    private fun allowed(uri: URI): Boolean {
        if (uri.scheme != "https" || uri.rawUserInfo != null || uri.rawFragment != null || uri.port != -1) return false
        val host = uri.host ?: return false
        if (host == "covers.openlibrary.org") return coverPath.matches(uri.rawPath.orEmpty()) && uri.rawQuery == "default=false"
        if (host != "archive.org" && !storageHost.matches(host)) return false
        return (downloadPath.matches(uri.rawPath.orEmpty()) && uri.rawQuery == null) ||
            (uri.rawPath == "/view_archive.php" && archiveQuery.matches(uri.rawQuery.orEmpty()))
    }
}

private fun invalid(): Nothing = throw IllegalArgumentException("Catalogue unavailable or invalid response")

/** Strict schema parsing: missing optional metadata is not a failed search. */
internal object OpenLibraryJson {
    private const val PAGE_SIZE = 20
    private const val MAX_OFFSET = 10_000
    private val workKey = Regex("/works/OL[0-9]+W")
    private val editionKey = Regex("/books/OL[0-9]+M")
    private val authorKey = Regex("/authors/OL[0-9]{1,20}A")

    fun authorUrl(key: String): String {
        require(authorKey.matches(key))
        return "https://openlibrary.org$key.json"
    }

    fun authorName(bytes: ByteArray, key: String): String = parse {
        require(authorKey.matches(key))
        val root = json(bytes)
        require(text(root, "key", true) == key)
        val name = text(root, "name", true)!!
        require(name.length <= 500 && name.none { it.isISOControl() } && validUnicode(name))
        name.trim()
    }

    /** Malformed optional references invalidate that edition's complete author list only. */
    fun editionAuthorKeys(bytes: ByteArray): Map<String, List<String>> = parse {
        val entries = array(json(bytes), "entries", true)
        require(entries.length() <= PAGE_SIZE)
        val result = mutableMapOf<String, List<String>>()
        for (i in 0 until entries.length()) {
            val entry = entries.get(i) as? JSONObject ?: invalid()
            val key = text(entry, "key", true)!!
            require(editionKey.matches(key))
            val keys = try {
                val authors = array(entry, "authors")
                require(authors.length() <= 1000)
                (0 until authors.length()).map { n ->
                    val reference = authors.get(n) as? JSONObject ?: invalid()
                    val author = if (reference.has("key")) reference else reference.get("author") as? JSONObject ?: invalid()
                    val authorId = text(author, "key", true)!!
                    require(authorKey.matches(authorId))
                    authorId
                }.distinct()
            } catch (_: Exception) { emptyList() }
            // Repeated edition keys cannot establish unambiguous author provenance.
            result[key] = if (result.containsKey(key)) emptyList() else keys
        }
        result
    }
    private fun offset(value: Int) { require(value in 0..MAX_OFFSET) { "Invalid catalogue page" } }
    fun searchUrl(query: String, offset: Int): String {
        offset(offset)
        require(query.isNotBlank() && query.length <= 1000 && query.none { it.isISOControl() } && validUnicode(query)) { "Invalid catalogue query" }
        return "https://openlibrary.org/search.json?q=${URLEncoder.encode(query.trim(), "UTF-8")}&fields=key,title,author_name,cover_i,edition_count&limit=$PAGE_SIZE&offset=$offset"
    }
    fun editionsUrl(work: CatalogueWork, offset: Int): String {
        offset(offset)
        require(workKey.matches(work.key)) { "Invalid catalogue work" }
        return "https://openlibrary.org${work.key}/editions.json?limit=$PAGE_SIZE&offset=$offset"
    }
    fun search(bytes: ByteArray, offset: Int): CataloguePage<CatalogueWork> = parse {
        offset(offset)
        val root = json(bytes)
        val total = number(root, "numFound") ?: invalid()
        val docs = array(root, "docs", true)
        require(docs.length() <= PAGE_SIZE)
        val items = (0 until docs.length()).map { i ->
            val doc = docs.get(i) as? JSONObject ?: invalid()
            val key = text(doc, "key", true)!!
            require(workKey.matches(key))
            val count = number(doc, "edition_count") ?: 0
            require(count <= Int.MAX_VALUE)
            CatalogueWork(key, text(doc, "title", true)!!, strings(doc, "author_name"), number(doc, "cover_i")?.takeIf { it > 0 }, count.toInt())
        }
        CataloguePage(items, offset, items.isNotEmpty() && offset < MAX_OFFSET && offset.toLong() + items.size < total)
    }
    fun editions(bytes: ByteArray, work: CatalogueWork, offset: Int): CataloguePage<CatalogueEdition> = parse {
        editionsUrl(work, offset)
        val root = json(bytes)
        val total = number(root, "size") ?: invalid()
        val entries = array(root, "entries", true)
        require(entries.length() <= PAGE_SIZE)
        val items = (0 until entries.length()).map { i ->
            val entry = entries.get(i) as? JSONObject ?: invalid()
            val key = text(entry, "key", true)!!
            require(editionKey.matches(key))
            val covers = array(entry, "covers")
            val coverIds = (0 until covers.length()).map { n -> integer(covers.get(n), false) }
            val languages = array(entry, "languages")
            val languageNames = (0 until languages.length()).map { n ->
                val language = languages.get(n) as? JSONObject ?: invalid()
                val languageKey = text(language, "key", true)!!
                require(Regex("/languages/[a-z]{3}").matches(languageKey))
                languageKey.removePrefix("/languages/")
            }
            CatalogueEdition(key, text(entry, "title", true)!!, emptyList(), strings(entry, "publishers"),
                text(entry, "publish_date"), text(entry, "physical_format"), languageNames,
                coverIds.firstOrNull { it > 0 }, CatalogueIsbns.choices(strings(entry, "isbn_13") + strings(entry, "isbn_10")))
        }
        CataloguePage(items, offset, items.isNotEmpty() && offset < MAX_OFFSET && offset.toLong() + items.size < total)
    }
    private fun json(bytes: ByteArray): JSONObject {
        require(bytes.size <= OpenLibraryCatalogue.JSON_LIMIT)
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val tokener = JSONTokener(decoder.decode(ByteBuffer.wrap(bytes)).toString())
        val result = tokener.nextValue() as? JSONObject ?: invalid()
        require(tokener.nextClean() == '\u0000')
        return result
    }
    private fun array(obj: JSONObject, key: String, required: Boolean = false): JSONArray {
        if (!obj.has(key)) { if (required) invalid(); return JSONArray() }
        return obj.get(key) as? JSONArray ?: invalid()
    }
    private fun strings(obj: JSONObject, key: String): List<String> {
        val values = array(obj, key)
        require(values.length() <= 1000)
        return (0 until values.length()).map { values.get(it) as? String ?: invalid() }
    }
    private fun text(obj: JSONObject, key: String, required: Boolean = false): String? {
        if (!obj.has(key)) { if (required) invalid(); return null }
        val value = obj.get(key) as? String ?: invalid()
        require(value.length <= 20_000 && (!required || value.isNotBlank()))
        return value
    }
    private fun number(obj: JSONObject, key: String): Long? = if (!obj.has(key)) null else integer(obj.get(key), true)
    private fun integer(value: Any, nonnegative: Boolean): Long {
        require(value is Int || value is Long)
        val number = (value as Number).toLong()
        require(!nonnegative || number >= 0)
        return number
    }
    private inline fun <T> parse(block: () -> T): T = try { block() } catch (_: Exception) { invalid() }
    private fun validUnicode(value: String): Boolean {
        var index = 0
        while (index < value.length) {
            val char = value[index++]
            if (char.isHighSurrogate()) { if (index == value.length || !value[index++].isLowSurrogate()) return false }
            else if (char.isLowSurrogate()) return false
        }
        return true
    }
}
