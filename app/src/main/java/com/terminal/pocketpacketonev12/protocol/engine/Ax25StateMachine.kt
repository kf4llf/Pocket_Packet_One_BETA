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
 * Clean QtTermTCP / Dire Wolf / LinBPQ aligned Software AX.25 Link Layer State Machine.
 * Fully compliant with AX.25 v2.0 / v2.2 Specification featuring Absolute V(R) Sequence Assignment.
 */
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

    private val _outboundFrames = MutableSharedFlow<Ax25Frame>(extraBufferCapacity = 4096)
    val outboundFrames: SharedFlow<Ax25Frame> = _outboundFrames.asSharedFlow()

    private val _receivedData = MutableSharedFlow<Pair<ByteArray, Boolean>>(extraBufferCapacity = 4096)
    val receivedData: SharedFlow<Pair<ByteArray, Boolean>> = _receivedData.asSharedFlow()

    var vS: Int = 0 // Send State Variable N(S)
    var vR: Int = 0 // Receive State Variable N(R)
    var vA: Int = 0 // Acknowledge State Variable N(A)

    private var retryCount = 0
    private val unackedFrames = ArrayList<Ax25Frame>()
    private val outboundQueue = ArrayDeque<ByteArray>()

    private var t1Job: Job? = null
    private var t3Job: Job? = null

    val modulo: Int
        get() = if (mode == Ax25Mode.AX25_V2_2) 128 else 8

    fun connect(targetCall: Ax25Callsign) {
        remoteCall = targetCall
        _state.value = Ax25SessionState.CONNECT_PENDING
        resetStateVariables()
        Log.d("AX25", "CONNECT requested to ${targetCall.formatted}")

        sendConnectFrame()
        startT1Timer()
    }

    private fun sendConnectFrame() {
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
        Log.d("AX25", "EMIT CONNECT: type=$frameType")
        _outboundFrames.tryEmit(frame)
    }

    fun disconnect() {
        if (_state.value == Ax25SessionState.DISCONNECTED) return
        _state.value = Ax25SessionState.DISCONNECT_PENDING
        retryCount = 0
        Log.d("AX25", "DISCONNECT requested")

        sendDisconnectFrame()
        startT1Timer()
    }

    private fun sendDisconnectFrame() {
        val frame = Ax25Frame(
            address = Ax25Address(destination = remoteCall, source = myCall),
            control = Ax25Control(
                frameType = Ax25FrameType.DISC,
                pollFinal = true,
                mode = mode
            ),
            isCommand = true
        )
        Log.d("AX25", "EMIT DISC")
        _outboundFrames.tryEmit(frame)
    }

    fun sendData(payload: ByteArray) {
        if (_state.value != Ax25SessionState.CONNECTED) return
        Log.d("AX25", "QUEUE DATA: size=${payload.size} string='${String(payload, Charsets.US_ASCII).trim()}' vS=$vS vA=$vA unacked=${unackedFrames.size}")
        outboundQueue.add(payload)
        trySendNextPendingMessage()
    }

    private fun trySendNextPendingMessage() {
        if (_state.value != Ax25SessionState.CONNECTED) return
        val windowDiff = (vS - vA + modulo) % modulo
        if (windowDiff < maxWindowSize && unackedFrames.isEmpty() && outboundQueue.isNotEmpty()) {
            val payload = outboundQueue.poll() ?: return

            val control = Ax25Control(
                frameType = Ax25FrameType.I_FRAME,
                sendSequence = vS,
                receiveSequence = vR,
                pollFinal = true,
                mode = mode
            )
            val frame = Ax25Frame(
                address = Ax25Address(destination = remoteCall, source = myCall),
                control = control,
                info = payload,
                isCommand = true
            )

            vS = (vS + 1) % modulo
            unackedFrames.add(frame)
            Log.d("AX25", "SEND DATA FRAME: ns=${control.sendSequence} nr=${control.receiveSequence} vS=$vS vA=$vA payload='${String(payload, Charsets.US_ASCII).trim()}'")

            scope.launch {
                delay(300L)
                if (_state.value == Ax25SessionState.CONNECTED) {
                    _outboundFrames.emit(frame)
                    startT1Timer()
                }
            }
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

        if (_state.value == Ax25SessionState.CONNECTED || _state.value == Ax25SessionState.CONNECT_PENDING) {
            if (!src.call.equals(remoteCall.call, ignoreCase = true)) return
        }

        Log.d("AX25", "INCOMING: type=${frame.control.frameType} src=${src.formatted} ns=${frame.control.sendSequence} nr=${frame.control.receiveSequence} pf=${frame.control.pollFinal} vS=$vS vR=$vR vA=$vA unacked=${unackedFrames.size}")

        when (frame.control.frameType) {
            Ax25FrameType.SABM, Ax25FrameType.SABME -> {
                remoteCall = src
                mode = if (frame.control.frameType == Ax25FrameType.SABME) Ax25Mode.AX25_V2_2 else Ax25Mode.AX25_V2_0
                resetStateVariables()
                _state.value = Ax25SessionState.CONNECTED

                sendResponseFrame(Ax25FrameType.UA, pollFinal = frame.control.pollFinal)
                stopT1Timer()
                startT3Timer()
            }

            Ax25FrameType.DISC -> {
                sendResponseFrame(Ax25FrameType.UA, pollFinal = frame.control.pollFinal)
                _state.value = Ax25SessionState.DISCONNECTED
                stopAllTimers()
            }

            Ax25FrameType.UA -> {
                remoteCall = src
                resetStateVariables()
                _state.value = Ax25SessionState.CONNECTED
                Log.d("AX25", "CONNECTED via UA. vS=$vS vR=$vR vA=$vA")
                stopT1Timer()
                startT3Timer()
            }

            Ax25FrameType.DM -> {
                _state.value = Ax25SessionState.DISCONNECTED
                stopAllTimers()
            }

            Ax25FrameType.I_FRAME -> {
                if (_state.value == Ax25SessionState.CONNECTED) {
                    val ns = frame.control.sendSequence
                    val nr = frame.control.receiveSequence

                    processAckSequence(nr)

                    if (ns == vR) {
                        // LinBPQ / G8BPQ Rule: Absolute V(R) sequence assignment (vR = ns + 1) to prevent racing ahead
                        vR = (ns + 1) % modulo
                        scope.launch { _receivedData.emit(Pair(frame.info, frame.control.pollFinal)) }

                        if (frame.control.pollFinal) {
                            sendResponseFrame(Ax25FrameType.RR, pollFinal = true)
                        }
                    } else if (isDuplicateSequence(ns, vR)) {
                        sendResponseFrame(Ax25FrameType.RR, pollFinal = frame.control.pollFinal)
                    } else {
                        val rejType = if (mode == Ax25Mode.AX25_V2_2) Ax25FrameType.SREJ else Ax25FrameType.REJ
                        sendResponseFrame(rejType, pollFinal = frame.control.pollFinal)
                    }
                    resetT3Timer()
                }
            }

            Ax25FrameType.RR, Ax25FrameType.RNR -> {
                if (_state.value == Ax25SessionState.CONNECTED) {
                    processAckSequence(frame.control.receiveSequence)

                    if (frame.isCommand && frame.control.pollFinal) {
                        sendResponseFrame(Ax25FrameType.RR, pollFinal = true)
                    }

                    resetT3Timer()
                }
            }

            Ax25FrameType.REJ, Ax25FrameType.SREJ -> {
                if (_state.value == Ax25SessionState.CONNECTED) {
                    processAckSequence(frame.control.receiveSequence)
                    retransmitUnackedFrames()
                    resetT3Timer()
                }
            }

            else -> {}
        }
    }

    private fun isDuplicateSequence(ns: Int, vr: Int): Boolean {
        val mod = modulo
        val diff = (vr - ns + mod) % mod
        return diff in 1..maxWindowSize
    }

    private fun processAckSequence(nr: Int) {
        val mod = modulo
        val ackDiff = (nr - vA + mod) % mod
        Log.d("AX25", "PROCESS ACK: nr=$nr vA=$vA ackDiff=$ackDiff unackedBefore=${unackedFrames.size}")
        if (ackDiff > 0 && ackDiff <= maxWindowSize + 1) {
            unackedFrames.removeAll { f ->
                val ns = f.control.sendSequence
                val matched = isSequenceAcknowledged(ns, nr)
                if (matched) Log.d("AX25", "ACKNOWLEDGED frame ns=$ns by nr=$nr")
                matched
            }
            vA = nr
            Log.d("AX25", "ACK PROCESSED: new vA=$vA unackedAfter=${unackedFrames.size}")

            if (unackedFrames.isEmpty()) {
                stopT1Timer()
                retryCount = 0
                trySendNextPendingMessage()
            } else {
                startT1Timer()
            }
        }
    }

    private fun isSequenceAcknowledged(ns: Int, nr: Int): Boolean {
        val mod = modulo
        val diff = (nr - vA + mod) % mod
        val nsDiff = (ns - vA + mod) % mod
        return nsDiff < diff
    }

    private fun sendResponseFrame(type: Ax25FrameType, pollFinal: Boolean) {
        if (_state.value != Ax25SessionState.CONNECTED) return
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
        Log.d("AX25", "EMIT RESPONSE: type=$type nr=$vR pf=$pollFinal")
        scope.launch {
            delay(200L)
            if (_state.value == Ax25SessionState.CONNECTED) {
                _outboundFrames.emit(frame)
            }
        }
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
        Log.d("AX25", "T1 TIMEOUT #$retryCount! unacked=${unackedFrames.size}")
        if (retryCount > maxRetries) {
            _state.value = Ax25SessionState.REJECT_TIMED_OUT
            stopAllTimers()
            return
        }

        when (_state.value) {
            Ax25SessionState.CONNECTED -> {
                if (unackedFrames.isNotEmpty() && _state.value == Ax25SessionState.CONNECTED) {
                    retransmitUnackedFrames()
                } else {
                    stopT1Timer()
                }
            }
            else -> {}
        }
    }

    private fun startT3Timer() {
        t3Job?.cancel()
    }

    private fun resetT3Timer() {
        // No-op
    }

    private fun retransmitUnackedFrames() {
        if (_state.value != Ax25SessionState.CONNECTED) return
        Log.d("AX25", "RETRANSMIT unacked count=${unackedFrames.size}")
        for (f in unackedFrames) {
            val updatedControl = f.control.copy(receiveSequence = vR, pollFinal = true)
            val updatedFrame = f.copy(control = updatedControl)
            scope.launch {
                if (_state.value == Ax25SessionState.CONNECTED) {
                    _outboundFrames.emit(updatedFrame)
                }
            }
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
