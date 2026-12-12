package org.lineageos.pclogin

import android.app.ActivityManager
import android.content.Context
import android.content.pm.UserInfo
import android.os.NewUserRequest
import android.os.UserHandle
import android.os.UserManager
import com.android.internal.widget.LockPatternUtils
import com.android.internal.widget.LockscreenCredential
import com.android.internal.widget.VerifyCredentialResponse
import org.lineageos.pclogin.core.AdditionContext
import org.lineageos.pclogin.core.CredentialCheck
import org.lineageos.pclogin.core.CredentialKind
import org.lineageos.pclogin.core.LoginUser
import org.lineageos.pclogin.core.UserDirectory
import org.lineageos.pclogin.core.UserKind
import org.lineageos.pclogin.core.UserRemoval

/**
 * [UserDirectory] and [UserRemoval] over UserManager, ActivityManager and the lock settings service.
 * Runs as the headless system user.
 */
class AndroidUserDirectory(
    private val context: Context,
    private val keyboards: KeyboardLayouts,
) : UserDirectory, UserRemoval {

    private val userManager = context.getSystemService(UserManager::class.java)
    private val activityManager = context.getSystemService(ActivityManager::class.java)
    private val lockPatternUtils = LockPatternUtils(context)

    override val currentUserId: Int
        get() = ActivityManager.getCurrentUser()

    override fun listUsers(): List<LoginUser> = userManager.aliveUsers.map(::toLoginUser)

    override fun readAdditionContext(): AdditionContext = AdditionContext(
        multipleUsersSupported = UserManager.supportsMultipleUsers(),
        addUserRestricted = isRestricted(UserManager.DISALLOW_ADD_USER),
        guestEnabled = context.resources.getBoolean(R.bool.config_showGuestButton) &&
            !isRestricted(UserManager.DISALLOW_ADD_GUEST),
        canAddFullUser = userManager.canAddMoreUsers(UserManager.USER_TYPE_FULL_SECONDARY),
        canAddGuest = userManager.canAddMoreUsers(UserManager.USER_TYPE_FULL_GUEST),
    )

    override fun switchTo(userId: Int): Boolean = activityManager.switchUser(UserHandle.of(userId))

    override fun isScreenReaderOn(): Boolean = ScreenReaderCarryOver.isOnForLogin(context)

    override fun carryScreenReaderTo(userId: Int) = ScreenReaderCarryOver.addTo(context, userId)

    override fun carryKeyboardLayoutTo(userId: Int) = keyboards.carryTo(userId)

    override fun createUser(name: String): Int? {
        val request = NewUserRequest.Builder()
            .setName(name)
            .setUserType(UserManager.USER_TYPE_FULL_SECONDARY)
            .build()
        return userManager.createUser(request).user?.identifier
    }

    override fun createGuest(name: String): Int? =
        userManager.createGuest(context)?.id?.also { userManager.setUserName(it, name) }

    override fun removeUser(userId: Int) {
        userManager.removeUser(UserHandle.of(userId))
    }

    override fun isRemovalRestricted(): Boolean = isRestricted(UserManager.DISALLOW_REMOVE_USER)

    override fun isRunning(userId: Int): Boolean = userManager.isUserRunning(UserHandle.of(userId))

    override fun isRemovableBySystem(userId: Int): Boolean =
        userManager.getUserRemovability(userId) == UserManager.REMOVE_RESULT_USER_IS_REMOVABLE

    override fun readCredentialKind(userId: Int): CredentialKind =
        CREDENTIAL_KINDS[lockPatternUtils.getCredentialTypeForUser(userId)] ?: CredentialKind.OTHER

    /**
     * The same check as the lock screen's, with its throttling. A match also unlocks the user's
     * storage, as signing in does, and lets the switch right after it skip the user's lock screen
     * once (the lock settings service's login verification).
     */
    override fun checkCredential(userId: Int, kind: CredentialKind, secret: CharSequence): CredentialCheck =
        CREDENTIAL_FACTORIES.getValue(kind)(secret).use { credential ->
            val response = lockPatternUtils.checkCredential(credential, userId, null)
            CHECK_RULES.first { (matches, _) -> matches(response) }.second(response)
        }

    /** Removes the user now, or when it stops if it is still running. */
    override fun remove(userId: Int): Boolean = UserManager.isRemoveResultSuccessful(
        userManager.removeUserWhenPossible(UserHandle.of(userId), /* overrideDevicePolicy= */ false)
    )

    /**
     * A restriction blocks the login screen when it is set on the headless system user (it creates
     * the users) or when an admin policy sets it on any user, so no one adds users from here that
     * a managed user may not add.
     */
    private fun isRestricted(restriction: String): Boolean =
        userManager.hasUserRestrictionForUser(restriction, UserHandle.SYSTEM) ||
            userManager.aliveUsers.any { isSetByPolicy(restriction, it.userHandle) }

    private fun isSetByPolicy(restriction: String, user: UserHandle): Boolean =
        userManager.getUserRestrictionSources(restriction, user)
            .any { it.userRestrictionSource in POLICY_SOURCES }

    private fun toLoginUser(info: UserInfo) = LoginUser(
        id = info.id,
        name = info.name,
        kind = KIND_RULES.firstOrNull { (matches, _) -> matches(info) }?.second ?: UserKind.SYSTEM,
        creationTime = info.creationTime,
        isUsable = info.isEnabled && !info.partial && !info.preCreated,
        isAdmin = info.isAdmin,
    )

    private companion object {
        /** First match wins: a guest is also a full user. */
        val KIND_RULES: List<Pair<(UserInfo) -> Boolean, UserKind>> = listOf(
            UserInfo::isGuest to UserKind.GUEST,
            UserInfo::isProfile to UserKind.PROFILE,
            UserInfo::isFull to UserKind.FULL,
        )

        val CREDENTIAL_KINDS = mapOf(
            LockPatternUtils.CREDENTIAL_TYPE_NONE to CredentialKind.NONE,
            LockPatternUtils.CREDENTIAL_TYPE_PIN to CredentialKind.PIN,
            LockPatternUtils.CREDENTIAL_TYPE_PASSWORD to CredentialKind.PASSWORD,
        )

        /** Only the kinds typed on the login screen. */
        val CREDENTIAL_FACTORIES: Map<CredentialKind, (CharSequence) -> LockscreenCredential> = mapOf(
            CredentialKind.PIN to LockscreenCredential::createPin,
            CredentialKind.PASSWORD to LockscreenCredential::createPassword,
        )

        /** First match wins: a wrong try can also start a wait before the next one. */
        val CHECK_RULES: List<
            Pair<(VerifyCredentialResponse) -> Boolean, (VerifyCredentialResponse) -> CredentialCheck>
        > = listOf(
            VerifyCredentialResponse::isMatched to { _: VerifyCredentialResponse -> CredentialCheck.Matched },
            VerifyCredentialResponse::hasTimeout to { response: VerifyCredentialResponse ->
                CredentialCheck.Throttled(response.timeoutAsDuration.seconds.coerceAtLeast(1))
            },
            { _: VerifyCredentialResponse -> true } to { _: VerifyCredentialResponse -> CredentialCheck.Wrong },
        )

        val POLICY_SOURCES = setOf(
            UserManager.RESTRICTION_SOURCE_DEVICE_OWNER,
            UserManager.RESTRICTION_SOURCE_PROFILE_OWNER,
        )
    }
}
