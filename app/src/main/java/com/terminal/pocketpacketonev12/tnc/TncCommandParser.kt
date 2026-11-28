package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.engine.Ax25Mode
import java.util.Locale

enum class CommandAction {
    NONE,
    CONNECT,
    DISCONNECT,
    ENTER_KISS,
    EXIT_KISS,
    ENTER_CONVERSE,
    ENTER_TRANSPARENT,
    RESET_PARAMETERS
}

data class CommandResult(
    val responseText: String,
    val action: CommandAction = CommandAction.NONE,
    val targetCallsign: Ax25Callsign? = null
)

/**
 * TAPR TNC2 Shortest-Unique-Abbreviation Command Parser.
 */
class TncCommandParser(
    val parameterStore: TncParameterStore,
    val mheardBuffer: MheardBuffer
) {

    /**
     * Executes a raw command line typed at the `cmd:` prompt.
     */
    fun parseAndExecute(line: String): CommandResult {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            return CommandResult(responseText = "cmd:")
        }

        val tokens = trimmed.split("\\s+".toRegex())
        val verb = tokens[0].uppercase(Locale.ROOT)
        val args = if (tokens.size > 1) tokens.subList(1, tokens.size) else emptyList()

        return when {
            matches(verb, "MYCALL", 2) -> handleMyCall(args)
            matches(verb, "MYALIAS", 3) -> handleMyAlias(args)
            matches(verb, "CONNECT", 1) -> handleConnect(args)
            matches(verb, "DISCONNECT", 1) -> handleDisconnect()
            matches(verb, "KISS", 1) -> handleKiss(args)
            matches(verb, "MHEARD", 2) -> handleMheard()
            matches(verb, "PACLEN", 3) -> handlePaclen(args)
            matches(verb, "MAXFRAME", 3) -> handleMaxframe(args)
            matches(verb, "FRACK", 2) -> handleFrack(args)
            matches(verb, "RETRY", 3) -> handleRetry(args)
            matches(verb, "TXDELAY", 2) -> handleTxdelay(args)
            matches(verb, "PERSIST", 3) -> handlePersist(args)
            matches(verb, "SLOTTIME", 2) -> handleSlottime(args)
            matches(verb, "ECHO", 2) -> handleEcho(args)
            matches(verb, "MONITOR", 3) -> handleMonitor(args)
            matches(verb, "DIGIPEAT", 4) -> handleDigipeat(args)
            matches(verb, "BEACON", 3) -> handleBeacon(args)
            matches(verb, "CONVERSE", 4) || matches(verb, "K", 1) -> CommandResult("Entering CONVERSE mode. Type Ctrl+C to return to cmd:", CommandAction.ENTER_CONVERSE)
            matches(verb, "TRANSPARENT", 5) -> CommandResult("Entering TRANSPARENT mode.", CommandAction.ENTER_TRANSPARENT)
            matches(verb, "PRESET", 3) -> handlePreset(args)
            matches(verb, "RESET", 3) -> {
                parameterStore.apply1200bdPreset()
                CommandResult("TNC parameters reset to 1200bd defaults.", CommandAction.RESET_PARAMETERS)
            }
            verb == "HELP" || verb == "?" -> CommandResult(handleHelp())
            else -> CommandResult("EH? (Unknown command or parameter: '$verb')")
        }
    }

    private fun matches(input: String, target: String, minLen: Int): Boolean {
        if (input.length < minLen || input.length > target.length) return false
        return target.startsWith(input, ignoreCase = true)
    }

    private fun handleMyCall(args: List<String>): CommandResult {
        if (args.isEmpty()) {
            return CommandResult("MYCALL was ${parameterStore.myCall.formatted}")
        }
        return try {
            val newCall = Ax25Callsign.parse(args[0])
            parameterStore.myCall = newCall
            parameterStore.notifyChanged()
            CommandResult("MYCALL set to ${newCall.formatted}")
        } catch (e: Exception) {
            CommandResult("Invalid callsign: ${args[0]}")
        }
    }

    private fun handleMyAlias(args: List<String>): CommandResult {
        if (args.isEmpty()) {
            return CommandResult("MYALIAS was ${parameterStore.myAlias}")
        }
        parameterStore.myAlias = args[0].uppercase(Locale.ROOT)
        parameterStore.notifyChanged()
        return CommandResult("MYALIAS set to ${parameterStore.myAlias}")
    }

    private fun handleConnect(args: List<String>): CommandResult {
        if (args.isEmpty()) {
            return CommandResult("Usage: CONNECT <callsign>")
        }
        return try {
            val target = Ax25Callsign.parse(args[0])
            CommandResult(
                responseText = "Connecting to ${target.formatted}...",
                action = CommandAction.CONNECT,
                targetCallsign = target
            )
        } catch (e: Exception) {
            CommandResult("Invalid connect callsign: ${args[0]}")
        }
    }

    private fun handleDisconnect(): CommandResult {
        return CommandResult(
            responseText = "Disconnecting...",
            action = CommandAction.DISCONNECT
        )
    }

    private fun handleKiss(args: List<String>): CommandResult {
        val arg = if (args.isNotEmpty()) args[0].uppercase(Locale.ROOT) else "ON"
        return if (arg == "ON") {
            CommandResult("Entering KISS mode. Sending ExitKISS (0xC0 0xFF 0xC0) will restore cmd:", CommandAction.ENTER_KISS)
        } else {
            CommandResult("Exiting KISS mode. TNC2 command mode active.", CommandAction.EXIT_KISS)
        }
    }

    private fun handleMheard(): CommandResult {
        return CommandResult(mheardBuffer.formatTableOutput())
    }

    private fun handlePaclen(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("PACLEN was ${parameterStore.paclen}")
        val valInt = args[0].toIntOrNull() ?: return CommandResult("Invalid PACLEN value")
        parameterStore.paclen = valInt.coerceIn(1, 256)
        parameterStore.notifyChanged()
        return CommandResult("PACLEN set to ${parameterStore.paclen}")
    }

    private fun handleMaxframe(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("MAXFRAME was ${parameterStore.maxFrame}")
        val valInt = args[0].toIntOrNull() ?: return CommandResult("Invalid MAXFRAME value")
        val maxLimit = if (parameterStore.mode == Ax25Mode.AX25_V2_2) 127 else 7
        parameterStore.maxFrame = valInt.coerceIn(1, maxLimit)
        parameterStore.notifyChanged()
        return CommandResult("MAXFRAME set to ${parameterStore.maxFrame}")
    }

    private fun handleFrack(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("FRACK was ${parameterStore.frack}")
        val valInt = args[0].toIntOrNull() ?: return CommandResult("Invalid FRACK value")
        parameterStore.frack = valInt.coerceIn(1, 15)
        parameterStore.notifyChanged()
        return CommandResult("FRACK set to ${parameterStore.frack}")
    }

    private fun handleRetry(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("RETRY was ${parameterStore.retry}")
        val valInt = args[0].toIntOrNull() ?: return CommandResult("Invalid RETRY value")
        parameterStore.retry = valInt.coerceIn(0, 15)
        parameterStore.notifyChanged()
        return CommandResult("RETRY set to ${parameterStore.retry}")
    }

    private fun handleTxdelay(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("TXDELAY was ${parameterStore.txDelay}")
        val valInt = args[0].toIntOrNull() ?: return CommandResult("Invalid TXDELAY value")
        parameterStore.txDelay = valInt.coerceIn(0, 255)
        parameterStore.notifyChanged()
        return CommandResult("TXDELAY set to ${parameterStore.txDelay}")
    }

    private fun handlePersist(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("PERSIST was ${parameterStore.persist}")
        val valInt = args[0].toIntOrNull() ?: return CommandResult("Invalid PERSIST value")
        parameterStore.persist = valInt.coerceIn(0, 255)
        parameterStore.notifyChanged()
        return CommandResult("PERSIST set to ${parameterStore.persist}")
    }

    private fun handleSlottime(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("SLOTTIME was ${parameterStore.slotTime}")
        val valInt = args[0].toIntOrNull() ?: return CommandResult("Invalid SLOTTIME value")
        parameterStore.slotTime = valInt.coerceIn(0, 255)
        parameterStore.notifyChanged()
        return CommandResult("SLOTTIME set to ${parameterStore.slotTime}")
    }

    private fun handleEcho(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("ECHO is ${if (parameterStore.echo) "ON" else "OFF"}")
        parameterStore.echo = parseBoolean(args[0])
        parameterStore.notifyChanged()
        return CommandResult("ECHO set to ${if (parameterStore.echo) "ON" else "OFF"}")
    }

    private fun handleMonitor(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("MONITOR is ${if (parameterStore.monitor) "ON" else "OFF"}")
        parameterStore.monitor = parseBoolean(args[0])
        parameterStore.notifyChanged()
        return CommandResult("MONITOR set to ${if (parameterStore.monitor) "ON" else "OFF"}")
    }

    private fun handleDigipeat(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("DIGIPEAT is ${if (parameterStore.digipeat) "ON" else "OFF"}")
        parameterStore.digipeat = parseBoolean(args[0])
        parameterStore.notifyChanged()
        return CommandResult("DIGIPEAT set to ${if (parameterStore.digipeat) "ON" else "OFF"}")
    }

    private fun handleBeacon(args: List<String>): CommandResult {
        if (args.isEmpty()) {
            val status = if (parameterStore.beaconIntervalSec > 0) {
                "${if (parameterStore.beaconModeEvery) "EVERY" else "AFTER"} ${parameterStore.beaconIntervalSec}s : ${parameterStore.beaconText}"
            } else {
                "OFF"
            }
            return CommandResult("BEACON is $status")
        }

        val modeToken = args[0].uppercase(Locale.ROOT)
        if (modeToken == "OFF" || modeToken == "0") {
            parameterStore.beaconIntervalSec = 0
            parameterStore.notifyChanged()
            return CommandResult("BEACON set to OFF")
        }

        if ((modeToken == "EVERY" || modeToken == "AFTER") && args.size >= 2) {
            val sec = args[1].toIntOrNull() ?: 300
            val text = if (args.size > 2) args.subList(2, args.size).joinToString(" ") else parameterStore.beaconText

            parameterStore.beaconModeEvery = (modeToken == "EVERY")
            parameterStore.beaconIntervalSec = sec
            parameterStore.beaconText = text
            parameterStore.notifyChanged()
            return CommandResult("BEACON set to $modeToken ${sec}s: $text")
        }

        return CommandResult("Usage: BEACON [EVERY|AFTER n] [text] or BEACON OFF")
    }

    private fun handlePreset(args: List<String>): CommandResult {
        if (args.isEmpty()) return CommandResult("Usage: PRESET 1200 | 9600")
        val baud = args[0]
        return if (baud == "1200") {
            parameterStore.apply1200bdPreset()
            CommandResult("Applied 1200bd preset (AX.25 v2.0 Mod-8).")
        } else if (baud == "9600") {
            parameterStore.apply9600bdPreset()
            CommandResult("Applied 9600bd preset (AX.25 v2.2 Mod-128).")
        } else {
            CommandResult("Unknown preset: $baud. Supported: 1200, 9600.")
        }
    }

    private fun handleHelp(): String {
        return """
            Available TNC2 Commands:
            MYCALL [call]       - Set or show local callsign
            MYALIAS [alias]     - Set or show digipeater alias
            CONNECT <call>      - Initiate AX.25 connection
            DISCONNECT          - Disconnect active AX.25 link
            KISS [ON|OFF]       - Switch KISS mode
            MHEARD              - Show heard stations table
            PACLEN [1..256]     - Set packet payload size
            MAXFRAME [1..127]   - Set max window frame count
            FRACK [1..15]       - Set retransmission T1 timer (sec)
            RETRY [0..15]       - Set max N2 retries
            TXDELAY [0..255]    - Set TX delay (x10ms)
            PERSIST [0..255]    - Set P-persistence
            SLOTTIME [0..255]   - Set slot time (x10ms)
            ECHO [ON|OFF]       - Command echo toggle
            MONITOR [ON|OFF]    - Packet monitor toggle
            DIGIPEAT [ON|OFF]   - Digipeater toggle
            BEACON [EVERY n]    - Periodic beacon setup
            PRESET 1200|9600    - Load baud defaults
            RESET               - Reset to default parameters
        """.trimIndent()
    }

    private fun parseBoolean(str: String): Boolean {
        val s = str.uppercase(Locale.ROOT)
        return s == "ON" || s == "YES" || s == "TRUE" || s == "1"
    }
}
