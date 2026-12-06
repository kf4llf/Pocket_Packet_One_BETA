package com.terminal.pocketpacketonev12.protocol.ax25

import com.terminal.pocketpacketonev12.protocol.engine.Ax25Mode

/**
 * Encapsulates AX.25 Control Field encoding and decoding for both Modulo-8 (v2.0) and Modulo-128 (v2.2).
 */
data class Ax25Control(
    val frameType: Ax25FrameType,
    val sendSequence: Int = 0, // N(S)
    val receiveSequence: Int = 0, // N(R)
    val pollFinal: Boolean = false, // P/F bit
    val mode: Ax25Mode = Ax25Mode.AX25_V2_0,
    val bytesConsumed: Int = if (mode == Ax25Mode.AX25_V2_2 && (frameType.isInformation || frameType.isSupervisory)) 2 else 1
) {

    /**
     * Encodes this control structure into raw AX.25 control byte(s).
     */
    fun encode(): ByteArray {
        val pfBit = if (pollFinal) 1 else 0

        return if (mode == Ax25Mode.AX25_V2_2) {
            when {
                frameType.isInformation -> {
                    val b1 = ((sendSequence and 0x7F) shl 1).toByte()
                    val b2 = (((receiveSequence and 0x7F) shl 1) or pfBit).toByte()
                    byteArrayOf(b1, b2)
                }
                frameType.isSupervisory -> {
                    val sCode = when (frameType) {
                        Ax25FrameType.RR -> 0x00
                        Ax25FrameType.RNR -> 0x01
                        Ax25FrameType.REJ -> 0x02
                        Ax25FrameType.SREJ -> 0x03
                        else -> 0x00
                    }
                    val b1 = ((sCode shl 2) or 0x01).toByte()
                    val b2 = (((receiveSequence and 0x7F) shl 1) or pfBit).toByte()
                    byteArrayOf(b1, b2)
                }
                else -> encodeUnnumbered(pfBit)
            }
        } else { // Modulo-8 (v2.0)
            when {
                frameType.isInformation -> {
                    val ctrl = ((receiveSequence and 0x07) shl 5) or
                            (pfBit shl 4) or
                            ((sendSequence and 0x07) shl 1)
                    byteArrayOf(ctrl.toByte())
                }
                frameType.isSupervisory -> {
                    val sCode = when (frameType) {
                        Ax25FrameType.RR -> 0x00
                        Ax25FrameType.RNR -> 0x01
                        Ax25FrameType.REJ -> 0x02
                        else -> 0x00
                    }
                    val ctrl = ((receiveSequence and 0x07) shl 5) or
                            (pfBit shl 4) or
                            (sCode shl 2) or 0x01
                    byteArrayOf(ctrl.toByte())
                }
                else -> encodeUnnumbered(pfBit)
            }
        }
    }

    private fun encodeUnnumbered(pfBit: Int): ByteArray {
        val uCode = when (frameType) {
            Ax25FrameType.UI -> 0x03
            Ax25FrameType.SABM -> 0x2F
            Ax25FrameType.SABME -> 0x6F
            Ax25FrameType.DISC -> 0x43
            Ax25FrameType.UA -> 0x63
            Ax25FrameType.DM -> 0x0F
            Ax25FrameType.FRMR -> 0x87
            Ax25FrameType.TEST -> 0xE3
            Ax25FrameType.XID -> 0xAF
            else -> 0x03
        }
        val ctrl = uCode or (pfBit shl 4)
        return byteArrayOf(ctrl.toByte())
    }

    companion object {
        /**
         * Decodes control bytes from raw data with dynamic Modulo-8 vs Modulo-128 PID alignment auto-detection.
         */
        fun decode(data: ByteArray, offset: Int = 0, configuredMode: Ax25Mode = Ax25Mode.AX25_V2_0): Ax25Control {
            require(data.size > offset) { "AX.25 control decoding requires at least 1 byte" }

            val b1 = data[offset].toInt() and 0xFF

            // Auto-detect Modulo-128 vs Modulo-8 based on PID alignment byte at offset + 1
            val isMod128 = if (configuredMode == Ax25Mode.AX25_V2_2) {
                // If offset + 1 is PID 0xF0 / 0xCF / 0xCD, this frame uses 1 control byte (Modulo-8)
                if (data.size > offset + 1) {
                    val b2 = data[offset + 1].toInt() and 0xFF
                    b2 != 0xF0 && b2 != 0xCF && b2 != 0xCD
                } else true
            } else false

            val activeMode = if (isMod128) Ax25Mode.AX25_V2_2 else Ax25Mode.AX25_V2_0

            if ((b1 and 0x01) == 0) { // I-Frame
                return if (activeMode == Ax25Mode.AX25_V2_2 && data.size > offset + 1) {
                    val b2 = data[offset + 1].toInt() and 0xFF
                    Ax25Control(
                        frameType = Ax25FrameType.I_FRAME,
                        sendSequence = (b1 ushr 1) and 0x7F,
                        receiveSequence = (b2 ushr 1) and 0x7F,
                        pollFinal = (b2 and 0x01) != 0,
                        mode = activeMode,
                        bytesConsumed = 2
                    )
                } else {
                    Ax25Control(
                        frameType = Ax25FrameType.I_FRAME,
                        sendSequence = (b1 ushr 1) and 0x07,
                        receiveSequence = (b1 ushr 5) and 0x07,
                        pollFinal = (b1 and 0x10) != 0,
                        mode = Ax25Mode.AX25_V2_0,
                        bytesConsumed = 1
                    )
                }
            } else if ((b1 and 0x03) == 0x01) { // S-Frame
                val sCode = (b1 ushr 2) and 0x03
                val type = when (sCode) {
                    0x00 -> Ax25FrameType.RR
                    0x01 -> Ax25FrameType.RNR
                    0x02 -> Ax25FrameType.REJ
                    0x03 -> Ax25FrameType.SREJ
                    else -> Ax25FrameType.RR
                }

                return if (activeMode == Ax25Mode.AX25_V2_2 && data.size > offset + 1) {
                    val b2 = data[offset + 1].toInt() and 0xFF
                    Ax25Control(
                        frameType = type,
                        sendSequence = 0,
                        receiveSequence = (b2 ushr 1) and 0x7F,
                        pollFinal = (b2 and 0x01) != 0,
                        mode = activeMode,
                        bytesConsumed = 2
                    )
                } else {
                    Ax25Control(
                        frameType = type,
                        sendSequence = 0,
                        receiveSequence = (b1 ushr 5) and 0x07,
                        pollFinal = (b1 and 0x10) != 0,
                        mode = Ax25Mode.AX25_V2_0,
                        bytesConsumed = 1
                    )
                }
            } else { // U-Frame
                val pf = (b1 and 0x10) != 0
                val mask = b1 and 0xEF // mask off P/F bit
                val type = when (mask) {
                    0x03 -> Ax25FrameType.UI
                    0x2F -> Ax25FrameType.SABM
                    0x6F -> Ax25FrameType.SABME
                    0x43 -> Ax25FrameType.DISC
                    0x63 -> Ax25FrameType.UA
                    0x0F -> Ax25FrameType.DM
                    0x87 -> Ax25FrameType.FRMR
                    0xE3 -> Ax25FrameType.TEST
                    0xAF -> Ax25FrameType.XID
                    else -> Ax25FrameType.UNKNOWN
                }
                return Ax25Control(
                    frameType = type,
                    sendSequence = 0,
                    receiveSequence = 0,
                    pollFinal = pf,
                    mode = activeMode,
                    bytesConsumed = 1
                )
            }
        }
    }
}
