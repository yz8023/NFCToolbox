package com.zeroui.kit.glass

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The nine glass detail knobs (yz8023-style), clamped to the same ranges the
 * settings page exposes. Components read this through [LocalGlassTuning] and
 * scale their own baseline values proportionally, so moving one knob keeps the
 * relative hierarchy between surfaces intact.
 */
@Immutable
data class GlassTuning(
    val blurRadiusDp: Float = 8f,
    val refractionHeightDp: Float = 16f,
    val refractionAmountDp: Float = 24f,
    val tintAlpha: Float = 0.35f,
    val borderAlpha: Float = 1f,
    val vibrancy: Boolean = true,
    val chromaticAberration: Boolean = true,
    /** How much the theme colour tints the glass; 0 is neutral. */
    val primaryMix: Float = 0.12f,
) {
    /** Values coerced into the settings ranges; NaN falls back to the default. */
    fun clamped(): GlassTuning = GlassTuning(
        blurRadiusDp = clampedOrDefault(blurRadiusDp, 0f, 40f, Default.blurRadiusDp),
        refractionHeightDp = clampedOrDefault(refractionHeightDp, 0f, 80f, Default.refractionHeightDp),
        refractionAmountDp = clampedOrDefault(refractionAmountDp, 0f, 120f, Default.refractionAmountDp),
        tintAlpha = clampedOrDefault(tintAlpha, 0f, 1f, Default.tintAlpha),
        borderAlpha = clampedOrDefault(borderAlpha, 0f, 1f, Default.borderAlpha),
        vibrancy = vibrancy,
        chromaticAberration = chromaticAberration,
        primaryMix = clampedOrDefault(primaryMix, 0f, 1f, Default.primaryMix),
    )

    companion object {
        val Default = GlassTuning()
    }
}

private fun clampedOrDefault(value: Float, min: Float, max: Float, fallback: Float): Float =
    if (value.isNaN()) fallback else value.coerceIn(min, max)

/** Card material chosen in settings; provided once at the theme root. */
val LocalCardMaterial: ProvidableCompositionLocal<com.zeroui.kit.theme.CardMaterial> =
    staticCompositionLocalOf { com.zeroui.kit.theme.CardMaterial.Liquid }

/** Current glass tuning; provided once at the theme root. */
val LocalGlassTuning: ProvidableCompositionLocal<GlassTuning> =
    staticCompositionLocalOf { GlassTuning.Default }

/**
 * Glass tuning for the dock (liquid bottom bar), independent from
 * [LocalGlassTuning]; falls back to the stock values when the host does not
 * provide a dock-specific one.
 */
val LocalDockGlassTuning: ProvidableCompositionLocal<GlassTuning> =
    staticCompositionLocalOf { GlassTuning.Default }

/** Effective blur radius as a [Dp]. */
val GlassTuning.blurRadius: Dp get() = blurRadiusDp.dp

/** Scales a component's baseline blur by the knob ratio (guarded against a zero default). */
fun GlassTuning.scaledBlur(base: Dp): Dp {
    val def = GlassTuning.Default.blurRadiusDp
    if (def == 0f) return base
    return base * (blurRadiusDp / def)
}

/** Scales a component's baseline refraction height by the knob ratio. */
fun GlassTuning.scaledRefractionHeight(base: Dp): Dp {
    val def = GlassTuning.Default.refractionHeightDp
    if (def == 0f) return base
    return base * (refractionHeightDp / def)
}

/** Scales a component's baseline refraction amount by the knob ratio. */
fun GlassTuning.scaledRefractionAmount(base: Dp): Dp {
    val def = GlassTuning.Default.refractionAmountDp
    if (def == 0f) return base
    return base * (refractionAmountDp / def)
}
