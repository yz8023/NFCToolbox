package com.zeroui.kit.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import com.zeroui.kit.theme.ProvideContentColor
import com.zeroui.kit.motion.LocalPressFeedbackScale
import com.zeroui.kit.motion.pressScale
import com.zeroui.kit.glass.LocalCardGlass
import com.zeroui.kit.glass.LocalGlassTuning
import com.zeroui.kit.glass.blurRadius
import com.zeroui.kit.glass.liquidGlassOver
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.zeroui.kit.theme.isMaterial
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.Text as MaterialText
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton

/** Visual emphasis of a button. */
enum class ButtonVariant { Primary, Secondary }

/**
 * Button with slot content.
 *
 * @param containerColor Overrides the variant's container color when specified.
 * @param contentColor Overrides the variant's content color when specified.
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: ButtonVariant = ButtonVariant.Secondary,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
    content: @Composable RowScope.() -> Unit,
) {
    if (!isMaterial()) {
        val base = if (variant == ButtonVariant.Primary) {
            ButtonDefaults.buttonColorsPrimary()
        } else {
            ButtonDefaults.buttonColors()
        }
        // Glass buttons (reference style): every button refracts the backdrop —
        // a caller-provided container colour becomes the glass dye instead of
        // opting out. Tinted glass, never a solid slab; no ripple.
        if (LocalCardGlass.current?.liquid != null) {
            val interaction = remember { MutableInteractionSource() }
            Row(
                modifier = modifier
                    .pressScale(interaction, LocalPressFeedbackScale.current, enabled)
                    .glassButton(variant, cornerRadius, containerColor)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = enabled,
                        onClick = onClick,
                    )
                    .defaultMinSize(minWidth = minWidth, minHeight = minHeight)
                    .padding(insideMargin),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val scheme = MiuixTheme.colorScheme
                val resolvedContentColor = contentColor.takeOrElse {
                    if (variant == ButtonVariant.Primary) scheme.onPrimary else scheme.onSurface
                }
                ProvideContentColor(
                    if (enabled) resolvedContentColor else resolvedContentColor.copy(alpha = 0.45f),
                ) {
                    content()
                }
            }
            return
        }
        MiuixButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            cornerRadius = cornerRadius,
            minWidth = minWidth,
            minHeight = minHeight,
            colors = base.copy(
                color = containerColor.takeOrElse { base.color },
                contentColor = contentColor.takeOrElse { base.contentColor },
            ),
            insideMargin = insideMargin,
            content = content,
        )
        return
    }
    when {
        containerColor.isSpecified || contentColor.isSpecified -> MaterialButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = MaterialButtonDefaults.buttonColors(
                containerColor = containerColor,
                contentColor = contentColor,
            ),
            content = content,
        )
        variant == ButtonVariant.Primary -> MaterialButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
        else -> FilledTonalButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    }
}

/** Button with a single text label. */
@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: ButtonVariant = ButtonVariant.Secondary,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
    textStyle: TextStyle? = null,
) {
    if (!isMaterial()) {
        val base = if (variant == ButtonVariant.Primary) {
            ButtonDefaults.textButtonColorsPrimary()
        } else {
            ButtonDefaults.textButtonColors()
        }
        if (LocalCardGlass.current?.liquid != null) {
            val interaction = remember { MutableInteractionSource() }
            val scheme = MiuixTheme.colorScheme
            Row(
                modifier = modifier
                    .heightIn(min = minHeight)
                    .pressScale(interaction, LocalPressFeedbackScale.current, enabled)
                    .glassButton(variant, cornerRadius, containerColor)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = enabled,
                        onClick = onClick,
                    )
                    .defaultMinSize(minWidth = minWidth)
                    .padding(insideMargin),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = text,
                    style = textStyle ?: MiuixTheme.textStyles.main,
                    color = contentColor.takeOrElse {
                        if (variant == ButtonVariant.Primary) scheme.onPrimary else scheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            return
        }
        MiuixTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            cornerRadius = cornerRadius,
            minWidth = minWidth,
            minHeight = minHeight,
            colors = base.copy(
                color = containerColor.takeOrElse { base.color },
                textColor = contentColor.takeOrElse { base.textColor },
            ),
            insideMargin = insideMargin,
            textStyle = textStyle,
        )
        return
    }
    val sized = modifier.heightIn(min = minHeight)
    val label: @Composable RowScope.() -> Unit = {
        MaterialText(
            text = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle ?: androidx.compose.material3.LocalTextStyle.current,
        )
    }
    when {
        containerColor.isSpecified || contentColor.isSpecified -> MaterialButton(
            onClick = onClick,
            modifier = sized,
            enabled = enabled,
            colors = MaterialButtonDefaults.buttonColors(
                containerColor = containerColor,
                contentColor = contentColor,
            ),
            contentPadding = insideMargin,
            content = label,
        )
        variant == ButtonVariant.Primary -> MaterialButton(
            onClick = onClick,
            modifier = sized,
            enabled = enabled,
            contentPadding = insideMargin,
            content = label,
        )
        else -> FilledTonalButton(
            onClick = onClick,
            modifier = sized,
            enabled = enabled,
            contentPadding = insideMargin,
            content = label,
        )
    }
}

/** Icon button; [backgroundColor] selects the filled form. */
@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backgroundColor: Color = Color.Unspecified,
    holdDownState: Boolean = false,
    cornerRadius: Dp = IconButtonDefaults.CornerRadius,
    minHeight: Dp = IconButtonDefaults.MinHeight,
    minWidth: Dp = IconButtonDefaults.MinWidth,
    content: @Composable () -> Unit,
) {
    if (!isMaterial()) {
        MiuixIconButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            holdDownState = holdDownState,
            backgroundColor = backgroundColor,
            cornerRadius = cornerRadius,
            minHeight = minHeight,
            minWidth = minWidth,
            content = content,
        )
        return
    }
    if (backgroundColor.isSpecified && backgroundColor != Color.Transparent) {
        FilledTonalIconButton(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
    } else {
        MaterialIconButton(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
    }
}

/**
 * Glass surface for buttons: secondary neutral, primary lightly dyed with
 * the theme colour (adjustable micro-mix through [GlassTuning.primaryMix]).
 */
@Composable
private fun Modifier.glassButton(
    variant: ButtonVariant,
    cornerRadius: Dp,
    dye: Color = Color.Unspecified,
): Modifier {
    val liquid = LocalCardGlass.current?.liquid ?: return this
    val tuning = LocalGlassTuning.current
    val scheme = MiuixTheme.colorScheme
    val tint = dye.takeOrElse {
        if (variant == ButtonVariant.Primary) scheme.primary else scheme.surfaceContainerHigh
    }
    val tintAlpha = if (dye.isSpecified) {
        0.72f
    } else if (variant == ButtonVariant.Primary) {
        0.78f
    } else {
        (tuning.tintAlpha + 0.22f).coerceIn(0.62f, 0.88f)
    }
    return liquidGlassOver(
        backdrop = liquid.sampled,
        shape = { RoundedCornerShape(cornerRadius) },
        tint = tint,
        blurRadius = tuning.blurRadius,
        refractionHeight = (tuning.refractionHeightDp * 0.65f).dp,
        refractionAmount = (tuning.refractionAmountDp * 0.65f).dp,
        intensity = 1f,
        vibrancy = tuning.vibrancy,
        chromaticAberration = false,
        tintAlpha = tintAlpha,
        highlightAlpha = (tuning.borderAlpha * 0.55f).coerceIn(0.15f, 0.65f),
        shadow = null,
    )
}
