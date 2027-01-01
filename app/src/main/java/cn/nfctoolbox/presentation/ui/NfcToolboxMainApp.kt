package cn.nfctoolbox.presentation.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.zeroui.data.OpLog
import cn.nfctoolbox.zeroui.data.SettingsRepository
import cn.nfctoolbox.zeroui.settings.LocalAppController
import cn.nfctoolbox.zeroui.settings.LocalAppearanceExtras
import cn.nfctoolbox.zeroui.settings.NavLabelMode
import cn.nfctoolbox.zeroui.settings.WideNav
import cn.nfctoolbox.zeroui.settings.homeTitleText
import cn.nfctoolbox.zeroui.settings.observe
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
import com.zeroui.kit.components.ZeroNavigationRail
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.glass.BlurredTopBar
import com.zeroui.kit.glass.LiquidBottomTab
import com.zeroui.kit.glass.LiquidBottomTabs
import com.zeroui.kit.glass.LocalBottomBarBlur
import com.zeroui.kit.glass.LocalCardGlass
import com.zeroui.kit.glass.LocalGlassTuning
import com.zeroui.kit.glass.LocalLiquidBottomTabActive
import com.zeroui.kit.glass.LocalLiquidIntensity
import com.zeroui.kit.glass.LocalPageBackground
import com.zeroui.kit.glass.blurSource
import com.zeroui.kit.glass.frostedGlass
import com.zeroui.kit.glass.isLiquidGlassSupported
import com.zeroui.kit.glass.liquidGlass
import com.zeroui.kit.glass.liquidSource
import com.zeroui.kit.glass.plus
import com.zeroui.kit.glass.rememberChromeBackdrop
import com.zeroui.kit.glass.rememberLiquidBackdrop
import com.zeroui.kit.glass.rememberSquircleShape
import com.zeroui.kit.glass.rememberTopBarBackdrop
import com.zeroui.kit.glass.topBarBlurSource
import com.zeroui.kit.glass.topBarColor
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.LocalGlassMode
import com.zeroui.kit.theme.ZeroTheme
import com.zeroui.kit.theme.isMaterial
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.FloatingToolbarDefaults
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.springAnimateToPage

private val ZeroSettingsRoutes = setOf(
    SubToolRoute.APP_SETTINGS,
    SubToolRoute.ZERO_THEME,
    SubToolRoute.ZERO_GLASS_INTENSITY,
    SubToolRoute.ZERO_HOME_BACKGROUND,
    SubToolRoute.ZERO_NAV_TABS,
    SubToolRoute.ZERO_LOGS,
    SubToolRoute.ZERO_ABOUT,
    SubToolRoute.ZERO_LICENSES,
    SubToolRoute.ZERO_CONTRIBUTORS,
    SubToolRoute.ZERO_REFERENCES
)

private val RailMinWidth = 600.dp
private val NavBottomPadding = 96.dp
private val DockedNavBottomPadding = 68.dp
private val MaterialNavBottomPadding = 80.dp
private val LiquidNavBottomGap = 24.dp

@Composable
fun NfcToolboxMainApp(
    viewModel: NfcToolboxViewModel,
    zeroSettings: SettingsRepository,
    initialTab: MainNavTab = MainNavTab.DASHBOARD_READ,
    initialSubRoute: SubToolRoute? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val hwStatus by viewModel.hardwareStatus.collectAsState()
    val extStatus by viewModel.connectedExternalReader.collectAsState()
    val rfField by viewModel.externalRfFieldState.collectAsState()

    val subRouteStack = remember {
        mutableStateListOf<SubToolRoute>().apply {
            if (initialSubRoute != null) add(initialSubRoute)
        }
    }
    LaunchedEffect(initialSubRoute) {
        if (initialSubRoute != null && subRouteStack.lastOrNull() != initialSubRoute) {
            subRouteStack.add(initialSubRoute)
        }
    }

    val activeSubRoute = subRouteStack.lastOrNull()
    val pushSubRoute: (SubToolRoute) -> Unit = { route ->
        if (subRouteStack.lastOrNull() != route) {
            OpLog.record("nav.push ${route.name}")
            subRouteStack.add(route)
        }
    }
    val popSubRoute: () -> Unit = {
        val popped = subRouteStack.removeLastOrNull()
        if (popped == SubToolRoute.CONTINUOUS_SCANNER) {
            viewModel.switchMode(ActiveTagMode.READ_INSPECT)
        }
        OpLog.record("nav.pop ${popped?.name ?: "root"}")
    }

    BackHandler(enabled = subRouteStack.isNotEmpty()) {
        popSubRoute()
    }

    var showTopOverflowSheet by remember { mutableStateOf(false) }

    NfcToolboxZeroShell(repository = zeroSettings) {
        val controller = LocalAppController.current
        val visibleTabs = controller.observe { it.navLayout().order }

        val pagerState = rememberPagerState(
            initialPage = visibleTabs.indexOf(initialTab).coerceAtLeast(0),
            pageCount = { visibleTabs.size }
        )
        val pagerScope = rememberCoroutineScope()
        var activeTab by rememberSaveable { mutableStateOf(initialTab) }
        val visibleTabsState = rememberUpdatedState(visibleTabs)

        LaunchedEffect(initialTab) {
            val targetIdx = visibleTabs.indexOf(initialTab)
            if (targetIdx >= 0 && targetIdx != pagerState.currentPage) {
                pagerState.scrollToPage(targetIdx)
            }
        }
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }.collect { page ->
                visibleTabsState.value.getOrNull(page)?.let { activeTab = it }
            }
        }
        LaunchedEffect(visibleTabs) {
            val idx = visibleTabs.indexOf(activeTab).let { if (it >= 0) it else 0 }
            if (idx != pagerState.currentPage) pagerState.scrollToPage(idx)
        }

        val goToTab: (Int) -> Unit = { index ->
            if (index in visibleTabs.indices && index != pagerState.targetPage) {
                pagerScope.launch { pagerState.springAnimateToPage(index) }
            }
        }
        val goToTabEnum: (MainNavTab) -> Unit = { target ->
            val idx = visibleTabs.indexOf(target)
            if (idx >= 0) goToTab(idx)
        }

        // CRITICAL FIX for LiquidBottomTabs tracking:
        // LiquidBottomTabs uses `remember(selectedTabIndex)` internally and resets to 0 whenever
        // `selectedTabIndex` lambda identity changes! Keeping `remember(pagerState)` ensures
        // 100% stable lambda identity and silky liquid-pill tracking across taps and swipes.
        val selectedTabProvider = remember(pagerState) { { pagerState.targetPage } }

        val currentTab = visibleTabs.getOrElse(pagerState.targetPage) { MainNavTab.DASHBOARD_READ }
        BackHandler(enabled = subRouteStack.isEmpty() && currentTab != MainNavTab.DASHBOARD_READ) {
            val homeIdx = visibleTabs.indexOf(MainNavTab.DASHBOARD_READ)
            if (homeIdx >= 0) goToTab(homeIdx)
        }

        // When a NEW-UI settings page is open, render inside ZeroPageFrame 1:1 with NEW-UI AppRoot!
        if (activeSubRoute != null && activeSubRoute in ZeroSettingsRoutes) {
            val snackbar = remember { SnackbarHostState() }
            ZeroPageFrame(
                title = activeSubRoute.titleZh,
                onBack = popSubRoute,
                bottomInset = 32.dp,
                snackbarHost = { SnackbarHost(snackbar) }
            ) { pad ->
                if (activeSubRoute == SubToolRoute.APP_SETTINGS) {
                    AppSettingsScreen(
                        viewModel = viewModel,
                        uiState = uiState,
                        contentPadding = pad,
                        onNavigateSubRoute = pushSubRoute
                    )
                } else {
                    ZeroSettingsSubPageContent(
                        route = activeSubRoute,
                        pad = pad,
                        snackbarHostState = snackbar,
                        onNavigateSubRoute = pushSubRoute
                    )
                }
            }
        } else {
            val material = isMaterial()
            val glassMode = LocalGlassMode.current
            val liquid = !material && glassMode == GlassMode.Liquid && isLiquidGlassSupported()
            val docked = glassMode == GlassMode.Off
            val liquidBackdrop = rememberLiquidBackdrop()
            val chromeBackdrop = if (liquid && liquidBackdrop != null) null else rememberChromeBackdrop()
            val topBarBackdrop = rememberTopBarBackdrop()
            val shellLiquid = LocalCardGlass.current?.liquid
            val bottomBlur = LocalBottomBarBlur.current
            val intensity = LocalLiquidIntensity.current
            val extras = LocalAppearanceExtras.current
            val navLabels = extras.navLabels
            val railAllowed = extras.wideNav == WideNav.Rail
            val navShape = rememberSquircleShape(FloatingToolbarDefaults.CornerRadius)

            val navItems = remember(visibleTabs, navLabels) {
                visibleTabs.map {
                    NavBarItem(
                        label = if (navLabels == NavLabelMode.IconOnly) "" else it.titleZh,
                        icon = it.icon
                    )
                }
            }

            val topTitle = if (activeSubRoute != null) {
                activeSubRoute.titleZh
            } else {
                homeTitleText("NFC 万能工具箱").ifBlank { "NFC 万能工具箱" }
            }

            Scaffold(
                topBar = {
                    val navIcon: @Composable () -> Unit = {
                        if (activeSubRoute != null) {
                            BackButton(onClick = popSubRoute)
                        }
                    }
                    val topActions: @Composable RowScope.() -> Unit = {
                        if (activeSubRoute == null) {
                            IconButton(onClick = { pushSubRoute(SubToolRoute.ALIPAY_BLUE_RING) }) {
                                Icon(Icons.Outlined.Payments, contentDescription = "支付宝碰一碰")
                            }
                            IconButton(onClick = { pushSubRoute(SubToolRoute.WIFI_QUICK_CONNECT) }) {
                                Icon(Icons.Outlined.Wifi, contentDescription = "Wi-Fi 一碰连")
                            }
                            IconButton(onClick = { pushSubRoute(SubToolRoute.APP_SETTINGS) }) {
                                Icon(Icons.Outlined.Settings, contentDescription = "应用与主题设置")
                            }
                            IconButton(onClick = { showTopOverflowSheet = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "顶部菜单")
                            }
                        } else {
                            IconButton(onClick = { pushSubRoute(SubToolRoute.APP_SETTINGS) }) {
                                Icon(Icons.Outlined.Settings, contentDescription = "应用与主题设置")
                            }
                        }
                    }

                    when {
                        topBarBackdrop != null -> BlurredTopBar(topBarBackdrop, null) {
                            TopAppBar(
                                title = topTitle,
                                subtitle = activeSubRoute?.subtitleZh.orEmpty(),
                                color = topBarColor(topBarBackdrop),
                                navigationIcon = navIcon,
                                actions = topActions
                            )
                        }
                        shellLiquid != null -> Box(
                            Modifier
                                .fillMaxWidth()
                                .liquidGlass(
                                    backdrop = shellLiquid,
                                    shape = { RoundedCornerShape(0.dp) },
                                    tint = androidx.compose.ui.graphics.lerp(
                                        MiuixTheme.colorScheme.surface,
                                        MiuixTheme.colorScheme.primary,
                                        LocalGlassTuning.current.primaryMix * 0.75f
                                    ),
                                    tintAlpha = 0.34f,
                                    blurRadius = 10.dp,
                                    refractionHeight = 6.dp,
                                    refractionAmount = 10.dp
                                )
                        ) {
                            TopAppBar(
                                title = topTitle,
                                subtitle = activeSubRoute?.subtitleZh.orEmpty(),
                                color = Color.Transparent,
                                navigationIcon = navIcon,
                                actions = topActions
                            )
                        }
                        else -> {
                            val overWallpaper = LocalPageBackground.current != null
                            TopAppBar(
                                title = topTitle,
                                subtitle = activeSubRoute?.subtitleZh.orEmpty(),
                                color = if (overWallpaper) ZeroTheme.colors.page.copy(alpha = 0.72f) else Color.Unspecified,
                                navigationIcon = navIcon,
                                actions = topActions
                            )
                        }
                    }
                }
            ) { innerPadding ->
                val shellGlass = LocalCardGlass.current
                val pageBgColor = ZeroTheme.colors.page

                val renderMainContent: @Composable (Dp) -> Unit = { extraBottomPad ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = innerPadding.calculateTopPadding(),
                                bottom = extraBottomPad
                            )
                    ) {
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

                        val sub = activeSubRoute
                        if (sub != null) {
                            when (sub) {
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
                                SubToolRoute.AMIIBO_WORKBENCH -> AmiiboWorkbenchScreen(viewModel, uiState)
                                else -> Unit
                            }
                        } else {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                beyondViewportPageCount = 1,
                                flingBehavior = PagerDefaults.flingBehavior(
                                    state = pagerState,
                                    snapAnimationSpec = PagerNavigationSpringSpec
                                ),
                                key = { visibleTabs.getOrNull(it)?.name ?: "tab-$it" }
                            ) { pageIndex ->
                                when (visibleTabs.getOrNull(pageIndex)) {
                                    MainNavTab.DASHBOARD_READ -> DashboardReadEmulateScreen(
                                        viewModel = viewModel,
                                        uiState = uiState,
                                        onOpenSubTool = pushSubRoute,
                                        onSwitchTab = goToTabEnum
                                    )
                                    MainNavTab.WALLET_CATEGORIES -> WalletCategoriesScreen(
                                        viewModel = viewModel,
                                        uiState = uiState,
                                        onJumpToDashboardDetail = { goToTabEnum(MainNavTab.DASHBOARD_READ) }
                                    )
                                    MainNavTab.WRITE_ECOSYSTEM -> WriteEcosystemScreen(
                                        viewModel = viewModel,
                                        uiState = uiState,
                                        onOpenSubTool = pushSubRoute
                                    )
                                    MainNavTab.M1_MAGIC_LAB -> MifareAndMagicLabScreen(
                                        viewModel = viewModel,
                                        uiState = uiState,
                                        onOpenSubTool = pushSubRoute
                                    )
                                    MainNavTab.HARDWARE_VAULT -> ExternalHardwareAndSystemScreen(
                                        viewModel = viewModel,
                                        uiState = uiState,
                                        onOpenSubTool = pushSubRoute,
                                        onSwitchTab = goToTabEnum
                                    )
                                    null -> Unit
                                }
                            }
                        }
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .topBarBlurSource(topBarBackdrop)
                        .background(if (shellGlass != null) Color.Transparent else pageBgColor)
                ) {
                    if (activeSubRoute != null) {
                        renderMainContent(innerPadding.calculateBottomPadding())
                    } else if (maxWidth >= RailMinWidth && railAllowed) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            ZeroNavigationRail(
                                items = navItems,
                                selectedIndex = pagerState.targetPage.coerceIn(0, (navItems.size - 1).coerceAtLeast(0)),
                                onSelect = goToTab,
                                modifier = Modifier.padding(top = innerPadding.calculateTopPadding())
                            )
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                renderMainContent(innerPadding.calculateBottomPadding())
                            }
                        }
                    } else if (material) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            renderMainContent(MaterialNavBottomPadding)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                            ) {
                                ZeroNavigationBar(
                                    items = navItems,
                                    selectedIndex = pagerState.targetPage.coerceIn(0, (navItems.size - 1).coerceAtLeast(0)),
                                    onSelect = goToTab,
                                    modifier = Modifier.frostedGlass(
                                        backdrop = chromeBackdrop.takeIf { bottomBlur },
                                        shape = RectangleShape,
                                        tint = ZeroTheme.colors.page.copy(alpha = 0.55f),
                                        gradient = if (bottomBlur && chromeBackdrop != null) ProgressiveBlur.Bottom else null
                                    )
                                )
                            }
                        }
                    } else if (liquid && liquidBackdrop != null) {
                        val liquidBarWidth = (visibleTabs.size * 64 + 16).coerceIn(196, 344).dp
                        Box(modifier = Modifier.fillMaxSize()) {
                            Box(modifier = Modifier.fillMaxSize().liquidSource(liquidBackdrop)) {
                                renderMainContent(NavBottomPadding)
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(bottom = LiquidNavBottomGap)
                            ) {
                                LiquidBottomTabs(
                                    selectedTabIndex = selectedTabProvider,
                                    onTabSelected = goToTab,
                                    backdrop = LocalCardGlass.current?.liquid?.plus(liquidBackdrop) ?: liquidBackdrop,
                                    tabsCount = visibleTabs.size,
                                    modifier = Modifier.width(liquidBarWidth),
                                    barHeight = 56.dp,
                                    intensity = intensity
                                ) {
                                    val iconColor = MiuixTheme.colorScheme.onSurfaceContainer
                                    visibleTabs.forEachIndexed { idx, entry ->
                                        LiquidBottomTab(onClick = { goToTab(idx) }) {
                                            val active = LocalLiquidBottomTabActive.current
                                            Icon(
                                                imageVector = entry.icon,
                                                contentDescription = entry.titleZh,
                                                tint = if (active) iconColor else iconColor.copy(alpha = 0.42f),
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val dockedMode = when (navLabels) {
                            NavLabelMode.IconAndText -> NavigationBarDisplayMode.IconAndText
                            NavLabelMode.SelectedOnly -> NavigationBarDisplayMode.IconWithSelectedLabel
                            NavLabelMode.IconOnly -> NavigationBarDisplayMode.IconOnly
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (chromeBackdrop != null) Modifier.blurSource(chromeBackdrop) else Modifier)
                            ) {
                                renderMainContent(if (docked) DockedNavBottomPadding else NavBottomPadding)
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                            ) {
                                if (docked) {
                                    if (chromeBackdrop != null) {
                                        NavigationBar(
                                            color = Color.Transparent,
                                            mode = dockedMode,
                                            modifier = Modifier.frostedGlass(
                                                backdrop = chromeBackdrop.takeIf { bottomBlur },
                                                shape = RectangleShape,
                                                tint = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f),
                                                gradient = if (bottomBlur) ProgressiveBlur.Bottom else null
                                            )
                                        ) {
                                            visibleTabs.forEachIndexed { idx, entry ->
                                                NavigationBarItem(
                                                    selected = currentTab == entry,
                                                    onClick = { goToTab(idx) },
                                                    icon = entry.icon,
                                                    label = entry.titleZh
                                                )
                                            }
                                        }
                                    } else {
                                        NavigationBar(mode = dockedMode) {
                                            visibleTabs.forEachIndexed { idx, entry ->
                                                NavigationBarItem(
                                                    selected = currentTab == entry,
                                                    onClick = { goToTab(idx) },
                                                    icon = entry.icon,
                                                    label = entry.titleZh
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    FloatingNavigationBar(
                                        color = if (chromeBackdrop != null) Color.Transparent else MiuixTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.frostedGlass(
                                            backdrop = chromeBackdrop.takeIf { bottomBlur },
                                            shape = navShape,
                                            tint = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f),
                                            gradient = if (bottomBlur) ProgressiveBlur.Bottom else null
                                        )
                                    ) {
                                        visibleTabs.forEachIndexed { idx, entry ->
                                            FloatingNavigationBarItem(
                                                selected = currentTab == entry,
                                                onClick = { goToTab(idx) },
                                                icon = entry.icon,
                                                label = entry.titleZh
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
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
                        onClick = { close { pushSubRoute(SubToolRoute.APP_SETTINGS) } }
                    )
                    ArrowPreference(
                        title = "主题外观与壁纸快照",
                        summary = SubToolRoute.ZERO_THEME.subtitleZh,
                        startAction = { Icon(Icons.Outlined.AutoFixHigh, contentDescription = null) },
                        onClick = { close { pushSubRoute(SubToolRoute.ZERO_THEME) } }
                    )
                    ArrowPreference(
                        title = "加密备份与恢复 (.nfcbak)",
                        summary = SubToolRoute.VAULT_BACKUP.subtitleZh,
                        startAction = { Icon(Icons.Outlined.EnhancedEncryption, contentDescription = null) },
                        onClick = { close { pushSubRoute(SubToolRoute.VAULT_BACKUP) } }
                    )
                    ArrowPreference(
                        title = "交互式终端 CLI / APDU",
                        summary = SubToolRoute.CLI_TERMINAL.subtitleZh,
                        startAction = { Icon(Icons.Outlined.Terminal, contentDescription = null) },
                        onClick = { close { pushSubRoute(SubToolRoute.CLI_TERMINAL) } }
                    )
                    ArrowPreference(
                        title = "本机芯片 & 免Root模拟诊断",
                        summary = SubToolRoute.CHIP_AND_ROOT_DIAG.subtitleZh,
                        startAction = { Icon(Icons.Outlined.Security, contentDescription = null) },
                        onClick = { close { pushSubRoute(SubToolRoute.CHIP_AND_ROOT_DIAG) } }
                    )
                    ArrowPreference(
                        title = "Amiibo 专属工作台",
                        summary = SubToolRoute.AMIIBO_WORKBENCH.subtitleZh,
                        startAction = { Icon(Icons.Outlined.SportsEsports, contentDescription = null) },
                        onClick = { close { pushSubRoute(SubToolRoute.AMIIBO_WORKBENCH) } }
                    )
                    ArrowPreference(
                        title = "NFC 科普与合规声明",
                        summary = SubToolRoute.HELP_KNOWLEDGE.subtitleZh,
                        startAction = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null) },
                        onClick = { close { pushSubRoute(SubToolRoute.HELP_KNOWLEDGE) } }
                    )
                }
            }
        }
    }
}
