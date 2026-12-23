package com.soundmasterpro.audio.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.core.content.ContextCompat
import com.soundmasterpro.audio.engine.DspMath
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Reads REAL playback output FFT and waveform energy from Android's official Visualizer API
 * so the spectrum graph and dB meters react when external apps (YouTube/Spotify/TikTok) play audio.
 *
 * Does NOT record from the microphone or generate fake animations.
 */
class SystemAudioVisualizer(private val context: Context) {

    private var visualizer: Visualizer? = null
    private var attachedSessionId: Int = -1
    private val smoothBins = FloatArray(64)

    fun hasPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isRunning(): Boolean = visualizer != null

    fun start(
        sessionId: Int,
        onFrame: (bins: FloatArray, rmsDb: Float, peakDb: Float, hasSignal: Boolean) -> Unit,
        onStatus: (active: Boolean, message: String) -> Unit
    ) {
        if (!hasPermission()) {
            stop()
            onStatus(false, "กดอนุญาตเพื่อดูกราฟเสียงจริงจากแอปอื่น (ไม่ได้บันทึกเสียงไมค์)")
            return
        }

        if (visualizer != null && attachedSessionId == sessionId) {
            return
        }
        stop()

        try {
            val vz = Visualizer(sessionId)
            val range = Visualizer.getCaptureSizeRange()
            val desiredSize = 1024.coerceIn(range[0], range[1])
            vz.enabled = false
            vz.captureSize = desiredSize

            var lastRmsDb = -96f
            var lastPeakDb = -96f
            var lastHasSignal = false

            val listener = object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(
                    v: Visualizer?,
                    waveform: ByteArray?,
                    samplingRate: Int
                ) {
                    if (waveform == null || waveform.isEmpty()) return
                    var sumSq = 0.0
                    var peak = 0f
                    for (b in waveform) {
                        val s = ((b.toInt() and 0xFF) - 128) / 128f
                        val a = abs(s)
                        if (a > peak) peak = a
                        sumSq += (s * s).toDouble()
                    }
                    val rms = sqrt(sumSq / waveform.size).toFloat()
                    lastHasSignal = peak > 0.006f
                    lastRmsDb = if (rms <= 1e-5f) -96f else max(-96f, 20f * log10(rms))
                    lastPeakDb = if (peak <= 1e-5f) -96f else max(-96f, 20f * log10(peak))
                }

                override fun onFftDataCapture(
                    v: Visualizer?,
                    fft: ByteArray?,
                    samplingRate: Int
                ) {
                    if (fft == null || fft.size < 4) return
                    val halfCount = fft.size / 2
                    val nyquistHz = if (samplingRate > 0) (samplingRate / 1000f) / 2f else 24000f
                    val out = FloatArray(64)

                    var maxBin = 0f
                    for (i in 0 until 64) {
                        val f0 = DspMath.normToLogFreq(i / 64f, 30f, 16000f)
                        val f1 = DspMath.normToLogFreq((i + 1) / 64f, 30f, 16000f)
                        val idx0 = ((f0 / nyquistHz) * halfCount).toInt().coerceIn(1, halfCount - 1)
                        val idx1 = ((f1 / nyquistHz) * halfCount).toInt().coerceIn(idx0, halfCount - 1)

                        var mag = 0f
                        for (k in idx0..idx1) {
                            val re = fft[2 * k].toFloat()
                            val im = fft[2 * k + 1].toFloat()
                            val m = hypot(re, im) / 128f
                            if (m > mag) mag = m
                        }

                        val scaled = (sqrt(mag.toDouble()).toFloat() * 1.15f).coerceIn(0f, 1f)
                        val prev = smoothBins[i]
                        val next = if (scaled > prev) {
                            prev + (scaled - prev) * 0.65f
                        } else {
                            prev * 0.80f
                        }
                        smoothBins[i] = if (next < 0.004f) 0f else next
                        out[i] = smoothBins[i]
                        if (out[i] > maxBin) maxBin = out[i]
                    }

                    onFrame(out, lastRmsDb, lastPeakDb, lastHasSignal || maxBin > 0.02f)
                }
            }

            val rate = (Visualizer.getMaxCaptureRate() / 2).coerceAtLeast(1000)
            vz.setDataCaptureListener(listener, rate, true, true)
            vz.enabled = true

            visualizer = vz
            attachedSessionId = sessionId
            onStatus(true, "กำลังอ่านกราฟเสียงจริงจากเครื่อง (Session #$sessionId)")
        } catch (_: Exception) {
            stop()
            onStatus(false, "รุ่นมือถือนี้ไม่อนุญาตให้อ่านกราฟเสียงจาก Session #$sessionId (ใช้กราฟในเครื่องเล่นของแอปได้)")
        }
    }

    fun stop() {
        try {
            visualizer?.setDataCaptureListener(null, 0, false, false)
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Exception) {
            // ignore vendor HAL release quirks
        }
        visualizer = null
        attachedSessionId = -1
        for (i in smoothBins.indices) smoothBins[i] = 0f
    }
}
