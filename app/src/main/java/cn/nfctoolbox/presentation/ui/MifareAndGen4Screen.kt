package cn.nfctoolbox.presentation.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import cn.nfctoolbox.cardops.*
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.PendingValueBlockRequest
import cn.nfctoolbox.presentation.ToolboxUiState

@Composable
fun MifareAndMagicLabScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=扇区高亮编辑器, 1=用户密钥库(0内置), 2=白卡改号/滚动码/值块

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                listOf("扇区工作台", "密钥库 (0内置)", "魔术卡·防刷死").forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = subTab == idx,
                        onClick = { subTab = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3)
                    ) {
                        Text(label, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
            FilledTonalIconButton(onClick = { onOpenSubTool(SubToolRoute.GEN4_ULTIMATE_GUI) }) {
                Icon(Icons.Outlined.AutoFixHigh, contentDescription = "Gen4 GUI")
            }
        }

        when (subTab) {
            0 -> MifareSectorWorkbenchPane(viewModel, uiState)
            1 -> ZeroBuiltinKeyVaultPane(viewModel, uiState)
            2 -> MagicCardAndRollingAuditPane(viewModel, uiState, onOpenSubTool)
        }
    }
}

@Composable
private fun MifareSectorWorkbenchPane(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val scanProgress by viewModel.mifareScanProgress.collectAsState()
    val savedDumps by viewModel.savedDumps.collectAsState()

    var showSectorPickerDialog by remember { mutableStateOf(false) }
    var showImportDumpDialog by remember { mutableStateOf(false) }
    var exportTextDialog by remember { mutableStateOf<String?>(null) }
    var editingBlockTarget by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }
    var writeIncludeBlock0 by remember { mutableStateOf(uiState.writeDumpIncludeBlock0) }
    var writeIncludeTrailers by remember { mutableStateOf(uiState.writeDumpIncludeTrailers) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. 读/写/选扇区/跨硬件互导主控台
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "MIFARE Classic (Mini/1K/4K) 多扇区按需读写",
                        subtitle = uiState.selectedMifareSectors?.let { "当前仅操作勾选扇区：${it.sorted().joinToString(",")}" }
                            ?: "当前范围：全部扇区 · 支持 Flipper .nfc / PM3 .json / .mct / .eml 无损互导",
                        icon = Icons.Outlined.Memory
                    )

                    if (scanProgress.running) {
                        LinearProgressIndicator(
                            progress = {
                                if (scanProgress.totalSectors > 0) scanProgress.currentSector.toFloat() / scanProgress.totalSectors else 0f
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${scanProgress.messageZh} (已命中 ${scanProgress.matchedSectorsCount}/${scanProgress.totalSectors} 扇区)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.switchMode(ActiveTagMode.MIFARE_READ_DUMP) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("贴卡读取扇区")
                        }
                        FilledTonalButton(
                            onClick = {
                                uiState.latestDump?.let { d ->
                                    viewModel.selectDumpForWriting(d, writeIncludeBlock0, writeIncludeTrailers)
                                }
                            },
                            enabled = uiState.latestDump != null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("烧录至白卡")
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = { showSectorPickerDialog = true },
                            leadingIcon = { Icon(Icons.Outlined.Checklist, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(if (uiState.selectedMifareSectors == null) "勾选指定扇区" else "已选 ${uiState.selectedMifareSectors.size} 扇区") }
                        )
                        AssistChip(
                            onClick = { showImportDumpDialog = true },
                            leadingIcon = { Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("导入 Flipper/PM3/MCT") }
                        )
                        if (uiState.latestDump != null) {
                            AssistChip(
                                onClick = { exportTextDialog = viewModel.exportDumpText(uiState.latestDump, "flipper") },
                                label = { Text("导出 .nfc/.json/.mct") }
                            )
                            AssistChip(
                                onClick = { viewModel.extractAndImportKeysFromDump(uiState.latestDump) },
                                label = { Text("Dump提取密钥入库") }
                            )
                            AssistChip(
                                onClick = { viewModel.uploadDumpToExternalHardwareSlot(1, uiState.latestDump, "M1_${uiState.latestDump.uidHex.takeLast(4)}") },
                                label = { Text("上传变色龙槽#1") }
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = writeIncludeBlock0, onCheckedChange = { writeIncludeBlock0 = it })
                            Text("写 0 块 UID", style = MaterialTheme.typography.labelMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = writeIncludeTrailers, onCheckedChange = { writeIncludeTrailers = it })
                            Text("写各扇区尾块密钥", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // 2. 已保存本地转储库横向快选栏
        if (savedDumps.isNotEmpty()) {
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("本地镜像转储库 (${savedDumps.size} 份 · 点击载入编辑器 / 对比)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            savedDumps.forEach { entity ->
                                FilterChip(
                                    selected = uiState.latestDump?.uidHex == entity.uidHex && uiState.latestDump?.remark == entity.title,
                                    onClick = { viewModel.loadSavedDumpToWorkbench(entity) },
                                    label = { Text("${entity.title} (${entity.uidHex})") },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = "删除",
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable { viewModel.deleteSavedDump(entity.id) }
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. 当前加载的 M1 Dump 字节级语义染色块编辑器
        val currentDump = uiState.latestDump
        if (currentDump != null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "扇区字节染色视图：UID=${currentDump.uidHex} (${currentDump.sectors.size} 扇区)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { viewModel.saveCurrentDumpToLibrary("编辑_${currentDump.uidHex}") }) {
                        Text("另存镜像")
                    }
                }
            }

            items(currentDump.sectors, key = { it.sectorIndex }) { sector ->
                val baselineSec = uiState.rollingCodeBaselineDump?.sectors?.firstOrNull { it.sectorIndex == sector.sectorIndex }
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Sector ${sector.sectorIndex}",
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "KeyA=${sector.keyAHex ?: "--"}  KeyB=${sector.keyBHex ?: "--"}",
                                fontFamily = MonoFontFamily,
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        sector.blocks.forEachIndexed { bIdx, blockHex ->
                            val absBlk = if (sector.sectorIndex < 32) sector.sectorIndex * 4 + bIdx
                            else 128 + (sector.sectorIndex - 32) * 16 + bIdx
                            val spans = if (blockHex != null) {
                                viewModel.highlightMifareDumpBlock(
                                    sectorIndex = sector.sectorIndex,
                                    blockIndexInSector = bIdx,
                                    blocksInSector = sector.blocks.size,
                                    blockHex32 = blockHex,
                                    uidLengthBytes = currentDump.uidHex.length / 2,
                                    baselineBlockHex32 = baselineSec?.blocks?.getOrNull(bIdx)
                                )
                            } else emptyList()

                            HighlightedHexBlockRow(
                                blockLabel = "B%02d".format(absBlk),
                                spans = spans,
                                rawHexFallback = blockHex,
                                onClickEdit = if (blockHex != null) {
                                    { editingBlockTarget = Triple(sector.sectorIndex, bIdx, blockHex) }
                                } else null
                            )
                        }
                    }
                }
            }
        }
    }

    // 扇区按需多选器弹窗
    if (showSectorPickerDialog) {
        var selectedSet by remember {
            mutableStateOf(uiState.selectedMifareSectors ?: (0..15).toSet())
        }
        AlertDialog(
            onDismissRequest = { showSectorPickerDialog = false },
            title = { Text("按需勾选操作扇区 (M1 1K/4K)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { selectedSet = (0..15).toSet() }) { Text("全选 0..15", fontSize = 11.sp) }
                        OutlinedButton(onClick = { selectedSet = setOf(0, 1) }) { Text("仅 0~1 扇区", fontSize = 11.sp) }
                        OutlinedButton(onClick = { selectedSet = emptySet() }) { Text("清空", fontSize = 11.sp) }
                    }
                    (0..15).chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { s ->
                                FilterChip(
                                    selected = s in selectedSet,
                                    onClick = {
                                        selectedSet = if (s in selectedSet) selectedSet - s else selectedSet + s
                                    },
                                    label = { Text("S$s", fontSize = 11.sp) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val effective = if (selectedSet.size == 16) null else selectedSet
                    viewModel.configureSelectedMifareSectors(effective)
                    showSectorPickerDialog = false
                }) { Text("应用选择") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.configureSelectedMifareSectors(null)
                    showSectorPickerDialog = false
                }) { Text("恢复全部扇区") }
            }
        )
    }

    // 跨硬件文本导入弹窗 (Flipper .nfc / PM3 .json / MCT .mct / .eml)
    if (showImportDumpDialog) {
        var dumpTitle by remember { mutableStateOf("") }
        var dumpText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDumpDialog = false },
            title = { Text("导入跨硬件扇区镜像") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "自动嗅探识别 Flipper Zero (.nfc v4)、Proxmark3/ChameleonUltra (.json mfcard)、MCT (.mct) 及 .eml 格式：",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = dumpTitle,
                        onValueChange = { dumpTitle = it },
                        label = { Text("镜像备注标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dumpText,
                        onValueChange = { dumpText = it },
                        label = { Text("粘贴文件内容") },
                        minLines = 6,
                        maxLines = 10,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (dumpText.isNotBlank()) {
                        viewModel.importDumpFromTextAutoDetect(dumpTitle, dumpText)
                        showImportDumpDialog = false
                    }
                }) { Text("解析导入") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDumpDialog = false }) { Text("取消") }
            }
        )
    }

    // 导出跨硬件格式弹窗
    exportTextDialog?.let { currentExport ->
        val curDump = uiState.latestDump
        AlertDialog(
            onDismissRequest = { exportTextDialog = null },
            title = { Text("无损导出跨硬件镜像") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (curDump != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { exportTextDialog = viewModel.exportDumpText(curDump, "flipper") }) { Text("Flipper .nfc", fontSize = 11.sp) }
                            OutlinedButton(onClick = { exportTextDialog = viewModel.exportDumpText(curDump, "pm3") }) { Text("PM3 .json", fontSize = 11.sp) }
                            OutlinedButton(onClick = { exportTextDialog = viewModel.exportDumpText(curDump, "mct") }) { Text(".mct", fontSize = 11.sp) }
                            OutlinedButton(onClick = { exportTextDialog = viewModel.exportDumpText(curDump, "eml") }) { Text(".eml", fontSize = 11.sp) }
                        }
                    }
                    OutlinedTextField(
                        value = currentExport,
                        onValueChange = {},
                        readOnly = true,
                        maxLines = 12,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    copyTextToClipboard(context, "卡片转储镜像", currentExport)
                    exportTextDialog = null
                }) { Text("复制全文") }
            },
            dismissButton = {
                TextButton(onClick = { exportTextDialog = null }) { Text("关闭") }
            }
        )
    }

    // 单块 16 字节精准编辑弹窗（含尾块 Access Bits 奇偶防锁死守卫）
    editingBlockTarget?.let { (secIdx, blkInSec, origHex) ->
        var hexEdit by remember(secIdx, blkInSec) { mutableStateOf(origHex) }
        AlertDialog(
            onDismissRequest = { editingBlockTarget = null },
            title = { Text("编辑扇区 $secIdx 块 $blkInSec (16字节/32位Hex)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hexEdit,
                        onValueChange = { hexEdit = it.uppercase() },
                        label = { Text("32 位十六进制数据") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "当前长度：${hexEdit.replace(" ", "").length} / 32 位（尾块修改会自动校验 Access Bits 合法性防止锁死扇区）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateCurrentDumpBlock(secIdx, blkInSec, hexEdit)
                    editingBlockTarget = null
                }) { Text("更新块数据") }
            },
            dismissButton = {
                TextButton(onClick = { editingBlockTarget = null }) { Text("取消") }
            }
        )
    }
}

/**
 * 零内置密钥管理与温控并发调度器面板：
 * 严守「0 条内置密钥」铁律，不预填任何默认密码示例按钮，100% 由用户自主输入/粘贴导入管理！
 */
@Composable
private fun ZeroBuiltinKeyVaultPane(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val savedKeys by viewModel.savedKeys.collectAsState()
    val tuning by viewModel.keyScanTuningConfig.collectAsState()

    var rawKeyInput by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("我的门禁密钥") }
    var workerThreads by remember(tuning.workerThreads) { mutableFloatStateOf(tuning.workerThreads.toFloat()) }
    var rfCooldownMs by remember(tuning.rfAttemptCooldownMs) { mutableFloatStateOf(tuning.rfAttemptCooldownMs.toFloat()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "用户自有 Mifare 密钥本（当前 ${savedKeys.size} 把 · 内置 0 把）",
                        subtitle = "本软件不包含任何硬编码扇区密钥或暴力词库，支持无限量多线程流式清洗去重导入您拥有的合法 12 位 Hex 密钥",
                        icon = Icons.Outlined.Key
                    )
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = { Text("密钥分组标签") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = rawKeyInput,
                        onValueChange = { rawKeyInput = it },
                        label = { Text("输入或粘贴您的 6 字节密钥（每行一条 12 位十六进制，支持 # 注释）") },
                        minLines = 4,
                        maxLines = 8,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 12.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (rawKeyInput.isNotBlank()) {
                                    viewModel.importExternalKeyDictionaryParallel(rawKeyInput, groupName.ifBlank { "用户导入" })
                                    rawKeyInput = ""
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("多线程去重入库")
                        }
                        FilledTonalButton(
                            onClick = {
                                if (rawKeyInput.isNotBlank()) {
                                    viewModel.importKeysFromExternalSolverOutput(rawKeyInput, groupName.ifBlank { "外部回填" })
                                    rawKeyInput = ""
                                }
                            }
                        ) {
                            Text("智能提取 12H")
                        }
                    }
                }
            }
        }

        // 本机温控负压与并发调度调优
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(
                        title = "本机温控负压监测 & 射频冷却调度器",
                        subtitle = "防止高频认证打挂系统 com.android.nfc 守护进程，参数上限完全开放不锁死",
                        icon = Icons.Outlined.Thermostat,
                        trailing = {
                            TextButton(onClick = { viewModel.refreshDeviceLoadSnapshot() }) { Text("采样负载") }
                        }
                    )
                    uiState.latestDeviceLoadSnapshot?.let { snap ->
                        Text(
                            text = "CPU ${snap.cpuCores}核 · 可用内存 ${snap.availableRamMb}/${snap.totalRamMb}MB · 温控=${snap.thermalDescriptionZh}\n${snap.loadAdviceZh}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("并发解析工作线程数：${workerThreads.toInt()}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = workerThreads,
                        onValueChange = { workerThreads = it },
                        valueRange = 1f..16f,
                        steps = 14,
                        onValueChangeFinished = {
                            viewModel.updateKeyScanConcurrencyAndCooldown(workerThreads.toInt(), rfCooldownMs.toLong(), tuning.autoThrottleOnHighLoad)
                        }
                    )
                    Text("单次射频认证冷却间隔：${rfCooldownMs.toLong()} ms", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = rfCooldownMs,
                        onValueChange = { rfCooldownMs = it },
                        valueRange = 0f..30f,
                        steps = 29,
                        onValueChangeFinished = {
                            viewModel.updateKeyScanConcurrencyAndCooldown(workerThreads.toInt(), rfCooldownMs.toLong(), tuning.autoThrottleOnHighLoad)
                        }
                    )
                }
            }
        }

        // 已存用户密钥分组列表
        if (savedKeys.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("已存用户密钥 (${savedKeys.size} 条)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.clearAllSavedKeys() }) {
                        Text("清空密钥库", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            items(savedKeys.take(100), key = { it.keyHex }) { keyItem ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(keyItem.keyHex, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        StatusPillBadge(text = keyItem.groupName, active = true)
                        IconButton(onClick = { viewModel.deleteSavedKey(keyItem.keyHex) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "删除", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MagicCardAndRollingAuditPane(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    var targetUidHex by remember { mutableStateOf("12345678") }
    var uidWriteMode by remember { mutableStateOf(MagicUidWriteMode.GEN2_CUID_SECTOR0) }
    var sealUfuid by remember { mutableStateOf(false) }

    var vbSector by remember { mutableStateOf("1") }
    var vbBlock by remember { mutableStateOf("0") }
    var vbKeyHex by remember { mutableStateOf("") }
    var vbInitVal by remember { mutableStateOf("") }
    var vbDelta by remember { mutableStateOf("100") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Gen4 Ultimate Magic Card GUI 专板入口
        item {
            SkeuomorphicNfcCard(
                title = "Gen4 GUI — Ultimate Magic Card (0xCF)",
                uidFormatted = "Classic / Ultralight / DESFire · 4B/7B/10B",
                categoryCode = "ELEVATOR_CARD",
                subtitle = "支持 Shadow 断电恢复底包防刷死、SAK/ATQA/ATS/FactoryInfo 全配置与原卡一键提取回填",
                extraBadgeRight = "打开 GUI →",
                onClick = { onOpenSubTool(SubToolRoute.GEN4_ULTIMATE_GUI) }
            )
        }

        // 2. 全代系魔术白卡无损探测 & 通用 UID 改写器
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "全代系魔术白卡探测 & 通用 UID 改写器",
                        subtitle = uiState.latestMagicGeneration?.let { "最近探测结果：${it.labelZh}" }
                            ?: "自动鉴别 Gen1A(0x40/43) / Gen2 CUID·UFUID / Gen3(90F0) / Gen4(0xCF) / Magic NTAG",
                        icon = Icons.Outlined.AutoFixNormal
                    )
                    FilledTonalButton(
                        onClick = { viewModel.switchMode(ActiveTagMode.MIFARE_DETECT_MAGIC_GENERATION) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("贴白卡无损探测魔术卡代系")
                    }
                    HorizontalDivider()
                    OutlinedTextField(
                        value = targetUidHex,
                        onValueChange = { targetUidHex = it },
                        label = { Text("目标新 UID (4B=8位Hex / 7B=14位Hex / 10B=20位Hex)") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    MagicUidWriteMode.entries.forEach { m ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { uidWriteMode = m }
                        ) {
                            RadioButton(selected = uidWriteMode == m, onClick = { uidWriteMode = m })
                            Text(m.labelZh, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (uidWriteMode == MagicUidWriteMode.GEN2_CUID_SECTOR0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = sealUfuid, onCheckedChange = { sealUfuid = it })
                            Text("写完立即发送 0xE100 永久封锁 UFUID 卡过门禁防火墙", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Button(
                        onClick = { viewModel.armUniversalUidChanger(targetUidHex, uidWriteMode, sealUfuid) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("锁定改号参数 · 贴魔术卡立即改写 UID")
                    }
                }
            }
        }

        // 3. 门禁滚动码 / 梯控动态计次「刷前 vs 刷后」双快照防刷死审计器
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "门禁滚动码 / 动态计次防刷死双快照审计",
                        subtitle = "实测对比「母卡刷门禁前 vs 刷门禁后」全扇区字节变化，防止复制子卡把原母卡刷失效！",
                        icon = Icons.Outlined.GppMaybe
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { viewModel.switchMode(ActiveTagMode.ROLLING_CODE_SNAPSHOT_BEFORE) },
                            modifier = Modifier.weight(1f)
                        ) { Text("① 采集刷卡前快照") }
                        Button(
                            onClick = { viewModel.switchMode(ActiveTagMode.ROLLING_CODE_COMPARE_AFTER) },
                            enabled = uiState.rollingCodeBaselineDump != null,
                            modifier = Modifier.weight(1f)
                        ) { Text("② 刷门禁后对比") }
                    }
                    uiState.latestRollingCodeReport?.let { audit ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(audit.riskLevel.labelZh, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text(audit.adviceZh, style = MaterialTheme.typography.bodySmall)
                                audit.findingsZh.take(5).forEach { f ->
                                    Text("• $f", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. M1 标准电子钱包值块 (Value Block) 硬件充扣器
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "M1 标准值块 (Value Block) 硬件加减值操作",
                        subtitle = uiState.latestValueBlockInt?.let { "最近操作后值块读数 = $it" }
                            ?: "原生支持 16B 正反码校验初始化、硬件 increment / decrement + transfer",
                        icon = Icons.Outlined.Exposure
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(vbSector, { vbSector = it }, label = { Text("扇区号") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(vbBlock, { vbBlock = it }, label = { Text("扇区内块(0..2)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = vbKeyHex,
                        onValueChange = { vbKeyHex = it },
                        label = { Text("扇区认证密钥 (12位Hex，用户提供)") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(vbInitVal, { vbInitVal = it }, label = { Text("初始化新值(可空)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(vbDelta, { vbDelta = it }, label = { Text("增减量(如 100 或 -50)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = {
                            viewModel.configurePendingValueBlockOperation(
                                PendingValueBlockRequest(
                                    sectorIndex = vbSector.toIntOrNull() ?: 1,
                                    blockInSector = vbBlock.toIntOrNull() ?: 0,
                                    keyHex = vbKeyHex.trim(),
                                    useKeyB = true,
                                    initNewValue = vbInitVal.trim().toIntOrNull(),
                                    deltaIncrement = vbDelta.trim().toIntOrNull() ?: 0
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("准备值块操作 · 贴卡执行") }
                }
            }
        }
    }
}

/**
 * Gen4 — Ultimate Magic Card (`0xCF` GTU 协议) 完整可视化配置工作台
 */
@Composable
fun Gen4UltimateGuiScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val cfg = uiState.gen4GuiConfig
    val extConnected = viewModel.connectedExternalReader.collectAsState().value.connected

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Gen4 GUI — Ultimate Magic Card (0xCF 协议)",
                        subtitle = "0 内置密码红线：请先输入您卡片的 4 字节（8 位 Hex）Gen4 后门密码；支持手机内置 NFC 与全部外接读卡器统一烧录",
                        icon = Icons.Outlined.AutoFixHigh
                    )

                    OutlinedTextField(
                        value = cfg.password4Hex,
                        onValueChange = { pwd -> viewModel.updateGen4GuiConfig { it.copy(password4Hex = pwd.uppercase()) } },
                        label = { Text("Gen4 4 字节后门密码 (8 位 Hex，必填，0 内置)") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { viewModel.armGen4ReadConfig() },
                            modifier = Modifier.weight(1f)
                        ) { Text("读取当前 Gen4 配置") }
                        OutlinedButton(
                            onClick = { viewModel.fillGen4GuiFromLatestInspectedCard() },
                            modifier = Modifier.weight(1f)
                        ) { Text("从已读原卡一键提取") }
                    }

                    HorizontalDivider()
                    Text("1. Mifare 卡品协议族 (Card Family)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Gen4MifareFamily.entries.forEach { fam ->
                            FilterChip(
                                selected = cfg.mifareFamily == fam,
                                onClick = {
                                    viewModel.updateGen4GuiConfig { it.copy(mifareFamily = fam) }
                                    viewModel.autoRecommendGen4Preset()
                                },
                                label = { Text(fam.labelEn) }
                            )
                        }
                    }

                    if (cfg.mifareFamily == Gen4MifareFamily.ULTRALIGHT) {
                        Text("Ultralight / NTAG 细分型号", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Gen4UltralightSubMode.entries.forEach { sub ->
                                FilterChip(
                                    selected = cfg.ultralightSubMode == sub,
                                    onClick = {
                                        viewModel.updateGen4GuiConfig { it.copy(ultralightSubMode = sub) }
                                        viewModel.autoRecommendGen4Preset()
                                    },
                                    label = { Text(sub.labelEn) }
                                )
                            }
                        }
                    }

                    Text("2. UID 长度 & 卡号配置", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Gen4UidLength.entries.forEach { len ->
                            FilterChip(
                                selected = cfg.uidLength == len,
                                onClick = {
                                    viewModel.updateGen4GuiConfig { it.copy(uidLength = len) }
                                    viewModel.autoRecommendGen4Preset()
                                },
                                label = { Text(len.labelEn) }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { viewModel.randomizeGen4Uid() }) {
                            Text("随机合规 UID")
                        }
                    }

                    OutlinedTextField(
                        value = cfg.uidHex,
                        onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(uidHex = v.uppercase()) } },
                        label = { Text("UID (${cfg.uidLength.byteCount * 2} 位 Hex)") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = cfg.sakHex,
                            onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(sakHex = v.uppercase()) } },
                            label = { Text("SAK (2H)") },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cfg.atqaHex,
                            onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(atqaHex = v.uppercase()) } },
                            label = { Text("ATQA 线序(4H)") },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cfg.blocksCount.toString(),
                            onValueChange = { v ->
                                val n = v.toIntOrNull() ?: 64
                                viewModel.updateGen4GuiConfig { it.copy(blocksCount = n) }
                            },
                            label = { Text("总块数") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = cfg.atsHex,
                        onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(atsHex = v.uppercase()) } },
                        label = { Text("ATS 历史应答字节 (SAK=20/28 必填，如 7577810280)") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = cfg.factoryInfoHex,
                        onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(factoryInfoHex = v.uppercase()) } },
                        label = { Text("Factory Info 厂商区 (16 位 Hex，选填)") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("3. Shadow 影子断电还原模式", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Gen4ShadowMode.entries.forEach { sm ->
                            FilterChip(
                                selected = cfg.shadowMode == sm,
                                onClick = { viewModel.updateGen4GuiConfig { it.copy(shadowMode = sm) } },
                                label = { Text("${sm.labelEn}: ${sm.labelZh.substringBefore('(')}", fontSize = 11.sp) }
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = cfg.block0Writable,
                            onCheckedChange = { b -> viewModel.updateGen4GuiConfig { it.copy(block0Writable = b) } }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("允许常规指令直写 Block 0 (开启后退化兼容 CUID 直写)", style = MaterialTheme.typography.bodySmall)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.armGen4ExecuteConfig() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("锁定 · 贴手机烧录 Gen4")
                        }
                        if (extConnected) {
                            FilledTonalButton(
                                onClick = { viewModel.executeGen4ViaConnectedExternalReader() }
                            ) {
                                Text("外设立即烧录")
                            }
                        }
                    }
                }
            }
        }

        uiState.latestGen4ExecutionReport?.let { rep ->
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(title = "Gen4 执行回执 & 等价 CLI 指令", subtitle = rep.summaryZh, icon = Icons.Outlined.CheckCircle)
                        CopyableParamRow("最终组装 Block 0 (16B)", rep.finalBlock0Hex)
                        CopyableParamRow("等价 PM3 / CLI 指令集", rep.cliEquivalentCommands.joinToString("\n"))
                    }
                }
            }
        }
    }
}
