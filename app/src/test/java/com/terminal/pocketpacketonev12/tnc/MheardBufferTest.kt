package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Address
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Control
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MheardBufferTest {

    @Test
    fun testMheardRecordingAndFormatting() {
        val buffer = MheardBuffer(maxEntries = 5)

        val src = Ax25Callsign("W1AW", 1)
        val dest = Ax25Callsign("APRS", 0)
        val digi = Ax25Callsign("WIDE1", 1, hasBeenRepeated = true)

        val frame = Ax25Frame(
            address = Ax25Address(destination = dest, source = src, digipeaters = listOf(digi)),
            control = Ax25Control(frameType = Ax25FrameType.UI),
            info = "Hello World".toByteArray()
        )

        buffer.recordFrame(frame, port = 0)
        buffer.recordFrame(frame, port = 0) // Record twice

        val entries = buffer.entriesFlow.value
        assertEquals(1, entries.size)
        assertEquals("W1AW-1", entries[0].callsign.formatted)
        assertEquals(2, entries[0].packetCount)

        val tableOutput = buffer.formatTableOutput()
        assertTrue(tableOutput.contains("W1AW-1"))
        assertTrue(tableOutput.contains("WIDE1-1"))
    }
}
