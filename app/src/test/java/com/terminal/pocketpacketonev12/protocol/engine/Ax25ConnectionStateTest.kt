package com.terminal.pocketpacketonev12.protocol.engine

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Address
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Control
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
    fun connectQueuesSabmAndAcceptsPeerUa() = runBlocking {
        val machine = Ax25StateMachine(local, scope = CoroutineScope(Dispatchers.Default), t1TimeoutMs = 10_000)
        val firstTx = async { machine.outboundFrames.first() }
        machine.connect(remote)
        assertEquals(Ax25FrameType.SABM, firstTx.await().control.frameType)
        assertEquals(Ax25SessionState.CONNECT_PENDING, machine.state.value)

        machine.processIncomingFrame(peerFrame(Ax25FrameType.UA, command = false, pf = true))
        assertEquals(Ax25SessionState.CONNECTED, machine.state.value)
        machine.disconnect()
    }

    @Test
    fun extendedModeConnectQueuesSabme() = runBlocking {
        val machine = Ax25StateMachine(local, mode = Ax25Mode.AX25_V2_2, scope = CoroutineScope(Dispatchers.Default))
        val firstTx = async { machine.outboundFrames.first() }
        machine.connect(remote)
        val frame = firstTx.await()
        assertEquals(Ax25FrameType.SABME, frame.control.frameType)
        assertTrue(frame.control.pollFinal)
        machine.disconnect()
    }

    @Test
    fun incomingSabmeGetsUaAndConnectedState() = runBlocking {
        val machine = Ax25StateMachine(local, scope = CoroutineScope(Dispatchers.Default))
        val response = async { machine.outboundFrames.first() }
        machine.processIncomingFrame(peerFrame(Ax25FrameType.SABME, command = true, pf = true, mode = Ax25Mode.AX25_V2_2))

        assertEquals(Ax25SessionState.CONNECTED, machine.state.value)
        assertEquals(Ax25Mode.AX25_V2_2, machine.mode)
        val ua = response.await()
        assertEquals(Ax25FrameType.UA, ua.control.frameType)
        assertFalse(ua.isCommand)
        assertTrue(ua.control.pollFinal)
        machine.disconnect()
    }

    @Test
    fun connectRequestIsRetriedAfterT1Expiry() = runBlocking {
        val machine = Ax25StateMachine(local, scope = CoroutineScope(Dispatchers.Default), t1TimeoutMs = 500, maxRetries = 1)
        val firstTx = async { machine.outboundFrames.first() }
        machine.connect(remote)
        assertEquals(Ax25FrameType.SABM, firstTx.await().control.frameType)

        val retryTx = async { machine.outboundFrames.first() }
        kotlinx.coroutines.delay(600)
        assertEquals(Ax25FrameType.SABM, retryTx.await().control.frameType)
        assertEquals(Ax25SessionState.CONNECT_PENDING, machine.state.value)
        machine.disconnect()
    }

    @Test
    fun delayedUnsolicitedUaDoesNotChangeDisconnectedState() = runBlocking {
        val machine = Ax25StateMachine(local, remote, scope = CoroutineScope(Dispatchers.Default))
        machine.processIncomingFrame(peerFrame(Ax25FrameType.UA, command = false))
        assertEquals(Ax25SessionState.DISCONNECTED, machine.state.value)
        machine.disconnect()
    }
}
