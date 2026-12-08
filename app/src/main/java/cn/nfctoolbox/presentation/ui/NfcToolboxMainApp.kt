package cn.nfctoolbox.presentation.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import cn.nfctoolbox.data.BottomNavLayout
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.BackButton
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.NavBarItem
import com.zeroui.kit.components.Scaffold
import com.zeroui.kit.components.TopAppBar
import com.zeroui.kit.components.ZeroNavigationBar
import com.zeroui.kit.glass.LiquidBottomTab
import com.zeroui.kit.glass.LiquidBottomTabs
import com.zeroui.kit.glass.LocalCardGlass
import com.zeroui.kit.glass.LocalLiquidBottomTabActive
import com.zeroui.kit.glass.LocalLiquidIntensity
import com.zeroui.kit.glass.frostedGlass
import com.zeroui.kit.glass.isLiquidGlassSupported
import com.zeroui.kit.glass.liquidSource
import com.zeroui.kit.glass.plus
import com.zeroui.kit.glass.rememberChromeBackdrop
import com.zeroui.kit.glass.rememberLiquidBackdrop
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.UiStyle
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun NfcToolboxMainApp(
    viewModel: NfcToolboxViewModel,
    initialTab: MainNavTab = MainNavTab.DASHBOARD_READ,
    initialSubRoute: SubToolRoute? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val hwStatus by viewModel.hardwareStatus.collectAsState()
    val extStatus by viewModel.connectedExternalReader.collectAsState()
    val rfField by viewModel.externalRfFieldState.collectAsState()
    val settings by viewModel.userSettings.collectAsState()

    var currentTab by remember(initialTab) { mutableStateOf(initialTab) }
    var activeSubRoute by remember(initialSubRoute) { mutableStateOf(initialSubRoute) }
    var showTopOverflowSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = activeSubRoute != null) {
        if (activeSubRoute == SubToolRoute.CONTINUOUS_SCANNER) {
            viewModel.switchMode(ActiveTagMode.READ_INSPECT)
        }
        activeSubRoute = null
    }

    NfcToolboxZeroShell(userSettings = settings) {
        val isMaterialStyle = settings.uiStyle == UiStyle.Material
        val isLiquidStyle = !isMaterialStyle && settings.glassMode == GlassMode.Liquid && isLiquidGlassSupported()
        val chromeBackdrop = rememberChromeBackdrop()
        val liquidBackdrop = if (isLiquidStyle) rememberLiquidBackdrop() else null
        val intensity = LocalLiquidIntensity.current

        val navItems = remember {
            MainNavTab.entries.map { NavBarItem(label = it.titleZh, icon = it.icon) }
        }

        val bottomContentPadding = when {
            activeSubRoute != null -> 0.dp
            isMaterialStyle -> 0.dp
            isLiquidStyle -> 96.dp
            settings.bottomNavLayout == BottomNavLayout.FLOATING -> 92.dp
            else -> 68.dp
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = activeSubRoute?.titleZh ?: "NFC 万能工具箱",
                    subtitle = activeSubRoute?.subtitleZh.orEmpty(),
                    color = if (settings.glassMode != GlassMode.Off) {
                        ZeroTheme.colors.page.copy(alpha = 0.72f)
                    } else {
                        Color.Unspecified
                    },
                    navigationIcon = {
                        if (activeSubRoute != null) {
                            BackButton(onClick = {
                                if (activeSubRoute == SubToolRoute.CONTINUOUS_SCANNER) {
                                    viewModel.switchMode(ActiveTagMode.READ_INSPECT)
                                }
                                activeSubRoute = null
                            })
                        }
                    },
                    actions = {
                        if (activeSubRoute == null) {
                            IconButton(onClick = { activeSubRoute = SubToolRoute.ALIPAY_BLUE_RING }) {
                                Icon(Icons.Outlined.Payments, contentDescription = "支付宝碰一碰")
                            }
                            IconButton(onClick = { activeSubRoute = SubToolRoute.WIFI_QUICK_CONNECT }) {
                                Icon(Icons.Outlined.Wifi, contentDescription = "Wi-Fi 一碰连")
                            }
                            IconButton(onClick = { activeSubRoute = SubToolRoute.APP_SETTINGS }) {
                                Icon(Icons.Outlined.Settings, contentDescription = "应用与主题设置")
                            }
                            IconButton(onClick = { showTopOverflowSheet = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "顶部菜单")
                            }
                        } else if (activeSubRoute != SubToolRoute.APP_SETTINGS) {
                            IconButton(onClick = { activeSubRoute = SubToolRoute.APP_SETTINGS }) {
                                Icon(Icons.Outlined.Settings, contentDescription = "应用与主题设置")
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (activeSubRoute == null && isMaterialStyle) {
                    ZeroNavigationBar(
                        items = navItems,
                        selectedIndex = MainNavTab.entries.indexOf(currentTab),
                        onSelect = { idx -> currentTab = MainNavTab.entries[idx] },
                        modifier = Modifier.frostedGlass(
                            backdrop = chromeBackdrop,
                            shape = RectangleShape,
                            tint = ZeroTheme.colors.page.copy(alpha = 0.6f),
                            gradient = if (chromeBackdrop != null) ProgressiveBlur.Bottom else null
                        )
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
                val mainBody: @Composable () -> Unit = {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                bottom = if (isMaterialStyle) innerPadding.calculateBottomPadding()
                                else bottomContentPadding
                            )
                    ) {
                        if (activeSubRoute != SubToolRoute.APP_SETTINGS) {
                            LiveRfStatusBanner(
                                activeMode = uiState.activeMode,
                                busy = uiState.busy,
                                statusBannerZh = uiState.statusBannerZh,
                                hwStatus = hwStatus,
                                extStatus = extStatus,
                                emulationTier = uiState.activeEmulationTier,
                                rfFieldEvent = rfField,
                                onResetToReadMode = { viewModel.switchMode(ActiveTagMode.READ_INSPECT) },
                                onCancelBusy = { viewModel.cancelCurrentTagOperation() },
                                onTriggerExternalPoll = { viewModel.triggerExternalReaderHfAction() }
                            )
                        }

                        val sub = activeSubRoute
                        if (sub != null) {
                            when (sub) {
                                SubToolRoute.APP_SETTINGS -> AppSettingsScreen(
                                    viewModel = viewModel,
                                    uiState = uiState,
                                    onNavigateSubRoute = { activeSubRoute = it }
                                )
                                SubToolRoute.ALIPAY_BLUE_RING -> AlipayBlueRingScreen(viewModel, uiState)
                                SubToolRoute.WIFI_QUICK_CONNECT -> WifiQuickConnectScreen(viewModel, uiState)
                                SubToolRoute.GEN4_ULTIMATE_GUI -> Gen4UltimateGuiScreen(viewModel, uiState)
                                SubToolRoute.HEX_CRC_CALCULATOR -> HexCrcCalculatorScreen(viewModel, uiState)
                                SubToolRoute.CLI_TERMINAL -> CliTerminalAndApduScreen(viewModel, uiState)
                                SubToolRoute.CONTINUOUS_SCANNER -> ContinuousScannerScreen(viewModel, uiState)
                                SubToolRoute.AUTOMATION_WORKFLOW -> AutomationWorkflowScreen(viewModel, uiState)
                                SubToolRoute.CHIP_AND_ROOT_DIAG -> ChipAndRootDiagScreen(viewModel, uiState)
                                SubToolRoute.VAULT_BACKUP -> VaultBackupScreen(viewModel, uiState)
                                SubToolRoute.HELP_KNOWLEDGE -> HelpKnowledgeScreen(viewModel)
                            }
                        } else {
                            when (currentTab) {
                                MainNavTab.DASHBOARD_READ -> DashboardReadEmulateScreen(
                                    viewModel = viewModel,
                                    uiState = uiState,
                                    onOpenSubTool = { activeSubRoute = it },
                                    onSwitchTab = { currentTab = it }
                                )
                                MainNavTab.WALLET_CATEGORIES -> WalletCategoriesScreen(
                                    viewModel = viewModel,
                                    uiState = uiState,
                                    onJumpToDashboardDetail = { currentTab = MainNavTab.DASHBOARD_READ }
                                )
                                MainNavTab.WRITE_ECOSYSTEM -> WriteEcosystemScreen(
                                    viewModel = viewModel,
                                    uiState = uiState,
                                    onOpenSubTool = { activeSubRoute = it }
                                )
                                MainNavTab.M1_MAGIC_LAB -> MifareAndMagicLabScreen(
                                    viewModel = viewModel,
                                    uiState = uiState,
                                    onOpenSubTool = { activeSubRoute = it }
                                )
                                MainNavTab.HARDWARE_VAULT -> ExternalHardwareAndSystemScreen(
                                    viewModel = viewModel,
                                    uiState = uiState,
                                    onOpenSubTool = { activeSubRoute = it }
                                )
                            }
                        }
                    }
                }

                if (activeSubRoute == null && !isMaterialStyle) {
                    if (isLiquidStyle && liquidBackdrop != null) {
                        Box(modifier = Modifier.fillMaxSize().liquidSource(liquidBackdrop)) {
                            mainBody()
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 20.dp)
                        ) {
                            val selectedProvider = remember(currentTab) { { MainNavTab.entries.indexOf(currentTab) } }
                            LiquidBottomTabs(
                                selectedTabIndex = selectedProvider,
                                onTabSelected = { idx -> currentTab = MainNavTab.entries[idx] },
                                backdrop = LocalCardGlass.current?.liquid?.plus(liquidBackdrop) ?: liquidBackdrop,
                                tabsCount = MainNavTab.entries.size,
                                modifier = Modifier.width(328.dp),
                                barHeight = 56.dp,
                                intensity = intensity
                            ) {
                                val iconColor = MiuixTheme.colorScheme.onSurfaceContainer
                                MainNavTab.entries.forEach { entry ->
                                    LiquidBottomTab(onClick = { currentTab = entry }) {
                                        val active = LocalLiquidBottomTabActive.current
                                        Icon(
                                            imageVector = entry.icon,
                                            contentDescription = entry.titleZh,
                                            tint = if (active) iconColor else iconColor.copy(alpha = 0.42f),
                                            modifier = Modifier.size(25.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        mainBody()
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .navigationBarsPadding()
                        ) {
                            val floating = settings.bottomNavLayout == BottomNavLayout.FLOATING
                            ZeroNavigationBar(
                                items = navItems,
                                selectedIndex = MainNavTab.entries.indexOf(currentTab),
                                onSelect = { idx -> currentTab = MainNavTab.entries[idx] },
                                floating = floating,
                                modifier = Modifier.frostedGlass(
                                    backdrop = chromeBackdrop,
                                    shape = if (floating) RoundedCornerShape(50) else RectangleShape,
                                    tint = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.62f),
                                    gradient = if (chromeBackdrop != null) ProgressiveBlur.Bottom else null
                                )
                            )
                        }
                    }
                } else {
                    mainBody()
                }
            }
        }

        if (showTopOverflowSheet) {
            ManagedBottomSheet(
                onDismiss = { showTopOverflowSheet = false },
                title = "快捷专业工具与系统设置"
            ) {
                ListCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "应用与主题设置 (NEW-UI)",
                        summary = SubToolRoute.APP_SETTINGS.subtitleZh,
                        startAction = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                        onClick = {
                            close {
                                activeSubRoute = SubToolRoute.APP_SETTINGS
                            }
                        }
                    )
                    ArrowPreference(
                        title = "加密备份与恢复 (.nfcbak)",
                        summary = SubToolRoute.VAULT_BACKUP.subtitleZh,
                        startAction = { Icon(Icons.Outlined.EnhancedEncryption, contentDescription = null) },
                        onClick = {
                            close {
                                activeSubRoute = SubToolRoute.VAULT_BACKUP
                            }
                        }
                    )
                    ArrowPreference(
                        title = "交互式终端 CLI / APDU",
                        summary = SubToolRoute.CLI_TERMINAL.subtitleZh,
                        startAction = { Icon(Icons.Outlined.Terminal, contentDescription = null) },
                        onClick = {
                            close {
                                activeSubRoute = SubToolRoute.CLI_TERMINAL
                            }
                        }
                    )
                    ArrowPreference(
                        title = "本机芯片 & 免Root模拟诊断",
                        summary = SubToolRoute.CHIP_AND_ROOT_DIAG.subtitleZh,
                        startAction = { Icon(Icons.Outlined.Security, contentDescription = null) },
                        onClick = {
                            close {
                                activeSubRoute = SubToolRoute.CHIP_AND_ROOT_DIAG
                            }
                        }
                    )
                    ArrowPreference(
                        title = "NFC 科普与合规声明",
                        summary = SubToolRoute.HELP_KNOWLEDGE.subtitleZh,
                        startAction = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null) },
                        onClick = {
                            close {
                                activeSubRoute = SubToolRoute.HELP_KNOWLEDGE
                            }
                        }
                    )
                }
            }
        }
    }
}
