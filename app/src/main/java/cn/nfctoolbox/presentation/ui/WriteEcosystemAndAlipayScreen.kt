package cn.nfctoolbox.presentation.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import cn.nfctoolbox.domain.AlipayTagLockPolicy
import cn.nfctoolbox.domain.AlipayTouchAndRingEngine
import cn.nfctoolbox.domain.DeviceLocationFetcher
import cn.nfctoolbox.domain.ParkingMoveCardConfig
import cn.nfctoolbox.domain.QrBarcodeGenerator
import cn.nfctoolbox.domain.VinylWriteStyle
import cn.nfctoolbox.model.*
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.PendingNtagPasswordRequest
import cn.nfctoolbox.presentation.ToolboxUiState
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.zeroui.kit.components.AccentBanner
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme

@Composable
fun AlipayBlueRingScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    var rawQrInput by remember {
        mutableStateOf(uiState.latestAlipayRingBuild?.rawQrInput.orEmpty())
    }
    var showCustomTemplatePanel by remember { mutableStateOf(false) }
    var customPrefix by remember(uiState.alipayBlueRingTemplate.prefixTemplateUrl) {
        mutableStateOf(uiState.alipayBlueRingTemplate.prefixTemplateUrl)
    }
    var merchantParam by remember(uiState.alipayBlueRingTemplate.blueRingMerchantParam) {
        mutableStateOf(uiState.alipayBlueRingTemplate.blueRingMerchantParam)
    }
    var lockPolicy by remember { mutableStateOf(uiState.pendingAlipayLockPolicy) }
    var pwd4Hex by remember { mutableStateOf(uiState.pendingAlipayPassword4Hex) }

    val qrCameraScannerLauncher = rememberLauncherForActivityResult(
        contract = ScanContract()
    ) { result ->
        val contents = result.contents?.trim()
        if (!contents.isNullOrBlank()) {
            rawQrInput = contents
            viewModel.buildAlipayRingFromInput(
                rawQrUrlOrCode = contents,
                lockPolicy = lockPolicy,
                password4Hex = pwd4Hex
            )
            Toast.makeText(context, "已扫码识别收钱码并自动生成待写标签！请直接贴空白卡写入", Toast.LENGTH_LONG).show()
        }
    }

    val launchCameraQrScan = {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("请将支付宝「收钱码」对准取景框，识别后自动生成碰一碰标签")
            setBeepEnabled(true)
            setOrientationLocked(false)
        }
        qrCameraScannerLauncher.launch(options)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraQrScan()
        } else {
            Toast.makeText(context, "需要相机权限以直接扫描收钱码，您也可选择相册图片识别", Toast.LENGTH_SHORT).show()
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()?.let { bmp ->
                viewModel.decodeAlipayQrBitmapAndPrepareRing(
                    qrBitmap = bmp,
                    lockPolicy = lockPolicy,
                    password4Hex = pwd4Hex
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SkeuomorphicNfcCard(
                title = "支付宝碰一碰 · 小蓝环收款贴引擎",
                uidFormatted = uiState.latestAlipayRingBuild?.extractedCodeToken?.ifBlank { "等待扫码或选图导入收钱码..." } ?: "等待扫码或选图导入收钱码...",
                categoryCode = "ALIPAY_TOUCH",
                subtitle = "模板来源：${uiState.alipayBlueRingTemplate.sourceDescriptionZh}\n双步保序锁定：① render.alipay.com 链接 -> ② ${AlipayTouchAndRingEngine.ALIPAY_PACKAGE}",
                extraBadgeRight = if (uiState.activeMode == ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG) "贴卡即写!" else "离线本地处理"
            )
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "第 1 步：扫码或选图提取收钱码（自动生成待写标签）",
                        subtitle = "全程本地离线解析，不经过任何第三方服务器",
                        icon = Icons.Outlined.QrCodeScanner
                    )

                    Button(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                launchCameraQrScan()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        variant = ButtonVariant.Primary,
                        minHeight = 48.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("相机直接扫「收钱码」一键生成标签", fontWeight = FontWeight.Bold)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { pickImageLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("相册选收钱码")
                        }
                        Button(
                            onClick = { viewModel.startReadPhysicalBlueRingMode() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("贴实体蓝环取参")
                        }
                    }

                    TextField(
                        value = rawQrInput,
                        onValueChange = { rawQrInput = it },
                        label = "或粘贴支付宝收钱码链接 / fkx... 纯码值",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.buildAlipayRingFromInput(
                                    rawQrUrlOrCode = rawQrInput,
                                    lockPolicy = lockPolicy,
                                    password4Hex = pwd4Hex
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("手动解析生成")
                        }
                        TextButton(
                            text = if (showCustomTemplatePanel) "收起商家参数" else "商家蓝环参数",
                            onClick = { showCustomTemplatePanel = !showCustomTemplatePanel }
                        )
                    }

                    if (showCustomTemplatePanel) {
                        HorizontalDivider()
                        Text(
                            "商家高级配置（无实体蓝环保持默认即可；若有实体蓝环，点击上方「贴实体蓝环取参」即可自动填入商家参数）：",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                        TextField(
                            value = customPrefix,
                            onValueChange = { customPrefix = it },
                            label = "蓝环基底前缀模板 (支持 {CODE} 占位符)",
                            maxLines = 3,
                            textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = merchantParam,
                            onValueChange = { merchantParam = it },
                            label = "商家附加参数（如 noT=...）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "应用商家模板",
                                variant = ButtonVariant.Primary,
                                onClick = {
                                    viewModel.updateAlipayBlueRingTemplate(
                                        prefixTemplateUrl = customPrefix,
                                        blueRingMerchantParam = merchantParam
                                    )
                                }
                            )
                            TextButton(
                                text = "恢复默认无蓝环模板",
                                onClick = {
                                    viewModel.resetAlipayBlueRingTemplateToDefault()
                                    customPrefix = AlipayTouchAndRingEngine.DEFAULT_BLUE_RING_URL_PREFIX
                                    merchantParam = ""
                                }
                            )
                        }
                    }
                }
            }
        }

        uiState.latestAlipayRingBuild?.let { buildRes ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "第 2 步：已生成双步标签载荷（直接贴空白卡即可写入！）",
                            subtitle = "总占用 ${buildRes.totalType2Bytes} 字节 · NTAG215=${if (buildRes.fitsNtag215) "完美支持✓" else "超限"} · NTAG213=${if (buildRes.fitsNtag213) "可装入✓" else "推荐 NTAG215/M1"}",
                            icon = Icons.AutoMirrored.Outlined.FactCheck
                        )
                        CopyableParamRow("① 提取纯收款码参数 (Code Token)", buildRes.extractedCodeToken)
                        CopyableParamRow("② 归一化短收款码链接", buildRes.extractedQrUrl)
                        CopyableParamRow("③ 第 1 步写入完整跳转 URL (Record #0, MB=1)", buildRes.generatedOuterUrlOrScheme)
                        CopyableParamRow("④ 第 2 步写入目标应用包名 AAR (Record #1, ME=1)", buildRes.targetAppPackage)

                        AccentBanner(
                            text = "严格双步骤写入顺序守卫（已进入贴卡即写就绪态）\n" +
                                "Step 1 [Record 0] -> URI: https://render.alipay.com/p/s/ulink/sn?...\n" +
                                "Step 2 [Record 1] -> AAR: com.eg.android.AlipayGphone\n" +
                                "写后自动执行字节级回读比对，防顺序颠倒与截断！"
                        )

                        Text("可选写后防篡改策略：", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                        AlipayTagLockPolicy.entries.forEach { policy ->
                            ZeroRadioOptionRow(
                                label = policy.labelZh,
                                selected = lockPolicy == policy,
                                onClick = {
                                    lockPolicy = policy
                                    viewModel.buildAlipayRingFromInput(
                                        rawQrUrlOrCode = buildRes.rawQrInput,
                                        lockPolicy = policy,
                                        password4Hex = pwd4Hex
                                    )
                                }
                            )
                        }
                        if (lockPolicy == AlipayTagLockPolicy.PASSWORD_WRITE_LOCK) {
                            TextField(
                                value = pwd4Hex,
                                onValueChange = {
                                    pwd4Hex = it
                                    viewModel.buildAlipayRingFromInput(
                                        rawQrUrlOrCode = buildRes.rawQrInput,
                                        lockPolicy = lockPolicy,
                                        password4Hex = it
                                    )
                                },
                                label = "自定义 8 位十六进制保护密码（0 内置默认密码）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.switchMode(ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG) },
                                variant = ButtonVariant.Primary,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("立即贴空白卡烧录")
                            }
                            TextButton(
                                text = "本机自刷实测",
                                onClick = { viewModel.executeSelfTapOnThisPhone(context, buildRes.records) }
                            )
                        }
                    }
                }
            }
        }

        if (uiState.alipayRingHistory.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "近期收款码记录 (${uiState.alipayRingHistory.size})",
                            icon = Icons.Outlined.History,
                            trailing = {
                                ZeroActionChip(label = "清空", onClick = { viewModel.clearAlipayRingHistory() })
                            }
                        )
                        uiState.alipayRingHistory.take(8).forEach { hist ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.outline.copy(alpha = 0.22f))
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "参数: ${hist.extractedCodeToken}",
                                            style = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = hist.generatedFullUrl,
                                            style = ZeroTheme.typography.caption,
                                            color = colors.contentMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    ZeroActionChip(
                                        label = "重用",
                                        onClick = {
                                            rawQrInput = hist.rawQrInput
                                            viewModel.buildAlipayRingFromInput(hist.rawQrInput)
                                        }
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

@Composable
fun WriteEcosystemScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    val templates by viewModel.templates.collectAsState()
    val batchState by viewModel.batchState.collectAsState()

    var subTab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            SegmentedTabs(
                labels = listOf("高频场景直写", "标准 NDEF 编排", "芯片维护·批量"),
                selectedIndex = subTab,
                onSelected = { subTab = it },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (uiState.pendingWriteRecords.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.PlaylistAddCheck,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "待写就绪 · 请贴空白 NFC 卡 (${uiState.pendingWriteRecords.size} 条 / ${uiState.pendingWriteBudget?.type2TlvTotalBytes ?: 0}B)",
                            style = ZeroTheme.typography.label,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = uiState.pendingWriteRecords.joinToString(" + ") { it.categoryTitleZh },
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    ZeroActionChip(
                        label = "本机自刷",
                        onClick = { viewModel.executeSelfTapOnThisPhone(context, uiState.pendingWriteRecords) }
                    )
                    ZeroActionChip(
                        label = "HCE发卡",
                        onClick = { viewModel.shareRecordsViaPhoneHce(uiState.pendingWriteRecords) }
                    )
                }
            }
        }

        when (subTab) {
            0 -> CleanCategorizedEcosystemSubScreen(viewModel, uiState, onOpenSubTool)
            1 -> StandardNdefComposerSubScreen(viewModel, uiState)
            2 -> TagMaintenanceAndBatchSubScreen(viewModel, uiState, templates, batchState)
        }
    }
}

@Composable
private fun CleanCategorizedEcosystemSubScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    var expandedToolPanel by remember { mutableStateOf<String?>(null) }
    var showScenePrincipleDialog by remember { mutableStateOf(false) }

    var shareInput by remember { mutableStateOf("") }
    var vinylStyle by remember { mutableStateOf(VinylWriteStyle.SCHEME_PLUS_AAR) }

    var homeName by remember { mutableStateOf("当前位置") }
    var homeLat by remember { mutableStateOf("31.2304") }
    var homeLon by remember { mutableStateOf("121.4737") }
    var mapVendor by remember { mutableStateOf(MapVendor.AMAP) }
    var pendingLocationAction by remember { mutableStateOf<NfcToolboxViewModel.CurrentLocationWriteKind?>(null) }

    val locPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            viewModel.fetchCurrentDeviceLocation(
                context = context,
                autoPrepareTagMode = pendingLocationAction,
                customPlaceLabel = homeName,
                mapVendor = mapVendor
            ) { snap ->
                homeLat = snap.formattedLat
                homeLon = snap.formattedLon
                if (snap.resolvedPlaceLabel.isNotBlank() && (homeName == "当前位置" || homeName == "家")) {
                    homeName = snap.resolvedPlaceLabel
                }
            }
        } else {
            Toast.makeText(context, "请授予位置权限以一键获取当前坐标", Toast.LENGTH_SHORT).show()
        }
    }

    val requestOrFetchCurrentLocation: (NfcToolboxViewModel.CurrentLocationWriteKind?) -> Unit = { autoMode ->
        pendingLocationAction = autoMode
        if (DeviceLocationFetcher.hasLocationPermission(context)) {
            viewModel.fetchCurrentDeviceLocation(
                context = context,
                autoPrepareTagMode = autoMode,
                customPlaceLabel = homeName,
                mapVendor = mapVendor
            ) { snap ->
                homeLat = snap.formattedLat
                homeLon = snap.formattedLon
                if (snap.resolvedPlaceLabel.isNotBlank() && (homeName == "当前位置" || homeName == "家")) {
                    homeName = snap.resolvedPlaceLabel
                }
            }
        } else {
            locPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    var xmDeviceName by remember { mutableStateOf("客厅小米电视") }
    var xmDeviceType by remember { mutableStateOf(XiaomiDeviceType.TV) }
    var xmBtMac by remember { mutableStateOf("AA:BB:CC:11:22:33") }
    var isHuaweiMode by remember { mutableStateOf(false) }

    var plateNumber by remember { mutableStateOf("沪A·88888") }
    var ownerPhone by remember { mutableStateOf("13800138000") }

    var capsulePlain by remember { mutableStateOf("") }
    var capsulePwd by remember { mutableStateOf("") }
    var capsuleHint by remember { mutableStateOf("应急备忘私密胶囊") }

    val presetsByCategory = remember(viewModel.chinaLifestylePresets) {
        viewModel.chinaLifestylePresets.groupBy { it.categoryZh }
    }
    var selectedPresetCat by remember(presetsByCategory) {
        mutableStateOf(presetsByCategory.keys.firstOrNull().orEmpty())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroWorkbenchCard(
                    modifier = Modifier.weight(1f),
                    title = "支付宝碰一碰",
                    subtitle = "相机扫收钱码直写 · 实体小蓝环取参",
                    badge = "扫码即生",
                    icon = Icons.Outlined.Payments,
                    accentPrimary = true,
                    onClick = { onOpenSubTool(SubToolRoute.ALIPAY_BLUE_RING) }
                )
                HeroWorkbenchCard(
                    modifier = Modifier.weight(1f),
                    title = "Wi-Fi 一碰连",
                    subtitle = "左扫周围热点 · 右取本机保存密码",
                    badge = "免装App即连",
                    icon = Icons.Outlined.Wifi,
                    accentPrimary = true,
                    onClick = { onOpenSubTool(SubToolRoute.WIFI_QUICK_CONNECT) }
                )
            }
        }

        // 一键当前定位打卡 / 地图导航直写快捷专卡
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "一键定位 & 地图导航 NFC 标签",
                        subtitle = uiState.latestDeviceLocation?.let { loc ->
                            "最近定位：${loc.formattedLat}, ${loc.formattedLon}" +
                                (loc.accuracyMeters?.let { " (±${it.toInt()}m)" }.orEmpty()) +
                                (if (loc.resolvedPlaceLabel.isNotBlank()) " · ${loc.resolvedPlaceLabel}" else "")
                        } ?: "一键读取手机当前 GPS/融合定位经纬度，即刻写入标准 geo: 坐标点或高德/百度/腾讯地图一碰导航贴",
                        icon = Icons.Outlined.Place
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { requestOrFetchCurrentLocation(NfcToolboxViewModel.CurrentLocationWriteKind.STANDARD_GEO_POINT) },
                            enabled = !uiState.locationFetching,
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (uiState.locationFetching) {
                                LoadingIndicator(size = 15.dp, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("一键写入当前定位")
                        }
                        Button(
                            onClick = { requestOrFetchCurrentLocation(NfcToolboxViewModel.CurrentLocationWriteKind.MAP_NAVIGATION_DEST) },
                            enabled = !uiState.locationFetching,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("当前位置设为导航贴")
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ZeroActionChip(
                            label = if (expandedToolPanel == "NAV_HOME") "收起坐标精调" else "展开坐标与地图选择",
                            leadingIcon = Icons.Outlined.Place,
                            onClick = { expandedToolPanel = if (expandedToolPanel == "NAV_HOME") null else "NAV_HOME" }
                        )
                        ZeroActionChip(
                            label = "仅填入当前经纬度",
                            onClick = {
                                expandedToolPanel = "NAV_HOME"
                                requestOrFetchCurrentLocation(null)
                            }
                        )
                    }

                    if (expandedToolPanel == "NAV_HOME") {
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MapVendor.entries.forEach { v ->
                                ZeroSelectableChip(
                                    label = v.labelZh,
                                    selected = mapVendor == v,
                                    onClick = { mapVendor = v }
                                )
                            }
                        }
                        TextField(
                            value = homeName,
                            onValueChange = { homeName = it },
                            label = "地点或目的地名称（如：温暖的家 / 停车位 B2-08）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextField(
                                value = homeLat,
                                onValueChange = { homeLat = it },
                                label = "纬度 Latitude",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextField(
                                value = homeLon,
                                onValueChange = { homeLon = it },
                                label = "经度 Longitude",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "生成标准 geo: 坐标标签",
                                onClick = {
                                    val lat = homeLat.toDoubleOrNull() ?: 31.2304
                                    val lon = homeLon.toDoubleOrNull() ?: 121.4737
                                    viewModel.prepareWriteRecords(
                                        listOf(NdefRecordModel.GeoLocation(lat, lon, homeName.ifBlank { "标注位置" }))
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "生成${mapVendor.labelZh}导航贴",
                                variant = ButtonVariant.Primary,
                                onClick = {
                                    val lat = homeLat.toDoubleOrNull() ?: 31.2304
                                    val lon = homeLon.toDoubleOrNull() ?: 121.4737
                                    viewModel.prepareWriteRecords(
                                        buildList {
                                            add(NdefRecordModel.MapNavigation(homeName.ifBlank { "家" }, lat, lon, mapVendor))
                                            if (mapVendor == MapVendor.AMAP) {
                                                add(NdefRecordModel.AppLaunch("com.autonavi.minimap", includeAar = true))
                                            }
                                        }
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                onClick = { showScenePrincipleDialog = true },
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "贴卡必读：为什么有的「回家」场景卡手机刷了没反应？",
                            style = ZeroTheme.typography.label,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "• 标准协议卡（Wi-Fi / 支付宝 / 地理位置 geo: / 地图导航 / 拨号）：任何安卓手机解锁一碰即触发，无需安装本软件。\n" +
                                "• 多动作场景卡（如改静音+开手电+语音播报）：Android 系统出于安全禁止标签直接改系统开关，仅装了本软件的手机刷卡可自动执行。",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.contentMuted)
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "通用免装 App · 高频一碰即开预设",
                        subtitle = "写入标准 DeepLink + 应用包名，对方手机只要装有支付宝/微信/云闪付/网易云即可直接响应",
                        icon = Icons.Outlined.FlashOn
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presetsByCategory.keys.forEach { cat ->
                            ZeroSelectableChip(
                                label = cat,
                                selected = selectedPresetCat == cat,
                                onClick = { selectedPresetCat = cat }
                            )
                        }
                    }
                    val currentList = presetsByCategory[selectedPresetCat].orEmpty()
                    currentList.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { preset ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.outline.copy(alpha = 0.22f))
                                        .clickable { viewModel.prepareChinaLifestylePreset(preset) }
                                        .padding(10.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(preset.titleZh, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(preset.descriptionZh, style = ZeroTheme.typography.caption, color = colors.contentMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "专项创意标签工坊（点击展开所需工具）",
                style = ZeroTheme.typography.label,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        item {
            ExpandableMakerCard(
                title = "音乐黑胶唱片墙 & 36+ App 分享链接转直达",
                subtitle = "粘贴网易云/QQ音乐/汽水音乐/B站/小红书分享链接，自动转换为一碰即播标签",
                icon = Icons.Outlined.Album,
                expanded = expandedToolPanel == "MUSIC_SCHEME",
                onToggle = { expandedToolPanel = if (expandedToolPanel == "MUSIC_SCHEME") null else "MUSIC_SCHEME" }
            ) {
                TextField(
                    value = shareInput,
                    onValueChange = { shareInput = it },
                    label = "粘贴歌曲/歌单/B站视频/小红书分享口令或短链",
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VinylWriteStyle.entries.forEach { st ->
                        ZeroSelectableChip(
                            label = st.name,
                            selected = vinylStyle == st,
                            onClick = { vinylStyle = st }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = "制作音乐唱片",
                        variant = ButtonVariant.Primary,
                        onClick = { viewModel.parseAndPrepareMusicVinyl(shareInput, vinylStyle) },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "App 口令直达",
                        onClick = { viewModel.parseAndPrepareAppScheme(shareInput, includeAar = true) },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "展开短链",
                        onClick = { viewModel.expandShortUrlAndPrepareScheme(shareInput, includeAar = true) }
                    )
                }
                uiState.latestParsedScheme?.let { parsed ->
                    CopyableParamRow(
                        label = "已匹配规则：${parsed.matchedRule.platformName}",
                        value = "${parsed.generatedSchemeUri} (${parsed.matchedRule.packageName})"
                    )
                }
            }
        }

        item {
            ExpandableMakerCard(
                title = "NFC 临时停车一碰拨号挪车牌",
                subtitle = "路人手机碰一碰直接唤起拨号界面，同时生成高清扫码二维码双保险",
                icon = Icons.Outlined.DirectionsCar,
                expanded = expandedToolPanel == "PARKING",
                onToggle = { expandedToolPanel = if (expandedToolPanel == "PARKING") null else "PARKING" }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(plateNumber, { plateNumber = it }, label = "车牌号", singleLine = true, modifier = Modifier.weight(1f))
                    TextField(ownerPhone, { ownerPhone = it }, label = "车主/虚拟隐私号", singleLine = true, modifier = Modifier.weight(1f))
                }
                TextButton(
                    text = "生成挪车贴载荷与二维码",
                    variant = ButtonVariant.Primary,
                    onClick = {
                        viewModel.prepareParkingMoveCard(
                            ParkingMoveCardConfig(plateNumber = plateNumber, ownerPhoneOrVirtual = ownerPhone)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            ExpandableMakerCard(
                title = "小米妙享碰一碰 / 华为鸿蒙 OneHop 投屏贴",
                subtitle = "适用于小米电视/音箱/SU7 与华为笔记本多屏协同",
                icon = Icons.Outlined.DevicesOther,
                expanded = expandedToolPanel == "XIAOMI_HUAWEI",
                onToggle = { expandedToolPanel = if (expandedToolPanel == "XIAOMI_HUAWEI") null else "XIAOMI_HUAWEI" }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZeroSelectableChip(label = "小米妙享 MiConnect", selected = !isHuaweiMode, onClick = { isHuaweiMode = false })
                    ZeroSelectableChip(label = "华为鸿蒙 OneHop", selected = isHuaweiMode, onClick = { isHuaweiMode = true })
                }
                if (!isHuaweiMode) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        XiaomiDeviceType.entries.forEach { dt ->
                            ZeroSelectableChip(
                                label = dt.labelZh,
                                selected = xmDeviceType == dt,
                                onClick = { xmDeviceType = dt }
                            )
                        }
                    }
                    TextField(xmDeviceName, { xmDeviceName = it }, label = "设备名称", singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                TextField(xmBtMac, { xmBtMac = it }, label = "设备蓝牙 MAC 地址 (AA:BB:CC:11:22:33)", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(
                    text = if (isHuaweiMode) "生成华为一碰连记录" else "生成小米碰一碰记录",
                    variant = ButtonVariant.Primary,
                    onClick = {
                        if (isHuaweiMode) {
                            viewModel.prepareHuaweiOneHopWrite(xmBtMac)
                        } else {
                            viewModel.prepareXiaomiTapWrite(
                                XiaomiTapConfig(deviceName = xmDeviceName, deviceType = xmDeviceType, bluetoothMac = xmBtMac)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            ExpandableMakerCard(
                title = "AES-256 离线私密胶囊",
                subtitle = "加密应急备忘文字写入贴纸，仅凭您设定的口令在本工具内解密",
                icon = Icons.Outlined.EnhancedEncryption,
                expanded = expandedToolPanel == "CAPSULE",
                onToggle = { expandedToolPanel = if (expandedToolPanel == "CAPSULE") null else "CAPSULE" }
            ) {
                TextField(capsuleHint, { capsuleHint = it }, label = "公开提示语（不含机密）", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextField(capsulePlain, { capsulePlain = it }, label = "加密私密正文", maxLines = 3, modifier = Modifier.fillMaxWidth())
                TextField(capsulePwd, { capsulePwd = it }, label = "解密口令（至少 4 位）", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(
                    text = "加密封装并准备写卡",
                    variant = ButtonVariant.Primary,
                    onClick = { viewModel.prepareEncryptedSecretCapsuleWrite(capsulePlain, capsulePwd, capsuleHint) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onOpenSubTool(SubToolRoute.AUTOMATION_WORKFLOW) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.Bolt, contentDescription = null, tint = colors.accent)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("本机专属自动化工作流（如夜间回家静音+Webhook）", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                        Text(
                            text = "注：写入 nfctoolbox://task 协议，需手机装有本软件，现已支持桌面解锁状态下直接贴卡自动执行",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.contentMuted)
                }
            }
        }
    }

    if (showScenePrincipleDialog) {
        ManagedDialog(
            onDismiss = { showScenePrincipleDialog = false },
            title = "为什么有的「回家」场景卡之前刷了没反应？"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "1. Android 原生安全沙箱机制：\nNFC 贴纸本身只是被动存储几十字节数据的芯片，不能直接越权修改手机系统音量、静音或手电筒，系统只会根据卡内 NDEF 协议派发 Intent。",
                    style = ZeroTheme.typography.caption
                )
                Text(
                    "2. 旧版「回家晚间联动」的调度缺口（已彻底修复）：\n多步骤场景写入的是自定义协议 nfctoolbox://task/{id}。现已补全桌面 NDEF_DISCOVERED 直刷唤醒与前台即刷即执行！",
                    style = ZeroTheme.typography.caption
                )
                Text(
                    "3. 制作建议：\n• 想让家人/访客免装 App 一碰就有效：请使用「Wi-Fi 一碰连」、「一键当前定位/地图导航贴」或「支付宝/微信一碰预设」。\n• 想给自己手机刷卡联动调音量/播报/智能家居 Webhook：请进入底部「本机专属自动化工作流」保存并写入。",
                    style = ZeroTheme.typography.caption,
                    fontWeight = FontWeight.Medium
                )
                TextButton(
                    text = "明白了",
                    variant = ButtonVariant.Primary,
                    onClick = { close { showScenePrincipleDialog = false } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun HeroWorkbenchCard(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    badge: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentPrimary: Boolean,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    Card(
        modifier = modifier,
        onClick = onClick
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (accentPrimary) colors.accentContainer else colors.outline.copy(alpha = 0.22f))
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (accentPrimary) colors.onAccentContainer else colors.accent,
                        modifier = Modifier.padding(8.dp).size(20.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                StatusPillBadge(text = badge, active = true)
            }
            Text(
                text = title,
                style = ZeroTheme.typography.title,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = ZeroTheme.typography.caption,
                color = colors.contentMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExpandableMakerCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = ZeroTheme.colors
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Text(subtitle, style = ZeroTheme.typography.caption, color = colors.contentMuted)
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colors.contentMuted
                )
            }
            if (expanded) {
                HorizontalDivider()
                content()
            }
        }
    }
}

@Composable
private fun StandardNdefComposerSubScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    var recordTypeIdx by remember { mutableIntStateOf(0) }
    val recordTypeNames = listOf(
        "纯文本", "网址 URL", "Wi-Fi 一碰连", "电子名片 vCard",
        "打开应用 AAR", "拨号电话", "发送短信", "地理位置/导航", "蓝牙快速配对"
    )

    var f1 by remember { mutableStateOf("") }
    var f2 by remember { mutableStateOf("") }
    var f3 by remember { mutableStateOf("") }
    var f4 by remember { mutableStateOf("") }
    var locationUseGeoStandard by remember { mutableStateOf(true) }
    var draftRecords by remember { mutableStateOf(uiState.pendingWriteRecords) }
    var templateSaveName by remember { mutableStateOf("") }
    var composerAutoWriteOnFetch by remember { mutableStateOf(false) }

    val composerLocPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            viewModel.fetchCurrentDeviceLocation(
                context = context,
                autoPrepareTagMode = if (composerAutoWriteOnFetch) {
                    if (locationUseGeoStandard) NfcToolboxViewModel.CurrentLocationWriteKind.STANDARD_GEO_POINT
                    else NfcToolboxViewModel.CurrentLocationWriteKind.MAP_NAVIGATION_DEST
                } else null,
                customPlaceLabel = f1
            ) { snap ->
                f2 = snap.formattedLat
                f3 = snap.formattedLon
                if (f1.isBlank()) f1 = snap.resolvedPlaceLabel.ifBlank { "当前位置" }
            }
        } else {
            Toast.makeText(context, "请先开启位置权限后再一键获取当前坐标", Toast.LENGTH_SHORT).show()
        }
    }

    val triggerComposerLocation: (Boolean) -> Unit = { directWrite ->
        composerAutoWriteOnFetch = directWrite
        if (DeviceLocationFetcher.hasLocationPermission(context)) {
            viewModel.fetchCurrentDeviceLocation(
                context = context,
                autoPrepareTagMode = if (directWrite) {
                    if (locationUseGeoStandard) NfcToolboxViewModel.CurrentLocationWriteKind.STANDARD_GEO_POINT
                    else NfcToolboxViewModel.CurrentLocationWriteKind.MAP_NAVIGATION_DEST
                } else null,
                customPlaceLabel = f1
            ) { snap ->
                f2 = snap.formattedLat
                f3 = snap.formattedLon
                if (f1.isBlank()) f1 = snap.resolvedPlaceLabel.ifBlank { "当前位置" }
            }
        } else {
            composerLocPermLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "B1 ~ B19 标准 NDEF 多记录自由编排器",
                        subtitle = "支持单张卡片叠加多条记录，贴卡前实时精算各型号芯片剩余字节",
                        icon = Icons.Outlined.PostAdd
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        recordTypeNames.forEachIndexed { idx, name ->
                            ZeroSelectableChip(
                                label = name,
                                selected = recordTypeIdx == idx,
                                onClick = {
                                    recordTypeIdx = idx
                                    f1 = ""; f2 = ""; f3 = ""; f4 = ""
                                }
                            )
                        }
                    }

                    when (recordTypeIdx) {
                        0 -> {
                            TextField(f1, { f1 = it }, label = "文本内容 (UTF-8)", modifier = Modifier.fillMaxWidth())
                        }
                        1 -> {
                            TextField(f1, { f1 = it }, label = "完整 URL (如 https://...)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        2 -> {
                            TextField(f1, { f1 = it }, label = "Wi-Fi 名称 (SSID)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "Wi-Fi 密码 (WPA2/AES)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        3 -> {
                            TextField(f1, { f1 = it }, label = "姓名", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "手机号", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f3, { f3 = it }, label = "公司/组织 (选填)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f4, { f4 = it }, label = "职位/邮箱 (选填)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        4 -> {
                            TextField(f1, { f1 = it }, label = "Android 应用包名 (如 com.tencent.tmgp.sgame)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "自定义 DeepLink Scheme (选填)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        5 -> {
                            TextField(f1, { f1 = it }, label = "电话号码", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        6 -> {
                            TextField(f1, { f1 = it }, label = "收信人手机号", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "短信预设正文", modifier = Modifier.fillMaxWidth())
                        }
                        7 -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZeroSelectableChip(
                                    label = "标准 geo: 坐标点",
                                    selected = locationUseGeoStandard,
                                    onClick = { locationUseGeoStandard = true }
                                )
                                ZeroSelectableChip(
                                    label = "高德地图路线导航",
                                    selected = !locationUseGeoStandard,
                                    onClick = { locationUseGeoStandard = false }
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { triggerComposerLocation(false) },
                                    enabled = !uiState.locationFetching,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (uiState.locationFetching) {
                                        LoadingIndicator(size = 15.dp, strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text("一键填入当前定位")
                                }
                                Button(
                                    onClick = { triggerComposerLocation(true) },
                                    enabled = !uiState.locationFetching,
                                    variant = ButtonVariant.Primary,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("定位并直接写卡")
                                }
                            }
                            TextField(f1, { f1 = it }, label = "位置备注 / 目的地名称 (如 上海虹桥站)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextField(f2, { f2 = it }, label = "纬度 (如 31.194)", singleLine = true, modifier = Modifier.weight(1f))
                                TextField(f3, { f3 = it }, label = "经度 (如 121.320)", singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                        8 -> {
                            TextField(f1, { f1 = it }, label = "蓝牙 MAC 地址 (AA:BB:CC:11:22:33)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "蓝牙设备名称", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val built: NdefRecordModel? = when (recordTypeIdx) {
                                    0 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.PlainText(it) }
                                    1 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.Url(it.trim()) }
                                    2 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.WifiNetwork(it.trim(), f2) }
                                    3 -> f1.takeIf { it.isNotBlank() }?.let {
                                        NdefRecordModel.ContactVCard(fullName = it, phone = f2, organization = f3, title = f4, isBusinessCard = true)
                                    }
                                    4 -> f1.takeIf { it.isNotBlank() }?.let {
                                        NdefRecordModel.AppLaunch(it.trim(), f2.trim().ifBlank { null }, true)
                                    }
                                    5 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.PhoneCall(it.trim()) }
                                    6 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.Sms(it.trim(), f2) }
                                    7 -> {
                                        val lat = f2.toDoubleOrNull() ?: 31.2304
                                        val lon = f3.toDoubleOrNull() ?: 121.4737
                                        if (locationUseGeoStandard) {
                                            NdefRecordModel.GeoLocation(lat, lon, f1.trim())
                                        } else {
                                            NdefRecordModel.MapNavigation(f1.ifBlank { "导航目的地" }, lat, lon, MapVendor.AMAP)
                                        }
                                    }
                                    8 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.BluetoothPairing(it.trim(), f2.trim()) }
                                    else -> null
                                }
                                if (built != null) {
                                    draftRecords = draftRecords + built
                                    viewModel.prepareWriteRecords(draftRecords)
                                }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("追加至待写队列")
                        }
                        if (draftRecords.isNotEmpty()) {
                            TextButton(
                                text = "清空",
                                onClick = {
                                    draftRecords = emptyList()
                                    viewModel.prepareWriteRecords(emptyList(), alsoGenerateQrBackup = false)
                                }
                            )
                        }
                    }
                }
            }
        }

        if (draftRecords.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(title = "当前组合记录顺序 (${draftRecords.size} 条)", icon = Icons.Outlined.FormatListNumbered)
                        draftRecords.forEachIndexed { idx, rec ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "#${idx + 1} [${rec.categoryTitleZh}] ${rec.summaryZh}",
                                    style = ZeroTheme.typography.caption,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(
                                    onClick = {
                                        draftRecords = draftRecords.filterIndexed { i, _ -> i != idx }
                                        viewModel.prepareWriteRecords(draftRecords)
                                    },
                                    minHeight = 28.dp,
                                    minWidth = 28.dp
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "移除", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextField(
                                value = templateSaveName,
                                onValueChange = { templateSaveName = it },
                                label = "存为常用模板名",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "保存模板",
                                onClick = {
                                    if (templateSaveName.isNotBlank()) {
                                        viewModel.saveWriteTemplate(templateSaveName.trim(), "自定义组合", draftRecords, pinned = true)
                                        templateSaveName = ""
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        uiState.pendingWriteBudget?.let { budget ->
            if (budget.recordCount > 0) {
                item { ChipCapacityBudgetCard(budget) }
            }
        }

        val firstRecord = uiState.pendingWriteRecords.firstOrNull()
        if (firstRecord != null) {
            item {
                QrPreviewCard(
                    payloadContent = QrBarcodeGenerator.ndefModelToQrPayload(firstRecord),
                    titleZh = "配套扫码备份二维码预览",
                    showBarcodeAlso = false
                )
            }
        }
    }
}

@Composable
private fun TagMaintenanceAndBatchSubScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    templates: List<cn.nfctoolbox.data.WriteTemplateEntity>,
    batchState: cn.nfctoolbox.domain.BatchWriteSessionState
) {
    val colors = ZeroTheme.colors
    var mirrorUrl by remember { mutableStateOf(uiState.pendingAsciiMirrorReq.baseUrlWithQueryKey) }
    var ntagPwd4Hex by remember { mutableStateOf("") }
    var ntagPack2Hex by remember { mutableStateOf("0000") }
    var batchTargetCount by remember { mutableStateOf("10") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "流水线批量连续写卡器（按 UID 自动防重刷）",
                        subtitle = batchState.lastMessageZh,
                        icon = Icons.Outlined.DynamicFeed
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = batchTargetCount,
                            onValueChange = { batchTargetCount = it },
                            label = "目标张数 (0=不限)",
                            singleLine = true,
                            modifier = Modifier.width(150.dp)
                        )
                        if (!batchState.active) {
                            TextButton(
                                text = "启动批量流水线",
                                variant = ButtonVariant.Primary,
                                onClick = {
                                    val cnt = batchTargetCount.toIntOrNull() ?: 0
                                    viewModel.startBatchWrite(uiState.pendingWriteRecords, cnt, skipDuplicateUid = true)
                                },
                                enabled = uiState.pendingWriteRecords.isNotEmpty()
                            )
                        } else {
                            TextButton(
                                text = "停止批量 (${batchState.successCount}成 / ${batchState.failureCount}败)",
                                onClick = { viewModel.stopBatchWrite() }
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "芯片级维护与防伪操作 (NTAG213/215/216 & 通用格式化)",
                        icon = Icons.Outlined.Build
                    )
                    SwitchPreference(
                        title = "每次写卡后强制执行字节级回读一致性校验",
                        checked = uiState.verifyAfterWrite,
                        onCheckedChange = { viewModel.setVerifyAfterWrite(it) },
                        insideMargin = PaddingValues(vertical = 4.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = "NDEF 初始化",
                            onClick = { viewModel.switchMode(ActiveTagMode.FORMAT_BLANK_NDEF) },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "清空标签数据",
                            onClick = { viewModel.switchMode(ActiveTagMode.ERASE_TAG_DATA) },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "永久锁只读",
                            onClick = { viewModel.switchMode(ActiveTagMode.LOCK_READ_ONLY) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider()
                    Text("NTAG21x 硬件 UID+计数器动态防伪镜像 (ASCII Mirror)", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = mirrorUrl,
                            onValueChange = { mirrorUrl = it },
                            label = "基底验证 URL",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "贴卡烧录",
                            variant = ButtonVariant.Primary,
                            onClick = { viewModel.prepareAsciiMirrorUrlWrite(mirrorUrl) }
                        )
                    }

                    HorizontalDivider()
                    Text("NTAG21x 4 字节密码保护 (PWD / PACK，0 内置默认密码)", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = ntagPwd4Hex,
                            onValueChange = { ntagPwd4Hex = it },
                            label = "4字节密码 (8位Hex)",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextField(
                            value = ntagPack2Hex,
                            onValueChange = { ntagPack2Hex = it },
                            label = "PACK(4位Hex)",
                            singleLine = true,
                            modifier = Modifier.width(120.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = "设置写保护密码",
                            variant = ButtonVariant.Primary,
                            onClick = {
                                viewModel.configurePendingNtagPassword(
                                    PendingNtagPasswordRequest(password4Hex = ntagPwd4Hex, pack2Hex = ntagPack2Hex),
                                    clearPasswordMode = false
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "验证并解除密码",
                            onClick = {
                                viewModel.configurePendingNtagPassword(
                                    PendingNtagPasswordRequest(password4Hex = ntagPwd4Hex, pack2Hex = ntagPack2Hex),
                                    clearPasswordMode = true
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(title = "已保存写卡模板库 (${templates.size})", icon = Icons.Outlined.Bookmarks)
        }
        items(templates, key = { it.id }) { tpl ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tpl.name, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                        Text(tpl.categoryZh, style = ZeroTheme.typography.caption, color = colors.accent)
                    }
                    TextButton(
                        text = "装载待写",
                        variant = ButtonVariant.Primary,
                        minHeight = 32.dp,
                        onClick = { viewModel.applyTemplateToWriteQueue(tpl) }
                    )
                    IconButton(onClick = { viewModel.deleteWriteTemplate(tpl.id) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除")
                    }
                }
            }
        }
    }
}
