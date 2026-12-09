package org.lineageos.pclogin.core

/** Why the login screen will not remove a user. */
enum class RemovalBlock { RUNNING, LAST_ADMIN, PROTECTED, NO_APPROVER }

/** Why the last removal did not go through. */
sealed interface RemovalError {
    data object WrongCredential : RemovalError

    data class Throttled(val seconds: Long) : RemovalError

    data object Failed : RemovalError
}

/** An admin who can approve a removal, and how they prove it is them. */
data class Approver(val user: LoginUser, val credential: CredentialKind)

/**
 * The "Remove user" dialog of [user]. With a [block] it only says why the user stays; otherwise the
 * admin [approverId] approves with the PIN or password of [Approver.credential].
 */
data class RemovalDialog(
    val user: LoginUser,
    val block: RemovalBlock? = null,
    val approvers: List<Approver> = emptyList(),
    val approverId: Int? = null,
    val isWorking: Boolean = false,
    val error: RemovalError? = null,
) {
    val approver: Approver?
        get() = approvers.firstOrNull { it.user.id == approverId }
}

/** Whether the pods offer "Remove user", and the open dialog. */
data class RemovalScreen(val isOffered: Boolean = false, val dialog: RemovalDialog? = null)

/**
 * Removing a user from its pod. An admin other than that user approves with their PIN or password,
 * which the system checks; a running user or the last admin is never removed.
 *
 * Calls block on [directory] and [removal]; run them on the login screen's worker thread. Every new
 * state goes to [publish].
 */
class RemovalController(
    private val directory: UserDirectory,
    private val removal: UserRemoval,
    private val publish: (RemovalScreen) -> Unit,
) {
    private var screen = RemovalScreen()

    /** The users changed: offer removal again and close the dialog of a user that is gone. */
    fun refresh() {
        val isOffered = !removal.isRemovalRestricted()
        val dialog = screen.dialog?.takeIf { isOffered && findUser(it.user.id) != null }
        show(RemovalScreen(isOffered, dialog))
    }

    fun open(userId: Int) {
        if (!screen.isOffered || screen.dialog != null) return
        val user = findUser(userId) ?: return
        show(screen.copy(dialog = read(user)))
    }

    fun chooseApprover(userId: Int) {
        val dialog = screen.dialog?.takeUnless { it.isWorking } ?: return
        if (dialog.approvers.none { it.user.id == userId }) return
        show(screen.copy(dialog = dialog.copy(approverId = userId, error = null)))
    }

    fun dismiss() {
        if (screen.dialog?.isWorking == true) return
        close()
    }

    /** Checks the approver's [secret], then removes the user. */
    fun confirm(secret: CharSequence) {
        val dialog = screen.dialog?.takeUnless { it.isWorking || it.block != null } ?: return
        show(screen.copy(dialog = dialog.copy(isWorking = true, error = null)))
        // The users may have changed while the dialog was open: decide on what is there now.
        val current = findUser(dialog.user.id)?.let { read(it, dialog.approverId) } ?: return close()
        val approver = current.approver?.takeIf { current.block == null } ?: return show(screen.copy(dialog = current))
        val error = approve(approver, secret) ?: remove(current.user.id)
        show(screen.copy(dialog = error?.let { current.copy(error = it) }))
    }

    private fun approve(approver: Approver, secret: CharSequence): RemovalError? {
        if (approver.credential == CredentialKind.NONE) return null
        if (secret.isEmpty()) return RemovalError.WrongCredential
        return toError(removal.checkCredential(approver.user.id, approver.credential, secret))
    }

    private fun toError(check: CredentialCheck): RemovalError? = when (check) {
        CredentialCheck.Matched -> null
        CredentialCheck.Wrong -> RemovalError.WrongCredential
        is CredentialCheck.Throttled -> RemovalError.Throttled(check.seconds)
    }

    private fun remove(userId: Int): RemovalError? = RemovalError.Failed.takeUnless { removal.remove(userId) }

    private fun read(user: LoginUser, approverId: Int? = null): RemovalDialog {
        val users = LoginRoster.of(directory.listUsers())
        val otherAdmins = users.filter { it.isAdmin && it.id != user.id }
        val approvers = otherAdmins
            .map { Approver(it, removal.readCredentialKind(it.id)) }
            .filter { it.credential in APPROVING_CREDENTIALS }
        val facts = RemovalFacts(
            user = user,
            otherAdmins = otherAdmins,
            approvers = approvers,
            isRunning = user.id == directory.currentUserId || removal.isRunning(user.id),
            isRemovableBySystem = removal.isRemovableBySystem(user.id),
        )
        val chosen = approvers.firstOrNull { it.user.id == approverId } ?: approvers.firstOrNull()
        return RemovalDialog(
            user = user,
            block = BLOCK_RULES.firstOrNull { it.matches(facts) }?.block,
            approvers = approvers,
            approverId = chosen?.user?.id,
        )
    }

    private fun findUser(userId: Int): LoginUser? =
        LoginRoster.of(directory.listUsers()).firstOrNull { it.id == userId }

    private fun close() {
        show(screen.copy(dialog = null))
    }

    private fun show(next: RemovalScreen) {
        screen = next
        publish(next)
    }
}

/** Admins type a PIN or a password on the login screen; one without a lock approves by confirming. */
private val APPROVING_CREDENTIALS = setOf(CredentialKind.NONE, CredentialKind.PIN, CredentialKind.PASSWORD)

private class RemovalFacts(
    val user: LoginUser,
    val otherAdmins: List<LoginUser>,
    val approvers: List<Approver>,
    val isRunning: Boolean,
    val isRemovableBySystem: Boolean,
)

private class BlockRule(val matches: (RemovalFacts) -> Boolean, val block: RemovalBlock)

/** First match wins. */
private val BLOCK_RULES = listOf(
    BlockRule({ it.isRunning }, RemovalBlock.RUNNING),
    BlockRule({ it.user.isAdmin && it.otherAdmins.isEmpty() }, RemovalBlock.LAST_ADMIN),
    BlockRule({ !it.isRemovableBySystem }, RemovalBlock.PROTECTED),
    BlockRule({ it.approvers.isEmpty() }, RemovalBlock.NO_APPROVER),
)
