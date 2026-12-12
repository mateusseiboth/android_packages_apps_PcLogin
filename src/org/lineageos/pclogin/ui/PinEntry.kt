package org.lineageos.pclogin.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.Drawable
import android.view.KeyEvent as AndroidKeyEvent
import android.widget.ImageView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardTab
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.lineageos.pclogin.R

// The lock screen bouncer's PIN, drawn the same way (SystemUI PinShapeNonHintingView,
// PinShapeHintingView, PasswordTextView, NumPadKey and NumPadAnimator): one of SystemUI's own
// animated shapes appears per digit, read from SystemUI's resources so both draw the same thing.

/** password_shape_size of the bouncer. */
private val SHAPE_SIZE = 30.dp

/** PasswordTextView APPEAR_DURATION and DISAPPEAR_DURATION. */
private const val SHAPE_MS = 160

/** PinShapeNonHintingView RESET_STAGGER_DELAY and RESET_MAX_DELAY: a wrong PIN clears dot by dot. */
private const val RESET_STAGGER_MS = 40L
private const val RESET_MAX_MS = 200L

/** The bouncer's hinting view is only for six digit PINs that confirm by themselves. */
private const val HINTED_LENGTH = 6

/** LINEAR_OUT_SLOW_IN, the bouncer's slide of the shapes. */
private val LINEAR_OUT_SLOW_IN = CubicBezierEasing(0f, 0f, 0.2f, 1f)

/** STANDARD, the bouncer key's way back after a press. */
private val STANDARD = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** The bouncer's key: num_pad_key_width, and its gaps. */
private val KEY_SIZE = 72.dp
private val KEY_GAP = 12.dp

private val DIGIT_KEYS: Map<Int, Char> = (0..9).flatMap {
    listOf(AndroidKeyEvent.KEYCODE_0 + it to '0' + it, AndroidKeyEvent.KEYCODE_NUMPAD_0 + it to '0' + it)
}.toMap()

private val ENTER_KEYS = setOf(AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_NUMPAD_ENTER)

/** SystemUI's PIN shapes, as the bouncer loads them; empty when SystemUI does not have them. */
private class BouncerShapes(context: Context) {
    private val resources: Resources? = runCatching {
        context.packageManager.getResourcesForApplication(context.getString(com.android.internal.R.string.config_systemUi))
    }.getOrNull()
    private val packageName = context.getString(com.android.internal.R.string.config_systemUi)

    /** The six shapes, shuffled as PinShapeAdapter does for each entry. */
    val shapes: List<Int> = (1..6).map { find("bouncer_shape_$it") }.filter { it != 0 }.shuffled()
    val outline = find("bouncer_shape_outline")
    val delete = find("bouncer_shape_delete")

    fun drawable(id: Int): Drawable? = resources?.takeIf { id != 0 }?.getDrawable(id, null)?.mutate()

    private fun find(name: String): Int = resources?.getIdentifier(name, "drawable", packageName) ?: 0
}

/**
 * The PIN of the lock screen in the panel: the row of shapes, the digits from the physical
 * keyboard (row or numeric pad), Backspace and Enter, and the bouncer's number pad when there is
 * no physical keyboard or the row is touched. A PIN that confirms by itself is sent at its length.
 */
@Composable
fun PinEntry(lock: LockEntry) {
    val panel = lock.panel
    var pin by remember(panel.user.id) { mutableStateOf("") }
    val wait = rememberThrottle(panel)
    val isLocked = lock.isChecking || wait > 0
    val autoLength = panel.autoConfirmLength
    val submit = submit@{ code: String ->
        if (isLocked || code.isEmpty()) return@submit
        lock.actions.onSubmit(code)
    }
    val append = append@{ digit: Char ->
        if (isLocked || pin.length >= (autoLength ?: Int.MAX_VALUE)) return@append
        pin += digit
        pin.takeIf { it.length == autoLength }?.let(submit)
    }
    val delete = { pin = pin.takeUnless { isLocked }?.dropLast(1) ?: pin }
    LaunchedEffect(panel.attempt) { pin = "" }
    val configuration = LocalConfiguration.current
    val hasKeyboard = configuration.keyboard != Configuration.KEYBOARD_NOKEYS &&
        configuration.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES
    var isPadShown by remember { mutableStateOf(!hasKeyboard) }
    val error = panel.error?.let { errorText(it, R.string.wrong_pin, wait) }
    val note = error ?: lock.message?.let { messageText(it) }

    PinRow(
        count = pin.length,
        hint = autoLength.takeIf { it == HINTED_LENGTH },
        description = stringResource(R.string.pin_of, lock.name),
        state = pluralStringResource(R.plurals.pin_digits_typed, pin.length, pin.length),
        modifier = Modifier
            .focusRequester(lock.focus)
            .onKeyEvent { event ->
                val key = event.nativeKeyEvent.keyCode
                val actions = listOfNotNull(
                    DIGIT_KEYS[key]?.let { digit -> { append(digit) } },
                    { delete() }.takeIf { key == AndroidKeyEvent.KEYCODE_DEL },
                    { submit(pin) }.takeIf { key in ENTER_KEYS },
                )
                (event.type == KeyEventType.KeyDown && actions.isNotEmpty()).also { if (it) actions.first()() }
            }
            .pointerInput(Unit) { detectTapGestures { isPadShown = true } },
    )
    PanelMessage(note)
    LaunchedEffect(panel.user.id, isLocked) { runCatching { lock.focus.requestFocus() } }
    isPadShown.takeIf { it }?.let {
        NumPad(
            digits = rememberPadDigits(panel.user.id, panel.isPadScrambled),
            isEnabled = !isLocked,
            onDigit = append,
            onDelete = delete,
            onEnter = { submit(pin) }.takeIf { autoLength == null },
        )
    }
    PanelActions(
        confirm = R.string.sign_in,
        isWorking = lock.isChecking,
        canConfirm = !isLocked && pin.isNotEmpty(),
        onBack = lock.actions.onBack,
        onConfirm = { submit(pin) },
    )
}

/** The focusable row of shapes; the screen reader hears the count, never the digits. */
@Composable
private fun PinRow(count: Int, hint: Int?, description: String, state: String, modifier: Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val shapes = remember(context) { BouncerShapes(context) }
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .focusRing(interactions, TILE_SHAPE)
            .focusable(interactionSource = interactions)
            .semantics {
                contentDescription = description
                stateDescription = state
                liveRegion = LiveRegionMode.Polite
            }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        hint?.let { HintedShapes(count, it, shapes) } ?: FreeShapes(count, shapes)
    }
}

/** A shape of the row: it appears (or is shown at rest) as SystemUI draws it, tinted onSurface. */
@Composable
private fun Shape(id: Int, isPlayed: Boolean, shapes: BouncerShapes, modifier: Modifier = Modifier) {
    val tint = MaterialTheme.colorScheme.onSurface.toArgb()
    val drawable = remember(id) { shapes.drawable(id) }
    drawable ?: return Box(modifier.size(SHAPE_SIZE).padding(9.dp).background(Color(tint), CircleShape))
    AndroidView(
        factory = { ImageView(it) },
        modifier = modifier.size(SHAPE_SIZE),
        update = { view ->
            if (view.drawable === drawable) return@AndroidView
            drawable.setTint(tint)
            view.setImageDrawable(drawable)
            (drawable as? AnimatedVectorDrawable)?.takeIf { isPlayed }?.start()
        },
    )
}

/** A digit's shape in the free row: it may be leaving, shrinking away. */
private class Dot(val id: Int, val shape: Int) {
    var isLeaving by mutableStateOf(false)
}

/**
 * PinShapeNonHintingView: a shape per digit, centered, the last ones kept in view when the row is
 * full; Backspace shrinks the last one away, and a wrong PIN clears them one after another.
 */
@Composable
private fun FreeShapes(count: Int, shapes: BouncerShapes) {
    val dots = remember { mutableStateListOf<Dot>() }
    var nextId by remember { mutableIntStateOf(0) }
    LaunchedEffect(count) {
        val alive = dots.filterNot { it.isLeaving }
        (alive.size until count).forEach { position ->
            dots += Dot(nextId++, shapes.shapes.getOrElse(position % shapes.shapes.size.coerceAtLeast(1)) { 0 })
        }
        val gone = alive.drop(count).reversed()
        val stagger = (RESET_MAX_MS / gone.size.coerceAtLeast(1)).coerceAtMost(RESET_STAGGER_MS).takeIf { count == 0 } ?: 0L
        gone.forEachIndexed { index, dot ->
            launch {
                delay(stagger * index)
                dot.isLeaving = true
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val total = SHAPE_SIZE * dots.size
        val start = mapOf(true to (maxWidth - total) / 2, false to maxWidth - total).getValue(total <= maxWidth)
        dots.forEachIndexed { index, dot ->
            androidx.compose.runtime.key(dot.id) {
                LeavingShape(dot, start + SHAPE_SIZE * index, shapes) { dots.remove(dot) }
            }
        }
    }
}

@Composable
private fun LeavingShape(dot: Dot, x: Dp, shapes: BouncerShapes, onGone: () -> Unit) {
    val offset by animateDpAsState(x, tween(SHAPE_MS, easing = LINEAR_OUT_SLOW_IN), label = "dot")
    val scale by animateFloatAsState(
        mapOf(true to 0f, false to 1f).getValue(dot.isLeaving),
        tween(SHAPE_MS),
        label = "dot scale",
        finishedListener = { onGone.takeIf { dot.isLeaving }?.invoke() },
    )
    Shape(dot.shape, isPlayed = true, shapes = shapes, modifier = Modifier.offset(x = offset).scale(scale))
}

/** PinShapeHintingView: six outlines, each filled with its shape as its digit is typed. */
@Composable
private fun HintedShapes(count: Int, length: Int, shapes: BouncerShapes) {
    Row {
        (0 until length).forEach { position ->
            HintSlot(
                isFilled = position < count,
                shape = shapes.shapes.getOrElse(position % shapes.shapes.size.coerceAtLeast(1)) { 0 },
                shapes = shapes,
            )
        }
    }
}

@Composable
private fun HintSlot(isFilled: Boolean, shape: Int, shapes: BouncerShapes) {
    var wasFilled by remember { mutableStateOf(false) }
    LaunchedEffect(isFilled) { wasFilled = wasFilled || isFilled }
    val id = listOf(isFilled to shape, wasFilled to shapes.delete).firstOrNull { it.first }?.second ?: shapes.outline
    Shape(id, isPlayed = isFilled || wasFilled, shapes = shapes)
}

/** The keys 1 to 9 and then 0, in the pad's order (KeyguardPINView's mNumbers). */
private val PAD_DIGITS = "1234567890".toList()

/**
 * The digits of the pad's ten keys. Scrambled, as KeyguardPINView.updatePinScrambling does it
 * when the user turned on LineageOS's "scramble PIN layout": a new order each time the panel opens,
 * so the login screen never shows where this person's PIN sits on a fixed pad.
 */
@Composable
private fun rememberPadDigits(userId: Int, isScrambled: Boolean): List<Char> =
    remember(userId, isScrambled) { PAD_DIGITS.shuffled().takeIf { isScrambled } ?: PAD_DIGITS }

/** The bouncer's number pad: three columns, delete and enter on the last row. */
@Composable
private fun NumPad(digits: List<Char>, isEnabled: Boolean, onDigit: (Char) -> Unit, onDelete: () -> Unit, onEnter: (() -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        val size = minOf(KEY_SIZE, (maxWidth - KEY_GAP * 2) / 3)
        Column(verticalArrangement = Arrangement.spacedBy(KEY_GAP)) {
            digits.take(9).chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                    row.forEach { digit -> DigitKey(digit, size, isEnabled) { onDigit(digit) } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                ActionKey(Icons.AutoMirrored.Rounded.Backspace, stringResource(R.string.delete_digit), size, isEnabled, onDelete)
                DigitKey(digits.last(), size, isEnabled) { onDigit(digits.last()) }
                onEnter?.let { ActionKey(Icons.AutoMirrored.Rounded.KeyboardTab, stringResource(R.string.sign_in), size, isEnabled, it) }
                    ?: Box(Modifier.size(size))
            }
        }
    }
}

@Composable
private fun DigitKey(digit: Char, size: Dp, isEnabled: Boolean, onClick: () -> Unit) {
    val text = with(LocalDensity.current) { 32.dp.toSp() }
    Key(size, digit.toString(), isEnabled, onClick) { color ->
        Text(digit.toString(), color = color, fontSize = text)
    }
}

@Composable
private fun ActionKey(icon: ImageVector, label: String, size: Dp, isEnabled: Boolean, onClick: () -> Unit) {
    Key(size, label, isEnabled, onClick) { color -> Icon(icon, contentDescription = null, tint = color) }
}

/**
 * NumPadKey with NumPadAnimator: a circle that squares a little and takes the primary container
 * while pressed (33 ms), and eases back (300 ms).
 */
@Composable
private fun Key(size: Dp, label: String, isEnabled: Boolean, onClick: () -> Unit, content: @Composable (Color) -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    val colors = MaterialTheme.colorScheme
    val specs = mapOf(true to tween<Float>(33, easing = LinearEasing), false to tween<Float>(300, easing = STANDARD))
    val colorSpecs = mapOf(true to tween<Color>(33, easing = LinearEasing), false to tween<Color>(300, easing = STANDARD))
    val roundness by animateFloatAsState(mapOf(true to 25f, false to 50f).getValue(isPressed), specs.getValue(isPressed), label = "key")
    val normal = colorResource(com.android.internal.R.color.system_surface_effect_1_dark)
    val background by animateColorAsState(
        mapOf(true to colors.primaryContainer, false to normal).getValue(isPressed), colorSpecs.getValue(isPressed), label = "key color",
    )
    val ink = mapOf(true to colors.onPrimaryContainer, false to colors.onSurface).getValue(isPressed)
    val shape = RoundedCornerShape(percent = roundness.toInt())
    Box(
        Modifier
            .size(size)
            .focusRing(interactions, shape)
            .clip(shape)
            .background(background)
            .clickable(interactionSource = interactions, indication = null, enabled = isEnabled, onClickLabel = null, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        content(ink)
    }
}
