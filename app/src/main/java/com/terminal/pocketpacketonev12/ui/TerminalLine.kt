package com.terminal.pocketpacketonev12.ui

data class TerminalLine(
    val id: Long = System.nanoTime(),
    val text: String,
    val isTransmitted: Boolean // true = Red (TX), false = Green (RX/System)
)
