package com.zeroui.kit.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Decorative gradient blobs the glass surfaces refract when a page has no
 * wallpaper. Cheap radial gradients drawn straight into the background layer —
 * they exist so the glass has something to bend, not to be the subject.
 */
@Composable
fun rememberAuroraPhase(): Float {
    val transition = rememberInfiniteTransition(label = "aurora")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(28_000, easing = LinearEasing)),
        label = "auroraPhase",
    )
    return phase
}

private data class Blob(
    val cx: Float,
    val cy: Float,
    val r: Float,
    val orbit: Float,
    val speed: Float,
    val color: Color,
)

/** Draws four slowly orbiting blobs; call from a background layer's drawBehind. */
fun DrawScope.drawAurora(phase: Float, dark: Boolean) {
    val palette = if (dark) {
        listOf(
            Color(0xFF1B3A6B),
            Color(0xFF27AE60),
            Color(0xFF7C4DFF),
            Color(0xFF00B8D4),
        )
    } else {
        listOf(
            Color(0xFFBBD9FF),
            Color(0xFFC9F2D5),
            Color(0xFFDED4FF),
            Color(0xFFC7F0F7),
        )
    }
    val blobs = listOf(
        Blob(0.20f, 0.16f, 0.62f, 0.10f, 1.0f, palette[1]),
        Blob(0.86f, 0.28f, 0.52f, 0.12f, -1.35f, palette[2]),
        Blob(0.34f, 0.82f, 0.66f, 0.09f, 0.78f, palette[3]),
        Blob(0.92f, 0.88f, 0.48f, 0.08f, -0.62f, palette[1]),
    )
    blobs.forEach { blob ->
        val x = (blob.cx + cos(phase * blob.speed) * blob.orbit) * size.width
        val y = (blob.cy + sin(phase * blob.speed * 0.8f) * blob.orbit) * size.height
        val radius = blob.r * size.minDimension
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    blob.color.copy(alpha = if (dark) 0.45f else 0.55f),
                    blob.color.copy(alpha = 0.20f),
                    Color.Transparent,
                ),
                center = Offset(x, y),
                radius = radius,
            ),
            radius = radius,
            center = Offset(x, y),
        )
    }
}
