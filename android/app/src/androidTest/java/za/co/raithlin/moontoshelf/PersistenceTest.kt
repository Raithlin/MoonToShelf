package za.co.raithlin.moontoshelf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import za.co.raithlin.moontoshelf.core.ReadingStatus
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    @Test fun confirmedHistoryAndObservationsSurviveReopening() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "test-${UUID.randomUUID()}.db"
        val repository = ReadingRepository(context, name)
        val start = LocalDate.now().minusDays(2).toString()
        try {
            val book = repository.add("Synthetic book", "Test author", "0441172717", "synthetic.epub")
            repository.start(book, start)
            repository.observe("/Apps/Books/.Moon+/Cache/synthetic.epub.po", "1703471974608*52@0#9486:100%", System.currentTimeMillis())
            val observed = repository.books.value.single()
            assertEquals(ReadingStatus.READING, observed.status)
            assertNull(observed.completedOn)
            repository.confirm(observed, ReadingStatus.COMPLETED, LocalDate.now().toString())
            repository.close()
            ReadingRepository(context, name).use { reopened ->
                val saved = reopened.books.value.single()
                assertEquals(ReadingStatus.COMPLETED, saved.status)
                assertEquals(start, saved.startedOn)
                assertEquals(LocalDate.now().toString(), saved.completedOn)
                assertNotNull(saved.lastReceivedAt)
                assertFalse(reopened.goodreadsCsv().contains("My Rating"))
            }
        } finally {
            repository.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun invalidPositionIsRetainedAsUnknownAndNeverStartsBook() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "test-${UUID.randomUUID()}.db"
        ReadingRepository(context, name).use { repository ->
            repository.observe("/Apps/Books/.Moon+/Cache/unknown.epub.po", "unsupported synthetic data", System.currentTimeMillis())
            val book = repository.books.value.single()
            assertEquals(ReadingStatus.UNSTARTED, book.status)
            assertNull(book.percentage)
            assertNull(book.startedOn)
            assertEquals(1, repository.observationCount())
        }
        context.deleteDatabase(name)
    }
}
