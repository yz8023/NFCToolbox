package com.zeroui.kit.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.zeroui.kit.R
import com.zeroui.kit.glass.LocalCardGlass
import com.zeroui.kit.glass.BlurredTopBar
import com.zeroui.kit.glass.LocalGlassTuning
import com.zeroui.kit.glass.liquidGlass
import com.zeroui.kit.glass.rememberTopBarBackdrop
import com.zeroui.kit.glass.topBarBlurSource
import com.zeroui.kit.glass.topBarColor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.extended.Back

/** Back icon button. */
@Composable
fun BackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            imageVector = MiuixIcons.Back,
            contentDescription = stringResource(R.string.back),
        )
    }
}

/**
 * Standard page: scaffold, collapsing top bar with blur and free-form content.
 *
 * @param onBack Shows a back button when not null.
 * @param bottomInset Extra bottom padding added to the content padding.
 */
@Composable
fun ZeroPageFrame(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomInset: Dp = 0.dp,
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scrollBehavior = rememberTopBarScrollBehavior()
    val backdrop = rememberTopBarBackdrop()
    val shellLiquid = LocalCardGlass.current?.liquid
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = snackbarHost,
        topBar = {
            when {
                backdrop != null -> BlurredTopBar(backdrop, scrollBehavior) {
                    TopAppBar(
                        title = title,
                        color = topBarColor(backdrop),
                        navigationIcon = { if (onBack != null) BackButton(onBack) },
                        actions = actions,
                        scrollBehavior = scrollBehavior,
                    )
                }
                // Top-bar blur is off but Liquid Glass is on: the bar itself
                // becomes a glass strip over the shell background instead of
                // an opaque sheet that ignores the page content.
                shellLiquid != null -> Box(
                    Modifier
                        .fillMaxWidth()
                        .liquidGlass(
                            backdrop = shellLiquid,
                            // Lens effects only support corner-based shapes;
                            // RectangleShape crashes at draw time.
                            shape = { RoundedCornerShape(0.dp) },
                            tint = lerp(
                                MiuixTheme.colorScheme.surface,
                                MiuixTheme.colorScheme.primary,
                                LocalGlassTuning.current.primaryMix * 0.75f,
                            ),
                            tintAlpha = 0.34f,
                            blurRadius = 10.dp,
                            refractionHeight = 6.dp,
                            refractionAmount = 10.dp,
                        ),
                ) {
                    TopAppBar(
                        title = title,
                        color = Color.Transparent,
                        navigationIcon = { if (onBack != null) BackButton(onBack) },
                        actions = actions,
                        scrollBehavior = scrollBehavior,
                    )
                }
                else -> {
                    // Material style over a custom wallpaper: an opaque bar
                    // reads as a hard slab — go translucent so the image keeps
                    // showing through (scroll collapses still work).
                    val overWallpaper = com.zeroui.kit.glass.LocalPageBackground.current != null
                    TopAppBar(
                        title = title,
                        color = if (overWallpaper) {
                            MiuixTheme.colorScheme.surface.copy(alpha = 0.72f)
                        } else {
                            Color.Unspecified
                        },
                        navigationIcon = { if (onBack != null) BackButton(onBack) },
                        actions = actions,
                        scrollBehavior = scrollBehavior,
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().topBarBlurSource(backdrop)) {
            content(
                PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + bottomInset,
                ),
            )
        }
    }
}

/** [ZeroPageFrame] with a lazy list. */
@Composable
fun ZeroPage(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomInset: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    ZeroPageFrame(
        title = title,
        modifier = modifier,
        onBack = onBack,
        actions = actions,
        bottomInset = bottomInset,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = padding,
            content = content,
        )
    }
}
