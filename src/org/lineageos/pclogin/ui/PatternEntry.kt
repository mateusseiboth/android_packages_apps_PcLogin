package org.lineageos.pclogin.ui

import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.internal.widget.LockPatternUtils
import com.android.internal.widget.LockPatternView
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.lineageos.pclogin.R
import org.lineageos.pclogin.core.PatternLook

/** KeyguardPatternViewController PATTERN_CLEAR_TIMEOUT_MS: a wrong pattern stays this long. */
private const val CLEAR_MS = 2_000L

/**
 * The bouncer's look on a 3x3 grid (keyguard_pattern_dot_size, keyguard_pattern_activated_dot_size,
 * keyguard_pattern_stroke_width). Larger LineageOS grids (4x4, 6x6, 8x8) scale them with the cell,
 * down to [MIN_DOT] so every dot stays visible; the cells themselves stay big enough to hit (an
 * 8x8 grid in the 400dp panel has 44dp cells).
 */
private const val BOUNCER_GRID = 3f
private val DOT = 16.dp
private val ACTIVATED_DOT = 24.dp
private val STROKE = 32.dp
private val MIN_DOT = 8.dp
private val MIN_STROKE = 6.dp

/**
 * The framework's dot by dot input (LockPatternView click input: Tab, the arrows and the keys 1 to 9
 * on the keyboard, a double tap on each dot with the screen reader) knows only the 3x3 grid.
 */
private const val KEYBOARD_GRID = 3

private val ENTER_KEYS = setOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)

/**
 * The pattern view of the panel. A mouse drags as a finger does, as on the lock screen: the view
 * would take a mouse as dot by dot input once that input is on. Enter that picks no dot (the
 * focused dot is already in the pattern) asks [onEnter] to send the pattern.
 */
private class PanelPatternView(context: Context, private val onEnter: () -> Boolean) : LockPatternView(context, null) {
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_MOUSE)) return super.onTouchEvent(event)
        val touch = MotionEvent.obtain(event).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        return super.onTouchEvent(touch).also { touch.recycle() }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        super.onKeyDown(keyCode, event) || (keyCode in ENTER_KEYS && onEnter())
}

/**
 * The lock screen's pattern in the panel: the framework's LockPatternView, set up as the bouncer
 * sets it (KeyguardPatternViewController and KeyguardPatternView), with the user's grid size and
 * LineageOS options. Mouse dragging and touch both draw and sign in when the line ends. On a 3x3
 * grid the keyboard and the screen reader pick the dots one by one, then Enter or Sign in sends
 * them; a larger grid says it needs a mouse or touch screen. The pattern is sent serialized with
 * the user's grid size.
 */
@Composable
fun PatternEntry(lock: LockEntry) {
    val panel = lock.panel
    val look = panel.pattern ?: PatternLook(BOUNCER_GRID.toInt(), isLineVisible = true, areDotsVisible = true, showsError = true)
    val wait = rememberThrottle(panel)
    val isLocked = lock.isChecking || wait > 0
    var view by remember { mutableStateOf<LockPatternView?>(null) }
    var tooShort by remember(panel.user.id) { mutableIntStateOf(0) }
    var isSlipShown by remember(panel.user.id) { mutableStateOf(false) }
    // The dots picked one by one, waiting for Enter or Sign in.
    var picked by remember(panel.user.id) { mutableStateOf<List<LockPatternView.Cell>>(emptyList()) }
    val isLockedNow by rememberUpdatedState(isLocked)
    val isKeyboardGrid = look.size == KEYBOARD_GRID
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val description = stringResource(R.string.pattern_of, lock.name)
    val submit = lock.actions.onSubmit
    val send = send@{ cells: List<LockPatternView.Cell> ->
        val pattern = view ?: return@send
        // As the bouncer: a pattern under four dots is a slip, shown wrong and not checked.
        if (cells.size < LockPatternUtils.MIN_PATTERN_REGISTER_FAIL) {
            tooShort += 1
            return@send
        }
        pattern.disableInput()
        submit(String(LockPatternUtils.patternToByteArray(cells, look.size.toByte()), Charsets.ISO_8859_1))
    }
    val sendPicked = { picked.takeIf { it.isNotEmpty() && !isLockedNow }?.let(send) != null }
    AndroidView(
        factory = { context ->
            PanelPatternView(context, sendPicked).also { pattern ->
                val scale = (BOUNCER_GRID / look.size).coerceAtMost(1f)
                with(density) {
                    pattern.setDotSizes(maxOf(DOT * scale, MIN_DOT).roundToPx(), maxOf(ACTIVATED_DOT * scale, MIN_DOT).roundToPx())
                    pattern.setPathWidth(maxOf(STROKE * scale, MIN_STROKE).toPx().roundToInt())
                }
                pattern.isSaveEnabled = false
                pattern.setLockPatternSize(look.size.toByte())
                pattern.setInStealthMode(!look.isLineVisible)
                pattern.setKeepDotActivated(look.isLineVisible)
                pattern.setVisibleDots(look.areDotsVisible)
                pattern.setShowErrorPath(look.showsError)
                pattern.setDotColors(colors.onSurface.toArgb(), colors.onPrimary.toArgb())
                pattern.setColors(colors.primary.toArgb(), colors.primary.toArgb(), colors.error.toArgb())
                pattern.contentDescription = description
                pattern.setClickInputSupported(isKeyboardGrid)
                pattern.setOnPatternListener(object : LockPatternView.OnPatternListener {
                    override fun onPatternDetected(cells: List<LockPatternView.Cell>, mode: LockPatternView.InputMode, size: Byte) {
                        // Dot by dot, the view reports each dot: the pattern waits for Enter or Sign in.
                        if (mode == LockPatternView.InputMode.Click) {
                            picked = cells
                            return
                        }
                        send(cells)
                    }

                    override fun onPatternCleared() {
                        picked = emptyList()
                    }
                })
                view = pattern
            }
        },
        modifier = Modifier.fillMaxWidth().aspectRatio(1f).then(Modifier.focusRequester(lock.focus).takeIf { isKeyboardGrid } ?: Modifier),
        update = { pattern -> pattern.takeIf { isLocked }?.disableInput() ?: pattern.enableInput() },
    )
    PatternHint(isKeyboardGrid)
    // The keyboard starts on the dots, and comes back to them after a refused try.
    LaunchedEffect(panel.user.id, isLocked) {
        lock.focus.takeIf { isKeyboardGrid && !isLocked }?.let { runCatching { it.requestFocus() } }
    }
    LaunchedEffect(panel.attempt, tooShort) {
        val pattern = view ?: return@LaunchedEffect
        if (panel.attempt == 0 && tooShort == 0) return@LaunchedEffect
        pattern.setDisplayMode(LockPatternView.DisplayMode.Wrong)
        // The refused dots stay drawn a moment, but Sign in must not send them again.
        picked = emptyList()
        isSlipShown = tooShort > 0
        delay(CLEAR_MS)
        pattern.clearPattern()
        isSlipShown = false
    }
    val error = panel.error?.let { errorText(it, R.string.wrong_pattern, wait) }
        ?: stringResource(R.string.wrong_pattern).takeIf { isSlipShown }
    PanelMessage(error ?: lock.message?.let { messageText(it) }, isLive = !isCountdownTick(panel, wait))
    // A drawn pattern signs in as soon as it ends: Sign in only for dots picked one by one.
    PanelActions(
        confirm = R.string.sign_in.takeIf { picked.isNotEmpty() },
        isWorking = lock.isChecking,
        canConfirm = !isLocked,
        onBack = lock.actions.onBack,
        onConfirm = { sendPicked() },
        back = backLabel(lock.panel),
        backFocus = remember { FocusRequester() }.takeUnless { isKeyboardGrid },
    )
}

/** How else to enter the pattern: the keys on a 3x3 grid, a mouse or touch screen on a larger one. */
@Composable
private fun PatternHint(isKeyboardGrid: Boolean) {
    val hint = mapOf(true to R.string.pattern_keys_hint, false to R.string.pattern_needs_pointer).getValue(isKeyboardGrid)
    Text(
        stringResource(hint),
        Modifier.padding(top = 8.dp, bottom = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
