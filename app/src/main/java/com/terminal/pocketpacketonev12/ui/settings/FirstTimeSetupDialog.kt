package com.terminal.pocketpacketonev12.ui.settings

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminal.pocketpacketonev12.data.TncDataStore
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.tnc.TncParameterStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun FirstTimeSetupDialog(
    parameterStore: TncParameterStore,
    onComplete: (callsign: String, alias: String, connectionType: ConnectionType) -> Unit
) {
    val context = LocalContext.current
    var callsignInput by remember { mutableStateOf("") }
    var aliasInput by remember { mutableStateOf("WIDE1-1") }
    var is1200Preset by remember { mutableStateOf(true) }
    var selectedConnType by remember { mutableStateOf(ConnectionType.BLUETOOTH) }

    AlertDialog(
        onDismissRequest = {},
        title = { Text("Welcome to Pocket Packet 1") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
            ) {
                Text(
                    text = "Welcome! Please configure your station callsign, default protocol preset, and preferred TNC connection method to complete first-time setup:",
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = callsignInput,
                    onValueChange = { callsignInput = it },
                    label = { Text("Station Callsign (e.g. W1AW or W1AW-1)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = aliasInput,
                    onValueChange = { aliasInput = it },
                    label = { Text("Digipeater Alias (e.g., WIDE1-1)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text("Default Protocol Preset:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                SetupRadioButtonRow(
                    selected = is1200Preset,
                    onClick = { is1200Preset = true },
                    label = "1200 baud (AX.25 v2.0 / VHF FM Packet)"
                )
                SetupRadioButtonRow(
                    selected = !is1200Preset,
                    onClick = { is1200Preset = false },
                    label = "9600 baud (AX.25 v2.2 / UHF High-Speed)"
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text("First-Time Connection Preference:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                SetupRadioButtonRow(
                    selected = selectedConnType == ConnectionType.BLUETOOTH,
                    onClick = { selectedConnType = ConnectionType.BLUETOOTH },
                    label = "Bluetooth Classic (SPP / Mobilinkd / TNC3)"
                )
                SetupRadioButtonRow(
                    selected = selectedConnType == ConnectionType.USB_OTG,
                    onClick = { selectedConnType = ConnectionType.USB_OTG },
                    label = "USB OTG Serial (FTDI / CP210x / Hardware TNC)"
                )
                SetupRadioButtonRow(
                    selected = selectedConnType == ConnectionType.QTTERM,
                    onClick = { selectedConnType = ConnectionType.QTTERM },
                    label = "QTTerm TCP (BPQ Node / Telnet Gateway)"
                )
                SetupRadioButtonRow(
                    selected = selectedConnType == ConnectionType.TCP_IP,
                    onClick = { selectedConnType = ConnectionType.TCP_IP },
                    label = "TCP/IP KISS (Dire Wolf / Network TNC)"
                )
                SetupRadioButtonRow(
                    selected = selectedConnType == ConnectionType.SOUNDMODEM_AUDIO,
                    onClick = { selectedConnType = ConnectionType.SOUNDMODEM_AUDIO },
                    label = "SoundModem Audio (Mic / Speaker / Line-In)"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (callsignInput.isNotBlank() && callsignInput.trim().uppercase() != "N0CALL") {
                        try {
                            val cleanCall = callsignInput.trim().uppercase()
                            parameterStore.myCall = Ax25Callsign.parse(cleanCall)
                            parameterStore.myAlias = aliasInput.trim().uppercase()
                            if (is1200Preset) parameterStore.apply1200bdPreset() else parameterStore.apply9600bdPreset()
                            parameterStore.notifyChanged()

                            CoroutineScope(Dispatchers.IO).launch {
                                val store = TncDataStore(context)
                                store.saveParameters(parameterStore)
                                store.saveConnectionConfig(
                                    type = selectedConnType.name,
                                    baud = "9600",
                                    btAddr = "",
                                    btName = "",
                                    host = "127.0.0.1",
                                    port = "8000"
                                )
                            }

                            onComplete(cleanCall, aliasInput.trim(), selectedConnType)
                        } catch (_: Exception) {
                        }
                    }
                }
            ) {
                Text("Save & Complete Setup")
            }
        }
    )
}

@Composable
fun SetupRadioButtonRow(selected: Boolean, onClick: () -> Unit, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(text = label, modifier = Modifier.padding(start = 6.dp), fontSize = 13.sp)
    }
}
