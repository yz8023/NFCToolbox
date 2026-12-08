package cn.nfctoolbox.presentation.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.nfctoolbox.data.EmulationCardSlotEntity
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.SignatureVerifyStatus
import cn.nfctoolbox.model.TagInspectionReport
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import cn.nfctoolbox.root.CardEmulationHceService
import cn.nfctoolbox.root.EmulationActiveTier
import com.zeroui.kit.components.Card as ZeroCard

@Composable
fun DashboardReadEmulateScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit,
    onSwitchTab: (MainNavTab) -> Unit
) {
    val context = LocalContext.current
    val slots by viewModel.emulationSlots.collectAsState()
    val hceWrites by viewModel.hceReceivedVirtualWrites.collectAsState()
    val rfField by viewModel.externalRfFieldState.collectAsState()
    val extReader by viewModel.connectedExternalReader.collectAsState()

    var showBindAliasDialog by remember { mutableStateOf(false) }
    var showDecryptCapsuleDialog by remember { mutableStateOf<NdefRecordModel.ExternalType?>(null) }
    var showRawJsonDialog by remember { mutableStateOf(false) }
    var showReverseSurfaceDialog by remember { mutableStateOf(false) }
    var virtualWritableMode by remember { mutableStateOf(CardEmulationHceService.allowExternalWrite) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. 读卡主感应区 / 已读卡片结果区（置于页面最显眼的第一屏！）
        val report = uiState.latestReport
        if (report == null && uiState.latestLfIdScanResult == null) {
            item {
                BeautifiedRadarReadHeroCard(
                    extConnected = extReader.connected,
                    extName = extReader.deviceName,
                    onPollExternal = { viewModel.triggerExternalReaderHfAction() },
                    onScanExternalLf = { viewModel.scanExternalLfIdCard() },
                    onRunSelfLoopbackDemo = {
                        viewModel.injectLoopbackDemoInspection(
                            listOf(
                                NdefRecordModel.AppLaunch(
                                    packageName = "com.eg.android.AlipayGphone",
                                    customSchemeUri = "alipays://platformapi/startapp?appId=20000056",
                                    includeAar = true
                                ),
                                NdefRecordModel.Url("https://github.com/yz8023/NFCToolbox")
                            )
                        )
                    }
                )
            }
        } else {
            // 若刚刚通过外接设备读到了 125~500kHz 低频 ID 卡
            uiState.latestLfIdScanResult?.let { lf ->
                item {
                    SkeuomorphicNfcCard(
                        title = lf.format.labelZh,
                        uidFormatted = lf.idHex,
                        categoryCode = "LF_ID_ACCESS",
                        subtitle = "10位喷码: ${lf.idDecimal10D} · 韦根26: ${lf.wiegand26Formatted} (${lf.frequencyKhz}kHz)",
                        extraBadgeRight = "${lf.frequencyKhz}kHz ID",
                        footerActions = {
                            FilledTonalButton(
                                onClick = { viewModel.writeExternalLfIdToT5577(lf.idHex) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("烧录至 T5577 白卡", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { viewModel.uploadLfIdToExternalHardwareSlot(1, lf.idHex, "ID_${lf.idHex.takeLast(4)}") },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("存入外设 #1 槽", fontSize = 12.sp)
                            }
                        }
                    )
                }
            }

            if (report != null) {
                item {
                    InspectedCardSemanticFirstSection(
                        report = report,
                        uiState = uiState,
                        onInstantEmulate = { viewModel.instantEmulateLatestReadCard(alsoSaveToSlot = true) },
                        onSelfTapTest = { viewModel.executeSelfTapOnThisPhone(context, report.ndefRecords) },
                        onCloneCard = { viewModel.switchMode(ActiveTagMode.COPY_READ_SOURCE) },
                        onBindAlias = { showBindAliasDialog = true },
                        onFillToGen4 = {
                            viewModel.fillGen4GuiFromLatestInspectedCard()
                            onOpenSubTool(SubToolRoute.GEN4_ULTIMATE_GUI)
                        },
                        onExtractToAlipay = {
                            viewModel.applyLatestReadCardAsAlipayBlueRingTemplate()
                            onOpenSubTool(SubToolRoute.ALIPAY_BLUE_RING)
                        },
                        onShareHce = {
                            if (report.ndefRecords.isNotEmpty()) {
                                viewModel.shareRecordsViaPhoneHce(report.ndefRecords)
                            }
                        },
                        onShowRawJson = { showRawJsonDialog = true },
                        onDecryptCapsule = { ext -> showDecryptCapsuleDialog = ext }
                    )
                }
            }
        }

        // 2. 实时卡片模拟卡槽流 & HCE 虚拟靶卡开关
        item {
            LiveEmulationStripCard(
                slots = slots,
                activeTier = uiState.activeEmulationTier,
                rfFieldOn = rfField.fieldOn,
                rfFieldCount = rfField.totalFieldOnCount,
                virtualWritableMode = virtualWritableMode,
                receivedVirtualCount = hceWrites.size,
                onActivateSlot = { slot -> viewModel.activateEmulationCardSlot(context, slot) },
                onStopEmulation = { viewModel.stopAllEmulationAndRestoreDefault() },
                onDeleteSlot = { id -> viewModel.deleteEmulationCardSlot(id) },
                onToggleVirtualTarget = { enabled ->
                    virtualWritableMode = enabled
                    viewModel.setHceVirtualWritableTagMode(enabled)
                },
                onOpenChipDiag = { onOpenSubTool(SubToolRoute.CHIP_AND_ROOT_DIAG) }
            )
        }

        // 3. 虚拟靶卡抓包记录（若有）
        if (hceWrites.isNotEmpty()) {
            item {
                ZeroCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(
                            title = "虚拟空白靶卡抓包记录 (${hceWrites.size} 条)",
                            subtitle = "已拦截并解析外部设备发来的 00 D6 UPDATE BINARY NDEF 载荷",
                            icon = Icons.Outlined.WifiTethering
                        )
                        hceWrites.forEachIndexed { idx, rec ->
                            CopyableParamRow(
                                label = "抓包 #${idx + 1} · ${rec.categoryTitleZh}",
                                value = rec.summaryZh,
                                monospace = false
                            )
                        }
                    }
                }
            }
        }

        // 4. 高频工具快捷工作台
        item {
            QuickToolsGridCard(
                onOpenSubTool = onOpenSubTool,
                onSwitchTab = onSwitchTab,
                onStartClone = { viewModel.switchMode(ActiveTagMode.COPY_READ_SOURCE) },
                onStartRfBenchmark = { viewModel.switchMode(ActiveTagMode.RF_STABILITY_BENCHMARK) },
                onOpenReverseNumber = { showReverseSurfaceDialog = true }
            )
        }

        // 5. 射频耦合压测报告（若刚跑完）
        uiState.latestRfBenchmark?.let { bench ->
            item {
                ZeroCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(
                            title = "天线甜区与射频耦合压测报告",
                            subtitle = bench.signalGradeZh,
                            icon = Icons.Outlined.Speed
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AssistChip(onClick = {}, label = { Text("成功率 ${bench.successRatePercent}% (${bench.successRounds}/${bench.totalRounds})") })
                            AssistChip(onClick = {}, label = { Text("平均 ${"%.1f".format(bench.avgLatencyMs)}ms") })
                            AssistChip(onClick = {}, label = { Text("${bench.minLatencyMs}~${bench.maxLatencyMs}ms") })
                        }
                    }
                }
            }
        }
    }

    // 绑定卡片备注别名弹窗
    if (showBindAliasDialog && uiState.latestReport != null) {
        val rep = uiState.latestReport
        var aliasText by remember(rep.uidHex) { mutableStateOf(rep.cardAlias.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showBindAliasDialog = false },
            title = { Text("设置卡片备注名称") },
            text = {
                OutlinedTextField(
                    value = aliasText,
                    onValueChange = { aliasText = it },
                    label = { Text("卡片别名（如：小区正门卡 / 办公室工牌）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (aliasText.isNotBlank()) {
                        viewModel.bindCardAlias(rep.uidHex, aliasText.trim())
                    }
                    showBindAliasDialog = false
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showBindAliasDialog = false }) { Text("取消") }
            }
        )
    }

    // 解密私密胶囊弹窗
    showDecryptCapsuleDialog?.let { capsule ->
        var pwd by remember { mutableStateOf("") }
        var plainResult by remember { mutableStateOf<String?>(null) }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showDecryptCapsuleDialog = null },
            title = { Text("解密 AES-256-GCM 私密胶囊") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pwd,
                        onValueChange = { pwd = it },
                        label = { Text("输入胶囊口令") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    plainResult?.let {
                        CopyableParamRow(label = "解密明文内容", value = it, monospace = false)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.decryptSecretCapsuleRecord(capsule, pwd).onSuccess { (hint, plain) ->
                        errorMsg = null
                        plainResult = "[$hint]\n$plain"
                    }.onFailure { e ->
                        errorMsg = e.message
                    }
                }) { Text("离线解密") }
            },
            dismissButton = {
                TextButton(onClick = { showDecryptCapsuleDialog = null }) { Text("关闭") }
            }
        )
    }

    // 原始体检报告 JSON 查看与复制弹窗
    if (showRawJsonDialog && uiState.latestReportJson.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { showRawJsonDialog = false },
            title = { Text("完整卡片体检报告 (JSON)") },
            text = {
                OutlinedTextField(
                    value = uiState.latestReportJson,
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 14,
                    textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    copyTextToClipboard(context, "卡片报告 JSON", uiState.latestReportJson)
                    showRawJsonDialog = false
                }) { Text("复制全文") }
            },
            dismissButton = {
                TextButton(onClick = { showRawJsonDialog = false }) { Text("关闭") }
            }
        )
    }

    // 门禁白卡卡面 10 位/韦根喷码 -> 物理 4B UID 反推弹窗
    if (showReverseSurfaceDialog) {
        var surfaceInput by remember { mutableStateOf("") }
        val candidates = remember(surfaceInput) {
            if (surfaceInput.trim().length >= 4) viewModel.reverseAccessCardSurfaceNumber(surfaceInput.trim())
            else emptyList()
        }
        AlertDialog(
            onDismissRequest = { showReverseSurfaceDialog = false },
            title = { Text("卡面喷码 <-> 物理 4B UID 反推") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "原卡遗失仅知卡面 10 位十进制 (8H10D) 或韦根 26 区号,卡号 (如 123,45678) 时，一键反推 4 字节物理 UID 与 BCC：",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = surfaceInput,
                        onValueChange = { surfaceInput = it },
                        label = { Text("输入卡面喷码 (如 2018915346 或 100,12345)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    candidates.forEach { cand ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(cand.ruleDescriptionZh, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "UID: ${cand.uid4Hex}  |  BCC: ${cand.bccHex}",
                                    fontFamily = MonoFontFamily,
                                    fontSize = 13.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        viewModel.configurePendingMagicUid(cand.uid4Hex)
                                        showReverseSurfaceDialog = false
                                    }) { Text("设为 CUID 待写卡号") }
                                    TextButton(onClick = {
                                        viewModel.saveEmulationCardSlot("喷码反推_${cand.uid4Hex.takeLast(4)}", cand.uid4Hex)
                                        showReverseSurfaceDialog = false
                                    }) { Text("存入模拟卡包") }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReverseSurfaceDialog = false }) { Text("完成") }
            }
        )
    }
}

/**
 * 美化后的呼吸波纹 NFC 读卡主感应区卡片
 */
@Composable
private fun BeautifiedRadarReadHeroCard(
    extConnected: Boolean,
    extName: String,
    onPollExternal: () -> Unit,
    onScanExternalLf: () -> Unit,
    onRunSelfLoopbackDemo: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "nfc_radar")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.36f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    ZeroCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 动态呼吸光环雷达中心
            Box(
                modifier = Modifier.size(104.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = pulseAlpha))
                )
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary
                                )
                            )
                        )
                        .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Contactless,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Text(
                text = if (extConnected) "外设 $extName 就绪 · 贴卡即刻识别"
                else "贴近手机背面 NFC 感应区",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )

            Text(
                text = "自动优先提取卡片内的应用直达、支付宝碰一碰、Wi-Fi 密码、网址名片与交通/银联卡语义信息，底层硬件参数按需展示。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            // 支援协议微胶囊带
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("支付宝小蓝环", "银联/EMV", "交通一卡通", "Wi-Fi碰一碰", "门禁M1/NTAG", "DESFire").forEach { tag ->
                    StatusPillBadge(text = tag, active = true)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (extConnected) {
                    Button(onClick = onPollExternal) {
                        Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("13.56MHz 高频读卡")
                    }
                    FilledTonalButton(onClick = onScanExternalLf) {
                        Text("125kHz ID 读卡")
                    }
                } else {
                    FilledTonalButton(onClick = onRunSelfLoopbackDemo) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("无卡预览：体验读卡解析效果")
                    }
                }
            }
        }
    }
}

/**
 * 语义优先重排后的已读卡片结果视图：
 * 1) 顶部视觉主卡
 * 2) 【第一顺位】卡片功能语义信息与一键直达操作（打开应用、支付宝碰一碰详情、网址跳转、Wi-Fi密码复制、电话拨号、交通卡余额账单）
 * 3) 【次级顺位】分类判定依据与高级工具流转
 * 4) 【底部收纳】底层射频硬件参数（UID / ATQA / SAK / ATS / 协议栈 / M1 扇区拓扑，默认可折叠浏览，绝不喧宾夺主）
 */
@Composable
private fun InspectedCardSemanticFirstSection(
    report: TagInspectionReport,
    uiState: ToolboxUiState,
    onInstantEmulate: () -> Unit,
    onSelfTapTest: () -> Unit,
    onCloneCard: () -> Unit,
    onBindAlias: () -> Unit,
    onFillToGen4: () -> Unit,
    onExtractToAlipay: () -> Unit,
    onShareHce: () -> Unit,
    onShowRawJson: () -> Unit,
    onDecryptCapsule: (NdefRecordModel.ExternalType) -> Unit
) {
    val context = LocalContext.current
    val catCode = uiState.latestClassificationEvidence?.categoryCode ?: "ACCESS_DOOR"
    val transit = report.transitCardInfo
    val hasRichSemanticContent = report.ndefRecords.isNotEmpty() || transit != null || uiState.latestDecodedAlipayRing != null
    var expandHardwareParams by remember(report.uidHex, report.timestampMs) {
        mutableStateOf(!hasRichSemanticContent)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. 顶部拟物主卡（突出卡片业务身份而非堆砌寄存器）
        SkeuomorphicNfcCard(
            title = report.cardAlias ?: uiState.latestClassificationEvidence?.categoryNameZh ?: report.cardModelDetailZh,
            uidFormatted = report.uidColonHex,
            categoryCode = catCode,
            subtitle = when {
                uiState.latestDecodedAlipayRing != null ->
                    "支付宝碰一碰收款标签 · 纯码值 ${uiState.latestDecodedAlipayRing.extractedCodeToken}"
                transit != null ->
                    "${transit.cardBrandZh} (${transit.cityNameZh}) · 卡号 ${transit.cardNumber}"
                report.ndefRecords.isNotEmpty() ->
                    report.ndefRecords.first().let { "${it.categoryTitleZh}：${it.summaryZh}" }
                else ->
                    "${report.cardModelDetailZh} · ${report.manufacturerNameZh}"
            },
            extraBadgeRight = report.signatureStatus.takeIf { it != SignatureVerifyStatus.NOT_SUPPORTED }?.let {
                if (it == SignatureVerifyStatus.GENUINE_NXP) "NXP原厂✓" else "兼容/白卡"
            },
            balanceText = transit?.balanceYuanFormatted,
            isEmulatingNow = uiState.activeEmulationTier != EmulationActiveTier.NONE,
            footerActions = {
                if (transit == null) {
                    FilledTonalButton(
                        onClick = onInstantEmulate,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Outlined.Contactless, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("实时模拟", fontSize = 12.sp)
                    }
                    FilledTonalButton(
                        onClick = onCloneCard,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("一键克隆", fontSize = 12.sp)
                    }
                }
                if (report.ndefRecords.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = onSelfTapTest,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Outlined.FlashOn, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("立即执行卡片动作", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onBindAlias, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.Edit, contentDescription = "修改备注名", tint = Color.White)
                }
            }
        )

        // 2. 【核心置顶】支付宝碰一碰 / 小蓝环专属语义卡片（若检出）
        uiState.latestDecodedAlipayRing?.let { alipayInfo ->
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "支付宝碰一碰 / 小蓝环语义解析",
                        subtitle = "已自动提取收款码参数与商家蓝环模板，可直接跳转测试或换码重制",
                        icon = Icons.Outlined.Payments
                    )
                    CopyableParamRow("收款纯码值 Token", alipayInfo.extractedCodeToken)
                    if (alipayInfo.extractedBlueRingMerchantParam.isNotBlank()) {
                        CopyableParamRow("商家专属蓝环参数", alipayInfo.extractedBlueRingMerchantParam)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onSelfTapTest,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.FlashOn, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("立即唤起支付宝")
                        }
                        FilledTonalButton(
                            onClick = onExtractToAlipay,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("复用模板换收款码")
                        }
                    }
                }
            }
        }

        // 3. 【核心置顶】NDEF 业务内容与一键执行卡片（打开应用、打开网页、复制Wi-Fi密码、拨号等排在硬件参数之前！）
        if (report.ndefRecords.isNotEmpty()) {
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "卡片业务内容与快捷操作 (${report.ndefRecords.size} 项)",
                        subtitle = "直接点击下方操作按钮即可打开对应应用、网页或复制 Wi-Fi 密码",
                        icon = Icons.Outlined.AutoFixHigh
                    )
                    report.ndefRecords.forEachIndexed { index, rec ->
                        SemanticRecordActionItem(
                            index = index,
                            rec = rec,
                            onRunSelfTapSingle = {
                                when (rec) {
                                    is NdefRecordModel.AppLaunch -> {
                                        val launched = runCatching {
                                            if (!rec.customSchemeUri.isNullOrBlank()) {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rec.customSchemeUri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                                true
                                            } else {
                                                val launchIntent = context.packageManager.getLaunchIntentForPackage(rec.packageName)
                                                if (launchIntent != null) {
                                                    context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                                    true
                                                } else false
                                            }
                                        }.getOrDefault(false)
                                        if (!launched) {
                                            Toast.makeText(context, "本机未安装 ${rec.packageName} 或无法处理该深链", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    is NdefRecordModel.Url -> {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rec.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    }
                                    is NdefRecordModel.SmartPoster -> {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rec.uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    }
                                    is NdefRecordModel.PhoneCall -> {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${rec.phoneNumber}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    }
                                    is NdefRecordModel.WifiNetwork -> {
                                        copyTextToClipboard(context, "Wi-Fi 密码 (${rec.ssid})", rec.password, "已复制「${rec.ssid}」密码，前往系统 Wi-Fi 即可粘贴连接")
                                    }
                                    else -> onSelfTapTest()
                                }
                            },
                            onDecryptCapsule = onDecryptCapsule
                        )
                    }
                }
            }
        }

        // 4. 【核心置顶】交通一卡通 / 银联金融卡账单与业务信息（在底层射频参数之前展示）
        if (transit != null) {
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "${transit.cardBrandZh} · ${transit.cityNameZh}",
                        subtitle = "卡号: ${transit.cardNumber} | 有效期: ${transit.issueDate} ~ ${transit.expiryDate}",
                        icon = Icons.Outlined.DirectionsSubway
                    )
                    if (transit.gateRecords.isNotEmpty()) {
                        Text("最近进出站闸机记录", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        transit.gateRecords.take(4).forEach { g ->
                            Text(
                                text = "• [${g.gateStatusZh}] ${g.timestampFormatted} · 站点/终端 ${g.stationOrGateHex}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = MonoFontFamily
                            )
                        }
                    }
                    if (transit.recentTransactions.isNotEmpty()) {
                        Text("最近乘车/充值消费明细 (${transit.recentTransactions.size} 笔)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        transit.recentTransactions.forEach { tx ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "#${tx.seqNumber} ${tx.txTypeZh} · ${tx.timestampFormatted}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = tx.amountYuanText,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = transit.highRiskWarningZh,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        } else if (!report.transitOrAppHintZh.isNullOrBlank()) {
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(
                        title = "金融 / 行业智能卡识别结果",
                        subtitle = "已自动加入卡包对应分类组",
                        icon = Icons.Outlined.CreditCard
                    )
                    CopyableParamRow("应用与发卡组织", report.transitOrAppHintZh, monospace = false)
                }
            }
        }

        // 5. 自动分类依据 & 进阶流转工具栏
        uiState.latestClassificationEvidence?.let { ev ->
            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "已归入卡包：${ev.categoryNameZh}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = ev.priorityLayer,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = ev.matchedBasisZh,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (report.ndefRecords.isNotEmpty()) {
                            OutlinedButton(onClick = onShareHce, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                                Text("HCE 碰一碰分享", fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(onClick = onFillToGen4, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                            Text("导入 Gen4 魔术卡", fontSize = 12.sp)
                        }
                        TextButton(onClick = onShowRawJson) {
                            Text("完整 JSON 报告", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 6. 【移至最后并支持折叠】底层射频硬件参数与 M1 扇区拓扑
        ZeroCard(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandHardwareParams = !expandHardwareParams },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "底层射频与硬件技术参数",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "UID ${report.uidHex} · ${report.cardModelDetailZh} · 点击${if (expandHardwareParams) "收起" else "展开详情"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = if (expandHardwareParams) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (expandHardwareParams) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    CopyableParamRow("正向 UID (Hex)", report.uidHex)
                    if (!report.wiegandReverse10D.isNullOrBlank() || !report.wiegandForward10D.isNullOrBlank()) {
                        CopyableParamRow(
                            "门禁十进制喷码 (反序8H10D / 正序10D)",
                            "反序8H10D=${report.wiegandReverse10D ?: "--"}  |  正序10D=${report.wiegandForward10D ?: "--"}"
                        )
                    }
                    CopyableParamRow(
                        "芯片型号与厂商",
                        "${report.cardModelDetailZh} (${report.manufacturerNameZh})",
                        monospace = false
                    )
                    CopyableParamRow(
                        "协议栈 & 容量",
                        "${report.technologies.joinToString(", ")}\n${report.memoryInfo.usageDisplayZh}",
                        monospace = false
                    )
                    CopyableParamRow(
                        "ATQA / SAK / ATS / 验签",
                        "ATQA=${report.atqaHex ?: "--"} | SAK=${report.sakHex ?: "--"} | ATS=${report.atsHex ?: "--"}\n${report.signatureStatus.labelZh}"
                    )
                    uiState.latestMultiSectorAssessment?.let { assess ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                        ) {
                            Text(
                                text = assess.explanationZh,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (report.sectorAuthSummaries.isNotEmpty()) {
                        val readableCnt = report.sectorAuthSummaries.count { it.readable }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "M1 扇区认证拓扑 ($readableCnt / ${report.sectorAuthSummaries.size} 扇区可读)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (readableCnt == 0) {
                            Text(
                                text = "提示：本软件遵循 0 内置密钥铁律，请前往「M1与魔术卡」页导入已知密钥后再读取加密扇区。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        report.sectorAuthSummaries.chunked(4).forEach { rowSecs ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowSecs.forEach { sec ->
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sec.readable) MaterialTheme.colorScheme.tertiaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "S${sec.sectorIndex}",
                                                fontFamily = MonoFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                text = if (sec.readable) "✓ 已通" else "需密钥",
                                                fontSize = 10.sp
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
    }
}

@Composable
private fun SemanticRecordActionItem(
    index: Int,
    rec: NdefRecordModel,
    onRunSelfTapSingle: () -> Unit,
    onDecryptCapsule: (NdefRecordModel.ExternalType) -> Unit
) {
    val context = LocalContext.current
    val iconAndAction: Pair<androidx.compose.ui.graphics.vector.ImageVector, String?> = when (rec) {
        is NdefRecordModel.AppLaunch -> Icons.Outlined.Apps to "打开应用"
        is NdefRecordModel.Url -> Icons.Outlined.Share to "打开网页"
        is NdefRecordModel.SmartPoster -> Icons.Outlined.Share to "打开海报链接"
        is NdefRecordModel.WifiNetwork -> Icons.Outlined.Wifi to "复制密码"
        is NdefRecordModel.PhoneCall -> Icons.Outlined.Call to "拨打电话"
        is NdefRecordModel.MapNavigation -> Icons.Outlined.Place to "开始导航"
        is NdefRecordModel.CustomLocationUri -> Icons.Outlined.Bolt to "触发指令"
        else -> Icons.Outlined.ContentCopy to null
    }
    val icon = iconAndAction.first
    val actionText = iconAndAction.second

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#${index + 1} · ${rec.categoryTitleZh}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (rec is NdefRecordModel.WifiNetwork) {
                            "热点: ${rec.ssid}  |  密码: ${rec.password.ifBlank { "(免密开放网络)" }}  |  ${rec.authType.name}"
                        } else {
                            rec.summaryZh
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (actionText != null) {
                    FilledTonalButton(
                        onClick = onRunSelfTapSingle,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(actionText, fontSize = 12.sp)
                    }
                } else {
                    IconButton(
                        onClick = { copyTextToClipboard(context, rec.categoryTitleZh, rec.summaryZh) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "复制", modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (rec is NdefRecordModel.ExternalType &&
                rec.domain.equals("nfctoolbox.cn", true) &&
                rec.type.equals("encnote", true)
            ) {
                OutlinedButton(
                    onClick = { onDecryptCapsule(rec) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("输入口令离线解密私密胶囊", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun QuickToolsGridCard(
    onOpenSubTool: (SubToolRoute) -> Unit,
    onSwitchTab: (MainNavTab) -> Unit,
    onStartClone: () -> Unit,
    onStartRfBenchmark: () -> Unit,
    onOpenReverseNumber: () -> Unit
) {
    ZeroCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("高频实验室与核心专板", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    "0 内置密钥 · 真机射频",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickEntryTile(
                    modifier = Modifier.weight(1f),
                    title = "支付宝碰一碰",
                    subtitle = "相机扫码即写",
                    icon = Icons.Outlined.Payments,
                    highlight = true,
                    onClick = { onOpenSubTool(SubToolRoute.ALIPAY_BLUE_RING) }
                )
                QuickEntryTile(
                    modifier = Modifier.weight(1f),
                    title = "Wi-Fi 一碰连",
                    subtitle = "周围热点/本机密码",
                    icon = Icons.Outlined.Wifi,
                    highlight = true,
                    onClick = { onOpenSubTool(SubToolRoute.WIFI_QUICK_CONNECT) }
                )
                QuickEntryTile(
                    modifier = Modifier.weight(1f),
                    title = "智能克隆",
                    subtitle = "M1 / NDEF 复制",
                    icon = Icons.Outlined.FileCopy,
                    onClick = onStartClone
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickEntryTile(
                    modifier = Modifier.weight(1f),
                    title = "Gen4 魔术卡",
                    subtitle = "0xCF 全能配置",
                    icon = Icons.Outlined.AutoFixHigh,
                    onClick = { onOpenSubTool(SubToolRoute.GEN4_ULTIMATE_GUI) }
                )
                QuickEntryTile(
                    modifier = Modifier.weight(1f),
                    title = "终端 CLI",
                    subtitle = "PM3/APDU 指令",
                    icon = Icons.Outlined.Terminal,
                    onClick = { onOpenSubTool(SubToolRoute.CLI_TERMINAL) }
                )
                QuickEntryTile(
                    modifier = Modifier.weight(1f),
                    title = "连续盘点",
                    subtitle = "批量扫 8H10D",
                    icon = Icons.Outlined.QrCodeScanner,
                    onClick = { onOpenSubTool(SubToolRoute.CONTINUOUS_SCANNER) }
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onOpenReverseNumber,
                    leadingIcon = { Icon(Icons.Outlined.Pin, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("喷码反推 UID") }
                )
                AssistChip(
                    onClick = onStartRfBenchmark,
                    leadingIcon = { Icon(Icons.Outlined.Speed, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("天线甜区压测") }
                )
                AssistChip(
                    onClick = { onOpenSubTool(SubToolRoute.HEX_CRC_CALCULATOR) },
                    leadingIcon = { Icon(Icons.Outlined.Calculate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("HEX/CRC 计算") }
                )
                AssistChip(
                    onClick = { onSwitchTab(MainNavTab.HARDWARE_VAULT) },
                    leadingIcon = { Icon(Icons.Outlined.Usb, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("11大外设连接") }
                )
            }
        }
    }
}

@Composable
private fun QuickEntryTile(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LiveEmulationStripCard(
    slots: List<EmulationCardSlotEntity>,
    activeTier: EmulationActiveTier,
    rfFieldOn: Boolean,
    rfFieldCount: Int,
    virtualWritableMode: Boolean,
    receivedVirtualCount: Int,
    onActivateSlot: (EmulationCardSlotEntity) -> Unit,
    onStopEmulation: () -> Unit,
    onDeleteSlot: (Long) -> Unit,
    onToggleVirtualTarget: (Boolean) -> Unit,
    onOpenChipDiag: () -> Unit
) {
    ZeroCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Contactless, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("实时卡片模拟流 (Android 15+ 免Root / Root / HCE)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${activeTier.labelZh} · 外部刷卡感应 $rfFieldCount 次${if (rfFieldOn) " (场强激励中!)" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (activeTier != EmulationActiveTier.NONE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (activeTier != EmulationActiveTier.NONE) {
                    FilledTonalButton(
                        onClick = onStopEmulation,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text("停止并还原", fontSize = 12.sp)
                    }
                } else {
                    TextButton(onClick = onOpenChipDiag) {
                        Text("权限诊断", fontSize = 12.sp)
                    }
                }
            }

            if (slots.isEmpty()) {
                Text(
                    "贴卡读取任意门禁/标签后点击「实时模拟」，卡槽将固定在此，下拉系统控制中心「NFC 一键切卡」磁贴也可循环切卡。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    slots.forEach { slot ->
                        FilterChip(
                            selected = slot.isActive,
                            onClick = { onActivateSlot(slot) },
                            label = { Text("${slot.slotName} (${slot.uidHex})") },
                            leadingIcon = {
                                Icon(
                                    if (slot.isActive) Icons.Outlined.RadioButtonChecked else Icons.Outlined.RadioButtonUnchecked,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "删除卡槽",
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable { onDeleteSlot(slot.id) }
                                )
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Switch(
                        checked = virtualWritableMode,
                        onCheckedChange = onToggleVirtualTarget
                    )
                    Text(
                        text = "本机变身「虚拟空白靶卡」抓包接收${if (receivedVirtualCount > 0) " ($receivedVirtualCount)" else ""}",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}
