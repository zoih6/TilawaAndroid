package com.tilawa.android.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Exact Kotlin port of `packages/tilawa-core/src/runtime/fbank.ts`:
 * Streaming 80-dim Kaldi Log-Mel Filterbank at 16 kHz:
 * - 25 ms Povey window (400 samples, exponent 0.85)
 * - 10 ms hop (160 samples)
 * - Per-frame DC removal + 0.97 pre-emphasis
 * - 512-point radix-2 FFT
 * - 80 Mel bins from 20 Hz to (sampleRate/2 - 400) = 7600 Hz
 */
class FbankExtractor(
    highFrequency: Double = SAMPLE_RATE / 2.0 - 400.0
) {
    companion object {
        const val SAMPLE_RATE = 16000
        const val WIN = 400
        const val HOP = 160
        const val NFFT = 512
        const val MELS = 80
        private const val EPS = 1.1920928955078125e-7
        private const val PRE_EMPHASIS = 0.97

        private fun hzToMel(hz: Double): Double = 1127.0 * ln(1.0 + hz / 700.0)

        private val poveyWindow = DoubleArray(WIN) { i ->
            (0.5 - 0.5 * cos(2.0 * PI * i / (WIN - 1))).pow(0.85)
        }

        private val cosTable = DoubleArray(NFFT / 2) { k -> cos(-2.0 * PI * k / NFFT) }
        private val sinTable = DoubleArray(NFFT / 2) { k -> sin(-2.0 * PI * k / NFFT) }
        private val bitReversed = IntArray(NFFT) { i ->
            var r = 0
            var x = i
            var b = 1
            while (b < NFFT) {
                r = (r shl 1) or (x and 1)
                x = x ushr 1
                b = b shl 1
            }
            r
        }
    }

    private class MelFilter(val startBin: Int, val weights: DoubleArray)

    private val melBank: Array<MelFilter> = buildMelBank(highFrequency)
    private var pending = FloatArray(0)
    private val re = DoubleArray(NFFT)
    private val im = DoubleArray(NFFT)
    private val power = DoubleArray(NFFT / 2)

    private fun buildMelBank(highFreq: Double): Array<MelFilter> {
        val lo = hzToMel(20.0)
        val hi = hzToMel(highFreq)
        val step = (hi - lo) / (MELS + 1)
        return Array(MELS) { m ->
            val l = lo + m * step
            val c = lo + (m + 1) * step
            val r = lo + (m + 2) * step
            val bins = ArrayList<Int>()
            val weights = ArrayList<Double>()
            for (k in 0 until NFFT / 2) {
                val f = hzToMel(k.toDouble() * SAMPLE_RATE / NFFT)
                val v = min((f - l) / (c - l), (r - f) / (r - c))
                if (v > 0.0) {
                    bins.add(k)
                    weights.add(v)
                }
            }
            MelFilter(
                startBin = bins.firstOrNull() ?: 0,
                weights = weights.toDoubleArray()
            )
        }
    }

    /** Accepts 16 kHz mono float samples in [-1, 1] and returns newly completed 80-dim log-mel frames. */
    fun push(samples: FloatArray): List<FloatArray> {
        if (samples.isEmpty()) return emptyList()
        val combined = FloatArray(pending.size + samples.size)
        pending.copyInto(combined, 0)
        samples.copyInto(combined, pending.size)

        val frames = ArrayList<FloatArray>()
        var offset = 0
        while (offset + WIN <= combined.size) {
            frames.add(computeFrame(combined, offset))
            offset += HOP
        }
        pending = if (offset < combined.size) {
            combined.copyOfRange(offset, combined.size)
        } else {
            FloatArray(0)
        }
        return frames
    }

    fun reset() {
        pending = FloatArray(0)
    }

    private fun computeFrame(buf: FloatArray, offset: Int): FloatArray {
        // 1. Per-frame DC removal
        var mean = 0.0
        for (i in 0 until WIN) mean += buf[offset + i].toDouble()
        mean /= WIN

        // 2. Pre-emphasis (0.97) + Povey window + zero-padding to 512
        var prev = buf[offset].toDouble() - mean
        re[0] = (prev - PRE_EMPHASIS * prev) * poveyWindow[0]
        for (i in 1 until WIN) {
            val cur = buf[offset + i].toDouble() - mean
            re[i] = (cur - PRE_EMPHASIS * prev) * poveyWindow[i]
            prev = cur
        }
        for (i in WIN until NFFT) re[i] = 0.0
        im.fill(0.0)

        // 3. In-place radix-2 FFT
        fft(re, im)

        // 4. Power spectrum (lower half)
        for (k in 0 until NFFT / 2) {
            power[k] = re[k] * re[k] + im[k] * im[k]
        }

        // 5. Log-Mel filterbank projection
        val out = FloatArray(MELS)
        for (m in 0 until MELS) {
            val filter = melBank[m]
            var energy = 0.0
            val w = filter.weights
            val start = filter.startBin
            for (j in w.indices) {
                energy += power[start + j] * w[j]
            }
            out[m] = ln(max(energy, EPS)).toFloat()
        }
        return out
    }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        for (i in 0 until NFFT) {
            val j = bitReversed[i]
            if (i < j) {
                val tmp = re[i]
                re[i] = re[j]
                re[j] = tmp
            }
        }
        var len = 2
        while (len <= NFFT) {
            val half = len ushr 1
            val stride = NFFT / len
            var a = 0
            while (a < NFFT) {
                for (k in 0 until half) {
                    val idx1 = a + k
                    val idx2 = idx1 + half
                    val wr = cosTable[k * stride]
                    val wi = sinTable[k * stride]
                    val xr = re[idx2] * wr - im[idx2] * wi
                    val xi = re[idx2] * wi + im[idx2] * wr
                    re[idx2] = re[idx1] - xr
                    im[idx2] = im[idx1] - xi
                    re[idx1] += xr
                    im[idx1] += xi
                }
                a += len
            }
            len = len shl 1
        }
    }
}
