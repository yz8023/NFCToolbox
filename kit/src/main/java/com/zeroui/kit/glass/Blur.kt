package com.zeroui.kit.glass

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.LocalBlurEnabled
import com.zeroui.kit.theme.LocalTopBarBlur
import com.zeroui.kit.theme.isMaterial
import com.zeroui.kit.components.TopBarScroll
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TopBarBlurFadeDistance = 48.dp

/** True when AGSL runtime shaders are available. */
// RuntimeShader only exists from API 33, whatever the library check says.
fun shaderUsable(): Boolean =
    isRuntimeShaderSupported() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Whether bottom bars blur their backdrop; provided from the wallpaper settings. */
val LocalBottomBarBlur = staticCompositionLocalOf { true }

/** Sampling layer for floating bars; null when blur is off or not available. */
@Composable
fun rememberBlurBackdrop(): BlurBackdrop? {
    if (!LocalBlurEnabled.current || !shaderUsable() || isMaterial()) return null
    val base = MiuixTheme.colorScheme.surface
    val layer = rememberLayerBackdrop {
        // Content does not paint every pixel. Without a solid base the blur would
        // sample transparency wherever it left a gap.
        drawRect(base)
        drawContent()
    }
    return remember(layer) { BlurBackdrop(layer) }
}

/**
 * Sampling layer for the app chrome (top bar and navigation bars).
 *
 * Records the base color, the page image (the scaffold paints it outside this
 * layer, so it is repainted here) and the page content, so bars can blur or
 * frost over whatever is actually behind them. Available whenever top-bar
 * blur is on, frosted glass is on, or the page has a wallpaper — a wallpaper
 * must never be hidden behind an opaque white bar.
 */
@Composable
fun rememberChromeBackdrop(): BlurBackdrop? {
    val page = LocalPageBackground.current
    val wanted = LocalTopBarBlur.current || LocalBlurEnabled.current || page != null
    // Material keeps its tonal bar only when there is no wallpaper; over one the
    // bar floats like every other style so nothing hides the image behind a sheet.
    if (!wanted || !shaderUsable() || (isMaterial() && page == null)) return null
    val base = if (isMaterial()) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MiuixTheme.colorScheme.surface
    }
    // rememberLayerBackdrop keys its instance on the graphics layer and reads
    // the draw lambda through rememberUpdatedState, so a fresh closure per
    // recomposition never rebuilds or re-records the layer. Recording happens
    // only when the captured content actually draws — i.e. when the wallpaper
    // bitmap behind the bars changes, not when settings ticks merely move
    // alpha/dim (card opacity, blur sliders) and rebuild the page background.
    val layer = rememberLayerBackdrop {
        drawRect(base)
        page?.let { drawPageBackground(it, base) }
        drawContent()
    }
    return remember(layer) { BlurBackdrop(layer) }
}

/** Sampling layer for the top bar blur; null when it is off or not available. */
@Composable
fun rememberTopBarBackdrop(): BlurBackdrop? = rememberChromeBackdrop()

/** Transparent with a sampling layer, unspecified without one. */
fun topBarColor(backdrop: BlurBackdrop?): Color =
    if (backdrop != null) Color.Transparent else Color.Unspecified

/** Records this content into [backdrop]; returns the receiver when it is null. */
fun Modifier.topBarBlurSource(backdrop: BlurBackdrop?): Modifier =
    if (backdrop == null) this else layerBackdrop(backdrop.layer)

/** Records this content into [backdrop]; returns the receiver when it is null. */
fun Modifier.blurSource(backdrop: BlurBackdrop?): Modifier =
    if (backdrop == null) this else layerBackdrop(backdrop.layer)

/** Draws a progressive blur behind [content] that fades in with the scroll offset. */
@Composable
fun BlurredTopBar(
    backdrop: BlurBackdrop?,
    scrollBehavior: TopBarScroll?,
    content: @Composable () -> Unit,
) {
    if (backdrop == null || !LocalTopBarBlur.current) {
        // Toggle off: the bar stays transparent and the wallpaper reads crisp.
        content()
        return
    }
    val colors = BlurDefaults.blurColors(
        blendColors = listOf(BlendColorEntry(color = MiuixTheme.colorScheme.surface.copy(alpha = 0.3f))),
    )
    val ready = rememberAfterFirstFrame()
    Box {
        if (ready) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        // Nothing sits under the bar until the list moves, so the blur
                        // fades in over TopBarBlurFadeDistance instead of popping.
                        alpha = scrollBehavior?.behavior?.state
                            ?.let { (-it.contentOffset / TopBarBlurFadeDistance.toPx()).coerceIn(0f, 1f) }
                            ?: 1f
                    }
                    .progressiveTextureBlur(
                        backdrop = backdrop.layer,
                        shape = RectangleShape,
                        blurRadius = 10f,
                        gradient = ProgressiveBlur.Top.copy(curve = 2.2f),
                        colors = colors,
                    ),
            )
        }
        content()
    }
}

/** False until the first frame of this composition has been drawn. */
@Composable
private fun rememberAfterFirstFrame(): Boolean {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        ready = true
    }
    return ready
}

/** Applies blur from [backdrop] with a [tint]; returns the receiver when it is null. */
fun Modifier.frostedGlass(
    backdrop: BlurBackdrop?,
    shape: Shape,
    tint: Color,
    blurRadius: Float = 25f,
    gradient: ProgressiveBlur? = null,
): Modifier = if (backdrop == null) {
    this
} else {
    val colors = BlurColors(blendColors = listOf(BlendColorEntry(color = tint)))
    if (gradient == null) {
        textureBlur(
            backdrop = backdrop.layer,
            shape = shape,
            blurRadius = blurRadius,
            colors = colors,
        )
    } else {
        progressiveTextureBlur(
            backdrop = backdrop.layer,
            shape = shape,
            blurRadius = blurRadius,
            gradient = gradient,
            colors = colors,
        )
    }
}

/** Continuous-curvature corner shape. */
@Composable
fun rememberSquircleShape(cornerRadius: Dp): Shape {
    val squircle = isSquircleEnabled() && shaderUsable()
    return remember(cornerRadius, squircle) { SquircleShape(cornerRadius, squircle) }
}

/** Squircle shape that keeps the outline of the last requested size and density. */
private class SquircleShape(private val cornerRadius: Dp, private val squircle: Boolean) : Shape {
    private var cachedSize = Size.Unspecified
    private var cachedDensity = Float.NaN
    private var cachedOutline: Outline? = null

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        // Building the squircle path is the costly part, and the outline gets asked
        // for again at the same size far more often than the size changes.
        cachedOutline?.let { if (size == cachedSize && density.density == cachedDensity) return it }
        val outline = Outline.Generic(
            Path().apply {
                addSquircleRect(
                    width = size.width,
                    height = size.height,
                    cornerRadius = with(density) { cornerRadius.toPx() },
                    squircleEnabled = squircle,
                )
            },
        )
        cachedSize = size
        cachedDensity = density.density
        cachedOutline = outline
        return outline
    }
}
