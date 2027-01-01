package za.co.raithlin.moontoshelf.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path

class PendingExportStoreTest {
    private fun withStore(test: (Path, PendingExportStore) -> Unit) {
        val root = Files.createTempDirectory(Path.of(System.getenv("TMPDIR") ?: System.getProperty("java.io.tmpdir")), "moontoshelf-export-test-")
        try { test(root, PendingExportStore(root)) } finally { root.toFile().deleteRecursively() }
    }

    @Test fun snapshotSurvivesAStoreRecreation() = withStore { root, store ->
        val original = "Title,ISBN\r\nSynthetic book,0441172717\r\n"
        val id = store.prepare(original)
        val recreated = PendingExportStore(root)
        val output = ByteArrayOutputStream()
        recreated.writeTo(id, output)
        assertEquals(original, output.toString(Charsets.UTF_8))
        recreated.discard(id)
        assertFalse(recreated.exists(id))
    }

    @Test fun separateExportsKeepTheirOwnSnapshots() = withStore { _, store ->
        val first = store.prepare("first\r\n")
        val second = store.prepare("second\r\n")
        assertNotEquals(first, second)
        val output = ByteArrayOutputStream()
        store.writeTo(first, output)
        assertEquals("first\r\n", output.toString(Charsets.UTF_8))
        assertTrue(store.exists(second))
    }

    @Test fun operationIdentifierCannotEscapePrivateDirectory() = withStore { _, store ->
        assertThrows(IllegalArgumentException::class.java) { store.writeTo("../outside", ByteArrayOutputStream()) }
        assertThrows(IllegalArgumentException::class.java) { store.discard("/absolute") }
    }

    @Test fun missingSnapshotIsAnExplicitFailure() = withStore { _, store ->
        val id = store.prepare("original")
        store.discard(id)
        assertThrows(Exception::class.java) { store.writeTo(id, ByteArrayOutputStream()) }
    }
}
