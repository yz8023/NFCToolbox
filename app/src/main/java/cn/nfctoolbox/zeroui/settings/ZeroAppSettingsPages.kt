package cn.nfctoolbox.zeroui.settings

import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import cn.nfctoolbox.zeroui.OpenToolboxTileService
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.zeroui.kit.motion.StaggeredReveal
import top.yukonga.miuix.kmp.basic.Switch
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.DropdownPreference
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.PreferenceIcon
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.rememberDrawablePainter
import com.zeroui.kit.components.SettingIcon
import com.zeroui.kit.components.SettingIcons
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.TextField
import com.zeroui.kit.effect.BgEffectBackground
import com.zeroui.kit.glass.LiquidSlider
import com.zeroui.kit.glass.LiquidToggle
import com.zeroui.kit.glass.liquidGlass
import com.zeroui.kit.glass.liquidSource
import com.zeroui.kit.glass.rememberLiquidBackdrop
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableFloatStateOf
import com.zeroui.kit.components.Slider
import cn.nfctoolbox.zeroui.data.AppIconSwitcher
import cn.nfctoolbox.zeroui.home.rememberPageBackground
import com.zeroui.kit.glass.GlassTuning
import com.zeroui.kit.glass.LocalGlassTuning
import cn.nfctoolbox.BuildConfig
import cn.nfctoolbox.R
import cn.nfctoolbox.presentation.ui.SubToolRoute
import cn.nfctoolbox.zeroui.data.AvailableUpdate
import cn.nfctoolbox.zeroui.data.CrashLogger
import cn.nfctoolbox.zeroui.data.GithubReleaseChecker
import cn.nfctoolbox.zeroui.data.LauncherIcon
import cn.nfctoolbox.zeroui.data.UpdateResult
import cn.nfctoolbox.zeroui.update.UpdateDialog
import cn.nfctoolbox.zeroui.update.UpdateMessageDialog
import cn.nfctoolbox.zeroui.update.openDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Check
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.zeroui.kit.components.PressFeedback
import kotlin.math.roundToInt

/** Repository used for update checks and the source link. */
const val AppRepository = "yz8023/NEW-UI"

/** A settings page reachable from the search results across all settings screens. */
private class SearchablePage(
    val route: SubToolRoute,
    val titleRes: Int,
    val keywords: List<Int>,
)

/** Cross-page search index: entries from the theme, glass and wallpaper pages. */
private val SearchablePages = listOf(
    SearchablePage(
        SubToolRoute.ZERO_THEME,
        R.string.theme_settings,
        listOf(
            R.string.monet, R.string.monet_key_color,
            R.string.monet_style_tonal_spot, R.string.monet_style_neutral,
            R.string.monet_style_vibrant, R.string.monet_style_expressive,
            R.string.monet_style_rainbow, R.string.monet_style_fruit_salad,
            R.string.monet_style_monochrome, R.string.monet_style_fidelity,
            R.string.monet_style_content,
            R.string.pure_black, R.string.icon_style, R.string.dialog_position,
            R.string.elastic_scroll, R.string.haptics, R.string.list_density,
            R.string.home_title, R.string.top_bar_style, R.string.wide_nav,
            R.string.nav_labels, R.string.page_transition, R.string.advanced_material,
        ),
    ),
    SearchablePage(
        SubToolRoute.ZERO_GLASS_INTENSITY,
        R.string.glass_intensity,
        listOf(
            R.string.glass_param_blur, R.string.glass_param_ref_height,
            R.string.glass_param_ref_amount, R.string.glass_param_tint,
            R.string.glass_param_border, R.string.glass_param_vibrancy,
            R.string.glass_param_chromatic, R.string.glass_param_reset,
            R.string.rebound_damping, R.string.glass_dock_section,
        ),
    ),
    SearchablePage(
        SubToolRoute.ZERO_HOME_BACKGROUND,
        R.string.home_bg_title,
        listOf(
            R.string.home_bg_history, R.string.home_bg_blur, R.string.home_bg_dim,
            R.string.home_bg_cards, R.string.home_bg_card_alpha, R.string.home_bg_scope,
            R.string.wallpaper_url_sub, R.string.wallpaper_presets, R.string.wallpaper_cache,
            R.string.wallpaper_rotate, R.string.wallpaper_rotate_interval,
            R.string.top_bar_blur, R.string.bottom_bar_blur, R.string.home_info_sections,
            R.string.wallpaper_preset_upx8, R.string.wallpaper_preset_xiaowon,
            R.string.wallpaper_preset_elaina, R.string.wallpaper_preset_picsum,
        ),
    ),
)

private val GlassIntensityRange = 0.25f..2f

private val RowCardModifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)

/** Application settings list. */
@Composable
fun AppSettingsPage(
    pad: PaddingValues,
    onTheme: () -> Unit,
    onAbout: () -> Unit,
    onLogs: () -> Unit,
    onOpenPage: (SubToolRoute) -> Unit = {},
    extraTopSections: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val controller = LocalAppController.current
    val qsTileLabel = stringResource(R.string.quick_settings_tile)
    // Keyword filter over the entries below; sections with no matching entry hide
    // themselves so a long list stays navigable in every style.
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    fun matches(vararg texts: String): Boolean =
        q.isBlank() || texts.any { it.contains(q, ignoreCase = true) }
    val showAppearance = matches(
        stringResource(R.string.theme_settings),
        stringResource(R.string.theme_settings_sub),
    )
    val showLanguage = matches(
        stringResource(R.string.language),
        stringResource(R.string.language_sub),
    )
    val showLog = matches(
        stringResource(R.string.app_log),
        stringResource(R.string.app_log_sub),
        stringResource(R.string.log_viewer_title),
        stringResource(R.string.log_viewer_sub),
    )
    val showUpdate = matches(
        stringResource(R.string.auto_check_update),
        stringResource(R.string.auto_check_update_sub),
    )
    val showPrivacy = matches(
        stringResource(R.string.hide_launcher_icon),
        stringResource(R.string.hide_launcher_icon_sub),
    )
    val showOthers = matches(
        stringResource(R.string.about),
        stringResource(R.string.about_sub),
    )
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pad) {
        item {
            StaggeredReveal(index = 0) {
            // Card wrap: the field inherits the same themed surface as every
            // other row, so it matches all three styles instead of floating raw.
            ListCard(RowCardModifier) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    label = stringResource(R.string.settings_search_hint),
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    leadingIcon = {
                        // Right-shifted and vertically centred, mirroring how
                        // PreferenceIcon sits inside the rows below.
                        Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = SettingIcons.search.current(),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(18.dp),
                            )
                        }
                    },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Text(
                            text = "✕",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            modifier = Modifier
                                .clickable { query = "" }
                                .padding(horizontal = 4.dp),
                        )
                    }
                },
                )
            }
                    }
        }
        // Cross-page results: the query also matches entries that live on the
        // theme, glass-intensity and home-background pages, so the search
        // covers the whole settings, not only the page it sits on.
        if (q.isNotBlank()) {
            // stringResource calls must stay inside a composable scope, so the
            // whole hit computation lives in the item block.
            item {
            StaggeredReveal(index = 1) {
                val pageHits = SearchablePages.mapNotNull { page ->
                    val titles = page.keywords.map { stringResource(it) }
                    val count = titles.count { it.contains(q, ignoreCase = true) }
                    if (count > 0 || stringResource(page.titleRes).contains(q, ignoreCase = true)) {
                        page to count
                    } else {
                        null
                    }
                }
                if (pageHits.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.settings_other_pages))
                    Card(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        pageHits.forEach { (page, count) ->
                            ArrowPreference(
                                title = stringResource(page.titleRes),
                                summary = if (count > 0) {
                                    stringResource(R.string.settings_other_pages) + " · $count"
                                } else {
                                    null
                                },
                                startAction = { PreferenceIcon(SettingIcons.apps) },
                                onClick = { onOpenPage(page.route) },
                            )
                        }
                    }
                }
                        }
        }
        }

        if (q.isNotBlank() && !(showAppearance || showLanguage || showLog || showUpdate || showPrivacy || showOthers)) {
            item {
            StaggeredReveal(index = 2) {
                Text(
                    text = stringResource(R.string.settings_search_no_results),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 24.dp),
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                        }
        }
        }
        if (showAppearance) {
            item {
            StaggeredReveal(index = 3) { SectionTitle(stringResource(R.string.appearance))             }
        }
        item {
            StaggeredReveal(index = 4) {
            ListCard(RowCardModifier) {
                ArrowPreference(
                    title = stringResource(R.string.theme_settings),
                    startAction = { PreferenceIcon(SettingIcons.theme) },
                    summary = stringResource(R.string.theme_settings_sub),
                    onClick = onTheme,
                )
            }
                    }
        }
        }

        if (extraTopSections != null && q.isBlank()) {
            item {
                StaggeredReveal(index = 4) {
                    extraTopSections()
                }
            }
        }

        if (showLanguage) {
            item {
            StaggeredReveal(index = 5) { SectionTitle(stringResource(R.string.language))             }
        }
        item {
            StaggeredReveal(index = 6) {
            ListCard(RowCardModifier) {
                DropdownPreference(
                    title = stringResource(R.string.language),
                    startAction = { PreferenceIcon(SettingIcons.translate) },
                    summary = stringResource(R.string.language_sub),
                    items = listOf(
                        stringResource(R.string.lang_system),
                        stringResource(R.string.lang_zh),
                        stringResource(R.string.lang_en),
                        stringResource(R.string.lang_ru),
                    ),
                    selectedIndex = controller.settings.language.coerceIn(0, 3),
                    onSelectedIndexChange = { index ->
                        if (index != controller.settings.language) {
                            controller.setLanguage(index)
                            (context as? Activity)?.recreate()
                        }
                    },
                )
            }
                    }
        }
        }

        if (showLog) {
            item {
            StaggeredReveal(index = 7) { SectionTitle(stringResource(R.string.log_section))             }
        }
        item {
            StaggeredReveal(index = 8) {
            ListCard(RowCardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.app_log),
                    startAction = { PreferenceIcon(SettingIcons.appLog) },
                    summary = stringResource(R.string.app_log_sub),
                    checked = controller.settings.crashLog,
                    onCheckedChange = {
                        controller.setCrashLog(it)
                        CrashLogger.setEnabled(it)
                    },
                )
                ArrowPreference(
                    title = stringResource(R.string.log_viewer_title),
                    startAction = { PreferenceIcon(SettingIcons.share) },
                    summary = stringResource(R.string.log_viewer_sub),
                    onClick = onLogs,
                )
            }
                    }
        }
        }

        if (showUpdate) {
            item {
            StaggeredReveal(index = 9) { SectionTitle(stringResource(R.string.update_section))             }
        }
        item {
            StaggeredReveal(index = 10) {
            ListCard(RowCardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.auto_check_update),
                    startAction = { PreferenceIcon(SettingIcons.autoUpdate) },
                    summary = stringResource(R.string.auto_check_update_sub),
                    checked = controller.settings.autoCheckUpdate,
                    onCheckedChange = { controller.setAutoCheckUpdate(it) },
                )
            }
                    }
        }
        }

        if (showPrivacy) {
            item {
            StaggeredReveal(index = 11) { SectionTitle(stringResource(R.string.privacy_section))             }
        }
        item {
            StaggeredReveal(index = 12) {
            var iconVisible by remember { mutableStateOf(AppIconSwitcher.isVisible(context)) }
            var showHideConfirm by remember { mutableStateOf(false) }
            // Two ways to hide: plain, or tile-assisted — the Quick Settings
            // tile is requested FIRST so a guaranteed entry stays reachable.
            var hideMode by rememberSaveable { mutableIntStateOf(0) }
            val qsTileFailedMsg = stringResource(R.string.qs_tile_request_failed)
            val qsTileAddedMsg = stringResource(R.string.qs_tile_added)
            val qsTileExistsMsg = stringResource(R.string.qs_tile_already_added)
            ListCard(RowCardModifier) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PreferenceIcon(SettingIcons.hideLauncher)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.hide_launcher_icon),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.hide_launcher_icon_sub),
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Switch(
                            checked = !iconVisible,
                            onCheckedChange = { hide ->
                                if (hide) {
                                    showHideConfirm = true
                                } else {
                                    iconVisible = true
                                    AppIconSwitcher.setVisible(context, true)
                                }
                            },
                        )
                    }
                    TabRow(
                        tabs = listOf(
                            stringResource(R.string.hide_launcher_mode_plain),
                            stringResource(R.string.hide_launcher_mode_tile),
                        ),
                        selectedTabIndex = hideMode,
                        onTabSelected = { mode ->
                            hideMode = mode
                            // Tile mode proactively asks the system to add the
                            // Quick Settings tile: once the tile exists, hiding
                            // the icon keeps a guaranteed way back in.
                            if (mode == 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                runCatching {
                                    context.getSystemService(StatusBarManager::class.java)
                                        ?.requestAddTileService(
                                            ComponentName(context, OpenToolboxTileService::class.java),
                                            qsTileLabel,
                                            AndroidIcon.createWithResource(context, R.mipmap.ic_launcher),
                                            context.mainExecutor,
                                            java.util.function.Consumer { result ->
                                                // System result codes: 0 = not added
                                                // (declined/failed), 1 = the tile
                                                // already exists, 2 = added now.
                                                val msg = when (result) {
                                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> qsTileExistsMsg
                                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> qsTileAddedMsg
                                                    else -> qsTileFailedMsg
                                                }
                                                android.widget.Toast.makeText(
                                                    context,
                                                    msg,
                                                    android.widget.Toast.LENGTH_SHORT,
                                                ).show()
                                            },
                                        )
                                }
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    Text(
                        text = stringResource(
                            if (hideMode == 0) R.string.hide_launcher_mode_plain_sub
                            else R.string.hide_launcher_mode_tile_sub
                        ),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            if (showHideConfirm) {
                ConfirmDialog(
                    title = stringResource(R.string.hide_launcher_icon),
                    message = stringResource(R.string.hide_launcher_icon_confirm_msg),
                    confirmText = stringResource(R.string.hide_launcher_icon_do),
                    onDismiss = { showHideConfirm = false },
                    onConfirm = {
                        showHideConfirm = false
                        iconVisible = false
                        // Tile mode offers the Quick Settings tile first: it
                        // is the only guaranteed entry once every launcher
                        // alias is off. Plain mode hides immediately.
                        if (hideMode == 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                context.getSystemService(StatusBarManager::class.java)
                                    ?.requestAddTileService(
                                        ComponentName(context, OpenToolboxTileService::class.java),
                                        qsTileLabel,
                                        AndroidIcon.createWithResource(context, R.mipmap.ic_launcher),
                                        context.mainExecutor,
                                        java.util.function.Consumer { result ->
                                            val msg = when (result) {
                                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> qsTileExistsMsg
                                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> qsTileAddedMsg
                                                else -> qsTileFailedMsg
                                            }
                                            android.widget.Toast.makeText(
                                                context,
                                                msg,
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        },
                                    )
                            }
                        }
                        AppIconSwitcher.setVisible(context, false)
                    },
                )
            }
                    }
        }
        }

        if (showOthers) {
            item {
            StaggeredReveal(index = 13) { SectionTitle(stringResource(R.string.others))             }
        }
            item {
            StaggeredReveal(index = 14) {
                ListCard(RowCardModifier) {
                    ArrowPreference(
                        title = stringResource(R.string.about),
                        startAction = { PreferenceIcon(SettingIcons.about) },
                        summary = stringResource(R.string.about_sub),
                        onClick = onAbout,
                    )
                }
                        }
        }
        }
    }
}

/** Liquid Glass strength page with a live preview. */
@Composable
fun GlassIntensityPage(pad: PaddingValues) {
    val controller = LocalAppController.current
    var draft by remember(controller.glassIntensity) { mutableIntStateOf(controller.glassIntensity) }
    val draftPercent by rememberUpdatedState(draft)
    val intensityProvider = remember { { draftPercent / 100f } }
    val intensity = draft / 100f
    val previewBackdrop = rememberLiquidBackdrop()
    // Two sub-pages: global components and the dock bar, each with its own
    // parameter set and its own live preview.
    var glassTab by rememberSaveable { mutableIntStateOf(0) }
    // Every knob applies to the preview directly, so this page shows the real
    // effect of blur / refraction / tint / vibrancy while dragging.
    val globalTuning = LocalGlassTuning.current
    val dockTuning = GlassTuning(
        blurRadiusDp = controller.extras.dockTuning.blurRadiusDp,
        refractionHeightDp = controller.extras.dockTuning.refractionHeightDp,
        refractionAmountDp = controller.extras.dockTuning.refractionAmountDp,
        tintAlpha = controller.extras.dockTuning.tintAlpha,
        borderAlpha = controller.extras.dockTuning.borderAlpha,
        vibrancy = controller.extras.dockTuning.vibrancy,
        chromaticAberration = controller.extras.dockTuning.chromaticAberration,
        primaryMix = controller.glassPrimaryMix,
    ).clamped()
    val tuning = if (glassTab == 0) globalTuning else dockTuning
    val iconTint = MiuixTheme.colorScheme.onSurfaceVariantSummary

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = pad,
    ) {
        item {
            TabRow(
                tabs = listOf(
                    stringResource(R.string.glass_scope_global),
                    stringResource(R.string.glass_dock_section),
                ),
                selectedTabIndex = glassTab,
                onTabSelected = { glassTab = it },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Spacer(Modifier.height(4.dp))
        }
        item {
            Column(modifier = Modifier.padding(12.dp)) {
                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(28.dp)),
                ) {
                    // Preview the SHARED wallpaper (the one every page already
                    // refracts), not a per-preview static asset; the built-in
                    // sample only appears when no wallpaper is set.
                    val sharedWallpaper = rememberPageBackground()
                    if (sharedWallpaper != null) {
                        Image(
                            bitmap = sharedWallpaper.bitmap,
                            contentDescription = null,
                            modifier = Modifier
                                .matchParentSize()
                                .liquidSource(previewBackdrop)
                                .background(MiuixTheme.colorScheme.surface.copy(alpha = sharedWallpaper.dim / 100f)),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Image(
                            painter = painterResource(R.drawable.glass_preview),
                            contentDescription = null,
                            modifier = Modifier.matchParentSize().liquidSource(previewBackdrop),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    if (glassTab == 0) {
                        // Global preview: a glass card with a switch and a
                        // slider — the surfaces the global knobs actually drive.
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlass(
                                        backdrop = previewBackdrop,
                                        shape = { RoundedCornerShape(20.dp) },
                                        intensity = intensity,
                                        blurRadius = tuning.blurRadiusDp.dp,
                                        refractionHeight = tuning.refractionHeightDp.dp,
                                        refractionAmount = tuning.refractionAmountDp.dp,
                                        vibrancy = tuning.vibrancy,
                                        chromaticAberration = tuning.chromaticAberration,
                                        tint = MiuixTheme.colorScheme.surface,
                                        tintAlpha = tuning.tintAlpha,
                                        highlightAlpha = tuning.borderAlpha,
                                    )
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = SettingIcons.tune.current(),
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.85f),
                                )
                                Spacer(Modifier.size(12.dp))
                                Text(
                                    text = stringResource(R.string.glass_preview_search),
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                                Spacer(Modifier.weight(1f))
                                LiquidToggle(selected = { true }, onSelect = {})
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlass(
                                        backdrop = previewBackdrop,
                                        shape = { Capsule() },
                                        intensity = intensity,
                                        blurRadius = tuning.blurRadiusDp.dp,
                                        refractionHeight = tuning.refractionHeightDp.dp,
                                        refractionAmount = tuning.refractionAmountDp.dp,
                                        vibrancy = tuning.vibrancy,
                                        chromaticAberration = tuning.chromaticAberration,
                                        tint = MiuixTheme.colorScheme.surface,
                                        tintAlpha = tuning.tintAlpha,
                                        highlightAlpha = tuning.borderAlpha,
                                    )
                                    .height(40.dp)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LiquidSlider(
                                    value = { 0.45f },
                                    onValueChange = {},
                                    modifier = Modifier.fillMaxWidth(),
                                    intensity = intensity,
                                )
                            }
                        }
                    } else {
                        // Dock preview: the tab bar pill with its icons.
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .liquidGlass(
                                        backdrop = previewBackdrop,
                                        shape = { Capsule() },
                                        intensity = intensity,
                                        blurRadius = tuning.blurRadiusDp.dp,
                                        refractionHeight = tuning.refractionHeightDp.dp,
                                        refractionAmount = tuning.refractionAmountDp.dp,
                                        vibrancy = tuning.vibrancy,
                                        chromaticAberration = tuning.chromaticAberration,
                                        tint = MiuixTheme.colorScheme.surface,
                                        tintAlpha = tuning.tintAlpha,
                                        highlightAlpha = tuning.borderAlpha,
                                    )
                                    .size(44.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(imageVector = MiuixIcons.Sort, contentDescription = null, tint = Color.White)
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .liquidGlass(
                                        backdrop = previewBackdrop,
                                        shape = { Capsule() },
                                        intensity = intensity,
                                        blurRadius = tuning.blurRadiusDp.dp,
                                        refractionHeight = tuning.refractionHeightDp.dp,
                                        refractionAmount = tuning.refractionAmountDp.dp,
                                        vibrancy = tuning.vibrancy,
                                        chromaticAberration = tuning.chromaticAberration,
                                        tint = MiuixTheme.colorScheme.surface,
                                        tintAlpha = tuning.tintAlpha,
                                        highlightAlpha = tuning.borderAlpha,
                                    )
                                    .height(44.dp)
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = SettingIcons.search.current(),
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.85f),
                                )
                                Text(
                                    text = stringResource(R.string.glass_preview_search),
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                    }

                Spacer(Modifier.height(20.dp))

                Card(
                    cornerRadius = 26.dp,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        GlassScaleIcon(filled = false, tint = iconTint)
                        LiquidSlider(
                            value = intensityProvider,
                            // Live commit: the knob follows the finger and the
                            // preview updates per frame (disk writes coalesce).
                            onValueChange = { controller.setGlassIntensity((it * 100f).roundToInt()) },
                            modifier = Modifier.weight(1f),
                            valueRange = GlassIntensityRange,
                            trackHeight = 8.dp,
                            knobWidth = 40.dp,
                            knobHeight = 28.dp,
                            tickCount = 3,
                            intensity = intensity,
                        )
                        GlassScaleIcon(filled = true, tint = iconTint)
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.glass_intensity_desc),
                    modifier = Modifier.padding(horizontal = 12.dp),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        item {
            if (glassTab == 0) {
            TuningSlider(
                title = stringResource(R.string.glass_param_blur),
                summary = stringResource(R.string.glass_param_blur_sub),
                value = controller.glassBlurRadiusDp,
                valueRange = 0f..40f,
                format = { "${it.toInt()} dp" },
                icon = SettingIcons.material,
                onValueChange = { controller.setGlassBlurRadiusDp(it) },
            )
            }
        }
        item {
            if (glassTab == 0) {
            TuningSlider(
                title = stringResource(R.string.glass_param_ref_height),
                summary = stringResource(R.string.glass_param_ref_height_sub),
                value = controller.glassRefractionHeightDp,
                valueRange = 0f..80f,
                format = { "${it.toInt()} dp" },
                icon = SettingIcons.tune,
                onValueChange = { controller.setGlassRefractionHeightDp(it) },
            )
            }
        }
        item {
            if (glassTab == 0) {
            TuningSlider(
                title = stringResource(R.string.glass_param_ref_amount),
                summary = stringResource(R.string.glass_param_ref_amount_sub),
                value = controller.glassRefractionAmountDp,
                valueRange = 0f..120f,
                format = { "${it.toInt()} dp" },
                icon = SettingIcons.tune,
                onValueChange = { controller.setGlassRefractionAmountDp(it) },
            )
            }
        }
        item {
            if (glassTab == 0) {
            TuningSlider(
                title = stringResource(R.string.glass_param_tint),
                summary = stringResource(R.string.glass_param_tint_sub),
                value = controller.glassTintAlpha,
                valueRange = 0f..1f,
                format = { "${(100 * it).toInt()}%" },
                icon = SettingIcons.monet,
                onValueChange = { controller.setGlassTintAlpha(it) },
            )
            }
        }
        item {
            if (glassTab == 0) {
            TuningSlider(
                title = stringResource(R.string.glass_param_border),
                summary = stringResource(R.string.glass_param_border_sub),
                value = controller.glassBorderAlpha,
                valueRange = 0f..1f,
                format = { "${(100 * it).toInt()}%" },
                icon = SettingIcons.layers,
                onValueChange = { controller.setGlassBorderAlpha(it) },
            )
            }
        }
        item {
            if (glassTab == 0) {
            TuningSlider(
                title = stringResource(R.string.glass_param_primary_mix),
                summary = stringResource(R.string.glass_param_primary_mix_sub),
                value = controller.glassPrimaryMix,
                valueRange = 0f..1f,
                format = { "${(100 * it).toInt()}%" },
                icon = SettingIcons.monet,
                onValueChange = { controller.setGlassPrimaryMix(it) },
            )
            }
        }
        item {
            if (glassTab == 0) {
            ListCard(RowCardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.glass_param_vibrancy),
                    summary = stringResource(R.string.glass_param_vibrancy_sub),
                    startAction = { PreferenceIcon(SettingIcons.material) },
                    checked = controller.glassVibrancy,
                    onCheckedChange = { controller.setGlassVibrancy(it) },
                )
            }
            }
        }
        item {
            if (glassTab == 0) {
            ListCard(RowCardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.glass_param_chromatic),
                    summary = stringResource(R.string.glass_param_chromatic_sub),
                    startAction = { PreferenceIcon(SettingIcons.theme) },
                    checked = controller.glassChromatic,
                    onCheckedChange = { controller.setGlassChromatic(it) },
                )
            }
            }
        }
        if (glassTab == 1) {
            item {
                Text(
                    text = stringResource(R.string.glass_dock_section_sub),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        val dock = controller.extras.dockTuning
        item {
            if (glassTab == 1) {
            TuningSlider(
                title = stringResource(R.string.glass_param_blur),
                summary = stringResource(R.string.glass_param_blur_sub),
                value = dock.blurRadiusDp,
                valueRange = 0f..40f,
                format = { "${it.toInt()} dp" },
                icon = SettingIcons.material,
                onValueChange = { v -> controller.updateDockTuning { t -> t.copy(blurRadiusDp = v) } },
            )
            }
        }
        item {
            if (glassTab == 1) {
            TuningSlider(
                title = stringResource(R.string.glass_param_ref_height),
                summary = stringResource(R.string.glass_param_ref_height_sub),
                value = dock.refractionHeightDp,
                valueRange = 0f..80f,
                format = { "${it.toInt()} dp" },
                icon = SettingIcons.tune,
                onValueChange = { v -> controller.updateDockTuning { t -> t.copy(refractionHeightDp = v) } },
            )
            }
        }
        item {
            if (glassTab == 1) {
            TuningSlider(
                title = stringResource(R.string.glass_param_ref_amount),
                summary = stringResource(R.string.glass_param_ref_amount_sub),
                value = dock.refractionAmountDp,
                valueRange = 0f..120f,
                format = { "${it.toInt()} dp" },
                icon = SettingIcons.tune,
                onValueChange = { v -> controller.updateDockTuning { t -> t.copy(refractionAmountDp = v) } },
            )
            }
        }
        item {
            if (glassTab == 1) {
            TuningSlider(
                title = stringResource(R.string.glass_param_tint),
                summary = stringResource(R.string.glass_param_tint_sub),
                value = dock.tintAlpha,
                valueRange = 0f..1f,
                format = { "${(100 * it).toInt()}%" },
                icon = SettingIcons.monet,
                onValueChange = { v -> controller.updateDockTuning { t -> t.copy(tintAlpha = v) } },
            )
            }
        }
        item {
            if (glassTab == 1) {
            TuningSlider(
                title = stringResource(R.string.glass_param_border),
                summary = stringResource(R.string.glass_param_border_sub),
                value = dock.borderAlpha,
                valueRange = 0f..1f,
                format = { "${(100 * it).toInt()}%" },
                icon = SettingIcons.layers,
                onValueChange = { v -> controller.updateDockTuning { t -> t.copy(borderAlpha = v) } },
            )
            }
        }
        item {
            if (glassTab == 1) {
            ListCard(RowCardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.glass_param_vibrancy),
                    summary = stringResource(R.string.glass_param_vibrancy_sub),
                    startAction = { PreferenceIcon(SettingIcons.material) },
                    checked = dock.vibrancy,
                    onCheckedChange = { v -> controller.updateDockTuning { t -> t.copy(vibrancy = v) } },
                )
            }
            }
        }
        item {
            if (glassTab == 1) {
            ListCard(RowCardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.glass_param_chromatic),
                    summary = stringResource(R.string.glass_param_chromatic_sub),
                    startAction = { PreferenceIcon(SettingIcons.theme) },
                    checked = dock.chromaticAberration,
                    onCheckedChange = { v -> controller.updateDockTuning { t -> t.copy(chromaticAberration = v) } },
                )
            }
            }
        }
        item {
            if (glassTab == 0) {
            ListCard(RowCardModifier) {
                ArrowPreference(
                    title = stringResource(R.string.glass_param_reset),
                    summary = stringResource(R.string.glass_param_reset_sub),
                    startAction = { PreferenceIcon(SettingIcons.reset) },
                    onClick = {
                        controller.setGlassIntensity(100)
                        controller.setGlassBlurRadiusDp(GlassTuning.Default.blurRadiusDp)
                        controller.setGlassRefractionHeightDp(GlassTuning.Default.refractionHeightDp)
                        controller.setGlassRefractionAmountDp(GlassTuning.Default.refractionAmountDp)
                        controller.setGlassTintAlpha(GlassTuning.Default.tintAlpha)
                        controller.setGlassBorderAlpha(GlassTuning.Default.borderAlpha)
                        controller.setGlassVibrancy(GlassTuning.Default.vibrancy)
                        controller.setGlassChromatic(GlassTuning.Default.chromaticAberration)
                        controller.setReboundDamping(50)
                        draft = 100
                    },
                )
            }
            }
            // Dock tab gets its own reset: the shared one only touched global
            // values, which made the two scopes look coupled.
            if (glassTab == 1) {
            ListCard(RowCardModifier) {
                ArrowPreference(
                    title = stringResource(R.string.glass_param_reset),
                    summary = stringResource(R.string.glass_param_reset_sub),
                    startAction = { PreferenceIcon(SettingIcons.reset) },
                    onClick = {
                        controller.updateDockTuning { DockGlassTuning() }
                    },
                )
            }
            }
        }
        item {
            Text(
                text = stringResource(R.string.glass_intensity_desc),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
fun TuningSlider(
    title: String,
    summary: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    icon: SettingIcon,
    onValueChange: (Float) -> Unit,
    bare: Boolean = false,
) {
    // Stateless, reference-style: the slider reads the controller value and
    // commits every drag frame (the repository coalesces the disk writes), so
    // previews follow the knob live and no echo loop can freeze the gesture.
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentFormat by rememberUpdatedState(format)
    // bare=true renders without its own card: nested ListCards sit inside a
    // non-glass scope (Card resets LocalCardGlass for its content), which
    // produced a solid white slab for the rebound-damping slider.
    val preference: @Composable () -> Unit = {
        ArrowPreference(
            title = title,
            summary = summary,
            startAction = { PreferenceIcon(icon) },
            endActions = {
                Text(
                    text = currentFormat(value),
                    color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                )
            },
            bottomAction = {
                LiquidSlider(
                    value = { value },
                    onValueChange = { currentOnValueChange(it) },
                    modifier = Modifier.fillMaxWidth(),
                    valueRange = valueRange,
                )
            },
        )
    }
    if (bare) {
        preference()
    } else {
        ListCard(RowCardModifier) { preference() }
    }
}

/** Grid of launcher icon designs; applies the pick through [AppIconSwitcher]. */
@Composable
fun AppIconPicker() {
    val context = LocalContext.current
    val options = remember { AppIconSwitcher.all }
    var selectedKey by remember { mutableStateOf(AppIconSwitcher.current(context)?.key) }
    val primary = MiuixTheme.colorScheme.primary

    Card(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                text = stringResource(R.string.app_icon_switch),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.app_icon_switch_sub),
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                options.forEach { option ->
                    val selected = selectedKey == option.key
                    // Animated-icon preview: the glyph inside the tile breathes
                    // (like the launcher AVD) while the tile itself stays put —
                    // the whole icon never jumps.
                    val breathe = rememberInfiniteTransition(label = "iconBreathe")
                    val breatheScale by breathe.animateFloat(
                        initialValue = 1f,
                        targetValue = if (option.key == "motion") 1.18f else 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(350, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "iconBreatheScale",
                    )
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                if (AppIconSwitcher.apply(context, option)) {
                                    selectedKey = option.key
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            Image(
                                painter = rememberDrawablePainter(option.previewRes),
                                contentDescription = stringResource(option.labelRes),
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) {
                                            primary
                                        } else {
                                            MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                    )
                                    .graphicsLayer {
                                        // Scale the drawn content only: the clip
                                        // bounds stay fixed, so the tile never
                                        // jumps — the glyph does.
                                        if (option.key == "motion") {
                                            scaleX = breatheScale
                                            scaleY = breatheScale
                                        }
                                    },
                                contentScale = ContentScale.Crop,
                            )
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(3.dp)
                                        .size(16.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(primary),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Basic.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(11.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = stringResource(option.labelRes),
                            fontSize = 12.sp,
                            color = if (selected) primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassScaleIcon(filled: Boolean, tint: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val stroke = 1.6f.dp.toPx()
        val box = size.minDimension * 0.66f
        val radius = CornerRadius(4f.dp.toPx())
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width - box, 0f),
            size = Size(box, box),
            cornerRadius = radius,
            style = Stroke(stroke),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(0f, size.height - box),
            size = Size(box, box),
            cornerRadius = radius,
            style = if (filled) Fill else Stroke(stroke),
        )
    }
}

/** About page with version, update check and links. */
@Composable
fun AboutPage(
    pad: PaddingValues,
    onLicenses: () -> Unit,
    onContributors: () -> Unit,
    onReferences: () -> Unit,
) {
    val context = LocalContext.current
    val controller = LocalAppController.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<AvailableUpdate?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val upToDateMessage = stringResource(R.string.update_up_to_date)
    val failedMessage = stringResource(R.string.update_check_failed)

    val listState = rememberLazyListState()
    val scrollProgress by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                val header = listState.layoutInfo.visibleItemsInfo.firstOrNull()
                if (header != null && header.size > 0) {
                    (listState.firstVisibleItemScrollOffset.toFloat() / header.size).coerceIn(0f, 1f)
                } else {
                    0f
                }
            }
        }
    }

    BgEffectBackground(
        dynamicBackground = true,
        modifier = Modifier.fillMaxSize(),
        isFullSize = true,
        alpha = { 1f - scrollProgress },
        tint = if (controller.monet) MiuixTheme.colorScheme.primary else null,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = pad,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(28.dp))
                    Image(
                        painter = painterResource(R.drawable.ic_logo),
                        contentDescription = stringResource(R.string.app_icon),
                        modifier = Modifier
                            .size(88.dp)
                            .clip(RoundedCornerShape(22.dp)),
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${stringResource(R.string.contributor_role_author)} · Forinxy",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(28.dp))
                }
            }
            item {
                ListCard(RowCardModifier) {
                    ArrowPreference(
                        title = stringResource(R.string.check_update),
                        startAction = { PreferenceIcon(SettingIcons.checkUpdate) },
                        summary = if (checking) {
                            stringResource(R.string.update_checking)
                        } else {
                            stringResource(R.string.check_update_sub)
                        },
                        onClick = {
                            if (checking) return@ArrowPreference
                            checking = true
                            scope.launch {
                                val result = GithubReleaseChecker(AppRepository).check(BuildConfig.VERSION_NAME)
                                checking = false
                                if (result !is UpdateResult.Failed) {
                                    controller.setLastUpdateCheck(System.currentTimeMillis())
                                }
                                when (result) {
                                    is UpdateResult.Available -> update = result.update
                                    UpdateResult.UpToDate -> message = upToDateMessage
                                    UpdateResult.Failed -> message = failedMessage
                                }
                            }
                        },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.github_repo),
                        startAction = { PreferenceIcon(SettingIcons.github) },
                        summary = stringResource(R.string.github_repo_sub),
                        onClick = { openDownload(context, "https://github.com/$AppRepository") },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.open_source_licenses),
                        startAction = { PreferenceIcon(SettingIcons.licenses) },
                        summary = stringResource(R.string.licenses_sub),
                        onClick = onLicenses,
                    )
                    ArrowPreference(
                        title = stringResource(R.string.contributors_title),
                        startAction = { PreferenceIcon(SettingIcons.contributors) },
                        summary = stringResource(R.string.contributors_sub),
                        onClick = onContributors,
                    )
                    ArrowPreference(
                        title = stringResource(R.string.references_title),
                        startAction = { PreferenceIcon(SettingIcons.licenses) },
                        summary = stringResource(R.string.references_sub),
                        onClick = onReferences,
                    )
                }
            }
        }
    }

    UpdateDialog(
        update = update,
        onDismiss = { update = null },
        onUpdate = {
            update?.let { openDownload(context, it.downloadUrl) }
            update = null
        },
    )
    UpdateMessageDialog(
        title = stringResource(R.string.check_update),
        message = message,
        onDismiss = { message = null },
    )
}

@Composable
private fun LicenseChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.primary,
        )
    }
}

/** Open source license list of bundled dependencies. */
private data class BundledLibrary(
    val uniqueId: String,
    val name: String,
    val artifactVersion: String?,
    val author: String,
    val license: String,
    val url: String,
)

private val BundledLibraries = listOf(
    BundledLibrary("zeroui-kit", "ZeroUI Kit (NEW-UI)", "2.0.1", "Xocio / Forinxy", "Apache-2.0", "https://github.com/yz8023/NEW-UI"),
    BundledLibrary("miuix-kmp", "Miuix Compose Multiplatform", "0.9.4", "yukonga", "Apache-2.0", "https://github.com/compose-miuix-ui/miuix"),
    BundledLibrary("kyant-backdrop", "AndroidLiquidGlass Backdrop & Shapes", "2.0.0", "Kyant0", "Apache-2.0", "https://github.com/Kyant0/AndroidLiquidGlass"),
    BundledLibrary("materialkolor", "MaterialKolor Color Utilities", "5.0.1", "jordond", "MIT", "https://github.com/jordond/MaterialKolor"),
    BundledLibrary("androidx-compose", "AndroidX Jetpack Compose & Lifecycle", "2026.09.00", "Google / Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/compose"),
    BundledLibrary("androidx-room", "AndroidX Room & DataStore", "2.6.1", "Google / Android Open Source Project", "Apache-2.0", "https://developer.android.com/training/data-storage/room"),
    BundledLibrary("kotlinx-serialization", "Kotlinx Coroutines & Serialization", "1.11.0", "JetBrains", "Apache-2.0", "https://github.com/Kotlin/kotlinx.serialization"),
    BundledLibrary("zxing", "ZXing Barcode & QR Engine", "3.5.3 / 4.3.0", "ZXing Authors & JourneyApps", "Apache-2.0", "https://github.com/zxing/zxing"),
    BundledLibrary("bouncycastle", "BouncyCastle Crypto Provider", "1.79", "Legion of the Bouncy Castle Inc.", "MIT", "https://www.bouncycastle.org/"),
)

@Composable
fun LicensesPage(pad: PaddingValues) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pad) {
        item { SectionTitle(stringResource(R.string.dependencies_title)) }
        items(BundledLibraries, key = { it.uniqueId }) { library -> LicenseCard(library) }
    }
}

@Composable
private fun LicenseCard(library: BundledLibrary) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        pressFeedbackType = PressFeedback.Sink,
        showIndication = true,
        onClick = { openDownload(context, library.url) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = library.name,
                modifier = Modifier.weight(1f),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            library.artifactVersion?.let { version ->
                Spacer(Modifier.width(10.dp))
                Text(
                    text = version,
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (library.author.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(text = library.author, fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        Spacer(Modifier.height(12.dp))
        LicenseChip(library.license)
    }
}
