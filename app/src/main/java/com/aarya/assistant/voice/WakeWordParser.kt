package com.aarya.assistant.voice

/**
 * Detects the "Aarya" wake word (including common STT spellings like Arya/Aria/आर्या)
 * and extracts any follow-up command spoken in the same sentence.
 */
object WakeWordParser {

    sealed class Result {
        data object NotMatched : Result()
        data object WakeOnly : Result()
        data class WakeWithCommand(val command: String) : Result()
    }

    private val wakePrefixes = listOf(
        "hey aarya", "hello aarya", "ok aarya", "arey aarya", "hi aarya",
        "hey arya", "hello arya", "ok arya", "hi arya", "arey arya",
        "hey aria", "hello aria", "ok aria", "hi aria",
        "aarya", "arya", "aria", "aaria", "areya",
        "हेलो आर्या", "हे आर्या", "अरे आर्या", "ओके आर्या", "आर्या", "आर्य",
    )

    fun parse(rawTranscript: String): Result {
        val cleaned = rawTranscript.trim().trimEnd('.', ',', '!', '?')
        val lower = cleaned.lowercase()
        if (lower.isEmpty()) return Result.NotMatched

        for (prefix in wakePrefixes) {
            if (lower == prefix) return Result.WakeOnly
            if (lower.startsWith("$prefix ") || lower.startsWith("$prefix,")) {
                val remainder = cleaned.substring(prefix.length).trim().trimStart(',', ' ', ':', '-')
                return if (remainder.isNotEmpty()) {
                    Result.WakeWithCommand(remainder)
                } else {
                    Result.WakeOnly
                }
            }
        }

        // Also match wake word if noise precedes it (e.g., "hmm aarya youtube kholo")
        for (alias in listOf(" aarya", " arya", " aria", " आर्या")) {
            val idx = lower.indexOf(alias)
            if (idx >= 0) {
                val after = cleaned.substring(idx + alias.length).trim().trimStart(',', ' ', ':', '-')
                return if (after.isNotEmpty()) {
                    Result.WakeWithCommand(after)
                } else {
                    Result.WakeOnly
                }
            }
        }

        return Result.NotMatched
    }
}
