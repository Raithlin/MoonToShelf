// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime

class PendingExportPruningTest {
    @Test fun removesOldAbandonedSnapshotsButPreservesActiveAndRecentOnes() {
        val root = Files.createTempDirectory(Path.of(System.getenv("TMPDIR") ?: System.getProperty("java.io.tmpdir")), "snapshot-prune-")
        try {
            val store = PendingExportStore(root)
            val active = store.prepare("active")
            val old = store.prepare("abandoned")
            val recent = store.prepare("recent")
            val now = 2_000_000_000_000L
            Files.setLastModifiedTime(root.resolve("$active.csv"), FileTime.fromMillis(1))
            Files.setLastModifiedTime(root.resolve("$old.csv"), FileTime.fromMillis(1))
            Files.setLastModifiedTime(root.resolve("$recent.csv"), FileTime.fromMillis(now))
            val partial = Files.writeString(root.resolve("partial-abandoned.csv"), "unfinished")
            val unrelated = Files.writeString(root.resolve("unrelated.txt"), "untouched")
            Files.setLastModifiedTime(partial, FileTime.fromMillis(1))
            Files.setLastModifiedTime(unrelated, FileTime.fromMillis(1))
            store.prune(setOf(active), now)
            assertTrue(store.exists(active))
            assertTrue(store.exists(recent))
            assertFalse(store.exists(old))
            assertFalse(Files.exists(partial))
            assertTrue(Files.exists(unrelated))
        } finally { root.toFile().deleteRecursively() }
    }

    @Test fun missingSnapshotDirectoryIsHarmless() {
        val root = Files.createTempDirectory(Path.of(System.getenv("TMPDIR") ?: System.getProperty("java.io.tmpdir")), "snapshot-prune-")
        try { PendingExportStore(root.resolve("absent")).prune(emptySet()) }
        finally { root.toFile().deleteRecursively() }
    }
}
