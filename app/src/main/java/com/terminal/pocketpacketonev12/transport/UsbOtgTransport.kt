package com.terminal.pocketpacketonev12.transport

import android.content.Context
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Robust USB OTG Serial Transport using usb-serial-for-android library.
 */
class UsbOtgTransport(
    private val context: Context,
    private val baudRate: Int = 9600
) : TncTransport {

    private val _state = MutableStateFlow(TransportState.DISCONNECTED)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    private val _connectionDetails = MutableStateFlow("USB OTG: Not connected")
    override val connectionDetails: StateFlow<String> = _connectionDetails.asStateFlow()

    private var usbManager: UsbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private var serialPort: UsbSerialPort? = null
    private var connection: UsbDeviceConnection? = null

    override suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        try {
            _state.value = TransportState.CONNECTING
            val availableDrivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
            if (availableDrivers.isEmpty()) {
                _state.value = TransportState.ERROR
                return@withContext false
            }

            val driver = availableDrivers[0]
            val device = driver.device
            val conn = usbManager.openDevice(device)
            if (conn == null) {
                _state.value = TransportState.ERROR
                return@withContext false
            }

            connection = conn
            serialPort = driver.ports[0].apply {
                open(conn)
                setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            }

            _connectionDetails.value = "USB: ${device.deviceName} (${baudRate}bd)"
            _state.value = TransportState.CONNECTED
            true
        } catch (e: Exception) {
            _state.value = TransportState.ERROR
            false
        }
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        try {
            serialPort?.close()
            connection?.close()
        } catch (_: Exception) {
        } finally {
            serialPort = null
            connection = null
            _state.value = TransportState.DISCONNECTED
        }
    }

    override suspend fun write(data: ByteArray): Unit = withContext(Dispatchers.IO) {
        try {
            serialPort?.write(data, 1000)
        } catch (e: Exception) {
            _state.value = TransportState.ERROR
        }
    }

    override suspend fun readLoop(onDataReceived: suspend (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(1024)
        while (true) {
            val port = serialPort ?: break
            val bytesRead = withContext(Dispatchers.IO) {
                try {
                    port.read(buffer, 1000)
                } catch (e: IOException) {
                    -1
                }
            }
            if (bytesRead > 0) {
                onDataReceived(buffer, bytesRead)
            }
        }
        disconnect()
    }
}
