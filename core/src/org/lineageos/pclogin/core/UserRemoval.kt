package org.lineageos.pclogin.core

/** How a user unlocks the device, as far as approving a removal cares. A pattern counts as [OTHER]. */
enum class CredentialKind { NONE, PIN, PASSWORD, OTHER }

/** What the system said about a PIN or password typed on the login screen. */
sealed interface CredentialCheck {
    data object Matched : CredentialCheck

    data object Wrong : CredentialCheck

    /** Too many wrong tries: the next one is accepted after [seconds]. */
    data class Throttled(val seconds: Long) : CredentialCheck
}

/** Removing users from the login screen, as the system allows it. Calls may block. */
interface UserRemoval {
    /** Whether a restriction stops users from being removed from the login screen. */
    fun isRemovalRestricted(): Boolean

    fun isRunning(userId: Int): Boolean

    /** Whether the system itself would remove [userId]: not a permanent main user or a device owner. */
    fun isRemovableBySystem(userId: Int): Boolean

    fun readCredentialKind(userId: Int): CredentialKind

    /** Checks [secret] against [userId]'s lock screen PIN or password; [kind] says which one. */
    fun checkCredential(userId: Int, kind: CredentialKind, secret: CharSequence): CredentialCheck

    /** Removes [userId] now or as soon as it stops; false when the system refuses. */
    fun remove(userId: Int): Boolean
}
