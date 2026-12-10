package cn.nfctoolbox.zeroui.settings

import android.widget.Toast
import com.zeroui.kit.theme.CardMaterial
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cn.nfctoolbox.R
import cn.nfctoolbox.zeroui.data.HomeBackground
import com.zeroui.kit.components.CircularProgressIndicator
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.TextField
import cn.nfctoolbox.zeroui.data.NetworkWallpaper
import cn.nfctoolbox.zeroui.data.ShareLink
import cn.nfctoolbox.zeroui.data.SystemWallpaper
import com.zeroui.kit.theme.isMaterial
import com.zeroui.kit.motion.impactShake
import com.zeroui.kit.motion.pressScale
import com.zeroui.kit.components.TextButton
import androidx.compose.ui.text.style.TextOverflow
import com.zeroui.kit.glass.isLiquidGlassSupported
import com.zeroui.kit.components.Badge
import com.zeroui.kit.components.PreferenceIcon
import com.zeroui.kit.components.SettingIcons
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.DropdownPreference
import com.zeroui.kit.components.ConfirmDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import kotlin.math.abs

private val DimLevels = listOf(0, 20, 40, 60)
private val DimLabels = listOf(
    R.string.home_bg_dim_none,
    R.string.home_bg_dim_light,
    R.string.home_bg_dim_medium,
    R.string.home_bg_dim_heavy,
)

private val BlurLabels = listOf(
    R.string.home_bg_dim_none,
    R.string.home_bg_blur_light,
    R.string.home_bg_blur_medium,
    R.string.home_bg_blur_strong,
)

@Composable
internal fun HomeBackgroundPage(pad: PaddingValues, toast: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = LocalAppController.current

    val latest by rememberUpdatedState(controller)
    val current = controller.homeBackground

    var importing by remember { mutableStateOf(false) }

    var historyVersion by remember { mutableIntStateOf(0) }
    val history by produceState(emptyList<File>(), historyVersion) {
        value = withContext(Dispatchers.IO) { HomeBackground.history(context) }
    }
    // Soft built-in wallpapers: which preset is being rendered right now.
    var busyPresetId by remember { mutableStateOf<String?>(null) }
    val softAppliedMsg = stringResource(R.string.soft_wp_applied)
    var pendingDelete by remember { mutableStateOf<File?>(null) }

    val importFailed = stringResource(R.string.home_bg_import_failed)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                HomeBackground.import(context, uri, keep = latest.homeBackground)
            }
            importing = false
            if (name == null) toast(importFailed)
            else {
                latest.setHomeBackground(name)
                historyVersion++
            }
        }
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pad) {
        item {
            Spacer(Modifier.height(32.dp))
            ThemePreview()
            Spacer(Modifier.height(32.dp))
        }

        item {
            Card(
                modifier = Modifier.padding(horizontal = 12.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = stringResource(R.string.home_bg_pick),
                    startAction = { PreferenceIcon(SettingIcons.homeBackground) },
                    summary = stringResource(if (importing) R.string.home_bg_importing else R.string.home_bg_pick_sub),
                    onClick = {
                        if (!importing) {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    }
                )
                // The tuning rows are always reachable: the wallpaper scope and the
                // background controls must not hide behind an empty background.
                Column {
                    val dimIndex = DimLevels.indices.minBy { abs(DimLevels[it] - controller.homeBackgroundDim) }
                    DropdownPreference(
                        title = stringResource(R.string.home_bg_dim),
                        startAction = { PreferenceIcon(SettingIcons.tune) },
                        summary = stringResource(R.string.home_bg_dim_sub),
                        items = DimLabels.map { stringResource(it) },
                        selectedIndex = dimIndex,
                        onSelectedIndexChange = { controller.setHomeBackgroundDim(DimLevels[it]) }
                    )
                    val extras = controller.extras
                    DropdownPreference(
                        title = stringResource(R.string.home_bg_blur),
                        startAction = { PreferenceIcon(SettingIcons.material) },
                        summary = stringResource(R.string.home_bg_blur_sub),
                        items = BlurLabels.map { stringResource(it) },
                        selectedIndex = extras.bgBlur,
                        onSelectedIndexChange = { controller.setExtras(extras.copy(bgBlur = it)) }
                    )

                    val materials = CardMaterial.entries.filter {
                        it != CardMaterial.Liquid || (isLiquidGlassSupported() && !isMaterial())
                    }
                    DropdownPreference(
                        title = stringResource(R.string.home_bg_cards),
                        startAction = { PreferenceIcon(SettingIcons.layers) },
                        summary = stringResource(
                            if (isMaterial()) R.string.home_bg_cards_sub_material else R.string.home_bg_cards_sub
                        ),
                        items = materials.map { stringResource(it.labelRes) },
                        selectedIndex = materials.indexOf(extras.bgCards).coerceAtLeast(0),
                        onSelectedIndexChange = { controller.setExtras(extras.copy(bgCards = materials[it])) }
                    )
                    DropdownPreference(
                        title = stringResource(R.string.home_bg_scope),
                        startAction = { PreferenceIcon(SettingIcons.apps) },
                        summary = stringResource(R.string.home_bg_scope_sub),
                        items = BackgroundScope.entries.map { stringResource(it.labelRes) },
                        selectedIndex = extras.bgScope.ordinal,
                        onSelectedIndexChange = { controller.setExtras(extras.copy(bgScope = BackgroundScope.entries[it])) }
                    )
                    // Removing only makes sense once there is a background.
                    AnimatedVisibility(visible = current.isNotEmpty()) {
                        ArrowPreference(
                            title = stringResource(R.string.home_bg_remove),
                            startAction = { PreferenceIcon(SettingIcons.reset) },
                            summary = stringResource(R.string.home_bg_remove_sub),
                            onClick = { controller.setHomeBackground("") }
                        )
                    }
                }
            }
        }

        item {
            // Wallpaper extras: how cards sit on the image and how the bars
            // soften what scrolls beneath them.
            Column {
                val extras = controller.extras
                TuningSlider(
                    title = stringResource(R.string.home_bg_card_alpha),
                    summary = stringResource(R.string.home_bg_card_alpha_sub),
                    value = extras.bgCardAlpha.toFloat(),
                    valueRange = 0f..100f,
                    format = { "${it.toInt()}%" },
                    icon = SettingIcons.layers,
                    onValueChange = { controller.setExtras(extras.copy(bgCardAlpha = it.toInt())) },
                )
                TuningSlider(
                    title = stringResource(R.string.glass_param_blur),
                    summary = stringResource(R.string.glass_param_blur_sub),
                    value = controller.glassBlurRadiusDp,
                    valueRange = 0f..40f,
                    format = { "${it.toInt()} dp" },
                    icon = SettingIcons.material,
                    onValueChange = { controller.setGlassBlurRadiusDp(it) },
                )
                ListCard(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    SwitchPreference(
                        title = stringResource(R.string.top_bar_blur),
                        summary = stringResource(R.string.top_bar_blur_sub),
                        startAction = { PreferenceIcon(SettingIcons.topBar) },
                        checked = extras.topBarBlur,
                        onCheckedChange = { controller.setExtras(extras.copy(topBarBlur = it)) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.bottom_bar_blur),
                        summary = stringResource(R.string.bottom_bar_blur_sub),
                        startAction = { PreferenceIcon(SettingIcons.wideNav) },
                        checked = extras.bottomBarBlur,
                        onCheckedChange = { controller.setExtras(extras.copy(bottomBarBlur = it)) },
                    )
                }
            }
        }

        item {
            val source = controller.wallpaperSource
            val msgInvalid = stringResource(R.string.wallpaper_msg_invalid)
            val msgDownloading = stringResource(R.string.wallpaper_msg_downloading)
            val msgLiveOk = stringResource(R.string.wallpaper_msg_live_ok)
            val msgFailed = stringResource(R.string.home_bg_import_failed)
            Card(
                modifier = Modifier.padding(horizontal = 12.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                DropdownPreference(
                    title = stringResource(R.string.wallpaper_source),
                    startAction = { PreferenceIcon(SettingIcons.monet) },
                    summary = stringResource(R.string.wallpaper_source_sub),
                    items = WallpaperSource.entries.map { stringResource(it.labelRes) },
                    selectedIndex = source.ordinal,
                    onSelectedIndexChange = { controller.setWallpaperSource(WallpaperSource.entries[it]) },
                )
                when (source) {
                    WallpaperSource.System -> {
                        val active = SystemWallpaper.isAvailable(context)
                        Text(
                            text = stringResource(
                                if (active) R.string.wallpaper_system_active else R.string.wallpaper_system_denied
                            ),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        if (!SystemWallpaper.hasAllFilesAccess()) {
                            ArrowPreference(
                                title = stringResource(R.string.wallpaper_system_grant_action),
                                summary = stringResource(R.string.wallpaper_system_grant_sub),
                                startAction = { PreferenceIcon(SettingIcons.monet) },
                                onClick = {
                                    runCatching {
                                        context.startActivity(SystemWallpaper.allFilesAccessSettingsIntent(context))
                                    }
                                },
                            )
                        }
                    }
                    WallpaperSource.Network -> {
                        var urlText by remember { mutableStateOf(controller.wallpaperUrl) }
                        var busy by remember { mutableStateOf(false) }
                        // Failure page effect: a failed fetch leaves a visible
                        // state with a retry action instead of only a toast.
                        var lastFailedUrl by remember { mutableStateOf<String?>(null) }

                        // Applies a resolved URL list. Every image lands in the
                        // history (so a favourite can be kept later); cached
                        // mode also switches the background slot, live mode
                        // keeps fetching from the network.
                        fun startApply(parsed: List<String>) {
                            busy = true
                            controller.setWallpaperUrl(urlText)
                            scope.launch {
                                toast(msgDownloading)
                                // Network failures must degrade to a toast, not
                                // kill the process: a dead preset API used to
                                // crash the app on tap.
                                val last = runCatching {
                                    withContext(Dispatchers.IO) {
                                        var result: String? = null
                                        for (u in parsed) {
                                            val imported = NetworkWallpaper.import(
                                                context, u,
                                                keep = controller.homeBackground,
                                            )
                                            if (imported != null) result = imported
                                        }
                                        result
                                    }
                                }.getOrNull()
                                busy = false
                                if (last == null) {
                                    toast(msgFailed)
                                } else {
                                    if (controller.wallpaperCache) {
                                        controller.setHomeBackground(last)
                                    }
                                    controller.setWallpaperUrlIndex(0)
                                    historyVersion++
                                    if (!controller.wallpaperCache) toast(msgLiveOk)
                                }
                            }
                        }

                        // A pasted share message is resolved straight to the
                        // original image URLs and applied — no landing page,
                        // no app prompt, nothing to clean up by hand.
                        fun triggerShare(share: ShareLink) {
                            busy = true
                            toast(msgDownloading)
                            scope.launch {
                                val resolved = NetworkWallpaper.resolveShare(share)
                                if (resolved.isEmpty()) {
                                    busy = false
                                    toast(msgFailed)
                                } else {
                                    urlText = resolved.joinToString("\n")
                                    startApply(resolved)
                                }
                            }
                        }

                        // Built-in random source: tap = download, keep it in
                        // history, merge into the rotation list and show it.
                        fun applyPreset(url: String) {
                            busy = true
                            toast(msgDownloading)
                            scope.launch {
                                // A failing random API (5xx, rate limit, junk
                                // body) throws inside the downloader; catch it
                                // here so the tap degrades to a toast.
                                val imported = runCatching {
                                    withContext(Dispatchers.IO) {
                                        NetworkWallpaper.import(
                                            context, url,
                                            keep = controller.homeBackground,
                                        )
                                    }
                                }.getOrNull()
                                val list = NetworkWallpaper.urls(controller.wallpaperUrl).toMutableList()
                                val index = list.indexOf(url).takeIf { it >= 0 }
                                    ?: list.size.also { list.add(url) }
                                val joined = list.joinToString("\n")
                                urlText = joined
                                controller.setWallpaperUrl(joined)
                                controller.setWallpaperUrlIndex(index)
                                busy = false
                                if (imported != null) {
                                    controller.setHomeBackground(imported)
                                    historyVersion++
                                    lastFailedUrl = null
                                } else {
                                    lastFailedUrl = url
                                    toast(msgFailed)
                                }
                            }
                        }

                        TextField(
                            value = urlText,
                            onValueChange = { text ->
                                urlText = text
                                val share = NetworkWallpaper.detectShare(text)
                                if (share != null && !busy) triggerShare(share)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            label = stringResource(R.string.wallpaper_url_hint),
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_url_sub),
                            modifier = Modifier.padding(horizontal = 16.dp),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_presets),
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val presets = listOf(
                                R.string.wallpaper_preset_upx8 to
                                    "https://wp.upx8.com/api.php?resolution=1080x2340",
                                R.string.wallpaper_preset_xiaowon to
                                    "https://eopfapi.xiaowon.cn/pic?img=v",
                                R.string.wallpaper_preset_elaina to
                                    "https://api.elaina.cat/random/mobile",
                                R.string.wallpaper_preset_picsum to
                                    "https://picsum.photos/1080/2340",
                                R.string.wallpaper_preset_bing to
                                    "https://bing.img.run/1080x2340.php",
                                R.string.wallpaper_preset_dmoe to
                                    "https://www.dmoe.cc/random.php",
                                R.string.wallpaper_preset_gh to
                                    "https://api.paugram.com/wallpaper/",
                            )
                            presets.forEach { (labelRes, presetUrl) ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.08f))
                                        .clickable(enabled = !busy) { applyPreset(presetUrl) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                        if (lastFailedUrl != null) {
                            ListCard(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .impactShake(lastFailedUrl)
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PreferenceIcon(SettingIcons.reset)
                                    Spacer(Modifier.size(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.wallpaper_busy),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = lastFailedUrl.orEmpty(),
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                    TextButton(
                                        text = stringResource(R.string.retry),
                                        onClick = { applyPreset(lastFailedUrl.orEmpty()) },
                                    )
                                }
                            }
                        }
                        SwitchPreference(
                            title = stringResource(R.string.wallpaper_cache),
                            startAction = { PreferenceIcon(SettingIcons.monet) },
                            summary = stringResource(R.string.wallpaper_cache_sub),
                            checked = controller.wallpaperCache,
                            onCheckedChange = { controller.setWallpaperCache(it) },
                        )
                        ArrowPreference(
                            title = stringResource(
                                if (controller.wallpaperCache) R.string.wallpaper_apply_cache
                                else R.string.wallpaper_apply_live
                            ),
                            summary = stringResource(
                                when {
                                    busy -> R.string.wallpaper_busy
                                    controller.wallpaperCache -> R.string.wallpaper_apply_cache_sub
                                    else -> R.string.wallpaper_apply_live_sub
                                }
                            ),
                            startAction = { PreferenceIcon(SettingIcons.monet) },
                            onClick = {
                                if (!busy) {
                                    val share = NetworkWallpaper.detectShare(urlText)
                                    if (share != null) {
                                        triggerShare(share)
                                    } else {
                                        val parsed = NetworkWallpaper.urls(urlText)
                                        if (parsed.isEmpty()) {
                                            toast(msgInvalid)
                                        } else {
                                            startApply(parsed)
                                        }
                                    }
                                }
                            },
                        )
                    }
                    WallpaperSource.Local -> Unit
                }
                SwitchPreference(
                    title = stringResource(R.string.wallpaper_rotate),
                    startAction = { PreferenceIcon(SettingIcons.reduceMotion) },
                    summary = stringResource(R.string.wallpaper_rotate_sub),
                    checked = controller.wallpaperRotate,
                    onCheckedChange = { controller.setWallpaperRotate(it) },
                )
                if (controller.wallpaperRotate) {
                    val intervals = listOf(5, 15, 30, 60, 120)
                    DropdownPreference(
                        title = stringResource(R.string.wallpaper_rotate_interval),
                        startAction = { PreferenceIcon(SettingIcons.reduceMotion) },
                        summary = stringResource(R.string.wallpaper_rotate_interval_sub),
                        items = intervals.map { stringResource(R.string.wallpaper_minutes, it) },
                        selectedIndex = intervals.indexOf(controller.wallpaperRotateMinutes)
                            .takeIf { it >= 0 } ?: intervals.indexOf(30),
                        onSelectedIndexChange = { controller.setWallpaperRotateMinutes(intervals[it]) },
                    )
                }
            }
        }

        item {
            HistoryCard(
                history = history,
                current = current,
                busyPresetId = busyPresetId,
                onApplyPreset = { preset ->
                    if (busyPresetId == null) {
                        busyPresetId = preset.id
                        scope.launch {
                            val imported = withContext(Dispatchers.IO) {
                                SoftWallpaper.apply(context, preset, keep = current)
                            }
                            busyPresetId = null
                            if (imported != null) {
                                controller.setHomeBackground(imported)
                                historyVersion++
                                toast(softAppliedMsg)
                            } else {
                                toast(importFailed)
                            }
                        }
                    }
                },
                onApply = { file ->
                    if (file.name != current) {
                        // Apply at the card's own strip position: no touch, no
                        // list reload (a reload re-keys the row and janks), the
                        // strip just scrolls the selection to the centre.
                        controller.setHomeBackground(file.name)
                    }
                },
                onDelete = { pendingDelete = it }
            )
        }

        item { SectionTitle(stringResource(R.string.home_info_sections)) }
        item {
            Card(
                modifier = Modifier.padding(horizontal = 12.dp),
                contentPadding = PaddingValues(0.dp),
            ) {
                val sections = controller.observe { it.homeInfoSections }
                    .split(',').map { it.trim() }.filter { it.isNotEmpty() }
                fun toggle(key: String, on: Boolean) {
                    val next = if (on) {
                        (sections + key).distinct()
                    } else {
                        sections - key
                    }
                    controller.setHomeInfoSections(next.joinToString(","))
                }
                val rows = listOf(
                    Triple("device", R.string.info_section_device, SettingIcons.apps),
                    Triple("security", R.string.info_section_security, SettingIcons.material),
                    Triple("root", R.string.info_section_root, SettingIcons.tune),
                    Triple("xposed", R.string.info_section_xposed, SettingIcons.layers),
                )
                rows.forEach { (key, titleRes, icon) ->
                    SwitchPreference(
                        title = stringResource(titleRes),
                        startAction = { PreferenceIcon(icon) },
                        checked = key in sections,
                        onCheckedChange = { toggle(key, it) },
                    )
                }
            }
        }
    }

    pendingDelete?.let { file ->
        val inUse = file.name == current
        ConfirmDialog(
            title = stringResource(R.string.home_bg_delete_title),
            message = stringResource(if (inUse) R.string.home_bg_delete_current_msg else R.string.home_bg_delete_msg),
            confirmText = stringResource(R.string.home_bg_delete_do),
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                if (inUse) controller.setHomeBackground("")
                scope.launch {
                    withContext(Dispatchers.IO) { HomeBackground.delete(context, file.name) }
                    historyVersion++
                }
            }
        )
    }
}

@Composable
private fun HistoryCard(
    history: List<File>,
    current: String,
    busyPresetId: String?,
    onApplyPreset: (SoftWallpaper.Preset) -> Unit,
    onApply: (File) -> Unit,
    onDelete: (File) -> Unit,
) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(0.dp)
        ) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.home_bg_history),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    if (history.isNotEmpty()) {
                        Spacer(Modifier.size(8.dp))
                        Badge(text = "${history.size}/${HomeBackground.MAX_HISTORY}", accent = false)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.home_bg_history_sub),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )

                // Built-in soft wallpapers: rendered on device, no network.
                // Light base + pastel halos for calm home pages.
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(SoftWallpaper.presets, key = { _, it -> it.id }) { _, preset ->
                        val thumb by produceState<ImageBitmap?>(null, preset.id) {
                            value = withContext(Dispatchers.IO) {
                                SoftWallpaper.thumb(preset).asImageBitmap()
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(104.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 96.dp, height = 200.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .combinedClickable(onClick = { onApplyPreset(preset) }),
                            ) {
                                val image = thumb
                                if (image != null) {
                                    Image(
                                        bitmap = image,
                                        contentDescription = preset.id,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Box(
                                        Modifier.fillMaxSize()
                                            .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                                    )
                                }
                                if (busyPresetId == preset.id) {
                                    Box(
                                        Modifier.fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.25f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = stringResource(preset.labelRes),
                                fontSize = 10.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(thickness = 0.5.dp, color = MiuixTheme.colorScheme.dividerLine)
                Spacer(Modifier.height(14.dp))

                if (history.isEmpty()) {
                    Text(
                        text = stringResource(R.string.home_bg_history_empty),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }

        if (history.isNotEmpty()) {
            val configuration = LocalConfiguration.current
            val ctx = LocalContext.current
            val savedMsg = stringResource(R.string.saved_to_gallery)
            val failedMsg = stringResource(R.string.save_failed)
            val ratio = minOf(configuration.screenWidthDp, configuration.screenHeightDp).toFloat() /
                maxOf(configuration.screenWidthDp, configuration.screenHeightDp).toFloat()
            val listState = rememberLazyListState()
            // The selected wallpaper sits in the middle of the strip, not up
            // front: whenever the selection changes the strip scrolls it to
            // the centred focus slot.
            LaunchedEffect(current, history.size) {
                val index = history.indexOfFirst { it.name == current }
                if (index >= 0) listState.animateScrollToItem(index)
            }
            // The card nearest the middle of the strip is the focused one;
            // sliding the strip moves the focus, and only the focused card
            // lifts out of the stack.
            val focusIndex by remember {
                derivedStateOf {
                    val info = listState.layoutInfo
                    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
                    info.visibleItemsInfo.minByOrNull { item ->
                        abs(item.offset + item.size / 2 - center)
                    }?.index ?: 0
                }
            }
            // PhotoStack/SukiSU-style 3D feel: the focused card tilts with
            // the scroll direction and springs back upright when the strip
            // settles.
            var tiltTarget by remember { mutableFloatStateOf(0f) }
            var lastScroll by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) {
                snapshotFlow { listState.firstVisibleItemIndex * 4096 + listState.firstVisibleItemScrollOffset }
                    .collect { value ->
                        val delta = (value - lastScroll).coerceIn(-48, 48)
                        lastScroll = value
                        if (delta != 0) tiltTarget = delta * 0.9f
                    }
            }
            LaunchedEffect(listState.isScrollInProgress) {
                if (!listState.isScrollInProgress) tiltTarget = 0f
            }
            val tilt by animateFloatAsState(
                targetValue = tiltTarget,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
                label = "stackTilt",
            )
            val edgePad = (configuration.screenWidthDp / 2 - 52).coerceAtLeast(48)
            // Open stack: it lives outside the card so a lifted/tilted thumb
            // can rise above it, with generous vertical bounds and a soft fade
            // at the left/right edges instead of a hard clip.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val fade = 44.dp.toPx()
                        val w = size.width
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to Color.Transparent,
                                (fade / w) to Color.Black,
                                ((w - fade) / w) to Color.Black,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                LazyRow(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = edgePad.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((-24).dp),
                ) {
                    itemsIndexed(history, key = { _, file -> file.path }) { index, file ->
                        HistoryThumb(
                            file = file,
                            selected = file.name == current,
                            focused = index == focusIndex,
                            ratio = ratio,
                            tilt = tilt,
                            onClick = { onApply(file) },
                            onLongClick = { onDelete(file) },
                            onDoubleClick = {
                                val saved = HomeBackground.saveToGallery(ctx, file)
                                Toast.makeText(ctx, if (saved) savedMsg else failedMsg, Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.width(104.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryThumb(
    file: File,
    selected: Boolean,
    focused: Boolean,
    ratio: Float,
    tilt: Float = 0f,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDoubleClick: () -> Unit = {},
) {
    val primary = MiuixTheme.colorScheme.primary
    val thumbShape = RoundedCornerShape(12.dp)
    val ctx = LocalContext.current
    val thumb by produceState<ImageBitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) { HomeBackground.decode(file, 360)?.asImageBitmap() }
    }
    // The focused card of the stack lifts, grows and casts a shadow; the
    // others stay flat and overlap underneath it.
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.14f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "thumbScale",
    )
    val lift by animateDpAsState(
        targetValue = if (focused) (-12).dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "thumbLift",
    )
    val elevation by animateDpAsState(
        targetValue = if (focused) 16.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "thumbElevation",
    )
    // Press-and-drag tilts the card in 3D following the finger (PhotoStack
    // style) and springs back upright on release. The gesture is never
    // consumed: the strip keeps scrolling and taps still apply the wallpaper.
    val dragTilt = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val dragScope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    val dragTiltModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            dragging = true
            var current = down.position
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val delta = change.positionChange()
                    if (delta != Offset.Zero) {
                        current += delta
                        dragScope.launch {
                            dragTilt.snapTo(
                                Offset(
                                    ((current.x - down.position.x) * 0.45f).coerceIn(-28f, 28f),
                                    ((current.y - down.position.y) * 0.45f).coerceIn(-28f, 28f),
                                ),
                            )
                        }
                    }
                }
            } finally {
                dragging = false
                dragScope.launch {
                    dragTilt.animateTo(
                        Offset.Zero,
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            }
        }
    }
    Box(
        modifier = modifier
            .aspectRatio(ratio)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = lift.toPx()
                shape = thumbShape
                shadowElevation = elevation.toPx()
                clip = false
                cameraDistance = 14f * density
                // 3D tilt: the focused card leans with the strip and the
                // pressed card leans with the finger; both spring upright.
                val stripTilt = if (focused) tilt else 0f
                rotationY = stripTilt + dragTilt.value.x
                rotationX = dragTilt.value.y
                rotationZ = (stripTilt + dragTilt.value.x) * 0.12f
            }
            .clip(thumbShape)
            .background(primary.copy(alpha = 0.08f))
            .then(dragTiltModifier)
            .then(if (selected) Modifier.border(2.dp, primary, thumbShape) else Modifier)
            .pressScale(remember { MutableInteractionSource() }, 0.94f)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onDoubleClick = onDoubleClick,
                onLongClick = onLongClick,
            )
            .zIndex(if (dragging) 2f else if (focused) 1f else 0f)
    ) {
        thumb?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = MiuixIcons.Ok,
                    contentDescription = stringResource(R.string.home_bg_in_use),
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
