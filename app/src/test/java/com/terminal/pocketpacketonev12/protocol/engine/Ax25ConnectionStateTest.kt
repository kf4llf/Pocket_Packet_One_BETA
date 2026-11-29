package com.terminal.pocketpacketonev12.protocol.engine

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Address
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Control
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Ax25ConnectionStateTest {
    private val local = Ax25Callsign("W1AW", 0)
    private val remote = Ax25Callsign("N1ABC", 0)

    private fun peerFrame(
        type: Ax25FrameType,
        command: Boolean,
        pf: Boolean = false,
        mode: Ax25Mode = Ax25Mode.AX25_V2_0
    ) = Ax25Frame(
        address = Ax25Address(destination = local, source = remote),
        control = Ax25Control(frameType = type, pollFinal = pf, mode = mode),
        isCommand = command
    )

    @Test
    fun connectQueuesSabmAndAcceptsPeerUa() = runTest {
        val machine = Ax25StateMachine(local, scope = this, t1TimeoutMs = 10_000)
        val firstTx = async { machine.outboundFrames.first() }
        machine.connect(remote)
        runCurrent()
        assertEquals(Ax25FrameType.SABM, firstTx.await().control.frameType)
        assertEquals(Ax25SessionState.CONNECT_PENDING, machine.state.value)

        machine.processIncomingFrame(peerFrame(Ax25FrameType.UA, command = false, pf = true))
        assertEquals(Ax25SessionState.CONNECTED, machine.state.value)
    }

    @Test
    fun extendedModeConnectQueuesSabme() = runTest {
        val machine = Ax25StateMachine(local, mode = Ax25Mode.AX25_V2_2, scope = this)
        val firstTx = async { machine.outboundFrames.first() }
        machine.connect(remote)
        runCurrent()
        val frame = firstTx.await()
        assertEquals(Ax25FrameType.SABME, frame.control.frameType)
        assertTrue(frame.control.pollFinal)
    }

    @Test
    fun incomingSabmeGetsUaAndConnectedState() = runTest {
        val machine = Ax25StateMachine(local, scope = this)
        val response = async { machine.outboundFrames.first() }
        machine.processIncomingFrame(peerFrame(Ax25FrameType.SABME, command = true, pf = true, mode = Ax25Mode.AX25_V2_2))
        runCurrent()

        assertEquals(Ax25SessionState.CONNECTED, machine.state.value)
        assertEquals(Ax25Mode.AX25_V2_2, machine.mode)
        val ua = response.await()
        assertEquals(Ax25FrameType.UA, ua.control.frameType)
        assertFalse(ua.isCommand)
        assertTrue(ua.control.pollFinal)
    }

    @Test
    fun connectRequestIsRetriedAfterT1Expiry() = runTest {
        val machine = Ax25StateMachine(local, scope = this, t1TimeoutMs = 1_000, maxRetries = 1)
        val firstTx = async { machine.outboundFrames.first() }
        machine.connect(remote)
        runCurrent()
        assertEquals(Ax25FrameType.SABM, firstTx.await().control.frameType)

        val retryTx = async { machine.outboundFrames.first() }
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(Ax25FrameType.SABM, retryTx.await().control.frameType)
        assertEquals(Ax25SessionState.CONNECT_PENDING, machine.state.value)
    }

    @Test
    fun delayedUnsolicitedUaDoesNotChangeDisconnectedState() = runTest {
        val machine = Ax25StateMachine(local, remote, scope = this)
        machine.processIncomingFrame(peerFrame(Ax25FrameType.UA, command = false))
        assertEquals(Ax25SessionState.DISCONNECTED, machine.state.value)
    }
}
