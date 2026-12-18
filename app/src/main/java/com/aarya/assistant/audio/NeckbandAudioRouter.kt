package com.aarya.assistant.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * Manages Bluetooth neckband routing so music stays in crisp A2DP stereo by default,
 * opening SCO/call-mic audio only for the brief window of a single voice command.
 */
class NeckbandAudioRouter(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var scoActive = false

    fun beginCommandCapture() {
        if (scoActive) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val scoDevice = audioManager.availableCommunicationDevices.firstOrNull { device ->
                device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
            if (scoDevice != null) {
                scoActive = audioManager.setCommunicationDevice(scoDevice)
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                audioManager.startBluetoothSco()
                audioManager.isBluetoothScoOn = true
                scoActive = true
            }
        }
    }

    fun endCommandCapture() {
        if (!scoActive) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.clearCommunicationDevice() }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                audioManager.isBluetoothScoOn = false
                audioManager.stopBluetoothSco()
                audioManager.mode = AudioManager.MODE_NORMAL
            }
        }
        scoActive = false
    }
}
