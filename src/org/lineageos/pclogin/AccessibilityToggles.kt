package org.lineageos.pclogin

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The accessibility features the login screen turns on and off for itself (user 0). */
enum class Toggle { SCREEN_READER, ON_SCREEN_KEYBOARD, MAGNIFIER, LARGE_TEXT, HIGH_CONTRAST }

/**
 * A feature: whether the system offers it to the login screen, whether it is on, how to flip it,
 * and the settings that change its state.
 */
private class Feature(
    val isOffered: (Context) -> Boolean,
    val isOn: (Context) -> Boolean,
    val flip: (Context, Boolean) -> Unit,
    val uris: List<Uri>,
)

/**
 * The accessibility switches of the login screen, as a state that follows the system settings. Each
 * switch sets the real setting of user 0, so its state is what the system does.
 */
class AccessibilityToggles(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver
    private val state = MutableStateFlow(read())
    val toggles: StateFlow<Map<Toggle, Boolean>> = state.asStateFlow()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            state.value = read()
        }
    }

    init {
        FEATURES.values.flatMap { it.uris }.distinct().forEach {
            resolver.registerContentObserver(it, false, observer)
        }
    }

    /** Flips [toggle]; the state follows when the system applies it. */
    fun flip(toggle: Toggle) {
        val feature = FEATURES.getValue(toggle)
        feature.flip(context, !feature.isOn(context))
        state.value = read()
    }

    fun close() {
        resolver.unregisterContentObserver(observer)
    }

    /** The offered features and whether each is on, in menu order. */
    private fun read(): Map<Toggle, Boolean> =
        FEATURES.filterValues { it.isOffered(context) }.mapValues { (_, feature) -> feature.isOn(context) }

    private companion object {
        const val NORMAL_FONT_SCALE = 1f
        val FONT_SCALES = mapOf(true to 1.3f, false to NORMAL_FONT_SCALE)
        val SETTING_VALUES = mapOf(true to 1, false to 0)

        fun secureUri(name: String): Uri = Settings.Secure.getUriFor(name)

        fun readSecure(context: Context, name: String): Boolean =
            Settings.Secure.getInt(context.contentResolver, name, 0) == 1

        fun writeSecure(context: Context, name: String, isOn: Boolean) {
            Settings.Secure.putInt(context.contentResolver, name, SETTING_VALUES.getValue(isOn))
        }

        fun hasInputMethod(context: Context): Boolean =
            context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.isNotEmpty()

        /**
         * Turning the magnifier on also zooms in now; off, the system stops magnifying, as when the
         * feature is turned off in Settings.
         */
        fun flipMagnifier(context: Context, isOn: Boolean) {
            writeSecure(context, Settings.Secure.ACCESSIBILITY_DISPLAY_MAGNIFICATION_ENABLED, isOn)
            context.getSystemService(AccessibilityManager::class.java).takeIf { isOn }
                ?.enableMagnificationAndZoomIn(context.displayId)
        }

        val FEATURES: Map<Toggle, Feature> = linkedMapOf(
            Toggle.SCREEN_READER to Feature(
                isOffered = ScreenReaderCarryOver::isOffered,
                isOn = ScreenReaderCarryOver::isOnForLogin,
                flip = { context, _ -> AccessibilityLauncher.toggleScreenReader(context) },
                uris = listOf(
                    secureUri(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                    secureUri(Settings.Secure.ACCESSIBILITY_ENABLED),
                ),
            ),
            Toggle.ON_SCREEN_KEYBOARD to Feature(
                isOffered = ::hasInputMethod,
                isOn = { readSecure(it, Settings.Secure.SHOW_IME_WITH_HARD_KEYBOARD) },
                flip = { context, isOn -> writeSecure(context, Settings.Secure.SHOW_IME_WITH_HARD_KEYBOARD, isOn) },
                uris = listOf(secureUri(Settings.Secure.SHOW_IME_WITH_HARD_KEYBOARD)),
            ),
            Toggle.MAGNIFIER to Feature(
                isOffered = { true },
                isOn = { readSecure(it, Settings.Secure.ACCESSIBILITY_DISPLAY_MAGNIFICATION_ENABLED) },
                flip = ::flipMagnifier,
                uris = listOf(secureUri(Settings.Secure.ACCESSIBILITY_DISPLAY_MAGNIFICATION_ENABLED)),
            ),
            Toggle.LARGE_TEXT to Feature(
                isOffered = { true },
                isOn = { Settings.System.getFloat(it.contentResolver, Settings.System.FONT_SCALE, NORMAL_FONT_SCALE) > NORMAL_FONT_SCALE },
                flip = { context, isOn ->
                    Settings.System.putFloat(context.contentResolver, Settings.System.FONT_SCALE, FONT_SCALES.getValue(isOn))
                },
                uris = listOf(Settings.System.getUriFor(Settings.System.FONT_SCALE)),
            ),
            Toggle.HIGH_CONTRAST to Feature(
                isOffered = { true },
                isOn = { readSecure(it, Settings.Secure.ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED) },
                flip = { context, isOn ->
                    writeSecure(context, Settings.Secure.ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED, isOn)
                },
                uris = listOf(secureUri(Settings.Secure.ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED)),
            ),
        )
    }
}
