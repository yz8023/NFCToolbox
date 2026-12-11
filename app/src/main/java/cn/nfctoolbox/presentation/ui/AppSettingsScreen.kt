package cn.nfctoolbox.presentation.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import cn.nfctoolbox.zeroui.settings.AboutPage
import cn.nfctoolbox.zeroui.settings.AppSettingsPage
import cn.nfctoolbox.zeroui.settings.ContributorsPage
import cn.nfctoolbox.zeroui.settings.GlassIntensityPage
import cn.nfctoolbox.zeroui.settings.HomeBackgroundPage
import cn.nfctoolbox.zeroui.settings.LicensesPage
import cn.nfctoolbox.zeroui.settings.LogViewerPage
import cn.nfctoolbox.zeroui.settings.NavTabsPage
import cn.nfctoolbox.zeroui.settings.ReferencesPage
import cn.nfctoolbox.zeroui.settings.ThemeSettingsPage
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.PreferenceIcon
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.SettingIcons
import com.zeroui.kit.components.SwitchPreference
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarHostState

private val SettingsRowCardModifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)

/**
 * 1:1 复刻 NEW-UI 完整应用与主题设置中心，并无缝融合 NFC 射频行为、芯片诊断与保险箱设置。
 */
@Composable
fun AppSettingsScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    contentPadding: PaddingValues = PaddingValues(bottom = 24.dp),
    onNavigateSubRoute: (SubToolRoute) -> Unit
) {
    val userSettings by viewModel.userSettings.collectAsState()

    AppSettingsPage(
        pad = contentPadding,
        onTheme = { onNavigateSubRoute(SubToolRoute.ZERO_THEME) },
        onAbout = { onNavigateSubRoute(SubToolRoute.ZERO_ABOUT) },
        onLogs = { onNavigateSubRoute(SubToolRoute.ZERO_LOGS) },
        onOpenPage = { onNavigateSubRoute(it) },
        extraTopSections = {
            Column {
                SectionTitle("NFC 射频行为与安全保险箱")
                ListCard(SettingsRowCardModifier) {
                    SwitchPreference(
                        title = "贴卡感应触觉震动反馈",
                        summary = "检测到 NFC 标签或完成烧录时提供清脆短震反馈",
                        startAction = { PreferenceIcon(SettingIcons.haptics) },
                        checked = userSettings.vibrateOnTagDetected,
                        onCheckedChange = { viewModel.setVibrateOnTag(it) }
                    )
                    SwitchPreference(
                        title = "写卡后强制字节级回读校验",
                        summary = "确保写入的每一条 NDEF 记录顺序与内容 100% 无损",
                        startAction = { PreferenceIcon(SettingIcons.material) },
                        checked = uiState.verifyAfterWrite,
                        onCheckedChange = {
                            viewModel.setVerifyAfterWrite(it)
                            viewModel.setAutoVerifyWrite(it)
                        }
                    )
                    SwitchPreference(
                        title = "专家无限制模式 (Unrestricted Mode)",
                        summary = "解锁自定义扇区尾块控制位改写与底层原始 APDU 高阶指令",
                        startAction = { PreferenceIcon(SettingIcons.tune) },
                        checked = uiState.unrestrictedExpertMode,
                        onCheckedChange = { viewModel.setUnrestrictedExpertMode(it) }
                    )
                    ArrowPreference(
                        title = "本机 NFC 芯片 & 免Root/Root 模拟权限诊断",
                        summary = "查看控制器型号、Shizuku/ADB 授权命令与射频日志",
                        startAction = { PreferenceIcon(SettingIcons.apps) },
                        onClick = { onNavigateSubRoute(SubToolRoute.CHIP_AND_ROOT_DIAG) }
                    )
                    ArrowPreference(
                        title = "卡包与保险箱备份恢复 (.nfcbak / JSON)",
                        summary = "支持任意口令加密或明文导出卡包历史、模拟卡槽与自动化任务",
                        startAction = { PreferenceIcon(SettingIcons.importData) },
                        onClick = { onNavigateSubRoute(SubToolRoute.VAULT_BACKUP) }
                    )
                    ArrowPreference(
                        title = "NFC 协议科普 & 0 内置密钥合规声明",
                        summary = "防刷死滚动码说明、常见芯片选型与仿真边界说明",
                        startAction = { PreferenceIcon(SettingIcons.licenses) },
                        onClick = { onNavigateSubRoute(SubToolRoute.HELP_KNOWLEDGE) }
                    )
                }
            }
        }
    )
}

@Composable
fun ZeroSettingsSubPageContent(
    route: SubToolRoute,
    pad: PaddingValues,
    snackbarHostState: SnackbarHostState?,
    onNavigateSubRoute: (SubToolRoute) -> Unit
) {
    val scope = rememberCoroutineScope()
    when (route) {
        SubToolRoute.ZERO_THEME -> ThemeSettingsPage(
            pad = pad,
            onGlassIntensity = { onNavigateSubRoute(SubToolRoute.ZERO_GLASS_INTENSITY) },
            onNavTabs = { onNavigateSubRoute(SubToolRoute.ZERO_NAV_TABS) },
            onHomeBackground = { onNavigateSubRoute(SubToolRoute.ZERO_HOME_BACKGROUND) }
        )
        SubToolRoute.ZERO_GLASS_INTENSITY -> GlassIntensityPage(pad = pad)
        SubToolRoute.ZERO_HOME_BACKGROUND -> HomeBackgroundPage(
            pad = pad,
            toast = { msg ->
                if (snackbarHostState != null) {
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            }
        )
        SubToolRoute.ZERO_NAV_TABS -> NavTabsPage(pad = pad)
        SubToolRoute.ZERO_LOGS -> LogViewerPage(pad = pad)
        SubToolRoute.ZERO_ABOUT -> AboutPage(
            pad = pad,
            onLicenses = { onNavigateSubRoute(SubToolRoute.ZERO_LICENSES) },
            onContributors = { onNavigateSubRoute(SubToolRoute.ZERO_CONTRIBUTORS) },
            onReferences = { onNavigateSubRoute(SubToolRoute.ZERO_REFERENCES) }
        )
        SubToolRoute.ZERO_LICENSES -> LicensesPage(pad = pad)
        SubToolRoute.ZERO_CONTRIBUTORS -> ContributorsPage(pad = pad)
        SubToolRoute.ZERO_REFERENCES -> ReferencesPage(pad = pad)
        else -> Unit
    }
}
