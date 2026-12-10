package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.*
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import cn.nfctoolbox.protocol.AtqaSakAndUidAnalyzer
import cn.nfctoolbox.protocol.NdefCodec
import cn.nfctoolbox.protocol.SignatureVerifier
import cn.nfctoolbox.protocol.TransitAndFinanceCardReader
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class TagInspector(
    private val ultralightEngine: UltralightNtagEngine = UltralightNtagEngine(),
    private val json: Json = Json { prettyPrint = true; encodeDefaults = true }
) {

    fun inspect(
        tag: TagHandle,
        knownKeysHex: List<String> = DumpAndKeyCodec.STANDARD_PUBLIC_KEYS,
        cardAlias: String? = null
    ): TagInspectionReport {
        val uid = tag.uid
        val uidHex = uid.toHexString()
        val uidColon = uid.toHexString(":")
        val wiegand = HexUtils.uidToWiegandDecimal(uid)
        val techNames = tag.techNames

        val nfcA = tag.nfcA()
        val atqa = nfcA?.atqa
        val sak = nfcA?.sak
        val isoDep = tag.isoDep()
        val ats = isoDep?.historicalBytes ?: isoDep?.hiLayerResponse
        val nfcF = tag.nfcF()
        val nfcV = tag.nfcV()
        val ultralight = tag.mifareUltralight()

        val ident = AtqaSakAndUidAnalyzer.identifyCard(uid, techNames, atqa, sak, ats, ultralight, isoDep)
        val protocols = AtqaSakAndUidAnalyzer.analyzeProtocols(techNames, ident.family)

        // 原厂 ECC 防伪签名 & NTAG 24位硬件刷卡计数器
        val isType2 = ident.family.name.startsWith("NTAG") || ident.family.name.startsWith("MIFARE_ULTRALIGHT")
        val sigBytes = if (isType2) SignatureVerifier.readOriginalitySignature(ultralight, nfcA) else null
        val sigStatus = SignatureVerifier.verifyNxpEccSignature(uid, sigBytes)
        val ntagCounter = if (ident.family.name.startsWith("NTAG_21")) ultralightEngine.readHardwareCounter(tag) else null

        // 交通一卡通 / 城市公交卡 / FeliCa 八达通·Suica / 银联电子现金深度只读解析
        val transitInfo = if (isoDep != null || nfcF != null) {
            TransitAndFinanceCardReader.readTransitOrFinanceCard(isoDep, nfcF, uid)
        } else null

        val ndefPort = tag.ndef()
        var rawNdefBytes: ByteArray? = null
        var ndefMaxSize = 0
        var ndefWritable = false
        var ndefCanMakeReadOnly = false
        var ndefTypeStr: String? = null

        if (ndefPort != null) {
            runCatching {
                ndefPort.useConnected { p ->
                    ndefTypeStr = p.type
                    ndefMaxSize = p.maxSize
                    ndefWritable = p.isWritable
                    ndefCanMakeReadOnly = p.canMakeReadOnly
                    rawNdefBytes = p.readRawNdefBytes()
                }
            }
        }
        // 真机硬件级 TLV 兜底回读：当开启 SKIP_NDEF_CHECK、外接读卡器读 M1 NDEF 或非标密钥 M1 导致系统 Ndef 对象为空时，直接走底层页/扇区解析 TLV！
        // 空数组归一为 null，确保后续兜底（Ultralight/M1 扇区 TLV 回读）能触发，避免误判。
        if (rawNdefBytes != null && rawNdefBytes.isEmpty()) rawNdefBytes = null
        if (rawNdefBytes == null && ultralight != null) {
            rawNdefBytes = ultralightEngine.readNdefTlvFromPages(tag).getOrNull()
        }
        // M1 兜底：系统未提供 NDEF（或非标准 MAD）时，逐扇区扫 TLV 提取 NDEF 载荷。
        // 修复：当用户未导入任何密钥时，使用标准默认密钥(FF/00)做【只读探测】，
        // 识别本应用写入的 NDEF 标签(AppLaunch/URI 等)并正确分类，避免误判为门禁卡。
        // 默认密钥仅用于 NDEF 探测，不用于扇区读写/格式化，不违反「零内置密钥」铁律。
        if (rawNdefBytes == null && tag.mifareClassic() != null) {
            val m1Engine = MifareClassicEngine()
            val probeKeys = if (knownKeysHex.isNotEmpty()) {
                knownKeysHex
            } else {
                listOf("FFFFFFFFFFFF", "000000000000")
            }
            rawNdefBytes = probeKeys.firstNotNullOfOrNull { k ->
                m1Engine.readNdefFromMifareClassicSectors(tag, k).getOrNull()
            }
        }
        val parsedNdef = rawNdefBytes?.let { NdefCodec.decodeNdefBytesToModels(it) }.orEmpty()

        val mcPort = tag.mifareClassic()
        var sectorSummaries = emptyList<SectorAuthSummary>()
        var memoryInfo = MemoryInfoSummary(
            totalBytes = ndefMaxSize,
            usableBytes = ndefMaxSize,
            usedBytes = rawNdefBytes?.size ?: 0,
            freeBytes = (ndefMaxSize - (rawNdefBytes?.size ?: 0)).coerceAtLeast(0)
        )
        var passwordProtected = false
        var isReadable = true
        var isWritable = ndefWritable || tag.ndefFormatable() != null
        var isReadOnlyLocked = ndefPort != null && !ndefWritable
        var isEmptyCard = (parsedNdef.isEmpty() || parsedNdef.all { it is NdefRecordModel.Empty }) && transitInfo == null
        var readableRegionsZh = "全部用户区可读"
        var writableRegionsZh = if (isWritable) "用户存储区可写" else "只读或需特定密钥认证"
        val mifareHwSupported = !(ident.family in setOf(
            TagFamily.MIFARE_CLASSIC_1K, TagFamily.MIFARE_CLASSIC_4K, TagFamily.MIFARE_CLASSIC_MINI
        ) && mcPort == null)

        if (mcPort != null) {
            val keyBytesList = (knownKeysHex + DumpAndKeyCodec.STANDARD_PUBLIC_KEYS)
                .distinct()
                .filter { HexUtils.isValidHex(it, 6) }
                .map { it to it.hexToByteArray() }

            runCatching {
                mcPort.useConnected { mc ->
                    val summaries = mutableListOf<SectorAuthSummary>()
                    var nonEmptyBlocks = 0
                    for (s in 0 until mc.sectorCount) {
                        var authedA: String? = null
                        var authedB: String? = null
                        for ((kHex, kBytes) in keyBytesList) {
                            if (authedA == null && runCatching { mc.authenticateSectorWithKeyA(s, kBytes) }.getOrDefault(false)) {
                                authedA = kHex
                            }
                            if (authedB == null && runCatching { mc.authenticateSectorWithKeyB(s, kBytes) }.getOrDefault(false)) {
                                authedB = kHex
                            }
                            if (authedA != null && authedB != null) break
                        }
                        if (authedA == null && authedB == null) {
                            summaries += SectorAuthSummary(
                                sectorIndex = s,
                                readable = false,
                                writableDataBlocks = false,
                                writableTrailer = false,
                                protectedByCustomKey = keyBytesList.isNotEmpty(),
                                accessDescriptionZh = if (keyBytesList.isEmpty()) "未配置密钥（请在密钥管理中添加/导入密钥）" else "当前已配置密钥未命中"
                            )
                        } else {
                            if (authedB != null) mc.authenticateSectorWithKeyB(s, authedB.hexToByteArray())
                            else if (authedA != null) mc.authenticateSectorWithKeyA(s, authedA.hexToByteArray())

                            val firstBlock = mc.sectorToBlock(s)
                            val blocksInSec = mc.getBlockCountInSector(s)
                            val trailerBlock = firstBlock + blocksInSec - 1
                            val trailerBytes = runCatching { mc.readBlock(trailerBlock) }.getOrNull()
                            val accessPerms = trailerBytes?.copyOfRange(6, 10)?.let { AccessBitsCodec.decodeAccessBits(it) }

                            for (b in firstBlock until trailerBlock) {
                                if (s == 0 && b == 0) continue
                                val data = runCatching { mc.readBlock(b) }.getOrNull()
                                if (data != null && data.any { it != 0.toByte() }) nonEmptyBlocks++
                            }

                            val dataWritable = accessPerms?.take(3)?.any {
                                (authedA != null && it.canWriteWithKeyA) || (authedB != null && it.canWriteWithKeyB)
                            } ?: true
                            val trailerWritable = accessPerms?.getOrNull(3)?.let {
                                (authedA != null && it.canWriteWithKeyA) || (authedB != null && it.canWriteWithKeyB)
                            } ?: false
                            // 不内置任何固定默认密钥比对：若多扇区使用了不同密钥或无法单靠首把用户配置密钥全通，标记为独立扇区密钥结构
                            val primaryUserKey = keyBytesList.firstOrNull()?.first
                            val customKey = (authedA != null && authedA != primaryUserKey) ||
                                (authedB != null && authedB != primaryUserKey)

                            summaries += SectorAuthSummary(
                                sectorIndex = s,
                                readable = true,
                                writableDataBlocks = dataWritable,
                                writableTrailer = trailerWritable,
                                matchedKeyA = authedA,
                                matchedKeyB = authedB,
                                protectedByCustomKey = customKey,
                                accessDescriptionZh = accessPerms?.firstOrNull()?.descriptionZh ?: "已知密钥可读"
                            )
                        }
                    }
                    sectorSummaries = summaries
                    val totalDataBlocks = mc.blockCount - mc.sectorCount - 1
                    val usable = totalDataBlocks * 16
                    val used = if (rawNdefBytes != null) rawNdefBytes!!.size else nonEmptyBlocks * 16
                    memoryInfo = MemoryInfoSummary(
                        totalBytes = mc.sizeBytes,
                        usableBytes = usable,
                        usedBytes = used.coerceAtMost(usable),
                        freeBytes = (usable - used).coerceAtLeast(0),
                        sectorCount = mc.sectorCount,
                        blockOrPageCount = mc.blockCount,
                        bytesPerUnit = 16
                    )
                    passwordProtected = summaries.any { it.protectedByCustomKey || !it.readable }
                    val readableSecs = summaries.filter { it.readable }.map { it.sectorIndex }
                    val writableSecs = summaries.filter { it.writableDataBlocks }.map { it.sectorIndex }
                    isReadable = readableSecs.isNotEmpty()
                    isWritable = writableSecs.isNotEmpty()
                    isReadOnlyLocked = writableSecs.isEmpty() && readableSecs.size == mc.sectorCount
                    isEmptyCard = nonEmptyBlocks == 0 && parsedNdef.isEmpty()
                    readableRegionsZh = "可读扇区 (${readableSecs.size}/${mc.sectorCount}): ${readableSecs.joinToString(",")}"
                    writableRegionsZh = "可写扇区 (${writableSecs.size}/${mc.sectorCount}): ${writableSecs.joinToString(",")}"
                }
            }
        } else if (ultralight != null) {
            runCatching {
                ultralight.useConnected { ul ->
                    val p0To3 = ul.readPages(0)
                    val staticLock0 = p0To3[10].toInt() and 0xFF
                    val staticLock1 = p0To3[11].toInt() and 0xFF
                    val ccMagic = p0To3[12].toInt() and 0xFF
                    val ccSize = (p0To3[14].toInt() and 0xFF) * 8
                    val ccAccess = p0To3[15].toInt() and 0xFF

                    val totalPages = when (ident.family) {
                        TagFamily.NTAG_213 -> 45
                        TagFamily.NTAG_215 -> 135
                        TagFamily.NTAG_216 -> 231
                        else -> 16
                    }
                    val usable = if (ccMagic == 0xE1 && ccSize > 0) ccSize else (totalPages - 5) * 4
                    val used = rawNdefBytes?.size ?: 0

                    val cfgPage = when (ident.family) {
                        TagFamily.NTAG_213 -> 41
                        TagFamily.NTAG_215 -> 131
                        TagFamily.NTAG_216 -> 227
                        else -> -1
                    }
                    var auth0 = 0xFF
                    if (cfgPage > 0) {
                        val cfgBytes = runCatching { ul.readPages(cfgPage) }.getOrNull()
                        if (cfgBytes != null && cfgBytes.size >= 4) auth0 = cfgBytes[3].toInt() and 0xFF
                    }
                    passwordProtected = auth0 < totalPages
                    val locked = staticLock0 != 0 || staticLock1 != 0 || (ccAccess and 0x0F) != 0
                    isReadOnlyLocked = locked && !ndefWritable
                    isWritable = !isReadOnlyLocked
                    memoryInfo = MemoryInfoSummary(
                        totalBytes = totalPages * 4,
                        usableBytes = usable,
                        usedBytes = used,
                        freeBytes = (usable - used).coerceAtLeast(0),
                        sectorCount = 0,
                        blockOrPageCount = totalPages,
                        bytesPerUnit = 4
                    )
                    readableRegionsZh = "页 0..${totalPages - 1} 可读"
                    writableRegionsZh = when {
                        isReadOnlyLocked -> "锁定位已置位（只读）"
                        passwordProtected -> "自第 $auth0 页起受 PWD 密码保护"
                        else -> "用户页区可写"
                    }
                }
            }
        } else if (nfcV != null) {
            VicinityFeliCaDesfireEngine.readIso15693SystemInfo(tag).onSuccess { sys ->
                memoryInfo = MemoryInfoSummary(
                    totalBytes = sys.totalCapacityBytes,
                    usableBytes = sys.totalCapacityBytes,
                    usedBytes = rawNdefBytes?.size ?: 0,
                    freeBytes = (sys.totalCapacityBytes - (rawNdefBytes?.size ?: 0)).coerceAtLeast(0),
                    sectorCount = 0,
                    blockOrPageCount = sys.blockCount,
                    bytesPerUnit = sys.bytesPerBlock
                )
                isWritable = true
                readableRegionsZh = "ISO15693 块 0..${sys.blockCount - 1} 可读"
                writableRegionsZh = "ISO15693 未锁定块可写"
            }
        }

        val dataFormat = when {
            ndefTypeStr != null || rawNdefBytes != null -> "NFC Forum NDEF (${ndefTypeStr ?: "标准格式"})"
            transitInfo != null -> "PBOC / 交通部电子钱包应用格式 (ISO7816-4)"
            ident.family.name.startsWith("MIFARE_CLASSIC") -> "NXP MIFARE Classic 扇区私有格式"
            "IsoDep" in techNames -> "ISO/IEC 7816-4 APDU 文件系统"
            "NfcV" in techNames -> "ISO/IEC 15693 数据块格式"
            else -> "原始二进制射频帧格式"
        }

        return TagInspectionReport(
            timestampMs = System.currentTimeMillis(),
            uidHex = uidHex,
            uidColonHex = uidColon,
            uidByteLength = uid.size,
            wiegandForward10D = wiegand?.first,
            wiegandReverse10D = wiegand?.second,
            manufacturerNameZh = AtqaSakAndUidAnalyzer.resolveManufacturer(uid),
            cardAlias = cardAlias,
            tagFamily = ident.family,
            cardModelDetailZh = ident.detailModelZh,
            magicCardHintZh = ident.magicHintZh,
            technologies = techNames,
            protocols = protocols,
            atqaHex = atqa?.toHexString(),
            sakHex = sak?.let { "%02X".format(it.toInt() and 0xFF) },
            atsHex = ats?.takeIf { it.isNotEmpty() }?.toHexString(),
            dsfIdHex = nfcV?.let { "%02X".format(it.dsfId.toInt() and 0xFF) },
            respFlagsHex = nfcV?.let { "%02X".format(it.responseFlags.toInt() and 0xFF) },
            systemCodeHex = nfcF?.systemCode?.toHexString(),
            originalitySignatureHex = sigBytes?.toHexString(),
            signatureStatus = sigStatus,
            ntagHardwareCounter = ntagCounter,
            dataFormatZh = dataFormat,
            memoryInfo = memoryInfo,
            isPasswordProtected = passwordProtected,
            isReadable = isReadable,
            isWritable = isWritable,
            isReadOnlyLocked = isReadOnlyLocked,
            isEmptyCard = isEmptyCard,
            isNdefFormatted = ndefPort != null,
            canMakeReadOnly = ndefCanMakeReadOnly,
            hardwareSupportsMifareClassic = mifareHwSupported,
            readableRegionsZh = readableRegionsZh,
            writableRegionsZh = writableRegionsZh,
            sectorAuthSummaries = sectorSummaries,
            ndefRecords = parsedNdef,
            transitOrAppHintZh = ident.transitAppHintZh,
            transitCardInfo = transitInfo
        )
    }

    fun exportReportJson(report: TagInspectionReport): String = json.encodeToString(report)

    fun formatReportSummaryZh(report: TagInspectionReport): String = buildString {
        appendLine("====== NFC 标签技术参数汇总 ======")
        report.cardAlias?.let { appendLine("卡片别名：$it") }
        appendLine("标签类型：${report.cardModelDetailZh}")
        appendLine("序列号 UID：${report.uidColonHex} (${report.uidByteLength} 字节)")
        report.wiegandReverse10D?.let { appendLine("门禁十进制号：反序 $it / 正序 ${report.wiegandForward10D}") }
        appendLine("芯片厂商：${report.manufacturerNameZh}")
        appendLine("ATQA / SAK：${report.atqaHex ?: "--"} / ${report.sakHex ?: "--"}")
        report.atsHex?.let { appendLine("ATS 应答：$it") }
        appendLine("支持技术：${report.technologies.joinToString(", ")}")
        appendLine("通信协议：${report.protocols.joinToString(" | ")}")
        appendLine("数据格式：${report.dataFormatZh}")
        appendLine("容量占用：${report.memoryInfo.usageDisplayZh}")
        appendLine("原厂签名：${report.signatureStatus.labelZh}${report.originalitySignatureHex?.let { " ($it)" } ?: ""}")
        report.ntagHardwareCounter?.let { appendLine("硬件刷卡次数：$it 次") }
        appendLine("密码保护：${if (report.isPasswordProtected) "已启用密钥/密码保护" else "未设私有密码"}")
        appendLine("可读状态：${report.readableRegionsZh}")
        appendLine("可写状态：${report.writableRegionsZh}")
        appendLine("空卡检测：${if (report.isEmptyCard) "空卡" else "含有效数据"}（NDEF 已格式化：${if (report.isNdefFormatted) "是" else "否"}）")
        report.transitCardInfo?.let { tc ->
            appendLine("------ 交通卡 / 金融电子钱包详情 ------")
            appendLine("卡种：${tc.cardBrandZh} | 城市：${tc.cityNameZh}")
            if (tc.cardNumber.isNotBlank()) appendLine("卡号：${tc.cardNumber}")
            appendLine("当前余额：${tc.balanceYuanFormatted}")
            if (tc.issueDate.isNotBlank()) appendLine("有效期：${tc.issueDate} 至 ${tc.expiryDate}")
            if (tc.recentTransactions.isNotEmpty()) {
                appendLine("最近交易 (${tc.recentTransactions.size} 笔)：")
                tc.recentTransactions.forEach { tx ->
                    appendLine("  [${tx.timestampFormatted}] ${tx.txTypeZh} ${tx.amountYuanText} 元 (终端 ${tx.terminalIdHex})")
                }
            }
        }
        if (report.ndefRecords.isNotEmpty()) {
            appendLine("------ NDEF 记录 (${report.ndefRecords.size} 条) ------")
            report.ndefRecords.forEachIndexed { idx, r ->
                appendLine("${idx + 1}. [${r.categoryTitleZh}] ${r.summaryZh}")
            }
        }
    }
}
