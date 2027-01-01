package cn.nfctoolbox.external

import cn.nfctoolbox.core.AccessCardNumberCodec
import cn.nfctoolbox.core.Crc14443
import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.MifareCardDump
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

@Serializable
data class ScannedHf14aTarget(
    val targetId: Int = 1,
    val uid: ByteArray,
    val atqa: ByteArray,
    val sak: Short,
    val ats: ByteArray? = null
)

/**
 * 所有外接读卡器 / 变色龙设备的统一底层操作协议接口
 */
interface ExternalRfReaderDriver : AutoCloseable {
    val model: ExternalReaderModel
    fun initializeAndReadStatus(): ConnectedExternalReaderStatus

    // --- 13.56 MHz 高频 IC / NTAG / CPU ---
    fun scanHf14aTag(): ScannedHf14aTarget?
    fun mifareAuthenticate(blockIndex: Int, key6Bytes: ByteArray, useKeyB: Boolean, tagUid: ByteArray): Boolean
    fun mifareReadBlock(blockIndex: Int): ByteArray
    fun mifareWriteBlock(blockIndex: Int, data16Bytes: ByteArray)
    fun mifareValueOperation(blockIndex: Int, isIncrement: Boolean, amount: Int)
    fun writeGen1aMagicBlock0(block0Bytes16: ByteArray): Boolean
    fun ultralightReadFourPages(startPage: Int): ByteArray
    fun ultralightWritePage(pageIndex: Int, data4Bytes: ByteArray)
    fun transceiveRaw14a(rawBytes: ByteArray, appendCrc: Boolean = true): ByteArray
    fun transceiveIsoDepApdu(apdu: ByteArray): ByteArray

    // --- 125kHz ~ 500kHz 低频 / 偏频 ID 卡（支持熊猫全系 / 654 / Chameleon Ultra） ---
    fun scanLfIdCard(preferredFormat: LfIdCardFormat = LfIdCardFormat.EM410X_125KHZ): LfIdCardScanResult? = null
    fun writeLfIdToT5577(id5Bytes: ByteArray, password4Bytes: ByteArray? = null): Result<String> =
        Result.failure(UnsupportedOperationException("${model.displayNameZh} 硬件无 125kHz 低频写卡线圈"))

    // --- 变色龙 / 熊猫3代Pro / 熊猫3代Ultra 硬件多卡槽全扇区模拟与侦测日志 ---
    fun listHardwareSlots(): List<HardwareEmulatorSlotInfo> = emptyList()
    fun switchActiveSlot(slotIndex1Based: Int): Result<Unit> =
        Result.failure(UnsupportedOperationException("${model.displayNameZh} 不含多卡槽模拟存储"))
    fun setDeviceEmulatorMode(emulatorMode: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("${model.displayNameZh} 不支持独立卡模拟模式切换"))
    fun uploadMifareDumpToSlot(
        slotIndex1Based: Int,
        dump: MifareCardDump,
        nickname: String = "",
        enableDetectionLog: Boolean = true
    ): Result<String> = Result.failure(UnsupportedOperationException("${model.displayNameZh} 不支持硬件全扇区 M1 模拟"))
    fun uploadLfIdToSlot(slotIndex1Based: Int, id5Bytes: ByteArray, nickname: String = ""): Result<String> =
        Result.failure(UnsupportedOperationException("${model.displayNameZh} 不支持低频 ID 卡模拟"))
    fun setAmiiboAutoRotateUid(slotIndex1Based: Int, enabled: Boolean): Result<String> =
        Result.failure(UnsupportedOperationException("${model.displayNameZh} 不支持 Amiibo 无限刷自动换号"))
    fun readAuthDetectionLogs(): List<ReaderAuthDetectionEntry> = emptyList()

    // --- 100% 全开放底层协议指令透传（遵循「不参与、不封锁」：允许用户或外部插件直发任意固件命令码/原始字节帧！） ---
    fun executeRawCustomCommand(opcodeOrCmd: Int, payload: ByteArray = ByteArray(0), timeoutMs: Int = 2500): ByteArray =
        throw UnsupportedOperationException("${model.displayNameZh} 当前驱动未实现命令码透传")
    fun transceiveRawWireBytes(rawWireBytes: ByteArray, timeoutMs: Int = 2000): ByteArray =
        throw UnsupportedOperationException("${model.displayNameZh} 当前通道不支持原始字节流直通")
}

// ============================================================================
// 协议一：NXP PN532 / PCR532 高速串口帧编解码器 (`Pn532FrameCodec`)
// 服务机型：532 读卡器、熊猫🐼青春版、熊猫🐼2代、654 (串口模式)
// 帧结构：[00 00 FF] [LEN] [LCS] [TFI=0xD4] [CMD] [DATA...] [DCS] [00]
// ============================================================================

object Pn532FrameCodec {
    const val TFI_HOST_TO_PN532: Byte = 0xD4.toByte()
    const val TFI_PN532_TO_HOST: Byte = 0xD5.toByte()
    val ACK_FRAME = byteArrayOf(0x00, 0x00, 0xFF.toByte(), 0x00, 0xFF.toByte(), 0x00)
    val WAKEUP_PREAMBLE = ByteArray(16) { if (it < 2) 0x55.toByte() else 0x00 }

    fun encodeCommandFrame(cmdCode: Int, data: ByteArray = ByteArray(0), includeWakeup: Boolean = false): ByteArray {
        val bodyLen = 2 + data.size // TFI + CMD + DATA
        require(bodyLen <= 254) { "PN532 标准帧长度超出上限: $bodyLen" }
        val lcs = ((-bodyLen) and 0xFF).toByte()
        var sum = (TFI_HOST_TO_PN532.toInt() and 0xFF) + (cmdCode and 0xFF)
        for (b in data) sum += (b.toInt() and 0xFF)
        val dcs = ((-sum) and 0xFF).toByte()

        return ByteArrayOutputStream().apply {
            if (includeWakeup) write(WAKEUP_PREAMBLE)
            write(byteArrayOf(0x00, 0x00, 0xFF.toByte(), bodyLen.toByte(), lcs, TFI_HOST_TO_PN532, cmdCode.toByte()))
            write(data)
            write(byteArrayOf(dcs, 0x00))
        }.toByteArray()
    }

    /** 从串口接收缓冲中跳过前导 ACK (`00 00 FF 00 FF 00`) 并校验提取 `0xD5` 响应载荷（返回不含 TFI 和 CMD+1 的纯业务字节） */
    fun decodeResponseFrame(rawStream: ByteArray, expectedCmdCode: Int): Result<ByteArray> = runCatching {
        var idx = 0
        // 寻找 00 FF 帧同步头（跳过 ACK 帧 00 00 FF 00 FF 00）
        while (idx + 5 < rawStream.size) {
            if (rawStream[idx] == 0x00.toByte() && rawStream[idx + 1] == 0xFF.toByte()) {
                val len = rawStream[idx + 2].toInt() and 0xFF
                val lcs = rawStream[idx + 3].toInt() and 0xFF
                if (len == 0x00 && lcs == 0xFF) {
                    idx += 5 // 跳过 ACK
                    continue
                }
                require(((len + lcs) and 0xFF) == 0) { "PN532 帧长度校验和 (LCS) 错误" }
                val payloadStart = idx + 4
                require(payloadStart + len + 1 <= rawStream.size) { "PN532 响应帧未接收完整" }
                var sum = 0
                for (k in 0 until len) sum += (rawStream[payloadStart + k].toInt() and 0xFF)
                val dcs = rawStream[payloadStart + len].toInt() and 0xFF
                require(((sum + dcs) and 0xFF) == 0) { "PN532 数据校验和 (DCS) 错误" }

                val tfi = rawStream[payloadStart]
                require(tfi == TFI_PN532_TO_HOST) { "PN532 响应方向标识错误: 0x${"%02X".format(tfi)}" }
                val respCmd = rawStream[payloadStart + 1].toInt() and 0xFF
                require(respCmd == ((expectedCmdCode + 1) and 0xFF)) {
                    "PN532 响应命令号不匹配: 期望 0x${"%02X".format(expectedCmdCode + 1)}, 实际 0x${"%02X".format(respCmd)}"
                }
                return@runCatching rawStream.copyOfRange(payloadStart + 2, payloadStart + len)
            }
            idx++
        }
        error("未在字节流中定位到有效的 PN532 响应帧 (${rawStream.toHexString()})")
    }
}

/**
 * 驱动实现 1：532 (PN532 / PCR532) & 熊猫🐼青春版 & 熊猫🐼2代 & 654 串口驱动
 * 不仅完整实现标准 M1 / NTAG / CPU APDU 读写，更利用 `WriteRegister (0x08)` 控制 `CIU_BitFraming (0x633D)` 寄存器，
 * 真正实现手机内置 NFC 无法发送的 **一代 UID 魔术卡 7-bit `0x40` + 8-bit `0x43` 后门改卡号指令**！
 */
class Pn532ExternalDriver(
    private val channel: ExternalByteChannel,
    override val model: ExternalReaderModel = ExternalReaderModel.READER_532
) : ExternalRfReaderDriver {

    private var activeTargetId: Int = 1

    override fun initializeAndReadStatus(): ConnectedExternalReaderStatus {
        if (!channel.isOpen) channel.open()
        // 1. 唤醒并配置 SAMConfiguration (0x14: Normal Mode 0x01, Timeout 0x14, IRQ 0x01)
        sendCommand(0x14, byteArrayOf(0x01, 0x14, 0x01), includeWakeup = true)
        // 2. 读取芯片固件版本 GetFirmwareVersion (0x02) -> [IC, Ver, Rev, Support]
        val fw = sendCommand(0x02)
        val icHex = if (fw.isNotEmpty()) "%02X".format(fw[0]) else "32"
        val verStr = if (fw.size >= 3) "PN5$icHex v${fw[1].toInt() and 0xFF}.${fw[2].toInt() and 0xFF}" else "PN532 Compatible"
        // 3. 设置最大射频重试次数 RFConfiguration (0x32, MaxRetries=0x05)
        runCatching { sendCommand(0x32, byteArrayOf(0x05, 0xFF.toByte(), 0x01, 0x02)) }

        return ConnectedExternalReaderStatus(
            connected = true,
            model = model,
            transport = channel.transportType,
            deviceName = model.displayNameZh,
            firmwareVersion = verStr,
            chipIdHex = "PN5$icHex",
            currentModeZh = "高频/双频读写器就绪"
        )
    }

    override fun scanHf14aTag(): ScannedHf14aTarget? = runCatching {
        // InListPassiveTarget (0x4A): MaxTg=0x01, BrTy=0x00 (106 kbps Type A)
        val resp = sendCommand(0x4A, byteArrayOf(0x01, 0x00))
        if (resp.isEmpty() || resp[0].toInt() == 0) return null
        val tg = resp[1].toInt() and 0xFF
        val atqa = resp.copyOfRange(2, 4)
        val sak = (resp[4].toInt() and 0xFF).toShort()
        val uidLen = resp[5].toInt() and 0xFF
        val uid = resp.copyOfRange(6, 6 + uidLen)
        val ats = if (resp.size > 6 + uidLen) {
            val atsLen = resp[6 + uidLen].toInt() and 0xFF
            resp.copyOfRange(6 + uidLen, minOf(resp.size, 6 + uidLen + atsLen))
        } else null
        activeTargetId = tg
        ScannedHf14aTarget(tg, uid, atqa, sak, ats)
    }.getOrNull()

    override fun mifareAuthenticate(blockIndex: Int, key6Bytes: ByteArray, useKeyB: Boolean, tagUid: ByteArray): Boolean {
        val ok = runCatching {
            val authCmd = if (useKeyB) 0x61.toByte() else 0x60.toByte()
            val uid4 = if (tagUid.size >= 4) tagUid.copyOfRange(tagUid.size - 4, tagUid.size) else tagUid
            val req = byteArrayOf(activeTargetId.toByte(), authCmd, blockIndex.toByte()) + key6Bytes + uid4
            val resp = sendCommand(0x40, req) // InDataExchange
            resp.isNotEmpty() && (resp[0].toInt() and 0x3F) == 0x00
        }.getOrDefault(false)
        if (!ok) {
            // 关键真机容错（对齐 PCR532 / 532Pro 硬件特性）：PN532 上 M1 认证失败后卡片会进入 ISO14443-A HALT 休眠态，
            // 必须立即重新执行 InListPassiveTarget (0x4A) 唤醒选卡，否则后续正确的密钥也会全部失败！
            runCatching { scanHf14aTag() }
        }
        return ok
    }

    override fun mifareReadBlock(blockIndex: Int): ByteArray {
        val resp = sendCommand(0x40, byteArrayOf(activeTargetId.toByte(), 0x30, blockIndex.toByte()))
        require(resp.isNotEmpty() && (resp[0].toInt() and 0x3F) == 0x00 && resp.size >= 17) {
            "PN532 读取块 $blockIndex 失败 (Status=0x${"%02X".format(resp.firstOrNull() ?: -1)})"
        }
        return resp.copyOfRange(1, 17)
    }

    override fun mifareWriteBlock(blockIndex: Int, data16Bytes: ByteArray) {
        require(data16Bytes.size == 16) { "M1 写入数据必须为 16 字节" }
        val resp = sendCommand(0x40, byteArrayOf(activeTargetId.toByte(), 0xA0.toByte(), blockIndex.toByte()) + data16Bytes)
        require(resp.isNotEmpty() && (resp[0].toInt() and 0x3F) == 0x00) {
            "PN532 写入块 $blockIndex 失败 (Status=0x${"%02X".format(resp.firstOrNull() ?: -1)})"
        }
    }

    override fun mifareValueOperation(blockIndex: Int, isIncrement: Boolean, amount: Int) {
        val op = if (isIncrement) 0xC1.toByte() else 0xC0.toByte()
        val leVal = ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(amount).array()
        val r1 = sendCommand(0x40, byteArrayOf(activeTargetId.toByte(), op, blockIndex.toByte()) + leVal)
        require(r1.isNotEmpty() && (r1[0].toInt() and 0x3F) == 0x00) { "PN532 值块增减失败" }
        val r2 = sendCommand(0x40, byteArrayOf(activeTargetId.toByte(), 0xB0.toByte(), blockIndex.toByte()))
        require(r2.isNotEmpty() && (r2[0].toInt() and 0x3F) == 0x00) { "PN532 值块 Transfer 落盘失败" }
    }

    /**
     * 外接 532 / 熊猫 硬件独占绝技：通过 WriteRegister (0x08) 操作 PN532 射频寄存器发 7-bit 短帧解锁一代 UID 后门卡！
     * 1) 关闭自动 CRC: CIU_TxMode(0x6302)=0x00, CIU_RxMode(0x6303)=0x00
     * 2) 置 7-bit 发送长度: CIU_BitFraming(0x633D)=0x07 -> InCommunicateThru(0x42) 发 `0x40` -> 收到 `0x0A`
     * 3) 恢复 8-bit 帧长: CIU_BitFraming(0x633D)=0x00 -> 发 `0x43` -> 收到 `0x0A`
     * 4) 开启硬件 CRC 发 `A0 00` + 16 字节新 0 块数据！
     */
    override fun writeGen1aMagicBlock0(block0Bytes16: ByteArray): Boolean = runCatching {
        require(block0Bytes16.size == 16)
        // 关闭 Tx/Rx CRC 并设置 7-bit 帧
        sendCommand(0x08, byteArrayOf(0x63, 0x02, 0x00, 0x63, 0x03, 0x00, 0x63, 0x3D, 0x07))
        val ack1 = sendCommand(0x42, byteArrayOf(0x40))
        require(ack1.size >= 2 && ack1[1] == 0x0A.toByte()) { "一代 UID 后门指令 0x40 未获 0x0A 应答" }

        // 恢复 8-bit 发送 0x43
        sendCommand(0x08, byteArrayOf(0x63, 0x3D, 0x00))
        val ack2 = sendCommand(0x42, byteArrayOf(0x43))
        require(ack2.size >= 2 && ack2[1] == 0x0A.toByte()) { "一代 UID 后门指令 0x43 未获 0x0A 应答" }

        // 开启自动 CRC (0x80) 或手动附加 ISO14443-A CRC_A 写入 Block 0
        val cmdWrite0 = Crc14443.appendCrcA(byteArrayOf(0xA0.toByte(), 0x00))
        sendCommand(0x42, cmdWrite0)
        sendCommand(0x42, Crc14443.appendCrcA(block0Bytes16))
        // 还原标准 106kbps CRC 寄存器
        sendCommand(0x08, byteArrayOf(0x63, 0x02, 0x80.toByte(), 0x63, 0x03, 0x80.toByte()))
        true
    }.getOrDefault(false)

    override fun ultralightReadFourPages(startPage: Int): ByteArray {
        val resp = sendCommand(0x40, byteArrayOf(activeTargetId.toByte(), 0x30, startPage.toByte()))
        require(resp.size >= 17 && (resp[0].toInt() and 0x3F) == 0) { "NTAG/Ultralight 读页失败" }
        return resp.copyOfRange(1, 17)
    }

    override fun ultralightWritePage(pageIndex: Int, data4Bytes: ByteArray) {
        require(data4Bytes.size == 4)
        val resp = sendCommand(0x40, byteArrayOf(activeTargetId.toByte(), 0xA2.toByte(), pageIndex.toByte()) + data4Bytes)
        require(resp.isNotEmpty() && (resp[0].toInt() and 0x3F) == 0) { "NTAG/Ultralight 写页失败" }
    }

    override fun transceiveRaw14a(rawBytes: ByteArray, appendCrc: Boolean): ByteArray {
        val tx = if (appendCrc) Crc14443.appendCrcA(rawBytes) else rawBytes
        val resp = sendCommand(0x42, tx)
        require(resp.isNotEmpty() && (resp[0].toInt() and 0x3F) == 0) { "PN532 原始射频透传失败" }
        return resp.copyOfRange(1, resp.size)
    }

    override fun transceiveIsoDepApdu(apdu: ByteArray): ByteArray {
        val resp = sendCommand(0x40, byteArrayOf(activeTargetId.toByte()) + apdu)
        require(resp.isNotEmpty() && (resp[0].toInt() and 0x3F) == 0) { "PN532 ISO-DEP APDU 交换失败" }
        return resp.copyOfRange(1, resp.size)
    }

    /** 熊猫青春版 / 熊猫2代 / 654 双频扩展帧：读取 125kHz~500kHz ID 卡 (`AA BB 06 00 ...` 行业通用低频读卡头帧) */
    override fun scanLfIdCard(preferredFormat: LfIdCardFormat): LfIdCardScanResult? {
        if (!model.supportsLf125KhzId) return null
        return runCatching {
            // 发送双频一体机标准 125kHz EM4100 寻卡帧: AA BB 03 00 01 01 01
            val lfReq = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0x03, 0x00, 0x01, 0x01, 0x01)
            channel.write(lfReq)
            val rx = channel.readAvailable(64, 800)
            if (rx.size >= 11 && rx[0] == 0xAA.toByte() && rx[1] == 0xBB.toByte()) {
                val id5 = rx.copyOfRange(5, 10)
                buildLfScanResult(preferredFormat, id5)
            } else null
        }.getOrNull()
    }

    override fun writeLfIdToT5577(id5Bytes: ByteArray, password4Bytes: ByteArray?): Result<String> = runCatching {
        require(model.supportsLf125KhzId) { "${model.displayNameZh} 不支持低频 T5577 写入" }
        require(id5Bytes.size == 5) { "EM410X ID 卡号必须为 5 字节 (10 位 Hex)" }
        val payload = byteArrayOf(0x02, 0x01) + id5Bytes + (password4Bytes ?: ByteArray(0))
        var xor = 0
        payload.forEach { xor = xor xor (it.toInt() and 0xFF) }
        val frame = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), (payload.size + 1).toByte(), 0x00) + payload + byteArrayOf(xor.toByte())
        channel.write(frame)
        val rx = channel.readAvailable(32, 1200)
        require(rx.size >= 6 && rx[5].toInt() == 0x00) { "低频 T5577 写卡未获成功应答" }
        "已通过 ${model.displayNameZh} 将 ID 卡号 ${id5Bytes.toHexString()} 成功写入 T5577 白卡"
    }

    override fun executeRawCustomCommand(opcodeOrCmd: Int, payload: ByteArray, timeoutMs: Int): ByteArray =
        sendCommand(opcodeOrCmd and 0xFF, payload, includeWakeup = false)

    override fun transceiveRawWireBytes(rawWireBytes: ByteArray, timeoutMs: Int): ByteArray {
        channel.write(rawWireBytes, timeoutMs)
        return channel.readAvailable(512, timeoutMs)
    }

    override fun close() = channel.close()

    private fun sendCommand(cmdCode: Int, data: ByteArray = ByteArray(0), includeWakeup: Boolean = false): ByteArray {
        val tx = Pn532FrameCodec.encodeCommandFrame(cmdCode, data, includeWakeup)
        channel.write(tx)
        val rxBuf = ByteArrayOutputStream()
        val deadline = System.currentTimeMillis() + 1800
        while (System.currentTimeMillis() < deadline) {
            val chunk = channel.readAvailable(260, 400)
            if (chunk.isNotEmpty()) {
                rxBuf.write(chunk)
                val parsed = Pn532FrameCodec.decodeResponseFrame(rxBuf.toByteArray(), cmdCode)
                if (parsed.isSuccess) return parsed.getOrThrow()
            }
        }
        error("等待 ${model.displayNameZh} 响应命令 0x${"%02X".format(cmdCode)} 超时")
    }
}

// ============================================================================
// 协议二：122 (`ACS ACR122U / ACR1252U`) 与 654 (`ACR122+PCR532` CCID 模式) 驱动
// 完整实现 PC/SC 标准伪 APDU + `FF 00 00 00` 内置 PN532 原生透传隧道！
// ============================================================================

class Acr122And654CcidDriver(
    private val apduTransceiver: (ByteArray) -> ByteArray,
    private val onClose: () -> Unit = {},
    override val model: ExternalReaderModel = ExternalReaderModel.READER_122
) : ExternalRfReaderDriver {

    override fun initializeAndReadStatus(): ConnectedExternalReaderStatus {
        // FF 00 48 00 00 -> 读取 ACR122U / 654 固件版本 ASCII 字符串（如 "ACR122U214"）
        val fwBytes = runCatching { apduTransceiver("FF00480000".hexToByteArray()) }.getOrDefault(ByteArray(0))
        val fwStr = if (fwBytes.isNotEmpty()) String(fwBytes, Charsets.US_ASCII).trim() else "CCID SmartCard Reader"
        return ConnectedExternalReaderStatus(
            connected = true,
            model = model,
            transport = ExternalTransportType.USB_OTG_CCID,
            deviceName = model.displayNameZh,
            firmwareVersion = fwStr,
            chipIdHex = "CCID_PC_SC",
            currentModeZh = "USB CCID 免驱读写模式就绪"
        )
    }

    /** 控制 ACR122U 双色 LED 灯与蜂鸣器鸣叫提示 (`FF 00 40 [LEDState] 04 [T1] [T2] [Count] [Buzz]`) */
    fun buzzAndBlinkLed(beepCount: Int = 1): Result<Unit> = runCatching {
        val cmd = byteArrayOf(0xFF.toByte(), 0x00, 0x40, 0x50, 0x04, 0x01, 0x01, beepCount.coerceIn(1, 5).toByte(), 0x01)
        apduTransceiver(cmd)
    }

    override fun scanHf14aTag(): ScannedHf14aTarget? = runCatching {
        // 优先通过内置 PN532 Direct Transmit (FF 00 00 00 04 D4 4A 01 00) 获取完整 UID + ATQA + SAK！
        val directResp = sendDirectPn532Tunnel(0x4A, byteArrayOf(0x01, 0x00)).getOrNull()
        if (directResp != null && directResp.isNotEmpty() && directResp[0].toInt() > 0) {
            val tg = directResp[1].toInt() and 0xFF
            val atqa = directResp.copyOfRange(2, 4)
            val sak = (directResp[4].toInt() and 0xFF).toShort()
            val uidLen = directResp[5].toInt() and 0xFF
            val uid = directResp.copyOfRange(6, 6 + uidLen)
            return@runCatching ScannedHf14aTarget(tg, uid, atqa, sak, null)
        }
        // 回退标准 PC/SC Get Data UID: FF CA 00 00 00
        val uidResp = apduTransceiver("FFCA000000".hexToByteArray())
        if (!isSw9000(uidResp) || uidResp.size <= 2) return null
        val uid = uidResp.copyOfRange(0, uidResp.size - 2)
        val sakGuess: Short = if (uid.size == 7) 0x00 else 0x08
        ScannedHf14aTarget(1, uid, byteArrayOf(0x04, 0x00), sakGuess, null)
    }.getOrNull()

    override fun mifareAuthenticate(blockIndex: Int, key6Bytes: ByteArray, useKeyB: Boolean, tagUid: ByteArray): Boolean = runCatching {
        // 1. Load Authentication Keys into Volatile Reader Slot 0: FF 82 00 00 06 [Key6B]
        val loadKey = byteArrayOf(0xFF.toByte(), 0x82.toByte(), 0x00, 0x00, 0x06) + key6Bytes
        if (!isSw9000(apduTransceiver(loadKey))) return false
        // 2. General Authenticate: FF 86 00 00 05 01 00 [Block] [KeyType: 60=A / 61=B] [Slot=00]
        val keyType = if (useKeyB) 0x61.toByte() else 0x60.toByte()
        val authApdu = byteArrayOf(0xFF.toByte(), 0x86.toByte(), 0x00, 0x00, 0x05, 0x01, 0x00, blockIndex.toByte(), keyType, 0x00)
        isSw9000(apduTransceiver(authApdu))
    }.getOrDefault(false)

    override fun mifareReadBlock(blockIndex: Int): ByteArray {
        val resp = apduTransceiver(byteArrayOf(0xFF.toByte(), 0xB0.toByte(), 0x00, blockIndex.toByte(), 0x10))
        require(isSw9000(resp) && resp.size >= 18) { "ACR122/654 读块 $blockIndex 失败" }
        return resp.copyOfRange(0, 16)
    }

    override fun mifareWriteBlock(blockIndex: Int, data16Bytes: ByteArray) {
        require(data16Bytes.size == 16)
        val resp = apduTransceiver(byteArrayOf(0xFF.toByte(), 0xD6.toByte(), 0x00, blockIndex.toByte(), 0x10) + data16Bytes)
        require(isSw9000(resp)) { "ACR122/654 写块 $blockIndex 失败" }
    }

    override fun mifareValueOperation(blockIndex: Int, isIncrement: Boolean, amount: Int) {
        // PC/SC Value Block Operation: FF D7 00 [Block] 05 [VB_OP: 01=Inc, 02=Dec] [4B Big-Endian Value]
        val vbOp: Byte = if (isIncrement) 0x01 else 0x02
        val valBe = ByteBuffer.allocate(4).putInt(amount).array()
        val resp = apduTransceiver(byteArrayOf(0xFF.toByte(), 0xD7.toByte(), 0x00, blockIndex.toByte(), 0x05, vbOp) + valBe)
        require(isSw9000(resp)) { "ACR122/654 值块增减失败" }
    }

    /** 利用 ACR122U / 654 的 `FF 00 00 00` Direct Transmit 隧道直达内部 PN532 芯片解锁一代 UID 0 块！ */
    override fun writeGen1aMagicBlock0(block0Bytes16: ByteArray): Boolean = runCatching {
        sendDirectPn532Tunnel(0x08, byteArrayOf(0x63, 0x02, 0x00, 0x63, 0x03, 0x00, 0x63, 0x3D, 0x07)).getOrThrow()
        val r1 = sendDirectPn532Tunnel(0x42, byteArrayOf(0x40)).getOrThrow()
        require(r1.size >= 2 && r1[1] == 0x0A.toByte())
        sendDirectPn532Tunnel(0x08, byteArrayOf(0x63, 0x3D, 0x00)).getOrThrow()
        val r2 = sendDirectPn532Tunnel(0x42, byteArrayOf(0x43)).getOrThrow()
        require(r2.size >= 2 && r2[1] == 0x0A.toByte())
        sendDirectPn532Tunnel(0x42, Crc14443.appendCrcA(byteArrayOf(0xA0.toByte(), 0x00))).getOrThrow()
        sendDirectPn532Tunnel(0x42, Crc14443.appendCrcA(block0Bytes16)).getOrThrow()
        sendDirectPn532Tunnel(0x08, byteArrayOf(0x63, 0x02, 0x80.toByte(), 0x63, 0x03, 0x80.toByte()))
        true
    }.getOrDefault(false)

    override fun ultralightReadFourPages(startPage: Int): ByteArray {
        val resp = apduTransceiver(byteArrayOf(0xFF.toByte(), 0xB0.toByte(), 0x00, startPage.toByte(), 0x10))
        require(isSw9000(resp) && resp.size >= 18) { "ACR122/654 读取 NTAG 页失败" }
        return resp.copyOfRange(0, 16)
    }

    override fun ultralightWritePage(pageIndex: Int, data4Bytes: ByteArray) {
        val resp = apduTransceiver(byteArrayOf(0xFF.toByte(), 0xD6.toByte(), 0x00, pageIndex.toByte(), 0x04) + data4Bytes)
        require(isSw9000(resp)) { "ACR122/654 写入 NTAG 页失败" }
    }

    override fun transceiveRaw14a(rawBytes: ByteArray, appendCrc: Boolean): ByteArray {
        val tx = if (appendCrc) Crc14443.appendCrcA(rawBytes) else rawBytes
        val resp = sendDirectPn532Tunnel(0x42, tx).getOrThrow()
        require(resp.isNotEmpty() && (resp[0].toInt() and 0x3F) == 0) { "Direct PN532 射频透传错误" }
        return resp.copyOfRange(1, resp.size)
    }

    override fun transceiveIsoDepApdu(apdu: ByteArray): ByteArray = apduTransceiver(apdu)

    override fun close() = onClose()

    private fun sendDirectPn532Tunnel(pn532Cmd: Int, payload: ByteArray): Result<ByteArray> = runCatching {
        val inner = byteArrayOf(0xD4.toByte(), pn532Cmd.toByte()) + payload
        val pseudoApdu = byteArrayOf(0xFF.toByte(), 0x00, 0x00, 0x00, inner.size.toByte()) + inner
        val rx = apduTransceiver(pseudoApdu)
        require(rx.size >= 4 && rx[0] == 0xD5.toByte() && (rx[1].toInt() and 0xFF) == ((pn532Cmd + 1) and 0xFF)) {
            "ACR122/654 PN532 隧道响应非法: ${rx.toHexString()}"
        }
        val endIdx = if (isSw9000(rx)) rx.size - 2 else rx.size
        rx.copyOfRange(2, endIdx)
    }

    override fun executeRawCustomCommand(opcodeOrCmd: Int, payload: ByteArray, timeoutMs: Int): ByteArray =
        sendDirectPn532Tunnel(opcodeOrCmd and 0xFF, payload).getOrThrow()

    override fun transceiveRawWireBytes(rawWireBytes: ByteArray, timeoutMs: Int): ByteArray =
        apduTransceiver(rawWireBytes)

    private fun isSw9000(bytes: ByteArray): Boolean =
        bytes.size >= 2 && (bytes[bytes.size - 2].toInt() and 0xFF) == 0x90 && (bytes[bytes.size - 1].toInt() and 0xFF) == 0x00
}

internal fun buildLfScanResult(format: LfIdCardFormat, idBytes: ByteArray): LfIdCardScanResult {
    val hex = idBytes.toHexString()
    val tail4 = if (idBytes.size >= 4) idBytes.copyOfRange(idBytes.size - 4, idBytes.size) else ByteArray(4)
    val breakdown = AccessCardNumberCodec.inspectUidAllFormats(tail4)
    val freq = when (format) {
        LfIdCardFormat.PANDA_OFFSET_250KHZ -> 250
        LfIdCardFormat.PANDA_OFFSET_375KHZ -> 375
        LfIdCardFormat.PANDA_OFFSET_500KHZ -> 500
        else -> 125
    }
    return LfIdCardScanResult(
        format = format,
        idHex = hex,
        idDecimal10D = breakdown?.forward10D ?: "0000000000",
        wiegand26Formatted = breakdown?.wiegand26Forward ?: "000,00000",
        frequencyKhz = freq,
        summaryZh = "${format.labelZh} | ID=$hex | 10位喷码=${breakdown?.forward10D} | 韦根26=${breakdown?.wiegand26Forward}"
    )
}
