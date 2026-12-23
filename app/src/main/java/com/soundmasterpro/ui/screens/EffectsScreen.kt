package com.soundmasterpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundmasterpro.audio.engine.DspMath
import com.soundmasterpro.audio.engine.EffectsSettings
import com.soundmasterpro.audio.engine.StudioUiState
import com.soundmasterpro.ui.components.*

@Composable
fun EffectsScreen(
    state: StudioUiState,
    onUpdateEffects: ((EffectsSettings) -> EffectsSettings) -> Unit,
    onResetEffects: () -> Unit
) {
    val fx = state.effects

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Audio Effects (C++ DSP)",
                color = StudioColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            TextButton(onClick = onResetEffects) {
                Text("Reset Effects", color = StudioColors.Cyan, fontSize = 12.sp)
            }
        }

        MeterCardsGrid(telemetry = state.telemetry)

        StudioPanel {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Compressor", color = StudioColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                ToggleChipButton(if (fx.compEnabled) "เปิด" else "ปิด", fx.compEnabled, StudioColors.Cyan, {
                    onUpdateEffects { it.copy(compEnabled = !it.compEnabled) }
                })
            }
            LabeledStudioSlider("Threshold", DspMath.formatDb(fx.compThresholdDb), fx.compThresholdDb, -50f..0f) { v ->
                onUpdateEffects { it.copy(compThresholdDb = v) }
            }
            LabeledStudioSlider("Ratio", String.format("%.1f : 1", fx.compRatio), fx.compRatio, 1f..20f) { v ->
                onUpdateEffects { it.copy(compRatio = v) }
            }
            LabeledStudioSlider("Attack", "${fx.compAttackMs.toInt()} ms", fx.compAttackMs, 1f..200f) { v ->
                onUpdateEffects { it.copy(compAttackMs = v) }
            }
            LabeledStudioSlider("Release", "${fx.compReleaseMs.toInt()} ms", fx.compReleaseMs, 20f..1000f) { v ->
                onUpdateEffects { it.copy(compReleaseMs = v) }
            }
        }

        StudioPanel {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Peak Limiter", color = StudioColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                ToggleChipButton(if (fx.limiterEnabled) "เปิด" else "ปิด", fx.limiterEnabled, StudioColors.Amber, {
                    onUpdateEffects { it.copy(limiterEnabled = !it.limiterEnabled) }
                })
            }
            LabeledStudioSlider("Ceiling", "${String.format("%.1f", fx.limiterCeilingDb)} dBFS", fx.limiterCeilingDb, -12f..-0.1f, StudioColors.Amber) { v ->
                onUpdateEffects { it.copy(limiterCeilingDb = v) }
            }
            LabeledStudioSlider("Release", "${fx.limiterReleaseMs.toInt()} ms", fx.limiterReleaseMs, 10f..500f, StudioColors.Amber) { v ->
                onUpdateEffects { it.copy(limiterReleaseMs = v) }
            }
        }

        StudioPanel {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Filters (HPF / LPF)", color = StudioColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleChipButton("HPF", fx.hpfEnabled, StudioColors.Cyan, {
                        onUpdateEffects { it.copy(hpfEnabled = !it.hpfEnabled) }
                    })
                    ToggleChipButton("LPF", fx.lpfEnabled, StudioColors.Cyan, {
                        onUpdateEffects { it.copy(lpfEnabled = !it.lpfEnabled) }
                    })
                }
            }
            LabeledStudioSlider("High Pass Cutoff", "${fx.hpfHz.toInt()} Hz", fx.hpfHz, 20f..1000f) { v ->
                onUpdateEffects { it.copy(hpfHz = v) }
            }
            LabeledStudioSlider("Low Pass Cutoff", "${fx.lpfHz.toInt()} Hz", fx.lpfHz, 1200f..20000f) { v ->
                onUpdateEffects { it.copy(lpfHz = v) }
            }
        }

        StudioPanel {
            Text("Enhancers & Stereo Width", color = StudioColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToggleChipButton("Vocal", fx.vocalEnabled, StudioColors.Lime, {
                    onUpdateEffects { it.copy(vocalEnabled = !it.vocalEnabled) }
                }, Modifier.weight(1f))
                ToggleChipButton("Dyn Bass", fx.dynBassEnabled, StudioColors.Violet, {
                    onUpdateEffects { it.copy(dynBassEnabled = !it.dynBassEnabled) }
                }, Modifier.weight(1f))
                ToggleChipButton("Treble+", fx.trebleEnhEnabled, StudioColors.Magenta, {
                    onUpdateEffects { it.copy(trebleEnhEnabled = !it.trebleEnhEnabled) }
                }, Modifier.weight(1f))
            }
            LabeledStudioSlider("Vocal Presence (3 kHz)", DspMath.formatDb(fx.vocalDb), fx.vocalDb, -6f..12f, StudioColors.Lime) { v ->
                onUpdateEffects { it.copy(vocalDb = v, vocalEnabled = true) }
            }
            LabeledStudioSlider("Dynamic Bass (90 Hz)", DspMath.formatDb(fx.dynBassDb), fx.dynBassDb, 0f..12f, StudioColors.Violet) { v ->
                onUpdateEffects { it.copy(dynBassDb = v, dynBassEnabled = true) }
            }
            LabeledStudioSlider("Treble Enhancer (10 kHz)", DspMath.formatDb(fx.trebleEnhDb), fx.trebleEnhDb, 0f..12f, StudioColors.Magenta) { v ->
                onUpdateEffects { it.copy(trebleEnhDb = v, trebleEnhEnabled = true) }
            }
            LabeledStudioSlider("Stereo Width (Mid-Side)", "${fx.stereoWidthPct.toInt()}%", fx.stereoWidthPct, 0f..200f, StudioColors.Cyan) { v ->
                onUpdateEffects { it.copy(stereoWidthPct = v) }
            }
        }
    }
}
