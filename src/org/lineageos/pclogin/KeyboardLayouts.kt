package org.lineageos.pclogin

import android.content.Context
import android.hardware.input.InputManager
import android.hardware.input.KeyboardLayout
import android.os.LocaleList
import android.os.UserHandle
import android.provider.Settings
import android.view.InputDevice
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype

/** A physical keyboard layout: its descriptor, its full name and a short code for the toolbar. */
data class LayoutChoice(val descriptor: String, val label: String, val code: String)

/** A language of the on-screen and physical keyboard: a subtype of the login screen's input method. */
data class LanguageChoice(val hashCode: Int, val label: String)

/** What the keyboard menu shows. Empty when the login screen has no keyboard to set up. */
data class KeyboardState(
    val current: LayoutChoice? = null,
    /** The layouts of the device's languages, and the current one. */
    val suggested: List<LayoutChoice> = emptyList(),
    val all: List<LayoutChoice> = emptyList(),
    val languages: List<LanguageChoice> = emptyList(),
    val currentLanguage: Int? = null,
)

/**
 * The physical keyboard layout of the login screen (user 0), per input method subtype, as Settings
 * sets it, and the input method subtype itself. Calls block; run them off the main thread.
 */
class KeyboardLayouts(private val context: Context) {

    private val inputManager = context.getSystemService(InputManager::class.java)
    private val inputMethods = context.getSystemService(InputMethodManager::class.java)

    fun read(): KeyboardState {
        val ime = inputMethods.currentInputMethodInfo ?: return KeyboardState()
        val subtype = inputMethods.currentInputMethodSubtype
        val keyboard = readKeyboards().firstOrNull() ?: return KeyboardState(languages = readLanguages(ime))
        val all = inputManager.getKeyboardLayoutListForInputDevice(keyboard.identifier, USER_SYSTEM, ime, subtype)
            .map(::toChoice)
            .sortedBy { it.label }
        val descriptor = inputManager.getKeyboardLayoutForInputDevice(keyboard.identifier, USER_SYSTEM, ime, subtype)
            .layoutDescriptor
        val current = all.firstOrNull { it.descriptor == descriptor }
        return KeyboardState(
            current = current,
            suggested = all.filter { it == current || isDeviceLanguage(it) },
            all = all,
            languages = readLanguages(ime),
            currentLanguage = subtype?.hashCode(),
        )
    }

    /** Uses [descriptor] on every physical keyboard of the login screen. */
    fun choose(descriptor: String) {
        val ime = inputMethods.currentInputMethodInfo ?: return
        val subtype = inputMethods.currentInputMethodSubtype
        readKeyboards().forEach {
            inputManager.setKeyboardLayoutForInputDevice(it.identifier, USER_SYSTEM, ime, subtype, descriptor)
        }
    }

    /** Switches the login screen's input method to the subtype with [hashCode]. */
    fun chooseLanguage(hashCode: Int) {
        val ime = inputMethods.currentInputMethodInfo ?: return
        inputMethods.getEnabledInputMethodSubtypeList(ime, true)
            .firstOrNull { it.hashCode() == hashCode }
            ?.let(inputMethods::setCurrentInputMethodSubtype)
    }

    /**
     * Gives [userId] the layout the login screen uses now, for that user's input method and subtype
     * (the login screen's, for a user who never signed in).
     */
    fun carryTo(userId: Int) {
        val loginIme = inputMethods.currentInputMethodInfo ?: return
        val keyboards = readKeyboards()
        val descriptor = keyboards.firstOrNull()?.let {
            inputManager.getKeyboardLayoutForInputDevice(
                it.identifier, USER_SYSTEM, loginIme, inputMethods.currentInputMethodSubtype,
            ).layoutDescriptor
        } ?: return
        val user = UserHandle.of(userId)
        val ime = inputMethods.getCurrentInputMethodInfoAsUser(user) ?: loginIme
        val subtype = readSelectedSubtype(ime, user) ?: inputMethods.currentInputMethodSubtype
        keyboards.forEach { inputManager.setKeyboardLayoutForInputDevice(it.identifier, userId, ime, subtype, descriptor) }
    }

    private fun readSelectedSubtype(ime: InputMethodInfo, user: UserHandle): InputMethodSubtype? {
        val selected = Settings.Secure.getIntForUser(
            context.contentResolver, Settings.Secure.SELECTED_INPUT_METHOD_SUBTYPE, NO_SUBTYPE, user.identifier,
        )
        val subtypes = inputMethods.getEnabledInputMethodSubtypeListAsUser(ime.id, true, user)
        return subtypes.firstOrNull { it.hashCode() == selected } ?: subtypes.firstOrNull()
    }

    private fun readLanguages(ime: InputMethodInfo): List<LanguageChoice> =
        inputMethods.getEnabledInputMethodSubtypeList(ime, true)
            .filter { it.mode == KEYBOARD_MODE }
            .map { LanguageChoice(it.hashCode(), it.getDisplayName(context, ime.packageName, ime.serviceInfo.applicationInfo).toString()) }
            .takeIf { it.size > 1 }
            .orEmpty()

    private fun readKeyboards(): List<InputDevice> =
        inputManager.inputDeviceIds.toList()
            .mapNotNull(inputManager::getInputDevice)
            .filter { it.isFullKeyboard && !it.isVirtual }

    private fun isDeviceLanguage(layout: LayoutChoice): Boolean {
        val languages = LocaleList.getDefault().let { list -> (0 until list.size()).map { list[it].language } }
        return languages.any { layout.code.lowercase().startsWith(it) }
    }

    private fun toChoice(layout: KeyboardLayout) = LayoutChoice(
        descriptor = layout.descriptor,
        label = layout.label,
        code = readCode(layout),
    )

    /** "PT-BR", "EN-US": the layout's first language and country, or the start of its name. */
    private fun readCode(layout: KeyboardLayout): String {
        val locale = layout.locales.takeIf { it.size() > 0 }?.get(0) ?: return layout.label.take(3).uppercase()
        return listOf(locale.language, locale.country).filter { it.isNotEmpty() }.joinToString("-").uppercase()
    }

    private companion object {
        const val USER_SYSTEM = 0
        const val NO_SUBTYPE = -1
        const val KEYBOARD_MODE = "keyboard"
    }
}
