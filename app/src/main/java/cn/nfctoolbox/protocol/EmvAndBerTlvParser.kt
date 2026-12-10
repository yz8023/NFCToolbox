package cn.nfctoolbox.protocol

import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.TransitCardInfo
import cn.nfctoolbox.nfc.IsoDepPort
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

data class BerTlvNode(
    val tagHex: String,
    val isConstructed: Boolean,
    val valueBytes: ByteArray,
    val children: List<BerTlvNode> = emptyList()
) {
    val valueHex: String get() = valueBytes.toHexString()
    val valueAscii: String get() = String(valueBytes, StandardCharsets.UTF_8).trim { it <= ' ' }
}

/**
 * 标准 ISO/IEC 8825-1 BER-TLV 递归解析器 + EMV / PBOC / 银联 / Visa / Mastercard / JCB / Amex 非接金融卡只读解析引擎
 * 严格遵循金融隐私规范：自动对主账号 PAN 做脱敏掩码（如 6228 **** **** 1234），仅本地只读公开元数据，绝不触发扣款交易！
 */
object BerTlvParser {

    fun parse(data: ByteArray, offset: Int = 0, endExclusive: Int = data.size): List<BerTlvNode> {
        val nodes = mutableListOf<BerTlvNode>()
        var idx = offset
        while (idx < endExclusive) {
            val b0 = data[idx].toInt() and 0xFF
            if (b0 == 0x00 || b0 == 0xFF) { idx++; continue } // 跳过填充字节

            // 1. 解析 Tag (支持单字节与多字节 Tag 如 5F24, 9F38, 9F79)
            val tagStart = idx
            val constructed = (b0 and 0x20) != 0
            idx++
            if ((b0 and 0x1F) == 0x1F) {
                while (idx < endExclusive && (data[idx].toInt() and 0x80) != 0) idx++
                if (idx < endExclusive) idx++
            }
            if (idx >= endExclusive) break
            val tagHex = data.copyOfRange(tagStart, idx).toHexString()

            // 2. 解析 Length (支持短格式 <=127 与长格式 0x81/0x82)
            val lenByte = data[idx++].toInt() and 0xFF
            val valueLen = if ((lenByte and 0x80) == 0) {
                lenByte
            } else {
                val numOctets = lenByte and 0x7F
                if (numOctets == 0 || numOctets > 3 || idx + numOctets > endExclusive) break
                var l = 0
                repeat(numOctets) { l = (l shl 8) or (data[idx++].toInt() and 0xFF) }
                l
            }
            if (valueLen < 0 || idx + valueLen > endExclusive) break

            val valSlice = data.copyOfRange(idx, idx + valueLen)
            val children = if (constructed) runCatching { parse(valSlice) }.getOrDefault(emptyList()) else emptyList()
            nodes += BerTlvNode(tagHex, constructed, valSlice, children)
            idx += valueLen
        }
        return nodes
    }

    fun findFirst(nodes: List<BerTlvNode>, targetTagHex: String): BerTlvNode? {
        val upper = targetTagHex.uppercase()
        for (n in nodes) {
            if (n.tagHex == upper) return n
            findFirst(n.children, upper)?.let { return it }
        }
        return null
    }

    fun findAll(nodes: List<BerTlvNode>, targetTagHex: String): List<BerTlvNode> {
        val upper = targetTagHex.uppercase()
        val out = mutableListOf<BerTlvNode>()
        for (n in nodes) {
            if (n.tagHex == upper) out += n
            out += findAll(n.children, upper)
        }
        return out
    }
}

object EmvBankCardInspector {

    private val KNOWN_PAYMENT_AIDS = listOf(
        "A000000333010101" to "银联借记卡 (UnionPay Debit)",
        "A000000333010102" to "银联贷记卡/信用卡 (UnionPay Credit)",
        "A000000333010103" to "银联准贷记卡 (UnionPay Quasi-Credit)",
        "A0000000031010" to "Visa 信用卡/借记卡 (Visa PayWave)",
        "A0000000041010" to "万事达卡 (Mastercard PayPass)",
        "A0000000651010" to "JCB 国际信用卡 (JCB Contactless)",
        "A00000002501" to "美国运通卡 (American Express)",
        "A0000001523010" to "Discover / Diners Club"
    )

    /** 在已连接的 IsoDepPort 上只读探测 PPSE / EMV / PBOC 应用信息并脱敏展示 */
    fun readEmvOrPbocCard(port: IsoDepPort): TransitCardInfo? {
        // 1. 优先尝试 SELECT PPSE ("2PAY.SYS.DDF01") 枚举卡内所有支付 AID
        val ppseCmd = "00A404000E325041592E5359532E444446303100".hexToByteArray()
        val ppseResp = runCatching { port.transceive(ppseCmd) }.getOrNull()

        val candidateAids = mutableListOf<Pair<String, String>>()
        if (ppseResp != null && isSw9000(ppseResp)) {
            val tlvs = BerTlvParser.parse(ppseResp, 0, ppseResp.size - 2)
            val entries = BerTlvParser.findAll(tlvs, "61")
            for (entry in entries) {
                val aidHex = BerTlvParser.findFirst(entry.children, "4F")?.valueHex ?: continue
                val label = BerTlvParser.findFirst(entry.children, "50")?.valueAscii.orEmpty()
                val matchedBrand = KNOWN_PAYMENT_AIDS.firstOrNull { aidHex.startsWith(it.first) }?.second
                    ?: label.ifBlank { "EMV 金融支付卡 ($aidHex)" }
                candidateAids += aidHex to matchedBrand
            }
        }
        if (candidateAids.isEmpty()) {
            candidateAids += KNOWN_PAYMENT_AIDS
        }

        // 2. 依次尝试 SELECT 具体 AID 并读取公开记录
        for ((aidHex, defaultBrand) in candidateAids) {
            val aidBytes = aidHex.hexToByteArray()
            val selResp = runCatching {
                port.transceive(byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, aidBytes.size.toByte()) + aidBytes + byteArrayOf(0x00))
            }.getOrNull() ?: continue
            if (!isSw9000(selResp)) continue

            val fciTlvs = BerTlvParser.parse(selResp, 0, selResp.size - 2)
            val appLabel = BerTlvParser.findFirst(fciTlvs, "50")?.valueAscii
                ?: BerTlvParser.findFirst(fciTlvs, "9F12")?.valueAscii
            val pdolRaw = BerTlvParser.findFirst(fciTlvs, "9F38")?.valueBytes

            // 构造满足 PDOL 长度的零金额只读 GPO 指令 (80 A8 00 00 Lc 83 Len [PDOLData] 00)
            val gpoApdu = buildSafeReadOnlyGpoCommand(pdolRaw)
            val gpoResp = runCatching { port.transceive(gpoApdu) }.getOrNull()

            val allCollectedNodes = mutableListOf<BerTlvNode>()
            if (gpoResp != null && isSw9000(gpoResp)) {
                allCollectedNodes += BerTlvParser.parse(gpoResp, 0, gpoResp.size - 2)
            }

            // 读取常见公开记录 SFI 1..3, Record 1..4
            for (sfi in 1..3) {
                val p2 = ((sfi shl 3) or 0x04).toByte()
                for (rec in 1..4) {
                    val rResp = runCatching { port.transceive(byteArrayOf(0x00, 0xB2.toByte(), rec.toByte(), p2, 0x00)) }.getOrNull()
                    if (rResp != null && isSw9000(rResp) && rResp.size > 2) {
                        allCollectedNodes += BerTlvParser.parse(rResp, 0, rResp.size - 2)
                    }
                }
            }

            // 提取卡号 PAN（Tag 5A 或 Tag 57 二磁道等效数据 'D' 之前部分）并强制隐私脱敏
            val rawPan = BerTlvParser.findFirst(allCollectedNodes, "5A")?.valueHex?.trimEnd('F')
                ?: BerTlvParser.findFirst(allCollectedNodes, "57")?.valueHex?.substringBefore('D')?.substringBefore('F')
                ?: ""
            val maskedPan = maskPanForPrivacy(rawPan)

            // 提取有效期 Tag 5F24 (YYMMDD) 与启用日期 Tag 5F25 (YYMMDD)
            val expHex = BerTlvParser.findFirst(allCollectedNodes, "5F24")?.valueHex.orEmpty()
            val effHex = BerTlvParser.findFirst(allCollectedNodes, "5F25")?.valueHex.orEmpty()

            // 读取电子现金余额 9F79 与累计交易次数 ATC 9F36
            val ecBalResp = runCatching { port.transceive("80CA9F7900".hexToByteArray()) }.getOrNull()
            val ecCents = if (ecBalResp != null && isSw9000(ecBalResp) && ecBalResp.size >= 11) {
                ecBalResp.copyOfRange(ecBalResp.size - 8, ecBalResp.size - 2).toHexString().toIntOrNull() ?: 0
            } else 0

            val atcResp = runCatching { port.transceive("80CA9F3600".hexToByteArray()) }.getOrNull()
            val atcCount = if (atcResp != null && isSw9000(atcResp) && atcResp.size >= 7) {
                val v = atcResp.copyOfRange(atcResp.size - 4, atcResp.size - 2)
                ((v[0].toInt() and 0xFF) shl 8) or (v[1].toInt() and 0xFF)
            } else null

            val brandDisplay = if (!appLabel.isNullOrBlank() && !defaultBrand.contains(appLabel, true)) {
                "$defaultBrand ($appLabel)"
            } else defaultBrand
            val atcSuffix = atcCount?.let { " · 累计刷卡 $it 次" }.orEmpty()

            return TransitCardInfo(
                cardBrandZh = brandDisplay,
                cityNameZh = "非接金融 IC 卡$atcSuffix",
                cardNumber = maskedPan.ifBlank { "金融 IC 卡（卡号受发卡行安全隐藏）" },
                balanceCents = ecCents,
                balanceYuanFormatted = if (ecCents > 0) "电子现金 ¥%.2f".format(ecCents / 100.0) else "免密电子现金 ¥0.00（联机账户余额不存于芯片）",
                issueDate = formatShortYyMmDd(effHex),
                expiryDate = formatShortYyMmDd(expHex)
            )
        }
        return null
    }

    /** 根据卡片返回的 Tag 9F38 (PDOL) 动态填充安全只读零金额终端参数（如 9F66 TTQ、9F02 零金额、5F2A 人民币 0156） */
    fun buildSafeReadOnlyGpoCommand(pdolBytes: ByteArray?): ByteArray {
        if (pdolBytes == null || pdolBytes.isEmpty()) {
            return "80A8000002830000".hexToByteArray()
        }
        val pdolOut = ByteArrayOutputStream()
        var i = 0
        while (i < pdolBytes.size) {
            val b0 = pdolBytes[i].toInt() and 0xFF
            val tagStart = i
            i++
            if ((b0 and 0x1F) == 0x1F) {
                while (i < pdolBytes.size && (pdolBytes[i].toInt() and 0x80) != 0) i++
                if (i < pdolBytes.size) i++
            }
            if (i >= pdolBytes.size) break
            val tagHex = pdolBytes.copyOfRange(tagStart, i).toHexString()
            val len = pdolBytes[i++].toInt() and 0xFF

            val fieldValue = when (tagHex) {
                "9F66" -> "36000000".hexToByteArray() // TTQ: 支持 qPBOC/MSD/EMV Contactless 只读查询
                "5F2A", "9F1A" -> "0156".hexToByteArray() // 货币/国家代码：中国 0156
                "9A" -> "261205".hexToByteArray() // 日期 YYMMDD
                "9F37" -> "11223344".hexToByteArray() // 不可预测数 UN
                else -> ByteArray(len) // 9F02 交易金额全 0（确保 0 元只读不扣费）
            }
            val fitted = if (fieldValue.size == len) fieldValue else fieldValue.copyOf(len)
            pdolOut.write(fitted)
        }
        val pdolData = pdolOut.toByteArray()
        val tag83 = byteArrayOf(0x83.toByte(), pdolData.size.toByte()) + pdolData
        return byteArrayOf(0x80.toByte(), 0xA8.toByte(), 0x00, 0x00, tag83.size.toByte()) + tag83 + byteArrayOf(0x00)
    }

    /** 金融卡号强制脱敏：保留前 4 位 BIN 与末 4 位尾号，中间全部替换为星号 */
    fun maskPanForPrivacy(panDigits: String): String {
        val clean = panDigits.filter { it.isDigit() }
        if (clean.length < 10) return clean
        val prefix = clean.take(4)
        val suffix = clean.takeLast(4)
        val maskedMid = "*".repeat((clean.length - 8).coerceAtLeast(4))
        return "$prefix $maskedMid $suffix"
    }

    private fun formatShortYyMmDd(hex6: String): String =
        if (hex6.length >= 6 && hex6.take(6).all { it.isDigit() }) {
            "20${hex6.substring(0, 2)}-${hex6.substring(2, 4)}-${hex6.substring(4, 6)}"
        } else ""

    private fun isSw9000(resp: ByteArray): Boolean =
        resp.size >= 2 && (resp[resp.size - 2].toInt() and 0xFF) == 0x90 && (resp[resp.size - 1].toInt() and 0xFF) == 0x00
}
