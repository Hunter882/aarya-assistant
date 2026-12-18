package com.aarya.assistant.skills

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.KeyEvent
import com.aarya.assistant.brain.CommandResult
import com.aarya.assistant.service.AaryaNotificationListener

/**
 * Controls NepTune (justshivv/Opentune) and any other active media player
 * via standard Android MediaSession APIs—no fork required.
 */
class MediaSkill(private val context: Context) {

    private val sessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager

    fun openNepTune(): CommandResult {
        val pkg = findNepTunePackage()
        if (pkg != null) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return CommandResult(true, "Opening NepTune.")
            }
        }
        return CommandResult(false, "NepTune is not installed yet.")
    }

    fun play(): CommandResult = dispatchTransport(
        label = "Playing.",
        fallbackKey = KeyEvent.KEYCODE_MEDIA_PLAY,
    ) { it.transportControls.play() }

    fun pause(): CommandResult = dispatchTransport(
        label = "Paused.",
        fallbackKey = KeyEvent.KEYCODE_MEDIA_PAUSE,
    ) { it.transportControls.pause() }

    fun togglePlayPause(): CommandResult {
        val controller = findPreferredController()
        return if (controller != null) {
            val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            if (playing) {
                controller.transportControls.pause()
                CommandResult(true, "Paused.")
            } else {
                controller.transportControls.play()
                CommandResult(true, "Playing.")
            }
        } else {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            CommandResult(true, "Toggled playback.")
        }
    }

    fun next(): CommandResult = dispatchTransport(
        label = "Next track.",
        fallbackKey = KeyEvent.KEYCODE_MEDIA_NEXT,
    ) { it.transportControls.skipToNext() }

    fun previous(): CommandResult = dispatchTransport(
        label = "Previous track.",
        fallbackKey = KeyEvent.KEYCODE_MEDIA_PREVIOUS,
    ) { it.transportControls.skipToPrevious() }

    private fun dispatchTransport(
        label: String,
        fallbackKey: Int,
        action: (MediaController) -> Unit,
    ): CommandResult {
        val controller = findPreferredController()
        return if (controller != null) {
            action(controller)
            CommandResult(true, label)
        } else {
            sendMediaKey(fallbackKey)
            CommandResult(true, label)
        }
    }

    private fun findPreferredController(): MediaController? {
        val listenerComponent = ComponentName(context, AaryaNotificationListener::class.java)
        val sessions = try {
            sessionManager.getActiveSessions(listenerComponent)
        } catch (_: SecurityException) {
            return null
        }

        val neptunePkg = findNepTunePackage()
        if (neptunePkg != null) {
            sessions.firstOrNull { it.packageName == neptunePkg }?.let { return it }
        }
        return sessions.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: sessions.firstOrNull()
    }

    private fun findNepTunePackage(): String? {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        return activities.firstOrNull { info ->
            val pkg = info.activityInfo.packageName.lowercase()
            val label = info.loadLabel(pm).toString().lowercase()
            pkg.contains("opentune") || pkg.contains("neptune") || label.contains("neptune")
        }?.activityInfo?.packageName
    }

    private fun sendMediaKey(keyCode: Int) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }
}
