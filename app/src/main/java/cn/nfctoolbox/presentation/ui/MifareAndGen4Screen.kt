package cn.nfctoolbox.presentation.ui

import android.net.Uri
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
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.nfctoolbox.cardops.*
import cn.nfctoolbox.model.MifareKeyAuthMode
import cn.nfctoolbox.model.MifareSectorData
import cn.nfctoolbox.model.SectorBlockReadStatus
import cn.nfctoolbox.model.SectorKeyStatus
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.PendingValueBlockRequest
import cn.nfctoolbox.presentation.ToolboxUiState
import com.zeroui.kit.components.AccentBanner
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.LinearProgressIndicator
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.Slider
import com.zeroui.kit.components.Switch
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroColors
import com.zeroui.kit.theme.ZeroTheme

@Composable
fun MifareAndMagicLabScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=扇区工作台, 1=密钥库(0内置), 2=魔术卡·防刷死

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SegmentedTabs(
                labels = listOf("扇区工作台", "密钥库 (0内置)", "魔术卡·防刷死"),
                selectedIndex = subTab,
                onSelected = { subTab = it },
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { onOpenSubTool(SubToolRoute.GEN4_ULTIMATE_GUI) },
                backgroundColor = ZeroTheme.colors.accentContainer
            ) {
                Icon(Icons.Outlined.AutoFixHigh, contentDescription = "Gen4 GUI", tint = ZeroTheme.colors.onAccentContainer)
            }
        }

        when (subTab) {
            0 -> MifareSectorWorkbenchPane(viewModel, uiState, onSwitchToKeyVault = { subTab = 1 })
            1 -> ZeroBuiltinKeyVaultPane(viewModel, uiState)
            2 -> MagicCardAndRollingAuditPane(viewModel, uiState, onOpenSubTool)
        }
    }
}

@Composable
private fun MifareSectorWorkbenchPane(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onSwitchToKeyVault: () -> Unit
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    val scanProgress by viewModel.mifareScanProgress.collectAsState()
    val savedDumps by viewModel.savedDumps.collectAsState()
    val savedKeys by viewModel.savedKeys.collectAsState()

    var showSectorPickerDialog by remember { mutableStateOf(false) }
    var showImportDumpDialog by remember { mutableStateOf(false) }
    var showSectorRuleEditor by remember { mutableStateOf(false) }
    var exportTextDialog by remember { mutableStateOf<String?>(null) }
    var editingBlockTarget by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }
    var writeIncludeBlock0 by remember { mutableStateOf(uiState.writeDumpIncludeBlock0) }
    var writeIncludeTrailers by remember { mutableStateOf(uiState.writeDumpIncludeTrailers) }

    // SAF 外部密钥文件批量导入器（支持多选 .keys / .dic / .txt / .mct / .json / .nfc 等任意文本文件）
    val keyFilesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val combinedBuilder = StringBuilder()
            val names = mutableListOf<String>()
            uris.forEach { uri ->
                val name = queryUriDisplayName(context, uri)
                names += name
                val content = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
                if (!content.isNullOrBlank()) {
                    combinedBuilder.append('\n').append(content)
                }
            }
            val merged = combinedBuilder.toString()
            if (merged.isNotBlank()) {
                val label = if (names.size == 1) names.first() else "${names.first()} 等 ${names.size} 个文件"
                viewModel.importMifareKeysFromFileContent(
                    rawFileContent = merged,
                    fileDisplayName = label,
                    groupNameOverride = "文件导入_${names.first().substringBeforeLast('.').take(12).ifBlank { "密钥本" }}"
                )
            } else {
                Toast.makeText(context, "所选文件内容为空或无法读取", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0. 认证模式双模切换 & 密钥配置直控卡（撞密钥词典模式 vs 自定义已知密钥模式）
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "M1 扇区认证模式（撞密钥词典 / 自定义已知密钥）",
                        subtitle = if (uiState.mifareAuthMode == MifareKeyAuthMode.KEY_COLLISION_DICT) {
                            "当前：撞密钥模式 · 使用本地密钥本 (${savedKeys.size} 把) 逐扇区轮询匹配 Key A / Key B"
                        } else {
                            "当前：自定义密钥模式 · 直接按您指定的已知密钥精准认证扇区（不遍历整本词库）"
                        },
                        icon = Icons.Outlined.Key
                    )

                    SegmentedTabs(
                        labels = MifareKeyAuthMode.entries.map { it.labelZh },
                        selectedIndex = MifareKeyAuthMode.entries.indexOf(uiState.mifareAuthMode).coerceAtLeast(0),
                        onSelected = { idx ->
                            MifareKeyAuthMode.entries.getOrNull(idx)?.let { viewModel.setMifareKeyAuthMode(it) }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (uiState.mifareAuthMode == MifareKeyAuthMode.KEY_COLLISION_DICT) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { keyFilesPickerLauncher.launch(arrayOf("*/*")) },
                                variant = ButtonVariant.Primary,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("从文件批量导入密钥")
                            }
                            TextButton(
                                text = "打开密钥库 (${savedKeys.size})",
                                onClick = onSwitchToKeyVault
                            )
                        }
                        if (savedKeys.isEmpty()) {
                            AccentBanner(
                                text = "当前密钥库为 0 把（严格遵循 0 内置密钥规范）。请先点击「从文件批量导入密钥」（支持 .keys/.dic/.txt/.mct/.json/.nfc）或切换到「自定义密钥模式」直接输入已知密钥！"
                            )
                        }
                    } else {
                        val customCfg = uiState.customMifareKeyConfig
                        Text(
                            text = "输入您已知的 6 字节（12 位十六进制）扇区密钥：",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextField(
                                value = customCfg.defaultKeyAHex,
                                onValueChange = { v ->
                                    viewModel.updateCustomMifareKeyConfig(defaultKeyAHex = v.uppercase())
                                },
                                label = "全局 Key A (12位Hex)",
                                singleLine = true,
                                textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily, fontSize = 13.sp),
                                modifier = Modifier.weight(1f)
                            )
                            TextField(
                                value = customCfg.defaultKeyBHex,
                                onValueChange = { v ->
                                    viewModel.updateCustomMifareKeyConfig(defaultKeyBHex = v.uppercase())
                                },
                                label = "全局 Key B (可空)",
                                singleLine = true,
                                textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily, fontSize = 13.sp),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ZeroActionChip(
                                label = if (showSectorRuleEditor || customCfg.perSectorRulesText.isNotBlank()) "收起分扇区独立密钥" else "按扇区单独指定密钥",
                                leadingIcon = Icons.Outlined.Tune,
                                onClick = { showSectorRuleEditor = !showSectorRuleEditor }
                            )
                            ZeroActionChip(
                                label = "存入密钥本",
                                leadingIcon = Icons.Outlined.Bookmarks,
                                onClick = { viewModel.saveCurrentCustomKeysToVault("手动自定义") }
                            )
                        }

                        if (showSectorRuleEditor || customCfg.perSectorRulesText.isNotBlank()) {
                            TextField(
                                value = customCfg.perSectorRulesText,
                                onValueChange = { txt: String ->
                                    viewModel.updateCustomMifareKeyConfig(perSectorRulesText = txt)
                                },
                                label = "分扇区密钥规则（示例：0:A=A0A1A2A3A4A5,B=B0B1B2B3B4B5 或 1-3:112233445566）",
                                maxLines = 5,
                                textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.5.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        SwitchPreference(
                            title = "未命中扇区自动回退使用密钥库补充尝试",
                            summary = "开启后：优先用上方自定义密钥直连，若个别扇区不同再尝试已导入密钥本",
                            checked = customCfg.fallbackToVaultOnMiss,
                            onCheckedChange = { b ->
                                viewModel.updateCustomMifareKeyConfig(fallbackToVaultOnMiss = b)
                            },
                            insideMargin = PaddingValues(vertical = 2.dp)
                        )
                    }
                }
            }
        }

        // 1. 读/写/选扇区/跨硬件互导主控台
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "MIFARE Classic (Mini/1K/4K) 多扇区按需读写",
                        subtitle = uiState.selectedMifareSectors?.let { "当前仅操作勾选扇区：${it.sorted().joinToString(",")}" }
                            ?: "当前范围：全部扇区 · 支持 Flipper .nfc / PM3 .json / .mct / .eml 无损互导",
                        icon = Icons.Outlined.Memory
                    )

                    if (scanProgress.running) {
                        LinearProgressIndicator(
                            progress = if (scanProgress.totalSectors > 0) {
                                scanProgress.currentSector.toFloat() / scanProgress.totalSectors
                            } else 0f,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${scanProgress.messageZh} (已命中 ${scanProgress.matchedSectorsCount}/${scanProgress.totalSectors} 扇区)",
                            style = ZeroTheme.typography.caption,
                            color = colors.accent
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.switchMode(ActiveTagMode.MIFARE_READ_DUMP) },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("贴卡读取扇区")
                        }
                        Button(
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
                        ZeroActionChip(
                            label = if (uiState.selectedMifareSectors == null) "勾选指定扇区" else "已选 ${uiState.selectedMifareSectors.size} 扇区",
                            leadingIcon = Icons.Outlined.Checklist,
                            onClick = { showSectorPickerDialog = true }
                        )
                        ZeroActionChip(
                            label = "导入 Flipper/PM3/MCT",
                            leadingIcon = Icons.Outlined.FileOpen,
                            onClick = { showImportDumpDialog = true }
                        )
                        if (uiState.latestDump != null) {
                            ZeroActionChip(
                                label = "导出 .nfc/.json/.mct",
                                onClick = { exportTextDialog = viewModel.exportDumpText(uiState.latestDump, "flipper") }
                            )
                            ZeroActionChip(
                                label = "Dump提取密钥入库",
                                onClick = { viewModel.extractAndImportKeysFromDump(uiState.latestDump) }
                            )
                            ZeroActionChip(
                                label = "上传变色龙槽#1",
                                onClick = { viewModel.uploadDumpToExternalHardwareSlot(1, uiState.latestDump, "M1_${uiState.latestDump.uidHex.takeLast(4)}") }
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ZeroBoolCheckbox(
                            checked = writeIncludeBlock0,
                            onCheckedChange = { writeIncludeBlock0 = it },
                            label = "写 0 块 UID"
                        )
                        ZeroBoolCheckbox(
                            checked = writeIncludeTrailers,
                            onCheckedChange = { writeIncludeTrailers = it },
                            label = "写各扇区尾块密钥"
                        )
                    }
                }
            }
        }

        // 2. 已保存本地转储库横向快选栏
        if (savedDumps.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "本地镜像转储库 (${savedDumps.size} 份 · 点击载入编辑器 / 对比)",
                            style = ZeroTheme.typography.label,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            savedDumps.forEach { entity ->
                                ZeroSelectableChip(
                                    label = "${entity.title} (${entity.uidHex})",
                                    selected = uiState.latestDump?.uidHex == entity.uidHex && uiState.latestDump?.remark == entity.title,
                                    onClick = { viewModel.loadSavedDumpToWorkbench(entity) },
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
                        style = ZeroTheme.typography.label,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    ZeroActionChip(
                        label = "另存镜像",
                        onClick = { viewModel.saveCurrentDumpToLibrary("编辑_${currentDump.uidHex}") }
                    )
                }
            }

            items(currentDump.sectors, key = { it.sectorIndex }) { sector ->
                val baselineSec = uiState.rollingCodeBaselineDump?.sectors?.firstOrNull { it.sectorIndex == sector.sectorIndex }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Sector ${sector.sectorIndex}",
                                style = ZeroTheme.typography.label.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "KeyA=${sector.keyAHex ?: "--"}  KeyB=${sector.keyBHex ?: "--"}",
                                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 10.5.sp),
                                color = colors.contentMuted
                            )
                        }
                        SectorKeyStatusMatrix(sector, colors)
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
        ManagedDialog(
            onDismiss = { showSectorPickerDialog = false },
            title = "按需勾选操作扇区 (M1 1K/4K)"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZeroActionChip(label = "全选 0..15", onClick = { selectedSet = (0..15).toSet() })
                    ZeroActionChip(label = "仅 0~1 扇区", onClick = { selectedSet = setOf(0, 1) })
                    ZeroActionChip(label = "清空", onClick = { selectedSet = emptySet() })
                }
                (0..15).chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { s ->
                            ZeroSelectableChip(
                                label = "S$s",
                                selected = s in selectedSet,
                                onClick = {
                                    selectedSet = if (s in selectedSet) selectedSet - s else selectedSet + s
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                DialogButtons(
                    cancelText = "恢复全部扇区",
                    confirmText = "应用选择",
                    onCancel = {
                        close {
                            viewModel.configureSelectedMifareSectors(null)
                            showSectorPickerDialog = false
                        }
                    },
                    onConfirm = {
                        close {
                            val effective = if (selectedSet.size == 16) null else selectedSet
                            viewModel.configureSelectedMifareSectors(effective)
                            showSectorPickerDialog = false
                        }
                    }
                )
            }
        }
    }

    // 跨硬件文本导入弹窗 (Flipper .nfc / PM3 .json / MCT .mct / .eml)
    if (showImportDumpDialog) {
        var dumpTitle by remember { mutableStateOf("") }
        var dumpText by remember { mutableStateOf("") }
        ManagedDialog(
            onDismiss = { showImportDumpDialog = false },
            title = "导入跨硬件扇区镜像"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "自动嗅探识别 Flipper Zero (.nfc v4)、Proxmark3/ChameleonUltra (.json mfcard)、MCT (.mct) 及 .eml 格式：",
                    style = ZeroTheme.typography.caption
                )
                TextField(
                    value = dumpTitle,
                    onValueChange = { dumpTitle = it },
                    label = "镜像备注标题",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextField(
                    value = dumpText,
                    onValueChange = { dumpText = it },
                    label = "粘贴文件内容",
                    maxLines = 10,
                    textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth()
                )
                DialogButtons(
                    cancelText = "取消",
                    confirmText = "解析导入",
                    onCancel = { close { showImportDumpDialog = false } },
                    onConfirm = {
                        if (dumpText.isNotBlank()) {
                            close {
                                viewModel.importDumpFromTextAutoDetect(dumpTitle, dumpText)
                                showImportDumpDialog = false
                            }
                        }
                    }
                )
            }
        }
    }

    // 导出跨硬件格式弹窗
    exportTextDialog?.let { currentExport ->
        val curDump = uiState.latestDump
        ManagedDialog(
            onDismiss = { exportTextDialog = null },
            title = "无损导出跨硬件镜像"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (curDump != null) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ZeroActionChip(label = "Flipper .nfc", onClick = { exportTextDialog = viewModel.exportDumpText(curDump, "flipper") })
                        ZeroActionChip(label = "PM3 .json", onClick = { exportTextDialog = viewModel.exportDumpText(curDump, "pm3") })
                        ZeroActionChip(label = ".mct", onClick = { exportTextDialog = viewModel.exportDumpText(curDump, "mct") })
                        ZeroActionChip(label = ".eml", onClick = { exportTextDialog = viewModel.exportDumpText(curDump, "eml") })
                    }
                }
                TextField(
                    value = currentExport,
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 12,
                    textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth()
                )
                DialogButtons(
                    cancelText = "关闭",
                    confirmText = "复制全文",
                    onCancel = { close { exportTextDialog = null } },
                    onConfirm = {
                        close {
                            copyTextToClipboard(context, "卡片转储镜像", currentExport)
                            exportTextDialog = null
                        }
                    }
                )
            }
        }
    }

    // 单块 16 字节精准编辑弹窗（含尾块 Access Bits 奇偶防锁死守卫）
    editingBlockTarget?.let { (secIdx, blkInSec, origHex) ->
        var hexEdit by remember(secIdx, blkInSec) { mutableStateOf(origHex) }
        ManagedDialog(
            onDismiss = { editingBlockTarget = null },
            title = "编辑扇区 $secIdx 块 $blkInSec (16字节/32位Hex)"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = hexEdit,
                    onValueChange = { hexEdit = it.uppercase() },
                    label = "32 位十六进制数据",
                    singleLine = true,
                    textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "当前长度：${hexEdit.replace(" ", "").length} / 32 位（尾块修改会自动校验 Access Bits 合法性防止锁死扇区）",
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
                DialogButtons(
                    cancelText = "取消",
                    confirmText = "更新块数据",
                    onCancel = { close { editingBlockTarget = null } },
                    onConfirm = {
                        close {
                            viewModel.updateCurrentDumpBlock(secIdx, blkInSec, hexEdit)
                            editingBlockTarget = null
                        }
                    }
                )
            }
        }
    }
}

/**
 * 零内置密钥管理与温控并发调度器面板：
 * 严守「0 条内置密钥」铁律，不预填任何默认密码示例按钮，100% 由用户自主选择外部密钥文件批量导入或手动输入管理！
 */
@Composable
private fun ZeroBuiltinKeyVaultPane(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    val savedKeys by viewModel.savedKeys.collectAsState()
    val tuning by viewModel.keyScanTuningConfig.collectAsState()

    var singleKeyInput by remember { mutableStateOf("") }
    var rawKeyInput by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("我的门禁密钥") }
    var workerThreads by remember(tuning.workerThreads) { mutableFloatStateOf(tuning.workerThreads.toFloat()) }
    var rfCooldownMs by remember(tuning.rfAttemptCooldownMs) { mutableFloatStateOf(tuning.rfAttemptCooldownMs.toFloat()) }

    val vaultFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val sb = StringBuilder()
            val names = mutableListOf<String>()
            uris.forEach { uri ->
                names += queryUriDisplayName(context, uri)
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
                if (!text.isNullOrBlank()) sb.append('\n').append(text)
            }
            val merged = sb.toString()
            if (merged.isNotBlank()) {
                val label = if (names.size == 1) names.first() else "${names.first()} 等 ${names.size} 个文件"
                viewModel.importMifareKeysFromFileContent(
                    rawFileContent = merged,
                    fileDisplayName = label,
                    groupNameOverride = groupName.ifBlank { "文件导入" }
                )
            } else {
                Toast.makeText(context, "未能从所选文件中读取有效文本", Toast.LENGTH_SHORT).show()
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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "用户自有 Mifare 密钥本（当前 ${savedKeys.size} 把 · 内置 0 把）",
                        subtitle = "本软件不包含任何硬编码扇区密钥，支持从外部文件一键批量去重导入（.keys/.dic/.txt/.mct/.json/.nfc）或手动输入已知密钥",
                        icon = Icons.Outlined.Key
                    )

                    TextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = "密钥分组标签",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // 1. 外部文件一键批量导入按钮
                    Button(
                        onClick = { vaultFilePickerLauncher.launch(arrayOf("*/*")) },
                        variant = ButtonVariant.Primary,
                        minHeight = 46.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("选择本地密钥文件批量导入（支持多选文件去重）", fontWeight = FontWeight.Bold)
                    }

                    HorizontalDivider()

                    // 2. 已知单把密钥快速添加
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = singleKeyInput,
                            onValueChange = { singleKeyInput = it.uppercase() },
                            label = "手动输入已知单把密钥 (12位Hex)",
                            singleLine = true,
                            textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily, fontSize = 13.sp),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "添加密钥",
                            variant = ButtonVariant.Primary,
                            onClick = {
                                if (singleKeyInput.isNotBlank()) {
                                    viewModel.importExternalKeyDictionaryParallel(
                                        rawText = singleKeyInput,
                                        groupName = groupName.ifBlank { "手动录入" }
                                    )
                                    singleKeyInput = ""
                                }
                            }
                        )
                    }

                    // 3. 多行粘贴 / 外部求解器输出提取
                    TextField(
                        value = rawKeyInput,
                        onValueChange = { rawKeyInput = it },
                        label = "或批量粘贴多行 6 字节密钥（支持 # 注释、0x 前缀、冒号分隔）",
                        maxLines = 8,
                        textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 12.sp),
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
                        TextButton(
                            text = "智能提取 12H",
                            onClick = {
                                if (rawKeyInput.isNotBlank()) {
                                    viewModel.importKeysFromExternalSolverOutput(rawKeyInput, groupName.ifBlank { "外部回填" })
                                    rawKeyInput = ""
                                }
                            }
                        )
                    }
                }
            }
        }

        // 本机温控负压与并发调度调优
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(
                        title = "本机温控负压监测 & 射频冷却调度器",
                        subtitle = "防止高频认证打挂系统 com.android.nfc 守护进程，参数上限完全开放不锁死",
                        icon = Icons.Outlined.Thermostat,
                        trailing = {
                            ZeroActionChip(label = "采样负载", onClick = { viewModel.refreshDeviceLoadSnapshot() })
                        }
                    )
                    uiState.latestDeviceLoadSnapshot?.let { snap ->
                        Text(
                            text = "CPU ${snap.cpuCores}核 · 可用内存 ${snap.availableRamMb}/${snap.totalRamMb}MB · 温控=${snap.thermalDescriptionZh}\n${snap.loadAdviceZh}",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                    }
                    Text("并发解析工作线程数：${workerThreads.toInt()}", style = ZeroTheme.typography.label)
                    Slider(
                        value = workerThreads,
                        onValueChange = {
                            workerThreads = it
                            viewModel.updateKeyScanConcurrencyAndCooldown(it.toInt(), rfCooldownMs.toLong(), tuning.autoThrottleOnHighLoad)
                        },
                        valueRange = 1f..16f
                    )
                    Text("单次射频认证冷却间隔：${rfCooldownMs.toLong()} ms", style = ZeroTheme.typography.label)
                    Slider(
                        value = rfCooldownMs,
                        onValueChange = {
                            rfCooldownMs = it
                            viewModel.updateKeyScanConcurrencyAndCooldown(workerThreads.toInt(), it.toLong(), tuning.autoThrottleOnHighLoad)
                        },
                        valueRange = 0f..30f
                    )
                }
            }
        }

        // 已存用户密钥分组列表
        if (savedKeys.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "已存用户密钥 (${savedKeys.size} 条)",
                        style = ZeroTheme.typography.label,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "清空密钥库",
                        containerColor = colors.danger.copy(alpha = 0.16f),
                        contentColor = colors.danger,
                        minHeight = 32.dp,
                        onClick = { viewModel.clearAllSavedKeys() }
                    )
                }
            }
            items(savedKeys.take(100), key = { it.keyHex }) { keyItem ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.outline.copy(alpha = 0.22f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = keyItem.keyHex,
                            style = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPillBadge(text = keyItem.groupName, active = true)
                        Spacer(Modifier.width(6.dp))
                        IconButton(
                            onClick = { viewModel.deleteSavedKey(keyItem.keyHex) },
                            minHeight = 26.dp,
                            minWidth = 26.dp
                        ) {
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

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "全代系魔术白卡探测 & 通用 UID 改写器",
                        subtitle = uiState.latestMagicGeneration?.let { "最近探测结果：${it.labelZh}" }
                            ?: "自动鉴别 Gen1A(0x40/43) / Gen2 CUID·UFUID / Gen3(90F0) / Gen4(0xCF) / Magic NTAG",
                        icon = Icons.Outlined.AutoFixNormal
                    )
                    Button(
                        onClick = { viewModel.switchMode(ActiveTagMode.MIFARE_DETECT_MAGIC_GENERATION) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("贴白卡无损探测魔术卡代系")
                    }
                    HorizontalDivider()
                    TextField(
                        value = targetUidHex,
                        onValueChange = { targetUidHex = it },
                        label = "目标新 UID (4B=8位Hex / 7B=14位Hex / 10B=20位Hex)",
                        singleLine = true,
                        textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    MagicUidWriteMode.entries.forEach { m ->
                        ZeroRadioOptionRow(
                            label = m.labelZh,
                            selected = uidWriteMode == m,
                            onClick = { uidWriteMode = m }
                        )
                    }
                    if (uidWriteMode == MagicUidWriteMode.GEN2_CUID_SECTOR0) {
                        ZeroBoolCheckbox(
                            checked = sealUfuid,
                            onCheckedChange = { sealUfuid = it },
                            label = "写完立即发送 0xE100 永久封锁 UFUID 卡过门禁防火墙"
                        )
                    }
                    Button(
                        onClick = { viewModel.armUniversalUidChanger(targetUidHex, uidWriteMode, sealUfuid) },
                        variant = ButtonVariant.Primary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("锁定改号参数 · 贴魔术卡立即改写 UID")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "门禁滚动码 / 动态计次防刷死双快照审计",
                        subtitle = "实测对比「母卡刷门禁前 vs 刷门禁后」全扇区字节变化，防止复制子卡把原母卡刷失效！",
                        icon = Icons.Outlined.GppMaybe
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.switchMode(ActiveTagMode.ROLLING_CODE_SNAPSHOT_BEFORE) },
                            modifier = Modifier.weight(1f)
                        ) { Text("① 采集刷卡前快照") }
                        Button(
                            onClick = { viewModel.switchMode(ActiveTagMode.ROLLING_CODE_COMPARE_AFTER) },
                            enabled = uiState.rollingCodeBaselineDump != null,
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) { Text("② 刷门禁后对比") }
                    }
                    uiState.latestRollingCodeReport?.let { audit ->
                        AccentBanner(
                            text = "${audit.riskLevel.labelZh}\n${audit.adviceZh}\n" +
                                audit.findingsZh.take(5).joinToString("\n") { "• $it" }
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "M1 标准值块 (Value Block) 硬件加减值操作",
                        subtitle = uiState.latestValueBlockInt?.let { "最近操作后值块读数 = $it" }
                            ?: "原生支持 16B 正反码校验初始化、硬件 increment / decrement + transfer",
                        icon = Icons.Outlined.Exposure
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(vbSector, { vbSector = it }, label = "扇区号", singleLine = true, modifier = Modifier.weight(1f))
                        TextField(vbBlock, { vbBlock = it }, label = "扇区内块(0..2)", singleLine = true, modifier = Modifier.weight(1f))
                    }
                    TextField(
                        value = vbKeyHex,
                        onValueChange = { vbKeyHex = it },
                        label = "扇区认证密钥 (12位Hex，用户提供)",
                        singleLine = true,
                        textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(vbInitVal, { vbInitVal = it }, label = "初始化新值(可空)", singleLine = true, modifier = Modifier.weight(1f))
                        TextField(vbDelta, { vbDelta = it }, label = "增减量(如 100 或 -50)", singleLine = true, modifier = Modifier.weight(1f))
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
                        variant = ButtonVariant.Primary,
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
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Gen4 GUI — Ultimate Magic Card (0xCF 协议)",
                        subtitle = "0 内置密码红线：请先输入您卡片的 4 字节（8 位 Hex）Gen4 后门密码；支持手机内置 NFC 与全部外接读卡器统一烧录",
                        icon = Icons.Outlined.AutoFixHigh
                    )

                    TextField(
                        value = cfg.password4Hex,
                        onValueChange = { pwd -> viewModel.updateGen4GuiConfig { it.copy(password4Hex = pwd.uppercase()) } },
                        label = "Gen4 4 字节后门密码 (8 位 Hex，必填，0 内置)",
                        singleLine = true,
                        textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = "读取当前 Gen4 配置",
                            onClick = { viewModel.armGen4ReadConfig() },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "从已读原卡一键提取",
                            onClick = { viewModel.fillGen4GuiFromLatestInspectedCard() },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider()
                    Text("1. Mifare 卡品协议族 (Card Family)", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Gen4MifareFamily.entries.forEach { fam ->
                            ZeroSelectableChip(
                                label = fam.labelEn,
                                selected = cfg.mifareFamily == fam,
                                onClick = {
                                    viewModel.updateGen4GuiConfig { it.copy(mifareFamily = fam) }
                                    viewModel.autoRecommendGen4Preset()
                                }
                            )
                        }
                    }

                    if (cfg.mifareFamily == Gen4MifareFamily.ULTRALIGHT) {
                        Text("Ultralight / NTAG 细分型号", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Gen4UltralightSubMode.entries.forEach { sub ->
                                ZeroSelectableChip(
                                    label = sub.labelEn,
                                    selected = cfg.ultralightSubMode == sub,
                                    onClick = {
                                        viewModel.updateGen4GuiConfig { it.copy(ultralightSubMode = sub) }
                                        viewModel.autoRecommendGen4Preset()
                                    }
                                )
                            }
                        }
                    }

                    Text("2. UID 长度 & 卡号配置", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Gen4UidLength.entries.forEach { len ->
                            ZeroSelectableChip(
                                label = len.labelEn,
                                selected = cfg.uidLength == len,
                                onClick = {
                                    viewModel.updateGen4GuiConfig { it.copy(uidLength = len) }
                                    viewModel.autoRecommendGen4Preset()
                                }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        ZeroActionChip(
                            label = "随机合规 UID",
                            onClick = { viewModel.randomizeGen4Uid() }
                        )
                    }

                    TextField(
                        value = cfg.uidHex,
                        onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(uidHex = v.uppercase()) } },
                        label = "UID (${cfg.uidLength.byteCount * 2} 位 Hex)",
                        singleLine = true,
                        textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = cfg.sakHex,
                            onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(sakHex = v.uppercase()) } },
                            label = "SAK (2H)",
                            singleLine = true,
                            textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier.weight(1f)
                        )
                        TextField(
                            value = cfg.atqaHex,
                            onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(atqaHex = v.uppercase()) } },
                            label = "ATQA 线序(4H)",
                            singleLine = true,
                            textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier.weight(1f)
                        )
                        TextField(
                            value = cfg.blocksCount.toString(),
                            onValueChange = { v ->
                                val n = v.toIntOrNull() ?: 64
                                viewModel.updateGen4GuiConfig { it.copy(blocksCount = n) }
                            },
                            label = "总块数",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    TextField(
                        value = cfg.atsHex,
                        onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(atsHex = v.uppercase()) } },
                        label = "ATS 历史应答字节 (SAK=20/28 必填，如 7577810280)",
                        singleLine = true,
                        textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )

                    TextField(
                        value = cfg.factoryInfoHex,
                        onValueChange = { v -> viewModel.updateGen4GuiConfig { it.copy(factoryInfoHex = v.uppercase()) } },
                        label = "Factory Info 厂商区 (16 位 Hex，选填)",
                        singleLine = true,
                        textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("3. Shadow 影子断电还原模式", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Gen4ShadowMode.entries.forEach { sm ->
                            ZeroSelectableChip(
                                label = "${sm.labelEn}: ${sm.labelZh.substringBefore('(')}",
                                selected = cfg.shadowMode == sm,
                                onClick = { viewModel.updateGen4GuiConfig { it.copy(shadowMode = sm) } }
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = cfg.block0Writable,
                            onCheckedChange = { b -> viewModel.updateGen4GuiConfig { it.copy(block0Writable = b) } }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("允许常规指令直写 Block 0 (开启后退化兼容 CUID 直写)", style = ZeroTheme.typography.caption)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.armGen4ExecuteConfig() },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("锁定 · 贴手机烧录 Gen4")
                        }
                        if (extConnected) {
                            TextButton(
                                text = "外设立即烧录",
                                onClick = { viewModel.executeGen4ViaConnectedExternalReader() }
                            )
                        }
                    }
                }
            }
        }

        uiState.latestGen4ExecutionReport?.let { rep ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(title = "Gen4 执行回执 & 等价 CLI 指令", subtitle = rep.summaryZh, icon = Icons.Outlined.CheckCircle)
                        CopyableParamRow("最终组装 Block 0 (16B)", rep.finalBlock0Hex)
                        CopyableParamRow("等价 PM3 / CLI 指令集", rep.cliEquivalentCommands.joinToString("\n"))
                    }
                }
            }
        }
    }
}

/** 扇区密钥/读取状态矩阵：以三个状态胶囊直观展示 KeyA、KeyB 命中与块读取状态。 */
@Composable
fun SectorKeyStatusMatrix(sector: MifareSectorData, colors: ZeroColors) {
    val keyAColor = when (sector.keyAStatus) {
        SectorKeyStatus.HIT -> colors.success
        SectorKeyStatus.MISS -> colors.danger
        SectorKeyStatus.UNKNOWN -> colors.contentMuted
    }
    val keyBColor = when (sector.keyBStatus) {
        SectorKeyStatus.HIT -> colors.success
        SectorKeyStatus.MISS -> colors.danger
        SectorKeyStatus.UNKNOWN -> colors.contentMuted
    }
    val readColor = when (sector.blockReadStatus) {
        SectorBlockReadStatus.SUCCESS -> colors.success
        SectorBlockReadStatus.PARTIAL -> colors.accent
        SectorBlockReadStatus.FAILED -> colors.danger
        SectorBlockReadStatus.UNREAD -> colors.contentMuted
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 4.dp)
    ) {
        StatusMatrixPill("KeyA", sector.keyAStatus.name, keyAColor, colors)
        StatusMatrixPill("KeyB", sector.keyBStatus.name, keyBColor, colors)
        StatusMatrixPill("读取", sector.blockReadStatus.name, readColor, colors)
    }
}

/** 状态矩阵中的单个状态胶囊。 */
@Composable
private fun StatusMatrixPill(label: String, status: String, color: androidx.compose.ui.graphics.Color, colors: ZeroColors) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(color.copy(alpha = 0.16f))
            .padding(4.dp)
    ) {
        Text(
            text = "$label $status",
            style = ZeroTheme.typography.caption,
            color = color,
            fontWeight = FontWeight.Medium
        )
    }
}
