package com.aarya.assistant.skills

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.aarya.assistant.brain.CommandResult

/**
 * Resolves contact names or phone numbers and places calls safely.
 * Falls back to the dialer (ACTION_DIAL) if CALL_PHONE isn't granted yet.
 */
class CallsContactsSkill(private val context: Context) {

    fun call(target: String): CommandResult {
        val clean = target.trim()
        if (clean.isEmpty()) return CommandResult(false, "Tell me who to call.")

        val phoneNumber = if (clean.any { it.isDigit() } && clean.count { it.isDigit() } >= 6) {
            clean.filter { it.isDigit() || it == '+' }
        } else {
            resolveContactNumber(clean) ?: return CommandResult(false, "Couldn't find $clean in contacts.")
        }

        val hasCallPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE,
        ) == PackageManager.PERMISSION_GRANTED

        val action = if (hasCallPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$phoneNumber")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(intent)
            if (hasCallPermission) {
                CommandResult(true, "Calling $clean.")
            } else {
                CommandResult(true, "Opened dialer for $clean.")
            }
        } catch (_: Exception) {
            CommandResult(false, "Unable to start call.")
        }
    }

    private fun resolveContactNumber(nameQuery: String): String? {
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return null

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$nameQuery%")

        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(1) else null
            }
        }.getOrNull()
    }
}
