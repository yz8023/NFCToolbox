package cn.nfctoolbox.presentation.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import cn.nfctoolbox.data.ThemeMode

val MonoFontFamily = FontFamily.Monospace

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF00639B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC2E7FF),
    onSecondaryContainer = Color(0xFF001D35),
    tertiary = Color(0xFF146C2E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC4EED0),
    onTertiaryContainer = Color(0xFF072711),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFE7ECF4),
    onSurfaceVariant = Color(0xFF44474E),
    outline = Color(0xFF74777F)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF7FCFFF),
    onSecondary = Color(0xFF003355),
    secondaryContainer = Color(0xFF004A77),
    onSecondaryContainer = Color(0xFFC2E7FF),
    tertiary = Color(0xFF6DD58C),
    onTertiary = Color(0xFF0A3818),
    tertiaryContainer = Color(0xFF0F5223),
    onTertiaryContainer = Color(0xFFC4EED0),
    error = Color(0xFFF2B8B5),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF0F131A),
    onBackground = Color(0xFFE2E2E6),
    surface = Color(0xFF171C26),
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF232A38),
    onSurfaceVariant = Color(0xFFC4C6D0),
    outline = Color(0xFF8E9099)
)

@Composable
fun NfcToolboxTheme(
    themeMode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.FOLLOW_SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

/** 底部主导航 5 大核心板块 */
enum class MainNavTab(
    val titleZh: String,
    val icon: ImageVector
) {
    DASHBOARD_READ("读卡模拟", Icons.Outlined.Nfc),
    WALLET_CATEGORIES("分类卡包", Icons.Outlined.AccountBalanceWallet),
    WRITE_ECOSYSTEM("写卡生态", Icons.Outlined.EditNote),
    M1_MAGIC_LAB("M1·魔术", Icons.Outlined.Memory),
    HARDWARE_VAULT("外设系统", Icons.Outlined.DeveloperBoard)
}

/** 二级专题工具路由（从各板块卡片或顶栏快速进入） */
enum class SubToolRoute(
    val titleZh: String,
    val subtitleZh: String,
    val icon: ImageVector
) {
    ALIPAY_BLUE_RING("支付宝碰一碰 / 小蓝环", "收款码提取 · 实体蓝环读取补充 · 严格双步保序写入", Icons.Outlined.Payments),
    GEN4_ULTIMATE_GUI("Gen4 GUI — Ultimate Magic Card", "0xCF GTU 全能魔术卡 4B/7B/10B · Shadow · ATS 配置", Icons.Outlined.AutoFixHigh),
    HEX_CRC_CALCULATOR("HEX & CRC 校验计算器", "CRC14A/14B/MAD · LRC · 大小端 · 值块与控制位解码", Icons.Outlined.Calculate),
    CLI_TERMINAL("交互式终端 CLI & APDU 脚本", "hf 14a / mf / mfu / gen4 / cu / pixl / 连续会话 APDU", Icons.Outlined.Terminal),
    CONTINUOUS_SCANNER("连续标签盘点扫描器", "自动去重计数 · 8H10D / 韦根 26/34 换算 · CSV 导出", Icons.Outlined.QrCodeScanner),
    AUTOMATION_WORKFLOW("条件自动化工作流", "时间窗 · Wi-Fi · 电量分支 · TTS 播报 · 智能家居 Webhook", Icons.Outlined.Bolt),
    CHIP_AND_ROOT_DIAG("本机芯片 & 免Root/Root 诊断", "NXP/ST 控制器探测 · Shizuku 授权 · NCI 调试日志", Icons.Outlined.Security),
    VAULT_BACKUP("加密保险箱 & 选择性备份", "AES-256-GCM .nfcbak · 13 大模块自由勾选导出与恢复", Icons.Outlined.EnhancedEncryption),
    HELP_KNOWLEDGE("协议科普 & 合规说明", "UID/CUID/Gen4 选型指南 · 6 层标准分类规范 · 合规边界", Icons.AutoMirrored.Outlined.HelpOutline)
}

/** 根据 12 大卡品分类代码返回对应主题渐变色与图标 */
data class CardVisualStyle(
    val startColor: Color,
    val endColor: Color,
    val badgeTextZh: String,
    val icon: ImageVector
)

fun resolveCategoryVisualStyle(categoryCode: String): CardVisualStyle = when (categoryCode) {
    "ACCESS_DOOR" -> CardVisualStyle(Color(0xFF1565C0), Color(0xFF0D47A1), "高频 IC 门禁", Icons.Outlined.DoorFront)
    "LF_ID_ACCESS" -> CardVisualStyle(Color(0xFF00838F), Color(0xFF006064), "低频/偏频 ID", Icons.Outlined.SettingsInputAntenna)
    "ELEVATOR_CARD" -> CardVisualStyle(Color(0xFF5E35B1), Color(0xFF311B92), "梯控/加密扇区", Icons.Outlined.Layers)
    "TRANSIT_CITY" -> CardVisualStyle(Color(0xFF00897B), Color(0xFF004D40), "城市交通一卡通", Icons.Outlined.DirectionsSubway)
    "FINANCE_BANK" -> CardVisualStyle(Color(0xFF37474F), Color(0xFF102027), "EMV/银联金融卡", Icons.Outlined.CreditCard)
    "ALIPAY_TOUCH" -> CardVisualStyle(Color(0xFF1677FF), Color(0xFF003EB3), "支付宝碰一碰", Icons.Outlined.Payments)
    "MUSIC_VINYL" -> CardVisualStyle(Color(0xFFC62828), Color(0xFF212121), "黑胶音乐唱片", Icons.Outlined.Album)
    "GAME_AND_APP" -> CardVisualStyle(Color(0xFFEF6C00), Color(0xFFE65100), "游戏/应用直达", Icons.Outlined.SportsEsports)
    "XIAOMI_ECOSYSTEM" -> CardVisualStyle(Color(0xFFFF6900), Color(0xFFD84315), "小米/鸿蒙碰一碰", Icons.Outlined.DevicesOther)
    "SMART_HOME_TASK" -> CardVisualStyle(Color(0xFF2E7D32), Color(0xFF1B5E20), "智能家居自动化", Icons.Outlined.Home)
    "SOCIAL_WIFI_VCARD" -> CardVisualStyle(Color(0xFF0277BD), Color(0xFF01579B), "Wi-Fi/名片/挪车", Icons.Outlined.Wifi)
    else -> CardVisualStyle(Color(0xFF455A64), Color(0xFF263238), "潮玩/加密胶囊", Icons.Outlined.Shield)
}
