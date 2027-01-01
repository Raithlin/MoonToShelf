package za.co.raithlin.moontoshelf

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import za.co.raithlin.moontoshelf.core.Isbn
import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipFile

data class EpubDraft(val title: String, val author: String, val filename: String, val isbnCandidates: List<String>, val publisher: String)

object EpubMetadata {
    private const val MAX_ARCHIVE = 50L * 1024 * 1024
    private const val MAX_XML = 256 * 1024
    private const val DC = "http://purl.org/dc/elements/1.1/"
    private const val OPF = "http://www.idpf.org/2007/opf"

    fun read(context: Context, uri: Uri): EpubDraft {
        val filename = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }?.substringAfterLast('/')?.substringAfterLast('\\') ?: "book.epub"
        require(filename.endsWith(".epub", ignoreCase = true)) { "Choose an EPUB file" }
        val temporary = File.createTempFile("epub-inspect-", ".zip", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri).use { source ->
                requireNotNull(source) { "Could not open the selected file" }
                temporary.outputStream().use { target ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_ARCHIVE) { "This foundation supports EPUB files up to 50 MiB" }
                        target.write(buffer, 0, count)
                    }
                }
            }
            ZipFile(temporary).use { archive ->
                require(archive.size() <= 5000) { "EPUB has too many archive entries" }
                require(entry(archive, "mimetype").trim() == "application/epub+zip") { "The selected file is not a supported EPUB" }
                val container = parser(entry(archive, "META-INF/container.xml"))
                var packagePath: String? = null
                while (container.next() != XmlPullParser.END_DOCUMENT) {
                    if (container.eventType == XmlPullParser.START_TAG && container.name == "rootfile") {
                        packagePath = container.getAttributeValue(null, "full-path")
                        break
                    }
                }
                val path = requireNotNull(packagePath) { "EPUB package metadata was not found" }
                require(!path.startsWith('/') && !path.contains('\\') && !path.contains(':') && path.split('/').none { it == ".." }) { "Unsupported EPUB package path" }
                val xml = parser(entry(archive, path))
                var title = ""
                val authors = mutableListOf<String>()
                var publisher = ""
                val isbns = mutableListOf<String>()
                while (xml.next() != XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType != XmlPullParser.START_TAG || xml.namespace != DC) continue
                    when (xml.name) {
                        "title" -> { val value = xml.nextText().trim(); if (title.isEmpty()) title = value }
                        "creator" -> authors += xml.nextText().trim()
                        "publisher" -> { val value = xml.nextText().trim(); if (publisher.isEmpty()) publisher = value }
                        "identifier" -> {
                            val scheme = xml.getAttributeValue(OPF, "scheme")
                            val value = xml.nextText().trim()
                            if (scheme != null && !scheme.equals("ISBN", ignoreCase = true)) continue
                            val candidate = when {
                                value.startsWith("urn:isbn:", ignoreCase = true) -> value.substring(9)
                                value.startsWith("urn:", ignoreCase = true) -> continue
                                else -> value
                            }
                            try { Isbn.normalize(candidate)?.let { isbns += it } } catch (_: IllegalArgumentException) { }
                        }
                    }
                }
                val author = authors.filter { it.isNotBlank() }.joinToString(", ")
                require(title.length <= 500 && author.length <= 500 && filename.length <= 500) { "EPUB metadata is too long; use manual book entry" }
                return EpubDraft(title, author, filename, isbns.distinctBy { Isbn.canonical(it) }, publisher.take(500))
            }
        } catch (error: IllegalArgumentException) { throw error }
        catch (_: Exception) { throw IllegalArgumentException("Could not read EPUB metadata; use manual entry instead") }
        finally { temporary.delete() }
    }

    private fun entry(archive: ZipFile, name: String): String {
        val item = archive.getEntry(name) ?: throw IllegalArgumentException("Required EPUB metadata is missing")
        require(!item.isDirectory && item.size <= MAX_XML) { "EPUB metadata exceeds the safe size limit" }
        val bytes = archive.getInputStream(item).use { it.readNBytes(MAX_XML + 1) }
        require(bytes.size <= MAX_XML) { "EPUB metadata exceeds the safe size limit" }
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        return try { decoder.decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF") }
        catch (_: Exception) { throw IllegalArgumentException("This foundation supports UTF-8 EPUB metadata") }
    }
    private fun parser(text: String): XmlPullParser {
        require(!Regex("<!\\s*(DOCTYPE|ENTITY)", RegexOption.IGNORE_CASE).containsMatchIn(text)) { "EPUB metadata declarations are not supported" }
        return Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(StringReader(text))
        }
    }
}
