package com.terminal.pocketpacketonev12.protocol

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Address
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Control
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import com.terminal.pocketpacketonev12.protocol.kiss.KissCommand
import com.terminal.pocketpacketonev12.protocol.kiss.KissFrame
import com.terminal.pocketpacketonev12.protocol.kiss.KissFramer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProtocolPipelineTest {

    @Test
    fun testEndToEndProtocolPipelineAndSequencing() = runBlocking {
        // 1. Construct AX.25 Frame (UI / Text message)
        val src = Ax25Callsign("W1AW", 1)
        val dest = Ax25Callsign("CQ", 0)
        val payload = "Hello Packet Radio".toByteArray(Charsets.US_ASCII)

        val originalFrame = Ax25Frame(
            address = Ax25Address(destination = dest, source = src),
            control = Ax25Control(frameType = Ax25FrameType.UI),
            info = payload
        )

        // 2. Encode AX.25 bytes (including FCS CRC-16)
        val ax25Bytes = originalFrame.encode()

        // 3. Wrap in KISS Frame & Encode (with FEND/FESC escaping)
        val kissFrame = KissFrame(port = 0, command = KissCommand.DATA, data = ax25Bytes)
        val wireBytes = kissFrame.encode()

        // 4. Inbound transport simulation: Feed wire bytes into KissFramer
        val framer = KissFramer()
        framer.processBytes(wireBytes)

        val receivedKissFrame = framer.incomingFrames.first()
        assertEquals(0, receivedKissFrame.port)
        assertEquals(KissCommand.DATA, receivedKissFrame.command)

        // 5. Decode AX.25 frame from KISS data payload & Verify CRC
        val decodedAx25Frame = Ax25Frame.decode(receivedKissFrame.data, verifyCrc = true)
        assertNotNull(decodedAx25Frame)

        assertEquals("W1AW", decodedAx25Frame?.address?.source?.call)
        assertEquals(1, decodedAx25Frame?.address?.source?.ssid)
        assertEquals("CQ", decodedAx25Frame?.address?.destination?.call)
        assertEquals(Ax25FrameType.UI, decodedAx25Frame?.control?.frameType)
        assertArrayEquals(payload, decodedAx25Frame?.info)
    }
}
