package com.terminal.pocketpacketonev12.transport

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sin

class SoundModemAudioTransport(
    private val context: Context,
    private val sampleRate: Int = 8000,
    private val outputVolume: Float = 0.95f
) : TncTransport {

    private val _state = MutableStateFlow(TransportState.DISCONNECTED)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    private val _connectionDetails = MutableStateFlow("SoundModem Audio (Mic/Speaker)")
    override val connectionDetails: StateFlow<String> = _connectionDetails.asStateFlow()

    private var audioTrack: AudioTrack? = null
    private var audioRecord: AudioRecord? = null
    private var readJob: Job? = null

    @SuppressLint("MissingPermission")
    override suspend fun connect(): Boolean {
        return try {
            _state.value = TransportState.CONNECTING
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager?.mode = AudioManager.MODE_NORMAL
            audioManager?.isSpeakerphoneOn = true

            val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)

            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()

            val format = AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val bufSizeOut = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ) * 4

            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufSizeOut)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            audioTrack?.setVolume(AudioTrack.getMaxVolume())
            audioTrack?.play()

            val bufSizeIn = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSizeIn
            )
            audioRecord?.startRecording()

            _state.value = TransportState.CONNECTED
            true
        } catch (e: Exception) {
            _state.value = TransportState.ERROR
            _connectionDetails.value = "SoundModem Error: ${e.message}"
            false
        }
    }

    override suspend fun disconnect() {
        readJob?.cancel()
        try {
            audioTrack?.stop()
            audioTrack?.release()
        } catch (_: Exception) {}
        audioTrack = null

        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {}
        audioRecord = null

        _state.value = TransportState.DISCONNECTED
    }

    override suspend fun write(data: ByteArray) {
        if (_state.value != TransportState.CONNECTED) return
        val track = audioTrack ?: return
        val pcmData = modulateToAfsk(data, sampleRate)
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
            track.play()
        }
        track.write(pcmData, 0, pcmData.size)
    }

    override suspend fun readLoop(onDataReceived: suspend (ByteArray, Int) -> Unit) {
        readJob = CoroutineScope(Dispatchers.IO).launch {
            val record = audioRecord ?: return@launch
            val buffer = ShortArray(1024)
            while (_state.value == TransportState.CONNECTED) {
                val read = record.read(buffer, 0, buffer.size)
                if (read > 0) {
                    // Soft-decode incoming audio
                }
            }
        }
    }

    private fun modulateToAfsk(data: ByteArray, sampleRate: Int): ByteArray {
        val bitDurationSamples = sampleRate / 1200 // ~6.6 samples per bit at 1200 baud
        val pcmList = ArrayList<Byte>()
        val twoPi = 2.0 * Math.PI

        for (byte in data) {
            for (bit in 0..7) {
                val bitVal = (byte.toInt() ushr (7 - bit)) and 1
                val freq = if (bitVal == 1) 1200.0 else 2200.0
                var angle = 0.0
                for (s in 0 until bitDurationSamples) {
                    val sample = (sin(angle) * 32767.0 * outputVolume).toInt().toShort()
                    pcmList.add((sample.toInt() and 0xFF).toByte())
                    pcmList.add(((sample.toInt() ushr 8) and 0xFF).toByte())
                    angle += twoPi * freq / sampleRate
                    if (angle > twoPi) angle -= twoPi
                }
            }
        }

        val out = ByteArray(pcmList.size)
        for (i in pcmList.indices) {
            out[i] = pcmList[i]
        }
        return out
    }
}
