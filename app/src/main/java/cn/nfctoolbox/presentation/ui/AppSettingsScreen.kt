package cn.nfctoolbox.presentation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.nfctoolbox.data.BottomNavLayout
import cn.nfctoolbox.data.ThemeMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.DropdownPreference
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.glass.isLiquidGlassSupported
import com.zeroui.kit.glass.shaderUsable
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ListDensity
import com.zeroui.kit.theme.PaletteStyle
import com.zeroui.kit.theme.TopBarStyle
import com.zeroui.kit.theme.UiStyle

private val PRESET_SEED_COLORS = listOf(
    "电光蓝" to 0xFF3482FF.toInt(),
    "翡翠青" to 0xFF009688.toInt(),
    "极光紫" to 0xFF6750A4.toInt(),
    "宝石红" to 0xFFD32F2F.toInt(),
    "琥珀橙" to 0xFFEF6C00.toInt(),
    "石墨灰" to 0xFF455A64.toInt()
)

/**
 * 集成 NEW-UI (`ZeroTheme`) 全套外观个性化与工具箱全局设置页（由顶部导航栏右上角设置入口打开）：
 * - 三大视觉引擎：Miuix · Material 3 · Liquid Glass 液态玻璃 / Frosted 毛玻璃
 * - 色彩与深浅模式：跟随系统/浅色/深色、OLED 纯黑背景、Android 12+ 壁纸莫奈取色、6 套主题种子色、调色板风格、全局染色
 * - 导航与版式：底栏样式（悬浮胶囊 / 贴底栏）、顶栏样式、界面缩放 (85%~115%)、列表紧凑度、平滑连续曲率圆角
 * - NFC 射频与安全快捷设置：读卡震动、写后回读校验、专家无限制模式、快捷进入芯片诊断与加密保险箱
 */
@Composable
fun AppSettingsScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onNavigateSubRoute: (SubToolRoute) -> Unit
) {
    val settings by viewModel.userSettings.collectAsState()
    val liquidSupported = isLiquidGlassSupported()
    val shaderSupported = remember { shaderUsable() }

    // 组合三套主风格选择：0=Miuix经典, 1=Liquid Glass液态玻璃, 2=Material 3原生
    val currentEngineIndex = when {
        settings.uiStyle == UiStyle.Material -> 2
        settings.glassMode == GlassMode.Liquid -> 1
        else -> 0
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. 视觉风格引擎（参考 NEW-UI ThemeSettingsPage）
        item {
            SectionTitle("UI 视觉引擎 (NEW-UI)")
            ListCard {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "选择全局组件与材质体系",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    SegmentedTabs(
                        labels = listOf("Miuix 灵动", "液态玻璃 Glass", "Material 3"),
                        selectedIndex = currentEngineIndex,
                        onSelected = { idx ->
                            when (idx) {
                                0 -> {
                                    viewModel.setZeroUiStyle(UiStyle.Miuix)
                                    viewModel.setZeroGlassMode(GlassMode.Off)
                                }
                                1 -> {
                                    viewModel.setZeroUiStyle(UiStyle.Miuix)
                                    viewModel.setZeroGlassMode(if (liquidSupported) GlassMode.Liquid else GlassMode.Frosted)
                                }
                                2 -> {
                                    viewModel.setZeroUiStyle(UiStyle.Material)
                                    if (settings.glassMode == GlassMode.Liquid) {
                                        viewModel.setZeroGlassMode(GlassMode.Off)
                                    }
                                }
                            }
                        }
                    )
                }

                if (shaderSupported) {
                    val glassModes = if (settings.uiStyle == UiStyle.Material) {
                        listOf(GlassMode.Off to "关闭玻璃折射", GlassMode.Frosted to "Frosted 磨砂毛玻璃")
                    } else {
                        buildList {
                            add(GlassMode.Off to "关闭玻璃材质")
                            add(GlassMode.Frosted to "Frosted 磨砂毛玻璃")
                            if (liquidSupported) add(GlassMode.Liquid to "Liquid 实时透镜液态玻璃")
                        }
                    }
                    val selGlassIdx = glassModes.indexOfFirst { it.first == settings.glassMode }.coerceAtLeast(0)
                    DropdownPreference(
                        title = "玻璃折射材质模式",
                        summary = "液态玻璃支持卡片、开关与底栏实时采样折射背景极光",
                        items = glassModes.map { it.second },
                        selectedIndex = selGlassIdx,
                        onSelectedIndexChange = { idx -> viewModel.setZeroGlassMode(glassModes[idx].first) }
                    )
                }

                if (settings.glassMode != GlassMode.Off) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("玻璃折射与模糊浓度", style = MaterialTheme.typography.bodyMedium)
                            Text("${settings.glassIntensity}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = settings.glassIntensity.toFloat(),
                            onValueChange = { viewModel.setZeroGlassIntensity(it.toInt()) },
                            valueRange = 15f..100f
                        )
                    }
                }
            }
        }

        // 2. 深浅色、莫奈动态取色与主题色板
        item {
            SectionTitle("深浅模式与色彩方案")
            ListCard {
                val themeModes = listOf(
                    ThemeMode.FOLLOW_SYSTEM to "跟随系统自动切换",
                    ThemeMode.LIGHT to "浅色模式 (Light)",
                    ThemeMode.DARK to "深色模式 (Dark)"
                )
                DropdownPreference(
                    title = "深浅色外观",
                    items = themeModes.map { it.second },
                    selectedIndex = themeModes.indexOfFirst { it.first == settings.themeMode }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx -> viewModel.setAppThemeMode(themeModes[idx].first) }
                )

                SwitchPreference(
                    title = "OLED 纯黑深色背景",
                    summary = "深色模式下将背景压至纯黑 #000000，更省电且对比度更高",
                    checked = settings.pureBlack,
                    onCheckedChange = { viewModel.setZeroPureBlack(it) }
                )

                SwitchPreference(
                    title = "Android 12+ 壁纸莫奈动态取色",
                    summary = "自动提取手机桌面壁纸主色生成全局和谐色板",
                    checked = settings.dynamicMonet,
                    onCheckedChange = { viewModel.setZeroDynamicMonet(it) }
                )

                if (!settings.dynamicMonet) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("自定义主题种子色", style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PRESET_SEED_COLORS.forEach { (name, argb) ->
                                val selected = settings.seedColor == argb
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable { viewModel.setZeroSeedColor(argb) }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .then(
                                                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                else Modifier
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(name, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                val palettes = listOf(
                    PaletteStyle.TonalSpot to "Tonal Spot 标准柔和",
                    PaletteStyle.Vibrant to "Vibrant 鲜明活力",
                    PaletteStyle.Expressive to "Expressive 个性表现",
                    PaletteStyle.Neutral to "Neutral 极简中性",
                    PaletteStyle.Monochrome to "Monochrome 纯单色"
                )
                DropdownPreference(
                    title = "色彩调色板风格",
                    items = palettes.map { it.second },
                    selectedIndex = palettes.indexOfFirst { it.first == settings.paletteStyle }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx -> viewModel.setZeroPaletteStyle(palettes[idx].first) }
                )

                SwitchPreference(
                    title = "Miuix 全局容器染色",
                    summary = "让卡片与背景轻微晕染主题主色调",
                    checked = settings.globalDye,
                    onCheckedChange = { viewModel.setZeroGlobalDye(it) }
                )
            }
        }

        // 3. 导航栏、缩放与圆角版式
        item {
            SectionTitle("导航栏与界面排版")
            ListCard {
                val navLayouts = listOf(
                    BottomNavLayout.FLOATING to "悬浮灵动胶囊底栏 (NEW-UI 推荐)",
                    BottomNavLayout.DOCKED to "经典贴底通栏导航"
                )
                DropdownPreference(
                    title = "底部导航栏形态",
                    summary = "开启液态玻璃时自动升级为可折射悬浮底栏",
                    items = navLayouts.map { it.second },
                    selectedIndex = navLayouts.indexOfFirst { it.first == settings.bottomNavLayout }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx -> viewModel.setBottomNavLayout(navLayouts[idx].first) }
                )

                val densities = listOf(
                    ListDensity.Standard to "标准舒适间距",
                    ListDensity.Compact to "紧凑高信息密度"
                )
                DropdownPreference(
                    title = "列表与表单密度",
                    items = densities.map { it.second },
                    selectedIndex = densities.indexOfFirst { it.first == settings.listDensity }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx -> viewModel.setZeroListDensity(densities[idx].first) }
                )

                val scales = listOf(90, 96, 100, 105, 110)
                DropdownPreference(
                    title = "全局字体与控件缩放",
                    items = scales.map { "$it%" },
                    selectedIndex = scales.indexOf(settings.uiScale).takeIf { it >= 0 } ?: 1,
                    onSelectedIndexChange = { idx -> viewModel.setZeroUiScale(scales[idx]) }
                )

                SwitchPreference(
                    title = "顶栏实时模糊",
                    checked = settings.topBarBlur,
                    onCheckedChange = { viewModel.setZeroTopBarBlur(it) }
                )

                SwitchPreference(
                    title = "iOS/HyperOS 连续曲率平滑圆角 (Squircle)",
                    checked = settings.smoothCorners,
                    onCheckedChange = { viewModel.setZeroSmoothCorners(it) }
                )
            }
        }

        // 4. NFC 读写行为与系统工具
        item {
            SectionTitle("NFC 射频行为与安全设置")
            ListCard {
                SwitchPreference(
                    title = "贴卡感应触觉震动反馈",
                    summary = "检测到 NFC 标签或完成烧录时提供清脆短震反馈",
                    checked = settings.vibrateOnTagDetected,
                    onCheckedChange = { viewModel.setVibrateOnTag(it) }
                )
                SwitchPreference(
                    title = "写卡后强制字节级回读校验",
                    summary = "确保写入的每一条 NDEF 记录顺序与内容 100% 无损",
                    checked = uiState.verifyAfterWrite,
                    onCheckedChange = {
                        viewModel.setVerifyAfterWrite(it)
                        viewModel.setAutoVerifyWrite(it)
                    }
                )
                SwitchPreference(
                    title = "专家无限制模式 (Unrestricted Mode)",
                    summary = "解锁自定义扇区尾块控制位改写与底层原始 APDU 高阶指令",
                    checked = uiState.unrestrictedExpertMode,
                    onCheckedChange = { viewModel.setUnrestrictedExpertMode(it) }
                )
                ArrowPreference(
                    title = "本机 NFC 芯片 & 免Root/Root 模拟权限诊断",
                    summary = "查看控制器型号、Shizuku/ADB 授权命令与射频日志",
                    onClick = { onNavigateSubRoute(SubToolRoute.CHIP_AND_ROOT_DIAG) }
                )
                ArrowPreference(
                    title = "AES-256-GCM 加密备份与恢复 (.nfcbak)",
                    summary = "导出或恢复卡包历史、模拟卡槽、M1 转储与自动化任务",
                    onClick = { onNavigateSubRoute(SubToolRoute.VAULT_BACKUP) }
                )
                ArrowPreference(
                    title = "NFC 协议科普 & 0 内置密钥合规声明",
                    summary = "防刷死滚动码说明、常见芯片选型对比",
                    onClick = { onNavigateSubRoute(SubToolRoute.HELP_KNOWLEDGE) }
                )
                ArrowPreference(
                    title = "恢复默认 NEW-UI 外观设置",
                    summary = "重置主题风格、配色与缩放比例为出厂默认值",
                    onClick = { viewModel.resetZeroAppearanceDefaults() }
                )
            }
        }
    }
}
