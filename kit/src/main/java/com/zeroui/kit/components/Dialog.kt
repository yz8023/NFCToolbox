package com.zeroui.kit.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import com.zeroui.kit.motion.LocalShakeFeedback
import com.zeroui.kit.motion.reboundDampingRatio
import com.zeroui.kit.motion.impactShake
import com.zeroui.kit.R
import com.zeroui.kit.glass.LocalCardGlass
import com.zeroui.kit.glass.LocalGlassTuning
import com.zeroui.kit.glass.blurRadius
import com.zeroui.kit.glass.liquidGlassOver
import com.zeroui.kit.theme.DialogPosition
import com.zeroui.kit.theme.LocalDialogPosition
import com.zeroui.kit.theme.ProvideContentColor
import com.zeroui.kit.theme.isMaterial
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import androidx.compose.material3.Text as MaterialText
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowBottomSheet as MiuixWindowBottomSheet
import top.yukonga.miuix.kmp.window.WindowDialog as MiuixWindowDialog


/**
 * Hoists full-window overlays (dialogs, bottom sheets) to the app root, so
 * they render in the SAME window as the glass backdrop — a Compose `Dialog`
 * opens its own window and cannot sample layers recorded in the main window,
 * which would degrade glass to a flat tint (ported from the reference
 * project's GlassDialogHost).
 */
class GlassDialogHost {
    val items = mutableStateListOf<@Composable () -> Unit>()

    fun push(overlay: @Composable () -> Unit) {
        items.add(overlay)
    }

    fun remove(overlay: @Composable () -> Unit) {
        items.remove(overlay)
    }
}

/** Host of same-window glass overlays; provided once at the app root. */
val LocalGlassDialogHost = staticCompositionLocalOf { GlassDialogHost() }

/**
 * Renders [content] as a same-window overlay through [LocalGlassDialogHost]
 * while [show] is true; [onDismissFinished] fires once the overlay left the
 * host. Content is re-read every frame through rememberUpdatedState, so the
 * overlay always sees current state.
 */
@Composable
private fun GlassOverlayPresence(
    show: Boolean,
    onDismissFinished: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val host = LocalGlassDialogHost.current
    var wasShown by remember { mutableStateOf(false) }
    val finished by rememberUpdatedState(onDismissFinished)
    val currentContent by rememberUpdatedState(content)
    LaunchedEffect(show) {
        if (show) {
            wasShown = true
        } else if (wasShown) {
            wasShown = false
            finished?.invoke()
        }
    }
    if (!show) return
    DisposableEffect(Unit) {
        val overlay: @Composable () -> Unit = { currentContent() }
        host.push(overlay)
        onDispose { host.remove(overlay) }
    }
}

/** Dimmed dismiss scrim for same-window overlays. */
@Composable
private fun Modifier.overlayScrim(enabled: Boolean, onReject: () -> Unit): Modifier =
    this.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        enabled = enabled,
        onClick = onReject,
    )

private class OverlayShake { var trigger by mutableStateOf<Any?>(null) }

/** Entrance scale/alpha for glass windows. */
@Composable
private fun rememberWindowEntrance(): Pair<Animatable<Float, *>, Animatable<Float, *>> {
    val scale = remember { Animatable(0.88f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(180)) }
        launch { scale.animateTo(1f, spring(reboundDampingRatio(0.7f, 0.5f), 320f, 0.63f)) }
    }
    return scale to alpha
}

/** Dialog controlled by [show]; [onDismissFinished] runs after the exit animation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowDialog(
    show: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    dismissible: Boolean = true,
    onDismissRequest: (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (!isMaterial()) {
        val liquid = LocalCardGlass.current?.liquid
        val hostAvailable = liquid != null
        if (hostAvailable) {
            // Same-window glass overlay (reference implementation): a Compose
            // Dialog window cannot sample the main window's backdrop, so the
            // card would degrade to a tint. Rendered through the host at the
            // app root instead.
            val shake = remember { OverlayShake() }
            val entrance = rememberWindowEntrance()
            GlassOverlayPresence(show = show, onDismissFinished = onDismissFinished) {
                BackHandler(enabled = !dismissible) { shake.trigger = System.nanoTime() }
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .overlayScrim(enabled = dismissible) { onDismissRequest?.invoke() },
                    )
                    Column(
                        modifier = modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .graphicsLayer {
                                scaleX = entrance.first.value
                                scaleY = entrance.first.value
                                alpha = entrance.second.value
                            }
                            .impactShake(if (LocalShakeFeedback.current) shake.trigger else null)
                            .dialogGlass(24.dp)
                            .padding(24.dp),
                    ) {
                        if (!title.isNullOrEmpty()) {
                            MiuixText(
                                text = title,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        if (!summary.isNullOrEmpty()) {
                            MiuixText(
                                text = summary,
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(14.dp))
                        }
                        ProvideContentColor(MiuixTheme.colorScheme.onSurface) {
                            HighRefreshRateEffect()
                            content()
                        }
                    }
                }
            }
            return
        }
        // Explicit theme colors: the library defaults do not follow the
        // custom palette, which left dialogs stuck on stock white.
        MiuixWindowDialog(
            show = show,
            modifier = modifier,
            title = title,
            titleColor = MiuixTheme.colorScheme.onSurface,
            summary = summary,
            summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            backgroundColor = MiuixTheme.colorScheme.surface,
            onDismissRequest = onDismissRequest,
            onDismissFinished = onDismissFinished,
            largeScreen = if (LocalDialogPosition.current == DialogPosition.Center) true else null,
            content = {
                HighRefreshRateEffect()
                content()
            },
        )
        return
    }
    // BasicAlertDialog has no exit animation to wait for, so "finished" is reported
    // as soon as show drops. wasShown keeps it from firing on the first composition.
    var wasShown by remember { mutableStateOf(false) }
    val finished by rememberUpdatedState(onDismissFinished)
    LaunchedEffect(show) {
        if (show) {
            wasShown = true
        } else if (wasShown) {
            wasShown = false
            finished?.invoke()
        }
    }
    if (!show) return
    BasicAlertDialog(onDismissRequest = { onDismissRequest?.invoke() }, modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            ProvideContentColor(MaterialTheme.colorScheme.onSurface) {
                HighRefreshRateEffect()
                Column(modifier = Modifier.padding(24.dp)) {
                    if (!title.isNullOrEmpty()) {
                        MaterialText(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                    if (!summary.isNullOrEmpty()) {
                        MaterialText(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                    content()
                }
            }
        }
    }
}

/** Bottom sheet controlled by [show]; [onDismissFinished] runs after the exit animation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowBottomSheet(
    show: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    endAction: @Composable (() -> Unit)? = null,
    dismissible: Boolean = true,
    onDismissRequest: (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    allowDismiss: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!isMaterial()) {
        val liquid = LocalCardGlass.current?.liquid
        if (liquid != null) {
            // Same-window glass sheet: slides up through the app-root host so
            // it refracts the real backdrop, lifted above the gesture area.
            val shake = remember { OverlayShake() }
            GlassOverlayPresence(show = show, onDismissFinished = onDismissFinished) {
                BackHandler(enabled = !dismissible) { shake.trigger = System.nanoTime() }
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .overlayScrim(enabled = dismissible) { onDismissRequest?.invoke() },
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .impactShake(if (LocalShakeFeedback.current) shake.trigger else null)
                            .dialogGlassSheet()
                            .navigationBarsPadding()
                            .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 28.dp),
                    ) {
                        HighRefreshRateEffect()
                        if (title != null || startAction != null || endAction != null) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { startAction?.invoke() }
                                if (title != null) {
                                    MiuixText(
                                        text = title,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { endAction?.invoke() }
                            }
                            Spacer(Modifier.height(14.dp))
                        }
                        ProvideContentColor(MiuixTheme.colorScheme.onSurface) {
                            content()
                        }
                    }
                }
            }
            return
        }
        // Theme colors + a navigation-bar inset: without it the sheet
        // content sits low and its buttons end up under the gesture area.
        MiuixWindowBottomSheet(
            show = show,
            modifier = modifier,
            title = title,
            startAction = startAction,
            endAction = endAction,
            backgroundColor = MiuixTheme.colorScheme.surface,
            onDismissRequest = onDismissRequest,
            onDismissFinished = onDismissFinished,
            allowDismiss = allowDismiss,
        ) {
            Column(modifier = Modifier.navigationBarsPadding()) {
                HighRefreshRateEffect()
                content()
            }
        }
        return
    }
    // Basic state for the stock Material sheet.
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    var visible by remember { mutableStateOf(false) }
    val finished by rememberUpdatedState(onDismissFinished)
    LaunchedEffect(show) {
        if (show) {
            visible = true
        } else if (visible) {
            sheetState.hide()
            visible = false
            finished?.invoke()
        }
    }
    if (!visible) return
    ModalBottomSheet(
        onDismissRequest = { if (allowDismiss) onDismissRequest?.invoke() },
        modifier = modifier,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        ProvideContentColor(MaterialTheme.colorScheme.onSurface) {
            HighRefreshRateEffect()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
            ) {
                if (title != null || startAction != null || endAction != null) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { startAction?.invoke() }
                        if (title != null) {
                            MaterialText(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { endAction?.invoke() }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                content()
            }
        }
    }
}

/** Closes a managed window and runs an action after its exit animation. */
@Stable
class WindowCloser internal constructor(private val request: (() -> Unit) -> Unit) {
    /** Starts the exit animation and runs [then] when it ends. */
    fun close(then: () -> Unit = {}) = request(then)
}

/**
 * Visibility holder of a managed window.
 * An `if (visible) Dialog()` call site removes the dialog the instant its flag flips,
 * which skips the exit animation. This holds its own flag, plays the exit first and
 * only then tells the caller.
 */
@Stable
private class ManagedPresence(private val onDismiss: () -> Unit) {
    var show by mutableStateOf(true)
        private set
    private var pending: (() -> Unit)? = null

    val closer = WindowCloser { then ->
        // A second tap during the exit animation must not replace the pending action.
        if (show) {
            pending = then
            show = false
        }
    }

    fun dismiss() = closer.close(onDismiss)

    fun finished() {
        val action = pending ?: onDismiss
        pending = null
        action()
    }
}

@Composable
private fun rememberManagedPresence(onDismiss: () -> Unit): ManagedPresence {
    val current by rememberUpdatedState(onDismiss)
    return remember { ManagedPresence { current() } }
}

/** Dialog for `if (visible)` call sites; it owns its enter and exit animation. */
@Composable
fun ManagedDialog(
    onDismiss: () -> Unit,
    title: String? = null,
    summary: String? = null,
    dismissible: Boolean = true,
    content: @Composable WindowCloser.() -> Unit,
) {
    val presence = rememberManagedPresence(onDismiss)
    WindowDialog(
        show = presence.show,
        title = title,
        summary = summary,
        dismissible = dismissible,
        onDismissRequest = if (dismissible) ({ presence.dismiss() }) else null,
        onDismissFinished = { presence.finished() },
    ) {
        presence.closer.content()
    }
}

/** Bottom sheet for `if (visible)` call sites; it owns its enter and exit animation. */
@Composable
fun ManagedBottomSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    dismissible: Boolean = true,
    content: @Composable WindowCloser.() -> Unit,
) {
    val presence = rememberManagedPresence(onDismiss)
    WindowBottomSheet(
        show = presence.show,
        title = title,
        dismissible = dismissible,
        onDismissRequest = { presence.dismiss() },
        onDismissFinished = { presence.finished() },
        allowDismiss = dismissible,
    ) {
        presence.closer.content()
    }
}

/** Equal-width cancel and confirm buttons. */
@Composable
fun DialogButtons(
    confirmText: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    cancelText: String = stringResource(R.string.cancel),
    confirmEnabled: Boolean = true,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(text = cancelText, onClick = onCancel, modifier = Modifier.weight(1f))
        TextButton(
            text = confirmText,
            onClick = onConfirm,
            enabled = confirmEnabled,
            variant = ButtonVariant.Primary,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Confirmation dialog for `if (visible)` call sites. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String = stringResource(R.string.ok),
    dismissible: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ManagedDialog(onDismiss = onDismiss, title = title, summary = message, dismissible = dismissible) {
        DialogButtons(
            confirmText = confirmText,
            onConfirm = { close(onConfirm) },
            onCancel = { close(onDismiss) },
        )
    }
}

/** Text of a confirmation request. */
data class ConfirmRequest(
    val title: String,
    val message: String? = null,
    val confirmText: String,
)

/** Suspending confirmation requests, rendered by [ConfirmDialogHost]. */
@Stable
class ConfirmDialogState {
    internal var active by mutableStateOf<ActiveConfirm?>(null)
        private set

    /** Shows [request] and returns true when the user confirms. */
    suspend fun confirm(request: ConfirmRequest): Boolean {
        val answer = CompletableDeferred<Boolean>()
        val entry = ActiveConfirm(request, answer)
        // Only one dialog fits on screen. A newer request answers the older one with
        // "no" so its caller is not left suspended forever.
        active?.answer?.complete(false)
        active = entry
        try {
            return answer.await()
        } finally {
            // Also reached on cancellation, e.g. the caller's scope left the screen.
            if (active === entry) active = null
        }
    }
}

internal class ActiveConfirm(
    val request: ConfirmRequest,
    val answer: CompletableDeferred<Boolean>,
)

/** Renders the active request of [state]. */
@Composable
fun ConfirmDialogHost(state: ConfirmDialogState) {
    val entry = state.active ?: return
    ManagedDialog(
        onDismiss = { entry.answer.complete(false) },
        title = entry.request.title,
        summary = entry.request.message,
    ) {
        DialogButtons(
            confirmText = entry.request.confirmText,
            onConfirm = { close { entry.answer.complete(true) } },
            onCancel = { close { entry.answer.complete(false) } },
        )
    }
}

/**
 * Liquid glass card for windows (dialogs). Sampled from the app shell so the
 * dialog refracts the same backdrop as every other glass surface; a tinted
 * fallback keeps content readable when no glass backdrop is available.
 */
@Composable
private fun Modifier.dialogGlass(cornerRadius: Dp): Modifier {
    val liquid = LocalCardGlass.current?.liquid
    if (liquid == null) {
        return background(MiuixTheme.colorScheme.surface.copy(alpha = 0.92f), RoundedCornerShape(cornerRadius))
    }
    val tuning = LocalGlassTuning.current
    val scheme = MiuixTheme.colorScheme
    return liquidGlassOver(
        backdrop = liquid.sampled,
        shape = { RoundedCornerShape(cornerRadius) },
        // Dye dialogs/bubbles with the theme colour: lerp toward primary by
        // the user's mix so they follow the global dye, not just the neutral
        // surface.
        tint = lerp(scheme.surface, scheme.primary, tuning.primaryMix),
        blurRadius = tuning.blurRadius,
        refractionHeight = tuning.refractionHeightDp.dp,
        refractionAmount = tuning.refractionAmountDp.dp,
        intensity = 1f,
        vibrancy = tuning.vibrancy,
        chromaticAberration = tuning.chromaticAberration,
        tintAlpha = (tuning.tintAlpha + 0.2f).coerceAtMost(1f),
        highlightAlpha = tuning.borderAlpha,
    )
}

/** Liquid glass container for bottom sheets, rounded at the top only. */
@Composable
private fun Modifier.dialogGlassSheet(): Modifier {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val liquid = LocalCardGlass.current?.liquid
    if (liquid == null) {
        return background(MiuixTheme.colorScheme.surface.copy(alpha = 0.96f), shape)
    }
    val tuning = LocalGlassTuning.current
    val scheme = MiuixTheme.colorScheme
    return liquidGlassOver(
        backdrop = liquid.sampled,
        shape = { shape },
        // Same theme dye as the dialog pane above.
        tint = lerp(scheme.surface, scheme.primary, tuning.primaryMix),
        blurRadius = tuning.blurRadius,
        refractionHeight = tuning.refractionHeightDp.dp,
        refractionAmount = tuning.refractionAmountDp.dp,
        intensity = 1f,
        vibrancy = tuning.vibrancy,
        chromaticAberration = tuning.chromaticAberration,
        tintAlpha = (tuning.tintAlpha + 0.2f).coerceAtMost(1f),
        highlightAlpha = tuning.borderAlpha,
    )
}
