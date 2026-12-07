package cn.nfctoolbox.presentation.ui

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
import cn.nfctoolbox.external.*
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState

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
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf("外设连接·卡槽", "Pixl·机组·算密", "系统·备份·设置").forEachIndexed { idx, label ->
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
        // 1. 当前已连接外设状态卡片 + 一键自动探测握手
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            TextButton(onClick = { showSupportedModelsDialog = true }) { Text("机型目录") }
                        }
                    )

                    probeReport?.let { p ->
                        Text(
                            text = "握手证据：${p.handshakeEvidenceZh}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.autoDetectAndConnectExternalReader(scanBleIfNoneAttached = true) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.BluetoothSearching, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("一键自动探测连接")
                        }
                        if (connected.connected) {
                            OutlinedButton(onClick = { viewModel.disconnectExternalReader() }) {
                                Text("断开")
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { viewModel.refreshUsbAndPairedExternalReaders() },
                            modifier = Modifier.weight(1f)
                        ) { Text("刷新 OTG / 已配对") }
                        FilledTonalButton(
                            onClick = { viewModel.scanBleExternalReaders(4000L) },
                            modifier = Modifier.weight(1f)
                        ) { Text("扫描附近 BLE") }
                    }

                    if (quickList.isNotEmpty()) {
                        Text("历史秒连设备：", style = MaterialTheme.typography.labelSmall)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickList.forEach { rec ->
                                AssistChip(
                                    onClick = { viewModel.quickConnectExternalReader(rec) },
                                    label = { Text(rec.displayName) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. 扫描发现的设备列表（支持手动覆写型号连接）
        if (discovered.isNotEmpty()) {
            item {
                SectionHeader(title = "发现的外接设备 (${discovered.size} 台)", icon = Icons.Outlined.Devices)
            }
            items(discovered, key = { it.deviceId }) { dev ->
                var overrideModel by remember(dev.deviceId) { mutableStateOf<ExternalReaderModel?>(null) }
                var expandModels by remember { mutableStateOf(false) }
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.rawName.ifBlank { dev.deviceId }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${dev.transportType.labelZh.substringBefore('(')} · 识别为 ${(overrideModel ?: dev.guessedModel).displayNameZh.substringBefore('(')}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box {
                                TextButton(onClick = { expandModels = true }) { Text("改机型", fontSize = 11.sp) }
                                DropdownMenu(expanded = expandModels, onDismissRequest = { expandModels = false }) {
                                    ExternalReaderModel.entries.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m.displayNameZh, fontSize = 12.sp) },
                                            onClick = {
                                                overrideModel = m
                                                expandModels = false
                                            }
                                        )
                                    }
                                }
                            }
                            Button(onClick = { viewModel.connectExternalReader(dev, overrideModel) }) {
                                Text("连接")
                            }
                        }
                    }
                }
            }
        }

        // 3. 硬件模拟卡槽可视化管理 (Chameleon Ultra / GP3 / 熊猫 8~16 槽)
        if (hwSlots.isNotEmpty()) {
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "外设硬件模拟卡槽 (${hwSlots.size} 槽 · 支持加密全扇区模拟)",
                            subtitle = "点击卡槽立即切换激活；支持一键将当前 M1 Dump 烧录进指定卡槽",
                            icon = Icons.Outlined.ViewModule
                        )
                        hwSlots.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { slot ->
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { viewModel.switchExternalHardwareActiveSlot(slot.slotIndex1Based) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (slot.isActive) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "Slot #${slot.slotIndex1Based}",
                                                    fontWeight = FontWeight.Bold,
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                                Spacer(Modifier.weight(1f))
                                                if (slot.isActive) {
                                                    StatusPillBadge(text = "当前激活", active = true)
                                                }
                                            }
                                            Text(
                                                text = "HF: ${slot.hfNickname.ifBlank { slot.hfTagTypeLabelZh }}\nLF: ${slot.lfNickname.ifBlank { slot.lfTagTypeLabelZh }}",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 2
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                TextButton(
                                                    onClick = { viewModel.uploadDumpToExternalHardwareSlot(slot.slotIndex1Based) },
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                                    modifier = Modifier.height(24.dp)
                                                ) { Text("存M1", fontSize = 11.sp) }
                                                TextButton(
                                                    onClick = { viewModel.setExternalAmiiboAutoRotate(slot.slotIndex1Based, true) },
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                                    modifier = Modifier.height(24.dp)
                                                ) { Text("无限刷UID", fontSize = 11.sp) }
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

        // 4. 125kHz ~ 500kHz 低频/偏频 ID 卡读取与 T5577 烧录
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            FilterChip(
                                selected = selectedLfFormat == fmt,
                                onClick = { selectedLfFormat = fmt },
                                label = { Text(fmt.labelZh.substringBefore(' '), fontSize = 11.sp) }
                            )
                        }
                    }
                    Button(
                        onClick = { viewModel.scanExternalLfIdCard(selectedLfFormat) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("读取低频/偏频 ID 卡") }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = t5577HexInput,
                            onValueChange = { t5577HexInput = it },
                            label = { Text("5字节 ID 卡号 (10位 Hex)") },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = { viewModel.writeExternalLfIdToT5577(t5577HexInput) }) {
                            Text("写入 T5577")
                        }
                    }
                }
            }
        }
    }

    if (showSupportedModelsDialog) {
        AlertDialog(
            onDismissRequest = { showSupportedModelsDialog = false },
            title = { Text("11 大即插即用外设硬件能力矩阵") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(viewModel.supportedExternalModels) { m ->
                        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(m.displayNameZh, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(m.capabilitySummaryZh, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSupportedModelsDialog = false }) { Text("关闭") }
            }
        )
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
        // 1. Pixl.js / Allmiibo / AmiiboLink 无线 VFS 文件浏览器 & 模式切换
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            AssistChip(
                                onClick = { viewModel.setPixlAmiiboLinkMode(mode) },
                                label = { Text(mode.labelZh, fontSize = 11.sp) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = pixlDirInput,
                            onValueChange = { pixlDirInput = it },
                            label = { Text("VFS 路径") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = { viewModel.refreshPixlStorageAndFolder(pixlDirInput) }) {
                            Text("刷新目录")
                        }
                        OutlinedButton(onClick = { pickBinForPixlLauncher.launch("*/*") }) {
                            Text("上传.bin")
                        }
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
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (entry.isDirectory) viewModel.refreshPixlStorageAndFolder(entry.fullPath)
                                    }
                            )
                            IconButton(onClick = { viewModel.deletePixlEntry(entry.fullPath) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除", modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }

        // 2. 门禁头侦测日志导出 (.mfkey32.log) & 用户自备外部算密引擎桥接
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "门禁侦测日志 (.mfkey32.log) & 用户自备算密桥接",
                        subtitle = "本软件不内置离线破解代码，但 100% 开放日志导出与您自建的本地 HTTP/Termux 算密服务回填",
                        icon = Icons.Outlined.Hub
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.pullExternalReaderDetectionLogs() },
                            modifier = Modifier.weight(1f)
                        ) { Text("拉取变色龙/GP3侦测日志") }
                        if (uiState.exportedMfkey32LogText.isNotBlank()) {
                            FilledTonalButton(onClick = {
                                copyTextToClipboard(context, ".mfkey32.log", uiState.exportedMfkey32LogText)
                            }) { Text("复制 .mfkey32.log") }
                        }
                    }
                    OutlinedTextField(
                        value = solverUrl,
                        onValueChange = { solverUrl = it },
                        label = { Text("用户自备算密端点 URL (如 http://127.0.0.1:8787/solve，默认留空)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { viewModel.configureUserExternalSolverEndpoint(solverUrl) },
                            modifier = Modifier.weight(1f)
                        ) { Text("保存算密端点") }
                        Button(
                            onClick = { viewModel.dispatchDetectionLogsToUserSolverAndImportKeys() },
                            enabled = uiState.latestDetectionLogs.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) { Text("转发算密并回填密钥") }
                    }
                }
            }
        }

        // 3. 零封锁底层固件原始指令码 & 物理通道字节流直通调试台
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "零封锁底层固件指令 & 原始字节流直通台",
                        subtitle = "覆盖 0..65535 全范围指令码与任意串口/BLE 原始帧收发，绝无白名单阉割",
                        icon = Icons.Outlined.Code
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = rawOpcode,
                            onValueChange = { rawOpcode = it },
                            label = { Text("CMD/Opcode(十进制)") },
                            singleLine = true,
                            modifier = Modifier.width(145.dp)
                        )
                        OutlinedTextField(
                            value = rawPayloadHex,
                            onValueChange = { rawPayloadHex = it },
                            label = { Text("Payload Hex (选填)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = { viewModel.sendRawExternalCommand(rawOpcode.toIntOrNull() ?: 1000, rawPayloadHex) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("发送固件结构化指令") }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = rawWireHex,
                            onValueChange = { rawWireHex = it },
                            label = { Text("物理串口/BLE 原始帧 Hex") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = { viewModel.sendRawExternalWireHex(rawWireHex) }) {
                            Text("透传")
                        }
                    }
                    if (uiState.latestRawExternalResponseHex.isNotBlank()) {
                        CopyableParamRow("最新原始硬件回包 (Hex)", uiState.latestRawExternalResponseHex)
                    }
                }
            }
        }

        // 4. 无上限用户自定义外接机组 (UserCustomReaderProfile)
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "无上限用户自定义外接机组 (${customProfiles.size} 组)",
                        subtitle = "自定义任意 USB VID:PID、串口波特率、BLE Service/TX/RX UUID 与协议族",
                        icon = Icons.Outlined.SettingsInputComponent,
                        trailing = {
                            Button(onClick = { showAddProfileDialog = true }) { Text("新增机组") }
                        }
                    )
                    customProfiles.forEach { prof ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(prof.displayName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    "${prof.protocolFamily.name} · ${prof.serialBaudRate}bps · Slots=${prof.maxHfSlots}",
                                    style = MaterialTheme.typography.labelSmall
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

        AlertDialog(
            onDismissRequest = { showAddProfileDialog = false },
            title = { Text("新增用户自定义外接机组") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("机组显示名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(baud, { baud = it }, label = { Text("串口波特率 (如 115200)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(serviceUuid, { serviceUuid = it }, label = { Text("自定义 BLE Service UUID (选填)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExternalProtocolFamily.entries.forEach { pf ->
                            FilterChip(selected = family == pf, onClick = { family = pf }, label = { Text(pf.name, fontSize = 10.sp) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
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
                }) { Text("保存机组") }
            },
            dismissButton = {
                TextButton(onClick = { showAddProfileDialog = false }) { Text("取消") }
            }
        )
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
        // 全部专题模块入口列表
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(title = "系统级专题中心与高阶工具箱", icon = Icons.Outlined.Apps)
                    SubToolRoute.entries.forEach { route ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenSubTool(route) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(route.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(route.titleZh, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(route.subtitleZh, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Outlined.ChevronRight, contentDescription = null)
                            }
                        }
                    }
                }
            }
        }

        // 外观深浅色、专家无限制模式与远程规则热更新
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "全局偏好 & 专家无限制开关", icon = Icons.Outlined.Tune)

                    Text("深浅色主题模式：", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        cn.nfctoolbox.data.ThemeMode.entries.forEach { tm ->
                            FilterChip(
                                selected = settings.themeMode == tm,
                                onClick = { viewModel.updateThemeMode(tm) },
                                label = {
                                    Text(
                                        when (tm) {
                                            cn.nfctoolbox.data.ThemeMode.FOLLOW_SYSTEM -> "跟随系统"
                                            cn.nfctoolbox.data.ThemeMode.LIGHT -> "浅色模式"
                                            cn.nfctoolbox.data.ThemeMode.DARK -> "深色模式"
                                        }
                                    )
                                }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("无限制专家模式 (Unrestricted Expert Mode)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "开启后由您自主接管自定义尾块控制位烧录与特殊复合卡底层指令直发，不锁死任何硬件能力",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.unrestrictedExpertMode,
                            onCheckedChange = { viewModel.setUnrestrictedExpertMode(it) }
                        )
                    }

                    HorizontalDivider()
                    Text("远程 App Scheme 规则表 JSON 热更新：", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = remoteRuleUrl,
                            onValueChange = { remoteRuleUrl = it },
                            label = { Text("自定义规则 JSON URL") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = {
                            if (remoteRuleUrl.isNotBlank()) viewModel.updateSchemeRulesFromRemoteUrl(remoteRuleUrl.trim())
                        }) { Text("热更新") }
                    }
                }
            }
        }
    }
}
