package com.aarya.assistant.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aarya_settings")

enum class TriggerMode {
    PHONE_MIC_WAKE_WORD,
    NECKBAND_BUTTON,
    ASSISTANT_ROLE,
}

enum class LlmMode {
    FAST_RULES_ONLY,
    LOCAL_LLM_LAZY,
    CLOUD_GEMINI,
}

enum class AppLanguage(val tag: String, val label: String) {
    HINGLISH("en-IN", "Hinglish / English"),
    HINDI("hi-IN", "हिन्दी"),
    BENGALI("bn-IN", "বাংলা"),
    MARATHI("mr-IN", "मराठी"),
    TAMIL("ta-IN", "தமிழ்"),
    TELUGU("te-IN", "తెలుగు"),
    GUJARATI("gu-IN", "ગુજરાતી"),
    PUNJABI("pa-IN", "ਪੰਜਾਬੀ"),
}

data class AaryaSettings(
    val assistantName: String = "Aarya",
    val language: AppLanguage = AppLanguage.HINGLISH,
    val triggerMode: TriggerMode = TriggerMode.PHONE_MIC_WAKE_WORD,
    val llmMode: LlmMode = LlmMode.FAST_RULES_ONLY,
    val ttsVolume: Float = 0.55f,
    val maxReadoutSeconds: Int = 15,
    val skipOtpAlerts: Boolean = true,
    val notificationReadoutEnabled: Boolean = true,
    val wakeWordEnabled: Boolean = true,
    val geminiApiKey: String = "",
    val allowlistPackages: Set<String> = DEFAULT_ALLOWLIST,
    val blockedFinancePackages: Set<String> = DEFAULT_BLOCKED_FINANCE,
) {
    companion object {
        val DEFAULT_ALLOWLIST = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.application.zomato.delivery",
            "in.swiggy.deliveryapp",
            "com.grofers.customerapp",
            "com.google.android.apps.messaging",
            "com.android.mms",
        )

        val DEFAULT_BLOCKED_FINANCE = setOf(
            "com.google.android.apps.nbu.paisa.user",
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp",
            "in.amazon.mShop.android.shopping",
        )
    }
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val TRIGGER_MODE = stringPreferencesKey("trigger_mode")
        val LLM_MODE = stringPreferencesKey("llm_mode")
        val TTS_VOLUME = floatPreferencesKey("tts_volume")
        val MAX_READOUT_SECONDS = intPreferencesKey("max_readout_seconds")
        val SKIP_OTP_ALERTS = booleanPreferencesKey("skip_otp_alerts")
        val READOUT_ENABLED = booleanPreferencesKey("readout_enabled")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val ALLOWLIST = stringSetPreferencesKey("allowlist_packages")
        val BLOCKED_FINANCE = stringSetPreferencesKey("blocked_finance_packages")
    }

    val settings: Flow<AaryaSettings> = context.dataStore.data.map { prefs ->
        AaryaSettings(
            assistantName = prefs[Keys.ASSISTANT_NAME] ?: "Aarya",
            language = prefs[Keys.APP_LANGUAGE]?.let {
                runCatching { AppLanguage.valueOf(it) }.getOrNull()
            } ?: AppLanguage.HINGLISH,
            triggerMode = prefs[Keys.TRIGGER_MODE]?.let {
                runCatching { TriggerMode.valueOf(it) }.getOrNull()
            } ?: TriggerMode.PHONE_MIC_WAKE_WORD,
            llmMode = prefs[Keys.LLM_MODE]?.let {
                runCatching { LlmMode.valueOf(it) }.getOrNull()
            } ?: LlmMode.FAST_RULES_ONLY,
            ttsVolume = prefs[Keys.TTS_VOLUME] ?: 0.55f,
            maxReadoutSeconds = prefs[Keys.MAX_READOUT_SECONDS] ?: 15,
            skipOtpAlerts = prefs[Keys.SKIP_OTP_ALERTS] ?: true,
            notificationReadoutEnabled = prefs[Keys.READOUT_ENABLED] ?: true,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: true,
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
            allowlistPackages = prefs[Keys.ALLOWLIST] ?: AaryaSettings.DEFAULT_ALLOWLIST,
            blockedFinancePackages = prefs[Keys.BLOCKED_FINANCE] ?: AaryaSettings.DEFAULT_BLOCKED_FINANCE,
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun setTriggerMode(mode: TriggerMode) {
        context.dataStore.edit { it[Keys.TRIGGER_MODE] = mode.name }
    }

    suspend fun setLlmMode(mode: LlmMode) {
        context.dataStore.edit { it[Keys.LLM_MODE] = mode.name }
    }

    suspend fun setTtsVolume(volume: Float) {
        context.dataStore.edit { it[Keys.TTS_VOLUME] = volume.coerceIn(0.15f, 1.0f) }
    }

    suspend fun setSkipOtpAlerts(skip: Boolean) {
        context.dataStore.edit { it[Keys.SKIP_OTP_ALERTS] = skip }
    }

    suspend fun setReadoutEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.READOUT_ENABLED] = enabled }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setGeminiApiKey(key: String) {
        context.dataStore.edit { it[Keys.GEMINI_API_KEY] = key.trim() }
    }
}
