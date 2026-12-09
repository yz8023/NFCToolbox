package com.zeroui.kit.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import com.zeroui.kit.theme.LocalIsDark
import com.zeroui.kit.theme.isMaterial
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * App-wide glass shell: draws the background (wallpaper, aurora decoration or
 * plain surface) into a single sampling layer and provides it through
 * [LocalCardGlass], so every card, toggle, slider and page in the app refracts
 * the same backdrop — the way the reference template does it, instead of a
 * dock-only material.
 *
 * @param page Wallpaper image for the background layer; null draws the aurora
 *   decoration so the glass always has something to bend.
 * @param liquidEnabled Liquid Glass style is active.
 * @param frostedEnabled Frosted style is active.
 */
@Composable
fun ShellGlassHost(
    page: PageBackground?,
    liquidEnabled: Boolean,
    frostedEnabled: Boolean,
    content: @Composable () -> Unit,
) {
    val base = if (isMaterial()) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MiuixTheme.colorScheme.background
    }
    val dark = LocalIsDark.current
    val aurora = page == null && (liquidEnabled || frostedEnabled)
    val phase = if (aurora) rememberAuroraPhase() else 0f
    when {
        liquidEnabled && isLiquidGlassSupported() -> {
            val backdrop = rememberLiquidBackdrop()
            Box(Modifier.fillMaxSize().background(base)) {
                if (backdrop != null) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer()
                            .liquidSource(backdrop)
                            .drawBehind {
                                drawRect(base)
                                page?.let { drawPageBackground(it, base) }
                                if (aurora) drawAurora(phase, dark)
                            },
                    )
                    CompositionLocalProvider(LocalCardGlass provides CardGlass(liquid = backdrop)) {
                        content()
                    }
                } else {
                    content()
                }
            }
        }
        frostedEnabled && shaderUsable() -> {
            val layer = rememberLayerBackdrop()
            val backdrop = remember(layer) { BlurBackdrop(layer) }
            Box(Modifier.fillMaxSize().background(base)) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer()
                        .blurSource(backdrop)
                        .drawBehind {
                            drawRect(base)
                            page?.let { drawPageBackground(it, base) }
                            if (aurora) drawAurora(phase, dark)
                        },
                )
                CompositionLocalProvider(LocalCardGlass provides CardGlass(blur = backdrop)) {
                    content()
                }
            }
        }
        else -> {
            // Glass off but a wallpaper present: cards can still be frosted
            // (material pick), so record base + image into a blur layer.
            if (page != null) {
                val layer = rememberLayerBackdrop()
                val backdrop = remember(layer) { BlurBackdrop(layer) }
                Box(Modifier.fillMaxSize().background(base)) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer()
                            .blurSource(backdrop)
                            .drawBehind {
                                drawRect(base)
                                drawPageBackground(page, base)
                            },
                    )
                    CompositionLocalProvider(LocalCardGlass provides CardGlass(blur = backdrop)) {
                        content()
                    }
                }
            } else {
                Box(Modifier.fillMaxSize().background(base)) { content() }
            }
        }
    }
}
