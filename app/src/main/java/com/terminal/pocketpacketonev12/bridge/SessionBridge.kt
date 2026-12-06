package com.terminal.pocketpacketonev12.bridge

import com.terminal.pocketpacketonev12.tnc.Tnc2Emulator
import com.terminal.pocketpacketonev12.transport.OperatingMode
import com.terminal.pocketpacketonev12.transport.QtTermTcpTransport
import com.terminal.pocketpacketonev12.transport.TncTransport
import com.terminal.pocketpacketonev12.transport.TransportState
import com.terminal.pocketpacketonev12.ui.TerminalLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Layer B: Session Bridge interface routing raw transport bytes and terminal input/output.
 */
interface SessionBridge {
    val activeMode: OperatingMode
    val terminalOutput: SharedFlow<TerminalLine>
    val connectionState: StateFlow<TransportState>

    suspend fun processUserInput(input: String)
    suspend fun attachTransport(transport: TncTransport)
    suspend fun detachTransport()
}

/**
 * Direct Pass-Through Session Bridge for Dumb Terminal & QTTerm TCP Mode.
 * Bypasses local TNC2 KISS emulator completely.
 */
class PassThroughBridge(
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) : SessionBridge {

    override val activeMode: OperatingMode = OperatingMode.DUMB_TERMINAL

    private val _terminalOutput = MutableSharedFlow<TerminalLine>(replay = 0, extraBufferCapacity = 4096)
    override val terminalOutput: SharedFlow<TerminalLine> = _terminalOutput.asSharedFlow()

    private val _connectionState = MutableStateFlow(TransportState.DISCONNECTED)
    override val connectionState: StateFlow<TransportState> = _connectionState.asStateFlow()

    private var activeTransport: TncTransport? = null
    private var readJob: Job? = null
    private var qttermDataJob: Job? = null

    override suspend fun attachTransport(transport: TncTransport) {
        detachTransport()
        activeTransport = transport

        scope.launch {
            transport.state.collect { newState ->
                _connectionState.value = newState
            }
        }

        if (transport is QtTermTcpTransport) {
            qttermDataJob = scope.launch {
                transport.incomingData.collect { bytes ->
                    val text = String(bytes, Charsets.US_ASCII)
                    _terminalOutput.emit(TerminalLine(text = text, isTransmitted = false))
                }
            }
        } else {
            readJob = scope.launch(Dispatchers.IO) {
                transport.readLoop { buffer, length ->
                    val text = String(buffer, 0, length, Charsets.US_ASCII)
                    _terminalOutput.emit(TerminalLine(text = text, isTransmitted = false))
                }
            }
        }
    }

    override suspend fun detachTransport() {
        readJob?.cancel()
        readJob = null
        qttermDataJob?.cancel()
        qttermDataJob = null

        try {
            activeTransport?.disconnect()
        } catch (_: Throwable) {}
        activeTransport = null
        _connectionState.value = TransportState.DISCONNECTED
    }

    override suspend fun processUserInput(input: String) {
        if (input.isBlank()) return
        val transport = activeTransport ?: return
        _terminalOutput.emit(TerminalLine(text = input, isTransmitted = true))

        val bytes = (input + "\r").toByteArray(Charsets.US_ASCII)
        scope.launch(Dispatchers.IO) {
            transport.write(bytes)
        }
    }
}

/**
 * TNC2-to-KISS Engine Session Bridge.
 * Routes raw transport bytes through KissFramer, AX.25 State Machine, and Tnc2Emulator.
 */
class Tnc2KissBridge(
    val emulator: Tnc2Emulator,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) : SessionBridge {

    override val activeMode: OperatingMode = OperatingMode.TNC2_KISS

    override val terminalOutput: SharedFlow<TerminalLine> = emulator.terminalOutput

    private val _connectionState = MutableStateFlow(TransportState.DISCONNECTED)
    override val connectionState: StateFlow<TransportState> = _connectionState.asStateFlow()

    private var activeTransport: TncTransport? = null

    override suspend fun attachTransport(transport: TncTransport) {
        detachTransport()
        activeTransport = transport

        scope.launch {
            transport.state.collect { newState ->
                _connectionState.value = newState
            }
        }

        emulator.attachTransport(transport)
    }

    override suspend fun detachTransport() {
        try {
            activeTransport?.disconnect()
        } catch (_: Throwable) {}
        activeTransport = null
        _connectionState.value = TransportState.DISCONNECTED
    }

    override suspend fun processUserInput(input: String) {
        if (input.isBlank()) return
        emulator.processInput(input)
    }
}
