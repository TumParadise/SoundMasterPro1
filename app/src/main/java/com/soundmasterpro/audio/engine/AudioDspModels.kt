package com.soundmasterpro.audio.engine

import kotlinx.serialization.Serializable

enum class StudioTab(val label: String) {
    OVERVIEW("ภาพรวม"),
    EQ("EQ"),
    BASS("เบส"),
    EFFECTS("เอฟเฟกต์"),
    DEVICES("อุปกรณ์")
}

enum class SignalSource(val label: String) {
    STUDIO_BEAT("Studio Beat"),
    PINK_NOISE("Pink Noise"),
    SINE_SWEEP("Sine Sweep"),
    CHORD_PAD("Chord Pad"),
    LOCAL_FILE("ไฟล์เพลงในเครื่อง")
}

@Serializable
data class BassSettings(
    val enabled: Boolean = false,
    val boostDb: Float = 0f,
    val subBassDb: Float = 0f,
    val punchDb: Float = 0f,
    val frequencyHz: Float = 80f,
    val q: Float = 1.0f,
    val volumeDb: Float = 0f,
    val mixPct: Float = 100f
)

@Serializable
data class VolumeSettings(
    val masterVolumePct: Float = 80f,
    val preampDb: Float = 0f,
    val outputGainDb: Float = 0f,
    val leftGainDb: Float = 0f,
    val rightGainDb: Float = 0f,
    val balance: Float = 0f,
    val trebleVolumeDb: Float = 0f,
    val muted: Boolean = false,
    val loudnessEnabled: Boolean = false,
    val loudnessLevelDb: Int = 0, // 0, 3, 6, 9
    val autoHeadroom: Boolean = true
)

@Serializable
data class EffectsSettings(
    val reverbEnabled: Boolean = false,
    val compEnabled: Boolean = false,
    val compThresholdDb: Float = -18f,
    val compRatio: Float = 3.5f,
    val compAttackMs: Float = 12f,
    val compReleaseMs: Float = 180f,
    val limiterEnabled: Boolean = true,
    val limiterCeilingDb: Float = -0.5f,
    val limiterReleaseMs: Float = 80f,
    val hpfEnabled: Boolean = false,
    val hpfHz: Float = 30f,
    val lpfEnabled: Boolean = false,
    val lpfHz: Float = 14000f,
    val vocalEnabled: Boolean = false,
    val vocalDb: Float = 3f,
    val dynBassEnabled: Boolean = false,
    val dynBassDb: Float = 4f,
    val trebleEnhEnabled: Boolean = false,
    val trebleEnhDb: Float = 3f,
    val stereoWidthPct: Float = 100f
)

@Serializable
data class AudioPreset(
    val id: String,
    val name: String,
    val description: String,
    val isBuiltIn: Boolean = false,
    val bands31Db: List<Float>,
    val preampDb: Float = 0f,
    val bass: BassSettings = BassSettings(),
    val loudnessEnabled: Boolean = false,
    val loudnessLevelDb: Int = 0,
    val trebleVolumeDb: Float = 0f
)

data class MeterTelemetry(
    val active: Boolean = false,
    val leftRmsDb: Float = -96f,
    val rightRmsDb: Float = -96f,
    val leftPeakDb: Float = -96f,
    val rightPeakDb: Float = -96f,
    val peakHoldDb: Float = -96f,
    val limiterReductionDb: Float = 0f,
    val clipping: Boolean = false,
    val appliedHeadroomDb: Float = 0f
)

data class OutputDeviceInfo(
    val name: String,
    val typeLabel: String
)

data class SystemFxStatus(
    val enabled: Boolean = true,
    val attached: Boolean = false,
    val pausedForBuiltIn: Boolean = false,
    val sessionId: Int = -1,
    val connectedPackage: String? = null,
    val eqBandCount: Int = 0,
    val bassSupported: Boolean = false,
    val loudnessSupported: Boolean = false,
    val virtualizerSupported: Boolean = false,
    val message: String = "กำลังเตรียมเชื่อมต่อ System Audio FX..."
)

data class StudioUiState(
    val activeTab: StudioTab = StudioTab.OVERVIEW,
    val dspEnabled: Boolean = true,
    val eqBypass: Boolean = false,
    val eqMode: Int = 31, // 10, 20, or 31
    val bands31Db: List<Float> = List(31) { 0f },
    val bass: BassSettings = BassSettings(),
    val volume: VolumeSettings = VolumeSettings(),
    val effects: EffectsSettings = EffectsSettings(),
    val presets: List<AudioPreset> = BuiltInPresets.all,
    val activePresetId: String = "flat",
    val isPlaying: Boolean = false,
    val signalSource: SignalSource = SignalSource.STUDIO_BEAT,
    val loadedFileName: String = "",
    val sampleRate: Int = 48000,
    val audioSessionId: Int = 0,
    val nativeDspReady: Boolean = false,
    val systemEffectSupported: Boolean = false,
    val systemFxEnabled: Boolean = true,
    val systemFxStatus: SystemFxStatus = SystemFxStatus(),
    val visualizerPermissionGranted: Boolean = false,
    val visualizerActive: Boolean = false,
    val visualizerHasSignal: Boolean = false,
    val visualizerMessage: String = "แตะ \"เปิดกราฟเสียง\" เพื่อดูคลื่นเสียงจากแอปอื่น",
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val telemetry: MeterTelemetry = MeterTelemetry(),
    val spectrumBins: FloatArray = FloatArray(128) { 0f },
    val outputDevices: List<OutputDeviceInfo> = emptyList()
)

object BuiltInPresets {
    private val anchors = floatArrayOf(31.5f, 63f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

    private fun interpolate31(a: FloatArray): List<Float> {
        return DspMath.ISO_BANDS_31.map { freq ->
            val logF = kotlin.math.ln(freq.toDouble())
            when {
                logF <= kotlin.math.ln(anchors[0].toDouble()) -> a[0]
                logF >= kotlin.math.ln(anchors[9].toDouble()) -> a[9]
                else -> {
                    var res = 0f
                    for (i in 0 until 9) {
                        val l0 = kotlin.math.ln(anchors[i].toDouble())
                        val l1 = kotlin.math.ln(anchors[i + 1].toDouble())
                        if (logF >= l0 && logF <= l1) {
                            val t = ((logF - l0) / (l1 - l0)).toFloat()
                            res = a[i] + (a[i + 1] - a[i]) * t
                            break
                        }
                    }
                    ((res * 10f).toInt() / 10f).coerceIn(-12f, 12f)
                }
            }
        }
    }

    val all: List<AudioPreset> = listOf(
        AudioPreset("flat", "เสียงเดิม", "ตอบสนองราบเรียบ 0 dB", true, interpolate31(floatArrayOf(0f,0f,0f,0f,0f,0f,0f,0f,0f,0f))),
        AudioPreset("deep-bass", "เบสลึก", "เน้นซับเบสลึก 20–80 Hz พร้อมคุม Headroom", true,
            interpolate31(floatArrayOf(7.5f,6.5f,4f,1f,-0.5f,-0.5f,0f,0.5f,1f,0.5f)),
            preampDb = -2f,
            bass = BassSettings(true, 5.5f, 6f, 2.5f, 55f, 0.9f, 2f, 100f)
        ),
        AudioPreset("bass-boost", "เพิ่มเบส", "เพิ่มพลังเบสโดยรวมสมดุล", true,
            interpolate31(floatArrayOf(5.5f,6f,4.5f,2f,0f,0f,0.5f,1f,1f,0.5f)),
            preampDb = -1.5f,
            bass = BassSettings(true, 4.5f, 3.5f, 3.5f, 75f, 1f, 1.5f, 100f),
            trebleVolumeDb = 0.5f
        ),
        AudioPreset("punchy-bass", "เบสกระแทก", "เน้นแรงกระแทกย่าน 80–160 Hz", true,
            interpolate31(floatArrayOf(2f,5.5f,6f,2f,-1f,0f,1f,1.5f,1f,0f)),
            preampDb = -1.5f,
            bass = BassSettings(true, 3.5f, 1f, 6f, 95f, 1.4f, 1f, 95f)
        ),
        AudioPreset("clear-vocal", "เสียงร้องชัด", "ดันเสียงร้อง 1–4 kHz ชัดเจน", true,
            interpolate31(floatArrayOf(-2.5f,-2f,-1.5f,-1f,1f,3.5f,4.5f,3.5f,1.5f,0.5f)),
            preampDb = -1f, trebleVolumeDb = 1f
        ),
        AudioPreset("treble-bright", "แหลมใส", "เพิ่มความคมชัดย่านแหลม", true,
            interpolate31(floatArrayOf(0f,0f,-0.5f,-0.5f,0f,0.5f,2f,4.5f,6.5f,7f)),
            preampDb = -1.5f, trebleVolumeDb = 3.5f
        ),
        AudioPreset("balanced", "สมดุล", "ฟังสบายครบทุกย่านเสียง", true,
            interpolate31(floatArrayOf(2f,1.8f,1f,0f,-0.5f,0f,0.8f,1.5f,2f,1.5f)),
            preampDb = -0.5f,
            bass = BassSettings(true, 1.5f, 1f, 1f, 70f, 1f, 0f, 80f),
            trebleVolumeDb = 1f
        ),
        AudioPreset("rock", "ร็อก", "เน้นกลองกระเดื่องและกีตาร์", true,
            interpolate31(floatArrayOf(4.5f,3.5f,2f,-1f,-2f,-0.5f,2.5f,4f,4.5f,3.5f)),
            preampDb = -1.5f,
            bass = BassSettings(true, 2.5f, 1.5f, 3f, 90f, 1.2f, 0.5f, 90f),
            trebleVolumeDb = 1.5f
        ),
        AudioPreset("pop", "ป๊อป", "เสียงร้องสดใสพร้อมเบสกระชับ", true,
            interpolate31(floatArrayOf(1.5f,2.5f,3f,1f,0f,1.5f,2.5f,2.5f,2f,2.5f)),
            preampDb = -1f,
            bass = BassSettings(true, 2f, 1f, 2f, 80f, 1f, 0f, 85f),
            trebleVolumeDb = 1f
        ),
        AudioPreset("jazz", "แจ๊ส", "โทนอุ่นนุ่มนวล รายละเอียดครบ", true,
            interpolate31(floatArrayOf(2.5f,2f,1f,1.5f,-1f,-1f,0.5f,2f,2.5f,3f)),
            preampDb = -0.5f, trebleVolumeDb = 0.5f
        ),
        AudioPreset("classical", "คลาสสิก", "เวทีเสียงกว้าง เป็นธรรมชาติ", true,
            interpolate31(floatArrayOf(3f,2f,1f,0f,-1f,-1f,0f,1.5f,3f,3.5f)),
            preampDb = -0.5f, trebleVolumeDb = 1f
        ),
        AudioPreset("electronic", "อิเล็กทรอนิกส์", "ซับเบสแน่น ซินธ์เปิดกว้าง", true,
            interpolate31(floatArrayOf(6f,5.5f,3f,0f,-1.5f,0.5f,2f,3.5f,5f,5.5f)),
            preampDb = -2f,
            bass = BassSettings(true, 4f, 4.5f, 3f, 63f, 1f, 1.5f, 100f),
            loudnessEnabled = true, loudnessLevelDb = 3, trebleVolumeDb = 2f
        ),
        AudioPreset("custom", "กำหนดเอง", "ค่าปรับแต่งของคุณ", true, interpolate31(floatArrayOf(0f,0f,0f,0f,0f,0f,0f,0f,0f,0f)))
    )
}
