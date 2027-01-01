// SPDX-License-Identifier: GPL-3.0-or-later
package za.co.raithlin.moontoshelf

import org.junit.Assert.*
import org.junit.Test

class ReceiverErrorTest {
    @Test fun storageLimitTakesPriorityWithoutEncouragingRetries() {
        val expected = "Receiver storage limit reached. Stop the receiver and save a library backup. Retrying will not free space; existing history has been kept."
        assertEquals(expected, ReceiverService.uploadError(true, 0))
        assertEquals(expected, ReceiverService.uploadError(true, 1))
    }

    @Test fun ordinaryFailuresRetainRetryAdvice() {
        assertNull(ReceiverService.uploadError(false, 0))
        assertEquals("A local upload failed; retry from Moon+ Reader", ReceiverService.uploadError(false, 1))
    }
}
