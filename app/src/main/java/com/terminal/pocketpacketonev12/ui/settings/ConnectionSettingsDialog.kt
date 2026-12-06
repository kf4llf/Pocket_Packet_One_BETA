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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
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
    isConnected: Boolean = false,
    onTransportChanged: (TncTransport) -> Unit,
    onDismiss: () -> Unit,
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
    var showDisconnectWarning by remember { mutableStateOf(false) }
    var pendingApplyTransport by remember { mutableStateOf<TncTransport?>(null) }

    val currentTransportState = currentTransport?.state?.collectAsState()?.value
    val isTransportConnected = currentTransportState == TransportState.CONNECTED
    val isTransportActive = currentTransport != null

    var hasBluetoothPermission by remember {
        mutableStateOf(
            (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) ||
                    (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)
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

    // Load persisted connection settings on startup and pre-select last known profile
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

            if (config.btAddress.isNotBlank()) {
                @Suppress("DEPRECATION")
                val btAdapter = BluetoothAdapter.getDefaultAdapter()
                if (btAdapter != null && hasBluetoothPermission) {
                    try {
                        @SuppressLint("MissingPermission")
                        val bonded = btAdapter.bondedDevices
                        val matched = bonded?.find { it.address == config.btAddress }
                        if (matched != null) {
                            selectedBluetoothDevice = matched
                        }
                    } catch (_: SecurityException) {
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasBluetoothPermission = isGranted
    }

    @Suppress("DEPRECATION")
    val bluetoothAdapter = remember { BluetoothAdapter.getDefaultAdapter() }

    @SuppressLint("MissingPermission")
    fun loadPairedDevices() {
        if (bluetoothAdapter != null && hasBluetoothPermission) {
            try {
                val bonded = bluetoothAdapter.bondedDevices
                if (bonded != null) {
                    pairedDevices = bonded.toList()
                    CoroutineScope(Dispatchers.Main).launch {
                        if (selectedBluetoothDevice == null && pairedDevices.isNotEmpty()) {
                            selectedBluetoothDevice = pairedDevices.first()
                        }
                    }
                }
            } catch (_: SecurityException) {
            }
        }
    }

    LaunchedEffect(hasBluetoothPermission) {
        if (hasBluetoothPermission) {
            loadPairedDevices()
        }
    }

    fun applyNewTransport(targetTransport: TncTransport?) {
        val connTypeStr = selectedType.name
        @SuppressLint("MissingPermission")
        val btAddress = selectedBluetoothDevice?.address ?: ""
        @SuppressLint("MissingPermission")
        val btDeviceName = selectedBluetoothDevice?.name ?: ""

        CoroutineScope(Dispatchers.IO).launch {
            dataStore.saveConnectionConfig(
                type = connTypeStr,
                baud = usbBaud,
                btAddr = btAddress,
                btName = btDeviceName,
                host = tcpHost,
                port = tcpPort,
                qttermHost = qttermHost,
                qttermPort = qttermPort,
                qttermUser = qttermUser,
                qttermPass = qttermPass,
                useKiss = useKissMode
            )
        }

        if (targetTransport != null) {
            CoroutineScope(Dispatchers.IO).launch {
                currentTransport?.disconnect()
                val success = targetTransport.connect()
                if (success) {
                    withContext(Dispatchers.Main) {
                        onTransportChanged(targetTransport)
                    }
                }
            }
        } else {
            CoroutineScope(Dispatchers.IO).launch {
                currentTransport?.disconnect()
            }
        }
        onDismiss()
    }

    if (showDisconnectWarning) {
        AlertDialog(
            onDismissRequest = { showDisconnectWarning = false },
            title = { Text("Active Session Disconnect Warning") },
            text = {
                Text(
                    if (isConnected) {
                        "You are currently connected in an active station QSO session. Are you sure you want to disconnect your active hardware transport to change modes?"
                    } else {
                        "An active hardware transport connection is currently open. Are you sure you want to disconnect and switch transport profiles?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectWarning = false
                        applyNewTransport(pendingApplyTransport)
                    }
                ) {
                    Text("Disconnect & Switch Mode")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDisconnectWarning = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hardware Connection Profile") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
            ) {
                // Card with Disconnect button is ALWAYS VISIBLE whenever a transport profile is attached or active
                if (isTransportActive) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162235)),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = if (isTransportConnected) "ACTIVE TRANSPORT CONNECTED" else "TRANSPORT ATTACHED",
                                color = if (isTransportConnected) Color(0xFF00FF66) else Color.Yellow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = currentTransport.connectionDetails.collectAsState().value,
                                color = Color.White,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = {
                                    pendingApplyTransport = null
                                    showDisconnectWarning = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red)
                            ) {
                                Text("Disconnect Active Hardware Transport")
                            }
                        }
                    }
                }

                // Connection Mode Selector
                Text("Select Hardware Interface Type", fontSize = 12.sp, color = Color(0xFF00E5FF))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = selectedType == ConnectionType.USB_OTG,
                        onClick = { selectedType = ConnectionType.USB_OTG }
                    )
                    Text("USB OTG Hardware TNC (FTDI, Prolific, CH340)")
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = selectedType == ConnectionType.BLUETOOTH,
                        onClick = {
                            selectedType = ConnectionType.BLUETOOTH
                            if (!hasBluetoothPermission && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                            } else {
                                loadPairedDevices()
                            }
                        }
                    )
                    Text("Bluetooth Classic SPP (Mobilinkd, TNC-X)")
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = selectedType == ConnectionType.TCP_IP,
                        onClick = { selectedType = ConnectionType.TCP_IP }
                    )
                    Text("TCP KISS Network Socket (Dire Wolf, LinBPQ)")
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = selectedType == ConnectionType.SOUNDMODEM_AUDIO,
                        onClick = {
                            selectedType = ConnectionType.SOUNDMODEM_AUDIO
                            if (!hasAudioPermission) {
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    )
                    Text("Software SoundModem Audio (Internal / USB Audio)")
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = selectedType == ConnectionType.QTTERM,
                        onClick = {
                            selectedType = ConnectionType.QTTERM
                            useKissMode = false // QTTerm uses direct BPQ host stream (Dumb Terminal mode)
                        }
                    )
                    Text("QTTerm TCP / BPQ Host Direct Stream")
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Engine Isolation Mode Switch (TNC2 KISS vs Direct Pass-Through)
                if (selectedType != ConnectionType.QTTERM) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1520)),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (useKissMode) "TNC2 KISS Mode Enabled" else "Dumb Terminal / Pass-Through Mode",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (useKissMode) Color(0xFF00E5FF) else Color.Yellow
                                )
                                Text(
                                    text = if (useKissMode) "Software AX.25 engine handles link framing and state" else "Raw ASCII text streamed directly to transport",
                                    fontSize = 11.sp,
                                    color = Color.Gray
                                )
                            }
                            Switch(
                                checked = useKissMode,
                                onCheckedChange = { useKissMode = it }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Dynamic Profile Settings Fields
                when (selectedType) {
                    ConnectionType.USB_OTG -> {
                        Text("USB Serial Settings", fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = usbBaud,
                            onValueChange = { usbBaud = it },
                            label = { Text("Baud Rate (Default: 9600)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }

                    ConnectionType.BLUETOOTH -> {
                        Text("Bluetooth SPP Device Pairings", fontWeight = FontWeight.Bold)
                        if (!hasBluetoothPermission) {
                            Text("Bluetooth permission required to scan paired TNC devices.", color = Color.Red, fontSize = 12.sp)
                            Button(
                                onClick = {
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                        permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            ) {
                                Text("Grant Bluetooth Permission")
                            }
                        } else if (pairedDevices.isEmpty()) {
                            Text("No paired Bluetooth SPP devices found. Please pair your TNC in Android Bluetooth Settings first.", fontSize = 12.sp, color = Color.Gray)
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                    } catch (_: Exception) {}
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            ) {
                                Text("Open Android Bluetooth Settings")
                            }
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp)) {
                                items(pairedDevices) { device ->
                                    val isSelected = device.address == selectedBluetoothDevice?.address
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedBluetoothDevice = device }
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { selectedBluetoothDevice = device }
                                        )
                                        Column(modifier = Modifier.padding(start = 4.dp)) {
                                            @SuppressLint("MissingPermission")
                                            val devName = device.name ?: "Unknown TNC Device"
                                            Text(devName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text(device.address, fontSize = 11.sp, color = Color.Gray)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ConnectionType.TCP_IP -> {
                        Text("TCP KISS Network Settings", fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = tcpHost,
                            onValueChange = { tcpHost = it },
                            label = { Text("Server IP / Hostname (e.g. 127.0.0.1)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = tcpPort,
                            onValueChange = { tcpPort = it },
                            label = { Text("TCP KISS Port (Default: 8001 / Dire Wolf)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }

                    ConnectionType.SOUNDMODEM_AUDIO -> {
                        Text("Software SoundModem Settings", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (hasAudioPermission) "Microphone permission GRANTED. SoundModem is ready for AFSK audio modulation." else "RECORD_AUDIO permission REQUIRED for AFSK demodulation.",
                            fontSize = 12.sp,
                            color = if (hasAudioPermission) Color(0xFF00FF66) else Color.Red
                        )
                    }

                    ConnectionType.QTTERM -> {
                        Text("QTTerm TCP / BPQ Host Direct Settings", fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = qttermHost,
                            onValueChange = { qttermHost = it },
                            label = { Text("BPQ Host IP / Address (e.g. 10.0.2.2)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = qttermPort,
                            onValueChange = { qttermPort = it },
                            label = { Text("BPQ Telnet / Host Port (Default: 8010)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = qttermUser,
                            onValueChange = { qttermUser = it },
                            label = { Text("BPQ Username / Callsign") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = qttermPass,
                            onValueChange = { qttermPass = it },
                            label = { Text("BPQ Password (Optional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val baudInt = usbBaud.toIntOrNull() ?: 9600
                    val portInt = tcpPort.toIntOrNull() ?: 8001
                    val qtPortInt = qttermPort.toIntOrNull() ?: 8010

                    val newTransport: TncTransport? = when (selectedType) {
                        ConnectionType.USB_OTG -> UsbOtgTransport(context, baudRate = baudInt)
                        ConnectionType.BLUETOOTH -> {
                            selectedBluetoothDevice?.let { dev -> BluetoothTransport(dev) }
                        }
                        ConnectionType.TCP_IP -> TcpIpTransport(tcpHost, portInt)
                        ConnectionType.SOUNDMODEM_AUDIO -> SoundModemAudioTransport(context)
                        ConnectionType.QTTERM -> QtTermTcpTransport(qttermHost, qtPortInt, qttermUser, qttermPass)
                    }

                    if (isConnected || isTransportConnected) {
                        pendingApplyTransport = newTransport
                        showDisconnectWarning = true
                    } else {
                        applyNewTransport(newTransport)
                    }
                }
            ) {
                Text("Connect & Apply Profile")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
