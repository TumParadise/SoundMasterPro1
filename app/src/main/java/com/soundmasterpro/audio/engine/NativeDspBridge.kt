package com.soundmasterpro.audio.engine

object NativeDspBridge {
    private var loaded = false

    init {
        loaded = try {
            System.loadLibrary("soundmaster_dsp")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    val isAvailable: Boolean get() = loaded

    external fun nativeInit(sampleRate: Float)
    external fun nativeSetEqBand(bandIndex: Int, gainDb: Float)
    external fun nativeSetEqBypass(bypass: Boolean)
    external fun nativeSetBassParams(
        enabled: Boolean,
        boostDb: Float,
        subBassDb: Float,
        punchDb: Float,
        freqHz: Float,
        q: Float,
        volumeDb: Float,
        mixPct: Float
    )
    external fun nativeSetToneAndEffects(
        trebleDb: Float,
        hpfEnabled: Boolean,
        hpfHz: Float,
        lpfEnabled: Boolean,
        lpfHz: Float,
        vocalEnabled: Boolean,
        vocalDb: Float,
        dynBassEnabled: Boolean,
        dynBassDb: Float,
        trebleEnhEnabled: Boolean,
        trebleEnhDb: Float,
        stereoWidthPct: Float
    )
    external fun nativeSetCompressor(
        enabled: Boolean,
        thresholdDb: Float,
        ratio: Float,
        attackMs: Float,
        releaseMs: Float
    )
    external fun nativeSetLimiter(
        enabled: Boolean,
        ceilingDb: Float,
        releaseMs: Float
    )
    external fun nativeSetGains(
        dspEnabled: Boolean,
        preampDb: Float,
        headroomDb: Float,
        loudnessDb: Float,
        masterLinear: Float,
        leftGainDb: Float,
        rightGainDb: Float,
        balance: Float,
        muted: Boolean
    )
    external fun nativeProcessStereo(pcmInterleaved: FloatArray, frames: Int)
    external fun nativeGetTelemetry(outTelemetry: FloatArray)
    external fun nativeGetSpectrum(outBins: FloatArray)
    external fun nativeGetLimiterReductionDb(): Float
}
