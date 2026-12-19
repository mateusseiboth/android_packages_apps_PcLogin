package org.lineageos.pclogin.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.lineageos.pclogin.R
import org.lineageos.pclogin.core.Approver
import org.lineageos.pclogin.core.CredentialKind
import org.lineageos.pclogin.core.LoginUser
import org.lineageos.pclogin.core.RemovalBlock
import org.lineageos.pclogin.core.RemovalDialog
import org.lineageos.pclogin.core.RemovalError

/** What "Remove user" and its dialog do. */
class RemovalActions(
    val onOpen: (Int) -> Unit,
    val onChooseApprover: (Int) -> Unit,
    val onConfirm: (String) -> Unit,
    val onDismiss: () -> Unit,
)

private val BLOCK_MESSAGES = mapOf(
    RemovalBlock.RUNNING to R.string.remove_blocked_running,
    RemovalBlock.LAST_ADMIN to R.string.remove_blocked_last_admin,
    RemovalBlock.PROTECTED to R.string.remove_blocked_protected,
    RemovalBlock.NO_APPROVER to R.string.remove_blocked_no_approver,
)

/** The field where an admin types what unlocks their account. */
private class CredentialField(@StringRes val label: Int, val keyboard: KeyboardType)

private val CREDENTIAL_FIELDS = mapOf(
    CredentialKind.PIN to CredentialField(R.string.admin_pin, KeyboardType.NumberPassword),
    CredentialKind.PASSWORD to CredentialField(R.string.admin_password, KeyboardType.Password),
)

/** Asks an admin to approve removing a user, or says why the user cannot be removed. */
@Composable
fun RemoveUserDialog(dialog: RemovalDialog, actions: RemovalActions) {
    val name = displayName(dialog.user)
    val block = dialog.block ?: return ConfirmRemovalDialog(dialog, name, actions)
    val title = stringResource(R.string.remove_user_blocked_title, name)
    AlertDialog(
        onDismissRequest = actions.onDismiss,
        modifier = Modifier.semantics { paneTitle = title },
        shape = PANEL_SHAPE,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { DialogTitle(title) },
        text = { Text(stringResource(BLOCK_MESSAGES.getValue(block))) },
        confirmButton = {
            TextButton(onClick = actions.onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
private fun ConfirmRemovalDialog(dialog: RemovalDialog, name: String, actions: RemovalActions) {
    val secret = rememberTextFieldState()
    val approver = dialog.approver
    val field = approver?.let { CREDENTIAL_FIELDS[it.credential] }
    val canConfirm = !dialog.isWorking && (field == null || secret.text.isNotEmpty())
    val confirm = confirm@{
        if (!canConfirm) return@confirm
        actions.onConfirm(secret.text.toString())
        secret.clearText()
    }
    val title = stringResource(R.string.remove_user_title, name)
    AlertDialog(
        onDismissRequest = actions.onDismiss,
        modifier = Modifier.semantics { paneTitle = title },
        shape = PANEL_SHAPE,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { DialogTitle(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.remove_user_warning))
                ApproverChoice(dialog, actions.onChooseApprover)
                approver?.let { CredentialInput(it, field, dialog, secret, confirm) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = confirm,
                enabled = canConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(R.string.remove))
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onDismiss, enabled = !dialog.isWorking) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

/** The dialog's title, said when the dialog opens and reached by heading navigation. */
@Composable
private fun DialogTitle(text: String) {
    Text(text, Modifier.semantics { heading() })
}

/** The admins who can approve, when there is more than one to choose from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApproverChoice(dialog: RemovalDialog, onChoose: (Int) -> Unit) {
    if (dialog.approvers.size < 2) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.approving_admin), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            dialog.approvers.forEach { approver ->
                FilterChip(
                    selected = approver.user.id == dialog.approverId,
                    onClick = { onChoose(approver.user.id) },
                    label = { Text(displayName(approver.user)) },
                    enabled = !dialog.isWorking,
                )
            }
        }
    }
}

/** The admin's PIN or password; an admin without one approves by confirming. */
@Composable
private fun CredentialInput(
    approver: Approver,
    field: CredentialField?,
    dialog: RemovalDialog,
    secret: TextFieldState,
    onConfirm: () -> Unit,
) {
    val error = dialog.error
    if (field == null) {
        error?.let { Text(errorText(it), Modifier.liveNote(), color = MaterialTheme.colorScheme.error) }
        return
    }
    val focus = remember { FocusRequester() }
    OutlinedSecureTextField(
        state = secret,
        shape = TILE_SHAPE,
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        enabled = !dialog.isWorking,
        label = { Text(stringResource(field.label, displayName(approver.user))) },
        supportingText = { error?.let { Text(errorText(it), Modifier.liveNote()) } },
        isError = error != null,
        keyboardOptions = KeyboardOptions(keyboardType = field.keyboard, imeAction = ImeAction.Done),
        onKeyboardAction = { onConfirm() },
    )
    LaunchedEffect(approver.user.id) { secret.clearText() }
    LaunchedEffect(approver.user.id, dialog.isWorking) { focus.requestFocus() }
}

@Composable
private fun errorText(error: RemovalError): String = when (error) {
    RemovalError.WrongCredential -> stringResource(R.string.remove_wrong_credential)
    is RemovalError.Throttled -> stringResource(R.string.remove_throttled, error.seconds)
    RemovalError.Failed -> stringResource(R.string.remove_failed)
}

@Composable
private fun displayName(user: LoginUser): String = user.name ?: stringResource(R.string.unnamed_user)
