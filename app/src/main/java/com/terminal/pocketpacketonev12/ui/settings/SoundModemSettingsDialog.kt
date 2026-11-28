package com.terminal.pocketpacketonev12.ui.settings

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
import androidx.compose.material3.IconButton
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
import com.terminal.pocketpacketonev12.tnc.TncParameterStore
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
    parameterStore: TncParameterStore,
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
                    description = "Selects whether audio tones are routed through internal mic/speaker or external USB soundcard (SignaLink USB, DigiRig, Master3).",
                    recommended = "External USB Audio when using SignaLink or DigiRig; Internal Mic/Speaker for acoustic coupling."
                ) {
                    Column {
                        Text("Audio Input/Output Interface Source:", fontSize = 14.sp)
                        SoundModemRadioRow(
                            selected = audioSource == AudioDeviceSource.INTERNAL_MIC_SPEAKER,
                            onClick = {
                                if (isConnected) { showActiveLinkWarning = true } else { audioSource = AudioDeviceSource.INTERNAL_MIC_SPEAKER }
                            },
                            label = "Internal Device Microphone & Speaker"
                        )
                        SoundModemRadioRow(
                            selected = audioSource == AudioDeviceSource.EXTERNAL_USB_AUDIO,
                            onClick = {
                                if (isConnected) { showActiveLinkWarning = true } else { audioSource = AudioDeviceSource.EXTERNAL_USB_AUDIO }
                            },
                            label = "External USB SoundCard (SignaLink / DigiRig / Line-In)"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                SettingHelpRow(
                    title = "Modulation Mode",
                    description = "Selects the DSP modulation protocol: AFSK 1200 Bell 202 tones (Standard 2m FM packet) or VARA FM narrow/wideband adaptive OFDM.",
                    recommended = "AFSK 1200 baud for standard packet nodes, VARA FM 1200/9600 for high-speed Winlink/VARAFM gateways."
                ) {
                    Column {
                        Text("Modem & Modulation Mode (Dire Wolf / VARA FM):", fontSize = 14.sp)
                        SoundModemRadioRow(
                            selected = selectedMode == SoundModemMode.AFSK_1200,
                            onClick = { if (!isConnected) selectedMode = SoundModemMode.AFSK_1200 else showActiveLinkWarning = true },
                            label = "AFSK 1200 baud (Standard VHF FM / APRS)"
                        )
                        SoundModemRadioRow(
                            selected = selectedMode == SoundModemMode.FSK_9600,
                            onClick = { if (!isConnected) selectedMode = SoundModemMode.FSK_9600 else showActiveLinkWarning = true },
                            label = "FSK 9600 baud (High-Speed UHF Data)"
                        )
                        SoundModemRadioRow(
                            selected = selectedMode == SoundModemMode.VARA_FM_1200,
                            onClick = { if (!isConnected) selectedMode = SoundModemMode.VARA_FM_1200 else showActiveLinkWarning = true },
                            label = "VARA FM 1200 (Narrowband Adaptive Tone)"
                        )
                        SoundModemRadioRow(
                            selected = selectedMode == SoundModemMode.VARA_FM_1200_WIDE,
                            onClick = { if (!isConnected) selectedMode = SoundModemMode.VARA_FM_1200_WIDE else showActiveLinkWarning = true },
                            label = "VARA FM 1200 Wideband (Enhanced VHF Tone)"
                        )
                        SoundModemRadioRow(
                            selected = selectedMode == SoundModemMode.VARA_FM_9600,
                            onClick = { if (!isConnected) selectedMode = SoundModemMode.VARA_FM_9600 else showActiveLinkWarning = true },
                            label = "VARA FM 9600 (High-Speed Wideband VARA)"
                        )
                        SoundModemRadioRow(
                            selected = selectedMode == SoundModemMode.VARA_FM_19200,
                            onClick = { if (!isConnected) selectedMode = SoundModemMode.VARA_FM_19200 else showActiveLinkWarning = true },
                            label = "VARA FM 19200 (Requires VARA License)"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                SettingHelpRow(
                    title = "RX Input Level",
                    description = "Adjusts incoming audio gain for packet decoding. Green bar indicates live incoming volume.",
                    recommended = "Adjust gain until live incoming audio meter stays around 70%-85% on packet bursts without clipping."
                ) {
                    Column {
                        Text("RX Audio Input Level (Gain): ${(inputLevel * 100).toInt()}%", fontSize = 13.sp)
                        Slider(
                            value = inputLevel,
                            onValueChange = { inputLevel = it },
                            valueRange = 0f..1f
                        )
                        LinearProgressIndicator(
                            progress = { liveInputLevel },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = if (liveInputLevel > 0.9f) Color.Red else Color.Green
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                SettingHelpRow(
                    title = "TX Output Level",
                    description = "Adjusts transmitted AFSK audio tone volume sent to radio mic input for PTT modulation.",
                    recommended = "Set volume so radio transmitter achieves 3.0-3.5 kHz FM deviation without triggering radio ALC distortion."
                ) {
                    Column {
                        Text("TX Audio Output Volume: ${(outputLevel * 100).toInt()}%", fontSize = 13.sp)
                        Slider(
                            value = outputLevel,
                            onValueChange = { outputLevel = it },
                            valueRange = 0f..1f
                        )
                        OutlinedButton(
                            onClick = {
                                if (isTonePlaying) {
                                    calibrationHelper.stopTestTone()
                                } else {
                                    calibrationHelper.startTestTone(1200)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isTonePlaying) "Stop 1200Hz Calibration Tone" else "Play 1200Hz TX Calibration Tone")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                SettingHelpRow(
                    title = "DCD Squelch Threshold",
                    description = "Data Carrier Detect (DCD) audio energy threshold for detecting valid AFSK packet preamble tones.",
                    recommended = "30% squelch threshold default to prevent background noise false-triggers."
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("DCD Software Squelch", modifier = Modifier.weight(1f))
                            Switch(checked = enableDcd, onCheckedChange = { enableDcd = it })
                        }
                        if (enableDcd) {
                            Text("DCD Threshold: ${(dcdSquelch * 100).toInt()}%", fontSize = 12.sp)
                            Slider(
                                value = dcdSquelch,
                                onValueChange = { dcdSquelch = it },
                                valueRange = 0f..1f
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                SettingHelpRow(
                    title = "VARA FM License Key",
                    description = "Unlocks high-speed VARA FM 19200 / 25000 wideband modes.",
                    recommended = "Enter your VARA registered callsign and 8+ character license key."
                ) {
                    Column {
                        OutlinedTextField(
                            value = varaCallsign,
                            onValueChange = { varaCallsign = it },
                            label = { Text("VARA Licensed Callsign") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = varaPasswordKey,
                            onValueChange = { varaPasswordKey = it },
                            label = { Text("VARA Password Key") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Text(
                            text = if (isLicenseValid) "VARA License Status: VERIFIED / FULL SPEED" else "VARA License Status: UNREGISTERED / SPEED LIMITED",
                            fontSize = 11.sp,
                            color = if (isLicenseValid) Color.Green else Color.Yellow,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    CoroutineScope(Dispatchers.IO).launch {
                        dataStore.saveSoundModemConfig(
                            mode = selectedMode.name,
                            source = audioSource.name,
                            inputLevel = inputLevel,
                            outputLevel = outputLevel,
                            dcdSquelch = dcdSquelch,
                            varaCallsign = varaCallsign,
                            varaLicenseKey = varaPasswordKey
                        )
                    }
                    onSave(selectedMode, audioSource, inputLevel, outputLevel, dcdSquelch)
                    onDismiss()
                }
            ) {
                Text("Save Audio & Modem Settings")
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
fun SoundModemRadioRow(selected: Boolean, onClick: () -> Unit, label: String) {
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
