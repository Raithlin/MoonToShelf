// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Private, immutable text snapshots; persist only the operation ID in activity state. */
class PendingExportStore(private val directory: Path) {
    fun prepare(content: String): String {
        Files.createDirectories(directory)
        val id = UUID.randomUUID().toString()
        val temporary = Files.createTempFile(directory, "partial-", ".csv")
        try {
            FileOutputStream(temporary.toFile()).use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
                output.flush()
                output.fd.sync()
            }
            try { Files.move(temporary, file(id), StandardCopyOption.ATOMIC_MOVE) }
            catch (_: AtomicMoveNotSupportedException) { Files.move(temporary, file(id)) }
        } finally { Files.deleteIfExists(temporary) }
        return id
    }

    fun writeTo(id: String, output: OutputStream) {
        Files.newInputStream(file(id)).use { it.copyTo(output) }
        output.flush()
    }
    fun discard(id: String) { Files.deleteIfExists(file(id)) }
    fun exists(id: String): Boolean = Files.isRegularFile(file(id))

    /** Expire abandoned operations, preserving the picker's saved operation ID. */
    fun prune(keep: Set<String>, nowMillis: Long = System.currentTimeMillis()) {
        if (!Files.isDirectory(directory)) return
        val cutoff = nowMillis - 7L * 24 * 60 * 60 * 1000
        Files.list(directory).use { paths -> paths.forEach { path ->
            val name = path.fileName.toString()
            val snapshot = name.matches(Regex("[0-9a-f-]{36}\\.csv")) ||
                (name.startsWith("partial-") && name.endsWith(".csv"))
            if (snapshot && name.removeSuffix(".csv") !in keep &&
                Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
                Files.getLastModifiedTime(path, java.nio.file.LinkOption.NOFOLLOW_LINKS).toMillis() < cutoff) {
                Files.deleteIfExists(path)
            }
        } }
    }

    private fun file(id: String): Path {
        require(id.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))) { "Invalid pending export identifier" }
        return directory.resolve("$id.csv")
    }
}
