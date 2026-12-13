package org.lineageos.pclogin

import android.app.ActivityManager
import android.content.Context
import android.content.pm.UserInfo
import android.os.Bundle
import android.os.NewUserRequest
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import com.android.internal.widget.LockPatternUtils
import com.android.internal.widget.LockscreenCredential
import com.android.internal.widget.VerifyCredentialResponse
import org.lineageos.pclogin.core.AdditionContext
import org.lineageos.pclogin.core.CredentialCheck
import org.lineageos.pclogin.core.CredentialKind
import org.lineageos.pclogin.core.LoginOptions
import org.lineageos.pclogin.core.LoginUser
import org.lineageos.pclogin.core.PatternLook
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

    /**
     * Settings > System > Login screen writes Settings.Global, the one table both this user and
     * the person's own user share; Settings.Secure would be each user's own.
     */
    override fun readLoginOptions(): LoginOptions = LoginOptions(
        isGuestHidden = readGlobalFlag(LoginSettings.HIDE_GUEST),
        isAddUserHidden = readGlobalFlag(LoginSettings.HIDE_ADD_USER),
        defaultUserId = Settings.Global.getInt(context.contentResolver, LoginSettings.DEFAULT_USER, LoginSettings.NO_USER)
            .takeIf { it != LoginSettings.NO_USER },
        isStraight = readGlobalFlag(LoginSettings.STRAIGHT),
    )

    private fun readGlobalFlag(key: String): Boolean =
        Settings.Global.getInt(context.contentResolver, key, 0) != 0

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
        credentialFactories.getValue(kind)(userId, secret).use { credential ->
            val response = lockPatternUtils.checkCredential(credential, userId, null)
            CHECK_RULES.first { (matches, _) -> matches(response) }.second(response)
        }

    /** LineageOS's pattern options of [userId], as the lock screen reads them. */
    override fun readPatternLook(userId: Int): PatternLook = PatternLook(
        size = lockPatternUtils.getLockPatternSize(userId).toInt(),
        isLineVisible = lockPatternUtils.isVisiblePatternEnabled(userId),
        areDotsVisible = lockPatternUtils.isVisibleDotsEnabled(userId),
        showsError = lockPatternUtils.isShowErrorPath(userId),
    )

    /** As the lock screen: automatic confirmation needs the setting and a known PIN length. */
    override fun readAutoConfirmLength(userId: Int): Int? {
        val length = lockPatternUtils.getPinLength(userId)
        val isOn = lockPatternUtils.isAutoPinConfirmEnabled(userId) && length != LockPatternUtils.PIN_LENGTH_UNAVAILABLE &&
            lockPatternUtils.getCurrentFailedPasswordAttempts(userId) < AUTO_CONFIRM_MAX_FAILURES
        return length.takeIf { isOn }
    }

    /**
     * LineageOS's "scramble PIN layout" of [userId] (LineageSettings.System
     * LOCKSCREEN_PIN_SCRAMBLE_LAYOUT, 1 = on), read from the Lineage settings provider the way
     * LineageSettings.System.getIntForUser does, without linking the Lineage SDK.
     */
    override fun isPinPadScrambled(userId: Int): Boolean = try {
        val extras = Bundle().apply { putInt(LINEAGE_USER_KEY, userId) }
        context.contentResolver.call(LINEAGE_SETTINGS, LINEAGE_GET_SYSTEM, PIN_SCRAMBLE_LAYOUT, extras)
            ?.getString(Settings.NameValueTable.VALUE) == SCRAMBLED
    } catch (e: IllegalArgumentException) {
        false
    } catch (e: SecurityException) {
        false
    }

    /**
     * The credential of each kind entered on the login screen. A pattern is rebuilt from its
     * serialized dots with the user's grid size and checked as the lock screen checks it
     * (LockscreenCredential.createPattern with that size): a 4x4 pattern read as 3x3 never matches.
     */
    private val credentialFactories: Map<CredentialKind, (Int, CharSequence) -> LockscreenCredential> = mapOf(
        CredentialKind.PIN to { _, secret -> LockscreenCredential.createPin(secret) },
        CredentialKind.PASSWORD to { _, secret -> LockscreenCredential.createPassword(secret) },
        CredentialKind.PATTERN to { userId, secret ->
            val size = lockPatternUtils.getLockPatternSize(userId)
            val dots = secret.toString().toByteArray(Charsets.ISO_8859_1)
            LockscreenCredential.createPattern(LockPatternUtils.byteArrayToPattern(dots, size), size)
        },
    )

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
            LockPatternUtils.CREDENTIAL_TYPE_PATTERN to CredentialKind.PATTERN,
        )

        /** lineageos.providers.LineageSettings: its provider, call method and user key. */
        const val LINEAGE_SETTINGS = "lineagesettings"
        const val LINEAGE_GET_SYSTEM = "GET_system"
        const val LINEAGE_USER_KEY = "_user"
        const val PIN_SCRAMBLE_LAYOUT = "lockscreen_scramble_pin_layout"
        const val SCRAMBLED = "1"

        /** The lock screen's MIN_FAILED_PIN_ATTEMPTS. */
        const val AUTO_CONFIRM_MAX_FAILURES = 5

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
