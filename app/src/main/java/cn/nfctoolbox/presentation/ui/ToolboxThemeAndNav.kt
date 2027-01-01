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
    APP_SETTINGS("应用与主题设置", "NEW-UI 外观引擎 · 壁纸与液态玻璃 · 射频与专家设置", Icons.Outlined.Tune),
    ZERO_THEME("主题与界面外观", "Miuix / Material 3 / 液态玻璃 · 莫奈取色 · 外观快照", Icons.Outlined.AutoFixHigh),
    ZERO_GLASS_INTENSITY("液态玻璃浓度与折射精调", "全局表面与底栏胶囊双通道折射/模糊/色散实时预览", Icons.Outlined.Exposure),
    ZERO_HOME_BACKGROUND("全局壁纸与毛玻璃背景", "本地相册 / 系统壁纸 / 在线壁纸轮播与照片墙", Icons.Outlined.Image),
    ZERO_NAV_TABS("底栏导航页签排序与显隐", "拖拽调整底栏页签顺序或精简不常用页签", Icons.Outlined.ViewModule),
    ZERO_LOGS("运行诊断与崩溃日志台", "操作轨迹复现录制 · 崩溃捕获与 SAF 导出", Icons.Outlined.Code),
    ZERO_ABOUT("关于应用与版本检查", "版本信息 · 开源致谢与引用项目", Icons.Outlined.Info),
    ZERO_LICENSES("开源许可证清单", "本项目直接依赖的开源组件与协议声明", Icons.Outlined.Description),
    ZERO_CONTRIBUTORS("贡献者蜂窝墙", "NEW-UI 设计体系与社区贡献致谢", Icons.Outlined.Verified),
    ZERO_REFERENCES("致谢与参考开源项目", "ZeroUI · Miuix · Backdrop · Shapes", Icons.Outlined.Bookmarks),

    ALIPAY_BLUE_RING("支付宝「碰一碰 / 小蓝环」制作台", "默认竖屏扫码可切横屏 · 相册识别 · 贴蓝环提取模板 · 两步锁序直写", Icons.Outlined.Payments),
    WIFI_QUICK_CONNECT("Wi-Fi 一碰连工作台", "周围热点扫描 · Root本机保存密码提取 · 标准WPS免装App即连", Icons.Outlined.Wifi),
    GEN4_ULTIMATE_GUI("Gen4 GUI — 四代终极魔术卡", "0xCF GTU 协议全参数配置 · Shadow 影子模式 · 防失联保护", Icons.Outlined.AutoFixHigh),
    HEX_CRC_CALCULATOR("MTools HEX & CRC 全维计算器", "CRC8/16/32 · MAD · 值块 · 控制位 · 大小端与编码转换", Icons.Outlined.Calculate),
    CLI_TERMINAL("交互式终端 CLI & 连续会话 APDU", "hf 14a raw / apdu / gen4 / cu cmd / pixl & 变量片段库", Icons.Outlined.Terminal),
    CONTINUOUS_SCANNER("连续标签盘点扫描器", "门禁发卡室批量去重盘点 · 8H10D/韦根自动换算 · CSV导出", Icons.Outlined.QrCodeScanner),
    AUTOMATION_WORKFLOW("本机专属自动化快捷贴", "仅安装了本工具箱的手机生效 · 多条件联动控制", Icons.Outlined.Bolt),
    CHIP_AND_ROOT_DIAG("本机 NFC 芯片 & 免Root/Root 诊断", "NXP/ST 硬件鉴别 · PixelCardEmulator 双免Root后端授权", Icons.Outlined.Security),
    VAULT_BACKUP("卡包与保险箱备份恢复 (.nfcbak)", "支持任意口令加密或明文 JSON · 全量与细粒度合并恢复", Icons.Outlined.EnhancedEncryption),
    HELP_KNOWLEDGE("NFC 协议科普 & 合规声明", "零内置密钥铁律 · 门禁滚动码防刷死指南 · 常见芯片对比", Icons.AutoMirrored.Outlined.HelpOutline),

    AMIIBO_WORKBENCH("Amiibo 专属工作台", "NTAG .bin 镜像烧录 · AmiiboLink 无线控制台 · 无限刷 UID · 白卡制卡", Icons.Outlined.SportsEsports)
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
    "ACCESS_DOOR" -> CardVisualStyle(Color(0xFF1565C0), Color(0xFF0D47A1), Color(0x33FFFFFF), Icons.Outlined.DoorFront, "门禁通行卡")
    "LF_ID_ACCESS" -> CardVisualStyle(Color(0xFF00695C), Color(0xFF004D40), Color(0x33FFFFFF), Icons.Outlined.Sensors, "低频 ID 门禁卡")
    "ELEVATOR_CARD", "ELEVATOR_CTRL" -> CardVisualStyle(Color(0xFF4527A0), Color(0xFF283593), Color(0x33FFFFFF), Icons.Outlined.SettingsInputAntenna, "电梯梯控/加密卡")
    "COMPOSITE_CARD" -> CardVisualStyle(Color(0xFF00695C), Color(0xFF004D40), Color(0x33FFFFFF), Icons.Outlined.Layers, "门禁梯控复合卡")
    "TRANSIT_CITY", "CITY_TRANSIT" -> CardVisualStyle(Color(0xFF00838F), Color(0xFF006064), Color(0x33FFFFFF), Icons.Outlined.DirectionsSubway, "城市交通一卡通")
    "FINANCE_BANK" -> CardVisualStyle(Color(0xFFB71C1C), Color(0xFF880E4F), Color(0x33FFFFFF), Icons.Outlined.CreditCard, "银联/EMV 金融卡")
    "ALIPAY_TOUCH" -> CardVisualStyle(Color(0xFF1677FF), Color(0xFF0958D9), Color(0x33FFFFFF), Icons.Outlined.Payments, "支付宝碰一碰")
    "MUSIC_VINYL" -> CardVisualStyle(Color(0xFF212121), Color(0xFF424242), Color(0x33FFD54F), Icons.Outlined.Album, "黑胶音乐唱片")
    "GAME_AND_APP", "APP_AND_GAME" -> CardVisualStyle(Color(0xFFE65100), Color(0xFFBF360C), Color(0x33FFFFFF), Icons.Outlined.SportsEsports, "应用与游戏直达")
    "XIAOMI_ECOSYSTEM" -> CardVisualStyle(Color(0xFFFF6900), Color(0xFFD84315), Color(0x33FFFFFF), Icons.Outlined.DevicesOther, "小米/鸿蒙碰一碰")
    "HUAWEI_ONEHOP" -> CardVisualStyle(Color(0xFFC62828), Color(0xFFAD1457), Color(0x33FFFFFF), Icons.Outlined.DevicesOther, "华为鸿蒙一碰连")
    "SMART_HOME_TASK", "SMART_AUTOMATION" -> CardVisualStyle(Color(0xFF2E7D32), Color(0xFF1B5E20), Color(0x33FFFFFF), Icons.Outlined.Bolt, "智能自动化场景")
    "SOCIAL_WIFI_VCARD", "SOCIAL_PARKING_WIFI" -> CardVisualStyle(Color(0xFF0277BD), Color(0xFF01579B), Color(0x33FFFFFF), Icons.Outlined.Wifi, "Wi-Fi / 名片 / 挪车")
    "AMIIBO_ENCRYPTED_OTHER", "TOY_AND_VAULT" -> CardVisualStyle(Color(0xFF6A1B9A), Color(0xFF4A148C), Color(0x33FFFFFF), Icons.Outlined.EnhancedEncryption, "手办与私密胶囊")
    else -> CardVisualStyle(Color(0xFF37474F), Color(0xFF263238), Color(0x33FFFFFF), Icons.Outlined.Nfc, "NFC 智能标签")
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
