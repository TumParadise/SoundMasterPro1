package com.soundmasterpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundmasterpro.audio.engine.*
import com.soundmasterpro.ui.components.*

@Composable
fun BassVolumeScreen(
    state: StudioUiState,
    onUpdateBass: ((BassSettings) -> BassSettings) -> Unit,
    onResetBass: () -> Unit,
    onUpdateVolume: ((VolumeSettings) -> VolumeSettings) -> Unit,
    onResetVolume: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // One-Touch Loudness Boost
        StudioPanel(borderColor = if (state.volume.loudnessEnabled) StudioColors.Amber.copy(alpha = 0.6f) else StudioColors.Border) {
            Text(
                text = "One-Touch Loudness Boost (DSP + Limiter)",
                color = StudioColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "เพิ่ม Gain ภายใน DSP พร้อม Brickwall Limiter ป้องกันเสียงแตก (ไม่แก้ไขกำลังขับฮาร์ดแวร์ลำโพง)",
                color = StudioColors.TextMuted,
                fontSize = 11.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Normal", 3 to "+3 dB", 6 to "+6 dB", 9 to "+9 dB").forEach { (db, label) ->
                    val active = (db == 0 && !state.volume.loudnessEnabled) ||
                        (state.volume.loudnessEnabled && state.volume.loudnessLevelDb == db)
                    ToggleChipButton(
                        label = label,
                        active = active,
                        accent = StudioColors.Amber,
                        onClick = {
                            onUpdateVolume {
                                it.copy(loudnessEnabled = db > 0, loudnessLevelDb = db)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (state.telemetry.clipping || state.telemetry.limiterReductionDb < -0.5f) {
                Text(
                    text = if (state.telemetry.clipping) "⚠ ตรวจพบ Clipping — แนะนำเปิด Auto Headroom หรือลด Preamp"
                    else "Limiter กำลังจำกัดยอดคลื่น ${String.format("%.1f", state.telemetry.limiterReductionDb)} dB",
                    color = if (state.telemetry.clipping) StudioColors.Red else StudioColors.Amber,
                    fontSize = 11.sp
                )
            }
        }

        // Bass Control Panel
        StudioPanel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bass Control (Parallel DSP)",
                    color = StudioColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleChipButton(
                        label = if (state.bass.enabled) "เปิด" else "ปิด",
                        active = state.bass.enabled,
                        accent = StudioColors.Violet,
                        onClick = { onUpdateBass { it.copy(enabled = !it.enabled) } }
                    )
                    TextButton(onClick = onResetBass) {
                        Text("Reset", color = StudioColors.TextMuted, fontSize = 11.sp)
                    }
                }
            }

            LabeledStudioSlider("Bass Boost", DspMath.formatDb(state.bass.boostDb), state.bass.boostDb, 0f..12f, StudioColors.Violet) { v ->
                onUpdateBass { it.copy(enabled = true, boostDb = v) }
            }
            LabeledStudioSlider("Sub Bass (ลึก)", DspMath.formatDb(state.bass.subBassDb), state.bass.subBassDb, -6f..12f, StudioColors.Violet) { v ->
                onUpdateBass { it.copy(enabled = true, subBassDb = v) }
            }
            LabeledStudioSlider("Bass Punch", DspMath.formatDb(state.bass.punchDb), state.bass.punchDb, -6f..12f, StudioColors.Violet) { v ->
                onUpdateBass { it.copy(enabled = true, punchDb = v) }
            }
            LabeledStudioSlider("Bass Frequency", "${state.bass.frequencyHz.toInt()} Hz", state.bass.frequencyHz, 35f..180f, StudioColors.Violet) { v ->
                onUpdateBass { it.copy(frequencyHz = v) }
            }
            LabeledStudioSlider("Bass Width / Q", String.format("%.1f", state.bass.q), state.bass.q, 0.4f..3.5f, StudioColors.Violet) { v ->
                onUpdateBass { it.copy(q = v) }
            }
            LabeledStudioSlider("Bass Volume (เฉพาะทางเดิน DSP)", DspMath.formatDb(state.bass.volumeDb), state.bass.volumeDb, -18f..6f, StudioColors.Violet) { v ->
                onUpdateBass { it.copy(enabled = true, volumeDb = v) }
            }
            LabeledStudioSlider("Bass Mix (Dry/Wet)", "${state.bass.mixPct.toInt()}%", state.bass.mixPct, 0f..100f, StudioColors.Violet) { v ->
                onUpdateBass { it.copy(mixPct = v) }
            }
        }

        // Volume & Balance Panel
        StudioPanel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Volume, Gain & Balance",
                    color = StudioColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleChipButton(
                        label = if (state.volume.muted) "Unmute" else "Mute",
                        active = state.volume.muted,
                        accent = StudioColors.Red,
                        onClick = { onUpdateVolume { it.copy(muted = !it.muted) } }
                    )
                    TextButton(onClick = onResetVolume) {
                        Text("Reset", color = StudioColors.TextMuted, fontSize = 11.sp)
                    }
                }
            }

            LabeledStudioSlider("Master Volume", "${state.volume.masterVolumePct.toInt()}%", state.volume.masterVolumePct, 0f..100f, StudioColors.Cyan) { v ->
                onUpdateVolume { it.copy(masterVolumePct = v, muted = false) }
            }
            LabeledStudioSlider("Preamp Gain", DspMath.formatDb(state.volume.preampDb), state.volume.preampDb, -12f..12f, StudioColors.Cyan) { v ->
                onUpdateVolume { it.copy(preampDb = v) }
            }
            LabeledStudioSlider("Output Gain", DspMath.formatDb(state.volume.outputGainDb), state.volume.outputGainDb, -12f..6f, StudioColors.Cyan) { v ->
                onUpdateVolume { it.copy(outputGainDb = v) }
            }
            LabeledStudioSlider("Treble Volume (8 kHz Shelf)", DspMath.formatDb(state.volume.trebleVolumeDb), state.volume.trebleVolumeDb, -12f..12f, StudioColors.Magenta) { v ->
                onUpdateVolume { it.copy(trebleVolumeDb = v) }
            }
            LabeledStudioSlider("Left Channel Gain", DspMath.formatDb(state.volume.leftGainDb), state.volume.leftGainDb, -12f..6f, StudioColors.Lime) { v ->
                onUpdateVolume { it.copy(leftGainDb = v) }
            }
            LabeledStudioSlider("Right Channel Gain", DspMath.formatDb(state.volume.rightGainDb), state.volume.rightGainDb, -12f..6f, StudioColors.Lime) { v ->
                onUpdateVolume { it.copy(rightGainDb = v) }
            }
            val balLabel = when {
                kotlin.math.abs(state.volume.balance) < 0.04f -> "Center"
                state.volume.balance < 0f -> "L ${(-state.volume.balance * 100).toInt()}%"
                else -> "R ${(state.volume.balance * 100).toInt()}%"
            }
            LabeledStudioSlider("Stereo Balance (L / R)", balLabel, state.volume.balance, -1f..1f, StudioColors.Cyan) { v ->
                onUpdateVolume { it.copy(balance = v) }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Auto Headroom Protection", color = StudioColors.TextPrimary, fontSize = 12.sp)
                Switch(
                    checked = state.volume.autoHeadroom,
                    onCheckedChange = { checked -> onUpdateVolume { it.copy(autoHeadroom = checked) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = StudioColors.Cyan)
                )
            }
        }
    }
}
