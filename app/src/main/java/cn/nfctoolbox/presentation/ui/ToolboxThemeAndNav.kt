package cn.nfctoolbox.presentation.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import cn.nfctoolbox.zeroui.data.AppSettings
import cn.nfctoolbox.zeroui.data.HomeBackground
import cn.nfctoolbox.zeroui.data.SettingsRepository
import cn.nfctoolbox.zeroui.data.toThemeSettings
import cn.nfctoolbox.zeroui.home.rememberPageBackground
import cn.nfctoolbox.zeroui.settings.AppController
import cn.nfctoolbox.zeroui.settings.BackgroundScope
import cn.nfctoolbox.zeroui.settings.LocalAppController
import cn.nfctoolbox.zeroui.settings.LocalAppearanceExtras
import cn.nfctoolbox.zeroui.settings.LocalMonetEnabled
import com.zeroui.kit.components.GlassDialogHost
import com.zeroui.kit.components.HighRefreshRateEffect
import com.zeroui.kit.components.LocalCardAlpha
import com.zeroui.kit.components.LocalGlassDialogHost
import com.zeroui.kit.components.LocalRefreshRatePreference
import com.zeroui.kit.glass.GlassTuning
import com.zeroui.kit.glass.LocalBottomBarBlur
import com.zeroui.kit.glass.LocalCardMaterial
import com.zeroui.kit.glass.LocalDockGlassTuning
import com.zeroui.kit.glass.LocalPageBackground
import com.zeroui.kit.glass.LocalShellBackground
import com.zeroui.kit.glass.ShellGlassHost
import com.zeroui.kit.glass.isLiquidGlassSupported
import com.zeroui.kit.motion.LocalPressFeedbackScale
import com.zeroui.kit.motion.LocalShakeFeedback
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 底部五大主导航分区（同时支持 NEW-UI 贴底、悬浮、宽屏侧栏与 Liquid Glass 液态玻璃底栏，并支持拖拽排序与按需显隐）
 */
enum class MainNavTab(
    val titleZh: String,
    val icon: ImageVector,
    val removable: Boolean
) {
    DASHBOARD_READ("读卡与模拟", Icons.Outlined.Nfc, false),
    WALLET_CATEGORIES("卡包归档", Icons.Outlined.AccountBalanceWallet, true),
    WRITE_ECOSYSTEM("生态写卡", Icons.Outlined.EditNote, true),
    M1_MAGIC_LAB("M1与魔术卡", Icons.Outlined.Memory, true),
    HARDWARE_VAULT("外设与专业", Icons.Outlined.DeveloperBoard, false)
}

data class NavLayout(
    val order: List<MainNavTab>,
    val hidden: List<MainNavTab>
)

private fun parseNavTabs(csv: String): List<MainNavTab> =
    csv.split(",").mapNotNull { name -> MainNavTab.entries.firstOrNull { it.name == name.trim() } }.distinct()

fun AppSettings.navLayout(): NavLayout {
    val all = MainNavTab.entries.toList()
    val hidden = parseNavTabs(navHidden).filter { it.removable }
    val saved = parseNavTabs(navOrder).filterNot { it in hidden }
    val order = saved.toMutableList()
    all.filterNot { it in saved || it in hidden }.forEach { tab ->
        order.add(all.indexOf(tab).coerceAtMost(order.size), tab)
    }
    return NavLayout(order = order, hidden = hidden)
}

/**
 * 全屏二级专业子工具与系统设置路由（点击顶部设置菜单或功能卡片进入）
 */
enum class SubToolRoute(
    val titleZh: String,
    val subtitleZh: String,
    val icon: ImageVector
) {
    APP_SETTINGS("应用设置", "主题外观 · 壁纸毛玻璃 · 射频参数", Icons.Outlined.Tune),
    ZERO_THEME("主题外观", "界面风格 · 莫奈取色 · 外观快照", Icons.Outlined.AutoFixHigh),
    ZERO_GLASS_INTENSITY("毛玻璃微调", "卡片浓度 · 折射模糊实时预览", Icons.Outlined.Exposure),
    ZERO_HOME_BACKGROUND("背景壁纸", "本地相册 · 系统壁纸 · 遮罩浓度", Icons.Outlined.Image),
    ZERO_NAV_TABS("底栏管理", "页签排序与按需显隐", Icons.Outlined.ViewModule),
    ZERO_LOGS("运行日志", "操作轨迹与异常日志导出", Icons.Outlined.Code),
    ZERO_ABOUT("关于应用", "版本信息与开源致谢", Icons.Outlined.Info),
    ZERO_LICENSES("开源许可", "第三方组件与协议声明", Icons.Outlined.Description),
    ZERO_CONTRIBUTORS("贡献者墙", "设计与社区贡献致谢", Icons.Outlined.Verified),
    ZERO_REFERENCES("致谢项目", "ZeroUI · Miuix · Backdrop", Icons.Outlined.Bookmarks),

    ALIPAY_BLUE_RING("支付宝碰一下", "收款 · 红包 · 小程序 · 蓝环模板", Icons.Outlined.Payments),
    WIFI_QUICK_CONNECT("Wi-Fi 一碰连", "扫描热点 · 本机密码 · 免装即连", Icons.Outlined.Wifi),
    GEN4_ULTIMATE_GUI("四代魔术卡", "GTU 参数配置 · 影子模式 · 防失联", Icons.Outlined.AutoFixHigh),
    HEX_CRC_CALCULATOR("HEX 计算器", "CRC · 值块 · 控制位与编码换算", Icons.Outlined.Calculate),
    CLI_TERMINAL("终端与 APDU", "原始指令调试与片段库", Icons.Outlined.Terminal),
    CONTINUOUS_SCANNER("连续盘点", "批量去重扫描与 CSV 导出", Icons.Outlined.QrCodeScanner),
    AUTOMATION_WORKFLOW("自动化场景", "本机贴卡自动执行多步动作", Icons.Outlined.Bolt),
    CHIP_AND_ROOT_DIAG("芯片与模拟诊断", "硬件鉴别与免 Root 模拟状态", Icons.Outlined.Security),
    VAULT_BACKUP("备份与恢复", "口令加密或 JSON 归档迁移", Icons.Outlined.EnhancedEncryption),
    HELP_KNOWLEDGE("协议科普", "安全规范与常见芯片对比", Icons.AutoMirrored.Outlined.HelpOutline)
}

/**
 * 12 大卡品视觉配色与图标映射（完全对齐 `CardProductClassifier.BUILT_IN_CATEGORIES` 标准编码）
 */
data class CardVisualStyle(
    val gradientStart: Color,
    val gradientEnd: Color,
    val badgeBg: Color,
    val icon: ImageVector,
    val labelZh: String
) {
    val startColor: Color get() = gradientStart
    val endColor: Color get() = gradientEnd
    val badgeTextZh: String get() = labelZh
}

fun resolveCategoryVisualStyle(categoryCode: String): CardVisualStyle = when (categoryCode) {
    "ACCESS_DOOR" -> CardVisualStyle(Color(0xFF2B5B84), Color(0xFF1E4263), Color(0x33FFFFFF), Icons.Outlined.DoorFront, "高频门禁")
    "LF_ID_ACCESS" -> CardVisualStyle(Color(0xFF1F6E66), Color(0xFF16524C), Color(0x33FFFFFF), Icons.Outlined.Sensors, "低频门禁")
    "ELEVATOR_CARD", "ELEVATOR_CTRL" -> CardVisualStyle(Color(0xFF4A3B8C), Color(0xFF332869), Color(0x33FFFFFF), Icons.Outlined.SettingsInputAntenna, "梯控加密")
    "COMPOSITE_CARD" -> CardVisualStyle(Color(0xFF246960), Color(0xFF194D46), Color(0x33FFFFFF), Icons.Outlined.Layers, "门禁复合卡")
    "TRANSIT_CITY", "CITY_TRANSIT" -> CardVisualStyle(Color(0xFF1E7582), Color(0xFF155661), Color(0x33FFFFFF), Icons.Outlined.DirectionsSubway, "城市交通")
    "FINANCE_BANK" -> CardVisualStyle(Color(0xFF9E3342), Color(0xFF782230), Color(0x33FFFFFF), Icons.Outlined.CreditCard, "金融闪付")
    "ALIPAY_TOUCH" -> CardVisualStyle(Color(0xFF2568D8), Color(0xFF1B4FA8), Color(0x33FFFFFF), Icons.Outlined.Payments, "支付宝碰一下")
    "MUSIC_VINYL" -> CardVisualStyle(Color(0xFF2B2D33), Color(0xFF3E414A), Color(0x33FFD54F), Icons.Outlined.Album, "音乐唱片")
    "GAME_AND_APP", "APP_AND_GAME" -> CardVisualStyle(Color(0xFFC45B28), Color(0xFF964219), Color(0x33FFFFFF), Icons.Outlined.SportsEsports, "应用直达")
    "XIAOMI_ECOSYSTEM" -> CardVisualStyle(Color(0xFFD4652A), Color(0xFFA84A1B), Color(0x33FFFFFF), Icons.Outlined.DevicesOther, "跨端碰一碰")
    "HUAWEI_ONEHOP" -> CardVisualStyle(Color(0xFFB33939), Color(0xFF8C2727), Color(0x33FFFFFF), Icons.Outlined.DevicesOther, "鸿蒙一碰连")
    "SMART_HOME_TASK", "SMART_AUTOMATION" -> CardVisualStyle(Color(0xFF2F7547), Color(0xFF215733), Color(0x33FFFFFF), Icons.Outlined.Bolt, "智能场景")
    "SOCIAL_WIFI_VCARD", "SOCIAL_PARKING_WIFI" -> CardVisualStyle(Color(0xFF286E96), Color(0xFF1C5170), Color(0x33FFFFFF), Icons.Outlined.Wifi, "配网与名片")
    "AMIIBO_ENCRYPTED_OTHER", "TOY_AND_VAULT" -> CardVisualStyle(Color(0xFF633982), Color(0xFF492863), Color(0x33FFFFFF), Icons.Outlined.EnhancedEncryption, "手办与私密")
    else -> CardVisualStyle(Color(0xFF3D4B54), Color(0xFF2B363D), Color(0x33FFFFFF), Icons.Outlined.Nfc, "智能标签")
}

/**
 * 1:1 完整接入 NEW-UI (`ZeroTheme` + `LocalAppController` + `ShellGlassHost` + 全局壁纸采样)：
 * 同时支持 Miuix、Material 3 与 Liquid Glass 液态玻璃三套主题动态切换、独立 Dock 参数、深浅色、纯黑 OLED、全局染色与界面缩放。
 */
@Composable
fun NfcToolboxZeroShell(
    repository: SettingsRepository,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val settingsState = repository.settings.collectAsState()
    val settings = settingsState.value
    val backgroundSeed = remember { mutableIntStateOf(0) }

    LaunchedEffect(settings.homeBackground) {
        backgroundSeed.intValue = withContext(Dispatchers.IO) {
            HomeBackground.cachedSeed(appContext, settings.homeBackground)
        }
    }

    HighRefreshRateEffect(settings.extras.refreshRate)

    val controller = remember(repository) {
        AppController(
            settingsState = settingsState,
            backgroundSeedState = backgroundSeed,
            update = repository::update,
            reset = repository::resetAppearance,
            context = appContext
        )
    }

    ZeroTheme(settings = settings.toThemeSettings(backgroundSeed.intValue)) {
        CompositionLocalProvider(
            LocalAppController provides controller,
            LocalAppearanceExtras provides settings.extras,
            LocalMonetEnabled provides settings.monet,
            LocalRefreshRatePreference provides settings.extras.refreshRate
        ) {
            val pageBackground = rememberPageBackground()
                ?.takeIf { settings.extras.bgScope == BackgroundScope.All }
            CompositionLocalProvider(
                LocalPageBackground provides pageBackground,
                LocalShellBackground provides (pageBackground != null),
                LocalCardAlpha provides settings.extras.bgCardAlpha / 100f,
                LocalBottomBarBlur provides settings.extras.bottomBarBlur,
                LocalCardMaterial provides settings.extras.bgCards,
                LocalDockGlassTuning provides GlassTuning(
                    blurRadiusDp = settings.extras.dockTuning.blurRadiusDp,
                    refractionHeightDp = settings.extras.dockTuning.refractionHeightDp,
                    refractionAmountDp = settings.extras.dockTuning.refractionAmountDp,
                    tintAlpha = settings.extras.dockTuning.tintAlpha,
                    borderAlpha = settings.extras.dockTuning.borderAlpha,
                    vibrancy = settings.extras.dockTuning.vibrancy,
                    chromaticAberration = settings.extras.dockTuning.chromaticAberration,
                    primaryMix = settings.glassPrimaryMix
                ).clamped(),
                LocalPressFeedbackScale provides settings.pressFeedbackScale,
                LocalShakeFeedback provides settings.shakeFeedback
            ) {
                val glassDialogHost = remember { GlassDialogHost() }
                ShellGlassHost(
                    page = pageBackground,
                    liquidEnabled = settings.glassMode == GlassMode.Liquid && isLiquidGlassSupported(),
                    frostedEnabled = settings.glassMode == GlassMode.Frosted
                ) {
                    CompositionLocalProvider(LocalGlassDialogHost provides glassDialogHost) {
                        Box {
                            content()
                            glassDialogHost.items.forEach { it() }
                        }
                    }
                }
            }
        }
    }
}
