package cn.nfctoolbox.presentation.ui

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
import cn.nfctoolbox.external.*
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme

@Composable
fun ExternalHardwareAndSystemScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=外设连接&变色龙槽, 1=Pixl.js&自定义机组&算密桥接, 2=系统导航&保险箱&专家设置

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            SegmentedTabs(
                labels = listOf("外设连接·卡槽", "Pixl·机组·算密", "专业专题索引"),
                selectedIndex = subTab,
                onSelected = { subTab = it },
                modifier = Modifier.fillMaxWidth()
            )
        }

        when (subTab) {
            0 -> ExternalReaderAndSlotsPane(viewModel, uiState)
            1 -> PixlCustomProfileAndSolverPane(viewModel, uiState)
            2 -> SystemHubOverviewPane(viewModel, uiState, onOpenSubTool)
        }
    }
}

@Composable
private fun ExternalReaderAndSlotsPane(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val colors = ZeroTheme.colors
    val connected by viewModel.connectedExternalReader.collectAsState()
    val discovered by viewModel.discoveredExternalDevices.collectAsState()
    val quickList by viewModel.quickConnectDevices.collectAsState()
    val hwSlots by viewModel.externalHardwareSlots.collectAsState()
    val probeReport by viewModel.externalAutoProbeReport.collectAsState()

    var selectedLfFormat by remember { mutableStateOf(LfIdCardFormat.EM410X_125KHZ) }
    var t5577HexInput by remember { mutableStateOf("") }
    var showSupportedModelsDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = if (connected.connected) "已连接：${connected.deviceName}" else "11 大预设外设 + GP3 全系 + OTG/BLE 中心",
                        subtitle = if (connected.connected) {
                            "固件=${connected.firmwareVersion} · ${connected.currentModeZh}" +
                                (connected.batteryPercent?.let { " · 电量 $it%" }.orEmpty())
                        } else {
                            "支持 532 / 532Pro / 熊猫全系 / GP3 / 654 / ACR122U / 变色龙 / Chameleon Ultra / Pixl.js"
                        },
                        icon = Icons.Outlined.Usb,
                        trailing = {
                            ZeroActionChip(label = "机型目录", onClick = { showSupportedModelsDialog = true })
                        }
                    )

                    probeReport?.let { p ->
                        Text(
                            text = "握手证据：${p.handshakeEvidenceZh}",
                            style = ZeroTheme.typography.caption,
                            color = colors.accent
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.autoDetectAndConnectExternalReader(scanBleIfNoneAttached = true) },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.BluetoothSearching, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("一键自动探测连接")
                        }
                        if (connected.connected) {
                            TextButton(
                                text = "断开",
                                onClick = { viewModel.disconnectExternalReader() }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = "刷新 OTG / 已配对",
                            onClick = { viewModel.refreshUsbAndPairedExternalReaders() },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "扫描附近 BLE",
                            onClick = { viewModel.scanBleExternalReaders(4000L) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (quickList.isNotEmpty()) {
                        Text("历史秒连设备：", style = ZeroTheme.typography.caption, color = colors.contentMuted)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickList.forEach { rec ->
                                ZeroActionChip(
                                    label = rec.displayName,
                                    onClick = { viewModel.quickConnectExternalReader(rec) }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (discovered.isNotEmpty()) {
            item {
                SectionHeader(title = "发现的外接设备 (${discovered.size} 台)", icon = Icons.Outlined.Devices)
            }
            items(discovered, key = { it.deviceId }) { dev ->
                var overrideModel by remember(dev.deviceId) { mutableStateOf<ExternalReaderModel?>(null) }
                var showModelPickerDialog by remember { mutableStateOf(false) }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.rawName.ifBlank { dev.deviceId }, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${dev.transportType.labelZh.substringBefore('(')} · 识别为 ${(overrideModel ?: dev.guessedModel).displayNameZh.substringBefore('(')}",
                                style = ZeroTheme.typography.caption,
                                color = colors.contentMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        ZeroActionChip(
                            label = "改机型",
                            onClick = { showModelPickerDialog = true }
                        )
                        TextButton(
                            text = "连接",
                            variant = ButtonVariant.Primary,
                            minHeight = 32.dp,
                            onClick = { viewModel.connectExternalReader(dev, overrideModel) }
                        )
                    }
                }

                if (showModelPickerDialog) {
                    ManagedDialog(
                        onDismiss = { showModelPickerDialog = false },
                        title = "指定外设协议机型"
                    ) {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(ExternalReaderModel.entries) { m ->
                                ZeroRadioOptionRow(
                                    label = m.displayNameZh,
                                    selected = (overrideModel ?: dev.guessedModel) == m,
                                    onClick = {
                                        overrideModel = m
                                        close { showModelPickerDialog = false }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (hwSlots.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "外设硬件模拟卡槽 (${hwSlots.size} 槽 · 支持加密全扇区模拟)",
                            subtitle = "点击卡槽立即切换激活；支持一键将当前 M1 Dump 烧录进指定卡槽",
                            icon = Icons.Outlined.ViewModule
                        )
                        hwSlots.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { slot ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (slot.isActive) colors.accentContainer
                                                else colors.outline.copy(alpha = 0.22f)
                                            )
                                            .clickable { viewModel.switchExternalHardwareActiveSlot(slot.slotIndex1Based) }
                                            .padding(10.dp)
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "Slot #${slot.slotIndex1Based}",
                                                    fontWeight = FontWeight.Bold,
                                                    style = ZeroTheme.typography.label
                                                )
                                                Spacer(Modifier.weight(1f))
                                                if (slot.isActive) {
                                                    StatusPillBadge(text = "当前激活", active = true)
                                                }
                                            }
                                            Text(
                                                text = "HF: ${slot.hfNickname.ifBlank { slot.hfTagTypeLabelZh }}\nLF: ${slot.lfNickname.ifBlank { slot.lfTagTypeLabelZh }}",
                                                style = ZeroTheme.typography.caption,
                                                maxLines = 2
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                ZeroActionChip(
                                                    label = "存M1",
                                                    onClick = { viewModel.uploadDumpToExternalHardwareSlot(slot.slotIndex1Based) }
                                                )
                                                ZeroActionChip(
                                                    label = "无限刷UID",
                                                    onClick = { viewModel.setExternalAmiiboAutoRotate(slot.slotIndex1Based, true) }
                                                )
                                            }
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
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "125kHz ~ 500kHz 低频/偏频 ID 卡读写 & T5577 烧录",
                        subtitle = "适用于 532Pro / 熊猫全系 / 654 / Chameleon Ultra / GP3 低频线圈",
                        icon = Icons.Outlined.SettingsInputAntenna
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LfIdCardFormat.entries.forEach { fmt ->
                            ZeroSelectableChip(
                                label = fmt.labelZh.substringBefore(' '),
                                selected = selectedLfFormat == fmt,
                                onClick = { selectedLfFormat = fmt }
                            )
                        }
                    }
                    Button(
                        onClick = { viewModel.scanExternalLfIdCard(selectedLfFormat) },
                        variant = ButtonVariant.Primary,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("读取低频/偏频 ID 卡") }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = t5577HexInput,
                            onValueChange = { t5577HexInput = it },
                            label = "5字节 ID 卡号 (10位 Hex)",
                            singleLine = true,
                            textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "写入 T5577",
                            variant = ButtonVariant.Primary,
                            onClick = { viewModel.writeExternalLfIdToT5577(t5577HexInput) }
                        )
                    }
                }
            }
        }
    }

    if (showSupportedModelsDialog) {
        ManagedDialog(
            onDismiss = { showSupportedModelsDialog = false },
            title = "11 大即插即用外设硬件能力矩阵"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(viewModel.supportedExternalModels) { m ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.outline.copy(alpha = 0.22f))
                                .padding(8.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(m.displayNameZh, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                                Text(m.capabilitySummaryZh, style = ZeroTheme.typography.caption, color = colors.contentMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                TextButton(
                    text = "关闭",
                    variant = ButtonVariant.Primary,
                    onClick = { close { showSupportedModelsDialog = false } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun PixlCustomProfileAndSolverPane(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val customProfiles by viewModel.userCustomReaderProfiles.collectAsState()

    var rawOpcode by remember { mutableStateOf("1000") }
    var rawPayloadHex by remember { mutableStateOf("") }
    var rawWireHex by remember { mutableStateOf("") }
    var solverUrl by remember { mutableStateOf(ExternalKeyRecoveryBridge.userConfiguredSolverEndpointUrl) }
    var showAddProfileDialog by remember { mutableStateOf(false) }

    var pixlDirInput by remember(uiState.pixlCurrentDir) { mutableStateOf(uiState.pixlCurrentDir) }

    val pickBinForPixlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()?.let { bytes ->
                val target = "${uiState.pixlCurrentDir.trimEnd('/')}/tag_${System.currentTimeMillis() % 1000}.bin"
                viewModel.uploadBinToPixlJs(target, bytes)
            }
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
                        title = "Pixl.js / Allmiibo / AmiiboLink 无线控制台",
                        subtitle = "BLE NUS VFS 磁盘管理 (E:/, I:/) · 242B 分片上传 .bin · 无限刷随机 UID",
                        icon = Icons.Outlined.FolderShared
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AmiiboLinkWorkMode.entries.forEach { mode ->
                            ZeroActionChip(
                                label = mode.labelZh,
                                onClick = { viewModel.setPixlAmiiboLinkMode(mode) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = pixlDirInput,
                            onValueChange = { pixlDirInput = it },
                            label = "VFS 路径",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "刷新目录",
                            onClick = { viewModel.refreshPixlStorageAndFolder(pixlDirInput) }
                        )
                        TextButton(
                            text = "上传.bin",
                            variant = ButtonVariant.Primary,
                            onClick = { pickBinForPixlLauncher.launch("*/*") }
                        )
                    }
                    uiState.pixlFolderEntries.forEach { entry ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(
                                if (entry.isDirectory) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${entry.name} (${entry.sizeBytes}B)",
                                style = ZeroTheme.typography.caption,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (entry.isDirectory) viewModel.refreshPixlStorageAndFolder(entry.fullPath)
                                    }
                            )
                            IconButton(
                                onClick = { viewModel.deletePixlEntry(entry.fullPath) },
                                minHeight = 24.dp,
                                minWidth = 24.dp
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除", modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "门禁侦测日志 (.mfkey32.log) & 用户自备算密桥接",
                        subtitle = "本软件不内置离线破解代码，但 100% 开放日志导出与您自建的本地 HTTP/Termux 算密服务回填",
                        icon = Icons.Outlined.Hub
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.pullExternalReaderDetectionLogs() },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) { Text("拉取变色龙/GP3侦测日志") }
                        if (uiState.exportedMfkey32LogText.isNotBlank()) {
                            TextButton(
                                text = "复制 .mfkey32.log",
                                onClick = { copyTextToClipboard(context, ".mfkey32.log", uiState.exportedMfkey32LogText) }
                            )
                        }
                    }
                    TextField(
                        value = solverUrl,
                        onValueChange = { solverUrl = it },
                        label = "用户自备算密端点 URL (如 http://127.0.0.1:8787/solve，默认留空)",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = "保存算密端点",
                            onClick = { viewModel.configureUserExternalSolverEndpoint(solverUrl) },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "转发算密并回填密钥",
                            variant = ButtonVariant.Primary,
                            enabled = uiState.latestDetectionLogs.isNotEmpty(),
                            onClick = { viewModel.dispatchDetectionLogsToUserSolverAndImportKeys() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "零封锁底层固件指令 & 原始字节流直通台",
                        subtitle = "覆盖 0..65535 全范围指令码与任意串口/BLE 原始帧收发，绝无白名单阉割",
                        icon = Icons.Outlined.Code
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = rawOpcode,
                            onValueChange = { rawOpcode = it },
                            label = "CMD/Opcode(十进制)",
                            singleLine = true,
                            modifier = Modifier.width(150.dp)
                        )
                        TextField(
                            value = rawPayloadHex,
                            onValueChange = { rawPayloadHex = it },
                            label = "Payload Hex (选填)",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = { viewModel.sendRawExternalCommand(rawOpcode.toIntOrNull() ?: 1000, rawPayloadHex) },
                        variant = ButtonVariant.Primary,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("发送固件结构化指令") }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = rawWireHex,
                            onValueChange = { rawWireHex = it },
                            label = "物理串口/BLE 原始帧 Hex",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "透传",
                            onClick = { viewModel.sendRawExternalWireHex(rawWireHex) }
                        )
                    }
                    if (uiState.latestRawExternalResponseHex.isNotBlank()) {
                        CopyableParamRow("最新原始硬件回包 (Hex)", uiState.latestRawExternalResponseHex)
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "无上限用户自定义外接机组 (${customProfiles.size} 组)",
                        subtitle = "自定义任意 USB VID:PID、串口波特率、BLE Service/TX/RX UUID 与协议族",
                        icon = Icons.Outlined.SettingsInputComponent,
                        trailing = {
                            TextButton(
                                text = "新增机组",
                                variant = ButtonVariant.Primary,
                                minHeight = 32.dp,
                                onClick = { showAddProfileDialog = true }
                            )
                        }
                    )
                    customProfiles.forEach { prof ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(prof.displayName, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                                Text(
                                    "${prof.protocolFamily.name} · ${prof.serialBaudRate}bps · Slots=${prof.maxHfSlots}",
                                    style = ZeroTheme.typography.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { viewModel.deleteUserCustomReaderProfile(prof.profileId) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddProfileDialog) {
        var name by remember { mutableStateOf("自定义改版读卡器") }
        var baud by remember { mutableStateOf("115200") }
        var serviceUuid by remember { mutableStateOf("") }
        var family by remember { mutableStateOf(ExternalProtocolFamily.PN532_HSU_UART) }

        ManagedDialog(
            onDismiss = { showAddProfileDialog = false },
            title = "新增用户自定义外接机组"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(name, { name = it }, label = "机组显示名称", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextField(baud, { baud = it }, label = "串口波特率 (如 115200)", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextField(serviceUuid, { serviceUuid = it }, label = "自定义 BLE Service UUID (选填)", singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExternalProtocolFamily.entries.forEach { pf ->
                        ZeroSelectableChip(
                            label = pf.name,
                            selected = family == pf,
                            onClick = { family = pf }
                        )
                    }
                }
                DialogButtons(
                    cancelText = "取消",
                    confirmText = "保存机组",
                    onCancel = { close { showAddProfileDialog = false } },
                    onConfirm = {
                        close {
                            viewModel.saveUserCustomReaderProfile(
                                UserCustomReaderProfile(
                                    profileId = "cust_${System.currentTimeMillis()}",
                                    displayName = name.ifBlank { "自定义机组" },
                                    protocolFamily = family,
                                    serialBaudRate = baud.toIntOrNull() ?: 115200,
                                    customBleServiceUuid = serviceUuid.trim()
                                )
                            )
                            showAddProfileDialog = false
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun SystemHubOverviewPane(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    val settings by viewModel.userSettings.collectAsState()
    var remoteRuleUrl by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ListCard(modifier = Modifier.fillMaxWidth()) {
                SubToolRoute.entries.forEach { route ->
                    ArrowPreference(
                        title = route.titleZh,
                        summary = route.subtitleZh,
                        onClick = { onOpenSubTool(route) }
                    )
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "全局偏好 & 专家无限制开关", icon = Icons.Outlined.Tune)

                    Text("深浅色主题模式：", style = ZeroTheme.typography.label)
                    SegmentedTabs(
                        labels = listOf("跟随系统", "浅色模式", "深色模式"),
                        selectedIndex = cn.nfctoolbox.data.ThemeMode.entries.indexOf(settings.themeMode).coerceAtLeast(0),
                        onSelected = { idx ->
                            cn.nfctoolbox.data.ThemeMode.entries.getOrNull(idx)?.let { viewModel.updateThemeMode(it) }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    SwitchPreference(
                        title = "无限制专家模式 (Unrestricted Expert Mode)",
                        summary = "开启后由您自主接管自定义尾块控制位烧录与特殊复合卡底层指令直发，不锁死任何硬件能力",
                        checked = uiState.unrestrictedExpertMode,
                        onCheckedChange = { viewModel.setUnrestrictedExpertMode(it) },
                        insideMargin = PaddingValues(vertical = 4.dp)
                    )

                    HorizontalDivider()
                    Text("远程 App Scheme 规则表 JSON 热更新：", style = ZeroTheme.typography.label)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = remoteRuleUrl,
                            onValueChange = { remoteRuleUrl = it },
                            label = "自定义规则 JSON URL",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "热更新",
                            variant = ButtonVariant.Primary,
                            onClick = {
                                if (remoteRuleUrl.isNotBlank()) viewModel.updateSchemeRulesFromRemoteUrl(remoteRuleUrl.trim())
                            }
                        )
                    }
                }
            }
        }
    }
}
