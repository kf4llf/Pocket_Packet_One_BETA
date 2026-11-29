package com.terminal.pocketpacketonev12.protocol.engine

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Control
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Address
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Ax25StateMachineSequenceTest {

    private fun responderFrame(
        type: Ax25FrameType,
        source: Ax25Callsign,
        destination: Ax25Callsign,
        receiveSequence: Int = 0,
        sendSequence: Int = 0,
        pollFinal: Boolean = false,
        mode: Ax25Mode = Ax25Mode.AX25_V2_0
    ) = Ax25Frame(
        address = Ax25Address(destination = destination, source = source),
        control = Ax25Control(
            frameType = type,
            sendSequence = sendSequence,
            receiveSequence = receiveSequence,
            pollFinal = pollFinal,
            mode = mode
        ),
        isCommand = false
    )

    @Test
    fun delayedUaAfterConnectedDoesNotResetSequenceVariables() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val local = Ax25Callsign("W1AW", 0)
        val remote = Ax25Callsign("N1ABC", 0)
        val machine = Ax25StateMachine(
            myCall = local,
            remoteCall = remote,
            mode = Ax25Mode.AX25_V2_0,
            scope = this,
            t1TimeoutMs = 600_000L,
            t3TimeoutMs = 600_000L
        )

        machine.processIncomingFrame(responderFrame(
            Ax25FrameType.SABM,
            remote,
            local,
            pollFinal = true
        ))

        machine.vS = 3
        machine.vR = 4
        machine.vA = 2

        machine.processIncomingFrame(responderFrame(
            Ax25FrameType.UA,
            remote,
            local,
            pollFinal = false
        ))

        assertEquals(Ax25SessionState.CONNECTED, machine.state.value)
        assertEquals(3, machine.vS)
        assertEquals(4, machine.vR)
        assertEquals(2, machine.vA)
    }

    @Test
    fun duplicateIFrameIsAcknowledgedAtCurrentReceiveState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val local = Ax25Callsign("W1AW", 0)
        val remote = Ax25Callsign("N1ABC", 0)
        val machine = Ax25StateMachine(
            myCall = local,
            remoteCall = remote,
            mode = Ax25Mode.AX25_V2_0,
            scope = this,
            t1TimeoutMs = 600_000L,
            t3TimeoutMs = 600_000L
        )

        machine.processIncomingFrame(responderFrame(Ax25FrameType.SABM, remote, local))
        machine.processIncomingFrame(responderFrame(
            Ax25FrameType.I_FRAME,
            remote,
            local,
            sendSequence = 0,
            receiveSequence = 0
        ).copy(info = "first".toByteArray()))

        assertEquals(1, machine.vR)

        machine.processIncomingFrame(responderFrame(
            Ax25FrameType.I_FRAME,
            remote,
            local,
            sendSequence = 0,
            receiveSequence = 0
        ).copy(info = "duplicate".toByteArray()))

        val emitted = machine.outboundFrames.first()
        assertEquals(Ax25FrameType.RR, emitted.control.frameType)
        assertEquals(1, emitted.control.receiveSequence)
    }

    @Test
    fun outOfOrderIFrameUsesRejectAtModulo128() = runTest {
        val local = Ax25Callsign("W1AW", 0)
        val remote = Ax25Callsign("N1ABC", 0)
        val machine = Ax25StateMachine(
            myCall = local,
            remoteCall = remote,
            mode = Ax25Mode.AX25_V2_2,
            scope = this,
            t1TimeoutMs = 600_000L,
            t3TimeoutMs = 600_000L
        )

        machine.processIncomingFrame(responderFrame(
            Ax25FrameType.SABME,
            remote,
            local,
            mode = Ax25Mode.AX25_V2_2,
            pollFinal = true
        ))

        machine.processIncomingFrame(responderFrame(
            Ax25FrameType.I_FRAME,
            remote,
            local,
            sendSequence = 127,
            receiveSequence = 0,
            mode = Ax25Mode.AX25_V2_2
        ).copy(info = "data".toByteArray()))

        val emitted = machine.outboundFrames.first()
        assertEquals(Ax25FrameType.SREJ, emitted.control.frameType)
        assertEquals(0, emitted.control.receiveSequence)
    }

    @Test
    fun validAckRemovesOnlyAcknowledgedModulo128Frames() = runTest {
        val local = Ax25Callsign("W1AW", 0)
        val remote = Ax25Callsign("N1ABC", 0)
        val machine = Ax25StateMachine(
            myCall = local,
            remoteCall = remote,
            mode = Ax25Mode.AX25_V2_2,
            maxWindowSize = 4,
            scope = this,
            t1TimeoutMs = 600_000L,
            t3TimeoutMs = 600_000L
        )

        machine.processIncomingFrame(responderFrame(
            Ax25FrameType.SABME,
            remote,
            local,
            mode = Ax25Mode.AX25_V2_2
        ))

        machine.vS = 127
        machine.vA = 126

        machine.processIncomingFrame(responderFrame(
            Ax25FrameType.RR,
            remote,
            local,
            receiveSequence = 127,
            mode = Ax25Mode.AX25_V2_2
        ))

        assertEquals(127, machine.vA)

        machine.processIncomingFrame(responderFrame(
            Ax25FrameType.RR,
            remote,
            local,
            receiveSequence = 126,
            mode = Ax25Mode.AX25_V2_2
        ))

        assertEquals(127, machine.vA)
    }
}
