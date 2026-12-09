package cn.nfctoolbox.core

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder

object HexUtils {
    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()

    fun ByteArray.toHexString(separator: String = ""): String {
        if (isEmpty()) return ""
        val sb = StringBuilder(size * (2 + separator.length))
        forEachIndexed { index, byte ->
            if (index > 0 && separator.isNotEmpty()) sb.append(separator)
            val v = byte.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4]).append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    fun String.hexToByteArray(): ByteArray {
        val cleaned = replace(Regex("[^0-9A-Fa-f]"), "")
        require(cleaned.length % 2 == 0) { "十六进制字符串长度必须为偶数: $this" }
        return ByteArray(cleaned.length / 2) { i ->
            val hi = Character.digit(cleaned[i * 2], 16)
            val lo = Character.digit(cleaned[i * 2 + 1], 16)
            require(hi >= 0 && lo >= 0) { "非法十六进制字符: $this" }
            ((hi shl 4) or lo).toByte()
        }
    }

    fun isValidHex(input: String, expectedBytes: Int? = null): Boolean {
        val cleaned = input.trim()
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return false
        if (expectedBytes != null && cleaned.length != expectedBytes * 2) return false
        return cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    fun cleanHex(input: String): String =
        input.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()

    fun normalizeMacAddress(mac: String): ByteArray {
        val cleaned = mac.replace(Regex("[:\\-\\s]"), "").uppercase()
        require(isValidHex(cleaned, 6)) { "MAC 地址格式错误（应为 6 字节，如 AA:BB:CC:DD:EE:FF）: $mac" }
        return cleaned.hexToByteArray()
    }

    fun formatMacAddress(bytes: ByteArray): String {
        require(bytes.size == 6) { "MAC 字节长度必须为 6" }
        return bytes.toHexString(":")
    }

    /** 计算 4 字节 UID 的异或校验位 BCC (uid0 ^ uid1 ^ uid2 ^ uid3) */
    fun computeBcc(uid4: ByteArray): Byte {
        require(uid4.size == 4) { "仅 4 字节单长 UID 使用单字节 BCC" }
        return (uid4[0].toInt() xor uid4[1].toInt() xor uid4[2].toInt() xor uid4[3].toInt()).toByte()
    }

    /** 国内门禁读卡器常用韦根 34 (8H10D 正序/反序十进制卡号) 换算 */
    fun uidToWiegandDecimal(uid: ByteArray): Pair<String, String>? {
        if (uid.size < 4) return null
        val first4 = uid.copyOfRange(0, 4)
        val forward = ByteBuffer.wrap(first4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
        val reverse = ByteBuffer.wrap(first4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
        return forward.toString().padStart(10, '0') to reverse.toString().padStart(10, '0')
    }
}

@Serializable
data class UidFormatBreakdown(
    val uid4Hex: String,
    val bccHex: String,
    val forward10D: String,
    val reverse10D: String,
    val wiegand26Forward: String,
    val wiegand26Reverse: String,
    val surface8DForward: String,
    val surface8DReverse: String
)

@Serializable
data class CandidateUidMatch(
    val uid4Hex: String,
    val bccHex: String,
    val ruleDescriptionZh: String
)

/**
 * 门禁白卡卡面喷码 <-> 物理 4 字节 UID 双向全制式换算器
 * 解决痛点：原卡丢失但知道物业登记的 10 位卡号或白卡表面印刷的 8 位/10 位/FC,PID 编码时，一键反推物理 Hex UID 写入 CUID 或 Root 模拟！
 */
object AccessCardNumberCodec {

    fun inspectUidAllFormats(uid: ByteArray): UidFormatBreakdown? {
        if (uid.size < 4) return null
        val u4 = uid.copyOfRange(0, 4)
        val bcc = "%02X".format(HexUtils.computeBcc(u4).toInt() and 0xFF)
        val be32 = ByteBuffer.wrap(u4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
        val le32 = ByteBuffer.wrap(u4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL

        // Wiegand 26 正向取低 3 字节 (u4[1] 为 Facility Code, u4[2..3] 为 16-bit CardNo)
        val wg26FwdFc = u4[1].toInt() and 0xFF
        val wg26FwdPid = ((u4[2].toInt() and 0xFF) shl 8) or (u4[3].toInt() and 0xFF)
        // Wiegand 26 反向取小端低 3 字节 (u4[2] 为 FC, u4[1..0] 为 16-bit CardNo)
        val wg26RevFc = u4[2].toInt() and 0xFF
        val wg26RevPid = ((u4[1].toInt() and 0xFF) shl 8) or (u4[0].toInt() and 0xFF)

        return UidFormatBreakdown(
            uid4Hex = HexUtils.run { u4.toHexString() },
            bccHex = bcc,
            forward10D = be32.toString().padStart(10, '0'),
            reverse10D = le32.toString().padStart(10, '0'),
            wiegand26Forward = "%03d,%05d".format(wg26FwdFc, wg26FwdPid),
            wiegand26Reverse = "%03d,%05d".format(wg26RevFc, wg26RevPid),
            surface8DForward = "%03d%05d".format(wg26FwdFc, wg26FwdPid),
            surface8DReverse = "%03d%05d".format(wg26RevFc, wg26RevPid)
        )
    }

    /**
     * 根据卡面印刷卡号反推候选 4 字节 Hex UID：
     * 支持输入：`0305419896` (10位韦根34正/反序)、`052,22136` 或 `05222136` (8位韦根26 区号+卡号)
     */
    fun reverseSurfaceNumberToCandidateUids(printedInput: String): List<CandidateUidMatch> {
        val trimmed = printedInput.trim()
        val results = mutableListOf<CandidateUidMatch>()

        // 情况 1：显式 "FC,PID" 或 "FC-PID" 韦根 26 格式 (如 052,22136)
        val commaMatch = Regex("^(\\d{1,3})[,\\-\\s:](\\d{1,5})$").find(trimmed)
        if (commaMatch != null) {
            val fc = commaMatch.groupValues[1].toInt()
            val pid = commaMatch.groupValues[2].toInt()
            if (fc in 0..255 && pid in 0..65535) {
                val fwdBytes = byteArrayOf(0x00, fc.toByte(), ((pid ushr 8) and 0xFF).toByte(), (pid and 0xFF).toByte())
                val revBytes = byteArrayOf((pid and 0xFF).toByte(), ((pid ushr 8) and 0xFF).toByte(), fc.toByte(), 0x00)
                results += buildCandidate(fwdBytes, "韦根 26 标准反推 (前补 0x00, 区号=$fc, 卡号=$pid)")
                results += buildCandidate(revBytes, "韦根 26 小端反序反推 (尾补 0x00, 区号=$fc, 卡号=$pid)")
            }
            return results.distinctBy { it.uid4Hex }
        }

        val digitsOnly = trimmed.filter { it.isDigit() }
        val numLong = digitsOnly.toLongOrNull() ?: return emptyList()

        // 情况 2：10 位十进制（国内最常见 8H10D 反序或正序韦根 34）
        if (numLong in 0..0xFFFFFFFFL) {
            val leBytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(numLong.toInt()).array()
            val beBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(numLong.toInt()).array()
            results += buildCandidate(leBytes, "国内门禁标准 10D 反序 (8H10D 小端，最常用)")
            results += buildCandidate(beBytes, "国际门禁 10D 正序 (8H10D 大端)")
        }

        // 情况 3：8 位十进制白卡喷码 (前 3 位 FC 000..255 + 后 5 位 PID 00000..65535)
        if (digitsOnly.length == 8) {
            val fc = digitsOnly.substring(0, 3).toInt()
            val pid = digitsOnly.substring(3, 8).toInt()
            if (fc in 0..255 && pid in 0..65535) {
                val wgRev = byteArrayOf((pid and 0xFF).toByte(), ((pid ushr 8) and 0xFF).toByte(), fc.toByte(), 0x00)
                val wgFwd = byteArrayOf(0x00, fc.toByte(), ((pid ushr 8) and 0xFF).toByte(), (pid and 0xFF).toByte())
                results += buildCandidate(wgRev, "8位白卡韦根26反序喷码 (区号=$fc, 卡号=$pid)")
                results += buildCandidate(wgFwd, "8位白卡韦根26正序喷码 (区号=$fc, 卡号=$pid)")
            }
        }
        return results.distinctBy { it.uid4Hex }
    }

    private fun buildCandidate(uid4: ByteArray, desc: String): CandidateUidMatch = CandidateUidMatch(
        uid4Hex = HexUtils.run { uid4.toHexString() },
        bccHex = "%02X".format(HexUtils.computeBcc(uid4).toInt() and 0xFF),
        ruleDescriptionZh = desc
    )
}

object Crc14443 {
    /** ISO/IEC 14443-3 Type A CRC_A (初值 0x6363) */
    fun computeCrcA(data: ByteArray): ByteArray {
        var wCrc = 0x6363
        for (b in data) {
            var bt = (b.toInt() and 0xFF) xor (wCrc and 0xFF)
            bt = bt xor ((bt shl 4) and 0xFF)
            wCrc = (wCrc ushr 8) xor (bt shl 8) xor (bt shl 3) xor (bt ushr 4)
            wCrc = wCrc and 0xFFFF
        }
        return byteArrayOf((wCrc and 0xFF).toByte(), ((wCrc ushr 8) and 0xFF).toByte())
    }

    fun appendCrcA(data: ByteArray): ByteArray = data + computeCrcA(data)

    /** ISO/IEC 14443-3 Type B CRC_B (初值 0xFFFF，结果取反) */
    fun computeCrcB(data: ByteArray): ByteArray {
        var wCrc = 0xFFFF
        for (b in data) {
            var bt = (b.toInt() and 0xFF) xor (wCrc and 0xFF)
            bt = bt xor ((bt shl 4) and 0xFF)
            wCrc = (wCrc ushr 8) xor (bt shl 8) xor (bt shl 3) xor (bt ushr 4)
            wCrc = wCrc and 0xFFFF
        }
        wCrc = wCrc.inv() and 0xFFFF
        return byteArrayOf((wCrc and 0xFF).toByte(), ((wCrc ushr 8) and 0xFF).toByte())
    }
}
