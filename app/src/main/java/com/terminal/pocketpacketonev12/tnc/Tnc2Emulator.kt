package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Production-grade TNC2 Software Emulator Engine.
 * Manages TAPR command interface, CONVERSE / TRANSPARENT modes, KISS bridging,
 * beacon generator, and QtTermTCP / BPQ monitor stream filtering.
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

        scope.launch {
            stateMachine.outboundFrames.collect { ax25Frame ->
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** TX BLOCKED: Callsign is N0CALL. Configure valid callsign in Settings before transmitting.\n", isTransmitted = true)
                    return@collect
                }
                val kissFrame = KissFrame(
                    port = 0,
                    command = KissCommand.DATA,
                    data = ax25Frame.encode()
                )
                _outboundKissFrames.emit(kissFrame)

                if (parameters.monitor && parameters.monitorTx) {
                    val isUi = ax25Frame.control.frameType == Ax25FrameType.UI
                    val isSup = ax25Frame.control.frameType.isSupervisory
                    val isNodes = ax25Frame.address.destination.call.equals("NODES", ignoreCase = true)

                    if (parameters.monitorOnlyUi && !isUi) return@collect
                    if (!parameters.monitorSupervisory && isSup) return@collect
                    if (!parameters.monitorNodes && isNodes) return@collect

                    val formatted = TncMonitorFormatter.format(ax25Frame, isReceived = false, port = 0)
                    emitTerminalText(formatted, isTransmitted = true)
                }
            }
        }

        scope.launch {
            digipeaterEngine.digipeatedFrames.collect { kissFrame ->
                if (parameters.myCall.call.uppercase() == "N0CALL") return@collect
                _outboundKissFrames.emit(kissFrame)
            }
        }

        scope.launch {
            stateMachine.state.collect { state ->
                when (state) {
                    Ax25SessionState.CONNECTED -> {
                        emitTerminalText("\n*** CONNECTED to ${stateMachine.remoteCall.formatted}\n", isTransmitted = false)
                        parameters.operatingMode = TncOperatingMode.CONVERSE
                    }
                    Ax25SessionState.DISCONNECTED -> {
                        emitTerminalText("\n*** Disconnected\n", isTransmitted = false)
                        parameters.operatingMode = TncOperatingMode.COMMAND
                        emitPrompt()
                    }
                    Ax25SessionState.REJECT_TIMED_OUT -> {
                        emitTerminalText("\n*** TIMEOUT / LINK FAILURE\n", isTransmitted = false)
                        parameters.operatingMode = TncOperatingMode.COMMAND
                        emitPrompt()
                    }
                    else -> {}
                }
            }
        }

        scope.launch {
            stateMachine.receivedData.collect { (bytes, isFinal) ->
                val text = String(bytes, Charsets.US_ASCII)
                val cleanText = buildString {
                    for (ch in text) {
                        if (ch == '\r') {
                            append('\n')
                        } else if (ch == '\n' || ch == '\t' || (ch.code in 32..126)) {
                            append(ch)
                        } else {
                            append(' ')
                        }
                    }
                }
                val collapsed = cleanText.replace(Regex("\n{3,}"), "\n\n")
                val formattedText = if (isFinal) {
                    if (collapsed.endsWith("\n")) collapsed else "$collapsed\n"
                } else {
                    collapsed
                }
                if (formattedText.isNotEmpty()) {
                    emitTerminalText(formattedText, isTransmitted = false)
                }
            }
        }

        scope.launch {
            kissFramer.incomingFrames.collect { kissFrame ->
                handleInboundKissFrame(kissFrame)
            }
        }
    }

    /**
     * Attaches an active transport (Bluetooth, USB, TCP) to bridge KISS framing with hardware.
     */
    fun attachTransport(transport: TncTransport) {
        transportJob?.cancel()
        transportJob = scope.launch {
            try {
                val kissInit = byteArrayOf(0xC0.toByte(), 0x00, 0xC0.toByte())
                transport.write(kissInit)
            } catch (_: Exception) {}

            launch {
                outboundKissFrames.collect { kissFrame ->
                    val encoded = kissFrame.encode()
                    transport.write(encoded)
                    delay(100L) // Pacing delay to prevent RS232 / USB TNC buffer overrun
                }
            }

            launch {
                transport.readLoop { buffer, length ->
                    val chunk = buffer.copyOfRange(0, length)
                    kissFramer.processBytes(chunk, length)
                }
            }
        }
    }

    fun processInput(input: String) {
        if (input == "\u0003" || input == "\u0018") {
            if (parameters.operatingMode != TncOperatingMode.COMMAND) {
                parameters.operatingMode = TncOperatingMode.COMMAND
                emitTerminalText("\n*** COMMAND MODE\n", isTransmitted = false)
                emitPrompt()
                return
            }
        }

        when (parameters.operatingMode) {
            TncOperatingMode.COMMAND -> {
                if (parameters.echo) {
                    emitTerminalText("\n$input\n", isTransmitted = true)
                }
                val result = commandParser.parseAndExecute(input)

                if (result.action == CommandAction.ENTER_CONVERSE && parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** LOCKOUT ERROR: Cannot enter Converse mode using N0CALL. Update your callsign in Settings first.\n", isTransmitted = false)
                    emitPrompt()
                    return
                }

                if (result.responseText.isNotEmpty()) {
                    emitTerminalText("${result.responseText}\n", isTransmitted = false)
                }

                executeCommandAction(result)

                if (parameters.operatingMode == TncOperatingMode.COMMAND) {
                    emitPrompt()
                }
            }

            TncOperatingMode.CONVERSE -> {
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** LOCKOUT ERROR: Cannot transmit over the air with N0CALL. Please set your callsign in Settings.\n", isTransmitted = false)
                    parameters.operatingMode = TncOperatingMode.COMMAND
                    emitPrompt()
                    return
                }

                if (parameters.echo) {
                    emitTerminalText("\n$input\n", isTransmitted = true)
                }
                val cleanInput = input.trimEnd('\r', '\n')
                val bytes = "$cleanInput\r".toByteArray(Charsets.US_ASCII)

                val chunkSize = parameters.paclen
                var offset = 0
                while (offset < bytes.size) {
                    val end = (offset + chunkSize).coerceAtMost(bytes.size)
                    val chunk = bytes.copyOfRange(offset, end)

                    if (stateMachine.state.value == Ax25SessionState.CONNECTED) {
                        stateMachine.sendData(chunk)
                    } else {
                        stateMachine.sendUnnumberedInfo(
                            destination = Ax25Callsign("CQ", 0),
                            payload = chunk
                        )
                    }
                    offset = end
                }
            }

            TncOperatingMode.TRANSPARENT -> {
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** LOCKOUT ERROR: N0CALL transmission blocked.\n", isTransmitted = false)
                    parameters.operatingMode = TncOperatingMode.COMMAND
                    emitPrompt()
                    return
                }
                val bytes = input.toByteArray(Charsets.US_ASCII)
                if (stateMachine.state.value == Ax25SessionState.CONNECTED) {
                    stateMachine.sendData(bytes)
                }
            }
        }
    }

    private fun executeCommandAction(result: CommandResult) {
        when (result.action) {
            CommandAction.CONNECT -> {
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** ERROR: Cannot connect using N0CALL.\n", isTransmitted = false)
                    return
                }
                result.targetCallsign?.let { target ->
                    stateMachine.connect(target)
                }
            }
            CommandAction.DISCONNECT -> {
                stateMachine.disconnect()
            }
            CommandAction.ENTER_CONVERSE -> {
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** ERROR: Lockout active for N0CALL.\n", isTransmitted = false)
                    parameters.operatingMode = TncOperatingMode.COMMAND
                } else {
                    parameters.operatingMode = TncOperatingMode.CONVERSE
                }
            }
            CommandAction.ENTER_TRANSPARENT -> {
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** ERROR: Lockout active for N0CALL.\n", isTransmitted = false)
                    parameters.operatingMode = TncOperatingMode.COMMAND
                } else {
                    parameters.operatingMode = TncOperatingMode.TRANSPARENT
                }
            }
            CommandAction.RESET_PARAMETERS -> {
                kissFramer.reset()
            }
            else -> {}
        }
    }

    private fun handleInboundKissFrame(frame: KissFrame) {
        if (frame.command == KissCommand.EXIT_KISS) {
            parameters.operatingMode = TncOperatingMode.COMMAND
            emitTerminalText("\n*** EXIT KISS MODE\n", isTransmitted = false)
            emitPrompt()
            return
        }

        if (frame.command == KissCommand.DATA && frame.data.isNotEmpty()) {
            val ax25Frame = Ax25Frame.decode(frame.data, mode = parameters.mode) ?: return

            mheardBuffer.recordFrame(ax25Frame, port = frame.port)

            scope.launch {
                digipeaterEngine.processFrame(ax25Frame)
            }

            if (parameters.monitor) {
                val isUi = ax25Frame.control.frameType == Ax25FrameType.UI
                val isSup = ax25Frame.control.frameType.isSupervisory
                val isNodes = ax25Frame.address.destination.call.equals("NODES", ignoreCase = true)

                var show = true
                if (parameters.monitorOnlyUi && !isUi) show = false
                if (!parameters.monitorSupervisory && isSup) show = false
                if (!parameters.monitorNodes && isNodes) show = false

                val src = ax25Frame.address.source
                val dest = ax25Frame.address.destination
                val isConnected = stateMachine.state.value == Ax25SessionState.CONNECTED
                val remote = stateMachine.remoteCall

                val isPartOfCurrentQso = isConnected && (
                        (src.call.equals(remote.call, ignoreCase = true)) ||
                                (dest.call.equals(remote.call, ignoreCase = true))
                        )

                val shouldShow = show && (!isConnected || isPartOfCurrentQso || parameters.monitorAll)

                if (shouldShow) {
                    val formatted = TncMonitorFormatter.format(ax25Frame, isReceived = true, port = frame.port)
                    emitTerminalText(formatted, isTransmitted = false)
                }
            }

            stateMachine.processIncomingFrame(ax25Frame)
        }
    }

    private fun restartBeacon() {
        beaconJob?.cancel()
        if (parameters.beaconIntervalSec <= 0 || parameters.myCall.call.uppercase() == "N0CALL") return

        beaconJob = scope.launch {
            while (true) {
                delay(parameters.beaconIntervalSec * 1000L)
                if (parameters.myCall.call.uppercase() == "N0CALL") continue

                val beaconFrame = Ax25Frame(
                    address = com.terminal.pocketpacketonev12.protocol.ax25.Ax25Address(
                        destination = Ax25Callsign("BEACON", 0),
                        source = parameters.myCall
                    ),
                    control = com.terminal.pocketpacketonev12.protocol.ax25.Ax25Control(
                        frameType = com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType.UI,
                        pollFinal = false,
                        mode = parameters.mode
                    ),
                    info = parameters.beaconText.toByteArray(Charsets.US_ASCII),
                    isCommand = true
                )
                val kissFrame = KissFrame(
                    port = 0,
                    command = KissCommand.DATA,
                    data = beaconFrame.encode()
                )
                _outboundKissFrames.emit(kissFrame)
            }
        }
    }

    private fun emitTerminalText(text: String, isTransmitted: Boolean) {
        scope.launch { _terminalOutput.emit(TerminalLine(text = text, isTransmitted = isTransmitted)) }
    }

    private fun emitPrompt() {
        emitTerminalText("\ncmd: ", isTransmitted = false)
    }
}
