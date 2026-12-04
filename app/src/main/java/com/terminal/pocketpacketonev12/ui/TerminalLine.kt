package com.terminal.pocketpacketonev12.ui

enum class TerminalLineType {
    TX,      // Red for sent packets
    RX,      // Green for received packets from connected active QSO station
    MONITOR  // Teal for other background traffic on frequency
}

data class TerminalLine(
    val id: Long = System.nanoTime(),
    val text: String,
    val type: TerminalLineType = TerminalLineType.RX,
    val isTransmitted: Boolean = (type == TerminalLineType.TX)
)
