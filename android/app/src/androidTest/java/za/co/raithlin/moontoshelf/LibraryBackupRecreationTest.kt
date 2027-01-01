// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.PendingExportStore
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class LibraryBackupRecreationTest {
    @get:Rule val activity = ActivityScenarioRule(MainActivity::class.java)

    @Test fun librarySnapshotSurvivesRecreationWithoutReplacingPendingCsv() {
        val backupField = MainActivity::class.java.getDeclaredField("pendingBackupId").apply { isAccessible = true }
        val csvField = MainActivity::class.java.getDeclaredField("pendingExportId").apply { isAccessible = true }
        val snapshot = "{\"format\":\"MoonToShelf-library-backup\",\"formatVersion\":1,\"synthetic\":true}"
        var backupId = ""
        var csvId = ""
        activity.scenario.onActivity {
            backupId = PendingExportStore(it.filesDir.toPath().resolve("pending-library-backups")).prepare(snapshot)
            csvId = PendingExportStore(it.filesDir.toPath().resolve("pending-exports")).prepare("Title,ISBN\r\nSynthetic,9780306406157\r\n")
            backupField.set(it, backupId)
            csvField.set(it, csvId)
        }
        activity.scenario.recreate()
        activity.scenario.onActivity {
            assertEquals(backupId, backupField.get(it))
            assertEquals(csvId, csvField.get(it))
            val backups = PendingExportStore(it.filesDir.toPath().resolve("pending-library-backups"))
            val output = ByteArrayOutputStream()
            backups.writeTo(backupId, output)
            assertEquals(snapshot, output.toString(Charsets.UTF_8))
            backups.discard(backupId)
            PendingExportStore(it.filesDir.toPath().resolve("pending-exports")).discard(csvId)
            backupField.set(it, null)
            csvField.set(it, null)
        }
    }
}
