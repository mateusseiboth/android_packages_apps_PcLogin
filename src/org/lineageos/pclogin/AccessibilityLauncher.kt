package org.lineageos.pclogin

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityManager
import com.android.internal.accessibility.common.ShortcutChooserDialogConstants
import com.android.internal.accessibility.common.ShortcutConstants.UserShortcutType

/** The screen reader shortcut, accessibility settings and SystemUI's quick access dialog for the login screen. */
object AccessibilityLauncher {

    /**
     * The setup wizard's accessibility page of Settings: the accessibility features only, without
     * the way to the rest of Settings, which the login screen must not open.
     */
    private const val SETTINGS_FOR_SETUP = "android.settings.ACCESSIBILITY_SETTINGS_FOR_SUW"

    /** Turns the screen reader (the accessibility shortcut's target) on or off, as Ctrl+Alt+Z does. */
    fun toggleScreenReader(context: Context) {
        context.getSystemService(AccessibilityManager::class.java).performAccessibilityShortcut()
    }

    /** Opens the accessibility settings; SystemUI's quick access dialog when Settings has no such page. */
    fun openSettings(context: Context) {
        try {
            context.startActivity(Intent(SETTINGS_FOR_SETUP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            open(context)
        }
    }

    fun open(context: Context) {
        val intent = Intent(ShortcutChooserDialogConstants.LAUNCH_SHORTCUT_CHOOSER_DIALOG_ACTION)
            .putExtra(ShortcutChooserDialogConstants.SHORTCUT_TYPE, UserShortcutType.QUICK_ACCESS)
            .putExtra(ShortcutChooserDialogConstants.DISPLAY_ID, context.displayId)
        context.sendBroadcast(intent)
    }
}
