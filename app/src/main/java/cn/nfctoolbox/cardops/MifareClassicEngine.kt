package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.Crc14443
import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.CustomMifareKeyConfig
import cn.nfctoolbox.model.KeyScanProgress
import cn.nfctoolbox.model.MifareCardDump
import cn.nfctoolbox.model.MifareKeyAuthMode
import cn.nfctoolbox.model.MifareSectorData
import cn.nfctoolbox.nfc.MifareClassicPort
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.coroutineContext

class MifareClassicEngine {

    private val _scanProgress = MutableStateFlow(KeyScanProgress())
    val scanProgress: StateFlow<KeyScanProgress> = _scanProgress

    /**
     * B24 + 多扇区按需读取 + 温控射频节流 + 双认证模式（撞密钥模式 vs 自定义已知密钥模式）升级版：
     * - `MifareKeyAuthMode.KEY_COLLISION_DICT`：使用用户导入密钥本批量碰撞（MRU 最近命中缓存加速 + 射频冷却节流）；
     * - `MifareKeyAuthMode.CUSTOM_KNOWN_KEY`：按用户指定的全局/逐扇区已知 Key A / Key B 直验，可选在未命中扇区回退密钥本。
     */
    suspend fun readFullDumpSuspend(
        tag: TagHandle,
        dictionaryKeysHex: List<String>,
        remark: String = "",
        selectedSectors: Set<Int>? = null,
        rfAttemptCooldownMs: Long = 0L,
        authMode: MifareKeyAuthMode = MifareKeyAuthMode.KEY_COLLISION_DICT,
        customKeyConfig: CustomMifareKeyConfig = CustomMifareKeyConfig()
    ): Result<MifareCardDump> {
        return runCatching {
            val mc = tag.mifareClassic()
                ?: error("当前卡片不是 Mifare Classic 或手机芯片不支持 Mifare Classic 硬件认证")
            val baseKeys = (dictionaryKeysHex + DumpAndKeyCodec.STANDARD_PUBLIC_KEYS)
                .distinct()
                .filter { HexUtils.isValidHex(it, 6) }
                .toMutableList()

            val hitKeysMru = LinkedHashSet<String>() // 最近命中密钥优先尝试池

            mc.useConnected { port ->
                val customMap = if (authMode == MifareKeyAuthMode.CUSTOM_KNOWN_KEY) {
                    DumpAndKeyCodec.parseCustomSectorKeyMap(customKeyConfig, port.sectorCount)
                } else emptyMap()
                if (authMode == MifareKeyAuthMode.CUSTOM_KNOWN_KEY && customMap.isEmpty() &&
                    (!customKeyConfig.fallbackToVaultOnMiss || baseKeys.isEmpty())
                ) {
                    error("当前处于「自定义密钥模式」，请先输入已知的 12 位 Hex 密钥（或切换至「撞密钥模式」使用已导入的密钥本）")
                }

                val sectors = mutableListOf<MifareSectorData>()
                var matchedCount = 0

                for (s in 0 until port.sectorCount) {
                    currentCoroutineContext().ensureActive()
                    val firstBlock = port.sectorToBlock(s)
                    val count = port.getBlockCountInSector(s)
                    if (selectedSectors != null && s !in selectedSectors) {
                        sectors += MifareSectorData(s, List(count) { null }, null, null)
                        continue
                    }

                    var keyA: String? = null
                    var keyB: String? = null

                    if (authMode == MifareKeyAuthMode.CUSTOM_KNOWN_KEY) {
                        val (candA, candB) = customMap[s] ?: (emptyList<String>() to emptyList<String>())
                        val fallbackPool = if (customKeyConfig.fallbackToVaultOnMiss) (hitKeysMru + baseKeys).distinct() else emptyList()
                        val effectiveA = (candA + fallbackPool).distinct()
                        val effectiveB = (candB + fallbackPool).distinct()
                        _scanProgress.value = KeyScanProgress(
                            running = true,
                            currentSector = s,
                            totalSectors = port.sectorCount,
                            triedKeyCount = 0,
                            totalKeyCount = maxOf(effectiveA.size, effectiveB.size),
                            matchedSectorsCount = matchedCount,
                            messageZh = "[自定义密钥直验] 正在验证扇区 $s / ${port.sectorCount - 1}..."
                        )
                        for (kHex in effectiveA) {
                            currentCoroutineContext().ensureActive()
                            if (rfAttemptCooldownMs > 0L) kotlinx.coroutines.delay(rfAttemptCooldownMs)
                            if (runCatching { port.authenticateSectorWithKeyA(s, kHex.hexToByteArray()) }.getOrDefault(false)) {
                                keyA = kHex; hitKeysMru.add(kHex); break
                            }
                        }
                        for (kHex in effectiveB) {
                            currentCoroutineContext().ensureActive()
                            if (rfAttemptCooldownMs > 0L) kotlinx.coroutines.delay(rfAttemptCooldownMs)
                            if (runCatching { port.authenticateSectorWithKeyB(s, kHex.hexToByteArray()) }.getOrDefault(false)) {
                                keyB = kHex; hitKeysMru.add(kHex); break
                            }
                        }
                    } else {
                        val orderedCandidates = (hitKeysMru + baseKeys).distinct()
                        _scanProgress.value = KeyScanProgress(
                            running = true,
                            currentSector = s,
                            totalSectors = port.sectorCount,
                            triedKeyCount = 0,
                            totalKeyCount = orderedCandidates.size,
                            matchedSectorsCount = matchedCount,
                            messageZh = "[撞密钥模式] 正在碰撞扇区 $s / ${port.sectorCount - 1}..."
                        )

                        orderedCandidates.forEachIndexed { idx, kHex ->
                            currentCoroutineContext().ensureActive()
                            if (rfAttemptCooldownMs > 0L) {
                                kotlinx.coroutines.delay(rfAttemptCooldownMs)
                            }
                            if (idx % 8 == 0) {
                                _scanProgress.value = _scanProgress.value.copy(triedKeyCount = idx)
                            }
                            val kBytes = kHex.hexToByteArray()
                            if (keyA == null && runCatching { port.authenticateSectorWithKeyA(s, kBytes) }.getOrDefault(false)) {
                                keyA = kHex; hitKeysMru.add(kHex)
                            }
                            if (keyB == null && runCatching { port.authenticateSectorWithKeyB(s, kBytes) }.getOrDefault(false)) {
                                keyB = kHex; hitKeysMru.add(kHex)
                            }
                            if (keyA != null && keyB != null) return@forEachIndexed
                        }
                    }

                    if (keyA == null && keyB == null) {
                        sectors += MifareSectorData(s, List(count) { null }, null, null)
                    } else {
                        matchedCount++
                        if (keyB != null) port.authenticateSectorWithKeyB(s, keyB!!.hexToByteArray())
                        else if (keyA != null) port.authenticateSectorWithKeyA(s, keyA!!.hexToByteArray())

                        val blocks = (0 until count).map { offset ->
                            val raw = runCatching { port.readBlock(firstBlock + offset) }.getOrNull()
                            if (raw != null && offset == count - 1) {
                                val patched = raw.copyOf()
                                keyA?.hexToByteArray()?.copyInto(patched, 0)
                                keyB?.hexToByteArray()?.copyInto(patched, 10)
                                patched.toHexString()
                            } else raw?.toHexString()
                        }
                        sectors += MifareSectorData(s, blocks, keyA, keyB)
                    }
                }
                _scanProgress.value = KeyScanProgress(
                    running = false,
                    currentSector = port.sectorCount,
                    totalSectors = port.sectorCount,
                    matchedSectorsCount = matchedCount,
                    messageZh = "读取完成 (${authMode.labelZh})：成功解锁 $matchedCount / ${port.sectorCount} 个扇区"
                )
                MifareCardDump(tag.uid.toHexString(), port.sizeBytes, sectors, remark = remark)
            }
        }.also {
            if (it.isFailure) {
                _scanProgress.value = _scanProgress.value.copy(running = false, messageZh = "已停止或中断：${it.exceptionOrNull()?.message}")
            }
        }
    }

    /** 兼容同步调用点 */
    fun readFullDump(tag: TagHandle, dictionaryKeysHex: List<String>, remark: String = ""): Result<MifareCardDump> = runCatching {
        val mc = tag.mifareClassic()
            ?: error("当前卡片不是 Mifare Classic 或手机芯片不支持 Mifare Classic 硬件认证")
        val hitKeysMru = LinkedHashSet<String>()
        val baseKeys = (dictionaryKeysHex + DumpAndKeyCodec.STANDARD_PUBLIC_KEYS).distinct().filter { HexUtils.isValidHex(it, 6) }

        mc.useConnected { port ->
            val sectors = mutableListOf<MifareSectorData>()
            for (s in 0 until port.sectorCount) {
                var keyA: String? = null
                var keyB: String? = null
                for (kHex in (hitKeysMru + baseKeys).distinct()) {
                    val kBytes = kHex.hexToByteArray()
                    if (keyA == null && runCatching { port.authenticateSectorWithKeyA(s, kBytes) }.getOrDefault(false)) {
                        keyA = kHex; hitKeysMru.add(kHex)
                    }
                    if (keyB == null && runCatching { port.authenticateSectorWithKeyB(s, kBytes) }.getOrDefault(false)) {
                        keyB = kHex; hitKeysMru.add(kHex)
                    }
                    if (keyA != null && keyB != null) break
                }
                val firstBlock = port.sectorToBlock(s)
                val count = port.getBlockCountInSector(s)
                if (keyA == null && keyB == null) {
                    sectors += MifareSectorData(s, List(count) { null }, null, null)
                } else {
                    if (keyB != null) port.authenticateSectorWithKeyB(s, keyB.hexToByteArray())
                    else if (keyA != null) port.authenticateSectorWithKeyA(s, keyA.hexToByteArray())

                    val blocks = (0 until count).map { offset ->
                        val raw = runCatching { port.readBlock(firstBlock + offset) }.getOrNull()
                        if (raw != null && offset == count - 1) {
                            val patched = raw.copyOf()
                            keyA?.hexToByteArray()?.copyInto(patched, 0)
                            keyB?.hexToByteArray()?.copyInto(patched, 10)
                            patched.toHexString()
                        } else raw?.toHexString()
                    }
                    sectors += MifareSectorData(s, blocks, keyA, keyB)
                }
            }
            MifareCardDump(tag.uid.toHexString(), port.sizeBytes, sectors, remark = remark)
        }
    }

    /** M1 值块初始化与硬件级充值(increment) / 扣款(decrement) 并自动执行 transfer 落盘 */
    fun operateValueBlock(
        tag: TagHandle,
        sectorIndex: Int,
        blockInSector: Int,
        keyHex: String,
        useKeyB: Boolean = true,
        initNewValue: Int? = null,
        deltaIncrement: Int = 0,
        addressByte: Byte = 0x01
    ): Result<Int> = runCatching {
        require(blockInSector in 0..2) { "值块只能位于数据块 0..2，不能写入扇区尾块" }
        val mc = tag.mifareClassic() ?: error("不支持 Mifare Classic 值块操作")
        val keyBytes = keyHex.hexToByteArray()

        mc.useConnected { port ->
            val authed = if (useKeyB) port.authenticateSectorWithKeyB(sectorIndex, keyBytes)
            else port.authenticateSectorWithKeyA(sectorIndex, keyBytes)
            require(authed) { "扇区 $sectorIndex 密钥认证失败" }

            val absBlock = port.sectorToBlock(sectorIndex) + blockInSector
            if (initNewValue != null) {
                port.writeBlock(absBlock, MifareValueBlockCodec.encodeValueBlock(initNewValue, addressByte))
            }
            if (deltaIncrement > 0) {
                port.increment(absBlock, deltaIncrement)
                port.transfer(absBlock)
            } else if (deltaIncrement < 0) {
                port.decrement(absBlock, -deltaIncrement)
                port.transfer(absBlock)
            }
            val updated = port.readBlock(absBlock)
            MifareValueBlockCodec.decodeValueBlock(updated)?.value ?: error("回读值块校验失败")
        }
    }

    /** 单块精准读取（用于高级扇区编辑器单块刷新） */
    fun readSingleBlock(
        tag: TagHandle,
        sectorIndex: Int,
        blockInSector: Int,
        keyHex: String,
        useKeyB: Boolean = false
    ): Result<String> = runCatching {
        val mc = tag.mifareClassic() ?: error("不支持 Mifare Classic 操作")
        val keyBytes = keyHex.hexToByteArray()
        mc.useConnected { port ->
            val ok = if (useKeyB) port.authenticateSectorWithKeyB(sectorIndex, keyBytes)
            else port.authenticateSectorWithKeyA(sectorIndex, keyBytes)
            require(ok) { "扇区 $sectorIndex 密钥认证失败" }
            val absBlock = port.sectorToBlock(sectorIndex) + blockInSector
            port.readBlock(absBlock).toHexString()
        }
    }

    /** 单块精准写入（内置 Block 0 BCC 自动修正；尾块默认防误锁保护，同时开放 `allowRawInvalidAccessBits = true` 不封锁专家底层写入） */
    fun writeSingleBlock(
        tag: TagHandle,
        sectorIndex: Int,
        blockInSector: Int,
        data16Hex: String,
        keyHex: String,
        useKeyB: Boolean = true,
        autoFixBlock0Bcc: Boolean = true,
        allowRawInvalidAccessBits: Boolean = cn.nfctoolbox.protocol.TransitWriteSafetyGuard.globalUnrestrictedExpertMode
    ): Result<Unit> = runCatching {
        require(HexUtils.isValidHex(keyHex, 6)) { "请先配置或输入有效的 6 字节密钥 (12 位十六进制)" }
        require(HexUtils.isValidHex(data16Hex, 16)) { "M1 单块数据必须为 32 位十六进制 (16 字节)" }
        val mc = tag.mifareClassic() ?: error("不支持 Mifare Classic 操作")
        val keyBytes = keyHex.hexToByteArray()
        val dataBytes = data16Hex.hexToByteArray()

        mc.useConnected { port ->
            val count = port.getBlockCountInSector(sectorIndex)
            require(blockInSector in 0 until count) { "块索引超出当前扇区范围 (0..${count - 1})" }
            val isTrailer = blockInSector == count - 1
            if (isTrailer && !allowRawInvalidAccessBits) {
                require(AccessBitsCodec.isValidAccessBits(dataBytes.copyOfRange(6, 9))) {
                    "提示：待写入的扇区尾块控制位 (Access Bits) 非标准格式；如确需强写原始尾块，请开启无限制专家模式"
                }
            }
            if (sectorIndex == 0 && blockInSector == 0 && autoFixBlock0Bcc) {
                validateAndFixBlock0Bcc(dataBytes)
            }
            val ok = if (useKeyB) port.authenticateSectorWithKeyB(sectorIndex, keyBytes)
            else port.authenticateSectorWithKeyA(sectorIndex, keyBytes)
            require(ok) { "扇区 $sectorIndex 密钥认证失败" }
            val absBlock = port.sectorToBlock(sectorIndex) + blockInSector
            port.writeBlock(absBlock, dataBytes)
        }
    }

    /** 解析 Mifare Application Directory (NXP AN10787 MAD1/MAD2) 扇区应用分配目录及 CRC-8 校验状态 */
    fun parseMadDirectory(dump: MifareCardDump): Pair<Boolean, List<Pair<Int, String>>> {
        val sec0 = dump.sectors.firstOrNull { it.sectorIndex == 0 } ?: return false to emptyList()
        val b1Hex = sec0.blocks.getOrNull(1) ?: return false to emptyList()
        val b2Hex = sec0.blocks.getOrNull(2) ?: return false to emptyList()
        if (!HexUtils.isValidHex(b1Hex, 16) || !HexUtils.isValidHex(b2Hex, 16)) return false to emptyList()

        val b1 = b1Hex.hexToByteArray()
        val b2 = b2Hex.hexToByteArray()
        val expectedCrc = MadCrc8Calculator.computeMadCrc8(b1.copyOfRange(1, 16) + b2)
        val crcOk = b1[0] == expectedCrc
        val madBytes = b1 + b2

        val entries = mutableListOf<Pair<Int, String>>()
        for (sec in 1..15) {
            val aidCluster = madBytes[sec * 2 + 1].toInt() and 0xFF
            val aidFunc = madBytes[sec * 2].toInt() and 0xFF
            val aidCode = "%02X%02X".format(aidCluster, aidFunc)
            val meaning = when (aidCode) {
                "0000" -> "空闲扇区 (Free)"
                "E103" -> "NFC Forum 标准 NDEF 数据区 (0xE103)"
                "0001" -> "缺陷跳过扇区"
                "0002" -> "保留扇区"
                else -> "专有应用 AID=0x$aidCode"
            }
            if (aidCode != "0000") entries += sec to meaning
        }
        return crcOk to entries
    }

    fun writeDumpToTarget(
        targetTag: TagHandle,
        sourceDump: MifareCardDump,
        targetKeysHex: List<String>,
        writeBlock0Uid: Boolean = false,
        writeSectorTrailers: Boolean = false,
        selectedSectors: Set<Int>? = null,
        unrestrictedMode: Boolean = false,
        authMode: MifareKeyAuthMode = MifareKeyAuthMode.KEY_COLLISION_DICT,
        customKeyConfig: CustomMifareKeyConfig = CustomMifareKeyConfig()
    ): Result<Int> = runCatching {
        cn.nfctoolbox.protocol.TransitWriteSafetyGuard.ensureNotProtectedTransitOrBankCard(targetTag, unrestrictedMode)
        val mc = targetTag.mifareClassic() ?: error("目标卡不支持 Mifare Classic 写入")
        val dictKeys = targetKeysHex
            .distinct()
            .filter { HexUtils.isValidHex(it, 6) }
            .map { it.hexToByteArray() }

        var writtenBlocks = 0
        mc.useConnected { port ->
            val customMap = if (authMode == MifareKeyAuthMode.CUSTOM_KNOWN_KEY) {
                DumpAndKeyCodec.parseCustomSectorKeyMap(customKeyConfig, port.sectorCount)
            } else emptyMap()

            for (sec in sourceDump.sectors) {
                if (sec.sectorIndex >= port.sectorCount) continue
                if (selectedSectors != null && sec.sectorIndex !in selectedSectors) continue
                val authed = if (authMode == MifareKeyAuthMode.CUSTOM_KNOWN_KEY) {
                    val (candA, candB) = customMap[sec.sectorIndex] ?: (emptyList<String>() to emptyList<String>())
                    val okB = candB.any { k -> runCatching { port.authenticateSectorWithKeyB(sec.sectorIndex, k.hexToByteArray()) }.getOrDefault(false) }
                    val okA = !okB && candA.any { k -> runCatching { port.authenticateSectorWithKeyA(sec.sectorIndex, k.hexToByteArray()) }.getOrDefault(false) }
                    okB || okA || (customKeyConfig.fallbackToVaultOnMiss && authenticateForWrite(port, sec.sectorIndex, dictKeys))
                } else {
                    authenticateForWrite(port, sec.sectorIndex, dictKeys)
                }
                if (!authed) continue
                val firstBlock = port.sectorToBlock(sec.sectorIndex)
                val count = port.getBlockCountInSector(sec.sectorIndex)
                sec.blocks.forEachIndexed { idx, blockHex ->
                    if (blockHex == null || !HexUtils.isValidHex(blockHex, 16)) return@forEachIndexed
                    val isBlock0 = sec.sectorIndex == 0 && idx == 0
                    val isTrailer = idx == count - 1
                    if (isBlock0 && !writeBlock0Uid) return@forEachIndexed
                    if (isTrailer && !writeSectorTrailers) return@forEachIndexed

                    val bytes = blockHex.hexToByteArray()
                    if (isBlock0 && !unrestrictedMode) validateAndFixBlock0Bcc(bytes)
                    if (isTrailer && !unrestrictedMode) {
                        require(AccessBitsCodec.isValidAccessBits(bytes.copyOfRange(6, 9))) {
                            "扇区 ${sec.sectorIndex} 尾块控制位非标准格式，如需强写原始尾块请开启无限制专家模式"
                        }
                    }
                    port.writeBlock(firstBlock + idx, bytes)
                    writtenBlocks++
                }
            }
        }
        writtenBlocks
    }

    fun writeBlock0MagicUid(
        tag: TagHandle,
        newUid4Bytes: ByteArray,
        manufacturerTail11Bytes: ByteArray = "0804006263646566676869".hexToByteArray(),
        knownKeysHex: List<String> = DumpAndKeyCodec.STANDARD_PUBLIC_KEYS
    ): Result<String> = runCatching {
        require(newUid4Bytes.size == 4) { "Mifare Classic 0 块改写需提供 4 字节 UID" }
        require(manufacturerTail11Bytes.size == 11) { "厂商参数尾部需为 11 字节" }
        val bcc = HexUtils.computeBcc(newUid4Bytes)
        val block0 = newUid4Bytes + byteArrayOf(bcc) + manufacturerTail11Bytes
        check(block0.size == 16)

        val mc = tag.mifareClassic()
        if (mc != null) {
            val cuidOk = runCatching {
                mc.useConnected { port ->
                    val keys = (knownKeysHex + DumpAndKeyCodec.STANDARD_PUBLIC_KEYS)
                        .distinct().filter { HexUtils.isValidHex(it, 6) }.map { it.hexToByteArray() }
                    if (authenticateForWrite(port, 0, keys)) {
                        port.writeBlock(0, block0)
                        true
                    } else false
                }
            }.getOrDefault(false)
            if (cuidOk) return@runCatching "CUID 模式写入 0 扇区 0 块成功（新 UID=${newUid4Bytes.toHexString()}, BCC=${"%02X".format(bcc)}）"
        }

        // 尝试三代 Gen3 APDU 直写模式
        if (MagicCardOps.writeGen3MagicBlock0(tag, newUid4Bytes, manufacturerTail11Bytes).isSuccess) {
            return@runCatching "Gen3 APDU 模式写入 0 扇区 0 块成功（新 UID=${newUid4Bytes.toHexString()}）"
        }

        // 回退一代 UID 后门帧模式
        val nfcA = tag.nfcA() ?: error("CUID/Gen3 写入未响应，且无法打开 NfcA 通道")
        nfcA.useConnected { raw ->
            raw.timeoutMs = 800
            val r1 = runCatching { raw.transceive(byteArrayOf(0x40)) }.getOrNull()
            val r2 = runCatching { raw.transceive(byteArrayOf(0x43)) }.getOrNull()
            if (r1 == null || r2 == null) {
                error("卡片拒绝 CUID/Gen3 写入且手机 NFC 控制器不支持一代 UID 7-bit 后门帧（建议使用 CUID 二代卡）")
            }
            val writeCmd = Crc14443.appendCrcA(byteArrayOf(0xA0.toByte(), 0x00))
            raw.transceive(writeCmd)
            raw.transceive(Crc14443.appendCrcA(block0))
        }
        "一代 UID 后门模式写入 0 扇区 0 块完成（新 UID=${newUid4Bytes.toHexString()}）"
    }

    fun configureSectorSecurity(
        tag: TagHandle,
        sectorIndex: Int,
        currentKeyHex: String,
        newKeyAHex: String,
        newKeyBHex: String,
        lockReadOnly: Boolean = false,
        requireKeyBForWrite: Boolean = true
    ): Result<Unit> = runCatching {
        require(HexUtils.isValidHex(currentKeyHex, 6) && HexUtils.isValidHex(newKeyAHex, 6) && HexUtils.isValidHex(newKeyBHex, 6)) {
            "Mifare 密钥必须为 12 位十六进制（6 字节）"
        }
        val mc = tag.mifareClassic() ?: error("不支持 Mifare Classic 操作")
        val accessBytes = when {
            lockReadOnly -> AccessBitsCodec.READ_ONLY_LOCKED_ACCESS_BYTES
            requireKeyBForWrite -> AccessBitsCodec.KEYB_PROTECTED_WRITE_ACCESS_BYTES
            else -> AccessBitsCodec.FACTORY_DEFAULT_ACCESS_BYTES
        }
        check(AccessBitsCodec.isValidAccessBits(accessBytes))

        val newTrailer = newKeyAHex.hexToByteArray() + accessBytes + newKeyBHex.hexToByteArray()
        check(newTrailer.size == 16)

        mc.useConnected { port ->
            val curKey = currentKeyHex.hexToByteArray()
            val authed = port.authenticateSectorWithKeyB(sectorIndex, curKey) ||
                port.authenticateSectorWithKeyA(sectorIndex, curKey)
            require(authed) { "扇区 $sectorIndex 当前密钥认证失败" }
            val trailerBlock = port.sectorToBlock(sectorIndex) + port.getBlockCountInSector(sectorIndex) - 1
            port.writeBlock(trailerBlock, newTrailer)
        }
    }

    /** B27 & B28 升级版：不内置任何固定密钥，所有当前认证密钥与目标 MAD/NDEF/KeyB 密钥均由用户配置传入 */
    fun formatMifareClassicForNdef(
        tag: TagHandle,
        currentKeyHex: String,
        startSector: Int = 1,
        endSectorInclusive: Int? = null,
        targetMadKeyAHex: String = currentKeyHex,
        targetNdefKeyAHex: String = currentKeyHex,
        targetKeyBHex: String = currentKeyHex,
        initialNdefPayload: ByteArray? = null
    ): Result<Int> = runCatching {
        require(HexUtils.isValidHex(currentKeyHex, 6)) { "请先在密钥配置中提供目标卡片当前的 6 字节扇区密钥（本项目不内置任何默认密钥）" }
        require(HexUtils.isValidHex(targetMadKeyAHex, 6) && HexUtils.isValidHex(targetNdefKeyAHex, 6) && HexUtils.isValidHex(targetKeyBHex, 6)) {
            "请提供有效的 6 字节目标 MAD / NDEF / KeyB 密钥"
        }
        val mc = tag.mifareClassic() ?: error("不支持 Mifare Classic 格式化")
        val curKey = currentKeyHex.hexToByteArray()
        val madKeyA = targetMadKeyAHex.hexToByteArray()
        val ndefKeyA = targetNdefKeyAHex.hexToByteArray()
        val defaultKeyB = targetKeyBHex.hexToByteArray()

        val fullTlvStream: ByteArray = if (initialNdefPayload == null) {
            byteArrayOf(0x03, 0x00, 0xFE.toByte())
        } else {
            val header = if (initialNdefPayload.size < 0xFF) {
                byteArrayOf(0x03, initialNdefPayload.size.toByte())
            } else {
                byteArrayOf(
                    0x03,
                    0xFF.toByte(),
                    ((initialNdefPayload.size ushr 8) and 0xFF).toByte(),
                    (initialNdefPayload.size and 0xFF).toByte()
                )
            }
            header + initialNdefPayload + byteArrayOf(0xFE.toByte())
        }

        mc.useConnected { port ->
            val lastSec = (endSectorInclusive ?: (port.sectorCount - 1)).coerceAtMost(port.sectorCount - 1)
            require(startSector in 1..lastSec) { "NDEF 数据存储扇区范围非法: $startSector..$lastSec" }

            if (port.authenticateSectorWithKeyA(0, curKey) || port.authenticateSectorWithKeyB(0, curKey) ||
                port.authenticateSectorWithKeyA(0, madKeyA)
            ) {
                val madBlock1 = ByteArray(16)
                val madBlock2 = ByteArray(16)
                madBlock1[1] = 0x01 // Info Byte: NDEF Sector Pointer = Sector 1
                for (s in startSector..minOf(lastSec, 15)) {
                    val pos = s * 2
                    val target = if (pos < 16) madBlock1 else madBlock2
                    val offset = pos % 16
                    target[offset] = 0x03.toByte()
                    target[offset + 1] = 0xE1.toByte()
                }
                // 计算字节 1..31 的标准 MAD CRC-8 并填入 madBlock1[0]
                val crcInput = madBlock1.copyOfRange(1, 16) + madBlock2
                madBlock1[0] = MadCrc8Calculator.computeMadCrc8(crcInput)

                port.writeBlock(1, madBlock1)
                port.writeBlock(2, madBlock2)
                val madTrailer = madKeyA + byteArrayOf(0x78, 0x77, 0x88.toByte(), 0xC1.toByte()) + defaultKeyB
                port.writeBlock(3, madTrailer)
            }

            var formattedCount = 0
            var streamOffset = 0
            val ndefTrailer = ndefKeyA + byteArrayOf(0x7F, 0x07, 0x88.toByte(), 0x40) + defaultKeyB

            for (s in startSector..lastSec) {
                if (s == 16) continue
                val ok = port.authenticateSectorWithKeyA(s, curKey) ||
                    port.authenticateSectorWithKeyB(s, curKey) ||
                    port.authenticateSectorWithKeyA(s, ndefKeyA)
                if (!ok) continue
                val first = port.sectorToBlock(s)
                val count = port.getBlockCountInSector(s)
                for (b in 0 until count - 1) {
                    val blockBuf = ByteArray(16)
                    if (streamOffset < fullTlvStream.size) {
                        val copyLen = minOf(16, fullTlvStream.size - streamOffset)
                        System.arraycopy(fullTlvStream, streamOffset, blockBuf, 0, copyLen)
                        streamOffset += copyLen
                    }
                    port.writeBlock(first + b, blockBuf)
                }
                port.writeBlock(first + count - 1, ndefTrailer)
                formattedCount++
            }
            require(streamOffset >= fullTlvStream.size) {
                "M1 可写 NDEF 扇区容量不足（需 ${fullTlvStream.size} 字节，实际仅写入 $streamOffset 字节）"
            }
            formattedCount
        }
    }

    /** 真机 M1 扇区级 NDEF TLV 直接回读（不依赖 Android 系统冻结的 Tag.ndef() 缓存对象） */
    fun readNdefFromMifareClassicSectors(
        tag: TagHandle,
        ndefReadKeyHex: String,
        startSector: Int = 1
    ): Result<ByteArray?> = runCatching {
        require(HexUtils.isValidHex(ndefReadKeyHex, 6)) { "请提供有效的 6 字节读取密钥" }
        val mc = tag.mifareClassic() ?: return@runCatching null
        val keyBytes = ndefReadKeyHex.hexToByteArray()
        val out = java.io.ByteArrayOutputStream()
        mc.useConnected { port ->
            for (s in startSector until port.sectorCount) {
                if (s == 16) continue
                val ok = port.authenticateSectorWithKeyA(s, keyBytes) || port.authenticateSectorWithKeyB(s, keyBytes)
                if (!ok) break
                val first = port.sectorToBlock(s)
                val count = port.getBlockCountInSector(s)
                for (b in 0 until count - 1) {
                    out.write(port.readBlock(first + b))
                }
                val parsed = extractFirstNdefTlvPayload(out.toByteArray())
                if (parsed != null) return@runCatching parsed
            }
        }
        extractFirstNdefTlvPayload(out.toByteArray())
    }

    private fun extractFirstNdefTlvPayload(bytes: ByteArray): ByteArray? {
        var idx = 0
        while (idx < bytes.size) {
            val t = bytes[idx].toInt() and 0xFF
            if (t == 0x00) { idx++; continue }
            if (t == 0xFE) return null
            if (idx + 1 >= bytes.size) return null
            val b1 = bytes[idx + 1].toInt() and 0xFF
            val (len, valStart) = if (b1 == 0xFF) {
                if (idx + 3 >= bytes.size) return null
                (((bytes[idx + 2].toInt() and 0xFF) shl 8) or (bytes[idx + 3].toInt() and 0xFF)) to (idx + 4)
            } else {
                b1 to (idx + 2)
            }
            if (t == 0x03) {
                return if (len > 0 && valStart + len <= bytes.size) bytes.copyOfRange(valStart, valStart + len) else null
            }
            idx = valStart + len
        }
        return null
    }

    /** 擦除所有可认证扇区的用户数据块（保留 Block 0 厂商区与各扇区尾块） */
    fun eraseAllDataBlocks(
        tag: TagHandle,
        knownKeysHex: List<String> = DumpAndKeyCodec.STANDARD_PUBLIC_KEYS
    ): Result<Int> = runCatching {
        val mc = tag.mifareClassic() ?: error("不支持 Mifare Classic 擦除")
        val keys = (knownKeysHex + DumpAndKeyCodec.STANDARD_PUBLIC_KEYS)
            .distinct()
            .filter { HexUtils.isValidHex(it, 6) }
            .map { it.hexToByteArray() }
        var erased = 0
        val zeros = ByteArray(16)
        mc.useConnected { port ->
            for (s in 0 until port.sectorCount) {
                if (!authenticateForWrite(port, s, keys)) continue
                val first = port.sectorToBlock(s)
                val count = port.getBlockCountInSector(s)
                for (b in 0 until count - 1) {
                    if (s == 0 && b == 0) continue
                    port.writeBlock(first + b, zeros)
                    erased++
                }
            }
        }
        erased
    }

    private fun authenticateForWrite(port: MifareClassicPort, sector: Int, keys: List<ByteArray>): Boolean {
        for (k in keys) {
            if (runCatching { port.authenticateSectorWithKeyB(sector, k) }.getOrDefault(false)) return true
            if (runCatching { port.authenticateSectorWithKeyA(sector, k) }.getOrDefault(false)) return true
        }
        return false
    }

    private fun validateAndFixBlock0Bcc(block0: ByteArray) {
        block0[4] = HexUtils.computeBcc(block0.copyOfRange(0, 4))
    }
}
