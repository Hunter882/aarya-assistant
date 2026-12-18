package com.aarya.assistant.skills

import com.aarya.assistant.brain.CommandResult
import com.aarya.assistant.service.AaryaAccessibilityService

/**
 * High-level wrapper around AaryaAccessibilityService for cross-app voice automation.
 * Finance/UPI apps are automatically blocked inside the accessibility service itself.
 */
class ScreenAgentSkill {

    fun summarizeScreen(): CommandResult {
        val service = AaryaAccessibilityService.instance
            ?: return CommandResult(false, "Enable Aarya Screen Agent in Accessibility Settings first.")

        val labels = service.readVisibleLabels(limit = 8)
        return if (labels.isEmpty()) {
            CommandResult(false, "Nothing readable on screen, or this app is protected.")
        } else {
            CommandResult(true, "On screen: ${labels.joinToString(", ")}.")
        }
    }

    fun tapText(label: String): CommandResult {
        val service = AaryaAccessibilityService.instance
            ?: return CommandResult(false, "Enable Aarya Screen Agent in Accessibility Settings first.")

        val clicked = service.clickByText(label)
        return if (clicked) {
            CommandResult(true, "Tapped $label.")
        } else {
            CommandResult(false, "Could not find $label on screen.")
        }
    }

    fun searchInsideActiveApp(query: String): CommandResult {
        val service = AaryaAccessibilityService.instance
            ?: return CommandResult(false, "Enable Aarya Screen Agent in Accessibility Settings first.")

        val typed = service.typeIntoSearchField(query)
        return if (typed) {
            CommandResult(true, "Searching for $query.")
        } else {
            CommandResult(false, "No search box found on screen.")
        }
    }
}
