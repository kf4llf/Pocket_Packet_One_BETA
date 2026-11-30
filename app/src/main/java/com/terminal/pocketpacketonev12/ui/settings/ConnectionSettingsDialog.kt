package com.terminal.pocketpacketonev12.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.terminal.pocketpacketonev12.data.TncDataStore
import com.terminal.pocketpacketonev12.transport.BluetoothTransport
import com.terminal.pocketpacketonev12.transport.QtTermTcpTransport
import com.terminal.pocketpacketonev12.transport.SoundModemAudioTransport
import com.terminal.pocketpacketonev12.transport.TcpIpTransport
import com.terminal.pocketpacketonev12.transport.TncTransport
import com.terminal.pocketpacketonev12.transport.TransportState
import com.terminal.pocketpacketonev12.transport.UsbOtgTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ConnectionType {
    USB_OTG,
    BLUETOOTH,
    TCP_IP,
    SOUNDMODEM_AUDIO,
    QTTERM
}

@Composable
fun ConnectionSettingsDialog(
    currentTransport: TncTransport?,
    onTransportChanged: (TncTransport) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dataStore = remember { TncDataStore(context) }

    var selectedType by remember { mutableStateOf(ConnectionType.USB_OTG) }
    var tcpHost by remember { mutableStateOf("127.0.0.1") }
    var tcpPort by remember { mutableStateOf("8000") }
    var usbBaud by remember { mutableStateOf("9600") }
    var useKissMode by remember { mutableStateOf(true) }

    // QTTerm parameters
    var qttermHost by remember { mutableStateOf("127.0.0.1") }
    var qttermPort by remember { mutableStateOf("8010") }
    var qttermUser by remember { mutableStateOf("") }
    var qttermPass by remember { mutableStateOf("") }

    var pairedDevices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var selectedBluetoothDevice by remember { mutableStateOf<BluetoothDevice?>(null) }
    var hasBluetoothPermission by remember {
        mutableStateOf(
            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        )
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasAudioPermission = isGranted
    }

    // Load persisted connection settings on startup
    LaunchedEffect(Unit) {
        try {
            val config = dataStore.connectionConfigFlow.first()
            selectedType = when (config.connectionType) {
                "BLUETOOTH" -> ConnectionType.BLUETOOTH
                "TCP_IP" -> ConnectionType.TCP_IP
                "SOUNDMODEM_AUDIO" -> ConnectionType.SOUNDMODEM_AUDIO
                "QTTERM" -> ConnectionType.QTTERM
                else -> ConnectionType.USB_OTG
            }
            usbBaud = config.usbBaud
            tcpHost = config.tcpHost
            tcpPort = config.tcpPort
            qttermHost = config.qttermHost
            qttermPort = config.qttermPort
            qttermUser = config.qttermUser
            qttermPass = config.qttermPass
            useKissMode = config.useKissMode
        } catch (_: Exception) {
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasBluetoothPermission = isGranted
    }

    val bluetoothAdapter = remember { BluetoothAdapter.getDefaultAdapter() }

    @SuppressLint("MissingPermission")
    fun loadPairedDevices() {
        if (bluetoothAdapter != null && hasBluetoothPermission) {
            try {
                val bonded = bluetoothAdapter.bondedDevices
                if (bonded != null) {
                    pairedDevices = bonded.toList()
                    CoroutineScope(Dispatchers.Main).launch {
                        val config = dataStore.connectionConfigFlow.first()
                        if (config.btAddress.isNotBlank()) {
                            selectedBluetoothDevice = pairedDevices.find { it.address == config.btAddress }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(selectedType, hasBluetoothPermission) {
        if (selectedType == ConnectionType.BLUETOOTH) {
            if (!hasBluetoothPermission && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                loadPairedDevices()
            }
        }
    }

    val transportState = currentTransport?.state?.collectAsState(initial = TransportState.DISCONNECTED)?.value ?: TransportState.DISCONNECTED

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("TNC Device Connection Menu") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
            ) {
                Text("Select connection method to attach your TNC hardware:")
                Spacer(modifier = Modifier.height(8.dp))

                ConnectionRadioRow(
                    selected = selectedType == ConnectionType.USB_OTG,
                    onClick = { selectedType = ConnectionType.USB_OTG },
                    label = "USB OTG Serial (FTDI, CP210x, CH340)"
                )
                ConnectionRadioRow(
                    selected = selectedType == ConnectionType.BLUETOOTH,
                    onClick = { selectedType = ConnectionType.BLUETOOTH },
                    label = "Bluetooth Classic (SPP TNC / Mobilinkd)"
                )
                ConnectionRadioRow(
                    selected = selectedType == ConnectionType.TCP_IP,
                    onClick = { selectedType = ConnectionType.TCP_IP },
                    label = "TCP/IP KISS (Dire Wolf / Network TNC)"
                )
                ConnectionRadioRow(
                    selected = selectedType == ConnectionType.SOUNDMODEM_AUDIO,
                    onClick = {
                        selectedType = ConnectionType.SOUNDMODEM_AUDIO
                        if (!hasAudioPermission) {
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    label = "SoundModem Audio (Internal Mic / Speaker / Line-In)"
                )
                ConnectionRadioRow(
                    selected = selectedType == ConnectionType.QTTERM,
                    onClick = { selectedType = ConnectionType.QTTERM },
                    label = "QTTerm TCP (Host, Port, User & Password Auth)"
                )

                Spacer(modifier = Modifier.height(12.dp))

                // KISS Framing / TNC2 Emulator Mode switch for USB / Bluetooth / TCP
                if (selectedType == ConnectionType.USB_OTG || selectedType == ConnectionType.BLUETOOTH || selectedType == ConnectionType.TCP_IP) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Use KISS Framing Mode", fontSize = 14.sp)
                            Text(
                                text = if (useKissMode) "TNC2 Emulator Active (KISS protocol)" else "Dumb Terminal Mode (Raw ASCII pass-through)",
                                fontSize = 11.sp,
                                color = Color.Gray
                            )
                        }
                        Switch(checked = useKissMode, onCheckedChange = { useKissMode = it })
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                when (selectedType) {
                    ConnectionType.USB_OTG -> {
                        OutlinedTextField(
                            value = usbBaud,
                            onValueChange = { usbBaud = it },
                            label = { Text("Baud Rate (e.g. 9600, 19200, 38400)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                    ConnectionType.BLUETOOTH -> {
                        Text(
                            text = "Note: Bluetooth devices must be previously paired in Android System Settings to appear here.",
                            fontSize = 12.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        OutlinedButton(
                            onClick = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                } catch (_: Exception) {
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open Android Bluetooth Settings")
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Previously Paired Bluetooth TNCs (from host history):")

                        if (!hasBluetoothPermission && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            Button(
                                onClick = { permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            ) {
                                Text("Grant Bluetooth Permission")
                            }
                        } else if (pairedDevices.isEmpty()) {
                            Text("No previously paired Bluetooth devices found.", fontSize = 12.sp, modifier = Modifier.padding(4.dp))
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                            ) {
                                LazyColumn {
                                    items(pairedDevices) { device ->
                                        val isSelected = selectedBluetoothDevice?.address == device.address
                                        @SuppressLint("MissingPermission")
                                        val deviceName = try { device.name ?: "Unknown Device" } catch (_: SecurityException) { "Paired Device" }
                                        val deviceAddress = device.address ?: "Unknown Address"

                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 2.dp)
                                                .clickable { selectedBluetoothDevice = device },
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (isSelected) Color.DarkGray else Color.LightGray
                                            )
                                        ) {
                                            Text(
                                                text = "$deviceName\n$deviceAddress",
                                                modifier = Modifier.padding(8.dp),
                                                fontSize = 13.sp,
                                                color = if (isSelected) Color.White else Color.Black
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    ConnectionType.TCP_IP -> {
                        OutlinedTextField(
                            value = tcpHost,
                            onValueChange = { tcpHost = it },
                            label = { Text("Host IP / Address") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = tcpPort,
                            onValueChange = { tcpPort = it },
                            label = { Text("Port (e.g. 8000)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                    ConnectionType.SOUNDMODEM_AUDIO -> {
                        Text(
                            text = "SoundModem Audio Mode: Routes transmitted AX.25 packets as AFSK tones directly through the device external speaker and captures receive audio via the microphone.",
                            fontSize = 12.sp,
                            color = Color.DarkGray
                        )
                        if (!hasAudioPermission) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = { audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            ) {
                                Text("Grant Microphone Permission for SoundModem")
                            }
                        }
                    }
                    ConnectionType.QTTERM -> {
                        OutlinedTextField(
                            value = qttermHost,
                            onValueChange = { qttermHost = it },
                            label = { Text("BPQ / QTTerm Host IP / Address") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = qttermPort,
                            onValueChange = { qttermPort = it },
                            label = { Text("Port (e.g. 8010)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = qttermUser,
                            onValueChange = { qttermUser = it },
                            label = { Text("Username / Callsign") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = qttermPass,
                            onValueChange = { qttermPass = it },
                            label = { Text("Password (Optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Status: $transportState")

                if (transportState == TransportState.CONNECTED) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            CoroutineScope(Dispatchers.IO).launch {
                                currentTransport?.disconnect()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = Color.Red)
                    ) {
                        Text("Disconnect Active TNC / Bluetooth On Demand")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val typeStr = selectedType.name
                    val btAddr = selectedBluetoothDevice?.address ?: ""
                    @SuppressLint("MissingPermission")
                    val btName = try { selectedBluetoothDevice?.name ?: "" } catch (_: SecurityException) { "" }

                    CoroutineScope(Dispatchers.IO).launch {
                        dataStore.saveConnectionConfig(
                            type = typeStr,
                            baud = usbBaud,
                            btAddr = btAddr,
                            btName = btName,
                            host = tcpHost,
                            port = tcpPort,
                            qttermHost = qttermHost,
                            qttermPort = qttermPort,
                            qttermUser = qttermUser,
                            qttermPass = qttermPass,
                            useKiss = useKissMode
                        )

                        val newTransport: TncTransport = when (selectedType) {
                            ConnectionType.USB_OTG -> UsbOtgTransport(context, usbBaud.toIntOrNull() ?: 9600)
                            ConnectionType.BLUETOOTH -> {
                                if (selectedBluetoothDevice != null) {
                                    BluetoothTransport(selectedBluetoothDevice!!)
                                } else {
                                    TcpIpTransport(tcpHost, tcpPort.toIntOrNull() ?: 8000)
                                }
                            }
                            ConnectionType.TCP_IP -> TcpIpTransport(tcpHost, tcpPort.toIntOrNull() ?: 8000)
                            ConnectionType.SOUNDMODEM_AUDIO -> {
                                val soundConfig = dataStore.soundModemConfigFlow.first()
                                val isUsb = soundConfig.audioSource == "EXTERNAL_USB_AUDIO"
                                SoundModemAudioTransport(context, useUsbAudio = isUsb)
                            }
                            ConnectionType.QTTERM -> QtTermTcpTransport(
                                host = qttermHost,
                                port = qttermPort.toIntOrNull() ?: 8010,
                                user = qttermUser,
                                password = qttermPass
                            )
                        }

                        val success = newTransport.connect()
                        if (success) {
                            withContext(Dispatchers.Main) {
                                onTransportChanged(newTransport)
                            }
                        }
                    }
                    onDismiss()
                }
            ) {
                Text("Save & Connect")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    onDismiss()
                }
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ConnectionRadioRow(selected: Boolean, onClick: () -> Unit, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(text = label, modifier = Modifier.padding(start = 8.dp))
    }
}
