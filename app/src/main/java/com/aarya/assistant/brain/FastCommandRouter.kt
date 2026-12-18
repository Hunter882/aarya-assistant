package com.aarya.assistant.brain

/**
 * Zero-LLM offline Hinglish + English command router (<50ms, negligible RAM).
 * Handles routine rider commands without ever waking a local or cloud LLM.
 */
class FastCommandRouter {

    private val blockedKeywords = listOf("upi", "pay ", "send money", "paise bhej", "bank", "gpay", "phonepe", "paytm", "delete ")

    fun route(input: String): AaryaCommand {
        val normalized = input.lowercase().trim()
        if (normalized.isEmpty()) return AaryaCommand.Unmatched(input)

        if (normalized in setOf("haan", "ha", "yes", "confirm", "bhej do", "kar do", "हाँ", "हां", "भेज दो", "कर दो")) {
            return AaryaCommand.ConfirmPending
        }
        if (normalized in setOf("nahi", "na", "no", "cancel", "rehne do", "नहीं", "ना", "रहने दो")) {
            return AaryaCommand.CancelPending
        }

        if (blockedKeywords.any { normalized.contains(it) }) {
            return AaryaCommand.BlockedAction("Payments, banking, and deletions stay manual for safety.")
        }

        return when {
            (normalized.contains("neptune") || normalized.contains("नेप्ट्यून") || normalized.contains("नेप्च्यून")) &&
                (normalized.contains("kholo") || normalized.contains("open") || normalized.contains("खोलो")) ->
                AaryaCommand.OpenNepTune

            normalized.startsWith("play ") && normalized.length > 5 && !normalized.contains("music") ->
                AaryaCommand.PlaySongQuery(input.substringAfter(" ", "").trim())

            normalized.contains("next") || normalized.contains("agla") || normalized.contains("अगला") ->
                AaryaCommand.MediaNext

            normalized.contains("previous") || normalized.contains("pichla") || normalized.contains("piche") || normalized.contains("पिछला") ->
                AaryaCommand.MediaPrevious

            normalized.contains("pause") || normalized.contains("rok do") || normalized.contains("band karo") || normalized.contains("रोक") ->
                AaryaCommand.MediaPause

            normalized.contains("resume") || normalized == "play" || normalized.contains("gaana bajao") ||
                normalized.contains("play music") || normalized.contains("गाना बजाओ") ->
                AaryaCommand.MediaPlay

            normalized.contains("volume up") || normalized.contains("awaz badhao") ||
                normalized.contains("awaaz badhao") || normalized.contains("आवाज़ बढ़ा") || normalized.contains("आवाज बढ़ा") ->
                AaryaCommand.VolumeUp

            normalized.contains("volume down") || normalized.contains("awaz kam") ||
                normalized.contains("awaaz kam") || normalized.contains("आवाज़ कम") || normalized.contains("आवाज कम") ->
                AaryaCommand.VolumeDown

            normalized.contains("torch on") || normalized.contains("flashlight on") ||
                normalized.contains("light chalu") || normalized.contains("टॉर्च चालू") || normalized.contains("टॉर्च ऑन") ->
                AaryaCommand.SetTorch(true)

            normalized.contains("torch off") || normalized.contains("flashlight off") ||
                normalized.contains("light band") || normalized.contains("टॉर्च बंद") || normalized.contains("टॉर्च ऑफ") ->
                AaryaCommand.SetTorch(false)

            (normalized.contains("notification") || normalized.contains("नोटिफिकेशन")) &&
                (normalized.contains("repeat") || normalized.contains("dobara") || normalized.contains("batao") ||
                    normalized.contains("read") || normalized.contains("दोबारा") || normalized.contains("बताओ")) ->
                AaryaCommand.ReadLastNotification

            normalized.startsWith("reply ") || normalized.startsWith("reply:") ->
                AaryaCommand.ReplyLastNotification(input.substringAfter(" ").removePrefix(":").trim())

            normalized.contains("battery") || normalized.contains("time") ||
                normalized.contains("kitna baja") || normalized.contains("बैटरी") || normalized.contains("समय") ->
                AaryaCommand.ReadBatteryAndTime

            normalized.startsWith("navigate to ") ->
                AaryaCommand.NavigateTo(input.substringAfter("to ").trim())

            normalized.startsWith("call ") ->
                AaryaCommand.CallContactOrNumber(input.substringAfter(" ", "").trim())

            normalized.contains(" ko call") ->
                AaryaCommand.CallContactOrNumber(
                    input.substringBefore(" ko call", missingDelimiterValue = "").trim()
                        .ifEmpty { normalized.substringBefore(" ko call").trim() },
                )

            normalized.contains(" ko phone") ->
                AaryaCommand.CallContactOrNumber(
                    input.substringBefore(" ko phone", missingDelimiterValue = "").trim()
                        .ifEmpty { normalized.substringBefore(" ko phone").trim() },
                )

            normalized.contains("को कॉल") ->
                AaryaCommand.CallContactOrNumber(input.substringBefore("को कॉल").trim())

            normalized.contains("को फोन") ->
                AaryaCommand.CallContactOrNumber(input.substringBefore("को फोन").trim())

            else -> AaryaCommand.Unmatched(input)
        }
    }
}
