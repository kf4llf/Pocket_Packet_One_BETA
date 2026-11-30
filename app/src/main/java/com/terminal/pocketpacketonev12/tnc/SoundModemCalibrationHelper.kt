package com.terminal.pocketpacketonev12.tnc

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sin

class SoundModemCalibrationHelper {

    private var toneGeneratorJob: Job? = null
    private var inputMeterJob: Job? = null

    private val _inputLevelFlow = MutableStateFlow(0f)
    val inputLevelFlow: StateFlow<Float> = _inputLevelFlow.asStateFlow()

    private val _isTonePlaying = MutableStateFlow(false)
    val isTonePlaying: StateFlow<Boolean> = _isTonePlaying.asStateFlow()

    /**
     * Starts playing a continuous test tone (1200Hz AFSK mark or 1500Hz VARA tone) for output level calibration.
     */
    fun startTestTone(frequency: Int = 1200, sampleRate: Int = 44100) {
        stopTestTone()
        _isTonePlaying.value = true
        toneGeneratorJob = CoroutineScope(Dispatchers.IO).launch {
            var audioTrack: AudioTrack? = null
            try {
                val bufferSize = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(16384)

                audioTrack = AudioTrack.Builder()
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferSize)
                    .build()

                if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
                    _isTonePlaying.value = false
                    audioTrack.release()
                    return@launch
                }

                audioTrack.play()
                val buffer = ByteArray(2048)
                var angle = 0.0
                val twoPi = 2.0 * Math.PI

                while (_isTonePlaying.value) {
                    for (i in buffer.indices step 2) {
                        val sample = (sin(angle) * 32767.0 * 0.85).toInt().toShort()
                        buffer[i] = (sample.toInt() and 0xFF).toByte()
                        buffer[i + 1] = ((sample.toInt() ushr 8) and 0xFF).toByte()
                        angle += twoPi * frequency / sampleRate
                        if (angle > twoPi) angle -= twoPi
                    }
                    val written = audioTrack.write(buffer, 0, buffer.size)
                    if (written <= 0) break
                }
                audioTrack.stop()
                audioTrack.release()
            } catch (_: Throwable) {
                _isTonePlaying.value = false
            } finally {
                _isTonePlaying.value = false
            }
        }
    }

    fun stopTestTone() {
        _isTonePlaying.value = false
        toneGeneratorJob?.cancel()
        toneGeneratorJob = null
    }

    /**
     * Starts listening to audio input (mic / line-in) to calculate live RMS input level for calibration.
     */
    @SuppressLint("MissingPermission")
    fun startInputLevelMeter(sampleRate: Int = 44100) {
        stopInputLevelMeter()
        inputMeterJob = CoroutineScope(Dispatchers.IO).launch {
            var audioRecord: AudioRecord? = null
            try {
                val bufferSize = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(16384)

                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )

                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    audioRecord = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize
                    )
                }

                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    _inputLevelFlow.value = 0f
                    return@launch
                }

                audioRecord.startRecording()

                if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    _inputLevelFlow.value = 0f
                    return@launch
                }

                val buffer = ShortArray(1024)

                while (inputMeterJob?.isActive == true) {
                    if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                        break
                    }
                    val read = audioRecord.read(buffer, 0, buffer.size, AudioRecord.READ_NON_BLOCKING)
                    if (read > 0) {
                        var sum = 0.0
                        for (i in 0 until read) {
                            sum += (buffer[i] * buffer[i]).toDouble()
                        }
                        val rms = kotlin.math.sqrt(sum / read)
                        val normalized = (rms / 32767.0).toFloat().coerceIn(0f, 1f)
                        _inputLevelFlow.value = normalized
                    } else {
                        delay(20L)
                    }
                }
            } catch (_: Throwable) {
                _inputLevelFlow.value = 0f
            } finally {
                try {
                    if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        audioRecord?.stop()
                    }
                    audioRecord?.release()
                } catch (_: Throwable) {}
            }
        }
    }

    fun stopInputLevelMeter() {
        inputMeterJob?.cancel()
        inputMeterJob = null
        _inputLevelFlow.value = 0f
    }
}
