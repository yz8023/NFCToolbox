package cn.nfctoolbox.presentation.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.nfctoolbox.presentation.PendingNtagPasswordRequest
import cn.nfctoolbox.domain.AlipayTagLockPolicy
import cn.nfctoolbox.domain.AlipayTouchAndRingEngine
import cn.nfctoolbox.domain.ParkingMoveCardConfig
import cn.nfctoolbox.domain.QrBarcodeGenerator
import cn.nfctoolbox.domain.VinylWriteStyle
import cn.nfctoolbox.model.*
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState

/**
 * 支付宝「碰一碰 / 小蓝环收款贴」专属制作页：
 * 1) 离线识别相册收款码图片（无需联网上传）或粘贴收款码链接提取纯码值参数 fkx...
 * 2) 无蓝环使用默认模板；有实体蓝环支持 NFC 贴近实体蓝环自动无损提取商家专属前缀与 noT% 参数并替换收款码
 * 3) 四项核心参数一键复制 + 严格锁定双步骤顺序（① 完整 ulink URL -> ② 打开应用 com.eg.android.AlipayGphone）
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

    // 选择相册收款码二维码图片离线解码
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
                uidFormatted = uiState.latestAlipayRingBuild?.extractedCodeToken?.ifBlank { "等待导入收款码..." } ?: "等待导入收款码...",
                categoryCode = "ALIPAY_TOUCH",
                subtitle = "当前模板来源：${uiState.alipayBlueRingTemplate.sourceDescriptionZh}\n写入顺序硬件锁定：① render.alipay.com 链接 -> ② ${AlipayTouchAndRingEngine.ALIPAY_PACKAGE}",
                extraBadgeRight = if (uiState.activeMode == ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG) "贴卡即写!" else "离线本地处理"
            )
        }

        // 步骤 1：选图离线解码 / 粘贴收款码链接 / NFC 读取实体蓝环
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "第 1 步：提取收款码参数 & 可选读取实体蓝环",
                        subtitle = "图片二维码全程在手机本地离线识别，绝不上传网络",
                        icon = Icons.Outlined.QrCodeScanner
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { pickImageLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("选收款码图片")
                        }
                        FilledTonalButton(
                            onClick = { viewModel.startReadPhysicalBlueRingMode() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("NFC 读实体蓝环")
                        }
                    }

                    OutlinedTextField(
                        value = rawQrInput,
                        onValueChange = { rawQrInput = it },
                        label = { Text("或粘贴支付宝收款码链接 / fkx... 参数") },
                        placeholder = { Text("https://qr.alipay.com/fkx14683e6wzxxymurum0eb?t=...") },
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
                            Text("精准提取并生成双步载荷")
                        }
                        OutlinedButton(onClick = { showCustomTemplatePanel = !showCustomTemplatePanel }) {
                            Text(if (showCustomTemplatePanel) "收起商家参数" else "商家蓝环参数")
                        }
                    }

                    if (showCustomTemplatePanel) {
                        HorizontalDivider()
                        Text(
                            "商家高级配置（无实体蓝环请保持默认，有实体蓝环可粘贴 noT% 参数或点击上方「NFC 读实体蓝环」自动填充）：",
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
                            label = { Text("商家附加参数（如 noT=... 或 %253FnoT%253D...）") },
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

        // 步骤 2 & 3：四项参数一键复制 + 严格两步写入顺序展示 + 锁卡策略 + 本机自刷测试
        uiState.latestAlipayRingBuild?.let { buildRes ->
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "第 2 步：四项核心参数核对（点击任意项复制）",
                            subtitle = "总占用 ${buildRes.totalType2Bytes} 字节 · NTAG215=${if (buildRes.fitsNtag215) "完美支持✓" else "超限"} · NTAG213=${if (buildRes.fitsNtag213) "可装入✓" else "建议使用215/M1"}",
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
                                    "严格双步骤写入顺序守卫（已通过底层 NDEF 帧校验）",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "Step 1 [Record 0] -> URI: https://render.alipay.com/p/s/ulink/sn?...\n" +
                                        "Step 2 [Record 1] -> AAR: com.eg.android.AlipayGphone\n" +
                                        "写后强制执行字节级回读比对，严防顺序颠倒或掉包截断！",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        // 防篡改写保护策略选择
                        Text("写后防偷换保护策略：", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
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
                                label = { Text("请输入您自定义的 8 位十六进制保护密码（0 内置默认密码）") },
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
                                Text("锁定待写 · 立即贴空白卡烧录")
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
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "近期收款码拼接记录 (${uiState.alipayRingHistory.size})",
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
 * 写卡工坊与国内生态直达主屏幕：
 * 涵盖 B1~B30 全类型标准 NDEF 组合构建、容量预算、批量流水线写卡、音乐黑胶唱片墙、36+ App Scheme 直达、
 * 小米妙享碰一碰 / 华为鸿蒙一碰连、14 项国内生活预设、挪车贴二维码生成、私密加密胶囊与标签管理操作。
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

    var subTab by remember { mutableIntStateOf(0) } // 0=国内生态/唱片, 1=标准NDEF构建, 2=芯片操作/批量/模板

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf("生态·唱片·蓝环", "全类型 NDEF 组合", "标签维护·批量·模板").forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = subTab == idx,
                        onClick = { subTab = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3)
                    ) {
                        Text(label, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }

        // 若当前待写队列非空，常驻显示待写队列摘要与容量预算、自刷测试、HCE 分享按钮
        if (uiState.pendingWriteRecords.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Outlined.PlaylistAddCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "待写队列已就绪 (${uiState.pendingWriteRecords.size} 条 · ${uiState.pendingWriteBudget?.type2TlvTotalBytes ?: 0}B)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = { viewModel.executeSelfTapOnThisPhone(context, uiState.pendingWriteRecords) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("本机自刷测试", fontSize = 11.sp)
                        }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = { viewModel.shareRecordsViaPhoneHce(uiState.pendingWriteRecords) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("HCE隔空发卡", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        when (subTab) {
            0 -> DomesticEcosystemSubScreen(viewModel, uiState, onOpenSubTool)
            1 -> StandardNdefComposerSubScreen(viewModel, uiState)
            2 -> TagMaintenanceAndBatchSubScreen(viewModel, uiState, templates, batchState)
        }
    }
}

@Composable
private fun DomesticEcosystemSubScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    var shareInput by remember { mutableStateOf("") }
    var vinylStyle by remember { mutableStateOf(VinylWriteStyle.SCHEME_PLUS_AAR) }

    var xmDeviceName by remember { mutableStateOf("客厅小米电视") }
    var xmDeviceType by remember { mutableStateOf(XiaomiDeviceType.TV) }
    var xmBtMac by remember { mutableStateOf("AA:BB:CC:11:22:33") }
    var isHuaweiMode by remember { mutableStateOf(false) }

    var plateNumber by remember { mutableStateOf("沪A·88888") }
    var ownerPhone by remember { mutableStateOf("13800138000") }

    var capsulePlain by remember { mutableStateOf("") }
    var capsulePwd by remember { mutableStateOf("") }
    var capsuleHint by remember { mutableStateOf("应急备忘私密胶囊") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. 支付宝碰一碰直达大卡
        item {
            SkeuomorphicNfcCard(
                title = "制作支付宝「碰一碰 / 小蓝环」收款贴",
                uidFormatted = "Record[0]=ulink  ->  Record[1]=Alipay",
                categoryCode = "ALIPAY_TOUCH",
                subtitle = "点击打开专属三步工作台：离线扫码选图 / NFC 读取实体蓝环提取商家参数 / 严格锁定两步顺序写入",
                extraBadgeRight = "进入专板 →",
                onClick = { onOpenSubTool(SubToolRoute.ALIPAY_BLUE_RING) }
            )
        }

        // 2. 碰一碰音乐黑胶唱片墙 & 36+ App 分享口令转直达 Scheme
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "音乐黑胶唱片墙 & 36+ 国内 App 口令直达",
                        subtitle = "支持网易云、QQ音乐、汽水音乐、Apple Music、B站、抖音、小红书、知乎、淘宝、高德等分享文本自动转 Scheme",
                        icon = Icons.Outlined.Album
                    )
                    OutlinedTextField(
                        value = shareInput,
                        onValueChange = { shareInput = it },
                        label = { Text("粘贴歌曲/歌单/B站视频/小红书分享口令或短链") },
                        placeholder = { Text("例如：https://music.163.com/song?id=186016") },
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
                        ) { Text("通用 App 直达") }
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
        }

        // 3. 14 项国内高频生活免抓包一碰预设
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "国内高频生活「一碰即开」免抓包预设 (${viewModel.chinaLifestylePresets.size} 项)",
                        subtitle = "点选任意预设即可装载至待写队列，贴空白贴纸即写",
                        icon = Icons.Outlined.FlashOn
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        viewModel.chinaLifestylePresets.forEach { preset ->
                            AssistChip(
                                onClick = { viewModel.prepareChinaLifestylePreset(preset) },
                                label = { Text(preset.titleZh) }
                            )
                        }
                    }
                }
            }
        }

        // 4. 小米妙享碰一碰 & 华为鸿蒙 OneHop 一碰连
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "小米妙享碰一碰 / 华为鸿蒙 OneHop 协同贴",
                        subtitle = "支持小米电视/平板/笔记本/小米汽车 SU7/小爱音箱及华为多屏协同 TLV 构建",
                        icon = Icons.Outlined.DevicesOther
                    )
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
                        OutlinedTextField(
                            value = xmDeviceName,
                            onValueChange = { xmDeviceName = it },
                            label = { Text("设备名称") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = xmBtMac,
                        onValueChange = { xmBtMac = it },
                        label = { Text("设备蓝牙 MAC 地址 (如 AA:BB:CC:11:22:33)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (isHuaweiMode) {
                                viewModel.prepareHuaweiOneHopWrite(xmBtMac)
                            } else {
                                viewModel.prepareXiaomiTapWrite(
                                    XiaomiTapConfig(
                                        deviceName = xmDeviceName,
                                        deviceType = xmDeviceType,
                                        bluetoothMac = xmBtMac
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isHuaweiMode) "生成华为一碰连待写记录" else "生成小米碰一碰待写记录")
                    }
                }
            }
        }

        // 5. NFC 临时停车挪车牌 + 双模二维码预览
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "NFC 一碰拨号+短信临时停车挪车牌",
                        subtitle = "同时生成 NFC 贴纸载荷与高清扫码备份二维码",
                        icon = Icons.Outlined.DirectionsCar
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = plateNumber,
                            onValueChange = { plateNumber = it },
                            label = { Text("车牌号") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = ownerPhone,
                            onValueChange = { ownerPhone = it },
                            label = { Text("车主/虚拟隐私号") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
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
        }

        // 6. AES-256-GCM 离线加密私密胶囊贴纸
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "AES-256-GCM 离线加密私密胶囊 (encnote)",
                        subtitle = "将应急密码/助记提示加密写入贴纸，他人扫描仅见密文，凭口令离线解密",
                        icon = Icons.Outlined.EnhancedEncryption
                    )
                    OutlinedTextField(
                        value = capsuleHint,
                        onValueChange = { capsuleHint = it },
                        label = { Text("公开可见提示语（不含机密）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = capsulePlain,
                        onValueChange = { capsulePlain = it },
                        label = { Text("需要加密保护的私密正文") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = capsulePwd,
                        onValueChange = { capsulePwd = it },
                        label = { Text("加密口令（至少 4 位，请妥善牢记）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { viewModel.prepareEncryptedSecretCapsuleWrite(capsulePlain, capsulePwd, capsuleHint) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("加密封装并加入待写队列")
                    }
                }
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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
                            Text("追加至待写列表并准备贴卡")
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
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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
                    titleZh = "配套扫码备份二维码 & 条码预览",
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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

        // 2. NTAG21x 硬件级操作（ASCII 动态镜像 / 密码保护 / 格式化清空 / 永久锁只读）
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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
