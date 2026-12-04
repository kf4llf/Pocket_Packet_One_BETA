package com.terminal.pocketpacketonev12.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminal.pocketpacketonev12.data.TncDataStore
import com.terminal.pocketpacketonev12.protocol.engine.Ax25SessionState
import com.terminal.pocketpacketonev12.service.TncForegroundService
import com.terminal.pocketpacketonev12.tnc.Tnc2Emulator
import com.terminal.pocketpacketonev12.tnc.TncOperatingMode
import com.terminal.pocketpacketonev12.transport.QtTermTcpTransport
import com.terminal.pocketpacketonev12.transport.TncTransport
import com.terminal.pocketpacketonev12.ui.macros.MacroItem
import com.terminal.pocketpacketonev12.ui.macros.MacroToolbar
import com.terminal.pocketpacketonev12.ui.settings.BeaconConfigDialog
import com.terminal.pocketpacketonev12.ui.settings.FirstTimeSetupDialog
import com.terminal.pocketpacketonev12.ui.settings.HelpGuideDialog
import com.terminal.pocketpacketonev12.ui.settings.SettingsDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.system.exitProcess

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(emulator: Tnc2Emulator) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val currentSessionState by emulator.stateMachine.state.collectAsState()
    val isConnected = currentSessionState == Ax25SessionState.CONNECTED

    var showSettings by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var showBeaconConfig by remember { mutableStateOf(false) }
    var showFirstTimeSetup by remember { mutableStateOf(false) }
    var showExitConfirmation by remember { mutableStateOf(false) }
    var currentTransport by remember { mutableStateOf<TncTransport?>(null) }
    var useKissMode by remember { mutableStateOf(true) }

    val terminalLines = remember { mutableStateOf(listOf<TerminalLine>()) }
    var isUserScrolledUp by remember { mutableStateOf(false) }
    var keepScreenOn by remember { mutableStateOf(true) }

    var macroItems by remember {
        mutableStateOf(
            listOf(
                MacroItem("Nodes", "NODES"),
                MacroItem("Routes", "ROUTES"),
                MacroItem("MHeard", "MHEARD"),
                MacroItem("Info", "INFO"),
                MacroItem("Beacon", "BEACON EVERY 300 PocketPacketOne Mobile"),
                MacroItem("CQ", "CQ CQ DE N0CALL N0CALL"),
                MacroItem("73", "73 TU SK")
            )
        )
    }

    val isAtBottom = remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems == 0) return@derivedStateOf true
            val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisibleItem >= totalItems - 2
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            isUserScrolledUp = !isAtBottom.value
        }
    }

    val store = remember { TncDataStore(context) }

    LaunchedEffect(Unit) {
        try {
            store.keepScreenOnFlow.collect { enabled ->
                keepScreenOn = enabled
                (context as? Activity)?.window?.run {
                    if (enabled) {
                        addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
            }
        } catch (_: Exception) {}
    }

    LaunchedEffect(Unit) {
        try {
            val config = store.connectionConfigFlow.first()
            useKissMode = config.useKissMode

            val params = store.parametersFlow.first()
            if (params.myCall.call.uppercase() == "N0CALL") {
                showFirstTimeSetup = true
            }
        } catch (_: Exception) {}
    }

    val isDumbTerminal = (currentTransport is QtTermTcpTransport) || (!useKissMode)

    // Ensure Bluetooth / USB / TCP / SoundModem transports in KISS Mode attach to Tnc2Emulator automatically
    LaunchedEffect(currentTransport, useKissMode) {
        val transport = currentTransport
        if (transport != null && transport !is QtTermTcpTransport && useKissMode) {
            emulator.attachTransport(transport)
        }
    }

    // Intercept Back button press
    BackHandler {
        showExitConfirmation = true
    }

    // Scroll instantly to bottom when new terminal output lines arrive
    LaunchedEffect(terminalLines.value.size) {
        if (terminalLines.value.isNotEmpty() && !isUserScrolledUp) {
            listState.scrollToItem(terminalLines.value.size - 1)
        }
    }

    // Collect TNC output stream as single source of truth when TNC Emulator is active
    LaunchedEffect(emulator, isDumbTerminal) {
        if (!isDumbTerminal) {
            emulator.terminalOutput.collect { line ->
                terminalLines.value = terminalLines.value + line
            }
        }
    }

    // Launch readLoop and stream raw BPQ host ASCII terminal text when operating in QTTerm TCP / Dumb Terminal Mode
    LaunchedEffect(currentTransport, isDumbTerminal) {
        val transport = currentTransport
        if (isDumbTerminal && transport != null) {
            coroutineScope.launch(Dispatchers.IO) {
                transport.readLoop { rawBuffer, length ->
                    val text = String(rawBuffer, 0, length, Charsets.US_ASCII)
                    coroutineScope.launch(Dispatchers.Main) {
                        terminalLines.value = terminalLines.value + TerminalLine(text = text, type = TerminalLineType.RX)
                    }
                }
            }
        }
    }

    fun sendAction(inputCommand: String) {
        if (inputCommand.isBlank()) return

        if (isDumbTerminal && currentTransport != null) {
            terminalLines.value = terminalLines.value + TerminalLine(text = inputCommand, type = TerminalLineType.TX)
            val bytes = (inputCommand + "\r").toByteArray(Charsets.US_ASCII)
            coroutineScope.launch(Dispatchers.IO) {
                currentTransport?.write(bytes)
            }
        } else {
            emulator.processInput(inputCommand)
        }
        isUserScrolledUp = false
    }

    if (showExitConfirmation) {
        AlertDialog(
            onDismissRequest = { showExitConfirmation = false },
            title = { Text("Exit Pocket Packet One") },
            text = { Text("Are you sure you want to disconnect TNC and close the application?") },
            confirmButton = {
                Button(
                    onClick = {
                        showExitConfirmation = false
                        coroutineScope.launch {
                            try {
                                currentTransport?.disconnect()
                                val activity = context as? Activity
                                activity?.let { TncForegroundService.stopService(it) }
                            } catch (_: Exception) {}
                            exitProcess(0)
                        }
                    }
                ) {
                    Text("Exit App")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showExitConfirmation = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showBeaconConfig) {
        BeaconConfigDialog(
            parameterStore = emulator.parameters,
            onDismiss = { showBeaconConfig = false },
            onSave = { intervalSec, text ->
                emulator.parameters.beaconIntervalSec = intervalSec
                emulator.parameters.beaconText = text
                coroutineScope.launch(Dispatchers.IO) {
                    store.saveParameters(emulator.parameters)
                }
                showBeaconConfig = false
            }
        )
    }

    if (showSettings) {
        SettingsDialog(
            parameterStore = emulator.parameters,
            currentTransport = currentTransport,
            isConnected = isConnected,
            onTransportChanged = { newTransport ->
                currentTransport = newTransport
                val isDumb = (newTransport is QtTermTcpTransport) || (!useKissMode)
                if (!isDumb) {
                    emulator.attachTransport(newTransport)
                }
            },
            onDismiss = { showSettings = false },
            onSave = { updatedStore ->
                emulator.parameters.copyFrom(updatedStore)
                coroutineScope.launch(Dispatchers.IO) {
                    store.saveParameters(updatedStore)
                }
                showSettings = false
            }
        )
    }

    if (showHelp) {
        HelpGuideDialog(onDismiss = { showHelp = false })
    }

    if (showFirstTimeSetup) {
        FirstTimeSetupDialog(
            parameterStore = emulator.parameters,
            onComplete = { _, _, _ ->
                showFirstTimeSetup = false
                showSettings = true
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0D1520),
                    titleContentColor = Color(0xFF00E5FF),
                    actionIconContentColor = Color(0xFF00E5FF)
                ),
                title = {
                    val modeStr = if (isDumbTerminal) {
                        if (currentTransport is QtTermTcpTransport) "QTTERM TCP" else "DUMB / TERM"
                    } else {
                        when (emulator.parameters.operatingMode) {
                            TncOperatingMode.COMMAND -> "CMD"
                            TncOperatingMode.CONVERSE -> "CONV"
                            TncOperatingMode.TRANSPARENT -> "TRANS"
                        }
                    }
                    val stateStr = if (isDumbTerminal) {
                        if (currentTransport?.state?.collectAsState()?.value == com.terminal.pocketpacketonev12.transport.TransportState.CONNECTED) "CONNECTED" else "DISCONNECTED"
                    } else {
                        if (currentSessionState == Ax25SessionState.CONNECTED) {
                            "CONNECTED to ${emulator.stateMachine.remoteCall.formatted}"
                        } else {
                            currentSessionState.name
                        }
                    }
                    Text("Pocket Packet One [$modeStr] ($stateStr)", fontSize = 16.sp)
                },
                actions = {
                    if (!isDumbTerminal) {
                        // Mode Toggle Button (Cmd <-> Conv)
                        IconButton(
                            onClick = {
                                if (emulator.parameters.operatingMode == TncOperatingMode.COMMAND) {
                                    emulator.parameters.operatingMode = TncOperatingMode.CONVERSE
                                } else {
                                    emulator.parameters.operatingMode = TncOperatingMode.COMMAND
                                }
                            }
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = "Toggle Mode")
                        }
                    }
                    // Beacon Config Button
                    IconButton(onClick = { showBeaconConfig = true }) {
                        Icon(Icons.Default.Notifications, contentDescription = "Beacon Settings")
                    }
                    // Keep Screen On Lightbulb Toggle Button
                    IconButton(
                        onClick = {
                            val newKeepOn = !keepScreenOn
                            keepScreenOn = newKeepOn
                            (context as? Activity)?.window?.run {
                                if (newKeepOn) {
                                    addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                                } else {
                                    clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                                }
                            }
                            CoroutineScope(Dispatchers.IO).launch {
                                store.saveKeepScreenOn(newKeepOn)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (keepScreenOn) Icons.Default.Lightbulb else Icons.Outlined.Lightbulb,
                            contentDescription = "Keep Screen On",
                            tint = if (keepScreenOn) Color(0xFFFFD600) else Color(0xFF808080)
                        )
                    }
                    // Help Guide Button
                    IconButton(onClick = { showHelp = true }) {
                        Icon(Icons.Default.Help, contentDescription = "Help Guide")
                    }
                    // Settings Gear Button
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.DarkGray)
            ) {
                MacroToolbar(
                    macros = macroItems,
                    onMacroEdited = { index, newItem ->
                        val updated = macroItems.toMutableList()
                        updated[index] = newItem
                        macroItems = updated
                    },
                    onMacroClicked = { command ->
                        sendAction(command)
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            val placeholderText = if (isDumbTerminal) {
                                if (currentTransport is QtTermTcpTransport) "Type BPQ host command (e.g. C 1 W1AW, B, N)..." else "Type raw ASCII terminal text..."
                            } else {
                                when (emulator.parameters.operatingMode) {
                                    TncOperatingMode.COMMAND -> "Type command (e.g. C W1AW)..."
                                    TncOperatingMode.CONVERSE -> "Type message..."
                                    TncOperatingMode.TRANSPARENT -> "Raw stream..."
                                }
                            }
                            Text(placeholderText, color = Color.Gray)
                        },
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            sendAction(inputText)
                            inputText = ""
                        }
                    ) {
                        Text("Send")
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color.Black)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
            ) {
                items(terminalLines.value, key = { it.id }) { line ->
                    val lineColor = when (line.type) {
                        TerminalLineType.TX -> Color(0xFFFF4444)      // Red for sent packets
                        TerminalLineType.RX -> Color(0xFF00FF66)      // Green for active QSO received packets
                        TerminalLineType.MONITOR -> Color(0xFF00E5FF) // Teal for background frequency traffic
                    }
                    SelectionContainer {
                        Text(
                            text = line.text,
                            color = lineColor,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (isUserScrolledUp) {
                FloatingActionButton(
                    onClick = {
                        isUserScrolledUp = false
                        coroutineScope.launch {
                            if (terminalLines.value.isNotEmpty()) {
                                listState.scrollToItem(terminalLines.value.size - 1)
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                    shape = CircleShape,
                    containerColor = Color(0xFF00E5FF),
                    contentColor = Color.Black
                ) {
                    Text("↓", fontSize = 20.sp)
                }
            }
        }
    }
}
