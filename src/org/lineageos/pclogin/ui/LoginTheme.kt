package org.lineageos.pclogin.ui

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// The look shared by the PC apps (Installer, setup, Files, taskbar), kept in step with
// packages/apps/PcInstaller ui/Design.kt and ui/Motion.kt, SetupWizard pc/ui/Design.kt and the
// frosted taskbar (Launcher3 taskbar/pc/PcBar.kt).

/** Cards of the grid (the Installer's card). */
val CARD_SHAPE = RoundedCornerShape(24.dp)

/** The sign in panel and dialogs (the setup's card, Files' dialogs). */
val PANEL_SHAPE = RoundedCornerShape(28.dp)

/** Text fields and rows (the setup's tile). */
val TILE_SHAPE = RoundedCornerShape(16.dp)

/** Menus (Files' context menus). */
val MENU_SHAPE = RoundedCornerShape(16.dp)

val PILL_SHAPE = RoundedCornerShape(percent = 50)

/** The emphasized easing of the PC apps. */
val EMPHASIZED = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** A screen changing, as in the Installer and the setup. */
const val SCREEN_MS = 300

/** A card turning into the sign in panel, or the panel filling the screen. */
const val TRANSFORM_MS = 500

/** True when the system's animator scale is 0 (Remove animations): movements become fades. */
val LocalReducedMotion = compositionLocalOf { false }

/** The tween every movement uses, or a jump under reduced motion. */
@Composable
fun <T> motionSpec(durationMs: Int = SCREEN_MS, delayMs: Int = 0): FiniteAnimationSpec<T> {
    val specs = mapOf(true to snap<T>(), false to tween<T>(durationMs, delayMs, EMPHASIZED))
    return specs.getValue(LocalReducedMotion.current)
}

/** A fade, kept under reduced motion: what replaces the movements there. */
fun <T> fadeSpec(durationMs: Int = SCREEN_MS, delayMs: Int = 0): FiniteAnimationSpec<T> =
    tween(durationMs, delayMs, EMPHASIZED)

/**
 * The wallpaper's colors, dark: the login screen draws frosted glass over the wallpaper, as the
 * taskbar does. Text and icons outside a Surface take onSurface, as in the other PC apps.
 */
@Composable
fun LoginTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = dynamicDarkColorScheme(context)
    val isReduced = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalContentColor provides scheme.onSurface,
            LocalReducedMotion provides isReduced,
            content = content,
        )
    }
}
