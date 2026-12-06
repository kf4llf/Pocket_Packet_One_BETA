package com.terminal.pocketpacketonev12.ui.settings

import android.app.Activity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.service.TncForegroundService
import com.terminal.pocketpacketonev12.tnc.TncParameterStore
import com.terminal.pocketpacketonev12.transport.QtTermTcpTransport
import com.terminal.pocketpacketonev12.transport.TncTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.system.exitProcess

@Composable
fun SettingsDialog(
    parameterStore: TncParameterStore,
    currentTransport: TncTransport?,
    isConnected: Boolean = false,
    onTransportChanged: (TncTransport) -> Unit,
    onDismiss: () -> Unit,
    onSave: (TncParameterStore) -> Unit,
) {
    val context = LocalContext.current
    var callsign by remember { mutableStateOf(parameterStore.myCall.formatted) }
    var alias by remember { mutableStateOf(parameterStore.myAlias) }
    var paclen by remember { mutableStateOf(parameterStore.paclen.toString()) }
    var maxFrame by remember { mutableStateOf(parameterStore.maxFrame.toString()) }
    var frack by remember { mutableStateOf(parameterStore.frack.toString()) }
    var retry by remember { mutableStateOf(parameterStore.retry.toString()) }
    var txDelay by remember { mutableStateOf(parameterStore.txDelay.toString()) }
    var persist by remember { mutableStateOf(parameterStore.persist.toString()) }
    var slotTime by remember { mutableStateOf(parameterStore.slotTime.toString()) }

    var monitor by remember { mutableStateOf(parameterStore.monitor) }
    var monitorTx by remember { mutableStateOf(parameterStore.monitorTx) }
    var monitorSupervisory by remember { mutableStateOf(parameterStore.monitorSupervisory) }
    var monitorNodes by remember { mutableStateOf(parameterStore.monitorNodes) }

    var showConnectionDialog by remember { mutableStateOf(false) }
    var showSoundModemDialog by remember { mutableStateOf(false) }
    var showExitWarning by remember { mutableStateOf(false) }

    val isQtTerm = currentTransport is QtTermTcpTransport

    if (showConnectionDialog) {
        ConnectionSettingsDialog(
            currentTransport = currentTransport,
            isConnected = isConnected,
            onTransportChanged = onTransportChanged,
            onDismiss = { showConnectionDialog = false }
        )
    }

    if (showSoundModemDialog) {
        SoundModemSettingsDialog(
            isConnected = isConnected,
            onDismiss = { showSoundModemDialog = false },
            onSave = { _, _, _, _, _ -> }
        )
    }

    if (showExitWarning) {
        AlertDialog(
            onDismissRequest = { showExitWarning = false },
            title = { Text("Active Session Warning") },
            text = { Text("You are currently connected in an active AX.25 QSO session. Please disconnect cleanly before exiting the app.") },
            confirmButton = {
                Button(
                    onClick = {
                        showExitWarning = false
                        CoroutineScope(Dispatchers.IO).launch {
                            currentTransport?.disconnect()
                        }
                        TncForegroundService.stopService(context)
                        (context as? Activity)?.finishAffinity()
                        exitProcess(0)
                    }
                ) {
                    Text("Disconnect & Exit")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showExitWarning = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("TNC2 Parameters & Hardware Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
            ) {
                // Active Connection Profile Banner
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1520)),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "ACTIVE ISOLATED ENGINE MODE",
                            color = Color(0xFF00E5FF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isQtTerm) "QTTerm TCP / BPQ Host Mode (Direct Pass-Through)" else "TNC2 KISS Mode (Software AX.25 Engine)",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showConnectionDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Configure Hardware Connections (USB/BT/TCP/QTTerm)")
                }

                Spacer(modifier = Modifier.height(6.dp))

                OutlinedButton(
                    onClick = { showSoundModemDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Configure SoundModem & VARA FM Audio")
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (isQtTerm) {
                    Text(
                        text = "Note: In QTTerm TCP Mode, BPQ Node handles AX.25 link parameters on the host server. Local TNC2 parameters (PACLEN, MAXFRAME, FRACK) are safely bypassed.",
                        fontSize = 12.sp,
                        color = Color.Gray,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                SettingHelpRow(
                    title = "MYCALL",
                    description = "Your station callsign and SSID. Identifies your station on all transmitted AX.25 packets.",
                    recommended = "Your FCC callsign with SSID 0..15 (e.g. W1AW or W1AW-1)."
                ) {
                    OutlinedTextField(
                        value = callsign,
                        onValueChange = { callsign = it },
                        label = { Text("MYCALL (Station Callsign)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }

                SettingHelpRow(
                    title = "MYALIAS",
                    description = "Digipeater alias that allows your TNC to repeat packets for nearby stations.",
                    recommended = "WIDE1-1 for terrestrial digipeating or TEMP-1 for portable nodes."
                ) {
                    OutlinedTextField(
                        value = alias,
                        onValueChange = { alias = it },
                        label = { Text("MYALIAS (Digipeater Alias)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Packet Monitor Options", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))

                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable Global Packet Monitor", modifier = Modifier.weight(1f), fontSize = 13.sp)
                    Switch(checked = monitor, onCheckedChange = { monitor = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Monitor Transmitted Frames (TX)", modifier = Modifier.weight(1f), fontSize = 13.sp)
                    Switch(checked = monitorTx, onCheckedChange = { monitorTx = it }, enabled = monitor)
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Monitor Supervisory Frames (RR/REJ)", modifier = Modifier.weight(1f), fontSize = 13.sp)
                    Switch(checked = monitorSupervisory, onCheckedChange = { monitorSupervisory = it }, enabled = monitor)
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Monitor NETROM NODES Broadcasts", modifier = Modifier.weight(1f), fontSize = 13.sp)
                    Switch(checked = monitorNodes, onCheckedChange = { monitorNodes = it }, enabled = monitor)
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (!isQtTerm) {
                    SettingHelpRow(
                        title = "PACLEN",
                        description = "Maximum packet payload size (in bytes) before chunking transmitted text into multiple frames.",
                        recommended = "128 bytes for 1200bd VHF, 256 bytes for 9600bd UHF / Vara FM."
                    ) {
                        OutlinedTextField(
                            value = paclen,
                            onValueChange = { paclen = it },
                            label = { Text("PACLEN (Packet Payload Length)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }

                    SettingHelpRow(
                        title = "MAXFRAME",
                        description = "Sliding window size k: Maximum unacknowledged frames in flight simultaneously before waiting for ACK.",
                        recommended = "1..4 frames for 1200bd (Mod-8), 7 frames for 9600bd / AX.25 v2.2 (Mod-128)."
                    ) {
                        OutlinedTextField(
                            value = maxFrame,
                            onValueChange = { maxFrame = it },
                            label = { Text("MAXFRAME (Window Size k)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }

                    SettingHelpRow(
                        title = "FRACK",
                        description = "T1 Acknowledgement Timer (in seconds). Time waited for frame ACK before triggering retransmission.",
                        recommended = "7..15 seconds for VHF packet links to prevent premature collision retransmissions."
                    ) {
                        OutlinedTextField(
                            value = frack,
                            onValueChange = { frack = it },
                            label = { Text("FRACK (T1 ACK Timer Sec)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }

                    SettingHelpRow(
                        title = "RETRY",
                        description = "N2 Retry limit: Number of retries before link failure timeout.",
                        recommended = "10 retries for standard amateur packet links."
                    ) {
                        OutlinedTextField(
                            value = retry,
                            onValueChange = { retry = it },
                            label = { Text("RETRY (N2 Max Retries)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }

                    SettingHelpRow(
                        title = "TXDELAY",
                        description = "Transmitter key-up delay (in 10ms steps) before transmitting data tones.",
                        recommended = "30 = 300ms for standard VHF analog transceivers."
                    ) {
                        OutlinedTextField(
                            value = txDelay,
                            onValueChange = { txDelay = it },
                            label = { Text("TXDELAY (Transmitter Keyup Delay)") },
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
                    try {
                        parameterStore.myCall = Ax25Callsign.parse(callsign)
                    } catch (_: Exception) {}
                    parameterStore.myAlias = alias
                    parameterStore.monitor = monitor
                    parameterStore.monitorTx = monitorTx
                    parameterStore.monitorSupervisory = monitorSupervisory
                    parameterStore.monitorNodes = monitorNodes
                    parameterStore.paclen = paclen.toIntOrNull() ?: 128
                    parameterStore.maxFrame = maxFrame.toIntOrNull() ?: 1
                    parameterStore.frack = frack.toIntOrNull() ?: 7
                    parameterStore.retry = retry.toIntOrNull() ?: 10
                    parameterStore.txDelay = txDelay.toIntOrNull() ?: 30
                    parameterStore.persist = persist.toIntOrNull() ?: 63
                    parameterStore.slotTime = slotTime.toIntOrNull() ?: 10

                    onSave(parameterStore)
                }
            ) {
                Text("Save Settings")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SettingHelpRow(
    title: String = "",
    description: String,
    recommended: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (title.isNotEmpty()) {
            Text(text = title, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 12.sp)
        }
        content()
        Text(text = description, fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
        Text(text = "Recommended: $recommended", fontSize = 11.sp, color = Color(0xFF00E5FF), modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
    }
}
