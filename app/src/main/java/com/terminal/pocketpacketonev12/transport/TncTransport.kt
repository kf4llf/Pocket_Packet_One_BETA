package com.terminal.pocketpacketonev12.transport

import kotlinx.coroutines.flow.StateFlow

enum class TransportState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

/**
 * Unified TNC Transport abstraction supporting USB OTG, Bluetooth Classic/BLE, and TCP/IP KISS.
 */
interface TncTransport {
    val state: StateFlow<TransportState>
    val connectionDetails: StateFlow<String>

    suspend fun connect(): Boolean
    suspend fun disconnect()
    suspend fun write(data: ByteArray)
    suspend fun readLoop(onDataReceived: suspend (ByteArray, Int) -> Unit)
}
