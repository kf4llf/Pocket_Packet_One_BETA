package com.terminal.pocketpacketonev12.protocol.kiss

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * High-performance Dire Wolf / QtTermTCP compliant KISS streaming unescaper and framer.
 */
class KissFramer {

    private val _incomingFrames = MutableSharedFlow<KissFrame>(replay = 1, extraBufferCapacity = 4096)
    val incomingFrames: SharedFlow<KissFrame> = _incomingFrames.asSharedFlow()

    private val rxBuffer = ArrayList<Byte>(8192)
    private var inEscape = false

    /**
     * Feeds incoming transport byte chunks into the Dire Wolf KISS state machine.
     */
    suspend fun processBytes(bytes: ByteArray, length: Int = bytes.size) {
        for (i in 0 until length) {
            val b = bytes[i]

            if (inEscape) {
                inEscape = false
                when (b) {
                    KissFrame.TFEND -> rxBuffer.add(KissFrame.FEND)
                    KissFrame.TFESC -> rxBuffer.add(KissFrame.FESC)
                    KissFrame.FEND -> rxBuffer.clear()
                    else -> rxBuffer.add(b)
                }
            } else {
                when (b) {
                    KissFrame.FEND -> {
                        if (rxBuffer.isNotEmpty()) {
                            parseFrame(rxBuffer.toByteArray())?.let { frame ->
                                _incomingFrames.emit(frame)
                            }
                            rxBuffer.clear()
                        }
                    }
                    KissFrame.FESC -> {
                        inEscape = true
                    }
                    else -> {
                        rxBuffer.add(b)
                    }
                }
            }
        }
    }

    private fun parseFrame(buffer: ByteArray): KissFrame? {
        if (buffer.isEmpty()) return null

        val typeByte = buffer[0].toInt() and 0xFF
        val port = (typeByte ushr 4) and 0x0F
        val commandCode = typeByte and 0x0F
        val command = KissCommand.fromCode(commandCode)

        val payload = if (buffer.size > 1) {
            buffer.copyOfRange(1, buffer.size)
        } else {
            byteArrayOf()
        }

        return KissFrame(
            port = port,
            command = command,
            data = payload
        )
    }

    fun reset() {
        rxBuffer.clear()
        inEscape = false
    }
}
