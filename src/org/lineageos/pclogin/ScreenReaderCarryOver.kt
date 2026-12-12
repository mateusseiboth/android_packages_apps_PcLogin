package org.lineageos.pclogin

import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import android.provider.Settings
import android.text.TextUtils

/**
 * Reads the screen reader of the login screen (user 0) and adds the shortcut target
 * (config_defaultAccessibilityService) to a user's enabled services. Other services stay as they
 * are. LoginController decides who gets it.
 */
object ScreenReaderCarryOver {

    /** Whether the device names a screen reader for the accessibility shortcut. */
    fun isOffered(context: Context): Boolean = readTarget(context) != null

    fun isOnForLogin(context: Context): Boolean {
        val target = readTarget(context) ?: return false
        return isEnabled(readEnabled(context, UserHandle.USER_SYSTEM), target)
    }

    fun addTo(context: Context, userId: Int) {
        val target = readTarget(context) ?: return
        val resolver = context.contentResolver
        val enabled = readEnabled(context, userId)
        if (!isEnabled(enabled, target)) {
            val merged = if (enabled.isEmpty()) target else "$enabled:$target"
            Settings.Secure.putStringForUser(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, merged, userId)
        }
        Settings.Secure.putIntForUser(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1, userId)
    }

    private fun readTarget(context: Context): String? {
        val id = context.resources.getIdentifier("config_defaultAccessibilityService", "string", "android")
        val flat = if (id == 0) "" else context.getString(id)
        return ComponentName.unflattenFromString(flat)?.flattenToString()
    }

    private fun readEnabled(context: Context, userId: Int): String =
        Settings.Secure.getStringForUser(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, userId)
            .orEmpty()

    private fun isEnabled(flatList: String, target: String): Boolean {
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(flatList)
        return splitter.any { ComponentName.unflattenFromString(it)?.flattenToString() == target }
    }
}
