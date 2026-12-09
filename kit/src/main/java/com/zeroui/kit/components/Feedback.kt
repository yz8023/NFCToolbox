package com.zeroui.kit.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Empty / loading / error state cards plus one-line banners. All of them sit
 * on the standard [Card] so they inherit the active material (solid, frosted
 * or liquid glass).
 */
@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    accent: Color = Color.Unspecified,
    action: @Composable ColumnScope.() -> Unit = {},
) {
    val scheme = MiuixTheme.colorScheme
    val resolved = if (accent.isSpecified) accent else scheme.primary
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BreathingRings(resolved)
            Text(
                text = title,
                fontSize = MiuixTheme.textStyles.title2.fontSize,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
            )
            Text(
                text = message,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                color = scheme.onSurfaceVariantSummary,
            )
            action()
        }
    }
}

@Composable
fun LoadingState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val transition = rememberInfiniteTransition(label = "shimmer")
            val shimmer by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                label = "shimmer",
            )
            SkeletonLine(widthFraction = 0.5f, alpha = shimmer)
            SkeletonLine(widthFraction = 0.8f, alpha = shimmer * 0.8f)
            Text(
                text = title,
                fontSize = MiuixTheme.textStyles.title2.fontSize,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
            )
            Text(
                text = message,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                color = scheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
fun ErrorState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: @Composable ColumnScope.() -> Unit = {},
) {
    val scheme = MiuixTheme.colorScheme
    val danger = Color(0xFFE5484D)
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(danger.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "!",
                    fontSize = MiuixTheme.textStyles.title2.fontSize,
                    fontWeight = FontWeight.SemiBold,
                    color = danger,
                )
            }
            Text(
                text = title,
                fontSize = MiuixTheme.textStyles.title2.fontSize,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
            )
            Text(
                text = message,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                color = scheme.onSurfaceVariantSummary,
            )
            action()
        }
    }
}

@Composable
fun InfoBanner(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = Color.Unspecified,
) {
    val scheme = MiuixTheme.colorScheme
    val resolved = if (accent.isSpecified) accent else scheme.primary
    Banner(
        text = text,
        container = resolved.copy(alpha = 0.12f),
        content = resolved,
        modifier = modifier,
    )
}

@Composable
fun SuccessBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
    val green = Color(0xFF27AE60)
    Banner(text = text, container = green.copy(alpha = 0.12f), content = green, modifier = modifier)
}

@Composable
fun OfflineBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
    val orange = Color(0xFFFFA000)
    Banner(text = text, container = orange.copy(alpha = 0.12f), content = orange, modifier = modifier)
}

@Composable
private fun Banner(
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(container)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(content),
        )
        Spacer(Modifier.size(10.dp))
        Text(
            text = text,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
            color = content,
        )
    }
}

/** Two concentric rings that gently breathe; used by [EmptyState]. */
@Composable
private fun BreathingRings(accent: Color) {
    val transition = rememberInfiniteTransition(label = "rings")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600)),
        label = "phase",
    )
    Canvas(modifier = Modifier.size(72.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val base = size.minDimension / 2f
        for (i in 0..1) {
            val p = ((phase + i * 0.5f) % 1f)
            val radius = base * (0.55f + 0.4f * p)
            drawCircle(
                color = accent.copy(alpha = (1f - p) * 0.5f),
                radius = radius,
                center = center,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        drawCircle(color = accent.copy(alpha = 0.9f), radius = base * 0.28f, center = center)
    }
}

/** One shimmer placeholder line. */
@Composable
private fun SkeletonLine(widthFraction: Float, alpha: Float) {
    val scheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(12.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(scheme.onSurfaceVariantSummary.copy(alpha = alpha.coerceIn(0.05f, 1f))),
    )
}
