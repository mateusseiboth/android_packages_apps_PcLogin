package org.lineageos.pclogin

import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import android.provider.Settings
import android.text.TextUtils

/**
 * The screen reader turned on at the login screen (user 0) must already be talking in the user who
 * signs in. Before the switch, the shortcut target (config_defaultAccessibilityService) is added to
 * that user's enabled services when user 0 has it enabled. Other services and a reader the user
 * already has stay as they are.
 */
object ScreenReaderCarryOver {

    fun apply(context: Context, userId: Int) {
        val target = readTarget(context) ?: return
        val resolver = context.contentResolver
        if (!isEnabled(readEnabled(context, UserHandle.USER_SYSTEM), target)) return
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
