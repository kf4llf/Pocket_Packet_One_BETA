package com.terminal.pocketpacketonev12.protocol.kiss

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class KissFramerTest {

    @Test
    fun testKissEncodingAndDecoding() = runBlocking {
        val payload = byteArrayOf(0x01, 0x02, KissFrame.FEND, KissFrame.FESC, 0x05)
        val originalFrame = KissFrame(port = 2, command = KissCommand.DATA, data = payload)

        val wireBytes = originalFrame.encode()

        val framer = KissFramer()

        // Feed bytes in two separate chunks to simulate streaming transport fragmentation
        val half = wireBytes.size / 2
        val chunk1 = wireBytes.copyOfRange(0, half)
        val chunk2 = wireBytes.copyOfRange(half, wireBytes.size)

        framer.processBytes(chunk1)
        framer.processBytes(chunk2)

        val receivedFrame = framer.incomingFrames.first()

        assertEquals(2, receivedFrame.port)
        assertEquals(KissCommand.DATA, receivedFrame.command)
        assertArrayEquals(payload, receivedFrame.data)
    }
}
