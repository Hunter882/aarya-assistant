package com.aarya.assistant.brain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Swappable intent parser behind FastCommandRouter.
 * - Cloud Gemini REST uses ~0 MB extra local RAM (ideal for 4 GB phones when online).
 * - Local 0.5B/1B llama.cpp backend plugs into the same interface later.
 */
interface IntentBrain {
    suspend fun interpret(rawText: String): AaryaCommand
}

class GeminiRestBrain(
    private val apiKeyProvider: () -> String,
    private val model: String = "gemini-2.0-flash",
) : IntentBrain {

    override suspend fun interpret(rawText: String): AaryaCommand = withContext(Dispatchers.IO) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty()) return@withContext AaryaCommand.Unmatched(rawText)

        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"

        val systemInstruction = """
            You are Aarya, a hands-free Android phone assistant for Indian riders speaking Hinglish/English.
            Convert the user command into ONE strict JSON object with keys:
            - "action": one of open_neptune, media_play, media_pause, media_next, media_previous, play_song, volume_up, volume_down, torch_on, torch_off, navigate_to, read_last_notification, reply_last_notification, call_contact, battery_time, blocked, unknown
            - "query": string argument (song name, destination, reply text, contact name, or empty string)
            Return JSON only. Block payments, UPI, banking, and destructive deletions using action="blocked".
        """.trimIndent()

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))),
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", rawText)),
                    ),
                ),
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("maxOutputTokens", 128)
                    .put("temperature", 0.0),
            )
        }

        runCatching {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4_000
                readTimeout = 5_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@runCatching AaryaCommand.Unmatched(rawText)

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val text = json
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")

            parseToolJson(JSONObject(text), rawText)
        }.getOrDefault(AaryaCommand.Unmatched(rawText))
    }

    private fun parseToolJson(obj: JSONObject, rawText: String): AaryaCommand {
        val action = obj.optString("action", "unknown")
        val query = obj.optString("query", "").trim()
        return when (action) {
            "open_neptune" -> AaryaCommand.OpenNepTune
            "media_play" -> AaryaCommand.MediaPlay
            "media_pause" -> AaryaCommand.MediaPause
            "media_next" -> AaryaCommand.MediaNext
            "media_previous" -> AaryaCommand.MediaPrevious
            "play_song" -> if (query.isNotEmpty()) AaryaCommand.PlaySongQuery(query) else AaryaCommand.MediaPlay
            "volume_up" -> AaryaCommand.VolumeUp
            "volume_down" -> AaryaCommand.VolumeDown
            "torch_on" -> AaryaCommand.SetTorch(true)
            "torch_off" -> AaryaCommand.SetTorch(false)
            "navigate_to" -> if (query.isNotEmpty()) AaryaCommand.NavigateTo(query) else AaryaCommand.Unmatched(rawText)
            "read_last_notification" -> AaryaCommand.ReadLastNotification
            "reply_last_notification" -> if (query.isNotEmpty()) AaryaCommand.ReplyLastNotification(query) else AaryaCommand.Unmatched(rawText)
            "call_contact" -> if (query.isNotEmpty()) AaryaCommand.CallContactOrNumber(query) else AaryaCommand.Unmatched(rawText)
            "battery_time" -> AaryaCommand.ReadBatteryAndTime
            "blocked" -> AaryaCommand.BlockedAction("Payments, banking, and deletions stay manual for safety.")
            else -> AaryaCommand.Unmatched(rawText)
        }
    }
}
