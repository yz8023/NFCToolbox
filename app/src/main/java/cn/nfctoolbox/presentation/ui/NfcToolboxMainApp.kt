package cn.nfctoolbox.presentation.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel

@OptIn(ExperimentalMaterial3Api::class)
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

    BackHandler(enabled = activeSubRoute != null) {
        if (activeSubRoute == SubToolRoute.CONTINUOUS_SCANNER) {
            viewModel.switchMode(ActiveTagMode.READ_INSPECT)
        }
        activeSubRoute = null
    }

    NfcToolboxTheme(themeMode = settings.themeMode) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = activeSubRoute?.titleZh ?: "NFC 万能工具箱",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            activeSubRoute?.let { sub ->
                                Text(
                                    text = sub.subtitleZh,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        if (activeSubRoute != null) {
                            IconButton(onClick = {
                                if (activeSubRoute == SubToolRoute.CONTINUOUS_SCANNER) {
                                    viewModel.switchMode(ActiveTagMode.READ_INSPECT)
                                }
                                activeSubRoute = null
                            }) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                            }
                        }
                    },
                    actions = {
                        if (activeSubRoute == null) {
                            IconButton(onClick = { activeSubRoute = SubToolRoute.ALIPAY_BLUE_RING }) {
                                Icon(Icons.Outlined.Payments, contentDescription = "支付宝碰一碰")
                            }
                            IconButton(onClick = { activeSubRoute = SubToolRoute.CLI_TERMINAL }) {
                                Icon(Icons.Outlined.Terminal, contentDescription = "终端CLI")
                            }
                            IconButton(onClick = { activeSubRoute = SubToolRoute.VAULT_BACKUP }) {
                                Icon(Icons.Outlined.EnhancedEncryption, contentDescription = "加密备份")
                            }
                            IconButton(onClick = { activeSubRoute = SubToolRoute.HELP_KNOWLEDGE }) {
                                Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "帮助与合规")
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (activeSubRoute == null) {
                    NavigationBar {
                        MainNavTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.titleZh) },
                                label = { Text(tab.titleZh, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // 全局实时射频与外设状态横幅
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

                // 主内容区
                val sub = activeSubRoute
                if (sub != null) {
                    when (sub) {
                        SubToolRoute.ALIPAY_BLUE_RING -> AlipayBlueRingScreen(viewModel, uiState)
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
    }
}
