package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import com.terminal.pocketpacketonev12.protocol.engine.Ax25SessionState
import com.terminal.pocketpacketonev12.protocol.engine.Ax25StateMachine
import com.terminal.pocketpacketonev12.protocol.engine.DigipeaterEngine
import com.terminal.pocketpacketonev12.protocol.kiss.KissCommand
import com.terminal.pocketpacketonev12.protocol.kiss.KissFrame
import com.terminal.pocketpacketonev12.protocol.kiss.KissFramer
import com.terminal.pocketpacketonev12.transport.TncTransport
import com.terminal.pocketpacketonev12.ui.TerminalLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * TNC2 / Kantronics / Dire Wolf / G8BPQ compliant Software TNC Emulator Engine.
 */
class Tnc2Emulator(
    val parameters: TncParameterStore = TncParameterStore(),
    val mheardBuffer: MheardBuffer = MheardBuffer(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) {
    val commandParser = TncCommandParser(parameters, mheardBuffer)
    val stateMachine = Ax25StateMachine(myCall = parameters.myCall, mode = parameters.mode, scope = scope)
    val digipeaterEngine = DigipeaterEngine(myCall = parameters.myCall, myAlias = parameters.myAlias, isEnabled = parameters.digipeat)
    val kissFramer = KissFramer()

    private val _terminalOutput = MutableSharedFlow<TerminalLine>(replay = 0, extraBufferCapacity = 4096)
    val terminalOutput: SharedFlow<TerminalLine> = _terminalOutput.asSharedFlow()

    private val _outboundKissFrames = MutableSharedFlow<KissFrame>(extraBufferCapacity = 4096)
    val outboundKissFrames: SharedFlow<KissFrame> = _outboundKissFrames.asSharedFlow()

    private var beaconJob: Job? = null
    private var transportJob: Job? = null

    init {
        scope.launch {
            parameters.parameterChangeFlow.collect {
                stateMachine.myCall = parameters.myCall
                stateMachine.mode = parameters.mode
                stateMachine.maxWindowSize = parameters.maxFrame
                stateMachine.maxRetries = parameters.retry
                stateMachine.t1TimeoutMs = parameters.frack * 1000L
                digipeaterEngine.myCall = parameters.myCall
                digipeaterEngine.myAlias = parameters.myAlias
                digipeaterEngine.isEnabled = parameters.digipeat
                restartBeacon()
            }
        }

        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            stateMachine.outboundFrames.collect { ax25Frame ->
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** TX BLOCKED: Callsign is N0CALL. Configure valid callsign in Settings before transmitting.\n", true)
                    return@collect
                }
                _outboundKissFrames.emit(KissFrame(port = 0, command = KissCommand.DATA, data = ax25Frame.encode()))
                if (parameters.monitor && parameters.monitorTx) {
                    val isUi = ax25Frame.control.frameType == Ax25FrameType.UI
                    val isSup = ax25Frame.control.frameType.isSupervisory
                    val isNodes = ax25Frame.address.destination.call.equals("NODES", ignoreCase = true)
                    if (parameters.monitorOnlyUi && !isUi) return@collect
                    if (!parameters.monitorSupervisory && isSup) return@collect
                    if (!parameters.monitorNodes && isNodes) return@collect
                    emitTerminalText(TncMonitorFormatter.format(ax25Frame, isReceived = false, port = 0), true)
                }
            }
        }

        scope.launch {
            digipeaterEngine.digipeatedFrames.collect { kissFrame ->
                if (parameters.myCall.call.uppercase() != "N0CALL") _outboundKissFrames.emit(kissFrame)
            }
        }

        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            stateMachine.state.collect { state ->
                when (state) {
                    Ax25SessionState.CONNECTED -> {
                        emitTerminalText("\n*** CONNECTED to ${stateMachine.remoteCall.formatted}\n", false)
                        parameters.operatingMode = TncOperatingMode.CONVERSE
                    }
                    Ax25SessionState.DISCONNECTED -> {
                        emitTerminalText("\n*** Disconnected\n", false)
                        parameters.operatingMode = TncOperatingMode.COMMAND
                        emitPrompt()
                    }
                    Ax25SessionState.REJECT_TIMED_OUT -> {
                        emitTerminalText("\n*** TIMEOUT / LINK FAILURE\n", false)
                        parameters.operatingMode = TncOperatingMode.COMMAND
                        emitPrompt()
                    }
                    else -> Unit
                }
            }
        }

        scope.launch {
            stateMachine.receivedData.collect { (bytes, isFinal) ->
                val text = String(bytes, Charsets.US_ASCII)
                val cleanText = buildString {
                    for (ch in text) {
                        when {
                            ch == '\r' -> append('\n')
                            ch == '\n' || ch == '\t' || ch.code in 32..126 -> append(ch)
                            else -> append(' ')
                        }
                    }
                }.replace(Regex("\n{3,}"), "\n\n")
                val formatted = if (isFinal && cleanText.isNotEmpty() && !cleanText.endsWith('\n')) "$cleanText\n" else cleanText
                emitTerminalText(formatted, false)
            }
        }

        scope.launch {
            kissFramer.incomingFrames.collect { kissFrame ->
                handleInboundKissFrame(kissFrame)
            }
        }

        restartBeacon()
    }

    fun attachTransport(transport: TncTransport) {
        transportJob?.cancel()
        transportJob = scope.launch(Dispatchers.IO) {
            val writerJob = launch {
                outboundKissFrames.collect { frame ->
                    transport.write(frame.encode())
                }
            }
            try {
                transport.readLoop { buffer, length ->
                    kissFramer.processBytes(buffer, length)
                }
            } finally {
                writerJob.cancel()
            }
        }
    }

    fun processInput(input: String) {
        when (parameters.operatingMode) {
            TncOperatingMode.COMMAND -> {
                if (parameters.echo) {
                    emitTerminalText("\n$input\n", true)
                }
                val result = commandParser.parseAndExecute(input)
                emitTerminalText("\n${result.responseText}\n", false)

                when (result.action) {
                    CommandAction.CONNECT -> {
                        result.targetCallsign?.let { target ->
                            stateMachine.connect(target)
                        }
                    }
                    CommandAction.DISCONNECT -> {
                        stateMachine.disconnect()
                    }
                    CommandAction.ENTER_CONVERSE -> {
                        parameters.operatingMode = TncOperatingMode.CONVERSE
                    }
                    else -> {}
                }

                if (parameters.operatingMode == TncOperatingMode.COMMAND) {
                    emitPrompt()
                }
            }
            TncOperatingMode.CONVERSE -> {
                if (input == "\u0003" || input.equals("Ctrl+C", ignoreCase = true)) {
                    parameters.operatingMode = TncOperatingMode.COMMAND
                    emitTerminalText("\n*** Returning to Command Mode\ncmd:\n", false)
                    return
                }

                if (parameters.echo) {
                    emitTerminalText("\n$input\n", true)
                }

                if (stateMachine.state.value == Ax25SessionState.CONNECTED) {
                    val bytes = "$input\r".toByteArray(Charsets.US_ASCII)
                    stateMachine.sendData(bytes)
                } else {
                    emitTerminalText("\n*** Link not connected. Use 'CONNECT <call>' or type Ctrl+C for cmd:\n", false)
                }
            }
            TncOperatingMode.TRANSPARENT -> {
                if (stateMachine.state.value == Ax25SessionState.CONNECTED) {
                    val bytes = input.toByteArray(Charsets.US_ASCII)
                    stateMachine.sendData(bytes)
                }
            }
        }
    }

    private fun handleInboundKissFrame(kissFrame: KissFrame) {
        if (kissFrame.command != KissCommand.DATA) return
        val rawData = kissFrame.data
        if (rawData.isEmpty()) return

        val ax25Frame = Ax25Frame.decode(rawData, parameters.mode, verifyCrc = false) ?: return

        mheardBuffer.recordFrame(ax25Frame, kissFrame.port)

        if (parameters.monitor) {
            val isUi = ax25Frame.control.frameType == Ax25FrameType.UI
            val isSup = ax25Frame.control.frameType.isSupervisory
            val isNodes = ax25Frame.address.destination.call.equals("NODES", ignoreCase = true)

            if (parameters.monitorOnlyUi && !isUi) return
            if (!parameters.monitorSupervisory && isSup) return
            if (!parameters.monitorNodes && isNodes) return

            val formatted = TncMonitorFormatter.format(ax25Frame, isReceived = true, port = kissFrame.port)
            emitTerminalText(formatted, false)
        }

        stateMachine.processIncomingFrame(ax25Frame)
    }

    private fun restartBeacon() {
        beaconJob?.cancel()
        if (parameters.beaconIntervalSec <= 0) return

        beaconJob = scope.launch {
            while (true) {
                delay(parameters.beaconIntervalSec * 1000L)
                val beaconPayload = parameters.beaconText.toByteArray(Charsets.US_ASCII)
                stateMachine.sendUnnumberedInfo(
                    destination = com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign("CQ", 0),
                    payload = beaconPayload
                )
                if (parameters.monitor) {
                    emitTerminalText("\n[BEACON SENT]\n", true)
                }
            }
        }
    }

    private fun emitTerminalText(text: String, isTransmitted: Boolean) {
        scope.launch {
            _terminalOutput.emit(TerminalLine(text = text, isTransmitted = isTransmitted))
        }
    }

    private fun emitPrompt() {
        emitTerminalText("cmd:", false)
    }
}
