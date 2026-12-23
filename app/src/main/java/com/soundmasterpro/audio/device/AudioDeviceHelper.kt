package com.soundmasterpro.audio.device

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.soundmasterpro.audio.engine.OutputDeviceInfo

object AudioDeviceHelper {
    fun listOutputDevices(context: Context): List<OutputDeviceInfo> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return listOf(OutputDeviceInfo("System Speaker", "SPEAKER"))
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val result = mutableListOf<OutputDeviceInfo>()
        for (d in devices) {
            val typeLabel = when (d.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "WIRED HP"
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> "HEADSET"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BLUETOOTH"
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB AUDIO"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "SPEAKER"
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "EARPIECE"
                else -> if (Build.VERSION.SDK_INT >= 31 && d.type == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                    "BT LE"
                } else {
                    null
                }
            } ?: continue
            val label = d.productName?.toString()?.takeIf { it.isNotBlank() } ?: typeLabel
            result.add(OutputDeviceInfo(label, typeLabel))
        }
        return if (result.isEmpty()) listOf(OutputDeviceInfo("System Speaker", "SPEAKER")) else result.distinctBy { "${it.name}:${it.typeLabel}" }
    }
}
