package cn.nfctoolbox.presentation.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import cn.nfctoolbox.data.UserSettings
import com.zeroui.kit.components.GlassDialogHost
import com.zeroui.kit.components.HighRefreshRateEffect
import com.zeroui.kit.components.LocalGlassDialogHost
import com.zeroui.kit.glass.ShellGlassHost
import com.zeroui.kit.glass.isLiquidGlassSupported
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ZeroTheme

/**
 * 底部五大主导航分区（同时支持 NEW-UI 贴底、悬浮与 Liquid Glass 液态玻璃底栏）
 */
enum class MainNavTab(
    val titleZh: String,
    val icon: ImageVector
) {
    DASHBOARD_READ("读卡与模拟", Icons.Outlined.Nfc),
    WALLET_CATEGORIES("卡包归档", Icons.Outlined.AccountBalanceWallet),
    WRITE_ECOSYSTEM("生态写卡", Icons.Outlined.EditNote),
    M1_MAGIC_LAB("M1与魔术卡", Icons.Outlined.Memory),
    HARDWARE_VAULT("外设与专业", Icons.Outlined.DeveloperBoard)
}

/**
 * 全屏二级专业子工具与系统设置路由（点击顶部设置菜单或功能卡片进入）
 */
enum class SubToolRoute(
    val titleZh: String,
    val subtitleZh: String,
    val icon: ImageVector
) {
    APP_SETTINGS("应用与主题设置", "Miuix / Material 3 / 液态玻璃外观 · 读写与专家设置", Icons.Outlined.Tune),
    ALIPAY_BLUE_RING("支付宝「碰一碰 / 小蓝环」制作台", "相机直接扫收钱码 · 相册识别 · 贴蓝环提取模板 · 两步锁序直写", Icons.Outlined.Payments),
    WIFI_QUICK_CONNECT("Wi-Fi 一碰连工作台", "周围热点扫描 · Root本机保存密码提取 · 标准WPS免装App即连", Icons.Outlined.Wifi),
    GEN4_ULTIMATE_GUI("Gen4 GUI — 四代终极魔术卡", "0xCF GTU 协议全参数配置 · Shadow 影子模式 · 防失联保护", Icons.Outlined.AutoFixHigh),
    HEX_CRC_CALCULATOR("MTools HEX & CRC 全维计算器", "CRC8/16/32 · MAD · 值块 · 控制位 · 大小端与编码转换", Icons.Outlined.Calculate),
    CLI_TERMINAL("交互式终端 CLI & 连续会话 APDU", "hf 14a raw / apdu / gen4 / cu cmd / pixl & 变量片段库", Icons.Outlined.Terminal),
    CONTINUOUS_SCANNER("连续标签盘点扫描器", "门禁发卡室批量去重盘点 · 8H10D/韦根自动换算 · CSV导出", Icons.Outlined.QrCodeScanner),
    AUTOMATION_WORKFLOW("本机专属自动化快捷贴", "仅安装了本工具箱的手机生效 · 多条件联动控制", Icons.Outlined.Bolt),
    CHIP_AND_ROOT_DIAG("本机 NFC 芯片 & 免Root/Root 诊断", "NXP/ST 硬件鉴别 · PixelCardEmulator 双免Root后端授权", Icons.Outlined.Security),
    VAULT_BACKUP("AES-256-GCM 加密保险箱 (.nfcbak)", "全量导出与 13 大模块细粒度勾选选择性备份/合并恢复", Icons.Outlined.EnhancedEncryption),
    HELP_KNOWLEDGE("NFC 协议科普 & 合规声明", "零内置密钥铁律 · 门禁滚动码防刷死指南 · 常见芯片对比", Icons.AutoMirrored.Outlined.HelpOutline)
}

/**
 * 12 大卡品视觉配色与图标映射（仅在卡包实际存在对应读取记录时动态按需聚合展示）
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
    "ELEVATOR_CTRL" -> CardVisualStyle(Color(0xFF4527A0), Color(0xFF283593), Color(0x33FFFFFF), Icons.Outlined.SettingsInputAntenna, "电梯梯控卡")
    "COMPOSITE_CARD" -> CardVisualStyle(Color(0xFF00695C), Color(0xFF004D40), Color(0x33FFFFFF), Icons.Outlined.Layers, "门禁梯控复合卡")
    "CITY_TRANSIT" -> CardVisualStyle(Color(0xFF00838F), Color(0xFF006064), Color(0x33FFFFFF), Icons.Outlined.DirectionsSubway, "城市交通一卡通")
    "FINANCE_BANK" -> CardVisualStyle(Color(0xFFB71C1C), Color(0xFF880E4F), Color(0x33FFFFFF), Icons.Outlined.CreditCard, "银联/EMV 金融卡")
    "ALIPAY_TOUCH" -> CardVisualStyle(Color(0xFF1677FF), Color(0xFF0958D9), Color(0x33FFFFFF), Icons.Outlined.Payments, "支付宝碰一碰/小蓝环")
    "MUSIC_VINYL" -> CardVisualStyle(Color(0xFF212121), Color(0xFF424242), Color(0x33FFD54F), Icons.Outlined.Album, "碰一碰黑胶音乐唱片")
    "APP_AND_GAME" -> CardVisualStyle(Color(0xFFE65100), Color(0xFFBF360C), Color(0x33FFFFFF), Icons.Outlined.SportsEsports, "游戏与应用直达贴")
    "XIAOMI_ECOSYSTEM" -> CardVisualStyle(Color(0xFFFF6900), Color(0xFFD84315), Color(0x33FFFFFF), Icons.Outlined.DevicesOther, "小米妙享碰一碰")
    "HUAWEI_ONEHOP" -> CardVisualStyle(Color(0xFFC62828), Color(0xFFAD1457), Color(0x33FFFFFF), Icons.Outlined.DevicesOther, "华为鸿蒙一碰连")
    "SMART_AUTOMATION" -> CardVisualStyle(Color(0xFF2E7D32), Color(0xFF1B5E20), Color(0x33FFFFFF), Icons.Outlined.Bolt, "智能自动化工作流")
    "SOCIAL_PARKING_WIFI" -> CardVisualStyle(Color(0xFF0277BD), Color(0xFF01579B), Color(0x33FFFFFF), Icons.Outlined.Wifi, "Wi-Fi / 挪车 / 名片贴")
    "TOY_AND_VAULT" -> CardVisualStyle(Color(0xFF6A1B9A), Color(0xFF4A148C), Color(0x33FFFFFF), Icons.Outlined.Shield, "潮玩手办与私密胶囊")
    else -> CardVisualStyle(Color(0xFF37474F), Color(0xFF263238), Color(0x33FFFFFF), Icons.Outlined.Nfc, "NFC 智能标签")
}

/**
 * 统一接入 NEW-UI (`ZeroTheme` + `ShellGlassHost`)：
 * 同时支持 Miuix、Material 3 与 Liquid Glass 液态玻璃三套主题动态切换、深浅色、纯黑 OLED、全局染色与界面缩放。
 */
@Composable
fun NfcToolboxZeroShell(
    userSettings: UserSettings,
    content: @Composable () -> Unit
) {
    val themeSettings = userSettings.toZeroThemeSettings()
    HighRefreshRateEffect()
    ZeroTheme(settings = themeSettings) {
        val glassDialogHost = remember { GlassDialogHost() }
        ShellGlassHost(
            page = null,
            liquidEnabled = themeSettings.glassMode == GlassMode.Liquid && isLiquidGlassSupported(),
            frostedEnabled = themeSettings.glassMode == GlassMode.Frosted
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
