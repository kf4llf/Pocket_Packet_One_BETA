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
    }

    suspend fun saveParameters(parameters: TncParameterStore) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.MY_CALL] = parameters.myCall.formatted
            prefs[PreferencesKeys.MY_ALIAS] = parameters.myAlias
            prefs[PreferencesKeys.AX25_MODE] = parameters.mode.name
            prefs[PreferencesKeys.PACLEN] = parameters.paclen
            prefs[PreferencesKeys.MAX_FRAME] = parameters.maxFrame
            prefs[PreferencesKeys.FRACK] = parameters.frack
            prefs[PreferencesKeys.RETRY] = parameters.retry
            prefs[PreferencesKeys.TX_DELAY] = parameters.txDelay
            prefs[PreferencesKeys.PERSIST] = parameters.persist
            prefs[PreferencesKeys.SLOT_TIME] = parameters.slotTime
            prefs[PreferencesKeys.BEACON_INTERVAL] = parameters.beaconIntervalSec
            prefs[PreferencesKeys.BEACON_TEXT] = parameters.beaconText
        }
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
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.CONN_TYPE] = type
            prefs[PreferencesKeys.USB_BAUD] = baud
            prefs[PreferencesKeys.BT_ADDRESS] = btAddr
            prefs[PreferencesKeys.BT_NAME] = btName
            prefs[PreferencesKeys.TCP_HOST] = host
            prefs[PreferencesKeys.TCP_PORT] = port
            prefs[PreferencesKeys.QTTERM_HOST] = qttermHost
            prefs[PreferencesKeys.QTTERM_PORT] = qttermPort
            prefs[PreferencesKeys.QTTERM_USER] = qttermUser
            prefs[PreferencesKeys.QTTERM_PASS] = qttermPass
            prefs[PreferencesKeys.USE_KISS] = useKiss
        }
    }

    suspend fun saveSoundModemConfig(
        mode: String,
        source: String,
        inputLevel: Float,
        outputLevel: Float,
        dcdSquelch: Float,
        varaCallsign: String,
        varaLicenseKey: String
    ) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.SOUND_MODEM_MODE] = mode
            prefs[PreferencesKeys.AUDIO_SOURCE] = source
            prefs[PreferencesKeys.INPUT_LEVEL] = inputLevel
            prefs[PreferencesKeys.OUTPUT_LEVEL] = outputLevel
            prefs[PreferencesKeys.DCD_SQUELCH] = dcdSquelch
            prefs[PreferencesKeys.VARA_CALLSIGN] = varaCallsign
            prefs[PreferencesKeys.VARA_LICENSE_KEY] = varaLicenseKey
        }
    }

    val parametersFlow: Flow<TncParameterStore> = context.dataStore.data
        .map { prefs ->
            val store = TncParameterStore()
            val callStr = prefs[PreferencesKeys.MY_CALL] ?: "N0CALL-0"
            store.myCall = Ax25Callsign.parse(callStr)
            store.myAlias = prefs[PreferencesKeys.MY_ALIAS] ?: "WIDE1-1"
            store.mode = try {
                Ax25Mode.valueOf(prefs[PreferencesKeys.AX25_MODE] ?: "AX25_V2_0")
            } catch (_: Exception) {
                Ax25Mode.AX25_V2_0
            }
            store.paclen = prefs[PreferencesKeys.PACLEN] ?: 128
            store.maxFrame = prefs[PreferencesKeys.MAX_FRAME] ?: 4
            store.frack = prefs[PreferencesKeys.FRACK] ?: 6
            store.retry = prefs[PreferencesKeys.RETRY] ?: 10
            store.txDelay = prefs[PreferencesKeys.TX_DELAY] ?: 30
            store.persist = prefs[PreferencesKeys.PERSIST] ?: 63
            store.slotTime = prefs[PreferencesKeys.SLOT_TIME] ?: 10
            store.beaconIntervalSec = prefs[PreferencesKeys.BEACON_INTERVAL] ?: 0
            store.beaconText = prefs[PreferencesKeys.BEACON_TEXT] ?: "PocketPacketOne TNC2 Mobile"
            store
        }

    val connectionConfigFlow: Flow<SavedConnectionConfig> = context.dataStore.data
        .map { prefs ->
            SavedConnectionConfig(
                connectionType = prefs[PreferencesKeys.CONN_TYPE] ?: "USB_OTG",
                usbBaud = prefs[PreferencesKeys.USB_BAUD] ?: "9600",
                btAddress = prefs[PreferencesKeys.BT_ADDRESS] ?: "",
                btName = prefs[PreferencesKeys.BT_NAME] ?: "",
                qttermHost = prefs[PreferencesKeys.QTTERM_HOST] ?: "127.0.0.1",
                qttermPort = prefs[PreferencesKeys.QTTERM_PORT] ?: "8010",
                qttermUser = prefs[PreferencesKeys.QTTERM_USER] ?: "",
                qttermPass = prefs[PreferencesKeys.QTTERM_PASS] ?: "",
                useKissMode = prefs[PreferencesKeys.USE_KISS] ?: true
            )
        }

    val soundModemConfigFlow: Flow<SavedSoundModemConfig> = context.dataStore.data
        .map { prefs ->
            SavedSoundModemConfig(
                soundModemMode = prefs[PreferencesKeys.SOUND_MODEM_MODE] ?: "AFSK_1200",
                audioSource = prefs[PreferencesKeys.AUDIO_SOURCE] ?: "INTERNAL_MIC_SPEAKER",
                inputLevel = prefs[PreferencesKeys.INPUT_LEVEL] ?: 0.75f,
                outputLevel = prefs[PreferencesKeys.OUTPUT_LEVEL] ?: 0.80f,
                dcdSquelch = prefs[PreferencesKeys.DCD_SQUELCH] ?: 0.30f,
                varaCallsign = prefs[PreferencesKeys.VARA_CALLSIGN] ?: "",
                varaLicenseKey = prefs[PreferencesKeys.VARA_LICENSE_KEY] ?: ""
            )
        }
}
