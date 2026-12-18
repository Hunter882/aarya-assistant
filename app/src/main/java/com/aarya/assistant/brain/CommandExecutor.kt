package com.aarya.assistant.brain

import android.content.Context
import com.aarya.assistant.data.LlmMode
import com.aarya.assistant.data.SettingsStore
import com.aarya.assistant.service.AaryaNotificationListener
import com.aarya.assistant.skills.CallsContactsSkill
import com.aarya.assistant.skills.MediaSkill
import com.aarya.assistant.skills.ScreenAgentSkill
import com.aarya.assistant.skills.SystemSkill
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Unified command pipeline:
 * Raw Hinglish/English text -> FastCommandRouter -> Optional LLM -> RiskTierGate -> Skill Execution.
 */
class CommandExecutor(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val fastRouter: FastCommandRouter,
    private val riskGate: RiskTierGate,
    private val mediaSkill: MediaSkill,
    private val systemSkill: SystemSkill,
    private val callsSkill: CallsContactsSkill,
    private val screenAgentSkill: ScreenAgentSkill,
    private val geminiBrain: GeminiRestBrain,
) {

    suspend fun handleTextCommand(rawText: String): CommandResult {
        var command = fastRouter.route(rawText)

        if (command is AaryaCommand.Unmatched) {
            val settings = settingsStore.settings.first()
            if (settings.llmMode == LlmMode.CLOUD_GEMINI) {
                command = geminiBrain.interpret(rawText)
            }
        }

        return execute(command)
    }

    private suspend fun execute(command: AaryaCommand): CommandResult {
        when (command) {
            AaryaCommand.ConfirmPending -> {
                val pending = riskGate.consumePending()
                    ?: return CommandResult(false, "Nothing waiting for confirmation.")
                return runAuthorized(pending)
            }

            AaryaCommand.CancelPending -> {
                riskGate.clearPending()
                return CommandResult(true, "Cancelled.")
            }

            else -> Unit
        }

        return when (riskGate.riskTierFor(command)) {
            RiskTier.TIER_2_BLOCKED -> {
                val reason = (command as? AaryaCommand.BlockedAction)?.reason
                    ?: "Action blocked for safety."
                CommandResult(false, reason)
            }

            RiskTier.TIER_1_CONFIRM -> {
                riskGate.stageForConfirmation(command)
                val prompt = when (command) {
                    is AaryaCommand.CallContactOrNumber -> "Call ${command.target}? Say yes or no."
                    is AaryaCommand.ReplyLastNotification -> "Send reply: ${command.message}? Say yes or no."
                    else -> "Confirm this action? Say yes or no."
                }
                CommandResult(true, prompt, requiresConfirmation = true)
            }

            RiskTier.TIER_0_AUTO -> runAuthorized(command)
        }
    }

    private suspend fun runAuthorized(command: AaryaCommand): CommandResult = when (command) {
        AaryaCommand.OpenNepTune -> mediaSkill.openNepTune()
        is AaryaCommand.OpenApp -> systemSkill.openAppByName(command.appName)
        AaryaCommand.MediaPlay -> mediaSkill.play()
        AaryaCommand.MediaPause -> mediaSkill.pause()
        AaryaCommand.MediaToggle -> mediaSkill.togglePlayPause()
        AaryaCommand.MediaNext -> mediaSkill.next()
        AaryaCommand.MediaPrevious -> mediaSkill.previous()
        is AaryaCommand.PlaySongQuery -> {
            val opened = mediaSkill.openNepTune()
            if (!opened.success) {
                opened
            } else {
                delay(900)
                screenAgentSkill.searchInsideActiveApp(command.query)
            }
        }

        AaryaCommand.VolumeUp -> systemSkill.adjustVolume(raise = true)
        AaryaCommand.VolumeDown -> systemSkill.adjustVolume(raise = false)
        is AaryaCommand.SetTorch -> systemSkill.setTorch(command.enabled)
        is AaryaCommand.NavigateTo -> systemSkill.navigateTo(command.destination)
        AaryaCommand.ReadBatteryAndTime -> systemSkill.readBatteryAndTime()

        AaryaCommand.ReadLastNotification -> {
            val text = AaryaNotificationListener.lastNotificationText
            if (text.isNullOrBlank()) {
                CommandResult(false, "No recent notifications.")
            } else {
                CommandResult(true, text)
            }
        }

        is AaryaCommand.ReplyLastNotification ->
            AaryaNotificationListener.sendReplyToLast(context, command.message)

        is AaryaCommand.CallContactOrNumber -> callsSkill.call(command.target)

        is AaryaCommand.BlockedAction -> CommandResult(false, command.reason)
        is AaryaCommand.Unmatched -> CommandResult(false, "Didn't understand: ${command.rawText}")
        AaryaCommand.ConfirmPending,
        AaryaCommand.CancelPending,
        -> CommandResult(false, "Unexpected state.")
    }
}
