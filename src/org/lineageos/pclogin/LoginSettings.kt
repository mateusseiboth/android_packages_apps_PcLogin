package org.lineageos.pclogin

/**
 * The Settings.Global keys of Settings > System > Login screen (Settings' PcLoginScreenFragment
 * writes them): change both together. Global, not Secure, because this screen runs as the headless
 * system user and the person's own user would write to a table this one never reads.
 */
object LoginSettings {
    /** 1 hides "Use as guest". */
    const val HIDE_GUEST = "pc_login_hide_guest"

    /** 1 hides "Add user". */
    const val HIDE_ADD_USER = "pc_login_hide_add_user"

    /** The default user's id; [NO_USER] (or unset) for none. */
    const val DEFAULT_USER = "pc_login_default_user"

    /** 1 opens the default user's panel without the cards. */
    const val STRAIGHT = "pc_login_straight"

    const val NO_USER = -1

    val ALL = listOf(HIDE_GUEST, HIDE_ADD_USER, DEFAULT_USER, STRAIGHT)
}
