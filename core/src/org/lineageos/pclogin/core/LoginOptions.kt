package org.lineageos.pclogin.core

/**
 * What Settings > System > Login screen asks of this screen. The defaults leave the screen as it
 * was: nothing hidden and no default user.
 *
 * [isStraight] only counts with a [defaultUserId]: the screen skips the cards and opens that user's
 * sign in panel.
 */
data class LoginOptions(
    val isGuestHidden: Boolean = false,
    val isAddUserHidden: Boolean = false,
    val defaultUserId: Int? = null,
    val isStraight: Boolean = false,
)
