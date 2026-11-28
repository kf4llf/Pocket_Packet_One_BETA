package com.terminal.pocketpacketonev12.protocol.ax25

/**
 * Standard AX.25 CRC-16-CCITT implementation (ISO 3309 / HDLC standard).
 * Polynomial: x^16 + x^12 + x^5 + 1 (0x1021 / 0x8408 reversed).
 */
object Ax25Crc {

    private val crcTable = IntArray(256) { i ->
        var crc = i
        for (j in 0 until 8) {
            crc = if ((crc and 1) != 0) {
                (crc ushr 1) xor 0x8408
            } else {
                crc ushr 1
            }
        }
        crc
    }

    fun calculate(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        val end = offset + length
        for (i in offset until end) {
            val byteVal = data[i].toInt() and 0xFF
            val index = (crc xor byteVal) and 0xFF
            crc = (crc ushr 8) xor crcTable[index]
        }
        return (crc xor 0xFFFF) and 0xFFFF
    }

    fun appendFcs(data: ByteArray): ByteArray {
        val crc = calculate(data)
        val lsb = (crc and 0xFF).toByte()
        val msb = ((crc ushr 8) and 0xFF).toByte()
        return data + byteArrayOf(lsb, msb)
    }

    fun verify(dataWithFcs: ByteArray): Boolean {
        if (dataWithFcs.size < 3) return false
        val frameLength = dataWithFcs.size - 2
        val calculated = calculate(dataWithFcs, 0, frameLength)
        val expectedLsb = dataWithFcs[frameLength].toInt() and 0xFF
        val expectedMsb = dataWithFcs[frameLength + 1].toInt() and 0xFF
        val expected = expectedLsb or (expectedMsb shl 8)
        return calculated == expected
    }
}
