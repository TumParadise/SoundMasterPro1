package com.soundmasterpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundmasterpro.audio.engine.AudioPreset
import com.soundmasterpro.audio.engine.StudioUiState
import com.soundmasterpro.ui.components.*

@Composable
fun DevicesScreen(
    state: StudioUiState,
    onRefreshDevices: () -> Unit,
    onToggleSystemFx: () -> Unit,
    onReattachSystemFx: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onApplyPreset: (AudioPreset) -> Unit,
    onSavePreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit
) {
    var presetName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioPanel {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Output Devices", color = StudioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onRefreshDevices) {
                    Text("รีเฟรช", color = StudioColors.Cyan, fontSize = 12.sp)
                }
            }
            state.outputDevices.forEach { dev ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(dev.name, color = StudioColors.TextPrimary, fontSize = 12.sp)
                    Text(dev.typeLabel, color = StudioColors.Cyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        StudioPanel {
            Text("Diagnostics & ความสามารถ Android", color = StudioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "Native C++ DSP (soundmaster_dsp): ${if (state.nativeDspReady) "พร้อมทำงาน" else "ไม่รองรับบนอุปกรณ์นี้ (ใช้ Fallback)"}",
                color = if (state.nativeDspReady) StudioColors.Lime else StudioColors.Amber,
                fontSize = 12.sp
            )
            Text(
                text = "Sample Rate: ${state.sampleRate} Hz · Built-in Session ID: ${state.audioSessionId}",
                color = StudioColors.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "System Audio FX: ${state.systemFxStatus.message}",
                color = when {
                    !state.systemFxEnabled -> StudioColors.TextMuted
                    state.systemFxStatus.attached -> StudioColors.Lime
                    state.systemFxStatus.pausedForBuiltIn -> StudioColors.Cyan
                    else -> StudioColors.Amber
                },
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ToggleChipButton(
                    label = if (state.systemFxEnabled) "System FX: เปิด" else "System FX: ปิด",
                    active = state.systemFxEnabled,
                    accent = StudioColors.Lime,
                    onClick = onToggleSystemFx,
                    modifier = Modifier.weight(1f)
                )
                ToggleChipButton(
                    label = "เชื่อมต่อใหม่",
                    active = state.systemFxStatus.attached,
                    accent = StudioColors.Cyan,
                    onClick = onReattachSystemFx,
                    modifier = Modifier.weight(1f)
                )
            }
            TextButton(onClick = onOpenSoundSettings) {
                Text("เปิดการตั้งค่าเสียงของ Android", color = StudioColors.Violet, fontSize = 12.sp)
            }
            Text(
                text = "หมายเหตุ: System FX ใช้ DynamicsProcessing / AudioEffect API ทางการของ Android (MODIFY_AUDIO_SETTINGS) โดยไม่ใช้ Accessibility Service หรือแอบบันทึกเสียงไมโครโฟน\nสำหรับ OPPO ColorOS 15: หากเสียงจากแอปอื่นยังไม่เปลี่ยน ให้ลองปิด OReality Audio ในตั้งค่าเสียง และอนุญาตให้แอปนี้ทำงานเบื้องหลัง (Battery Optimization)",
                color = StudioColors.TextMuted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }

        StudioPanel {
            Text("บันทึก / จัดการ Presets (${state.presets.size})", color = StudioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    placeholder = { Text("ชื่อ Preset ใหม่", fontSize = 12.sp, color = StudioColors.TextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = StudioColors.TextPrimary,
                        unfocusedTextColor = StudioColors.TextPrimary,
                        focusedBorderColor = StudioColors.Cyan,
                        unfocusedBorderColor = StudioColors.Border,
                        cursorColor = StudioColors.Cyan,
                        focusedContainerColor = StudioColors.Surface,
                        unfocusedContainerColor = StudioColors.Surface
                    ),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (presetName.isNotBlank()) {
                            onSavePreset(presetName)
                            presetName = ""
                        }
                    },
                    enabled = presetName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = StudioColors.Cyan, contentColor = StudioColors.Bg)
                ) {
                    Text("บันทึก", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            state.presets.forEach { p ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { onApplyPreset(p) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = p.name + if (p.id == state.activePresetId) " ✓" else "",
                                color = if (p.id == state.activePresetId) StudioColors.Cyan else StudioColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(p.description, color = StudioColors.TextMuted, fontSize = 10.sp)
                        }
                    }
                    if (!p.isBuiltIn) {
                        TextButton(onClick = { onDeletePreset(p.id) }) {
                            Text("ลบ", color = StudioColors.Red, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
