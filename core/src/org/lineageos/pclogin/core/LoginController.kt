package org.lineageos.pclogin.core

/** Something the login screen is waiting for. */
sealed interface Busy {
    data class SigningIn(val userId: Int) : Busy

    /** The system checks the PIN or password typed for [userId]. */
    data class Checking(val userId: Int) : Busy

    data object Creating : Busy
}

/** Why the last action did not go through. */
enum class LoginMessage { SIGN_IN_FAILED, CREATE_FAILED }

/** Why the PIN or password typed in the sign in panel was refused. */
sealed interface SignInError {
    data object Wrong : SignInError

    /** Too many wrong tries: the next one is accepted after [seconds]. */
    data class Throttled(val seconds: Long) : SignInError
}

/** The sign in panel a card opens: a user's, or the guest's. */
sealed interface Panel {
    /**
     * [user] signs in with [credential]. [attempt] counts the refused tries, so the screen reacts to
     * each one, even when the error is the same.
     */
    data class Account(
        val user: LoginUser,
        val credential: CredentialKind,
        val error: SignInError? = null,
        val attempt: Int = 0,
        /** The user's pattern grid and options, for a pattern lock. */
        val pattern: PatternLook? = null,
        /** The PIN length that confirms by itself, for a PIN with automatic confirmation. */
        val autoConfirmLength: Int? = null,
        /** The number pad's digits in a new random order, as the user's lock screen shows them. */
        val isPadScrambled: Boolean = false,
        /** Opened by the "Go straight to the user" setting: Back says "Other users". */
        val isStraight: Boolean = false,
    ) : Panel

    data object Guest : Panel
}

/** Everything the login screen draws. */
data class LoginScreen(
    val users: List<LoginUser> = emptyList(),
    val podSize: PodSize = PodSize.LARGE,
    val newUser: Availability = Availability.HIDDEN,
    val guest: Availability = Availability.HIDDEN,
    val busy: Busy? = null,
    val message: LoginMessage? = null,
    /** Users whose session runs: their card says so, and shutting down asks first. */
    val runningIds: Set<Int> = emptySet(),
    val panel: Panel? = null,
)

/**
 * The login screen's flow: show the users, open a user's sign in panel, check the PIN or password
 * and sign the user in, or add a user or a guest and sign it in.
 *
 * Calls block on [directory]; run them off the main thread, one at a time. Every new screen goes to
 * [publish].
 */
class LoginController(
    private val directory: UserDirectory,
    private val names: NewUserNames,
    private val publish: (LoginScreen) -> Unit,
) {
    private var screen = LoginScreen()

    /** The reader's state when this visit to the login screen began; null before the first start. */
    private var isReaderOnAtVisitStart: Boolean? = null
    private var isLayoutChangedThisVisit = false
    private var isAway = false
    private var options = LoginOptions()

    /** Someone left the default user's panel for the cards: it stays closed until the next visit. */
    private var isStraightDismissed = false

    /** The screen came to the front: clean up old guests and show the users again. */
    fun start() {
        val users = directory.listUsers()
        LoginRoster.staleGuests(users, directory.currentUserId).forEach(directory::removeUser)
        val isFirst = isReaderOnAtVisitStart == null
        if (isFirst) beginVisit()
        isStraightDismissed = false
        show(read())
        openStraight(isSignInAllowed = isFirst)
    }

    /** The users changed: show them again, without stopping a sign in in progress. */
    fun refresh() {
        followVisit()
        val next = read()
        show(next.copy(busy = screen.busy, message = screen.message, panel = refreshPanel(next.users)))
        openStraight(isSignInAllowed = false)
    }

    /** A card was picked: its panel opens, with the PIN or password field the user needs. */
    fun select(userId: Int) {
        isStraightDismissed = true
        openPanel(userId, isStraight = false)
    }

    private fun openPanel(userId: Int, isStraight: Boolean) {
        if (screen.busy != null) return
        val user = screen.users.firstOrNull { it.id == userId } ?: return
        val credential = directory.readCredentialKind(userId)
        val panel = Panel.Account(
            user = user,
            credential = credential,
            pattern = directory.readPatternLook(userId).takeIf { credential == CredentialKind.PATTERN },
            autoConfirmLength = directory.readAutoConfirmLength(userId).takeIf { credential == CredentialKind.PIN },
            isPadScrambled = credential == CredentialKind.PIN && directory.isPinPadScrambled(userId),
            isStraight = isStraight,
        )
        show(screen.copy(panel = panel, message = null))
    }

    fun selectGuest() {
        if (screen.busy != null || screen.guest != Availability.SHOWN) return
        show(screen.copy(panel = Panel.Guest, message = null))
    }

    /** Back to the cards. */
    fun back() {
        if (screen.busy != null) return
        isStraightDismissed = true
        show(screen.copy(panel = null, message = null))
    }

    /** Signs [userId] in without a check here: no lock, or the user's lock screen asks for it. */
    fun choose(userId: Int) {
        if (screen.busy != null) return
        signIn(userId, isNew = false)
    }

    /** Checks [secret] for the open panel's user, then signs the user in. */
    fun submit(secret: CharSequence) {
        val panel = (screen.panel as? Panel.Account)?.takeIf { screen.busy == null } ?: return
        if (panel.credential !in TYPED_CREDENTIALS) return choose(panel.user.id)
        if (secret.isEmpty()) return
        show(screen.copy(busy = Busy.Checking(panel.user.id), message = null))
        val check = directory.checkCredential(panel.user.id, panel.credential, secret)
        val error = CHECK_ERRORS.getValue(check::class.java)(check) ?: return signIn(panel.user.id, isNew = false)
        val attempt = panel.attempt + 1
        // As the lock screen: after a few wrong PINs, the PIN no longer confirms by itself.
        val autoConfirm = panel.autoConfirmLength.takeIf { attempt < AUTO_CONFIRM_MAX_FAILURES }
        show(screen.copy(busy = null, panel = panel.copy(error = error, attempt = attempt, autoConfirmLength = autoConfirm)))
    }

    /** The login screen's keyboard layout changed: who signs in during this visit takes it. */
    fun noteKeyboardLayoutChanged() {
        isLayoutChangedThisVisit = true
    }

    fun addUser() {
        createAndSignIn(screen.newUser) { directory.createUser(names.user) }
    }

    fun startGuest() {
        createAndSignIn(screen.guest) { directory.createGuest(names.guest) }
    }

    private fun createAndSignIn(availability: Availability, create: () -> Int?) {
        if (screen.busy != null || availability != Availability.SHOWN) return
        show(screen.copy(busy = Busy.Creating, message = null))
        val userId = create() ?: return fail(LoginMessage.CREATE_FAILED)
        signIn(userId, isNew = true)
    }

    private fun signIn(userId: Int, isNew: Boolean) {
        show(screen.copy(busy = Busy.SigningIn(userId), message = null))
        if (shouldCarryReader(isNew)) directory.carryScreenReaderTo(userId)
        if (isNew || isLayoutChangedThisVisit) directory.carryKeyboardLayoutTo(userId)
        if (!directory.switchTo(userId)) fail(LoginMessage.SIGN_IN_FAILED)
    }

    /**
     * Someone who turned the reader on during this visit takes it with them, and so does a user or
     * guest created here while it talks. Everyone else keeps what their own settings say.
     */
    private fun shouldCarryReader(isNew: Boolean): Boolean =
        directory.isScreenReaderOn() && (isNew || isReaderOnAtVisitStart == false)

    /** A visit ends when a session takes the screen and begins when the login screen comes back. */
    private fun followVisit() {
        val isHere = directory.currentUserId == SYSTEM_USER_ID
        if (!isHere) isAway = true
        if (isHere && isAway) {
            isAway = false
            beginVisit()
        }
    }

    private fun beginVisit() {
        isReaderOnAtVisitStart = directory.isScreenReaderOn()
        isLayoutChangedThisVisit = false
    }

    /** The open panel, with its user as it is now; closed when that user is gone. */
    private fun refreshPanel(users: List<LoginUser>): Panel? {
        val panel = screen.panel as? Panel.Account ?: return screen.panel
        val user = users.firstOrNull { it.id == panel.user.id } ?: return null
        return panel.copy(user = user)
    }

    /**
     * "Go straight to the user": opens the default user's panel, and, on the first visit after
     * boot, signs in a user without a lock with no click. Later visits keep that panel, so a
     * sign out never signs the same user straight back in.
     */
    private fun openStraight(isSignInAllowed: Boolean) {
        if (isStraightDismissed || screen.busy != null || screen.panel != null) return
        if (directory.currentUserId != SYSTEM_USER_ID) return
        val userId = LoginRoster.straightUser(screen.users, options) ?: return
        openPanel(userId, isStraight = true)
        val panel = screen.panel as? Panel.Account ?: return
        if (isSignInAllowed && panel.credential !in TYPED_CREDENTIALS) choose(userId)
    }

    private fun fail(message: LoginMessage) {
        show(read().copy(message = message, panel = screen.panel))
    }

    private fun read(): LoginScreen {
        val users = LoginRoster.of(directory.listUsers())
        options = directory.readLoginOptions()
        val context = directory.readAdditionContext().copy(
            isGuestHidden = options.isGuestHidden,
            isAddUserHidden = options.isAddUserHidden,
        )
        return LoginScreen(
            users = users,
            podSize = PodSize.forCount(users.size),
            newUser = AdditionRules.forNewUser(context),
            guest = AdditionRules.forGuest(context),
            runningIds = users.filter { directory.isRunning(it.id) }.map { it.id }.toSet(),
        )
    }

    private fun show(next: LoginScreen) {
        screen = next
        publish(next)
    }
}

private const val SYSTEM_USER_ID = 0

/** The locks entered in the sign in panel; without a lock the panel only signs in. */
private val TYPED_CREDENTIALS = setOf(CredentialKind.PIN, CredentialKind.PASSWORD, CredentialKind.PATTERN)

/** Wrong PINs after which automatic confirmation stops (the lock screen's MIN_FAILED_PIN_ATTEMPTS). */
private const val AUTO_CONFIRM_MAX_FAILURES = 5

/** What the panel shows for each answer of the system; null signs the user in. */
private val CHECK_ERRORS: Map<Class<out CredentialCheck>, (CredentialCheck) -> SignInError?> = mapOf(
    CredentialCheck.Matched::class.java to { _ -> null },
    CredentialCheck.Wrong::class.java to { _ -> SignInError.Wrong },
    CredentialCheck.Throttled::class.java to { check -> SignInError.Throttled((check as CredentialCheck.Throttled).seconds) },
)
