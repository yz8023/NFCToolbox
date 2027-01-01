package cn.nfctoolbox.external

import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.MifareCardDump
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

// ============================================================================
// 协议三：RfidResearchGroup 开源 Chameleon Ultra / Lite & 熊猫🐼3代Pro / 3代Ultra 帧编解码器
// 官方二进制帧格式：
// [SOF=0x11][LRC1=0xEF][CMD u16 BE][STATUS u16 BE][LEN u16 BE][LRC2][DATA...][LRC3]
// 其中 LRC = (-sum(bytes)) & 0xFF，大端字节序 (Big-Endian)！
// ============================================================================

object ChameleonUltraCodec {
    const val SOF: Byte = 0x11
    const val LRC1: Byte = 0xEF.toByte()

    // 设备管理指令 (1000..1043)
    const val CMD_GET_APP_VERSION = 1000
    const val CMD_CHANGE_DEVICE_MODE = 1001 // 0x00=Emulator, 0x01=Reader
    const val CMD_GET_DEVICE_MODE = 1002
    const val CMD_SET_ACTIVE_SLOT = 1003
    const val CMD_SET_SLOT_TAG_TYPE = 1004
    const val CMD_SET_SLOT_DATA_DEFAULT = 1005
    const val CMD_SET_SLOT_ENABLE = 1006
    const val CMD_SET_SLOT_TAG_NICK = 1007
    const val CMD_GET_SLOT_TAG_NICK = 1008
    const val CMD_SLOT_DATA_CONFIG_SAVE = 1009
    const val CMD_ENTER_BOOTLOADER = 1010
    const val CMD_GET_DEVICE_CHIP_ID = 1011
    const val CMD_SAVE_SETTINGS = 1013
    const val CMD_SET_ANIMATION_MODE = 1015
    const val CMD_GET_ANIMATION_MODE = 1016
    const val CMD_GET_GIT_VERSION = 1017
    const val CMD_GET_ACTIVE_SLOT = 1018
    const val CMD_GET_SLOT_INFO = 1019
    const val CMD_GET_ENABLED_SLOTS = 1023
    const val CMD_GET_BATTERY_INFO = 1025
    const val CMD_GET_BUTTON_PRESS_CONFIG = 1026
    const val CMD_SET_BUTTON_PRESS_CONFIG = 1027
    const val CMD_GET_LONG_BUTTON_PRESS_CONFIG = 1028
    const val CMD_SET_LONG_BUTTON_PRESS_CONFIG = 1029

    // 13.56MHz 高频读写指令 (2000..2022)
    const val CMD_HF14A_SCAN = 2000
    const val CMD_MF1_DETECT_PRNG = 2002
    const val CMD_MF1_AUTH_ONE_KEY_BLOCK = 2007
    const val CMD_MF1_READ_ONE_BLOCK = 2008
    const val CMD_MF1_WRITE_ONE_BLOCK = 2009
    const val CMD_HF14A_RAW = 2010
    const val CMD_MF1_MANIPULATE_VALUE_BLOCK = 2011
    const val CMD_MF1_CHECK_KEYS_OF_SECTORS = 2012

    // 125kHz 低频 ID 读写指令 (3000..3021)
    const val CMD_EM410X_SCAN = 3000
    const val CMD_EM410X_WRITE_TO_T55XX = 3001
    const val CMD_HIDPROX_SCAN = 3002
    const val CMD_VIKING_SCAN = 3004

    // 高频与低频多卡槽模拟指令 (4000..5005)
    const val CMD_MF1_WRITE_EMU_BLOCK_DATA = 4000
    const val CMD_HF14A_SET_ANTI_COLL_DATA = 4001
    const val CMD_MF1_SET_DETECTION_ENABLE = 4004
    const val CMD_MF1_GET_DETECTION_COUNT = 4005
    const val CMD_MF1_GET_DETECTION_LOG = 4006
    const val CMD_MF1_READ_EMU_BLOCK_DATA = 4008
    const val CMD_MF0_NTAG_SET_UID_MAGIC_MODE = 4020
    const val CMD_MF0_NTAG_WRITE_EMU_PAGE_DATA = 4022
    const val CMD_EM410X_SET_EMU_ID = 5000
    const val CMD_EM410X_GET_EMU_ID = 5001
    const val CMD_HF14A_4_READER_APDU = 6004

    // 状态码 (chameleon_enum.py Status)
    const val STATUS_HF_TAG_OK = 0x0000
    const val STATUS_LF_TAG_OK = 0x0040
    const val STATUS_DEVICE_SUCCESS = 0x0068

    // TagSpecificType 常量
    const val TAG_TYPE_EM410X = 100
    const val TAG_TYPE_MIFARE_MINI = 1000
    const val TAG_TYPE_MIFARE_1024 = 1001
    const val TAG_TYPE_MIFARE_4096 = 1003
    const val TAG_TYPE_NTAG_213 = 1100
    const val TAG_TYPE_NTAG_215 = 1101
    const val TAG_TYPE_NTAG_216 = 1102

    data class ChameleonFrame(val cmd: Int, val status: Int, val data: ByteArray) {
        val isSuccess: Boolean
            get() = status == STATUS_HF_TAG_OK || status == STATUS_DEVICE_SUCCESS || status == STATUS_LF_TAG_OK
    }

    fun computeLrc(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): Byte {
        var sum = 0
        for (i in offset until offset + length) {
            sum = (sum + (bytes[i].toInt() and 0xFF)) and 0xFF
        }
        return ((-sum) and 0xFF).toByte()
    }

    fun encodeFrame(cmd: Int, data: ByteArray = ByteArray(0), status: Int = 0x0000): ByteArray {
        require(data.size <= 512) { "ChameleonUltra 单帧负载上限为 512 字节 (当前=${data.size})" }
        val hdr = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
            .putShort(cmd.toShort())
            .putShort(status.toShort())
            .putShort(data.size.toShort())
            .array()
        val lrc2 = computeLrc(hdr)
        val lrc3 = computeLrc(data)
        return ByteArrayOutputStream(10 + data.size).apply {
            write(byteArrayOf(SOF, LRC1))
            write(hdr)
            write(lrc2.toInt() and 0xFF)
            write(data)
            write(lrc3.toInt() and 0xFF)
        }.toByteArray()
    }

    fun decodeFrame(raw: ByteArray): Result<ChameleonFrame> = runCatching {
        var start = 0
        while (start + 9 < raw.size && !(raw[start] == SOF && raw[start + 1] == LRC1)) {
            start++
        }
        require(start + 10 <= raw.size && raw[start] == SOF && raw[start + 1] == LRC1) {
            "未找到合法的 ChameleonUltra 帧头 (11 EF)"
        }
        val hdr = raw.copyOfRange(start + 2, start + 8)
        val expectedLrc2 = computeLrc(hdr)
        require(raw[start + 8] == expectedLrc2) { "ChameleonUltra 头部 LRC2 校验错误" }

        val bb = ByteBuffer.wrap(hdr).order(ByteOrder.BIG_ENDIAN)
        val cmd = bb.short.toInt() and 0xFFFF
        val status = bb.short.toInt() and 0xFFFF
        val len = bb.short.toInt() and 0xFFFF
        require(start + 10 + len <= raw.size) { "ChameleonUltra 数据帧未收齐 (需 $len 字节)" }

        val data = raw.copyOfRange(start + 9, start + 9 + len)
        val expectedLrc3 = computeLrc(data)
        require(raw[start + 9 + len] == expectedLrc3) { "ChameleonUltra 数据体 LRC3 校验错误" }

        ChameleonFrame(cmd, status, data)
    }

    fun tagTypeLabelZh(code: Int): String = when (code) {
        TAG_TYPE_EM410X -> "EM410X 125kHz ID"
        200 -> "HID Prox ID"
        170 -> "Viking ID"
        TAG_TYPE_MIFARE_MINI -> "MIFARE Mini (0.3K)"
        TAG_TYPE_MIFARE_1024 -> "MIFARE Classic 1K"
        1002 -> "MIFARE Classic 2K"
        TAG_TYPE_MIFARE_4096 -> "MIFARE Classic 4K"
        TAG_TYPE_NTAG_213 -> "NTAG213"
        TAG_TYPE_NTAG_215 -> "NTAG215 / Amiibo"
        TAG_TYPE_NTAG_216 -> "NTAG216"
        else -> if (code == 0) "空卡槽" else "类型#$code"
    }
}

/**
 * 熊猫🐼3代Ultra 双核切换辅助：Proxmark3 Iceman `PM3a` / `PM3b` NG 帧编解码器
 * 当熊猫3代Ultra 处于 PM3 引擎模式时，支持通过 `CMD_PING (0x0109)` 识别与通信！
 */
object Proxmark3NgCodec {
    const val MAGIC_CMD_PM3A = 0x61334D50 // "PM3a" LE
    const val MAGIC_RESP_PM3B = 0x62334D50 // "PM3b" LE
    const val POSTAMBLE_A3 = 0x3361.toShort() // "a3"

    fun encodePm3NgCommand(cmd: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val lenAndNgBit = (data.size and 0x7FFF) or 0x8000
        return ByteBuffer.allocate(10 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(MAGIC_CMD_PM3A)
            .putShort(lenAndNgBit.toShort())
            .putShort(cmd.toShort())
            .put(data)
            .putShort(POSTAMBLE_A3)
            .array()
    }
}

/**
 * 驱动实现 3：Chameleon Ultra / Lite & 熊猫🐼3代Pro (16+16卡槽) & 熊猫🐼3代Ultra 全功能驱动
 * 完美打通：
 * - 高频 13.56MHz 寻卡、扇区认证读写、硬件 `HF14A_RAW` (MSB-first 位域 `0x70`/`0xF8`)、一代 UID 0x40/0x43 写卡；
 * - 低频 125kHz~500kHz ID 卡扫描 (`EM410X` / `HIDProx` / `Viking`) 与 `T5577` 烧录；
 * - **8 卡槽 (Chameleon Ultra) / 16 卡槽 (熊猫3代Pro / 3代Ultra) 多扇区全加密硬件模拟上传**、Amiibo 无限刷换号与门禁读卡头 18 字节认证日志拉取！
 */
class ChameleonAndPandaUnifiedDriver(
    private val channel: ExternalByteChannel,
    override val model: ExternalReaderModel = ExternalReaderModel.CHAMELEON_ULTRA
) : ExternalRfReaderDriver {

    private var cachedKeyBytes: ByteArray = ByteArray(6)
    private var cachedUseKeyB: Boolean = false

    override fun initializeAndReadStatus(): ConnectedExternalReaderStatus {
        if (!channel.isOpen) channel.open()
        val verFrame = sendCmd(ChameleonUltraCodec.CMD_GET_APP_VERSION)
        val verText = if (verFrame.data.size >= 2) {
            "v${verFrame.data[0].toInt() and 0xFF}.${verFrame.data[1].toInt() and 0xFF}"
        } else "v2.x"

        val chipHex = runCatching { sendCmd(ChameleonUltraCodec.CMD_GET_DEVICE_CHIP_ID).data.toHexString() }.getOrDefault("")
        val batFrame = runCatching { sendCmd(ChameleonUltraCodec.CMD_GET_BATTERY_INFO) }.getOrNull()
        val (mv, pct) = if (batFrame != null && batFrame.data.size >= 3) {
            val v = ByteBuffer.wrap(batFrame.data, 0, 2).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF
            v to (batFrame.data[2].toInt() and 0xFF)
        } else (null to null)

        val modeByte = runCatching { sendCmd(ChameleonUltraCodec.CMD_GET_DEVICE_MODE).data.firstOrNull()?.toInt() }.getOrNull()
        val activeSlot0 = runCatching { sendCmd(ChameleonUltraCodec.CMD_GET_ACTIVE_SLOT).data.firstOrNull()?.toInt() }.getOrNull()

        return ConnectedExternalReaderStatus(
            connected = true,
            model = model,
            transport = channel.transportType,
            deviceName = model.displayNameZh,
            firmwareVersion = verText,
            chipIdHex = chipHex,
            batteryMillivolts = mv,
            batteryPercent = pct,
            currentModeZh = if (modeByte == 1) "读卡器模式 (Reader)" else "多卡槽模拟模式 (Emulator)",
            activeSlotIndex1Based = activeSlot0?.plus(1)
        )
    }

    override fun setDeviceEmulatorMode(emulatorMode: Boolean): Result<Unit> = runCatching {
        val flag: Byte = if (emulatorMode) 0x00 else 0x01
        val resp = sendCmd(ChameleonUltraCodec.CMD_CHANGE_DEVICE_MODE, byteArrayOf(flag))
        require(resp.isSuccess) { "切换工作模式失败 (Status=0x${"%04X".format(resp.status)})" }
    }

    override fun scanHf14aTag(): ScannedHf14aTarget? = runCatching {
        setDeviceEmulatorMode(false) // 确保处于 Reader 模式
        val resp = sendCmd(ChameleonUltraCodec.CMD_HF14A_SCAN)
        if (!resp.isSuccess || resp.data.size < 5) return null
        val d = resp.data
        val uidLen = d[0].toInt() and 0xFF
        val uid = d.copyOfRange(1, 1 + uidLen)
        val atqa = d.copyOfRange(1 + uidLen, 3 + uidLen)
        val sak = (d[3 + uidLen].toInt() and 0xFF).toShort()
        val ats = if (d.size > 4 + uidLen) {
            val atsLen = d[4 + uidLen].toInt() and 0xFF
            if (atsLen > 0 && 5 + uidLen + atsLen <= d.size) d.copyOfRange(5 + uidLen, 5 + uidLen + atsLen) else null
        } else null
        ScannedHf14aTarget(1, uid, atqa, sak, ats)
    }.getOrNull()

    override fun mifareAuthenticate(blockIndex: Int, key6Bytes: ByteArray, useKeyB: Boolean, tagUid: ByteArray): Boolean = runCatching {
        val keyType: Byte = if (useKeyB) 0x61 else 0x60
        val payload = byteArrayOf(keyType, blockIndex.toByte()) + key6Bytes
        val resp = sendCmd(ChameleonUltraCodec.CMD_MF1_AUTH_ONE_KEY_BLOCK, payload)
        if (resp.isSuccess) {
            cachedKeyBytes = key6Bytes.copyOf()
            cachedUseKeyB = useKeyB
            true
        } else false
    }.getOrDefault(false)

    override fun mifareReadBlock(blockIndex: Int): ByteArray {
        val keyType: Byte = if (cachedUseKeyB) 0x61 else 0x60
        val payload = byteArrayOf(keyType, blockIndex.toByte()) + cachedKeyBytes
        val resp = sendCmd(ChameleonUltraCodec.CMD_MF1_READ_ONE_BLOCK, payload)
        require(resp.isSuccess && resp.data.size >= 16) {
            "变色龙/熊猫 读取 M1 块 $blockIndex 失败 (0x${"%04X".format(resp.status)})"
        }
        return resp.data.copyOfRange(0, 16)
    }

    override fun mifareWriteBlock(blockIndex: Int, data16Bytes: ByteArray) {
        require(data16Bytes.size == 16)
        val keyType: Byte = if (cachedUseKeyB) 0x61 else 0x60
        val payload = byteArrayOf(keyType, blockIndex.toByte()) + cachedKeyBytes + data16Bytes
        val resp = sendCmd(ChameleonUltraCodec.CMD_MF1_WRITE_ONE_BLOCK, payload)
        require(resp.isSuccess) { "变色龙/熊猫 写入 M1 块 $blockIndex 失败 (0x${"%04X".format(resp.status)})" }
    }

    override fun mifareValueOperation(blockIndex: Int, isIncrement: Boolean, amount: Int) {
        val srcKeyType: Byte = if (cachedUseKeyB) 0x61 else 0x60
        val opCode: Byte = if (isIncrement) 0xC1.toByte() else 0xC0.toByte()
        val buf = ByteBuffer.allocate(1 + 1 + 6 + 1 + 4 + 1 + 1 + 6).order(ByteOrder.BIG_ENDIAN)
            .put(srcKeyType).put(blockIndex.toByte()).put(cachedKeyBytes)
            .put(opCode).putInt(amount)
            .put(srcKeyType).put(blockIndex.toByte()).put(cachedKeyBytes)
            .array()
        val resp = sendCmd(ChameleonUltraCodec.CMD_MF1_MANIPULATE_VALUE_BLOCK, buf)
        require(resp.isSuccess) { "变色龙/熊猫 M1 值块操作失败" }
    }

    /**
     * 使用 ChameleonUltra / 熊猫3代 `HF14A_RAW (2010)` 发送精确 7-bit `0x40` + 8-bit `0x43` 解锁一代魔术卡！
     * 注意官方固件 MSB-first 位域定义：
     * bit7(0x80)=activateRfField, bit6(0x40)=waitResponse, bit5(0x20)=appendCrc, bit4(0x10)=autoSelect, bit3(0x08)=keepRfField, bit2(0x04)=checkRespCrc
     */
    override fun writeGen1aMagicBlock0(block0Bytes16: ByteArray): Boolean = runCatching {
        setDeviceEmulatorMode(false)
        // 1) 激活射频场 + 等待响应 + 保持场 (0x80|0x40|0x08 = 0xC8)，bitlen = 7 bits 发送 0x40
        val r1 = sendHf14aRaw(optionsMsb = 0xC8, timeoutMs = 200, bitLen = 7, payload = byteArrayOf(0x40))
        require(r1.isNotEmpty() && r1[0] == 0x0A.toByte())
        // 2) 等待响应 + 保持场 (0x40|0x08 = 0x48)，bitlen = 8 bits 发送 0x43
        val r2 = sendHf14aRaw(optionsMsb = 0x48, timeoutMs = 200, bitLen = 8, payload = byteArrayOf(0x43))
        require(r2.isNotEmpty() && r2[0] == 0x0A.toByte())
        // 3) 附带硬件 CRC + 保持场 (0x40|0x20|0x08 = 0x68) 发送 A0 00
        sendHf14aRaw(optionsMsb = 0x68, timeoutMs = 200, bitLen = 16, payload = byteArrayOf(0xA0.toByte(), 0x00))
        // 4) 附带硬件 CRC 写入 16 字节 Block 0 并释放场 (0x40|0x20 = 0x60)
        sendHf14aRaw(optionsMsb = 0x60, timeoutMs = 300, bitLen = 128, payload = block0Bytes16)
        true
    }.getOrDefault(false)

    override fun ultralightReadFourPages(startPage: Int): ByteArray {
        // 激活场 + 自动选卡 + 等响应 + 附带发送 CRC + 校验接收 CRC (0x80|0x40|0x20|0x10|0x04 = 0xF4)
        val resp = sendHf14aRaw(optionsMsb = 0xF4, timeoutMs = 300, bitLen = 16, payload = byteArrayOf(0x30, startPage.toByte()))
        require(resp.size >= 16) { "读取 NTAG 页 $startPage 失败" }
        return resp.copyOfRange(0, 16)
    }

    override fun ultralightWritePage(pageIndex: Int, data4Bytes: ByteArray) {
        val cmd = byteArrayOf(0xA2.toByte(), pageIndex.toByte()) + data4Bytes
        sendHf14aRaw(optionsMsb = 0xF0, timeoutMs = 300, bitLen = 48, payload = cmd)
    }

    override fun transceiveRaw14a(rawBytes: ByteArray, appendCrc: Boolean): ByteArray {
        val opts = if (appendCrc) 0xFC else 0xDC // keep field + autoSelect + waitResp +activate
        return sendHf14aRaw(optionsMsb = opts, timeoutMs = 500, bitLen = rawBytes.size * 8, payload = rawBytes)
    }

    override fun transceiveIsoDepApdu(apdu: ByteArray): ByteArray {
        val resp = sendCmd(ChameleonUltraCodec.CMD_HF14A_4_READER_APDU, apdu)
        require(resp.isSuccess) { "ISO14443-4 APDU 透传失败" }
        return resp.data
    }

    // ==================== 125kHz ~ 500kHz 低频 ID 卡扫描、写 T5577 与卡槽模拟 ====================

    override fun scanLfIdCard(preferredFormat: LfIdCardFormat): LfIdCardScanResult? = runCatching {
        setDeviceEmulatorMode(false)
        val cmd = when (preferredFormat) {
            LfIdCardFormat.HID_PROX_125KHZ -> ChameleonUltraCodec.CMD_HIDPROX_SCAN
            LfIdCardFormat.VIKING_125KHZ -> ChameleonUltraCodec.CMD_VIKING_SCAN
            else -> ChameleonUltraCodec.CMD_EM410X_SCAN
        }
        val resp = sendCmd(cmd)
        if (!resp.isSuccess || resp.data.isEmpty()) return null
        val idBytes = if (resp.data.size >= 5) resp.data.copyOfRange(0, 5) else resp.data
        buildLfScanResult(preferredFormat, idBytes)
    }.getOrNull()

    override fun writeLfIdToT5577(id5Bytes: ByteArray, password4Bytes: ByteArray?): Result<String> = runCatching {
        require(id5Bytes.size == 5) { "EM410X 卡号必须为 5 字节 (10 位 Hex)" }
        setDeviceEmulatorMode(false)
        val newPwd = password4Bytes ?: ByteArray(4) // 默认 00000000
        val payload = id5Bytes + newPwd + byteArrayOf(0x20, 0x20, 0x66, 0x66)
        val resp = sendCmd(ChameleonUltraCodec.CMD_EM410X_WRITE_TO_T55XX, payload)
        require(resp.isSuccess) { "烧录 T5577 低频卡失败 (0x${"%04X".format(resp.status)})" }
        "已通过 ${model.displayNameZh} 将低频 ID (${id5Bytes.toHexString()}) 烧录至 T5577 卡"
    }

    // ==================== 8 / 16 卡槽全扇区加密模拟管理与侦测日志提取 ====================

    override fun listHardwareSlots(): List<HardwareEmulatorSlotInfo> = runCatching {
        val activeSlot0 = runCatching { sendCmd(ChameleonUltraCodec.CMD_GET_ACTIVE_SLOT).data.firstOrNull()?.toInt() ?: 0 }.getOrDefault(0)
        val infoResp = sendCmd(ChameleonUltraCodec.CMD_GET_SLOT_INFO)
        val enabledResp = runCatching { sendCmd(ChameleonUltraCodec.CMD_GET_ENABLED_SLOTS).data }.getOrDefault(ByteArray(0))
        val slotCount = model.maxHfEmulationSlots.coerceAtLeast(8)
        val result = mutableListOf<HardwareEmulatorSlotInfo>()

        // GET_SLOT_INFO 每槽 4 字节: [hfTagType u16 BE][lfTagType u16 BE]
        val availableInPayload = infoResp.data.size / 4
        val total = minOf(slotCount, availableInPayload.coerceAtLeast(0))
        for (i in 0 until total) {
            val bb = ByteBuffer.wrap(infoResp.data, i * 4, 4).order(ByteOrder.BIG_ENDIAN)
            val hfType = bb.short.toInt() and 0xFFFF
            val lfType = bb.short.toInt() and 0xFFFF
            val hfEn = if (enabledResp.size >= (i + 1) * 2) enabledResp[i * 2].toInt() != 0 else hfType != 0
            val lfEn = if (enabledResp.size >= (i + 1) * 2) enabledResp[i * 2 + 1].toInt() != 0 else lfType != 0
            val hfNick = readSlotNickname(i, isHf = true)
            val lfNick = readSlotNickname(i, isHf = false)
            result += HardwareEmulatorSlotInfo(
                slotIndex1Based = i + 1,
                hfEnabled = hfEn,
                lfEnabled = lfEn,
                hfTagTypeCode = hfType,
                hfTagTypeLabelZh = ChameleonUltraCodec.tagTypeLabelZh(hfType),
                lfTagTypeCode = lfType,
                lfTagTypeLabelZh = ChameleonUltraCodec.tagTypeLabelZh(lfType),
                hfNickname = hfNick,
                lfNickname = lfNick,
                isActive = (i == activeSlot0)
            )
        }
        result
    }.getOrDefault(emptyList())

    override fun switchActiveSlot(slotIndex1Based: Int): Result<Unit> = runCatching {
        val maxSlots = model.maxHfEmulationSlots.coerceAtLeast(8)
        require(slotIndex1Based in 1..maxSlots) { "卡槽编号超出范围 (1..$maxSlots)" }
        val resp = sendCmd(ChameleonUltraCodec.CMD_SET_ACTIVE_SLOT, byteArrayOf((slotIndex1Based - 1).toByte()))
        require(resp.isSuccess) { "切换卡槽 #$slotIndex1Based 失败" }
    }

    /**
     * 核心王炸：将带加密密钥与多扇区业务数据的完整 M1 1K / 4K 镜像写入变色龙或熊猫3代Pro/Ultra 卡槽实现 100% 硬件级全扇区加密模拟！
     */
    override fun uploadMifareDumpToSlot(
        slotIndex1Based: Int,
        dump: MifareCardDump,
        nickname: String,
        enableDetectionLog: Boolean
    ): Result<String> = runCatching {
        val slot0 = (slotIndex1Based - 1).coerceIn(0, model.maxHfEmulationSlots - 1)
        val tagType = when {
            dump.cardSizeBytes > 2048 -> ChameleonUltraCodec.TAG_TYPE_MIFARE_4096
            dump.cardSizeBytes <= 320 -> ChameleonUltraCodec.TAG_TYPE_MIFARE_MINI
            else -> ChameleonUltraCodec.TAG_TYPE_MIFARE_1024
        }

        // 1. 激活目标槽位 -> 设置卡型 -> 重置默认模板 -> 开启 HF 模拟
        sendCmd(ChameleonUltraCodec.CMD_SET_ACTIVE_SLOT, byteArrayOf(slot0.toByte()))
        val typePayload = ByteBuffer.allocate(3).order(ByteOrder.BIG_ENDIAN)
            .put(slot0.toByte()).putShort(tagType.toShort()).array()
        sendCmd(ChameleonUltraCodec.CMD_SET_SLOT_TAG_TYPE, typePayload)
        sendCmd(ChameleonUltraCodec.CMD_SET_SLOT_DATA_DEFAULT, typePayload)
        sendCmd(ChameleonUltraCodec.CMD_SET_SLOT_ENABLE, byteArrayOf(slot0.toByte(), 0x02, 0x01)) // freq=2(HF), enable=1

        // 2. 写入防冲突 UID + ATQA(04 00) + SAK(08 / 18)
        val uidBytes = dump.uidHex.replace(":", "").hexToByteArray()
        val sak: Byte = if (tagType == ChameleonUltraCodec.TAG_TYPE_MIFARE_4096) 0x18 else 0x08
        val antiColl = byteArrayOf(uidBytes.size.toByte()) + uidBytes + byteArrayOf(0x04, 0x00, sak, 0x00)
        sendCmd(ChameleonUltraCodec.CMD_HF14A_SET_ANTI_COLL_DATA, antiColl)

        // 3. 分批按每帧 16 个块 (1 + 256 = 257 字节 <= 512B 上限) 灌入全部加密扇区数据与尾块密钥！
        val allBlocks = dump.sectors.sortedBy { it.sectorIndex }.flatMap { sec ->
            sec.blocks.map { blkHex ->
                if (blkHex != null && blkHex.length == 32) blkHex.hexToByteArray() else ByteArray(16)
            }
        }
        var blockOffset = 0
        while (blockOffset < allBlocks.size) {
            val batch = allBlocks.subList(blockOffset, minOf(blockOffset + 16, allBlocks.size))
            val out = ByteArrayOutputStream(1 + batch.size * 16)
            out.write(blockOffset)
            batch.forEach { out.write(it) }
            val wr = sendCmd(ChameleonUltraCodec.CMD_MF1_WRITE_EMU_BLOCK_DATA, out.toByteArray())
            require(wr.isSuccess) { "写入硬件模拟块 $blockOffset 失败" }
            blockOffset += batch.size
        }

        // 4. 开启读卡头认证日志探测（可选）+ 设置中文卡槽昵称 + Flash 断电持久化保存 + 切入模拟模式！
        sendCmd(ChameleonUltraCodec.CMD_MF1_SET_DETECTION_ENABLE, byteArrayOf(if (enableDetectionLog) 1 else 0))
        if (nickname.isNotBlank()) {
            val nickBytes = nickname.toByteArray(StandardCharsets.UTF_8).let { it.copyOfRange(0, minOf(it.size, 32)) }
            sendCmd(ChameleonUltraCodec.CMD_SET_SLOT_TAG_NICK, byteArrayOf(slot0.toByte(), 0x02) + nickBytes)
        }
        sendCmd(ChameleonUltraCodec.CMD_SLOT_DATA_CONFIG_SAVE)
        setDeviceEmulatorMode(true)

        "已将全扇区镜像 (${dump.uidHex}，共 ${allBlocks.size} 块) 烧录至 ${model.displayNameZh} 卡槽 #$slotIndex1Based 并激活模拟！"
    }

    override fun uploadLfIdToSlot(slotIndex1Based: Int, id5Bytes: ByteArray, nickname: String): Result<String> = runCatching {
        require(id5Bytes.size == 5) { "EM410X ID 必须为 5 字节" }
        val slot0 = (slotIndex1Based - 1).coerceIn(0, model.maxLfEmulationSlots - 1)
        sendCmd(ChameleonUltraCodec.CMD_SET_ACTIVE_SLOT, byteArrayOf(slot0.toByte()))
        val typePayload = ByteBuffer.allocate(3).order(ByteOrder.BIG_ENDIAN)
            .put(slot0.toByte()).putShort(ChameleonUltraCodec.TAG_TYPE_EM410X.toShort()).array()
        sendCmd(ChameleonUltraCodec.CMD_SET_SLOT_TAG_TYPE, typePayload)
        sendCmd(ChameleonUltraCodec.CMD_SET_SLOT_ENABLE, byteArrayOf(slot0.toByte(), 0x01, 0x01)) // freq=1(LF), enable=1
        val setResp = sendCmd(ChameleonUltraCodec.CMD_EM410X_SET_EMU_ID, id5Bytes)
        require(setResp.isSuccess) { "写入低频模拟卡号失败" }
        if (nickname.isNotBlank()) {
            val nickBytes = nickname.toByteArray(StandardCharsets.UTF_8).let { it.copyOfRange(0, minOf(it.size, 32)) }
            sendCmd(ChameleonUltraCodec.CMD_SET_SLOT_TAG_NICK, byteArrayOf(slot0.toByte(), 0x01) + nickBytes)
        }
        sendCmd(ChameleonUltraCodec.CMD_SLOT_DATA_CONFIG_SAVE)
        setDeviceEmulatorMode(true)
        "已将低频 ID 卡 (${id5Bytes.toHexString()}) 存入 ${model.displayNameZh} 卡槽 #$slotIndex1Based 并启动模拟"
    }

    override fun setAmiiboAutoRotateUid(slotIndex1Based: Int, enabled: Boolean): Result<String> = runCatching {
        require(model.supportsAmiiboAutoRotate) { "${model.displayNameZh} 不支持此特性" }
        switchActiveSlot(slotIndex1Based).getOrThrow()
        val resp = sendCmd(ChameleonUltraCodec.CMD_MF0_NTAG_SET_UID_MAGIC_MODE, byteArrayOf(if (enabled) 1 else 0))
        require(resp.isSuccess) { "设置 NTAG/Amiibo 动态随机 UID 模式失败" }
        sendCmd(ChameleonUltraCodec.CMD_SLOT_DATA_CONFIG_SAVE)
        "卡槽 #$slotIndex1Based Amiibo 无限刷动态换号已${if (enabled) "开启" else "关闭"}"
    }

    /** 拉取并解析门禁读卡头认证探测日志（每条 18 字节：`block[1] + flags[1] + uid[4] + nt[4] + nr[4] + ar[4]`） */
    override fun readAuthDetectionLogs(): List<ReaderAuthDetectionEntry> = runCatching {
        val cntResp = sendCmd(ChameleonUltraCodec.CMD_MF1_GET_DETECTION_COUNT)
        if (!cntResp.isSuccess || cntResp.data.size < 4) return emptyList()
        val totalRecords = ByteBuffer.wrap(cntResp.data, 0, 4).order(ByteOrder.BIG_ENDIAN).int
        if (totalRecords <= 0) return emptyList()

        val entries = mutableListOf<ReaderAuthDetectionEntry>()
        var fetched = 0
        while (fetched < totalRecords && fetched < 256) {
            val req = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(fetched).array()
            val logResp = sendCmd(ChameleonUltraCodec.CMD_MF1_GET_DETECTION_LOG, req)
            if (!logResp.isSuccess || logResp.data.size < 18) break
            val countInChunk = logResp.data.size / 18
            for (i in 0 until countInChunk) {
                val off = i * 18
                val blk = logResp.data[off].toInt() and 0xFF
                val flags = logResp.data[off + 1].toInt() and 0xFF
                val uid = logResp.data.copyOfRange(off + 2, off + 6).toHexString()
                val nt = logResp.data.copyOfRange(off + 6, off + 10).toHexString()
                val nr = logResp.data.copyOfRange(off + 10, off + 14).toHexString()
                val ar = logResp.data.copyOfRange(off + 14, off + 18).toHexString()
                entries += ReaderAuthDetectionEntry(
                    blockNumber = blk,
                    sectorNumber = if (blk < 128) blk / 4 else 32 + (blk - 128) / 16,
                    isKeyB = (flags and 0x01) != 0,
                    isNested = (flags and 0x02) != 0,
                    uidHex = uid,
                    tagChallengeNtHex = nt,
                    readerNonceNrHex = nr,
                    readerResponseArHex = ar
                )
            }
            fetched += countInChunk
        }
        entries
    }.getOrDefault(emptyList())

    override fun close() = channel.close()

    private fun readSlotNickname(slot0: Int, isHf: Boolean): String = runCatching {
        val sense: Byte = if (isHf) 0x02 else 0x01
        val r = sendCmd(ChameleonUltraCodec.CMD_GET_SLOT_TAG_NICK, byteArrayOf(slot0.toByte(), sense))
        if (r.isSuccess && r.data.isNotEmpty()) String(r.data, StandardCharsets.UTF_8).trimEnd('\u0000') else ""
    }.getOrDefault("")

    private fun sendHf14aRaw(optionsMsb: Int, timeoutMs: Int, bitLen: Int, payload: ByteArray): ByteArray {
        val req = ByteBuffer.allocate(5 + payload.size).order(ByteOrder.BIG_ENDIAN)
            .put(optionsMsb.toByte())
            .putShort(timeoutMs.toShort())
            .putShort(bitLen.toShort())
            .put(payload)
            .array()
        val resp = sendCmd(ChameleonUltraCodec.CMD_HF14A_RAW, req)
        require(resp.isSuccess) { "HF14A_RAW 指令失败 (Status=0x${"%04X".format(resp.status)})" }
        return resp.data
    }

    override fun executeRawCustomCommand(opcodeOrCmd: Int, payload: ByteArray, timeoutMs: Int): ByteArray =
        sendCmd(opcodeOrCmd, payload, timeoutMs).data

    override fun transceiveRawWireBytes(rawWireBytes: ByteArray, timeoutMs: Int): ByteArray {
        channel.write(rawWireBytes, timeoutMs)
        return channel.readAvailable(1024, timeoutMs)
    }

    // ==================== MTools BLE 高级特性 (按键动作 / 硬件槽昵称 / PRNG 检测 / DFU) ====================

    /** 配置实体按键 A (`0x41`) 或 B (`0x42`) 短按/长按功能：`0`=禁用, `1`=卡槽递增, `2`=卡槽递减, `3`=一键克隆 IC UID */
    fun setButtonPressAction(buttonChar: Char, isLongPress: Boolean, actionCode: Int): Result<Unit> = runCatching {
        val btnByte = buttonChar.uppercaseChar().code.toByte()
        require(btnByte == 0x41.toByte() || btnByte == 0x42.toByte()) { "按键仅支持 'A' 或 'B'" }
        val cmd = if (isLongPress) ChameleonUltraCodec.CMD_SET_LONG_BUTTON_PRESS_CONFIG else ChameleonUltraCodec.CMD_SET_BUTTON_PRESS_CONFIG
        val resp = sendCmd(cmd, byteArrayOf(btnByte, (actionCode and 0xFF).toByte()))
        require(resp.isSuccess) { "设置按键动作失败" }
        sendCmd(ChameleonUltraCodec.CMD_SAVE_SETTINGS)
    }

    fun getButtonPressAction(buttonChar: Char, isLongPress: Boolean): Result<Int> = runCatching {
        val btnByte = buttonChar.uppercaseChar().code.toByte()
        val cmd = if (isLongPress) ChameleonUltraCodec.CMD_GET_LONG_BUTTON_PRESS_CONFIG else ChameleonUltraCodec.CMD_GET_BUTTON_PRESS_CONFIG
        val resp = sendCmd(cmd, byteArrayOf(btnByte))
        require(resp.isSuccess && resp.data.isNotEmpty()) { "读取按键配置失败" }
        resp.data[0].toInt() and 0xFF
    }

    /** 写入硬件端持久化的卡槽昵称 (`CMD 1007` + `CMD 1009`) */
    fun setHardwareSlotNickname(slotIndex1Based: Int, isHf: Boolean, nickname: String): Result<Unit> = runCatching {
        val slot0 = (slotIndex1Based - 1).coerceIn(0, model.maxHfEmulationSlots - 1)
        val sense: Byte = if (isHf) 0x02 else 0x01
        val utf8 = nickname.toByteArray(StandardCharsets.UTF_8).let { if (it.size > 32) it.copyOf(32) else it }
        val resp = sendCmd(ChameleonUltraCodec.CMD_SET_SLOT_TAG_NICK, byteArrayOf(slot0.toByte(), sense) + utf8)
        require(resp.isSuccess) { "写入硬件卡槽昵称失败" }
        sendCmd(ChameleonUltraCodec.CMD_SLOT_DATA_CONFIG_SAVE)
    }

    /** 检测卡片 M1 PRNG 随机数强度 (`0`=Weak, `1`=Static/Hard, `2`=Unknown) */
    fun detectMifarePrngType(): Result<Int> = runCatching {
        setDeviceEmulatorMode(false)
        val resp = sendCmd(ChameleonUltraCodec.CMD_MF1_DETECT_PRNG)
        require(resp.isSuccess && resp.data.isNotEmpty()) { "PRNG 类型检测无响应" }
        resp.data[0].toInt() and 0xFF
    }

    /** 请求进入 Nordic DFU Bootloader 固件升级模式 (`CMD 1010`) */
    fun enterBootloaderDfuMode(): Result<Unit> = runCatching {
        runCatching { channel.write(ChameleonUltraCodec.encodeFrame(ChameleonUltraCodec.CMD_ENTER_BOOTLOADER)) }
    }

    private fun sendCmd(cmd: Int, data: ByteArray = ByteArray(0), timeoutMs: Int = 2000): ChameleonUltraCodec.ChameleonFrame {
        channel.write(ChameleonUltraCodec.encodeFrame(cmd, data))
        val buf = ByteArrayOutputStream()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val chunk = channel.readAvailable(530, 400)
            if (chunk.isNotEmpty()) {
                buf.write(chunk)
                val parsed = ChameleonUltraCodec.decodeFrame(buf.toByteArray())
                if (parsed.isSuccess) return parsed.getOrThrow()
            }
        }
        error("等待 ${model.displayNameZh} 响应指令 #$cmd 超时")
    }
}

// ============================================================================
// 协议四：经典变色龙 (`ChameleonMini / Tiny RevE·RevG`) ASCII AT 命令行协议驱动
// ============================================================================

class ChameleonClassicAsciiDriver(
    private val channel: ExternalByteChannel
) : ExternalRfReaderDriver {

    override val model: ExternalReaderModel = ExternalReaderModel.CHAMELEON_CLASSIC

    override fun initializeAndReadStatus(): ConnectedExternalReaderStatus {
        if (!channel.isOpen) channel.open()
        val ver = sendAsciiLine("VERSION?").substringAfter(":").trim().ifBlank { "ChameleonMini RevG" }
        val activeSlot = sendAsciiLine("SETTING?").filter { it.isDigit() }.toIntOrNull() ?: 1
        return ConnectedExternalReaderStatus(
            connected = true,
            model = model,
            transport = channel.transportType,
            deviceName = model.displayNameZh,
            firmwareVersion = ver,
            chipIdHex = "CHAMELEON_REV_G",
            currentModeZh = "经典 8 卡槽 AT 模拟/读卡就绪",
            activeSlotIndex1Based = activeSlot
        )
    }

    override fun scanHf14aTag(): ScannedHf14aTarget? = runCatching {
        sendAsciiLine("CONFIG=ISO14443A_READER")
        val uidLine = sendAsciiLine("GETUID").lineSequence()
            .map { it.trim() }
            .firstOrNull { it.matches(Regex("^[0-9A-Fa-f]{8,20}$")) } ?: return null
        val uid = uidLine.hexToByteArray()
        ScannedHf14aTarget(1, uid, byteArrayOf(0x04, 0x00), if (uid.size == 4) 0x08 else 0x00, null)
    }.getOrNull()

    override fun listHardwareSlots(): List<HardwareEmulatorSlotInfo> = (1..8).map { slot ->
        sendAsciiLine("SETTING=$slot")
        val cfg = sendAsciiLine("CONFIG?").trim()
        val uid = sendAsciiLine("UID?").trim()
        HardwareEmulatorSlotInfo(
            slotIndex1Based = slot,
            hfEnabled = cfg != "NONE",
            lfEnabled = false,
            hfTagTypeCode = if ("4K" in cfg) 1003 else if ("ULTRALIGHT" in cfg) 1100 else 1001,
            hfTagTypeLabelZh = cfg.ifBlank { "MF_CLASSIC_1K" },
            lfTagTypeCode = 0,
            lfTagTypeLabelZh = "不支持低频",
            hfNickname = if (uid.isNotBlank()) "UID:$uid" else "卡槽 $slot",
            isActive = false
        )
    }

    override fun switchActiveSlot(slotIndex1Based: Int): Result<Unit> = runCatching {
        require(slotIndex1Based in 1..8)
        val resp = sendAsciiLine("SETTING=$slotIndex1Based")
        require("100:" in resp || "101:" in resp || resp.isNotEmpty()) { "经典变色龙切换卡槽失败: $resp" }
    }

    override fun uploadMifareDumpToSlot(slotIndex1Based: Int, dump: MifareCardDump, nickname: String, enableDetectionLog: Boolean): Result<String> = runCatching {
        switchActiveSlot(slotIndex1Based).getOrThrow()
        val cfg = if (dump.cardSizeBytes > 2048) "MF_CLASSIC_4K" else "MF_CLASSIC_1K"
        sendAsciiLine("CONFIG=$cfg")
        sendAsciiLine("UID=${dump.uidHex.replace(":", "")}")
        "已在经典变色龙卡槽 #$slotIndex1Based 配置 $cfg (UID=${dump.uidHex})"
    }

    override fun mifareAuthenticate(blockIndex: Int, key6Bytes: ByteArray, useKeyB: Boolean, tagUid: ByteArray): Boolean = false
    override fun mifareReadBlock(blockIndex: Int): ByteArray = error("经典变色龙 RevG 仅支持 UID 读取与 8 槽模拟，完整扇区读写建议使用 Chameleon Ultra / 532 / 熊猫")
    override fun mifareWriteBlock(blockIndex: Int, data16Bytes: ByteArray) = error("经典变色龙不支持写外部实体 M1 扇区")
    override fun mifareValueOperation(blockIndex: Int, isIncrement: Boolean, amount: Int) = error("经典变色龙不支持外部值块写入")
    override fun writeGen1aMagicBlock0(block0Bytes16: ByteArray): Boolean = false
    override fun ultralightReadFourPages(startPage: Int): ByteArray = error("经典变色龙不支持外部 NTAG 页读取")
    override fun ultralightWritePage(pageIndex: Int, data4Bytes: ByteArray) = error("经典变色龙不支持外部 NTAG 页写入")
    override fun transceiveRaw14a(rawBytes: ByteArray, appendCrc: Boolean): ByteArray = error("经典变色龙不支持外部原始透传")
    override fun transceiveIsoDepApdu(apdu: ByteArray): ByteArray = error("经典变色龙不支持外部 CPU APDU")
    override fun close() = channel.close()

    private fun sendAsciiLine(cmd: String): String {
        channel.write("$cmd\r\n".toByteArray(StandardCharsets.US_ASCII))
        val raw = channel.readAvailable(512, 800)
        return String(raw, StandardCharsets.US_ASCII)
            .lineSequence()
            .filterNot { it.startsWith("100:") || it.startsWith("101:") }
            .joinToString("\n")
            .trim()
    }
}
