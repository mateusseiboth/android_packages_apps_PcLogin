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

/** The field of a lock typed in the panel: its label, the line under the name, the keyboard and the error. */
private class TypedLock(
    @StringRes val label: Int,
    @StringRes val prompt: Int,
    @StringRes val wrong: Int,
    val keyboard: KeyboardType,
)

private val CREDENTIAL_FIELDS = mapOf(
    CredentialKind.PIN to TypedLock(R.string.pin, R.string.type_pin, R.string.wrong_pin, KeyboardType.NumberPassword),
    CredentialKind.PASSWORD to TypedLock(
        R.string.password, R.string.type_password, R.string.wrong_password, KeyboardType.Password,
    ),
)

/** The button of a panel without a field: no lock signs in, a pattern goes on to the lock screen. */
private val DIRECT_BUTTONS = mapOf(
    CredentialKind.NONE to R.string.sign_in,
    CredentialKind.OTHER to R.string.continue_sign_in,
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
    val field = CREDENTIAL_FIELDS[panel.credential]
    val status = stringResource(R.string.session_open).takeIf { panel.user.id in screen.runningIds }
    PanelHeader(
        name = panel.user.name ?: stringResource(R.string.unnamed_user),
        avatar = { Avatar(panel.user.id, 64.dp, avatars) },
        line = { PanelLine(status, field?.prompt ?: R.string.pattern_note.takeIf { panel.credential == CredentialKind.OTHER }) },
    )
    val isChecking = screen.busy is Busy.Checking || screen.busy is Busy.SigningIn
    field?.let { CredentialEntry(panel, it, isChecking, screen.message, actions, entry) }
        ?: DirectEntry(panel, isChecking, screen.message, actions, entry)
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
            Text(name, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/** The PIN or password field of the setup's lock page, with show and hide, Caps Lock and errors. */
@Composable
private fun CredentialEntry(
    panel: Panel.Account,
    field: TypedLock,
    isChecking: Boolean,
    message: LoginMessage?,
    actions: LoginActions,
    entry: FocusRequester,
) {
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
    val error = panel.error?.let { errorText(it, field, wait) }
    val note = error ?: message?.let { messageText(it) } ?: stringResource(R.string.caps_lock_on).takeIf { isCapsLockOn }
    OutlinedTextField(
        value = secret,
        onValueChange = { secret = it },
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(entry)
            .onPreviewKeyEvent {
                isCapsLockOn = it.nativeKeyEvent.isCapsLockOn
                false
            },
        enabled = !isLocked,
        label = { Text(stringResource(field.label)) },
        singleLine = true,
        shape = TILE_SHAPE,
        isError = error != null,
        visualTransformation = mapOf(true to VisualTransformation.None, false to PasswordVisualTransformation()).getValue(isShown),
        keyboardOptions = KeyboardOptions(keyboardType = field.keyboard, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        trailingIcon = { RevealButton(isShown) { isShown = !isShown } },
        supportingText = note?.let { { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) } },
    )
    LaunchedEffect(panel.user.id, isLocked) { runCatching { entry.requestFocus() } }
    PanelActions(
        confirm = R.string.sign_in,
        isWorking = isChecking,
        canConfirm = !isLocked && secret.isNotEmpty(),
        onBack = actions.onBack,
        onConfirm = submit,
    )
}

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
    )
}

@Composable
private fun PanelMessage(text: String?) {
    text ?: return
    Text(
        text,
        Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Assertive },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

/** Back (text) and the main action (filled), as the setup's Back and Next. */
@Composable
private fun PanelActions(
    @StringRes confirm: Int,
    isWorking: Boolean,
    canConfirm: Boolean,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
    confirmFocus: FocusRequester? = null,
) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onBack, enabled = !isWorking) { Text(stringResource(R.string.back)) }
        Button(onClick = onConfirm, enabled = canConfirm, modifier = confirmFocus?.let { Modifier.focusRequester(it) } ?: Modifier) {
            isWorking.takeIf { it }?.let {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(confirm))
        }
    }
    confirmFocus?.let { focus -> LaunchedEffect(Unit) { runCatching { focus.requestFocus() } } }
}

@Composable
private fun RevealButton(isShown: Boolean, onClick: () -> Unit) {
    val icon = mapOf(true to Icons.Rounded.VisibilityOff, false to Icons.Rounded.Visibility).getValue(isShown)
    val label = mapOf(true to R.string.hide_password, false to R.string.show_password).getValue(isShown)
    IconButton(onClick = onClick) { Icon(icon, contentDescription = stringResource(label)) }
}

/** Seconds left before the next try; counts down after a throttled answer. */
@Composable
private fun rememberThrottle(panel: Panel.Account): Int {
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

@Composable
private fun errorText(error: SignInError, field: TypedLock, wait: Int): String? {
    val texts: Map<Class<out SignInError>, @Composable () -> String?> = mapOf(
        SignInError.Wrong::class.java to { stringResource(field.wrong) },
        SignInError.Throttled::class.java to { stringResource(R.string.sign_in_throttled, wait).takeIf { wait > 0 } },
    )
    return texts.getValue(error.javaClass)()
}
