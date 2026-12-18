package com.aarya.assistant.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.aarya.assistant.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/**
 * Soft-voice TTS speaker tuned for Indian English / Hindi readouts over a Bluetooth neckband.
 */
class TtsSpeaker(
    context: Context,
    private val duckController: AudioDuckController,
    private val settingsStore: SettingsStore,
) : TextToSpeech.OnInitListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    @Volatile
    var isSpeaking: Boolean = false
        private set

    @Volatile
    var lastSpokeEndedAtMs: Long = 0L
        private set

    private var isReady = false
    private var currentLanguageTag: String = ""
    private var timeoutJob: Job? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val engine = tts ?: return

        val indianEnglish = Locale("en", "IN")
        val hindi = Locale("hi", "IN")
        val result = engine.setLanguage(indianEnglish)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(hindi)
        }
        currentLanguageTag = "en-IN"
        engine.setSpeechRate(0.95f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                isSpeaking = true
            }

            override fun onDone(utteranceId: String?) {
                cleanupAfterSpeech()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                cleanupAfterSpeech()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                cleanupAfterSpeech()
            }
        })
        isReady = true
    }

    private fun applyLanguage(languageTag: String) {
        if (languageTag == currentLanguageTag) return
        val engine = tts ?: return
        val target = Locale.forLanguageTag(languageTag)
        val result = engine.setLanguage(target)
        if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
            currentLanguageTag = languageTag
        } else {
            val fallback = engine.setLanguage(Locale("en", "IN"))
            if (fallback == TextToSpeech.LANG_MISSING_DATA || fallback == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale("hi", "IN"))
            }
            currentLanguageTag = "en-IN"
        }
    }

    fun speakSoft(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty() || !isReady) return

        scope.launch {
            val prefs = settingsStore.settings.first()
            applyLanguage(prefs.language.tag)
            val maxChars = (prefs.maxReadoutSeconds * 16).coerceIn(80, 400)
            val truncated = if (cleaned.length > maxChars) {
                cleaned.take(maxChars).substringBeforeLast(' ')
            } else {
                cleaned
            }

            duckController.requestDuck(onFocusLost = { stop() })
            isSpeaking = true

            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, prefs.ttsVolume)
            }
            val utteranceId = "aarya-${UUID.randomUUID()}"
            tts?.speak(truncated, TextToSpeech.QUEUE_FLUSH, params, utteranceId)

            timeoutJob?.cancel()
            timeoutJob = launch {
                delay(prefs.maxReadoutSeconds * 1000L + 2_000L)
                stop()
            }
        }
    }

    fun stop() {
        tts?.stop()
        cleanupAfterSpeech()
    }

    private fun cleanupAfterSpeech() {
        timeoutJob?.cancel()
        timeoutJob = null
        isSpeaking = false
        lastSpokeEndedAtMs = System.currentTimeMillis()
        duckController.abandonDuck()
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        isReady = false
    }
}
