package com.aarya.assistant.brain

enum class RiskTier {
    /** Runs immediately (music, flashlight, open app, read notifications, volume). */
    TIER_0_AUTO,

    /** Requires voice confirmation before acting (sending replies, placing calls). */
    TIER_1_CONFIRM,

    /** Blocked from automated voice/UI execution (banking, UPI, deletions). */
    TIER_2_BLOCKED,
}

sealed class AaryaCommand {
    data object OpenNepTune : AaryaCommand()
    data class OpenApp(val appName: String) : AaryaCommand()
    data object MediaPlay : AaryaCommand()
    data object MediaPause : AaryaCommand()
    data object MediaToggle : AaryaCommand()
    data object MediaNext : AaryaCommand()
    data object MediaPrevious : AaryaCommand()
    data class PlaySongQuery(val query: String) : AaryaCommand()

    data object VolumeUp : AaryaCommand()
    data object VolumeDown : AaryaCommand()
    data class SetTorch(val enabled: Boolean) : AaryaCommand()
    data class NavigateTo(val destination: String) : AaryaCommand()
    data object ReadBatteryAndTime : AaryaCommand()

    data object ReadLastNotification : AaryaCommand()
    data class ReplyLastNotification(val message: String) : AaryaCommand()

    data object ConfirmPending : AaryaCommand()
    data object CancelPending : AaryaCommand()

    data class CallContactOrNumber(val target: String) : AaryaCommand()
    data class BlockedAction(val reason: String) : AaryaCommand()
    data class Unmatched(val rawText: String) : AaryaCommand()
}

data class CommandResult(
    val success: Boolean,
    val spokenReply: String,
    val requiresConfirmation: Boolean = false,
)
