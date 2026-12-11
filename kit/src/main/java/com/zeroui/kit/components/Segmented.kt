package com.zeroui.kit.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.zeroui.kit.glass.LocalGlassTuning
import com.zeroui.kit.glass.liquidGlass
import com.zeroui.kit.glass.LocalCardGlass
import com.zeroui.kit.glass.rememberLiquidBackdrop
import com.zeroui.kit.motion.LocalMotionDamping
import com.zeroui.kit.motion.reboundDampingRatio
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Liquid-glass segmented control. The thumb slides between [labels] with a
 * spring whose damping follows [LocalMotionDamping]; outside liquid glass the
 * track degrades to a solid capsule.
 */
@Composable
fun SegmentedTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (labels.isEmpty()) return

    val damping = LocalMotionDamping.current
    val tuning = LocalGlassTuning.current
    val ownBackdrop = rememberLiquidBackdrop()
    val backdrop = LocalCardGlass.current?.liquid ?: ownBackdrop
    val scheme = MiuixTheme.colorScheme
    var targetIndex by remember { mutableStateOf(selectedIndex) }
    val fraction = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex) {
        targetIndex = selectedIndex
    }
    LaunchedEffect(targetIndex, damping) {
        fraction.animateTo(
            targetIndex.toFloat(),
            spring(reboundDampingRatio(0.9f, damping), 500f, 0.001f),
        )
    }

    val trackModifier = if (backdrop != null) {
        Modifier.liquidGlass(
            backdrop = backdrop,
            shape = { Capsule() },
            tint = scheme.surfaceContainer,
            tintAlpha = tuning.tintAlpha * 0.6f,
            highlightAlpha = tuning.borderAlpha * 0.7f,
        )
    } else {
        Modifier.background(scheme.surfaceContainer.copy(alpha = 0.6f), Capsule())
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(Capsule())
            .then(trackModifier)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val t = (1f - abs(fraction.value - index)).coerceIn(0f, 1f)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(Capsule())
                    .background(scheme.primary.copy(alpha = t))
                    .graphicsLayer {
                        scaleX = 1f + 0.02f * t
                        scaleY = 1f + 0.02f * t
                    }
                    .semantics { role = Role.Tab }
                    .clickable {
                        if (index != selectedIndex) onSelected(index)
                    }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    fontWeight = if (selected) FontWeight.SemiBold else null,
                    color = if (t > 0.5f) scheme.onPrimary else scheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

private fun abs(value: Float): Float = if (value < 0f) -value else value
