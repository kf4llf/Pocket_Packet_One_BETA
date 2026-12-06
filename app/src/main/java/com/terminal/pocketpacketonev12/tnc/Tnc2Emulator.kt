package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import com.terminal.pocketpacketonev12.protocol.engine.Ax25SessionState
import com.terminal.pocketpacketonev12.protocol.engine.Ax25StateMachine
import com.terminal.pocketpacketonev12.protocol.engine.DigipeaterEngine
import com.terminal.pocketpacketonev12.protocol.kiss.KissCommand
import com.terminal.pocketpacketonev12.protocol.kiss.KissFrame
import com.terminal.pocketpacketonev12.protocol.kiss.KissFramer
import com.terminal.pocketpacketonev12.transport.SoundModemAudioTransport
import com.terminal.pocketpacketonev12.transport.TncTransport
import com.terminal.pocketpacketonev12.ui.TerminalLine
import com.terminal.pocketpacketonev12.ui.TerminalLineType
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
 * TNC2 / Kantronics / Dire Wolf / AX25Toolkit (ax25tnc) compliant Software TNC Emulator Engine.
 * Configured for slow 1200bd simplex RF networks with a 60-second partial line assembly timeout
 * to handle busy channel delays, CSMA backoffs, and multi-frame retries without text fragmentation.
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

    private var transportJob: Job? = null
    private var beaconJob: Job? = null

    // Multi-frame stream line assembler (60-second RF delay tolerance)
    private val rxStreamBuilder = StringBuilder()
    private var flushJob: Job? = null

    init {
        scope.launch {
            parameters.parameterChangeFlow.collect {
                stateMachine.myCall = parameters.myCall
                stateMachine.mode = parameters.mode
                stateMachine.maxWindowSize = parameters.maxFrame
                stateMachine.maxRetries = parameters.retry
                stateMachine.frackSec = parameters.frack
                stateMachine.paclen = parameters.paclen
                stateMachine.txDelay = parameters.txDelay
                digipeaterEngine.myCall = parameters.myCall
                digipeaterEngine.myAlias = parameters.myAlias
                digipeaterEngine.isEnabled = parameters.digipeat
                restartBeacon()
            }
        }

        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            stateMachine.outboundFrames.collect { ax25Frame ->
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** TX BLOCKED: Callsign is N0CALL. Configure valid callsign in Settings before transmitting.\n", TerminalLineType.TX)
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
                    emitTerminalText(TncMonitorFormatter.format(ax25Frame, isReceived = false, port = 0), TerminalLineType.TX)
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
                        parameters.operatingMode = TncOperatingMode.CONVERSE
                        emitTerminalText("\n*** CONNECTED to ${stateMachine.remoteCall.formatted} (CONVERSE Mode - Type Ctrl+C for cmd:)\n", TerminalLineType.RX)
                    }
                    Ax25SessionState.DISCONNECTED -> {
                        flushRxStreamBuffer()
                        parameters.operatingMode = TncOperatingMode.COMMAND
                        emitTerminalText("\n*** Disconnected from ${stateMachine.remoteCall.formatted}\n", TerminalLineType.RX)
                        emitPrompt()
                    }
                    Ax25SessionState.REJECT_TIMED_OUT -> {
                        flushRxStreamBuffer()
                        parameters.operatingMode = TncOperatingMode.COMMAND
                        emitTerminalText("\n*** TIMEOUT / LINK FAILURE\n", TerminalLineType.TX)
                        emitPrompt()
                    }
                    else -> Unit
                }
            }
        }

        scope.launch {
            stateMachine.receivedData.collect { (bytes, isFinal) ->
                processIncomingRxBytes(bytes, isFinal)
            }
        }

        scope.launch {
            kissFramer.incomingFrames.collect { kissFrame ->
                handleInboundKissFrame(kissFrame)
            }
        }

        restartBeacon()
    }

    private fun processIncomingRxBytes(bytes: ByteArray, isFinal: Boolean) {
        val text = String(bytes, Charsets.US_ASCII)
        for (ch in text) {
            when {
                ch == '\r' -> {
                    rxStreamBuilder.append('\n')
                    flushRxStreamBuffer()
                }
                ch == '\n' -> {
                    if (rxStreamBuilder.isNotEmpty() && rxStreamBuilder.last() == '\n') {
                        // ignore redundant LF after CR
                    } else {
                        rxStreamBuilder.append('\n')
                        flushRxStreamBuffer()
                    }
                }
                ch == '\t' || ch.code in 32..126 -> {
                    rxStreamBuilder.append(ch)
                }
                else -> {
                    rxStreamBuilder.append(' ')
                }
            }
        }

        if (rxStreamBuilder.endsWith("\n") || isFinal) {
            flushRxStreamBuffer()
        }

        flushJob?.cancel()
        if (rxStreamBuilder.isNotEmpty()) {
            flushJob = scope.launch {
                // 60-second partial line buffer timeout for slow 1200bd RF links with CSMA/retry delays
                delay(60000L)
                if (rxStreamBuilder.isNotEmpty()) {
                    flushRxStreamBuffer()
                }
            }
        }
    }

    private fun flushRxStreamBuffer() {
        if (rxStreamBuilder.isEmpty()) return
        val line = rxStreamBuilder.toString()
        rxStreamBuilder.clear()
        emitTerminalText(line, TerminalLineType.RX)
    }

    fun attachTransport(transport: TncTransport) {
        transportJob?.cancel()
        transportJob = scope.launch(Dispatchers.IO) {
            if (transport is SoundModemAudioTransport) {
                // SoundModem audio transport: bypass KISS entirely, stream raw AX.25 frames directly
                val writerJob = launch {
                    stateMachine.outboundFrames.collect { ax25Frame ->
                        if (parameters.myCall.call.uppercase() != "N0CALL") {
                            transport.write(ax25Frame.encode())
                        }
                    }
                }
                try {
                    transport.readLoop { buffer, length ->
                        val ax25Frame = Ax25Frame.decode(buffer.copyOfRange(0, length), parameters.mode, verifyCrc = false)
                        if (ax25Frame != null) {
                            stateMachine.processIncomingFrame(ax25Frame)
                        }
                    }
                } finally {
                    writerJob.cancel()
                }
            } else {
                // Standard KISS TNC (USB, Bluetooth, TCP/IP)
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
    }

    fun processInput(input: String) {
        when (parameters.operatingMode) {
            TncOperatingMode.COMMAND -> {
                if (parameters.echo) {
                    emitTerminalText("\n$input\n", TerminalLineType.TX)
                }
                val result = commandParser.parseAndExecute(input)
                emitTerminalText("\n${result.responseText}\n", TerminalLineType.RX)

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
                if (input == "\u0003" || input.equals("Ctrl+C", ignoreCase = true) || input.trim() == "~.") {
                    parameters.operatingMode = TncOperatingMode.COMMAND
                    emitTerminalText("\n*** Returning to Command Mode\ncmd:\n", TerminalLineType.RX)
                    return
                }

                if (input.trim() == "~s") {
                    val stats = "AX25 Link Stats [${stateMachine.remoteCall.formatted}]: " +
                            "vS=${stateMachine.vS} vR=${stateMachine.vR} vA=${stateMachine.vA} " +
                            "State=${stateMachine.state.value}"
                    emitTerminalText("\n*** $stats\n", TerminalLineType.RX)
                    return
                }

                if (parameters.echo) {
                    emitTerminalText("\n$input\n", TerminalLineType.TX)
                }

                if (stateMachine.state.value == Ax25SessionState.CONNECTED) {
                    val bytes = "$input\r".toByteArray(Charsets.US_ASCII)
                    stateMachine.sendData(bytes)
                } else {
                    emitTerminalText("\n*** Link not connected. Use 'CONNECT <call>' or type Ctrl+C for cmd:\n", TerminalLineType.TX)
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

        val isSelfTx = ax25Frame.address.source.call.equals(parameters.myCall.call, ignoreCase = true)
        val isFromActiveQso = ax25Frame.address.source.call.equals(stateMachine.remoteCall.call, ignoreCase = true)

        if (parameters.monitor && !isSelfTx) {
            val isUi = ax25Frame.control.frameType == Ax25FrameType.UI
            val isSup = ax25Frame.control.frameType.isSupervisory
            val isNodes = ax25Frame.address.destination.call.equals("NODES", ignoreCase = true)

            if (parameters.monitorOnlyUi && !isUi) return
            if (!parameters.monitorSupervisory && isSup) return
            if (!parameters.monitorNodes && isNodes) return

            val formatted = TncMonitorFormatter.format(ax25Frame, isReceived = true, port = kissFrame.port)
            val lineType = if (isFromActiveQso && stateMachine.state.value == Ax25SessionState.CONNECTED) {
                TerminalLineType.RX
            } else {
                TerminalLineType.MONITOR
            }
            emitTerminalText(formatted, lineType)
        }

        if (!isSelfTx) {
            stateMachine.processIncomingFrame(ax25Frame)
        }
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
                    emitTerminalText("\n[BEACON SENT]\n", TerminalLineType.TX)
                }
            }
        }
    }

    private fun emitTerminalText(text: String, type: TerminalLineType) {
        scope.launch {
            _terminalOutput.emit(TerminalLine(text = text, type = type))
        }
    }

    private fun emitPrompt() {
        emitTerminalText("cmd:", TerminalLineType.RX)
    }
}
