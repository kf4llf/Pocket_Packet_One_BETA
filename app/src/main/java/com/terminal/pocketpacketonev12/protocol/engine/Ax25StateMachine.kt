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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.ArrayDeque

/** AX.25 connected-mode link state machine. */
class Ax25StateMachine(
    var myCall: Ax25Callsign,
    var remoteCall: Ax25Callsign = Ax25Callsign("N0CALL", 0),
    var mode: Ax25Mode = Ax25Mode.AX25_V2_0,
    var maxWindowSize: Int = 1,
    var maxRetries: Int = 10,
    var t1TimeoutMs: Long = 6000L,
    var t3TimeoutMs: Long = 300000L,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) {
    private val _state = MutableStateFlow(Ax25SessionState.DISCONNECTED)
    val state: StateFlow<Ax25SessionState> = _state.asStateFlow()

    // A buffered channel prevents connection/control frames being dropped when the
    // TNC collector or transport is still starting up. These are events, not state.
    private val outboundChannel = Channel<Ax25Frame>(Channel.UNLIMITED)
    val outboundFrames: SharedFlow<Ax25Frame> = outboundChannel.receiveAsFlow()

    private val _receivedData = MutableSharedFlow<Pair<ByteArray, Boolean>>(extraBufferCapacity = 4096)
    val receivedData: SharedFlow<Pair<ByteArray, Boolean>> = _receivedData.asSharedFlow()

    var vS: Int = 0
    var vR: Int = 0
    var vA: Int = 0

    private var retryCount = 0
    private val unackedFrames = ArrayList<Ax25Frame>()
    private val outboundQueue = ArrayDeque<ByteArray>()
    private var t1Job: Job? = null
    private var t3Job: Job? = null

    val modulo: Int get() = if (mode == Ax25Mode.AX25_V2_2) 128 else 8

    fun connect(targetCall: Ax25Callsign) {
        if (_state.value == Ax25SessionState.CONNECTED ||
            _state.value == Ax25SessionState.CONNECT_PENDING ||
            _state.value == Ax25SessionState.DISCONNECT_PENDING
        ) return
        remoteCall = targetCall
        resetStateVariables()
        _state.value = Ax25SessionState.CONNECT_PENDING
        Log.d("AX25", "CONNECT requested to ${targetCall.formatted}")
        sendConnectFrame()
        startT1Timer()
    }

    private fun sendConnectFrame() {
        val type = if (mode == Ax25Mode.AX25_V2_2) Ax25FrameType.SABME else Ax25FrameType.SABM
        enqueue(Ax25Frame(
            address = Ax25Address(destination = remoteCall, source = myCall),
            control = Ax25Control(frameType = type, pollFinal = true, mode = mode),
            isCommand = true
        ))
        Log.d("AX25", "EMIT CONNECT: type=$type")
    }

    fun disconnect() {
        if (_state.value == Ax25SessionState.DISCONNECTED) return
        _state.value = Ax25SessionState.DISCONNECT_PENDING
        retryCount = 0
        sendDisconnectFrame()
        startT1Timer()
    }

    private fun sendDisconnectFrame() {
        enqueue(Ax25Frame(
            address = Ax25Address(destination = remoteCall, source = myCall),
            control = Ax25Control(frameType = Ax25FrameType.DISC, pollFinal = true, mode = mode),
            isCommand = true
        ))
    }

    fun sendData(payload: ByteArray) {
        if (_state.value != Ax25SessionState.CONNECTED || payload.isEmpty()) return
        outboundQueue.add(payload.copyOf())
        trySendNextPendingMessage()
    }

    private fun trySendNextPendingMessage() {
        if (_state.value != Ax25SessionState.CONNECTED) return
        val window = maxWindowSize.coerceIn(1, modulo - 1)
        while (outboundQueue.isNotEmpty() && (vS - vA + modulo) % modulo < window) {
            val payload = outboundQueue.poll() ?: break
            val frame = Ax25Frame(
                address = Ax25Address(destination = remoteCall, source = myCall),
                control = Ax25Control(
                    frameType = Ax25FrameType.I_FRAME,
                    sendSequence = vS,
                    receiveSequence = vR,
                    pollFinal = false,
                    mode = mode
                ),
                info = payload,
                isCommand = true
            )
            vS = (vS + 1) % modulo
            unackedFrames.add(frame)
            enqueue(frame)
            startT1Timer()
        }
    }

    fun sendUnnumberedInfo(destination: Ax25Callsign, payload: ByteArray, digipeaters: List<Ax25Callsign> = emptyList()) {
        enqueue(Ax25Frame(
            address = Ax25Address(destination = destination, source = myCall, digipeaters = digipeaters),
            control = Ax25Control(frameType = Ax25FrameType.UI, mode = mode),
            info = payload,
            isCommand = true
        ))
    }

    fun processIncomingFrame(frame: Ax25Frame) {
        val dest = frame.address.destination
        val src = frame.address.source
        if (!dest.call.equals(myCall.call, ignoreCase = true) || dest.ssid != myCall.ssid) return

        if (frame.control.frameType == Ax25FrameType.UI) {
            scope.launch { _receivedData.emit(Pair(frame.info, frame.control.pollFinal)) }
            return
        }

        val type = frame.control.frameType
        val currentState = _state.value
        if ((currentState == Ax25SessionState.CONNECTED || currentState == Ax25SessionState.CONNECT_PENDING ||
                    currentState == Ax25SessionState.DISCONNECT_PENDING) &&
            !src.call.equals(remoteCall.call, ignoreCase = true)
        ) return

        Log.d("AX25", "INCOMING: type=$type src=${src.formatted} ns=${frame.control.sendSequence} nr=${frame.control.receiveSequence} pf=${frame.control.pollFinal} state=$currentState")

        when (type) {
            Ax25FrameType.SABM, Ax25FrameType.SABME -> {
                // A peer may initiate a link while idle; do not steal an active link
                // from a different station.
                if (currentState == Ax25SessionState.CONNECTED &&
                    !src.call.equals(remoteCall.call, ignoreCase = true)) return
                remoteCall = src
                mode = if (type == Ax25FrameType.SABME) Ax25Mode.AX25_V2_2 else Ax25Mode.AX25_V2_0
                resetStateVariables()
                _state.value = Ax25SessionState.CONNECTED
                sendResponseFrame(Ax25FrameType.UA, frame.control.pollFinal)
                stopT1Timer()
                startT3Timer()
            }
            Ax25FrameType.DISC -> {
                remoteCall = src
                // Queue UA before changing state so the response is not suppressed.
                enqueue(responseFrame(Ax25FrameType.UA, frame.control.pollFinal))
                _state.value = Ax25SessionState.DISCONNECTED
                stopAllTimers()
            }
            Ax25FrameType.UA -> {
                if (frame.isCommand) return
                when (currentState) {
                    Ax25SessionState.CONNECT_PENDING -> {
                        remoteCall = src
                        resetStateVariables()
                        _state.value = Ax25SessionState.CONNECTED
                        stopT1Timer()
                        startT3Timer()
                        Log.d("AX25", "CONNECTED via UA")
                    }
                    Ax25SessionState.DISCONNECT_PENDING -> {
                        _state.value = Ax25SessionState.DISCONNECTED
                        stopAllTimers()
                    }
                    else -> Unit // Ignore stale/unsolicited UA; never reset active counters.
                }
            }
            Ax25FrameType.DM -> {
                _state.value = Ax25SessionState.DISCONNECTED
                stopAllTimers()
            }
            Ax25FrameType.I_FRAME -> if (_state.value == Ax25SessionState.CONNECTED) {
                val ns = frame.control.sendSequence
                processAckSequence(frame.control.receiveSequence)
                if (ns == vR) {
                    vR = (vR + 1) % modulo
                    scope.launch { _receivedData.emit(Pair(frame.info, frame.control.pollFinal)) }
                    if (frame.control.pollFinal) sendResponseFrame(Ax25FrameType.RR, true)
                } else if (isDuplicateSequence(ns, vR)) {
                    sendResponseFrame(Ax25FrameType.RR, frame.control.pollFinal)
                } else {
                    val reject = if (mode == Ax25Mode.AX25_V2_2) Ax25FrameType.SREJ else Ax25FrameType.REJ
                    sendResponseFrame(reject, frame.control.pollFinal)
                }
                resetT3Timer()
            }
            Ax25FrameType.RR, Ax25FrameType.RNR -> if (_state.value == Ax25SessionState.CONNECTED) {
                processAckSequence(frame.control.receiveSequence)
                if (frame.isCommand && frame.control.pollFinal) sendResponseFrame(Ax25FrameType.RR, true)
                resetT3Timer()
            }
            Ax25FrameType.REJ, Ax25FrameType.SREJ -> if (_state.value == Ax25SessionState.CONNECTED) {
                processAckSequence(frame.control.receiveSequence)
                retransmitUnackedFrames()
                resetT3Timer()
            }
            else -> Unit
        }
    }

    private fun isDuplicateSequence(ns: Int, vr: Int): Boolean {
        val diff = (vr - ns + modulo) % modulo
        return diff in 1..maxWindowSize.coerceIn(1, modulo - 1)
    }

    private fun processAckSequence(nr: Int) {
        val outstanding = (vS - vA + modulo) % modulo
        val ackDiff = (nr - vA + modulo) % modulo
        // N(R) must be within [V(A), V(S)] and acknowledge no more than sent.
        if (ackDiff == 0 || ackDiff > outstanding) return
        unackedFrames.removeAll { frame ->
            ((frame.control.sendSequence - vA + modulo) % modulo) < ackDiff
        }
        vA = nr
        if (unackedFrames.isEmpty()) {
            stopT1Timer()
            retryCount = 0
        } else {
            startT1Timer()
        }
        trySendNextPendingMessage()
    }

    private fun responseFrame(type: Ax25FrameType, pollFinal: Boolean) = Ax25Frame(
        address = Ax25Address(destination = remoteCall, source = myCall),
        control = Ax25Control(frameType = type, receiveSequence = vR, pollFinal = pollFinal, mode = mode),
        isCommand = false
    )

    private fun sendResponseFrame(type: Ax25FrameType, pollFinal: Boolean) {
        if (_state.value != Ax25SessionState.CONNECTED) return
        enqueue(responseFrame(type, pollFinal))
    }

    private fun enqueue(frame: Ax25Frame) {
        outboundChannel.trySend(frame)
    }

    private fun startT1Timer() {
        t1Job?.cancel()
        t1Job = scope.launch {
            delay(t1TimeoutMs)
            handleT1Timeout()
        }
    }

    private fun handleT1Timeout() {
        retryCount++
        if (retryCount > maxRetries) {
            _state.value = Ax25SessionState.REJECT_TIMED_OUT
            stopAllTimers()
            return
        }
        when (_state.value) {
            Ax25SessionState.CONNECT_PENDING -> {
                sendConnectFrame()
                startT1Timer()
            }
            Ax25SessionState.DISCONNECT_PENDING -> {
                sendDisconnectFrame()
                startT1Timer()
            }
            Ax25SessionState.CONNECTED -> {
                if (unackedFrames.isNotEmpty()) {
                    retransmitUnackedFrames()
                } else stopT1Timer()
            }
            else -> Unit
        }
    }

    private fun startT3Timer() {
        t3Job?.cancel()
        t3Job = scope.launch { delay(t3TimeoutMs) }
    }

    private fun resetT3Timer() {
        startT3Timer()
    }

    private fun retransmitUnackedFrames() {
        if (_state.value != Ax25SessionState.CONNECTED) return
        unackedFrames.forEach { frame ->
            enqueue(frame.copy(control = frame.control.copy(receiveSequence = vR)))
        }
        startT1Timer()
    }

    private fun resetStateVariables() {
        vS = 0
        vR = 0
        vA = 0
        retryCount = 0
        unackedFrames.clear()
        outboundQueue.clear()
    }

    private fun stopT1Timer() {
        t1Job?.cancel()
        t1Job = null
    }

    private fun stopAllTimers() {
        t1Job?.cancel()
        t3Job?.cancel()
        t1Job = null
        t3Job = null
        resetStateVariables()
    }
}
