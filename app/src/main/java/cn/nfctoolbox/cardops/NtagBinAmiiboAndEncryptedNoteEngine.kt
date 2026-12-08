package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.TagFamily
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import cn.nfctoolbox.protocol.AtqaSakAndUidAnalyzer
import cn.nfctoolbox.protocol.NdefCodec
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class NtagBinInspection(
    val fileSizeBytes: Int,
    val detectedModel: String,
    val uid7Hex: String,
    val ccHex: String,
    val isStaticLocked: Boolean,
    val isDynamicLocked: Boolean,
    val isAmiiboStructure: Boolean,
    val amiiboHeadHex: String? = null,
    val amiiboTailHex: String? = null,
    val summaryZh: String
)

@Serializable
data class ChipCapacityFitItem(
    val chipNameZh: String,
    val usableBytes: Int,
    val fits: Boolean,
    val remainingOrOverflowBytes: Int
)

@Serializable
data class NdefBudgetReport(
    val rawNdefBytes: Int,
    val type2TlvTotalBytes: Int,
    val recordCount: Int,
    val chipCompatibility: List<ChipCapacityFitItem>
)

/**
 * 1. NTAG213/215/216 原始 `.bin` 镜像（180B / 540B / 924B）解析、安全防砖烧录与公开结构检测引擎（不含任何版权密钥）
 * 2. 写卡前 NDEF 字节容量预算与全系芯片适配评估器 (`NdefCapacityEstimator`)
 * 3. 本地口令派生的 `AES-256-GCM` NFC 私密加密胶囊编解码器 (`EncryptedNdefNoteCodec`)
 */
object NtagRawBinEngine {

    /** 将 NTAG 标签全部页面导出为标准连续 `.bin` 字节数组（NTAG213=180B, NTAG215=540B, NTAG216=924B） */
    fun exportTagToRawBin(tag: TagHandle, engine: UltralightNtagEngine = UltralightNtagEngine()): Result<ByteArray> = runCatching {
        val pages = engine.readAllPagesHex(tag).getOrThrow()
        val out = ByteArrayOutputStream(pages.size * 4)
        for ((_, hex) in pages.sortedBy { it.first }) {
            out.write(hex.hexToByteArray())
        }
        out.toByteArray()
    }

    /** 解析 `.bin` 镜像基础参数与未加密公开头（如 NTAG215 第 21~22 页角色/模型公开标识） */
    fun inspectRawBin(binBytes: ByteArray): Result<NtagBinInspection> = runCatching {
        require(binBytes.size in setOf(180, 532, 540, 572, 924)) {
            "不支持的 NTAG .bin 镜像长度 (${binBytes.size} 字节)，标准长度为 180(213) / 540(215) / 924(216)"
        }
        val model = when (binBytes.size) {
            180 -> "NTAG213 (45页 / 180B)"
            924 -> "NTAG216 (231页 / 924B)"
            else -> "NTAG215 (135页 / ${binBytes.size}B)"
        }
        // Page 0: UID0 UID1 UID2 BCC0; Page 1: UID3 UID4 UID5 UID6
        val uid7 = byteArrayOf(
            binBytes[0], binBytes[1], binBytes[2],
            binBytes[4], binBytes[5], binBytes[6], binBytes[7]
        ).toHexString()
        val staticLock = (binBytes[10].toInt() and 0xFF) != 0 || (binBytes[11].toInt() and 0xFF) != 0
        val ccHex = binBytes.copyOfRange(12, 16).toHexString()

        val dynLockPageOffset = when (binBytes.size) {
            180 -> 40 * 4
            924 -> 226 * 4
            else -> 130 * 4
        }
        val dynLock = if (dynLockPageOffset + 3 <= binBytes.size) {
            binBytes[dynLockPageOffset].toInt() != 0 || binBytes[dynLockPageOffset + 1].toInt() != 0 || binBytes[dynLockPageOffset + 2].toInt() != 0
        } else false

        // NTAG215 玩偶标签公开特征：CC = F110FFEE 且 Page 21..22 (偏移 0x54..0x5B) 存放公开模型 ID（无需任何密钥即可识别）
        val isAmiibo = binBytes.size in setOf(532, 540, 572) && ccHex.equals("F110FFEE", ignoreCase = true)
        val headHex = if (isAmiibo) binBytes.copyOfRange(0x54, 0x58).toHexString() else null
        val tailHex = if (isAmiibo) binBytes.copyOfRange(0x58, 0x5C).toHexString() else null

        NtagBinInspection(
            fileSizeBytes = binBytes.size,
            detectedModel = model,
            uid7Hex = uid7,
            ccHex = ccHex,
            isStaticLocked = staticLock,
            isDynamicLocked = dynLock,
            isAmiiboStructure = isAmiibo,
            amiiboHeadHex = headHex,
            amiiboTailHex = tailHex,
            summaryZh = buildString {
                append("$model | UID=$uid7 | CC=$ccHex")
                if (isAmiibo) append(" | 识别到标准 540B 游戏手办结构 (Model=$headHex-$tailHex)")
            }
        )
    }

    /**
     * 防变砖安全顺序烧录 `.bin` 用户数据区至目标空白 NTAG213/215/216：
     * 严格遵守铁律：先写用户页 `Page 4 .. (cfg0Page - 2)`，再可选写入 CC 页 `Page 3`，默认绝不提前写锁定位（`applyLockBytes = false` 除非用户显式确认封卡）！
     */
    fun writeRawBinSafelyToNtag(
        targetTag: TagHandle,
        binBytes: ByteArray,
        writeCcPage3: Boolean = false,
        applyLockBytesLast: Boolean = false,
        ultralightEngine: UltralightNtagEngine = UltralightNtagEngine()
    ): Result<String> = runCatching {
        val info = inspectRawBin(binBytes).getOrThrow()
        val ul = targetTag.mifareUltralight() ?: error("目标卡片不支持 NTAG 页写入")
        val ident = AtqaSakAndUidAnalyzer.identifyCard(targetTag.uid, targetTag.techNames, targetTag.nfcA()?.atqa, targetTag.nfcA()?.sak, null, ul, null)
        val layout = ultralightEngine.resolveLayout(ident.family)
        require(layout.cfg0Page > 0) { "目标卡片非标准 NTAG213/215/216" }

        val filePages = binBytes.size / 4
        val maxUserPage = minOf(layout.cfg0Page - 2, filePages - 1)
        require(maxUserPage >= 4) { "镜像可写用户页不足" }

        var writtenPages = 0
        ul.useConnected { port ->
            // 第一阶段：安全写入用户数据页 Page 4 .. maxUserPage
            for (p in 4..maxUserPage) {
                val slice = binBytes.copyOfRange(p * 4, p * 4 + 4)
                port.writePage(p, slice)
                writtenPages++
            }
            // 第二阶段：可选写入 Page 3 (CC 能力容器，注意 OTP 位一旦置 1 不可清零)
            if (writeCcPage3) {
                port.writePage(3, binBytes.copyOfRange(12, 16))
                writtenPages++
            }
            // 第三阶段：仅在用户明确要求最终封卡时才最后写入动态锁定位与静态锁定位！
            if (applyLockBytesLast) {
                val dynLockPage = layout.cfg0Page - 1
                if (dynLockPage * 4 + 4 <= binBytes.size) {
                    port.writePage(dynLockPage, binBytes.copyOfRange(dynLockPage * 4, dynLockPage * 4 + 4))
                }
                val cur0To3 = port.readPages(0)
                port.writePage(2, byteArrayOf(cur0To3[8], cur0To3[9], binBytes[10], binBytes[11]))
            }
        }
        "已按防变砖安全时序成功烧录 $writtenPages 页数据（来源模型：${info.detectedModel}，锁定封卡=$applyLockBytesLast）"
    }
}

data class NdefTextCapacitySummary(
    val currentTextUtf8Bytes: Int,
    val totalType2TlvBytes: Int,
    val detectedTagNameZh: String? = null,
    val detectedTagUsableBytes: Int? = null,
    val detectedTagMaxTextBytes: Int? = null,
    val detectedTagRemainingTextBytes: Int? = null,
    val detectedTagMaxChineseChars: Int? = null,
    val detectedTagRemainingChineseChars: Int? = null,
    val ntag213MaxTextBytes: Int = 134,
    val ntag213RemainingTextBytes: Int = 134,
    val ntag213MaxChineseChars: Int = 44,
    val ntag215MaxTextBytes: Int = 487,
    val ntag215RemainingTextBytes: Int = 487,
    val ntag215MaxChineseChars: Int = 162,
    val ntag216MaxTextBytes: Int = 871,
    val ntag216RemainingTextBytes: Int = 871,
    val ntag216MaxChineseChars: Int = 290
)

object NdefCapacityEstimator {

    private val CHIP_CAPACITIES = listOf(
        "MIFARE Ultralight / NTAG210" to 48,
        "NTAG212 / Ultralight EV1 (MF0UL21)" to 128,
        "MIFARE Ultralight C / NTAG213" to 144,
        "NTAG215 (最常用高频贴纸)" to 504,
        "MIFARE Classic 1K (MAD NDEF 格式)" to 716,
        "NTAG216 (大容量名片/配置贴)" to 888,
        "MIFARE Classic 4K (MAD2 NDEF)" to 3356,
        "DESFire EV2 4K / 手机 HCE 模拟" to 4096
    )

    /** 计算给定芯片可用字节数下，单条 NDEF Text 记录最大可容纳的 UTF-8 正文字节数 */
    fun maxUtf8TextBytesForChip(usableChipBytes: Int, languageCode: String = "zh-CN"): Int {
        if (usableChipBytes <= 12) return 0
        val langLen = languageCode.take(63).toByteArray(StandardCharsets.US_ASCII).size
        var lo = 0
        var hi = usableChipBytes
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            val payloadSize = 1 + langLen + mid
            val rawNdefSize = (if (payloadSize <= 255) 3 else 6) + 1 + payloadSize
            val tlvOverhead = if (rawNdefSize < 0xFF) 3 else 5
            if (rawNdefSize + tlvOverhead <= usableChipBytes) {
                lo = mid
            } else {
                hi = mid - 1
            }
        }
        return lo
    }

    /** 实时精算「NFC 留言 / 纯文本」在当前已识别标签及 NTAG213/215/216 三大芯片上的可写字节与汉字数 */
    fun estimatePlainTextCapacity(
        text: String,
        languageCode: String = "zh-CN",
        detectedTagNameZh: String? = null,
        detectedTagUsableBytes: Int? = null
    ): NdefTextCapacitySummary {
        val textUtf8Bytes = text.toByteArray(StandardCharsets.UTF_8).size
        val budget = if (text.isEmpty()) {
            val emptyRec = NdefCodec.encodeModelsToNdefBytes(listOf(NdefRecordModel.PlainText("", languageCode)))
            val tlv = if (emptyRec.size < 0xFF) 3 else 5
            emptyRec.size + tlv
        } else {
            estimateBudget(listOf(NdefRecordModel.PlainText(text, languageCode))).type2TlvTotalBytes
        }

        val max213 = maxUtf8TextBytesForChip(144, languageCode)
        val max215 = maxUtf8TextBytesForChip(504, languageCode)
        val max216 = maxUtf8TextBytesForChip(888, languageCode)

        val detMax = detectedTagUsableBytes?.takeIf { it > 0 }?.let { maxUtf8TextBytesForChip(it, languageCode) }
        val detRem = detMax?.let { it - textUtf8Bytes }

        return NdefTextCapacitySummary(
            currentTextUtf8Bytes = textUtf8Bytes,
            totalType2TlvBytes = budget,
            detectedTagNameZh = detectedTagNameZh?.takeIf { it.isNotBlank() && detMax != null },
            detectedTagUsableBytes = detectedTagUsableBytes?.takeIf { it > 0 },
            detectedTagMaxTextBytes = detMax,
            detectedTagRemainingTextBytes = detRem,
            detectedTagMaxChineseChars = detMax?.div(3),
            detectedTagRemainingChineseChars = detRem?.let { if (it >= 0) it / 3 else -((-it + 2) / 3) },
            ntag213MaxTextBytes = max213,
            ntag213RemainingTextBytes = max213 - textUtf8Bytes,
            ntag213MaxChineseChars = max213 / 3,
            ntag215MaxTextBytes = max215,
            ntag215RemainingTextBytes = max215 - textUtf8Bytes,
            ntag215MaxChineseChars = max215 / 3,
            ntag216MaxTextBytes = max216,
            ntag216RemainingTextBytes = max216 - textUtf8Bytes,
            ntag216MaxChineseChars = max216 / 3
        )
    }

    /** 在贴卡前实时精确评估待写入记录列表的编码体积及各型号芯片剩余字节数 */
    fun estimateBudget(records: List<NdefRecordModel>): NdefBudgetReport {
        if (records.isEmpty()) {
            return NdefBudgetReport(0, 3, 0, CHIP_CAPACITIES.map { ChipCapacityFitItem(it.first, it.second, true, it.second - 3) })
        }
        val rawBytes = NdefCodec.encodeModelsToNdefBytes(records).size
        val tlvOverhead = if (rawBytes < 0xFF) 3 else 5 // 0x03 + Len(1|3) + 0xFE
        val totalType2Bytes = rawBytes + tlvOverhead
        val fits = CHIP_CAPACITIES.map { (name, cap) ->
            ChipCapacityFitItem(
                chipNameZh = name,
                usableBytes = cap,
                fits = totalType2Bytes <= cap,
                remainingOrOverflowBytes = cap - totalType2Bytes
            )
        }
        return NdefBudgetReport(
            rawNdefBytes = rawBytes,
            type2TlvTotalBytes = totalType2Bytes,
            recordCount = records.size,
            chipCompatibility = fits
        )
    }
}

object EncryptedNdefNoteCodec {
    private const val DOMAIN = "nfctoolbox.cn"
    private const val TYPE = "encnote"
    private val MAGIC = byteArrayOf(0x45, 0x4E, 0x30, 0x31) // "EN01"
    private const val ITERATIONS = 32_768

    /** 将敏感备忘/密码/门锁口令使用 AES-256-GCM 离线加密封装为标准 External NDEF 记录写入物理标签（支持任意长度 ≥ 1 字符的口令） */
    fun buildEncryptedSecretRecord(secretPlainText: String, password: String, publicHintZh: String = "加密私密胶囊"): NdefRecordModel.ExternalType {
        require(secretPlainText.isNotEmpty()) { "请输入要加密的私密正文内容" }
        require(password.isNotEmpty()) { "请输入加密口令（不限位数）" }
        val rng = SecureRandom()
        val salt = ByteArray(12).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val key = deriveKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        val hintBytes = publicHintZh.take(32).toByteArray(StandardCharsets.UTF_8)
        cipher.updateAAD(hintBytes)
        val cipherBytes = cipher.doFinal(secretPlainText.toByteArray(StandardCharsets.UTF_8))

        val payload = ByteArrayOutputStream().apply {
            write(MAGIC)
            write(hintBytes.size and 0xFF)
            write(hintBytes)
            write(salt)
            write(iv)
            write(cipherBytes)
        }.toByteArray()

        return NdefRecordModel.ExternalType(
            domain = DOMAIN,
            type = TYPE,
            payloadHexOrUtf8 = payload.toHexString(),
            isHex = true
        )
    }

    /** 从标签读取到的 ExternalType 记录中提取公开提示并校验口令解密原文 */
    fun decryptSecretRecord(record: NdefRecordModel.ExternalType, password: String): Result<Pair<String, String>> = runCatching {
        require(record.domain.equals(DOMAIN, true) && record.type.equals(TYPE, true)) { "非受支持的私密加密胶囊记录" }
        val bytes = if (record.isHex) record.payloadHexOrUtf8.hexToByteArray()
        else record.payloadHexOrUtf8.toByteArray(StandardCharsets.ISO_8859_1)

        require(bytes.size > 4 + 1 + 12 + 12 + 16 && bytes.copyOfRange(0, 4).contentEquals(MAGIC)) { "加密胶囊载荷损坏" }
        val hintLen = bytes[4].toInt() and 0xFF
        var cursor = 5
        val hintBytes = bytes.copyOfRange(cursor, cursor + hintLen); cursor += hintLen
        val salt = bytes.copyOfRange(cursor, cursor + 12); cursor += 12
        val iv = bytes.copyOfRange(cursor, cursor + 12); cursor += 12
        val cipherBytes = bytes.copyOfRange(cursor, bytes.size)

        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        cipher.updateAAD(hintBytes)
        val plain = runCatching { cipher.doFinal(cipherBytes) }.getOrElse { error("解密失败：口令错误或胶囊数据已被篡改") }
        String(hintBytes, StandardCharsets.UTF_8) to String(plain, StandardCharsets.UTF_8)
    }

    /** 提取加密胶囊内的公开提示语（无需输入口令即可安全预览） */
    fun extractPublicHint(record: NdefRecordModel.ExternalType): String? = runCatching {
        if (!record.domain.equals(DOMAIN, true) || !record.type.equals(TYPE, true)) return null
        val bytes = if (record.isHex) record.payloadHexOrUtf8.hexToByteArray()
        else record.payloadHexOrUtf8.toByteArray(StandardCharsets.ISO_8859_1)
        if (bytes.size <= 5 || !bytes.copyOfRange(0, 4).contentEquals(MAGIC)) return null
        val hintLen = bytes[4].toInt() and 0xFF
        if (5 + hintLen > bytes.size) return null
        String(bytes, 5, hintLen, StandardCharsets.UTF_8)
    }.getOrNull()

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val algo = runCatching { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256") }
            .getOrElse { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1") }
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        val raw = algo.generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }
}
