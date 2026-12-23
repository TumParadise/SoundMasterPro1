package com.soundmasterpro.audio.engine

import kotlin.math.*

object DspMath {
    val ISO_BANDS_31 = floatArrayOf(
        20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f, 200f, 250f, 315f, 400f, 500f, 630f,
        800f, 1000f, 1250f, 1600f, 2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f,
        12500f, 16000f, 20000f
    )

    val INDICES_10 = intArrayOf(2, 5, 8, 11, 14, 17, 20, 23, 26, 29)
    val INDICES_20 = intArrayOf(0, 2, 4, 5, 7, 8, 10, 11, 13, 14, 16, 17, 19, 20, 22, 23, 25, 26, 28, 30)

    fun activeIndices(mode: Int): IntArray = when (mode) {
        10 -> INDICES_10
        20 -> INDICES_20
        else -> IntArray(31) { it }
    }

    fun nearestIsoBandIndex(freqHz: Float): Int {
        val target = ln(freqHz.coerceIn(20f, 20000f).toDouble())
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        for (i in ISO_BANDS_31.indices) {
            val d = abs(ln(ISO_BANDS_31[i].toDouble()) - target)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun formatFreq(hz: Float): String {
        return if (hz >= 1000f) {
            val k = hz / 1000f
            if (k == k.toInt().toFloat()) "${k.toInt()}k" else String.format(java.util.Locale.US, "%.1fk", k).replace(".0k", "k")
        } else {
            if (hz == hz.toInt().toFloat()) "${hz.toInt()}" else String.format(java.util.Locale.US, "%.1f", hz)
        }
    }

    fun formatDb(db: Float): String {
        if (!db.isFinite() || db <= -90f) return "-∞ dB"
        val r = if (abs(db) < 0.05f) 0f else db
        val sign = if (r > 0f) "+" else ""
        return String.format(java.util.Locale.US, "%s%.1f dB", sign, r)
    }

    fun dbToLinear(db: Float): Float {
        if (!db.isFinite() || db <= -96f) return 0f
        return 10f.pow(db.coerceIn(-96f, 36f) / 20f)
    }

    fun computeBalanceGains(balance: Float): Pair<Float, Float> {
        val b = balance.coerceIn(-1f, 1f)
        val left = if (b > 0f) 1f - b else 1f
        val right = if (b < 0f) 1f + b else 1f
        return left to right
    }

    fun computeAutoHeadroomDb(
        bands31Db: List<Float>,
        eqBypass: Boolean,
        bass: BassSettings,
        loudnessEnabled: Boolean,
        loudnessLevelDb: Int,
        preampDb: Float
    ): Float {
        val eqMax = if (eqBypass) 0f else (bands31Db.maxOrNull() ?: 0f).coerceAtLeast(0f)
        val bassMax = if (bass.enabled) {
            max(0f, bass.boostDb * 0.65f + max(0f, bass.subBassDb) * 0.35f + max(0f, bass.punchDb) * 0.25f)
        } else 0f
        val loudAdd = if (loudnessEnabled) loudnessLevelDb * 0.45f else 0f
        val peakEst = max(0f, eqMax * 0.55f + bassMax * 0.4f + loudAdd + max(0f, preampDb) * 0.4f)
        return if (peakEst <= 3f) 0f else (-(peakEst - 3f)).coerceIn(-14f, 0f)
    }

    fun freqToLogNorm(freqHz: Float, minHz: Float = 20f, maxHz: Float = 20000f): Float {
        val f = freqHz.coerceIn(minHz, maxHz)
        return (ln(f / minHz) / ln(maxHz / minHz)).coerceIn(0f, 1f)
    }

    fun normToLogFreq(norm: Float, minHz: Float = 20f, maxHz: Float = 20000f): Float {
        val t = norm.coerceIn(0f, 1f)
        return minHz * (maxHz / minHz).pow(t)
    }

    data class Coeffs(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    fun peakingCoeffs(sampleRate: Float, freqHz: Float, q: Float, gainDb: Float): Coeffs {
        val sr = sampleRate.toDouble().coerceIn(8000.0, 192000.0)
        val f0 = freqHz.toDouble().coerceIn(10.0, sr * 0.49)
        val safeQ = q.toDouble().coerceIn(0.1, 20.0)
        val a = 10.0.pow(gainDb.toDouble().coerceIn(-24.0, 24.0) / 40.0)
        val w = 2.0 * PI * f0 / sr
        val alpha = sin(w) / (2.0 * safeQ)
        val cosW = cos(w)
        val a0 = 1.0 + alpha / a
        return Coeffs(
            (1.0 + alpha * a) / a0,
            (-2.0 * cosW) / a0,
            (1.0 - alpha * a) / a0,
            (-2.0 * cosW) / a0,
            (1.0 - alpha / a) / a0
        )
    }

    fun shelfCoeffs(isHigh: Boolean, sampleRate: Float, freqHz: Float, q: Float, gainDb: Float): Coeffs {
        val sr = sampleRate.toDouble().coerceIn(8000.0, 192000.0)
        val f0 = freqHz.toDouble().coerceIn(10.0, sr * 0.49)
        val safeQ = q.toDouble().coerceIn(0.1, 20.0)
        val a = 10.0.pow(gainDb.toDouble().coerceIn(-24.0, 24.0) / 40.0)
        val sqrtA = sqrt(a)
        val w = 2.0 * PI * f0 / sr
        val alpha = sin(w) / (2.0 * safeQ)
        val cosW = cos(w)
        val two = 2.0 * sqrtA * alpha
        return if (!isHigh) {
            val a0 = (a + 1) + (a - 1) * cosW + two
            Coeffs(
                (a * ((a + 1) - (a - 1) * cosW + two)) / a0,
                (2 * a * ((a - 1) - (a + 1) * cosW)) / a0,
                (a * ((a + 1) - (a - 1) * cosW - two)) / a0,
                (-2 * ((a - 1) + (a + 1) * cosW)) / a0,
                ((a + 1) + (a - 1) * cosW - two) / a0
            )
        } else {
            val a0 = (a + 1) - (a - 1) * cosW + two
            Coeffs(
                (a * ((a + 1) + (a - 1) * cosW + two)) / a0,
                (-2 * a * ((a - 1) + (a + 1) * cosW)) / a0,
                (a * ((a + 1) + (a - 1) * cosW - two)) / a0,
                (2 * ((a - 1) - (a + 1) * cosW)) / a0,
                ((a + 1) - (a - 1) * cosW - two) / a0
            )
        }
    }

    private fun evalMagDb(c: Coeffs, sr: Float, f: Float): Float {
        val w = 2.0 * PI * f.toDouble() / sr.toDouble()
        val c1 = cos(w); val s1 = sin(w)
        val c2 = cos(2 * w); val s2 = sin(2 * w)
        val numR = c.b0 + c.b1 * c1 + c.b2 * c2
        val numI = -(c.b1 * s1 + c.b2 * s2)
        val denR = 1.0 + c.a1 * c1 + c.a2 * c2
        val denI = -(c.a1 * s1 + c.a2 * s2)
        val denSq = denR * denR + denI * denI
        if (denSq <= 1e-18) return 0f
        val mag = sqrt((numR * numR + numI * numI) / denSq)
        return (20.0 * log10(max(1e-6, mag))).toFloat().coerceIn(-36f, 36f)
    }

    fun computeResponseCurve(
        sampleRate: Float,
        bands31Db: List<Float>,
        eqBypass: Boolean,
        bass: BassSettings,
        trebleVolumeDb: Float,
        points: Int = 96
    ): FloatArray {
        val filters = mutableListOf<Coeffs>()
        if (!eqBypass) {
            for (i in ISO_BANDS_31.indices) {
                val g = bands31Db.getOrElse(i) { 0f }
                if (abs(g) >= 0.05f) filters.add(peakingCoeffs(sampleRate, ISO_BANDS_31[i], 4.318f, g))
            }
        }
        if (bass.enabled) {
            val scale = (bass.mixPct / 100f).coerceIn(0f, 1f)
            val shelfDb = (bass.boostDb * 0.65f + bass.subBassDb) * scale
            if (abs(shelfDb) >= 0.05f) {
                filters.add(shelfCoeffs(false, sampleRate, max(35f, bass.frequencyHz * 0.85f), 0.707f, shelfDb.coerceIn(-18f, 18f)))
            }
            val punchDb = (bass.punchDb + bass.boostDb * 0.35f) * scale
            if (abs(punchDb) >= 0.05f) {
                filters.add(peakingCoeffs(sampleRate, bass.frequencyHz, bass.q, punchDb.coerceIn(-18f, 18f)))
            }
        }
        if (abs(trebleVolumeDb) >= 0.05f) {
            filters.add(shelfCoeffs(true, sampleRate, 8000f, 0.707f, trebleVolumeDb))
        }
        return FloatArray(points) { idx ->
            val f = normToLogFreq(idx.toFloat() / (points - 1))
            var sum = 0f
            for (c in filters) sum += evalMagDb(c, sampleRate, f)
            sum.coerceIn(-30f, 30f)
        }
    }
}
