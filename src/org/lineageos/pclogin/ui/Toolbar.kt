package org.lineageos.pclogin.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.lineageos.pclogin.KeyboardState
import org.lineageos.pclogin.LayoutChoice
import org.lineageos.pclogin.R
import org.lineageos.pclogin.Toggle
import org.lineageos.pclogin.core.LoginScreen
import org.lineageos.pclogin.core.LoginUser
import org.lineageos.pclogin.core.PowerAction
import org.lineageos.pclogin.core.PowerRules
import kotlin.math.roundToInt

/** The toolbar's menus. */
enum class MenuKind { KEYBOARD, ACCESSIBILITY, POWER }

/** Where the toolbar's buttons are, so their menus open above them, and their keyboard focus. */
class ToolbarPlaces {
    val anchors = mutableMapOf<MenuKind, Rect>()
    val focus = mutableMapOf<MenuKind, FocusRequester>()

    fun requester(kind: MenuKind): FocusRequester = focus.getOrPut(kind) { FocusRequester() }
}

/**
 * The floating toolbar at the bottom: the keyboard layout chip, then accessibility and power, on
 * the taskbar's glass.
 */
@Composable
fun LoginToolbar(
    keyboard: KeyboardState,
    places: ToolbarPlaces,
    onOpen: (MenuKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.glass(32.dp, GlassTone.BAR).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        keyboard.takeIf { it.all.isNotEmpty() || it.languages.isNotEmpty() }?.let {
            KeyboardChip(it.current, Modifier.anchor(MenuKind.KEYBOARD, places)) { onOpen(MenuKind.KEYBOARD) }
            Box(Modifier.padding(horizontal = 4.dp).size(width = 1.dp, height = 24.dp).background(MaterialTheme.colorScheme.outlineVariant))
        }
        ToolbarButton(Icons.Rounded.AccessibilityNew, R.string.accessibility, Modifier.anchor(MenuKind.ACCESSIBILITY, places)) {
            onOpen(MenuKind.ACCESSIBILITY)
        }
        ToolbarButton(Icons.Rounded.PowerSettingsNew, R.string.power, Modifier.anchor(MenuKind.POWER, places)) {
            onOpen(MenuKind.POWER)
        }
    }
}

private fun Modifier.anchor(kind: MenuKind, places: ToolbarPlaces): Modifier =
    onGloballyPositioned { places.anchors[kind] = it.boundsInRoot() }.focusRequester(places.requester(kind))

/** The current layout's short code on a tonal pill, as the setup's chips; the icon alone before one is set. */
@Composable
private fun KeyboardChip(current: LayoutChoice?, modifier: Modifier, onClick: () -> Unit) {
    val description = current?.let { stringResource(R.string.keyboard_layout_current, it.label) }
        ?: stringResource(R.string.keyboard_layout)
    val interactions = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .heightIn(min = 40.dp)
            .focusRing(interactions, PILL_SHAPE)
            .background(colors.secondaryContainer.copy(alpha = 0.75f), PILL_SHAPE)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interactions, indication = ripple(), role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(18.dp))
        current?.let { Text(it.code, style = MaterialTheme.typography.labelLarge, color = colors.onSecondaryContainer) }
    }
}

@Composable
private fun ToolbarButton(icon: ImageVector, @StringRes label: Int, modifier: Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp).pointerHoverIcon(PointerIcon.Hand)) {
        Icon(icon, contentDescription = stringResource(label), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What the menus change, in the view model. */
class MenuActions(
    val onChooseLayout: (String) -> Unit,
    val onChooseLanguage: (Int) -> Unit,
    val onFlip: (Toggle) -> Unit,
    val onAccessibilitySettings: () -> Unit,
    val onPower: (PowerAction) -> Unit,
)

/**
 * The open menu, on glass above its toolbar button, inside the window so it is frosted like the
 * rest. A click outside or Esc closes it.
 */
@Composable
fun ToolbarMenu(
    kind: MenuKind,
    places: ToolbarPlaces,
    screen: LoginScreen,
    keyboard: KeyboardState,
    toggles: Map<Toggle, Boolean>,
    actions: MenuActions,
    onClose: () -> Unit,
) {
    val anchor = places.anchors[kind] ?: return
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    val menuTitle = stringResource(MENU_TITLES.getValue(kind))
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } })
    Layout(
        content = {
            Column(
                Modifier
                    .widthIn(min = 260.dp, max = 360.dp)
                    .glass(16.dp, GlassTone.PANEL)
                    .padding(vertical = 8.dp)
                    .semantics { paneTitle = menuTitle },
            ) {
                MENUS.getValue(kind)(screen, keyboard, toggles, actions, onClose)
            }
        },
    ) { measurables, constraints ->
        val menu = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = anchor.left.roundToInt().coerceIn(gap, (constraints.maxWidth - menu.width - gap).coerceAtLeast(gap))
            val y = (anchor.top.roundToInt() - menu.height - gap).coerceAtLeast(gap)
            // Anchors are window coordinates, the same in both directions: no mirroring here.
            menu.place(x, y)
        }
    }
}

private val MENU_TITLES = mapOf(
    MenuKind.KEYBOARD to R.string.keyboard_layout,
    MenuKind.ACCESSIBILITY to R.string.accessibility,
    MenuKind.POWER to R.string.power,
)

private typealias MenuContent =
    @Composable (LoginScreen, KeyboardState, Map<Toggle, Boolean>, MenuActions, () -> Unit) -> Unit

private val MENUS: Map<MenuKind, MenuContent> = mapOf(
    MenuKind.KEYBOARD to { _, keyboard, _, actions, close -> KeyboardMenu(keyboard, actions, close) },
    MenuKind.ACCESSIBILITY to { _, _, toggles, actions, close -> AccessibilityMenu(toggles, actions, close) },
    MenuKind.POWER to { screen, _, _, actions, close -> PowerMenu(screen, actions, close) },
)

@Composable
private fun KeyboardMenu(keyboard: KeyboardState, actions: MenuActions, onClose: () -> Unit) {
    var isAll by remember { mutableStateOf(false) }
    val layouts = mapOf(true to keyboard.all, false to keyboard.suggested).getValue(isAll)
    MenuHeader(R.string.keyboard_layout)
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
        layouts.forEachIndexed { index, layout ->
            RadioRow(layout.label, layout.code, layout == keyboard.current, Modifier.firstFocus(index == 0)) {
                actions.onChooseLayout(layout.descriptor)
                onClose()
            }
        }
    }
    (keyboard.all.size > keyboard.suggested.size && !isAll).takeIf { it }?.let {
        MenuDivider()
        MenuRow(Icons.Rounded.Keyboard, stringResource(R.string.more_layouts)) { isAll = true }
    }
    keyboard.languages.takeIf { it.isNotEmpty() }?.let { languages ->
        MenuDivider()
        MenuHeader(R.string.keyboard_language)
        languages.forEach { language ->
            RadioRow(language.label, null, language.hashCode == keyboard.currentLanguage) {
                actions.onChooseLanguage(language.hashCode)
                onClose()
            }
        }
    }
}

private class ToggleRow(val icon: ImageVector, @StringRes val label: Int)

private val TOGGLE_ROWS = mapOf(
    Toggle.SCREEN_READER to ToggleRow(Icons.Rounded.RecordVoiceOver, R.string.screen_reader),
    Toggle.ON_SCREEN_KEYBOARD to ToggleRow(Icons.Rounded.Keyboard, R.string.on_screen_keyboard),
    Toggle.MAGNIFIER to ToggleRow(Icons.Rounded.ZoomIn, R.string.magnifier),
    Toggle.LARGE_TEXT to ToggleRow(Icons.Rounded.FormatSize, R.string.large_text),
    Toggle.HIGH_CONTRAST to ToggleRow(Icons.Rounded.Contrast, R.string.high_contrast),
)

@Composable
private fun AccessibilityMenu(toggles: Map<Toggle, Boolean>, actions: MenuActions, onClose: () -> Unit) {
    MenuHeader(R.string.accessibility)
    toggles.entries.forEachIndexed { index, (toggle, isOn) ->
        val row = TOGGLE_ROWS.getValue(toggle)
        SwitchRow(row.icon, stringResource(row.label), isOn, Modifier.firstFocus(index == 0)) { actions.onFlip(toggle) }
    }
    MenuDivider()
    MenuRow(Icons.Rounded.Settings, stringResource(R.string.accessibility_settings)) {
        onClose()
        actions.onAccessibilitySettings()
    }
}

private class PowerRow(val action: PowerAction, val icon: ImageVector, @StringRes val label: Int, @StringRes val question: Int)

/** Sleep first: the safe choice on top. */
private val POWER_ROWS = listOf(
    PowerRow(PowerAction.SUSPEND, Icons.Rounded.Bedtime, R.string.suspend, R.string.suspend),
    PowerRow(PowerAction.RESTART, Icons.Rounded.RestartAlt, R.string.restart, R.string.confirm_restart),
    PowerRow(PowerAction.SHUT_DOWN, Icons.Rounded.PowerSettingsNew, R.string.shut_down, R.string.confirm_shut_down),
)

@Composable
private fun PowerMenu(screen: LoginScreen, actions: MenuActions, onClose: () -> Unit) {
    var asking by remember { mutableStateOf<PowerRow?>(null) }
    asking?.let { row ->
        return PowerConfirm(row, PowerRules.sessionsAtRisk(row.action, screen), actions, onClose) { asking = null }
    }
    POWER_ROWS.forEachIndexed { index, row ->
        MenuRow(row.icon, stringResource(row.label), Modifier.firstFocus(index == 0)) {
            val atRisk = PowerRules.sessionsAtRisk(row.action, screen)
            atRisk.takeIf { it.isNotEmpty() }?.let { asking = row } ?: run {
                onClose()
                actions.onPower(row.action)
            }
        }
    }
}

/** Restarting or shutting down with sessions open: says whose, then acts or cancels. */
@Composable
private fun PowerConfirm(row: PowerRow, atRisk: List<LoginUser>, actions: MenuActions, onClose: () -> Unit, onCancel: () -> Unit) {
    val focus = remember { FocusRequester() }
    val single = atRisk.singleOrNull()?.let { stringResource(R.string.confirm_session_open, it.name ?: stringResource(R.string.unnamed_user)) }
    Column(Modifier.width(320.dp).padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp)) {
        Text(stringResource(row.question), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            single ?: stringResource(R.string.confirm_sessions_open),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            TextButton(onClick = {
                onClose()
                actions.onPower(row.action)
            }, modifier = Modifier.focusRequester(focus)) { Text(stringResource(row.label)) }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

@Composable
private fun MenuHeader(@StringRes text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MenuDivider() {
    Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

/** A menu row: 48dp, icon and label, focus ring and hover as the other rows of the PC apps. */
@Composable
private fun MenuRow(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    RowFrame(modifier.clickable(interactionSource = interactions, indication = ripple(), role = Role.Button, onClick = onClick), interactions) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
    }
}

/** A choice of a list: the check on the chosen one, its short code on the right. */
@Composable
private fun RadioRow(label: String, code: String?, isChosen: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val check = MaterialTheme.colorScheme.primary.copy(alpha = mapOf(true to 1f, false to 0f).getValue(isChosen))
    RowFrame(
        modifier.selectable(selected = isChosen, interactionSource = interactions, indication = ripple(), role = Role.RadioButton, onClick = onClick),
        interactions,
    ) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = check, modifier = Modifier.size(20.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        code?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A switch row of the setup: what it does, then the switch; the whole row toggles. */
@Composable
private fun SwitchRow(icon: ImageVector, label: String, isOn: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    RowFrame(
        modifier.toggleable(value = isOn, interactionSource = interactions, indication = ripple(), role = Role.Switch) { onToggle() },
        interactions,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Switch(checked = isOn, onCheckedChange = null)
    }
}

@Composable
private fun RowFrame(modifier: Modifier, interactions: MutableInteractionSource, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .focusRing(interactions, RectangleShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** The first row of a menu takes the keyboard focus when the menu opens. */
@Composable
private fun Modifier.firstFocus(isFirst: Boolean): Modifier {
    if (!isFirst) return this
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    return focusRequester(focus)
}
