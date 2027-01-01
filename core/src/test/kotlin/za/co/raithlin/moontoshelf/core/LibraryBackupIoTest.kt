// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class LibraryBackupIoTest {
    @Test fun preservesUtf8ContentAndLeavesStreamOwnershipWithCaller() {
        val text = "{\"title\":\"Café 📚\"}\n"
        var closed = false
        val input = object : ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)) {
            override fun close() { closed = true; super.close() }
        }
        assertEquals(text, LibraryBackupIo.read(input))
        assertFalse(closed)
    }

    @Test fun rejectsMalformedUtf8RatherThanChangingLibraryData() {
        assertThrows(IllegalArgumentException::class.java) {
            LibraryBackupIo.read(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28)))
        }
    }

    @Test fun boundsInputWithoutReadingAnUnboundedProvider() {
        var consumed = 0
        val infinite = object : InputStream() {
            override fun read(): Int { consumed++; return 'x'.code }
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                java.util.Arrays.fill(bytes, offset, offset + length, 'x'.code.toByte())
                consumed += length
                return length
            }
        }
        assertThrows(IllegalArgumentException::class.java) { LibraryBackupIo.read(infinite) }
        assertEquals(LibraryBackupIo.MAX_BYTES + 1, consumed)
    }

    @Test fun acceptsTheExactByteLimit() {
        val bytes = ByteArray(LibraryBackupIo.MAX_BYTES) { 'x'.code.toByte() }
        assertEquals(bytes.size, LibraryBackupIo.read(ByteArrayInputStream(bytes)).length)
    }
}
