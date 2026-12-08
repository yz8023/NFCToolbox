package cn.nfctoolbox.presentation.ui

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
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.EmptyState
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.launch

@Composable
fun WalletCategoriesScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onJumpToDashboardDetail: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = ZeroTheme.colors
    val dynamicCategories by viewModel.cardCategories.collectAsState()
    val assignableCatalog by viewModel.allAssignableCategoryCatalog.collectAsState()
    val allReadHistory by viewModel.readHistory.collectAsState()
    val filteredHistory by viewModel.filteredReadHistory.collectAsState()
    val writeHistory by viewModel.writeHistory.collectAsState()
    val slots by viewModel.emulationSlots.collectAsState()

    var subTabIndex by remember { mutableIntStateOf(0) }
    var searchKeyword by remember { mutableStateOf("") }
    var editingHistoryItem by remember { mutableStateOf<ReadHistoryEntity?>(null) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showRulebookDialog by remember { mutableStateOf(false) }
    var exportedReportDialogText by remember { mutableStateOf<String?>(null) }
    var showAddManualSlotDialog by remember { mutableStateOf(false) }

    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }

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
                            ZeroSelectableChip(
                                label = "全部已读 (${allReadHistory.size})",
                                selected = uiState.selectedCategoryFilter == "ALL",
                                onClick = { viewModel.selectCategoryFilter("ALL") }
                            )
                        }
                        dynamicCategories.forEach { cat ->
                            val count = allReadHistory.count { it.categoryCode == cat.categoryCode }
                            if (count > 0) {
                                ZeroSelectableChip(
                                    label = "${cat.displayNameZh} ($count)",
                                    selected = uiState.selectedCategoryFilter == cat.categoryCode ||
                                        (dynamicCategories.size == 1 && uiState.selectedCategoryFilter == "ALL"),
                                    onClick = {
                                        if (uiState.selectedCategoryFilter == cat.categoryCode) {
                                            viewModel.selectCategoryFilter("ALL")
                                        } else {
                                            viewModel.selectCategoryFilter(cat.categoryCode)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Card(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            TextField(
                                value = searchKeyword,
                                onValueChange = { searchKeyword = it },
                                label = "搜索卡号 UID / 备注 / 型号...",
                                useLabelAsPlaceholder = true,
                                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    exportedReportDialogText = viewModel.exportReadHistory(HistoryExportFormat.CSV)
                                }
                            },
                            backgroundColor = colors.accentContainer
                        ) {
                            Icon(Icons.Outlined.IosShare, contentDescription = "导出历史", tint = colors.onAccentContainer)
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
                            EmptyState(
                                title = "卡包目前为空 · 不预建任何空白分类",
                                message = "将任意卡片贴近手机背面读取后，系统才会按实际卡片协议自动生成对应的卡品分组（例如刷 10 张银行卡，即自动生成唯一的「银行卡 (10)」分组）。"
                            )
                        }
                    } else if (searchedItems.isEmpty()) {
                        item {
                            EmptyState(
                                title = "未找到匹配的已存卡片",
                                message = "请尝试缩短搜索关键字或切换顶部筛选条件。"
                            )
                        }
                    } else {
                        groupedDynamicCards.forEach { (catCode, cardsInGroup) ->
                            val catName = dynamicCategories.firstOrNull { it.categoryCode == catCode }?.displayNameZh
                                ?: CardProductClassifier.categoryNameOf(catCode)
                            val visual = resolveCategoryVisualStyle(catCode)
                            val isCollapsed = collapsedGroups[catCode] == true

                            item(key = "group_header_$catCode") {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { collapsedGroups[catCode] = !isCollapsed },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = visual.icon,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = catName,
                                                style = ZeroTheme.typography.label,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "共归档 ${cardsInGroup.size} 张实测卡片 · 点击${if (isCollapsed) "展开" else "折叠"}该组",
                                                style = ZeroTheme.typography.caption,
                                                color = colors.contentMuted
                                            )
                                        }
                                        StatusPillBadge(text = "${cardsInGroup.size} 张", active = true)
                                        Icon(
                                            imageVector = if (isCollapsed) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                                            contentDescription = null,
                                            tint = colors.contentMuted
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
                                            TextButton(
                                                text = "查看详情",
                                                onClick = {
                                                    viewModel.viewReadHistoryReport(item)
                                                    onJumpToDashboardDetail()
                                                },
                                                minHeight = 30.dp,
                                                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                textStyle = ZeroTheme.typography.caption
                                            )
                                            TextButton(
                                                text = "加入模拟槽",
                                                onClick = {
                                                    viewModel.saveEmulationCardSlot(
                                                        slotName = item.remark.ifBlank { item.cardTypeZh.take(10) },
                                                        uidHex = item.uidHex
                                                    )
                                                },
                                                minHeight = 30.dp,
                                                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                textStyle = ZeroTheme.typography.caption
                                            )
                                            Spacer(Modifier.weight(1f))
                                            IconButton(onClick = { editingHistoryItem = item }, minHeight = 28.dp, minWidth = 28.dp) {
                                                Icon(Icons.Outlined.Edit, contentDescription = "编辑分类与备注", tint = Color.White)
                                            }
                                            IconButton(onClick = { viewModel.deleteReadHistoryItem(item.id) }, minHeight = 28.dp, minWidth = 28.dp) {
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
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("四级渐进式模拟钱包", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                                    Text(
                                        "支持手工录入 4/7/10 字节门禁 UID 或从读卡记录导入，下拉系统控制中心「NFC 一键切卡」磁贴即可免开 App 循环切换。",
                                        style = ZeroTheme.typography.caption,
                                        color = colors.contentMuted
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = { showAddManualSlotDialog = true },
                                    variant = ButtonVariant.Primary
                                ) {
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
                                TextButton(
                                    text = if (slot.isActive) "重新广播激活" else "立即激活模拟",
                                    onClick = { viewModel.activateEmulationCardSlot(context, slot) },
                                    minHeight = 30.dp,
                                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    textStyle = ZeroTheme.typography.caption
                                )
                                if (slot.isActive) {
                                    TextButton(
                                        text = "停用恢复",
                                        onClick = { viewModel.stopAllEmulationAndRestoreDefault() },
                                        minHeight = 30.dp,
                                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        textStyle = ZeroTheme.typography.caption
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { viewModel.deleteEmulationCardSlot(slot.id) }, minHeight = 28.dp, minWidth = 28.dp) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "删除", tint = Color.White)
                                }
                            }
                        )
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (writeHistory.isEmpty()) {
                        item {
                            EmptyState(
                                title = "暂无写卡记录",
                                message = "完成任意 NDEF 或 M1 卡片烧录后，回读校验流水会自动归档在此处。"
                            )
                        }
                    } else {
                        items(writeHistory, key = { it.id }) { wh ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(wh.operationTypeZh, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                        StatusPillBadge(
                                            text = if (wh.verifiedSuccess) "回读校验一致✓" else "未校验",
                                            active = wh.verifiedSuccess
                                        )
                                    }
                                    Text(
                                        text = "目标 UID: ${wh.targetUidHex} · ${formatShortTime(wh.timestampMs)}",
                                        style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                                        color = colors.contentMuted
                                    )
                                    Text(wh.summaryZh, style = ZeroTheme.typography.caption, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingHistoryItem?.let { target ->
        var remark by remember(target.id) { mutableStateOf(target.remark) }
        var selectedCat by remember(target.id) { mutableStateOf(target.categoryCode) }
        ManagedDialog(
            onDismiss = { editingHistoryItem = null },
            title = "编辑卡片备注与所属分组"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = remark,
                    onValueChange = { remark = it },
                    label = "卡片备注名",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("调整所属分组：", style = ZeroTheme.typography.label, modifier = Modifier.weight(1f))
                    ZeroActionChip(
                        label = "+ 自定义分组",
                        onClick = { showAddCategoryDialog = true }
                    )
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(assignableCatalog, key = { it.categoryCode }) { cat ->
                        ZeroRadioOptionRow(
                            label = cat.displayNameZh,
                            selected = selectedCat == cat.categoryCode,
                            onClick = { selectedCat = cat.categoryCode }
                        )
                    }
                }
                DialogButtons(
                    confirmText = "保存修改",
                    cancelText = "取消",
                    onConfirm = {
                        close {
                            viewModel.updateReadHistoryRemark(target.id, remark.trim())
                            viewModel.assignReadHistoryCategory(target.id, selectedCat)
                            editingHistoryItem = null
                        }
                    },
                    onCancel = { close { editingHistoryItem = null } }
                )
            }
        }
    }

    if (showAddCategoryDialog) {
        var code by remember { mutableStateOf("") }
        var nameZh by remember { mutableStateOf("") }
        ManagedDialog(
            onDismiss = { showAddCategoryDialog = false },
            title = "新增自定义卡片分组"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = nameZh,
                    onValueChange = { nameZh = it },
                    label = "分组中文名称（如：公司考勤卡）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextField(
                    value = code,
                    onValueChange = { code = it },
                    label = "英文代号（选填，留空自动生成）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                DialogButtons(
                    confirmText = "保存分组",
                    cancelText = "取消",
                    onConfirm = {
                        close {
                            if (nameZh.isNotBlank()) {
                                viewModel.createOrUpdateCustomCategory(code, nameZh)
                            }
                            showAddCategoryDialog = false
                        }
                    },
                    onCancel = { close { showAddCategoryDialog = false } }
                )
            }
        }
    }

    if (showAddManualSlotDialog) {
        var slotName by remember { mutableStateOf("") }
        var uidHex by remember { mutableStateOf("12345678") }
        var sakHex by remember { mutableStateOf("08") }
        ManagedDialog(
            onDismiss = { showAddManualSlotDialog = false },
            title = "手动创建门禁模拟卡槽"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = slotName,
                    onValueChange = { slotName = it },
                    label = "卡槽名称（如：单元门禁）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextField(
                    value = uidHex,
                    onValueChange = { uidHex = it },
                    label = "4/7/10字节 UID (8/14/20位Hex)",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextField(
                    value = sakHex,
                    onValueChange = { sakHex = it },
                    label = "SAK 字节 (Hex，如 08 或 20)",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                DialogButtons(
                    confirmText = "保存卡槽",
                    cancelText = "取消",
                    onConfirm = {
                        close {
                            val sak = sakHex.trim().toIntOrNull(16) ?: 0x08
                            viewModel.saveEmulationCardSlot(
                                slotName = slotName.ifBlank { "门禁_${uidHex.takeLast(4)}" },
                                uidHex = uidHex,
                                sakByte = sak
                            )
                            showAddManualSlotDialog = false
                        }
                    },
                    onCancel = { close { showAddManualSlotDialog = false } }
                )
            }
        }
    }

    if (showRulebookDialog) {
        ManagedDialog(
            onDismiss = { showRulebookDialog = false },
            title = "6 层标准卡品自动分类决策树"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(viewModel.standardClassificationRulebook) { spec ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.outline.copy(alpha = 0.22f))
                                .padding(8.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${spec.priorityLayer} · ${spec.ruleId}", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                                Text(spec.standardReference, style = ZeroTheme.typography.caption, color = colors.accent)
                                Text(spec.matchConditionZh, style = ZeroTheme.typography.caption, color = colors.contentMuted)
                            }
                        }
                    }
                }
                TextButton(
                    text = "了解",
                    onClick = { close { showRulebookDialog = false } },
                    variant = ButtonVariant.Primary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    exportedReportDialogText?.let { reportText ->
        ManagedDialog(
            onDismiss = { exportedReportDialogText = null },
            title = "导出读卡历史报表"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZeroActionChip(
                        label = "CSV",
                        onClick = { scope.launch { exportedReportDialogText = viewModel.exportReadHistory(HistoryExportFormat.CSV) } }
                    )
                    ZeroActionChip(
                        label = "JSON",
                        onClick = { scope.launch { exportedReportDialogText = viewModel.exportReadHistory(HistoryExportFormat.JSON) } }
                    )
                    ZeroActionChip(
                        label = "纯文本",
                        onClick = { scope.launch { exportedReportDialogText = viewModel.exportReadHistory(HistoryExportFormat.PLAIN_TEXT) } }
                    )
                }
                TextField(
                    value = reportText,
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 10,
                    textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth()
                )
                DialogButtons(
                    confirmText = "复制导出内容",
                    cancelText = "关闭",
                    onConfirm = {
                        close {
                            copyTextToClipboard(context, "读卡历史报表", reportText)
                            exportedReportDialogText = null
                        }
                    },
                    onCancel = { close { exportedReportDialogText = null } }
                )
            }
        }
    }
}
