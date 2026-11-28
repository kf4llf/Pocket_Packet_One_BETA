package com.terminal.pocketpacketonev12.protocol.engine

/**
 * AX.25 Link-Layer Protocol Modes.
 */
enum class Ax25Mode {
    /** AX.25 Version 2.0: Modulo-8 sequence numbering (1200bd default preset) */
    AX25_V2_0,

    /** AX.25 Version 2.2: Modulo-128 sequence numbering with SABME & SREJ (9600bd default preset) */
    AX25_V2_2
}
