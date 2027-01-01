package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.TagFamily
import cn.nfctoolbox.model.TagInspectionReport
import cn.nfctoolbox.nfc.TagHandle
import kotlinx.serialization.Serializable
import java.security.SecureRandom

/**
 * Gen4 — Ultimate Magic Card (GTU / UMC `0xCF` 协议) 全功能配置与读写引擎
 *
 * 100% 对齐 MTools BLE「Gen4 GUI — Ultimate Magic Card」全部配置项与 Lab401 / Proxmark3 官方 `0xCF` 规范：
 * - Mifare 类型：`Classic` (`0x00`) / `Ultralight` (`0x01`) / `DESFire` (ISO14443-4 `SAK=0x20` + `ATS`)
 * - UID 长度：`4 Bytes` (`0x00`) / `7 Bytes` (`0x01`) / `10 Bytes` (`0x02`)
 * - Ultralight 子模式：`UL EV1` (`0x00`) / `NTAG` (`0x01`) / `UL-C` (`0x02`) / `UL` (`0x03`)
 * - Shadow 影子模式：`OFF` (`0x00` 预写底包) / `ON` (`0x01` 断电恢复) / `Ignore` (`0x03` 高速忽略) / `Disabled` (`0x02` 普通卡)
 * - 参数字段：`UID` / `SAK` / `ATQA` / `ATS` / `Factory Info` / `Block 0 Writable` / `Password` / `Blocks Count`
 * - 跨硬件无缝执行：同时兼容手机内置 NFC (`AndroidTagHandle` `NfcA`) 与外接 532 / 532Pro / 122 / 654 / ChameleonUltra / GP3 (`ExternalReaderTagHandle`)
 * - 严守「0 内置密钥/密码」红线：源码绝不预置任何默认卡片后门密码，100% 由用户输入传入！
 */
@Serializable
enum class Gen4MifareFamily(val labelEn: String, val labelZh: String, val ulProtocolByte: Int) {
    CLASSIC("Classic", "MIFARE Classic (S50 / S70 / Mini)", 0x00),
    ULTRALIGHT("Ultralight", "MIFARE Ultralight / NTAG21x", 0x01),
    DESFIRE("DESFire", "MIFARE DESFire / ISO14443-4 CPU 模拟", 0x00)
}

@Serializable
enum class Gen4UidLength(val labelEn: String, val byteCount: Int, val codeByte: Int) {
    BYTES_4("4 Bytes", 4, 0x00),
    BYTES_7("7 Bytes", 7, 0x01),
    BYTES_10("10 Bytes", 10, 0x02)
}

@Serializable
enum class Gen4UltralightSubMode(val labelEn: String, val labelZh: String, val codeByte: Int) {
    UL_EV1("UL EV1", "MIFARE Ultralight EV1", 0x00),
    NTAG("NTAG", "NXP NTAG210 / 212 / 213 / 215 / 216", 0x01),
    UL_C("UL-C", "MIFARE Ultralight C (3DES)", 0x02),
    UL("UL", "标准 MIFARE Ultralight", 0x03)
}

@Serializable
enum class Gen4ShadowMode(val labelEn: String, val labelZh: String, val codeByte: Int) {
    OFF("OFF", "预写模式 (Shadow Pre-write：写入断电恢复底包)", 0x00),
    ON("ON", "恢复模式 (Restore：离场断电后自动还原底包防刷死)", 0x01),
    IGNORE("Ignore", "忽略高速模式 (High-speed R/W：跳过影子层高速读写)", 0x03),
    DISABLED("Disabled", "禁用影子 (作为常规可读写卡运行)", 0x02)
}

@Serializable
enum class Gen4AtqaByteOrder(val labelZh: String) {
    /** Android `NfcA.atqa` / MTools BLE 线序（如 M1 1K 4B = `0400`，7B = `4400`，DESFire = `4403`） */
    WIRE_MTOOLS_ORDER("MTools / Android 线序 (如 0400 / 4400)"),
    /** Proxmark3 人类阅读大端序（如 M1 1K 4B = `0004`，7B = `0044`，DESFire = `0344`） */
    PM3_DISPLAY_ORDER("Proxmark3 显示序 (如 0004 / 0044)")
}

@Serializable
data class Gen4GuiConfigRequest(
    val mifareFamily: Gen4MifareFamily = Gen4MifareFamily.CLASSIC,
    val uidLength: Gen4UidLength = Gen4UidLength.BYTES_4,
    val ultralightSubMode: Gen4UltralightSubMode = Gen4UltralightSubMode.NTAG,
    val shadowMode: Gen4ShadowMode = Gen4ShadowMode.OFF,
    val uidHex: String = "",
    val sakHex: String = "08",
    val atqaHex: String = "0400",
    val atqaByteOrder: Gen4AtqaByteOrder = Gen4AtqaByteOrder.WIRE_MTOOLS_ORDER,
    val atsHex: String = "",
    val factoryInfoHex: String = "",
    val block0Writable: Boolean = false,
    /** 用户自行输入的 4 字节（8 位 Hex）Gen4 后门密码；严禁在代码内置默认密码 */
    val password4Hex: String = "",
    /** 总可读/写块数（如 M1 1K = 64 -> maxBlock 0x3F；M1 4K = 256 -> 0xFF；M1 Mini = 20 -> 0x13） */
    val blocksCount: Int = 64,
    /** 可选：Ultralight/NTAG 模式下同步烧录 8B GET_VERSION (如 NTAG215 = `0004040201001103`) */
    val optionalUlVersion8Hex: String = "",
    /** 可选：同步烧录 32B NXP ECC 签名数据 (64 位 Hex) */
    val optionalSignature32Hex: String = ""
)

@Serializable
data class Gen4CardReadbackInfo(
    val firmwareRevisionHex: String,
    val rawConfigHex: String,
    val mifareFamily: Gen4MifareFamily,
    val uidLength: Gen4UidLength,
    val ultralightSubMode: Gen4UltralightSubMode,
    val shadowMode: Gen4ShadowMode,
    val uidHex: String,
    val sakHex: String,
    val atqaWireHex: String,
    val atsHex: String,
    val factoryInfoHex: String,
    val blocksCount: Int,
    val ulVersion8Hex: String = "",
    val summaryZh: String
)

@Serializable
data class Gen4ExecutionReport(
    val executedSteps: List<String>,
    val cliEquivalentCommands: List<String>,
    val finalBlock0Hex: String,
    val summaryZh: String
)

object Gen4UltimateMagicEngine {

    private val secureRandom = SecureRandom()

    /** 校验用户输入的 4 字节（8 位 Hex）Gen4 后门密码（0 内置密码，完全由用户提供） */
    fun requireValidGen4Password(password4Hex: String): String {
        val clean = HexUtils.cleanHex(password4Hex)
        require(clean.length == 8 && HexUtils.isValidHex(clean)) {
            "请先输入 4 字节（8 位十六进制）Gen4 魔术卡密码（本项目遵循 0 内置密码原则，不预置任何默认密码）"
        }
        return clean
    }

    /** 随机生成符合 ISO/IEC 14443-3 防冲突规范的 4B / 7B / 10B UID（严禁 4B 首字节为级联标志 0x88） */
    fun generateRandomValidUidHex(uidLength: Gen4UidLength): String {
        val raw = ByteArray(uidLength.byteCount)
        secureRandom.nextBytes(raw)
        when (uidLength) {
            Gen4UidLength.BYTES_4 -> {
                if (raw[0] == 0x88.toByte() || raw[0] == 0x00.toByte()) {
                    raw[0] = 0xA4.toByte()
                }
            }
            Gen4UidLength.BYTES_7, Gen4UidLength.BYTES_10 -> {
                // 7B / 10B 双级/三级防冲突卡通常首字节为厂商代码（如 NXP = 0x04），且 byte[3] 不能导致 CT 冲突
                raw[0] = 0x04
                if (raw[3] == 0x88.toByte()) raw[3] = 0x89.toByte()
            }
        }
        return raw.toHexString()
    }

    /** 根据用户在 Gen4 GUI 切换的卡类型 / UID 长度 / UL 子类型，智能推荐标准 SAK / ATQA / ATS / Blocks Count */
    fun recommendPreset(
        current: Gen4GuiConfigRequest,
        prefer4kWhenClassic: Boolean = false
    ): Gen4GuiConfigRequest {
        return when (current.mifareFamily) {
            Gen4MifareFamily.CLASSIC -> {
                val atqa = when (current.uidLength) {
                    Gen4UidLength.BYTES_4 -> if (prefer4kWhenClassic) "0200" else "0400"
                    Gen4UidLength.BYTES_7 -> if (prefer4kWhenClassic) "4200" else "4400"
                    Gen4UidLength.BYTES_10 -> if (prefer4kWhenClassic) "8200" else "8400"
                }
                val sak = if (prefer4kWhenClassic) "18" else "08"
                val blocks = if (prefer4kWhenClassic) 256 else 64
                current.copy(
                    sakHex = sak,
                    atqaHex = atqa,
                    atqaByteOrder = Gen4AtqaByteOrder.WIRE_MTOOLS_ORDER,
                    atsHex = "",
                    blocksCount = blocks
                )
            }
            Gen4MifareFamily.ULTRALIGHT -> {
                val defaultVer = when (current.ultralightSubMode) {
                    Gen4UltralightSubMode.UL_EV1 -> "0004030101000E03" // UL EV1 128B
                    Gen4UltralightSubMode.NTAG -> "0004040201001103"   // NTAG215
                    Gen4UltralightSubMode.UL_C, Gen4UltralightSubMode.UL -> ""
                }
                val blocks = when (current.ultralightSubMode) {
                    Gen4UltralightSubMode.UL -> 16
                    Gen4UltralightSubMode.UL_C -> 48
                    Gen4UltralightSubMode.UL_EV1, Gen4UltralightSubMode.NTAG -> 252
                }
                current.copy(
                    uidLength = Gen4UidLength.BYTES_7,
                    sakHex = "00",
                    atqaHex = "4400",
                    atqaByteOrder = Gen4AtqaByteOrder.WIRE_MTOOLS_ORDER,
                    atsHex = "",
                    blocksCount = blocks,
                    optionalUlVersion8Hex = defaultVer
                )
            }
            Gen4MifareFamily.DESFIRE -> {
                current.copy(
                    uidLength = Gen4UidLength.BYTES_7,
                    sakHex = "20",
                    atqaHex = "4403",
                    atqaByteOrder = Gen4AtqaByteOrder.WIRE_MTOOLS_ORDER,
                    atsHex = current.atsHex.ifBlank { "7577810280" },
                    blocksCount = 64
                )
            }
        }
    }

    /** 一键从最近读取的原卡体检报告 (`TagInspectionReport`) 提取 UID / SAK / ATQA / ATS / 块数回填 Gen4 GUI */
    fun populateFromInspectionReport(
        report: TagInspectionReport,
        existingPassword4Hex: String = ""
    ): Gen4GuiConfigRequest {
        val cleanUid = HexUtils.cleanHex(report.uidHex)
        val uidLen = when (cleanUid.length) {
            14 -> Gen4UidLength.BYTES_7
            20 -> Gen4UidLength.BYTES_10
            else -> Gen4UidLength.BYTES_4
        }
        val family = when (report.tagFamily) {
            TagFamily.MIFARE_ULTRALIGHT,
            TagFamily.MIFARE_ULTRALIGHT_C,
            TagFamily.MIFARE_ULTRALIGHT_EV1,
            TagFamily.NTAG_210,
            TagFamily.NTAG_212,
            TagFamily.NTAG_213,
            TagFamily.NTAG_215,
            TagFamily.NTAG_216 -> Gen4MifareFamily.ULTRALIGHT
            TagFamily.MIFARE_DESFIRE,
            TagFamily.ISO_DEP_SMARTCARD,
            TagFamily.CHINA_TRANSIT_CPU,
            TagFamily.CHINA_BANK_UPAY -> Gen4MifareFamily.DESFIRE
            else -> Gen4MifareFamily.CLASSIC
        }
        val ulSub = when (report.tagFamily) {
            TagFamily.MIFARE_ULTRALIGHT_EV1 -> Gen4UltralightSubMode.UL_EV1
            TagFamily.MIFARE_ULTRALIGHT_C -> Gen4UltralightSubMode.UL_C
            TagFamily.MIFARE_ULTRALIGHT -> Gen4UltralightSubMode.UL
            else -> Gen4UltralightSubMode.NTAG
        }
        val cleanSak = HexUtils.cleanHex(report.sakHex.orEmpty()).takeLast(2).padStart(2, '0').ifBlank { "08" }
        val cleanAtqa = HexUtils.cleanHex(report.atqaHex.orEmpty()).padStart(4, '0').take(4).ifBlank { "0400" }
        val cleanAts = HexUtils.cleanHex(report.atsHex.orEmpty())
        val blocks = report.memoryInfo?.blockOrPageCount?.takeIf { it in 1..256 } ?: 64
        return Gen4GuiConfigRequest(
            mifareFamily = family,
            uidLength = uidLen,
            ultralightSubMode = ulSub,
            shadowMode = Gen4ShadowMode.OFF,
            uidHex = cleanUid,
            sakHex = cleanSak,
            atqaHex = cleanAtqa,
            atqaByteOrder = Gen4AtqaByteOrder.WIRE_MTOOLS_ORDER,
            atsHex = if ((cleanSak.toIntOrNull(16) ?: 0) and 0x20 != 0 && cleanAts.isBlank()) "7577810280" else cleanAts,
            factoryInfoHex = "1122334455667788",
            block0Writable = false,
            password4Hex = existingPassword4Hex,
            blocksCount = blocks,
            optionalUlVersion8Hex = "",
            optionalSignature32Hex = HexUtils.cleanHex(report.originalitySignatureHex.orEmpty())
        )
    }

    /**
     * 组装 Classic / DESFire 模式下的完整 16 字节 Block 0：
     * - 4B UID: `[UID 4B][BCC 1B][SAK 1B][ATQA 2B][FactoryInfo 8B]`
     * - 7B UID: `[UID 7B][SAK 1B][ATQA 2B][FactoryInfo 前 6B]`（注：Gen4 固件在 7B/10B 模式下读取前 7/10 字节做双/三级防冲突）
     * - 10B UID: `[UID 10B][SAK 1B][ATQA 2B][FactoryInfo 前 3B]`
     */
    fun assembleClassicBlock0(
        uidBytes: ByteArray,
        sakByte: Byte,
        atqaWire2Bytes: ByteArray,
        factoryInfoBytes: ByteArray
    ): ByteArray {
        require(atqaWire2Bytes.size == 2) { "ATQA 必须为 2 字节" }
        val paddedFactory = ByteArray(8) { idx ->
            if (idx < factoryInfoBytes.size) factoryInfoBytes[idx] else 0x00
        }
        return when (uidBytes.size) {
            4 -> {
                val bcc = HexUtils.computeBcc(uidBytes)
                uidBytes + byteArrayOf(bcc, sakByte) + atqaWire2Bytes + paddedFactory
            }
            7 -> {
                uidBytes + byteArrayOf(sakByte) + atqaWire2Bytes + paddedFactory.copyOfRange(0, 6)
            }
            10 -> {
                uidBytes + byteArrayOf(sakByte) + atqaWire2Bytes + paddedFactory.copyOfRange(0, 3)
            }
            else -> error("Gen4 UID 长度仅支持 4 / 7 / 10 字节（当前 ${uidBytes.size} 字节）")
        }
    }

    /**
     * 组装 Ultralight / NTAG 模式下的前 3 页 (Pages 0..2, 每页 4 字节)：
     * - Page 0: `[UID0, UID1, UID2, BCC0]`，其中 `BCC0 = 0x88 ^ UID0 ^ UID1 ^ UID2`
     * - Page 1: `[UID3, UID4, UID5, UID6]`
     * - Page 2: `[BCC1, Internal(0x48), Lock0(0x00), Lock1(0x00)]`，其中 `BCC1 = UID3 ^ UID4 ^ UID5 ^ UID6`
     */
    fun assembleUltralightUidPages(uid7Bytes: ByteArray, internalByte: Byte = 0x48): List<ByteArray> {
        require(uid7Bytes.size == 7) { "Ultralight / NTAG 模式 UID 必须为 7 字节 (14 位 Hex)" }
        val bcc0 = (0x88 xor (uid7Bytes[0].toInt() and 0xFF) xor (uid7Bytes[1].toInt() and 0xFF) xor (uid7Bytes[2].toInt() and 0xFF)).toByte()
        val bcc1 = ((uid7Bytes[3].toInt() and 0xFF) xor (uid7Bytes[4].toInt() and 0xFF) xor (uid7Bytes[5].toInt() and 0xFF) xor (uid7Bytes[6].toInt() and 0xFF)).toByte()
        val page0 = byteArrayOf(uid7Bytes[0], uid7Bytes[1], uid7Bytes[2], bcc0)
        val page1 = byteArrayOf(uid7Bytes[3], uid7Bytes[4], uid7Bytes[5], uid7Bytes[6])
        val page2 = byteArrayOf(bcc1, internalByte, 0x00, 0x00)
        return listOf(page0, page1, page2)
    }

    /**
     * 将当前 Gen4 GUI 配置实时转换为等效的 CLI 终端指令列表（支持 MTools `CLI <-> GUI` 双向联动预览！）
     */
    fun previewCliCommands(req: Gen4GuiConfigRequest): List<String> {
        val pwd = HexUtils.cleanHex(req.password4Hex).ifBlank { "<PASSWORD_8HEX>" }
        val cleanSak = HexUtils.cleanHex(req.sakHex).padStart(2, '0').takeLast(2)
        val wireAtqa = resolveWireAtqaHex(req.atqaHex, req.atqaByteOrder)
        val cleanAts = HexUtils.cleanHex(req.atsHex)
        val atsPayload = if (cleanAts.isEmpty()) "00" else "%02X%s".format(cleanAts.length / 2, cleanAts)
        val maxBlkHex = "%02X".format((req.blocksCount - 1).coerceIn(0, 255))
        val b0Mode = if (req.block0Writable) "00" else "01"

        return buildList {
            add("hf 14a raw -s -c CF${pwd}69%02X".format(req.mifareFamily.ulProtocolByte))
            if (req.mifareFamily == Gen4MifareFamily.ULTRALIGHT) {
                add("hf 14a raw -s -c CF${pwd}6A%02X".format(req.ultralightSubMode.codeByte))
            }
            add("hf 14a raw -s -c CF${pwd}68%02X".format(req.uidLength.codeByte))
            add("hf 14a raw -s -c CF${pwd}34$atsPayload")
            add("hf 14a raw -s -c CF${pwd}35${wireAtqa}${cleanSak}")
            add("hf 14a raw -s -c CF${pwd}6B$maxBlkHex")
            add("hf 14a raw -s -c CF${pwd}CF$b0Mode")
            val cleanUid = HexUtils.cleanHex(req.uidHex)
            if (cleanUid.length in setOf(8, 14, 20) && HexUtils.isValidHex(cleanUid)) {
                if (req.mifareFamily == Gen4MifareFamily.ULTRALIGHT && cleanUid.length == 14) {
                    val pages = assembleUltralightUidPages(cleanUid.hexToByteArray())
                    add("hf 14a raw -s -c A200${pages[0].toHexString()}")
                    add("hf 14a raw -s -c A201${pages[1].toHexString()}")
                    add("hf 14a raw -s -c A202${pages[2].toHexString()}")
                } else {
                    val factoryBytes = HexUtils.cleanHex(req.factoryInfoHex).let {
                        if (it.isNotEmpty() && it.length % 2 == 0 && HexUtils.isValidHex(it)) it.hexToByteArray() else ByteArray(8)
                    }
                    val b0 = assembleClassicBlock0(
                        uidBytes = cleanUid.hexToByteArray(),
                        sakByte = cleanSak.toInt(16).toByte(),
                        atqaWire2Bytes = wireAtqa.hexToByteArray(),
                        factoryInfoBytes = factoryBytes
                    )
                    add("hf 14a raw -s -c CF${pwd}CD00${b0.toHexString()}")
                }
            }
            add("hf 14a raw -s -c CF${pwd}32%02X".format(req.shadowMode.codeByte))
        }
    }

    /** 探测当前贴卡是否为支持 `0xCF` 协议的 Gen4 Ultimate Magic Card（需传入用户配置的 4 字节密码） */
    fun probeGen4Version(tag: TagHandle, password4Hex: String): Result<String> = runCatching {
        val pwd = requireValidGen4Password(password4Hex)
        val nfcA = tag.nfcA() ?: error("当前标签不支持 ISO14443-A (NfcA) 底层射频指令")
        nfcA.connect()
        try {
            val rx = nfcA.transceive("CF${pwd}CC".hexToByteArray())
            require(rx.isNotEmpty()) { "Gen4 版本查询无响应（非 Gen4 卡或后门密码不匹配）" }
            rx.toHexString()
        } finally {
            runCatching { nfcA.close() }
        }
    }

    /** 读取卡片当前 Gen4 完整 30/32 字节硬件配置 (`CF <pwd> C6` + `CF <pwd> CC` + Block 0) */
    fun readGen4Config(tag: TagHandle, password4Hex: String): Result<Gen4CardReadbackInfo> = runCatching {
        val pwd = requireValidGen4Password(password4Hex)
        val nfcA = tag.nfcA() ?: error("当前标签不支持 ISO14443-A (NfcA) 底层射频指令")
        nfcA.connect()
        try {
            val verHex = runCatching { nfcA.transceive("CF${pwd}CC".hexToByteArray()).toHexString() }.getOrDefault("")
            val cfgBytes = nfcA.transceive("CF${pwd}C6".hexToByteArray())
            require(cfgBytes.size >= 30) {
                "读取 Gen4 配置长度不足（返回 ${cfgBytes.size} 字节：${cfgBytes.toHexString()}），请确认卡片为 Gen4 Ultimate Magic Card 且 4 字节密码正确"
            }
            val ulProto = cfgBytes[0].toInt() and 0xFF
            val uidLenCode = cfgBytes[1].toInt() and 0xFF
            val shadowCode = cfgBytes[6].toInt() and 0xFF
            val atsLen = (cfgBytes[7].toInt() and 0xFF).coerceIn(0, 16)
            val atsHex = if (atsLen == 0) "" else cfgBytes.copyOfRange(8, 8 + atsLen).toHexString()
            val atqaWireBytes = cfgBytes.copyOfRange(24, 26)
            val sakByte = cfgBytes[26].toInt() and 0xFF
            val ulSubCode = cfgBytes[27].toInt() and 0xFF
            val maxRwBlk = if (cfgBytes.size >= 29) (cfgBytes[28].toInt() and 0xFF) else 0x3F

            val uidLength = Gen4UidLength.entries.firstOrNull { it.codeByte == uidLenCode } ?: Gen4UidLength.BYTES_4
            val ulSubMode = Gen4UltralightSubMode.entries.firstOrNull { it.codeByte == ulSubCode } ?: Gen4UltralightSubMode.NTAG
            val shadowMode = when (shadowCode) {
                0x00 -> Gen4ShadowMode.OFF
                0x01, 0x04 -> Gen4ShadowMode.ON
                0x03 -> Gen4ShadowMode.IGNORE
                else -> Gen4ShadowMode.DISABLED
            }
            val family = when {
                ulProto == 0x01 -> Gen4MifareFamily.ULTRALIGHT
                (sakByte and 0x20) != 0 && sakByte != 0x08 && sakByte != 0x18 -> Gen4MifareFamily.DESFIRE
                else -> Gen4MifareFamily.CLASSIC
            }

            var uidHex = ""
            var factoryHex = ""
            var ulVerHex = ""
            if (ulProto == 0x01) {
                val p0To3 = runCatching { nfcA.transceive(byteArrayOf(0x30, 0x00)) }.getOrNull()
                if (p0To3 != null && p0To3.size >= 8) {
                    uidHex = (p0To3.copyOfRange(0, 3) + p0To3.copyOfRange(4, 8)).toHexString()
                }
                val verPages = runCatching { nfcA.transceive(byteArrayOf(0x30, 0xFA.toByte())) }.getOrNull()
                if (verPages != null && verPages.size >= 8) {
                    ulVerHex = verPages.copyOfRange(0, 8).toHexString()
                }
            } else {
                val b0 = runCatching { nfcA.transceive("CF${pwd}CE00".hexToByteArray()) }.getOrNull()
                if (b0 != null && b0.size >= 16) {
                    uidHex = b0.copyOfRange(0, uidLength.byteCount).toHexString()
                    factoryHex = b0.copyOfRange(8, 16).toHexString()
                }
            }

            val sakHex = "%02X".format(sakByte)
            val atqaWireHex = atqaWireBytes.toHexString()
            val blocksCount = maxRwBlk + 1
            Gen4CardReadbackInfo(
                firmwareRevisionHex = verHex,
                rawConfigHex = cfgBytes.toHexString(),
                mifareFamily = family,
                uidLength = uidLength,
                ultralightSubMode = ulSubMode,
                shadowMode = shadowMode,
                uidHex = uidHex,
                sakHex = sakHex,
                atqaWireHex = atqaWireHex,
                atsHex = atsHex,
                factoryInfoHex = factoryHex,
                blocksCount = blocksCount,
                ulVersion8Hex = ulVerHex,
                summaryZh = "Gen4 配置读取成功：类型=${family.labelEn} | UID($uidHex, ${uidLength.labelEn}) | SAK=$sakHex | ATQA=$atqaWireHex | Shadow=${shadowMode.labelEn} | 块上限=$blocksCount"
            )
        } finally {
            runCatching { nfcA.close() }
        }
    }

    /**
     * 一键执行 Gen4 GUI 全套配置烧录（包含防变砖安全拦截）：
     * - 严禁 `SAK` bit 2 (`0x04`) 被置位（会导致读卡器误判尚未完成防冲突级联而永远选不中卡）
     * - 严禁 `ATQA` 线序首字节为 `0x40`（`4000` / PM3 `0040` 会导致卡片防冲突静默失联）
     * - 当 `SAK` 包含 ISO14443-4 标志位 (`0x20`，如 `SAK=20` 或 `SAK=28`) 时，强制要求非空 `ATS` 同步下发，杜绝 RATS 死锁！
     */
    fun executeGen4GuiConfig(
        tag: TagHandle,
        req: Gen4GuiConfigRequest
    ): Result<Gen4ExecutionReport> = runCatching {
        val pwd = requireValidGen4Password(req.password4Hex)

        // 1. 严格校验全部参数与防变砖规则
        val cleanSak = HexUtils.cleanHex(req.sakHex)
        require(cleanSak.length == 2 && HexUtils.isValidHex(cleanSak)) { "SAK 必须为 1 字节（2 位十六进制，例如 08 / 18 / 00 / 20）" }
        val sakInt = cleanSak.toInt(16)
        require((sakInt and 0x04) == 0) {
            "高危拦截：切勿将 SAK 的第 3 位设为 1（如 SAK=04），该标志代表防冲突级联未完成，写入后卡片将无法被选卡激活！"
        }

        val wireAtqaHex = resolveWireAtqaHex(req.atqaHex, req.atqaByteOrder)
        val wireAtqaBytes = wireAtqaHex.hexToByteArray()
        require(!(wireAtqaBytes[0] == 0x40.toByte() && wireAtqaBytes[1] == 0x00.toByte())) {
            "高危拦截：ATQA 线序 4000（PM3 显示 00 40）会导致 Gen4 卡片彻底停止防冲突应答！"
        }

        val cleanAts = HexUtils.cleanHex(req.atsHex)
        require(cleanAts.length % 2 == 0 && cleanAts.length <= 32 && (cleanAts.isEmpty() || HexUtils.isValidHex(cleanAts))) {
            "ATS 必须为 0~16 字节偶数位十六进制字符串（不含末尾 2 字节 CRC，硬件会自动附加）"
        }
        if ((sakInt and 0x20) != 0 || req.mifareFamily == Gen4MifareFamily.DESFIRE) {
            require(cleanAts.isNotEmpty()) {
                "高危拦截：当启用 DESFire 或 SAK 含 ISO14443-4 位（如 SAK=20 / 28）时，必须填写非空 ATS（例如 7577810280），否则读卡器发送 RATS 时卡片会卡死！"
            }
        }

        require(req.blocksCount in 1..256) { "Blocks Count 必须在 1 ~ 256 之间（当前 ${req.blocksCount}）" }
        val maxRwBlockByte = (req.blocksCount - 1) and 0xFF

        val cleanUid = HexUtils.cleanHex(req.uidHex)
        val expectedUidHexLen = if (req.mifareFamily == Gen4MifareFamily.ULTRALIGHT) 14 else req.uidLength.byteCount * 2
        if (cleanUid.isNotEmpty()) {
            require(cleanUid.length == expectedUidHexLen && HexUtils.isValidHex(cleanUid)) {
                "当前模式下 UID 长度必须为 ${expectedUidHexLen / 2} 字节（$expectedUidHexLen 位 Hex，当前输入 ${cleanUid.length} 位）"
            }
            if (cleanUid.length == 8) {
                require(!cleanUid.startsWith("88")) { "4 字节 UID 首字节禁止为级联标签 0x88，否则读卡器防冲突将失败！" }
            }
        }

        val cleanFactory = HexUtils.cleanHex(req.factoryInfoHex)
        require(cleanFactory.isEmpty() || (cleanFactory.length <= 16 && cleanFactory.length % 2 == 0 && HexUtils.isValidHex(cleanFactory))) {
            "Factory Info 必须为不超过 8 字节（16 位 Hex）的偶数位十六进制字符串"
        }

        // 2. 建立底层 NfcA 会话并顺序下发指令
        val nfcA = tag.nfcA() ?: error("当前标签不支持 ISO14443-A (NfcA) 射频透传")
        val steps = mutableListOf<String>()
        var writtenBlock0Hex = ""

        fun reselectSessionIfNeeded() {
            runCatching { nfcA.close() }
            nfcA.connect()
        }

        nfcA.connect()
        try {
            // (a) 切换协议族：00 = Classic/DESFire, 01 = Ultralight/NTAG
            val protoCmd = "CF${pwd}69%02X".format(req.mifareFamily.ulProtocolByte)
            nfcA.transceive(protoCmd.hexToByteArray())
            steps += "协议模式 -> ${req.mifareFamily.labelEn} (`69 %02X`)".format(req.mifareFamily.ulProtocolByte)

            // (b) 若为 Ultralight 协议，下发子类型：00=UL EV1, 01=NTAG, 02=UL-C, 03=UL
            if (req.mifareFamily == Gen4MifareFamily.ULTRALIGHT) {
                reselectSessionIfNeeded()
                val ulModeCmd = "CF${pwd}6A%02X".format(req.ultralightSubMode.codeByte)
                nfcA.transceive(ulModeCmd.hexToByteArray())
                steps += "Ultralight 子模式 -> ${req.ultralightSubMode.labelEn} (`6A %02X`)".format(req.ultralightSubMode.codeByte)
            }

            // (c) 配置 UID 长度：00=4B, 01=7B, 02=10B
            reselectSessionIfNeeded()
            val effectiveUidLen = if (req.mifareFamily == Gen4MifareFamily.ULTRALIGHT) Gen4UidLength.BYTES_7 else req.uidLength
            val uidLenCmd = "CF${pwd}68%02X".format(effectiveUidLen.codeByte)
            nfcA.transceive(uidLenCmd.hexToByteArray())
            steps += "UID 长度 -> ${effectiveUidLen.labelEn} (`68 %02X`)".format(effectiveUidLen.codeByte)

            // (d) 先配置 ATS（必须在设置 SAK=20/28 之前激活 ATS！）
            reselectSessionIfNeeded()
            val atsPayload = if (cleanAts.isEmpty()) "00" else "%02X%s".format(cleanAts.length / 2, cleanAts)
            nfcA.transceive("CF${pwd}34$atsPayload".hexToByteArray())
            steps += if (cleanAts.isEmpty()) "ATS -> 已关闭 (`34 00`)" else "ATS -> 已启用 (${cleanAts.length / 2}B: `$cleanAts`)"

            // (e) 配置 ATQA + SAK
            reselectSessionIfNeeded()
            nfcA.transceive("CF${pwd}35${wireAtqaHex}${cleanSak}".hexToByteArray())
            steps += "ATQA/SAK -> ATQA=`$wireAtqaHex`, SAK=`$cleanSak` (`35`)"

            // (f) 配置最大可读写块数上限
            reselectSessionIfNeeded()
            nfcA.transceive("CF${pwd}6B%02X".format(maxRwBlockByte).hexToByteArray())
            steps += "块上限 -> ${req.blocksCount} 块 (MaxBlk=`0x%02X`)".format(maxRwBlockByte)

            // (g) 配置 Block 0 Writable 直接写开关 (`CF <pwd> CF <00=开启 | 01=锁死>`)
            reselectSessionIfNeeded()
            val b0Flag = if (req.block0Writable) 0x00 else 0x01
            nfcA.transceive("CF${pwd}CF%02X".format(b0Flag).hexToByteArray())
            steps += "Block 0 直写 -> ${if (req.block0Writable) "开启 (兼容 CUID 写卡器)" else "关闭 (过防火墙防探测)"} (`CF %02X`)".format(b0Flag)

            // (h) 写入 UID 与厂商块 / UL 页
            if (cleanUid.isNotEmpty()) {
                reselectSessionIfNeeded()
                if (req.mifareFamily == Gen4MifareFamily.ULTRALIGHT) {
                    val pages = assembleUltralightUidPages(cleanUid.hexToByteArray())
                    nfcA.transceive("A200${pages[0].toHexString()}".hexToByteArray())
                    nfcA.transceive("A201${pages[1].toHexString()}".hexToByteArray())
                    nfcA.transceive("A202${pages[2].toHexString()}".hexToByteArray())
                    writtenBlock0Hex = (pages[0] + pages[1] + pages[2] + ByteArray(4)).toHexString()
                    steps += "UL/NTAG 7B UID 烧录完成 -> `$cleanUid` (BCC0/BCC1 已自动重算写入 Pages 0..2)"
                } else {
                    val factoryBytes = if (cleanFactory.isEmpty()) ByteArray(8) else cleanFactory.hexToByteArray()
                    val b0 = assembleClassicBlock0(
                        uidBytes = cleanUid.hexToByteArray(),
                        sakByte = sakInt.toByte(),
                        atqaWire2Bytes = wireAtqaBytes,
                        factoryInfoBytes = factoryBytes
                    )
                    writtenBlock0Hex = b0.toHexString()
                    nfcA.transceive("CF${pwd}CD00$writtenBlock0Hex".hexToByteArray())
                    steps += "Block 0 后门烧录完成 -> `$writtenBlock0Hex`"
                }
            }

            // (i) 可选写入 Ultralight/NTAG 8B GET_VERSION (Pages 0xFA..0xFB)
            val cleanVer = HexUtils.cleanHex(req.optionalUlVersion8Hex)
            if (req.mifareFamily == Gen4MifareFamily.ULTRALIGHT && cleanVer.length == 16 && HexUtils.isValidHex(cleanVer)) {
                reselectSessionIfNeeded()
                nfcA.transceive("CF${pwd}6BFB".hexToByteArray())
                nfcA.transceive("A2FA${cleanVer.substring(0, 8)}".hexToByteArray())
                nfcA.transceive("A2FB${cleanVer.substring(8, 16)}".hexToByteArray())
                nfcA.transceive("CF${pwd}6B%02X".format(maxRwBlockByte).hexToByteArray())
                steps += "NTAG/UL GET_VERSION 已烧录 -> `$cleanVer`"
            }

            // (j) 可选写入 32B 原厂 ECC 签名 (Classic 写块 0x45..0x47 / UL 写页 0xF2..0xF9)
            val cleanSig = HexUtils.cleanHex(req.optionalSignature32Hex)
            if (cleanSig.length == 64 && HexUtils.isValidHex(cleanSig)) {
                reselectSessionIfNeeded()
                if (req.mifareFamily == Gen4MifareFamily.ULTRALIGHT) {
                    nfcA.transceive("CF${pwd}6BFB".hexToByteArray())
                    reselectSessionIfNeeded()
                    for (pageOffset in 0 until 8) {
                        val pageNo = 0xF2 + pageOffset
                        val slice = cleanSig.substring(pageOffset * 8, pageOffset * 8 + 8)
                        nfcA.transceive(("A2%02X%s".format(pageNo, slice)).hexToByteArray())
                    }
                    nfcA.transceive("CF${pwd}6B%02X".format(maxRwBlockByte).hexToByteArray())
                } else {
                    nfcA.transceive("CF${pwd}6B48".hexToByteArray())
                    reselectSessionIfNeeded()
                    nfcA.transceive("CF${pwd}CD45${cleanSig.substring(0, 32)}".hexToByteArray())
                    nfcA.transceive("CF${pwd}CD46${cleanSig.substring(32, 64)}".hexToByteArray())
                    nfcA.transceive("CF${pwd}6B%02X".format(maxRwBlockByte).hexToByteArray())
                }
                steps += "32B ECC 原厂签名数据已同步注入"
            }

            // (k) 最后配置 Shadow 影子模式（放在写完 UID/数据之后执行，避免在 ON 恢复态下写入未保存进底包）
            reselectSessionIfNeeded()
            nfcA.transceive("CF${pwd}32%02X".format(req.shadowMode.codeByte).hexToByteArray())
            steps += "Shadow 模式 -> ${req.shadowMode.labelEn} (`32 %02X`)".format(req.shadowMode.codeByte)
        } finally {
            runCatching { nfcA.close() }
        }

        Gen4ExecutionReport(
            executedSteps = steps,
            cliEquivalentCommands = previewCliCommands(req),
            finalBlock0Hex = writtenBlock0Hex,
            summaryZh = "Gen4 Ultimate Magic Card 配置执行成功（共完成 ${steps.size} 步原子指令）"
        )
    }

    /** 修改 Gen4 魔术卡的 4 字节后门访问密码 (`CF <currentPwd4> FE <newPwd4>`) */
    fun changeGen4Password(
        tag: TagHandle,
        currentPassword4Hex: String,
        newPassword4Hex: String
    ): Result<String> = runCatching {
        val oldPwd = requireValidGen4Password(currentPassword4Hex)
        val newPwd = requireValidGen4Password(newPassword4Hex)
        val nfcA = tag.nfcA() ?: error("当前标签不支持 NfcA")
        nfcA.connect()
        try {
            nfcA.transceive("CF${oldPwd}FE${newPwd}".hexToByteArray())
            "Gen4 后门密码已成功变更为 $newPwd（请务必妥善备份新密码！）"
        } finally {
            runCatching { nfcA.close() }
        }
    }

    /** Gen4 后门免密直读任意 16 字节扇区块 (`CF <pwd4> CE <blockNo>`) */
    fun backdoorReadBlock(tag: TagHandle, password4Hex: String, blockIndex: Int): Result<ByteArray> = runCatching {
        val pwd = requireValidGen4Password(password4Hex)
        require(blockIndex in 0..255) { "块号超出 0..255 范围" }
        val nfcA = tag.nfcA() ?: error("当前标签不支持 NfcA")
        nfcA.connect()
        try {
            val rx = nfcA.transceive(("CF${pwd}CE%02X".format(blockIndex)).hexToByteArray())
            require(rx.size >= 16) { "后门读块 $blockIndex 返回不足 16 字节：${rx.toHexString()}" }
            rx.copyOfRange(0, 16)
        } finally {
            runCatching { nfcA.close() }
        }
    }

    /** Gen4 后门免密直写任意 16 字节扇区块 (`CF <pwd4> CD <blockNo> <16B>`) */
    fun backdoorWriteBlock(tag: TagHandle, password4Hex: String, blockIndex: Int, data16: ByteArray): Result<Unit> = runCatching {
        val pwd = requireValidGen4Password(password4Hex)
        require(blockIndex in 0..255) { "块号超出 0..255 范围" }
        require(data16.size == 16) { "写入数据必须为 16 字节" }
        val nfcA = tag.nfcA() ?: error("当前标签不支持 NfcA")
        nfcA.connect()
        try {
            nfcA.transceive(("CF${pwd}CD%02X%s".format(blockIndex, data16.toHexString())).hexToByteArray())
        } finally {
            runCatching { nfcA.close() }
        }
    }

    private fun resolveWireAtqaHex(atqaHex: String, order: Gen4AtqaByteOrder): String {
        val clean = HexUtils.cleanHex(atqaHex)
        require(clean.length == 4 && HexUtils.isValidHex(clean)) {
            "ATQA 必须为 2 字节（4 位十六进制，例如 0400 / 4400）"
        }
        return when (order) {
            Gen4AtqaByteOrder.WIRE_MTOOLS_ORDER -> clean
            Gen4AtqaByteOrder.PM3_DISPLAY_ORDER -> clean.substring(2, 4) + clean.substring(0, 2)
        }
    }
}
