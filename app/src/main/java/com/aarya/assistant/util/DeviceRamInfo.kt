package com.aarya.assistant.util

import android.app.ActivityManager
import android.content.Context
import android.os.Build

object DeviceRamInfo {

    data class Summary(
        val totalRamGb: Double,
        val availableRamGb: Double,
        val androidRelease: String,
        val apiLevel: Int,
        val recommendedBrain: String,
    )

    fun inspect(context: Context): Summary {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val availGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)

        val recommended = when {
            totalGb >= 5.5 -> "Fast Rules + Lazy 0.5B–1B Local LLM (or Cloud Gemini)"
            totalGb >= 3.5 -> "Fast Rules + Optional Cloud Gemini (or Lazy 0.5B Q4)"
            else -> "Fast Rules Only (Below 4 GB RAM target)"
        }

        return Summary(
            totalRamGb = totalGb,
            availableRamGb = availGb,
            androidRelease = Build.VERSION.RELEASE ?: "?",
            apiLevel = Build.VERSION.SDK_INT,
            recommendedBrain = recommended,
        )
    }
}
