package com.zeroui.kit.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.LayerBackdrop as LiquidLayer
import top.yukonga.miuix.kmp.blur.LayerBackdrop as BlurLayer

/**
 * Sampling layer that Liquid Glass surfaces refract.
 *
 * [layer] is the recorder (a box's content is committed into it via
 * [liquidSource]); [sampled] is what glass panels read. They differ only for
 * combined shells, where panels must see the background *and* the page content
 * while the recorder stays the content layer.
 */
@Stable
class LiquidBackdrop internal constructor(
    internal val layer: LiquidLayer,
    internal val sampled: Backdrop = layer,
)

/** Sampling layer that blurred surfaces read. */
@Stable
class BlurBackdrop internal constructor(internal val layer: BlurLayer)

/** Glass over [this] plus [other]: refracts both layers, records into this one. */
@Composable
fun LiquidBackdrop.plus(other: LiquidBackdrop): LiquidBackdrop {
    val combined = rememberCombinedBackdrop(sampled, other.sampled)
    return remember(combined) { LiquidBackdrop(layer, combined) }
}
