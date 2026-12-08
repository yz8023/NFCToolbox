package cn.nfctoolbox.presentation.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.nfctoolbox.cardops.NdefBudgetReport
import cn.nfctoolbox.domain.DumpByteRole
import cn.nfctoolbox.domain.HighlightedByteSpan
import cn.nfctoolbox.domain.QrBarcodeGenerator
import cn.nfctoolbox.external.ConnectedExternalReaderStatus
import cn.nfctoolbox.nfc.NfcHardwareStatus
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.root.EmulationActiveTier
import cn.nfctoolbox.root.RfFieldEvent
import com.google.zxing.BarcodeFormat
import com.zeroui.kit.components.Badge
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.Checkbox as KitCheckbox
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val MonoFontFamily: FontFamily = FontFamily.Monospace

private val uiTimeFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())

fun formatShortTime(epochMs: Long): String =
    runCatching { uiTimeFmt.format(Instant.ofEpochMilli(epochMs)) }.getOrDefault("")

fun copyTextToClipboard(context: Context, label: String, text: String, toastHint: String? = null) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, toastHint ?: "已复制 $label", Toast.LENGTH_SHORT).show()
}

fun queryUriDisplayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: (uri.lastPathSegment ?: "keys.txt")
}

fun parseHexColor(colorTag: String): Color {
    val clean = colorTag.removePrefix("#")
    val argb = when (clean.length) {
        6 -> (0xFF000000L or (clean.toLongOrNull(16) ?: 0x78909CL)).toInt()
        8 -> (clean.toLongOrNull(16) ?: 0xFF78909CL).toInt()
        else -> 0xFF78909C.toInt()
    }
    return Color(argb)
}

/** 布尔值勾选框封装（底层 100% 委托至 `com.zeroui.kit.components.Checkbox`） */
@Composable
fun ZeroBoolCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null
) {
    if (label == null) {
        KitCheckbox(
            state = if (checked) ToggleableState.On else ToggleableState.Off,
            onClick = { onCheckedChange(!checked) },
            modifier = modifier,
            enabled = enabled
        )
    } else {
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = enabled, role = Role.Checkbox) { onCheckedChange(!checked) }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            KitCheckbox(
                state = if (checked) ToggleableState.On else ToggleableState.Off,
                onClick = { onCheckedChange(!checked) },
                enabled = enabled
            )
            Text(
                text = label,
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 可选择胶囊标签芯片（遵循 `ZeroTheme.colors`，自动适配 Miuix / Liquid Glass / Material） */
@Composable
fun ZeroSelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    val colors = ZeroTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val bgColor = if (selected) colors.accent.copy(alpha = 0.14f) else colors.outline.copy(alpha = 0.12f)
    val borderColor = if (selected) colors.accent.copy(alpha = 0.36f) else colors.outline.copy(alpha = 0.22f)
    val fgColor = if (selected) colors.accent else colors.content
    Row(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            style = ZeroTheme.typography.caption,
            color = fgColor,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (trailingIcon != null) {
            trailingIcon()
        }
    }
}

/** 快捷动作胶囊芯片（遵循 `ZeroTheme.colors`） */
@Composable
fun ZeroActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true
) {
    val colors = ZeroTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val fg = if (enabled) colors.content else colors.contentMuted.copy(alpha = 0.5f)
    Row(
        modifier = modifier
            .clip(shape)
            .background(colors.outline.copy(alpha = if (enabled) 0.14f else 0.06f))
            .border(1.dp, colors.outline.copy(alpha = if (enabled) 0.24f else 0.10f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (enabled) colors.accent else fg,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = label,
            style = ZeroTheme.typography.caption,
            color = fg,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 单选项行（无 M3 RadioButton 依赖，纯 `ZeroTheme.colors` 渲染） */
@Composable
fun ZeroRadioOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.accent.copy(alpha = 0.11f) else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .border(
                    width = 2.dp,
                    color = if (selected) colors.accent else colors.contentMuted,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = ZeroTheme.typography.body,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = colors.content
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
            }
        }
    }
}

/** 顶部全局实时射频状态横幅（支持查看当前贴卡模式、忙碌进度、外部场强感知与随时取消） */
@Composable
fun LiveRfStatusBanner(
    activeMode: ActiveTagMode,
    busy: Boolean,
    statusBannerZh: String,
    hwStatus: NfcHardwareStatus,
    extStatus: ConnectedExternalReaderStatus,
    emulationTier: EmulationActiveTier,
    rfFieldEvent: RfFieldEvent,
    onResetToReadMode: () -> Unit,
    onCancelBusy: () -> Unit,
    onTriggerExternalPoll: () -> Unit
) {
    val colors = ZeroTheme.colors
    val isSpecialArmed = activeMode != ActiveTagMode.READ_INSPECT
    var expanded by remember { mutableStateOf(false) }
    val dotColor = when {
        busy -> colors.accent
        isSpecialArmed -> colors.accent
        emulationTier != EmulationActiveTier.NONE -> colors.success
        extStatus.connected || hwStatus.isNfcEnabled -> colors.success
        else -> colors.contentMuted
    }
    val summaryText = when {
        busy || isSpecialArmed || expanded -> statusBannerZh
        extStatus.connected -> "外设已连 (${extStatus.deviceName.take(12)})"
        hwStatus.hasNfcHardware -> if (hwStatus.isNfcEnabled) "贴近卡片即可读取" else "请先开启系统 NFC 开关"
        else -> "本机无内置 NFC · 可连接外设"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.dp)
            .animateContentSize(),
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        onClick = { expanded = !expanded }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (busy) {
                LoadingIndicator(
                    size = 15.dp,
                    strokeWidth = 2.dp,
                    color = dotColor
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = activeModeLabelZh(activeMode),
                style = ZeroTheme.typography.caption,
                fontWeight = FontWeight.SemiBold,
                color = colors.content,
                maxLines = 1
            )
            Text(
                text = "·",
                style = ZeroTheme.typography.caption,
                color = colors.contentMuted
            )
            Text(
                text = summaryText,
                modifier = Modifier.weight(1f),
                style = ZeroTheme.typography.caption,
                color = colors.contentMuted,
                maxLines = if (expanded) 3 else 1,
                overflow = TextOverflow.Ellipsis
            )
            if (rfFieldEvent.fieldOn) {
                StatusPillBadge(text = "场强", active = true)
            }
            when {
                busy -> ZeroActionChip(label = "取消", onClick = onCancelBusy)
                isSpecialArmed -> ZeroActionChip(label = "恢复读卡", onClick = onResetToReadMode)
                extStatus.connected -> ZeroActionChip(
                    label = "寻卡",
                    leadingIcon = Icons.Outlined.Radar,
                    onClick = onTriggerExternalPoll
                )
            }
        }
    }
}

@Composable
fun StatusPillBadge(text: String, active: Boolean) {
    val colors = ZeroTheme.colors
    val fg = if (active) colors.accent else colors.contentMuted
    val bg = if (active) colors.accent.copy(alpha = 0.11f) else colors.outline.copy(alpha = 0.14f)
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1
    )
}

fun activeModeLabelZh(mode: ActiveTagMode): String = when (mode) {
    ActiveTagMode.READ_INSPECT -> "读卡就绪"
    ActiveTagMode.WRITE_SINGLE_NDEF -> "待贴卡写入"
    ActiveTagMode.WRITE_ASCII_MIRROR_URL -> "待写动态镜像"
    ActiveTagMode.BATCH_WRITE -> "批量连写中"
    ActiveTagMode.COPY_READ_SOURCE -> "克隆 · 贴源卡"
    ActiveTagMode.COPY_WRITE_TARGET -> "克隆 · 贴目标卡"
    ActiveTagMode.FORMAT_BLANK_NDEF -> "待初始化 NDEF"
    ActiveTagMode.ERASE_TAG_DATA -> "待清空数据"
    ActiveTagMode.LOCK_READ_ONLY -> "待锁只读"
    ActiveTagMode.SEAL_UFUID_CARD -> "待执行封卡"
    ActiveTagMode.NTAG_SET_PASSWORD -> "待设密码"
    ActiveTagMode.NTAG_CLEAR_PASSWORD -> "待解密码"
    ActiveTagMode.MIFARE_READ_DUMP -> "待读 M1 扇区"
    ActiveTagMode.MIFARE_WRITE_DUMP -> "待写 M1 镜像"
    ActiveTagMode.MIFARE_WRITE_UID_BLOCK0 -> "待改写 UID"
    ActiveTagMode.MIFARE_DETECT_MAGIC_GENERATION -> "待探测魔术卡"
    ActiveTagMode.MIFARE_VALUE_BLOCK_OP -> "待操作值块"
    ActiveTagMode.ROLLING_CODE_SNAPSHOT_BEFORE -> "采集刷前快照"
    ActiveTagMode.ROLLING_CODE_COMPARE_AFTER -> "对比刷后快照"
    ActiveTagMode.DESFIRE_INSPECT_APPS -> "待枚举 DESFire"
    ActiveTagMode.NTAG_WRITE_RAW_BIN -> "待烧录 .bin"
    ActiveTagMode.ULTRALIGHT_C_3DES_AUTH -> "待 3DES 认证"
    ActiveTagMode.RF_STABILITY_BENCHMARK -> "射频压测就绪"
    ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG -> "待写支付宝贴"
    ActiveTagMode.READ_ALIPAY_BLUE_RING_TEMPLATE -> "提取蓝环模板"
    ActiveTagMode.GEN4_READ_CONFIG -> "读取四代配置"
    ActiveTagMode.GEN4_EXECUTE_GUI_CONFIG -> "烧录四代配置"
    ActiveTagMode.UNIVERSAL_UID_CHANGER -> "通用改号就绪"
    ActiveTagMode.CONTINUOUS_TAG_SCANNER -> "连续盘点中"
}

/** 拟物化卡片组件（12 大分类专属渐变、芯片纹理、黑胶圆盘/交通余额/蓝环徽章展示） */
@Composable
fun SkeuomorphicNfcCard(
    title: String,
    uidFormatted: String,
    categoryCode: String,
    subtitle: String,
    extraBadgeRight: String? = null,
    balanceText: String? = null,
    isEmulatingNow: Boolean = false,
    onClick: (() -> Unit)? = null,
    footerActions: (@Composable RowScope.() -> Unit)? = null
) {
    val style = resolveCategoryVisualStyle(categoryCode)
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(style.startColor, style.endColor)))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(16.dp)
    ) {
        if (categoryCode == "MUSIC_VINYL" || categoryCode == "ALIPAY_TOUCH") {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 22.dp, y = (-18).dp)
                    .clip(CircleShape)
                    .border(
                        width = if (categoryCode == "ALIPAY_TOUCH") 8.dp else 14.dp,
                        color = Color.White.copy(alpha = 0.16f),
                        shape = CircleShape
                    )
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.20f))
                ) {
                    Icon(
                        imageVector = style.icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.padding(7.dp).size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = Color.White,
                        style = ZeroTheme.typography.title,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = style.badgeTextZh,
                        color = Color.White.copy(alpha = 0.80f),
                        style = ZeroTheme.typography.caption
                    )
                }
                if (isEmulatingNow) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF00E676))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "实时模拟中",
                            color = Color(0xFF003314),
                            style = ZeroTheme.typography.caption,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (!extraBadgeRight.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.18f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = extraBadgeRight,
                            color = Color.White,
                            style = ZeroTheme.typography.caption
                        )
                    }
                }
            }

            if (!balanceText.isNullOrBlank()) {
                Text(
                    text = balanceText,
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 28.dp, height = 20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFFFFD54F).copy(alpha = 0.88f))
                        .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                )
                Text(
                    text = uidFormatted,
                    color = Color.White,
                    style = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable {
                        copyTextToClipboard(context, "UID", uidFormatted)
                    }
                )
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "复制 UID",
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier
                        .size(14.dp)
                        .clickable { copyTextToClipboard(context, "UID", uidFormatted) }
                )
            }

            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.86f),
                    style = ZeroTheme.typography.caption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (footerActions != null) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.18f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = footerActions
                )
            }
        }
    }
}

/** 分节标题卡片头 */
@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ZeroTheme.typography.title,
                fontWeight = FontWeight.Bold,
                color = colors.content
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
            }
        }
        trailing?.invoke()
    }
}

/** 一键可复制参数键值行 */
@Composable
fun CopyableParamRow(
    label: String,
    value: String,
    monospace: Boolean = true
) {
    val context = LocalContext.current
    if (value.isBlank()) return
    val colors = ZeroTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.outline.copy(alpha = 0.22f))
            .clickable { copyTextToClipboard(context, label, value) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
                Text(
                    text = value,
                    style = if (monospace) ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily)
                    else ZeroTheme.typography.body,
                    color = colors.content,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = "复制",
                tint = colors.accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** 写前芯片容量预算可视化条（直观对比 NTAG213 / NTAG215 / M1 1K / NTAG216 是否装得下） */
@Composable
fun ChipCapacityBudgetCard(budget: NdefBudgetReport) {
    val colors = ZeroTheme.colors
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.DataUsage, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "芯片容量预算：${budget.recordCount} 条记录 · Type2 TLV 共 ${budget.type2TlvTotalBytes} 字节",
                    style = ZeroTheme.typography.label,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.content
                )
            }
            budget.chipCompatibility.take(6).forEach { fit ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = fit.chipNameZh,
                        style = ZeroTheme.typography.caption,
                        color = colors.content,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (fit.fits) "✓ 剩余 ${fit.remainingOrOverflowBytes}B / ${fit.usableBytes}B"
                        else "✗ 超出 ${-fit.remainingOrOverflowBytes}B (${fit.usableBytes}B)",
                        style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                        color = if (fit.fits) colors.success else colors.danger,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/** M1 / NTAG 十六进制块字节级语义染色高亮条（支持 UID/BCC告警/SAK/ATQA/KeyA/控制位/KeyB/Diff 渲染） */
@Composable
fun HighlightedHexBlockRow(
    blockLabel: String,
    spans: List<HighlightedByteSpan>,
    rawHexFallback: String?,
    onClickEdit: (() -> Unit)? = null
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.outline.copy(alpha = 0.20f))
            .then(if (onClickEdit != null) Modifier.clickable { onClickEdit() } else Modifier)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = blockLabel,
            style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
            fontSize = 11.sp,
            color = colors.contentMuted,
            modifier = Modifier.width(46.dp)
        )
        if (spans.isEmpty()) {
            Text(
                text = rawHexFallback ?: "-------------------------------- (未认证/不可读)",
                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                fontSize = 12.sp,
                color = colors.contentMuted,
                modifier = Modifier.weight(1f)
            )
        } else {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                spans.forEach { span ->
                    val roleColor = parseHexColor(span.role.colorTag)
                    val isErrorRole = span.role == DumpByteRole.BCC_INVALID_ERROR || span.role == DumpByteRole.ACCESS_BITS_CORRUPTED
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                when {
                                    isErrorRole -> colors.danger.copy(alpha = 0.20f)
                                    span.hasDiffAgainstBaseline -> Color(0xFFFFD54F).copy(alpha = 0.35f)
                                    else -> roleColor.copy(alpha = 0.16f)
                                }
                            )
                            .then(
                                if (span.hasDiffAgainstBaseline) {
                                    Modifier.border(1.dp, Color(0xFFFF6D00), RoundedCornerShape(4.dp))
                                } else Modifier
                            )
                            .padding(horizontal = 3.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = span.hexText,
                            style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                            fontSize = 11.5.sp,
                            fontWeight = if (span.hasDiffAgainstBaseline || isErrorRole) FontWeight.Bold else FontWeight.Medium,
                            color = if (isErrorRole) colors.danger else colors.content
                        )
                    }
                }
            }
        }
        if (onClickEdit != null && rawHexFallback != null) {
            Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = "编辑该块",
                tint = colors.accent,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/** 实时渲染二维码 / Code128 条码预览卡 */
@Composable
fun QrPreviewCard(
    payloadContent: String,
    titleZh: String = "扫码备份二维码",
    showBarcodeAlso: Boolean = false
) {
    if (payloadContent.isBlank()) return
    val colors = ZeroTheme.colors
    val qrBitmap = remember(payloadContent) {
        runCatching { QrBarcodeGenerator.generateBitmap(payloadContent, BarcodeFormat.QR_CODE, 420, 420) }.getOrNull()
    }
    val barBitmap = remember(payloadContent, showBarcodeAlso) {
        if (showBarcodeAlso) {
            runCatching { QrBarcodeGenerator.generateBitmap(payloadContent, BarcodeFormat.CODE_128, 520, 140) }.getOrNull()
        } else null
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(titleZh, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold, color = colors.content)
            qrBitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = titleZh,
                    modifier = Modifier
                        .size(176.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .padding(6.dp)
                )
            }
            barBitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Code128",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .padding(4.dp)
                )
            }
            Text(
                text = payloadContent,
                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                color = colors.contentMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
