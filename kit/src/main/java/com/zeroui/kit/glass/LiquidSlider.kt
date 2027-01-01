package com.zeroui.kit.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import com.zeroui.kit.theme.LocalIsDark
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt
import com.zeroui.kit.motion.reboundDampingRatio

@Composable
fun LiquidSlider(
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,

    onValueChangeFinished: (() -> Unit)? = null,
    backdrop: LiquidBackdrop? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    visibilityThreshold: Float = 0.001f,
    trackHeight: Dp = 6f.dp,
    knobWidth: Dp = 40f.dp,
    knobHeight: Dp = 24f.dp,

    tickCount: Int = 0,
    intensity: Float = 1f
) {
    val backdrop = backdrop ?: LocalCardGlass.current?.liquid
    val isLight = !LocalIsDark.current
    val accentColor = MiuixTheme.colorScheme.primary
    // Theme-derived greys: follow the active palette instead of hard-coded
    // values that clash with custom color schemes. On a glass card the track
    // stays faint so the refraction shows through instead of a dyed slot.
    val inGlass = LocalCardGlass.current != null
    val trackColor = MiuixTheme.colorScheme.onSurface.copy(
        alpha = when {
            inGlass -> if (isLight) 0.10f else 0.14f
            isLight -> 0.12f
            else -> 0.18f
        },
    )
    val tickColor = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isLight) 0.16f else 0.24f)

    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        val trackWidth = constraints.maxWidth

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val tuning = LocalGlassTuning.current

        val currentOnValueChange by rememberUpdatedState(onValueChange)
        val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
        val currentValue by rememberUpdatedState(value)

        // Stateless drag core (ported from the reference project): the shown
        // value follows the finger one-to-one while dragging and every frame
        // commits outward, so previews update live. The external echo only
        // drives the animation while idle. No draft state, no fighting loop —
        // the second drag can never lock up.
        var dragging by remember { mutableStateOf(false) }
        val dragScope = rememberCoroutineScope()
        val pressProgress = remember { Animatable(0f, 0.001f) }
        val knobAnim = remember(valueRange) {
            Animatable(currentValue().coerceIn(valueRange), visibilityThreshold)
        }

        LaunchedEffect(knobAnim) {
            snapshotFlow { currentValue() }.collectLatest { external ->
                if (!dragging && knobAnim.targetValue != external) {
                    knobAnim.animateTo(external)
                }
            }
        }
        LaunchedEffect(dragging) {
            pressProgress.animateTo(
                if (dragging) 1f else 0f,
                spring(reboundDampingRatio(1f, 0.5f), 300f, 0.001f),
            )
        }
        val progress = (knobAnim.value - valueRange.start) /
            (valueRange.endInclusive - valueRange.start)

        val trackBackdrop = rememberLayerBackdrop()
        val knobBackdrop = rememberBackdrop(trackBackdrop) { drawBackdrop ->
            scale(lerp(2f / 3f, 1f, pressProgress.value), lerp(0f, 1f, pressProgress.value)) {
                drawBackdrop()
            }
        }
        val effectiveBackdrop =
            if (backdrop != null) rememberCombinedBackdrop(backdrop.sampled, knobBackdrop) else knobBackdrop

        val dragModifier = Modifier.pointerInput(valueRange) {
            inspectDragGestures(
                onDragStart = { _ ->
                    dragging = true
                    dragScope.launch { knobAnim.snapTo(currentValue().coerceIn(valueRange)) }
                },
                onDragEnd = {
                    dragging = false
                    currentOnValueChange(knobAnim.value)
                    currentOnFinished?.invoke()
                },
                onDragCancel = {
                    dragging = false
                    currentOnValueChange(knobAnim.value)
                    currentOnFinished?.invoke()
                },
                onDrag = { _, dragAmount ->
                    if (dragAmount == Offset.Zero) return@inspectDragGestures
                    val span = valueRange.endInclusive - valueRange.start
                    val delta = span * (dragAmount.x / size.width)
                    val next = (if (isLtr) knobAnim.value + delta else knobAnim.value - delta)
                        .coerceIn(valueRange)
                    dragScope.launch { knobAnim.snapTo(next) }
                    currentOnValueChange(next)
                },
            )
        }

        Box(Modifier.fillMaxWidth().then(dragModifier), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.layerBackdrop(trackBackdrop)) {
                Box(
                    Modifier
                        .clip(Capsule())
                        .background(trackColor)
                        .pointerInput(valueRange, isLtr) {
                            detectTapGestures { position ->
                                val span = valueRange.endInclusive - valueRange.start
                                val delta = span * (position.x / trackWidth)
                                val target = (if (isLtr) valueRange.start + delta
                                else valueRange.endInclusive - delta).coerceIn(valueRange)
                                currentOnValueChange(target)
                                currentOnFinished?.invoke()
                            }
                        }
                        .height(trackHeight)
                        .fillMaxWidth()
                )

                Box(
                    Modifier
                        .clip(Capsule())
                        .background(accentColor)
                        .height(trackHeight)
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val width = (constraints.maxWidth * progress).roundToInt()
                            layout(width, placeable.height) { placeable.place(0, 0) }
                        }
                )

                if (tickCount > 0) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .drawBehind {
                                val r = 1.5f.dp.toPx()
                                val inset = size.width / (tickCount * 2f)
                                val step =
                                    if (tickCount > 1) (size.width - inset * 2f) / (tickCount - 1) else 0f
                                repeat(tickCount) { i ->
                                    drawCircle(
                                        color = tickColor,
                                        radius = r,
                                        center = Offset(inset + step * i, size.height / 2f)
                                    )
                                }
                            }
                    )
                }
            }

            Box(
                Modifier
                    .graphicsLayer {
                        translationX = (-size.width / 2f + trackWidth * progress)
                            .coerceIn(-size.width / 4f, trackWidth - size.width * 3f / 4f) *
                                if (isLtr) 1f else -1f
                    }
                    .drawBackdrop(
                        backdrop = effectiveBackdrop,
                        shape = { Capsule() },
                        effects = {
                            val press = pressProgress.value
                            blur(tuning.scaledBlur(8f.dp).toPx() * (1f - press) * intensity)
                            lens(
                                tuning.scaledRefractionHeight(10f.dp).toPx() * press * intensity,
                                tuning.scaledRefractionAmount(14f.dp).toPx() * press * intensity,
                                chromaticAberration = tuning.chromaticAberration,
                            )
                        },
                        highlight = {
                            Highlight.Ambient.copy(
                                width = Highlight.Ambient.width / 1.5f,
                                blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                                alpha = tuning.borderAlpha * pressProgress.value
                            )
                        },
                        shadow = { Shadow(radius = 4f.dp, color = Color.Black.copy(alpha = 0.05f)) },
                        innerShadow = {
                            InnerShadow(radius = 4f.dp * pressProgress.value, alpha = pressProgress.value)
                        },
                        layerBlock = {
                            val press = pressProgress.value
                            scaleX = 1f + 0.06f * press
                            scaleY = 1f + 0.06f * press
                        },
                        onDrawSurface = {
                            drawRect(Color.White.copy(alpha = 1f - pressProgress.value))
                        }
                    )
                    .size(knobWidth, knobHeight)
            )
        }
    }
}
