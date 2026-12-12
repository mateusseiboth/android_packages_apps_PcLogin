package org.lineageos.pclogin.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lineageos.pclogin.UserAvatars

/** Text straight on the wallpaper (clock, title): white with a soft shadow, readable on any picture. */
fun TextStyle.onWallpaper(): TextStyle = copy(
    color = Color.White,
    shadow = Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, 2f), blurRadius = 24f),
)

/** The green dot of a running session. */
val SESSION_OPEN = Color(0xFF8BD5A5)

/**
 * The keyboard focus of the PC apps: a thick primary outline (the Installer's tiles), only while
 * [interactions] has the focus, so a mouse click leaves no ring.
 */
@Composable
fun Modifier.focusRing(interactions: InteractionSource, shape: Shape): Modifier {
    val isFocused by interactions.collectIsFocusedAsState()
    val color = mapOf(true to MaterialTheme.colorScheme.primary, false to Color.Transparent).getValue(isFocused)
    return border(3.dp, color, shape)
}

/** A dashed edge, for the cards that add someone instead of being someone. */
fun Modifier.dashedEdge(shape: Shape, color: Color, width: Dp): Modifier = drawBehind {
    val stroke = Stroke(width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
    drawOutline(shape.createOutline(size, layoutDirection, this), color, style = stroke)
}

/** A user's picture in a circle, loaded off the main thread. */
@Composable
fun Avatar(userId: Int, size: Dp, avatars: UserAvatars, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(initialValue = null, userId) {
        value = withContext(Dispatchers.IO) { avatars.load(userId) }
    }
    val shaped = modifier.size(size).clip(CircleShape)
    bitmap?.let {
        Image(it.asImageBitmap(), contentDescription = null, modifier = shaped, contentScale = ContentScale.Crop)
    } ?: Box(shaped.background(MaterialTheme.colorScheme.surfaceContainerHighest))
}

/** The round picture of guest and add cards: an icon on a light circle. */
@Composable
fun IconAvatar(icon: ImageVector, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(size * 0.4f))
    }
}
