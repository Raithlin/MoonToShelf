// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import org.junit.Assert.*
import org.junit.Test

class FilenameHintsTest {
    @Test fun exactExamplesAreEditableHints() {
        assertEquals(FilenameHints("Eragon", "Christopher Paolini"), FilenameMetadata.suggest("_OceanOfPDF.com_Eragon_Christopher_Paolini"))
        assertEquals(FilenameHints("Brisingr", "Christopher Paolini", "The Inheritance Cycle", "3"),
            FilenameMetadata.suggest("_OceanOfPDF.com_Brisingr_The_Inheritance_Cycle_3_-_Christopher_Paolini"))
    }

    @Test fun prefixCaseSuffixAndExplicitMultiTokenAuthors() {
        assertEquals(FilenameHints("A Long Title", "Ursula K Le Guin"), FilenameMetadata.suggest("oCeAnOfPdF.CoM_A_Long_Title_-_Ursula_K_Le_Guin.EPUB"))
        assertEquals(FilenameHints("Eragon", "Christopher Paolini"), FilenameMetadata.suggest("_OCEANOFPDF.COM_Eragon_Christopher_Paolini.epub"))
        assertEquals(FilenameHints("Book", "Author", "The Example Saga", "2.5"), FilenameMetadata.suggest("OceanOfPDF.com_Book_The_Example_Saga_2.5_-_Author"))
    }

    @Test fun misspelledSourceIsNotARecognisedConvention() {
        assertNull(FilenameMetadata.suggest("_OceanOdPDF.com_Eragon_Christopher_Paolini"))
    }

    @Test fun ambiguityAndUnsupportedSeriesRemainInTitle() {
        assertEquals(FilenameHints("A Long Title Jane Smith"), FilenameMetadata.suggest("OceanOfPDF.com_A_Long_Title_Jane_Smith"))
        for (title in listOf("Book_1984", "Book_Cycle_3", "Book_The_Example_Cycle_IV", "Book_The_Example_Cycle_1e3", "Book_The_Example_Cycle_${"1".repeat(21)}")) {
            assertEquals(FilenameHints(title.replace('_', ' '), "Author"), FilenameMetadata.suggest("OceanOfPDF.com_${title}_-_Author"))
        }
    }

    @Test fun unknownPathsControlsAndOversizeAreRejected() {
        for (name in listOf("plain.epub", "Other.com_Eragon_Christopher_Paolini", "xOceanOfPDF.com_Book", "OceanOfPDF.com_", "../OceanOfPDF.com_Book", "OceanOfPDF.com_Book\\other", "OceanOfPDF.com_Book\u0000", "OceanOfPDF.com_" + "a".repeat(500))) {
            assertNull(name, FilenameMetadata.suggest(name))
        }
        val bounded = "OceanOfPDF.com_" + "a".repeat(500 - "OceanOfPDF.com_".length)
        assertEquals(500, bounded.length)
        assertNotNull(FilenameMetadata.suggest(bounded))
    }

    @Test fun seriesOnlyExtendsLocalLogAndDoesNotInferEditionOrReading() {
        val b = Book(1, "Book", filename = "original", seriesTitle = "=Series, name", seriesNumber = "3")
        assertEquals("", b.isbn)
        assertEquals(ReadingStatus.UNSTARTED, b.status)
        assertNull(b.startedOn)
        val log = CsvExports.readingLog(listOf(b))
        assertTrue(log.lineSequence().first().endsWith("Version,Series,Series Number"))
        assertTrue(log.contains("\"'=Series, name\",3\r\n"))
        assertEquals("Title,Author,ISBN,Shelves,Date Read\r\n", CsvExports.goodreads(listOf(b)))
    }
}
