package com.aarya.assistant.skills

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import com.aarya.assistant.brain.CommandResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SystemSkill(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    fun adjustVolume(raise: Boolean): CommandResult {
        val direction = if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return CommandResult(true, if (raise) "Volume up." else "Volume down.")
    }

    fun setTorch(enabled: Boolean): CommandResult {
        return try {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return CommandResult(false, "No flashlight found on this device.")

            cameraManager.setTorchMode(cameraId, enabled)
            CommandResult(true, if (enabled) "Flashlight on." else "Flashlight off.")
        } catch (_: Exception) {
            CommandResult(false, "Could not toggle flashlight right now.")
        }
    }

    fun navigateTo(destination: String): CommandResult {
        val clean = destination.trim()
        if (clean.isEmpty()) return CommandResult(false, "Tell me where to navigate.")

        val uri = Uri.parse("google.navigation:q=${Uri.encode(clean)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            CommandResult(true, "Starting navigation to $clean.")
        } else {
            CommandResult(false, "Google Maps is not available.")
        }
    }

    fun readBatteryAndTime(): CommandResult {
        val battery = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        return CommandResult(true, "It is $time. Battery is at $battery percent.")
    }
}
