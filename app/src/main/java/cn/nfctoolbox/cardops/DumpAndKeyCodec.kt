package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.BlockDiffItem
import cn.nfctoolbox.model.CustomMifareKeyConfig
import cn.nfctoolbox.model.MifareCardDump
import cn.nfctoolbox.model.MifareSectorData

object DumpAndKeyCodec {

    /**
     * 严格遵循「零内置任何一条密钥」原则：出厂默认密钥列表为空 (`emptyList()`)，
     * 所有扇区认证、读写与格式化所需的密钥 100% 由用户自主配置或导入，软件不做任何内置预设也不限制用户配置规模。
     */
    val STANDARD_PUBLIC_KEYS: List<String> = emptyList()

    private val STANDALONE_KEY12_REGEX = Regex("(?<![0-9A-Fa-f])[0-9A-Fa-f]{12}(?![0-9A-Fa-f])")

    fun parseKeyDictionaryText(content: String): List<String> =
        content.lineSequence()
            .map { it.substringBefore('#').substringBefore("//").trim().uppercase() }
            .filter { HexUtils.isValidHex(it, 6) }
            .distinct()
            .toList()

    /**
     * 智能批量解析外部密钥文件内容（支持 `.keys` / `.dic` / `.txt` / `.csv` / `.json` / `.nfc` / `.mct`）：
     * - 兼容每行 1 把 12H 密钥、逗号/空格/分号分隔的多列密钥、`0x` 前缀、冒号/短横分隔 6 字节（如 `AA:BB:CC:DD:EE:FF`）、
     *   Flipper Zero `.nfc` 尾块或密钥字典、Proxmark3 / Chameleon JSON `SectorKeys` 等格式；
     * - 自动剥离 `#` 与 `//` 注释并 100% 去重规范化为大写 12 位 Hex。
     */
    fun parseBatchKeyFileContent(rawContent: String): List<String> {
        if (rawContent.isBlank()) return emptyList()
        val trimmed = rawContent.trim()

        // 若包含 M1 MCT 转储段落或 Flipper .nfc 卡片镜像，提取合法尾块密钥并剥离 32Hex 扇区块行防止误提数据字节
        val mctHeaderIdx = rawContent.indexOf("+Sector:", ignoreCase = true)
        val remainingText = if (mctHeaderIdx >= 0) {
            val mctPart = rawContent.substring(mctHeaderIdx).trim()
            val dump = runCatching { importFromMctText(mctPart) }.getOrNull()
            val mctKeys = dump?.let { cn.nfctoolbox.domain.MifareKeyIntelligence.extractUniqueKeysFromDump(it) }.orEmpty()
            val beforeMct = rawContent.substring(0, mctHeaderIdx)
            return (parseBatchKeyFileContent(beforeMct) + mctKeys).distinct()
        } else rawContent

        if (trimmed.startsWith("Filetype: Flipper NFC device", ignoreCase = true)) {
            val dump = runCatching { CrossHardwareFormatCodec.importMifareFromFlipperNfc(trimmed) }.getOrNull()
            if (dump != null) {
                val extracted = cn.nfctoolbox.domain.MifareKeyIntelligence.extractUniqueKeysFromDump(dump)
                if (extracted.isNotEmpty()) return extracted
            }
        }

        val collected = LinkedHashSet<String>()
        remainingText.lineSequence().forEach { rawLine ->
            val cleanLine = rawLine.substringBefore('#').substringBefore(';').substringBefore("//").trim()
            if (cleanLine.isEmpty()) return@forEach

            // 1. 直接匹配无分隔或 0x 前缀的 12 位十六进制串
            val stripped0x = cleanLine.replace("0x", " ", ignoreCase = true)
            STANDALONE_KEY12_REGEX.findAll(stripped0x).forEach { m ->
                collected += m.value.uppercase()
            }

            // 2. 兼容冒号或短横分隔的 6 字节写法，例如 11:22:33:44:55:66 或 11-22-33-44-55-66
            cleanLine.split(',', '|', '\t').forEach { token ->
                val candidate = token.trim().replace(":", "").replace("-", "").replace(" ", "").uppercase()
                if (candidate.length == 12 && HexUtils.isValidHex(candidate, 6)) {
                    collected += candidate
                }
            }
        }
        return collected.toList()
    }

    /**
     * 解析用户手动输入的自定义扇区密钥规则（`CustomMifareKeyConfig`）：
     * 支持规则语法示例（每行或分号分隔）：
     * - `0:A=A0A1A2A3A4A5,B=B0B1B2B3B4B5`（扇区 0 分别指定 Key A 与 Key B）
     * - `1-3:112233445566`（扇区 1..3 同时尝试该密钥作为 A/B）
     * - `5:B=AABBCCDDEEFF`（扇区 5 指定 Key B，Key A 继承全局默认 Key A）
     */
    fun parseCustomSectorKeyMap(
        config: CustomMifareKeyConfig,
        maxSectors: Int = 40
    ): Map<Int, Pair<List<String>, List<String>>> {
        val defaultA = HexUtils.cleanHex(config.defaultKeyAHex).takeIf { HexUtils.isValidHex(it, 6) }
        val defaultB = HexUtils.cleanHex(config.defaultKeyBHex).takeIf { HexUtils.isValidHex(it, 6) }

        val sectorOverridesA = mutableMapOf<Int, MutableList<String>>()
        val sectorOverridesB = mutableMapOf<Int, MutableList<String>>()

        config.perSectorRulesText
            .split('\n', ';')
            .map { it.substringBefore('#').substringBefore("//").trim() }
            .filter { it.isNotEmpty() }
            .forEach { rule ->
                if (':' !in rule) {
                    // 未带扇区前缀的裸 12 位密钥：作为全局附加候选同时加入所有扇区 A/B
                    val clean = HexUtils.cleanHex(rule)
                    if (HexUtils.isValidHex(clean, 6)) {
                        for (s in 0 until maxSectors) {
                            sectorOverridesA.getOrPut(s) { mutableListOf() }.add(clean)
                            sectorOverridesB.getOrPut(s) { mutableListOf() }.add(clean)
                        }
                    }
                    return@forEach
                }

                val sectorSpec = rule.substringBefore(':').trim()
                val keySpec = rule.substringAfter(':').trim()
                val targetSectors = parseSectorRangeSpec(sectorSpec, maxSectors)
                if (targetSectors.isEmpty()) return@forEach

                keySpec.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
                    when {
                        part.startsWith("A=", ignoreCase = true) -> {
                            val k = HexUtils.cleanHex(part.substringAfter('='))
                            if (HexUtils.isValidHex(k, 6)) {
                                targetSectors.forEach { s -> sectorOverridesA.getOrPut(s) { mutableListOf() }.add(k) }
                            }
                        }
                        part.startsWith("B=", ignoreCase = true) -> {
                            val k = HexUtils.cleanHex(part.substringAfter('='))
                            if (HexUtils.isValidHex(k, 6)) {
                                targetSectors.forEach { s -> sectorOverridesB.getOrPut(s) { mutableListOf() }.add(k) }
                            }
                        }
                        else -> {
                            val k = HexUtils.cleanHex(part)
                            if (HexUtils.isValidHex(k, 6)) {
                                targetSectors.forEach { s ->
                                    sectorOverridesA.getOrPut(s) { mutableListOf() }.add(k)
                                    sectorOverridesB.getOrPut(s) { mutableListOf() }.add(k)
                                }
                            }
                        }
                    }
                }
            }

        return buildMap {
            for (s in 0 until maxSectors) {
                val keysA = buildList {
                    sectorOverridesA[s]?.let { addAll(it) }
                    if (defaultA != null) add(defaultA)
                    if (isEmpty() && defaultB != null && config.defaultKeyAHex.isBlank()) add(defaultB)
                }.distinct()
                val keysB = buildList {
                    sectorOverridesB[s]?.let { addAll(it) }
                    if (defaultB != null) add(defaultB)
                    if (isEmpty() && defaultA != null && config.defaultKeyBHex.isBlank()) add(defaultA)
                }.distinct()
                if (keysA.isNotEmpty() || keysB.isNotEmpty()) {
                    put(s, keysA to keysB)
                }
            }
        }
    }

    /** 将自定义密钥配置展平为去重密钥列表，供需要平坦密钥列表的擦除/克隆/检卡回退流程复用 */
    fun flattenCustomKeys(config: CustomMifareKeyConfig): List<String> =
        parseCustomSectorKeyMap(config, 40).values
            .flatMap { (a, b) -> a + b }
            .distinct()

    private fun parseSectorRangeSpec(spec: String, maxSectors: Int): Set<Int> {
        if (spec == "*" || spec.equals("all", ignoreCase = true)) {
            return (0 until maxSectors).toSet()
        }
        val out = linkedSetOf<Int>()
        spec.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
            if ('-' in token) {
                val start = token.substringBefore('-').trim().toIntOrNull()
                val end = token.substringAfter('-').trim().toIntOrNull()
                if (start != null && end != null) {
                    val lo = minOf(start, end).coerceAtLeast(0)
                    val hi = maxOf(start, end).coerceAtMost(maxSectors - 1)
                    for (s in lo..hi) out += s
                }
            } else {
                token.toIntOrNull()?.takeIf { it in 0 until maxSectors }?.let { out += it }
            }
        }
        return out
    }

    fun exportKeyDictionaryText(keys: List<String>, headerComment: String = "NFCToolbox 用户密钥本"): String =
        buildString {
            appendLine("# $headerComment")
            keys.map { it.trim().uppercase() }
                .filter { HexUtils.isValidHex(it, 6) }
                .distinct()
                .forEach { appendLine(it) }
        }

    fun exportToMctText(dump: MifareCardDump): String = buildString {
        for (sector in dump.sectors.sortedBy { it.sectorIndex }) {
            appendLine("+Sector: ${sector.sectorIndex}")
            for (blockHex in sector.blocks) {
                appendLine(blockHex?.uppercase() ?: "--------------------------------")
            }
        }
    }.trimEnd()

    fun importFromMctText(mctText: String, remark: String = ""): MifareCardDump {
        val sectors = mutableListOf<MifareSectorData>()
        var currentSectorIdx = -1
        var currentBlocks = mutableListOf<String?>()

        fun flushSector() {
            if (currentSectorIdx >= 0 && currentBlocks.isNotEmpty()) {
                val trailer = currentBlocks.lastOrNull()
                val keyA = trailer?.take(12)?.takeIf { !it.contains('-') }
                val keyB = trailer?.takeLast(12)?.takeIf { !it.contains('-') }
                sectors += MifareSectorData(currentSectorIdx, currentBlocks.toList(), keyA, keyB)
            }
        }

        mctText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            if (line.startsWith("+Sector:", ignoreCase = true)) {
                flushSector()
                currentSectorIdx = line.substringAfter(':').trim().toIntOrNull() ?: 0
                currentBlocks = mutableListOf()
            } else if (line.length == 32) {
                val normalized = if (HexUtils.isValidHex(line, 16)) line.uppercase() else null
                currentBlocks += normalized
            }
        }
        flushSector()
        val totalBlocks = sectors.sumOf { it.blocks.size }
        val uidHex = sectors.firstOrNull()?.blocks?.firstOrNull()?.take(8) ?: "00000000"
        return MifareCardDump(uidHex = uidHex, cardSizeBytes = totalBlocks * 16, sectors = sectors, remark = remark)
    }

    fun exportToBinaryMfd(dump: MifareCardDump): ByteArray {
        val allBlocks = dump.sectors.sortedBy { it.sectorIndex }.flatMap { it.blocks }
        val out = ByteArray(allBlocks.size * 16)
        allBlocks.forEachIndexed { idx, hex ->
            if (hex != null && HexUtils.isValidHex(hex, 16)) {
                System.arraycopy(hex.hexToByteArray(), 0, out, idx * 16, 16)
            }
        }
        return out
    }

    fun importFromBinaryMfd(bytes: ByteArray, remark: String = ""): MifareCardDump {
        require(bytes.size in setOf(320, 1024, 2048, 4096)) { "不支持的 .mfd 文件大小: ${bytes.size} 字节" }
        val sectors = mutableListOf<MifareSectorData>()
        var offset = 0
        var sectorIdx = 0
        while (offset < bytes.size) {
            val blockCount = if (sectorIdx < 32) 4 else 16
            val blocks = (0 until blockCount).map {
                val slice = bytes.copyOfRange(offset, offset + 16)
                offset += 16
                slice.toHexString()
            }
            val trailer = blocks.last()
            sectors += MifareSectorData(sectorIdx, blocks, trailer.take(12), trailer.takeLast(12))
            sectorIdx++
        }
        val uidHex = sectors.first().blocks.first()!!.take(8)
        return MifareCardDump(uidHex = uidHex, cardSizeBytes = bytes.size, sectors = sectors, remark = remark)
    }

    fun exportToEmlText(dump: MifareCardDump): String =
        dump.sectors.sortedBy { it.sectorIndex }
            .flatMap { it.blocks }
            .joinToString("\n") { it ?: "00000000000000000000000000000000" }

    fun importFromEmlText(eml: String, remark: String = ""): MifareCardDump {
        val rawBytes = eml.lineSequence()
            .map { it.trim() }
            .filter { it.length == 32 }
            .map { if (HexUtils.isValidHex(it, 16)) it.hexToByteArray() else ByteArray(16) }
            .fold(ByteArray(0)) { acc, b -> acc + b }
        return importFromBinaryMfd(rawBytes, remark)
    }

    fun compareDumps(left: MifareCardDump, right: MifareCardDump): List<BlockDiffItem> {
        val diffs = mutableListOf<BlockDiffItem>()
        val maxSector = maxOf(left.sectors.size, right.sectors.size)
        var absBlock = 0
        for (s in 0 until maxSector) {
            val leftSec = left.sectors.find { it.sectorIndex == s }
            val rightSec = right.sectors.find { it.sectorIndex == s }
            val blockCount = maxOf(leftSec?.blocks?.size ?: 0, rightSec?.blocks?.size ?: 0)
            for (b in 0 until blockCount) {
                val lHex = leftSec?.blocks?.getOrNull(b)?.uppercase()
                val rHex = rightSec?.blocks?.getOrNull(b)?.uppercase()
                if (lHex != rHex) {
                    val role = when {
                        s == 0 && b == 0 -> "厂商块 (UID / BCC / 厂商参数)"
                        b == blockCount - 1 -> "扇区尾块 (Key A + 控制位 Access Bits + Key B)"
                        else -> "数据块"
                    }
                    diffs += BlockDiffItem(s, b, absBlock, lHex, rHex, role)
                }
                absBlock++
            }
        }
        return diffs
    }
}
