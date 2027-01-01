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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.nfctoolbox.data.CardProductClassifier
import cn.nfctoolbox.data.HistoryExportFormat
import cn.nfctoolbox.data.ReadHistoryEntity
import cn.nfctoolbox.model.TagInspectionReport
import cn.nfctoolbox.presentation.CardEmulationRunMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import com.zeroui.kit.components.AccentBanner
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.EmptyState
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val walletReportJson = Json { ignoreUnknownKeys = true }

private data class WalletCardSemanticSummary(
    val primaryTitle: String,
    val secondarySubtitle: String,
    val chipBadge: String
)

private fun resolveWalletSemanticSummary(item: ReadHistoryEntity): WalletCardSemanticSummary {
    val parsed = runCatching {
        walletReportJson.decodeFromString<TagInspectionReport>(item.fullReportJson)
    }.getOrNull()
    val userRemark = item.remark.trim()
    return if (parsed != null) {
        val autoTitle = CardProductClassifier.deriveSemanticPrimaryTitle(parsed)
        val title = userRemark.ifBlank { autoTitle }
        val subtitle = "${CardProductClassifier.deriveSemanticSubtitle(parsed)} · ${formatShortTime(item.timestampMs)}"
        WalletCardSemanticSummary(
            primaryTitle = title,
            secondarySubtitle = subtitle,
            chipBadge = parsed.cardModelDetailZh.take(14)
        )
    } else {
        WalletCardSemanticSummary(
            primaryTitle = userRemark.ifBlank { CardProductClassifier.categoryNameOf(item.categoryCode) },
            secondarySubtitle = "${item.cardTypeZh} · ${formatShortTime(item.timestampMs)}",
            chipBadge = item.cardTypeZh.take(12)
        )
    }
}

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
    val readerPausedForEmulation by viewModel.readerPausedForEmulation.collectAsState()

    var subTabIndex by remember { mutableIntStateOf(0) }
    var searchKeyword by remember { mutableStateOf("") }
    var editingHistoryItem by remember { mutableStateOf<ReadHistoryEntity?>(null) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showRulebookDialog by remember { mutableStateOf(false) }
    var exportedReportDialogText by remember { mutableStateOf<String?>(null) }
    var showAddManualSlotDialog by remember { mutableStateOf(false) }

    // 批量管理状态
    var batchSelectionMode by remember { mutableStateOf(false) }
    val selectedCardIds = remember { mutableStateListOf<Long>() }
    var showBatchMoveDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    // 无限制密码导入/导出弹窗状态
    var showImportExportDialog by remember { mutableStateOf(false) }
    var exportImportIdsScope by remember { mutableStateOf<List<Long>>(emptyList()) }
    var ioPassword by remember { mutableStateOf("") }
    var pendingSaveBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingImportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingImportFileName by remember { mutableStateOf("") }

    val saveCardPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val bytes = pendingSaveBytes
        if (uri != null && bytes != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            }
            pendingSaveBytes = null
        }
    }

    val openCardPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes != null) {
                val isEnc = bytes.size >= 8 && String(bytes.copyOfRange(0, 8), Charsets.US_ASCII) == "NFCBAK01"
                if (!isEnc) {
                    // 明文 JSON 直接免密导入并按 UID 去重合并
                    viewModel.importWalletCardsAutoFormat(bytes, "")
                    showImportExportDialog = false
                } else if (ioPassword.isNotEmpty()) {
                    viewModel.importWalletCardsAutoFormat(bytes, ioPassword)
                    showImportExportDialog = false
                } else {
                    pendingImportBytes = bytes
                    pendingImportFileName = uri.lastPathSegment.orEmpty().ifBlank { "加密备份包.nfcbak" }
                }
            }
        }
    }

    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(dynamicCategories, uiState.selectedCategoryFilter) {
        if (uiState.selectedCategoryFilter != "ALL" &&
            dynamicCategories.none { it.categoryCode == uiState.selectedCategoryFilter }
        ) {
            viewModel.selectCategoryFilter("ALL")
        }
    }

    LaunchedEffect(allReadHistory) {
        val validIds = allReadHistory.map { it.id }.toSet()
        selectedCardIds.removeAll { it !in validIds }
        if (allReadHistory.isEmpty()) batchSelectionMode = false
    }

    val searchedItems = remember(filteredHistory, searchKeyword) {
        if (searchKeyword.isBlank()) filteredHistory
        else filteredHistory.filter { item ->
            val sem = resolveWalletSemanticSummary(item)
            item.uidHex.contains(searchKeyword, true) ||
                item.cardTypeZh.contains(searchKeyword, true) ||
                item.remark.contains(searchKeyword, true) ||
                sem.primaryTitle.contains(searchKeyword, true) ||
                sem.secondarySubtitle.contains(searchKeyword, true)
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
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SegmentedTabs(
                labels = listOf(
                    "我的卡包 (${allReadHistory.size})",
                    "模拟卡槽 (${slots.size})",
                    "写入日志 (${writeHistory.size})"
                ),
                selectedIndex = subTabIndex,
                onSelected = { subTabIndex = it },
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    exportImportIdsScope = if (batchSelectionMode) selectedCardIds.toList() else emptyList()
                    pendingImportBytes = null
                    showImportExportDialog = true
                }
            ) {
                Icon(Icons.Outlined.IosShare, contentDescription = "导入导出卡片")
            }
            IconButton(onClick = { showRulebookDialog = true }) {
                Icon(Icons.AutoMirrored.Outlined.Rule, contentDescription = "6层分类规范")
            }
        }

        when (subTabIndex) {
            0 -> {
                if (allReadHistory.isNotEmpty()) {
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
                                label = "全部 (${allReadHistory.size})",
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Card(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            TextField(
                                value = searchKeyword,
                                onValueChange = { searchKeyword = it },
                                label = "搜索功能名称 / Wi-Fi / UID / 备注...",
                                useLabelAsPlaceholder = true,
                                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        TextButton(
                            text = if (batchSelectionMode) "退出多选" else "批量管理",
                            variant = if (batchSelectionMode) ButtonVariant.Primary else ButtonVariant.Secondary,
                            onClick = {
                                batchSelectionMode = !batchSelectionMode
                                if (!batchSelectionMode) selectedCardIds.clear()
                            },
                            minHeight = 36.dp,
                            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            textStyle = ZeroTheme.typography.caption
                        )
                    }

                    if (batchSelectionMode) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "已勾选 ${selectedCardIds.size} / ${searchedItems.size} 张卡片",
                                        style = ZeroTheme.typography.label,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.accent,
                                        modifier = Modifier.weight(1f)
                                    )
                                    val allSelected = searchedItems.isNotEmpty() && searchedItems.all { it.id in selectedCardIds }
                                    ZeroActionChip(
                                        label = if (allSelected) "取消全选" else "全选当前",
                                        onClick = {
                                            if (allSelected) {
                                                selectedCardIds.clear()
                                            } else {
                                                val idsToAdd = searchedItems.map { it.id }.filterNot { it in selectedCardIds }
                                                selectedCardIds.addAll(idsToAdd)
                                            }
                                        }
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    ZeroActionChip(
                                        label = "UID去重合并",
                                        onClick = { viewModel.deduplicateWalletReadHistoryNow() }
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TextButton(
                                        text = "移动分类",
                                        enabled = selectedCardIds.isNotEmpty(),
                                        onClick = { showBatchMoveDialog = true },
                                        minHeight = 30.dp,
                                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        textStyle = ZeroTheme.typography.caption
                                    )
                                    TextButton(
                                        text = "同步至模拟槽",
                                        enabled = selectedCardIds.isNotEmpty(),
                                        onClick = {
                                            val chosen = allReadHistory.filter { it.id in selectedCardIds }
                                            viewModel.saveBatchItemsToEmulationSlots(chosen)
                                        },
                                        minHeight = 30.dp,
                                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        textStyle = ZeroTheme.typography.caption
                                    )
                                    TextButton(
                                        text = "导出所选",
                                        enabled = selectedCardIds.isNotEmpty(),
                                        onClick = {
                                            exportImportIdsScope = selectedCardIds.toList()
                                            pendingImportBytes = null
                                            showImportExportDialog = true
                                        },
                                        minHeight = 30.dp,
                                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        textStyle = ZeroTheme.typography.caption
                                    )
                                    TextButton(
                                        text = "报表预览",
                                        enabled = selectedCardIds.isNotEmpty(),
                                        onClick = {
                                            scope.launch {
                                                exportedReportDialogText = viewModel.exportSelectedReadHistory(
                                                    selectedCardIds.toList(),
                                                    HistoryExportFormat.CSV
                                                )
                                            }
                                        },
                                        minHeight = 30.dp,
                                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        textStyle = ZeroTheme.typography.caption
                                    )
                                    TextButton(
                                        text = "批量删除 (${selectedCardIds.size})",
                                        enabled = selectedCardIds.isNotEmpty(),
                                        variant = ButtonVariant.Primary,
                                        onClick = { showBatchDeleteConfirm = true },
                                        minHeight = 30.dp,
                                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        textStyle = ZeroTheme.typography.caption
                                    )
                                }
                            }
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
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    EmptyState(
                                        title = "卡包目前为空 · 按 UID 唯一归档不重复",
                                        message = "贴近任意卡片读取后将自动按功能内容命名归档，您也可以直接导入此前导出的 .json 或 .nfcbak 卡片备份包。"
                                    )
                                    Button(
                                        onClick = {
                                            exportImportIdsScope = emptyList()
                                            pendingImportBytes = null
                                            showImportExportDialog = true
                                        },
                                        variant = ButtonVariant.Primary
                                    ) {
                                        Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("导入已有卡片备份")
                                    }
                                }
                            }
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
                                                text = "共 ${cardsInGroup.size} 张唯一卡片 · 点击${if (isCollapsed) "展开" else "折叠"}",
                                                style = ZeroTheme.typography.caption,
                                                color = colors.contentMuted
                                            )
                                        }
                                        if (batchSelectionMode) {
                                            val groupIds = cardsInGroup.map { it.id }
                                            val groupAllIn = groupIds.all { it in selectedCardIds }
                                            ZeroActionChip(
                                                label = if (groupAllIn) "取消本组" else "选本组",
                                                onClick = {
                                                    if (groupAllIn) selectedCardIds.removeAll(groupIds.toSet())
                                                    else selectedCardIds.addAll(groupIds.filterNot { it in selectedCardIds })
                                                }
                                            )
                                        } else {
                                            StatusPillBadge(text = "${cardsInGroup.size} 张", active = true)
                                        }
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
                                    val sem = remember(item.id, item.timestampMs, item.remark, item.fullReportJson) {
                                        resolveWalletSemanticSummary(item)
                                    }
                                    val isSelected = item.id in selectedCardIds
                                    SkeuomorphicNfcCard(
                                        title = if (batchSelectionMode) {
                                            (if (isSelected) "☑ " else "☐ ") + sem.primaryTitle
                                        } else {
                                            sem.primaryTitle
                                        },
                                        uidFormatted = item.uidHex,
                                        categoryCode = item.categoryCode,
                                        subtitle = sem.secondarySubtitle,
                                        extraBadgeRight = if (batchSelectionMode && isSelected) "已选中✓" else sem.chipBadge,
                                        isEmulatingNow = batchSelectionMode && isSelected,
                                        onClick = {
                                            if (batchSelectionMode) {
                                                if (isSelected) selectedCardIds.remove(item.id)
                                                else selectedCardIds.add(item.id)
                                            } else {
                                                viewModel.viewReadHistoryReport(item)
                                                onJumpToDashboardDetail()
                                            }
                                        },
                                        footerActions = {
                                            if (batchSelectionMode) {
                                                TextButton(
                                                    text = if (isSelected) "取消选中" else "勾选此卡",
                                                    onClick = {
                                                        if (isSelected) selectedCardIds.remove(item.id)
                                                        else selectedCardIds.add(item.id)
                                                    },
                                                    variant = if (isSelected) ButtonVariant.Primary else ButtonVariant.Secondary,
                                                    minHeight = 30.dp,
                                                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                    textStyle = ZeroTheme.typography.caption
                                                )
                                            } else {
                                                TextButton(
                                                    text = "查看/回放",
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
                                                    onClick = { viewModel.saveHistoryItemToEmulationSlot(item) },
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
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("双模模拟钱包 (本地回放 + 标签仿真)", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                                        Text(
                                            "支持【本地回放】免实体卡触发本机动作，以及【标签仿真】暂停读卡轮询向外部读卡器/手机广播 HCE NDEF 或门禁 UID。",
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
                                SegmentedTabs(
                                    labels = listOf("① 本地回放", "② 标签仿真"),
                                    selectedIndex = if (uiState.emulationRunMode == CardEmulationRunMode.LOCAL_REPLAY) 0 else 1,
                                    onSelected = { idx ->
                                        viewModel.setEmulationRunMode(
                                            if (idx == 0) CardEmulationRunMode.LOCAL_REPLAY else CardEmulationRunMode.TAG_EMULATION
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    items(slots, key = { it.id }) { slot ->
                        val hasNdef = slot.hceNdefHex.isNotBlank() || slot.ndefRecordsJson.isNotBlank()
                        SkeuomorphicNfcCard(
                            title = slot.slotName,
                            uidFormatted = slot.uidHex,
                            categoryCode = slot.categoryCode,
                            subtitle = "SAK=0x%02X · %s".format(
                                slot.sakByte,
                                if (hasNdef) "NDEF载荷 ${slot.hceNdefHex.length / 2}B (支持免Root碰一碰)" else "纯门禁UID"
                            ),
                            isEmulatingNow = slot.isActive && readerPausedForEmulation,
                            footerActions = {
                                TextButton(
                                    text = "本地回放",
                                    onClick = {
                                        viewModel.replayEmulationSlotLocally(context, slot, executeActionImmediately = hasNdef)
                                        onJumpToDashboardDetail()
                                    },
                                    minHeight = 30.dp,
                                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    textStyle = ZeroTheme.typography.caption
                                )
                                TextButton(
                                    text = if (slot.isActive && readerPausedForEmulation) "正在标签仿真中" else "开启标签仿真",
                                    variant = ButtonVariant.Primary,
                                    onClick = {
                                        viewModel.activateEmulationCardSlot(context, slot, CardEmulationRunMode.TAG_EMULATION)
                                    },
                                    minHeight = 30.dp,
                                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    textStyle = ZeroTheme.typography.caption
                                )
                                if (slot.isActive && readerPausedForEmulation) {
                                    TextButton(
                                        text = "停止",
                                        onClick = { viewModel.stopAllEmulationAndRestoreDefault() },
                                        minHeight = 30.dp,
                                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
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

    if (showBatchMoveDialog) {
        var targetCat by remember { mutableStateOf(assignableCatalog.firstOrNull()?.categoryCode ?: "ACCESS_DOOR") }
        ManagedDialog(
            onDismiss = { showBatchMoveDialog = false },
            title = "批量移动 ${selectedCardIds.size} 张卡片至分组"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 240.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(assignableCatalog, key = { it.categoryCode }) { cat ->
                        ZeroRadioOptionRow(
                            label = cat.displayNameZh,
                            selected = targetCat == cat.categoryCode,
                            onClick = { targetCat = cat.categoryCode }
                        )
                    }
                }
                DialogButtons(
                    confirmText = "确认移动",
                    cancelText = "取消",
                    onConfirm = {
                        close {
                            viewModel.assignReadHistoryCategoryBatch(selectedCardIds.toList(), targetCat)
                            selectedCardIds.clear()
                            batchSelectionMode = false
                            showBatchMoveDialog = false
                        }
                    },
                    onCancel = { close { showBatchMoveDialog = false } }
                )
            }
        }
    }

    if (showBatchDeleteConfirm) {
        ManagedDialog(
            onDismiss = { showBatchDeleteConfirm = false },
            title = "确认批量删除"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "确定要从卡包永久删除所勾选的 ${selectedCardIds.size} 张卡片记录吗？",
                    style = ZeroTheme.typography.body
                )
                DialogButtons(
                    confirmText = "确认删除",
                    cancelText = "取消",
                    onConfirm = {
                        close {
                            viewModel.deleteReadHistoryBatch(selectedCardIds.toList())
                            selectedCardIds.clear()
                            batchSelectionMode = false
                            showBatchDeleteConfirm = false
                        }
                    },
                    onCancel = { close { showBatchDeleteConfirm = false } }
                )
            }
        }
    }

    if (showImportExportDialog) {
        val scopeLabel = if (exportImportIdsScope.isEmpty()) "全部 ${allReadHistory.size} 张卡片" else "已勾选的 ${exportImportIdsScope.size} 张卡片"
        ManagedDialog(
            onDismiss = { showImportExportDialog = false },
            title = "卡片导入与导出（不限密码长度与字符）"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AccentBanner(
                    text = "支持任意长度与字符集口令（含 1 位数字/中文/符号）进行 AES-256 加密导出，也可留空口令直接导出/导入通用明文 .json 文件；导入时自动按 UID 唯一去重合并。",
                    compact = true
                )
                TextField(
                    value = ioPassword,
                    onValueChange = { ioPassword = it },
                    label = "加密/解密口令（选填，留空则使用无密码明文 JSON）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "导出范围：$scopeLabel",
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                viewModel.exportSelectedWalletCardsPackage(exportImportIdsScope, ioPassword).onSuccess { (fileName, bytes) ->
                                    pendingSaveBytes = bytes
                                    saveCardPackLauncher.launch(fileName)
                                }
                            }
                        },
                        enabled = allReadHistory.isNotEmpty(),
                        variant = ButtonVariant.Primary,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (ioPassword.isBlank()) "导出免密 .json" else "导出加密 .nfcbak")
                    }
                    TextButton(
                        text = "从文件导入",
                        onClick = { openCardPackLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    )
                }

                pendingImportBytes?.let { encBytes ->
                    HorizontalDivider()
                    Text(
                        text = "已选择加密文件「$pendingImportFileName」，请在上方输入密码后点击解密导入：",
                        style = ZeroTheme.typography.caption,
                        color = colors.accent
                    )
                    Button(
                        onClick = {
                            viewModel.importWalletCardsAutoFormat(encBytes, ioPassword)
                            pendingImportBytes = null
                            showImportExportDialog = false
                        },
                        enabled = ioPassword.isNotEmpty(),
                        variant = ButtonVariant.Primary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("立即解密导入并按 UID 去重合并")
                    }
                }

                TextButton(
                    text = "关闭",
                    onClick = { close { showImportExportDialog = false } },
                    modifier = Modifier.fillMaxWidth()
                )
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
                    label = "卡片备注名（留空则自动显示功能语义标题）",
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
                val idsForExport = if (batchSelectionMode) selectedCardIds.toList() else emptyList()
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZeroActionChip(
                        label = "CSV",
                        onClick = { scope.launch { exportedReportDialogText = viewModel.exportSelectedReadHistory(idsForExport, HistoryExportFormat.CSV) } }
                    )
                    ZeroActionChip(
                        label = "JSON",
                        onClick = { scope.launch { exportedReportDialogText = viewModel.exportSelectedReadHistory(idsForExport, HistoryExportFormat.JSON) } }
                    )
                    ZeroActionChip(
                        label = "纯文本",
                        onClick = { scope.launch { exportedReportDialogText = viewModel.exportSelectedReadHistory(idsForExport, HistoryExportFormat.PLAIN_TEXT) } }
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
