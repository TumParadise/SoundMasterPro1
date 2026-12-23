package com.soundmasterpro.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.soundmasterpro.audio.engine.AudioPreset
import com.soundmasterpro.audio.engine.BuiltInPresets
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.smpDataStore by preferencesDataStore(name = "soundmaster_prefs")

class PresetStorage(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val customPresetsKey = stringPreferencesKey("custom_presets_json")

    val presetsFlow: Flow<List<AudioPreset>> = context.smpDataStore.data.map { prefs ->
        val raw = prefs[customPresetsKey]
        val custom = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<AudioPreset>>(raw) }.getOrDefault(emptyList())
        }
        BuiltInPresets.all + custom
    }

    suspend fun saveCustomPresets(customOnly: List<AudioPreset>) {
        context.smpDataStore.edit { prefs ->
            prefs[customPresetsKey] = json.encodeToString(customOnly)
        }
    }
}
