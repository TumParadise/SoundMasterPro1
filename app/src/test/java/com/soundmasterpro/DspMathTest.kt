package com.soundmasterpro

import com.soundmasterpro.audio.engine.BassSettings
import com.soundmasterpro.audio.engine.BuiltInPresets
import com.soundmasterpro.audio.engine.DspMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DspMathTest {

    @Test
    fun isoBands31LengthAndEndpointsAreValid() {
        assertEquals(31, DspMath.ISO_BANDS_31.size)
        assertEquals(20f, DspMath.ISO_BANDS_31.first(), 0.001f)
        assertEquals(20000f, DspMath.ISO_BANDS_31.last(), 0.001f)
        assertEquals(10, DspMath.activeIndices(10).size)
        assertEquals(20, DspMath.activeIndices(20).size)
        assertEquals(31, DspMath.activeIndices(31).size)
    }

    @Test
    fun dbToLinearMatchesReferenceValues() {
        assertEquals(1f, DspMath.dbToLinear(0f), 0.001f)
        assertEquals(2f, DspMath.dbToLinear(6.0206f), 0.01f)
        assertEquals(0.5f, DspMath.dbToLinear(-6.0206f), 0.01f)
        assertEquals(0f, DspMath.dbToLinear(-96f), 0.0001f)
    }

    @Test
    fun balanceGainsAttenuateOppositeChannel() {
        val (lCenter, rCenter) = DspMath.computeBalanceGains(0f)
        assertEquals(1f, lCenter, 0.001f)
        assertEquals(1f, rCenter, 0.001f)

        val (lLeft, rLeft) = DspMath.computeBalanceGains(-0.5f)
        assertEquals(1f, lLeft, 0.001f)
        assertEquals(0.5f, rLeft, 0.001f)

        val (lRight, rRight) = DspMath.computeBalanceGains(0.6f)
        assertEquals(0.4f, lRight, 0.001f)
        assertEquals(1f, rRight, 0.001f)
    }

    @Test
    fun autoHeadroomEngagesOnlyAboveThreshold() {
        val flat = List(31) { 0f }
        assertEquals(0f, DspMath.computeAutoHeadroomDb(flat, false, BassSettings(), false, 0, 0f), 0.001f)

        val boosted = List(31) { 10f }
        val hr = DspMath.computeAutoHeadroomDb(
            bands31Db = boosted,
            eqBypass = false,
            bass = BassSettings(enabled = true, boostDb = 8f, subBassDb = 6f, punchDb = 4f),
            loudnessEnabled = true,
            loudnessLevelDb = 6,
            preampDb = 3f
        )
        assertTrue("Expected negative headroom protection, got $hr", hr < -3f)
        assertTrue("Expected headroom clamped >= -14 dB, got $hr", hr >= -14f)
    }

    @Test
    fun responseCurveIsFlatAtZeroAndReflectsBypass() {
        val flatCurve = DspMath.computeResponseCurve(
            sampleRate = 48000f,
            bands31Db = List(31) { 0f },
            eqBypass = false,
            bass = BassSettings(enabled = false),
            trebleVolumeDb = 0f,
            points = 64
        )
        assertTrue(flatCurve.all { abs(it) < 0.05f })

        val eqBoost = MutableList(31) { 0f }.apply { this[17] = 9f } // 1 kHz
        val activeCurve = DspMath.computeResponseCurve(48000f, eqBoost, false, BassSettings(), 0f, 64)
        val bypassedCurve = DspMath.computeResponseCurve(48000f, eqBoost, true, BassSettings(), 0f, 64)

        assertTrue("Expected peak boost near 1 kHz", (activeCurve.maxOrNull() ?: 0f) > 7f)
        assertTrue("Bypassed EQ curve should remain flat", bypassedCurve.all { abs(it) < 0.05f })
    }

    @Test
    fun builtInPresetsCountAndRangesAreValid() {
        assertEquals(13, BuiltInPresets.all.size)
        BuiltInPresets.all.forEach { preset ->
            assertEquals("Preset ${preset.id} must have 31 bands", 31, preset.bands31Db.size)
            assertTrue(
                "Preset ${preset.id} bands must stay in [-12, 12] dB",
                preset.bands31Db.all { it in -12f..12f }
            )
        }
    }

    @Test
    fun nearestIsoBandIndexMapsHardwareFrequencies() {
        assertEquals(0, DspMath.nearestIsoBandIndex(15f))
        assertEquals(5, DspMath.nearestIsoBandIndex(60f))   // near 63 Hz
        assertEquals(17, DspMath.nearestIsoBandIndex(910f)) // near 1000 Hz
        assertEquals(26, DspMath.nearestIsoBandIndex(8200f)) // near 8000 Hz
        assertEquals(30, DspMath.nearestIsoBandIndex(24000f))
    }
}
