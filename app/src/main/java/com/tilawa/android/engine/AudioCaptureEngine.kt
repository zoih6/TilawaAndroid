package com.tilawa.android.engine

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Low-latency 16 kHz mono microphone capture matching Tilawa's audio requirements:
 * - Raw VOICE_RECOGNITION source (avoids aggressive AGC/noise suppression that clips soft huruf).
 * - Converts PCM16 -> normalized Float32 [-1f, 1f].
 * - Computes live dBFS level every ~20 ms for UI waveform rings.
 * - Optional energy-based Voice Activity Detector (VAD) with adaptive noise floor.
 */
class AudioCaptureEngine(
    private val enableVad: Boolean = false,
    private val vadMarginDb: Float = 12f,
    private val vadHangMs: Long = 3000L
) {
    companion object {
        const val SAMPLE_RATE = 16000
        private const val CHUNK_SAMPLES = 320 // 20 ms at 16 kHz
    }

    private var audioRecord: AudioRecord? = null
    private var captureJob: Job? = null
    @Volatile
    var isRecording: Boolean = false
        private set

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        onSamples: suspend (FloatArray) -> Unit,
        onLevelDb: (Float) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (isRecording) return

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = max(minBuf * 2, SAMPLE_RATE * 2) // >= 1 second ring buffer

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError(IllegalStateException("تعذر تهيئة الميكروفون على هذا الجهاز"))
            return
        }

        audioRecord = recorder
        isRecording = true
        recorder.startRecording()

        captureJob = scope.launch(Dispatchers.IO) {
            val pcmBuffer = ShortArray(CHUNK_SAMPLES * 4) // 80 ms chunks
            var noiseFloorDb = -55f
            var lastSpeechAtMs = 0L

            try {
                while (isActive && isRecording) {
                    val read = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                    if (read <= 0) continue

                    val floats = FloatArray(read)
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val v = pcmBuffer[i] / 32768.0f
                        floats[i] = v
                        sumSq += (v * v).toDouble()
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    val db = if (rms > 1e-6f) (20.0 * log10(rms.toDouble())).toFloat() else -90f
                    onLevelDb(db)

                    if (!enableVad) {
                        onSamples(floats)
                    } else {
                        val nowMs = System.currentTimeMillis()
                        if (db < noiseFloorDb + 4f) {
                            noiseFloorDb = noiseFloorDb * 0.95f + db * 0.05f
                        }
                        val speaking = db >= noiseFloorDb + vadMarginDb
                        if (speaking) lastSpeechAtMs = nowMs
                        if (speaking || (nowMs - lastSpeechAtMs) <= vadHangMs) {
                            onSamples(floats)
                        }
                    }
                }
            } catch (t: Throwable) {
                if (isRecording) onError(t)
            } finally {
                stopInternal()
            }
        }
    }

    fun stop() {
        isRecording = false
        captureJob?.cancel()
        captureJob = null
        stopInternal()
    }

    private fun stopInternal() {
        try {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        } catch (_: Throwable) {
        } finally {
            audioRecord = null
        }
    }
}
