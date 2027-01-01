package com.zeroui.kit.components

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Painter that draws an arbitrary framework [Drawable].
 *
 * Compose's `painterResource` only accepts VectorDrawable XML assets and fully
 * rasterized images — it throws `IllegalArgumentException` for API-based XML
 * drawables such as `<adaptive-icon>` or `<layer-list>` (which is exactly what
 * `R.mipmap.ic_launcher*` resolves to on API 26+). This painter draws any
 * drawable through the framework canvas instead, so launcher icons, layer
 * lists and custom XML drawables are all safe to show in the UI.
 */
class DrawablePainter(private val drawable: Drawable) : Painter() {

    override val intrinsicSize: Size =
        if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
            Size(drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat())
        } else {
            Size.Unspecified
        }

    override fun DrawScope.onDraw() {
        val w = size.width.toInt().coerceAtLeast(0)
        val h = size.height.toInt().coerceAtLeast(0)
        drawable.setBounds(0, 0, w, h)
        drawIntoCanvas { canvas -> drawable.draw(canvas.nativeCanvas) }
    }
}

/**
 * Remembers a [DrawablePainter] for the given resource id. Safe for adaptive
 * icons, layer lists, vectors and bitmaps alike.
 */
@Composable
fun rememberDrawablePainter(id: Int): Painter {
    val context = LocalContext.current
    // Read the Configuration from LocalConfiguration so the read is
    // configuration-aware and recomposes on density/locale changes.
    val configuration = LocalConfiguration.current
    return remember(id, configuration) {
        val drawable = ContextCompat.getDrawable(context, id)?.mutate()
            ?: ColorDrawable(0)
        DrawablePainter(drawable)
    }
}
