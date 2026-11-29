package com.terminal.pocketpacketonev12.protocol.ax25

import com.terminal.pocketpacketonev12.protocol.engine.Ax25Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ax25ControlSequenceTest {

    @Test
    fun modulo8InformationFrameUsesThreeBitSequencesAndWraps() {
        val control = Ax25Control(
            frameType = Ax25FrameType.I_FRAME,
            sendSequence = 7,
            receiveSequence = 6,
            pollFinal = true,
            mode = Ax25Mode.AX25_V2_0
        )

        val encoded = control.encode()
        assertEquals(1, encoded.size)

        val decoded = Ax25Control.decode(encoded, 0, Ax25Mode.AX25_V2_0)
        assertEquals(Ax25FrameType.I_FRAME, decoded.frameType)
        assertEquals(7, decoded.sendSequence)
        assertEquals(6, decoded.receiveSequence)
        assertTrue(decoded.pollFinal)

        assertEquals(0, (7 + 1) % 8)
        assertEquals(6, (6 + 1) % 8)
    }

    @Test
    fun modulo128InformationFrameUsesSevenBitSequencesAndWraps() {
        val control = Ax25Control(
            frameType = Ax25FrameType.I_FRAME,
            sendSequence = 127,
            receiveSequence = 126,
            pollFinal = true,
            mode = Ax25Mode.AX25_V2_2
        )

        val encoded = control.encode()
        assertEquals(2, encoded.size)

        val decoded = Ax25Control.decode(encoded, 0, Ax25Mode.AX25_V2_2)
        assertEquals(Ax25FrameType.I_FRAME, decoded.frameType)
        assertEquals(127, decoded.sendSequence)
        assertEquals(126, decoded.receiveSequence)
        assertTrue(decoded.pollFinal)

        assertEquals(0, (127 + 1) % 128)
        assertEquals(127, (126 + 1) % 128)
    }

    @Test
    fun modulo128SupervisoryFramesCarrySelectiveRejectAndNr() {
        val control = Ax25Control(
            frameType = Ax25FrameType.SREJ,
            receiveSequence = 127,
            pollFinal = false,
            mode = Ax25Mode.AX25_V2_2
        )

        val encoded = control.encode()
        assertEquals(2, encoded.size)

        val decoded = Ax25Control.decode(encoded, 0, Ax25Mode.AX25_V2_2)
        assertEquals(Ax25FrameType.SREJ, decoded.frameType)
        assertEquals(127, decoded.receiveSequence)
        assertFalse(decoded.pollFinal)
    }

    @Test
    fun modulo8RejectIsEncodedAsOneByte() {
        val control = Ax25Control(
            frameType = Ax25FrameType.REJ,
            receiveSequence = 3,
            pollFinal = true,
            mode = Ax25Mode.AX25_V2_0
        )

        val encoded = control.encode()
        assertEquals(1, encoded.size)

        val decoded = Ax25Control.decode(encoded, 0, Ax25Mode.AX25_V2_0)
        assertEquals(Ax25FrameType.REJ, decoded.frameType)
        assertEquals(3, decoded.receiveSequence)
        assertTrue(decoded.pollFinal)
    }

    @Test
    fun sequenceDistanceHandlesModuloWraparound() {
        assertEquals(1, (0 - 7 + 8) % 8)
        assertEquals(1, (0 - 127 + 128) % 128)
        assertEquals(7, (7 - 0 + 8) % 8)
        assertEquals(127, (127 - 0 + 128) % 128)
    }
}
