package com.tilawa.android

import com.tilawa.android.engine.FbankExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class FbankExtractorTest {
    @Test
    fun producesExpectedFrameCountAndFiniteFeatures() {
        val extractor = FbankExtractor()
        // 1 second of 440 Hz sine wave at 16 kHz -> (16000 - 400) / 160 + 1 = 98 frames
        val samples = FloatArray(16000) { i ->
            (0.25 * sin(2.0 * PI * 440.0 * i / 16000.0)).toFloat()
        }
        val frames = extractor.push(samples)
        assertEquals(98, frames.size)
        assertEquals(FbankExtractor.MELS, frames.first().size)
        assertTrue(frames.all { frame -> frame.all { it.isFinite() } })
    }
}
