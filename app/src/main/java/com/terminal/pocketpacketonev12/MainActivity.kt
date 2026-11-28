package com.terminal.pocketpacketonev12

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.terminal.pocketpacketonev12.data.TncDataStore
import com.terminal.pocketpacketonev12.tnc.Tnc2Emulator
import com.terminal.pocketpacketonev12.ui.SplashScreen
import com.terminal.pocketpacketonev12.ui.TerminalScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val RadioColorScheme = darkColorScheme(
    primary = Color(0xFF00E5FF),      // Electric Cyan (Logo Cyan Glow)
    onPrimary = Color(0xFF0D1520),
    secondary = Color(0xFFFF6D00),    // Neon Amber / Orange (Logo Orange Glow)
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFF0D1520),   // Dark Navy Background
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF162235),      // Elevated Card / Dialog Surface Navy
    onSurface = Color(0xFFFFFFFF),
    outline = Color(0xFF00E5FF)       // Cyan Borders & Buttons
)

class MainActivity : ComponentActivity() {

    private val tncEmulator = Tnc2Emulator()
    private lateinit var tncDataStore: TncDataStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tncDataStore = TncDataStore(applicationContext)

        // Load persisted settings on startup
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val savedParams = tncDataStore.parametersFlow.first()
                tncEmulator.parameters.myCall = savedParams.myCall
                tncEmulator.parameters.myAlias = savedParams.myAlias
                tncEmulator.parameters.mode = savedParams.mode
                tncEmulator.parameters.paclen = savedParams.paclen
                tncEmulator.parameters.maxFrame = savedParams.maxFrame
                tncEmulator.parameters.frack = savedParams.frack
                tncEmulator.parameters.retry = savedParams.retry
                tncEmulator.parameters.txDelay = savedParams.txDelay
                tncEmulator.parameters.notifyChanged()
            } catch (_: Exception) {
            }
        }

        setContent {
            var showSplash by remember { mutableStateOf(true) }

            MaterialTheme(colorScheme = RadioColorScheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (showSplash) {
                        SplashScreen(onSplashFinished = { showSplash = false })
                    } else {
                        TerminalScreen(emulator = tncEmulator)
                    }
                }
            }
        }
    }
}
