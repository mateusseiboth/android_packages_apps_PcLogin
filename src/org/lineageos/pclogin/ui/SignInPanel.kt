package org.lineageos.pclogin.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.lineageos.pclogin.R
import org.lineageos.pclogin.UserAvatars
import org.lineageos.pclogin.core.Busy
import org.lineageos.pclogin.core.CredentialKind
import org.lineageos.pclogin.core.LoginMessage
import org.lineageos.pclogin.core.LoginScreen
import org.lineageos.pclogin.core.Panel
import org.lineageos.pclogin.core.SignInError

/** Width of the sign in panel. */
val PANEL_WIDTH = 400.dp

/** The line under the name: what to enter, for each lock entered in the panel. */
private val PROMPTS = mapOf(
    CredentialKind.PIN to R.string.type_pin,
    CredentialKind.PASSWORD to R.string.type_password,
    CredentialKind.PATTERN to R.string.draw_pattern,
)

/** How each lock is entered: the lock screen's PIN and pattern, the setup's password field. */
private val ENTRIES: Map<CredentialKind, @Composable (LockEntry) -> Unit> = mapOf(
    CredentialKind.PIN to { PinEntry(it) },
    CredentialKind.PATTERN to { PatternEntry(it) },
    CredentialKind.PASSWORD to { PasswordEntry(it) },
)

/** The button of a panel without an entry: no lock signs in, an unknown lock goes on to the lock screen. */
private val DIRECT_BUTTONS = mapOf(
    CredentialKind.NONE to R.string.sign_in,
    CredentialKind.OTHER to R.string.continue_sign_in,
)

/** What every lock entry needs from the panel. */
class LockEntry(
    val panel: Panel.Account,
    val name: String,
    val isChecking: Boolean,
    val message: LoginMessage?,
    val actions: LoginActions,
    val focus: FocusRequester,
)

private val MESSAGES = mapOf(
    LoginMessage.SIGN_IN_FAILED to R.string.sign_in_failed,
    LoginMessage.CREATE_FAILED to R.string.create_failed,
)

@Composable
fun messageText(message: LoginMessage): String = stringResource(MESSAGES.getValue(message))

/** What the panel shows for each kind of panel. */
@Composable
fun PanelBody(panel: Panel, screen: LoginScreen, avatars: UserAvatars, actions: LoginActions, entry: FocusRequester) {
    val content: Map<Class<out Panel>, @Composable () -> Unit> = mapOf(
        Panel.Account::class.java to { AccountBody(panel as Panel.Account, screen, avatars, actions, entry) },
        Panel.Guest::class.java to { GuestBody(screen, actions, entry) },
    )
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp)) {
        content.getValue(panel.javaClass)()
    }
}

@Composable
private fun AccountBody(panel: Panel.Account, screen: LoginScreen, avatars: UserAvatars, actions: LoginActions, entry: FocusRequester) {
    val status = stringResource(R.string.session_open).takeIf { panel.user.id in screen.runningIds }
    val name = panel.user.name ?: stringResource(R.string.unnamed_user)
    PanelHeader(
        name = name,
        avatar = { Avatar(panel.user.id, 64.dp, avatars) },
        line = { PanelLine(status, PROMPTS[panel.credential]) },
    )
    val isChecking = screen.busy is Busy.Checking || screen.busy is Busy.SigningIn
    val lock = LockEntry(panel, name, isChecking, screen.message, actions, entry)
    ENTRIES[panel.credential]?.let { it(lock) } ?: DirectEntry(panel, isChecking, screen.message, actions, entry)
}

@Composable
private fun GuestBody(screen: LoginScreen, actions: LoginActions, entry: FocusRequester) {
    PanelHeader(
        name = stringResource(R.string.guest_name),
        avatar = { IconAvatar(Icons.Rounded.PersonOutline, 64.dp) },
        line = { Text(stringResource(R.string.temporary_session), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) },
    )
    Text(
        stringResource(R.string.guest_note),
        Modifier.padding(bottom = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    PanelMessage(screen.message?.let { messageText(it) })
    PanelActions(
        confirm = R.string.sign_in_as_guest,
        isWorking = screen.busy != null,
        canConfirm = screen.busy == null,
        onBack = actions.onBack,
        onConfirm = actions.onStartGuest,
        confirmFocus = entry,
    )
}

/** Picture, name and the line under it. */
@Composable
private fun PanelHeader(name: String, avatar: @Composable () -> Unit, line: @Composable () -> Unit) {
    Row(Modifier.padding(bottom = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        avatar()
        Column {
            Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            line()
        }
    }
}

/** "Session open" with its dot, else what to type. */
@Composable
private fun PanelLine(status: String?, @StringRes prompt: Int?) {
    status?.let { return SessionStatus(it) }
    prompt ?: return
    Text(stringResource(prompt), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The password field of the setup's lock page, with show and hide, Caps Lock and errors. */
@Composable
private fun PasswordEntry(lock: LockEntry) {
    val panel = lock.panel
    val isChecking = lock.isChecking
    val message = lock.message
    val actions = lock.actions
    val entry = lock.focus
    var secret by remember(panel.user.id) { mutableStateOf("") }
    var isShown by remember(panel.user.id) { mutableStateOf(false) }
    var isCapsLockOn by remember { mutableStateOf(false) }
    val wait = rememberThrottle(panel)
    val isLocked = isChecking || wait > 0
    val submit = submit@{
        if (isLocked || secret.isEmpty()) return@submit
        actions.onSubmit(secret)
        secret = ""
    }
    LaunchedEffect(panel.attempt) { secret = "" }
    val error = panel.error?.let { errorText(it, R.string.wrong_password, wait) }
    val note = error ?: message?.let { messageText(it) } ?: stringResource(R.string.caps_lock_on).takeIf { isCapsLockOn }
    val isNoteLive = !isCountdownTick(panel, wait)
    val description = stringResource(R.string.password_of, lock.name)
    OutlinedTextField(
        value = secret,
        onValueChange = { secret = it },
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(entry)
            .semantics { contentDescription = description }
            .onPreviewKeyEvent {
                isCapsLockOn = it.nativeKeyEvent.isCapsLockOn
                false
            },
        enabled = !isLocked,
        label = { Text(stringResource(R.string.password)) },
        singleLine = true,
        shape = TILE_SHAPE,
        isError = error != null,
        visualTransformation = mapOf(true to VisualTransformation.None, false to PasswordVisualTransformation()).getValue(isShown),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        trailingIcon = { RevealButton(isShown) { isShown = !isShown } },
        supportingText = note?.let { { Text(it, Modifier.liveNote(isNoteLive)) } },
    )
    LaunchedEffect(panel.user.id, isLocked) { runCatching { entry.requestFocus() } }
    PanelActions(
        confirm = R.string.sign_in,
        isWorking = isChecking,
        canConfirm = !isLocked && secret.isNotEmpty(),
        onBack = actions.onBack,
        onConfirm = submit,
        back = backLabel(panel),
    )
}

/** Back, or "Other users" when the screen opened this panel by itself. */
@StringRes
fun backLabel(panel: Panel.Account): Int = mapOf(true to R.string.other_users, false to R.string.back).getValue(panel.isStraight)

/** Signing in without a field here: the button goes straight to the switch. */
@Composable
private fun DirectEntry(panel: Panel.Account, isWorking: Boolean, message: LoginMessage?, actions: LoginActions, entry: FocusRequester) {
    PanelMessage(message?.let { messageText(it) })
    PanelActions(
        confirm = DIRECT_BUTTONS.getValue(panel.credential),
        isWorking = isWorking,
        canConfirm = !isWorking,
        onBack = actions.onBack,
        onConfirm = { actions.onChoose(panel.user.id) },
        confirmFocus = entry,
        back = backLabel(panel),
    )
}

/** The panel's error, said by the screen reader as it appears unless [isLive] is false. */
@Composable
fun PanelMessage(text: String?, isLive: Boolean = true) {
    text ?: return
    Text(
        text,
        Modifier.padding(bottom = 8.dp).liveNote(isLive),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

/** A note the screen reader says when it appears or changes, without cutting off what it is saying. */
fun Modifier.liveNote(isLive: Boolean = true): Modifier = semantics { if (isLive) liveRegion = LiveRegionMode.Polite }

/**
 * The wait after too many tries is counting down. Its message was said when it appeared; the
 * seconds that follow are shown but not read out, one each second.
 */
fun isCountdownTick(panel: Panel.Account, wait: Int): Boolean =
    (panel.error as? SignInError.Throttled)?.let { wait in 1 until it.seconds.toInt() } == true

/** Back (text) and the main action (filled), as the setup's Back and Next. */
@Composable
fun PanelActions(
    @StringRes confirm: Int?,
    isWorking: Boolean,
    canConfirm: Boolean,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
    confirmFocus: FocusRequester? = null,
    @StringRes back: Int = R.string.back,
    backFocus: FocusRequester? = null,
) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onBack, enabled = !isWorking, modifier = backFocus?.let { Modifier.focusRequester(it) } ?: Modifier) {
            Text(stringResource(back))
        }
        confirm ?: return@Row
        Button(onClick = onConfirm, enabled = canConfirm, modifier = confirmFocus?.let { Modifier.focusRequester(it) } ?: Modifier) {
            isWorking.takeIf { it }?.let {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(confirm))
        }
    }
    (confirmFocus ?: backFocus)?.let { focus -> LaunchedEffect(Unit) { runCatching { focus.requestFocus() } } }
}

@Composable
private fun RevealButton(isShown: Boolean, onClick: () -> Unit) {
    val icon = mapOf(true to Icons.Rounded.VisibilityOff, false to Icons.Rounded.Visibility).getValue(isShown)
    val label = mapOf(true to R.string.hide_password, false to R.string.show_password).getValue(isShown)
    IconButton(onClick = onClick) { Icon(icon, contentDescription = stringResource(label)) }
}

/** Seconds left before the next try; counts down after a throttled answer. */
@Composable
fun rememberThrottle(panel: Panel.Account): Int {
    var left by remember(panel.user.id) { mutableIntStateOf(0) }
    LaunchedEffect(panel.attempt) {
        left = (panel.error as? SignInError.Throttled)?.seconds?.toInt() ?: 0
        while (left > 0) {
            delay(1_000)
            left -= 1
        }
    }
    return left
}

/** The panel's error: [wrong] for a refused PIN, password or pattern, or the wait after too many tries. */
@Composable
fun errorText(error: SignInError, @StringRes wrong: Int, wait: Int): String? {
    val texts: Map<Class<out SignInError>, @Composable () -> String?> = mapOf(
        SignInError.Wrong::class.java to { stringResource(wrong) },
        SignInError.Throttled::class.java to { stringResource(R.string.sign_in_throttled, wait).takeIf { wait > 0 } },
    )
    return texts.getValue(error.javaClass)()
}
