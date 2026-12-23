package com.soundmasterpro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object StudioColors {
    val Bg = Color(0xFF04070D)
    val Surface = Color(0xFF090F19)
    val Panel = Color(0xFF0D1724)
    val Border = Color(0x3566D9F2)
    val Cyan = Color(0xFF20E5FF)
    val Violet = Color(0xFF8B7CFF)
    val Lime = Color(0xFF4ADE80)
    val Amber = Color(0xFFFBBF24)
    val Magenta = Color(0xFFFF4FD8)
    val Red = Color(0xFFFB7185)
    val TextPrimary = Color(0xFFE6EDF7)
    val TextMuted = Color(0xFF94A3B8)
}

@Composable
fun StudioPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = StudioColors.Border,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = StudioColors.Panel,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            content = content
        )
    }
}

@Composable
fun LabeledStudioSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accent: Color = StudioColors.Cyan,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = StudioColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueText,
                color = accent,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = StudioColors.TextPrimary,
                activeTrackColor = accent,
                inactiveTrackColor = Color(0x3394A3B8)
            )
        )
    }
}

@Composable
fun ToggleChipButton(
    label: String,
    active: Boolean,
    accent: Color = StudioColors.Cyan,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        border = BorderStroke(1.dp, if (active) accent.copy(alpha = 0.7f) else StudioColors.Border),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (active) accent.copy(alpha = 0.18f) else StudioColors.Surface,
            contentColor = if (active) accent else StudioColors.TextMuted
        )
    ) {
        Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
