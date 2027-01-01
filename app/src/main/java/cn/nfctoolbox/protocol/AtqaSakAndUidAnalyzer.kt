package cn.nfctoolbox.protocol

import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.TagFamily
import cn.nfctoolbox.nfc.IsoDepPort
import cn.nfctoolbox.nfc.UltralightPort
import cn.nfctoolbox.nfc.useConnected

object AtqaSakAndUidAnalyzer {

    private val IC_MANUFACTURERS = mapOf(
        0x01 to "Motorola (摩托罗拉)",
        0x02 to "STMicroelectronics (意法半导体)",
        0x03 to "Hitachi (日立)",
        0x04 to "NXP Semiconductors (恩智浦)",
        0x05 to "Infineon Technologies (英飞凌)",
        0x06 to "Cylink",
        0x07 to "Texas Instruments (德州仪器)",
        0x08 to "随机 UID / 国产 UID 门禁兼容芯片",
        0x16 to "EM Microelectronic",
        0x1D to "复旦微电子 (Fudan Microelectronics FM11RF系列)",
        0x20 to "华大半导体 / 国产安全芯片",
        0x2B to "Maxim Integrated",
        0x39 to "Silicon Craft Technology",
        0x53 to "上海贝岭 / 华虹集成电路"
    )

    data class CardIdentification(
        val family: TagFamily,
        val detailModelZh: String,
        val magicHintZh: String? = null,
        val transitAppHintZh: String? = null
    )

    fun resolveManufacturer(uid: ByteArray): String {
        if (uid.isEmpty()) return "未知厂商"
        if (uid.size == 4) {
            val first = uid[0].toInt() and 0xFF
            return when (first) {
                0x08 -> "随机 ID (Random UID) 或国产可改写 UID/CUID 卡"
                0x1D -> "上海复旦微电子 (常见 FM11RF08 门禁卡)"
                else -> "单长度 4 字节 UID（首字节 0x${"%02X".format(first)}，常见 M1/国产兼容门禁卡）"
            }
        }
        val mfgCode = uid[0].toInt() and 0xFF
        return IC_MANUFACTURERS[mfgCode] ?: "ISO/IEC 7816-6 厂商代码 0x${"%02X".format(mfgCode)}"
    }

    fun identifyCard(
        uid: ByteArray,
        techNames: List<String>,
        atqa: ByteArray?,
        sak: Short?,
        ats: ByteArray?,
        ultralightPort: UltralightPort? = null,
        isoDepPort: IsoDepPort? = null
    ): CardIdentification {
        if ("NfcF" in techNames) {
            return CardIdentification(TagFamily.FELICA, "Sony FeliCa (JIS X 6319-4 / 八达通·Suica 同系协议)")
        }
        if ("NfcV" in techNames) {
            return CardIdentification(TagFamily.ISO15693_VICINITY, "ISO/IEC 15693 高频邻近卡 (NXP ICODE SLIX / ST25TV)")
        }
        if ("NfcB" in techNames && "NfcA" !in techNames) {
            return CardIdentification(TagFamily.ISO14443_B, "ISO/IEC 14443-B 卡片（二代证/公共交通B卡协议）")
        }
        if ("NfcBarcode" in techNames) {
            return CardIdentification(TagFamily.NFC_BARCODE, "Kovio / Thinfilm NFC Barcode 只读条码标签")
        }

        val sakInt = sak?.toInt()?.and(0xFF)
        val atqaHex = atqa?.toHexString()?.uppercase()

        if (sakInt == 0x00 && (atqaHex == "4400" || atqaHex == "0044" || "MifareUltralight" in techNames)) {
            val version = probeNtagGetVersion(ultralightPort)
            if (version != null && version.size >= 8) {
                val prodType = version[2].toInt() and 0xFF
                val storageSize = version[6].toInt() and 0xFF
                if (prodType == 0x04) {
                    return when (storageSize) {
                        0x0B -> CardIdentification(TagFamily.NTAG_210, "NXP NTAG210 (48 字节可用)")
                        0x0E -> CardIdentification(TagFamily.NTAG_212, "NXP NTAG212 (128 字节可用)")
                        0x0F -> CardIdentification(TagFamily.NTAG_213, "NXP NTAG213 (144 字节可用)")
                        0x11 -> CardIdentification(TagFamily.NTAG_215, "NXP NTAG215 (504 字节可用 / Amiibo 同款芯片)")
                        0x13 -> CardIdentification(TagFamily.NTAG_216, "NXP NTAG216 (888 字节可用 / 大容量标签)")
                        else -> CardIdentification(TagFamily.NTAG_213, "NXP NTAG21x 系列 (容量码 0x${"%02X".format(storageSize)})")
                    }
                } else if (prodType == 0x03) {
                    return CardIdentification(
                        TagFamily.MIFARE_ULTRALIGHT_EV1,
                        if (storageSize <= 0x0B) "MIFARE Ultralight EV1 (MF0UL11, 48B)" else "MIFARE Ultralight EV1 (MF0UL21, 128B)"
                    )
                }
            }
            return CardIdentification(TagFamily.MIFARE_ULTRALIGHT, "MIFARE Ultralight / NTAG 兼容 Type 2 标签")
        }

        if (sakInt == 0x20 || "IsoDep" in techNames) {
            val atsHex = ats?.toHexString()?.uppercase().orEmpty()
            if (atsHex.startsWith("75778102") || atsHex.contains("757781")) {
                return if (uid.size == 7 && atqaHex in setOf("4403", "0344")) {
                    CardIdentification(TagFamily.MIFARE_DESFIRE, "NXP MIFARE DESFire EV1/EV2/EV3 或 NTAG424 DNA")
                } else {
                    CardIdentification(TagFamily.MIFARE_DESFIRE, "MIFARE DESFire 安全智能卡")
                }
            }
            val aidHint = probeSmartCardAid(isoDepPort)
            if (aidHint != null) return aidHint
            if (sakInt == 0x28) {
                return CardIdentification(
                    TagFamily.ISO_DEP_SMARTCARD,
                    "SmartMX / JCOP 双界面卡（ISO14443-4 CPU + MIFARE Classic 1K 复合模拟）"
                )
            }
            return CardIdentification(TagFamily.ISO_DEP_SMARTCARD, "ISO/IEC 14443-4 (ISO-DEP) CPU 智能卡")
        }

        val magicHint = if (uid.size == 4 && sakInt in setOf(0x08, 0x88, 0x18, 0x09, 0x28)) {
            "4 字节 UID M1 卡：若 0 扇区 0 块支持普通写指令则为 CUID/FUID 卡；若支持 0x40/0x43 后门指令则为一代 UID 卡"
        } else null

        return when (sakInt) {
            0x09 -> CardIdentification(TagFamily.MIFARE_CLASSIC_MINI, "MIFARE Classic Mini (320 字节 / 5 扇区)", magicHint)
            0x08 -> CardIdentification(TagFamily.MIFARE_CLASSIC_1K, "MIFARE Classic 1K / 复旦 FM11RF08 (1024 字节 / 16 扇区)", magicHint)
            0x88 -> CardIdentification(TagFamily.MIFARE_CLASSIC_1K, "Infineon MIFARE Classic 1K SLE66R35 (16 扇区)", magicHint)
            0x18 -> CardIdentification(TagFamily.MIFARE_CLASSIC_4K, "MIFARE Classic 4K (4096 字节 / 40 扇区)", magicHint)
            0x10, 0x11 -> CardIdentification(TagFamily.MIFARE_PLUS, "MIFARE Plus 2K/4K (SL2 安全等级)")
            else -> if ("NfcA" in techNames) {
                CardIdentification(TagFamily.UNKNOWN_NFCA, "ISO14443-A 标签 (ATQA=${atqaHex ?: "--"}, SAK=${sakInt?.let { "%02X".format(it) } ?: "--"})")
            } else {
                CardIdentification(TagFamily.UNKNOWN, "未识别的 NFC 标签")
            }
        }
    }

    private fun probeNtagGetVersion(port: UltralightPort?): ByteArray? {
        if (port == null) return null
        return runCatching {
            port.useConnected { it.transceive(byteArrayOf(0x60)) }
        }.getOrNull()
    }

    private fun probeSmartCardAid(port: IsoDepPort?): CardIdentification? {
        if (port == null) return null
        val knownAids = listOf(
            "A000000632010105" to (TagFamily.CHINA_TRANSIT_CPU to "全国交通一卡通（交通联合 T-Union CPU 卡）"),
            "535A542E57414C4C45542E454E56" to (TagFamily.CHINA_TRANSIT_CPU to "深圳通储值/交通卡"),
            "A00000000386980701" to (TagFamily.CHINA_TRANSIT_CPU to "上海公共交通卡 / 城市一卡通"),
            "5943542E55534552" to (TagFamily.CHINA_TRANSIT_CPU to "岭南通 / 羊城通交通卡"),
            "A0000003330101" to (TagFamily.CHINA_BANK_UPAY to "中国银联闪付 (UnionPay QuickPass) 金融 IC 卡"),
            "D2760000850101" to (TagFamily.ISO_DEP_SMARTCARD to "NFC Forum Type 4 标准 NDEF 智能标签")
        )
        return runCatching {
            port.useConnected { iso ->
                for ((aidHex, meta) in knownAids) {
                    val aid = aidHex.hexToByteArray()
                    val selectCmd = byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, aid.size.toByte()) + aid + byteArrayOf(0x00)
                    val resp = runCatching { iso.transceive(selectCmd) }.getOrNull() ?: continue
                    if (resp.size >= 2) {
                        val sw1 = resp[resp.size - 2].toInt() and 0xFF
                        val sw2 = resp[resp.size - 1].toInt() and 0xFF
                        if (sw1 == 0x90 && sw2 == 0x00 || sw1 == 0x61) {
                            return@useConnected CardIdentification(meta.first, meta.second, transitAppHintZh = "检测到应用 AID: $aidHex")
                        }
                    }
                }
                null
            }
        }.getOrNull()
    }

    fun analyzeProtocols(techNames: List<String>, family: TagFamily): List<String> {
        val list = mutableListOf<String>()
        if ("NfcA" in techNames) list += "ISO/IEC 14443-3 Type A (13.56 MHz)"
        if ("NfcB" in techNames) list += "ISO/IEC 14443-3 Type B (13.56 MHz)"
        if ("IsoDep" in techNames) {
            list += "ISO/IEC 14443-4 (ISO-DEP / T=CL 半双工块传输协议)"
            list += "ISO/IEC 7816-4 APDU 指令集"
        }
        if ("MifareClassic" in techNames || family in setOf(TagFamily.MIFARE_CLASSIC_1K, TagFamily.MIFARE_CLASSIC_4K, TagFamily.MIFARE_CLASSIC_MINI)) {
            list += "NXP MIFARE Classic Crypto1 私有流加密协议"
        }
        if ("MifareUltralight" in techNames || family.name.startsWith("NTAG")) {
            list += "NFC Forum Type 2 Tag 平台协议"
        }
        if ("NfcF" in techNames) list += "JIS X 6319-4 / ISO/IEC 18092 (NFCIP-1 FeliCa)"
        if ("NfcV" in techNames) list += "ISO/IEC 15693 邻近耦合协议"
        if ("Ndef" in techNames) list += "NFC Forum NDEF 数据交换格式"
        return list.distinct()
    }
}
