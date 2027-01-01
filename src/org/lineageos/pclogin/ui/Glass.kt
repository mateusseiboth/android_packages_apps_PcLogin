package org.lineageos.pclogin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import kotlin.math.roundToInt

/** How the glass surfaces look now: frosted when the system blurs windows, solid otherwise. */
data class GlassLook(val isBlurred: Boolean = false, val isHighContrast: Boolean = false)

val LocalGlassLook = compositionLocalOf { GlassLook() }

/**
 * The fade of the glass surfaces below, for the blur to follow: the blur is a region of the window,
 * so a parent's graphicsLayer alpha never reaches it (the cards behind an open panel kept their
 * frosted shapes, #606).
 */
val LocalGlassOpacity = compositionLocalOf<() -> Float> { { 1f } }

/**
 * How dense a glass surface is: the taskbar's bar for cards and the toolbar, its app library for
 * the panel and the menus (PcBar GLASS_ALPHA_DARK, GLASS_PANEL_ALPHA_DARK).
 */
enum class GlassTone(val frostedAlpha: Float) { BAR(0.55f), PANEL(0.65f), OUTLINED(0.25f) }

/** The same surfaces without blur: solid enough to read on any wallpaper. */
private const val SOLID_ALPHA = 0.9f

/** The taskbar's blur radius behind frosted surfaces (PcBar GLASS_BLUR_DP). */
private val BLUR_RADIUS = 48.dp

private val EDGE = Color.White.copy(alpha = 0.13f)
private val DASHED_EDGE = Color.White.copy(alpha = 0.3f)

private class Look(val alpha: Float, val edge: Color, val edgeWidth: Dp, val isFrosted: Boolean)

/** First match wins: high contrast is solid black with a white edge. */
private fun readLook(look: GlassLook, tone: GlassTone): Look = listOf(
    look.isHighContrast to Look(1f, Color.White, 2.dp, isFrosted = false),
    look.isBlurred to Look(tone.frostedAlpha, EDGE, 1.dp, isFrosted = true),
).firstOrNull { it.first }?.second ?: Look(SOLID_ALPHA, EDGE, 1.dp, isFrosted = false)

/**
 * A frosted glass surface of [corner] radius over the wallpaper: the screen behind it blurred (a
 * blur region of the window, as the taskbar draws), the palette's dark secondary tone over it and
 * a thin light edge. [opacity] is the surface's own fade, which the blur follows.
 */
@Composable
fun Modifier.glass(
    corner: Dp,
    tone: GlassTone,
    isDashed: Boolean = false,
    opacity: () -> Float = LocalGlassOpacity.current,
): Modifier {
    val look = readLook(LocalGlassLook.current, tone)
    val shape = RoundedCornerShape(corner)
    val tint = colorResource(android.R.color.system_accent2_900)
    val base = mapOf(true to Color.Black, false to tint).getValue(LocalGlassLook.current.isHighContrast)
    val blur = rememberBlur().takeIf { look.isFrosted }
    val radius = with(LocalDensity.current) { BLUR_RADIUS.toPx().roundToInt() }
    rememberBlurFade(blur, opacity)
    return this
        .drawBehind {
            blur ?: return@drawBehind
            blur.setBlurRadius(radius)
            blur.setCornerRadius(corner.toPx())
            blur.alpha = blurAlpha(opacity())
            blur.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
            drawIntoCanvas { blur.draw(it.nativeCanvas) }
        }
        .clip(shape)
        .background(base.copy(alpha = look.alpha), shape)
        .then(edge(look, shape, isDashed))
}

/** The light edge; dashed for the cards that add someone, brighter so it reads as a line. */
private fun edge(look: Look, shape: RoundedCornerShape, isDashed: Boolean): Modifier {
    val dashedColor = mapOf(true to look.edge, false to DASHED_EDGE).getValue(look.edge == Color.White)
    val edges = mapOf(
        true to Modifier.dashedEdge(shape, dashedColor, look.edgeWidth),
        false to Modifier.border(look.edgeWidth, look.edge, shape),
    )
    return edges.getValue(isDashed)
}

private fun blurAlpha(opacity: Float): Int = (opacity.coerceIn(0f, 1f) * 255).roundToInt()

/**
 * Sets the blur's alpha as [opacity] changes, not only while drawing: a layer faded to 0 is no longer
 * drawn, and the region would stay at its last alpha. Alpha 0 takes the region off the window.
 */
@Composable
private fun rememberBlurFade(blur: BackgroundBlurDrawable?, opacity: () -> Float) {
    val current = rememberUpdatedState(opacity)
    LaunchedEffect(blur) {
        blur ?: return@LaunchedEffect
        snapshotFlow { blurAlpha(current.value()) }.collect { blur.alpha = it }
    }
}

/** A blur region of this window, removed when the surface leaves the screen. */
@Composable
private fun rememberBlur(): BackgroundBlurDrawable? {
    val viewRoot = LocalView.current.viewRootImpl
    val context = LocalContext.current
    val blur = remember(viewRoot, context) { viewRoot?.createBackgroundBlurDrawable() }
    DisposableEffect(blur) { onDispose { blur?.setVisible(false, false) } }
    return blur
}
