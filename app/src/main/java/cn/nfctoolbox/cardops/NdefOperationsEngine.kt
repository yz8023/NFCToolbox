package cn.nfctoolbox.cardops

import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import cn.nfctoolbox.protocol.NdefCodec

data class WriteVerificationResult(
    val targetUidHex: String,
    val bytesWritten: Int,
    val verifiedMatch: Boolean,
    val messageZh: String
)

class NdefOperationsEngine(
    private val ultralightEngine: UltralightNtagEngine = UltralightNtagEngine(),
    private val mifareEngine: MifareClassicEngine = MifareClassicEngine()
) {

    fun writeRecordsWithVerification(
        tag: TagHandle,
        records: List<NdefRecordModel>,
        verifyAfterWrite: Boolean = true,
        lockReadOnlyAfterWrite: Boolean = false,
        userMifareCurrentKeyHex: String = ""
    ): Result<WriteVerificationResult> = runCatching {
        cn.nfctoolbox.protocol.TransitWriteSafetyGuard.ensureNotProtectedTransitOrBankCard(tag)
        val rawBytes = NdefCodec.encodeModelsToNdefBytes(records)
        val uidHex = tag.uid.joinToString("") { "%02X".format(it) }

        val ndefPort = tag.ndef()
        val formatablePort = tag.ndefFormatable()
        var wroteViaDirectM1Sectors = false

        when {
            ndefPort != null -> ndefPort.useConnected { p ->
                require(p.isWritable) { "该卡片已被锁定为只读，无法写入" }
                require(rawBytes.size <= p.maxSize) {
                    "写入内容大小 (${rawBytes.size} 字节) 超出卡片可用容量 (${p.maxSize} 字节)"
                }
                p.writeRawNdefBytes(rawBytes)
                if (lockReadOnlyAfterWrite && p.canMakeReadOnly) p.makeReadOnly()
            }
            formatablePort != null -> formatablePort.useConnected { f ->
                if (lockReadOnlyAfterWrite) f.formatReadOnlyRawNdef(rawBytes)
                else f.formatRawNdef(rawBytes)
            }
            tag.mifareUltralight() != null -> {
                ultralightEngine.formatAndWriteNdefTlv(tag, rawBytes).getOrThrow()
                if (lockReadOnlyAfterWrite) ultralightEngine.lockTagReadOnlyPermanently(tag).getOrThrow()
            }
            tag.mifareClassic() != null -> {
                // 真机空白 M1 卡（AndroidTagHandle 或外接读卡器 ExternalReaderTagHandle）在未格式化时 tag.ndef() 为 null，
                // 直接在同一射频会话中原子完成 MAD1 目录初始化 + 多扇区 NDEF TLV 数据块烧录，一次贴卡即可写完！
                mifareEngine.formatMifareClassicForNdef(
                    tag = tag,
                    currentKeyHex = userMifareCurrentKeyHex,
                    initialNdefPayload = rawBytes
                ).getOrThrow()
                wroteViaDirectM1Sectors = true
            }
            else -> error("当前标签不支持 NDEF 写入或格式化")
        }

        var verified = !verifyAfterWrite
        if (verifyAfterWrite) {
            val checkPort = tag.ndef()
            verified = when {
                wroteViaDirectM1Sectors -> {
                    val readBack = mifareEngine.readNdefFromMifareClassicSectors(tag, userMifareCurrentKeyHex).getOrNull()
                    readBack != null && readBack.contentEquals(rawBytes)
                }
                checkPort != null -> {
                    val readBack = runCatching { checkPort.useConnected { it.readRawNdefBytes() } }.getOrNull()
                    readBack != null && readBack.contentEquals(rawBytes)
                }
                tag.mifareUltralight() != null -> {
                    val readBack = ultralightEngine.readNdefTlvFromPages(tag).getOrNull()
                    readBack != null && readBack.contentEquals(rawBytes)
                }
                else -> true
            }
        }

        WriteVerificationResult(
            targetUidHex = uidHex,
            bytesWritten = rawBytes.size,
            verifiedMatch = verified,
            messageZh = if (verified) "写入并回读校验成功（共 ${rawBytes.size} 字节）"
            else "写入命令已发送，但回读数据不一致，请勿过快移开卡片重试"
        )
    }

    fun formatBlankNdef(tag: TagHandle): Result<Unit> =
        writeRecordsWithVerification(tag, listOf(NdefRecordModel.Empty), verifyAfterWrite = false).map { }

    /** 清空标签用户区数据（NTAG 填零并重置空 NDEF TLV；M1 清空可认证扇区数据块） */
    fun eraseTagData(tag: TagHandle, knownKeysHex: List<String> = DumpAndKeyCodec.STANDARD_PUBLIC_KEYS): Result<Unit> = runCatching {
        when {
            tag.mifareUltralight() != null -> {
                val ident = cn.nfctoolbox.protocol.AtqaSakAndUidAnalyzer.identifyCard(
                    tag.uid, tag.techNames, tag.nfcA()?.atqa, tag.nfcA()?.sak, null, tag.mifareUltralight(), null
                )
                val layout = ultralightEngine.resolveLayout(ident.family)
                val endUserPage = if (layout.cfg0Page > 0) layout.cfg0Page - 2 else layout.totalPages - 1
                tag.mifareUltralight()!!.useConnected { port ->
                    for (p in 4..endUserPage) {
                        port.writePage(p, byteArrayOf(0, 0, 0, 0))
                    }
                    port.writePage(4, byteArrayOf(0x03, 0x00, 0xFE.toByte(), 0x00))
                }
            }
            tag.mifareClassic() != null -> {
                mifareEngine.eraseAllDataBlocks(tag, knownKeysHex).getOrThrow()
            }
            tag.ndef() != null -> {
                formatBlankNdef(tag).getOrThrow()
            }
            else -> error("当前标签不支持自动抹除")
        }
    }

    fun formatStorageAreaNdef(
        tag: TagHandle,
        startUnit: Int,
        endUnitInclusive: Int? = null,
        initialRecords: List<NdefRecordModel> = listOf(NdefRecordModel.Empty),
        knownKeysHex: List<String> = emptyList()
    ): Result<String> = runCatching {
        val raw = NdefCodec.encodeModelsToNdefBytes(initialRecords)
        when {
            tag.mifareUltralight() != null -> {
                ultralightEngine.formatAndWriteNdefTlv(tag, raw, startUserPage = startUnit).getOrThrow()
                "已在页 $startUnit 起完成存储区 NDEF 格式化与写入"
            }
            tag.mifareClassic() != null -> {
                val curKey = knownKeysHex.firstOrNull { cn.nfctoolbox.core.HexUtils.isValidHex(it, 6) }.orEmpty()
                val count = mifareEngine.formatMifareClassicForNdef(
                    tag = tag,
                    currentKeyHex = curKey,
                    startSector = startUnit.coerceAtLeast(1),
                    endSectorInclusive = endUnitInclusive
                ).getOrThrow()
                "已完成 $count 个指定扇区的 MAD + NDEF 格式化"
            }
            else -> error("指定存储区格式化仅适用于 NTAG/Ultralight 页结构或 Mifare Classic 扇区结构")
        }
    }

    /** B20：高阶智能标签复制（自动选择同型号扇区克隆或跨型号 NDEF 克隆） */
    fun cloneCardSmart(
        sourceTag: TagHandle,
        targetTag: TagHandle,
        knownKeysHex: List<String> = DumpAndKeyCodec.STANDARD_PUBLIC_KEYS,
        cloneUidBlock0IfPossible: Boolean = false
    ): Result<String> = runCatching {
        if (sourceTag.mifareClassic() != null && targetTag.mifareClassic() != null) {
            val dump = mifareEngine.readFullDump(sourceTag, knownKeysHex).getOrThrow()
            val blocksWritten = mifareEngine.writeDumpToTarget(
                targetTag = targetTag,
                sourceDump = dump,
                targetKeysHex = knownKeysHex,
                writeBlock0Uid = cloneUidBlock0IfPossible,
                writeSectorTrailers = false
            ).getOrThrow()
            return@runCatching "Mifare Classic 扇区克隆完成：成功写入 $blocksWritten 个数据块"
        }
        val rawNdef = sourceTag.ndef()?.useConnected { it.readRawNdefBytes() }
            ?: error("源卡不含可读 NDEF 数据且与目标卡非同类型 M1 扇区卡")
        val models = NdefCodec.decodeNdefBytesToModels(rawNdef)
        val res = writeRecordsWithVerification(targetTag, models, verifyAfterWrite = true).getOrThrow()
        "跨标签 NDEF 复制完成：${res.messageZh}"
    }
}
