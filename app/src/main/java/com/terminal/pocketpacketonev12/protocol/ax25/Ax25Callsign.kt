package com.terminal.pocketpacketonev12.protocol.ax25

import java.util.Locale

/**
 * Standard AX.25 Callsign + SSID (0..15) with extension, C-bit, and H-bit metadata.
 */
data class Ax25Callsign(
    val call: String,
    val ssid: Int = 0,
    val hasBeenRepeated: Boolean = false,
    val commandResponseBit: Boolean = false
) {
    init {
        require(call.isNotBlank() && call.length <= 6) { "AX.25 callsign must be 1..6 chars: $call" }
        require(ssid in 0..15) { "AX.25 SSID must be in range 0..15: $ssid" }
    }

    val formatted: String
        get() = if (ssid == 0) call.uppercase(Locale.ROOT) else "${call.uppercase(Locale.ROOT)}-$ssid"

    fun encode(isLastAddress: Boolean, isCommandOrHBit: Boolean = hasBeenRepeated || commandResponseBit): ByteArray {
        val encoded = ByteArray(7)
        val cleanCall = call.trim().uppercase(Locale.ROOT).padEnd(6, ' ')

        for (i in 0 until 6) {
            encoded[i] = ((cleanCall[i].code and 0x7F) shl 1).toByte()
        }

        var ssidByte = (0b01100000 or ((ssid and 0x0F) shl 1))
        if (isCommandOrHBit) {
            ssidByte = ssidByte or 0x80
        }
        if (isLastAddress) {
            ssidByte = ssidByte or 0x01
        }
        encoded[6] = ssidByte.toByte()

        return encoded
    }

    companion object {
        val NOCALL = Ax25Callsign("N0CALL", 0)

        fun decode(data: ByteArray, offset: Int = 0): Pair<Ax25Callsign, Boolean> {
            require(data.size >= offset + 7) { "AX.25 callsign decoding requires 7 bytes" }

            val charArray = CharArray(6)
            for (i in 0 until 6) {
                val byteVal = (data[offset + i].toInt() and 0xFF) ushr 1
                charArray[i] = byteVal.toChar()
            }
            val rawCall = String(charArray).trim()

            val ssidByte = data[offset + 6].toInt() and 0xFF
            val isLastAddress = (ssidByte and 0x01) != 0
            val ssid = (ssidByte ushr 1) and 0x0F
            val cOrHBit = (ssidByte and 0x80) != 0

            val callsign = Ax25Callsign(
                call = if (rawCall.isEmpty()) "N0CALL" else rawCall,
                ssid = ssid,
                hasBeenRepeated = cOrHBit,
                commandResponseBit = cOrHBit
            )

            return Pair(callsign, isLastAddress)
        }

        fun parse(callStr: String): Ax25Callsign {
            val parts = callStr.trim().uppercase(Locale.ROOT).split("-")
            val callPart = parts[0]
            val ssidPart = if (parts.size > 1) parts[1].toIntOrNull() ?: 0 else 0
            return Ax25Callsign(call = callPart, ssid = ssidPart)
        }
    }
}
