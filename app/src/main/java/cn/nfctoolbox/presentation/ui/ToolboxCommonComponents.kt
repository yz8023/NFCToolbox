package cn.nfctoolbox.presentation.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val uiTimeFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())

fun formatShortTime(epochMs: Long): String =
    runCatching { uiTimeFmt.format(Instant.ofEpochMilli(epochMs)) }.getOrDefault("")

fun copyTextToClipboard(context: Context, label: String, text: String, toastHint: String? = null) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, toastHint ?: "已复制 $label", Toast.LENGTH_SHORT).show()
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
    val isSpecialArmed = activeMode != ActiveTagMode.READ_INSPECT
    val containerColor = when {
        busy -> MaterialTheme.colorScheme.tertiaryContainer
        isSpecialArmed -> MaterialTheme.colorScheme.secondaryContainer
        emulationTier != EmulationActiveTier.NONE -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when {
        busy -> MaterialTheme.colorScheme.onTertiaryContainer
        isSpecialArmed -> MaterialTheme.colorScheme.onSecondaryContainer
        emulationTier != EmulationActiveTier.NONE -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.2.dp,
                        color = contentColor
                    )
                } else {
                    Icon(
                        imageVector = if (extStatus.connected) Icons.Outlined.Usb else Icons.Outlined.Sensors,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Text(
                    text = activeModeLabelZh(activeMode),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
                Spacer(Modifier.weight(1f))

                // 硬件胶囊徽章
                StatusPillBadge(
                    text = when {
                        extStatus.connected -> "外设: ${extStatus.deviceName.take(10)}"
                        !hwStatus.hasNfcHardware -> "无内置NFC(可连外设)"
                        hwStatus.isNfcEnabled -> "本机NFC就绪"
                        else -> "NFC开关已关"
                    },
                    active = extStatus.connected || hwStatus.isNfcEnabled
                )
                if (rfFieldEvent.fieldOn) {
                    StatusPillBadge(text = "读卡场强 ON", active = true)
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = statusBannerZh,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (busy || isSpecialArmed || extStatus.connected || emulationTier != EmulationActiveTier.NONE) {
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (busy) {
                        FilledTonalButton(
                            onClick = onCancelBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("取消任务", fontSize = 12.sp)
                        }
                    }
                    if (isSpecialArmed && !busy) {
                        OutlinedButton(
                            onClick = onResetToReadMode,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("切回常规读卡", fontSize = 12.sp)
                        }
                    }
                    if (extStatus.connected && !busy) {
                        FilledTonalButton(
                            onClick = onTriggerExternalPoll,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("外设立即寻卡执行", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPillBadge(text: String, active: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
    }
}

fun activeModeLabelZh(mode: ActiveTagMode): String = when (mode) {
    ActiveTagMode.READ_INSPECT -> "全协议读卡体检模式"
    ActiveTagMode.WRITE_SINGLE_NDEF -> "待写入单张 NDEF 标签"
    ActiveTagMode.WRITE_ASCII_MIRROR_URL -> "待写入 NTAG 硬件动态镜像 URL"
    ActiveTagMode.BATCH_WRITE -> "流水线批量连续写卡中"
    ActiveTagMode.COPY_READ_SOURCE -> "智能克隆 · 第 1 步：请贴源卡"
    ActiveTagMode.COPY_WRITE_TARGET -> "智能克隆 · 第 2 步：请贴目标空白卡"
    ActiveTagMode.FORMAT_BLANK_NDEF -> "待执行空白 NDEF 格式化"
    ActiveTagMode.ERASE_TAG_DATA -> "待清空标签用户数据区"
    ActiveTagMode.LOCK_READ_ONLY -> "⚠️ 待永久锁定卡片只读"
    ActiveTagMode.SEAL_UFUID_CARD -> "⚠️ 待执行 UFUID 0xE100 永久封卡"
    ActiveTagMode.NTAG_SET_PASSWORD -> "待设置 NTAG21x 密码保护"
    ActiveTagMode.NTAG_CLEAR_PASSWORD -> "待解除 NTAG21x 密码保护"
    ActiveTagMode.MIFARE_READ_DUMP -> "M1 扇区转储读取就绪"
    ActiveTagMode.MIFARE_WRITE_DUMP -> "M1 扇区镜像烧录就绪"
    ActiveTagMode.MIFARE_WRITE_UID_BLOCK0 -> "魔术卡 0 扇区 UID 改号就绪"
    ActiveTagMode.MIFARE_DETECT_MAGIC_GENERATION -> "全代系魔术白卡无损探测就绪"
    ActiveTagMode.MIFARE_VALUE_BLOCK_OP -> "M1 值块硬件充扣操作就绪"
    ActiveTagMode.ROLLING_CODE_SNAPSHOT_BEFORE -> "防刷死审计 · 采集刷前快照"
    ActiveTagMode.ROLLING_CODE_COMPARE_AFTER -> "防刷死审计 · 对比刷后快照"
    ActiveTagMode.DESFIRE_INSPECT_APPS -> "DESFire AID 应用枚举就绪"
    ActiveTagMode.NTAG_WRITE_RAW_BIN -> "NTAG .bin 防变砖安全烧录就绪"
    ActiveTagMode.ULTRALIGHT_C_3DES_AUTH -> "Ultralight C 双向 3DES 认证就绪"
    ActiveTagMode.RF_STABILITY_BENCHMARK -> "天线甜区耦合与延迟压测就绪"
    ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG -> "支付宝碰一碰双步保序写入就绪"
    ActiveTagMode.READ_ALIPAY_BLUE_RING_TEMPLATE -> "读取实体小蓝环提取商家模板中"
    ActiveTagMode.GEN4_READ_CONFIG -> "Gen4 Ultimate Magic 读取配置中"
    ActiveTagMode.GEN4_EXECUTE_GUI_CONFIG -> "Gen4 Ultimate Magic 全量烧录就绪"
    ActiveTagMode.UNIVERSAL_UID_CHANGER -> "全代系通用 UID 改写器就绪"
    ActiveTagMode.CONTINUOUS_TAG_SCANNER -> "连续标签盘点扫描中"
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
        // 音乐黑胶装饰圆环或支付宝蓝环装饰光圈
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
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.20f)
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
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = style.badgeTextZh,
                        color = Color.White.copy(alpha = 0.80f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (isEmulatingNow) {
                    Surface(shape = RoundedCornerShape(50), color = Color(0xFF00E676)) {
                        Text(
                            text = "实时模拟中",
                            color = Color(0xFF003314),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                } else if (!extraBadgeRight.isNullOrBlank()) {
                    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.18f)) {
                        Text(
                            text = extraBadgeRight,
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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
                // 拟物金属触点小芯片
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
                    fontFamily = MonoFontFamily,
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
                    style = MaterialTheme.typography.bodySmall,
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
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { copyTextToClipboard(context, label, value) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = if (monospace) MonoFontFamily else null,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = "复制",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** 写前芯片容量预算可视化条（直观对比 NTAG213 / NTAG215 / M1 1K / NTAG216 是否装得下） */
@Composable
fun ChipCapacityBudgetCard(budget: NdefBudgetReport) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.DataUsage, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "芯片容量预算：${budget.recordCount} 条记录 · Type2 TLV 共 ${budget.type2TlvTotalBytes} 字节",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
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
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (fit.fits) "✓ 剩余 ${fit.remainingOrOverflowBytes}B / ${fit.usableBytes}B"
                        else "✗ 超出 ${-fit.remainingOrOverflowBytes}B (${fit.usableBytes}B)",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = if (fit.fits) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .then(if (onClickEdit != null) Modifier.clickable { onClickEdit() } else Modifier)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = blockLabel,
            fontFamily = MonoFontFamily,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(46.dp)
        )
        if (spans.isEmpty()) {
            Text(
                text = rawHexFallback ?: "-------------------------------- (未认证/不可读)",
                fontFamily = MonoFontFamily,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.outline,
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
                                    isErrorRole -> MaterialTheme.colorScheme.errorContainer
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
                            fontFamily = MonoFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = if (span.hasDiffAgainstBaseline || isErrorRole) FontWeight.Bold else FontWeight.Medium,
                            color = if (isErrorRole) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        if (onClickEdit != null && rawHexFallback != null) {
            Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = "编辑该块",
                tint = MaterialTheme.colorScheme.primary,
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
    val qrBitmap = remember(payloadContent) {
        runCatching { QrBarcodeGenerator.generateBitmap(payloadContent, BarcodeFormat.QR_CODE, 420, 420) }.getOrNull()
    }
    val barBitmap = remember(payloadContent, showBarcodeAlso) {
        if (showBarcodeAlso) {
            runCatching { QrBarcodeGenerator.generateBitmap(payloadContent, BarcodeFormat.CODE_128, 520, 140) }.getOrNull()
        } else null
    }

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(titleZh, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
