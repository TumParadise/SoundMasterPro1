package com.soundmasterpro.audio.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Build
import androidx.annotation.RequiresApi
import com.soundmasterpro.audio.engine.DspMath
import com.soundmasterpro.audio.engine.StudioUiState
import com.soundmasterpro.audio.engine.SystemFxStatus
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Controls official Android AudioEffect processors on the global output mix (session 0, where
 * permitted by OEM such as ColorOS 15 / Android 15) and on external app sessions announced via
 * AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.
 *
 * Strategy:
 * 1) Android 9–15 (API 28+): Prefer DynamicsProcessing (31-band PreEq + Input Gain + Brickwall Limiter)
 *    with elevated priority so it can compete cleanly on modern OEM audio HALs.
 * 2) Fallback: Equalizer + BassBoost + LoudnessEnhancer + Virtualizer.
 *
 * Does NOT use Accessibility Service, microphone recording, or root.
 */
class SystemAudioEffectController(private val context: Context) {

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var preEq: DynamicsProcessing.Eq? = null

    private var eq: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudness: LoudnessEnhancer? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: android.media.audiofx.PresetReverb? = null
    private var wide: Virtualizer? = null

    /** Echo button: hall reverb plus stereo widening on the global mix, where the phone allows it. */
    fun applySpace(on: Boolean) {
        runCatching {
            if (on && reverb == null) reverb = android.media.audiofx.PresetReverb(EFFECT_PRIORITY, 0).apply {
                preset = android.media.audiofx.PresetReverb.PRESET_LARGEHALL
            }
            reverb?.enabled = on
        }
        runCatching {
            if (on && wide == null) wide = Virtualizer(EFFECT_PRIORITY, 0).apply { setStrength(1000.toShort()) }
            wide?.enabled = on
        }
    }

    private var attachedSessionId: Int = -1
    private var usingDynamics = false
    private var externalSessionId: Int? = null
    private var externalPackageName: String? = null
    private var receiverRegistered = false
    private var onSessionChanged: ((SystemFxStatus) -> Unit)? = null
    private var lastState: StudioUiState? = null

    private val isoUpperCutoffs: FloatArray = FloatArray(31) { i ->
        if (i < 30) {
            sqrt(DspMath.ISO_BANDS_31[i] * DspMath.ISO_BANDS_31[i + 1])
        } else {
            20000f
        }
    }

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val sid = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR_BAD_VALUE)
            val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)
            if (sid <= 0 || pkg == context.packageName) return

            when (action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    externalSessionId = sid
                    externalPackageName = pkg
                    val state = lastState
                    if (state != null && state.systemFxEnabled && !state.isPlaying) {
                        val status = attachAndApply(sid, state)
                        onSessionChanged?.invoke(status)
                    }
                }
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    if (externalSessionId == sid) {
                        externalSessionId = null
                        externalPackageName = null
                        val state = lastState
                        if (state != null && state.systemFxEnabled && !state.isPlaying) {
                            val status = attachAndApply(0, state)
                            onSessionChanged?.invoke(status)
                        }
                    }
                }
            }
        }
    }

    fun startListening(callback: (SystemFxStatus) -> Unit) {
        onSessionChanged = callback
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(sessionReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(sessionReceiver, filter)
            }
            receiverRegistered = true
        } catch (_: Exception) {
            receiverRegistered = false
        }
    }

    fun applyState(state: StudioUiState, forceReattach: Boolean = false): SystemFxStatus {
        lastState = state
        if (!state.systemFxEnabled) {
            releaseEffects()
            return SystemFxStatus(
                enabled = false,
                message = "ปิด System FX แล้ว (ปรับเสียงเฉพาะใน Built-in Player)"
            )
        }

        // Avoid double-EQ when the app's own Built-in C++ DSP Player is actively running
        if (state.isPlaying) {
            releaseEffects()
            return SystemFxStatus(
                enabled = true,
                pausedForBuiltIn = true,
                message = "กำลังใช้ C++ DSP 31 แบนด์กับ Built-in Player (พัก System FX ชั่วคราวเพื่อไม่ให้เสียงซ้อน)"
            )
        }

        val targetSession = externalSessionId ?: 0
        if (forceReattach || attachedSessionId != targetSession) {
            return attachAndApply(targetSession, state)
        }
        return pushParameters(state)
    }

    private fun attachAndApply(sessionId: Int, state: StudioUiState): SystemFxStatus {
        releaseEffects()

        // Prefer modern DynamicsProcessing (API 28+, true 31-band EQ + Limiter + Input Gain)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (tryAttachDynamicsProcessing(sessionId)) {
                attachedSessionId = sessionId
                usingDynamics = true
                return pushParameters(state)
            }
        }

        // Fallback: legacy Equalizer + BassBoost + LoudnessEnhancer + Virtualizer
        var eqBands = 0
        var bassOk = false
        var loudOk = false
        var virtOk = false

        try {
            val instance = Equalizer(EFFECT_PRIORITY, sessionId)
            eq = instance
            eqBands = instance.numberOfBands.toInt()
        } catch (_: Exception) {
            eq = null
        }

        try {
            val instance = BassBoost(EFFECT_PRIORITY, sessionId)
            bassBoost = instance
            bassOk = instance.strengthSupported
        } catch (_: Exception) {
            bassBoost = null
        }

        try {
            val instance = LoudnessEnhancer(sessionId)
            loudness = instance
            loudOk = true
        } catch (_: Exception) {
            loudness = null
        }

        try {
            val instance = Virtualizer(EFFECT_PRIORITY, sessionId)
            virtualizer = instance
            virtOk = instance.strengthSupported
        } catch (_: Exception) {
            virtualizer = null
        }

        attachedSessionId = if (eq != null || bassBoost != null || loudness != null || virtualizer != null) {
            sessionId
        } else {
            -1
        }
        usingDynamics = false

        if (attachedSessionId < 0) {
            return SystemFxStatus(
                enabled = true,
                attached = false,
                sessionId = -1,
                message = "ระบบ Android ${Build.VERSION.RELEASE} บล็อกการแก้เสียงแอปอื่นผ่าน Session $sessionId — แนะนำใช้ Built-in Player (C++ DSP 31 แบนด์) หรือแอปเพลงที่เปิด Equalizer Session"
            )
        }

        return pushParameters(state).copy(
            eqBandCount = eqBands,
            bassSupported = bassOk,
            loudnessSupported = loudOk,
            virtualizerSupported = virtOk
        )
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun tryAttachDynamicsProcessing(sessionId: Int): Boolean {
        return try {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                true, 31,   // PreEq 31 ISO bands
                false, 0,   // MBC
                false, 0,   // PostEq
                true        // Brickwall Limiter
            ).build()
            val dp = DynamicsProcessing(EFFECT_PRIORITY, sessionId, cfg)
            val eqStage = DynamicsProcessing.Eq(true, true, 31)
            for (i in 0 until 31) {
                val band = eqStage.getBand(i)
                band.setEnabled(true)
                band.setCutoffFrequency(isoUpperCutoffs[i])
                band.setGain(0f)
            }
            dynamicsProcessing = dp
            preEq = eqStage
            true
        } catch (_: Exception) {
            try { dynamicsProcessing?.release() } catch (_: Exception) {}
            dynamicsProcessing = null
            preEq = null
            false
        }
    }

    private fun pushParameters(state: StudioUiState): SystemFxStatus {
        if (usingDynamics && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val dp = dynamicsProcessing
            val eqStage = preEq
            if (dp != null && eqStage != null) {
                return pushDynamicsProcessing(dp, eqStage, state)
            }
        }
        return pushLegacyEffects(state)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun pushDynamicsProcessing(
        dp: DynamicsProcessing,
        eqStage: DynamicsProcessing.Eq,
        state: StudioUiState
    ): SystemFxStatus {
        return try {
            val active = state.dspEnabled && !state.volume.muted
            dp.setEnabled(active)

            // Input gain = preamp + auto-headroom + loudness boost (clamped safely)
            val headroomDb = if (state.volume.autoHeadroom) {
                DspMath.computeAutoHeadroomDb(
                    state.bands31Db, state.eqBypass, state.bass,
                    state.volume.loudnessEnabled, state.volume.loudnessLevelDb, state.volume.preampDb
                )
            } else 0f
            val loudDb = if (state.volume.loudnessEnabled) state.volume.loudnessLevelDb.toFloat() else 0f
            val inputGainDb = if (state.volume.muted) {
                -60f
            } else {
                (state.volume.preampDb + state.volume.outputGainDb + headroomDb + loudDb).coerceIn(-24f, 12f)
            }
            dp.setInputGainAllChannelsTo(inputGainDb)

            // Map 31-band EQ + Bass/Treble/Vocal/Enhancers into 31 PreEq bands
            eqStage.setEnabled(active)
            val bassMix = if (state.bass.enabled) (state.bass.mixPct / 100f).coerceIn(0f, 1f) else 0f
            for (i in 0 until 31) {
                val freq = DspMath.ISO_BANDS_31[i]
                var gainDb = if (state.eqBypass) 0f else state.bands31Db.getOrElse(i) { 0f }

                if (state.bass.enabled && freq <= 180f) {
                    val weight = when {
                        freq <= 63f -> 0.85f
                        freq <= 100f -> 0.7f
                        else -> 0.4f
                    }
                    gainDb += (state.bass.boostDb * 0.65f + state.bass.subBassDb * 0.35f + state.bass.punchDb * 0.25f) * weight * bassMix
                }
                if (state.effects.dynBassEnabled && freq <= 110f) {
                    gainDb += state.effects.dynBassDb * 0.65f
                }
                if (state.effects.vocalEnabled && freq in 1600f..4500f) {
                    gainDb += state.effects.vocalDb * 0.75f
                }
                if (freq >= 6300f) {
                    gainDb += state.volume.trebleVolumeDb * 0.85f
                    if (state.effects.trebleEnhEnabled) {
                        gainDb += state.effects.trebleEnhDb * 0.55f
                    }
                }

                val band = eqStage.getBand(i)
                band.setEnabled(active)
                band.setCutoffFrequency(isoUpperCutoffs[i])
                band.setGain(gainDb.coerceIn(-18f, 18f))
            }
            dp.setPreEqAllChannelsTo(eqStage)

            // Safety brickwall limiter
            val limEnabled = active && (state.effects.limiterEnabled || state.volume.loudnessEnabled)
            val limiter = DynamicsProcessing.Limiter(
                true,
                limEnabled,
                0,
                2f,
                state.effects.limiterReleaseMs.coerceIn(10f, 500f),
                10f,
                state.effects.limiterCeilingDb.coerceIn(-12f, -0.1f),
                0f
            )
            dp.setLimiterAllChannelsTo(limiter)

            val hasCtrl = runCatching { dp.hasControl() }.getOrDefault(true)
            val sessionLabel = if (attachedSessionId == 0) {
                "Global Session 0"
            } else {
                val pkg = externalPackageName ?: "External App"
                "แอป $pkg (#$attachedSessionId)"
            }
            val msg = if (hasCtrl) {
                "เชื่อมต่อ $sessionLabel ด้วย DynamicsProcessing 31 แบนด์ + Limiter สำเร็จ"
            } else {
                "เชื่อมต่อ $sessionLabel แล้ว แต่ระบบ/OReality Audio ของ OPPO กำลังถือสิทธิ์ควบคุมเสียงอยู่ — ลองปิด OReality หรือใช้ Built-in Player"
            }

            SystemFxStatus(
                enabled = true,
                attached = hasCtrl,
                sessionId = attachedSessionId,
                connectedPackage = externalPackageName,
                eqBandCount = 31,
                bassSupported = true,
                loudnessSupported = true,
                virtualizerSupported = false,
                message = msg
            )
        } catch (_: Exception) {
            releaseEffects()
            SystemFxStatus(
                enabled = true,
                attached = false,
                sessionId = -1,
                message = "ไม่สามารถส่งค่า DynamicsProcessing ไปยังระบบ Android 15 ได้ — ลองกดเชื่อมต่อใหม่ หรือใช้ Built-in Player"
            )
        }
    }

    private fun pushLegacyEffects(state: StudioUiState): SystemFxStatus {
        val active = state.dspEnabled && !state.volume.muted
        var eqBands = 0
        var bassOk = false
        var loudOk = false
        var virtOk = false
        var anyControl = false

        eq?.let { instance ->
            try {
                eqBands = instance.numberOfBands.toInt()
                if (instance.hasControl()) anyControl = true
                val range = instance.bandLevelRange
                val minMb = range.getOrElse(0) { (-1500).toShort() }.toInt()
                val maxMb = range.getOrElse(1) { (1500).toShort() }.toInt()

                val useEq = active && !state.eqBypass
                instance.enabled = useEq
                if (useEq) {
                    val bands = instance.numberOfBands.toInt()
                    for (b in 0 until bands) {
                        val centerHz = instance.getCenterFreq(b.toShort()) / 1000f
                        val isoIdx = DspMath.nearestIsoBandIndex(centerHz)
                        var gainDb = state.bands31Db.getOrElse(isoIdx) { 0f }

                        if (centerHz <= 140f && state.bass.enabled) {
                            val mixScale = (state.bass.mixPct / 100f).coerceIn(0f, 1f)
                            gainDb += (state.bass.boostDb * 0.5f + state.bass.subBassDb * 0.35f) * mixScale
                        }
                        if (centerHz >= 5000f) {
                            gainDb += state.volume.trebleVolumeDb * 0.7f
                            if (state.effects.trebleEnhEnabled) gainDb += state.effects.trebleEnhDb * 0.4f
                        }
                        if (centerHz in 1800f..4500f && state.effects.vocalEnabled) {
                            gainDb += state.effects.vocalDb * 0.55f
                        }

                        val levelMb = (gainDb * 100f).roundToInt().coerceIn(minMb, maxMb)
                        instance.setBandLevel(b.toShort(), levelMb.toShort())
                    }
                }
            } catch (_: Exception) {
                eqBands = 0
            }
        }

        bassBoost?.let { instance ->
            try {
                bassOk = instance.strengthSupported
                if (instance.hasControl()) anyControl = true
                val enableBass = active && (state.bass.enabled || state.effects.dynBassEnabled)
                instance.enabled = enableBass
                if (bassOk) {
                    val bassRawDb = if (state.bass.enabled) {
                        val mixScale = (state.bass.mixPct / 100f).coerceIn(0f, 1f)
                        (state.bass.boostDb + max(0f, state.bass.subBassDb) * 0.6f + max(0f, state.bass.punchDb) * 0.4f) * mixScale
                    } else 0f
                    val dynDb = if (state.effects.dynBassEnabled) state.effects.dynBassDb * 0.7f else 0f
                    val strength = (((bassRawDb + dynDb) / 16f) * 1000f).roundToInt().coerceIn(0, 1000)
                    instance.setStrength(if (enableBass) strength.toShort() else 0.toShort())
                }
            } catch (_: Exception) {
                bassOk = false
            }
        }

        loudness?.let { instance ->
            try {
                loudOk = true
                if (instance.hasControl()) anyControl = true
                val loudDb = if (state.volume.loudnessEnabled) state.volume.loudnessLevelDb.toFloat() else 0f
                val targetDb = (loudDb + state.volume.preampDb + state.volume.outputGainDb).coerceIn(0f, 12f)
                val enableLoud = active && targetDb >= 0.2f
                instance.enabled = enableLoud
                val gainMb = (targetDb * 100f).roundToInt().coerceIn(0, 1200)
                instance.setTargetGain(if (enableLoud) gainMb else 0)
            } catch (_: Exception) {
                loudOk = false
            }
        }

        virtualizer?.let { instance ->
            try {
                virtOk = instance.strengthSupported
                if (instance.hasControl()) anyControl = true
                val widthDelta = abs(state.effects.stereoWidthPct - 100f)
                val enableVirt = active && state.effects.stereoWidthPct > 105f && widthDelta > 5f
                instance.enabled = enableVirt
                if (virtOk) {
                    val strength = (((state.effects.stereoWidthPct - 100f) / 100f) * 1000f).roundToInt().coerceIn(0, 1000)
                    instance.setStrength(if (enableVirt) strength.toShort() else 0.toShort())
                }
            } catch (_: Exception) {
                virtOk = false
            }
        }

        val sessionLabel = if (attachedSessionId == 0) {
            "Global Session 0"
        } else {
            val pkg = externalPackageName ?: "External App"
            "แอป $pkg (#$attachedSessionId)"
        }

        val caps = buildList {
            if (eqBands > 0) add("EQ $eqBands แบนด์")
            if (bassOk) add("BassBoost")
            if (loudOk) add("Loudness")
            if (virtOk) add("Virtualizer")
        }.joinToString(" · ")

        val msg = when {
            caps.isEmpty() -> "เชื่อมต่อ Session $attachedSessionId แล้ว แต่ฮาร์ดแวร์เครื่องไม่รองรับโมดูลเสียง"
            !anyControl -> "เชื่อมต่อ $sessionLabel แล้ว แต่ระบบ/OReality Audio ของ OPPO กำลังถือสิทธิ์ควบคุมเสียงอยู่ — ลองปิด OReality หรือใช้ Built-in Player"
            else -> "เชื่อมต่อ $sessionLabel สำเร็จ ($caps)"
        }

        return SystemFxStatus(
            enabled = true,
            attached = caps.isNotEmpty() && anyControl,
            sessionId = attachedSessionId,
            connectedPackage = externalPackageName,
            eqBandCount = eqBands,
            bassSupported = bassOk,
            loudnessSupported = loudOk,
            virtualizerSupported = virtOk,
            message = msg
        )
    }

    private fun releaseEffects() {
        try { dynamicsProcessing?.release() } catch (_: Exception) {}
        try { eq?.release() } catch (_: Exception) {}
        try { bassBoost?.release() } catch (_: Exception) {}
        try { loudness?.release() } catch (_: Exception) {}
        try { virtualizer?.release() } catch (_: Exception) {}
        dynamicsProcessing = null
        preEq = null
        eq = null
        bassBoost = null
        loudness = null
        virtualizer = null
        attachedSessionId = -1
        usingDynamics = false
    }

    fun release() {
        runCatching { reverb?.release() }
        runCatching { wide?.release() }
        reverb = null
        wide = null
        releaseEffects()
        if (receiverRegistered) {
            try { context.unregisterReceiver(sessionReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        onSessionChanged = null
    }

    companion object {
        private const val EFFECT_PRIORITY = 10000
    }
}
