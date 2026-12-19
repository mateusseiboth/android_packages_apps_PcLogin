package org.lineageos.pclogin.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.lineageos.pclogin.R
import org.lineageos.pclogin.UserAvatars
import org.lineageos.pclogin.core.Availability
import org.lineageos.pclogin.core.Busy
import org.lineageos.pclogin.core.LoginScreen
import org.lineageos.pclogin.core.LoginUser

/** Which card a panel came from: a user's, the guest's or Add's. */
sealed interface CardKey {
    data class User(val id: Int) : CardKey

    data object Guest : CardKey

    data object Add : CardKey
}

/** Where each card sits on the screen, and the card the panel hides while it is open. */
class CardPlaces {
    val bounds = mutableMapOf<CardKey, Rect>()
    val focus = mutableMapOf<CardKey, FocusRequester>()

    fun requester(key: CardKey): FocusRequester = focus.getOrPut(key) { FocusRequester() }
}

val CARD_WIDTH = 192.dp
val CARD_HEIGHT = 216.dp
private val CARD_GAP = 16.dp
private val AVATAR = 88.dp

/** Users of one row; five or more users wrap to a second row. */
private const val CARDS_PER_ROW = 5

private const val DISABLED_ALPHA = 0.38f

/**
 * The accounts as cards: the users, oldest first, then the guest and Add (outlined, dashed) when
 * the device offers them. [hidden] is the card the sign in panel came from.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountCards(
    screen: LoginScreen,
    isRemovalOffered: Boolean,
    avatars: UserAvatars,
    actions: LoginActions,
    places: CardPlaces,
    hidden: CardKey?,
    modifier: Modifier = Modifier,
) {
    // Cards wait while the system works and while a panel covers the screen.
    val isBusy = screen.busy != null || screen.panel != null
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(CARD_GAP, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(CARD_GAP),
        maxItemsInEachRow = CARDS_PER_ROW,
    ) {
        screen.users.forEach { user ->
            val key = CardKey.User(user.id)
            UserCard(
                user = user,
                isRunning = user.id in screen.runningIds,
                isBusy = isBusy,
                avatars = avatars,
                onSelect = { actions.onSelect(user.id) },
                onRemove = { actions.removal.onOpen(user.id) }.takeIf { isRemovalOffered },
                modifier = Modifier.place(key, places, hidden),
            )
        }
        OutlinedCard(
            availability = screen.guest,
            isBusy = isBusy,
            icon = Icons.Rounded.PersonOutline,
            title = stringResource(R.string.guest_name),
            description = stringResource(R.string.use_as_guest),
            isWorking = false,
            onClick = actions.onSelectGuest,
            modifier = Modifier.place(CardKey.Guest, places, hidden),
        )
        OutlinedCard(
            availability = screen.newUser,
            isBusy = isBusy,
            icon = Icons.Rounded.Add,
            title = stringResource(R.string.add_short),
            description = stringResource(R.string.add_user),
            isWorking = screen.busy == Busy.Creating && screen.panel == null,
            onClick = actions.onAddUser,
            modifier = Modifier.place(CardKey.Add, places, hidden),
        )
    }
}

/** Records where the card is, gives it its focus requester, and hides it under the panel. */
private fun Modifier.place(key: CardKey, places: CardPlaces, hidden: CardKey?): Modifier = this
    .onGloballyPositioned { places.bounds[key] = it.boundsInRoot() }
    .focusRequester(places.requester(key))
    .graphicsLayer { alpha = mapOf(true to 0f, false to 1f).getValue(key == hidden) }

/** The look of a card while hovered: lifted a little, as the mockup's cards and the taskbar's tiles. */
private val HOVER_LIFT = mapOf(true to -2f, false to 0f)

@Composable
private fun UserCard(
    user: LoginUser,
    isRunning: Boolean,
    isBusy: Boolean,
    avatars: UserAvatars,
    onSelect: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier,
) {
    val name = user.name ?: stringResource(R.string.unnamed_user)
    val description = stringResource(R.string.sign_in_as, name)
    val optionsLabel = stringResource(R.string.user_options, name)
    val removeLabel = stringResource(R.string.remove_user)
    val status = stringResource(R.string.session_open).takeIf { isRunning }
    val interactions = remember { MutableInteractionSource() }
    val isHovered by interactions.collectIsHoveredAsState()
    val isFocused by interactions.collectIsFocusedAsState()
    var isMenuOpen by remember { mutableStateOf(false) }
    val openMenu = remember { { isMenuOpen = true } }.takeIf { onRemove != null && !isBusy }
    val density = LocalDensity.current

    Box(modifier.hoverable(interactions)) {
        Column(
            Modifier
                .graphicsLayer { translationY = with(density) { HOVER_LIFT.getValue(isHovered && !isBusy).dp.toPx() } }
                .width(CARD_WIDTH)
                .heightIn(min = CARD_HEIGHT)
                .glass(24.dp, GlassTone.BAR)
                .focusRing(interactions, CARD_SHAPE)
                .onSecondaryClick(openMenu)
                .onMenuKey(openMenu)
                .pointerHoverIcon(PointerIcon.Hand)
                .combinedClickable(
                    interactionSource = interactions,
                    enabled = !isBusy,
                    role = Role.Button,
                    onLongClickLabel = optionsLabel.takeIf { openMenu != null },
                    onLongClick = openMenu,
                    onClick = onSelect,
                )
                .semantics {
                    contentDescription = description
                    status?.let { stateDescription = it }
                    onRemove?.let { customActions = listOf(CustomAccessibilityAction(removeLabel) { it(); true }) }
                }
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.height(8.dp))
            Avatar(user.id, AVATAR, avatars)
            Spacer(Modifier.height(12.dp))
            CardTitle(name)
            SessionStatus(status)
        }
        onRemove?.let { remove ->
            CardMenu(
                label = optionsLabel,
                isShown = isHovered || isFocused || isMenuOpen,
                isOpen = isMenuOpen,
                onOpen = openMenu,
                onClose = { isMenuOpen = false },
                onRemove = remove,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
            )
        }
    }
}

@Composable
private fun CardTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium),
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** "Session open" with its green dot; an empty line keeps the cards the same height. */
@Composable
fun SessionStatus(status: String?, modifier: Modifier = Modifier) {
    Row(
        modifier.heightIn(min = 20.dp).padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        status ?: return@Row
        Box(Modifier.size(8.dp).background(SESSION_OPEN, CircleShape))
        Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Guest and Add: outlined with a dashed edge, an icon in place of a picture. */
@Composable
private fun OutlinedCard(
    availability: Availability,
    isBusy: Boolean,
    icon: ImageVector,
    title: String,
    description: String,
    isWorking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    if (availability == Availability.HIDDEN) return
    val isEnabled = availability == Availability.SHOWN && !isBusy
    val interactions = remember { MutableInteractionSource() }
    Column(
        modifier
            .width(CARD_WIDTH)
            .heightIn(min = CARD_HEIGHT)
            .alpha(mapOf(true to 1f, false to DISABLED_ALPHA).getValue(availability == Availability.SHOWN))
            .glass(24.dp, GlassTone.OUTLINED, isDashed = true)
            .focusRing(interactions, CARD_SHAPE)
            .pointerHoverIcon(PointerIcon.Hand)
            .combinedClickable(interactionSource = interactions, enabled = isEnabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
                if (availability == Availability.DISABLED) disabled()
            }
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(Modifier.height(8.dp))
        Box(contentAlignment = Alignment.Center) {
            IconAvatar(icon, AVATAR)
            if (isWorking) CircularProgressIndicator(Modifier.size(AVATAR / 3), strokeWidth = 3.dp)
        }
        Spacer(Modifier.height(12.dp))
        CardTitle(title)
        SessionStatus(null)
    }
}

/** The card's menu button (shown on hover and focus) and its menu, in the style of Files' menus. */
@Composable
private fun CardMenu(
    label: String,
    isShown: Boolean,
    isOpen: Boolean,
    onOpen: (() -> Unit)?,
    onClose: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
) {
    // The button shows while it has the keyboard focus itself too: Tab moves on from the card to it.
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    Box(modifier.alpha(mapOf(true to 1f, false to 0f).getValue((isShown || isFocused) && onOpen != null))) {
        IconButton(onClick = { onOpen?.invoke() }, enabled = onOpen != null, interactionSource = interactions) {
            Icon(Icons.Rounded.MoreVert, contentDescription = label)
        }
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = onClose,
            shape = MENU_SHAPE,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove_user)) },
                leadingIcon = { Icon(Icons.Rounded.PersonRemove, contentDescription = null) },
                onClick = {
                    onClose()
                    onRemove()
                },
            )
        }
    }
}

/**
 * A right click opens the menu. It is taken before the card's click sees it, or the click would
 * open the panel: on Android a click answers any mouse button.
 */
private fun Modifier.onSecondaryClick(onClick: (() -> Unit)?): Modifier {
    val action = onClick ?: return this
    return pointerInput(action) {
        awaitEachGesture {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (!event.isSecondaryDown()) return@awaitEachGesture
            event.changes.forEach { it.consume() }
            action()
        }
    }
}

private fun PointerEvent.isSecondaryDown(): Boolean = buttons.isSecondaryPressed && changes.all { it.changedToDown() }

/** The Menu key and Shift+F10 open the card's menu, as a right click does. */
private fun Modifier.onMenuKey(onOpen: (() -> Unit)?): Modifier {
    val action = onOpen ?: return this
    return onKeyEvent { event ->
        val isMenuKey = event.key == Key.Menu || (event.key == Key.F10 && event.isShiftPressed)
        (event.type == KeyEventType.KeyUp && isMenuKey).also { if (it) action() }
    }
}
