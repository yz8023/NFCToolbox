package cn.nfctoolbox.presentation.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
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
import cn.nfctoolbox.data.EmulationCardSlotEntity
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.SignatureVerifyStatus
import cn.nfctoolbox.model.TagInspectionReport
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import cn.nfctoolbox.root.CardEmulationHceService
import cn.nfctoolbox.root.EmulationActiveTier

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
        // 1. 高频核心工具宫格入口
        item {
            QuickToolsGridCard(
                onOpenSubTool = onOpenSubTool,
                onSwitchTab = onSwitchTab,
                onStartClone = { viewModel.switchMode(ActiveTagMode.COPY_READ_SOURCE) },
                onStartRfBenchmark = { viewModel.switchMode(ActiveTagMode.RF_STABILITY_BENCHMARK) },
                onOpenReverseNumber = { showReverseSurfaceDialog = true }
            )
        }

        // 2. 当前实时卡片模拟卡槽流 & HCE 虚拟靶卡开关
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

        // 3. 若虚拟靶卡抓到了外部发来的 NDEF 数据，展示抓包列表
        if (hceWrites.isNotEmpty()) {
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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

        // 4. 最近读取卡片主视图（或空状态贴卡引导）
        val report = uiState.latestReport
        if (report == null && uiState.latestLfIdScanResult == null) {
            item {
                EmptyTapPromptCard(
                    extConnected = extReader.connected,
                    extName = extReader.deviceName,
                    onPollExternal = { viewModel.triggerExternalReaderHfAction() },
                    onScanExternalLf = { viewModel.scanExternalLfIdCard() },
                    onRunSelfLoopbackDemo = {
                        viewModel.injectLoopbackDemoInspection(
                            listOf(
                                NdefRecordModel.PlainText("欢迎使用 NFC 万能工具箱（本机虚拟回环自检卡片）"),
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
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = androidx.compose.ui.graphics.Color.White),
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
                    InspectedCardHeroSection(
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

        // 5. 射频耦合压测报告（若刚跑完）
        uiState.latestRfBenchmark?.let { bench ->
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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

@Composable
private fun QuickToolsGridCard(
    onOpenSubTool: (SubToolRoute) -> Unit,
    onSwitchTab: (MainNavTab) -> Unit,
    onStartClone: () -> Unit,
    onStartRfBenchmark: () -> Unit,
    onOpenReverseNumber: () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("高频实验室与核心专板", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    "0 内置密钥 · 100% 真机射频",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickEntryTile(
                    modifier = Modifier.weight(1f),
                    title = "支付宝蓝环",
                    subtitle = "双步保序收款贴",
                    icon = Icons.Outlined.Payments,
                    highlight = true,
                    onClick = { onOpenSubTool(SubToolRoute.ALIPAY_BLUE_RING) }
                )
                QuickEntryTile(
                    modifier = Modifier.weight(1f),
                    title = "Gen4 魔术卡",
                    subtitle = "0xCF 全能配置",
                    icon = Icons.Outlined.AutoFixHigh,
                    onClick = { onOpenSubTool(SubToolRoute.GEN4_ULTIMATE_GUI) }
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
                    title = "终端 CLI",
                    subtitle = "PM3/APDU 指令",
                    icon = Icons.Outlined.Terminal,
                    onClick = { onOpenSubTool(SubToolRoute.CLI_TERMINAL) }
                )
                QuickEntryTile(
                    modifier = Modifier.weight(1f),
                    title = "HEX 计算器",
                    subtitle = "CRC / 控制位",
                    icon = Icons.Outlined.Calculate,
                    onClick = { onOpenSubTool(SubToolRoute.HEX_CRC_CALCULATOR) }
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
                    onClick = { onOpenSubTool(SubToolRoute.AUTOMATION_WORKFLOW) },
                    leadingIcon = { Icon(Icons.Outlined.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("条件工作流") }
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
    var showAddSlotDialog by remember { mutableStateOf(false) }

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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
                    "贴卡读取任意门禁/标签后点击「立即实时模拟」，卡槽将自动固定在此，亦支持下拉状态栏快捷磁贴切卡。",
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
                            label = {
                                Text("${slot.slotName} (${slot.uidHex})")
                            },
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

    if (showAddSlotDialog) {
        AlertDialog(onDismissRequest = { showAddSlotDialog = false }, confirmButton = {}, title = { Text("") })
    }
}

@Composable
private fun EmptyTapPromptCard(
    extConnected: Boolean,
    extName: String,
    onPollExternal: () -> Unit,
    onScanExternalLf: () -> Unit,
    onRunSelfLoopbackDemo: () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Icon(
                    imageVector = Icons.Outlined.Nfc,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(18.dp).size(42.dp)
                )
            }
            Text(
                text = if (extConnected) "已连接外设 $extName，可贴手机背面或放外设线圈读取"
                else "请将 NFC 卡片贴近手机背面天线区",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "支持 M1 (Mini/1K/4K) · NTAG210~424 DNA · 全国交通一卡通/八达通余额明细 · 银联/EMV 脱敏解析 · 支付宝碰一碰 · DESFire · ISO15693",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                        Text("无卡体验：注入本机虚拟 NTAG215 自检")
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectedCardHeroSection(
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
    val catCode = uiState.latestClassificationEvidence?.categoryCode ?: "ACCESS_DOOR"
    val transit = report.transitCardInfo

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. 拟物化主卡片展示
        SkeuomorphicNfcCard(
            title = report.cardAlias ?: report.cardModelDetailZh,
            uidFormatted = report.uidColonHex,
            categoryCode = catCode,
            subtitle = buildString {
                append("厂商: ${report.manufacturerNameZh}")
                report.atqaHex?.let { append(" · ATQA=$it") }
                report.sakHex?.let { append(" · SAK=$it") }
                report.ntagHardwareCounter?.let { append(" · 刷卡计数=$it") }
            },
            extraBadgeRight = report.signatureStatus.takeIf { it != SignatureVerifyStatus.NOT_SUPPORTED }?.let {
                if (it == SignatureVerifyStatus.GENUINE_NXP) "NXP正品验签✓" else "兼容/克隆卡"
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
                        Text("本机自刷实测", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onBindAlias, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.Edit, contentDescription = "备注名", tint = androidx.compose.ui.graphics.Color.White)
                }
            }
        )

        // 2. 六层标准分类证据条 + 快捷联动动作
        uiState.latestClassificationEvidence?.let { ev ->
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "自动归类：${ev.categoryNameZh} (${ev.priorityLayer} · ${ev.ruleId})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "${ev.matchedBasisZh}\n依据标准：${ev.standardReference}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = onFillToGen4, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                            Text("提取参数至 Gen4 GUI", fontSize = 12.sp)
                        }
                        if (uiState.latestDecodedAlipayRing != null || catCode == "ALIPAY_TOUCH") {
                            Button(onClick = onExtractToAlipay, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                                Text("提取蓝环模板并换码", fontSize = 12.sp)
                            }
                        }
                        if (report.ndefRecords.isNotEmpty()) {
                            OutlinedButton(onClick = onShareHce, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                                Text("HCE 碰一碰分享", fontSize = 12.sp)
                            }
                        }
                        TextButton(onClick = onShowRawJson) {
                            Text("导出 JSON", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 3. 交通一卡通 / 金融卡深度只读账单视图
        if (transit != null) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                }
            }
        }

        // 4. 物理参数、韦根喷码与多扇区评估详情
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionHeader(title = "射频硬件参数与编码换算", icon = Icons.Outlined.Memory)
                CopyableParamRow("正向 UID (Hex)", report.uidHex)
                if (!report.wiegandReverse10D.isNullOrBlank() || !report.wiegandForward10D.isNullOrBlank()) {
                    CopyableParamRow(
                        "门禁十进制喷码 (反序8H10D / 正序10D)",
                        "反序8H10D=${report.wiegandReverse10D ?: "--"}  |  正序10D=${report.wiegandForward10D ?: "--"}"
                    )
                }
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
            }
        }

        // 5. 已解析 NDEF 记录列表（支持一键解锁私密胶囊）
        if (report.ndefRecords.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "NDEF 数据记录 (${report.ndefRecords.size} 条)",
                        subtitle = report.dataFormatZh,
                        icon = Icons.Outlined.Description
                    )
                    report.ndefRecords.forEachIndexed { index, rec ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            CopyableParamRow(
                                label = "Record #$index · ${rec.categoryTitleZh}",
                                value = rec.summaryZh,
                                monospace = false
                            )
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
            }
        }

        // 6. M1 扇区认证概览矩阵
        if (report.sectorAuthSummaries.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val readableCnt = report.sectorAuthSummaries.count { it.readable }
                    SectionHeader(
                        title = "M1 扇区认证拓扑 ($readableCnt / ${report.sectorAuthSummaries.size} 扇区可读)",
                        subtitle = if (readableCnt == 0) "提示：本软件遵循 0 内置密钥铁律，请前往「M1·魔术」页导入您自己的密钥后再读卡" else report.readableRegionsZh,
                        icon = Icons.Outlined.GridView
                    )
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
