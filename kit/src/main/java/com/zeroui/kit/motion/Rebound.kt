package com.zeroui.kit.motion

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.util.lerp

/**
 * Global rebound damping knob (0 = bouncy, 50 = stock, 100 = stiff),
 * provided from settings at the theme root.
 */
val LocalMotionDamping: ProvidableCompositionLocal<Float> = compositionLocalOf { 0.5f }

/**
 * Maps [base] damping ratio through the [damping] knob: the knob lerps a
 * multiplier between 0.72x (bouncy) and 1.28x (stiff) around the stock value,
 * then the result is clamped to a sane spring range.
 */
fun reboundDampingRatio(base: Float, damping: Float): Float {
    val knob = if (damping.isNaN()) 0.5f else damping.coerceIn(0f, 1f)
    return (lerp(0.72f, 1.28f, knob) * base).coerceIn(0.25f, 1.25f)
}
