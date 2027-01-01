package cn.nfctoolbox.presentation.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.nfctoolbox.cardops.NdefCapacityEstimator
import cn.nfctoolbox.model.TagInspectionReport
import com.zeroui.kit.components.DrawablePainter
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppUiItem(
    val appName: String,
    val packageName: String,
    val isSystemApp: Boolean,
    val iconDrawable: Drawable?
)

object InstalledAppScanner {

    suspend fun loadLaunchableApps(context: Context, includeSystemApps: Boolean = false): List<InstalledAppUiItem> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrDefault(emptyList())
            val seenPkgs = HashSet<String>()
            val items = ArrayList<InstalledAppUiItem>(resolveInfos.size)

            for (ri in resolveInfos) {
                val ai = ri.activityInfo?.applicationInfo ?: continue
                val pkg = ai.packageName.orEmpty()
                if (pkg.isBlank() || !seenPkgs.add(pkg)) continue
                val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                if (isSys && !includeSystemApps) continue

                val label = runCatching { ai.loadLabel(pm).toString().trim() }.getOrDefault(pkg).ifBlank { pkg }
                val icon = runCatching { ai.loadIcon(pm) }.getOrNull()
                items.add(
                    InstalledAppUiItem(
                        appName = label,
                        packageName = pkg,
                        isSystemApp = isSys,
                        iconDrawable = icon
                    )
                )
            }
            items.sortedWith(compareBy<InstalledAppUiItem> { it.isSystemApp }.thenBy { it.appName.lowercase() })
        }
}

/**
 * 查看与搜索本机已安装应用的可视化选择器弹窗：
 * 真实渲染本机应用图标 + 支持应用名/包名实时检索 + 可切换是否显示系统应用 + 点击一键填入。
 */
@Composable
fun InstalledAppPickerDialog(
    onDismiss: () -> Unit,
    onAppSelected: (InstalledAppUiItem) -> Unit
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    var searchQuery by remember { mutableStateOf("") }
    var includeSystemApps by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var allApps by remember { mutableStateOf<List<InstalledAppUiItem>>(emptyList()) }

    LaunchedEffect(includeSystemApps) {
        loading = true
        allApps = InstalledAppScanner.loadLaunchableApps(context, includeSystemApps)
        loading = false
    }

    val filteredApps = remember(allApps, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) allApps
        else allApps.filter {
            it.appName.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
    }

    ManagedDialog(
        onDismiss = onDismiss,
        title = "选择本机应用 (${filteredApps.size})"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "搜索应用名称或包名 (如 微信 / 网易云 / sgame)",
                useLabelAsPlaceholder = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZeroSelectableChip(
                    label = "仅用户安装应用",
                    selected = !includeSystemApps,
                    onClick = { includeSystemApps = false }
                )
                ZeroSelectableChip(
                    label = "含系统自带应用",
                    selected = includeSystemApps,
                    onClick = { includeSystemApps = true }
                )
            }

            HorizontalDivider()

            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LoadingIndicator(size = 20.dp, strokeWidth = 2.dp)
                        Text("正在读取本机应用与图标...", style = ZeroTheme.typography.caption, color = colors.contentMuted)
                    }
                }
            } else if (filteredApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("未找到匹配的应用，请更换搜索词或勾选「含系统自带应用」", style = ZeroTheme.typography.caption, color = colors.contentMuted)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.outline.copy(alpha = 0.18f))
                                .clickable { onAppSelected(app) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val iconDrawable = app.iconDrawable
                            if (iconDrawable != null) {
                                val painter = remember(app.packageName) { DrawablePainter(iconDrawable) }
                                Image(
                                    painter = painter,
                                    contentDescription = app.appName,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.accentContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Outlined.Apps, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.appName,
                                    style = ZeroTheme.typography.label,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.packageName,
                                    style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                                    fontSize = 11.sp,
                                    color = colors.contentMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.contentMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            TextButton(
                text = "关闭",
                onClick = { close { onDismiss() } },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * 「NFC 留言 / 纯文本」输入框智能芯片字节与可写汉字数指示器：
 * - 若刚读取过实体标签 (`latestReport != null`)，自动提取当前卡片实际可用容量并高亮提示剩余字节与汉字数；
 * - 同步直观列出 NTAG213 (144B ≈ 44汉字) / NTAG215 (504B ≈ 162汉字) / NTAG216 (888B ≈ 290汉字) 三款主流贴纸的可写上限与实时剩余！
 */
@Composable
fun NfcTextMessageCapacityBar(
    text: String,
    latestReport: TagInspectionReport?,
    languageCode: String = "zh-CN"
) {
    val colors = ZeroTheme.colors
    val cap = remember(text, latestReport?.uidHex, latestReport?.memoryInfo?.usableBytes, languageCode) {
        NdefCapacityEstimator.estimatePlainTextCapacity(
            text = text,
            languageCode = languageCode,
            detectedTagNameZh = latestReport?.cardModelDetailZh,
            detectedTagUsableBytes = latestReport?.memoryInfo?.usableBytes
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.outline.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "当前输入：${text.length} 字 · 正文 ${cap.currentTextUtf8Bytes}B (含NDEF头共 ${cap.totalType2TlvBytes}B)",
                style = ZeroTheme.typography.caption,
                fontWeight = FontWeight.Bold,
                color = colors.content
            )
            if (cap.detectedTagNameZh != null && cap.detectedTagRemainingTextBytes != null) {
                val rem = cap.detectedTagRemainingTextBytes
                val fits = rem >= 0
                StatusPillBadge(
                    text = if (fits) {
                        "当前卡可再写 ${cap.detectedTagRemainingChineseChars}汉字 (${rem}B)"
                    } else {
                        "超当前卡 ${-rem}B"
                    },
                    active = fits
                )
            }
        }

        if (cap.detectedTagNameZh != null && cap.detectedTagUsableBytes != null && cap.detectedTagMaxChineseChars != null) {
            Text(
                text = "已识别当前标签 [${cap.detectedTagNameZh} · 可用 ${cap.detectedTagUsableBytes}B]：最多约可写 ${cap.detectedTagMaxChineseChars} 个汉字 / ${cap.detectedTagMaxTextBytes} 个英文字母",
                style = ZeroTheme.typography.caption,
                fontSize = 11.sp,
                color = colors.accent
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ChipCharBadge(
                chipShort = "NTAG213 (144B)",
                maxZh = cap.ntag213MaxChineseChars,
                remBytes = cap.ntag213RemainingTextBytes
            )
            ChipCharBadge(
                chipShort = "NTAG215 (504B)",
                maxZh = cap.ntag215MaxChineseChars,
                remBytes = cap.ntag215RemainingTextBytes
            )
            ChipCharBadge(
                chipShort = "NTAG216 (888B)",
                maxZh = cap.ntag216MaxChineseChars,
                remBytes = cap.ntag216RemainingTextBytes
            )
        }
    }
}

@Composable
private fun ChipCharBadge(
    chipShort: String,
    maxZh: Int,
    remBytes: Int
) {
    val colors = ZeroTheme.colors
    val ok = remBytes >= 0
    val remZh = if (ok) remBytes / 3 else -((-remBytes + 2) / 3)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (ok) colors.accentContainer.copy(alpha = 0.55f)
                else androidx.compose.ui.graphics.Color(0x33E53935)
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = if (ok) {
                "$chipShort: 约${maxZh}汉字 (剩${remZh}字/${remBytes}B)"
            } else {
                "$chipShort: 已超出 ${-remBytes}B"
            },
            style = ZeroTheme.typography.caption,
            fontSize = 10.5.sp,
            color = if (ok) colors.content else androidx.compose.ui.graphics.Color(0xFFE53935),
            fontWeight = FontWeight.Medium
        )
    }
}
