package com.aarya.assistant.brain

/**
 * Enforces the 3-tier safety gate for phone-wide actions.
 */
class RiskTierGate {

    private var pendingCommand: AaryaCommand? = null

    fun riskTierFor(command: AaryaCommand): RiskTier = when (command) {
        is AaryaCommand.CallContactOrNumber,
        is AaryaCommand.ReplyLastNotification,
        -> RiskTier.TIER_1_CONFIRM

        is AaryaCommand.BlockedAction -> RiskTier.TIER_2_BLOCKED

        else -> RiskTier.TIER_0_AUTO
    }

    fun stageForConfirmation(command: AaryaCommand) {
        pendingCommand = command
    }

    fun consumePending(): AaryaCommand? {
        val cmd = pendingCommand
        pendingCommand = null
        return cmd
    }

    fun clearPending() {
        pendingCommand = null
    }
}
