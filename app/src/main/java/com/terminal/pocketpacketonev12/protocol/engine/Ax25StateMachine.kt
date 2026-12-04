package com.terminal.pocketpacketonev12.protocol.engine

import android.util.Log
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Address
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Control
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.ArrayDeque

/**
 * AX25Toolkit (solariun/AX25Toolkit lib/ax25lib.cpp) faithful port for AX.25 Link Layer State Machine.
 * Uses bitwise modulo wrapping (& (modulo - 1)), T3 keep-alive timer resets on ACK, and strict windowing.
 */
class Ax25StateMachine(
    var myCall: Ax25Callsign,
    var remoteCall: Ax25Callsign = Ax25Callsign("N0CALL", 0),
    var mode: Ax25Mode = Ax25Mode.AX25_V2_0,
    var maxWindowSize: Int = 3, // AX25Toolkit default window = 3
    var maxRetries: Int = 10,   // AX25Toolkit default N2 = 10
    var paclen: Int = 128,
    var txDelay: Int = 40,
    var frackSec: Int = 7,
    var t2TimeoutMs: Long = 1500L,
    var t3TimeoutMs: Long = 20000L, // 20s T3 Link Keep-Alive timer
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) {

    private val _state = MutableStateFlow(Ax25SessionState.DISCONNECTED)
    val state: StateFlow<Ax25SessionState> = _state.asStateFlow()

    private val _outboundFrames = MutableSharedFlow<Ax25Frame>(extraBufferCapacity = 4096)
    val outboundFrames: SharedFlow<Ax25Frame> = _outboundFrames.asSharedFlow()

    private val _receivedData = MutableSharedFlow<Pair<ByteArray, Boolean>>(extraBufferCapacity = 4096)
    val receivedData: SharedFlow<Pair<ByteArray, Boolean>> = _receivedData.asSharedFlow()

    var vS: Int = 0 // vs_ (Send State Variable N(S))
    var vR: Int = 0 // vr_ (Receive State Variable N(R))
    var vA: Int = 0 // va_ (Acknowledge State Variable N(A))

    private var retryCount = 0 // retry_
    private var pollSent = 0   // poll_sent_ (AX25Toolkit poll tracking)
    private val unackedFrames = ArrayList<UnackedFrame>()
    private val outboundQueue = ArrayDeque<ByteArray>()

    private var t1Job: Job? = null
    private var t2Job: Job? = null
    private var t3Job: Job? = null

    // AX25Toolkit T2 coalescing variables
    private var ackPending = false
    private var t2ExpTime = 0L

    class UnackedFrame(val ns: Int, val data: ByteArray)

    val modulo: Int
        get() = if (mode == Ax25Mode.AX25_V2_2) 128 else 8

    fun seqMask(valNum: Int): Int {
        return valNum and (modulo - 1)
    }

    /**
     * AX25Toolkit compute_t1() formula:
     * max(t1_ms, window * mtu * 40000 / baud)
     */
    fun computeDynamicT1Ms(): Long {
        val baud = if (mode == Ax25Mode.AX25_V2_2) 9600 else 1200
        val baseMs = (frackSec * 1000L).coerceAtLeast(15000L)
        val calc = (maxWindowSize * paclen * 40000L) / baud
        return maxOf(baseMs, calc)
    }

    fun connect(targetCall: Ax25Callsign) {
        remoteCall = targetCall
        _state.value = Ax25SessionState.CONNECT_PENDING
        resetStateVariables()
        logDebug("AX25", "CONNECT requested to ${targetCall.formatted}")

        sendSabmFrame()
        startT1Timer()
    }

    private fun sendSabmFrame() {
        val frameType = if (mode == Ax25Mode.AX25_V2_2) Ax25FrameType.SABME else Ax25FrameType.SABM
        val frame = Ax25Frame(
            address = Ax25Address(destination = remoteCall, source = myCall),
            control = Ax25Control(
                frameType = frameType,
                pollFinal = true,
                mode = mode
            ),
            isCommand = true
        )
        pollSent++
        logDebug("AX25", "EMIT SABM/SABME")
        _outboundFrames.tryEmit(frame)
    }

    fun disconnect() {
        if (_state.value == Ax25SessionState.DISCONNECTED) return
        _state.value = Ax25SessionState.DISCONNECT_PENDING
        retryCount = 0
        logDebug("AX25", "DISCONNECT requested")

        sendDiscFrame()
        startT1Timer()
    }

    private fun sendDiscFrame() {
        val frame = Ax25Frame(
            address = Ax25Address(destination = remoteCall, source = myCall),
            control = Ax25Control(
                frameType = Ax25FrameType.DISC,
                pollFinal = true,
                mode = mode
            ),
            isCommand = true
        )
        pollSent++
        logDebug("AX25", "EMIT DISC")
        _outboundFrames.tryEmit(frame)
    }

    fun sendData(payload: ByteArray) {
        if (_state.value != Ax25SessionState.CONNECTED) return
        logDebug("AX25", "QUEUE DATA: size=${payload.size} string='${String(payload, Charsets.US_ASCII).trim()}' vS=$vS vA=$vA unacked=${unackedFrames.size}")
        for (off in payload.indices step paclen) {
            val chunk = payload.copyOfRange(off, minOf(off + paclen, payload.size))
            outboundQueue.add(chunk)
        }
        flushWindow()
    }

    private fun flushWindow() {
        if (_state.value != Ax25SessionState.CONNECTED) return
        while (outboundQueue.isNotEmpty() && unackedFrames.size < maxWindowSize) {
            val chunk = outboundQueue.poll() ?: break
            val ns = vS
            vS = seqMask(vS + 1)
            unackedFrames.add(UnackedFrame(ns, chunk))

            val windowFull = unackedFrames.size >= maxWindowSize
            if (windowFull) pollSent++

            val frame = Ax25Frame(
                address = Ax25Address(destination = remoteCall, source = myCall),
                control = Ax25Control(
                    frameType = Ax25FrameType.I_FRAME,
                    sendSequence = ns,
                    receiveSequence = vR,
                    pollFinal = windowFull,
                    mode = mode
                ),
                info = chunk,
                isCommand = true
            )
            logDebug("AX25", "SEND I-FRAME: ns=$ns nr=$vR pf=$windowFull size=${chunk.size}")
            _outboundFrames.tryEmit(frame)
            stopT2Timer() // Piggybacks NR, clears pending delayed ACK
        }
        if (unackedFrames.isNotEmpty() && t1Job == null) {
            startT1Timer()
        }
    }

    fun sendUnnumberedInfo(destination: Ax25Callsign, payload: ByteArray, digipeaters: List<Ax25Callsign> = emptyList()) {
        val frame = Ax25Frame(
            address = Ax25Address(destination = destination, source = myCall, digipeaters = digipeaters),
            control = Ax25Control(
                frameType = Ax25FrameType.UI,
                pollFinal = false,
                mode = mode
            ),
            info = payload,
            isCommand = true
        )
        _outboundFrames.tryEmit(frame)
    }

    fun processIncomingFrame(frame: Ax25Frame) {
        val dest = frame.address.destination
        val src = frame.address.source
        val isForMe = dest.call.equals(myCall.call, ignoreCase = true)

        if (frame.control.frameType == Ax25FrameType.UI) {
            if (isForMe) {
                scope.launch { _receivedData.emit(Pair(frame.info, frame.control.pollFinal)) }
            }
            return
        }

        if (!isForMe) return

        // Filter strict callsign match ONLY when already in an established CONNECTED session
        if (_state.value == Ax25SessionState.CONNECTED) {
            if (!src.call.equals(remoteCall.call, ignoreCase = true)) return
        }

        logDebug("AX25", "INCOMING: type=${frame.control.frameType} src=${src.formatted} ns=${frame.control.sendSequence} nr=${frame.control.receiveSequence} pf=${frame.control.pollFinal}")

        // Any received frame resets the T3 keep-alive inactivity timer (AX25Toolkit design)
        resetT3Timer()

        when (frame.control.frameType) {
            Ax25FrameType.SABM, Ax25FrameType.SABME -> {
                remoteCall = src
                mode = if (frame.control.frameType == Ax25FrameType.SABME) Ax25Mode.AX25_V2_2 else Ax25Mode.AX25_V2_0
                resetStateVariables()
                _state.value = Ax25SessionState.CONNECTED

                sendUaFrame(frame.control.pollFinal)
                stopT1Timer()
                stopT2Timer()
                startT3Timer()
            }

            Ax25FrameType.DISC -> {
                sendUaFrame(frame.control.pollFinal)
                _state.value = Ax25SessionState.DISCONNECTED
                stopAllTimers()
            }

            Ax25FrameType.UA -> {
                if (_state.value == Ax25SessionState.CONNECT_PENDING || _state.value == Ax25SessionState.DISCONNECT_PENDING) {
                    if (_state.value == Ax25SessionState.CONNECT_PENDING) {
                        remoteCall = src
                        resetStateVariables()
                        _state.value = Ax25SessionState.CONNECTED
                        logDebug("AX25", "CONNECTED via UA from ${src.formatted}")
                        flushWindow()
                    } else {
                        _state.value = Ax25SessionState.DISCONNECTED
                        logDebug("AX25", "DISCONNECTED via UA from ${src.formatted}")
                    }
                    stopT1Timer()
                    stopT2Timer()
                    startT3Timer()
                }
            }

            Ax25FrameType.DM -> {
                stopT1Timer()
                _state.value = Ax25SessionState.DISCONNECTED
                stopAllTimers()
            }

            Ax25FrameType.I_FRAME -> {
                if (_state.value == Ax25SessionState.CONNECTED) {
                    val ns = frame.control.sendSequence
                    val nr = frame.control.receiveSequence

                    processNr(nr)

                    if (ns == vR) {
                        vR = seqMask(vR + 1)
                        scope.launch { _receivedData.emit(Pair(frame.info, frame.control.pollFinal)) }

                        if (frame.control.pollFinal) {
                            stopT2Timer()
                            sendRrFrame(true)
                        } else {
                            startT2Timer()
                        }
                    } else {
                        // Out-of-sequence: send REJ (AX25Toolkit design)
                        stopT2Timer()
                        val rejType = if (mode == Ax25Mode.AX25_V2_2) Ax25FrameType.SREJ else Ax25FrameType.REJ
                        sendResponseFrame(rejType, pollFinal = frame.control.pollFinal)
                    }
                }
            }

            Ax25FrameType.RR, Ax25FrameType.RNR -> {
                if (_state.value == Ax25SessionState.CONNECTED) {
                    processNr(frame.control.receiveSequence)

                    if (frame.control.pollFinal) {
                        if (pollSent > 0) {
                            pollSent--
                            retryCount = 0
                            resetT3Timer() // Successfully received F=1 response to our poll -> reset T3 keep-alive timer
                        } else {
                            stopT2Timer()
                            sendRrFrame(true)
                        }
                    }
                }
            }

            Ax25FrameType.REJ, Ax25FrameType.SREJ -> {
                if (_state.value == Ax25SessionState.CONNECTED) {
                    while (unackedFrames.isNotEmpty() && unackedFrames.first().ns != frame.control.receiveSequence) {
                        unackedFrames.removeAt(0)
                    }
                    vA = frame.control.receiveSequence
                    retryCount = 0
                    retransmitAll()
                    flushWindow()
                }
            }

            else -> {}
        }
    }

    private fun processNr(nr: Int) {
        while (unackedFrames.isNotEmpty() && unackedFrames.first().ns != nr) {
            unackedFrames.removeAt(0)
        }
        vA = nr
        retryCount = 0
        if (unackedFrames.isEmpty()) {
            stopT1Timer()
        } else {
            startT1Timer()
        }
        flushWindow()
    }

    private fun sendUaFrame(pf: Boolean) {
        val frame = Ax25Frame(
            address = Ax25Address(destination = remoteCall, source = myCall),
            control = Ax25Control(
                frameType = Ax25FrameType.UA,
                pollFinal = pf,
                mode = mode
            ),
            isCommand = false
        )
        _outboundFrames.tryEmit(frame)
    }

    private fun sendRrFrame(pf: Boolean) {
        val frame = Ax25Frame(
            address = Ax25Address(destination = remoteCall, source = myCall),
            control = Ax25Control(
                frameType = Ax25FrameType.RR,
                sendSequence = 0,
                receiveSequence = vR,
                pollFinal = pf,
                mode = mode
            ),
            isCommand = false
        )
        logDebug("AX25", "EMIT RR: nr=$vR pf=$pf")
        _outboundFrames.tryEmit(frame)
    }

    private fun sendResponseFrame(type: Ax25FrameType, pollFinal: Boolean) {
        val frame = Ax25Frame(
            address = Ax25Address(destination = remoteCall, source = myCall),
            control = Ax25Control(
                frameType = type,
                sendSequence = 0,
                receiveSequence = vR,
                pollFinal = pollFinal,
                mode = mode
            ),
            isCommand = false
        )
        _outboundFrames.tryEmit(frame)
    }

    /**
     * AX25Toolkit keep-alive tick / poll:
     * When T3 expires, sends RR with P=1 and starts T1 retransmit timer.
     */
    private fun sendKeepAlivePoll() {
        if (_state.value != Ax25SessionState.CONNECTED) return
        pollSent++
        val frame = Ax25Frame(
            address = Ax25Address(destination = remoteCall, source = myCall),
            control = Ax25Control(
                frameType = Ax25FrameType.RR,
                sendSequence = 0,
                receiveSequence = vR,
                pollFinal = true,
                mode = mode
            ),
            isCommand = true
        )
        logDebug("AX25", "EMIT T3 KEEP-ALIVE POLL: RR P=1 (pollSent=$pollSent)")
        _outboundFrames.tryEmit(frame)
        startT1Timer()
    }

    private fun startT1Timer() {
        t1Job?.cancel()
        val dynamicT1 = computeDynamicT1Ms()
        t1Job = scope.launch {
            delay(dynamicT1)
            handleT1Timeout()
        }
    }

    private fun startT2Timer() {
        ackPending = true
        t2ExpTime = System.currentTimeMillis() + t2TimeoutMs
        if (t2Job == null || t2Job?.isActive != true) {
            t2Job = scope.launch {
                while (ackPending && _state.value == Ax25SessionState.CONNECTED) {
                    val remaining = t2ExpTime - System.currentTimeMillis()
                    if (remaining <= 0) break
                    delay(remaining.coerceAtLeast(10L))
                }
                if (ackPending && _state.value == Ax25SessionState.CONNECTED) {
                    ackPending = false
                    logDebug("AX25", "T2 Delayed ACK expired -> EMIT single cumulative RR nr=$vR pf=false")
                    sendRrFrame(false)
                }
            }
        }
    }

    private fun stopT2Timer() {
        ackPending = false
        t2Job?.cancel()
        t2Job = null
    }

    private fun handleT1Timeout() {
        retryCount++
        logDebug("AX25", "T1 TIMEOUT #$retryCount (Max N2=$maxRetries)")
        if (retryCount > maxRetries) {
            _state.value = Ax25SessionState.REJECT_TIMED_OUT
            stopAllTimers()
            return
        }

        when (_state.value) {
            Ax25SessionState.CONNECT_PENDING -> {
                sendSabmFrame()
                startT1Timer()
            }
            Ax25SessionState.CONNECTED -> {
                if (unackedFrames.isNotEmpty()) {
                    retransmitAll()
                } else if (pollSent > 0) {
                    // Keep-alive poll got no response — re-poll
                    sendKeepAlivePoll()
                }
            }
            Ax25SessionState.DISCONNECT_PENDING -> {
                sendDiscFrame()
                startT1Timer()
            }
            else -> {}
        }
    }

    private fun startT3Timer() {
        t3Job?.cancel()
        if (_state.value != Ax25SessionState.CONNECTED) return
        t3Job = scope.launch {
            delay(t3TimeoutMs)
            if (_state.value == Ax25SessionState.CONNECTED) {
                logDebug("AX25", "T3 Keep-Alive Inactivity Timeout -> Sending Keep-Alive Poll")
                sendKeepAlivePoll()
            }
        }
    }

    private fun resetT3Timer() {
        startT3Timer()
    }

    private fun retransmitAll() {
        if (_state.value != Ax25SessionState.CONNECTED || unackedFrames.isEmpty()) return
        logDebug("AX25", "Go-Back-N RETRANSMIT unacked count=${unackedFrames.size}")
        vS = vA
        val snapshot = ArrayList(unackedFrames)
        unackedFrames.clear()
        for ((idx, uf) in snapshot.withIndex()) {
            val last = (idx == snapshot.size - 1)
            if (last) pollSent++
            val frame = Ax25Frame(
                address = Ax25Address(destination = remoteCall, source = myCall),
                control = Ax25Control(
                    frameType = Ax25FrameType.I_FRAME,
                    sendSequence = vS,
                    receiveSequence = vR,
                    pollFinal = last,
                    mode = mode
                ),
                info = uf.data,
                isCommand = true
            )
            unackedFrames.add(UnackedFrame(vS, uf.data))
            vS = seqMask(vS + 1)
            _outboundFrames.tryEmit(frame)
        }
        startT1Timer()
    }

    private fun resetStateVariables() {
        vS = 0
        vR = 0
        vA = 0
        retryCount = 0
        pollSent = 0
        ackPending = false
        unackedFrames.clear()
        outboundQueue.clear()
    }

    private fun stopT1Timer() {
        t1Job?.cancel()
        t1Job = null
        retryCount = 0
    }

    private fun stopAllTimers() {
        t1Job?.cancel()
        t1Job = null
        t3Job?.cancel()
        t3Job = null
        stopT2Timer()
        resetStateVariables()
    }

    private fun logDebug(tag: String, msg: String) {
        try {
            Log.d(tag, msg)
        } catch (_: Throwable) {
            // Ignored in local JUnit unit tests
        }
    }
}
