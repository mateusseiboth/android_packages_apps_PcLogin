package org.lineageos.pclogin.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
 * The lock screen's pattern in the panel: the framework's LockPatternView, set up as the bouncer
 * sets it (KeyguardPatternViewController and KeyguardPatternView), with the user's grid size and
 * LineageOS options. Mouse dragging and touch both draw; the view's explore by touch reads each
 * dot to the screen reader. The pattern is sent serialized with the user's grid size.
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
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val description = stringResource(R.string.pattern_of, lock.name)
    val submit = lock.actions.onSubmit
    AndroidView(
        factory = { context ->
            LockPatternView(context, null).also { pattern ->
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
                pattern.setOnPatternListener(object : LockPatternView.OnPatternListener {
                    override fun onPatternDetected(cells: List<LockPatternView.Cell>, size: Byte) {
                        // As the bouncer: a pattern under four dots is a slip, shown wrong and not checked.
                        if (cells.size < LockPatternUtils.MIN_PATTERN_REGISTER_FAIL) {
                            tooShort += 1
                            return
                        }
                        pattern.disableInput()
                        submit(String(LockPatternUtils.patternToByteArray(cells, size), Charsets.ISO_8859_1))
                    }
                })
                view = pattern
            }
        },
        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        update = { pattern -> pattern.takeIf { isLocked }?.disableInput() ?: pattern.enableInput() },
    )
    LaunchedEffect(panel.attempt, tooShort) {
        val pattern = view ?: return@LaunchedEffect
        if (panel.attempt == 0 && tooShort == 0) return@LaunchedEffect
        pattern.setDisplayMode(LockPatternView.DisplayMode.Wrong)
        isSlipShown = tooShort > 0
        delay(CLEAR_MS)
        pattern.clearPattern()
        isSlipShown = false
    }
    val error = panel.error?.let { errorText(it, R.string.wrong_pattern, wait) }
        ?: stringResource(R.string.wrong_pattern).takeIf { isSlipShown }
    PanelMessage(error ?: lock.message?.let { messageText(it) })
    // The pattern signs in as soon as it is drawn: only Back here.
    PanelActions(confirm = null, isWorking = lock.isChecking, canConfirm = false, onBack = lock.actions.onBack, onConfirm = {}, back = backLabel(lock.panel))
}
