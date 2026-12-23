package com.soundmasterpro.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.soundmasterpro.audio.engine.*
import com.soundmasterpro.ui.components.*
import java.util.Locale
import kotlin.math.abs

private fun simpleBandColor(freqHz: Float): Color = when {
    freqHz <= 80f -> StudioColors.Violet
    freqHz <= 250f -> Color(0xFF38BDF8)
    freqHz <= 1250f -> StudioColors.Cyan
    freqHz <= 5000f -> StudioColors.Lime
    freqHz <= 10000f -> StudioColors.Amber
    else -> StudioColors.Magenta
}

@Composable
fun SimpleStudioScreen(
    state: StudioUiState,
    onToggleSystemFx: () -> Unit,
    onReattachSystemFx: () -> Unit,
    onEnableVisualizer: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onSelectPreset: (AudioPreset) -> Unit,
    onResetPeakHold: () -> Unit,
    onResetAll: () -> Unit,
    onChangeEqMode: (Int) -> Unit,
    onSetEqBand: (Int, Float) -> Unit,
    onToggleEqBypass: () -> Unit,
    onResetEqFlat: () -> Unit,
    onSetPreamp: (Float) -> Unit,
    onSetBassBoost: (Float) -> Unit,
    onSetLoudness: (Int) -> Unit
) {
    val activeDevice = state.outputDevices.firstOrNull()?.name ?: "ลำโพงเครื่อง"
    val fxStatus = state.systemFxStatus
    val fxAccent = when {
        !state.systemFxEnabled -> StudioColors.TextMuted
        fxStatus.pausedForBuiltIn -> StudioColors.Cyan
        fxStatus.attached -> StudioColors.Lime
        else -> StudioColors.Amber
    }
    val indices = DspMath.activeIndices(state.eqMode)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. การ์ดสถานะปรับเสียงแอปอื่น (System Audio FX)
        StudioPanel(borderColor = fxAccent.copy(alpha = 0.55f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ปรับเสียงแอปอื่นในเครื่อง",
                        color = StudioColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = fxStatus.message,
                        color = fxAccent,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                Switch(
                    checked = state.systemFxEnabled,
                    onCheckedChange = { onToggleSystemFx() },
                    colors = SwitchDefaults.colors(checkedTrackColor = StudioColors.Lime)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ToggleChipButton(
                    label = "เชื่อมต่อใหม่",
                    active = fxStatus.attached,
                    accent = StudioColors.Cyan,
                    onClick = onReattachSystemFx,
                    modifier = Modifier.weight(1f)
                )
                ToggleChipButton(
                    label = "ตั้งค่าเสียงเครื่อง",
                    active = false,
                    accent = StudioColors.Violet,
                    onClick = onOpenSoundSettings,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. ภาพรวม (สเปกตรัม + มิเตอร์ + โหมดเสียงสำเร็จรูป)
        StudioPanel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ภาพรวมเสียง",
                        color = StudioColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "ลำโพง/หูฟัง: $activeDevice · ${state.sampleRate} Hz",
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
                TextButton(onClick = onResetPeakHold) {
                    Text("ล้างค่าสูงสุด", color = StudioColors.Cyan, fontSize = 11.sp)
                }
            }

            val showLiveGraph = state.isPlaying || (state.visualizerActive && state.visualizerHasSignal)
            val graphIdleText = when {
                state.visualizerActive -> "กำลังฟังเสียงจากเครื่อง — เปิดเพลงเพื่อดูกราฟ"
                state.visualizerPermissionGranted -> state.visualizerMessage
                else -> "กด \"เปิดกราฟเสียง\" เพื่อดูคลื่นจากแอปอื่น"
            }
            SpectrumAnalyzerCanvas(
                bins = state.spectrumBins,
                isPlaying = showLiveGraph,
                idleText = graphIdleText
            )
            if (!state.isPlaying && !state.visualizerActive) {
                ToggleChipButton(
                    label = if (state.visualizerPermissionGranted) "เชื่อมต่อกราฟเสียงใหม่" else "เปิดกราฟเสียงจากแอปอื่น",
                    active = false,
                    accent = StudioColors.Cyan,
                    onClick = onEnableVisualizer,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            MeterCardsGrid(telemetry = state.telemetry)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "โหมดเสียงสำเร็จรูป (${state.presets.firstOrNull { it.id == state.activePresetId }?.name ?: "กำหนดเอง"})",
                    color = StudioColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onResetAll) {
                    Text("รีเซ็ตทั้งหมด", color = StudioColors.Red, fontSize = 11.sp)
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
        }

        // 3. ปรับด่วน (ความดัง + เบส)
        StudioPanel {
            Text(
                text = "เร่งความดังและเบสแบบง่าย",
                color = StudioColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0 to "ปกติ", 3 to "+3 dB", 6 to "+6 dB", 9 to "+9 dB").forEach { (db, label) ->
                    val active = (db == 0 && !state.volume.loudnessEnabled) ||
                        (state.volume.loudnessEnabled && state.volume.loudnessLevelDb == db)
                    ToggleChipButton(
                        label = label,
                        active = active,
                        accent = StudioColors.Amber,
                        onClick = { onSetLoudness(db) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            LabeledStudioSlider(
                label = "เพิ่มเบส",
                valueText = DspMath.formatDb(if (state.bass.enabled) state.bass.boostDb else 0f),
                value = if (state.bass.enabled) state.bass.boostDb else 0f,
                valueRange = 0f..12f,
                accent = StudioColors.Violet,
                onValueChange = onSetBassBoost
            )
            LabeledStudioSlider(
                label = "ระดับเสียงนำเข้า (Preamp)",
                valueText = DspMath.formatDb(state.volume.preampDb),
                value = state.volume.preampDb,
                valueRange = -12f..12f,
                accent = StudioColors.Cyan,
                onValueChange = onSetPreamp
            )
        }

        // 4. EQ (อยู่ในหน้าเดียวกัน ไม่ต้องสลับแท็บ)
        StudioPanel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ปรับ EQ (${state.eqMode} แบนด์)",
                    color = StudioColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleChipButton(
                        label = if (state.eqBypass) "ปิด EQ อยู่" else "ข้าม EQ",
                        active = state.eqBypass,
                        accent = StudioColors.Amber,
                        onClick = onToggleEqBypass
                    )
                    ToggleChipButton(
                        label = "ค่าเดิม",
                        active = false,
                        accent = StudioColors.Cyan,
                        onClick = onResetEqFlat
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(10, 20, 31).forEach { mode ->
                    ToggleChipButton(
                        label = "$mode แบนด์",
                        active = state.eqMode == mode,
                        onClick = { onChangeEqMode(mode) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            FrequencyCurveCanvas(
                sampleRate = state.sampleRate,
                bands31Db = state.bands31Db,
                eqBypass = state.eqBypass,
                bass = state.bass,
                trebleVolumeDb = state.volume.trebleVolumeDb
            )

            Text(
                text = "ลากขึ้น/ลงเพื่อปรับ (-12 ถึง +12 dB) · ปัดซ้าย/ขวาเพื่อดูย่านความถี่อื่น",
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
                    SimpleVerticalFader(
                        freqLabel = DspMath.formatFreq(freq),
                        gainDb = gain,
                        accent = simpleBandColor(freq),
                        enabled = !state.eqBypass,
                        onChange = { onSetEqBand(idx31, it) }
                    )
                }
            }
        }

        // คำแนะนำสั้น ๆ สำหรับ OPPO ColorOS 15
        Text(
            text = "คำแนะนำ OPPO ColorOS 15: หากเสียงจากแอปอื่นยังไม่เปลี่ยน ให้ลองปิด OReality Audio ในตั้งค่าเสียง และอนุญาตให้แอปนี้ทำงานเบื้องหลัง หรือกดเลือกไฟล์เพลงเล่นผ่านเครื่องเล่นด้านล่างซึ่งปรับ EQ 31 แบนด์ได้ทุกเครื่อง",
            color = StudioColors.TextMuted,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SimpleVerticalFader(
    freqLabel: String,
    gainDb: Float,
    accent: Color,
    enabled: Boolean,
    onChange: (Float) -> Unit
) {
    val trackHeightDp = 185.dp
    Column(
        modifier = Modifier.width(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = if (gainDb > 0.05f) {
                "+${String.format(Locale.US, "%.1f", gainDb)}"
            } else {
                String.format(Locale.US, "%.1f", gainDb)
            },
            color = if (enabled) accent else StudioColors.TextMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )

        Canvas(
            modifier = Modifier
                .width(34.dp)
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

            drawRoundRect(
                color = Color(0x3394A3B8),
                topLeft = Offset(cx - 2.5f, 0f),
                size = Size(5f, h),
                cornerRadius = CornerRadius(3f, 3f)
            )
            drawLine(
                color = Color(0x55E2E8F0),
                start = Offset(4f, midY),
                end = Offset(w - 4f, midY),
                strokeWidth = 1.5f
            )

            val norm = ((gainDb + 12f) / 24f).coerceIn(0f, 1f)
            val thumbY = (1f - norm) * h
            val fillTop = minOf(thumbY, midY)
            val fillH = abs(thumbY - midY)
            if (fillH > 1f) {
                drawRoundRect(
                    color = if (enabled) accent.copy(alpha = 0.7f) else StudioColors.TextMuted.copy(alpha = 0.4f),
                    topLeft = Offset(cx - 2.5f, fillTop),
                    size = Size(5f, fillH),
                    cornerRadius = CornerRadius(3f, 3f)
                )
            }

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
