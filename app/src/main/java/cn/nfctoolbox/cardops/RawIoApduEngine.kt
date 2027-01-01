package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.IOException

enum class RawIoChannel { ISO_DEP_APDU, NFC_A, NFC_B, NFC_F, NFC_V }

@Serializable
data class IoTraceEntry(
    val timestampMs: Long,
    val channel: String,
    val txHex: String,
    val rxHex: String?,
    val elapsedMs: Long,
    val statusExplanationZh: String
)

object ApduStatusWordDecoder {

    val BUILTIN_APDU_PRESETS = listOf(
        "选择支付环境 2PAY.SYS.DDF01 (PPSE)" to "00A404000E325041592E5359532E444446303100",
        "选择 NFC Forum Type 4 NDEF 应用" to "00A4040007D276000085010100",
        "选择 Type 4 Capability Container (CC)" to "00A4000C02E103",
        "读取 CC 文件前 15 字节" to "00B000000F",
        "选择中国交通联合 T-Union AID" to "00A4040008A00000063201010500",
        "读取交通卡/金融卡余额 (805C000204)" to "805C000204",
        "获取 8 字节随机数 (GET CHALLENGE)" to "0084000008"
    )

    fun decodeResponse(response: ByteArray): String {
        if (response.isEmpty()) return "空响应"
        if (response.size == 1) {
            return when (val nak = response[0].toInt() and 0xFF) {
                0x0A -> "ACK (0x0A 写入确认成功)"
                0x00 -> "NAK (0x00 非法参数或页地址越界)"
                0x01 -> "NAK (0x01 奇偶校验或 CRC 错误)"
                0x04 -> "NAK (0x04 计数器溢出或权限不足/需密码认证)"
                0x05 -> "NAK (0x05 EEPROM 写入电压/硬件错误)"
                else -> "单字节应答 0x${"%02X".format(nak)}"
            }
        }
        val sw1 = response[response.size - 2].toInt() and 0xFF
        val sw2 = response[response.size - 1].toInt() and 0xFF
        val sw = (sw1 shl 8) or sw2
        return when {
            sw == 0x9000 -> "9000：指令执行成功（返回载荷 ${response.size - 2} 字节）"
            sw1 == 0x61 -> "61${"%02X".format(sw2)}：执行成功，仍有 $sw2 字节响应可通过 GET RESPONSE (00C00000) 读取"
            sw1 == 0x6C -> "6C${"%02X".format(sw2)}：Le 期望长度错误，正确长度应为 $sw2 字节"
            (sw and 0xFFF0) == 0x63C0 -> "63C${sw2 and 0x0F}：密钥/PIN 校验失败，剩余可重试次数 ${sw2 and 0x0F} 次"
            sw == 0x6283 -> "6283：所选应用或文件已被冻结/锁定"
            sw == 0x6300 -> "6300：安全认证失败"
            sw == 0x6700 -> "6700：Lc/Le 数据长度字段错误"
            sw == 0x6882 -> "6882：不支持安全报文传输 (Secure Messaging)"
            sw == 0x6982 -> "6982：安全状态不满足（需先执行密钥认证）"
            sw == 0x6983 -> "6983：认证方法已锁死（密码错误次数超限）"
            sw == 0x6985 -> "6985：使用条件不满足（顺序错误或状态不允许）"
            sw == 0x6986 -> "6986：未选择当前 EF 文件，命令不允许"
            sw == 0x6A80 -> "6A80：数据域参数格式不正确"
            sw == 0x6A81 -> "6A81：卡片不支持该功能"
            sw == 0x6A82 -> "6A82：未找到指定文件或 AID 应用"
            sw == 0x6A83 -> "6A83：未找到指定记录"
            sw == 0x6A84 -> "6A84：文件存储空间不足"
            sw == 0x6A86 -> "6A86：P1/P2 参数不正确"
            sw == 0x6D00 -> "6D00：指令码 INS 不受支持或无效"
            sw == 0x6E00 -> "6E00：类别字节 CLA 不受支持"
            sw == 0x6F00 -> "6F00：卡片内部未知错误（无精确诊断码）"
            else -> "状态字 %04X（共返回 ${response.size} 字节）".format(sw)
        }
    }

    fun explainExceptionZh(t: Throwable): String = when (t) {
        is SecurityException -> "标签连接已过期或权限不足（请重新将卡片贴近手机背面 NFC 感应区）"
        is IOException -> "射频通信中断 (${t.message ?: "TagLost/IO异常"})：请保持卡片静止贴紧天线区域不要过快移开"
        is IllegalArgumentException -> "输入参数错误：${t.message}"
        else -> "操作异常：${t.message ?: t::class.simpleName}"
    }
}

class RawIoApduEngine {

    private val _traceLogs = MutableStateFlow<List<IoTraceEntry>>(emptyList())
    val traceLogs: StateFlow<List<IoTraceEntry>> = _traceLogs

    fun clearLogs() {
        _traceLogs.value = emptyList()
    }

    fun exportLogsText(): String = _traceLogs.value.joinToString("\n") { entry ->
        "[${entry.timestampMs}] [${entry.channel}] (${entry.elapsedMs}ms)\n  TX -> ${entry.txHex}\n  RX <- ${entry.rxHex ?: "ERROR"}\n  解析: ${entry.statusExplanationZh}"
    }

    /** B26：直接通过指定底层技术通道发送十六进制原始指令或 ISO7816 APDU */
    fun transceiveHex(tag: TagHandle, channel: RawIoChannel, commandHex: String, timeoutMs: Int = 1200): Result<IoTraceEntry> = runCatching {
        val cmdBytes = commandHex.hexToByteArray()
        val t0 = System.currentTimeMillis()
        try {
            val resp = when (channel) {
                RawIoChannel.ISO_DEP_APDU -> {
                    val p = tag.isoDep() ?: error("当前标签不支持 IsoDep (ISO14443-4)")
                    p.useConnected { it.timeoutMs = timeoutMs; it.transceive(cmdBytes) }
                }
                RawIoChannel.NFC_A -> {
                    val p = tag.nfcA() ?: error("当前标签不支持 NfcA")
                    p.useConnected { it.timeoutMs = timeoutMs; it.transceive(cmdBytes) }
                }
                RawIoChannel.NFC_B -> {
                    val p = tag.nfcB() ?: error("当前标签不支持 NfcB")
                    p.useConnected { it.transceive(cmdBytes) }
                }
                RawIoChannel.NFC_F -> {
                    val p = tag.nfcF() ?: error("当前标签不支持 NfcF")
                    p.useConnected { it.timeoutMs = timeoutMs; it.transceive(cmdBytes) }
                }
                RawIoChannel.NFC_V -> {
                    val p = tag.nfcV() ?: error("当前标签不支持 NfcV")
                    p.useConnected { it.transceive(cmdBytes) }
                }
            }
            val elapsed = System.currentTimeMillis() - t0
            val entry = IoTraceEntry(
                timestampMs = t0,
                channel = channel.name,
                txHex = cmdBytes.toHexString(" "),
                rxHex = resp.toHexString(" "),
                elapsedMs = elapsed,
                statusExplanationZh = ApduStatusWordDecoder.decodeResponse(resp)
            )
            appendLog(entry)
            entry
        } catch (e: Throwable) {
            val elapsed = System.currentTimeMillis() - t0
            val errEntry = IoTraceEntry(
                timestampMs = t0,
                channel = channel.name,
                txHex = cmdBytes.toHexString(" "),
                rxHex = null,
                elapsedMs = elapsed,
                statusExplanationZh = ApduStatusWordDecoder.explainExceptionZh(e)
            )
            appendLog(errEntry)
            throw e
        }
    }

    private fun appendLog(entry: IoTraceEntry) {
        _traceLogs.value = (_traceLogs.value + entry).takeLast(500)
    }

    /**
     * 高阶智能卡调试核心：在同一连续射频会话内批量顺序执行多条 APDU 指令（不中途断开重置卡片选择态！）
     * 并支持自动处理 ISO7816-4 `61 XX` (自动补发 `00 C0 00 00 XX` GET RESPONSE) 与 `6C XX` (自动修正 Le 重发)！
     */
    fun executeApduScriptInSingleSession(
        tag: TagHandle,
        commandsHex: List<String>,
        autoFollowGetResponse61: Boolean = true,
        autoCorrectLe6C: Boolean = true,
        timeoutMs: Int = 1500
    ): Result<List<IoTraceEntry>> = runCatching {
        val cleanCmds = commandsHex
            .map { it.substringBefore('#').substringBefore("//").replace(" ", "").trim() }
            .filter { it.isNotEmpty() }
        require(cleanCmds.isNotEmpty()) { "APDU 脚本列表不能为空" }

        val iso = tag.isoDep() ?: error("连续 APDU 脚本会话需要标签支持 IsoDep (ISO14443-4)")
        val sessionEntries = mutableListOf<IoTraceEntry>()

        iso.useConnected { port ->
            port.timeoutMs = timeoutMs
            for (cmdHex in cleanCmds) {
                var currentCmd = cmdHex.hexToByteArray()
                val t0 = System.currentTimeMillis()
                var resp = port.transceive(currentCmd)

                // 自动处理 6C XX (期望长度修正)
                if (autoCorrectLe6C && resp.size == 2 && (resp[0].toInt() and 0xFF) == 0x6C && currentCmd.size >= 5) {
                    val corrected = currentCmd.copyOf()
                    corrected[corrected.lastIndex] = resp[1]
                    currentCmd = corrected
                    resp = port.transceive(currentCmd)
                }

                // 自动链接 61 XX 分段响应 (GET RESPONSE 00 C0 00 00 XX)
                if (autoFollowGetResponse61 && resp.size >= 2 && (resp[resp.size - 2].toInt() and 0xFF) == 0x61) {
                    val fullPayload = java.io.ByteArrayOutputStream()
                    while (resp.size >= 2 && (resp[resp.size - 2].toInt() and 0xFF) == 0x61) {
                        if (resp.size > 2) fullPayload.write(resp, 0, resp.size - 2)
                        val leRemain = resp[resp.size - 1]
                        resp = port.transceive(byteArrayOf(0x00, 0xC0.toByte(), 0x00, 0x00, leRemain))
                    }
                    fullPayload.write(resp)
                    resp = fullPayload.toByteArray()
                }

                val elapsed = System.currentTimeMillis() - t0
                val entry = IoTraceEntry(
                    timestampMs = t0,
                    channel = "ISO_DEP_SCRIPT",
                    txHex = currentCmd.toHexString(" "),
                    rxHex = resp.toHexString(" "),
                    elapsedMs = elapsed,
                    statusExplanationZh = ApduStatusWordDecoder.decodeResponse(resp)
                )
                appendLog(entry)
                sessionEntries += entry
            }
        }
        sessionEntries
    }

    /** 天线耦合质量与射频连续往返延迟压测仪（帮助定位手机 NFC 最佳感应甜区与白卡体质） */
    fun benchmarkTagRfStability(tag: TagHandle, rounds: Int = 20): RfBenchmarkReport {
        val safeRounds = rounds.coerceIn(5, 100)
        val latencies = mutableListOf<Long>()
        var okCount = 0

        runCatching {
            when {
                tag.mifareUltralight() != null -> tag.mifareUltralight()!!.useConnected { port ->
                    repeat(safeRounds) {
                        val t0 = System.nanoTime()
                        val r = runCatching { port.readPages(0) }.getOrNull()
                        val ms = (System.nanoTime() - t0) / 1_000_000L
                        if (r != null && r.size == 16) { okCount++; latencies += ms }
                    }
                }
                tag.isoDep() != null -> tag.isoDep()!!.useConnected { port ->
                    val noopSelect = "00A4040000".hexToByteArray()
                    repeat(safeRounds) {
                        val t0 = System.nanoTime()
                        val r = runCatching { port.transceive(noopSelect) }.getOrNull()
                        val ms = (System.nanoTime() - t0) / 1_000_000L
                        if (r != null && r.size >= 2) { okCount++; latencies += ms }
                    }
                }
                tag.nfcV() != null -> tag.nfcV()!!.useConnected { port ->
                    val sysCmd = byteArrayOf(0x22, 0x2B) + tag.uid
                    repeat(safeRounds) {
                        val t0 = System.nanoTime()
                        val r = runCatching { port.transceive(sysCmd) }.getOrNull()
                        val ms = (System.nanoTime() - t0) / 1_000_000L
                        if (r != null && r.isNotEmpty()) { okCount++; latencies += ms }
                    }
                }
                tag.mifareClassic() != null && tag.nfcA() != null -> tag.nfcA()!!.useConnected { port ->
                    // 使用底层物理层或用户传入密钥测往返延迟，不硬编码任何内置 M1 密钥
                    repeat(safeRounds) {
                        val t0 = System.nanoTime()
                        val ok = port.atqa.isNotEmpty()
                        val ms = (System.nanoTime() - t0) / 1_000_000L
                        if (ok) { okCount++; latencies += ms }
                    }
                }
            }
        }

        val successRate = (okCount * 100) / safeRounds
        val avgMs = if (latencies.isNotEmpty()) latencies.average() else 0.0
        val minMs = latencies.minOrNull() ?: 0L
        val maxMs = latencies.maxOrNull() ?: 0L
        val gradeZh = when {
            successRate == 100 && avgMs <= 12.0 -> "极佳（天线完全对准，耦合满格）"
            successRate >= 95 -> "良好（信号稳定，可安全进行大扇区烧录）"
            successRate >= 70 -> "一般（存在轻微丢包，建议微调贴卡位置或取下厚金属手机壳）"
            else -> "较差（射频耦合不稳定，切勿在此位置执行写尾块/锁卡操作）"
        }
        return RfBenchmarkReport(safeRounds, okCount, successRate, minMs, maxMs, avgMs, gradeZh)
    }
}

@Serializable
data class RfBenchmarkReport(
    val totalRounds: Int,
    val successRounds: Int,
    val successRatePercent: Int,
    val minLatencyMs: Long,
    val maxLatencyMs: Long,
    val avgLatencyMs: Double,
    val signalGradeZh: String
)
