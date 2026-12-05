package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.BlockDiffItem
import cn.nfctoolbox.model.MifareCardDump
import cn.nfctoolbox.model.MifareSectorData

object DumpAndKeyCodec {

    /**
     * 严格遵循「零内置任何一条密钥」原则：出厂默认密钥列表为空 (`emptyList()`)，
     * 所有扇区认证、读写与格式化所需的密钥 100% 由用户自主配置或导入，软件不做任何内置预设也不限制用户配置规模。
     */
    val STANDARD_PUBLIC_KEYS: List<String> = emptyList()

    fun parseKeyDictionaryText(content: String): List<String> =
        content.lineSequence()
            .map { it.substringBefore('#').substringBefore("//").trim().uppercase() }
            .filter { HexUtils.isValidHex(it, 6) }
            .distinct()
            .toList()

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
