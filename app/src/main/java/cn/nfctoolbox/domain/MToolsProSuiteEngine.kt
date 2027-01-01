package cn.nfctoolbox.domain

import cn.nfctoolbox.cardops.AccessBitsCodec
import cn.nfctoolbox.cardops.Gen4UltimateMagicEngine
import cn.nfctoolbox.cardops.MifareValueBlockCodec
import cn.nfctoolbox.core.AccessCardNumberCodec
import cn.nfctoolbox.core.Crc14443
import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.external.ChameleonAndPandaUnifiedDriver
import cn.nfctoolbox.external.ExternalRfReaderDriver
import cn.nfctoolbox.external.PixlJsAndAmiiboLinkDriver
import cn.nfctoolbox.model.MifareCardDump
import cn.nfctoolbox.model.TagInspectionReport
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.CRC32

// ============================================================================
// 1. MTools 专版「HEX 计算器 (HEX & Checksum / CRC / AccessBits / ValueBlock)」
// ============================================================================

@Serializable
data class HexCalculatorResult(
    val normalizedHex: String,
    val byteLength: Int,
    val xor1ByteHex: String,
    val sum8Hex: String,
    val sum16LittleEndianHex: String,
    val sum16BigEndianHex: String,
    val twosComplementLrcHex: String,
    val crc8StandardHex: String,
    val crc8NxpMadHex: String,
    val crc8MaximHex: String,
    val crc16Iso14443ALittleEndianHex: String,
    val crc16Iso14443BLittleEndianHex: String,
    val crc16CcittFalseBigEndianHex: String,
    val crc16ModbusLittleEndianHex: String,
    val crc16XmodemBigEndianHex: String,
    val crc32Hex: String,
    val reversedBytesHex: String,
    val asciiPrintable: String,
    val utf8Decoded: String,
    val binaryBitsGrouped: String,
    val uint32LittleEndian: Long? = null,
    val uint32BigEndian: Long? = null,
    val int32LittleEndian: Int? = null,
    val int32BigEndian: Int? = null,
    val decodedValueBlockSummaryZh: String? = null,
    val decodedAccessBitsSummaryZh: String? = null
)

object HexAndCrcCalculatorEngine {

    fun analyzeHex(inputHex: String): Result<HexCalculatorResult> = runCatching {
        val clean = HexUtils.cleanHex(inputHex)
        require(clean.isNotEmpty() && clean.length % 2 == 0 && HexUtils.isValidHex(clean)) {
            "请输入非空且偶数位的合法十六进制字符串（如 04A1B2C3 或 3000）"
        }
        val bytes = clean.hexToByteArray()

        val xorByte = bytes.fold(0) { acc, b -> acc xor (b.toInt() and 0xFF) } and 0xFF
        val sumAll = bytes.fold(0L) { acc, b -> acc + (b.toInt() and 0xFF) }
        val sum8 = (sumAll and 0xFF).toInt()
        val sum16 = (sumAll and 0xFFFF).toInt()
        val lrc = ((-sum8) and 0xFF)

        val crc8Std = computeCrc8(bytes, poly = 0x07, init = 0x00, refIn = false, refOut = false, xorOut = 0x00)
        // NXP MIFARE MAD (AN10787) 标准 CRC-8: poly=0x1D, init=0xC7
        val crc8Mad = computeCrc8(bytes, poly = 0x1D, init = 0xC7, refIn = false, refOut = false, xorOut = 0x00)
        val crc8Maxim = computeCrc8(bytes, poly = 0x31, init = 0x00, refIn = true, refOut = true, xorOut = 0x00)

        val crc14aBytes = Crc14443.computeCrcA(bytes) // 2B LE
        val crc14bBytes = Crc14443.computeCrcB(bytes) // 2B LE
        val crcCcitt = computeCrc16(bytes, poly = 0x1021, init = 0xFFFF, refIn = false, refOut = false, xorOut = 0x0000)
        val crcModbus = computeCrc16(bytes, poly = 0x8005, init = 0xFFFF, refIn = true, refOut = true, xorOut = 0x0000)
        val crcXmodem = computeCrc16(bytes, poly = 0x1021, init = 0x0000, refIn = false, refOut = false, xorOut = 0x0000)

        val crc32 = CRC32().apply { update(bytes) }.value

        val ascii = buildString(bytes.size) {
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                append(if (v in 32..126) v.toChar() else '.')
            }
        }
        val utf8 = runCatching { String(bytes, StandardCharsets.UTF_8) }.getOrDefault("")
        val bits = bytes.joinToString(" ") { b ->
            (b.toInt() and 0xFF).toString(2).padStart(8, '0')
        }

        val i32Le = if (bytes.size >= 4) ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int else null
        val i32Be = if (bytes.size >= 4) ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.BIG_ENDIAN).int else null
        val u32Le = i32Le?.let { it.toLong() and 0xFFFFFFFFL }
        val u32Be = i32Be?.let { it.toLong() and 0xFFFFFFFFL }

        val valueBlockNote = if (bytes.size == 16) {
            MifareValueBlockCodec.decodeValueBlock(bytes)?.let { vb ->
                "合法 M1 值块：数值=${vb.value}，备份块地址=0x%02X".format(vb.address.toInt() and 0xFF)
            }
        } else null

        val accessBitsNote = when (bytes.size) {
            3, 4 -> AccessBitsCodec.decodeAccessBits(bytes.copyOfRange(0, 3))?.joinToString(" | ") { "G${it.groupIndex}:${it.descriptionZh}" }
            16 -> AccessBitsCodec.decodeAccessBits(bytes.copyOfRange(6, 9))?.joinToString(" | ") { "G${it.groupIndex}:${it.descriptionZh}" }?.let { "按尾块[6..8]解析：$it" }
            else -> null
        }

        HexCalculatorResult(
            normalizedHex = clean,
            byteLength = bytes.size,
            xor1ByteHex = "%02X".format(xorByte),
            sum8Hex = "%02X".format(sum8),
            sum16LittleEndianHex = "%02X%02X".format(sum16 and 0xFF, (sum16 ushr 8) and 0xFF),
            sum16BigEndianHex = "%04X".format(sum16),
            twosComplementLrcHex = "%02X".format(lrc),
            crc8StandardHex = "%02X".format(crc8Std),
            crc8NxpMadHex = "%02X".format(crc8Mad),
            crc8MaximHex = "%02X".format(crc8Maxim),
            crc16Iso14443ALittleEndianHex = crc14aBytes.toHexString(),
            crc16Iso14443BLittleEndianHex = crc14bBytes.toHexString(),
            crc16CcittFalseBigEndianHex = "%04X".format(crcCcitt),
            crc16ModbusLittleEndianHex = "%02X%02X".format(crcModbus and 0xFF, (crcModbus ushr 8) and 0xFF),
            crc16XmodemBigEndianHex = "%04X".format(crcXmodem),
            crc32Hex = "%08X".format(crc32),
            reversedBytesHex = bytes.reversedArray().toHexString(),
            asciiPrintable = ascii,
            utf8Decoded = utf8,
            binaryBitsGrouped = bits,
            uint32LittleEndian = u32Le,
            uint32BigEndian = u32Be,
            int32LittleEndian = i32Le,
            int32BigEndian = i32Be,
            decodedValueBlockSummaryZh = valueBlockNote,
            decodedAccessBitsSummaryZh = accessBitsNote
        )
    }

    fun decimalToHex(value: Long, byteWidth: Int = 4, littleEndian: Boolean = true): String {
        require(byteWidth in setOf(1, 2, 4, 8)) { "字节宽度仅支持 1 / 2 / 4 / 8" }
        val bb = ByteBuffer.allocate(8).order(if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
        bb.putLong(value)
        val full = bb.array()
        val slice = if (littleEndian) full.copyOfRange(0, byteWidth) else full.copyOfRange(8 - byteWidth, 8)
        return slice.toHexString()
    }

    fun utf8ToHex(text: String): String = text.toByteArray(StandardCharsets.UTF_8).toHexString()

    fun buildM1ValueBlockHex(value: Int, addressByte: Int = 0x01): String =
        MifareValueBlockCodec.encodeValueBlock(value, (addressByte and 0xFF).toByte()).toHexString()

    private fun reflectBits(v: Int, width: Int): Int {
        var res = 0
        for (i in 0 until width) {
            if (((v ushr i) and 1) != 0) {
                res = res or (1 shl (width - 1 - i))
            }
        }
        return res
    }

    private fun computeCrc8(data: ByteArray, poly: Int, init: Int, refIn: Boolean, refOut: Boolean, xorOut: Int): Int {
        var crc = init and 0xFF
        for (raw in data) {
            val b = if (refIn) reflectBits(raw.toInt() and 0xFF, 8) else (raw.toInt() and 0xFF)
            crc = crc xor b
            repeat(8) {
                crc = if ((crc and 0x80) != 0) ((crc shl 1) xor poly) and 0xFF else (crc shl 1) and 0xFF
            }
        }
        if (refOut) crc = reflectBits(crc, 8)
        return (crc xor xorOut) and 0xFF
    }

    private fun computeCrc16(data: ByteArray, poly: Int, init: Int, refIn: Boolean, refOut: Boolean, xorOut: Int): Int {
        var crc = init and 0xFFFF
        for (raw in data) {
            val b = if (refIn) reflectBits(raw.toInt() and 0xFF, 8) else (raw.toInt() and 0xFF)
            crc = crc xor (b shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor poly) and 0xFFFF else (crc shl 1) and 0xFFFF
            }
        }
        if (refOut) crc = reflectBits(crc, 16)
        return (crc xor xorOut) and 0xFFFF
    }
}

// ============================================================================
// 2. MTools「数据高亮 (Dump Semantic Syntax Highlighter)」
// ============================================================================

@Serializable
enum class DumpByteRole(val labelZh: String, val colorTag: String) {
    UID_BYTES("卡号 UID", "#7C4DFF"),
    BCC_VALID("BCC 异或校验正确", "#00BFA5"),
    BCC_INVALID_ERROR("BCC 异或校验错误（刷卡将死锁！）", "#FF1744"),
    SAK_BYTE("SAK 选卡类型", "#2979FF"),
    ATQA_BYTES("ATQA 防冲突应答", "#00B0FF"),
    FACTORY_MANUFACTURER("厂商信息 Factory Info", "#78909C"),
    KEY_A("扇区密钥 Key A (6B)", "#FF9100"),
    ACCESS_BITS_VALID("控制位 Access Bits (3B)", "#00E676"),
    ACCESS_BITS_CORRUPTED("控制位格式损坏（扇区锁死风险！）", "#FF1744"),
    GPB_USER_BYTE("通用字节 GPB (1B)", "#AEEA00"),
    KEY_B("扇区密钥 Key B (6B)", "#FF3D00"),
    M1_VALUE_BLOCK("M1 电子钱包值块 (Value / ~Value / Addr)", "#E040FB"),
    MAD_DIRECTORY("MAD 扇区应用目录 (CRC8 + AID)", "#18FFFF"),
    NDEF_TLV("NDEF TLV 数据负载", "#40C4FF"),
    NTAG_LOCK_BYTES("NTAG 锁定位 Lock Bytes", "#FF5252"),
    NTAG_CC_BYTES("NTAG 能力容器 CC (E1 10 ...)", "#26A69A"),
    NTAG_CONFIG_AUTH("NTAG 配置区 (MIRROR / AUTH0 / ACCESS)", "#FFB300"),
    NTAG_PWD_PACK("NTAG 密码保护 (PWD + PACK)", "#FF6E40"),
    EMPTY_ZERO("全零空闲块", "#9E9E9E"),
    USER_DATA("业务扇区数据", "#ECEFF1")
}

@Serializable
data class HighlightedByteSpan(
    val startByte: Int,
    val endByteExclusive: Int,
    val hexText: String,
    val role: DumpByteRole,
    val tooltipZh: String,
    val hasDiffAgainstBaseline: Boolean = false
)

object DumpByteSyntaxHighlighter {

    /**
     * 对 MIFARE Classic 任意 16 字节块进行语义切分染色标注（含 BCC 正误校验、Access Bits 合法性校验、值块识别、双转储差异标记）
     */
    fun highlightMifareBlock(
        sectorIndex: Int,
        blockIndexInSector: Int,
        blocksInSector: Int = 4,
        blockHex32: String,
        uidLengthBytes: Int = 4,
        baselineBlockHex32: String? = null
    ): List<HighlightedByteSpan> {
        val clean = HexUtils.cleanHex(blockHex32)
        if (clean.length != 32 || !HexUtils.isValidHex(clean)) return emptyList()
        val bytes = clean.hexToByteArray()
        val baseBytes = baselineBlockHex32?.let { HexUtils.cleanHex(it) }
            ?.takeIf { it.length == 32 && HexUtils.isValidHex(it) }
            ?.hexToByteArray()

        fun sliceDiff(start: Int, endExcl: Int): Boolean {
            if (baseBytes == null) return false
            for (i in start until endExcl) {
                if (bytes[i] != baseBytes[i]) return true
            }
            return false
        }

        // 1. 0 扇区 0 块（厂商块：UID + BCC + SAK + ATQA + Factory Info）
        if (sectorIndex == 0 && blockIndexInSector == 0) {
            return when (uidLengthBytes) {
                7 -> listOf(
                    HighlightedByteSpan(0, 7, clean.substring(0, 14), DumpByteRole.UID_BYTES, "7 字节双级 UID", sliceDiff(0, 7)),
                    HighlightedByteSpan(7, 8, clean.substring(14, 16), DumpByteRole.SAK_BYTE, "SAK=0x${clean.substring(14, 16)}", sliceDiff(7, 8)),
                    HighlightedByteSpan(8, 10, clean.substring(16, 20), DumpByteRole.ATQA_BYTES, "ATQA=${clean.substring(16, 20)}", sliceDiff(8, 10)),
                    HighlightedByteSpan(10, 16, clean.substring(20, 32), DumpByteRole.FACTORY_MANUFACTURER, "厂商出厂数据 (6B)", sliceDiff(10, 16))
                )
                else -> {
                    val expectedBcc = HexUtils.computeBcc(bytes.copyOfRange(0, 4))
                    val bccOk = bytes[4] == expectedBcc
                    listOf(
                        HighlightedByteSpan(0, 4, clean.substring(0, 8), DumpByteRole.UID_BYTES, "4 字节 UID", sliceDiff(0, 4)),
                        HighlightedByteSpan(
                            4, 5, clean.substring(8, 10),
                            if (bccOk) DumpByteRole.BCC_VALID else DumpByteRole.BCC_INVALID_ERROR,
                            if (bccOk) "BCC 校验通过 (0x%02X)".format(expectedBcc.toInt() and 0xFF)
                            else "BCC 错误！当前=0x%02X，应为=0x%02X".format(bytes[4].toInt() and 0xFF, expectedBcc.toInt() and 0xFF),
                            sliceDiff(4, 5)
                        ),
                        HighlightedByteSpan(5, 6, clean.substring(10, 12), DumpByteRole.SAK_BYTE, "SAK=0x${clean.substring(10, 12)}", sliceDiff(5, 6)),
                        HighlightedByteSpan(6, 8, clean.substring(12, 16), DumpByteRole.ATQA_BYTES, "ATQA=${clean.substring(12, 16)}", sliceDiff(6, 8)),
                        HighlightedByteSpan(8, 16, clean.substring(16, 32), DumpByteRole.FACTORY_MANUFACTURER, "Factory Info 厂商信息 (8B)", sliceDiff(8, 16))
                    )
                }
            }
        }

        // 2. 各扇区尾块 (Sector Trailer: KeyA 6B + AccessBits 3B + GPB 1B + KeyB 6B)
        if (blockIndexInSector == blocksInSector - 1) {
            val ab = AccessBitsCodec.decodeAccessBits(bytes.copyOfRange(6, 9))
            return listOf(
                HighlightedByteSpan(0, 6, clean.substring(0, 12), DumpByteRole.KEY_A, "Key A (扇区 $sectorIndex)", sliceDiff(0, 6)),
                HighlightedByteSpan(
                    6, 9, clean.substring(12, 18),
                    if (ab != null) DumpByteRole.ACCESS_BITS_VALID else DumpByteRole.ACCESS_BITS_CORRUPTED,
                    ab?.joinToString("；") { "组${it.groupIndex}:${it.descriptionZh}" }
                        ?: "非标准/已损坏的存取控制位（切勿原样写入真卡，否则扇区永久锁死！）",
                    sliceDiff(6, 9)
                ),
                HighlightedByteSpan(9, 10, clean.substring(18, 20), DumpByteRole.GPB_USER_BYTE, "GPB 通用/MAD 版本字节 (0x${clean.substring(18, 20)})", sliceDiff(9, 10)),
                HighlightedByteSpan(10, 16, clean.substring(20, 32), DumpByteRole.KEY_B, "Key B (扇区 $sectorIndex)", sliceDiff(10, 16))
            )
        }

        // 3. 检测标准 M1 电子钱包值块 (Value Block)
        MifareValueBlockCodec.decodeValueBlock(bytes)?.let { vb ->
            return listOf(
                HighlightedByteSpan(
                    0, 16, clean, DumpByteRole.M1_VALUE_BLOCK,
                    "M1 值块：数值=${vb.value} | 地址=0x%02X".format(vb.address.toInt() and 0xFF),
                    sliceDiff(0, 16)
                )
            )
        }

        // 4. 0 扇区块 1 / 块 2 MAD 目录识别 (含 NFC Forum AID `03 E1`)
        if (sectorIndex == 0 && (blockIndexInSector == 1 || blockIndexInSector == 2) && "03E1" in clean) {
            return listOf(
                HighlightedByteSpan(0, 16, clean, DumpByteRole.MAD_DIRECTORY, "MAD1 应用目录（含 NFC Forum NDEF 扇区指针 03E1）", sliceDiff(0, 16))
            )
        }

        // 5. 全零块 vs NDEF TLV vs 普通业务数据块
        if (bytes.all { it == 0.toByte() }) {
            return listOf(HighlightedByteSpan(0, 16, clean, DumpByteRole.EMPTY_ZERO, "全零空闲数据块", sliceDiff(0, 16)))
        }
        if ((bytes[0] == 0x03.toByte() || (bytes[0] == 0x00.toByte() && bytes.any { it == 0x03.toByte() })) && sectorIndex >= 1) {
            return listOf(HighlightedByteSpan(0, 16, clean, DumpByteRole.NDEF_TLV, "NDEF TLV 数据块", sliceDiff(0, 16)))
        }
        return listOf(HighlightedByteSpan(0, 16, clean, DumpByteRole.USER_DATA, "扇区 $sectorIndex 块 $blockIndexInSector 数据", sliceDiff(0, 16)))
    }

    /** 对 Ultralight / NTAG21x 4 字节页进行字节级语义染色标注 */
    fun highlightUltralightPage(pageIndex: Int, totalPages: Int, pageHex8: String): List<HighlightedByteSpan> {
        val clean = HexUtils.cleanHex(pageHex8)
        if (clean.length != 8 || !HexUtils.isValidHex(clean)) return emptyList()
        val bytes = clean.hexToByteArray()
        return when {
            pageIndex == 0 -> {
                val expectedBcc0 = (0x88 xor (bytes[0].toInt() and 0xFF) xor (bytes[1].toInt() and 0xFF) xor (bytes[2].toInt() and 0xFF)).toByte()
                val ok = bytes[3] == expectedBcc0
                listOf(
                    HighlightedByteSpan(0, 3, clean.substring(0, 6), DumpByteRole.UID_BYTES, "7B UID 前 3 字节 (SN0..SN2)"),
                    HighlightedByteSpan(
                        3, 4, clean.substring(6, 8),
                        if (ok) DumpByteRole.BCC_VALID else DumpByteRole.BCC_INVALID_ERROR,
                        if (ok) "BCC0 校验正确" else "BCC0 校验错误！应为 0x%02X".format(expectedBcc0.toInt() and 0xFF)
                    )
                )
            }
            pageIndex == 1 -> listOf(
                HighlightedByteSpan(0, 4, clean, DumpByteRole.UID_BYTES, "7B UID 后 4 字节 (SN3..SN6)")
            )
            pageIndex == 2 -> listOf(
                HighlightedByteSpan(0, 1, clean.substring(0, 2), DumpByteRole.BCC_VALID, "BCC1 (SN3^SN4^SN5^SN6)"),
                HighlightedByteSpan(1, 2, clean.substring(2, 4), DumpByteRole.FACTORY_MANUFACTURER, "Internal 出厂内部字节"),
                HighlightedByteSpan(2, 4, clean.substring(4, 8), DumpByteRole.NTAG_LOCK_BYTES, "Static Lock 静态只读锁定位")
            )
            pageIndex == 3 -> listOf(
                HighlightedByteSpan(0, 4, clean, DumpByteRole.NTAG_CC_BYTES, "CC 能力容器（E1=NDEF Magic, 容量=${(bytes[2].toInt() and 0xFF) * 8}B）")
            )
            totalPages >= 20 && pageIndex == totalPages - 5 -> listOf(
                HighlightedByteSpan(0, 4, clean, DumpByteRole.NTAG_LOCK_BYTES, "Dynamic Lock 动态锁定位")
            )
            totalPages >= 20 && (pageIndex == totalPages - 4 || pageIndex == totalPages - 3) -> listOf(
                HighlightedByteSpan(0, 4, clean, DumpByteRole.NTAG_CONFIG_AUTH, "NTAG CFG 配置页 (MIRROR / AUTH0 / ACCESS)")
            )
            totalPages >= 20 && (pageIndex == totalPages - 2 || pageIndex == totalPages - 1) -> listOf(
                HighlightedByteSpan(0, 4, clean, DumpByteRole.NTAG_PWD_PACK, "NTAG 密码鉴权区 (PWD / PACK)")
            )
            bytes.all { it == 0.toByte() } -> listOf(
                HighlightedByteSpan(0, 4, clean, DumpByteRole.EMPTY_ZERO, "Page $pageIndex 空闲页")
            )
            else -> listOf(
                HighlightedByteSpan(0, 4, clean, DumpByteRole.NDEF_TLV, "Page $pageIndex 用户数据 / NDEF 负载")
            )
        }
    }
}

// ============================================================================
// 3. MTools「终端 CLI & GUI 双向引擎」+「指令片段 (Command Snippets)」
// ============================================================================

@Serializable
data class TerminalLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val commandInput: String,
    val txHex: String = "",
    val rxHex: String = "",
    val success: Boolean = true,
    val elapsedMs: Long = 0L,
    val messageZh: String = ""
)

@Serializable
data class CommandSnippet(
    val snippetId: String = UUID.randomUUID().toString(),
    val title: String,
    val groupName: String = "常用片段",
    /** 支持 CLI 语法，并支持 `${UID}`、`${KEY}`、`${PWD}`、`${BLOCK}` 变量占位符实时替换 */
    val cliCommandTemplate: String,
    val descriptionZh: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

object CliTerminalAndSnippetEngine {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    /** 将带占位符的指令片段渲染为可执行 CLI 命令（如 `${UID}`、`${PWD}`、`${KEY}`、`${BLOCK}`） */
    fun renderSnippetTemplate(template: String, variables: Map<String, String>): String {
        var resolved = template.trim()
        for ((k, v) in variables) {
            resolved = resolved.replace("\${$k}", v.trim(), ignoreCase = true)
        }
        return resolved
    }

    fun exportSnippetsJson(snippets: List<CommandSnippet>): String = json.encodeToString(snippets)

    fun importSnippetsJson(rawJson: String): Result<List<CommandSnippet>> = runCatching {
        json.decodeFromString<List<CommandSnippet>>(rawJson)
    }

    /**
     * 执行单条交互式终端 CLI 指令（同时兼容本机 `TagHandle` 与外接 532/122/654/变色龙/GP3/Pixl.js `ExternalRfReaderDriver`）：
     * 支持语法：
     * - `help`
     * - `hf 14a raw [-s] [-c] <HEX>`
     * - `apdu <HEX>`
     * - `hf mf rdbl <block> <A|B> <key12Hex>`
     * - `hf mf wrbl <block> <A|B> <key12Hex> <data32Hex>`
     * - `hf mfu rdbl <page>` / `hf mfu wrbl <page> <data8Hex>`
     * - `gen4 info <pwd8Hex>` / `gen4 rdbl <pwd8Hex> <block>` / `gen4 wrbl <pwd8Hex> <block> <data32Hex>`
     * - `cu cmd <cmdCodeInt> [payloadHex]`
     * - `pixl ver` / `pixl disks` / `pixl ls [path]` / `pixl dfu`
     * - `raw <wireHex>` (直通当前外接设备物理串口/BLE 字节流)
     */
    fun executeCliCommand(
        rawCommandLine: String,
        activeTag: TagHandle? = null,
        externalDriver: ExternalRfReaderDriver? = null
    ): TerminalLogEntry {
        val t0 = System.currentTimeMillis()
        val line = rawCommandLine.trim()
        if (line.isEmpty()) {
            return TerminalLogEntry(commandInput = "", success = false, messageZh = "空指令")
        }
        val tokens = line.split(Regex("\\s+"))
        val head = tokens[0].lowercase()

        return runCatching {
            when {
                head == "help" || head == "?" -> {
                    TerminalLogEntry(
                        commandInput = line,
                        success = true,
                        elapsedMs = System.currentTimeMillis() - t0,
                        messageZh = buildString {
                            appendLine("可用终端指令集 (CLI & GUI 同步)：")
                            appendLine("  hf 14a raw [-s] [-c] <HEX>              发送底层 ISO14443-A 帧")
                            appendLine("  apdu <HEX>                              发送 ISO-DEP (14443-4) APDU")
                            appendLine("  hf mf rdbl <blk> <A|B> <key12Hex>       认证并读取 M1 16B 块")
                            appendLine("  hf mf wrbl <blk> <A|B> <key12Hex> <32H> 认证并写入 M1 16B 块")
                            appendLine("  hf mfu rdbl <page>                      读取 Ultralight/NTAG 4 页(16B)")
                            appendLine("  hf mfu wrbl <page> <data8Hex>           写入 Ultralight/NTAG 单页(4B)")
                            appendLine("  gen4 info <pwd8Hex>                     读取 Gen4 Ultimate Magic Card 配置")
                            appendLine("  gen4 rdbl <pwd8Hex> <blk>               Gen4 后门免密读块")
                            appendLine("  gen4 wrbl <pwd8Hex> <blk> <data32Hex>   Gen4 后门免密写块")
                            appendLine("  cu cmd <cmdCode> [payloadHex]           直发 ChameleonUltra / GP3 帧")
                            appendLine("  pixl ver | pixl disks | pixl ls [dir]   管理 Pixl.js 蓝牙 VFS 存储")
                            append("  raw <wireHex>                           外设底层串口/BLE 原始字节透传")
                        }
                    )
                }

                tokens.size >= 4 && tokens[0].equals("hf", true) && tokens[1].equals("14a", true) && tokens[2].equals("raw", true) -> {
                    val flags = tokens.drop(3).filter { it.startsWith("-") }.map { it.lowercase() }.toSet()
                    val appendCrc = "-c" in flags || "--crc" in flags
                    val hexPayload = HexUtils.cleanHex(tokens.drop(3).filterNot { it.startsWith("-") }.joinToString(""))
                    require(hexPayload.isNotEmpty() && hexPayload.length % 2 == 0 && HexUtils.isValidHex(hexPayload)) {
                        "hf 14a raw 缺少合法偶数位 HEX 负载"
                    }
                    val payloadBytes = hexPayload.hexToByteArray()
                    val rx = when {
                        activeTag != null -> {
                            val nfcA = activeTag.nfcA() ?: error("当前标签不支持 NfcA")
                            // Android NfcA.transceive 会由射频芯片自动补 CRC_A，因此无需软件重复附加
                            nfcA.useConnected { it.transceive(payloadBytes) }
                        }
                        externalDriver != null -> {
                            if ("-s" in flags) runCatching { externalDriver.scanHf14aTag() }
                            externalDriver.transceiveRaw14a(payloadBytes, appendCrc = appendCrc)
                        }
                        else -> error("请先将卡片贴近手机 NFC 感应区，或连接外接读卡器")
                    }
                    TerminalLogEntry(
                        commandInput = line,
                        txHex = hexPayload,
                        rxHex = rx.toHexString(),
                        success = true,
                        elapsedMs = System.currentTimeMillis() - t0,
                        messageZh = "14A 响应 (${rx.size}B): ${rx.toHexString()}"
                    )
                }

                head == "apdu" && tokens.size >= 2 -> {
                    val apduHex = HexUtils.cleanHex(tokens.drop(1).joinToString(""))
                    require(apduHex.length >= 8 && apduHex.length % 2 == 0 && HexUtils.isValidHex(apduHex)) {
                        "APDU 至少需 4 字节偶数位 HEX（如 00A4040000）"
                    }
                    val apduBytes = apduHex.hexToByteArray()
                    val rx = when {
                        activeTag != null -> {
                            val iso = activeTag.isoDep() ?: error("当前卡片不支持 IsoDep (ISO14443-4)")
                            iso.useConnected { it.transceive(apduBytes) }
                        }
                        externalDriver != null -> externalDriver.transceiveIsoDepApdu(apduBytes)
                        else -> error("未检测到贴卡或已连接外设")
                    }
                    val sw = if (rx.size >= 2) "%02X%02X".format(rx[rx.size - 2].toInt() and 0xFF, rx[rx.size - 1].toInt() and 0xFF) else ""
                    TerminalLogEntry(
                        commandInput = line,
                        txHex = apduHex,
                        rxHex = rx.toHexString(),
                        success = sw == "9000" || sw.startsWith("61") || rx.isNotEmpty(),
                        elapsedMs = System.currentTimeMillis() - t0,
                        messageZh = "APDU 响应 (${rx.size}B, SW=$sw): ${rx.toHexString()}"
                    )
                }

                tokens.size >= 6 && tokens[0].equals("hf", true) && tokens[1].equals("mf", true) &&
                    (tokens[2].equals("rdbl", true) || tokens[2].equals("wrbl", true)) -> {
                    val isWrite = tokens[2].equals("wrbl", true)
                    val blk = tokens[3].toIntOrNull() ?: error("非法块号：${tokens[3]}")
                    val useKeyB = tokens[4].equals("B", true)
                    val keyHex = HexUtils.cleanHex(tokens[5])
                    require(keyHex.length == 12 && HexUtils.isValidHex(keyHex)) { "M1 密钥必须为 12 位 HEX (6 字节)" }
                    val keyBytes = keyHex.hexToByteArray()
                    val writeData = if (isWrite) {
                        val dh = HexUtils.cleanHex(tokens.getOrNull(6).orEmpty())
                        require(dh.length == 32 && HexUtils.isValidHex(dh)) { "M1 写块数据必须为 32 位 HEX (16 字节)" }
                        dh.hexToByteArray()
                    } else null

                    val rxBytes = when {
                        activeTag != null -> {
                            val mc = activeTag.mifareClassic() ?: error("当前通道不支持 MIFARE Classic")
                            mc.useConnected { port ->
                                val sector = if (blk < 128) blk / 4 else 32 + (blk - 128) / 16
                                val ok = if (useKeyB) port.authenticateSectorWithKeyB(sector, keyBytes)
                                else port.authenticateSectorWithKeyA(sector, keyBytes)
                                require(ok) { "扇区 $sector Key${if (useKeyB) "B" else "A"} 认证失败" }
                                if (writeData != null) {
                                    port.writeBlock(blk, writeData)
                                    writeData
                                } else {
                                    port.readBlock(blk)
                                }
                            }
                        }
                        externalDriver != null -> {
                            val target = externalDriver.scanHf14aTag() ?: error("外设未感应到卡片")
                            val ok = externalDriver.mifareAuthenticate(blk, keyBytes, useKeyB, target.uid)
                            require(ok) { "块 $blk 认证失败" }
                            if (writeData != null) {
                                externalDriver.mifareWriteBlock(blk, writeData)
                                writeData
                            } else {
                                externalDriver.mifareReadBlock(blk)
                            }
                        }
                        else -> error("请贴卡或连接外接读卡器")
                    }
                    TerminalLogEntry(
                        commandInput = line,
                        txHex = writeData?.toHexString().orEmpty(),
                        rxHex = rxBytes.toHexString(),
                        success = true,
                        elapsedMs = System.currentTimeMillis() - t0,
                        messageZh = if (isWrite) "块 $blk 写入成功：${rxBytes.toHexString()}" else "块 $blk 读取成功：${rxBytes.toHexString()}"
                    )
                }

                tokens.size >= 4 && tokens[0].equals("hf", true) && tokens[1].equals("mfu", true) -> {
                    val sub = tokens[2].lowercase()
                    val page = tokens[3].toIntOrNull() ?: error("非法页号：${tokens[3]}")
                    val rxHex = if (sub == "rdbl") {
                        val bytes = when {
                            activeTag != null -> {
                                val ul = activeTag.mifareUltralight()
                                if (ul != null) ul.useConnected { it.readPages(page) }
                                else activeTag.nfcA()?.useConnected { it.transceive(byteArrayOf(0x30, page.toByte())) }
                                    ?: error("不支持 Ultralight 读页")
                            }
                            externalDriver != null -> externalDriver.ultralightReadFourPages(page)
                            else -> error("请贴卡或连接外接读卡器")
                        }
                        bytes.toHexString()
                    } else if (sub == "wrbl") {
                        val dHex = HexUtils.cleanHex(tokens.getOrNull(4).orEmpty())
                        require(dHex.length == 8 && HexUtils.isValidHex(dHex)) { "Ultralight 单页写入需 8 位 HEX (4 字节)" }
                        val dBytes = dHex.hexToByteArray()
                        when {
                            activeTag != null -> {
                                val ul = activeTag.mifareUltralight()
                                if (ul != null) ul.useConnected { it.writePage(page, dBytes) }
                                else activeTag.nfcA()?.useConnected { it.transceive(byteArrayOf(0xA2.toByte(), page.toByte()) + dBytes) }
                                    ?: error("不支持 Ultralight 写页")
                            }
                            externalDriver != null -> externalDriver.ultralightWritePage(page, dBytes)
                            else -> error("请贴卡或连接外接读卡器")
                        }
                        dHex
                    } else error("未知 mfu 子命令：$sub")
                    TerminalLogEntry(
                        commandInput = line,
                        rxHex = rxHex,
                        success = true,
                        elapsedMs = System.currentTimeMillis() - t0,
                        messageZh = "MFU 页 $page 操作完成：$rxHex"
                    )
                }

                head == "gen4" && tokens.size >= 3 -> {
                    val tag = activeTag ?: error("请先贴近 Gen4 卡片或通过外接读卡器寻卡")
                    val sub = tokens[1].lowercase()
                    val pwd = tokens[2]
                    when (sub) {
                        "info" -> {
                            val info = Gen4UltimateMagicEngine.readGen4Config(tag, pwd).getOrThrow()
                            TerminalLogEntry(
                                commandInput = line,
                                rxHex = info.rawConfigHex,
                                success = true,
                                elapsedMs = System.currentTimeMillis() - t0,
                                messageZh = info.summaryZh
                            )
                        }
                        "rdbl" -> {
                            val blk = tokens.getOrNull(3)?.toIntOrNull() ?: error("缺少块号")
                            val b16 = Gen4UltimateMagicEngine.backdoorReadBlock(tag, pwd, blk).getOrThrow()
                            TerminalLogEntry(
                                commandInput = line,
                                rxHex = b16.toHexString(),
                                success = true,
                                elapsedMs = System.currentTimeMillis() - t0,
                                messageZh = "Gen4 后门读块 $blk: ${b16.toHexString()}"
                            )
                        }
                        "wrbl" -> {
                            val blk = tokens.getOrNull(3)?.toIntOrNull() ?: error("缺少块号")
                            val dh = HexUtils.cleanHex(tokens.getOrNull(4).orEmpty())
                            require(dh.length == 32 && HexUtils.isValidHex(dh)) { "Gen4 写块需 32 位 HEX (16B)" }
                            Gen4UltimateMagicEngine.backdoorWriteBlock(tag, pwd, blk, dh.hexToByteArray()).getOrThrow()
                            TerminalLogEntry(
                                commandInput = line,
                                txHex = dh,
                                success = true,
                                elapsedMs = System.currentTimeMillis() - t0,
                                messageZh = "Gen4 后门写块 $blk 成功"
                            )
                        }
                        else -> error("未知 gen4 子命令：$sub")
                    }
                }

                head == "cu" && tokens.size >= 3 && tokens[1].equals("cmd", true) -> {
                    val drv = externalDriver ?: error("尚未连接 ChameleonUltra / GP3 外设")
                    val cmdInt = tokens[2].toIntOrNull() ?: error("非法命令号：${tokens[2]}")
                    val payload = tokens.drop(3).joinToString("").let { HexUtils.cleanHex(it) }.let {
                        if (it.isEmpty()) ByteArray(0) else it.hexToByteArray()
                    }
                    val rx = drv.executeRawCustomCommand(cmdInt, payload)
                    TerminalLogEntry(
                        commandInput = line,
                        txHex = payload.toHexString(),
                        rxHex = rx.toHexString(),
                        success = true,
                        elapsedMs = System.currentTimeMillis() - t0,
                        messageZh = "CU CMD #$cmdInt 响应 (${rx.size}B): ${rx.toHexString()}"
                    )
                }

                head == "pixl" && tokens.size >= 2 -> {
                    val pixl = externalDriver as? PixlJsAndAmiiboLinkDriver
                        ?: error("当前未连接 Pixl.js / Allmiibo 蓝牙设备")
                    when (tokens[1].lowercase()) {
                        "ver", "info" -> {
                            val v = pixl.getPixlVersion().getOrThrow()
                            TerminalLogEntry(commandInput = line, success = true, elapsedMs = System.currentTimeMillis() - t0, messageZh = "Pixl.js 版本=${v.firmwareVersion} ${v.bleAddress}".trim())
                        }
                        "disks" -> {
                            val ds = pixl.listPixlDrives().getOrThrow()
                            val msg = ds.joinToString("\n") { "${it.label}:/ (${it.name}) 已用=${it.usedBytes}B / 总计=${it.totalBytes}B" }
                            TerminalLogEntry(commandInput = line, success = true, elapsedMs = System.currentTimeMillis() - t0, messageZh = msg.ifEmpty { "无可用磁盘" })
                        }
                        "ls" -> {
                            val dir = tokens.getOrNull(2) ?: "E:/"
                            val files = pixl.listPixlFolder(dir).getOrThrow()
                            val msg = files.joinToString("\n") {
                                "${if (it.isDirectory) "[DIR]" else "[BIN]"} ${it.name} (${it.sizeBytes}B) ${it.meta.notes}".trim()
                            }
                            TerminalLogEntry(commandInput = line, success = true, elapsedMs = System.currentTimeMillis() - t0, messageZh = msg.ifEmpty { "$dir 目录为空" })
                        }
                        "dfu" -> {
                            val msg = pixl.enterPixlDfuMode().getOrThrow()
                            TerminalLogEntry(commandInput = line, success = true, elapsedMs = System.currentTimeMillis() - t0, messageZh = msg)
                        }
                        else -> error("未知 pixl 子命令：${tokens[1]}")
                    }
                }

                head == "raw" && tokens.size >= 2 -> {
                    val drv = externalDriver ?: error("raw 字节流透传需要先连接外接设备")
                    val wireHex = HexUtils.cleanHex(tokens.drop(1).joinToString(""))
                    require(wireHex.isNotEmpty() && wireHex.length % 2 == 0 && HexUtils.isValidHex(wireHex)) { "raw 需要偶数位 HEX" }
                    val rx = drv.transceiveRawWireBytes(wireHex.hexToByteArray())
                    TerminalLogEntry(
                        commandInput = line,
                        txHex = wireHex,
                        rxHex = rx.toHexString(),
                        success = true,
                        elapsedMs = System.currentTimeMillis() - t0,
                        messageZh = "Wire 原始回包 (${rx.size}B): ${rx.toHexString()}"
                    )
                }

                else -> error("无法识别的 CLI 指令 `$line`（输入 `help` 查看全部支持语法）")
            }
        }.getOrElse { e ->
            TerminalLogEntry(
                commandInput = line,
                success = false,
                elapsedMs = System.currentTimeMillis() - t0,
                messageZh = "执行失败：${e.message}"
            )
        }
    }
}

// ============================================================================
// 4. MTools「标签扫描器 (Continuous Tag Scanner / ID Batch Logger)」
// ============================================================================

@Serializable
data class ScannedTagLogItem(
    val sequenceNo: Int,
    val uidHex: String,
    val tagFamilyZh: String,
    val sakHex: String,
    val atqaHex: String,
    val card10DForward: String,
    val card10DReversed8H10D: String,
    val wiegand26: String,
    val wiegand34: String,
    val hitCount: Int = 1,
    val firstSeenAtMillis: Long = System.currentTimeMillis(),
    val lastSeenAtMillis: Long = System.currentTimeMillis()
)

class ContinuousTagScannerSession(
    var deduplicateByUid: Boolean = true
) {
    private val items = mutableListOf<ScannedTagLogItem>()

    fun recordInspectedTag(report: TagInspectionReport): ScannedTagLogItem {
        val cleanUid = HexUtils.cleanHex(report.uidHex)
        val uidBytes = if (cleanUid.length >= 8 && cleanUid.length % 2 == 0) cleanUid.hexToByteArray() else ByteArray(4)
        val decodedNumbers = AccessCardNumberCodec.inspectUidAllFormats(
            if (uidBytes.size >= 4) uidBytes.copyOfRange(0, 4) else ByteArray(4)
        )
        val now = System.currentTimeMillis()

        if (deduplicateByUid) {
            val idx = items.indexOfFirst { it.uidHex.equals(cleanUid, ignoreCase = true) }
            if (idx >= 0) {
                val updated = items[idx].copy(
                    hitCount = items[idx].hitCount + 1,
                    lastSeenAtMillis = now
                )
                items[idx] = updated
                return updated
            }
        }

        val entry = ScannedTagLogItem(
            sequenceNo = items.size + 1,
            uidHex = cleanUid,
            tagFamilyZh = report.tagFamily.displayNameZh,
            sakHex = report.sakHex.orEmpty(),
            atqaHex = report.atqaHex.orEmpty(),
            card10DForward = decodedNumbers?.forward10D.orEmpty(),
            card10DReversed8H10D = decodedNumbers?.reverse10D.orEmpty(),
            wiegand26 = decodedNumbers?.wiegand26Reverse.orEmpty(),
            wiegand34 = decodedNumbers?.reverse10D.orEmpty(),
            hitCount = 1,
            firstSeenAtMillis = now,
            lastSeenAtMillis = now
        )
        items += entry
        return entry
    }

    fun snapshot(): List<ScannedTagLogItem> = items.toList()

    fun clear() = items.clear()

    fun exportCsv(): String = buildString {
        appendLine("Seq,UID_HEX,CardType,SAK,ATQA,8H10D_Reverse,10D_Forward,Wiegand26,Wiegand34,HitCount,LastSeenMillis")
        for (item in items) {
            appendLine(
                "${item.sequenceNo},${item.uidHex},\"${item.tagFamilyZh}\",${item.sakHex},${item.atqaHex}," +
                    "${item.card10DReversed8H10D},${item.card10DForward},\"${item.wiegand26}\",\"${item.wiegand34}\",${item.hitCount},${item.lastSeenAtMillis}"
            )
        }
    }

    fun exportPlainUidList(includeReversed8H10D: Boolean = false): String =
        items.joinToString("\n") { item ->
            if (includeReversed8H10D && item.card10DReversed8H10D.isNotEmpty()) {
                "${item.uidHex}\t${item.card10DReversed8H10D}"
            } else {
                item.uidHex
            }
        }
}

// ============================================================================
// 5. MTools「Mifare 密钥增强：Dump 提取密钥 (Dump -> Keys) & 按卡 UID 历史命中密钥记忆」
//    （严守 0 内置密钥铁律：所有密钥 100% 来自用户自己的转储或历史已授权读取记录）
// ============================================================================

@Serializable
data class CardSectorKeyBinding(
    val sectorIndex: Int,
    val keyAHex: String? = null,
    val keyBHex: String? = null
)

@Serializable
data class CardHistoryKeyRecord(
    val uidHex: String,
    val cardLabel: String = "",
    val sectorKeys: List<CardSectorKeyBinding>,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    /** 扁平化提取该卡曾命中的全部去重密钥，读同一张卡时优先排在字典最前实现 0 秒极速认证 */
    fun flattenedPriorityKeys(): List<String> =
        sectorKeys.flatMap { listOfNotNull(it.keyAHex, it.keyBHex) }
            .map { HexUtils.cleanHex(it) }
            .filter { it.length == 12 && HexUtils.isValidHex(it) }
            .distinct()
}

object MifareKeyIntelligence {

    /**
     * MTools「Dump to Keys」：从用户已保存或导入的 M1 卡片转储 (`MifareCardDump`) 中一键提取所有合法 6 字节扇区密钥并去重！
     * 注：仅提取已确认命中的 `keyA` / `keyB` 以及尾块中非读保护掩码的真实密钥，绝不凭空内置任何密钥。
     */
    fun extractUniqueKeysFromDump(dump: MifareCardDump): List<String> {
        val extracted = linkedSetOf<String>()
        for (sec in dump.sectors) {
            sec.keyAHex?.let { HexUtils.cleanHex(it) }
                ?.takeIf { it.length == 12 && HexUtils.isValidHex(it) }
                ?.let { extracted += it }
            sec.keyBHex?.let { HexUtils.cleanHex(it) }
                ?.takeIf { it.length == 12 && HexUtils.isValidHex(it) }
                ?.let { extracted += it }

            val trailerHex = sec.blocks.lastOrNull()?.let { HexUtils.cleanHex(it) }
            if (trailerHex != null && trailerHex.length == 32 && HexUtils.isValidHex(trailerHex)) {
                val candA = trailerHex.substring(0, 12)
                val candB = trailerHex.substring(20, 32)
                if (candA != "000000000000" || sec.keyAHex == "000000000000") {
                    extracted += candA
                }
                if (candB != "000000000000" || sec.keyBHex == "000000000000") {
                    extracted += candB
                }
            }
        }
        return extracted.toList()
    }

    /** 从一次成功的 M1 转储构建该卡 (`uidHex`) 的专属扇区命中密钥记忆映射 */
    fun buildCardHistoryKeyRecord(dump: MifareCardDump): CardHistoryKeyRecord {
        val bindings = dump.sectors.mapNotNull { sec ->
            val ka = sec.keyAHex?.let { HexUtils.cleanHex(it) }?.takeIf { it.length == 12 && HexUtils.isValidHex(it) }
            val kb = sec.keyBHex?.let { HexUtils.cleanHex(it) }?.takeIf { it.length == 12 && HexUtils.isValidHex(it) }
            if (ka == null && kb == null) null else CardSectorKeyBinding(sec.sectorIndex, ka, kb)
        }
        return CardHistoryKeyRecord(
            uidHex = HexUtils.cleanHex(dump.uidHex),
            cardLabel = dump.remark,
            sectorKeys = bindings
        )
    }
}
