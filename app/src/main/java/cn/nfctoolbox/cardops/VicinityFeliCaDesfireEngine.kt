package cn.nfctoolbox.cardops

import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Serializable
data class Iso15693SystemInfo(
    val uidHex: String,
    val dsfIdHex: String,
    val afiHex: String,
    val blockCount: Int,
    val bytesPerBlock: Int,
    val totalCapacityBytes: Int,
    val icReferenceHex: String
)

@Serializable
data class DesfireCardDetail(
    val hardwareVendorId: Int,
    val hardwareMajorVersion: Int,
    val hardwareStorageSizeCode: Int,
    val estimatedStorageBytes: Int,
    val softwareMajorVersion: Int,
    val productionWeek: Int,
    val productionYear: Int,
    val freeMemoryBytes: Int?,
    val applicationIdsHex: List<String>
)

@Serializable
data class FelicaCardDetail(
    val idmHex: String,
    val pmmHex: String,
    val systemCodeHex: String,
    val sampleBlocksHex: List<String>
)

/**
 * 非 M1/NTAG 卡型全协议专用引擎：
 * 1) ISO/IEC 15693 (NfcV / ICODE SLIX / ST25TV) 系统信息、单块/多块读写、单块永久锁定、AFI/DSFID 写入
 * 2) MIFARE DESFire (EV1/EV2/EV3) 硬件版本、剩余内存、AID 应用枚举
 * 3) Sony FeliCa (NfcF / 八达通·Suica 同系 JIS X 6319-4) Polling 与未加密服务块读取
 */
object VicinityFeliCaDesfireEngine {

    // ==================== 1. ISO/IEC 15693 (NfcV) 引擎 ====================

    fun readIso15693SystemInfo(tag: TagHandle): Result<Iso15693SystemInfo> = runCatching {
        val v = tag.nfcV() ?: error("标签不支持 ISO15693 (NfcV)")
        val uid = tag.uid
        v.useConnected { port ->
            // Flags = 0x22 (High Data Rate + Addressed Mode), Cmd = 0x2B (GET SYSTEM INFORMATION)
            val cmd = byteArrayOf(0x22, 0x2B) + uid
            val resp = port.transceive(cmd)
            require(resp.isNotEmpty() && resp[0].toInt() == 0x00) { "ISO15693 读取系统信息失败: ${resp.toHexString()}" }

            val infoFlags = resp.getOrElse(1) { 0 }.toInt() and 0xFF
            var cursor = 2 + 8 // 跳过 8 字节 UID
            val dsfid = if ((infoFlags and 0x01) != 0 && cursor < resp.size) resp[cursor++] else port.dsfId
            val afi = if ((infoFlags and 0x02) != 0 && cursor < resp.size) resp[cursor++] else 0x00
            var blockCount = 28
            var blockSize = 4
            if ((infoFlags and 0x04) != 0 && cursor + 1 < resp.size) {
                blockCount = (resp[cursor++].toInt() and 0xFF) + 1
                blockSize = (resp[cursor++].toInt() and 0x1F) + 1
            }
            val icRef = if ((infoFlags and 0x08) != 0 && cursor < resp.size) resp[cursor] else 0x00
            Iso15693SystemInfo(
                uidHex = uid.toHexString(),
                dsfIdHex = "%02X".format(dsfid.toInt() and 0xFF),
                afiHex = "%02X".format(afi.toInt() and 0xFF),
                blockCount = blockCount,
                bytesPerBlock = blockSize,
                totalCapacityBytes = blockCount * blockSize,
                icReferenceHex = "%02X".format(icRef.toInt() and 0xFF)
            )
        }
    }

    fun readIso15693Blocks(tag: TagHandle, startBlock: Int, count: Int): Result<List<Pair<Int, String>>> = runCatching {
        val v = tag.nfcV() ?: error("标签不支持 ISO15693 (NfcV)")
        val uid = tag.uid
        v.useConnected { port ->
            (startBlock until (startBlock + count)).map { blk ->
                val cmd = byteArrayOf(0x22, 0x20) + uid + byteArrayOf((blk and 0xFF).toByte())
                val resp = port.transceive(cmd)
                require(resp.isNotEmpty() && resp[0].toInt() == 0x00) { "读取块 $blk 失败" }
                blk to resp.copyOfRange(1, resp.size).toHexString()
            }
        }
    }

    fun writeIso15693SingleBlock(tag: TagHandle, blockIndex: Int, blockData: ByteArray): Result<Unit> = runCatching {
        val v = tag.nfcV() ?: error("标签不支持 ISO15693 (NfcV)")
        val uid = tag.uid
        v.useConnected { port ->
            val cmd = byteArrayOf(0x22, 0x21) + uid + byteArrayOf((blockIndex and 0xFF).toByte()) + blockData
            val resp = port.transceive(cmd)
            require(resp.isNotEmpty() && resp[0].toInt() == 0x00) { "写入块 $blockIndex 失败（可能已锁定或块长度不符）" }
        }
    }

    fun lockIso15693SingleBlock(tag: TagHandle, blockIndex: Int): Result<Unit> = runCatching {
        val v = tag.nfcV() ?: error("标签不支持 ISO15693 (NfcV)")
        val uid = tag.uid
        v.useConnected { port ->
            val cmd = byteArrayOf(0x22, 0x22) + uid + byteArrayOf((blockIndex and 0xFF).toByte())
            val resp = port.transceive(cmd)
            require(resp.isNotEmpty() && resp[0].toInt() == 0x00) { "锁定块 $blockIndex 失败" }
        }
    }

    // ==================== 2. MIFARE DESFire 原生/ISO7816 封装引擎 ====================

    fun inspectDesfireCard(tag: TagHandle): Result<DesfireCardDetail> = runCatching {
        val iso = tag.isoDep() ?: error("卡片不支持 IsoDep")
        iso.useConnected { port ->
            // ISO7816 封装 DESFire GET_VERSION: 90 60 00 00 00 -> 91 AF -> 90 AF 00 00 00 -> ... -> 91 00
            val r1 = port.transceive(byteArrayOf(0x90.toByte(), 0x60, 0x00, 0x00, 0x00))
            require(r1.size >= 9 && (r1.last().toInt() and 0xFF) == 0xAF) { "非标准 DESFire GET_VERSION 响应" }
            val r2 = port.transceive(byteArrayOf(0x90.toByte(), 0xAF.toByte(), 0x00, 0x00, 0x00))
            val r3 = port.transceive(byteArrayOf(0x90.toByte(), 0xAF.toByte(), 0x00, 0x00, 0x00))

            val storageCode = r1[5].toInt() and 0xFF
            val estimatedBytes = 1 shl (storageCode ushr 1)
            val week = if (r3.size >= 14) r3[12].toInt() and 0xFF else 0
            val year = if (r3.size >= 15) 2000 + (r3[13].toInt() and 0xFF) else 2000

            // GET_FREE_MEMORY: 90 6E 00 00 00 (EV1+ 支持)
            val freeMemResp = runCatching { port.transceive(byteArrayOf(0x90.toByte(), 0x6E, 0x00, 0x00, 0x00)) }.getOrNull()
            val freeBytes = if (freeMemResp != null && freeMemResp.size >= 5 && (freeMemResp.last().toInt() and 0xFF) == 0x00) {
                (freeMemResp[0].toInt() and 0xFF) or
                    ((freeMemResp[1].toInt() and 0xFF) shl 8) or
                    ((freeMemResp[2].toInt() and 0xFF) shl 16)
            } else null

            // GET_APPLICATION_IDS: 90 6A 00 00 00
            val aidsResp = runCatching { port.transceive(byteArrayOf(0x90.toByte(), 0x6A, 0x00, 0x00, 0x00)) }.getOrNull()
            val aids = mutableListOf<String>()
            if (aidsResp != null && aidsResp.size >= 2) {
                val payload = aidsResp.copyOfRange(0, aidsResp.size - 2)
                var idx = 0
                while (idx + 3 <= payload.size) {
                    aids += payload.copyOfRange(idx, idx + 3).reversedArray().toHexString()
                    idx += 3
                }
            }

            DesfireCardDetail(
                hardwareVendorId = r1[0].toInt() and 0xFF,
                hardwareMajorVersion = r1[3].toInt() and 0xFF,
                hardwareStorageSizeCode = storageCode,
                estimatedStorageBytes = estimatedBytes,
                softwareMajorVersion = if (r2.size >= 4) r2[3].toInt() and 0xFF else 0,
                productionWeek = week,
                productionYear = year,
                freeMemoryBytes = freeBytes,
                applicationIdsHex = aids
            )
        }
    }

    // ==================== 3. Sony FeliCa (NfcF) 读取引擎 ====================

    fun inspectFelicaCard(tag: TagHandle, serviceCodeLittleEndian: Short = 0x000B): Result<FelicaCardDetail> = runCatching {
        val f = tag.nfcF() ?: error("标签不支持 FeliCa (NfcF)")
        f.useConnected { port ->
            // 1. Polling 指令: [Len=06, Cmd=00, SysCode=FFFF, ReqCode=01, TimeSlot=0F]
            val pollCmd = byteArrayOf(0x06, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0x01, 0x0F)
            val pollResp = port.transceive(pollCmd)
            val idm = if (pollResp.size >= 10) pollResp.copyOfRange(2, 10) else tag.uid
            val pmm = if (pollResp.size >= 18) pollResp.copyOfRange(10, 18) else (port.manufacturer ?: ByteArray(8))
            val sysCode = if (pollResp.size >= 20) pollResp.copyOfRange(18, 20) else (port.systemCode ?: ByteArray(2))

            // 2. 尝试 Read Without Encryption (0x06) 读取前 4 个公开块
            val blocksHex = mutableListOf<String>()
            runCatching {
                val scBuf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(serviceCodeLittleEndian).array()
                val body = ByteArrayOutputStream().apply {
                    write(0x06) // Cmd: Read Without Encryption
                    write(idm)
                    write(0x01) // Number of Services = 1
                    write(scBuf)
                    write(0x04) // Number of Blocks = 4
                    for (b in 0..3) { write(0x80); write(b) } // 2-byte Block List Element
                }.toByteArray()
                val frame = byteArrayOf((body.size + 1).toByte()) + body
                val rdResp = port.transceive(frame)
                if (rdResp.size > 13 && rdResp[10].toInt() == 0 && rdResp[11].toInt() == 0) {
                    val count = rdResp[12].toInt() and 0xFF
                    var off = 13
                    repeat(count) {
                        if (off + 16 <= rdResp.size) {
                            blocksHex += rdResp.copyOfRange(off, off + 16).toHexString()
                            off += 16
                        }
                    }
                }
            }

            FelicaCardDetail(
                idmHex = idm.toHexString(),
                pmmHex = pmm.toHexString(),
                systemCodeHex = sysCode.toHexString(),
                sampleBlocksHex = blocksHex
            )
        }
    }
}
