package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.engine.Ax25Mode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Operating mode for the TNC2 emulator.
 */
enum class TncOperatingMode {
    COMMAND,    // cmd: prompt active
    CONVERSE,   // Data typed sent as I/UI frames; Ctrl+C returns to cmd:
    TRANSPARENT // Raw binary data stream pass-through
}

/**
 * TNC Parameter Store managing TAPR TNC2 & QtTermTCP / Dire Wolf configuration settings,
 * 1200bd (v2.0 Mod-8) & 9600bd (v2.2 Mod-128) presets, and operating state.
 */
class TncParameterStore {

    var myCall: Ax25Callsign = Ax25Callsign("N0CALL", 0)
    var myAlias: String = "WIDE1-1"
    var digipeat: Boolean = true

    var mode: Ax25Mode = Ax25Mode.AX25_V2_0

    @Volatile
    var operatingMode: TncOperatingMode = TncOperatingMode.COMMAND

    var paclen: Int = 128         // Packet length bytes (1..256)
    var maxFrame: Int = 4         // Send window size k (1..7 for v2.0, 1..127 for v2.2)
    var frack: Int = 7            // T1 timeout in seconds (default 7s for RF packet links)
    var retry: Int = 10           // N2 maximum retries
    var txDelay: Int = 30         // TX Delay in 10ms steps (30 = 300ms)
    var persist: Int = 63         // P-persistence (0..255)
    var slotTime: Int = 10        // Slot time in 10ms steps (10 = 100ms)

    var echo: Boolean = true      // Local echo in command mode
    var autoFeed: Boolean = true  // Auto LF on CR
    var cr: Boolean = true        // Send CR on ENTER
    var lfAdd: Boolean = false    // Append LF to received CR
    var flowControl: Boolean = false // Flow control (XON/XOFF)

    // QtTermTCP / BPQ Monitor Parameters
    var monitor: Boolean = true            // Global Monitor On/Off
    var monitorTx: Boolean = true          // Monitor TX: Enables monitoring of transmitted frames
    var monitorSupervisory: Boolean = true // Monitor Supervisory: Include RR/REJ supervisory frames
    var monitorOnlyUi: Boolean = false     // Only Monitor UI Frames: If set, only UI frames are displayed
    var monitorNodes: Boolean = false      // Monitor NODES: Controls whether NETROM NODES broadcasts are displayed
    var enableColor: Boolean = true        // Enable Colour: Sent and received messages displayed in red/green
    var monitorAll: Boolean = true         // MALL: Monitor All Traffic vs MYCALL/QSO Only

    var beaconIntervalSec: Int = 0 // 0 = Beacon disabled
    var beaconText: String = "PocketPacketOne TNC2 Mobile"
    var beaconModeEvery: Boolean = true // true = EVERY, false = AFTER

    private val _parameterChangeFlow = MutableStateFlow(System.currentTimeMillis())
    val parameterChangeFlow: StateFlow<Long> = _parameterChangeFlow.asStateFlow()

    fun copyFrom(other: TncParameterStore) {
        myCall = other.myCall
        myAlias = other.myAlias
        digipeat = other.digipeat
        mode = other.mode
        operatingMode = other.operatingMode
        paclen = other.paclen
        maxFrame = other.maxFrame
        frack = other.frack
        retry = other.retry
        txDelay = other.txDelay
        persist = other.persist
        slotTime = other.slotTime
        echo = other.echo
        autoFeed = other.autoFeed
        cr = other.cr
        lfAdd = other.lfAdd
        flowControl = other.flowControl
        monitor = other.monitor
        monitorTx = other.monitorTx
        monitorSupervisory = other.monitorSupervisory
        monitorOnlyUi = other.monitorOnlyUi
        monitorNodes = other.monitorNodes
        enableColor = other.enableColor
        monitorAll = other.monitorAll
        beaconIntervalSec = other.beaconIntervalSec
        beaconText = other.beaconText
        beaconModeEvery = other.beaconModeEvery
        notifyChanged()
    }

    fun apply1200bdPreset() {
        mode = Ax25Mode.AX25_V2_0
        paclen = 128
        maxFrame = 4
        frack = 3
        retry = 10
        txDelay = 30
        persist = 63
        slotTime = 10
        notifyChanged()
    }

    fun apply9600bdPreset() {
        mode = Ax25Mode.AX25_V2_2
        paclen = 256
        maxFrame = 7
        frack = 2
        retry = 10
        txDelay = 10
        persist = 128
        slotTime = 5
        notifyChanged()
    }

    fun notifyChanged() {
        _parameterChangeFlow.value = System.currentTimeMillis()
    }
}
