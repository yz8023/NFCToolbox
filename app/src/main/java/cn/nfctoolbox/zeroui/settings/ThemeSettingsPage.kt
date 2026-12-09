package cn.nfctoolbox.zeroui.settings

import com.zeroui.kit.navigation.PageTransition
import com.zeroui.kit.theme.CardMaterial
import com.zeroui.kit.theme.DialogPosition
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ListDensity
import com.zeroui.kit.theme.LocalIsDark
import com.zeroui.kit.theme.TopBarStyle
import com.zeroui.kit.motion.LocalReducedMotion
import androidx.compose.animation.AnimatedVisibility
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.theme.PaletteStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.nfctoolbox.R
import cn.nfctoolbox.zeroui.data.AppearanceSnapshots
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import cn.nfctoolbox.zeroui.data.StyleArchive
import cn.nfctoolbox.zeroui.data.styleSlot
import cn.nfctoolbox.zeroui.data.HomeBackground
import android.widget.Toast
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.width
import com.kyant.shapes.Capsule
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import cn.nfctoolbox.zeroui.data.AppearanceCode

import com.zeroui.kit.components.HighRefreshRate
import com.zeroui.kit.components.rememberSupportedRefreshRates
import com.zeroui.kit.glass.shaderUsable
import com.zeroui.kit.navigation.PredictiveBackMode
import com.zeroui.kit.theme.MotionMode
import com.zeroui.kit.components.PreferenceIcon
import com.zeroui.kit.components.SettingIconStyle
import com.zeroui.kit.components.SettingIcons
import com.zeroui.kit.glass.isLiquidEnabled
import cn.nfctoolbox.zeroui.home.HomeBackgroundImage
import cn.nfctoolbox.zeroui.home.HomeMiniPreview
import cn.nfctoolbox.presentation.ui.MainNavTab
import cn.nfctoolbox.presentation.ui.navLayout
import com.zeroui.kit.glass.LocalPageBackground
import cn.nfctoolbox.zeroui.home.rememberHomeBackground
import com.zeroui.kit.theme.ZeroTheme
import com.zeroui.kit.components.Card
import com.zeroui.kit.theme.UiStyle
import com.zeroui.kit.theme.UiStyleSelectable
import com.zeroui.kit.theme.isMaterial
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.DropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ThemeSettingsPage(
    pad: PaddingValues,
    onGlassIntensity: () -> Unit,
    onNavTabs: () -> Unit,
    onHomeBackground: () -> Unit,
) {
    val context = LocalContext.current
    val controller = LocalAppController.current
    var showCustomColor by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    val snapshotSavedMsg = stringResource(R.string.snapshot_saved)
    var snapshots by remember { mutableStateOf(AppearanceSnapshots.all(context)) }
    var showSnapshotSave by remember { mutableStateOf(false) }
    var pendingSnapshotRestore by remember { mutableStateOf<AppearanceSnapshots.Snapshot?>(null) }
    // Per-style checkboxes for save (which styles go into the backup) and
    // restore (which styles to apply). All checked by default.
    val slotLabels: Map<String, String> = mapOf(
        StyleArchive.SlotLiquid to stringResource(R.string.ui_style_liquid),
        StyleArchive.SlotMaterial to stringResource(UiStyle.Material.labelRes),
        StyleArchive.SlotMiuix to stringResource(UiStyle.Miuix.labelRes),
        StyleArchive.SlotFrosted to stringResource(GlassMode.Frosted.labelRes),
    )
    val frostedLabel = stringResource(GlassMode.Frosted.labelRes)
    val snapshotSlots = listOf(StyleArchive.SlotLiquid, StyleArchive.SlotMaterial, StyleArchive.SlotMiuix)
    val snapshotLabels = snapshotSlots.map { slotLabels.getValue(it) }
    // Snapshots store every style's config plus the link flag; the user only
    // picks which styles are INCLUDED.
    var saveSelection by remember {
        mutableStateOf(snapshotSlots.map { it == controller.settings.styleSlot() || controller.styleLinked })
    }
    var pendingSnapshotApply by remember { mutableStateOf<AppearanceSnapshots.Snapshot?>(null) }
    var pendingSnapshotDelete by remember { mutableStateOf<AppearanceSnapshots.Snapshot?>(null) }
    var showShare by remember { mutableStateOf(false) }
    var showApply by remember { mutableStateOf(false) }
    var shareCode by remember { mutableStateOf("") }
    var showExportSelect by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    // null = the whole library; otherwise exactly the picked snapshot ids.
    var pendingExportIds by remember { mutableStateOf<List<String>?>(null) }
    var showGlobalDye by remember { mutableStateOf(false) }
    val globalDyeTitle = stringResource(R.string.monet_global_dye_title)
    val globalDyeSummary = stringResource(R.string.monet_global_dye_summary)
    val extras = controller.extras
    val scope = rememberCoroutineScope()
    val importDoneFmt = stringResource(R.string.snapshot_import_done)
    val importFailedMsg = stringResource(R.string.snapshot_import_failed)
    val exportDoneMsg = stringResource(R.string.snapshot_export_done)
    val exportFailedMsg = stringResource(R.string.snapshot_export_failed)
    val exportPickDirMsg = stringResource(R.string.snapshot_export_pick_dir)

    // Zip archive export: a default folder (persisted SAF tree) or a manual
    // location chosen per export.
    val exportTreeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        controller.setSnapshotExportDir(uri.toString())
    }
    // Import an appearance pack (zip) from any app built on this template.
    val importZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        AppearanceSnapshots.importZip(context, input.readBytes())
                    } ?: 0
                }.getOrDefault(0)
            }
            snapshots = AppearanceSnapshots.all(context)
            Toast.makeText(
                context,
                if (count > 0) importDoneFmt.format(count) else importFailedMsg,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    val exportManualLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(AppearanceSnapshots.zip(context, pendingExportIds))
                    } ?: false
                    true
                }.getOrDefault(false)
            }
            Toast.makeText(context, if (ok) exportDoneMsg else exportFailedMsg, Toast.LENGTH_SHORT).show()
            pendingExportIds = null
        }
    }
    fun exportToDefault() {
        val dir = controller.settings.snapshotExportDir
        if (dir.isBlank()) {
            Toast.makeText(context, exportPickDirMsg, Toast.LENGTH_SHORT).show()
            exportTreeLauncher.launch(null)
            return
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = AppearanceSnapshots.zip(context, pendingExportIds)
                    AppearanceSnapshots.exportToConfigured(
                        context, dir, AppearanceSnapshots.exportFileName(), bytes,
                    )
                }.getOrNull()
            }
            Toast.makeText(context, if (result != null) exportDoneMsg else exportFailedMsg, Toast.LENGTH_SHORT).show()
            pendingExportIds = null
        }
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pad) {
        item {
            Spacer(Modifier.height(32.dp))
            ThemePreview(pages = true)
            Spacer(Modifier.height(54.dp))
        }

        item {
            TabRow(
                tabs = ThemeModeTabLabels.map { stringResource(it) },
                selectedTabIndex = controller.themeMode.ordinal,
                onTabSelected = { controller.setThemeMode(ThemeMode.entries[it]) },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Spacer(Modifier.height(6.dp))
        }

        item {
            // Theme link: ON = every appearance parameter is shared by the
            // three glass themes; OFF = each theme keeps its own config.
            SwitchPreference(
                title = stringResource(R.string.style_linked),
                summary = stringResource(R.string.style_linked_sub),
                checked = controller.styleLinked,
                onCheckedChange = { controller.setStyleLinked(it) },
            )
            Spacer(Modifier.height(6.dp))
        }

        item { SectionTitle(stringResource(R.string.theme_section_color)) }
        item {
            ThemeCard {
                Column {
                    Column {
                        SwitchPreference(
                            title = stringResource(R.string.monet),
                            startAction = { PreferenceIcon(SettingIcons.monet) },
                            summary = stringResource(R.string.monet_sub),
                            checked = controller.monet,
                            onCheckedChange = { controller.setMonet(it) }
                        )
                        AnimatedVisibility(visible = controller.monet) {
                            Column {
                                val key = controller.monetKeyColor
                                val names = MonetKeyColors.map { stringResource(it.labelRes) }
                                val presetIndex = MonetKeyColors.indexOfFirst { it.argb == key }
                                ListRow(
                                    title = stringResource(R.string.monet_key_color),
                                    summary = when {
                                        controller.settings.monetGlobalDye -> stringResource(R.string.monet_global_dye_title)
                                        key == 0 -> stringResource(R.string.monet_key_color_wallpaper)
                                        key == KeyColorFromBackground -> stringResource(R.string.monet_key_color_background)
                                        presetIndex < 0 -> stringResource(R.string.monet_key_color_custom)
                                        else -> names[presetIndex]
                                    },
                                    startAction = { PreferenceIcon(SettingIcons.keyColor) },
                                )
                                KeyColorRow(
                                    presets = MonetKeyColors.map { it.argb }.zip(names),
                                    selected = key,
                                    backgroundSeed = controller.backgroundSeed,
                                    onWallpaper = { controller.setMonetKeyColor(0) },
                                    // Long press the wallpaper swatch: pick a
                                    // colour that dyes the WHOLE interface.
                                    onWallpaperLongClick = { showGlobalDye = true },
                                    onBackground = { controller.setMonetKeyColor(KeyColorFromBackground) },
                                    onPreset = { controller.setMonetKeyColor(it) },

                                    onCustom = { showCustomColor = true },
                                )

                                AnimatedVisibility(visible = controller.monetKeyColor != 0) {
                                    DropdownPreference(
                                        title = stringResource(R.string.monet_palette_style),
                                        startAction = { PreferenceIcon(SettingIcons.paletteStyle) },
                                        items = MonetPaletteStyleLabels.map { stringResource(it) },
                                        selectedIndex = controller.monetPaletteStyle.ordinal,
                                        onSelectedIndexChange = {
                                            controller.setMonetPaletteStyle(PaletteStyle.entries[it])
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = controller.themeMode != ThemeMode.Light) {
                    SwitchPreference(
                        title = stringResource(R.string.pure_black),
                        startAction = { PreferenceIcon(SettingIcons.pureBlack) },
                        summary = stringResource(R.string.pure_black_sub),
                        checked = controller.pureBlack,
                        onCheckedChange = { controller.setPureBlack(it) }
                    )
                }
            }
        }

        item { SectionTitle(stringResource(R.string.theme_section_interface)) }
        item {
            ThemeCard {
                if (UiStyleSelectable) {
                    // Material 3 / Miuix / Liquid Glass — liquid is a first-class
                    // style, not a hidden toggle: picking it also flips the chrome
                    // settings that would otherwise hide the wallpaper behind
                    // opaque white bars.
                    val styleItems = listOf(
                        stringResource(UiStyle.Material.labelRes),
                        stringResource(UiStyle.Miuix.labelRes),
                        stringResource(R.string.ui_style_liquid),
                    )
                    val styleIndex = when {
                        controller.uiStyle == UiStyle.Material -> 0
                        controller.glassMode == GlassMode.Liquid -> 2
                        else -> 1
                    }
                    DropdownPreference(
                        title = stringResource(R.string.ui_style),
                        startAction = { PreferenceIcon(SettingIcons.uiStyle) },
                        summary = stringResource(R.string.ui_style_sub),
                        items = styleItems,
                        selectedIndex = styleIndex,
                        onSelectedIndexChange = { index ->
                            // Each style installs the chrome it is designed for;
                            // otherwise the previous style's cards and bars stay
                            // and the three styles render nearly identically.
                            // ONE atomic call: the outgoing style is archived
                            // whole and the incoming one resumes its own config
                            // (or this baseline the first time), so switching
                            // styles works with the link off.
                            val s = controller.settings
                            val target = when (index) {
                                0 -> s.copy(
                                    uiStyle = UiStyle.Material,
                                    glassMode = GlassMode.Off,
                                    extras = s.extras.copy(bgCards = CardMaterial.Solid),
                                )
                                1 -> s.copy(
                                    uiStyle = UiStyle.Miuix,
                                    glassMode = GlassMode.Off,
                                    extras = s.extras.copy(
                                        topBarBlur = true,
                                        bgCards = if (s.extras.bgCards == CardMaterial.Liquid) {
                                            CardMaterial.Blur
                                        } else {
                                            s.extras.bgCards
                                        },
                                    ),
                                )
                                else -> s.copy(
                                    uiStyle = UiStyle.Miuix,
                                    glassMode = GlassMode.Liquid,
                                    extras = s.extras.copy(
                                        topBarBlur = true,
                                        bgCards = CardMaterial.Liquid,
                                    ),
                                )
                            }
                            controller.switchStyle(target)
                        }
                    )
                }

                val material = isMaterial()
                if (!material) {
                    // Card material pick: an OPTIMIZATION of how cards render,
                    // never a theme change — the shell keeps its glass mode.
                    DropdownPreference(
                        title = stringResource(R.string.advanced_material),
                        startAction = { PreferenceIcon(SettingIcons.material) },
                        summary = stringResource(R.string.advanced_material_sub),
                        items = listOf(
                            stringResource(R.string.material_card_standard),
                            stringResource(R.string.material_card_frosted),
                            stringResource(R.string.material_card_liquid),
                        ),
                        selectedIndex = when (extras.bgCards) {
                            CardMaterial.Solid -> 0
                            CardMaterial.Blur -> 1
                            CardMaterial.Liquid -> 2
                        },
                        onSelectedIndexChange = { index ->
                            controller.setExtras(
                                extras.copy(
                                    bgCards = when (index) {
                                        0 -> CardMaterial.Solid
                                        1 -> CardMaterial.Blur
                                        else -> CardMaterial.Liquid
                                    },
                                ),
                            )
                        }
                    )
                }

                if (!material && isLiquidEnabled()) {
                    ArrowPreference(
                        title = stringResource(R.string.glass_intensity),
                        startAction = { PreferenceIcon(SettingIcons.tune) },
                        summary = stringResource(R.string.glass_intensity_sub),
                        onClick = onGlassIntensity
                    )
                }
                DropdownPreference(
                    title = stringResource(R.string.icon_style),
                    startAction = { PreferenceIcon(SettingIcons.iconStyle) },
                    summary = stringResource(R.string.icon_style_sub),
                    items = SettingIconStyle.entries.map { stringResource(it.labelRes) },
                    selectedIndex = controller.iconStyle.ordinal,
                    onSelectedIndexChange = { controller.setIconStyle(SettingIconStyle.entries[it]) }
                )

                UiScalePreference()
                DropdownPreference(
                    title = stringResource(R.string.list_density),
                    startAction = { PreferenceIcon(SettingIcons.listDensity) },
                    summary = stringResource(R.string.list_density_sub),
                    items = ListDensity.entries.map { stringResource(it.labelRes) },
                    selectedIndex = extras.listDensity.ordinal,
                    onSelectedIndexChange = { controller.setExtras(extras.copy(listDensity = ListDensity.entries[it])) }
                )

                if (!material && shaderUsable()) {
                    SwitchPreference(
                        title = stringResource(R.string.smooth_corners),
                        startAction = { PreferenceIcon(SettingIcons.smoothCorners) },
                        summary = stringResource(R.string.smooth_corners_sub),
                        checked = extras.smoothCorners,
                        onCheckedChange = { controller.setExtras(extras.copy(smoothCorners = it)) }
                    )
                }
                DropdownPreference(
                    title = stringResource(R.string.top_bar_style),
                    startAction = { PreferenceIcon(SettingIcons.topBar) },
                    summary = stringResource(R.string.top_bar_style_sub),
                    items = TopBarStyle.entries.map { stringResource(it.labelRes) },
                    selectedIndex = extras.topBar.ordinal,
                    onSelectedIndexChange = { controller.setExtras(extras.copy(topBar = TopBarStyle.entries[it])) }
                )
                if (!material && shaderUsable()) {
                    SwitchPreference(
                        title = stringResource(R.string.top_bar_blur),
                        startAction = { PreferenceIcon(SettingIcons.material) },
                        summary = stringResource(R.string.top_bar_blur_sub),
                        checked = extras.topBarBlur,
                        onCheckedChange = { controller.setExtras(extras.copy(topBarBlur = it)) }
                    )
                }
                SwitchPreference(
                    title = stringResource(R.string.elastic_scroll),
                    startAction = { PreferenceIcon(SettingIcons.elasticScroll) },
                    summary = stringResource(R.string.elastic_scroll_sub),
                    checked = extras.elasticScroll,
                    onCheckedChange = { controller.setExtras(extras.copy(elasticScroll = it)) }
                )

                if (!material) {
                    DropdownPreference(
                        title = stringResource(R.string.dialog_position),
                        startAction = { PreferenceIcon(SettingIcons.dialogPosition) },
                        summary = stringResource(R.string.dialog_position_sub),
                        items = DialogPosition.entries.map { stringResource(it.labelRes) },
                        selectedIndex = extras.dialogPosition.ordinal,
                        onSelectedIndexChange = {
                            controller.setExtras(extras.copy(dialogPosition = DialogPosition.entries[it]))
                        }
                    )
                }
            }
        }
        item {
            ListCard(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.setting_press_feedback),
                    summary = stringResource(R.string.setting_press_feedback_sub),
                    startAction = { PreferenceIcon(SettingIcons.tune) },
                    checked = controller.pressFeedbackScale < 1f,
                    onCheckedChange = { on ->
                        controller.setPressFeedbackScale(if (on) 0.96f else 1f)
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.setting_shake_feedback),
                    summary = stringResource(R.string.setting_shake_feedback_sub),
                    startAction = { PreferenceIcon(SettingIcons.tune) },
                    checked = controller.shakeFeedback,
                    onCheckedChange = { controller.setShakeFeedback(it) },
                )
            }
        }

        item {
            AppIconPicker()
            Spacer(Modifier.height(8.dp))
        }

        item { SectionTitle(stringResource(R.string.theme_section_home)) }
        item {
            ThemeCard {
                ArrowPreference(
                    title = stringResource(R.string.home_bg_title),
                    startAction = { PreferenceIcon(SettingIcons.homeBackground) },
                    summary = stringResource(
                        if (controller.homeBackground.isEmpty()) R.string.home_bg_entry_off
                        else R.string.home_bg_entry_on
                    ),
                    onClick = onHomeBackground
                )
                DropdownPreference(
                    title = stringResource(R.string.home_title),
                    startAction = { PreferenceIcon(SettingIcons.homeTitle) },
                    summary = stringResource(R.string.home_title_sub),
                    items = HomeTitle.entries.map { stringResource(it.labelRes) },
                    selectedIndex = extras.homeTitle.ordinal,
                    onSelectedIndexChange = { controller.setExtras(extras.copy(homeTitle = HomeTitle.entries[it])) }
                )
                ArrowPreference(
                    title = stringResource(R.string.nav_tabs_title),
                    startAction = { PreferenceIcon(SettingIcons.navTabs) },
                    summary = stringResource(R.string.nav_tabs_sub),
                    onClick = onNavTabs
                )

                AnimatedVisibility(visible = isMaterial() || controller.glassMode == GlassMode.Off) {
                    DropdownPreference(
                        title = stringResource(R.string.nav_labels),
                        startAction = { PreferenceIcon(SettingIcons.navLabels) },
                        summary = stringResource(R.string.nav_labels_sub),
                        items = NavLabelMode.entries.map { stringResource(it.labelRes) },
                        selectedIndex = extras.navLabels.ordinal,
                        onSelectedIndexChange = { controller.setExtras(extras.copy(navLabels = NavLabelMode.entries[it])) }
                    )
                }
                DropdownPreference(
                    title = stringResource(R.string.wide_nav),
                    startAction = { PreferenceIcon(SettingIcons.wideNav) },
                    summary = stringResource(R.string.wide_nav_sub),
                    items = WideNav.entries.map { stringResource(it.labelRes) },
                    selectedIndex = extras.wideNav.ordinal,
                    onSelectedIndexChange = { controller.setExtras(extras.copy(wideNav = WideNav.entries[it])) }
                )

            }
        }

        item { SectionTitle(stringResource(R.string.theme_section_motion)) }
        item {
            ThemeCard {
                DropdownPreference(
                    title = stringResource(R.string.reduce_motion),
                    startAction = { PreferenceIcon(SettingIcons.reduceMotion) },
                    summary = stringResource(R.string.reduce_motion_sub),
                    items = MotionMode.entries.map { stringResource(it.labelRes) },
                    selectedIndex = controller.reduceMotionMode.ordinal,
                    onSelectedIndexChange = { controller.setReduceMotionMode(MotionMode.entries[it]) }
                )

                DropdownPreference(
                    title = stringResource(R.string.page_transition),
                    startAction = { PreferenceIcon(SettingIcons.pageTransition) },
                    summary = stringResource(
                        if (LocalReducedMotion.current) R.string.page_transition_reduced else R.string.page_transition_sub
                    ),
                    items = PageTransition.entries.map { stringResource(it.labelRes) },
                    selectedIndex = extras.pageTransition.ordinal,
                    enabled = !LocalReducedMotion.current,
                    onSelectedIndexChange = { controller.setExtras(extras.copy(pageTransition = PageTransition.entries[it])) }
                )
                DropdownPreference(
                    title = stringResource(R.string.predictive_back),
                    startAction = { PreferenceIcon(SettingIcons.predictiveBack) },
                    summary = stringResource(R.string.predictive_back_sub),
                    items = PredictiveBackMode.entries.map { stringResource(it.labelRes) },
                    selectedIndex = controller.predictiveBackMode.ordinal,
                    onSelectedIndexChange = { controller.setPredictiveBackMode(PredictiveBackMode.entries[it]) }
                )
                SwitchPreference(
                    title = stringResource(R.string.haptics),
                    startAction = { PreferenceIcon(SettingIcons.haptics) },
                    summary = stringResource(R.string.haptics_sub),
                    checked = extras.haptics,
                    onCheckedChange = { controller.setExtras(extras.copy(haptics = it)) }
                )

                TuningSlider(
                    title = stringResource(R.string.rebound_damping),
                    summary = stringResource(R.string.rebound_damping_sub, controller.reboundDamping),
                    value = controller.reboundDamping.toFloat(),
                    valueRange = 0f..100f,
                    format = { "${it.toInt()}%" },
                    icon = SettingIcons.reduceMotion,
                    onValueChange = { controller.setReboundDamping(it.toInt()) },
                )

                val rates = rememberSupportedRefreshRates()
                if (rates.isNotEmpty()) {
                    val selected = when (val pref = extras.refreshRate) {
                        HighRefreshRate.SYSTEM -> 0
                        HighRefreshRate.MAX -> 1
                        else -> (rates.indexOf(pref) + 1).takeIf { it > 0 } ?: 1
                    }
                    DropdownPreference(
                        title = stringResource(R.string.refresh_rate),
                        startAction = { PreferenceIcon(SettingIcons.refreshRate) },
                        summary = stringResource(R.string.refresh_rate_sub),
                        items = listOf(stringResource(R.string.refresh_rate_system)) +
                            rates.map { stringResource(R.string.refresh_rate_hz, it) },
                        selectedIndex = selected,
                        onSelectedIndexChange = { i ->
                            val value = when (i) {
                                0 -> HighRefreshRate.SYSTEM
                                1 -> HighRefreshRate.MAX
                                else -> rates[i - 1]
                            }
                            controller.setExtras(extras.copy(refreshRate = value))
                        }
                    )
                }
            }
        }

        item { SectionTitle(stringResource(R.string.theme_section_manage)) }
        item {
            ThemeCard {
                ArrowPreference(
                    title = stringResource(R.string.share_appearance),
                    startAction = { PreferenceIcon(SettingIcons.share) },
                    summary = stringResource(R.string.share_appearance_sub),
                    // Long press: pick the snapshots to pack (any subset —
                    // one, several or all) with their backgrounds into a zip.
                    modifier = Modifier.longPressThen { showExportSelect = true },
                    onClick = {
                        shareCode = AppearanceCode.export(controller.settings)
                        showShare = true
                    }
                )
                ArrowPreference(
                    title = stringResource(R.string.apply_appearance),
                    startAction = { PreferenceIcon(SettingIcons.importData) },
                    summary = stringResource(R.string.apply_appearance_sub),
                    // Long press: import an appearance pack (zip) from files —
                    // works across any app built on this template.
                    modifier = Modifier.longPressThen {
                        importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                    },
                    onClick = { showApply = true }
                )
                ArrowPreference(
                    title = stringResource(R.string.reset_appearance),
                    startAction = { PreferenceIcon(SettingIcons.resetAppearance) },
                    summary = stringResource(R.string.reset_appearance_sub),
                    onClick = { showResetConfirm = true }
                )
            }
        }

        item { SectionTitle(stringResource(R.string.appearance_snapshots)) }
        item {
            ThemeCard {
                Column {
                    ArrowPreference(
                        title = stringResource(R.string.snapshot_save),
                        summary = stringResource(R.string.appearance_snapshots_sub),
                        startAction = { PreferenceIcon(SettingIcons.importData) },
                        onClick = {
                            saveSelection = snapshotSlots.map { it == controller.settings.styleSlot() || controller.styleLinked }
                            showSnapshotSave = true
                        },
                    )
                    if (snapshots.isEmpty()) {
                        Text(
                            text = stringResource(R.string.snapshot_empty),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    } else {
                        // Preview cards, styled after the glass preview above:
                        // the wallpaper thumbnail plus a translucent pill.
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(snapshots, key = { _, snap -> snap.id }) { _, snap ->
                                val thumbFile = remember(snap.id) { AppearanceSnapshots.thumb(context, snap.id) }
                                val thumbBitmap = remember(thumbFile) {
                                    thumbFile?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap()
                                }
                                // The SAME mockup preview as above, just smaller,
                                // wearing this snapshot's wallpaper.
                                Column(
                                    modifier = Modifier
                                        .width(148.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .combinedClickable(
                                            onClick = { pendingSnapshotApply = snap },
                                            onDoubleClick = { pendingSnapshotRestore = snap },
                                            onLongClick = { pendingSnapshotDelete = snap },
                                        )
                                        .padding(6.dp),
                                ) {
                                    ThemePreview(
                                        pages = true,
                                        frameWidth = 128.dp,
                                        backgroundOverride = thumbBitmap,
                                    )
                                    Text(
                                        text = AppearanceSnapshots.themes(context, snap.id)
                                            .joinToString(" · ") { slot -> slotLabels[slot] ?: frostedLabel },
                                        modifier = Modifier.padding(top = 2.dp),
                                        fontSize = 10.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = AppearanceSnapshots.label(snap.time),
                                        modifier = Modifier
                                            .padding(top = 6.dp, bottom = 2.dp)
                                            .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.72f), Capsule())
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        fontSize = 10.sp,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    ShareAppearanceDialog(show = showShare, code = shareCode, onDismiss = { showShare = false })
    ApplyAppearanceDialog(
        show = showApply,
        onDismiss = { showApply = false },
        onApply = { text -> controller.importAppearance(text).also { ok -> if (ok) showApply = false } },
    )

    ResetAppearanceDialog(
        show = showResetConfirm,
        onDismiss = { showResetConfirm = false },
        onConfirm = {
            showResetConfirm = false
            controller.resetAppearance()
        },
    )

    SnapshotScopeDialog(
        title = stringResource(R.string.snapshot_save),
        summary = stringResource(R.string.snapshot_pick_themes),
        confirmText = stringResource(R.string.snapshot_save),
        themeLabels = snapshotLabels,
        selection = saveSelection,
        onSelectionChange = { saveSelection = it },
        show = showSnapshotSave,
        onDismiss = { showSnapshotSave = false },
        onConfirm = {
            showSnapshotSave = false
            val configs = snapshotSlots.mapIndexedNotNull { index, slot ->
                if (saveSelection[index]) {
                    slot to StyleArchive.configFor(context, slot, controller.settings)
                        .copy(styleLinked = controller.styleLinked)
                } else {
                    null
                }
            }.toMap()
            if (configs.isNotEmpty()) {
                val wallpaper = HomeBackground.file(context, controller.homeBackground)
                AppearanceSnapshots.save(context, configs, wallpaper, controller.styleLinked)
                snapshots = AppearanceSnapshots.all(context)
                Toast.makeText(context, snapshotSavedMsg, Toast.LENGTH_SHORT).show()
            }
        },
    )
    pendingSnapshotRestore?.let { snap ->
        val payload = remember(snap.id) { AppearanceSnapshots.loadPayload(context, snap.id) }
        var restoreSelection by remember(snap.id) {
            // Snapshot payload: styles it contains (legacy: applies to the
            // current style only). Nothing included -> current style only.
            mutableStateOf(
                snapshotSlots.map { slot ->
                    if (payload.configs.isEmpty()) {
                        slot == controller.settings.styleSlot()
                    } else {
                        slot in payload.configs
                    }
                },
            )
        }
        SnapshotScopeDialog(
            title = stringResource(R.string.appearance_snapshots),
            summary = stringResource(R.string.snapshot_restore_pick),
            confirmText = stringResource(R.string.apply_appearance),
            themeLabels = snapshotLabels,
            selection = restoreSelection,
            onSelectionChange = { restoreSelection = it },
            show = true,
            onDismiss = { pendingSnapshotRestore = null },
            onConfirm = {
                pendingSnapshotRestore = null
                if (payload.legacy != null) {
                    controller.restoreSnapshot(payload.legacy)
                    return@SnapshotScopeDialog
                }
                // The snapshot also carries the link relation between styles.
                controller.setStyleLinked(payload.linked)
                val currentSlot = controller.settings.styleSlot()
                snapshotSlots.forEachIndexed { index, slot ->
                    if (restoreSelection[index]) {
                        payload.configs[slot]?.let { config ->
                            // The background travels with the config: re-import
                            // the snapshot's own wallpaper for this style.
                            val patched = AppearanceSnapshots.restoreConfigWithBackground(
                                context, snap.id, slot, config, controller.settings.homeBackground,
                            )
                            StyleArchive.apply(
                                context, slot, patched,
                                currentSlot = currentSlot,
                                restore = controller::restoreSnapshot,
                            )
                        }
                    }
                }
            },
        )
    }
    val exportRows = remember(showExportSelect, snapshots) {
        if (!showExportSelect) {
            emptyList()
        } else {
            snapshots.map { snap ->
                SnapshotExportRow(
                    snap.id,
                    AppearanceSnapshots.label(snap.time) + " · " +
                        AppearanceSnapshots.themes(context, snap.id)
                            .joinToString(" · ") { slotLabels[it] ?: frostedLabel },
                )
            }
        }
    }
    SnapshotSelectExportDialog(
        show = showExportSelect,
        rows = exportRows,
        onDismiss = { showExportSelect = false },
        onConfirm = { ids ->
            showExportSelect = false
            pendingExportIds = ids
            showExportDialog = true
        },
    )
    SnapshotExportDialog(
        show = showExportDialog,
        onDismiss = {
            showExportDialog = false
            pendingExportIds = null
        },
        onDefault = {
            showExportDialog = false
            exportToDefault()
            pendingExportIds = null
        },
        onManual = {
            showExportDialog = false
            exportManualLauncher.launch(AppearanceSnapshots.exportFileName())
        },
    )
    SnapshotApplyDialog(
        show = pendingSnapshotApply != null,
        onDismiss = { pendingSnapshotApply = null },
        onConfirm = {
            val snap = pendingSnapshotApply
            pendingSnapshotApply = null
            if (snap != null) {
                val payload = AppearanceSnapshots.loadPayload(context, snap.id)
                if (payload.legacy != null) {
                    controller.restoreSnapshot(payload.legacy)
                } else {
                    // Apply EVERYTHING the snapshot holds: the link relation,
                    // every style config and its own background image.
                    controller.setStyleLinked(payload.linked)
                    val currentSlot = controller.settings.styleSlot()
                    payload.configs.forEach { (slot, config) ->
                        val patched = AppearanceSnapshots.restoreConfigWithBackground(
                            context, snap.id, slot, config, controller.settings.homeBackground,
                        )
                        StyleArchive.apply(
                            context, slot, patched,
                            currentSlot = currentSlot,
                            restore = controller::restoreSnapshot,
                        )
                    }
                }
                snapshots = AppearanceSnapshots.all(context)
            }
        },
    )
    SnapshotDeleteDialog(
        show = pendingSnapshotDelete != null,
        onDismiss = { pendingSnapshotDelete = null },
        onConfirm = {
            val snap = pendingSnapshotDelete
            pendingSnapshotDelete = null
            if (snap != null) AppearanceSnapshots.delete(context, snap.id)
            snapshots = AppearanceSnapshots.all(context)
        },
    )

    val key = controller.monetKeyColor
    CustomKeyColorDialog(
        show = showGlobalDye,
        title = globalDyeTitle,
        summary = globalDyeSummary,
        initial = if (key != 0 && key != KeyColorFromBackground) key else DefaultCustomKeyColor,
        onDismiss = { showGlobalDye = false },
        onConfirm = { argb ->
            showGlobalDye = false
            // GLOBAL dye: the picked colour seeds every surface in the scheme.
            controller.setGlobalDyeColor(argb)
        },
    )
    CustomKeyColorDialog(
        show = showCustomColor,
        initial = if (key != 0 && key != KeyColorFromBackground && MonetKeyColors.none { it.argb == key }) key
        else DefaultCustomKeyColor,
        onDismiss = { showCustomColor = false },
        onConfirm = { argb ->
            showCustomColor = false

            controller.setMonetKeyColor(argb)
        },
    )
}

private val ThemeModeTabLabels = listOf(
    R.string.theme_mode_tab_system,
    R.string.theme_light,
    R.string.theme_dark,
)

private enum class MonetKeyColor(@androidx.annotation.StringRes val labelRes: Int, val argb: Int) {
    Red(R.string.monet_color_red, 0xFFE5484D.toInt()),
    Pink(R.string.monet_color_pink, 0xFFD6409F.toInt()),
    Purple(R.string.monet_color_purple, 0xFF8E4EC6.toInt()),
    DeepPurple(R.string.monet_color_deep_purple, 0xFF6E56CF.toInt()),
    Indigo(R.string.monet_color_indigo, 0xFF3E63DD.toInt()),
    Blue(R.string.monet_color_blue, 0xFF1B6BFF.toInt()),
    Cyan(R.string.monet_color_cyan, 0xFF05A2C2.toInt()),
    Teal(R.string.monet_color_teal, 0xFF12A594.toInt()),
    Green(R.string.monet_color_green, 0xFF30A46C.toInt()),
    Yellow(R.string.monet_color_yellow, 0xFFF5D90A.toInt()),
    Amber(R.string.monet_color_amber, 0xFFFFB224.toInt()),
    Orange(R.string.monet_color_orange, 0xFFF76808.toInt()),
    Brown(R.string.monet_color_brown, 0xFFAD7F58.toInt()),
    BlueGrey(R.string.monet_color_blue_grey, 0xFF687D91.toInt()),
    Sakura(R.string.monet_color_sakura, 0xFFF5A3B7.toInt()),
}

private val MonetKeyColors = MonetKeyColor.entries

private val MonetPaletteStyleLabels = listOf(
    R.string.monet_style_tonal_spot,
    R.string.monet_style_neutral,
    R.string.monet_style_vibrant,
    R.string.monet_style_expressive,
    R.string.monet_style_rainbow,
    R.string.monet_style_fruit_salad,
    R.string.monet_style_monochrome,
    R.string.monet_style_fidelity,
    R.string.monet_style_content,
)

@Composable
private fun ThemeCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        contentPadding = PaddingValues(0.dp)
    ) {
        content()
    }
}

@Composable
fun ThemePreview(
    pages: Boolean = false,
    modifier: Modifier = Modifier,
    frameWidth: Dp? = null,
    backgroundOverride: ImageBitmap? = null,
) {
    val controller = LocalAppController.current
    val colors = MiuixTheme.colorScheme
    val configuration = LocalConfiguration.current
    val screenRatio = configuration.screenWidthDp.toFloat() / configuration.screenHeightDp.toFloat()

    val tabs = remember {
        controller.settings.navLayout().order
    }
    val tabCount = tabs.size
    val previewPages = remember(tabs, pages) {
        if (!pages) listOf(MainNavTab.DASHBOARD_READ)
        else listOf(MainNavTab.DASHBOARD_READ, MainNavTab.HARDWARE_VAULT)
    }
    val pagerState = rememberPagerState { previewPages.size }
    val activeTab = tabs.indexOf(previewPages[pagerState.currentPage.coerceIn(0, previewPages.lastIndex)])

    val material = isMaterial()
    val floating = !material && controller.glassMode != GlassMode.Off
    val zc = ZeroTheme.colors
    val dark = LocalIsDark.current

    val frame = RoundedCornerShape(20.dp)

    val pageColor = if (material) zc.page else colors.surface
    val textColor = if (material) zc.content else colors.onSurface
    val cardColor = if (material) zc.card else colors.surfaceContainer
    val selected = colors.primary
    val unselected = textColor.copy(alpha = if (floating) 1f else 0.5f)

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = (frameWidth?.let { Modifier.width(it) } ?: Modifier.fillMaxWidth(0.4f))
                .aspectRatio(screenRatio)
                .clip(frame)
                .background(pageColor)

                .border(1.dp, colors.dividerLine, frame)
        ) {
            // One wallpaper for every preview page: snapshot override, then the
            // shell's shared PageBackground, then a local decode. The same
            // bitmap instance is drawn on each page of the mockup pager.
            val background = backgroundOverride
                ?: LocalPageBackground.current?.bitmap
                ?: rememberHomeBackground()
            val dimPercent = LocalPageBackground.current?.dim ?: controller.homeBackgroundDim
            val extras = controller.extras

            val bgCard = if (background != null && extras.bgCards != CardMaterial.Solid) cardColor.copy(alpha = 0.6f) else cardColor
            // Shell semantics, exactly like the real app: the wallpaper is
            // drawn ONCE behind the pager and stays fixed to the frame while
            // the mockup pages slide over it — the background never moves with
            // the swipe.
            if (background != null) {
                HomeBackgroundImage(
                    bitmap = background,
                    dimPercent = dimPercent,
                    modifier = Modifier.matchParentSize(),
                    veil = pageColor
                )
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.matchParentSize(),
                userScrollEnabled = previewPages.size > 1,
            ) { page ->
                val tab = previewPages[page]

                Box(Modifier.fillMaxSize()) {
                    val card = if (background != null) bgCard else cardColor
                    when (tab) {
                        MainNavTab.HARDWARE_VAULT -> SettingsMiniPreview(cardColor = card, textColor = textColor)
                        else -> HomeMiniPreview(cardColor = card, textColor = textColor)
                    }
                }
            }

            if (floating) {
                val capsule = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .height(28.dp)
                        .clip(capsule)
                        .background(cardColor.copy(alpha = 0.85f))
                        .border(0.5.dp, textColor.copy(alpha = 0.1f), capsule)
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(tabCount) { PreviewTab(13, if (it == activeTab) selected else unselected) }
                }
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    if (!material) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.5.dp)
                                .background(textColor.copy(alpha = 0.1f))
                        )
                    }
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .fillMaxWidth()
                            .background(pageColor)
                            .padding(top = 2.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(tabCount) { PreviewTab(15, if (it == activeTab) selected else unselected) }
                    }
                }
            }
        }
        if (previewPages.size > 1) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                previewPages.indices.forEach { i ->
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(if (i == pagerState.currentPage) colors.primary else textColor.copy(alpha = 0.2f))
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewTab(sizeDp: Int, color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color)
    )
}

/**
 * Long-press detector that runs on the Initial pass WITHOUT consuming
 * gestures: taps and scrolls pass through to the row underneath untouched.
 * A completed long press fires [action] and then swallows the rest of the
 * gesture so the row's own click does not also fire.
 */
@Composable
private fun Modifier.longPressThen(action: () -> Unit): Modifier = composed {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Job?>(null) }
    var fired by remember { mutableStateOf(false) }
    Modifier.pointerInput(action) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            fired = false
            pending = scope.launch {
                delay(viewConfiguration.longPressTimeoutMillis)
                action()
                fired = true
                down.consume()
            }
            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val change = event.changes.firstOrNull() ?: break
                    if (!change.pressed) break
                    val job = pending
                    if (job?.isActive == true) {
                        // Movement cancels the pending long press; the gesture
                        // stays free for scrolling and the row's own handling.
                        if (change.positionChange() != Offset.Zero) job.cancel()
                    } else if (fired) {
                        // Long press fired: swallow the rest so the click below
                        // does not also trigger.
                        change.consume()
                    }
                }
            } finally {
                pending?.cancel()
            }
        }
    }
}
