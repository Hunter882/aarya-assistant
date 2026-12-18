package com.aarya.assistant.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.aarya.assistant.AaryaApp
import com.aarya.assistant.brain.CommandResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Listens to incoming alerts, filters spam/OTPs, caches inline RemoteInput reply actions,
 * and reads allowed alerts softly over the Bluetooth neckband via AudioFocus ducking.
 */
class AaryaNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastSignature: String = ""
    private var lastReadTimestampMs: Long = 0L

    private val sensitiveRegex = Regex(
        pattern = """\b(otp|one[- ]time|verification code|cvv|pin|debited|credited|account ending)\b|\b\d{4,8}\b""",
        option = RegexOption.IGNORE_CASE,
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.isOngoing) return
        if (sbn.packageName == packageName) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        val signature = "${sbn.packageName}|$title|$text"
        val now = System.currentTimeMillis()
        if (signature == lastSignature && now - lastReadTimestampMs < DEDUP_WINDOW_MS) return

        val app = application as AaryaApp
        scope.launch {
            val settings = app.settingsStore.settings.first()
            if (!settings.notificationReadoutEnabled) return@launch
            if (sbn.packageName !in settings.allowlistPackages) return@launch

            val appLabel = runCatching {
                val info = packageManager.getApplicationInfo(sbn.packageName, 0)
                packageManager.getApplicationLabel(info).toString()
            }.getOrDefault("Notification")

            val spoken = if (settings.skipOtpAlerts && sensitiveRegex.containsMatchIn("$title $text")) {
                "New alert from $appLabel. Content hidden for privacy."
            } else {
                buildString {
                    append(appLabel)
                    if (title.isNotEmpty()) append(". ").append(title)
                    if (text.isNotEmpty()) append(": ").append(text)
                }
            }

            lastSignature = signature
            lastReadTimestampMs = now
            lastNotificationText = spoken
            cacheReplyAction(sbn.packageName, notification)

            app.ttsSpeaker.speakSoft(spoken)
        }
    }

    private fun cacheReplyAction(pkg: String, notification: Notification) {
        val replyAction = notification.actions?.firstOrNull { action ->
            action.remoteInputs?.any { it.allowFreeFormInput } == true
        }
        if (replyAction != null) {
            lastReplyAction = CachedReply(pkg, replyAction)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    data class CachedReply(
        val packageName: String,
        val action: Notification.Action,
    )

    companion object {
        private const val DEDUP_WINDOW_MS = 4_000L

        @Volatile
        var lastNotificationText: String? = null
            private set

        @Volatile
        private var lastReplyAction: CachedReply? = null

        fun sendReplyToLast(appContext: android.content.Context, message: String): CommandResult {
            val cached = lastReplyAction
                ?: return CommandResult(false, "No replyable notification available.")
            val remoteInputs = cached.action.remoteInputs
                ?: return CommandResult(false, "This notification cannot be replied to.")

            val bundle = Bundle()
            for (input in remoteInputs) {
                bundle.putCharSequence(input.resultKey, message)
            }
            val intent = Intent()
            RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)

            return try {
                cached.action.actionIntent.send(appContext, 0, intent)
                CommandResult(true, "Reply sent.")
            } catch (_: Exception) {
                CommandResult(false, "Could not send reply.")
            }
        }
    }
}
