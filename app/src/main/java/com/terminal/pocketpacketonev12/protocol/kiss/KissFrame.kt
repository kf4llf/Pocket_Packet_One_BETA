package com.terminal.pocketpacketonev12.protocol.kiss

/**
 * KISS Protocol Commands.
 */
enum class KissCommand(val code: Int) {
    DATA(0x00),
    TX_DELAY(0x01),
    PERSISTENCE(0x02),
    SLOT_TIME(0x03),
    TX_TAIL(0x04),
    FULL_DUPLEX(0x05),
    SET_HARDWARE(0x06),
    EXIT_KISS(0x0F);

    companion object {
        fun fromCode(code: Int): KissCommand {
            val cmdVal = code and 0x0F
            return entries.find { it.code == cmdVal } ?: DATA
        }
    }
}

/**
 * Represents a parsed or outbound KISS Frame targeting a specific KISS Port (0-15).
 */
data class KissFrame(
    val port: Int = 0,
    val command: KissCommand = KissCommand.DATA,
    val data: ByteArray = byteArrayOf()
) {
    init {
        require(port in 0..15) { "KISS port must be in range 0..15: $port" }
    }

    /**
     * Encodes this KISS frame into FEND-escaped wire bytes.
     */
    fun encode(): ByteArray {
        val output = ArrayList<Byte>()
        output.add(FEND)

        // Type indicator byte: Top 4 bits = Port, Bottom 4 bits = Command Code
        val typeByte = ((port and 0x0F) shl 4) or (command.code and 0x0F)

        escapeByte(typeByte.toByte(), output)

        for (b in data) {
            escapeByte(b, output)
        }

        output.add(FEND)
        return output.toByteArray()
    }

    private fun escapeByte(b: Byte, list: MutableList<Byte>) {
        when (b) {
            FEND -> {
                list.add(FESC)
                list.add(TFEND)
            }
            FESC -> {
                list.add(FESC)
                list.add(TFESC)
            }
            else -> list.add(b)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as KissFrame
        if (port != other.port) return false
        if (command != other.command) return false
        if (!data.contentEquals(other.data)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = port
        result = 31 * result + command.hashCode()
        result = 31 * result + data.contentHashCode()
        return result
    }

    companion object {
        const val FEND: Byte = 0xC0.toByte()
        const val FESC: Byte = 0xDB.toByte()
        const val TFEND: Byte = 0xDC.toByte()
        const val TFESC: Byte = 0xDD.toByte()
    }
}
