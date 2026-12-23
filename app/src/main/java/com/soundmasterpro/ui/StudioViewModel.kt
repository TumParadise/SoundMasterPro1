package com.soundmasterpro.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soundmasterpro.audio.device.AudioDeviceHelper
import com.soundmasterpro.audio.device.SystemAudioEffectController
import com.soundmasterpro.audio.device.SystemAudioVisualizer
import com.soundmasterpro.audio.engine.*
import com.soundmasterpro.data.PresetStorage
import com.soundmasterpro.service.AudioPlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max

class StudioViewModel(app: Application) : AndroidViewModel(app) {
    private val player = BuiltInAudioPlayer(app.applicationContext)
    private val storage = PresetStorage(app.applicationContext)
    private val systemFx = SystemAudioEffectController(app.applicationContext)
    private val sysVisualizer = SystemAudioVisualizer(app.applicationContext)

    private val _state = MutableStateFlow(
        StudioUiState(
            nativeDspReady = NativeDspBridge.isAvailable,
            systemEffectSupported = player.checkSystemEqualizerSupport(),
            outputDevices = AudioDeviceHelper.listOutputDevices(app.applicationContext)
        )
    )
    val state: StateFlow<StudioUiState> = _state.asStateFlow()

    private var telemetryJob: Job? = null
    private val rawTelemetry = FloatArray(6)
    private val rawSpectrum = FloatArray(512)
    private var peakHoldDb = -96f

    init {
        if (NativeDspBridge.isAvailable) {
            NativeDspBridge.nativeInit(48000f)
        }
        syncAllToNative(_state.value)
        systemFx.startListening { status ->
            _state.update { it.copy(systemFxStatus = status, systemEffectSupported = status.attached || it.systemEffectSupported) }
            syncSystemVisualizer()
        }
        syncSystemFx(_state.value, forceReattach = true)
        _state.update { it.copy(visualizerPermissionGranted = sysVisualizer.hasPermission()) }
        syncSystemVisualizer()

        viewModelScope.launch {
            storage.presetsFlow.collect { list ->
                _state.update { it.copy(presets = list) }
            }
        }
    }

    private fun syncAllToNative(s: StudioUiState) {
        val headroom = if (s.volume.autoHeadroom) {
            DspMath.computeAutoHeadroomDb(
                s.bands31Db, s.eqBypass, s.bass,
                s.volume.loudnessEnabled, s.volume.loudnessLevelDb, s.volume.preampDb
            )
        } else 0f

        val masterLin = (s.volume.masterVolumePct / 100f) * DspMath.dbToLinear(s.volume.outputGainDb)
        player.setFallbackGain(if (s.volume.muted) 0f else masterLin)

        if (!NativeDspBridge.isAvailable) return

        NativeDspBridge.nativeSetEqBypass(s.eqBypass)
        for (i in s.bands31Db.indices) {
            NativeDspBridge.nativeSetEqBand(i, s.bands31Db[i])
        }
        NativeDspBridge.nativeSetBassParams(
            s.bass.enabled, s.bass.boostDb, s.bass.subBassDb, s.bass.punchDb,
            s.bass.frequencyHz, s.bass.q, s.bass.volumeDb, s.bass.mixPct
        )
        NativeDspBridge.nativeSetToneAndEffects(
            s.volume.trebleVolumeDb,
            s.effects.hpfEnabled, s.effects.hpfHz,
            s.effects.lpfEnabled, s.effects.lpfHz,
            s.effects.vocalEnabled, s.effects.vocalDb,
            s.effects.dynBassEnabled, s.effects.dynBassDb,
            s.effects.trebleEnhEnabled, s.effects.trebleEnhDb,
            s.effects.stereoWidthPct
        )
        NativeDspBridge.nativeSetCompressor(
            s.effects.compEnabled, s.effects.compThresholdDb,
            s.effects.compRatio, s.effects.compAttackMs, s.effects.compReleaseMs
        )
        NativeDspBridge.nativeSetLimiter(
            s.effects.limiterEnabled || s.volume.loudnessEnabled,
            s.effects.limiterCeilingDb, s.effects.limiterReleaseMs
        )
        val loudDb = if (s.volume.loudnessEnabled) s.volume.loudnessLevelDb.toFloat() else 0f
        NativeDspBridge.nativeSetGains(
            s.dspEnabled, s.volume.preampDb, headroom, loudDb,
            masterLin, s.volume.leftGainDb, s.volume.rightGainDb, s.volume.balance, s.volume.muted
        )
    }

    private var lastNotifText: String? = null

    private fun updateRunningNotification(s: StudioUiState) {
        val appCtx = getApplication<Application>()
        val shouldShow = s.isPlaying || (s.systemFxEnabled && s.dspEnabled)
        if (!shouldShow) {
            if (lastNotifText != null) {
                lastNotifText = null
                AudioPlaybackService.stop(appCtx)
            }
            return
        }
        val text = when {
            s.isPlaying -> "กำลังเล่นเสียงในแอป · ปรับ EQ 31 แบนด์"
            s.systemFxStatus.attached && s.systemFxStatus.eqBandCount > 0 ->
                "กำลังปรับเสียงแอปอื่น (${s.systemFxStatus.eqBandCount} แบนด์ + Limiter)"
            s.systemFxStatus.attached -> "กำลังเชื่อมต่อเสียงแอปอื่น"
            else -> "เปิดทำงานอยู่ · รอเชื่อมต่อเสียง"
        }
        if (text != lastNotifText) {
            lastNotifText = text
            AudioPlaybackService.showOrUpdate(appCtx, text)
        }
    }

    private fun syncSystemFx(s: StudioUiState, forceReattach: Boolean = false) {
        val status = systemFx.applyState(s, forceReattach)
        systemFx.applySpace(s.effects.reverbEnabled && s.dspEnabled && s.systemFxEnabled)
        val merged = s.copy(
            systemFxStatus = status,
            systemEffectSupported = status.attached || s.systemEffectSupported
        )
        _state.update {
            it.copy(
                systemFxStatus = status,
                systemEffectSupported = status.attached || it.systemEffectSupported
            )
        }
        updateRunningNotification(merged)
    }

    private fun updateAndSync(transform: (StudioUiState) -> StudioUiState) {
        var latest: StudioUiState? = null
        _state.update { prev ->
            val next = transform(prev)
            syncAllToNative(next)
            latest = next
            next
        }
        latest?.let { syncSystemFx(it) }
    }

    fun selectTab(tab: StudioTab) = _state.update { it.copy(activeTab = tab, errorMessage = null) }

    fun dismissBanner() = _state.update { it.copy(errorMessage = null, statusMessage = null) }

    fun toggleSystemFx() = updateAndSync { it.copy(systemFxEnabled = !it.systemFxEnabled) }

    fun reattachSystemFx() {
        lastNotifText = null
        syncSystemFx(_state.value, forceReattach = true)
        syncSystemVisualizer(forceRestart = true)
    }

    fun onVisualizerPermissionResult(granted: Boolean) {
        _state.update {
            it.copy(
                visualizerPermissionGranted = granted,
                visualizerMessage = if (granted) {
                    "กำลังเชื่อมต่อกราฟเสียงจริง..."
                } else {
                    "ไม่ได้รับอนุญาตสิทธิ์แสดงคลื่นเสียง — ใช้กราฟจากเครื่องเล่นในแอปแทนได้"
                }
            )
        }
        if (granted) {
            syncSystemVisualizer(forceRestart = true)
        } else {
            sysVisualizer.stop()
            _state.update { it.copy(visualizerActive = false, visualizerHasSignal = false) }
        }
    }

    private fun syncSystemVisualizer(forceRestart: Boolean = false) {
        val current = _state.value
        if (current.isPlaying) {
            sysVisualizer.stop()
            _state.update { it.copy(visualizerActive = false, visualizerHasSignal = false) }
            return
        }
        if (!sysVisualizer.hasPermission()) {
            sysVisualizer.stop()
            _state.update {
                it.copy(
                    visualizerPermissionGranted = false,
                    visualizerActive = false,
                    visualizerHasSignal = false
                )
            }
            return
        }
        if (forceRestart) sysVisualizer.stop()
        val sessionId = if (current.systemFxStatus.sessionId > 0) current.systemFxStatus.sessionId else 0
        sysVisualizer.start(
            sessionId = sessionId,
            onFrame = { bins, rmsDb, peakDb, hasSignal ->
                if (!player.isPlaying()) {
                    if (peakDb > peakHoldDb && hasSignal) peakHoldDb = peakDb
                    _state.update {
                        it.copy(
                            visualizerHasSignal = hasSignal,
                            spectrumBins = bins,
                            telemetry = it.telemetry.copy(
                                active = hasSignal,
                                leftRmsDb = rmsDb,
                                rightRmsDb = rmsDb,
                                leftPeakDb = peakDb,
                                rightPeakDb = peakDb,
                                peakHoldDb = peakHoldDb,
                                clipping = peakDb >= -0.2f && hasSignal
                            )
                        )
                    }
                }
            },
            onStatus = { active, msg ->
                _state.update {
                    it.copy(
                        visualizerPermissionGranted = sysVisualizer.hasPermission(),
                        visualizerActive = active,
                        visualizerMessage = msg
                    )
                }
            }
        )
    }

    fun togglePower() = updateAndSync {
        val on = !(it.dspEnabled && it.systemFxEnabled)
        it.copy(dspEnabled = on, systemFxEnabled = on, eqBypass = false)
    }

    fun toggleLoud() = updateAndSync {
        val on = !it.volume.loudnessEnabled
        it.copy(volume = it.volume.copy(loudnessEnabled = on, loudnessLevelDb = if (on) 9 else 0, autoHeadroom = !on))
    }

    fun toggleBass() = updateAndSync {
        val on = !it.bass.enabled
        it.copy(bass = it.bass.copy(enabled = on, boostDb = if (on) 9f else 0f))
    }

    fun toggleReverb() = updateAndSync {
        it.copy(effects = it.effects.copy(reverbEnabled = !it.effects.reverbEnabled))
    }

    fun setLoudLevel(db: Int) = updateAndSync {
        it.copy(volume = it.volume.copy(loudnessEnabled = db > 0, loudnessLevelDb = db, autoHeadroom = db == 0))
    }

    fun setBassLevel(db: Int) = updateAndSync {
        it.copy(bass = it.bass.copy(enabled = db > 0, boostDb = db.toFloat()))
    }

    fun toggleDsp() = updateAndSync { it.copy(dspEnabled = !it.dspEnabled) }

    fun togglePlay() {
        val current = _state.value
        if (current.isPlaying) {
            stopPlayback()
        } else {
            startPlayback(current.signalSource)
        }
    }

    fun selectSource(source: SignalSource) {
        _state.update { it.copy(signalSource = source, errorMessage = null) }
        if (_state.value.isPlaying) {
            startPlayback(source)
        }
    }

    fun loadLocalAudioFile(uri: Uri) {
        val name = resolveDisplayName(uri)
        player.setLocalFile(uri)
        _state.update {
            it.copy(
                signalSource = SignalSource.LOCAL_FILE,
                loadedFileName = name,
                statusMessage = "เปิดไฟล์: $name",
                errorMessage = null
            )
        }
        startPlayback(SignalSource.LOCAL_FILE)
    }

    private fun resolveDisplayName(uri: Uri): String {
        return try {
            getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && idx >= 0) cursor.getString(idx) else null
            } ?: "ไฟล์เสียงที่เลือก"
        } catch (_: Exception) {
            "ไฟล์เสียงที่เลือก"
        }
    }

    private fun startPlayback(source: SignalSource) {
        sysVisualizer.stop()
        _state.update { it.copy(isPlaying = true, visualizerActive = false, visualizerHasSignal = false, errorMessage = null) }
        syncSystemFx(_state.value)
        player.start(
            source = source,
            onError = { msg ->
                _state.update { it.copy(isPlaying = false, errorMessage = msg) }
                stopTelemetryPolling()
                syncSystemFx(_state.value)
                syncSystemVisualizer()
            },
            onSessionReady = { sr, sessionId ->
                _state.update { it.copy(sampleRate = sr, audioSessionId = sessionId) }
                syncAllToNative(_state.value)
            }
        )
        startTelemetryPolling()
    }

    private fun stopPlayback() {
        player.stop()
        stopTelemetryPolling()
        _state.update {
            it.copy(
                isPlaying = false,
                telemetry = MeterTelemetry(active = false, peakHoldDb = peakHoldDb),
                spectrumBins = FloatArray(128) { 0f }
            )
        }
        syncSystemFx(_state.value)
        syncSystemVisualizer()
    }

    private fun startTelemetryPolling() {
        telemetryJob?.cancel()
        telemetryJob = viewModelScope.launch {
            while (isActive && player.isPlaying()) {
                if (NativeDspBridge.isAvailable) {
                    NativeDspBridge.nativeGetTelemetry(rawTelemetry)
                    NativeDspBridge.nativeGetSpectrum(rawSpectrum)

                    val maxPeak = max(rawTelemetry[2], rawTelemetry[3])
                    if (maxPeak > peakHoldDb) peakHoldDb = maxPeak

                    val bins = FloatArray(64) { i ->
                        val f0 = DspMath.normToLogFreq(i / 64f)
                        val f1 = DspMath.normToLogFreq((i + 1) / 64f)
                        val nyquist = _state.value.sampleRate / 2f
                        val idx0 = ((f0 / nyquist) * rawSpectrum.size).toInt().coerceIn(1, rawSpectrum.size - 1)
                        val idx1 = ((f1 / nyquist) * rawSpectrum.size).toInt().coerceIn(idx0, rawSpectrum.size - 1)
                        var m = 0f
                        for (j in idx0..idx1) if (rawSpectrum[j] > m) m = rawSpectrum[j]
                        (m * 3.8f).coerceIn(0f, 1f)
                    }

                    val s = _state.value
                    val headroom = if (s.volume.autoHeadroom) {
                        DspMath.computeAutoHeadroomDb(
                            s.bands31Db, s.eqBypass, s.bass,
                            s.volume.loudnessEnabled, s.volume.loudnessLevelDb, s.volume.preampDb
                        )
                    } else 0f

                    _state.update {
                        it.copy(
                            telemetry = MeterTelemetry(
                                active = true,
                                leftRmsDb = rawTelemetry[0],
                                rightRmsDb = rawTelemetry[1],
                                leftPeakDb = rawTelemetry[2],
                                rightPeakDb = rawTelemetry[3],
                                peakHoldDb = peakHoldDb,
                                limiterReductionDb = rawTelemetry[4],
                                clipping = rawTelemetry[5] > 0.5f,
                                appliedHeadroomDb = headroom
                            ),
                            spectrumBins = bins
                        )
                    }
                }
                delay(45L)
            }
        }
    }

    private fun stopTelemetryPolling() {
        telemetryJob?.cancel()
        telemetryJob = null
    }

    fun resetPeakHold() {
        peakHoldDb = -96f
        _state.update { it.copy(telemetry = it.telemetry.copy(peakHoldDb = -96f)) }
    }

    fun setEqMode(mode: Int) = _state.update { it.copy(eqMode = mode) }

    fun setEqBand(index: Int, gainDb: Float) = updateAndSync { s ->
        val next = s.bands31Db.toMutableList()
        if (index in next.indices) next[index] = gainDb.coerceIn(-12f, 12f)
        s.copy(bands31Db = next, activePresetId = "custom", eqBypass = false)
    }

    fun toggleEqBypass() = updateAndSync { it.copy(eqBypass = !it.eqBypass) }

    fun resetEqFlat() = updateAndSync { s ->
        s.copy(
            bands31Db = List(31) { 0f },
            eqBypass = false,
            activePresetId = "flat",
            volume = s.volume.copy(preampDb = 0f),
            statusMessage = "คืนค่า EQ เป็น Flat แล้ว"
        )
    }

    fun updateBass(transform: (BassSettings) -> BassSettings) = updateAndSync {
        it.copy(bass = transform(it.bass), activePresetId = "custom")
    }

    fun resetBass() = updateAndSync { it.copy(bass = BassSettings()) }

    fun updateVolume(transform: (VolumeSettings) -> VolumeSettings) = updateAndSync {
        it.copy(volume = transform(it.volume))
    }

    fun resetVolume() = updateAndSync { it.copy(volume = VolumeSettings()) }

    fun updateEffects(transform: (EffectsSettings) -> EffectsSettings) = updateAndSync {
        it.copy(effects = transform(it.effects))
    }

    fun resetEffects() = updateAndSync { it.copy(effects = EffectsSettings()) }

    fun resetAll() {
        peakHoldDb = -96f
        updateAndSync { s ->
            s.copy(
                dspEnabled = true,
                eqBypass = false,
                bands31Db = List(31) { 0f },
                bass = BassSettings(),
                volume = VolumeSettings(),
                effects = EffectsSettings(),
                activePresetId = "flat",
                statusMessage = "รีเซ็ตค่าเสียงทั้งหมดแล้ว"
            )
        }
    }

    fun applyPreset(preset: AudioPreset) = updateAndSync { s ->
        s.copy(
            activePresetId = preset.id,
            eqBypass = false,
            bands31Db = preset.bands31Db,
            bass = preset.bass,
            volume = s.volume.copy(
                preampDb = preset.preampDb,
                trebleVolumeDb = preset.trebleVolumeDb,
                loudnessEnabled = preset.loudnessEnabled,
                loudnessLevelDb = preset.loudnessLevelDb
            ),
            statusMessage = "ใช้พรีเซ็ต: ${preset.name}"
        )
    }

    fun saveCustomPreset(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val s = _state.value
        val preset = AudioPreset(
            id = "user-${System.currentTimeMillis()}",
            name = trimmed.take(36),
            description = "พรีเซ็ตที่คุณบันทึกเอง",
            isBuiltIn = false,
            bands31Db = s.bands31Db,
            preampDb = s.volume.preampDb,
            bass = s.bass,
            loudnessEnabled = s.volume.loudnessEnabled,
            loudnessLevelDb = s.volume.loudnessLevelDb,
            trebleVolumeDb = s.volume.trebleVolumeDb
        )
        viewModelScope.launch {
            val currentCustom = s.presets.filter { !it.isBuiltIn }
            storage.saveCustomPresets(currentCustom + preset)
            _state.update { it.copy(activePresetId = preset.id, statusMessage = "บันทึก \"${preset.name}\" แล้ว") }
        }
    }

    fun deleteCustomPreset(id: String) {
        viewModelScope.launch {
            val remaining = _state.value.presets.filter { !it.isBuiltIn && it.id != id }
            storage.saveCustomPresets(remaining)
            if (_state.value.activePresetId == id) {
                _state.update { it.copy(activePresetId = "flat") }
            }
        }
    }

    fun refreshDevices() {
        _state.update {
            it.copy(outputDevices = AudioDeviceHelper.listOutputDevices(getApplication<Application>()))
        }
    }

    override fun onCleared() {
        super.onCleared()
        AudioPlaybackService.stop(getApplication<Application>())
        sysVisualizer.stop()
        systemFx.release()
        stopPlayback()
    }
}
