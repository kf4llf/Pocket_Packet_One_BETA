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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** TNC2 emulator bridging command processing, AX.25, KISS, and transport. */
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

    private val outboundKissChannel = Channel<KissFrame>(Channel.UNLIMITED)
    val outboundKissFrames: SharedFlow<KissFrame> = outboundKissChannel.receiveAsFlow()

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
                outboundKissChannel.send(KissFrame(port = 0, command = KissCommand.DATA, data = ax25Frame.encode()))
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
                if (parameters.myCall.call.uppercase() != "N0CALL") outboundKissChannel.send(kissFrame)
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
                if (formatted.isNotEmpty()) emitTerminalText(formatted, false)
            }
        }

        scope.launch {
            kissFramer.incomingFrames.collect { frame -> handleInboundKissFrame(frame) }
        }
    }

    fun attachTransport(transport: TncTransport) {
        transportJob?.cancel()
        transportJob = scope.launch {
            try {
                transport.write(byteArrayOf(0xC0.toByte(), 0x00, 0xC0.toByte()))
            } catch (_: Exception) { }
            launch(start = CoroutineStart.UNDISPATCHED) {
                outboundKissFrames.collect { frame ->
                    transport.write(frame.encode())
                    delay(100L)
                }
            }
            launch {
                transport.readLoop { buffer, length ->
                    kissFramer.processBytes(buffer.copyOfRange(0, length), length)
                }
            }
        }
    }

    fun processInput(input: String) {
        if (input == "\u0003" || input == "\u0018") {
            if (parameters.operatingMode != TncOperatingMode.COMMAND) {
                parameters.operatingMode = TncOperatingMode.COMMAND
                emitTerminalText("\n*** COMMAND MODE\n", false)
                emitPrompt()
                return
            }
        }
        when (parameters.operatingMode) {
            TncOperatingMode.COMMAND -> {
                if (parameters.echo) emitTerminalText("\n$input\n", true)
                val result = commandParser.parseAndExecute(input)
                if (result.action == CommandAction.ENTER_CONVERSE && parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** LOCKOUT ERROR: Cannot enter Converse mode using N0CALL. Update your callsign in Settings first.\n", false)
                    emitPrompt()
                    return
                }
                if (result.responseText.isNotEmpty()) emitTerminalText("${result.responseText}\n", false)
                executeCommandAction(result)
                if (parameters.operatingMode == TncOperatingMode.COMMAND) emitPrompt()
            }
            TncOperatingMode.CONVERSE -> {
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** LOCKOUT ERROR: Cannot transmit over the air with N0CALL. Please set your callsign in Settings.\n", false)
                    parameters.operatingMode = TncOperatingMode.COMMAND
                    emitPrompt()
                    return
                }
                if (parameters.echo) emitTerminalText("\n$input\n", true)
                val bytes = "${input.trimEnd('\r', '\n')}\r".toByteArray(Charsets.US_ASCII)
                var offset = 0
                while (offset < bytes.size) {
                    val end = (offset + parameters.paclen).coerceAtMost(bytes.size)
                    val chunk = bytes.copyOfRange(offset, end)
                    if (stateMachine.state.value == Ax25SessionState.CONNECTED) stateMachine.sendData(chunk)
                    else stateMachine.sendUnnumberedInfo(Ax25Callsign("CQ", 0), chunk)
                    offset = end
                }
            }
            TncOperatingMode.TRANSPARENT -> {
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** LOCKOUT ERROR: N0CALL transmission blocked.\n", false)
                    parameters.operatingMode = TncOperatingMode.COMMAND
                    emitPrompt()
                    return
                }
                if (stateMachine.state.value == Ax25SessionState.CONNECTED) stateMachine.sendData(input.toByteArray(Charsets.US_ASCII))
            }
        }
    }

    private fun executeCommandAction(result: CommandResult) {
        when (result.action) {
            CommandAction.CONNECT -> {
                if (parameters.myCall.call.uppercase() == "N0CALL") {
                    emitTerminalText("\n*** ERROR: Cannot connect using N0CALL.\n", false)
                    return
                }
                result.targetCallsign?.let(stateMachine::connect)
            }
            CommandAction.DISCONNECT -> stateMachine.disconnect()
            CommandAction.ENTER_CONVERSE -> if (parameters.myCall.call.uppercase() == "N0CALL") {
                emitTerminalText("\n*** ERROR: Lockout active for N0CALL.\n", false)
                parameters.operatingMode = TncOperatingMode.COMMAND
            } else parameters.operatingMode = TncOperatingMode.CONVERSE
            CommandAction.ENTER_TRANSPARENT -> if (parameters.myCall.call.uppercase() == "N0CALL") {
                emitTerminalText("\n*** ERROR: Lockout active for N0CALL.\n", false)
                parameters.operatingMode = TncOperatingMode.COMMAND
            } else parameters.operatingMode = TncOperatingMode.TRANSPARENT
            CommandAction.RESET_PARAMETERS -> kissFramer.reset()
            else -> Unit
        }
    }

    private fun handleInboundKissFrame(frame: KissFrame) {
        if (frame.command == KissCommand.EXIT_KISS) {
            parameters.operatingMode = TncOperatingMode.COMMAND
            emitTerminalText("\n*** EXIT KISS MODE\n", false)
            emitPrompt()
            return
        }
        if (frame.command != KissCommand.DATA || frame.data.isEmpty()) return
        val decoded = Ax25Frame.decode(frame.data, mode = stateMachine.mode) ?: return
        mheardBuffer.recordFrame(decoded, port = frame.port)
        scope.launch { digipeaterEngine.processFrame(decoded) }
        if (parameters.monitor) {
            val isUi = decoded.control.frameType == Ax25FrameType.UI
            val isSup = decoded.control.frameType.isSupervisory
            val isNodes = decoded.address.destination.call.equals("NODES", ignoreCase = true)
            val show = (!parameters.monitorOnlyUi || isUi) && (parameters.monitorSupervisory || !isSup) && (parameters.monitorNodes || !isNodes)
            val remote = stateMachine.remoteCall
            val isQso = stateMachine.state.value == Ax25SessionState.CONNECTED &&
                    (decoded.address.source.call.equals(remote.call, true) || decoded.address.destination.call.equals(remote.call, true))
            if (show && (stateMachine.state.value != Ax25SessionState.CONNECTED || isQso || parameters.monitorAll)) {
                emitTerminalText(TncMonitorFormatter.format(decoded, isReceived = true, port = frame.port), false)
            }
        }
        stateMachine.processIncomingFrame(decoded)
    }

    private fun restartBeacon() {
        beaconJob?.cancel()
        if (parameters.beaconIntervalSec <= 0 || parameters.myCall.call.uppercase() == "N0CALL") return
        beaconJob = scope.launch {
            while (true) {
                delay(parameters.beaconIntervalSec * 1000L)
                if (parameters.myCall.call.uppercase() == "N0CALL") continue
                val beacon = Ax25Frame(
                    address = com.terminal.pocketpacketonev12.protocol.ax25.Ax25Address(
                        destination = Ax25Callsign("BEACON", 0), source = parameters.myCall
                    ),
                    control = com.terminal.pocketpacketonev12.protocol.ax25.Ax25Control(
                        frameType = Ax25FrameType.UI, mode = parameters.mode
                    ),
                    info = parameters.beaconText.toByteArray(Charsets.US_ASCII)
                )
                outboundKissChannel.send(KissFrame(0, KissCommand.DATA, beacon.encode()))
            }
        }
    }

    private fun emitTerminalText(text: String, isTransmitted: Boolean) {
        scope.launch { _terminalOutput.emit(TerminalLine(text = text, isTransmitted = isTransmitted)) }
    }

    private fun emitPrompt() = emitTerminalText("\ncmd: ", false)
}
