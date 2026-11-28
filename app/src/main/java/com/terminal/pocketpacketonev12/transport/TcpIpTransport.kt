package com.terminal.pocketpacketonev12.transport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * TCP/IP KISS Transport implementation for connecting to network TNCs or Dire Wolf.
 */
class TcpIpTransport(
    private val host: String,
    private val port: Int,
    private val timeoutMs: Int = 5000
) : TncTransport {

    private val _state = MutableStateFlow(TransportState.DISCONNECTED)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    private val _connectionDetails = MutableStateFlow("TCP $host:$port")
    override val connectionDetails: StateFlow<String> = _connectionDetails.asStateFlow()

    private var socket: Socket? = null
    private var outputStream: OutputStream? = null
    private var inputStream: InputStream? = null

    override suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        try {
            _state.value = TransportState.CONNECTING
            val s = Socket()
            s.connect(InetSocketAddress(host, port), timeoutMs)
            socket = s
            outputStream = s.getOutputStream()
            inputStream = s.getInputStream()
            _state.value = TransportState.CONNECTED
            true
        } catch (e: Exception) {
            _state.value = TransportState.ERROR
            false
        }
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        try {
            outputStream?.close()
            inputStream?.close()
            socket?.close()
        } catch (_: Exception) {
        } finally {
            socket = null
            outputStream = null
            inputStream = null
            _state.value = TransportState.DISCONNECTED
        }
    }

    override suspend fun write(data: ByteArray): Unit = withContext(Dispatchers.IO) {
        try {
            outputStream?.write(data)
            outputStream?.flush()
        } catch (e: Exception) {
            _state.value = TransportState.ERROR
        }
    }

    override suspend fun readLoop(onDataReceived: suspend (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(1024)
        while (true) {
            val stream = inputStream ?: break
            val count = withContext(Dispatchers.IO) {
                try {
                    stream.read(buffer)
                } catch (e: Exception) {
                    -1
                }
            }
            if (count <= 0) break
            onDataReceived(buffer, count)
        }
        disconnect()
    }
}
