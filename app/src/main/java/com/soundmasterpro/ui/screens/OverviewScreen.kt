package com.soundmasterpro.ui.screens

import android.media.AudioManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundmasterpro.audio.engine.*
import com.soundmasterpro.ui.components.*

@Composable
fun OverviewScreen(
    state: StudioUiState,
    onVisualizer: () -> Unit,
    onToggleDsp: () -> Unit,
    onToggleLoudness: () -> Unit,
    onToggleSystemFx: () -> Unit,
    onReattachSystemFx: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onSelectPreset: (AudioPreset) -> Unit,
    onResetAll: () -> Unit,
    onResetPeakHold: () -> Unit,
    onGoEq: () -> Unit,
    onSetLoud: (Int) -> Unit,
    onSetBass: (Int) -> Unit,
    onSetBand: (Int, Float) -> Unit
) {
    var showGraph by rememberSaveable { mutableStateOf(true) }
    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = {
                showGraph = !showGraph
                if (showGraph) onVisualizer()
            }) { Text(if (showGraph) "ปรับ EQ" else "ดูกราฟ", color = StudioColors.Cyan, fontSize = 13.sp) }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (showGraph) {
                SpectrumAnalyzerCanvas(
                    bins = state.spectrumBins,
                    isPlaying = state.isPlaying || (state.visualizerActive && state.visualizerHasSignal),
                    modifier = Modifier.fillMaxSize()
                )
                if (!state.visualizerPermissionGranted) {
                    TextButton(onClick = onVisualizer, modifier = Modifier.align(Alignment.BottomCenter)) {
                        Text("แตะเพื่ออนุญาตแสดงคลื่นเสียง", color = StudioColors.Cyan)
                    }
                }
            } else {
                EqBoard(state, onSetBand)
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.presets) { preset ->
                ToggleChipButton(
                    label = preset.name,
                    active = preset.id == state.activePresetId,
                    onClick = { onSelectPreset(preset) }
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Knob("เพิ่มเสียง", if (state.volume.loudnessEnabled) state.volume.loudnessLevelDb else 0, StudioColors.Amber, onSetLoud)
            Knob("เบส", if (state.bass.enabled) state.bass.boostDb.toInt() else 0, StudioColors.Magenta, onSetBass)
        }

        VolumeFader()
    }
}

/** Rotary knob, 0 to +12 dB: drag up or right for more, down or left for less. */
@Composable
private fun Knob(label: String, value: Int, color: Color, onChange: (Int) -> Unit) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    var raw = 0f
                    var sent = 0
                    detectDragGestures(onDragStart = {
                        raw = current.toFloat()
                        sent = current
                    }) { event, drag ->
                        event.consume()
                        raw = (raw + (drag.x - drag.y) * 12f / 180.dp.toPx()).coerceIn(0f, 12f)
                        val next = kotlin.math.round(raw).toInt()
                        if (next != sent) {
                            sent = next
                            change(next)
                        }
                    }
                }
            ) {
                val stroke = 7.dp.toPx()
                val arc = Size(size.width - stroke, size.height - stroke)
                val at = Offset(stroke / 2, stroke / 2)
                val style = Stroke(stroke, cap = StrokeCap.Round)
                drawArc(Color(0xFF222836), 135f, 270f, false, at, arc, style = style)
                if (value > 0) drawArc(color, 135f, 270f * value / 12f, false, at, arc, style = style)
                val radius = size.width / 2 - 12.dp.toPx()
                drawCircle(Color(0xFF171B23), radius)
                drawCircle(Color(0xFF4A5160), radius, style = Stroke(2.dp.toPx()))
                val angle = Math.toRadians(135.0 + 270.0 * value / 12.0)
                val dir = Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat())
                drawLine(color, center + dir * (radius * 0.6f), center + dir * (radius * 0.9f), 4.dp.toPx(), StrokeCap.Round)
            }
            Text("+$value", color = if (value > 0) color else StudioColors.TextMuted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Text(label, color = StudioColors.TextMuted, fontSize = 12.sp)
    }
}

/** Mixer faders, ten to a screen; swipe sideways for more, double-tap to zero one. */
@Composable
private fun EqBoard(state: StudioUiState, onSetBand: (Int, Float) -> Unit) {
    val indices = DspMath.activeIndices(state.eqMode).toList()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val strip = maxWidth / 10
        Row(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            indices.forEachIndexed { n, i ->
                val f = DspMath.ISO_BANDS_31[i]
                val name = if (f >= 1000f) "${(f / 1000f).toString().removeSuffix(".0")}k"
                else f.toString().removeSuffix(".0")
                val gain = state.bands31Db.getOrElse(i) { 0f }
                val color = androidx.compose.ui.graphics.lerp(StudioColors.Cyan, StudioColors.Magenta, n / (indices.size - 1f))
                key(i) {
                    val change by rememberUpdatedState { v: Float -> onSetBand(i, v) }
                    Column(Modifier.width(strip).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(
                            Modifier.weight(1f).fillMaxWidth()
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures { event, _ ->
                                        event.consume()
                                        change((12f - 24f * event.position.y / size.height).coerceIn(-12f, 12f))
                                    }
                                }
                                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { change(0f) }) }
                        ) {
                            val cx = size.width / 2
                            val cap = 22.dp.toPx()
                            val y = ((12f - gain) / 24f * size.height).coerceIn(cap / 2, size.height - cap / 2)
                            for (k in 0..12) {
                                val line = size.height * k / 12f
                                drawLine(if (k == 6) Color(0xFF8BE04A) else Color(0xFF3A404C), Offset(cx - 11.dp.toPx(), line), Offset(cx + 11.dp.toPx(), line), 2f)
                            }
                            drawLine(Color(0xFF222836), Offset(cx, 0f), Offset(cx, size.height), 5.dp.toPx())
                            drawLine(color, Offset(cx, size.height / 2), Offset(cx, y), 5.dp.toPx())
                            drawRect(Color(0xFFD9DEE8), Offset(cx - 13.dp.toPx(), y - cap / 2), Size(26.dp.toPx(), cap))
                            drawLine(color, Offset(cx - 13.dp.toPx(), y), Offset(cx + 13.dp.toPx(), y), 3.dp.toPx())
                        }
                        Text(name, color = StudioColors.TextMuted, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Phone media volume, kept in step with the hardware volume keys. */
@Composable
private fun VolumeFader() {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var level by remember { mutableStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(400)
            level = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("VOL", color = StudioColors.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Slider(
            value = level,
            onValueChange = {
                level = it
                runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it.toInt(), 0) }
            },
            valueRange = 0f..max.toFloat(),
            modifier = Modifier.weight(1f)
        )
    }
}
