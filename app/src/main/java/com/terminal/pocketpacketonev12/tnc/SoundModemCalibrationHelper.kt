package com.terminal.pocketpacketonev12.tnc

import android.annotation.SuppressLint
import android.media.AudioFormat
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
    fun startTestTone(frequency: Int = 1200, sampleRate: Int = 8000) {
        stopTestTone()
        _isTonePlaying.value = true
        toneGeneratorJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                val bufferSize = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val audioTrack = AudioTrack.Builder()
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferSize)
                    .build()

                audioTrack.play()
                val buffer = ByteArray(bufferSize)
                var angle = 0.0
                val twoPi = 2.0 * Math.PI

                while (_isTonePlaying.value) {
                    for (i in buffer.indices step 2) {
                        val sample = (sin(angle) * 32767.0).toInt().toShort()
                        buffer[i] = (sample.toInt() and 0xFF).toByte()
                        buffer[i + 1] = ((sample.toInt() ushr 8) and 0xFF).toByte()
                        angle += twoPi * frequency / sampleRate
                        if (angle > twoPi) angle -= twoPi
                    }
                    audioTrack.write(buffer, 0, buffer.size)
                }
                audioTrack.stop()
                audioTrack.release()
            } catch (_: Exception) {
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
    fun startInputLevelMeter(sampleRate: Int = 8000) {
        stopInputLevelMeter()
        inputMeterJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                val bufferSize = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )

                val buffer = ShortArray(bufferSize / 2)
                audioRecord.startRecording()

                while (true) {
                    val read = audioRecord.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var sum = 0.0
                        for (i in 0 until read) {
                            sum += (buffer[i] * buffer[i]).toDouble()
                        }
                        val rms = kotlin.math.sqrt(sum / read)
                        val normalized = (rms / 32767.0).toFloat().coerceIn(0f, 1f)
                        _inputLevelFlow.value = normalized
                    }
                }
            } catch (_: Exception) {
                _inputLevelFlow.value = 0f
            }
        }
    }

    fun stopInputLevelMeter() {
        inputMeterJob?.cancel()
        inputMeterJob = null
        _inputLevelFlow.value = 0f
    }
}
