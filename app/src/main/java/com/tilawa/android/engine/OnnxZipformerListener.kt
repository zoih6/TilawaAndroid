package com.tilawa.android.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.exp
import kotlin.math.min

/**
 * Streaming Zipformer2 ONNX acoustic listener for Android.
 * Faithfully mirrors `packages/tilawa-core/src/runtime/listener.ts`:
 * - Streams 80-dim FBANK frames into sliding windows of 45 frames (shift = 32 frames -> 8 output frames at 40 ms each).
 * - Maintains all 74 (lite) or 98 (full) recurrent ONNX state tensors across windows.
 * - Performs greedy CTC decoding over the 38-token `tilawa-atomic-v3` vocabulary.
 */
class OnnxZipformerListener(
    private val tier: ModelTierSpec,
    modelFile: File,
    intraOpThreads: Int = 2
) : AutoCloseable {

    private val manifest = tier.manifest
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val fbank = FbankExtractor(FbankExtractor.SAMPLE_RATE / 2.0 + manifest.fbank.highFreq)

    private val vocabSize = manifest.vocabSize
    private val tokens = manifest.tokens
    private val windowSize = manifest.window
    private val shiftSize = manifest.shift
    private val mels = manifest.fbank.mels

    private val stateTensors = LinkedHashMap<String, OnnxTensor>()
    private val featureBuffer = ArrayList<FloatArray>()
    private var outFrames = 0
    private var prevTokenId = 0
    private var openPhoneme: DecodedPhoneme? = null
    private var carried = false

    init {
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(intraOpThreads.coerceIn(1, 4))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        session = env.createSession(modelFile.absolutePath, opts)
        resetStates()
    }

    fun resetStates() {
        stateTensors.values.forEach { it.close() }
        stateTensors.clear()
        for (spec in manifest.states) {
            val shape = spec.shape.map { it.toLong() }.toLongArray()
            val total = shape.fold(1L) { acc, v -> acc * v }.toInt()
            val tensor = if (spec.dtype == "int64") {
                OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(total)), shape)
            } else {
                OnnxTensor.createTensor(env, FloatBuffer.wrap(FloatArray(total)), shape)
            }
            stateTensors[spec.name] = tensor
        }
        fbank.reset()
        featureBuffer.clear()
        outFrames = 0
        prevTokenId = 0
        openPhoneme = null
        carried = false
    }

    /** Runs one silence warmup window to verify ONNX Runtime execution before the user starts reciting. */
    fun warmup() {
        val silence = FloatArray(FbankExtractor.SAMPLE_RATE / 2) // 0.5 s
        push(silence)
        resetStates()
    }

    /** Pushes 16 kHz mono float samples and returns decoded phoneme evidence if at least one window completed. */
    fun push(samples: FloatArray): PhonemeEvidence? {
        val newFrames = fbank.push(samples)
        if (newFrames.isEmpty()) return null
        featureBuffer.addAll(newFrames)

        val startFrame = outFrames
        val emitted = ArrayList<DecodedPhoneme>()

        while (featureBuffer.size >= windowSize) {
            val window = featureBuffer.subList(0, windowSize)
            val keep = shiftSize / 4 // 32 fbank frames (10 ms) -> 8 CTC frames (40 ms)
            runWindow(window, keep, emitted)
            repeat(shiftSize) { featureBuffer.removeAt(0) }
        }

        return if (outFrames > startFrame) {
            PhonemeEvidence(
                startFrame = startFrame,
                endFrame = outFrames,
                frameMs = manifest.frameMs,
                phonemes = emitted
            )
        } else null
    }

    /** Pads remaining buffered frames and drains any open CTC phoneme. */
    fun end(): PhonemeEvidence? {
        val startFrame = outFrames
        val emitted = ArrayList<DecodedPhoneme>()

        if (featureBuffer.isNotEmpty()) {
            val padFrame = FloatArray(mels) { manifest.fbank.padValue }
            val padded = ArrayList<FloatArray>(windowSize)
            padded.addAll(featureBuffer)
            while (padded.size < windowSize) padded.add(padFrame)
            val keep = maxOf(1, (featureBuffer.size + 3) / 4)
            runWindow(padded, keep, emitted)
            featureBuffer.clear()
        }

        openPhoneme?.let {
            emitted.add(it)
            openPhoneme = null
        }

        return if (outFrames > startFrame || emitted.isNotEmpty()) {
            PhonemeEvidence(
                startFrame = startFrame,
                endFrame = outFrames,
                frameMs = manifest.frameMs,
                phonemes = emitted
            )
        } else null
    }

    private fun runWindow(
        window: List<FloatArray>,
        keepFrames: Int,
        outPhonemes: MutableList<DecodedPhoneme>
    ) {
        val flat = FloatArray(windowSize * mels)
        for (i in 0 until windowSize) {
            window[i].copyInto(flat, i * mels)
        }

        val xTensor = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(flat),
            longArrayOf(1L, windowSize.toLong(), mels.toLong())
        )

        val inputs = HashMap<String, OnnxTensor>(stateTensors.size + 1)
        inputs["x"] = xTensor
        inputs.putAll(stateTensors)

        val result = session.run(inputs)
        try {
            // Update recurrent streaming states from `new_<name>` outputs
            for (spec in manifest.states) {
                val outName = "new_${spec.name}"
                val optVal = result.get(outName)
                if (optVal.isPresent) {
                    val outTensor = optVal.get() as OnnxTensor
                    val cloned = cloneTensor(outTensor, spec.dtype)
                    stateTensors.put(spec.name, cloned)?.close()
                }
            }

            // Greedy CTC decoding over `log_probs` [1, 8, 38]
            val lpTensor = result.get("log_probs").get() as OnnxTensor
            val lpBuf = lpTensor.floatBuffer
            val lpArray = FloatArray(lpBuf.remaining())
            lpBuf.get(lpArray)

            val availableFrames = lpArray.size / vocabSize
            val n = min(keepFrames, availableFrames)

            for (t in 0 until n) {
                val baseIdx = t * vocabSize
                var bestId = 0
                var bestLogProb = Float.NEGATIVE_INFINITY
                for (v in 0 until vocabSize) {
                    val lp = lpArray[baseIdx + v]
                    if (lp > bestLogProb) {
                        bestLogProb = lp
                        bestId = v
                    }
                }
                val prob = exp(bestLogProb.toDouble()).toFloat().coerceIn(0f, 1f)
                val frame = outFrames + t

                if (bestId != 0 && bestId == prevTokenId && openPhoneme != null) {
                    openPhoneme = openPhoneme!!.copy(
                        endFrame = frame,
                        conf = maxOf(openPhoneme!!.conf, prob)
                    )
                } else if (!(bestId != 0 && bestId == prevTokenId && carried)) {
                    openPhoneme?.let { outPhonemes.add(it) }
                    openPhoneme = if (bestId != 0 && bestId - 1 < tokens.length) {
                        DecodedPhoneme(
                            p = tokens[bestId - 1],
                            startFrame = frame,
                            endFrame = frame,
                            conf = prob
                        )
                    } else {
                        null
                    }
                    carried = false
                }
                if (bestId != prevTokenId) carried = false
                prevTokenId = bestId
            }

            // Emit open phoneme at window boundary so downstream tracker updates immediately
            openPhoneme?.let {
                outPhonemes.add(it)
                carried = true
            }

            outFrames += n
        } finally {
            result.close()
            xTensor.close()
        }
    }

    private fun cloneTensor(src: OnnxTensor, dtype: String): OnnxTensor {
        val shape = src.info.shape
        return if (dtype == "int64") {
            val buf = src.longBuffer
            val copy = LongArray(buf.remaining())
            buf.get(copy)
            OnnxTensor.createTensor(env, LongBuffer.wrap(copy), shape)
        } else {
            val buf = src.floatBuffer
            val copy = FloatArray(buf.remaining())
            buf.get(copy)
            OnnxTensor.createTensor(env, FloatBuffer.wrap(copy), shape)
        }
    }

    override fun close() {
        stateTensors.values.forEach { it.close() }
        stateTensors.clear()
        session.close()
    }
}
