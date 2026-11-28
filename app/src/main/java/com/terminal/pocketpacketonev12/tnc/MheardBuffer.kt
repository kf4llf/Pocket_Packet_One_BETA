package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe MHEARD Station Buffer maintaining a list of heard packet stations.
 */
class MheardBuffer(private val maxEntries: Int = 100) {

    private val entriesMap = ConcurrentHashMap<String, MheardEntry>()

    private val _entriesFlow = MutableStateFlow<List<MheardEntry>>(emptyList())
    val entriesFlow: StateFlow<List<MheardEntry>> = _entriesFlow.asStateFlow()

    /**
     * Updates or creates a heard entry for the source callsign in the frame.
     */
    fun recordFrame(frame: Ax25Frame, port: Int = 0) {
        val src = frame.address.source
        val key = src.formatted
        val now = System.currentTimeMillis()

        entriesMap.compute(key) { _, existing ->
            if (existing == null) {
                MheardEntry(
                    callsign = src,
                    viaPath = frame.address.digipeaters,
                    firstHeard = now,
                    lastHeard = now,
                    packetCount = 1,
                    lastFrameType = frame.control.frameType,
                    port = port
                )
            } else {
                existing.copy(
                    viaPath = frame.address.digipeaters,
                    lastHeard = now,
                    packetCount = existing.packetCount + 1,
                    lastFrameType = frame.control.frameType,
                    port = port
                )
            }
        }

        // Enforce max capacity by evicting oldest entries
        if (entriesMap.size > maxEntries) {
            val oldestKey = entriesMap.values.minByOrNull { it.lastHeard }?.callsign?.formatted
            if (oldestKey != null) {
                entriesMap.remove(oldestKey)
            }
        }

        updateFlow()
    }

    /**
     * Clears all MHEARD entries.
     */
    fun clear() {
        entriesMap.clear()
        updateFlow()
    }

    private fun updateFlow() {
        _entriesFlow.value = entriesMap.values.sortedByDescending { it.lastHeard }
    }

    /**
     * Formats the current MHEARD entries into a traditional TNC2 command line output text.
     */
    fun formatTableOutput(): String {
        val list = _entriesFlow.value
        if (list.isEmpty()) {
            return "MHEARD: No stations heard."
        }

        val sb = StringBuilder()
        sb.appendLine("Station     Via Path             Pkts  Last Heard  Port")
        sb.appendLine("-------------------------------------------------------")

        for (e in list) {
            val callStr = e.callsign.formatted.padEnd(11, ' ')
            val viaStr = e.viaPathString.take(20).padEnd(20, ' ')
            val pktsStr = e.packetCount.toString().padStart(5, ' ')
            val timeStr = e.formattedLastHeardTime.padStart(11, ' ')
            val portStr = e.port.toString().padStart(5, ' ')

            sb.appendLine("$callStr $viaStr $pktsStr $timeStr $portStr")
        }

        return sb.toString().trimEnd()
    }
}
