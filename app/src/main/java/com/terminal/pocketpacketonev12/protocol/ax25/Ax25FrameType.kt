package com.terminal.pocketpacketonev12.protocol.ax25

/**
 * Standard AX.25 v2.0 and v2.2 Frame Types.
 */
enum class Ax25FrameType {
    I_FRAME,    // Information
    RR,         // Receive Ready
    RNR,        // Receive Not Ready
    REJ,        // Reject
    SREJ,       // Selective Reject (v2.2 Mod-128)
    UI,         // Unnumbered Information
    SABM,       // Set Asynchronous Balanced Mode (v2.0 Mod-8)
    SABME,      // Set Asynchronous Balanced Mode Extended (v2.2 Mod-128)
    DISC,       // Disconnect
    UA,         // Unnumbered Acknowledge
    DM,         // Disconnected Mode
    FRMR,       // Frame Reject
    TEST,       // Test
    XID,        // Exchange Identification
    UNKNOWN;

    val isSupervisory: Boolean
        get() = this == RR || this == RNR || this == REJ || this == SREJ

    val isUnnumbered: Boolean
        get() = this == UI || this == SABM || this == SABME || this == DISC ||
                this == UA || this == DM || this == FRMR || this == TEST || this == XID

    val isInformation: Boolean
        get() = this == I_FRAME
}
