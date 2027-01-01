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
import cn.nfctoolbox.data.CardProductClassifier
import cn.nfctoolbox.data.EmulationCardSlotEntity
import cn.nfctoolbox.domain.DumpByteSyntaxHighlighter
import cn.nfctoolbox.domain.HighlightedByteSpan
import cn.nfctoolbox.external.HardwareEmulatorSlotInfo
import cn.nfctoolbox.external.LfIdCardScanResult
import cn.nfctoolbox.model.MifareCardDump
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.SignatureVerifyStatus
import cn.nfctoolbox.model.TagInspectionReport
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.CardEmulationRunMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import cn.nfctoolbox.root.CardEmulationHceService
import cn.nfctoolbox.root.EmulationActiveTier
import cn.nfctoolbox.root.HceApduLogEntry
import com.zeroui.kit.components.AccentBanner
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroColors
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.launch

@Composable
fun DashboardReadEmulateScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit,
    onSwitchTab: (MainNavTab) -> Unit
) {
    val context = LocalContext.current
    val extReader by viewModel.connectedExternalReader.collectAsState()
    val hwSlots by viewModel.externalHardwareSlots.collectAsState()

    var showBindAliasDialog by remember { mutableStateOf(false) }
    var showDecryptCapsuleDialog by remember { mutableStateOf<NdefRecordModel.ExternalType?>(null) }
    var showRawJsonDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val report = uiState.latestReport
        if (report == null && uiState.latestLfIdScanResult == null) {
            item {
                BeautifiedRadarReadHeroCard(
                    extConnected = extReader.connected,
                    extName = extReader.deviceName,
                    extSupportsLf = extReader.model?.supportsLf125KhzId ?: false,
                    onAutoRead = { viewModel.autoReadExternalCard() },
                    onPollExternal = { viewModel.triggerExternalReaderHfAction() },
                    onScanExternalLf = { viewModel.scanExternalLfIdCard() },
                    onRunSelfLoopbackDemo = {
                        viewModel.injectLoopbackDemoInspection(
                            listOf(
                                NdefRecordModel.WifiNetwork(
                                    ssid = "NFCToolbox_5G_Guest",
                                    password = "Tap2Connect!"
                                )
                            )
                        )
                    }
                )
            }
        } else {
            uiState.latestLfIdScanResult?.let { lf ->
                item {
                    SkeuomorphicNfcCard(
                        title = lf.format.labelZh,
                        uidFormatted = lf.idHex,
                        categoryCode = "LF_ID_ACCESS",
                        subtitle = "10位喷码: ${lf.idDecimal10D} · 韦根26: ${lf.wiegand26Formatted} (${lf.frequencyKhz}kHz)",
                        extraBadgeRight = "${lf.frequencyKhz}kHz ID",
                        footerActions = {
                            TextButton(
                                text = "烧录至 T5577 白卡",
                                onClick = { viewModel.writeExternalLfIdToT5577(lf.idHex) },
                                minHeight = 32.dp,
                                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                textStyle = ZeroTheme.typography.caption
                            )
                            TextButton(
                                text = "存入外设 #1 槽",
                                onClick = { viewModel.uploadLfIdToExternalHardwareSlot(1, lf.idHex, "ID_${lf.idHex.takeLast(4)}") },
                                minHeight = 32.dp,
                                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                textStyle = ZeroTheme.typography.caption
                            )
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

        // —— 扇区内容与彩色字节可视化（真实读取结果）——
        uiState.latestReport?.let { rep ->
            item {
                SectorContentHexSection(
                    report = rep,
                    dump = uiState.latestDump
                )
            }
        }

        // —— 写入外接设备卡槽（PCR532 等：2 槽 × 8 位 = 16 卡位）——
        item {
            DeviceSlotWriteSection(
                extConnected = extReader.connected,
                extName = extReader.deviceName,
                extModelName = extReader.model?.displayNameZh ?: extReader.deviceName,
                extSupportsLf = extReader.model?.supportsLf125KhzId ?: false,
                extCapabilitySummary = extReader.model?.capabilitySummaryZh ?: "",
                hwSlots = hwSlots,
                report = uiState.latestReport,
                dump = uiState.latestDump,
                lfId = uiState.latestLfIdScanResult,
                statusBannerZh = uiState.statusBannerZh,
                onUploadDump = { slotIdx -> viewModel.uploadDumpToExternalHardwareSlot(slotIdx) },
                onUploadLfId = { slotIdx ->
                    uiState.latestLfIdScanResult?.let {
                        viewModel.uploadLfIdToExternalHardwareSlot(slotIdx, it.idHex)
                    }
                }
            )
        }

    }

    if (showBindAliasDialog && uiState.latestReport != null) {
        val rep = uiState.latestReport
        var aliasText by remember(rep.uidHex) { mutableStateOf(rep.cardAlias.orEmpty()) }
        ManagedDialog(
            onDismiss = { showBindAliasDialog = false },
            title = "设置卡片备注名称"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = aliasText,
                    onValueChange = { aliasText = it },
                    label = "卡片别名（如：小区正门卡 / 办公室工牌）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                DialogButtons(
                    confirmText = "保存",
                    cancelText = "取消",
                    onConfirm = {
                        close {
                            if (aliasText.isNotBlank()) {
                                viewModel.bindCardAlias(rep.uidHex, aliasText.trim())
                            }
                            showBindAliasDialog = false
                        }
                    },
                    onCancel = { close { showBindAliasDialog = false } }
                )
            }
        }
    }

    showDecryptCapsuleDialog?.let { capsule ->
        var pwd by remember { mutableStateOf("") }
        var plainResult by remember { mutableStateOf<String?>(null) }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        val hint = cn.nfctoolbox.cardops.EncryptedNdefNoteCodec.extractPublicHint(capsule)
        val scope = rememberCoroutineScope()
        var decrypting by remember { mutableStateOf(false) }

        ManagedDialog(
            onDismiss = { showDecryptCapsuleDialog = null },
            title = "解密 AES-256-GCM 私密胶囊"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!hint.isNullOrBlank()) {
                    CopyableParamRow(label = "胶囊公开提示语", value = hint, monospace = false)
                }
                TextField(
                    value = pwd,
                    onValueChange = { pwd = it },
                    label = "输入胶囊口令（任意长度）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                errorMsg?.let { AccentBanner(text = it, danger = true, compact = true) }
                plainResult?.let {
                    CopyableParamRow(label = "解密明文内容", value = it, monospace = false)
                }
                DialogButtons(
                    confirmText = if (decrypting) "解密中..." else "离线解密",
                    cancelText = "关闭",
                    onConfirm = {
                        if (decrypting) return@DialogButtons
                        decrypting = true
                        scope.launch {
                            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                viewModel.decryptSecretCapsuleRecord(capsule, pwd)
                            }
                            decrypting = false
                            res.onSuccess { (h, plain) ->
                                errorMsg = null
                                plainResult = "[$h]\n$plain"
                            }.onFailure { e ->
                                errorMsg = e.message
                            }
                        }
                    },
                    onCancel = { close { showDecryptCapsuleDialog = null } }
                )
            }
        }
    }

    if (showRawJsonDialog && uiState.latestReportJson.isNotBlank()) {
        ManagedDialog(
            onDismiss = { showRawJsonDialog = false },
            title = "完整卡片体检报告 (JSON)"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = uiState.latestReportJson,
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 12,
                    textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth()
                )
                DialogButtons(
                    confirmText = "复制全文",
                    cancelText = "关闭",
                    onConfirm = {
                        close {
                            copyTextToClipboard(context, "卡片报告 JSON", uiState.latestReportJson)
                            showRawJsonDialog = false
                        }
                    },
                    onCancel = { close { showRawJsonDialog = false } }
                )
            }
        }
    }

}

@Composable
private fun BeautifiedRadarReadHeroCard(
    extConnected: Boolean,
    extName: String,
    extSupportsLf: Boolean,
    onAutoRead: () -> Unit,
    onPollExternal: () -> Unit,
    onScanExternalLf: () -> Unit,
    onRunSelfLoopbackDemo: () -> Unit
) {
    val colors = ZeroTheme.colors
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

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(104.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = pulseAlpha))
                )
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(colors.accent, colors.accent.copy(alpha = 0.78f))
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
                style = ZeroTheme.typography.headline,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                color = colors.content
            )

            Text(
                text = "自动优先提取卡片内的应用直达、支付宝碰一碰、Wi-Fi 密码、网址名片与交通/银联卡语义信息，底层硬件参数按需展示。",
                style = ZeroTheme.typography.caption,
                color = colors.contentMuted,
                textAlign = TextAlign.Center
            )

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
                    // 主按钮：一键自动读卡，无需手动选卡型，软件自动识别高频/低频
                    Button(
                        onClick = onAutoRead,
                        variant = ButtonVariant.Primary,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("读卡（自动识别卡型）")
                    }
                    // 次要：手动指定高频 / 低频（高级用）
                    TextButton(
                        text = "高频",
                        onClick = onPollExternal,
                        minHeight = 36.dp
                    )
                    if (extSupportsLf) {
                        TextButton(
                            text = "低频ID",
                            onClick = onScanExternalLf,
                            minHeight = 36.dp
                        )
                    }
                } else {
                    Button(
                        onClick = onRunSelfLoopbackDemo,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("无卡预览：体验读卡解析效果")
                    }
                }
            }
        }
    }
}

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
    val colors = ZeroTheme.colors
    val catCode = uiState.latestClassificationEvidence?.categoryCode ?: CardProductClassifier.classifyInspectedReport(report)
    val transit = report.transitCardInfo
    val activeAlipayInfo = uiState.latestDecodedAlipayRing?.takeIf { catCode == "ALIPAY_TOUCH" }
    val hasRichSemanticContent = report.ndefRecords.isNotEmpty() || transit != null || activeAlipayInfo != null
    var expandHardwareParams by remember(report.uidHex, report.timestampMs) {
        mutableStateOf(!hasRichSemanticContent)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SkeuomorphicNfcCard(
            title = CardProductClassifier.deriveSemanticPrimaryTitle(report),
            uidFormatted = report.uidColonHex,
            categoryCode = catCode,
            subtitle = CardProductClassifier.deriveSemanticSubtitle(report),
            extraBadgeRight = report.cardModelDetailZh.take(14),
            balanceText = transit?.balanceYuanFormatted,
            isEmulatingNow = uiState.activeEmulationTier != EmulationActiveTier.NONE,
            footerActions = {
                if (transit == null) {
                    Button(
                        onClick = onInstantEmulate,
                        minHeight = 32.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Outlined.Contactless, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("标签仿真", fontSize = 12.sp)
                    }
                    TextButton(
                        text = "一键克隆",
                        onClick = onCloneCard,
                        minHeight = 32.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        textStyle = ZeroTheme.typography.caption
                    )
                }
                if (report.ndefRecords.isNotEmpty()) {
                    Button(
                        onClick = onSelfTapTest,
                        minHeight = 32.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Outlined.FlashOn, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("本地回放执行", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onBindAlias, minHeight = 30.dp, minWidth = 30.dp) {
                    Icon(Icons.Outlined.Edit, contentDescription = "修改备注名", tint = Color.White)
                }
            }
        )

        // 真实卡型与读写能力：明确展示芯片真实类型（非猜测）及可读/可写状态
        CardIdentityAndCapabilitySection(report = report)

        activeAlipayInfo?.let { alipayInfo ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.FlashOn, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("立即唤起支付宝")
                        }
                        Button(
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

        if (report.ndefRecords.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                            val fallbackUrl = rec.fallbackDownloadUrl?.trim().orEmpty()
                                            if (fallbackUrl.isNotBlank()) {
                                                val openedFallback = runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                                    true
                                                }.getOrDefault(false)
                                                if (openedFallback) {
                                                    Toast.makeText(context, "本机未安装 ${rec.packageName}，已自动打开补充下载链接", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "补充下载链接格式无效：$fallbackUrl", Toast.LENGTH_SHORT).show()
                                                }
                                            } else {
                                                Toast.makeText(context, "本机未安装 ${rec.packageName} 或无法处理该深链", Toast.LENGTH_SHORT).show()
                                            }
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
                                    is NdefRecordModel.GeoLocation -> {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${rec.latitude},${rec.longitude}?q=${rec.latitude},${rec.longitude}(${Uri.encode(rec.label.ifBlank { "NFC位置" })})")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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

        if (transit != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "${transit.cardBrandZh} · ${transit.cityNameZh}",
                        subtitle = "卡号: ${transit.cardNumber} | 有效期: ${transit.issueDate} ~ ${transit.expiryDate}",
                        icon = Icons.Outlined.DirectionsSubway
                    )
                    if (transit.gateRecords.isNotEmpty()) {
                        Text("最近进出站闸机记录", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                        transit.gateRecords.take(4).forEach { g ->
                            Text(
                                text = "• [${g.gateStatusZh}] ${g.timestampFormatted} · 站点/终端 ${g.stationOrGateHex}",
                                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily)
                            )
                        }
                    }
                    if (transit.recentTransactions.isNotEmpty()) {
                        Text("最近乘车/充值消费明细 (${transit.recentTransactions.size} 笔)", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                        transit.recentTransactions.forEach { tx ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "#${tx.seqNumber} ${tx.txTypeZh} · ${tx.timestampFormatted}",
                                    style = ZeroTheme.typography.caption
                                )
                                Text(
                                    text = tx.amountYuanText,
                                    style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = colors.accent
                                )
                            }
                        }
                    }
                    AccentBanner(text = transit.highRiskWarningZh, danger = true, compact = true)
                }
            }
        } else if (!report.transitOrAppHintZh.isNullOrBlank()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(
                        title = "金融 / 行业智能卡识别结果",
                        subtitle = "已自动加入卡包对应分类组",
                        icon = Icons.Outlined.CreditCard
                    )
                    CopyableParamRow("应用与发卡组织", report.transitOrAppHintZh, monospace = false)
                }
            }
        }

        uiState.latestClassificationEvidence?.let { ev ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Verified, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "已归入卡包：${ev.categoryNameZh}",
                            style = ZeroTheme.typography.label,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = ev.priorityLayer,
                            style = ZeroTheme.typography.caption,
                            color = colors.accent
                        )
                    }
                    Text(
                        text = ev.matchedBasisZh,
                        style = ZeroTheme.typography.caption,
                        color = colors.contentMuted
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (report.ndefRecords.isNotEmpty()) {
                            ZeroActionChip(label = "HCE 碰一碰分享", onClick = onShareHce)
                        }
                        ZeroActionChip(label = "导入 Gen4 魔术卡", onClick = onFillToGen4)
                        ZeroActionChip(label = "完整 JSON 报告", onClick = onShowRawJson)
                    }
                }
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandHardwareParams = !expandHardwareParams },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Memory,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "底层射频与硬件技术参数",
                            style = ZeroTheme.typography.label,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "UID ${report.uidHex} · ${report.cardModelDetailZh} · 点击${if (expandHardwareParams) "收起" else "展开详情"}",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = if (expandHardwareParams) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = colors.contentMuted
                    )
                }

                if (expandHardwareParams) {
                    HorizontalDivider()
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
                        AccentBanner(text = assess.explanationZh, compact = true)
                    }

                    if (report.sectorAuthSummaries.isNotEmpty()) {
                        val readableCnt = report.sectorAuthSummaries.count { it.readable }
                        val keyACnt = report.sectorAuthSummaries.count { !it.matchedKeyA.isNullOrBlank() }
                        val keyBCnt = report.sectorAuthSummaries.count { !it.matchedKeyB.isNullOrBlank() }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "M1 扇区密钥状态 (可读 $readableCnt / ${report.sectorAuthSummaries.size} · KeyA 命中 $keyACnt · KeyB 命中 $keyBCnt)",
                            style = ZeroTheme.typography.label,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "小方块=扇区 · 绿=读取成功 红=失败 · ✓=密钥已获取 ✗=未破解 · A/B=Key A/Key B",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted,
                            fontSize = 10.sp
                        )
                        if (readableCnt == 0) {
                            Text(
                                text = "提示：本软件遵循 0 内置密钥铁律，请前往「M1与魔术卡」页导入文件密钥或切换自定义密钥模式后再读取加密扇区。",
                                style = ZeroTheme.typography.caption,
                                color = colors.contentMuted
                            )
                        }
                        report.sectorAuthSummaries.chunked(4).forEach { rowSecs ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowSecs.forEach { sec ->
                                    val keyAGotten = !sec.matchedKeyA.isNullOrBlank()
                                    val keyBGotten = !sec.matchedKeyB.isNullOrBlank()
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (sec.readable) colors.success.copy(alpha = 0.16f)
                                                else colors.danger.copy(alpha = 0.14f)
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (sec.readable) colors.success.copy(alpha = 0.5f) else colors.danger.copy(alpha = 0.5f),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .padding(6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "S${sec.sectorIndex}",
                                                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = if (sec.readable) colors.success else colors.danger
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                KeyStatusBadge(label = "A", gotten = keyAGotten, colors = colors)
                                                KeyStatusBadge(label = "B", gotten = keyBGotten, colors = colors)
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
}

/** 扇区密钥获取状态徽章：✓ 蓝绿色=已破解获取，✗ 红色=未破解 */
@Composable
private fun KeyStatusBadge(label: String, gotten: Boolean, colors: ZeroColors) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(if (gotten) colors.success else colors.danger)
        ) {
            Text(
                text = if (gotten) "✓" else "✗",
                style = ZeroTheme.typography.caption,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = androidx.compose.ui.graphics.Color.White
            )
        }
        Text(
            text = label,
            style = ZeroTheme.typography.caption,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (gotten) colors.success else colors.danger
        )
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
    val colors = ZeroTheme.colors
    val iconAndAction: Pair<androidx.compose.ui.graphics.vector.ImageVector, String?> = when (rec) {
        is NdefRecordModel.AppLaunch -> Icons.Outlined.Apps to "打开应用"
        is NdefRecordModel.Url -> Icons.Outlined.Share to "打开网页"
        is NdefRecordModel.SmartPoster -> Icons.Outlined.Share to "打开海报链接"
        is NdefRecordModel.WifiNetwork -> Icons.Outlined.Wifi to "复制密码"
        is NdefRecordModel.PhoneCall -> Icons.Outlined.Call to "拨打电话"
        is NdefRecordModel.GeoLocation -> Icons.Outlined.Place to "地图定位"
        is NdefRecordModel.MapNavigation -> Icons.Outlined.Place to "开始导航"
        is NdefRecordModel.CustomLocationUri -> Icons.Outlined.Bolt to "触发指令"
        else -> Icons.Outlined.ContentCopy to null
    }
    val icon = iconAndAction.first
    val actionText = iconAndAction.second

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.outline.copy(alpha = 0.20f))
            .padding(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#${index + 1} · ${rec.categoryTitleZh}",
                        style = ZeroTheme.typography.label,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (rec is NdefRecordModel.WifiNetwork) {
                            "热点: ${rec.ssid}  |  密码: ${rec.password.ifBlank { "(免密开放网络)" }}  |  ${rec.authType.name}"
                        } else {
                            rec.summaryZh
                        },
                        style = ZeroTheme.typography.caption,
                        color = colors.contentMuted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (actionText != null) {
                    TextButton(
                        text = actionText,
                        onClick = onRunSelfTapSingle,
                        variant = ButtonVariant.Primary,
                        minHeight = 30.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        textStyle = ZeroTheme.typography.caption
                    )
                } else {
                    IconButton(
                        onClick = { copyTextToClipboard(context, rec.categoryTitleZh, rec.summaryZh) },
                        minHeight = 30.dp,
                        minWidth = 30.dp
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "复制", modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (rec is NdefRecordModel.ExternalType &&
                rec.domain.equals("nfctoolbox.cn", true) &&
                rec.type.equals("encnote", true)
            ) {
                Button(
                    onClick = { onDecryptCapsule(rec) },
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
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
fun QuickToolsGridCard(
    onOpenSubTool: (SubToolRoute) -> Unit,
    onSwitchTab: (MainNavTab) -> Unit,
    onStartClone: () -> Unit,
    onStartRfBenchmark: () -> Unit,
    onOpenReverseNumber: () -> Unit
) {
    val colors = ZeroTheme.colors
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("高频实验室与核心专板", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    "0 内置密钥 · 真机射频",
                    style = ZeroTheme.typography.caption,
                    color = colors.accent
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
                ZeroActionChip(label = "喷码反推 UID", leadingIcon = Icons.Outlined.Pin, onClick = onOpenReverseNumber)
                ZeroActionChip(label = "天线甜区压测", leadingIcon = Icons.Outlined.Speed, onClick = onStartRfBenchmark)
                ZeroActionChip(label = "HEX/CRC 计算", leadingIcon = Icons.Outlined.Calculate, onClick = { onOpenSubTool(SubToolRoute.HEX_CRC_CALCULATOR) })
                ZeroActionChip(label = "11大外设连接", leadingIcon = Icons.Outlined.Usb, onClick = { onSwitchTab(MainNavTab.HARDWARE_VAULT) })
            }
        }
    }
}

@Composable
fun QuickEntryTile(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (highlight) colors.accentContainer else colors.outline.copy(alpha = 0.22f))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlight) colors.onAccentContainer else colors.accent,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = ZeroTheme.typography.label,
                fontWeight = FontWeight.Bold,
                color = if (highlight) colors.onAccentContainer else colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = ZeroTheme.typography.caption,
                color = if (highlight) colors.onAccentContainer.copy(alpha = 0.8f) else colors.contentMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun LiveEmulationStripCard(
    slots: List<EmulationCardSlotEntity>,
    runMode: CardEmulationRunMode,
    readerPausedForEmulation: Boolean,
    activeTier: EmulationActiveTier,
    rfFieldOn: Boolean,
    rfFieldCount: Int,
    hceApduLogs: List<HceApduLogEntry>,
    virtualWritableMode: Boolean,
    receivedVirtualCount: Int,
    onSelectRunMode: (CardEmulationRunMode) -> Unit,
    onReplaySlot: (EmulationCardSlotEntity, Boolean) -> Unit,
    onEmulateSlot: (EmulationCardSlotEntity) -> Unit,
    onStopEmulation: () -> Unit,
    onClearHceLogs: () -> Unit,
    onDeleteSlot: (Long) -> Unit,
    onToggleVirtualTarget: (Boolean) -> Unit,
    onOpenChipDiag: () -> Unit
) {
    val colors = ZeroTheme.colors
    var showApduLogPanel by remember { mutableStateOf(false) }

    ListCardSafeWrapper {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Contactless, contentDescription = null, tint = colors.accent)
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("双引擎卡片模拟中枢 (本地回放 / 标签仿真)", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (readerPausedForEmulation || activeTier != EmulationActiveTier.NONE) {
                            "● 正在被动监听仿真：${activeTier.labelZh} · 感应 $rfFieldCount 次${if (rfFieldOn) " (场强激励中!)" else ""}"
                        } else {
                            "主动读卡轮询就绪 · 点击卡槽可执行本地回放或开启对外标签仿真"
                        },
                        style = ZeroTheme.typography.caption,
                        color = if (readerPausedForEmulation || activeTier != EmulationActiveTier.NONE) colors.accent else colors.contentMuted
                    )
                }
                if (readerPausedForEmulation || activeTier != EmulationActiveTier.NONE) {
                    TextButton(
                        text = "停止仿真·恢复读卡",
                        onClick = onStopEmulation,
                        variant = ButtonVariant.Primary,
                        minHeight = 30.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        textStyle = ZeroTheme.typography.caption
                    )
                } else {
                    TextButton(
                        text = "权限诊断",
                        onClick = onOpenChipDiag,
                        minHeight = 30.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        textStyle = ZeroTheme.typography.caption
                    )
                }
            }

            SegmentedTabs(
                labels = listOf(
                    "① 本地回放 (本机免卡触发)",
                    "② 标签仿真 (对外刷卡/碰手机)"
                ),
                selectedIndex = if (runMode == CardEmulationRunMode.LOCAL_REPLAY) 0 else 1,
                onSelected = { idx ->
                    onSelectRunMode(if (idx == 0) CardEmulationRunMode.LOCAL_REPLAY else CardEmulationRunMode.TAG_EMULATION)
                },
                modifier = Modifier.fillMaxWidth()
            )

            AccentBanner(
                text = if (runMode == CardEmulationRunMode.LOCAL_REPLAY) {
                    "【本地回放】：无需第二台手机或实体卡，点击已存卡槽即可在本机还原完整卡片详情，并一键触发打开应用、网页、Wi-Fi 或自动化场景。"
                } else {
                    "【标签仿真】：自动暂停主动读卡轮询并切入射频被动监听态！含 NDEF 数据的卡片（Wi-Fi/名片/收款贴/应用）免权限即可被外部手机或读卡器碰一碰秒读；纯门禁固定 UID 配合 Android 15+ Shizuku 或 Root 生效。"
                },
                compact = true
            )

            if (slots.isEmpty()) {
                Text(
                    "暂无模拟卡槽：贴卡读取任意卡片后点击「标签仿真」，或在「卡包分类」中将已读卡片加入模拟槽即可在此一键调用。",
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    slots.forEach { slot ->
                        val hasNdef = slot.hceNdefHex.isNotBlank() || slot.ndefRecordsJson.isNotBlank()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (slot.isActive && (readerPausedForEmulation || activeTier != EmulationActiveTier.NONE)) {
                                        colors.accentContainer
                                    } else {
                                        colors.outline.copy(alpha = 0.20f)
                                    }
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (hasNdef) Icons.Outlined.WifiTethering else Icons.Outlined.CreditCard,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    CapabilityBadge("已存·可写", colors.success, true)
                                    Spacer(Modifier.width(6.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = slot.slotName,
                                            style = ZeroTheme.typography.label,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "UID ${slot.uidHex} · SAK 0x%02X · %s".format(
                                                slot.sakByte,
                                                if (hasNdef) "含 NDEF 载荷 (${slot.hceNdefHex.length / 2}B)" else "纯卡号 UID"
                                            ),
                                            style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                                            color = colors.contentMuted
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteSlot(slot.id) },
                                        minHeight = 26.dp,
                                        minWidth = 26.dp
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除卡槽", modifier = Modifier.size(16.dp))
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (runMode == CardEmulationRunMode.LOCAL_REPLAY) {
                                        TextButton(
                                            text = "载入卡片详情",
                                            onClick = { onReplaySlot(slot, false) },
                                            minHeight = 30.dp,
                                            modifier = Modifier.weight(1f),
                                            insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            textStyle = ZeroTheme.typography.caption
                                        )
                                        if (hasNdef) {
                                            TextButton(
                                                text = "本地立即执行动作",
                                                onClick = { onReplaySlot(slot, true) },
                                                variant = ButtonVariant.Primary,
                                                minHeight = 30.dp,
                                                modifier = Modifier.weight(1f),
                                                insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                textStyle = ZeroTheme.typography.caption
                                            )
                                        }
                                    } else {
                                        TextButton(
                                            text = if (slot.isActive && readerPausedForEmulation) "正在对外仿真中 (点击重发)" else "开启对外标签仿真",
                                            onClick = { onEmulateSlot(slot) },
                                            variant = ButtonVariant.Primary,
                                            minHeight = 30.dp,
                                            modifier = Modifier.weight(1f),
                                            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            textStyle = ZeroTheme.typography.caption
                                        )
                                        TextButton(
                                            text = "本地查看",
                                            onClick = { onReplaySlot(slot, false) },
                                            minHeight = 30.dp,
                                            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            textStyle = ZeroTheme.typography.caption
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (hceApduLogs.isNotEmpty() || readerPausedForEmulation) {
                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showApduLogPanel = !showApduLogPanel },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "实时外部读卡 APDU 交互监控 (${hceApduLogs.size} 帧)",
                        style = ZeroTheme.typography.caption,
                        fontWeight = FontWeight.Bold,
                        color = colors.accent,
                        modifier = Modifier.weight(1f)
                    )
                    if (hceApduLogs.isNotEmpty()) {
                        Text(
                            text = "清空",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted,
                            modifier = Modifier
                                .clickable { onClearHceLogs() }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Icon(
                        imageVector = if (showApduLogPanel) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (showApduLogPanel) {
                    if (hceApduLogs.isEmpty()) {
                        Text(
                            "监听中：请将另一台开启 NFC 的手机或读卡器贴近本机背面天线区，握手报文将实时滚动显示...",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                    } else {
                        hceApduLogs.take(8).forEach { log ->
                            Text(
                                text = "[${log.timeFormatted}] ${log.stepTitleZh}\n  C-APDU: ${log.commandHex} -> R-APDU: ${log.responseHex.take(24)}${if (log.responseHex.length > 24) "..." else ""}",
                                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                                color = colors.contentMuted
                            )
                        }
                    }
                }
            }

            HorizontalDivider()
            SwitchPreference(
                title = "本机变身「虚拟空白靶卡」抓包接收${if (receivedVirtualCount > 0) " ($receivedVirtualCount)" else ""}",
                summary = "允许其他手机或写卡器向本机发送 NDEF 写入报文并实时抓包解析",
                checked = virtualWritableMode,
                onCheckedChange = onToggleVirtualTarget,
                insideMargin = PaddingValues(vertical = 4.dp)
            )
        }
    }
}

// ============================================================
// 读取页：真实卡型与读写能力
// ============================================================

@Composable
private fun CapabilityBadge(text: String, color: Color, active: Boolean) {
    val colors = ZeroTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(color.copy(alpha = if (active) 0.20f else 0.08f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = ZeroTheme.typography.caption,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) color else colors.contentMuted
        )
    }
}

@Composable
private fun CardIdentityAndCapabilitySection(report: TagInspectionReport) {
    val colors = ZeroTheme.colors
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Contactless, contentDescription = null, tint = colors.accent)
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("真实卡型与读写能力", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Text(
                        "依据芯片应答 ATQA/SAK/ATS 与厂商出厂数据判定，非猜测",
                        style = ZeroTheme.typography.caption,
                        color = colors.contentMuted
                    )
                }
            }

            Row(verticalAlignment = Alignment.Top) {
                Text("真实卡型", style = ZeroTheme.typography.caption, color = colors.contentMuted, modifier = Modifier.width(62.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(report.tagFamily.displayNameZh, style = ZeroTheme.typography.title, fontWeight = FontWeight.Bold, color = colors.content)
                    if (report.cardModelDetailZh.isNotBlank()) {
                        Text(report.cardModelDetailZh, style = ZeroTheme.typography.caption, color = colors.contentMuted)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("读写能力", style = ZeroTheme.typography.caption, color = colors.contentMuted, modifier = Modifier.width(62.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CapabilityBadge("可读", colors.success, report.isReadable)
                    CapabilityBadge("可写", colors.accent, report.isWritable)
                    CapabilityBadge("只读锁死", colors.danger, report.isReadOnlyLocked)
                    CapabilityBadge("空卡", colors.contentMuted, report.isEmptyCard)
                    CapabilityBadge("NDEF", colors.accentContainer, report.isNdefFormatted)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("UID", style = ZeroTheme.typography.caption, color = colors.contentMuted, modifier = Modifier.width(62.dp))
                Text(report.uidColonHex, style = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily), color = colors.content, fontSize = 13.sp)
            }
            if (report.manufacturerNameZh.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("厂商", style = ZeroTheme.typography.caption, color = colors.contentMuted, modifier = Modifier.width(62.dp))
                    Text(report.manufacturerNameZh, style = ZeroTheme.typography.caption, color = colors.content)
                }
            }
            if (report.readableRegionsZh.isNotBlank() || report.writableRegionsZh.isNotBlank()) {
                Row(verticalAlignment = Alignment.Top) {
                    Text("范围", style = ZeroTheme.typography.caption, color = colors.contentMuted, modifier = Modifier.width(62.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        if (report.readableRegionsZh.isNotBlank())
                            Text(report.readableRegionsZh, style = ZeroTheme.typography.caption, color = colors.content)
                        if (report.writableRegionsZh.isNotBlank())
                            Text(report.writableRegionsZh, style = ZeroTheme.typography.caption, color = colors.content)
                    }
                }
            }
        }
    }
}

// ============================================================
// 读取页：扇区内容与彩色字节可视化（LazyColumn 优化，避免卡顿）
// ============================================================

@Composable
private fun SectorContentHexSection(report: TagInspectionReport, dump: MifareCardDump?) {
    val colors = ZeroTheme.colors
    val dumpSectors = dump?.sectors
    val hasMifare = report.sectorAuthSummaries.isNotEmpty() || dumpSectors != null

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(12.dp)) {
            SectionHeader(
                title = "扇区内容与字节可视化",
                subtitle = when {
                    dumpSectors != null -> "${dumpSectors.size} 扇区 · 每块 16 字节按语义着色（小方块）"
                    report.sectorAuthSummaries.isNotEmpty() -> "扇区认证拓扑（执行全扇区转储后显示彩色字节）"
                    else -> "该卡型内存映射概览"
                },
                icon = Icons.Outlined.Memory
            )

            if (!hasMifare) {
                val mem = report.memoryInfo
                CopyableParamRow("总容量", "${mem.totalBytes} 字节")
                CopyableParamRow("可用容量", "${mem.usableBytes} 字节")
                CopyableParamRow("已用", "${mem.usedBytes} 字节")
                CopyableParamRow("剩余", "${mem.freeBytes} 字节")
                if (mem.sectorCount > 0) CopyableParamRow("扇区数", "${mem.sectorCount}")
                if (mem.blockOrPageCount > 0) CopyableParamRow("块/页数", "${mem.blockOrPageCount}")
                return@Column
            }

            if (report.sectorAuthSummaries.isNotEmpty()) {
                val readableCnt = report.sectorAuthSummaries.count { it.readable }
                Text(
                    "扇区认证：$readableCnt / ${report.sectorAuthSummaries.size} 扇区可读 · 颜色含义见下方字节块",
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
                report.sectorAuthSummaries.chunked(4).forEach { rowSecs ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowSecs.forEach { sec ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.outline.copy(alpha = 0.18f))
                                    .padding(6.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("S${sec.sectorIndex}", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold, color = colors.content, fontSize = 11.sp)
                                        Spacer(Modifier.weight(1f))
                                        CapabilityBadge("读", colors.success, sec.readable)
                                        CapabilityBadge("写", colors.accent, sec.writableDataBlocks)
                                    }
                                    if (sec.accessDescriptionZh.isNotBlank()) {
                                        Text(sec.accessDescriptionZh, style = ZeroTheme.typography.caption, color = colors.contentMuted, fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (dumpSectors != null) {
                Text("字节块可视化（小方块按字节语义着色）", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold, color = colors.content)
                // 用 LazyColumn + 限定高度渲染大量字节块，避免一次性组合造成卡顿与无限高度测量
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 720.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    dumpSectors.forEachIndexed { secIdx, sec ->
                        item(key = "sec_$secIdx") {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("扇区 ${sec.sectorIndex}（${sec.blocks.size} 块）", style = ZeroTheme.typography.caption, color = colors.contentMuted, fontSize = 11.sp)
                                sec.blocks.forEachIndexed { blkIdx, blockHex ->
                                    val spans: List<HighlightedByteSpan> = remember(sec.sectorIndex, blkIdx, blockHex, report.uidByteLength) {
                                        blockHex?.let {
                                            DumpByteSyntaxHighlighter.highlightMifareBlock(sec.sectorIndex, blkIdx, 4, it, report.uidByteLength)
                                        } ?: emptyList()
                                    }
                                    HighlightedHexBlockRow(
                                        blockLabel = "B$blkIdx",
                                        spans = spans,
                                        rawHexFallback = blockHex
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Text("提示：前往「M1与魔术卡」页执行全扇区转储后，此处将展示每块彩色字节可视化。", style = ZeroTheme.typography.caption, color = colors.contentMuted, fontSize = 10.sp)
            }
        }
    }
}

// ============================================================
// 读取页：写入外接设备卡槽（2 槽 × 8 位 = 16 卡位）
// ============================================================

@Composable
private fun DeviceSlotCell(
    modifier: Modifier,
    flatIndex: Int,
    slot: HardwareEmulatorSlotInfo?,
    hasCard: Boolean,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    val occupied = slot != null
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (occupied) colors.accentContainer else colors.outline.copy(alpha = 0.16f))
            .then(if (hasCard && !occupied) Modifier.clickable { onClick() } else Modifier)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("#$flatIndex", style = ZeroTheme.typography.caption, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                color = if (occupied) colors.onAccentContainer else colors.contentMuted)
            if (occupied) {
                Text(slot.hfNickname.take(6).ifBlank { "已存" }, style = ZeroTheme.typography.caption, fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = colors.onAccentContainer)
            } else if (hasCard) {
                Text("写入", style = ZeroTheme.typography.caption, fontSize = 9.sp, color = colors.accent)
            }
        }
    }
}

@Composable
private fun DeviceSlotWriteSection(
    extConnected: Boolean,
    extName: String,
    extModelName: String,
    extSupportsLf: Boolean,
    extCapabilitySummary: String,
    hwSlots: List<HardwareEmulatorSlotInfo>,
    report: TagInspectionReport?,
    dump: MifareCardDump?,
    lfId: LfIdCardScanResult?,
    statusBannerZh: String,
    onUploadDump: (Int) -> Unit,
    onUploadLfId: (Int) -> Unit
) {
    val colors = ZeroTheme.colors
    val context = LocalContext.current
    val hasReadableCard = report != null || lfId != null
    // 设备是否具备物理卡槽：PN532 / 单频532 无硬件卡槽；变色龙/熊猫3代有
    val hasHardwareSlots = extConnected && hwSlots.isNotEmpty()

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(12.dp)) {
            SectionHeader(
                title = "外接设备卡槽",
                subtitle = if (extConnected) "已连接 $extModelName" else "未连接外接设备（532 / 变色龙 / 熊猫等）",
                icon = Icons.Outlined.Usb
            )

            // 设备能力面板：让用户清楚该设备能做什么
            if (extConnected) {
                DeviceCapabilityPanel(
                    supportsHf = true,
                    supportsLf = extSupportsLf,
                    hasHardwareSlots = hasHardwareSlots,
                    capabilitySummary = extCapabilitySummary
                )
            }

            // 内联状态反馈：写入进度与结果直接显示
            if (statusBannerZh.isNotBlank() && (statusBannerZh.contains("卡槽") || statusBannerZh.contains("写入") || statusBannerZh.contains("失败") || statusBannerZh.contains("请先") || statusBannerZh.contains("读取"))) {
                AccentBanner(
                    text = statusBannerZh,
                    danger = statusBannerZh.contains("失败") || statusBannerZh.contains("请先"),
                    compact = true
                )
            }

            if (!extConnected) {
                AccentBanner(text = "请先在「外设与专业」页连接 532 / 变色龙 / 熊猫等外接设备。", danger = true, compact = true)
                return@Column
            }

            // 无物理卡槽的设备（PN532 / 单频532）：明确提示，避免用户误以为能写卡槽
            if (!hasHardwareSlots) {
                AccentBanner(
                    text = "该设备（$extModelName）为 PN532 射频读卡器，无物理卡槽，不支持硬件卡槽模拟与写入。请使用「本地模拟卡槽」：贴卡读取后一键存入，再在此回放或对外仿真。",
                    danger = false,
                    compact = true
                )
                Text("PN532 的核心能力是**联机读卡与写卡**：读取 M1/NTAG/Ultralight/DESFire 全卡型、全扇区转储、格式化、写卡、UFUID 锁卡等，均通过读卡器直接对实体卡操作，无需卡槽。", style = ZeroTheme.typography.caption, color = colors.contentMuted, fontSize = 10.sp)
                return@Column
            }

            if (hasReadableCard) {
                val curDesc = when {
                    lfId != null -> "低频 ID 卡 ${lfId.idHex}"
                    report != null -> "${report.tagFamily.displayNameZh} · ${report.uidColonHex}"
                    else -> ""
                }
                AccentBanner(text = "当前读取的卡：$curDesc · 点击下方空卡位即可写入设备卡槽", compact = true)
            } else {
                Text("读取一张卡片后，可将其写入已连接外设的卡槽。", style = ZeroTheme.typography.caption, color = colors.contentMuted)
            }

            val occupied = remember(hwSlots) { hwSlots.associateBy { it.slotIndex1Based } }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(1, 2).forEach { slotGroup ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("卡槽 $slotGroup", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold, color = colors.content)
                            Spacer(Modifier.width(8.dp))
                            Text("8 卡位", style = ZeroTheme.typography.caption, color = colors.contentMuted)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (1..8).forEach { pos ->
                                val flatIdx = (slotGroup - 1) * 8 + pos
                                val slot = occupied[flatIdx]
                                DeviceSlotCell(
                                    modifier = Modifier.weight(1f),
                                    flatIndex = flatIdx,
                                    slot = slot,
                                    hasCard = hasReadableCard,
                                    onClick = {
                                        if (lfId != null) onUploadLfId(flatIdx)
                                        else if (report != null) onUploadDump(flatIdx)
                                        else Toast.makeText(context, "暂无可写入的已读卡片", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Text("提示：变色龙 / 熊猫3代支持物理卡槽写入与读取；PN532 无物理卡槽，请用本地模拟卡槽。", style = ZeroTheme.typography.caption, color = colors.contentMuted, fontSize = 9.sp)
        }
    }
}

// 设备能力面板：清晰展示当前连接的外设支持哪些频段与卡槽
@Composable
private fun DeviceCapabilityPanel(
    supportsHf: Boolean,
    supportsLf: Boolean,
    hasHardwareSlots: Boolean,
    capabilitySummary: String
) {
    val colors = ZeroTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.outline.copy(alpha = 0.14f))
            .padding(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("设备能力", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold, color = colors.content)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CapabilityBadge("13.56MHz 高频", colors.success, supportsHf)
                CapabilityBadge("125kHz 低频ID", colors.accent, supportsLf)
                CapabilityBadge("物理卡槽", colors.accentContainer, hasHardwareSlots)
            }
            if (capabilitySummary.isNotBlank()) {
                Text(capabilitySummary, style = ZeroTheme.typography.caption, color = colors.contentMuted, fontSize = 10.sp)
            }
        }
    }
}

// ============================================================
// 喷码反推对话框（从读取页迁移至仿真工具面板复用）
// ============================================================

@Composable
fun ReverseSurfaceDialog(
    viewModel: NfcToolboxViewModel,
    onDismiss: () -> Unit
) {
    var surfaceInput by remember { mutableStateOf("") }
    val candidates = remember(surfaceInput) {
        if (surfaceInput.trim().length >= 4) viewModel.reverseAccessCardSurfaceNumber(surfaceInput.trim())
        else emptyList()
    }
    val colors = ZeroTheme.colors
    ManagedDialog(
        onDismiss = onDismiss,
        title = "卡面喷码 <-> 物理 4B UID 反推"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "原卡遗失仅知卡面 10 位十进制 (8H10D) 或韦根 26 区号,卡号 (如 123,45678) 时，一键反推 4 字节物理 UID 与 BCC：",
                style = ZeroTheme.typography.caption,
                color = colors.contentMuted
            )
            TextField(
                value = surfaceInput,
                onValueChange = { surfaceInput = it },
                label = "输入卡面喷码 (如 2018915346 或 100,12345)",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            candidates.forEach { cand ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.outline.copy(alpha = 0.22f))
                        .padding(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(cand.ruleDescriptionZh, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                        Text(
                            "UID: ${cand.uid4Hex}  |  BCC: ${cand.bccHex}",
                            style = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                            fontSize = 13.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "设为 CUID 待写卡号",
                                onClick = {
                                    close {
                                        viewModel.configurePendingMagicUid(cand.uid4Hex)
                                        onDismiss()
                                    }
                                },
                                variant = ButtonVariant.Primary,
                                minHeight = 32.dp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "存入模拟卡包",
                                onClick = {
                                    close {
                                        viewModel.saveEmulationCardSlot("喷码反推_${cand.uid4Hex.takeLast(4)}", cand.uid4Hex)
                                        onDismiss()
                                    }
                                },
                                minHeight = 32.dp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            TextButton(
                text = "完成",
                onClick = { close { onDismiss() } },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ============================================================
// 仿真与工具面板（迁移自读取页，承载于「外设与专业」页签）
// ============================================================

@Composable
fun EmulationAndToolsPane(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit,
    onSwitchTab: (MainNavTab) -> Unit
) {
    val context = LocalContext.current
    val slots by viewModel.emulationSlots.collectAsState()
    val hceWrites by viewModel.hceReceivedVirtualWrites.collectAsState()
    val hceApduLogs by viewModel.hceApduTraceLogs.collectAsState()
    val readerPausedForEmulation by viewModel.readerPausedForEmulation.collectAsState()
    val rfField by viewModel.externalRfFieldState.collectAsState()
    var virtualWritableMode by remember { mutableStateOf(CardEmulationHceService.allowExternalWrite) }
    var showReverseSurfaceDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LiveEmulationStripCard(
                slots = slots,
                runMode = uiState.emulationRunMode,
                readerPausedForEmulation = readerPausedForEmulation,
                activeTier = uiState.activeEmulationTier,
                rfFieldOn = rfField.fieldOn,
                rfFieldCount = rfField.totalFieldOnCount,
                hceApduLogs = hceApduLogs,
                virtualWritableMode = virtualWritableMode,
                receivedVirtualCount = hceWrites.size,
                onSelectRunMode = { mode -> viewModel.setEmulationRunMode(mode) },
                onReplaySlot = { slot, runNow -> viewModel.replayEmulationSlotLocally(context, slot, runNow) },
                onEmulateSlot = { slot -> viewModel.activateEmulationCardSlot(context, slot, CardEmulationRunMode.TAG_EMULATION) },
                onStopEmulation = { viewModel.stopAllEmulationAndRestoreDefault() },
                onClearHceLogs = { viewModel.clearHceApduTraceLogs() },
                onDeleteSlot = { id -> viewModel.deleteEmulationCardSlot(id) },
                onToggleVirtualTarget = { enabled ->
                    virtualWritableMode = enabled
                    viewModel.setHceVirtualWritableTagMode(enabled)
                },
                onOpenChipDiag = { onOpenSubTool(SubToolRoute.CHIP_AND_ROOT_DIAG) }
            )
        }

        if (hceWrites.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

        item {
            QuickToolsGridCard(
                onOpenSubTool = onOpenSubTool,
                onSwitchTab = onSwitchTab,
                onStartClone = { viewModel.switchMode(ActiveTagMode.COPY_READ_SOURCE) },
                onStartRfBenchmark = { viewModel.switchMode(ActiveTagMode.RF_STABILITY_BENCHMARK) },
                onOpenReverseNumber = { showReverseSurfaceDialog = true }
            )
        }

        uiState.latestRfBenchmark?.let { bench ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(
                            title = "天线甜区与射频耦合压测报告",
                            subtitle = bench.signalGradeZh,
                            icon = Icons.Outlined.Speed
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusPillBadge(text = "成功率 ${bench.successRatePercent}% (${bench.successRounds}/${bench.totalRounds})", active = true)
                            StatusPillBadge(text = "平均 ${"%.1f".format(bench.avgLatencyMs)}ms", active = true)
                            StatusPillBadge(text = "${bench.minLatencyMs}~${bench.maxLatencyMs}ms", active = false)
                        }
                    }
                }
            }
        }
    }

    if (showReverseSurfaceDialog) {
        ReverseSurfaceDialog(viewModel = viewModel, onDismiss = { showReverseSurfaceDialog = false })
    }
}

@Composable
private fun ListCardSafeWrapper(content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), content = content)
}
