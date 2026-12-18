package com.aarya.assistant.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aarya.assistant.AaryaApp
import com.aarya.assistant.R
import com.aarya.assistant.data.AppLanguage
import com.aarya.assistant.data.TriggerMode
import com.aarya.assistant.ui.MainActivity
import com.aarya.assistant.voice.SpeechRecognizerClient
import com.aarya.assistant.voice.WakeWordParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Persistent background assistant service for Android 9.0 (API 28) – Android 15 (API 35).
 * Runs a phone-mic "Aarya" wake-word loop (zero paid keys, A2DP-safe for neckbands),
 * automatically pauses during phone calls, TTS speech, and foreground UI mic capture,
 * and also offers a one-tap "Speak" button inside the persistent notification.
 */
class AaryaAssistantService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechClient: SpeechRecognizerClient? = null
    private var audioManager: AudioManager? = null

    @Volatile
    private var wakeWordEnabled: Boolean = true

    @Volatile
    private var activeLanguage: AppLanguage = AppLanguage.HINGLISH

    @Volatile
    private var triggerMode: TriggerMode = TriggerMode.PHONE_MIC_WAKE_WORD

    @Volatile
    private var awaitingCommand: Boolean = false

    @Volatile
    private var pausedByUi: Boolean = false

    @Volatile
    private var destroyed: Boolean = false

    private val restartRunnable = Runnable { maybeListenNext() }

    override fun onCreate() {
        super.onCreate()
        instance = this
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val app = application as AaryaApp

        speechClient = SpeechRecognizerClient(
            context = this,
            onResult = { transcript -> handleTranscript(transcript) },
            onErrorMessage = { err -> handleListenError(err) },
        )

        scope.launch {
            app.settingsStore.settings.collectLatest { settings ->
                val prevWake = wakeWordEnabled
                val prevTrigger = triggerMode
                wakeWordEnabled = settings.wakeWordEnabled
                activeLanguage = settings.language
                triggerMode = settings.triggerMode

                if (!wakeWordEnabled) {
                    speechClient?.stopListening()
                    mainHandler.removeCallbacks(restartRunnable)
                    _statusText.value = "Background active (Wake word OFF — use notification Speak button)"
                    updateNotification("Ready — tap Speak in notification")
                } else if (!prevWake || prevTrigger != triggerMode || !_isRunning.value) {
                    scheduleListen(350L)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val initialText = if (wakeWordEnabled) {
            "Listening for \"Aarya\"..."
        } else {
            "Ready — tap Speak in notification"
        }
        val notification = buildNotification(initialText)

        val hasMic = hasMicPermission()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMic) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        _isRunning.value = true
        _statusText.value = if (hasMic && wakeWordEnabled) {
            "Listening for \"Aarya\"..."
        } else if (!hasMic) {
            "Grant Mic permission for hands-free \"Aarya\" wake word."
        } else {
            "Background active (Wake word OFF)"
        }

        scheduleListen(500L)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    fun pauseForUi() {
        pausedByUi = true
        awaitingCommand = false
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.post { speechClient?.stopListening() }
    }

    fun resumeAfterUi() {
        pausedByUi = false
        scheduleListen(700L)
    }

    private fun handleTranscript(transcript: String) {
        val app = application as AaryaApp
        if (pausedByUi || destroyed) return

        if (awaitingCommand) {
            awaitingCommand = false
            executeSpokenCommand(transcript)
            return
        }

        when (val match = WakeWordParser.parse(transcript)) {
            is WakeWordParser.Result.NotMatched -> {
                scheduleListen(300L)
            }

            WakeWordParser.Result.WakeOnly -> {
                playSoftChime()
                awaitingCommand = true
                _statusText.value = "Aarya heard! Listening for command..."
                updateNotification("Listening for your command...")
                app.ttsSpeaker.speakSoft("Haan?")
                scheduleListen(1_100L)
            }

            is WakeWordParser.Result.WakeWithCommand -> {
                playSoftChime()
                executeSpokenCommand(match.command)
            }
        }
    }

    private fun executeSpokenCommand(commandText: String) {
        val app = application as AaryaApp
        _lastHeard.value = commandText
        _statusText.value = "Running: \"$commandText\""
        scope.launch {
            val result = app.commandExecutor.handleTextCommand(commandText)
            _statusText.value = result.spokenReply
            updateNotification(result.spokenReply)
            app.ttsSpeaker.speakSoft(result.spokenReply)

            if (result.requiresConfirmation) {
                awaitingCommand = true
                scheduleListen(2_400L)
            } else {
                awaitingCommand = false
                scheduleListen(1_800L)
            }
        }
    }

    private fun handleListenError(errorMessage: String) {
        if (destroyed || pausedByUi) return
        val delayMs = when {
            errorMessage.contains("network", ignoreCase = true) -> 4_000L
            errorMessage.contains("permission", ignoreCase = true) -> 8_000L
            errorMessage.contains("Didn't catch", ignoreCase = true) -> 900L
            else -> 2_200L
        }
        if (awaitingCommand) {
            awaitingCommand = false
            _statusText.value = "Listening for \"Aarya\"..."
            updateNotification("Listening for \"Aarya\"...")
        }
        scheduleListen(delayMs)
    }

    private fun scheduleListen(delayMs: Long) {
        if (destroyed) return
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private fun maybeListenNext() {
        if (destroyed || pausedByUi || !wakeWordEnabled) return
        if (!hasMicPermission()) {
            _statusText.value = "Grant Mic permission for hands-free \"Aarya\"."
            return
        }

        // Wait cleanly during phone calls so Aarya never interrupts a call
        val callMode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        if (callMode != AudioManager.MODE_NORMAL) {
            scheduleListen(3_000L)
            return
        }

        // Avoid hearing Aarya's own TTS voice
        val app = application as AaryaApp
        val msSinceSpeech = System.currentTimeMillis() - app.ttsSpeaker.lastSpokeEndedAtMs
        if (app.ttsSpeaker.isSpeaking || msSinceSpeech < 900L) {
            scheduleListen(600L)
            return
        }

        // Only open Bluetooth SCO when actively awaiting a command in NECKBAND_BUTTON mode
        if (triggerMode == TriggerMode.NECKBAND_BUTTON && !awaitingCommand) {
            _statusText.value = "Button mode active — tap notification Speak to command."
            updateNotification("Button mode — tap Speak")
            return
        }

        if (!awaitingCommand) {
            _statusText.value = "Listening for \"Aarya\" (${activeLanguage.label})"
            updateNotification("Listening for \"Aarya\"...")
        }
        runCatching {
            speechClient?.startListening(activeLanguage.tag)
        }.onFailure {
            scheduleListen(3_000L)
        }
    }

    private fun playSoftChime() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 40)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 120)
            mainHandler.postDelayed({ runCatching { tone.release() } }, 200L)
        }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Aarya Assistant",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps Aarya ready for hands-free voice commands."
        }
        manager.createNotificationChannel(channel)
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val speakIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_START_LISTENING, true)
        }
        val stopIntent = Intent(this, AaryaAssistantService::class.java).apply {
            action = ACTION_STOP
        }

        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openPending = PendingIntent.getActivity(this, 10, openIntent, piFlags)
        val speakPending = PendingIntent.getActivity(this, 11, speakIntent, piFlags)
        val stopPending = PendingIntent.getService(this, 12, stopIntent, piFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_btn_speak_now, "Speak", speakPending)
            .addAction(android.R.drawable.ic_media_pause, "Pause", stopPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        destroyed = true
        mainHandler.removeCallbacks(restartRunnable)
        speechClient?.stopListening()
        speechClient = null
        scope.cancel()
        _isRunning.value = false
        _statusText.value = "Background mode paused."
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "aarya_assistant_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_STOP = "com.aarya.assistant.ACTION_STOP"

        @Volatile
        var instance: AaryaAssistantService? = null
            private set

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning

        private val _statusText = MutableStateFlow("Tap the button and speak.")
        val statusText: StateFlow<String> = _statusText

        private val _lastHeard = MutableStateFlow("")
        val lastHeard: StateFlow<String> = _lastHeard

        fun start(context: Context) {
            val intent = Intent(context, AaryaAssistantService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AaryaAssistantService::class.java))
        }
    }
}
