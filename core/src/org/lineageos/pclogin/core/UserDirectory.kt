package org.lineageos.pclogin.core

/** The device's users, as the login screen reads and changes them. Calls may block. */
interface UserDirectory : UserLocks {
    val currentUserId: Int

    fun listUsers(): List<LoginUser>

    fun readAdditionContext(): AdditionContext

    /** The "Login screen" settings as they are now. */
    fun readLoginOptions(): LoginOptions = LoginOptions()

    /** Brings [userId] to the foreground; false when the system refuses. */
    fun switchTo(userId: Int): Boolean

    /** Creates a full user; its id, or null when the system refuses. */
    fun createUser(name: String): Int?

    /** Creates a guest; its id, or null when the system refuses. */
    fun createGuest(name: String): Int?

    fun removeUser(userId: Int)

    /** Whether the screen reader is on for the login screen itself (the headless system user). */
    fun isScreenReaderOn(): Boolean

    /** Turns the screen reader on for [userId] too, keeping its other services. */
    fun carryScreenReaderTo(userId: Int)

    /** Gives [userId] the keyboard layout the login screen uses now. */
    fun carryKeyboardLayoutTo(userId: Int)
}

/** Names given to users created from the login screen, in the device's language. */
data class NewUserNames(val user: String, val guest: String)
