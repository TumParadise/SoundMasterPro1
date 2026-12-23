package com.soundmasterpro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soundmasterpro.audio.engine.StudioTab
import com.soundmasterpro.audio.engine.StudioUiState
import com.soundmasterpro.ui.StudioViewModel
import com.soundmasterpro.ui.components.StudioColors
import com.soundmasterpro.ui.screens.BassVolumeScreen
import com.soundmasterpro.ui.screens.DevicesScreen
import com.soundmasterpro.ui.screens.EffectsScreen
import com.soundmasterpro.ui.screens.EqualizerScreen
import com.soundmasterpro.ui.screens.OverviewScreen

private val FuturisticColors = androidx.compose.material3.darkColorScheme(
    primary = StudioColors.Cyan,
    secondary = StudioColors.Magenta,
    tertiary = StudioColors.Violet,
    background = StudioColors.Bg,
    surface = StudioColors.Surface,
    surfaceVariant = StudioColors.Panel,
    onPrimary = StudioColors.Bg,
    onBackground = StudioColors.TextPrimary,
    onSurface = StudioColors.TextPrimary,
    onSurfaceVariant = StudioColors.TextMuted,
    error = StudioColors.Red
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        setContent {
            MaterialTheme(colorScheme = FuturisticColors) {
                SoundMasterApp()
            }
        }
    }
}

@Composable
private fun SoundMasterApp(vm: StudioViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current

    val requestNotificationPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) vm.reattachSystemFx() }

    val requestVisualizerPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> vm.onVisualizerPermissionResult(granted) }

    val askLiveVisualizer = {
        if (state.visualizerPermissionGranted) vm.onVisualizerPermissionResult(true)
        else requestVisualizerPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(Unit) {
        vm.refreshDevices()
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val openSoundSettings: () -> Unit = {
        runCatching { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        Unit
    }

    Column(
        modifier = Modifier.fillMaxSize().background(StudioColors.Bg)
    ) {
        FuturisticHeader(state = state, onPower = vm::togglePower)

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.activeTab) {
                StudioTab.OVERVIEW -> OverviewScreen(
                    state = state,
                    onVisualizer = askLiveVisualizer,
                    onToggleDsp = vm::toggleDsp,
                    onToggleLoudness = vm::toggleLoud,
                    onToggleSystemFx = vm::toggleSystemFx,
                    onReattachSystemFx = vm::reattachSystemFx,
                    onOpenSoundSettings = openSoundSettings,
                    onSelectPreset = vm::applyPreset,
                    onResetAll = vm::resetAll,
                    onResetPeakHold = vm::resetPeakHold,
                    onGoEq = { vm.selectTab(StudioTab.EQ) },
                    onSetLoud = vm::setLoudLevel,
                    onSetBass = vm::setBassLevel,
                    onSetBand = vm::setEqBand
                )
                StudioTab.EQ -> EqualizerScreen(
                    state = state,
                    onChangeMode = vm::setEqMode,
                    onSetBand = vm::setEqBand,
                    onSetPreamp = { value -> vm.updateVolume { it.copy(preampDb = value) } },
                    onToggleBypass = vm::toggleEqBypass,
                    onResetFlat = vm::resetEqFlat
                )
                StudioTab.DEVICES -> DevicesScreen(
                    state = state,
                    onRefreshDevices = vm::refreshDevices,
                    onToggleSystemFx = vm::toggleSystemFx,
                    onReattachSystemFx = vm::reattachSystemFx,
                    onOpenSoundSettings = openSoundSettings,
                    onApplyPreset = vm::applyPreset,
                    onSavePreset = vm::saveCustomPreset,
                    onDeletePreset = vm::deleteCustomPreset
                )
                else -> Unit
            }
        }

        FuturisticNavigation(
            selected = state.activeTab,
            onSelect = vm::selectTab
        )
    }
}

@Composable
private fun FuturisticHeader(state: StudioUiState, onPower: () -> Unit) {
    val active = state.dspEnabled && state.systemFxEnabled
    Surface(
        color = StudioColors.Surface,
        border = BorderStroke(1.dp, StudioColors.Cyan.copy(alpha = 0.18f)),
        shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
    ) {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(35.dp).background(
                        Brush.linearGradient(listOf(StudioColors.Cyan.copy(alpha = 0.25f), StudioColors.Violet.copy(alpha = 0.22f))),
                        RoundedCornerShape(10.dp)
                    ), contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = StudioColors.Cyan, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f).padding(start = 9.dp)) {
                    Text("SOUND MASTER", color = StudioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Black, letterSpacing = 1.1.sp)
                    Text("PRO  /  DJ CONSOLE", color = StudioColors.Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (active && state.systemFxStatus.attached) "● ONLINE" else "● STANDBY", color = if (active && state.systemFxStatus.attached) StudioColors.Lime else StudioColors.Amber, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text(if (state.nativeDspReady) "NATIVE ENGINE" else "DSP FALLBACK", color = StudioColors.TextMuted, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                }
                Spacer(Modifier.size(7.dp))
                Box(
                    modifier = Modifier.size(39.dp).background(
                        if (active) StudioColors.Cyan.copy(alpha = 0.15f) else StudioColors.Panel,
                        CircleShape
                    ).clickable(onClick = onPower), contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "เปิด/ปิด", tint = if (active) StudioColors.Cyan else StudioColors.TextMuted)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = state.outputDevices.firstOrNull()?.name ?: "AUDIO OUTPUT · SYSTEM",
                    color = StudioColors.TextMuted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${state.sampleRate / 1000f} kHz  •  ${if (state.isPlaying) "PLAYING" else "READY"}",
                    color = StudioColors.Cyan, fontSize = 9.sp, fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun FuturisticNavigation(selected: StudioTab, onSelect: (StudioTab) -> Unit) {
    val items = listOf(
        Triple(StudioTab.OVERVIEW, "HOME", Icons.Rounded.Home),
        Triple(StudioTab.EQ, "EQ", Icons.Rounded.GraphicEq),
        Triple(StudioTab.DEVICES, "DEVICE", Icons.Rounded.SettingsInputComponent)
    )
    Surface(
        color = StudioColors.Surface,
        border = BorderStroke(1.dp, StudioColors.Border),
        shape = RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 4.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (tab, label, icon) ->
                val isSelected = selected == tab
                Column(
                    modifier = Modifier.weight(1f).clickable { onSelect(tab) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier.size(width = 42.dp, height = 27.dp).background(
                            if (isSelected) StudioColors.Cyan.copy(alpha = 0.13f) else Color.Transparent,
                            RoundedCornerShape(9.dp)
                        ), contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = label, tint = if (isSelected) StudioColors.Cyan else StudioColors.TextMuted, modifier = Modifier.size(18.dp))
                    }
                    Text(label, color = if (isSelected) StudioColors.Cyan else StudioColors.TextMuted, fontSize = 8.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium, letterSpacing = 0.5.sp)
                }
            }
        }
    }
}
