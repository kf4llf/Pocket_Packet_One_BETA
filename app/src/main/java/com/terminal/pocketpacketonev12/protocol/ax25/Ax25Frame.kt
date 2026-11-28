package com.terminal.pocketpacketonev12.protocol.ax25

import com.terminal.pocketpacketonev12.protocol.engine.Ax25Mode

/**
 * Standard AX.25 Frame container.
 */
data class Ax25Frame(
    val address: Ax25Address,
    val control: Ax25Control,
    val pid: Int? = if (control.frameType.isInformation || control.frameType == Ax25FrameType.UI) PID_NO_L3 else null,
    val info: ByteArray = byteArrayOf(),
    val isCommand: Boolean = true
) {

    fun encode(): ByteArray {
        val addressBytes = address.encode(isCommand = isCommand)
        val controlBytes = control.encode()

        val rawFrame = ArrayList<Byte>(addressBytes.size + controlBytes.size + 1 + info.size)
        addressBytes.forEach { rawFrame.add(it) }
        controlBytes.forEach { rawFrame.add(it) }

        if (control.frameType.isInformation || control.frameType == Ax25FrameType.UI) {
            val pidVal = pid ?: PID_NO_L3
            rawFrame.add(pidVal.toByte())
        }

        info.forEach { rawFrame.add(it) }

        return rawFrame.toByteArray()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as Ax25Frame
        if (address != other.address) return false
        if (control != other.control) return false
        if (pid != other.pid) return false
        if (!info.contentEquals(other.info)) return false
        if (isCommand != other.isCommand) return false

        return true
    }

    override fun hashCode(): Int {
        var result = address.hashCode()
        result = 31 * result + control.hashCode()
        result = 31 * result + (pid ?: 0)
        result = 31 * result + info.contentHashCode()
        result = 31 * result + isCommand.hashCode()
        return result
    }

    companion object {
        const val PID_NO_L3 = 0xF0
        const val PID_NETROM = 0xCF
        const val PID_IP = 0xCD
        const val PID_ARP = 0xCD

        fun decode(data: ByteArray, mode: Ax25Mode = Ax25Mode.AX25_V2_0, verifyCrc: Boolean = false): Ax25Frame? {
            if (data.size < 14) return null

            val dataToProcess = if (verifyCrc && data.size >= 16 && Ax25Crc.verify(data)) {
                data.copyOfRange(0, data.size - 2)
            } else if (data.size >= 16 && Ax25Crc.verify(data)) {
                data.copyOfRange(0, data.size - 2)
            } else {
                data
            }

            return try {
                val (address, consumedAddressBytes, isCommand) = Ax25Address.decode(dataToProcess, 0)
                var currentOffset = consumedAddressBytes

                if (currentOffset >= dataToProcess.size) return null

                val control = Ax25Control.decode(dataToProcess, currentOffset, mode)
                currentOffset += control.bytesConsumed

                var pidVal: Int? = null
                if (control.frameType.isInformation || control.frameType == Ax25FrameType.UI) {
                    if (currentOffset < dataToProcess.size) {
                        pidVal = dataToProcess[currentOffset].toInt() and 0xFF
                        currentOffset += 1
                    }
                }

                val infoBytes = if (currentOffset < dataToProcess.size) {
                    dataToProcess.copyOfRange(currentOffset, dataToProcess.size)
                } else {
                    byteArrayOf()
                }

                Ax25Frame(
                    address = address,
                    control = control,
                    pid = pidVal,
                    info = infoBytes,
                    isCommand = isCommand
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}
