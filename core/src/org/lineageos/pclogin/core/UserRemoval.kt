package org.lineageos.pclogin.core

/** How a user unlocks the device, as far as the login screen cares. */
enum class CredentialKind { NONE, PIN, PASSWORD, PATTERN, OTHER }

/**
 * How the lock screen draws a user's pattern (LineageOS options): a [size] by [size] grid, the
 * line shown while drawing or not, the dots shown or not, the wrong pattern shown or not.
 */
data class PatternLook(val size: Int, val isLineVisible: Boolean, val areDotsVisible: Boolean, val showsError: Boolean)

/** What the system said about a PIN or password typed on the login screen. */
sealed interface CredentialCheck {
    data object Matched : CredentialCheck

    data object Wrong : CredentialCheck

    /** Too many wrong tries: the next one is accepted after [seconds]. */
    data class Throttled(val seconds: Long) : CredentialCheck
}

/** The users' locks and sessions, as signing in and approving a removal need them. Calls may block. */
interface UserLocks {
    /** Whether [userId] has a session running, in the background or in front. */
    fun isRunning(userId: Int): Boolean

    fun readCredentialKind(userId: Int): CredentialKind

    fun readPatternLook(userId: Int): PatternLook

    /**
     * The PIN length when the user turned on automatic confirmation (the lock screen confirms the
     * PIN at that length), else null.
     */
    fun readAutoConfirmLength(userId: Int): Int?

    /** Whether the user's lock screen scrambles the digits of its number pad (LineageOS option). */
    fun isPinPadScrambled(userId: Int): Boolean

    /**
     * Checks [secret] against [userId]'s lock screen PIN, password or pattern; [kind] says which
     * one. A pattern comes serialized as the lock screen does it, one character per dot. A match
     * also unlocks the user's storage, as the lock screen's check does.
     */
    fun checkCredential(userId: Int, kind: CredentialKind, secret: CharSequence): CredentialCheck
}

/** Removing users from the login screen, as the system allows it. Calls may block. */
interface UserRemoval : UserLocks {
    /** Whether a restriction stops users from being removed from the login screen. */
    fun isRemovalRestricted(): Boolean

    /** Whether the system itself would remove [userId]: not a permanent main user or a device owner. */
    fun isRemovableBySystem(userId: Int): Boolean

    /** Removes [userId] now or as soon as it stops; false when the system refuses. */
    fun remove(userId: Int): Boolean
}
