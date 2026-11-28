package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Entry tracking a heard station in the MHEARD buffer.
 */
data class MheardEntry(
    val callsign: Ax25Callsign,
    val viaPath: List<Ax25Callsign> = emptyList(),
    val firstHeard: Long = System.currentTimeMillis(),
    val lastHeard: Long = System.currentTimeMillis(),
    val packetCount: Int = 1,
    val lastFrameType: Ax25FrameType = Ax25FrameType.UI,
    val port: Int = 0
) {
    val formattedLastHeardTime: String
        get() {
            val sdf = SimpleDateFormat("HH:mm:ss", Locale.US)
            return sdf.format(Date(lastHeard))
        }

    val viaPathString: String
        get() = if (viaPath.isEmpty()) "DIRECT" else viaPath.joinToString(",") { it.formatted }
}
