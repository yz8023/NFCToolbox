package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.TagFamily
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import cn.nfctoolbox.protocol.AtqaSakAndUidAnalyzer
import cn.nfctoolbox.protocol.NdefCodec
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class UltralightNtagEngine {

    data class NtagLayout(
        val totalPages: Int,
        val cfg0Page: Int,
        val cfg1Page: Int,
        val pwdPage: Int,
        val packPage: Int,
        val ccSizeByte: Byte
    )

    fun resolveLayout(family: TagFamily): NtagLayout = when (family) {
        TagFamily.NTAG_213 -> NtagLayout(45, 41, 42, 43, 44, 0x12)
        TagFamily.NTAG_215 -> NtagLayout(135, 131, 132, 133, 134, 0x3E)
        TagFamily.NTAG_216 -> NtagLayout(231, 227, 228, 229, 230, 0x6D)
        else -> NtagLayout(16, -1, -1, -1, -1, 0x06)
    }

    /** 读取 NTAG213/215/216 原生 24-bit 硬件刷卡单调计数器 (READ_CNT 0x39 0x02) */
    fun readHardwareCounter(tag: TagHandle): Int? {
        val ul = tag.mifareUltralight() ?: return null
        return runCatching {
            ul.useConnected { port ->
                val resp = port.transceive(byteArrayOf(0x39, 0x02))
                if (resp.size >= 3) {
                    (resp[0].toInt() and 0xFF) or
                        ((resp[1].toInt() and 0xFF) shl 8) or
                        ((resp[2].toInt() and 0xFF) shl 16)
                } else null
            }
        }.getOrNull()
    }

    /**
     * 高级防伪与打卡功能：写入带动态镜像占位符的 NDEF URL，并激活 NTAG 芯片硬件级 UID + 刷卡次数 ASCII 自动镜像！
     * 每次手机碰卡读取到的 URL 会由芯片自动实时替换为真实 `14位UID + x + 6位计数值`（如 https://example.com/verify?m=04AABBCCDDEE80x00002A）
     */
    fun writeUrlWithHardwareAsciiMirror(
        tag: TagHandle,
        baseUrlWithQueryKey: String = "https://example.com/nfc?m="
    ): Result<String> = runCatching {
        val ul = tag.mifareUltralight() ?: error("当前标签不支持 NTAG 动态镜像")
        val ident = AtqaSakAndUidAnalyzer.identifyCard(tag.uid, tag.techNames, tag.nfcA()?.atqa, tag.nfcA()?.sak, null, ul, null)
        val layout = resolveLayout(ident.family)
        require(layout.cfg0Page > 0) { "仅 NTAG213 / NTAG215 / NTAG216 支持硬件 ASCII Mirror" }

        // 占位串: 14字节UID + 'x' + 6字节Counter = 21 字符
        val placeholder = "00000000000000x000000"
        val fullUrl = baseUrlWithQueryKey + placeholder
        val rawNdef = NdefCodec.encodeModelsToNdefBytes(listOf(NdefRecordModel.Url(fullUrl)))

        // 构建页 4 起的完整 TLV 以精确计算占位符起始绝对页号 (MIRROR_PAGE) 与页内字节偏移 (MIRROR_BYTE)
        val tlvHeader = if (rawNdef.size < 0xFF) byteArrayOf(0x03, rawNdef.size.toByte())
        else byteArrayOf(0x03, 0xFF.toByte(), ((rawNdef.size ushr 8) and 0xFF).toByte(), (rawNdef.size and 0xFF).toByte())
        val fullTlv = tlvHeader + rawNdef + byteArrayOf(0xFE.toByte())

        val placeholderAscii = placeholder.toByteArray(StandardCharsets.US_ASCII)
        val offsetInTlv = indexOfSubArray(fullTlv, placeholderAscii)
        require(offsetInTlv >= 0) { "未能定位镜像占位符偏移" }

        val mirrorPage = 4 + (offsetInTlv / 4)
        val mirrorByte = offsetInTlv % 4

        formatAndWriteNdefTlv(tag, rawNdef, startUserPage = 4).getOrThrow()

        ul.useConnected { port ->
            val cfg = port.readPages(layout.cfg0Page)
            // CFG0[0]: bits 7..6 = 11b (UID + NFC Counter 联合镜像), bits 5..4 = mirrorByte
            val newMirrorConf = ((0x03 shl 6) or ((mirrorByte and 0x03) shl 4)).toByte()
            port.writePage(layout.cfg0Page, byteArrayOf(newMirrorConf, cfg[1], mirrorPage.toByte(), cfg[3]))

            // CFG1[0]: bit 4 = NFC_CNT_EN (开启硬件刷卡计数器自增)
            val newCfg1Byte0 = ((cfg[4].toInt() and 0xFF) or 0x10).toByte()
            port.writePage(layout.cfg1Page, byteArrayOf(newCfg1Byte0, cfg[5], cfg[6], cfg[7]))
        }
        "已写入动态防伪镜像 URL（镜像起始页=$mirrorPage, 偏移=$mirrorByte）"
    }

    fun readAllPagesHex(tag: TagHandle): Result<List<Pair<Int, String>>> = runCatching {
        val ul = tag.mifareUltralight() ?: error("卡片不支持 Ultralight / NTAG 页读取")
        val ident = AtqaSakAndUidAnalyzer.identifyCard(tag.uid, tag.techNames, tag.nfcA()?.atqa, tag.nfcA()?.sak, null, ul, null)
        val layout = resolveLayout(ident.family)

        ul.useConnected { port ->
            val pages = mutableListOf<Pair<Int, String>>()
            var page = 0
            while (page < layout.totalPages) {
                val chunk16 = port.readPages(page)
                for (i in 0 until 4) {
                    if (page + i < layout.totalPages) {
                        val slice = chunk16.copyOfRange(i * 4, i * 4 + 4)
                        pages += (page + i) to slice.toHexString()
                    }
                }
                page += 4
            }
            pages
        }
    }

    fun configureNtagPassword(
        tag: TagHandle,
        password4Bytes: ByteArray,
        pack2Bytes: ByteArray = byteArrayOf(0x00, 0x00),
        protectBothReadAndWrite: Boolean = false,
        startProtectedPage: Int = 4,
        currentPasswordIfLocked: ByteArray? = null
    ): Result<Unit> = runCatching {
        require(password4Bytes.size == 4 && pack2Bytes.size == 2) { "NTAG 密码需为 4 字节，PACK 需为 2 字节" }
        val ul = tag.mifareUltralight() ?: error("不支持 NTAG 页操作")
        val ident = AtqaSakAndUidAnalyzer.identifyCard(tag.uid, tag.techNames, tag.nfcA()?.atqa, tag.nfcA()?.sak, null, ul, null)
        val layout = resolveLayout(ident.family)
        require(layout.pwdPage > 0) { "当前标签 (${ident.detailModelZh}) 不支持 NTAG PWD_AUTH 密码页配置" }

        ul.useConnected { port ->
            if (currentPasswordIfLocked != null) {
                val resp = port.transceive(byteArrayOf(0x1B) + currentPasswordIfLocked)
                require(resp.size >= 2) { "原密码认证失败" }
            }
            port.writePage(layout.pwdPage, password4Bytes)
            port.writePage(layout.packPage, byteArrayOf(pack2Bytes[0], pack2Bytes[1], 0x00, 0x00))

            val cfg0And1 = port.readPages(layout.cfg0Page)
            val newAccessByte = ((cfg0And1[4].toInt() and 0x7F) or (if (protectBothReadAndWrite) 0x80 else 0x00)).toByte()
            port.writePage(layout.cfg1Page, byteArrayOf(newAccessByte, cfg0And1[5], cfg0And1[6], cfg0And1[7]))

            port.writePage(layout.cfg0Page, byteArrayOf(cfg0And1[0], cfg0And1[1], cfg0And1[2], (startProtectedPage and 0xFF).toByte()))
        }
    }

    /** 解除 NTAG213/215/216 密码保护（AUTH0 设为 0xFF 恢复全盘免密读写） */
    fun clearNtagPassword(tag: TagHandle, currentPassword4Bytes: ByteArray): Result<Unit> = runCatching {
        require(currentPassword4Bytes.size == 4) { "需提供当前 4 字节密码" }
        val ul = tag.mifareUltralight() ?: error("不支持 NTAG 页操作")
        val ident = AtqaSakAndUidAnalyzer.identifyCard(tag.uid, tag.techNames, tag.nfcA()?.atqa, tag.nfcA()?.sak, null, ul, null)
        val layout = resolveLayout(ident.family)
        require(layout.cfg0Page > 0) { "当前标签不支持 NTAG 密码页操作" }

        ul.useConnected { port ->
            val resp = port.transceive(byteArrayOf(0x1B) + currentPassword4Bytes)
            require(resp.size >= 2) { "原密码认证未通过，无法解除保护" }
            val cfg0 = port.readPages(layout.cfg0Page)
            port.writePage(layout.cfg0Page, byteArrayOf(cfg0[0], cfg0[1], cfg0[2], 0xFF.toByte()))
            port.writePage(layout.pwdPage, byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        }
    }

    fun formatAndWriteNdefTlv(
        tag: TagHandle,
        rawNdefMessage: ByteArray,
        startUserPage: Int = 4
    ): Result<Unit> = runCatching {
        val ul = tag.mifareUltralight() ?: error("不支持 Type 2 页写入")
        val ident = AtqaSakAndUidAnalyzer.identifyCard(tag.uid, tag.techNames, tag.nfcA()?.atqa, tag.nfcA()?.sak, null, ul, null)
        val layout = resolveLayout(ident.family)

        val tlv = ByteArrayOutputStream().apply {
            write(0x03)
            if (rawNdefMessage.size < 0xFF) {
                write(rawNdefMessage.size)
            } else {
                write(0xFF)
                write((rawNdefMessage.size ushr 8) and 0xFF)
                write(rawNdefMessage.size and 0xFF)
            }
            write(rawNdefMessage)
            write(0xFE)
        }.toByteArray()

        val maxEndPage = if (layout.cfg0Page > 0) layout.cfg0Page - 1 else layout.totalPages - 1
        val neededPages = (tlv.size + 3) / 4
        require(startUserPage + neededPages - 1 <= maxEndPage) {
            "NDEF 数据超出指定存储页容量（需要 $neededPages 页，可用 ${maxEndPage - startUserPage + 1} 页）"
        }

        ul.useConnected { port ->
            val p0To3 = port.readPages(0)
            if ((p0To3[12].toInt() and 0xFF) == 0x00) {
                port.writePage(3, byteArrayOf(0xE1.toByte(), 0x10, layout.ccSizeByte, 0x00))
            }
            val padded = tlv.copyOf(neededPages * 4)
            for (i in 0 until neededPages) {
                port.writePage(startUserPage + i, padded.copyOfRange(i * 4, i * 4 + 4))
            }
        }
    }

    /**
     * 严格遵循 NFC Forum Type 2 Tag 规范的底层页级 NDEF TLV 读取器：
     * - 先读 Page 3 (`CC`) 精确计算最大用户数据页边界，绝不越界读 NTAG213 触发硬件 NACK；
     * - 完整跳过原厂 `0x01` Lock Control TLV（如官方实体小蓝环头部的 `01 03 A0 0C 34`）与 `0x02` Memory Control TLV，绝不误把其长度字节 `0x03` 当成 NDEF TLV；
     * - 按 TLV 精确声明长度读取完整载荷，绝不因正文字节偶遇 `0xFE` 而提前截断！
     */
    fun readNdefTlvFromPages(tag: TagHandle): Result<ByteArray?> = runCatching {
        val ul = tag.mifareUltralight() ?: return@runCatching null
        val ident = AtqaSakAndUidAnalyzer.identifyCard(tag.uid, tag.techNames, tag.nfcA()?.atqa, tag.nfcA()?.sak, null, ul, null)
        val layout = resolveLayout(ident.family)
        val safeMaxUserPage = if (layout.cfg0Page > 0) layout.cfg0Page - 2 else layout.totalPages - 1

        ul.useConnected { port ->
            val p0To3 = port.readPages(0)
            // Page 3 = p0To3[12..15]: CC[0]=p0To3[12] (0xE1), CC[1]=p0To3[13] (VNo), CC[2]=p0To3[14] (Size/8), CC[3]=p0To3[15] (R/W)
            val ccMagic = p0To3[12].toInt() and 0xFF
            val ccBytes = if (ccMagic == 0xE1) (p0To3[14].toInt() and 0xFF) * 8 else 0
            val ccEndPage = if (ccBytes >= 16) minOf(safeMaxUserPage, 4 + (ccBytes / 4) - 1) else safeMaxUserPage

            val raw = ByteArrayOutputStream()
            var page = 4
            var targetEndOffset = -1
            while (page <= ccEndPage) {
                val chunk = port.readPages(page)
                val validPagesInChunk = minOf(4, ccEndPage - page + 1)
                raw.write(chunk, 0, validPagesInChunk * 4)
                page += 4

                // 边读边按标准 TLV 状态机定位 0x03 NDEF 块边界，读够即停，绝不越界
                val buf = raw.toByteArray()
                var idx = 0
                while (idx < buf.size) {
                    val t = buf[idx].toInt() and 0xFF
                    if (t == 0x00) { idx++; continue }
                    if (t == 0xFE) return@runCatching null
                    if (idx + 1 >= buf.size) break
                    val b1 = buf[idx + 1].toInt() and 0xFF
                    val (len, valStart) = if (b1 == 0xFF) {
                        if (idx + 3 >= buf.size) break
                        (((buf[idx + 2].toInt() and 0xFF) shl 8) or (buf[idx + 3].toInt() and 0xFF)) to (idx + 4)
                    } else {
                        b1 to (idx + 2)
                    }
                    if (t == 0x03) {
                        targetEndOffset = valStart + len
                        if (buf.size >= targetEndOffset) {
                            return@runCatching if (len > 0) buf.copyOfRange(valStart, targetEndOffset) else ByteArray(0)
                        }
                        break
                    } else {
                        // 非 NDEF TLV（如 0x01 Lock Control TLV `01 03 A0 0C 34`）：严格跳过整段 valStart + len！
                        idx = valStart + len
                    }
                }
            }
            null
        }
    }

    fun lockTagReadOnlyPermanently(tag: TagHandle): Result<Unit> = runCatching {
        val ndef = tag.ndef()
        if (ndef != null) {
            val ok = ndef.useConnected { if (it.canMakeReadOnly) it.makeReadOnly() else false }
            if (ok) return@runCatching
        }
        val ul = tag.mifareUltralight() ?: error("不支持锁定此标签")
        val ident = AtqaSakAndUidAnalyzer.identifyCard(tag.uid, tag.techNames, tag.nfcA()?.atqa, tag.nfcA()?.sak, null, ul, null)
        val layout = resolveLayout(ident.family)
        ul.useConnected { port ->
            val p0To3 = port.readPages(0)
            port.writePage(2, byteArrayOf(p0To3[8], p0To3[9], 0xFF.toByte(), 0xFF.toByte()))
            if (layout.cfg0Page > 0) {
                val dynLockPage = layout.cfg0Page - 1
                port.writePage(dynLockPage, byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x00))
            }
        }
    }

    private fun indexOfSubArray(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
