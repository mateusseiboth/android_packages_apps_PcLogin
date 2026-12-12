package org.lineageos.pclogin.core

/** How a user unlocks the device, as far as the login screen cares. A pattern counts as [OTHER]. */
enum class CredentialKind { NONE, PIN, PASSWORD, OTHER }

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

    /**
     * Checks [secret] against [userId]'s lock screen PIN or password; [kind] says which one. A match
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
