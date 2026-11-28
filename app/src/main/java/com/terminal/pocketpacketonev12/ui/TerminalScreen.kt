package com.terminal.pocketpacketonev12.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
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

    LaunchedEffect(Unit) {
        try {
            val store = TncDataStore(context)
            val config = store.connectionConfigFlow.first()
            useKissMode = config.useKissMode

            val params = store.parametersFlow.first()
            if (params.myCall.call.uppercase() == "N0CALL") {
                showFirstTimeSetup = true
            }
        } catch (_: Exception) {}
    }

    val isDumbTerminal = (currentTransport is QtTermTcpTransport) || (!useKissMode && currentTransport != null)

    // Collect emulator output once on startup
    LaunchedEffect(Unit) {
        coroutineScope.launch {
            emulator.terminalOutput.collect { line ->
                terminalLines.value = terminalLines.value + line
            }
        }
    }

    LaunchedEffect(currentTransport, useKissMode) {
        if (currentTransport != null) {
            val transport = currentTransport!!
            if (isDumbTerminal) {
                coroutineScope.launch(Dispatchers.IO) {
                    transport.readLoop { buffer, length ->
                        val text = String(buffer, 0, length, Charsets.US_ASCII)
                        terminalLines.value = terminalLines.value + TerminalLine(text = text, isTransmitted = false)
                    }
                }
            } else {
                emulator.attachTransport(transport)
            }
        }
    }

    val sendAction: (String) -> Unit = { command ->
        if (isDumbTerminal) {
            terminalLines.value = terminalLines.value + TerminalLine(text = "\n$command\n", isTransmitted = true)
            coroutineScope.launch(Dispatchers.IO) {
                currentTransport?.write("$command\r".toByteArray(Charsets.US_ASCII))
            }
        } else {
            emulator.processInput(command)
        }
    }

    // Auto scroll if user is not scrolled up
    LaunchedEffect(terminalLines.value.size) {
        val size = terminalLines.value.size
        if (!isUserScrolledUp && size > 0) {
            listState.scrollToItem(size - 1)
        }
    }

    BackHandler {
        showExitConfirmation = true
    }

    if (showExitConfirmation) {
        AlertDialog(
            onDismissRequest = { showExitConfirmation = false },
            title = { Text(if (isConnected) "Active Link Session In Progress" else "Exit Pocket Packet One") },
            text = { Text(if (isConnected) "You are currently connected in an active AX.25 QSO session. Please disconnect cleanly before exiting." else "Are you sure you wish to exit?") },
            confirmButton = {
                Button(
                    onClick = {
                        if (isConnected) {
                            emulator.stateMachine.disconnect()
                        }
                        CoroutineScope(Dispatchers.IO).launch {
                            currentTransport?.disconnect()
                        }
                        TncForegroundService.stopService(context)
                        (context as? Activity)?.finishAffinity()
                        exitProcess(0)
                    }
                ) {
                    Text(if (isConnected) "Disconnect & Exit" else "Yes, Exit")
                }
            },
            dismissButton = {
                Column {
                    if (!isConnected) {
                        OutlinedButton(
                            onClick = {
                                showExitConfirmation = false
                                (context as? Activity)?.moveTaskToBack(true)
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                        ) {
                            Text("Keep Running in Background")
                        }
                    }
                    OutlinedButton(
                        onClick = { showExitConfirmation = false },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    if (showSettings) {
        SettingsDialog(
            parameterStore = emulator.parameters,
            currentTransport = currentTransport,
            isConnected = isConnected,
            onTransportChanged = { transport ->
                currentTransport = transport
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val config = TncDataStore(context).connectionConfigFlow.first()
                        useKissMode = config.useKissMode
                    } catch (_: Exception) {}
                    if (!isDumbTerminal && transport !is QtTermTcpTransport) {
                        emulator.attachTransport(transport)
                    }
                }
            },
            onDismiss = { showSettings = false },
            onSave = { updatedStore ->
                emulator.parameters.myCall = updatedStore.myCall
                emulator.parameters.myAlias = updatedStore.myAlias
                emulator.parameters.paclen = updatedStore.paclen
                emulator.parameters.maxFrame = updatedStore.maxFrame
                emulator.parameters.frack = updatedStore.frack
                emulator.parameters.retry = updatedStore.retry
                emulator.parameters.txDelay = updatedStore.txDelay
            }
        )
    }

    if (showBeaconConfig) {
        BeaconConfigDialog(
            parameterStore = emulator.parameters,
            onDismiss = { showBeaconConfig = false },
            onSave = { interval, text ->
                emulator.commandParser.parseAndExecute("BEACON " + (if (interval > 0) "EVERY $interval $text" else "OFF"))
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
                        "DUMB / TERM"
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
                        currentSessionState.name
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
                        .padding(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        placeholder = { Text("Enter command or text...") },
                        singleLine = true
                    )
                    Button(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                sendAction(inputText)
                                inputText = ""
                            }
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
            // SelectionContainer enables unrestricted text selection and copying to clipboard from terminal buffer
            SelectionContainer {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                ) {
                    items(terminalLines.value) { line ->
                        Text(
                            text = line.text,
                            color = if (emulator.parameters.enableColor) {
                                if (line.isTransmitted) Color.Red else Color.Green
                            } else {
                                Color.Green
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            // Floating "New Messages ↓" button with red dot indicator when user scrolls up
            if (isUserScrolledUp) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    FloatingActionButton(
                        onClick = {
                            isUserScrolledUp = false
                            coroutineScope.launch {
                                val size = terminalLines.value.size
                                val lastIdx = (size - 1).coerceAtLeast(0)
                                listState.scrollToItem(lastIdx)
                            }
                        },
                        containerColor = Color.DarkGray
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(Color.Red, shape = CircleShape)
                                    .align(Alignment.CenterVertically)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("New Messages ↓", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
