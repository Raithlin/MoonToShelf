package za.co.raithlin.moontoshelf

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class EpubAndSettingsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun epubMetadataFindsCandidateButIgnoresSourceEditionAndUuid() {
        val file = epub("""<dc:identifier>urn:uuid:9780441172719</dc:identifier>
            <dc:identifier>urn:isbn:0441172717</dc:identifier>
            <dc:identifier>9780441172719</dc:identifier>
            <dc:source>034541005X</dc:source>""")
        try {
            val result = EpubMetadata.read(context, Uri.fromFile(file))
            assertEquals("Synthetic & Private", result.title)
            assertEquals("Example Author", result.author)
            assertEquals(listOf("0441172717"), result.isbnCandidates)
            assertFalse(context.cacheDir.listFiles().orEmpty().any { it.name.startsWith("epub-inspect-") })
        } finally { file.delete() }
    }

    @Test fun epubDeclarationsFailClosedWithoutRetainingBook() {
        val file = epub("", "<!DOCTYPE package [<!ENTITY bad SYSTEM \"file:///etc/passwd\">]>")
        try {
            assertThrows(IllegalArgumentException::class.java) { EpubMetadata.read(context, Uri.fromFile(file)) }
            assertFalse(context.cacheDir.listFiles().orEmpty().any { it.name.startsWith("epub-inspect-") })
        } finally { file.delete() }
    }

    @Test fun savedPasswordIsEncryptedAndSettingsSurviveRecreation() {
        val name = "synthetic-${UUID.randomUUID()}"
        val alias = "${context.packageName}.$name"
        try {
            val first = SettingsStore(context, name)
            first.save(8876, "https://example.invalid/dav", "test-user", "synthetic-test-password")
            val stored = context.getSharedPreferences(name, Context.MODE_PRIVATE).all.values.map { it.toString() }
            assertTrue(stored.none { "synthetic-test-password" in it })
            val second = SettingsStore(context, name)
            assertEquals(8876, second.snapshot().port)
            assertEquals("https://example.invalid/dav", second.snapshot().upstreamUrl)
            assertTrue(second.snapshot().hasUpstreamPassword)
            assertEquals(first.receiverPassword(), second.receiverPassword())
        } finally {
            context.deleteSharedPreferences(name)
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
        }
    }

    private fun epub(identifiers: String, declaration: String = ""): File {
        val file = File.createTempFile("epub-test-", ".epub", context.cacheDir)
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, body: String) { zip.putNextEntry(ZipEntry(name)); zip.write(body.toByteArray()); zip.closeEntry() }
            entry("mimetype", "application/epub+zip")
            entry("META-INF/container.xml", """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="EPUB/book.opf"/></rootfiles></container>""")
            entry("EPUB/book.opf", """$declaration<package xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Synthetic &amp; Private</dc:title><dc:creator>Example Author</dc:creator>$identifiers</metadata></package>""")
        }
        return file
    }
}
