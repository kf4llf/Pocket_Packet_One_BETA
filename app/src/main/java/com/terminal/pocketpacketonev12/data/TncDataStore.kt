package com.terminal.pocketpacketonev12.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Callsign
import com.terminal.pocketpacketonev12.protocol.engine.Ax25Mode
import com.terminal.pocketpacketonev12.tnc.TncParameterStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore by preferencesDataStore(name = "tnc_preferences")

data class SavedConnectionConfig(
    val connectionType: String = "USB_OTG",
    val usbBaud: String = "9600",
    val btAddress: String = "",
    val btName: String = "",
    val tcpHost: String = "127.0.0.1",
    val tcpPort: String = "8000",
    val qttermHost: String = "127.0.0.1",
    val qttermPort: String = "8010",
    val qttermUser: String = "",
    val qttermPass: String = "",
    val useKissMode: Boolean = true
)

data class SavedSoundModemConfig(
    val soundModemMode: String = "AFSK_1200",
    val audioSource: String = "INTERNAL_MIC_SPEAKER",
    val inputLevel: Float = 0.75f,
    val outputLevel: Float = 0.80f,
    val dcdSquelch: Float = 0.30f,
    val varaCallsign: String = "",
    val varaLicenseKey: String = ""
)

/**
 * DataStore persistence helper for TNC configuration profiles, state, and connection configs.
 */
class TncDataStore(private val context: Context) {

    object PreferencesKeys {
        val MY_CALL = stringPreferencesKey("my_call")
        val MY_ALIAS = stringPreferencesKey("my_alias")
        val AX25_MODE = stringPreferencesKey("ax25_mode")
        val PACLEN = intPreferencesKey("paclen")
        val MAX_FRAME = intPreferencesKey("max_frame")
        val FRACK = intPreferencesKey("frack")
        val RETRY = intPreferencesKey("retry")
        val TX_DELAY = intPreferencesKey("tx_delay")
        val PERSIST = intPreferencesKey("persist")
        val SLOT_TIME = intPreferencesKey("slot_time")
        val BEACON_INTERVAL = intPreferencesKey("beacon_interval")
        val BEACON_TEXT = stringPreferencesKey("beacon_text")

        // Connection config keys
        val CONN_TYPE = stringPreferencesKey("conn_type")
        val USB_BAUD = stringPreferencesKey("usb_baud")
        val BT_ADDRESS = stringPreferencesKey("bt_address")
        val BT_NAME = stringPreferencesKey("bt_name")
        val TCP_HOST = stringPreferencesKey("tcp_host")
        val TCP_PORT = stringPreferencesKey("tcp_port")

        // QTTerm TCP config keys
        val QTTERM_HOST = stringPreferencesKey("qtterm_host")
        val QTTERM_PORT = stringPreferencesKey("qtterm_port")
        val QTTERM_USER = stringPreferencesKey("qtterm_user")
        val QTTERM_PASS = stringPreferencesKey("qtterm_pass")
        val USE_KISS = booleanPreferencesKey("use_kiss")

        // SoundModem config keys
        val SOUND_MODEM_MODE = stringPreferencesKey("sound_modem_mode")
        val AUDIO_SOURCE = stringPreferencesKey("audio_source")
        val INPUT_LEVEL = floatPreferencesKey("input_level")
        val OUTPUT_LEVEL = floatPreferencesKey("output_level")
        val DCD_SQUELCH = floatPreferencesKey("dcd_squelch")
        val VARA_CALLSIGN = stringPreferencesKey("vara_callsign")
        val VARA_LICENSE_KEY = stringPreferencesKey("vara_license_key")

        // Screen preferences
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    }

    val keepScreenOnFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.KEEP_SCREEN_ON] ?: true
    }

    suspend fun saveKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEEP_SCREEN_ON] = enabled
        }
    }

    val parametersFlow: Flow<TncParameterStore> = context.dataStore.data.map { preferences ->
        val store = TncParameterStore()
        val callStr = preferences[PreferencesKeys.MY_CALL] ?: "N0CALL"
        store.myCall = try { Ax25Callsign.parse(callStr) } catch (_: Exception) { Ax25Callsign("N0CALL", 0) }
        store.myAlias = preferences[PreferencesKeys.MY_ALIAS] ?: "WIDE1-1"

        val modeStr = preferences[PreferencesKeys.AX25_MODE] ?: "AX25_V2_0"
        store.mode = try { Ax25Mode.valueOf(modeStr) } catch (_: Exception) { Ax25Mode.AX25_V2_0 }

        store.paclen = preferences[PreferencesKeys.PACLEN] ?: 128
        store.maxFrame = preferences[PreferencesKeys.MAX_FRAME] ?: 1
        store.frack = preferences[PreferencesKeys.FRACK] ?: 7
        store.retry = preferences[PreferencesKeys.RETRY] ?: 10
        store.txDelay = preferences[PreferencesKeys.TX_DELAY] ?: 30
        store.persist = preferences[PreferencesKeys.PERSIST] ?: 63
        store.slotTime = preferences[PreferencesKeys.SLOT_TIME] ?: 10
        store.beaconIntervalSec = preferences[PreferencesKeys.BEACON_INTERVAL] ?: 0
        store.beaconText = preferences[PreferencesKeys.BEACON_TEXT] ?: "Pocket Packet One Mobile TNC"
        store
    }

    suspend fun saveParameters(store: TncParameterStore) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.MY_CALL] = store.myCall.formatted
            preferences[PreferencesKeys.MY_ALIAS] = store.myAlias
            preferences[PreferencesKeys.AX25_MODE] = store.mode.name
            preferences[PreferencesKeys.PACLEN] = store.paclen
            preferences[PreferencesKeys.MAX_FRAME] = store.maxFrame
            preferences[PreferencesKeys.FRACK] = store.frack
            preferences[PreferencesKeys.RETRY] = store.retry
            preferences[PreferencesKeys.TX_DELAY] = store.txDelay
            preferences[PreferencesKeys.PERSIST] = store.persist
            preferences[PreferencesKeys.SLOT_TIME] = store.slotTime
            preferences[PreferencesKeys.BEACON_INTERVAL] = store.beaconIntervalSec
            preferences[PreferencesKeys.BEACON_TEXT] = store.beaconText
        }
    }

    val connectionConfigFlow: Flow<SavedConnectionConfig> = context.dataStore.data.map { preferences ->
        SavedConnectionConfig(
            connectionType = preferences[PreferencesKeys.CONN_TYPE] ?: "USB_OTG",
            usbBaud = preferences[PreferencesKeys.USB_BAUD] ?: "9600",
            btAddress = preferences[PreferencesKeys.BT_ADDRESS] ?: "",
            btName = preferences[PreferencesKeys.BT_NAME] ?: "",
            tcpHost = preferences[PreferencesKeys.TCP_HOST] ?: "127.0.0.1",
            tcpPort = preferences[PreferencesKeys.TCP_PORT] ?: "8000",
            qttermHost = preferences[PreferencesKeys.QTTERM_HOST] ?: "127.0.0.1",
            qttermPort = preferences[PreferencesKeys.QTTERM_PORT] ?: "8010",
            qttermUser = preferences[PreferencesKeys.QTTERM_USER] ?: "",
            qttermPass = preferences[PreferencesKeys.QTTERM_PASS] ?: "",
            useKissMode = preferences[PreferencesKeys.USE_KISS] ?: true
        )
    }

    suspend fun saveConnectionConfig(
        type: String,
        baud: String,
        btAddr: String,
        btName: String,
        host: String,
        port: String,
        qttermHost: String = "127.0.0.1",
        qttermPort: String = "8010",
        qttermUser: String = "",
        qttermPass: String = "",
        useKiss: Boolean = true
    ) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.CONN_TYPE] = type
            preferences[PreferencesKeys.USB_BAUD] = baud
            preferences[PreferencesKeys.BT_ADDRESS] = btAddr
            preferences[PreferencesKeys.BT_NAME] = btName
            preferences[PreferencesKeys.TCP_HOST] = host
            preferences[PreferencesKeys.TCP_PORT] = port
            preferences[PreferencesKeys.QTTERM_HOST] = qttermHost
            preferences[PreferencesKeys.QTTERM_PORT] = qttermPort
            preferences[PreferencesKeys.QTTERM_USER] = qttermUser
            preferences[PreferencesKeys.QTTERM_PASS] = qttermPass
            preferences[PreferencesKeys.USE_KISS] = useKiss
        }
    }

    val soundModemConfigFlow: Flow<SavedSoundModemConfig> = context.dataStore.data.map { preferences ->
        SavedSoundModemConfig(
            soundModemMode = preferences[PreferencesKeys.SOUND_MODEM_MODE] ?: "AFSK_1200",
            audioSource = preferences[PreferencesKeys.AUDIO_SOURCE] ?: "INTERNAL_MIC_SPEAKER",
            inputLevel = preferences[PreferencesKeys.INPUT_LEVEL] ?: 0.75f,
            outputLevel = preferences[PreferencesKeys.OUTPUT_LEVEL] ?: 0.80f,
            dcdSquelch = preferences[PreferencesKeys.DCD_SQUELCH] ?: 0.30f,
            varaCallsign = preferences[PreferencesKeys.VARA_CALLSIGN] ?: "",
            varaLicenseKey = preferences[PreferencesKeys.VARA_LICENSE_KEY] ?: ""
        )
    }

    suspend fun saveSoundModemConfig(
        mode: String,
        source: String,
        inputLevel: Float,
        outputLevel: Float,
        dcdSquelch: Float,
        varaCallsign: String = "",
        varaLicenseKey: String = ""
    ) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SOUND_MODEM_MODE] = mode
            preferences[PreferencesKeys.AUDIO_SOURCE] = source
            preferences[PreferencesKeys.INPUT_LEVEL] = inputLevel
            preferences[PreferencesKeys.OUTPUT_LEVEL] = outputLevel
            preferences[PreferencesKeys.DCD_SQUELCH] = dcdSquelch
            preferences[PreferencesKeys.VARA_CALLSIGN] = varaCallsign
            preferences[PreferencesKeys.VARA_LICENSE_KEY] = varaLicenseKey
        }
    }
}
