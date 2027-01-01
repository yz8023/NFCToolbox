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
import androidx.compose.foundation.shape.CircleShape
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
import cn.nfctoolbox.cardops.NtagRawBinEngine
import cn.nfctoolbox.external.AmiiboLinkWorkMode
import cn.nfctoolbox.external.PixlVfsEntry
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import com.zeroui.kit.components.*
import com.zeroui.kit.theme.ZeroTheme

/**
 * Amiibo 专属工作台：集中所有 Amiibo 相关功能，提供明确入口。
 *
 * 包含三大功能区：
 * 1. NTAG .bin 镜像烧录 — 选择 .bin 文件、结构检测、防变砖安全烧录到空白 NTAG 白卡
 * 2. AmiiboLink 无线控制台 — 模式切换、VFS 目录管理、.bin 上传下载
 * 3. 无限刷 UID — 开启/关闭自动随机换 UID 模式
 */
@Composable
fun AmiiboWorkbenchScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors

    // .bin 烧录状态
    var ntagBinPath by remember { mutableStateOf("未选择 .bin 文件") }
    var ntagBinWriteCc by remember { mutableStateOf(true) }
    var ntagBinApplyLock by remember { mutableStateOf(true) }

    // Pixl.js VFS 状态
    var pixlDirInput by remember { mutableStateOf(uiState.pixlCurrentDir) }

    val pickNtagBinLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                ntagBinPath = uri.lastPathSegment ?: "已载入 .bin (${bytes.size}B)"
                viewModel.prepareNtagRawBinWrite(bytes, writeCcPage3 = ntagBinWriteCc, applyLockBytesLast = ntagBinApplyLock)
            } else {
                Toast.makeText(context, "无法读取所选 .bin 文件", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val pickBinForPixlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                val targetPath = "$pixlDirInput/${uri.lastPathSegment ?: "amiibo.bin"}"
                viewModel.uploadBinToPixlJs(targetPath, bytes, note = "Amiibo .bin")
            } else {
                Toast.makeText(context, "无法读取所选 .bin 文件", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ===== 顶部状态横幅 =====
        item {
            if (uiState.statusBannerZh.isNotBlank()) {
                AccentBanner(
                    text = uiState.statusBannerZh,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // ===== 功能区 1: NTAG .bin 镜像烧录 =====
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "NTAG .bin 镜像烧录",
                        subtitle = "载入标准 NTAG213/215/216 .bin 镜像，防变砖安全烧录到空白 NTAG 白卡（支持 Amiibo 模型）",
                        icon = Icons.Outlined.Star
                    )

                    // 文件选择
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = ntagBinPath,
                            style = ZeroTheme.typography.caption,
                            color = if (ntagBinPath == "未选择 .bin 文件") colors.contentMuted else colors.success,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(
                            text = "选择 .bin",
                            onClick = { pickNtagBinLauncher.launch(arrayOf("*/*")) }
                        )
                    }

                    // 烧录选项
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ZeroBoolCheckbox(
                            checked = ntagBinWriteCc,
                            onCheckedChange = { ntagBinWriteCc = it },
                            label = "写 CC 页"
                        )
                        ZeroBoolCheckbox(
                            checked = ntagBinApplyLock,
                            onCheckedChange = { ntagBinApplyLock = it },
                            label = "最后写锁定位"
                        )
                    }

                    // 镜像检测摘要
                    uiState.latestNtagBinInspection?.let { info ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "镜像检测：$info.summaryZh",
                                style = ZeroTheme.typography.caption,
                                color = colors.contentMuted
                            )
                            if (info.isAmiiboStructure) {
                                Text(
                                    text = "✓ 识别为标准 Amiibo 结构 (Model=${info.amiiboHeadHex}-${info.amiiboTailHex})",
                                    style = ZeroTheme.typography.caption,
                                    color = colors.success,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "模型：${info.detectedModel} · UID：${info.uid7Hex} · CC：${info.ccHex}",
                                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                                color = colors.contentMuted
                            )
                        }
                    }

                    // 烧录按钮
                    TextButton(
                        text = "贴卡烧录 .bin",
                        variant = ButtonVariant.Primary,
                        onClick = { viewModel.switchMode(ActiveTagMode.NTAG_WRITE_RAW_BIN) },
                        enabled = uiState.pendingNtagRawBinBytes != null
                    )
                }
            }
        }

        // ===== 功能区 2: AmiiboLink 无线控制台 =====
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "AmiiboLink 无线控制台",
                        subtitle = "通过蓝牙连接 Pixl.js / Allmiibo 设备，管理 VFS 磁盘与上传 .bin",
                        icon = Icons.Outlined.FolderShared
                    )

                    // 模式切换
                    Text(
                        text = "工作模式",
                        style = ZeroTheme.typography.label,
                        fontWeight = FontWeight.Bold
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

                    // VFS 路径管理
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
                            onClick = { pickBinForPixlLauncher.launch(arrayOf("*/*")) }
                        )
                    }

                    // 驱动器列表
                    if (uiState.pixlDrives.isNotEmpty()) {
                        Text(
                            text = "已连接驱动器：${uiState.pixlDrives.joinToString(", ") { it.name }}",
                            style = ZeroTheme.typography.caption,
                            color = colors.success
                        )
                    }

                    // 目录内容
                    if (uiState.pixlFolderEntries.isNotEmpty()) {
                        Text(
                            text = "目录内容（${uiState.pixlFolderEntries.size} 项）",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 240.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(uiState.pixlFolderEntries, key = { it.fullPath }) { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        if (entry.isDirectory) {
                                            pixlDirInput = entry.fullPath
                                            viewModel.refreshPixlStorageAndFolder(entry.fullPath)
                                        }
                                    }.padding(horizontal = 4.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        if (entry.isDirectory) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile,
                                        contentDescription = null,
                                        tint = colors.contentMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = entry.name,
                                        style = ZeroTheme.typography.caption,
                                        color = colors.content,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (entry.isDirectory) "文件夹" else "${entry.sizeBytes}B",
                                        style = ZeroTheme.typography.caption,
                                        color = colors.contentMuted,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ===== 功能区 3: 无限刷 UID =====
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "无限刷自动随机 UID",
                        subtitle = "熊猫3代Pro / 熊猫3代Ultra / Chameleon Ultra 专属：每次刷卡自动更换 UID",
                        icon = Icons.Outlined.Refresh
                    )
                    Text(
                        text = "连接外部硬件后，可对指定卡槽开启自动随机换 UID 模式，实现无限刷不同身份。",
                        style = ZeroTheme.typography.caption,
                        color = colors.contentMuted
                    )
                    TextButton(
                        text = "开启无限刷 (卡槽 1)",
                        variant = ButtonVariant.Primary,
                        onClick = { viewModel.setExternalAmiiboAutoRotate(1, true) }
                    )
                    TextButton(
                        text = "关闭无限刷 (卡槽 1)",
                        onClick = { viewModel.setExternalAmiiboAutoRotate(1, false) }
                    )
                    TextButton(
                        text = "开启无限刷 (卡槽 2)",
                        variant = ButtonVariant.Primary,
                        onClick = { viewModel.setExternalAmiiboAutoRotate(2, true) }
                    )
                    TextButton(
                        text = "关闭无限刷 (卡槽 2)",
                        onClick = { viewModel.setExternalAmiiboAutoRotate(2, false) }
                    )
                }
            }
        }

        // ===== 功能区 4: Amiibo 能力说明 =====
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "Amiibo 能力说明",
                        icon = Icons.Outlined.Info
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "• NTAG213/215/216 .bin 镜像烧录：支持标准 Amiibo .bin 文件防变砖烧录",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                        Text(
                            text = "• AmiiboLink 无线控制：通过 Pixl.js 设备管理 VFS 磁盘、上传下载 .bin",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                        Text(
                            text = "• 无限刷 UID：外部硬件卡槽自动随机换 UID，实现无限身份切换",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                        Text(
                            text = "• 结构检测：自动识别 540B 标准 Amiibo 结构、模型头尾标识",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                    }
                }
            }
        }
    }
}
