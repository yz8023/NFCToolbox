package cn.nfctoolbox.presentation.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zeroui.kit.components.AccentBanner
import com.zeroui.kit.components.Card
import com.zeroui.kit.theme.ZeroTheme
import cn.nfctoolbox.domain.AmiiboCatalogItem
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState

/**
 * Amiibo 全量离线图鉴屏幕。
 *
 * 展示内置离线图鉴（[NfcToolboxViewModel.amiiboAllItems]），支持系列筛选、关键词搜索、
 * 收藏切换、选中查看镜像详情，以及用户导入零售密钥后的重签名 / 导出 / 烧录能力。
 * 严守「0 内置密钥」铁律：密钥输入完全由用户本地提供，绝不落默认值。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmiiboVaultScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = ZeroTheme.colors

    // 进入屏幕即触发离线图鉴加载
    LaunchedEffect(viewModel) {
        viewModel.ensureAmiiboCatalogInitialized()
    }

    var showFavoritesOnly by remember { mutableStateOf(false) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var keyInput by remember { mutableStateOf(uiState.userAmiiboRetailKeyHex) }
    var keyError by remember { mutableStateOf("") }

    val shownItems = if (showFavoritesOnly) viewModel.amiiboFavoriteItems()
    else viewModel.amiiboFilteredItems()
    val seriesList = viewModel.amiiboSeriesList()
    val allItems = viewModel.amiiboAllItems()

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            viewModel.importExternalAmiiboFile(context, uri, queryUriDisplayName(context, uri))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 图鉴概览头
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val loadedCount = allItems.size
                    val seriesCount = seriesList.size
                    val dumpCount = allItems.count { it.hasDump }
                    val subtitle = if (uiState.amiiboCatalogReady) {
                        "已加载 $loadedCount 款 · ${seriesCount} 大系列 · 镜像 $dumpCount 份"
                    } else {
                        uiState.amiiboCatalogErrorZh.ifBlank { "正在加载离线图鉴…" }
                    }
                    SectionHeader(
                        title = "Amiibo 全量离线图鉴",
                        subtitle = subtitle,
                        icon = Icons.Outlined.SportsEsports
                    )
                    if (!uiState.amiiboCatalogReady && uiState.amiiboCatalogErrorZh.isNotBlank()) {
                        AccentBanner(text = uiState.amiiboCatalogErrorZh)
                    }
                }
            }
        }

        // 系列筛选 + 搜索 + 收藏切换
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    TextField(
                        value = uiState.amiiboFilterText,
                        onValueChange = { viewModel.refreshAmiiboFilteredList(it, uiState.amiiboSelectedSeries) },
                        label = { Text("搜索名称 / 卡号 / 系列") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    ZeroActionChip(
                        selected = showFavoritesOnly,
                        onClick = { showFavoritesOnly = !showFavoritesOnly }
                    ) { if (showFavoritesOnly) "仅看收藏" else "全部" }
                }
            }
        }

        // 系列横向筛选条
        if (seriesList.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        seriesList.forEach { summary ->
                            ZeroSelectableChip(
                                selected = uiState.amiiboSelectedSeries == summary.seriesZh,
                                onClick = {
                                    viewModel.refreshAmiiboFilteredList(
                                        uiState.amiiboFilterText, summary.seriesZh
                                    )
                                }
                            ) { Text("${summary.seriesZh}(${summary.count})") }
                        }
                    }
                }
            }
        }

        // 图鉴网格
        items(shownItems, key = { it.key }) { item ->
            AmiiboCatalogTile(
                item = item,
                selected = uiState.activeAmiiboItem?.key == item.key,
                favorite = uiState.amiiboFavorites.contains(item.key),
                onSelect = { viewModel.selectAmiiboItem(item) },
                onToggleFavorite = { viewModel.toggleAmiiboFavorite(item.key) }
            )
        }

        // 选中镜像详情
        uiState.activeAmiiboItem?.let { active ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(title = active.displayName, subtitle = active.displaySeries)
                        Text(
                            text = "UID：${viewModel.amiiboActiveUidHex().ifBlank { "—" }}\nCC：${viewModel.amiiboActiveCcHex().ifBlank { "—" }}",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ZeroActionChip(onClick = { viewModel.randomizeActiveAmiiboUid() }) { Text("随机换 UID") }
                            ZeroActionChip(onClick = { viewModel.exportAmiiboActiveAsNfc() }) { Text("导出 NFC") }
                            ZeroActionChip(onClick = { viewModel.pushActiveAmiiboToConnectedHardware() }) { Text("烧录到设备") }
                        }
                    }
                }
            }
        }

        // 用户导入的外部镜像
        if (uiState.userAmiiboImports.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(title = "已导入镜像", subtitle = "${uiState.userAmiiboImports.size} 个外部文件")
                        uiState.userAmiiboImports.forEach { imported ->
                            Text(imported.toString(), style = ZeroTheme.typography.caption, color = colors.contentMuted)
                        }
                    }
                }
            }
        }

        // 零售密钥输入入口
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "重签名密钥（本地）",
                        subtitle = if (uiState.userAmiiboRetailKeyHex.isBlank()) "尚未导入，重签名功能不可用"
                        else "已导入，仅用于本地派生，绝不外发"
                    )
                    ZeroActionChip(onClick = { showKeyDialog = true }) { Text("导入零售密钥") }
                    if (uiState.userAmiiboRetailKeyHex.isNotBlank()) {
                        ZeroActionChip(onClick = { viewModel.clearUserAmiiboRetailKey() }) { Text("清除") }
                    }
                    if (uiState.latestAmiiboBurnReport.isNotBlank()) {
                        AccentBanner(text = uiState.latestAmiiboBurnReport)
                    }
                }
            }
        }
    }

    if (showKeyDialog) {
        AlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text("导入 Amiibo 零售密钥") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "输入 8 字节（16 位十六进制）零售密钥，仅在本机派生 AES/HMAC 密钥，绝不落盘外发。",
                        style = ZeroTheme.typography.caption,
                        color = colors.contentMuted
                    )
                    TextField(
                        value = keyInput,
                        onValueChange = { keyInput = it; keyError = "" },
                        label = { Text("零售密钥（16 位 hex）") },
                        singleLine = true
                    )
                    if (keyError.isNotBlank()) Text(keyError, color = colors.error)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = keyInput.trim()
                    if (trimmed.length != 16 || !trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                        keyError = "请输入合法的 16 位十六进制密钥"
                    } else {
                        viewModel.importUserAmiiboRetailKey(trimmed)
                        showKeyDialog = false
                    }
                }) { Text("导入") }
            },
            dismissButton = {
                TextButton(onClick = { showKeyDialog = false }) { Text("取消") }
            }
        )
    }
}

/** 单个 Amiibo 图鉴卡片。 */
@Composable
private fun AmiiboCatalogTile(
    item: AmiiboCatalogItem,
    selected: Boolean,
    favorite: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val colors = ZeroTheme.colors
    Card(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = ZeroTheme.typography.title,
                    color = colors.content
                )
                Text(
                    text = buildString {
                        append(item.displaySeries)
                        if (item.cardNo.isNotBlank()) append(" · ${item.cardNo}")
                        if (!item.hasDump) append(" · 无镜像")
                    },
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
            }
            if (favorite) {
                Icon(
                    imageVector = Icons.Outlined.Star,
                    contentDescription = "已收藏",
                    tint = colors.accent,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            TextButton(onClick = onToggleFavorite) { Text(if (favorite) "取消收藏" else "收藏") }
            if (selected) {
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onSelect) { Text("查看") }
            } else {
                TextButton(onClick = onSelect) { Text("查看") }
            }
        }
    }
}
