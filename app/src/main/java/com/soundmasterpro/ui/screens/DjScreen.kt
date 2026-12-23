package com.soundmasterpro.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundmasterpro.audio.engine.DspMath
import com.soundmasterpro.audio.engine.AudioPreset
import android.media.AudioManager
import androidx.compose.material3.Slider
import androidx.compose.ui.platform.LocalContext
import com.soundmasterpro.audio.engine.StudioUiState
import com.soundmasterpro.ui.components.StudioColors

private fun deckColor(i: Int, count: Int) =
    if (i < count / 2) StudioColors.Cyan else StudioColors.Magenta

@Composable
fun DjScreen(
    state: StudioUiState,
    onTogglePower: () -> Unit,
    onGraphTap: () -> Unit,
    onChangeEqMode: (Int) -> Unit,
    onSetEqBand: (Int, Float) -> Unit,
    onResetEqFlat: () -> Unit,
    onPreset: (AudioPreset) -> Unit,
    onLoud: () -> Unit,
    onBass: () -> Unit,
    onReverb: () -> Unit
) {
    val on = state.dspEnabled && state.systemFxEnabled
    val indices = DspMath.activeIndices(state.eqMode).toList()
    Column(
        Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pad(if (on) "ON" else "OFF", on, StudioColors.Lime, onTogglePower)
            Spacer(Modifier.weight(1f))
            listOf(10, 20, 31).forEach { m ->
                Pad("$m", state.eqMode == m, StudioColors.Cyan, { onChangeEqMode(m) })
            }
            Pad("FLAT", false, StudioColors.Amber, onResetEqFlat)
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF07090F)).clickable(onClick = onGraphTap)
        ) {
            LedSpectrum(state.spectrumBins, state.isPlaying || state.visualizerHasSignal)
            val hint = state.errorMessage
                ?: if (!state.visualizerPermissionGranted) "แตะเพื่อเปิดกราฟ" else null
            if (hint != null) Text(hint, color = StudioColors.TextMuted, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Center).padding(16.dp))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            state.presets.forEach { p ->
                Pad(p.name, state.activePresetId == p.id, StudioColors.Cyan, { onPreset(p) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pad("เพิ่มเสียง", state.volume.loudnessEnabled, StudioColors.Amber, onLoud, Modifier.weight(1f))
            Pad("เบส", state.bass.enabled, StudioColors.Magenta, onBass, Modifier.weight(1f))
            Pad("เสียงก้อง", state.effects.reverbEnabled, StudioColors.Lime, onReverb, Modifier.weight(1f))
        }
        VolumeBar()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(1.dp).background(Color(0xFF5A606C)))
            Text("EQ", color = Color(0xFF9AA0AC), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp))
            Box(Modifier.weight(1f).height(1.dp).background(Color(0xFF5A606C)))
        }
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        BoxWithConstraints(Modifier.fillMaxWidth().height(250.dp)) {
            val stripWidth = maxWidth / 10
            Row(Modifier.fillMaxSize().horizontalScroll(scroll)) {
                indices.forEachIndexed { n, i ->
                    val f = DspMath.ISO_BANDS_31[i]
                    val hz = if (f >= 1000f) "${(f / 1000f).toString().removeSuffix(".0")}k"
                    else f.toString().removeSuffix(".0")
                    key(i) {
                        Fader(hz, state.bands31Db.getOrElse(i) { 0f },
                            Color.hsv(n * 300f / indices.size, 0.85f, 1f), stripWidth) { onSetEqBand(i, it) }
                    }
                }
            }
        }
        // bottom slider: moves across the bands
        Canvas(
            Modifier.fillMaxWidth().height(30.dp).pointerInput(Unit) {
                fun jump(x: Float) {
                    val knob = 30.dp.toPx()
                    val t = ((x - knob / 2) / (size.width - knob)).coerceIn(0f, 1f)
                    scope.launch { scroll.scrollTo((t * scroll.maxValue).toInt()) }
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    jump(down.position.x)
                    drag(down.id) { it.consume(); jump(it.position.x) }
                }
            }
        ) {
            listOf(0.38f, 0.62f).forEach {
                drawLine(Color(0xFF2A3348), Offset(0f, size.height * it), Offset(size.width, size.height * it), 5.dp.toPx())
            }
            val knob = 30.dp.toPx()
            val t = if (scroll.maxValue > 0) scroll.value.toFloat() / scroll.maxValue else 0f
            val x = t * (size.width - knob)
            val r = CornerRadius(8.dp.toPx())
            drawRoundRect(Color(0xFF1B2029), Offset(x, 0f), Size(knob, size.height), r)
            drawRoundRect(Color(0xFF7A8292), Offset(x, 0f), Size(knob, size.height), r, style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun Pad(text: String, active: Boolean, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier.height(40.dp).widthIn(min = 48.dp).clip(shape)
            .background(if (active) color.copy(alpha = 0.22f) else Color(0xFF10141D))
            .border(1.dp, if (active) color else Color(0xFF252B38), shape)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (active) color else StudioColors.TextMuted, fontSize = 13.sp) }
}

/** LED bars with falling peak caps, redrawn every frame so movement stays smooth. */
@Composable
private fun LedSpectrum(bins: FloatArray, live: Boolean) {
    val latest by rememberUpdatedState(bins)
    val isLive by rememberUpdatedState(live)
    val bars = 32
    val level = remember { FloatArray(bars) }
    val peak = remember { FloatArray(bars) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { now ->
            val data = latest
            for (b in 0 until bars) {
                var target = 0f
                if (isLive && data.isNotEmpty()) {
                    val from = b * data.size / bars
                    val to = maxOf(from + 1, (b + 1) * data.size / bars)
                    for (k in from until minOf(to, data.size)) target = maxOf(target, data[k])
                }
                level[b] = maxOf(target.coerceIn(0f, 1f), level[b] * 0.86f)
                peak[b] = maxOf(level[b], peak[b] - 0.008f)
            }
            frame = now
        }
    }
    Canvas(Modifier.fillMaxSize().padding(8.dp)) {
        frame // read so the canvas redraws each frame
        val slot = size.width / bars
        val segments = 28
        val cell = size.height / segments
        for (b in 0 until bars) {
            val x = b * slot + 1f
            val lit = (level[b] * segments).toInt()
            for (s in 0 until segments) {
                val base = when {
                    s >= segments - 4 -> StudioColors.Red
                    s >= segments - 10 -> StudioColors.Amber
                    else -> deckColor(b, bars)
                }
                drawRect(
                    if (s < lit) base else base.copy(alpha = 0.07f),
                    Offset(x, size.height - (s + 1) * cell), Size(slot - 2f, cell - 2f)
                )
            }
            drawRect(Color.White, Offset(x, (size.height * (1f - peak[b]) - 3f).coerceAtLeast(0f)), Size(slot - 2f, 3f))
        }
    }
}

/** One mixer channel strip: coloured frequency, tick scale, chunky cap with a lit slot. */
@Composable
private fun Fader(label: String, gain: Float, color: Color, width: Dp, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.width(width).fillMaxHeight().padding(horizontal = 1.5.dp).clip(shape)
            .background(Color(0xFF171B23)).border(1.dp, Color(0xFF4A5160), shape).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Canvas(
            Modifier.weight(1f).fillMaxWidth()
                .pointerInput(Unit) {
                    detectVerticalDragGestures { e, _ ->
                        e.consume()
                        val half = 16.dp.toPx()
                        val t = (e.position.y - half) / (size.height - 2 * half)
                        change((12f - 24f * t).coerceIn(-12f, 12f))
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { change(0f) }) }
        ) {
            val cx = size.width / 2
            val half = 16.dp.toPx()
            val travel = size.height - 2 * half
            val tick = size.width * 0.38f
            for (k in 0..24) {
                val y = half + travel * k / 24f
                val c = when {
                    k == 12 -> Color(0xFF8BE04A)
                    k % 3 == 0 -> Color(0xFF6B2028)
                    else -> Color(0xFF777D88)
                }
                drawLine(c, Offset(cx - tick, y), Offset(cx + tick, y), if (k % 3 == 0) 4.dp.toPx() else 2.dp.toPx())
            }
            drawLine(Color.Black, Offset(cx, half / 2), Offset(cx, size.height - half / 2), 7.dp.toPx())
            val y = half + travel * (12f - gain) / 24f
            val capW = size.width * 0.96f
            val top = Offset(cx - capW / 2, y - half)
            val cap = Size(capW, 2 * half)
            val r = CornerRadius(6.dp.toPx())
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3A414F), Color(0xFF0C0F15)), top.y, top.y + cap.height), top, cap, r)
            drawRoundRect(Color(0xFF8A92A3), top, cap, r, style = Stroke(2.5.dp.toPx()))
            val slot = Size(capW * 0.5f, 6.dp.toPx())
            val at = Offset(cx - slot.width / 2, y - slot.height / 2)
            val glow = 3.dp.toPx()
            drawRect(Color(0x558FA0FF), at - Offset(glow, glow), Size(slot.width + 2 * glow, slot.height + 2 * glow))
            drawRect(Color(0xFFDDE0FF), at, slot)
        }
    }
}

/** Phone media volume, kept in step with the hardware volume keys. */
@Composable
private fun VolumeBar() {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var level by remember { mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    LaunchedEffect(Unit) {
        while (true) {
            level = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            kotlinx.coroutines.delay(400)
        }
    }
    fun set(v: Int) {
        level = v.coerceIn(0, max)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pad("−", false, StudioColors.Cyan, { set(level - 1) })
        Slider(level.toFloat(), { set(it.toInt()) }, Modifier.weight(1f), valueRange = 0f..max.toFloat())
        Pad("+", false, StudioColors.Cyan, { set(level + 1) })
    }
}
