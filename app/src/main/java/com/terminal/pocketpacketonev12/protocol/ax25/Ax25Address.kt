package com.terminal.pocketpacketonev12.protocol.ax25

/**
 * Models AX.25 address field structure containing Destination, Source, and Digipeaters.
 */
data class Ax25Address(
    val destination: Ax25Callsign,
    val source: Ax25Callsign,
    val digipeaters: List<Ax25Callsign> = emptyList()
) {
    init {
        require(digipeaters.size <= 8) { "AX.25 allows at most 8 digipeaters" }
    }

    fun encode(isCommand: Boolean = true): ByteArray {
        val totalCount = 2 + digipeaters.size
        val output = ByteArray(totalCount * 7)

        val destBytes = destination.encode(
            isLastAddress = false,
            isCommandOrHBit = isCommand
        )
        System.arraycopy(destBytes, 0, output, 0, 7)

        val sourceBytes = source.encode(
            isLastAddress = digipeaters.isEmpty(),
            isCommandOrHBit = !isCommand
        )
        System.arraycopy(sourceBytes, 0, output, 7, 7)

        var offset = 14
        for (i in digipeaters.indices) {
            val isLast = i == digipeaters.size - 1
            val digiBytes = digipeaters[i].encode(
                isLastAddress = isLast,
                isCommandOrHBit = digipeaters[i].hasBeenRepeated
            )
            System.arraycopy(digiBytes, 0, output, offset, 7)
            offset += 7
        }

        return output
    }

    companion object {
        fun decode(data: ByteArray, offset: Int = 0): Triple<Ax25Address, Int, Boolean> {
            require(data.size >= offset + 14) { "AX.25 address decoding requires at least 14 bytes" }

            val (destCall, destIsLast) = Ax25Callsign.decode(data, offset)
            val (srcCall, srcIsLast) = Ax25Callsign.decode(data, offset + 7)

            val isCommand = destCall.commandResponseBit

            val digipeaters = mutableListOf<Ax25Callsign>()
            var currentOffset = offset + 14
            var lastAddressReached = destIsLast || srcIsLast

            while (!lastAddressReached && currentOffset + 7 <= data.size && digipeaters.size < 8) {
                val (digiCall, isLast) = Ax25Callsign.decode(data, currentOffset)
                digipeaters.add(digiCall)
                currentOffset += 7
                if (isLast) {
                    lastAddressReached = true
                }
            }

            val consumedBytes = currentOffset - offset
            val address = Ax25Address(
                destination = destCall,
                source = srcCall,
                digipeaters = digipeaters
            )

            return Triple(address, consumedBytes, isCommand)
        }
    }
}
