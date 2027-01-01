package com.zeroui.kit.theme

import androidx.compose.ui.graphics.Color
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import top.yukonga.miuix.kmp.theme.Colors

/**
 * GLOBAL dye scheme. The standard Monet mapping derives the neutral roles
 * (surfaces, cards, bars) from a near-gray palette, so picking a colour only
 * dyes accents. Here the neutral palettes KEEP the seed's hue with a visible
 * chroma, so surfaces themselves carry the colour and the whole interface is
 * dyed — what "global dye" is supposed to mean.
 *
 * Role->tone mapping mirrors miuix's monetColors (compose-miuix-ui,
 * Apache-2.0) so contrast behaviour stays consistent with the normal style.
 */
internal fun globalDyeColors(seed: Int, dark: Boolean): Colors {
    val hct = Hct.fromInt(seed)
    val hue = hct.hue
    // Surfaces keep the hue with a gentle, clearly visible chroma (18) and
    // variants a notch quieter (12) — dyed but not oversaturated. The primary
    // palette keeps the seed colour's own vividness.
    val neutral = TonalPalette.fromHueAndChroma(hue, 18.0)
    val neutralVariant = TonalPalette.fromHueAndChroma(hue, 12.0)
    val primaryPalette = TonalPalette.fromHueAndChroma(hue, hct.chroma.coerceAtLeast(48.0))
    val secondaryPalette = TonalPalette.fromHueAndChroma(hue, 16.0)
    val tertiaryPalette = TonalPalette.fromHueAndChroma((hue + 60.0) % 360.0, 24.0)
    val errorPalette = TonalPalette.fromHueAndChroma(25.0, 84.0)

    fun TonalPalette.color(light: Int, darkTone: Int): Color = Color(tone(if (dark) darkTone else light).toInt())

    val primary = primaryPalette.color(42, 78)
    val onPrimary = primaryPalette.color(100, 14)
    val disabledPrimary = neutral.color(90, 24)
    val disabledForeground = neutral.color(72, 43)
    val onSurface = neutral.color(10, 94)
    val surfaceContainer = neutral.color(94, 15)
    val surfaceContainerHigh = neutral.color(92, 17)
    val surfaceContainerHighest = neutral.color(87, 22)
    val onSurfaceVariant = neutralVariant.color(42, 77)

    return Colors(
        primary = primary,
        onPrimary = onPrimary,
        primaryVariant = primaryPalette.color(36, 85),
        onPrimaryVariant = onPrimary,
        error = errorPalette.color(40, 80),
        onError = errorPalette.color(100, 20),
        errorContainer = errorPalette.color(92, 28),
        onErrorContainer = errorPalette.color(15, 94),
        disabledPrimary = disabledPrimary,
        disabledOnPrimary = disabledForeground,
        disabledPrimaryButton = disabledPrimary,
        disabledOnPrimaryButton = disabledForeground,
        disabledPrimarySlider = neutral.color(83, 32),
        primaryContainer = primaryPalette.color(90, 32),
        onPrimaryContainer = primaryPalette.color(15, 94),
        secondary = neutralVariant.color(88, 32),
        onSecondary = neutralVariant.color(47, 78),
        secondaryVariant = surfaceContainerHigh,
        onSecondaryVariant = onSurface,
        disabledSecondary = neutral.color(91, 21),
        disabledOnSecondary = disabledForeground,
        disabledSecondaryVariant = neutral.color(95, 14),
        disabledOnSecondaryVariant = disabledForeground,
        secondaryContainer = neutral.color(90, 25),
        onSecondaryContainer = neutral.color(68, 50),
        secondaryContainerVariant = secondaryPalette.color(86, 35),
        onSecondaryContainerVariant = secondaryPalette.color(25, 90),
        tertiaryContainer = tertiaryPalette.color(91, 29),
        onTertiaryContainer = tertiaryPalette.color(22, 91),
        tertiaryContainerVariant = tertiaryPalette.color(86, 35),
        background = neutral.color(98, 6),
        onBackground = onSurface,
        onBackgroundVariant = primary,
        surface = neutral.color(97, 7),
        onSurface = onSurface,
        surfaceVariant = neutral.color(89, 9),
        onSurfaceSecondary = onSurface.copy(alpha = 0.8f),
        onSurfaceVariantSummary = onSurface.copy(alpha = 0.65f),
        onSurfaceVariantActions = onSurface.copy(alpha = 0.45f),
        disabledOnSurface = disabledForeground,
        surfaceContainer = surfaceContainer,
        onSurfaceContainer = onSurface,
        onSurfaceContainerVariant = onSurfaceVariant,
        surfaceContainerHigh = surfaceContainerHigh,
        onSurfaceContainerHigh = onSurfaceVariant,
        surfaceContainerHighest = surfaceContainerHighest,
        onSurfaceContainerHighest = onSurface,
        outline = neutralVariant.color(54, 57),
        dividerLine = neutral.color(83, 25),
        windowDimming = Color.Black.copy(alpha = if (dark) 0.6f else 0.3f),
        sliderKeyPoint = neutralVariant.color(65, 55).copy(alpha = 0.3f),
        sliderKeyPointForeground = primaryPalette.color(70, 62),
        sliderBackground = onSurface.copy(alpha = if (dark) 0.15f else 0.06f),
    )
}
