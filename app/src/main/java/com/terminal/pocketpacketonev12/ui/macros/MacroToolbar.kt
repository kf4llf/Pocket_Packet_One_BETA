package com.terminal.pocketpacketonev12.ui.macros

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

data class MacroItem(val label: String, val command: String)

@Composable
fun MacroToolbar(
    macros: List<MacroItem> = listOf(
        MacroItem("Nodes", "NODES"),
        MacroItem("Routes", "ROUTES"),
        MacroItem("MHeard", "MHEARD"),
        MacroItem("Info", "INFO"),
        MacroItem("Beacon", "BEACON EVERY 300 PocketPacketOne Mobile"),
        MacroItem("CQ", "CQ CQ DE N0CALL N0CALL"),
        MacroItem("73", "73 TU SK")
    ),
    onMacroEdited: ((Int, MacroItem) -> Unit)? = null,
    onMacroClicked: (String) -> Unit
) {
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var editLabel by remember { mutableStateOf("") }
    var editCommand by remember { mutableStateOf("") }

    if (editingIndex != null) {
        val idx = editingIndex!!
        val current = macros.getOrNull(idx) ?: MacroItem("", "")
        if (editLabel.isEmpty()) editLabel = current.label
        if (editCommand.isEmpty()) editCommand = current.command

        AlertDialog(
            onDismissRequest = { editingIndex = null },
            title = { Text("Customize Macro Button #${idx + 1} (Hold 3s to Edit)") },
            text = {
                Column {
                    OutlinedTextField(
                        value = editLabel,
                        onValueChange = { editLabel = it },
                        label = { Text("Button Label") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editCommand,
                        onValueChange = { editCommand = it },
                        label = { Text("Command / Text to Send") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onMacroEdited?.invoke(idx, MacroItem(editLabel, editCommand))
                        editingIndex = null
                        editLabel = ""
                        editCommand = ""
                    }
                ) {
                    Text("Save Macro")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { editingIndex = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(8.dp)
    ) {
        macros.forEachIndexed { index, macro ->
            OutlinedButton(
                onClick = { onMacroClicked(macro.command) },
                modifier = Modifier
                    .padding(end = 6.dp)
                    .pointerInput(index) {
                        detectTapGestures(
                            onLongPress = {
                                editingIndex = index
                                editLabel = macro.label
                                editCommand = macro.command
                            },
                            onTap = {
                                onMacroClicked(macro.command)
                            }
                        )
                    }
            ) {
                Text(text = macro.label)
            }
        }
    }
}
