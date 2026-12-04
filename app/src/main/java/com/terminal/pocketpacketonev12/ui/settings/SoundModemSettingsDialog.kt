package com.terminal.pocketpacketonev12.ui.settings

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.terminal.pocketpacketonev12.tnc.SoundModemCalibrationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class SoundModemMode {
    AFSK_1200,
    FSK_9600,
    VARA_FM_1200,
    VARA_FM_1200_WIDE,
    VARA_FM_9600,
    VARA_FM_19200,
    VARA_FM_25000
}

enum class AudioDeviceSource {
    INTERNAL_MIC_SPEAKER,
    EXTERNAL_USB_AUDIO
}

@Composable
fun SoundModemSettingsDialog(
    isConnected: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (mode: SoundModemMode, source: AudioDeviceSource, inputLevel: Float, outputLevel: Float, dcdSquelch: Float) -> Unit
) {
    val context = LocalContext.current
    val dataStore = remember { TncDataStore(context) }
    val calibrationHelper = remember { SoundModemCalibrationHelper() }

    var selectedMode by remember { mutableStateOf(SoundModemMode.AFSK_1200) }
    var audioSource by remember { mutableStateOf(AudioDeviceSource.INTERNAL_MIC_SPEAKER) }
    var inputLevel by remember { mutableFloatStateOf(0.75f) }
    var outputLevel by remember { mutableFloatStateOf(0.80f) }
    var dcdSquelch by remember { mutableFloatStateOf(0.30f) }
    var enableDcd by remember { mutableStateOf(true) }

    var varaCallsign by remember { mutableStateOf("") }
    var varaPasswordKey by remember { mutableStateOf("") }
    var showActiveLinkWarning by remember { mutableStateOf(false) }

    val isLicenseValid = varaCallsign.trim().isNotBlank() &&
            varaPasswordKey.trim().length >= 8 &&
            varaPasswordKey.uppercase().contains("VARA")

    val isTonePlaying by calibrationHelper.isTonePlaying.collectAsState()
    val liveInputLevel by calibrationHelper.inputLevelFlow.collectAsState()

    LaunchedEffect(Unit) {
        try {
            val config = dataStore.soundModemConfigFlow.first()
            selectedMode = try { SoundModemMode.valueOf(config.soundModemMode) } catch (_: Exception) { SoundModemMode.AFSK_1200 }
            audioSource = try { AudioDeviceSource.valueOf(config.audioSource) } catch (_: Exception) { AudioDeviceSource.INTERNAL_MIC_SPEAKER }
            inputLevel = config.inputLevel
            outputLevel = config.outputLevel
            dcdSquelch = config.dcdSquelch
            varaCallsign = config.varaCallsign
            varaPasswordKey = config.varaLicenseKey
        } catch (_: Exception) {
        }
    }

    DisposableEffect(Unit) {
        calibrationHelper.startInputLevelMeter()
        onDispose {
            calibrationHelper.stopTestTone()
            calibrationHelper.stopInputLevelMeter()
        }
    }

    if (showActiveLinkWarning) {
        AlertDialog(
            onDismissRequest = { showActiveLinkWarning = false },
            title = { Text("Active AX.25 Link Session") },
            text = { Text("You are currently connected in an active QSO session. Please disconnect the link before changing SoundModem or VARA FM settings.") },
            confirmButton = {
                Button(onClick = { showActiveLinkWarning = false }) {
                    Text("OK")
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("SoundModem & VARA FM Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
            ) {
                SettingHelpRow(
                    title = "Audio Interface Source",
                    description = "Select whether to use the internal Android phone speaker and mic, or an external USB soundcard (DigiRig Mobile, SignaLink USB, Master3).",
                    recommended = "INTERNAL_MIC_SPEAKER for acoustic phone coupling; EXTERNAL_USB_AUDIO for DigiRig / SignaLink USB."
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text("Audio Interface Source", fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = audioSource == AudioDeviceSource.INTERNAL_MIC_SPEAKER,
                                onClick = { audioSource = AudioDeviceSource.INTERNAL_MIC_SPEAKER }
                            )
                            Text("Internal Phone Speaker & Mic")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = audioSource == AudioDeviceSource.EXTERNAL_USB_AUDIO,
                                onClick = { audioSource = AudioDeviceSource.EXTERNAL_USB_AUDIO }
                            )
                            Text("External USB Audio (DigiRig / SignaLink)")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingHelpRow(
                    title = "Modem Protocol Preset",
                    description = "Select the digital modem speed and modulation preset for packet communication.",
                    recommended = "AFSK 1200 Baud for standard 2m VHF packet links; VARA FM for high-speed OFDM."
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text("Modem Protocol Mode", fontWeight = FontWeight.Bold)
                        SoundModemMode.entries.forEach { mode ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = selectedMode == mode,
                                    onClick = {
                                        if (isConnected) {
                                            showActiveLinkWarning = true
                                        } else {
                                            selectedMode = mode
                                        }
                                    }
                                )
                                Text(mode.name.replace("_", " "))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingHelpRow(
                    title = "Input Level Calibration (RX)",
                    description = "Adjust input audio gain. Monitor live RMS level meter to ensure signal stays within optimal green zone.",
                    recommended = "Set input gain so ambient background noise rests around 20-30%."
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text("RX Input Level: ${(inputLevel * 100).toInt()}%", fontWeight = FontWeight.Bold)
                        Slider(
                            value = inputLevel,
                            onValueChange = { inputLevel = it },
                            valueRange = 0f..1f
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Live RX Audio RMS Level Meter:", fontSize = 12.sp)
                        LinearProgressIndicator(
                            progress = { liveInputLevel },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = if (liveInputLevel > 0.85f) Color.Red else Color(0xFF00E5FF)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingHelpRow(
                    title = "Output Level Calibration (TX)",
                    description = "Adjust transmit audio drive level. Use Test Tone generator to set radio ALC or transmitter deviation.",
                    recommended = "Adjust until transmitter ALC meter just begins to register."
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text("TX Output Drive Level: ${(outputLevel * 100).toInt()}%", fontWeight = FontWeight.Bold)
                        Slider(
                            value = outputLevel,
                            onValueChange = { outputLevel = it },
                            valueRange = 0f..1f
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = {
                                if (isTonePlaying) {
                                    calibrationHelper.stopTestTone()
                                } else {
                                    val freq = if (selectedMode.name.contains("VARA")) 1500 else 1200
                                    calibrationHelper.startTestTone(freq)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isTonePlaying) "Stop Test Tone Generator" else "Start Calibration Test Tone (1200Hz)")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingHelpRow(
                    title = "DCD Squelch Threshold",
                    description = "Data Carrier Detect threshold. Prevents TNC from transmitting over an occupied channel.",
                    recommended = "0.30 (30%) threshold for clear VHF channels."
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("DCD Squelch Threshold: ${(dcdSquelch * 100).toInt()}%", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Switch(checked = enableDcd, onCheckedChange = { enableDcd = it })
                        }
                        Slider(
                            value = dcdSquelch,
                            onValueChange = { dcdSquelch = it },
                            valueRange = 0f..1f,
                            enabled = enableDcd
                        )
                    }
                }

                if (selectedMode.name.contains("VARA")) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("VARA FM Software License", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                    OutlinedTextField(
                        value = varaCallsign,
                        onValueChange = { varaCallsign = it },
                        label = { Text("Registered License Callsign") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = varaPasswordKey,
                        onValueChange = { varaPasswordKey = it },
                        label = { Text("Registration Key (e.g. VARA-XXXX-XXXX)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .border(1.dp, Color.White, CircleShape)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = if (isLicenseValid) "VARA License Status: Registered / Unlocked" else "VARA License Status: Unregistered (Speed Limited)",
                            fontSize = 11.sp,
                            color = if (isLicenseValid) Color(0xFF00FF66) else Color.Yellow
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val modeStr = selectedMode.name
                    val sourceStr = audioSource.name

                    CoroutineScope(Dispatchers.IO).launch {
                        dataStore.saveSoundModemConfig(
                            mode = modeStr,
                            source = sourceStr,
                            inputLevel = inputLevel,
                            outputLevel = outputLevel,
                            dcdSquelch = dcdSquelch,
                            varaCallsign = varaCallsign,
                            varaLicenseKey = varaPasswordKey
                        )
                    }

                    calibrationHelper.stopTestTone()
                    calibrationHelper.stopInputLevelMeter()
                    onSave(selectedMode, audioSource, inputLevel, outputLevel, dcdSquelch)
                    onDismiss()
                }
            ) {
                Text("Save Audio Configuration")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    calibrationHelper.stopTestTone()
                    calibrationHelper.stopInputLevelMeter()
                    onDismiss()
                }
            ) {
                Text("Cancel")
            }
        }
    )
}
