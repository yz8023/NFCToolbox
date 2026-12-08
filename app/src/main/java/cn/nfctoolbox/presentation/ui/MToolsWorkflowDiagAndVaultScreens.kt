package cn.nfctoolbox.presentation.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "HEX / CRC / LRC / AccessBits / 值块计算器",
                        subtitle = "输入任意偶数位十六进制，实时输出全套 ISO14443-A/B CRC、MAD CRC-8 及控制位解析",
                        icon = Icons.Outlined.Calculate
                    )
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = {
                            hexInput = it.uppercase()
                            if (it.replace(" ", "").length >= 2 && it.replace(" ", "").length % 2 == 0) {
                                viewModel.calculateHexAndChecksums(it)
                            }
                        },
                        label = { Text("输入十六进制字节串 (支持空格/冒号分隔)") },
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.calculateHexAndChecksums(hexInput) },
                            modifier = Modifier.weight(1f)
                        ) { Text("立即计算全部校验") }
                        OutlinedButton(onClick = {
                            val vbHex = HexAndCrcCalculatorEngine.buildM1ValueBlockHex(
                                vbValInput.toIntOrNull() ?: 0,
                                vbAddrInput.toIntOrNull(16) ?: 1
                            )
                            hexInput = vbHex
                            viewModel.calculateHexAndChecksums(vbHex)
                        }) { Text("生成值块16B") }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = utf8Input,
                            onValueChange = { utf8Input = it },
                            label = { Text("UTF-8 文本转 HEX") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = {
                            if (utf8Input.isNotEmpty()) {
                                val h = HexAndCrcCalculatorEngine.utf8ToHex(utf8Input)
                                hexInput = h
                                viewModel.calculateHexAndChecksums(h)
                            }
                        }) { Text("转 HEX") }
                    }
                }
            }
        }

        uiState.latestHexCalculatorResult?.let { res ->
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf("交互式终端 CLI & 片段库", "连续会话 APDU & 原始通道").forEachIndexed { idx, t ->
                    SegmentedButton(
                        selected = modeTab == idx,
                        onClick = { modeTab = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2)
                    ) { Text(t, fontSize = 12.sp) }
                }
            }
        }

        if (modeTab == 0) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(
                                title = "指令片段库 (支持 \${UID} / \${PWD} 变量替换)",
                                icon = Icons.Outlined.IntegrationInstructions
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AssistChip(onClick = { viewModel.executeTerminalCliCommand("help") }, label = { Text("help 语法手册") })
                                AssistChip(onClick = { cmdInput = "hf 14a raw 3000" }, label = { Text("读页 0..3") })
                                AssistChip(onClick = { cmdInput = "apdu 00A4040007D276000085010100" }, label = { Text("选 NDEF AID") })
                                AssistChip(onClick = { cmdInput = "pixl ver" }, label = { Text("Pixl 版本") })
                                uiState.commandSnippets.forEach { snip ->
                                    AssistChip(
                                        onClick = { viewModel.runCommandSnippet(snip) },
                                        label = { Text(snip.title) },
                                        trailingIcon = {
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp).clickable { viewModel.deleteCommandSnippet(snip.snippetId) }
                                            )
                                        }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(snippetTitle, { snippetTitle = it }, label = { Text("片段名") }, singleLine = true, modifier = Modifier.width(110.dp))
                                OutlinedTextField(snippetTemplate, { snippetTemplate = it }, label = { Text("CLI 模板") }, singleLine = true, modifier = Modifier.weight(1f))
                                FilledTonalButton(onClick = {
                                    if (snippetTitle.isNotBlank() && snippetTemplate.isNotBlank()) {
                                        viewModel.saveCommandSnippet(CommandSnippet(title = snippetTitle.trim(), cliCommandTemplate = snippetTemplate.trim()))
                                        snippetTitle = ""
                                    }
                                }) { Text("存") }
                            }
                        }
                    }
                }

                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("终端输出回显 (${uiState.terminalLogs.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.clearTerminalLogs() }) { Text("清屏") }
                    }
                }

                items(uiState.terminalLogs, key = { it.id }) { log ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (log.success) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("> ${log.commandInput} (${log.elapsedMs}ms)", fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(log.messageZh, fontFamily = MonoFontFamily, fontSize = 11.5.sp)
                        }
                    }
                }
            }

            // 底部命令行输入栏
            Surface(tonalElevation = 4.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = cmdInput,
                        onValueChange = { cmdInput = it },
                        placeholder = { Text("输入 hf 14a raw / apdu / gen4 / cu cmd / pixl ...") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 13.sp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        if (cmdInput.isNotBlank()) {
                            viewModel.executeTerminalCliCommand(cmdInput)
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "发送")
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
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    AssistChip(
                                        onClick = { apduScriptText = if (apduScriptText.isBlank()) hex else "$apduScriptText\n$hex" },
                                        label = { Text(title, fontSize = 11.sp) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                RawIoChannel.entries.forEach { ch ->
                                    FilterChip(
                                        selected = selectedChannel == ch,
                                        onClick = { selectedChannel = ch },
                                        label = { Text(ch.name, fontSize = 11.sp) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = apduScriptText,
                                onValueChange = { apduScriptText = it },
                                label = { Text("每行一条十六进制 APDU 或原始帧（# 注释自动忽略）") },
                                minLines = 4,
                                maxLines = 8,
                                textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 12.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.runApduScriptOnLatestTag(apduScriptText) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("贴卡连续执行脚本") }
                                FilledTonalButton(
                                    onClick = {
                                        val firstLine = apduScriptText.lines().firstOrNull { !it.trim().startsWith("#") && it.isNotBlank() }.orEmpty()
                                        if (firstLine.isNotBlank()) viewModel.sendApduHexOnLatestTag(selectedChannel, firstLine.trim())
                                    }
                                ) { Text("单条发送") }
                            }
                        }
                    }
                }

                if (apduLogs.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("APDU 报文追踪 (${apduLogs.size} 条)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.clearApduTraceLogs() }) { Text("清空") }
                        }
                    }
                    items(apduLogs.reversed()) { entry ->
                        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("[${entry.channel}] ${entry.elapsedMs}ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text("TX -> ${entry.txHex}", fontFamily = MonoFontFamily, fontSize = 11.5.sp)
                                Text("RX <- ${entry.rxHex ?: "ERROR"}", fontFamily = MonoFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Text(entry.statusExplanationZh, style = MaterialTheme.typography.bodySmall)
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "连续门禁/标签批量盘点器 (已扫 ${uiState.continuousScannedTags.size} 张)",
                        subtitle = "连续贴卡自动换算正反向 10 位喷码 (8H10D) 与韦根 26/34，一键导出制卡表格 CSV",
                        icon = Icons.Outlined.QrCodeScanner
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = deduplicate,
                            onCheckedChange = {
                                deduplicate = it
                                viewModel.startContinuousTagScanner(it)
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("按 UID 自动去重并累加刷卡次数", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.startContinuousTagScanner(deduplicate) },
                            modifier = Modifier.weight(1f)
                        ) { Text("保持连续盘点模式") }
                        FilledTonalButton(
                            onClick = {
                                val csv = viewModel.exportContinuousScannerCsv()
                                copyTextToClipboard(context, "盘点 CSV", csv, "已复制全部盘点 CSV 到剪贴板")
                            },
                            enabled = uiState.continuousScannedTags.isNotEmpty()
                        ) { Text("复制 CSV") }
                        OutlinedButton(onClick = { viewModel.clearContinuousTagScanner() }) {
                            Text("清空")
                        }
                    }
                }
            }
        }

        items(uiState.continuousScannedTags, key = { "${it.sequenceNo}_${it.uidHex}" }) { item ->
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "#${item.sequenceNo}  UID: ${item.uidHex}",
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "反序8H10D=${item.card10DReversed8H10D} | 正序10D=${item.card10DForward} | WG26=${item.wiegand26}",
                            fontFamily = MonoFontFamily,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${item.tagFamilyZh} (SAK=${item.sakHex}, ATQA=${item.atqaHex})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "新建 / 编辑条件自动化任务链",
                        subtitle = "写入 nfctoolbox://task/{id} 至贴纸，手机一碰即可按时间窗/Wi-Fi/电量触发动作链",
                        icon = Icons.Outlined.Bolt
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(wfId, { wfId = it }, label = { Text("工作流英文ID") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(wfTitle, { wfTitle = it }, label = { Text("工作流名称") }, singleLine = true, modifier = Modifier.weight(1.3f))
                    }

                    val stepLabels = listOf("中文TTS语音", "调节音量%", "手电筒开关", "HTTP Webhook", "打开Scheme/URL", "时间段分支(22:00~07:00)", "Wi-Fi名称分支", "低电量分支")
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        stepLabels.forEachIndexed { idx, name ->
                            FilterChip(selected = addStepType == idx, onClick = { addStepType = idx; param1 = ""; param2 = "" }, label = { Text(name, fontSize = 11.sp) })
                        }
                    }

                    when (addStepType) {
                        0 -> OutlinedTextField(param1, { param1 = it }, label = { Text("TTS 播报中文内容") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        1 -> OutlinedTextField(param1, { param1 = it }, label = { Text("目标媒体音量百分比 (0..100)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        2 -> OutlinedTextField(param1, { param1 = it }, label = { Text("输入 ON 开启手电筒，OFF 关闭") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        3 -> {
                            OutlinedTextField(param1, { param1 = it }, label = { Text("HomeAssistant / 米家局域网 Webhook URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(param2, { param2 = it }, label = { Text("POST JSON Body (选填)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        4 -> OutlinedTextField(param1, { param1 = it }, label = { Text("启动 URI / App Scheme") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        5 -> OutlinedTextField(param1, { param1 = it }, label = { Text("夜间命中播报语（如 已进入夜间静音模式）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        6 -> {
                            OutlinedTextField(param1, { param1 = it }, label = { Text("期望连接的 Wi-Fi SSID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(param2, { param2 = it }, label = { Text("命中时播报提示") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        7 -> OutlinedTextField(param1, { param1 = it }, label = { Text("低电量阈值 % (如 20)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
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
                        ) { Text("追加动作步骤 (${draftSteps.size})") }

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
                            modifier = Modifier.weight(1f)
                        ) { Text("保存并准备贴卡写入") }
                    }

                    draftSteps.forEachIndexed { i, st ->
                        Text("步骤 ${i + 1}: $st", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                    }
                }
            }
        }

        items(workflows, key = { it.workflowId }) { wf ->
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wf.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("触发 URI: nfctoolbox://task/${wf.workflowId}", fontFamily = MonoFontFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        Switch(checked = wf.enabled, onCheckedChange = { viewModel.toggleWorkflowEnabled(wf, it) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            viewModel.prepareWriteRecords(
                                listOf(
                                    NdefRecordModel.CustomLocationUri("nfctoolbox://task/${wf.workflowId}", wf.title),
                                    NdefRecordModel.AppLaunch("cn.nfctoolbox", "nfctoolbox://task/${wf.workflowId}", includeAar = true)
                                )
                            )
                        }) { Text("写入 NFC 贴纸") }
                        FilledTonalButton(onClick = { viewModel.executeSavedWorkflowIfTriggered(context, wf.workflowId) }) {
                            Text("立即试运行")
                        }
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
    val context = LocalContext.current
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Text(chip.normalModeReadableSummaryZh, style = MaterialTheme.typography.bodySmall)
                    Text(chip.normalModeWritableSummaryZh, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Text(chip.emulationCapabilitySummaryZh, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "Android 15+ 免 Root 模拟 (PixelCardEmulator 双后端) & Root 工具箱",
                        subtitle = root.descriptionZh,
                        icon = Icons.Outlined.Security
                    )
                    CopyableParamRow("手动 ADB / 无线调试一次性授权命令", adbCmd)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.tryGrantNoRootShizukuPermission() },
                            modifier = Modifier.weight(1f)
                        ) { Text("通过 Shizuku/Su 自动授权") }
                        FilledTonalButton(
                            onClick = { viewModel.stopAllEmulationAndRestoreDefault() },
                            modifier = Modifier.weight(1f)
                        ) { Text("无损还原原机快照") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.restartSystemNfcService(false) }, modifier = Modifier.weight(1f)) {
                            Text("Root 软重启 NFC")
                        }
                        OutlinedButton(onClick = { viewModel.refreshNciLogs() }, modifier = Modifier.weight(1f)) {
                            Text("抓取底层 NCI 日志")
                        }
                    }
                    if (nciLogs.isNotEmpty()) {
                        OutlinedTextField(
                            value = nciLogs.joinToString("\n"),
                            onValueChange = {},
                            readOnly = true,
                            maxLines = 10,
                            textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 10.5.sp),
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

    // 保存 .nfcbak 文件到系统文件管理器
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

    // 打开外部 .nfcbak 备份包预览与恢复
    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes != null) {
                pendingEncryptedBytes = bytes
                if (password.length >= 4) {
                    viewModel.previewEncryptedVaultBackup(bytes, password)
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "离线加密保险箱 (.nfcbak v4 · PBKDF2 + AES-256-GCM)",
                        subtitle = "100% 本地离线加解密，支持全量备份与 13 大数据模块细粒度勾选部分导出/选择性恢复",
                        icon = Icons.Outlined.EnhancedEncryption
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("保险箱加解密口令（至少 4 位字符）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { selectedModules = BackupDataModule.entries.toSet() }) { Text("全选13模块", fontSize = 11.sp) }
                        OutlinedButton(onClick = {
                            selectedModules = setOf(BackupDataModule.MIFARE_KEYS, BackupDataModule.MIFARE_DUMPS)
                        }) { Text("仅密钥+Dump", fontSize = 11.sp) }
                        OutlinedButton(onClick = {
                            selectedModules = setOf(BackupDataModule.EMULATION_SLOTS, BackupDataModule.WORKFLOWS, BackupDataModule.TEMPLATES)
                        }) { Text("仅卡槽+自动化", fontSize = 11.sp) }
                    }

                    // 13 大模块自由勾选列表
                    BackupDataModule.entries.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { mod ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            selectedModules = if (mod in selectedModules) selectedModules - mod else selectedModules + mod
                                        }
                                ) {
                                    Checkbox(
                                        checked = mod in selectedModules,
                                        onCheckedChange = { checked ->
                                            selectedModules = if (checked) selectedModules + mod else selectedModules - mod
                                        }
                                    )
                                    Text(mod.labelZh, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val suffix = if (selectedModules.size == BackupDataModule.entries.size) "full" else "partial"
                                createDocLauncher.launch("nfctoolbox_${suffix}_backup.nfcbak")
                            },
                            enabled = password.length >= 4 && selectedModules.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("导出加密 .nfcbak")
                        }
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    viewModel.exportSelectivePlainJsonBackup(BackupScopeFilter(modules = selectedModules)).onSuccess { json ->
                                        plainJsonPreview = json
                                    }
                                }
                            },
                            enabled = selectedModules.isNotEmpty()
                        ) { Text("导出明文 JSON") }
                    }

                    HorizontalDivider()
                    Text("从备份包预览与选择性恢复：", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    RestoreConflictStrategy.entries.forEach { st ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { restoreStrategy = st }
                        ) {
                            RadioButton(selected = restoreStrategy == st, onClick = { restoreStrategy = st })
                            Text(st.labelZh, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { openDocLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f)
                        ) { Text("① 选择 .nfcbak 文件预览") }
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
                            enabled = pendingEncryptedBytes != null && password.length >= 4,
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
        AlertDialog(
            onDismissRequest = { plainJsonPreview = null },
            title = { Text("可移植明文 JSON 备份") },
            text = {
                OutlinedTextField(
                    value = json,
                    onValueChange = { plainJsonPreview = it },
                    maxLines = 12,
                    textStyle = LocalTextStyle.current.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        viewModel.importSelectivePlainJsonVaultBackup(json, selectedModules, restoreStrategy)
                        plainJsonPreview = null
                    }) { Text("从此文本恢复") }
                    Button(onClick = {
                        copyTextToClipboard(context, "JSON 备份", json)
                        plainJsonPreview = null
                    }) { Text("复制 JSON") }
                }
            },
            dismissButton = {
                TextButton(onClick = { plainJsonPreview = null }) { Text("关闭") }
            }
        )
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPillBadge(text = art.categoryZh, active = true)
                    Text(art.titleZh, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(art.contentMarkdownZh, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
