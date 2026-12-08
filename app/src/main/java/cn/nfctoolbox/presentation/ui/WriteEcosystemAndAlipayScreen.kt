package cn.nfctoolbox.presentation.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import cn.nfctoolbox.domain.AlipayTagLockPolicy
import cn.nfctoolbox.domain.AlipayTouchAndRingEngine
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
import com.zeroui.kit.components.Card as ZeroCard
import com.zeroui.kit.components.SegmentedTabs

/**
 * 支付宝「碰一碰 / 小蓝环收款贴」专属制作页：
 * 1) 【v1.1 新增】相机直接扫码收钱码（离线本地解码，一步生成双步待写载荷）
 * 2) 相册选收钱码图片识别 / 粘贴链接提取纯码值 fkx...
 * 3) NFC 读取实体蓝环提取商家专属 noT% 参数并无缝替换收款码
 * 4) 严格锁定双步骤顺序（① 完整 ulink URL -> ② 打开应用 com.eg.android.AlipayGphone）
 */
@Composable
fun AlipayBlueRingScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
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

    // 1. 相机实时扫码收钱码并直接生成待写 NFC 载荷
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

    // 2. 选择相册收款码二维码图片离线解码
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
        // 顶部蓝环拟物横幅
        item {
            SkeuomorphicNfcCard(
                title = "支付宝碰一碰 · 小蓝环收款贴引擎",
                uidFormatted = uiState.latestAlipayRingBuild?.extractedCodeToken?.ifBlank { "等待扫码或选图导入收钱码..." } ?: "等待扫码或选图导入收钱码...",
                categoryCode = "ALIPAY_TOUCH",
                subtitle = "模板来源：${uiState.alipayBlueRingTemplate.sourceDescriptionZh}\n双步保序锁定：① render.alipay.com 链接 -> ② ${AlipayTouchAndRingEngine.ALIPAY_PACKAGE}",
                extraBadgeRight = if (uiState.activeMode == ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG) "贴卡即写!" else "离线本地处理"
            )
        }

        // 步骤 1：相机直接扫收钱码 / 选相册图 / NFC 读取实体蓝环
        item {
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "第 1 步：扫码或选图提取收钱码（自动生成待写标签）",
                        subtitle = "全程本地离线解析，不经过任何第三方服务器",
                        icon = Icons.Outlined.QrCodeScanner
                    )

                    // 主按钮：直接调用相机扫实体/屏幕收钱码一步到位！
                    Button(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                launchCameraQrScan()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("相机直接扫「收钱码」一键生成标签", fontWeight = FontWeight.Bold)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { pickImageLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("相册选收钱码")
                        }
                        FilledTonalButton(
                            onClick = { viewModel.startReadPhysicalBlueRingMode() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("贴实体蓝环取参")
                        }
                    }

                    OutlinedTextField(
                        value = rawQrInput,
                        onValueChange = { rawQrInput = it },
                        label = { Text("或粘贴支付宝收钱码链接 / fkx... 纯码值") },
                        placeholder = { Text("https://qr.alipay.com/fkx14683e6wzxxymurum0eb") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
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
                        OutlinedButton(onClick = { showCustomTemplatePanel = !showCustomTemplatePanel }) {
                            Text(if (showCustomTemplatePanel) "收起商家参数" else "商家蓝环参数")
                        }
                    }

                    if (showCustomTemplatePanel) {
                        HorizontalDivider()
                        Text(
                            "商家高级配置（无实体蓝环保持默认即可；若有实体蓝环，点击上方「贴实体蓝环取参」即可自动填入商家参数）：",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = customPrefix,
                            onValueChange = { customPrefix = it },
                            label = { Text("蓝环基底前缀模板 (支持 {CODE} 占位符)") },
                            maxLines = 3,
                            textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = merchantParam,
                            onValueChange = { merchantParam = it },
                            label = { Text("商家附加参数（如 noT=...）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = {
                                viewModel.updateAlipayBlueRingTemplate(
                                    prefixTemplateUrl = customPrefix,
                                    blueRingMerchantParam = merchantParam
                                )
                            }) {
                                Text("应用商家模板")
                            }
                            TextButton(onClick = {
                                viewModel.resetAlipayBlueRingTemplateToDefault()
                                customPrefix = AlipayTouchAndRingEngine.DEFAULT_BLUE_RING_URL_PREFIX
                                merchantParam = ""
                            }) {
                                Text("恢复默认无蓝环模板")
                            }
                        }
                    }
                }
            }
        }

        // 步骤 2 & 3：四项参数核对 + 严格两步写入顺序展示 + 锁卡策略 + 本机自刷测试
        uiState.latestAlipayRingBuild?.let { buildRes ->
            item {
                ZeroCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "第 2 步：已生成双步标签载荷（直接贴空白卡即可写入！）",
                            subtitle = "总占用 ${buildRes.totalType2Bytes} 字节 · NTAG215=${if (buildRes.fitsNtag215) "完美支持✓" else "超限"} · NTAG213=${if (buildRes.fitsNtag213) "可装入✓" else "推荐 NTAG215/M1"}",
                            icon = Icons.AutoMirrored.Outlined.FactCheck
                        )
                        CopyableParamRow("① 提取纯收款码参数 (Code Token)", buildRes.extractedCodeToken)
                        CopyableParamRow("② 归一化短收款码链接", buildRes.extractedQrUrl)
                        CopyableParamRow("③ 第 1 步写入完整跳转 URL (Record #0, MB=1)", buildRes.generatedOuterUrlOrScheme)
                        CopyableParamRow("④ 第 2 步写入目标应用包名 AAR (Record #1, ME=1)", buildRes.targetAppPackage)

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "严格双步骤写入顺序守卫（已进入贴卡即写就绪态）",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "Step 1 [Record 0] -> URI: https://render.alipay.com/p/s/ulink/sn?...\n" +
                                        "Step 2 [Record 1] -> AAR: com.eg.android.AlipayGphone\n" +
                                        "写后自动执行字节级回读比对，防顺序颠倒与截断！",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        // 防篡改写保护策略选择
                        Text("可选写后防篡改策略：", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        AlipayTagLockPolicy.entries.forEach { policy ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                RadioButton(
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
                                Text(policy.labelZh, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (lockPolicy == AlipayTagLockPolicy.PASSWORD_WRITE_LOCK) {
                            OutlinedTextField(
                                value = pwd4Hex,
                                onValueChange = {
                                    pwd4Hex = it
                                    viewModel.buildAlipayRingFromInput(
                                        rawQrUrlOrCode = buildRes.rawQrInput,
                                        lockPolicy = lockPolicy,
                                        password4Hex = it
                                    )
                                },
                                label = { Text("自定义 8 位十六进制保护密码（0 内置默认密码）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.switchMode(ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("立即贴空白卡烧录")
                            }
                            FilledTonalButton(
                                onClick = { viewModel.executeSelfTapOnThisPhone(context, buildRes.records) }
                            ) {
                                Text("本机自刷实测")
                            }
                        }
                    }
                }
            }
        }

        // 历史拼接记录
        if (uiState.alipayRingHistory.isNotEmpty()) {
            item {
                ZeroCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "近期收款码记录 (${uiState.alipayRingHistory.size})",
                            icon = Icons.Outlined.History,
                            trailing = {
                                TextButton(onClick = { viewModel.clearAlipayRingHistory() }) { Text("清空") }
                            }
                        )
                        uiState.alipayRingHistory.take(8).forEach { hist ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "参数: ${hist.extractedCodeToken}",
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = hist.generatedFullUrl,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(onClick = {
                                        rawQrInput = hist.rawQrInput
                                        viewModel.buildAlipayRingFromInput(hist.rawQrInput)
                                    }) {
                                        Text("重用")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 全面重新排版的「生态写卡」主页面：
 * 清晰划分【通用免装 App 标准标签（任何手机刷卡都有反应）】与【本机专属自动化快捷贴（仅装了本软件生效）】，
 * 解决此前页面冗长杂乱及“为什么刷「回家」等自定义场景贴没反应”的痛点。
 */
@Composable
fun WriteEcosystemScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    val context = LocalContext.current
    val templates by viewModel.templates.collectAsState()
    val batchState by viewModel.batchState.collectAsState()

    var subTab by remember { mutableIntStateOf(0) } // 0=高频场景与生态, 1=自由NDEF组合, 2=芯片维护·批量·模板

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

        // 待写队列置顶浮条（有待写记录时一目了然）
        if (uiState.pendingWriteRecords.isNotEmpty()) {
            ZeroCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.PlaylistAddCheck,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "待写就绪 · 请贴空白 NFC 卡 (${uiState.pendingWriteRecords.size} 条 / ${uiState.pendingWriteBudget?.type2TlvTotalBytes ?: 0}B)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = uiState.pendingWriteRecords.joinToString(" + ") { it.categoryTitleZh },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = { viewModel.executeSelfTapOnThisPhone(context, uiState.pendingWriteRecords) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text("本机自刷", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { viewModel.shareRecordsViaPhoneHce(uiState.pendingWriteRecords) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text("HCE发卡", fontSize = 11.sp)
                    }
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
    // 折叠面板控制，让首屏干净整洁、层次分明
    var expandedToolPanel by remember { mutableStateOf<String?>(null) }
    var showScenePrincipleDialog by remember { mutableStateOf(false) }

    var shareInput by remember { mutableStateOf("") }
    var vinylStyle by remember { mutableStateOf(VinylWriteStyle.SCHEME_PLUS_AAR) }

    var homeName by remember { mutableStateOf("家") }
    var homeLat by remember { mutableStateOf("31.2304") }
    var homeLon by remember { mutableStateOf("121.4737") }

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
        // 1. 两大最常用旗舰工作台（双大卡并排，层级清晰）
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

        // 2. 场景标签兼容性说明卡（直观解答为什么部分「回家」类场景贴以前刷卡无反应）
        item {
            ZeroCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showScenePrincipleDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "贴卡必读：为什么有的「回家」场景卡手机刷了没反应？",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "• 标准协议卡（Wi-Fi / 支付宝 / 应用直达 / 地图导航 / 拨号）：任何安卓手机解锁一碰即触发，无需安装本软件。\n" +
                                "• 多动作场景卡（如改静音+开手电+语音播报）：Android 系统出于安全禁止标签直接改系统开关，仅装了本软件的手机刷卡可自动执行（v1.1 已补齐桌面直刷自动唤醒）。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // 3. 国内高频生活「一碰即开」分类预设（按出行支付 / 影音娱乐 / 效率生活清晰分组）
        item {
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            FilterChip(
                                selected = selectedPresetCat == cat,
                                onClick = { selectedPresetCat = cat },
                                label = { Text(cat, fontSize = 12.sp) }
                            )
                        }
                    }
                    val currentList = presetsByCategory[selectedPresetCat].orEmpty()
                    currentList.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { preset ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { viewModel.prepareChinaLifestylePreset(preset) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(preset.titleZh, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(preset.descriptionZh, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

        // 4. 按需展开的专项制作器列表（收起冗余表单，点哪个展开哪个，排版清爽）
        item {
            Text(
                text = "专项创意标签工坊（点击展开所需工具）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        // 4A. 一键导航回家 / 目的地贴纸（真正通用的“回家”标签！）
        item {
            ExpandableMakerCard(
                title = "一键地图导航「回家」车载贴",
                subtitle = "通用标准高德 URI，上车碰一碰直接规划回家路线（任何装有高德地图的手机均有效）",
                icon = Icons.Outlined.Place,
                expanded = expandedToolPanel == "NAV_HOME",
                onToggle = { expandedToolPanel = if (expandedToolPanel == "NAV_HOME") null else "NAV_HOME" }
            ) {
                OutlinedTextField(homeName, { homeName = it }, label = { Text("目的地名称（如：温暖的家 / 公司）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(homeLat, { homeLat = it }, label = { Text("纬度 Latitude") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(homeLon, { homeLon = it }, label = { Text("经度 Longitude") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Button(
                    onClick = {
                        val lat = homeLat.toDoubleOrNull() ?: 31.2304
                        val lon = homeLon.toDoubleOrNull() ?: 121.4737
                        viewModel.prepareWriteRecords(
                            listOf(
                                NdefRecordModel.MapNavigation(homeName.ifBlank { "家" }, lat, lon, MapVendor.AMAP),
                                NdefRecordModel.AppLaunch("com.autonavi.minimap", includeAar = true)
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("生成一键导航「$homeName」标签")
                }
            }
        }

        // 4B. 音乐黑胶唱片墙 & 36+ App 口令直达
        item {
            ExpandableMakerCard(
                title = "音乐黑胶唱片墙 & 36+ App 分享链接转直达",
                subtitle = "粘贴网易云/QQ音乐/汽水音乐/B站/小红书分享链接，自动转换为一碰即播标签",
                icon = Icons.Outlined.Album,
                expanded = expandedToolPanel == "MUSIC_SCHEME",
                onToggle = { expandedToolPanel = if (expandedToolPanel == "MUSIC_SCHEME") null else "MUSIC_SCHEME" }
            ) {
                OutlinedTextField(
                    value = shareInput,
                    onValueChange = { shareInput = it },
                    label = { Text("粘贴歌曲/歌单/B站视频/小红书分享口令或短链") },
                    placeholder = { Text("https://music.163.com/song?id=186016") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VinylWriteStyle.entries.forEach { st ->
                        FilterChip(
                            selected = vinylStyle == st,
                            onClick = { vinylStyle = st },
                            label = { Text(st.name, fontSize = 11.sp) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.parseAndPrepareMusicVinyl(shareInput, vinylStyle) },
                        modifier = Modifier.weight(1f)
                    ) { Text("制作音乐唱片") }
                    FilledTonalButton(
                        onClick = { viewModel.parseAndPrepareAppScheme(shareInput, includeAar = true) },
                        modifier = Modifier.weight(1f)
                    ) { Text("App 口令直达") }
                    OutlinedButton(
                        onClick = { viewModel.expandShortUrlAndPrepareScheme(shareInput, includeAar = true) }
                    ) { Text("展开短链") }
                }
                uiState.latestParsedScheme?.let { parsed ->
                    CopyableParamRow(
                        label = "已匹配规则：${parsed.matchedRule.platformName}",
                        value = "${parsed.generatedSchemeUri} (${parsed.matchedRule.packageName})"
                    )
                }
            }
        }

        // 4C. NFC 临时停车挪车牌
        item {
            ExpandableMakerCard(
                title = "NFC 临时停车一碰拨号挪车牌",
                subtitle = "路人手机碰一碰直接唤起拨号界面，同时生成高清扫码二维码双保险",
                icon = Icons.Outlined.DirectionsCar,
                expanded = expandedToolPanel == "PARKING",
                onToggle = { expandedToolPanel = if (expandedToolPanel == "PARKING") null else "PARKING" }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(plateNumber, { plateNumber = it }, label = { Text("车牌号") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(ownerPhone, { ownerPhone = it }, label = { Text("车主/虚拟隐私号") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Button(
                    onClick = {
                        viewModel.prepareParkingMoveCard(
                            ParkingMoveCardConfig(plateNumber = plateNumber, ownerPhoneOrVirtual = ownerPhone)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("生成挪车贴载荷与二维码")
                }
            }
        }

        // 4D. 小米妙享碰一碰 / 华为鸿蒙 OneHop
        item {
            ExpandableMakerCard(
                title = "小米妙享碰一碰 / 华为鸿蒙 OneHop 投屏贴",
                subtitle = "适用于小米电视/音箱/SU7 与华为笔记本多屏协同",
                icon = Icons.Outlined.DevicesOther,
                expanded = expandedToolPanel == "XIAOMI_HUAWEI",
                onToggle = { expandedToolPanel = if (expandedToolPanel == "XIAOMI_HUAWEI") null else "XIAOMI_HUAWEI" }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isHuaweiMode, onClick = { isHuaweiMode = false }, label = { Text("小米妙享 MiConnect") })
                    FilterChip(selected = isHuaweiMode, onClick = { isHuaweiMode = true }, label = { Text("华为鸿蒙 OneHop") })
                }
                if (!isHuaweiMode) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        XiaomiDeviceType.entries.forEach { dt ->
                            FilterChip(
                                selected = xmDeviceType == dt,
                                onClick = { xmDeviceType = dt },
                                label = { Text(dt.labelZh, fontSize = 11.sp) }
                            )
                        }
                    }
                    OutlinedTextField(xmDeviceName, { xmDeviceName = it }, label = { Text("设备名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(xmBtMac, { xmBtMac = it }, label = { Text("设备蓝牙 MAC 地址 (AA:BB:CC:11:22:33)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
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
                ) {
                    Text(if (isHuaweiMode) "生成华为一碰连记录" else "生成小米碰一碰记录")
                }
            }
        }

        // 4E. AES-256-GCM 私密胶囊 & 本机多条件自动化工作流
        item {
            ExpandableMakerCard(
                title = "AES-256 离线私密胶囊",
                subtitle = "加密应急备忘文字写入贴纸，仅凭您设定的口令在本工具内解密",
                icon = Icons.Outlined.EnhancedEncryption,
                expanded = expandedToolPanel == "CAPSULE",
                onToggle = { expandedToolPanel = if (expandedToolPanel == "CAPSULE") null else "CAPSULE" }
            ) {
                OutlinedTextField(capsuleHint, { capsuleHint = it }, label = { Text("公开提示语（不含机密）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(capsulePlain, { capsulePlain = it }, label = { Text("加密私密正文") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(capsulePwd, { capsulePwd = it }, label = { Text("解密口令（至少 4 位）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = { viewModel.prepareEncryptedSecretCapsuleWrite(capsulePlain, capsulePwd, capsuleHint) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("加密封装并准备写卡")
                }
            }
        }

        item {
            ZeroCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenSubTool(SubToolRoute.AUTOMATION_WORKFLOW) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("本机专属自动化工作流（如夜间回家静音+Webhook）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "注：写入 nfctoolbox://task 协议，需手机装有本软件，现已支持桌面解锁状态下直接贴卡自动执行",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null)
                }
            }
        }
    }

    if (showScenePrincipleDialog) {
        AlertDialog(
            onDismissRequest = { showScenePrincipleDialog = false },
            title = { Text("为什么有的「回家」场景卡之前刷了没反应？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "1. Android 原生安全沙箱机制：\nNFC 贴纸本身只是被动存储几十字节数据的芯片，不能直接越权修改手机系统音量、静音或手电筒，系统只会根据卡内 NDEF 协议派发 Intent。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "2. 旧版「回家晚间联动」的调度缺口（v1.1 已彻底修复）：\n多步骤场景写入的是自定义协议 nfctoolbox://task/{id}。旧版 Manifest 仅注册了浏览器 VIEW 而漏掉了 NDEF_DISCOVERED，导致在手机桌面直接贴卡时系统 NFC 服务不知该唤醒谁；且若未先点「保存工作流」入库就开始写卡，刷卡时也查不到动作步骤。v1.1 已补全桌面 NDEF_DISCOVERED 直刷唤醒与前台即刷即执行！",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "3. 制作建议：\n• 想让家人/访客免装 App 一碰就有效：请使用「Wi-Fi 一碰连」、「一键高德导航回家」或「支付宝/微信一碰预设」。\n• 想给自己手机刷卡联动调音量/播报/智能家居 Webhook：请进入底部「本机专属自动化工作流」保存并写入。",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showScenePrincipleDialog = false }) { Text("明白了") }
            }
        )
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
    ZeroCard(
        modifier = modifier.clickable { onClick() }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (accentPrimary) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(8.dp).size(20.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                StatusPillBadge(text = badge, active = true)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    ZeroCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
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
    var recordTypeIdx by remember { mutableIntStateOf(0) }
    val recordTypeNames = listOf(
        "纯文本", "网址 URL", "Wi-Fi 一碰连", "电子名片 vCard",
        "打开应用 AAR", "拨号电话", "发送短信", "高德/百度导航", "蓝牙快速配对"
    )

    var f1 by remember { mutableStateOf("") }
    var f2 by remember { mutableStateOf("") }
    var f3 by remember { mutableStateOf("") }
    var f4 by remember { mutableStateOf("") }
    var draftRecords by remember { mutableStateOf(uiState.pendingWriteRecords) }
    var templateSaveName by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            FilterChip(
                                selected = recordTypeIdx == idx,
                                onClick = {
                                    recordTypeIdx = idx
                                    f1 = ""; f2 = ""; f3 = ""; f4 = ""
                                },
                                label = { Text(name) }
                            )
                        }
                    }

                    when (recordTypeIdx) {
                        0 -> {
                            OutlinedTextField(f1, { f1 = it }, label = { Text("文本内容 (UTF-8)") }, modifier = Modifier.fillMaxWidth())
                        }
                        1 -> {
                            OutlinedTextField(f1, { f1 = it }, label = { Text("完整 URL (如 https://...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        2 -> {
                            OutlinedTextField(f1, { f1 = it }, label = { Text("Wi-Fi 名称 (SSID)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(f2, { f2 = it }, label = { Text("Wi-Fi 密码 (WPA2/AES)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        3 -> {
                            OutlinedTextField(f1, { f1 = it }, label = { Text("姓名") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(f2, { f2 = it }, label = { Text("手机号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(f3, { f3 = it }, label = { Text("公司/组织 (选填)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(f4, { f4 = it }, label = { Text("职位/邮箱 (选填)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        4 -> {
                            OutlinedTextField(f1, { f1 = it }, label = { Text("Android 应用包名 (如 com.tencent.tmgp.sgame)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(f2, { f2 = it }, label = { Text("自定义 DeepLink Scheme (选填)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        5 -> {
                            OutlinedTextField(f1, { f1 = it }, label = { Text("电话号码") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        6 -> {
                            OutlinedTextField(f1, { f1 = it }, label = { Text("收信人手机号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(f2, { f2 = it }, label = { Text("短信预设正文") }, modifier = Modifier.fillMaxWidth())
                        }
                        7 -> {
                            OutlinedTextField(f1, { f1 = it }, label = { Text("目的地名称 (如 上海虹桥站)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(f2, { f2 = it }, label = { Text("纬度 (如 31.194)") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(f3, { f3 = it }, label = { Text("经度 (如 121.320)") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                        8 -> {
                            OutlinedTextField(f1, { f1 = it }, label = { Text("蓝牙 MAC 地址 (AA:BB:CC:11:22:33)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(f2, { f2 = it }, label = { Text("蓝牙设备名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                                        f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.MapNavigation(it, lat, lon, MapVendor.AMAP) }
                                    }
                                    8 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.BluetoothPairing(it.trim(), f2.trim()) }
                                    else -> null
                                }
                                if (built != null) {
                                    draftRecords = draftRecords + built
                                    viewModel.prepareWriteRecords(draftRecords)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("追加至待写队列")
                        }
                        if (draftRecords.isNotEmpty()) {
                            OutlinedButton(onClick = {
                                draftRecords = emptyList()
                                viewModel.prepareWriteRecords(emptyList(), alsoGenerateQrBackup = false)
                            }) {
                                Text("清空")
                            }
                        }
                    }
                }
            }
        }

        if (draftRecords.isNotEmpty()) {
            item {
                ZeroCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(title = "当前组合记录顺序 (${draftRecords.size} 条)", icon = Icons.Outlined.FormatListNumbered)
                        draftRecords.forEachIndexed { idx, rec ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "#${idx + 1} [${rec.categoryTitleZh}] ${rec.summaryZh}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(
                                    onClick = {
                                        draftRecords = draftRecords.filterIndexed { i, _ -> i != idx }
                                        viewModel.prepareWriteRecords(draftRecords)
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "移除", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = templateSaveName,
                                onValueChange = { templateSaveName = it },
                                label = { Text("存为常用模板名") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(onClick = {
                                if (templateSaveName.isNotBlank()) {
                                    viewModel.saveWriteTemplate(templateSaveName.trim(), "自定义组合", draftRecords, pinned = true)
                                    templateSaveName = ""
                                }
                            }) { Text("保存模板") }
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
    var mirrorUrl by remember { mutableStateOf(uiState.pendingAsciiMirrorReq.baseUrlWithQueryKey) }
    var ntagPwd4Hex by remember { mutableStateOf("") }
    var ntagPack2Hex by remember { mutableStateOf("0000") }
    var batchTargetCount by remember { mutableStateOf("10") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. 流水线连续批量写卡器
        item {
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "流水线批量连续写卡器（按 UID 自动防重刷）",
                        subtitle = batchState.lastMessageZh,
                        icon = Icons.Outlined.DynamicFeed
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = batchTargetCount,
                            onValueChange = { batchTargetCount = it },
                            label = { Text("目标张数 (0=不限)") },
                            singleLine = true,
                            modifier = Modifier.width(140.dp)
                        )
                        if (!batchState.active) {
                            Button(
                                onClick = {
                                    val cnt = batchTargetCount.toIntOrNull() ?: 0
                                    viewModel.startBatchWrite(uiState.pendingWriteRecords, cnt, skipDuplicateUid = true)
                                },
                                enabled = uiState.pendingWriteRecords.isNotEmpty()
                            ) { Text("启动批量流水线") }
                        } else {
                            FilledTonalButton(onClick = { viewModel.stopBatchWrite() }) {
                                Text("停止批量 (${batchState.successCount}成 / ${batchState.failureCount}败)")
                            }
                        }
                    }
                }
            }
        }

        // 2. NTAG21x 硬件级操作
        item {
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "芯片级维护与防伪操作 (NTAG213/215/216 & 通用格式化)",
                        icon = Icons.Outlined.Build
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Switch(checked = uiState.verifyAfterWrite, onCheckedChange = { viewModel.setVerifyAfterWrite(it) })
                        Text("每次写卡后强制执行字节级回读一致性校验", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { viewModel.switchMode(ActiveTagMode.FORMAT_BLANK_NDEF) },
                            modifier = Modifier.weight(1f)
                        ) { Text("NDEF 初始化") }
                        FilledTonalButton(
                            onClick = { viewModel.switchMode(ActiveTagMode.ERASE_TAG_DATA) },
                            modifier = Modifier.weight(1f)
                        ) { Text("清空标签数据") }
                        OutlinedButton(
                            onClick = { viewModel.switchMode(ActiveTagMode.LOCK_READ_ONLY) },
                            modifier = Modifier.weight(1f)
                        ) { Text("永久锁只读") }
                    }

                    HorizontalDivider()
                    Text("NTAG21x 硬件 UID+计数器动态防伪镜像 (ASCII Mirror)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = mirrorUrl,
                            onValueChange = { mirrorUrl = it },
                            label = { Text("基底验证 URL") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { viewModel.prepareAsciiMirrorUrlWrite(mirrorUrl) }) {
                            Text("贴卡烧录")
                        }
                    }

                    HorizontalDivider()
                    Text("NTAG21x 4 字节密码保护 (PWD / PACK，0 内置默认密码)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ntagPwd4Hex,
                            onValueChange = { ntagPwd4Hex = it },
                            label = { Text("4字节密码 (8位Hex)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = ntagPack2Hex,
                            onValueChange = { ntagPack2Hex = it },
                            label = { Text("PACK(4位Hex)") },
                            singleLine = true,
                            modifier = Modifier.width(120.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                viewModel.configurePendingNtagPassword(
                                    PendingNtagPasswordRequest(password4Hex = ntagPwd4Hex, pack2Hex = ntagPack2Hex),
                                    clearPasswordMode = false
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("设置写保护密码") }
                        OutlinedButton(
                            onClick = {
                                viewModel.configurePendingNtagPassword(
                                    PendingNtagPasswordRequest(password4Hex = ntagPwd4Hex, pack2Hex = ntagPack2Hex),
                                    clearPasswordMode = true
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("验证并解除密码") }
                    }
                }
            }
        }

        // 3. 常用写卡模板库
        item {
            SectionHeader(title = "已保存写卡模板库 (${templates.size})", icon = Icons.Outlined.Bookmarks)
        }
        items(templates, key = { it.id }) { tpl ->
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tpl.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(tpl.categoryZh, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    FilledTonalButton(onClick = { viewModel.applyTemplateToWriteQueue(tpl) }) {
                        Text("装载待写")
                    }
                    IconButton(onClick = { viewModel.deleteWriteTemplate(tpl.id) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除")
                    }
                }
            }
        }
    }
}
