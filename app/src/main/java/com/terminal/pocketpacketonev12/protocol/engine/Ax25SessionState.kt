package com.terminal.pocketpacketonev12.protocol.engine

/**
 * AX.25 Link Layer State Engine Connection States.
 */
enum class Ax25SessionState {
    DISCONNECTED,
    CONNECT_PENDING,
    CONNECTED,
    DISCONNECT_PENDING,
    REJECT_TIMED_OUT,
    FRMR_ERROR
}
