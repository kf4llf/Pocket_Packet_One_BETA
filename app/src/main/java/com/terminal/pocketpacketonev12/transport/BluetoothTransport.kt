package com.terminal.pocketpacketonev12.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Bluetooth Classic SPP (Serial Port Profile) Transport implementation for Bluetooth TNCs (e.g. Mobilinkd, Kantronics, HC-05).
 */
class BluetoothTransport(
    private val bluetoothDevice: BluetoothDevice,
    private val uuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB") // Standard SPP UUID
) : TncTransport {

    private val _state = MutableStateFlow(TransportState.DISCONNECTED)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    @SuppressLint("MissingPermission")
    private val _connectionDetails = MutableStateFlow("BT ${bluetoothDevice.name ?: bluetoothDevice.address}")
    override val connectionDetails: StateFlow<String> = _connectionDetails.asStateFlow()

    private var socket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null
    private var inputStream: InputStream? = null

    @SuppressLint("MissingPermission")
    override suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        try {
            _state.value = TransportState.CONNECTING
            val s = bluetoothDevice.createRfcommSocketToServiceRecord(uuid)
            s.connect()
            socket = s
            outputStream = s.outputStream
            inputStream = s.inputStream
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
