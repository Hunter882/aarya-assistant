package com.aarya.assistant.skills

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.MediaStore
import android.provider.Settings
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

    fun openAppByName(query: String): CommandResult {
        val rawClean = query.lowercase().trim()
        if (rawClean.isEmpty()) return CommandResult(false, "Tell me which app to open.")

        val candidates = expandAliases(rawClean)
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)

        val indexed = apps.map { info ->
            val label = info.loadLabel(pm).toString()
            val labelLower = label.lowercase()
            Triple(info, label, labelLower)
        }

        val match = candidates.firstNotNullOfOrNull { q ->
            val compactQ = q.replace(" ", "")
            indexed.firstOrNull { (_, _, labelLower) -> labelLower == q }
                ?: indexed.firstOrNull { (_, _, labelLower) -> labelLower.startsWith(q) }
                ?: indexed.firstOrNull { (info, _, labelLower) ->
                    labelLower.contains(q) ||
                        labelLower.replace(" ", "").contains(compactQ) ||
                        info.activityInfo.packageName.lowercase().contains(compactQ)
                }
        }

        if (match != null) {
            val launch = pm.getLaunchIntentForPackage(match.first.activityInfo.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return CommandResult(true, "Opening ${match.second}.")
            }
        }

        // System fallbacks for OEMs that hide core apps from LAUNCHER queries
        if (candidates.any { it == "settings" }) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return CommandResult(true, "Opening Settings.")
        }
        if (candidates.any { it == "camera" }) {
            val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (camIntent.resolveActivity(pm) != null) {
                context.startActivity(camIntent)
                return CommandResult(true, "Opening Camera.")
            }
        }

        return CommandResult(false, "Could not find $query on this phone.")
    }

    private fun expandAliases(query: String): List<String> {
        val extras = when {
            query.contains("यूट्यूब") || query == "yt" -> listOf("youtube")
            query.contains("व्हाट्सएप") || query.contains("वाट्सएप") || query == "wa" -> listOf("whatsapp")
            query.contains("इंस्टाग्राम") || query == "insta" -> listOf("instagram")
            query.contains("गूगल मैप") || query.contains("मैप्स") || query == "map" -> listOf("maps", "google maps")
            query.contains("क्रोम") -> listOf("chrome")
            query.contains("कैमरा") -> listOf("camera")
            query.contains("सेटिंग") -> listOf("settings")
            query.contains("ज़ोमैटो") || query.contains("जोमैटो") -> listOf("zomato")
            query.contains("स्विगी") -> listOf("swiggy")
            query.contains("ब्लिंकिट") -> listOf("blinkit")
            query.contains("स्पॉटिफाई") -> listOf("spotify")
            query.contains("टेलीग्राम") -> listOf("telegram")
            query.contains("नेप्ट्यून") || query.contains("नेप्च्यून") || query == "neptune" -> listOf("neptune", "opentune")
            query.contains("फोन") || query == "dialer" -> listOf("phone", "dialer")
            query.contains("मैसेज") || query == "sms" -> listOf("messages", "messaging")
            query.contains("गैलरी") -> listOf("gallery", "photos")
            query.contains("प्ले स्टोर") -> listOf("play store", "vending")
            query.contains("जीमेल") -> listOf("gmail")
            else -> emptyList()
        }
        return (extras + query).distinct()
    }
}
