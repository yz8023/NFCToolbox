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
import cn.nfctoolbox.data.CardProductClassifier
import cn.nfctoolbox.data.HistoryExportFormat
import cn.nfctoolbox.data.ReadHistoryEntity
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import com.zeroui.kit.components.Card as ZeroCard
import com.zeroui.kit.components.SegmentedTabs
import kotlinx.coroutines.launch

/**
 * 动态按需聚合的分类卡包：
 * - 绝不预先建立空白分类！
 * - 仅根据用户实际读取/归档的卡片动态生成对应分类组（例如读取了 10 张银行卡，卡包内只会展示「银行卡 (10)」这一组，点开或筛选即可查看全部 10 张卡片）。
 */
@Composable
fun WalletCategoriesScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onJumpToDashboardDetail: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dynamicCategories by viewModel.cardCategories.collectAsState()
    val assignableCatalog by viewModel.allAssignableCategoryCatalog.collectAsState()
    val allReadHistory by viewModel.readHistory.collectAsState()
    val filteredHistory by viewModel.filteredReadHistory.collectAsState()
    val writeHistory by viewModel.writeHistory.collectAsState()
    val slots by viewModel.emulationSlots.collectAsState()

    var subTabIndex by remember { mutableIntStateOf(0) } // 0=动态分类卡包, 1=模拟卡槽, 2=写入日志
    var searchKeyword by remember { mutableStateOf("") }
    var editingHistoryItem by remember { mutableStateOf<ReadHistoryEntity?>(null) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showRulebookDialog by remember { mutableStateOf(false) }
    var exportedReportDialogText by remember { mutableStateOf<String?>(null) }
    var showAddManualSlotDialog by remember { mutableStateOf(false) }

    // 记录每个动态分类分组的展开/收起状态（默认展开）
    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }

    // 当选中的分类被清空卡片后自动回退到 ALL
    LaunchedEffect(dynamicCategories, uiState.selectedCategoryFilter) {
        if (uiState.selectedCategoryFilter != "ALL" &&
            dynamicCategories.none { it.categoryCode == uiState.selectedCategoryFilter }
        ) {
            viewModel.selectCategoryFilter("ALL")
        }
    }

    val searchedItems = remember(filteredHistory, searchKeyword) {
        if (searchKeyword.isBlank()) filteredHistory
        else filteredHistory.filter {
            it.uidHex.contains(searchKeyword, true) ||
                it.cardTypeZh.contains(searchKeyword, true) ||
                it.remark.contains(searchKeyword, true)
        }
    }

    val groupedDynamicCards = remember(searchedItems, dynamicCategories) {
        val orderMap = dynamicCategories.mapIndexed { index, c -> c.categoryCode to index }.toMap()
        searchedItems
            .groupBy { it.categoryCode }
            .entries
            .sortedBy { orderMap[it.key] ?: 999 }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 顶部分段切换（使用 NEW-UI SegmentedTabs 支持液态玻璃回弹滑块）+ 6 层分类规范入口
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SegmentedTabs(
                labels = listOf(
                    "动态卡包 (${allReadHistory.size})",
                    "模拟卡槽 (${slots.size})",
                    "写入日志 (${writeHistory.size})"
                ),
                selectedIndex = subTabIndex,
                onSelected = { subTabIndex = it },
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showRulebookDialog = true }) {
                Icon(Icons.AutoMirrored.Outlined.Rule, contentDescription = "6层分类规范")
            }
        }

        when (subTabIndex) {
            0 -> {
                // 仅在已有实际读卡记录时渲染动态分类胶囊栏（绝不展示任何 0 张卡的空分类）
                if (dynamicCategories.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (dynamicCategories.size > 1) {
                            FilterChip(
                                selected = uiState.selectedCategoryFilter == "ALL",
                                onClick = { viewModel.selectCategoryFilter("ALL") },
                                label = { Text("全部已读 (${allReadHistory.size})") }
                            )
                        }
                        dynamicCategories.forEach { cat ->
                            val count = allReadHistory.count { it.categoryCode == cat.categoryCode }
                            if (count > 0) {
                                FilterChip(
                                    selected = uiState.selectedCategoryFilter == cat.categoryCode ||
                                        (dynamicCategories.size == 1 && uiState.selectedCategoryFilter == "ALL"),
                                    onClick = {
                                        if (uiState.selectedCategoryFilter == cat.categoryCode) {
                                            viewModel.selectCategoryFilter("ALL")
                                        } else {
                                            viewModel.selectCategoryFilter(cat.categoryCode)
                                        }
                                    },
                                    label = { Text("${cat.displayNameZh} ($count)") }
                                )
                            }
                        }
                    }

                    // 搜索框与导出工具栏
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
                            shape = RoundedCornerShape(14.dp),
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
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (allReadHistory.isEmpty()) {
                        item {
                            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.AccountBalanceWallet,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "卡包目前为空 · 不预建任何空白分类",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "将任意卡片贴近手机背面读取后，系统才会按实际卡片协议自动生成对应的卡品分组（例如刷 10 张银行卡，即自动生成唯一的「银行卡 (10)」分组）。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else if (searchedItems.isEmpty()) {
                        item {
                            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.outline)
                                    Text("未找到匹配的已存卡片", style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    } else {
                        groupedDynamicCards.forEach { (catCode, cardsInGroup) ->
                            val catName = dynamicCategories.firstOrNull { it.categoryCode == catCode }?.displayNameZh
                                ?: CardProductClassifier.categoryNameOf(catCode)
                            val visual = resolveCategoryVisualStyle(catCode)
                            val isCollapsed = collapsedGroups[catCode] == true

                            item(key = "group_header_$catCode") {
                                ZeroCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { collapsedGroups[catCode] = !isCollapsed }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = visual.icon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = catName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "共归档 ${cardsInGroup.size} 张实测卡片 · 点击${if (isCollapsed) "展开" else "折叠"}该组",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        StatusPillBadge(text = "${cardsInGroup.size} 张", active = true)
                                        Icon(
                                            imageVector = if (isCollapsed) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (!isCollapsed) {
                                items(cardsInGroup, key = { it.id }) { item ->
                                    SkeuomorphicNfcCard(
                                        title = item.remark.ifBlank { item.cardTypeZh },
                                        uidFormatted = item.uidHex,
                                        categoryCode = item.categoryCode,
                                        subtitle = "${item.cardTypeZh} · 归档于 ${formatShortTime(item.timestampMs)}",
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
                        ZeroCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(14.dp),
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
                            ZeroCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "暂无写卡记录",
                                    modifier = Modifier.padding(24.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(writeHistory, key = { it.id }) { wh ->
                            ZeroCard(modifier = Modifier.fillMaxWidth()) {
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

    // 编辑历史备注与分类改派弹窗（支持改派到任意标准分类或新建专属分类）
    editingHistoryItem?.let { target ->
        var remark by remember(target.id) { mutableStateOf(target.remark) }
        var selectedCat by remember(target.id) { mutableStateOf(target.categoryCode) }
        AlertDialog(
            onDismissRequest = { editingHistoryItem = null },
            title = { Text("编辑卡片备注与所属分组") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = remark,
                        onValueChange = { remark = it },
                        label = { Text("卡片备注名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("调整所属分组：", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { showAddCategoryDialog = true }) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("自定义分组", fontSize = 12.sp)
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(assignableCatalog, key = { it.categoryCode }) { cat ->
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

    // 新建自定义分组名称（仅当有卡片实际归入该分组时才会在卡包外层展示）
    if (showAddCategoryDialog) {
        var code by remember { mutableStateOf("") }
        var nameZh by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text("新增自定义卡片分组") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameZh,
                        onValueChange = { nameZh = it },
                        label = { Text("分组中文名称（如：公司考勤卡）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("英文代号（选填，留空自动生成）") },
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
                }) { Text("保存分组") }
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
