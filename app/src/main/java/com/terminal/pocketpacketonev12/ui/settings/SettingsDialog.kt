package com.terminal.pocketpacketonev12.ui.settings

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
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
import com.terminal.pocketpacketonev12.data.TncDataStore
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.service.TncForegroundService
import com.terminal.pocketpacketonev12.tnc.TncParameterStore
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
    onSave: (TncParameterStore) -> Unit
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
    var echo by remember { mutableStateOf(parameterStore.echo) }
    var beaconInterval by remember { mutableStateOf(parameterStore.beaconIntervalSec.toString()) }
    var beaconText by remember { mutableStateOf(parameterStore.beaconText) }

    // QtTermTCP / BPQ Monitor Preferences
    var monitor by remember { mutableStateOf(parameterStore.monitor) }
    var monitorTx by remember { mutableStateOf(parameterStore.monitorTx) }
    var monitorSupervisory by remember { mutableStateOf(parameterStore.monitorSupervisory) }
    var monitorOnlyUi by remember { mutableStateOf(parameterStore.monitorOnlyUi) }
    var monitorNodes by remember { mutableStateOf(parameterStore.monitorNodes) }
    var enableColor by remember { mutableStateOf(parameterStore.enableColor) }

    var showConnectionDialog by remember { mutableStateOf(false) }
    var showSoundModemDialog by remember { mutableStateOf(false) }
    var showExitWarning by remember { mutableStateOf(false) }

    if (showConnectionDialog) {
        ConnectionSettingsDialog(
            currentTransport = currentTransport,
            onTransportChanged = onTransportChanged,
            onDismiss = { showConnectionDialog = false }
        )
    }

    if (showSoundModemDialog) {
        SoundModemSettingsDialog(
            parameterStore = parameterStore,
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
                OutlinedButton(
                    onClick = { showConnectionDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Configure Hardware Connections (USB/BT/TCP)")
                }

                Spacer(modifier = Modifier.height(6.dp))

                OutlinedButton(
                    onClick = { showSoundModemDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Configure SoundModem & VARA FM Audio")
                }

                Spacer(modifier = Modifier.height(12.dp))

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
                    recommended = "7 seconds for VHF packet links to prevent premature collision retransmissions."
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
                    description = "N2 Maximum Retries: Total number of retransmissions before declaring link failure.",
                    recommended = "10 retries default for TNC2 and NetROM nodes."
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
                    description = "Transmitter PTT key-up stabilization delay (in 10ms increments) before audio data begins.",
                    recommended = "30 (300ms) for mechanical relays / tube radios, 10..20 (100-200ms) for solid state radios."
                ) {
                    OutlinedTextField(
                        value = txDelay,
                        onValueChange = { txDelay = it },
                        label = { Text("TXDELAY (Key-up Delay x10ms)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }

                SettingHelpRow(
                    title = "PERSIST",
                    description = "CSMA P-persistence probability threshold (0..255) for random channel access backoff.",
                    recommended = "63 (25% probability) default for shared 1200bd packet channels."
                ) {
                    OutlinedTextField(
                        value = persist,
                        onValueChange = { persist = it },
                        label = { Text("PERSIST (P-Persistence 0-255)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }

                SettingHelpRow(
                    title = "SLOTTIME",
                    description = "CSMA Slot Time (in 10ms increments): Time interval between channel availability checks.",
                    recommended = "10 (100ms) default for TNC2 and Kantronics hardware."
                ) {
                    OutlinedTextField(
                        value = slotTime,
                        onValueChange = { slotTime = it },
                        label = { Text("SLOTTIME (Slot Time x10ms)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }

                SettingHelpRow(
                    title = "Beacon",
                    description = "Configures periodic unnumbered UI beacon broadcast transmissions over the air.",
                    recommended = "EVERY 300 seconds (5 minutes) for APRS / mobile status reporting; 0 to disable."
                ) {
                    Column {
                        OutlinedTextField(
                            value = beaconInterval,
                            onValueChange = { beaconInterval = it },
                            label = { Text("Beacon Interval (Seconds, 0=Off)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = beaconText,
                            onValueChange = { beaconText = it },
                            label = { Text("Beacon Text") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingHelpRow(
                    title = "Command Echo",
                    description = "Displays typed command text locally in the terminal window.",
                    recommended = "ON for local terminal visibility."
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Command Echo", modifier = Modifier.weight(1f))
                        Switch(checked = echo, onCheckedChange = { echo = it })
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Monitor Preferences:", fontSize = 14.sp)

                SettingHelpRow(
                    title = "Global Monitor",
                    description = "Enables over-the-air packet monitor logging in the main terminal window.",
                    recommended = "ON for full packet traffic visibility."
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enable Global Monitor", modifier = Modifier.weight(1f))
                        Switch(checked = monitor, onCheckedChange = { monitor = it })
                    }
                }

                SettingHelpRow(
                    title = "Monitor TX",
                    description = "Monitors and displays packets transmitted by your local station in red font.",
                    recommended = "ON to view outbound transmissions."
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Monitor TX (Transmitted Frames)", modifier = Modifier.weight(1f))
                        Switch(checked = monitorTx, onCheckedChange = { monitorTx = it })
                    }
                }

                SettingHelpRow(
                    title = "Monitor Supervisory",
                    description = "Includes supervisory RR (Receive Ready) and REJ (Reject) control frames in monitor logging.",
                    recommended = "ON for deep protocol debugging, OFF for clean chat view."
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Monitor Supervisory Frames (RR, REJ)", modifier = Modifier.weight(1f))
                        Switch(checked = monitorSupervisory, onCheckedChange = { monitorSupervisory = it })
                    }
                }

                SettingHelpRow(
                    title = "Only Monitor UI",
                    description = "Filters monitor output to display only Unnumbered Information (UI) beacon frames.",
                    recommended = "OFF for full connected QSO visibility, ON for APRS beacon listening."
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Only Monitor UI Frames", modifier = Modifier.weight(1f))
                        Switch(checked = monitorOnlyUi, onCheckedChange = { monitorOnlyUi = it })
                    }
                }

                SettingHelpRow(
                    title = "Monitor NODES",
                    description = "Monitors periodic NetROM NODES network routing broadcast frames.",
                    recommended = "OFF to prevent screen clutter from background node broadcasts."
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Monitor NODES Broadcasts", modifier = Modifier.weight(1f))
                        Switch(checked = monitorNodes, onCheckedChange = { monitorNodes = it })
                    }
                }

                SettingHelpRow(
                    title = "Font Colour",
                    description = "Toggles color-coded terminal text formatting (Red for TX, Green for RX).",
                    recommended = "ON for clear visual separation between sent and received messages."
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enable Font Colour (Red TX / Green RX)", modifier = Modifier.weight(1f))
                        Switch(checked = enableColor, onCheckedChange = { enableColor = it })
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Exit App Button
                Button(
                    onClick = {
                        if (isConnected) {
                            showExitWarning = true
                        } else {
                            CoroutineScope(Dispatchers.IO).launch {
                                currentTransport?.disconnect()
                            }
                            TncForegroundService.stopService(context)
                            (context as? Activity)?.finishAffinity()
                            exitProcess(0)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) {
                    Text("Exit App & Disconnect Bluetooth", color = Color.White)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    try {
                        parameterStore.myCall = Ax25Callsign.parse(callsign)
                        parameterStore.myAlias = alias.uppercase()
                        parameterStore.paclen = paclen.toIntOrNull() ?: parameterStore.paclen
                        parameterStore.maxFrame = maxFrame.toIntOrNull() ?: parameterStore.maxFrame
                        parameterStore.frack = frack.toIntOrNull() ?: parameterStore.frack
                        parameterStore.retry = retry.toIntOrNull() ?: parameterStore.retry
                        parameterStore.txDelay = txDelay.toIntOrNull() ?: parameterStore.txDelay
                        parameterStore.persist = persist.toIntOrNull() ?: parameterStore.persist
                        parameterStore.slotTime = slotTime.toIntOrNull() ?: parameterStore.slotTime
                        parameterStore.echo = echo
                        parameterStore.beaconIntervalSec = beaconInterval.toIntOrNull() ?: 0
                        parameterStore.beaconText = beaconText

                        parameterStore.monitor = monitor
                        parameterStore.monitorTx = monitorTx
                        parameterStore.monitorSupervisory = monitorSupervisory
                        parameterStore.monitorOnlyUi = monitorOnlyUi
                        parameterStore.monitorNodes = monitorNodes
                        parameterStore.enableColor = enableColor

                        parameterStore.notifyChanged()

                        CoroutineScope(Dispatchers.IO).launch {
                            TncDataStore(context).saveParameters(parameterStore)
                        }

                        onSave(parameterStore)
                    } catch (_: Exception) {
                    }
                    onDismiss()
                }
            ) {
                Text("Save Settings & Parameters")
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SettingHelpRow(
    title: String,
    description: String,
    recommended: String,
    content: @Composable () -> Unit
) {
    var showHelpDialog by remember { mutableStateOf(false) }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            title = { Text("Parameter Help: $title") },
            text = {
                Column {
                    Text(text = "What it does:", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF00E5FF))
                    Text(text = description, fontSize = 13.sp, color = Color.White)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(text = "Recommended Settings:", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFFFF6D00))
                    Text(text = recommended, fontSize = 13.sp, color = Color.LightGray)
                }
            },
            confirmButton = {
                Button(onClick = { showHelpDialog = false }) {
                    Text("Back to Settings")
                }
            }
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) {
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
        IconButton(
            onClick = { showHelpDialog = true },
            modifier = Modifier.padding(start = 4.dp).size(36.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(Color(0xFF162235), shape = CircleShape)
                    .border(1.dp, Color(0xFF00E5FF), shape = CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("?", color = Color(0xFF00E5FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
