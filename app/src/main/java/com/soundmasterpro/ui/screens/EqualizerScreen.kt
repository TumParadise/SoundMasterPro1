package com.soundmasterpro.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundmasterpro.audio.engine.DspMath
import com.soundmasterpro.audio.engine.StudioUiState
import com.soundmasterpro.ui.components.*

private fun bandColor(freqHz: Float): Color = when {
    freqHz <= 80f -> StudioColors.Violet
    freqHz <= 250f -> Color(0xFF38BDF8)
    freqHz <= 1250f -> StudioColors.Cyan
    freqHz <= 5000f -> StudioColors.Lime
    freqHz <= 10000f -> StudioColors.Amber
    else -> StudioColors.Magenta
}

@Composable
fun EqualizerScreen(
    state: StudioUiState,
    onChangeMode: (Int) -> Unit,
    onSetBand: (Int, Float) -> Unit,
    onSetPreamp: (Float) -> Unit,
    onToggleBypass: () -> Unit,
    onResetFlat: () -> Unit
) {
    val indices = DspMath.activeIndices(state.eqMode)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioPanel {
            Text(
                text = "Graphic Equalizer (${state.eqMode} Band)",
                color = StudioColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(10, 20, 31).forEach { mode ->
                    ToggleChipButton(
                        label = "$mode Band",
                        active = state.eqMode == mode,
                        onClick = { onChangeMode(mode) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleChipButton(
                    label = if (state.eqBypass) "EQ Bypassed" else "Bypass EQ",
                    active = state.eqBypass,
                    accent = StudioColors.Amber,
                    onClick = onToggleBypass,
                    modifier = Modifier.weight(1f)
                )
                ToggleChipButton(
                    label = "Reset to Flat",
                    active = false,
                    accent = StudioColors.Cyan,
                    onClick = onResetFlat,
                    modifier = Modifier.weight(1f)
                )
            }
            LabeledStudioSlider(
                label = "Preamp Gain",
                valueText = DspMath.formatDb(state.volume.preampDb),
                value = state.volume.preampDb,
                valueRange = -12f..12f,
                accent = StudioColors.Cyan,
                onValueChange = onSetPreamp
            )
            FrequencyCurveCanvas(
                sampleRate = state.sampleRate,
                bands31Db = state.bands31Db,
                eqBypass = state.eqBypass,
                bass = state.bass,
                trebleVolumeDb = state.volume.trebleVolumeDb
            )
        }

        StudioPanel {
            Text(
                text = "ลากแถบขึ้น/ลงเพื่อปรับ Gain (-12 ถึง +12 dB) · แตะเพื่อวางตำแหน่ง · เลื่อนซ้าย/ขวาได้",
                color = StudioColors.TextMuted,
                fontSize = 11.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                indices.forEach { idx31 ->
                    val freq = DspMath.ISO_BANDS_31[idx31]
                    val gain = state.bands31Db.getOrElse(idx31) { 0f }
                    val accent = bandColor(freq)
                    VerticalEqFader(
                        freqLabel = DspMath.formatFreq(freq),
                        gainDb = gain,
                        accent = accent,
                        enabled = !state.eqBypass,
                        onChange = { onSetBand(idx31, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalEqFader(
    freqLabel: String,
    gainDb: Float,
    accent: Color,
    enabled: Boolean,
    onChange: (Float) -> Unit
) {
    val trackHeightDp = 190.dp
    Column(
        modifier = Modifier.width(38.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = if (gainDb > 0.05f) "+${String.format(java.util.Locale.US, "%.1f", gainDb)}" else String.format(java.util.Locale.US, "%.1f", gainDb),
            color = if (enabled) accent else StudioColors.TextMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )

        Canvas(
            modifier = Modifier
                .width(32.dp)
                .height(trackHeightDp)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val norm = 1f - (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val db = -12f + norm * 24f
                        onChange(((db * 2f).toInt() / 2f).coerceIn(-12f, 12f))
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        val norm = 1f - (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val db = -12f + norm * 24f
                        onChange(((db * 2f).toInt() / 2f).coerceIn(-12f, 12f))
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val midY = h / 2f

            // Track background
            drawRoundRect(
                color = Color(0x3394A3B8),
                topLeft = Offset(cx - 2.5f, 0f),
                size = Size(5f, h),
                cornerRadius = CornerRadius(3f, 3f)
            )
            // Center 0 dB mark
            drawLine(
                color = Color(0x55E2E8F0),
                start = Offset(4f, midY),
                end = Offset(w - 4f, midY),
                strokeWidth = 1.5f
            )

            val norm = ((gainDb + 12f) / 24f).coerceIn(0f, 1f)
            val thumbY = (1f - norm) * h

            // Filled gain segment
            val fillTop = minOf(thumbY, midY)
            val fillH = kotlin.math.abs(thumbY - midY)
            if (fillH > 1f) {
                drawRoundRect(
                    color = if (enabled) accent.copy(alpha = 0.7f) else StudioColors.TextMuted.copy(alpha = 0.4f),
                    topLeft = Offset(cx - 2.5f, fillTop),
                    size = Size(5f, fillH),
                    cornerRadius = CornerRadius(3f, 3f)
                )
            }

            // Thumb
            drawRoundRect(
                color = if (enabled) StudioColors.TextPrimary else StudioColors.TextMuted,
                topLeft = Offset(cx - 10f, (thumbY - 7f).coerceIn(0f, h - 14f)),
                size = Size(20f, 14f),
                cornerRadius = CornerRadius(4f, 4f)
            )
            drawRoundRect(
                color = if (enabled) accent else StudioColors.TextMuted,
                topLeft = Offset(cx - 6f, (thumbY - 2f).coerceIn(5f, h - 9f)),
                size = Size(12f, 4f),
                cornerRadius = CornerRadius(2f, 2f)
            )
        }

        Text(
            text = freqLabel,
            color = StudioColors.TextMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}
