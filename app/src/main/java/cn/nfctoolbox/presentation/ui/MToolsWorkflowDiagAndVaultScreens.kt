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
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.nfctoolbox.cardops.ApduStatusWordDecoder
import cn.nfctoolbox.cardops.RawIoChannel
import cn.nfctoolbox.data.BackupDataModule
import cn.nfctoolbox.data.BackupScopeFilter
import cn.nfctoolbox.data.RestoreConflictStrategy
import cn.nfctoolbox.domain.CommandSnippet
import cn.nfctoolbox.domain.HexAndCrcCalculatorEngine
import cn.nfctoolbox.domain.WorkflowStep
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.Switch
import com.zeroui.kit.components.SwitchPreference
import cn.nfctoolbox.zeroui.update.MarkdownText
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.launch

// ============================================================================
// 1. MTools 专版「HEX & CRC 全维计算器」界面
// ============================================================================

@Composable
fun HexCrcCalculatorScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    var hexInput by remember { mutableStateOf("3000") }
    var utf8Input by remember { mutableStateOf("") }
    var vbValInput by remember { mutableStateOf("1000") }
    var vbAddrInput by remember { mutableStateOf("01") }

    LaunchedEffect(Unit) {
        if (uiState.latestHexCalculatorResult == null) {
            viewModel.calculateHexAndChecksums("3000")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "HEX / CRC / LRC / AccessBits / 值块计算器",
                        subtitle = "输入任意偶数位十六进制，实时输出全套 ISO14443-A/B CRC、MAD CRC-8 及控制位解析",
                        icon = Icons.Outlined.Calculate
                    )
                    TextField(
                        value = hexInput,
                        onValueChange = {
                            hexInput = it.uppercase()
                            if (it.replace(" ", "").length >= 2 && it.replace(" ", "").length % 2 == 0) {
                                viewModel.calculateHexAndChecksums(it)
                            }
                        },
                        label = "输入十六进制字节串 (支持空格/冒号分隔)",
                        textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.calculateHexAndChecksums(hexInput) },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) { Text("立即计算全部校验") }
                        TextButton(
                            text = "生成值块16B",
                            onClick = {
                                val vbHex = HexAndCrcCalculatorEngine.buildM1ValueBlockHex(
                                    vbValInput.toIntOrNull() ?: 0,
                                    vbAddrInput.toIntOrNull(16) ?: 1
                                )
                                hexInput = vbHex
                                viewModel.calculateHexAndChecksums(vbHex)
                            }
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = utf8Input,
                            onValueChange = { utf8Input = it },
                            label = "UTF-8 文本转 HEX",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "转 HEX",
                            variant = ButtonVariant.Primary,
                            onClick = {
                                if (utf8Input.isNotEmpty()) {
                                    val h = HexAndCrcCalculatorEngine.utf8ToHex(utf8Input)
                                    hexInput = h
                                    viewModel.calculateHexAndChecksums(h)
                                }
                            }
                        )
                    }
                }
            }
        }

        uiState.latestHexCalculatorResult?.let { res ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(title = "计算结果 (${res.byteLength} 字节 · 点击任意行复制)", icon = Icons.AutoMirrored.Outlined.FactCheck)
                        CopyableParamRow("ISO14443-A CRC_A (2B LE)", res.crc16Iso14443ALittleEndianHex)
                        CopyableParamRow("ISO14443-B CRC_B (2B LE)", res.crc16Iso14443BLittleEndianHex)
                        CopyableParamRow("NXP MAD CRC-8 (Poly 0x1D) / 标准 CRC-8", "MAD=${res.crc8NxpMadHex}  |  STD=${res.crc8StandardHex}  |  MAXIM=${res.crc8MaximHex}")
                        CopyableParamRow("XOR (BCC) / SUM8 / 2's LRC", "XOR=${res.xor1ByteHex}  |  SUM8=${res.sum8Hex}  |  LRC=${res.twosComplementLrcHex}")
                        CopyableParamRow("CRC16 CCITT / MODBUS / XMODEM / CRC32", "CCITT=${res.crc16CcittFalseBigEndianHex} | MODBUS=${res.crc16ModbusLittleEndianHex} | CRC32=${res.crc32Hex}")
                        CopyableParamRow("反向字节序 (Reversed Hex)", res.reversedBytesHex)
                        if (res.uint32LittleEndian != null) {
                            CopyableParamRow("32-bit 整数 (LE / BE)", "UInt32_LE=${res.uint32LittleEndian} | UInt32_BE=${res.uint32BigEndian} | Int32_LE=${res.int32LittleEndian}")
                        }
                        CopyableParamRow("ASCII / UTF-8 预览", "${res.asciiPrintable}  (${res.utf8Decoded})")
                        res.decodedAccessBitsSummaryZh?.let {
                            CopyableParamRow("M1 Access Bits 解码", it, monospace = false)
                        }
                        res.decodedValueBlockSummaryZh?.let {
                            CopyableParamRow("M1 值块解码", it, monospace = false)
                        }
                        CopyableParamRow("二进制位图 (Bits)", res.binaryBitsGrouped)
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. 交互式终端 CLI & 连续会话 APDU 脚本工作台
// ============================================================================

@Composable
fun CliTerminalAndApduScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val colors = ZeroTheme.colors
    var modeTab by remember { mutableIntStateOf(0) } // 0=交互式CLI+指令片段, 1=连续会话APDU脚本
    var cmdInput by remember { mutableStateOf("help") }
    var snippetTitle by remember { mutableStateOf("") }
    var snippetTemplate by remember { mutableStateOf("hf 14a raw 3000") }

    var apduScriptText by remember {
        mutableStateOf("00A404000E325041592E5359532E444446303100\n# 支持同一次连接连续多条 APDU，自动跟进 61XX/6CXX")
    }
    var selectedChannel by remember { mutableStateOf(RawIoChannel.ISO_DEP_APDU) }
    val apduLogs by viewModel.apduTraceLogs.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
            SegmentedTabs(
                labels = listOf("交互式终端 CLI & 片段库", "连续会话 APDU & 原始通道"),
                selectedIndex = modeTab,
                onSelected = { modeTab = it },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (modeTab == 0) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(
                                title = "指令片段库 (支持 \${UID} / \${PWD} 变量替换)",
                                icon = Icons.Outlined.IntegrationInstructions
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ZeroActionChip(label = "help 语法手册", onClick = { viewModel.executeTerminalCliCommand("help") })
                                ZeroActionChip(label = "读页 0..3", onClick = { cmdInput = "hf 14a raw 3000" })
                                ZeroActionChip(label = "选 NDEF AID", onClick = { cmdInput = "apdu 00A4040007D276000085010100" })
                                ZeroActionChip(label = "Pixl 版本", onClick = { cmdInput = "pixl ver" })
                                uiState.commandSnippets.forEach { snip ->
                                    ZeroActionChip(
                                        label = snip.title,
                                        onClick = { viewModel.runCommandSnippet(snip) }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                TextField(snippetTitle, { snippetTitle = it }, label = "片段名", singleLine = true, modifier = Modifier.width(110.dp))
                                TextField(snippetTemplate, { snippetTemplate = it }, label = "CLI 模板", singleLine = true, modifier = Modifier.weight(1f))
                                TextButton(
                                    text = "存",
                                    variant = ButtonVariant.Primary,
                                    onClick = {
                                        if (snippetTitle.isNotBlank() && snippetTemplate.isNotBlank()) {
                                            viewModel.saveCommandSnippet(CommandSnippet(title = snippetTitle.trim(), cliCommandTemplate = snippetTemplate.trim()))
                                            snippetTitle = ""
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("终端输出回显 (${uiState.terminalLogs.size})", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        ZeroActionChip(label = "清屏", onClick = { viewModel.clearTerminalLogs() })
                    }
                }

                items(uiState.terminalLogs, key = { it.id }) { log ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (log.success) colors.outline.copy(alpha = 0.22f)
                                else colors.danger.copy(alpha = 0.16f)
                            )
                            .padding(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "> ${log.commandInput} (${log.elapsedMs}ms)",
                                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 12.sp),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = log.messageZh,
                                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.5.sp)
                            )
                        }
                    }
                }
            }

            // 底部命令行输入栏
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.card)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextField(
                        value = cmdInput,
                        onValueChange = { cmdInput = it },
                        label = "输入 hf 14a raw / apdu / gen4 / cu cmd / pixl ...",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        textStyle = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily, fontSize = 13.sp),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (cmdInput.isNotBlank()) {
                                viewModel.executeTerminalCliCommand(cmdInput)
                            }
                        },
                        backgroundColor = colors.accent
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "发送", tint = colors.onAccent)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(
                                title = "连续射频会话 APDU 脚本引擎",
                                subtitle = "同一 IsoDep 会话顺序执行，自动修正 6C XX 长度并自动拼接 61 XX GET RESPONSE",
                                icon = Icons.Outlined.Description
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ApduStatusWordDecoder.BUILTIN_APDU_PRESETS.forEach { (title, hex) ->
                                    ZeroActionChip(
                                        label = title,
                                        onClick = { apduScriptText = if (apduScriptText.isBlank()) hex else "$apduScriptText\n$hex" }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                RawIoChannel.entries.forEach { ch ->
                                    ZeroSelectableChip(
                                        label = ch.name,
                                        selected = selectedChannel == ch,
                                        onClick = { selectedChannel = ch }
                                    )
                                }
                            }
                            TextField(
                                value = apduScriptText,
                                onValueChange = { apduScriptText = it },
                                label = "每行一条十六进制 APDU 或原始帧（# 注释自动忽略）",
                                maxLines = 8,
                                textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 12.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.runApduScriptOnLatestTag(apduScriptText) },
                                    variant = ButtonVariant.Primary,
                                    modifier = Modifier.weight(1f)
                                ) { Text("贴卡连续执行脚本") }
                                TextButton(
                                    text = "单条发送",
                                    onClick = {
                                        val firstLine = apduScriptText.lines().firstOrNull { !it.trim().startsWith("#") && it.isNotBlank() }.orEmpty()
                                        if (firstLine.isNotBlank()) viewModel.sendApduHexOnLatestTag(selectedChannel, firstLine.trim())
                                    }
                                )
                            }
                        }
                    }
                }

                if (apduLogs.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("APDU 报文追踪 (${apduLogs.size} 条)", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            ZeroActionChip(label = "清空", onClick = { viewModel.clearApduTraceLogs() })
                        }
                    }
                    items(apduLogs.reversed()) { entry ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("[${entry.channel}] ${entry.elapsedMs}ms", style = ZeroTheme.typography.caption, color = colors.accent)
                                Text("TX -> ${entry.txHex}", style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.5.sp))
                                Text("RX <- ${entry.rxHex ?: "ERROR"}", style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.5.sp), fontWeight = FontWeight.Bold)
                                Text(entry.statusExplanationZh, style = ZeroTheme.typography.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 3. 连续标签盘点扫描器 (Continuous Tag Scanner)
// ============================================================================

@Composable
fun ContinuousScannerScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    var deduplicate by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        viewModel.startContinuousTagScanner(deduplicate)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "连续门禁/标签批量盘点器 (已扫 ${uiState.continuousScannedTags.size} 张)",
                        subtitle = "连续贴卡自动换算正反向 10 位喷码 (8H10D) 与韦根 26/34，一键导出制卡表格 CSV",
                        icon = Icons.Outlined.QrCodeScanner
                    )
                    SwitchPreference(
                        title = "按 UID 自动去重并累加刷卡次数",
                        checked = deduplicate,
                        onCheckedChange = {
                            deduplicate = it
                            viewModel.startContinuousTagScanner(it)
                        },
                        insideMargin = PaddingValues(vertical = 4.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.startContinuousTagScanner(deduplicate) },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) { Text("保持连续盘点模式") }
                        TextButton(
                            text = "复制 CSV",
                            enabled = uiState.continuousScannedTags.isNotEmpty(),
                            onClick = {
                                val csv = viewModel.exportContinuousScannerCsv()
                                copyTextToClipboard(context, "盘点 CSV", csv, "已复制全部盘点 CSV 到剪贴板")
                            }
                        )
                        TextButton(
                            text = "清空",
                            onClick = { viewModel.clearContinuousTagScanner() }
                        )
                    }
                }
            }
        }

        items(uiState.continuousScannedTags, key = { "${it.sequenceNo}_${it.uidHex}" }) { item ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "#${item.sequenceNo}  UID: ${item.uidHex}",
                            style = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "反序8H10D=${item.card10DReversed8H10D} | 正序10D=${item.card10DForward} | WG26=${item.wiegand26}",
                            style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.5.sp),
                            color = colors.accent
                        )
                        Text(
                            text = "${item.tagFamilyZh} (SAK=${item.sakHex}, ATQA=${item.atqaHex})",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPillBadge(text = "×${item.hitCount}", active = true)
                }
            }
        }
    }
}

// ============================================================================
// 4. 条件自动化工作流编排中心 (TaskOrchestrator)
// ============================================================================

@Composable
fun AutomationWorkflowScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    val workflows by viewModel.savedWorkflows.collectAsState()

    var wfId by remember { mutableStateOf("home_night") }
    var wfTitle by remember { mutableStateOf("回家晚间智能联动") }
    var draftSteps by remember {
        mutableStateOf<List<WorkflowStep>>(
            listOf(
                WorkflowStep.VibrateFeedback(80L),
                WorkflowStep.SpeakTts("欢迎回家，正在执行晚间场景")
            )
        )
    }

    var addStepType by remember { mutableIntStateOf(0) }
    var param1 by remember { mutableStateOf("") }
    var param2 by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "新建 / 编辑条件自动化任务链",
                        subtitle = "写入 nfctoolbox://task/{id} 至贴纸，手机一碰即可按时间窗/Wi-Fi/电量触发动作链",
                        icon = Icons.Outlined.Bolt
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(wfId, { wfId = it }, label = "工作流英文ID", singleLine = true, modifier = Modifier.weight(1f))
                        TextField(wfTitle, { wfTitle = it }, label = "工作流名称", singleLine = true, modifier = Modifier.weight(1.3f))
                    }

                    val stepLabels = listOf("中文TTS语音", "调节音量%", "手电筒开关", "HTTP Webhook", "打开Scheme/URL", "时间段分支(22:00~07:00)", "Wi-Fi名称分支", "低电量分支")
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        stepLabels.forEachIndexed { idx, name ->
                            ZeroSelectableChip(
                                label = name,
                                selected = addStepType == idx,
                                onClick = { addStepType = idx; param1 = ""; param2 = "" }
                            )
                        }
                    }

                    when (addStepType) {
                        0 -> TextField(param1, { param1 = it }, label = "TTS 播报中文内容", singleLine = true, modifier = Modifier.fillMaxWidth())
                        1 -> TextField(param1, { param1 = it }, label = "目标媒体音量百分比 (0..100)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        2 -> TextField(param1, { param1 = it }, label = "输入 ON 开启手电筒，OFF 关闭", singleLine = true, modifier = Modifier.fillMaxWidth())
                        3 -> {
                            TextField(param1, { param1 = it }, label = "HomeAssistant / 米家局域网 Webhook URL", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(param2, { param2 = it }, label = "POST JSON Body (选填)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        4 -> TextField(param1, { param1 = it }, label = "启动 URI / App Scheme", singleLine = true, modifier = Modifier.fillMaxWidth())
                        5 -> TextField(param1, { param1 = it }, label = "夜间命中播报语（如 已进入夜间静音模式）", singleLine = true, modifier = Modifier.fillMaxWidth())
                        6 -> {
                            TextField(param1, { param1 = it }, label = "期望连接的 Wi-Fi SSID", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(param2, { param2 = it }, label = "命中时播报提示", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        7 -> TextField(param1, { param1 = it }, label = "低电量阈值 % (如 20)", singleLine = true, modifier = Modifier.fillMaxWidth())
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = "追加动作步骤 (${draftSteps.size})",
                            onClick = {
                                val step: WorkflowStep = when (addStepType) {
                                    0 -> WorkflowStep.SpeakTts(param1.ifBlank { "NFC 自动化已触发" })
                                    1 -> WorkflowStep.SetMediaVolumePercent(param1.toIntOrNull() ?: 30)
                                    2 -> WorkflowStep.SetFlashlightTorch(!param1.equals("OFF", true))
                                    3 -> WorkflowStep.TriggerHttpWebhook(param1.trim(), "POST", param2)
                                    4 -> WorkflowStep.LaunchUriOrScheme(param1.trim())
                                    5 -> WorkflowStep.TimeWindowBranch(
                                        startHour = 22, startMinute = 0, endHour = 7, endMinute = 0,
                                        matchedSteps = listOf(WorkflowStep.SetRingerMode(1), WorkflowStep.SpeakTts(param1.ifBlank { "夜间静音已开启" })),
                                        otherwiseSteps = listOf(WorkflowStep.SetMediaVolumePercent(60))
                                    )
                                    6 -> WorkflowStep.WifiSsidBranch(
                                        expectedSsid = param1.trim(),
                                        matchedSteps = listOf(WorkflowStep.SpeakTts(param2.ifBlank { "已连接家庭Wi-Fi" }))
                                    )
                                    else -> WorkflowStep.BatteryThresholdBranch(
                                        belowOrEqualPercent = param1.toIntOrNull() ?: 20,
                                        lowBatterySteps = listOf(WorkflowStep.SpeakTts("手机电量偏低，请及时充电"))
                                    )
                                }
                                draftSteps = draftSteps + step
                            },
                            modifier = Modifier.weight(1f)
                        )

                        Button(
                            onClick = {
                                if (wfId.isNotBlank()) {
                                    val cleanId = wfId.trim()
                                    val cleanTitle = wfTitle.ifBlank { cleanId }
                                    viewModel.saveTaskWorkflow(cleanId, cleanTitle, draftSteps, enabled = true)
                                    viewModel.prepareWriteRecords(
                                        listOf(
                                            NdefRecordModel.CustomLocationUri("nfctoolbox://task/$cleanId", cleanTitle),
                                            NdefRecordModel.AppLaunch("cn.nfctoolbox", "nfctoolbox://task/$cleanId", includeAar = true)
                                        )
                                    )
                                }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) { Text("保存并准备贴卡写入") }
                    }

                    draftSteps.forEachIndexed { i, st ->
                        Text("步骤 ${i + 1}: $st", style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily))
                    }
                }
            }
        }

        items(workflows, key = { it.workflowId }) { wf ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wf.title, style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                            Text(
                                "触发 URI: nfctoolbox://task/${wf.workflowId}",
                                style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                                color = colors.accent
                            )
                        }
                        Switch(checked = wf.enabled, onCheckedChange = { viewModel.toggleWorkflowEnabled(wf, it) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            text = "写入 NFC 贴纸",
                            variant = ButtonVariant.Primary,
                            minHeight = 32.dp,
                            onClick = {
                                viewModel.prepareWriteRecords(
                                    listOf(
                                        NdefRecordModel.CustomLocationUri("nfctoolbox://task/${wf.workflowId}", wf.title),
                                        NdefRecordModel.AppLaunch("cn.nfctoolbox", "nfctoolbox://task/${wf.workflowId}", includeAar = true)
                                    )
                                )
                            }
                        )
                        TextButton(
                            text = "立即试运行",
                            minHeight = 32.dp,
                            onClick = { viewModel.executeSavedWorkflowIfTriggered(context, wf.workflowId) }
                        )
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { viewModel.deleteSavedWorkflow(wf.workflowId) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除")
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 5. 本机 NFC 控制器探测 & Android 15+ 免Root / Root 四级模拟诊断页
// ============================================================================

@Composable
fun ChipAndRootDiagScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val colors = ZeroTheme.colors
    val chip = viewModel.localChipProfile
    val root by viewModel.rootState.collectAsState()
    val nciLogs by viewModel.nciLogs.collectAsState()
    val adbCmd = remember { viewModel.getAdbWriteSecureSettingsCommand() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "本机 NFC 射频控制芯片硬件诊断",
                        subtitle = "${chip.chipVendorZh} · ${chip.chipModelGuessZh}",
                        icon = Icons.Outlined.Memory
                    )
                    CopyableParamRow("设备驱动节点 / 配置文件", "节点=${chip.detectedHalDriverOrNode}  |  配置=${chip.detectedConfigFilePath}")
                    CopyableParamRow(
                        "硬件协议能力矩阵",
                        "M1 Crypto1硬解=${if (chip.supportsMifareClassicHardware) "支持✓" else "不支持(可连外设532/变色龙)"} | " +
                            "HCE Type4=${chip.supportsHceType4} | Android15 OEM扩展=${chip.supportsAndroid15OemUidEmulation} | Raw NCI=${chip.supportsAndroid15RawNciUidEmulation}",
                        monospace = false
                    )
                    Text(chip.normalModeReadableSummaryZh, style = ZeroTheme.typography.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(chip.normalModeWritableSummaryZh, style = ZeroTheme.typography.caption, color = colors.accent, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(chip.emulationCapabilitySummaryZh, style = ZeroTheme.typography.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "Android 15+ 免 Root 模拟 (PixelCardEmulator 双后端) & Root 工具箱",
                        subtitle = root.descriptionZh,
                        icon = Icons.Outlined.Security
                    )
                    CopyableParamRow("手动 ADB / 无线调试一次性授权命令", adbCmd)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.tryGrantNoRootShizukuPermission() },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) { Text("通过 Shizuku/Su 自动授权") }
                        TextButton(
                            text = "无损还原原机快照",
                            onClick = { viewModel.stopAllEmulationAndRestoreDefault() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = "Root 软重启 NFC",
                            onClick = { viewModel.restartSystemNfcService(false) },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "抓取底层 NCI 日志",
                            onClick = { viewModel.refreshNciLogs() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (nciLogs.isNotEmpty()) {
                        TextField(
                            value = nciLogs.joinToString("\n"),
                            onValueChange = {},
                            readOnly = true,
                            maxLines = 10,
                            textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 10.5.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// 6. AES-256-GCM 离线加密保险箱 (`.nfcbak` v4) & 13 模块细粒度选择性备份恢复页
// ============================================================================

@Composable
fun VaultBackupScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var password by remember { mutableStateOf("") }
    var selectedModules by remember { mutableStateOf(BackupDataModule.entries.toSet()) }
    var restoreStrategy by remember { mutableStateOf(RestoreConflictStrategy.MERGE_UPSERT) }
    var pendingEncryptedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var plainJsonPreview by remember { mutableStateOf<String?>(null) }

    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val filter = BackupScopeFilter(modules = selectedModules)
                viewModel.exportSelectiveEncryptedVaultBackup(password, filter).onSuccess { bytes ->
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    }
                }
            }
        }
    }

    val createPlainJsonDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val filter = BackupScopeFilter(modules = selectedModules)
                viewModel.exportSelectivePlainJsonBackup(filter).onSuccess { json ->
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    }
                }
            }
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes != null) {
                val isEnc = bytes.size >= 8 && String(bytes.copyOfRange(0, 8), Charsets.US_ASCII) == "NFCBAK01"
                if (isEnc) {
                    pendingEncryptedBytes = bytes
                    if (password.isNotEmpty()) {
                        viewModel.previewEncryptedVaultBackup(bytes, password)
                    }
                } else {
                    // 自动识别用户选中的明文 .json 备份文件并弹出恢复预览框
                    pendingEncryptedBytes = null
                    plainJsonPreview = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "离线加密保险箱 (.nfcbak v4 · PBKDF2 + AES-256-GCM)",
                        subtitle = "100% 本地离线加解密，支持任意口令长度与字符（含单字符口令）及免密 JSON 导出导入",
                        icon = Icons.Outlined.EnhancedEncryption
                    )

                    TextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "保险箱加解密口令（任意长度与字符，明文 JSON 可留空）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ZeroActionChip(label = "全选13模块", onClick = { selectedModules = BackupDataModule.entries.toSet() })
                        ZeroActionChip(
                            label = "仅密钥+Dump",
                            onClick = { selectedModules = setOf(BackupDataModule.MIFARE_KEYS, BackupDataModule.MIFARE_DUMPS) }
                        )
                        ZeroActionChip(
                            label = "仅卡槽+自动化",
                            onClick = { selectedModules = setOf(BackupDataModule.EMULATION_SLOTS, BackupDataModule.WORKFLOWS, BackupDataModule.TEMPLATES) }
                        )
                    }

                    BackupDataModule.entries.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { mod ->
                                ZeroBoolCheckbox(
                                    checked = mod in selectedModules,
                                    onCheckedChange = { checked ->
                                        selectedModules = if (checked) selectedModules + mod else selectedModules - mod
                                    },
                                    label = mod.labelZh,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val suffix = if (selectedModules.size == BackupDataModule.entries.size) "full" else "partial"
                                createDocLauncher.launch("nfctoolbox_${suffix}_backup.nfcbak")
                            },
                            enabled = password.isNotEmpty() && selectedModules.isNotEmpty(),
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("导出加密 .nfcbak")
                        }
                        TextButton(
                            text = "导出文件 .json",
                            enabled = selectedModules.isNotEmpty(),
                            onClick = {
                                val suffix = if (selectedModules.size == BackupDataModule.entries.size) "full" else "partial"
                                createPlainJsonDocLauncher.launch("nfctoolbox_${suffix}_backup.json")
                            }
                        )
                        TextButton(
                            text = "预览 JSON",
                            enabled = selectedModules.isNotEmpty(),
                            onClick = {
                                scope.launch {
                                    viewModel.exportSelectivePlainJsonBackup(BackupScopeFilter(modules = selectedModules)).onSuccess { json ->
                                        plainJsonPreview = json
                                    }
                                }
                            }
                        )
                    }

                    HorizontalDivider()
                    Text("从备份包预览与选择性恢复：", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    RestoreConflictStrategy.entries.forEach { st ->
                        ZeroRadioOptionRow(
                            label = st.labelZh,
                            selected = restoreStrategy == st,
                            onClick = { restoreStrategy = st }
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = "① 选择 .nfcbak / .json",
                            onClick = { openDocLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                pendingEncryptedBytes?.let { bytes ->
                                    viewModel.importSelectiveEncryptedVaultBackup(
                                        encryptedBytes = bytes,
                                        password = password,
                                        modulesToRestore = selectedModules,
                                        strategy = restoreStrategy
                                    )
                                }
                            },
                            enabled = pendingEncryptedBytes != null && password.isNotEmpty(),
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) { Text("② 按勾选模块恢复") }
                    }

                    uiState.latestBackupPreview?.let { prev ->
                        CopyableParamRow("备份包免导入清单预览", prev.summaryZh, monospace = false)
                    }
                }
            }
        }
    }

    plainJsonPreview?.let { json ->
        ManagedDialog(
            onDismiss = { plainJsonPreview = null },
            title = "可移植明文 JSON 备份"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = json,
                    onValueChange = { plainJsonPreview = it },
                    maxLines = 12,
                    textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = "关闭",
                        onClick = { close { plainJsonPreview = null } }
                    )
                    TextButton(
                        text = "从此文本恢复",
                        onClick = {
                            close {
                                viewModel.importSelectivePlainJsonVaultBackup(json, selectedModules, restoreStrategy)
                                plainJsonPreview = null
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "复制 JSON",
                        variant = ButtonVariant.Primary,
                        onClick = {
                            close {
                                copyTextToClipboard(context, "JSON 备份", json)
                                plainJsonPreview = null
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

// ============================================================================
// 7. 协议科普知识库 & 合规隐私声明页
// ============================================================================

@Composable
fun HelpKnowledgeScreen(viewModel: NfcToolboxViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(viewModel.helpKnowledgeArticles, key = { it.id }) { art ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPillBadge(text = art.categoryZh, active = true)
                    Text(art.titleZh, style = ZeroTheme.typography.title, fontWeight = FontWeight.Bold)
                    MarkdownText(
                        markdown = art.contentMarkdownZh,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}
