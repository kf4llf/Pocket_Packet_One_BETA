package com.terminal.pocketpacketonev12.transport

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Transport implementation for QtTermTCP / BPQ Node Telnet TCP connections,
 * supporting Host, Port, and User/Password authentication and direct terminal streaming.
 */
class QtTermTcpTransport(
    private val host: String,
    private val port: Int,
    private val user: String = "",
    private val password: String = "",
    private val timeoutMs: Int = 5000
) : TncTransport {

    private val _state = MutableStateFlow(TransportState.DISCONNECTED)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    private val _connectionDetails = MutableStateFlow("QTTerm TCP $host:$port")
    override val connectionDetails: StateFlow<String> = _connectionDetails.asStateFlow()

    private val _incomingData = MutableSharedFlow<ByteArray>(extraBufferCapacity = 256)
    val incomingData: SharedFlow<ByteArray> = _incomingData.asSharedFlow()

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

            // If username/password authentication is configured, transmit credentials on connection
            if (user.isNotBlank()) {
                CoroutineScope(Dispatchers.IO).launch {
                    delay(300L)
                    val authStr = if (password.isNotBlank()) "$user\r$password\r" else "$user\r"
                    outputStream?.write(authStr.toByteArray(Charsets.US_ASCII))
                    outputStream?.flush()
                }
            }

            true
        } catch (e: Exception) {
            _state.value = TransportState.ERROR
            _connectionDetails.value = "QTTerm TCP Error: ${e.message}"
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
        } catch (_: Exception) {
            _state.value = TransportState.ERROR
        }
    }

    override suspend fun readLoop(onDataReceived: suspend (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(1024)
        while (_state.value == TransportState.CONNECTED) {
            val stream = inputStream ?: break
            val count = withContext(Dispatchers.IO) {
                try {
                    stream.read(buffer)
                } catch (_: Exception) {
                    -1
                }
            }
            if (count <= 0) break
            onDataReceived(buffer, count)
            _incomingData.emit(buffer.copyOfRange(0, count))
        }
        disconnect()
    }
}
