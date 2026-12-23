package com.soundmasterpro.ui.components

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundmasterpro.audio.engine.BassSettings
import com.soundmasterpro.audio.engine.DspMath
import com.soundmasterpro.audio.engine.MeterTelemetry
import kotlin.math.abs

/** DJ-deck spectrum: LED bars that glide at screen refresh rate, with falling peak caps and a reflection. */
@Composable
fun SpectrumAnalyzerCanvas(
    bins: FloatArray,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    idleText: String = "รอเสียงเพลง"
) {
    val latest by rememberUpdatedState(bins)
    val playing by rememberUpdatedState(isPlaying)
    val bars = 28
    val level = remember { FloatArray(bars) }
    val peak = remember { FloatArray(bars) }
    val hold = remember { FloatArray(bars) }
    var frame by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            val data = latest
            fun sample(b: Int): Float {
                if (!playing || data.isEmpty()) return 0f
                // interpolate between source bins so low bands do not move as one flat block
                val pos = b.coerceIn(0, bars - 1) * (data.size - 1f) / (bars - 1)
                val i = pos.toInt()
                val next = data[minOf(i + 1, data.size - 1)]
                return (data[i] + (next - data[i]) * (pos - i)).coerceIn(0f, 1f)
            }
            for (b in 0 until bars) {
                val target = 0.2f * sample(b - 1) + 0.6f * sample(b) + 0.2f * sample(b + 1)
                val speed = if (target > level[b]) 24f else 7f // quick attack, soft release
                level[b] += (target - level[b]) * (1f - kotlin.math.exp(-speed * dt))
                if (level[b] >= peak[b]) {
                    peak[b] = level[b]
                    hold[b] = 0.35f
                } else if (hold[b] > 0f) {
                    hold[b] -= dt
                } else {
                    peak[b] = (peak[b] - 0.6f * dt).coerceAtLeast(0f)
                }
            }
            frame = now
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black)
            .border(1.dp, StudioColors.Border, RoundedCornerShape(14.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            frame // read so the canvas redraws every frame
            val slot = size.width / bars
            val barW = slot * 0.72f
            val floor = size.height * 0.8f
            val segments = 24
            val cell = floor / segments
            val ledH = cell * 0.68f
            for (b in 0 until bars) {
                val x = b * slot + (slot - barW) / 2
                val deck = androidx.compose.ui.graphics.lerp(StudioColors.Cyan, StudioColors.Magenta, b / (bars - 1f))
                val lit = level[b] * segments
                for (n in 0 until segments) {
                    val color = if (n >= segments - 3) StudioColors.Red else if (n >= segments - 7) StudioColors.Amber else deck
                    // the top LED fades in, which removes the stepping
                    val alpha = 0.08f + 0.92f * (lit - n).coerceIn(0f, 1f)
                    drawRect(color.copy(alpha = alpha), Offset(x, floor - (n + 1) * cell), Size(barW, ledH))
                }
                if (peak[b] > 0.02f) {
                    val y = (floor * (1f - peak[b]) - 3.dp.toPx()).coerceAtLeast(0f)
                    drawRect(Color.White, Offset(x, y), Size(barW, 2.dp.toPx()))
                }
                drawRect(
                    Brush.verticalGradient(listOf(deck.copy(alpha = 0.35f), Color.Transparent), floor, size.height),
                    Offset(x, floor + 3.dp.toPx()), Size(barW, level[b] * (size.height - floor))
                )
            }
        }
        if (!isPlaying) {
            Text(idleText, color = StudioColors.TextMuted, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.Center))
        }
    }
}

@Composable
fun FrequencyCurveCanvas(
    sampleRate: Int,
    bands31Db: List<Float>,
    eqBypass: Boolean,
    bass: BassSettings,
    trebleVolumeDb: Float,
    modifier: Modifier = Modifier
) {
    val curve = DspMath.computeResponseCurve(
        sampleRate.toFloat(), bands31Db, eqBypass, bass, trebleVolumeDb, 96
    )
    val maxAbs = curve.maxOfOrNull { abs(it) } ?: 0f
    val rangeDb = if (maxAbs > 16.5f) 24f else 18f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF070B12))
            .border(1.dp, StudioColors.Border, RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 12.dp)) {
            val w = size.width
            val h = size.height
            val zeroY = h / 2f

            // Horizontal dB lines
            for (i in -2..2) {
                val y = zeroY - (i / 2f) * (h / 2f)
                drawLine(
                    if (i == 0) Color(0x55E2E8F0) else Color(0x1894A3B8),
                    Offset(0f, y),
                    Offset(w, y),
                    strokeWidth = if (i == 0) 1.5f else 1f
                )
            }

            val path = Path()
            for (i in curve.indices) {
                val x = (i.toFloat() / (curve.size - 1)) * w
                val norm = (rangeDb - curve[i].coerceIn(-rangeDb, rangeDb)) / (2f * rangeDb)
                val y = norm * h
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }

            val lineBrush = Brush.horizontalGradient(
                listOf(
                    StudioColors.Violet,
                    StudioColors.Cyan,
                    StudioColors.Lime,
                    StudioColors.Magenta
                )
            )
            drawPath(
                path = path,
                brush = lineBrush,
                style = Stroke(width = if (eqBypass) 2f else 4f)
            )
        }

        Text(
            text = "±${rangeDb.toInt()} dB · 20 Hz–20 kHz",
            color = StudioColors.TextMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        )
    }
}

@Composable
fun MeterCardsGrid(telemetry: MeterTelemetry) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MeterMiniCard(
            title = "ซ้าย / ขวา",
            value = "${DspMath.formatDb(telemetry.leftPeakDb)} / ${DspMath.formatDb(telemetry.rightPeakDb)}",
            subtitle = if (telemetry.active) "กำลังวัดเสียง" else "หยุดอยู่",
            valueColor = if (telemetry.clipping) StudioColors.Red else StudioColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        MeterMiniCard(
            title = "ค่าสูงสุด",
            value = DspMath.formatDb(telemetry.peakHoldDb),
            subtitle = if (telemetry.clipping) "เสียงแตก!" else "ปกติ",
            valueColor = if (telemetry.clipping) StudioColors.Red else StudioColors.Cyan,
            modifier = Modifier.weight(1f)
        )
        MeterMiniCard(
            title = "กันเสียงแตก",
            value = "${String.format(java.util.Locale.US, "%.1f", telemetry.limiterReductionDb)} dB",
            subtitle = "กันเกิน ${String.format(java.util.Locale.US, "%.1f", telemetry.appliedHeadroomDb)} dB",
            valueColor = if (telemetry.limiterReductionDb < -0.5f) StudioColors.Amber else StudioColors.Lime,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MeterMiniCard(
    title: String,
    value: String,
    subtitle: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(StudioColors.Surface)
            .border(1.dp, StudioColors.Border, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(text = title, color = StudioColors.TextMuted, fontSize = 10.sp)
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(text = subtitle, color = StudioColors.TextMuted, fontSize = 9.sp, maxLines = 1)
    }
}
