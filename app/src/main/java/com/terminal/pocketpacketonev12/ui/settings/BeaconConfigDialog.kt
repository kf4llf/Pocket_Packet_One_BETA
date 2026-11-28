package com.terminal.pocketpacketonev12.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.terminal.pocketpacketonev12.tnc.TncParameterStore

@Composable
fun BeaconConfigDialog(
    parameterStore: TncParameterStore,
    onDismiss: () -> Unit,
    onSave: (intervalSec: Int, text: String) -> Unit
) {
    var intervalInput by remember { mutableStateOf(parameterStore.beaconIntervalSec.toString()) }
    var textInput by remember { mutableStateOf(parameterStore.beaconText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Periodic Beacon") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                OutlinedTextField(
                    value = intervalInput,
                    onValueChange = { intervalInput = it },
                    label = { Text("Interval in Seconds (0 = Disabled)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("Beacon Message Text") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sec = intervalInput.toIntOrNull() ?: 0
                    onSave(sec, textInput.trim())
                    onDismiss()
                }
            ) {
                Text("Start / Update Beacon")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    onSave(0, textInput.trim())
                    onDismiss()
                }
            ) {
                Text("Disable Beacon")
            }
        }
    )
}
