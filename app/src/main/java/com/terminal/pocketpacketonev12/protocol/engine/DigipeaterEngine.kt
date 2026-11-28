package com.terminal.pocketpacketonev12.protocol.engine

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Address
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.kiss.KissCommand
import com.terminal.pocketpacketonev12.protocol.kiss.KissFrame
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * AX.25 Software Digipeater Engine.
 * Supports MYALIAS, DIGIPEAT, and path H-bit advancement for repeaters.
 */
class DigipeaterEngine(
    var myCall: Ax25Callsign,
    var myAlias: String = "WIDE1-1",
    var isEnabled: Boolean = true,
    var digiPort: Int = 0
) {

    private val _digipeatedFrames = MutableSharedFlow<KissFrame>(extraBufferCapacity = 64)
    val digipeatedFrames: SharedFlow<KissFrame> = _digipeatedFrames.asSharedFlow()

    /**
     * Inspects inbound AX.25 frame. If eligible for digipeating, advances H-bit and forwards to output.
     */
    suspend fun processFrame(frame: Ax25Frame): Boolean {
        if (!isEnabled) return false

        val repeaters = frame.address.digipeaters
        if (repeaters.isEmpty()) return false

        // Find the first repeater entry with H-bit == false
        val nextDigiIndex = repeaters.indexOfFirst { !it.hasBeenRepeated }
        if (nextDigiIndex == -1) return false // All repeaters have already processed this frame

        val targetDigi = repeaters[nextDigiIndex]
        val (aliasCall, aliasSsid) = parseCallSsid(myAlias)

        val isMyCall = (targetDigi.call.equals(myCall.call, ignoreCase = true) && targetDigi.ssid == myCall.ssid)
        val isMyAlias = (targetDigi.call.equals(aliasCall, ignoreCase = true) &&
                (aliasSsid == -1 || targetDigi.ssid == aliasSsid))

        if (isMyCall || isMyAlias) {
            // Mark as repeated (H-bit = true) and substitute local call if alias matched
            val updatedDigis = repeaters.toMutableList()
            updatedDigis[nextDigiIndex] = Ax25Callsign(
                call = myCall.call,
                ssid = myCall.ssid,
                hasBeenRepeated = true,
                commandResponseBit = true
            )

            val digipeatedAddress = Ax25Address(
                destination = frame.address.destination,
                source = frame.address.source,
                digipeaters = updatedDigis
            )

            val updatedFrame = frame.copy(address = digipeatedAddress)
            val rawAx25Bytes = updatedFrame.encode()

            val kissFrame = KissFrame(
                port = digiPort,
                command = KissCommand.DATA,
                data = rawAx25Bytes
            )

            _digipeatedFrames.emit(kissFrame)
            return true
        }

        return false
    }

    private fun parseCallSsid(str: String): Pair<String, Int> {
        val parts = str.trim().uppercase().split("-")
        val call = parts[0]
        val ssid = if (parts.size > 1) parts[1].toIntOrNull() ?: -1 else -1
        return Pair(call, ssid)
    }
}
