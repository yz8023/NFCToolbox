package cn.nfctoolbox.presentation.ui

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.nfctoolbox.data.HistoryExportFormat
import cn.nfctoolbox.data.ReadHistoryEntity
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import kotlinx.coroutines.launch

@Composable
fun WalletCategoriesScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onJumpToDashboardDetail: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories by viewModel.cardCategories.collectAsState()
    val allReadHistory by viewModel.readHistory.collectAsState()
    val filteredHistory by viewModel.filteredReadHistory.collectAsState()
    val writeHistory by viewModel.writeHistory.collectAsState()
    val slots by viewModel.emulationSlots.collectAsState()

    var subTabIndex by remember { mutableIntStateOf(0) } // 0=读取卡包, 1=模拟卡槽, 2=写入记录
    var searchKeyword by remember { mutableStateOf("") }
    var editingHistoryItem by remember { mutableStateOf<ReadHistoryEntity?>(null) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showRulebookDialog by remember { mutableStateOf(false) }
    var exportedReportDialogText by remember { mutableStateOf<String?>(null) }
    var showAddManualSlotDialog by remember { mutableStateOf(false) }

    val searchedItems = remember(filteredHistory, searchKeyword) {
        if (searchKeyword.isBlank()) filteredHistory
        else filteredHistory.filter {
            it.uidHex.contains(searchKeyword, true) ||
                it.cardTypeZh.contains(searchKeyword, true) ||
                it.remark.contains(searchKeyword, true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 顶部分段切换 + 标准规范入口
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                listOf("分类卡包 (${allReadHistory.size})", "模拟卡槽 (${slots.size})", "写入日志 (${writeHistory.size})")
                    .forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = subTabIndex == idx,
                            onClick = { subTabIndex = idx },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3)
                        ) {
                            Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
            }
            IconButton(onClick = { showRulebookDialog = true }) {
                Icon(Icons.AutoMirrored.Outlined.Rule, contentDescription = "6层分类规范")
            }
        }

        when (subTabIndex) {
            0 -> {
                // 12 大分类筛选胶囊栏 + 自定义分类新增
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = uiState.selectedCategoryFilter == "ALL",
                        onClick = { viewModel.selectCategoryFilter("ALL") },
                        label = { Text("全部 (${allReadHistory.size})") }
                    )
                    categories.forEach { cat ->
                        val count = allReadHistory.count { it.categoryCode == cat.categoryCode }
                        FilterChip(
                            selected = uiState.selectedCategoryFilter == cat.categoryCode,
                            onClick = { viewModel.selectCategoryFilter(cat.categoryCode) },
                            label = {
                                Text("${cat.displayNameZh}${if (count > 0) " ($count)" else ""}")
                            },
                            trailingIcon = if (!cat.isBuiltIn) {
                                {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = "删除自定义分类",
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { viewModel.deleteCustomCategory(cat.categoryCode) }
                                    )
                                }
                            } else null
                        )
                    }
                    AssistChip(
                        onClick = { showAddCategoryDialog = true },
                        leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("新建分类") }
                    )
                }

                // 搜索框与批量导出工具条
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchKeyword,
                        onValueChange = { searchKeyword = it },
                        placeholder = { Text("搜索卡号 UID / 备注 / 型号...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(onClick = {
                        scope.launch {
                            exportedReportDialogText = viewModel.exportReadHistory(HistoryExportFormat.CSV)
                        }
                    }) {
                        Icon(Icons.Outlined.IosShare, contentDescription = "导出历史")
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (searchedItems.isEmpty()) {
                        item {
                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.outline)
                                    Text("当前分类暂无归档卡片", style = MaterialTheme.typography.titleSmall)
                                    Text("贴近手机背面读取任意卡片后，系统将按 6 层标准决策树自动归入对应卡品分类。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } else {
                        items(searchedItems, key = { it.id }) { item ->
                            SkeuomorphicNfcCard(
                                title = item.remark.ifBlank { item.cardTypeZh },
                                uidFormatted = item.uidHex,
                                categoryCode = item.categoryCode,
                                subtitle = "${item.cardTypeZh} · 归档时间 ${formatShortTime(item.timestampMs)}",
                                extraBadgeRight = "#${item.id}",
                                onClick = {
                                    viewModel.viewReadHistoryReport(item)
                                    onJumpToDashboardDetail()
                                },
                                footerActions = {
                                    FilledTonalButton(
                                        onClick = {
                                            viewModel.viewReadHistoryReport(item)
                                            onJumpToDashboardDetail()
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                    ) {
                                        Text("查看详情", fontSize = 12.sp)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            viewModel.saveEmulationCardSlot(
                                                slotName = item.remark.ifBlank { item.cardTypeZh.take(10) },
                                                uidHex = item.uidHex
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                    ) {
                                        Text("加入模拟槽", fontSize = 12.sp)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = { editingHistoryItem = item }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "编辑分类与备注", tint = Color.White)
                                    }
                                    IconButton(onClick = { viewModel.deleteReadHistoryItem(item.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "删除", tint = Color.White.copy(alpha = 0.85f))
                                    }
                                }
                            )
                        }
                    }
                }
            }

            1 -> {
                // 多卡槽模拟钱包管理（联动快捷磁贴与桌面小组件）
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("四级渐进式模拟钱包", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "支持手工录入 4/7/10 字节门禁 UID 或从读卡记录导入，下拉系统控制中心「NFC 一键切卡」磁贴即可免开 App 循环切换。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Button(onClick = { showAddManualSlotDialog = true }) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("新增卡槽")
                                }
                            }
                        }
                    }
                    items(slots, key = { it.id }) { slot ->
                        SkeuomorphicNfcCard(
                            title = slot.slotName,
                            uidFormatted = slot.uidHex,
                            categoryCode = slot.categoryCode,
                            subtitle = "SAK=0x%02X · HCE载荷=%s".format(
                                slot.sakByte,
                                if (slot.hceNdefHex.isNotBlank()) "${slot.hceNdefHex.length / 2}B" else "纯UID"
                            ),
                            isEmulatingNow = slot.isActive,
                            footerActions = {
                                FilledTonalButton(
                                    onClick = { viewModel.activateEmulationCardSlot(context, slot) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text(if (slot.isActive) "重新广播激活" else "立即激活模拟", fontSize = 12.sp)
                                }
                                if (slot.isActive) {
                                    OutlinedButton(
                                        onClick = { viewModel.stopAllEmulationAndRestoreDefault() },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("停用恢复", fontSize = 12.sp)
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { viewModel.deleteEmulationCardSlot(slot.id) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "删除", tint = Color.White)
                                }
                            }
                        )
                    }
                }
            }

            2 -> {
                // 写入操作审计历史
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (writeHistory.isEmpty()) {
                        item {
                            Text(
                                "暂无写卡记录",
                                modifier = Modifier.padding(24.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(writeHistory, key = { it.id }) { wh ->
                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(wh.operationTypeZh, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                        StatusPillBadge(
                                            text = if (wh.verifiedSuccess) "回读校验一致✓" else "未校验",
                                            active = wh.verifiedSuccess
                                        )
                                    }
                                    Text(
                                        text = "目标 UID: ${wh.targetUidHex} · ${formatShortTime(wh.timestampMs)}",
                                        fontFamily = MonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(wh.summaryZh, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 编辑历史备注与分类改派弹窗
    editingHistoryItem?.let { target ->
        var remark by remember(target.id) { mutableStateOf(target.remark) }
        var selectedCat by remember(target.id) { mutableStateOf(target.categoryCode) }
        AlertDialog(
            onDismissRequest = { editingHistoryItem = null },
            title = { Text("编辑备注与卡品分类") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = remark,
                        onValueChange = { remark = it },
                        label = { Text("卡片备注名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("改派所属分类：", style = MaterialTheme.typography.labelMedium)
                    Column(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        categories.take(8).forEach { cat ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedCat = cat.categoryCode }
                            ) {
                                RadioButton(selected = selectedCat == cat.categoryCode, onClick = { selectedCat = cat.categoryCode })
                                Text(cat.displayNameZh, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateReadHistoryRemark(target.id, remark.trim())
                    viewModel.assignReadHistoryCategory(target.id, selectedCat)
                    editingHistoryItem = null
                }) { Text("保存修改") }
            },
            dismissButton = {
                TextButton(onClick = { editingHistoryItem = null }) { Text("取消") }
            }
        )
    }

    // 新建自定义卡品分类弹窗
    if (showAddCategoryDialog) {
        var code by remember { mutableStateOf("") }
        var nameZh by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text("新增自定义卡品分类") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameZh,
                        onValueChange = { nameZh = it },
                        label = { Text("分类中文名称（如：园区饭卡 / 考勤贴）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("分类英文代号（选填，留空自动生成）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (nameZh.isNotBlank()) {
                        viewModel.createOrUpdateCustomCategory(code, nameZh)
                        showAddCategoryDialog = false
                    }
                }) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategoryDialog = false }) { Text("取消") }
            }
        )
    }

    // 手动新增模拟卡槽弹窗
    if (showAddManualSlotDialog) {
        var slotName by remember { mutableStateOf("") }
        var uidHex by remember { mutableStateOf("12345678") }
        var sakHex by remember { mutableStateOf("08") }
        AlertDialog(
            onDismissRequest = { showAddManualSlotDialog = false },
            title = { Text("手动创建门禁模拟卡槽") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = slotName,
                        onValueChange = { slotName = it },
                        label = { Text("卡槽名称（如：单元门禁）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = uidHex,
                        onValueChange = { uidHex = it },
                        label = { Text("4/7/10字节 UID (8/14/20位Hex)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sakHex,
                        onValueChange = { sakHex = it },
                        label = { Text("SAK 字节 (Hex，如 08 或 20)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val sak = sakHex.trim().toIntOrNull(16) ?: 0x08
                    viewModel.saveEmulationCardSlot(
                        slotName = slotName.ifBlank { "门禁_${uidHex.takeLast(4)}" },
                        uidHex = uidHex,
                        sakByte = sak
                    )
                    showAddManualSlotDialog = false
                }) { Text("保存卡槽") }
            },
            dismissButton = {
                TextButton(onClick = { showAddManualSlotDialog = false }) { Text("取消") }
            }
        )
    }

    // 6 层标准决策树规范说明弹窗
    if (showRulebookDialog) {
        AlertDialog(
            onDismissRequest = { showRulebookDialog = false },
            title = { Text("6 层标准卡品自动分类决策树") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(viewModel.standardClassificationRulebook) { spec ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${spec.priorityLayer} · ${spec.ruleId}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(spec.standardReference, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(spec.matchConditionZh, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRulebookDialog = false }) { Text("了解") }
            }
        )
    }

    // 历史导出文本复制弹窗
    exportedReportDialogText?.let { reportText ->
        AlertDialog(
            onDismissRequest = { exportedReportDialogText = null },
            title = { Text("导出读卡历史报表") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch { exportedReportDialogText = viewModel.exportReadHistory(HistoryExportFormat.CSV) }
                        }) { Text("CSV", fontSize = 12.sp) }
                        OutlinedButton(onClick = {
                            scope.launch { exportedReportDialogText = viewModel.exportReadHistory(HistoryExportFormat.JSON) }
                        }) { Text("JSON", fontSize = 12.sp) }
                        OutlinedButton(onClick = {
                            scope.launch { exportedReportDialogText = viewModel.exportReadHistory(HistoryExportFormat.PLAIN_TEXT) }
                        }) { Text("纯文本", fontSize = 12.sp) }
                    }
                    OutlinedTextField(
                        value = reportText,
                        onValueChange = {},
                        readOnly = true,
                        maxLines = 10,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    copyTextToClipboard(context, "读卡历史报表", reportText)
                    exportedReportDialogText = null
                }) { Text("复制导出内容") }
            },
            dismissButton = {
                TextButton(onClick = { exportedReportDialogText = null }) { Text("关闭") }
            }
        )
    }
}
