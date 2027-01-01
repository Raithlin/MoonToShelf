package za.co.raithlin.moontoshelf

import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.PendingExportStore
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class ExportRecreationTest {
    @get:Rule val activity = ActivityScenarioRule(MainActivity::class.java)

    @Test fun pendingSnapshotAndIdentifierSurviveActivityRecreation() {
        val field = MainActivity::class.java.getDeclaredField("pendingExportId").apply { isAccessible = true }
        val csv = "Title,ISBN\r\nSynthetic export snapshot,0441172717\r\n"
        var identifier = ""
        activity.scenario.onActivity {
            identifier = PendingExportStore(it.filesDir.toPath().resolve("pending-exports")).prepare(csv)
            field.set(it, identifier)
        }
        activity.scenario.recreate()
        activity.scenario.onActivity {
            assertEquals(identifier, field.get(it))
            val store = PendingExportStore(it.filesDir.toPath().resolve("pending-exports"))
            val output = ByteArrayOutputStream()
            store.writeTo(identifier, output)
            assertEquals(csv, output.toString(Charsets.UTF_8))
            store.discard(identifier)
            field.set(it, null)
        }
    }
}
