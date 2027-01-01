package org.lineageos.pclogin.ui

import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.lineageos.pclogin.KeyboardState
import org.lineageos.pclogin.R
import org.lineageos.pclogin.Toggle
import org.lineageos.pclogin.UserAvatars
import org.lineageos.pclogin.UserWallpaper
import org.lineageos.pclogin.core.Busy
import org.lineageos.pclogin.core.LoginScreen
import org.lineageos.pclogin.core.Panel
import org.lineageos.pclogin.core.RemovalScreen
import org.lineageos.pcui.scroll.desktopVerticalScroll

/** What the screen's cards, panel and toolbar do. */
class LoginActions(
    val onSelect: (Int) -> Unit,
    val onSelectGuest: () -> Unit,
    val onBack: () -> Unit,
    val onChoose: (Int) -> Unit,
    val onSubmit: (String) -> Unit,
    val onAddUser: () -> Unit,
    val onStartGuest: () -> Unit,
    val menus: MenuActions,
    val removal: RemovalActions,
)

/** Everything the screen follows. */
class LoginStates(
    val screen: StateFlow<LoginScreen>,
    val removal: StateFlow<RemovalScreen>,
    val keyboard: StateFlow<KeyboardState>,
    val toggles: StateFlow<Map<Toggle, Boolean>>,
    val wallpaper: StateFlow<UserWallpaper?>,
)

/** The panel's place: under the clock, at the start side. */
private val PANEL_START = 56.dp
private val PANEL_TOP = 200.dp

/** Room kept free above the toolbar. */
private val TOOLBAR_ROOM = 96.dp

/** How far the cards slide away while the panel is open. */
private val CARDS_SHIFT = 60.dp

/** The panel's last content, drawn while it turns back into its card. */
private class PanelMemory {
    var last: Panel? = null
}

/**
 * The login screen: the clock at the top, "Choose an account" over the cards, the floating
 * toolbar at the bottom. A card turns into the sign in panel at the start side; the other side
 * is only the wallpaper.
 */
@Composable
fun LoginContent(states: LoginStates, avatars: UserAvatars, actions: LoginActions) {
    val screen by states.screen.collectAsState()
    val removal by states.removal.collectAsState()
    val keyboard by states.keyboard.collectAsState()
    val toggles by states.toggles.collectAsState()
    val wallpaper by states.wallpaper.collectAsState()
    val backdrop = rememberBackdrop(wallpaper)
    val places = remember { CardPlaces() }
    val toolbarPlaces = remember { ToolbarPlaces() }
    val memory = remember { PanelMemory() }
    val entry = remember { FocusRequester() }
    var openMenu by remember { mutableStateOf<MenuKind?>(null) }
    val panel = screen.panel?.also { memory.last = it }
    val shown = panel ?: memory.last
    val isOpen = panel != null
    val isReduced = LocalReducedMotion.current
    val progress by animateFloatAsState(mapOf(true to 1f, false to 0f).getValue(isOpen), motionSpec(TRANSFORM_MS), label = "open")
    val fade by animateFloatAsState(mapOf(true to 1f, false to 0f).getValue(isOpen), fadeSpec(), label = "fade")
    val fill by animateFloatAsState(mapOf(true to 1f, false to 0f).getValue(isOpen && isSigningIn(screen)), motionSpec(TRANSFORM_MS), label = "fill")
    val isVisible = progress > 0f || fade > 0f
    val source = shown?.let(::cardOf)
    val hidden = source.takeIf { isVisible && !isReduced }
    val direction = mapOf(LayoutDirection.Ltr to 1f, LayoutDirection.Rtl to -1f).getValue(LocalLayoutDirection.current)
    // On a short screen the panel with the PIN pad rises over the clock: the clock gives way.
    var clockBottom by remember { mutableFloatStateOf(0f) }
    var panelTop by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val isClockCovered = isVisible && panelTop < clockBottom

    BoxWithConstraints(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val isEscape = event.type == KeyEventType.KeyDown && event.key == Key.Escape
            val close = listOf(
                (openMenu != null) to { openMenu = null },
                isOpen to actions.onBack,
            ).firstOrNull { it.first }?.second
            (isEscape && close != null).also { if (it) close?.invoke() }
        },
    ) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val screenHeight = maxHeight
        backdrop.image?.let { image ->
            Image(image, null, Modifier.fillMaxSize().graphicsLayer { alpha = backdrop.alpha }, contentScale = ContentScale.Crop)
        }
        Clock(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = 56.dp, top = 48.dp)
                .onGloballyPositioned { clockBottom = it.boundsInParent().bottom }
                .graphicsLayer { alpha = mapOf(true to 1f - maxOf(progress, fade), false to 1f).getValue(isClockCovered) },
        )
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = 1f - fade
                    translationX = direction * CARDS_SHIFT.toPx() * mapOf(true to 0f, false to progress).getValue(isReduced)
                }
                .then(Modifier.clearAndSetSemantics { }.takeIf { isOpen } ?: Modifier)
                .desktopVerticalScroll(rememberScrollState()),
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = screenHeight).padding(top = 140.dp, bottom = TOOLBAR_ROOM, start = 24.dp, end = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    stringResource(R.string.choose_account),
                    Modifier.padding(bottom = 32.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp).onWallpaper(),
                    textAlign = TextAlign.Center,
                )
                // The cards fade out behind the open panel; their blur has to fade with them.
                CompositionLocalProvider(LocalGlassOpacity provides { 1f - fade }) {
                    AccountCards(screen, removal.isOffered, avatars, actions, places, hidden)
                }
                screen.message?.takeIf { panel == null }?.let {
                    Text(messageText(it), Modifier.padding(top = 24.dp).liveNote(), style = MaterialTheme.typography.bodyLarge.onWallpaper())
                }
            }
        }
        shown?.takeIf { isVisible }?.let {
            TransformSurface(
                panel = it,
                screen = screen,
                avatars = avatars,
                actions = actions,
                from = places.bounds[cardOf(it)],
                progress = progress,
                fade = fade,
                fill = fill,
                size = Rect(0f, 0f, width, height),
                entry = entry,
                backdrop = backdrop,
                onTop = { panelTop = it },
                // Window coordinates: placed from the left in both directions.
                modifier = Modifier.align(AbsoluteAlignment.TopLeft),
            )
        }
        CompositionLocalProvider(LocalGlassOpacity provides { 1f - fill }) {
            LoginToolbar(
                keyboard = keyboard,
                places = toolbarPlaces,
                onOpen = { openMenu = it },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp).graphicsLayer { alpha = 1f - fill },
            )
        }
        openMenu?.let { kind ->
            ToolbarMenu(kind, toolbarPlaces, screen, keyboard, toggles, actions.menus) { openMenu = null }
        }
    }
    rememberStartFocus(screen, isOpen, places)
    LaunchedEffect(isOpen) {
        val back = source.takeIf { !isOpen } ?: return@LaunchedEffect
        runCatching { places.focus[back]?.requestFocus() }
    }
    rememberMenuReturn(openMenu, toolbarPlaces)
    removal.dialog?.let { RemoveUserDialog(it, actions.removal) }
}

/**
 * The keyboard starts on the first card, so Enter signs in and Tab and the arrows move on at once.
 * Once only: a panel that opened (the screen may open one by itself) hands the focus back to its own card.
 */
@Composable
private fun rememberStartFocus(screen: LoginScreen, isOpen: Boolean, places: CardPlaces) {
    val placed = remember { mutableStateOf(false) }
    LaunchedEffect(isOpen) { placed.value = placed.value || isOpen }
    val first = screen.users.firstOrNull()?.takeIf { screen.busy == null && !isOpen }?.let { CardKey.User(it.id) }
    LaunchedEffect(first) {
        val card = first?.takeUnless { placed.value } ?: return@LaunchedEffect
        placed.value = true
        runCatching { places.requester(card).requestFocus() }
    }
}

/** A closed toolbar menu gives the keyboard focus back to the button that opened it. */
@Composable
private fun rememberMenuReturn(openMenu: MenuKind?, places: ToolbarPlaces) {
    val last = remember { mutableStateOf<MenuKind?>(null) }
    LaunchedEffect(openMenu) {
        val closed = last.value.takeIf { openMenu == null }
        last.value = openMenu
        closed?.let { runCatching { places.requester(it).requestFocus() } }
    }
}

/** The card a panel came from. */
private fun cardOf(panel: Panel): CardKey = (panel as? Panel.Account)?.let { CardKey.User(it.user.id) } ?: CardKey.Guest

/** The open panel's sign in has begun: it grows over the whole screen. */
private fun isSigningIn(screen: LoginScreen): Boolean =
    screen.busy is Busy.SigningIn || (screen.busy == Busy.Creating && screen.panel == Panel.Guest)

/**
 * The card turning into the panel (container transform): the glass grows from the card's place to
 * the panel's, the card's face fading out and the panel's content in. Signing in, it grows on to
 * the whole screen. Under reduced motion it only fades, in place.
 */
@Composable
private fun TransformSurface(
    panel: Panel,
    screen: LoginScreen,
    avatars: UserAvatars,
    actions: LoginActions,
    from: Rect?,
    progress: Float,
    fade: Float,
    fill: Float,
    size: Rect,
    entry: FocusRequester,
    backdrop: Backdrop,
    onTop: (Float) -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val isReduced = LocalReducedMotion.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var bodyHeight by remember { mutableIntStateOf(0) }
    val target = with(density) {
        val panelWidth = minOf(PANEL_WIDTH.toPx(), size.width - 2 * 24.dp.toPx())
        val panelHeight = bodyHeight.toFloat().takeIf { it > 0f } ?: CARD_HEIGHT.toPx()
        val left = mapOf(false to PANEL_START.toPx(), true to size.width - PANEL_START.toPx() - panelWidth).getValue(isRtl)
        val top = minOf(PANEL_TOP.toPx(), size.height - TOOLBAR_ROOM.toPx() - panelHeight).coerceAtLeast(24.dp.toPx())
        Rect(left, top, left + panelWidth, top + panelHeight)
    }
    LaunchedEffect(target.top) { onTop(target.top) }
    val open = mapOf(true to 1f, false to progress).getValue(isReduced)
    val start = from?.takeUnless { isReduced } ?: target
    val rect = lerp(lerp(start, target, open), size, fill)
    val corner = lerp(lerp(24.dp, 28.dp, open), 0.dp, fill)
    val opacity = mapOf(true to fade, false to 1f).getValue(isReduced)
    val shake = rememberShake(panel)
    val title = panelTitle(panel)
    with(density) {
        Box(
            modifier
                .absoluteOffset { IntOffset((rect.left + shake.value * 1.dp.toPx()).roundToInt(), rect.top.roundToInt()) }
                .size(rect.width.toDp(), rect.height.toDp())
                .graphicsLayer { alpha = opacity }
                .clip(RoundedCornerShape(corner))
                .semantics { paneTitle = title },
        ) {
            // The chosen user's wallpaper is drawn in this window, so the window's blur regions
            // cannot frost it: the panel blurs its own copy, lined up with the screen.
            backdrop.image?.let { image ->
                Image(
                    image,
                    null,
                    Modifier
                        .wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
                        .requiredSize(size.width.toDp(), size.height.toDp())
                        .absoluteOffset { IntOffset(-rect.left.roundToInt(), -rect.top.roundToInt()) }
                        .blur(48.dp)
                        .graphicsLayer { alpha = backdrop.alpha },
                    contentScale = ContentScale.Crop,
                )
            }
            Box(Modifier.matchParentSize().glass(corner, GlassTone.PANEL) { opacity })
            // Only a picture of the card while it turns into the panel: the screen reader skips it.
            CardFace(panel, avatars, Modifier.align(Alignment.Center).graphicsLayer { alpha = (1f - progress * 3f).coerceIn(0f, 1f) * (1f - fill) }.clearAndSetSemantics { })
            Box(
                Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .requiredWidth(target.width.toDp())
                    .onSizeChanged { bodyHeight = it.height }
                    .graphicsLayer { alpha = ((open - 0.5f) * 2f).coerceIn(0f, 1f) * (1f - fill * 2f).coerceIn(0f, 1f) },
            ) {
                PanelBody(panel, screen, avatars, actions, entry)
            }
            Welcome(panel, avatars, isShown = fill > 0f, Modifier.align(Alignment.Center).graphicsLayer { alpha = ((fill - 0.5f) * 2f).coerceIn(0f, 1f) })
        }
    }
}

/** The chosen user's wallpaper behind the screen and the fade that brings it in and out. */
private class Backdrop(val image: ImageBitmap?, val alpha: Float)

/**
 * Fades the chosen user's lock screen wallpaper in over the login's, and out on Back; the picture
 * is let go once it has faded out. Under reduced motion the fade is short.
 */
@Composable
private fun rememberBackdrop(wallpaper: UserWallpaper?): Backdrop {
    var shown by remember { mutableStateOf<UserWallpaper?>(null) }
    val duration = mapOf(true to 150, false to TRANSFORM_MS).getValue(LocalReducedMotion.current)
    val alpha by animateFloatAsState(mapOf(true to 1f, false to 0f).getValue(wallpaper != null), fadeSpec(duration), label = "wallpaper")
    LaunchedEffect(wallpaper) { wallpaper?.let { shown = it } }
    LaunchedEffect(wallpaper, alpha) { shown = shown.takeUnless { wallpaper == null && alpha == 0f } }
    val image = remember(shown) { shown?.bitmap?.asImageBitmap() }
    return Backdrop(image, alpha)
}

/** Shakes the panel sideways after each refused try, as a wrong PIN shakes the lock screen. */
@Composable
private fun rememberShake(panel: Panel): Animatable<Float, *> {
    val shake = remember { Animatable(0f) }
    val attempt = (panel as? Panel.Account)?.attempt ?: 0
    val isReduced = LocalReducedMotion.current
    LaunchedEffect(attempt) {
        if (attempt == 0 || isReduced) return@LaunchedEffect
        shake.animateTo(0f, keyframes {
            durationMillis = 400
            -8f at 80
            7f at 160
            -4f at 240
            2f at 320
        })
    }
    return shake
}

@Composable
private fun panelTitle(panel: Panel): String {
    val name = (panel as? Panel.Account)?.user?.name ?: stringResource(R.string.unnamed_user)
    val titles = mapOf(true to stringResource(R.string.sign_in_as_guest), false to stringResource(R.string.sign_in_as, name))
    return titles.getValue(panel == Panel.Guest)
}

/** The card's face, as it was, fading while the card turns into the panel. */
@Composable
private fun CardFace(panel: Panel, avatars: UserAvatars, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PanelPicture(panel, avatars, 88)
        Spacer(Modifier.height(12.dp))
        Text(panelName(panel), style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium))
    }
}

/**
 * The whole screen while the session starts: picture, name and progress, until the switch takes
 * over. The screen reader says "Signing in" as it grows, and skips it while it is hidden.
 */
@Composable
private fun Welcome(panel: Panel, avatars: UserAvatars, isShown: Boolean, modifier: Modifier) {
    val signingIn = stringResource(R.string.signing_in)
    val spoken = Modifier.clearAndSetSemantics {
        contentDescription = signingIn
        liveRegion = LiveRegionMode.Polite
    }.takeIf { isShown } ?: Modifier.clearAndSetSemantics { }
    Column(modifier.then(spoken), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PanelPicture(panel, avatars, 112)
        Text(panelName(panel), style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp))
        CircularProgressIndicator(Modifier.size(40.dp), strokeWidth = 4.dp)
    }
}

@Composable
private fun PanelPicture(panel: Panel, avatars: UserAvatars, sizeDp: Int) {
    (panel as? Panel.Account)?.let { return Avatar(it.user.id, sizeDp.dp, avatars) }
    IconAvatar(Icons.Rounded.PersonOutline, sizeDp.dp)
}

@Composable
private fun panelName(panel: Panel): String =
    (panel as? Panel.Account)?.let { it.user.name ?: stringResource(R.string.unnamed_user) } ?: stringResource(R.string.guest_name)

/** The time and the date at the top start, read as one line. */
@Composable
private fun Clock(modifier: Modifier) {
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(MINUTE_MS - value % MINUTE_MS)
        }
    }
    val time = DateFormat.getTimeFormat(context).format(Date(now))
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM")
    val date = DateFormat.format(pattern, now).toString().replaceFirstChar { it.titlecase(Locale.getDefault()) }
    Column(modifier.semantics(mergeDescendants = true) { heading(); contentDescription = "$time, $date" }) {
        Text(
            time,
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 72.sp, lineHeight = 72.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum",
            ).onWallpaper(),
        )
        Text(
            date,
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium).onWallpaper(),
        )
    }
}

private const val MINUTE_MS = 60_000L
