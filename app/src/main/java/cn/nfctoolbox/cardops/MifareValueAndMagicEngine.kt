package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.*
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 1. Mifare Classic 标准值块 (Value Block) 编解码与硬件加减值操作
 * 2. NXP AN10787 MAD1/MAD2 多项式 CRC-8 计算器
 * 3. UID / CUID / FUID / UFUID / Gen3 魔术门禁白卡探测与封卡器
 * 4. 门禁滚动码 / 动态计数器防刷死智能审计器
 */
object MifareValueBlockCodec {

    data class DecodedValueBlock(val value: Int, val address: Byte)

    /** 构造标准 16 字节 Mifare 值块：[val(4B LE)][~val(4B LE)][val(4B LE)][addr][~addr][addr][~addr] */
    fun encodeValueBlock(value: Int, address: Byte = 0x00): ByteArray {
        val invVal = value.inv()
        val invAddr = (address.toInt().inv() and 0xFF).toByte()
        return ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(value)
            .putInt(invVal)
            .putInt(value)
            .put(address)
            .put(invAddr)
            .put(address)
            .put(invAddr)
            .array()
    }

    /** 校验并解码 16 字节是否为合法 Mifare 值块 */
    fun decodeValueBlock(block16: ByteArray): DecodedValueBlock? {
        if (block16.size != 16) return null
        val buf = ByteBuffer.wrap(block16).order(ByteOrder.LITTLE_ENDIAN)
        val v1 = buf.int
        val vInv = buf.int
        val v2 = buf.int
        val a1 = buf.get()
        val aInv = buf.get()
        val a2 = buf.get()
        val aInv2 = buf.get()

        if (v1 != v2 || v1 != vInv.inv()) return null
        val a1Int = a1.toInt() and 0xFF
        val aInvInt = aInv.toInt() and 0xFF
        if (a1 != a2 || aInv != aInv2 || (a1Int xor aInvInt) != 0xFF) return null
        // 排除全0且地址取反碰巧不成立的情况已由异或 0xFF 保证（全0时 0x00 xor 0x00 != 0xFF，不会误判空块为值块！）
        return DecodedValueBlock(v1, a1)
    }
}

object MadCrc8Calculator {
    /** NXP AN10787 MIFARE Application Directory CRC-8（多项式 x^8 + x^4 + x^3 + x^2 + 1 = 0x1D，初值 0xC7） */
    fun computeMadCrc8(madBytesFromByte1To31: ByteArray): Byte {
        var crc = 0xC7
        for (b in madBytesFromByte1To31) {
            crc = crc xor (b.toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x1D) and 0xFF else (crc shl 1) and 0xFF
            }
        }
        return crc.toByte()
    }
}

object MagicCardOps {

    /**
     * 无损探测当前 4 字节 M1 卡属于哪一代魔术门禁白卡：
     * - 先检测三代 Gen3 APDU 读状态或一代 0x40 后门应答；
     * - 再尝试用已知密钥认证 0 扇区并将原 0 块数据原样回写（无损验证是否为 CUID/UFUID 可写 0 块卡）！
     */
    fun detectMagicCardGeneration(
        tag: TagHandle,
        knownKeysHex: List<String> = DumpAndKeyCodec.STANDARD_PUBLIC_KEYS,
        optionalGen4Password4Hex: String? = null
    ): MagicCardGeneration {
        // 0. 若用户提供了 4 字节 Gen4 密码，优先无损探测 Gen4 Ultimate Magic Card (`CF <pwd> CC`)
        if (!optionalGen4Password4Hex.isNullOrBlank()) {
            val gen4Hit = Gen4UltimateMagicEngine.probeGen4Version(tag, optionalGen4Password4Hex).isSuccess
            if (gen4Hit) return MagicCardGeneration.GEN4_ULTIMATE_GTU
        }

        // 1. 检测一代 UID 0x40 后门响应 (ACK = 0x0A)
        val gen1Hit = runCatching {
            tag.nfcA()?.useConnected { raw ->
                val resp = raw.transceive(byteArrayOf(0x40))
                resp.isNotEmpty() && (resp[0].toInt() and 0x0F) == 0x0A
            } ?: false
        }.getOrDefault(false)
        if (gen1Hit) return MagicCardGeneration.GEN1A_UID_BACKDOOR

        // 2. 无损回写原 Block 0 探测二代 CUID
        val cuidHit = runCatching {
            val mc = tag.mifareClassic() ?: return@runCatching false
            mc.useConnected { port ->
                val keys = (knownKeysHex + DumpAndKeyCodec.STANDARD_PUBLIC_KEYS)
                    .distinct().filter { HexUtils.isValidHex(it, 6) }.map { it.hexToByteArray() }
                val authed = keys.any { k ->
                    runCatching { port.authenticateSectorWithKeyA(0, k) }.getOrDefault(false) ||
                        runCatching { port.authenticateSectorWithKeyB(0, k) }.getOrDefault(false)
                }
                if (!authed) return@useConnected false
                val origBlock0 = port.readBlock(0)
                port.writeBlock(0, origBlock0) // 原值无损回写测试
                true
            }
        }.getOrDefault(false)
        if (cuidHit) return MagicCardGeneration.GEN2_CUID_DIRECT

        // 3. 检测三代 Gen3 特殊读取 0 块指令 (90 FB CC CC 10)
        val gen3Hit = runCatching {
            tag.nfcA()?.useConnected { raw ->
                val resp = raw.transceive("90FBCCCC10".hexToByteArray())
                resp.size >= 2
            } ?: false
        }.getOrDefault(false)
        if (gen3Hit) return MagicCardGeneration.GEN3_APDU_MAGIC

        return MagicCardGeneration.STANDARD_LOCKED_M1
    }

    /** 三代 Gen3 门禁白卡免密直写 0 扇区 0 块指令 (90 F0 CC CC 10 + 16B Block0) */
    fun writeGen3MagicBlock0(tag: TagHandle, newUid4: ByteArray, tail11: ByteArray = "0804006263646566676869".hexToByteArray()): Result<Unit> = runCatching {
        require(newUid4.size == 4 && tail11.size == 11)
        val block0 = newUid4 + byteArrayOf(HexUtils.computeBcc(newUid4)) + tail11
        val nfcA = tag.nfcA() ?: error("无法打开 NfcA 通道")
        nfcA.useConnected { raw ->
            val cmd = "90F0CCCC10".hexToByteArray() + block0
            val resp = raw.transceive(cmd)
            require(resp.isNotEmpty()) { "Gen3 改号指令未获响应" }
        }
    }

    /** UFUID 魔术卡写完永久封卡指令 (0xE1 0x00 -> 锁死 0 块变为标准只读 M1 卡以过门禁防火墙) */
    fun sealUfuidCardPermanently(tag: TagHandle): Result<Unit> = runCatching {
        val nfcA = tag.nfcA() ?: error("无法打开 NfcA 通道")
        nfcA.useConnected { raw ->
            raw.transceive(byteArrayOf(0xE1.toByte(), 0x00))
            raw.transceive(byteArrayOf(0xE1.toByte(), 0x01))
        }
    }

    /**
     * MTools 全代系「UID 改写器 (UID Changer)」统一入口：
     * 支持 Gen1A (`0x40/0x43`)、Gen2 CUID / UFUID（可选写完封卡）、Gen3 (`90F0CCCC10`)、
     * Gen4 Classic (4B/7B/10B `CF..CD00`) 以及 Magic Ultralight / NTAG21x (`A2 00..02` 7B 双 BCC 自动重算)！
     */
    fun changeUidUniversal(
        tag: TagHandle,
        targetUidHex: String,
        preferredMode: MagicUidWriteMode,
        sector0Key6Hex: String? = null,
        gen4Password4Hex: String? = null,
        sakHex: String = "08",
        atqaWireHex: String = "0400",
        factoryInfo8Hex: String = "6263646566676869",
        sealUfuidAfterWrite: Boolean = false
    ): Result<String> = runCatching {
        val cleanUid = HexUtils.cleanHex(targetUidHex)
        require(cleanUid.length in setOf(8, 14, 20) && HexUtils.isValidHex(cleanUid)) {
            "目标 UID 必须为 4 字节(8位)、7 字节(14位) 或 10 字节(20位) 十六进制字符串"
        }
        val uidBytes = cleanUid.hexToByteArray()
        if (uidBytes.size == 4) {
            require(uidBytes[0] != 0x88.toByte()) { "4 字节 UID 首字节禁止为 0x88 级联标志" }
        }

        when (preferredMode) {
            MagicUidWriteMode.GEN2_CUID_SECTOR0 -> {
                require(uidBytes.size == 4) { "标准 M1 CUID 0 块直写要求 4 字节 UID" }
                val cleanKey = HexUtils.cleanHex(sector0Key6Hex.orEmpty())
                require(cleanKey.length == 12 && HexUtils.isValidHex(cleanKey)) {
                    "CUID 写 0 块需要提供您配置的 6 字节（12 位 Hex）0 扇区密钥（0 内置密钥）"
                }
                val keyBytes = cleanKey.hexToByteArray()
                val mc = tag.mifareClassic() ?: error("当前设备或标签不支持 MIFARE Classic 扇区认证")
                mc.useConnected { port ->
                    val ok = port.authenticateSectorWithKeyA(0, keyBytes) || port.authenticateSectorWithKeyB(0, keyBytes)
                    require(ok) { "0 扇区密钥认证失败" }
                    val existing = runCatching { port.readBlock(0) }.getOrNull()
                    val tail11 = if (existing != null && existing.size == 16) {
                        existing.copyOfRange(5, 16)
                    } else {
                        (HexUtils.cleanHex(sakHex).padStart(2, '0').takeLast(2) +
                            HexUtils.cleanHex(atqaWireHex).padStart(4, '0').take(4) +
                            HexUtils.cleanHex(factoryInfo8Hex).padEnd(16, '0').take(16)).hexToByteArray()
                    }
                    val block0 = uidBytes + byteArrayOf(HexUtils.computeBcc(uidBytes)) + tail11
                    port.writeBlock(0, block0)
                }
                if (sealUfuidAfterWrite) {
                    sealUfuidCardPermanently(tag).getOrThrow()
                }
                "二代 CUID${if (sealUfuidAfterWrite) "/UFUID(已封卡)" else ""} UID 已成功改写为 $cleanUid"
            }

            MagicUidWriteMode.GEN1A_BACKDOOR_40_43 -> {
                require(uidBytes.size == 4) { "一代 UID 后门白卡要求 4 字节 UID" }
                val tail11 = (HexUtils.cleanHex(sakHex).padStart(2, '0').takeLast(2) +
                    HexUtils.cleanHex(atqaWireHex).padStart(4, '0').take(4) +
                    HexUtils.cleanHex(factoryInfo8Hex).padEnd(16, '0').take(16)).hexToByteArray()
                val block0 = uidBytes + byteArrayOf(HexUtils.computeBcc(uidBytes)) + tail11
                val extHandle = tag as? cn.nfctoolbox.external.ExternalReaderTagHandle
                if (extHandle != null) {
                    val ok = extHandle.driver.writeGen1aMagicBlock0(block0)
                    require(ok) { "外接读卡器一代 UID 后门写 0 块未获 ACK" }
                } else {
                    val nfcA = tag.nfcA() ?: error("当前通道不支持 NfcA")
                    nfcA.useConnected { raw ->
                        raw.transceive(byteArrayOf(0x40))
                        raw.transceive(byteArrayOf(0x43))
                        raw.transceive(byteArrayOf(0xA0.toByte(), 0x00) + block0)
                    }
                }
                "一代 UID 后门卡 (`0x40/0x43`) UID 已成功改写为 $cleanUid"
            }

            MagicUidWriteMode.GEN3_APDU_90F0 -> {
                require(uidBytes.size == 4) { "三代 Gen3 APDU 改号卡要求 4 字节 UID" }
                val tail11 = (HexUtils.cleanHex(sakHex).padStart(2, '0').takeLast(2) +
                    HexUtils.cleanHex(atqaWireHex).padStart(4, '0').take(4) +
                    HexUtils.cleanHex(factoryInfo8Hex).padEnd(16, '0').take(16)).hexToByteArray()
                writeGen3MagicBlock0(tag, uidBytes, tail11).getOrThrow()
                "三代 Gen3 (`90F0CCCC10`) UID 已成功改写为 $cleanUid"
            }

            MagicUidWriteMode.GEN4_ULTIMATE_CF -> {
                val pwd = Gen4UltimateMagicEngine.requireValidGen4Password(gen4Password4Hex.orEmpty())
                val uidEnum = when (uidBytes.size) {
                    4 -> Gen4UidLength.BYTES_4
                    7 -> Gen4UidLength.BYTES_7
                    10 -> Gen4UidLength.BYTES_10
                    else -> error("不支持的 UID 长度")
                }
                val b0 = Gen4UltimateMagicEngine.assembleClassicBlock0(
                    uidBytes = uidBytes,
                    sakByte = HexUtils.cleanHex(sakHex).padStart(2, '0').takeLast(2).toInt(16).toByte(),
                    atqaWire2Bytes = HexUtils.cleanHex(atqaWireHex).padStart(4, '0').take(4).hexToByteArray(),
                    factoryInfoBytes = HexUtils.cleanHex(factoryInfo8Hex).padEnd(16, '0').take(16).hexToByteArray()
                )
                val nfcA = tag.nfcA() ?: error("无法打开 NfcA 通道")
                nfcA.useConnected { raw ->
                    raw.transceive(("CF${pwd}68%02X".format(uidEnum.codeByte)).hexToByteArray())
                }
                Gen4UltimateMagicEngine.backdoorWriteBlock(tag, pwd, 0, b0).getOrThrow()
                "四代 Gen4 (`0xCF`) ${uidEnum.labelEn} UID 已成功改写为 $cleanUid"
            }

            MagicUidWriteMode.MAGIC_ULTRALIGHT_NTAG_7B -> {
                require(uidBytes.size == 7) { "Magic Ultralight / NTAG 改号要求 7 字节 (14位 Hex) UID" }
                val pages = Gen4UltimateMagicEngine.assembleUltralightUidPages(uidBytes)
                val nfcA = tag.nfcA() ?: error("无法打开 NfcA 通道")
                nfcA.useConnected { raw ->
                    raw.transceive(byteArrayOf(0xA2.toByte(), 0x00) + pages[0])
                    raw.transceive(byteArrayOf(0xA2.toByte(), 0x01) + pages[1])
                    raw.transceive(byteArrayOf(0xA2.toByte(), 0x02) + pages[2])
                }
                "Magic Ultralight / NTAG 7 字节 UID 已成功改写为 $cleanUid（BCC0/BCC1 已自动重算）"
            }
        }
    }
}

@kotlinx.serialization.Serializable
enum class MagicUidWriteMode(val labelZh: String) {
    GEN2_CUID_SECTOR0("Gen2 CUID / UFUID (密钥认证直写 0 块)"),
    GEN1A_BACKDOOR_40_43("Gen1A UID 后门卡 (0x40/0x43 免密直写)"),
    GEN3_APDU_90F0("Gen3 APDU 魔术卡 (90F0CCCC10 直写)"),
    GEN4_ULTIMATE_CF("Gen4 Ultimate Magic Card (0xCF 4B/7B/10B 改号)"),
    MAGIC_ULTRALIGHT_NTAG_7B("Magic Ultralight / NTAG21x (A2 直写 Pages 0..2 双 BCC)")
}

/**
 * 门禁滚动码 / 梯控时间戳 / 电子钱包防刷死智能审计引擎
 */
object RollingCodeAuditor {

    /** 单张卡片静态扇区特征审计 */
    fun auditSingleCardDump(dump: MifareCardDump): RollingCodeAuditReport {
        val findings = mutableListOf<String>()
        var nonZeroDataBlocks = 0
        var dynamicSuspectCount = 0

        for (sec in dump.sectors) {
            val dataBlocks = sec.blocks.dropLast(1)
            dataBlocks.forEachIndexed { bIdx, hex ->
                if (sec.sectorIndex == 0 && bIdx == 0) return@forEachIndexed
                if (hex == null || hex.all { it == '0' }) return@forEachIndexed
                nonZeroDataBlocks++

                val bytes = runCatching { hex.hexToByteArray() }.getOrNull() ?: return@forEachIndexed
                // 1. 检测标准 Mifare 值块（高概率为水电卡、储值卡或计次门禁卡）
                MifareValueBlockCodec.decodeValueBlock(bytes)?.let { vb ->
                    dynamicSuspectCount++
                    findings += "扇区 ${sec.sectorIndex} 块 $bIdx 检测到标准 M1 值块（当前计数值/余额=${vb.value}，地址=0x${"%02X".format(vb.address)}）"
                }

                // 2. 检测常见 BCD 年月日时间戳特征 (如 2020..2035 年：202xMMdd 或 YYMMddHHmm)
                if (Regex("20[2-3][0-9](0[1-9]|1[0-2])(0[1-9]|[12][0-9]|3[01])").containsMatchIn(hex)) {
                    dynamicSuspectCount++
                    findings += "扇区 ${sec.sectorIndex} 块 $bIdx 含有 BCD 日期时间戳特征 ($hex)，常见于梯控有效期或动态滚动门禁"
                }

                // 3. 检测末尾累加和 / 异或校验位特征（私有加密门禁扇区典型结构）
                val sum15 = bytes.take(15).sumOf { it.toInt() and 0xFF } and 0xFF
                val xor15 = bytes.take(15).fold(0) { acc, b -> acc xor (b.toInt() and 0xFF) }
                val last = bytes[15].toInt() and 0xFF
                if (last != 0 && (last == sum15 || last == xor15)) {
                    findings += "扇区 ${sec.sectorIndex} 块 $bIdx 末字节符合校验和/异或特征 (0x${"%02X".format(last)})，属于结构化业务扇区"
                }
            }
        }

        return when {
            dynamicSuspectCount > 0 -> RollingCodeAuditReport(
                riskLevel = RollingRiskLevel.HIGH_DYNAMIC_SUSPECTED,
                findingsZh = findings,
                adviceZh = "检测到值块或时间戳特征！该卡极可能采用动态计次/滚动码机制。建议先用原卡刷一次门禁后再读卡做「刷卡前后双快照比对」，切勿盲目用复制卡去刷门禁以免导致原母卡同步失效！"
            )
            nonZeroDataBlocks > 0 -> RollingCodeAuditReport(
                riskLevel = RollingRiskLevel.MEDIUM_STATIC_ENCRYPTED,
                findingsZh = findings.ifEmpty { listOf("共有 $nonZeroDataBlocks 个非零加密数据块，需完整克隆对应扇区数据与密钥") },
                adviceZh = "卡片含有非空业务扇区（非纯卡号门禁），单纯采用 Root 模拟 UID 可能无法开门，建议使用 CUID 卡完整写入全部扇区数据。"
            )
            else -> RollingCodeAuditReport(
                riskLevel = RollingRiskLevel.SAFE_STATIC_UID,
                findingsZh = listOf("全卡数据块均为空白全零，门禁读头仅校验 4 字节物理卡号 UID"),
                adviceZh = "安全：属于典型静态 UID 门禁卡，可放心使用「Root 模拟门禁 UID」或「CUID 白卡改写 0 块」完美使用。"
            )
        }
    }

    /** 实测黄金标准：对比同一张母卡「刷一次门禁前」与「刷一次门禁后」的两次 Dump，100% 确诊是否为滚动码！ */
    fun auditBeforeAndAfterSwipe(beforeSwipe: MifareCardDump, afterSwipe: MifareCardDump): RollingCodeAuditReport {
        val diffs = DumpAndKeyCodec.compareDumps(beforeSwipe, afterSwipe)
            .filterNot { it.sectorIndex == 0 && it.blockIndexInSector == 0 }
        return if (diffs.isEmpty()) {
            RollingCodeAuditReport(
                riskLevel = RollingRiskLevel.SAFE_STATIC_UID,
                findingsZh = listOf("母卡刷门禁前后全卡 64/256 个数据块 100% 一致，未发生任何动态改写！"),
                changedBlocksAfterSwipe = emptyList(),
                adviceZh = "已实测排除滚动码！母卡与复制卡可长期同时并存使用，不会互相顶掉失效。"
            )
        } else {
            val desc = diffs.map {
                "扇区 ${it.sectorIndex} 块 ${it.blockIndexInSector} 刷卡后被改写：${it.leftHex} -> ${it.rightHex}"
            }
            RollingCodeAuditReport(
                riskLevel = RollingRiskLevel.CONFIRMED_ROLLING_CODE,
                findingsZh = desc,
                changedBlocksAfterSwipe = diffs,
                adviceZh = "严重警告：已实测确诊该门禁系统会在每次刷卡时动态回写卡片扇区（共 ${diffs.size} 个块变化）！若使用复制子卡刷门禁，会导致母卡滚动计数落后而失效！"
            )
        }
    }
}
