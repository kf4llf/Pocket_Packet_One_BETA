package com.terminal.pocketpacketonev12.protocol.ax25

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ax25CrcTest {

    @Test
    fun testCrcCalculationAndVerification() {
        val payload = "CQ DE N0CALL".toByteArray(Charsets.US_ASCII)

        val frameWithFcs = Ax25Crc.appendFcs(payload)

        assertEquals(payload.size + 2, frameWithFcs.size)
        assertTrue(Ax25Crc.verify(frameWithFcs))
    }
}
