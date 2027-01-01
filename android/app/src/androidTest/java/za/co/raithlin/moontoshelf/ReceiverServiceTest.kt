package za.co.raithlin.moontoshelf

import android.Manifest
import android.content.Intent
import android.util.Base64
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.ReadingStatus
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ReceiverServiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as MoonToShelfApplication

    @Test fun authenticatedGoReceiverCommitsBeforeAcknowledgingAndSurvivesRestart() {
        // Run only in the parent's disposable emulator installation, never a user's device/database.
        instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            fun command(action: String) = activity.onActivity {
                val intent = Intent(it, ReceiverService::class.java).setAction(action)
                if (action == ReceiverService.ACTION_START) it.startForegroundService(intent) else it.startService(intent)
            }
            command(ReceiverService.ACTION_STOP)
            await { !ReceiverService.state.value.running }
            command(ReceiverService.ACTION_START)
            await { ReceiverService.state.value.running }
            val endpoint = ReceiverService.state.value.endpoint
            assertFalse("Moon+ setup requires an endpoint without a trailing slash", endpoint.endsWith('/'))
            val uri = URI(endpoint)
            val credential = Base64.encodeToString(
                "${app.settings.localUsername}:${app.settings.receiverPassword()}".toByteArray(), Base64.NO_WRAP)
            val directory = "service-test-${UUID.randomUUID()}"
            val filename = "${UUID.randomUUID()}.epub"
            val payload = "synthetic unsupported position format".toByteArray()
            try {
                assertEquals(401, request(uri, "GET", "/dav/", null, null).first)
                assertEquals(201, request(uri, "MKCOL", "/dav/$directory", credential, null).first)
                assertEquals(201, request(uri, "MKCOL", "/dav/$directory/nested", credential, null).first)
                val path = "/dav/$directory/nested/$filename.po"
                assertTrue(request(uri, "PUT", path, credential, payload).first in 200..299)
                val book = app.repository.books.value.single { it.filename == filename }
                assertEquals(ReadingStatus.UNSTARTED, book.status)
                assertNull(book.startedOn)
                assertNull(book.completedOn)
                assertTrue("Stored bytes must match", payload.contentEquals(request(uri, "GET", path, credential, null).second))
                await { ReceiverService.state.value.uploads >= 1 }
                command(ReceiverService.ACTION_START)
                await { ReceiverService.state.value.running }
                assertEquals(endpoint, ReceiverService.state.value.endpoint)
                command(ReceiverService.ACTION_STOP)
                await { !ReceiverService.state.value.running }
                assertTrue("Receiver socket must close", runCatching {
                    Socket().use { it.connect(InetSocketAddress(uri.host, uri.port), 500) }
                }.isFailure)
                command(ReceiverService.ACTION_START)
                await { ReceiverService.state.value.running }
                assertEquals(book, app.repository.books.value.single { it.filename == filename })
                ReadingRepository(app).use { persisted ->
                    assertEquals(book, persisted.books.value.single { it.filename == filename })
                }
                assertTrue("Restart must retain stored bytes", payload.contentEquals(request(URI(ReceiverService.state.value.endpoint), "GET", path, credential, null).second))
            } finally {
                command(ReceiverService.ACTION_STOP)
                await { !ReceiverService.state.value.running }
            }
        }
    }

    @Test fun occupiedPortFailsWithoutLeakingAndCanBeStartedAgain() {
        instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            fun command(action: String) = activity.onActivity {
                val intent = Intent(it, ReceiverService::class.java).setAction(action)
                if (action == ReceiverService.ACTION_START) it.startForegroundService(intent) else it.startService(intent)
            }
            command(ReceiverService.ACTION_STOP)
            await { !ReceiverService.state.value.running }
            java.net.ServerSocket().use { occupied ->
                occupied.bind(InetSocketAddress("127.0.0.1", app.settings.snapshot().port))
                command(ReceiverService.ACTION_START)
                await { ReceiverService.state.value.error != null }
                assertFalse(ReceiverService.state.value.running)
                assertEquals("", ReceiverService.state.value.endpoint)
            }
            try {
                command(ReceiverService.ACTION_START)
                await { ReceiverService.state.value.running }
                assertNull(ReceiverService.state.value.error)
                // Queued stop/start must not let an obsolete stop or failure stop the new listener.
                command(ReceiverService.ACTION_STOP)
                command(ReceiverService.ACTION_START)
                Thread.sleep(500)
                await { ReceiverService.state.value.running && ReceiverService.state.value.error == null }
                val uri = URI(ReceiverService.state.value.endpoint)
                assertEquals(401, request(uri, "GET", "/dav/", null, null).first)
            } finally {
                command(ReceiverService.ACTION_STOP)
                await { !ReceiverService.state.value.running }
            }
        }
    }

    // Raw HTTP permits MKCOL without relying on HttpURLConnection's method whitelist.
    // Never include headers or bodies in assertion messages or diagnostic output.
    private fun request(uri: URI, method: String, path: String, credential: String?, body: ByteArray?): Pair<Int, ByteArray> {
        return Socket().use { socket ->
            socket.connect(InetSocketAddress(uri.host, uri.port), 3000)
            socket.soTimeout = 5000
            val headers = buildString {
                append("$method $path HTTP/1.1\r\nHost: ${uri.host}:${uri.port}\r\nConnection: close\r\n")
                if (credential != null) append("Authorization: Basic $credential\r\n")
                append("Content-Length: ${body?.size ?: 0}\r\n\r\n")
            }
            socket.getOutputStream().apply { write(headers.toByteArray()); body?.let { write(it) }; flush() }
            val response = socket.getInputStream().readBytes()
            val separator = response.indices.first { i -> i + 3 < response.size && response[i] == 13.toByte() && response[i + 1] == 10.toByte() && response[i + 2] == 13.toByte() && response[i + 3] == 10.toByte() }
            val status = response.copyOfRange(0, separator).toString(Charsets.ISO_8859_1).substringBefore("\r\n").split(' ')[1].toInt()
            status to response.copyOfRange(separator + 4, response.size)
        }
    }

    private fun await(condition: () -> Boolean) {
        val deadline = android.os.SystemClock.elapsedRealtime() + 45_000
        while (!condition() && android.os.SystemClock.elapsedRealtime() < deadline) Thread.sleep(50)
        assertTrue("Receiver lifecycle condition timed out", condition())
    }
}
