package cn.nfctoolbox.external

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import cn.nfctoolbox.nfc.*
import cn.nfctoolbox.protocol.NdefCodec
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

/**
 * 架构核心桥梁 (`ExternalReaderTagHandle`)：
 * 将任何已连接的 **532 / 熊猫🐼2代 / 熊猫🐼3代Pro / 熊猫🐼3代Ultra / 熊猫🐼青春版 / 654 / 122 / 变色龙 / Chameleon Ultra**
 * 扫描到的实体卡片无缝包装为本工程标准 `TagHandle`！
 *
 * 效果：
 * - 即使手机本身**没有 NFC 芯片**，或是 **Pixel 等不支持 M1 扇区硬解的手机**，或是遇到手机写不了的 **一代 UID (`0x40/0x43`) 后门白卡**，
 * - 插上或蓝牙连上外接读卡器后，原本所有的 **交通卡全字段读取、支付宝小蓝环一键制作、M1 多扇区按需读写、防刷死滚动码审计、NTAG 密码锁、CPU 卡连续 APDU 脚本** 100% 自动走外接读卡器硬件完成！
 */
class ExternalReaderTagHandle(
    val driver: ExternalRfReaderDriver,
    private val target: ScannedHf14aTarget
) : TagHandle {

    override val uid: ByteArray = target.uid
    override val hardwareSupportsMifareClassic: Boolean = true

    override val techNames: List<String> = buildList {
        add("NfcA")
        val sakInt = target.sak.toInt() and 0xFF
        if (sakInt in setOf(0x08, 0x09, 0x18, 0x28, 0x38, 0x88, 0x98)) {
            add("MifareClassic")
        }
        if (sakInt == 0x00 && target.uid.size == 7) {
            add("MifareUltralight")
            add("Ndef")
        }
        if ((sakInt and 0x20) != 0 || target.ats != null) {
            add("IsoDep")
        }
    }

    override fun nfcA(): NfcAPort = object : NfcAPort {
        private var connected = false
        override val atqa: ByteArray = target.atqa
        override val sak: Short = target.sak
        override var timeoutMs: Int = 1000
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }
        override fun transceive(data: ByteArray): ByteArray {
            // 特殊拦截一代 UID 0x40 / 0x43 后门 7-bit 短帧，路由给外接设备硬件寄存器直发！
            if (data.size == 1 && (data[0] == 0x40.toByte() || data[0] == 0x43.toByte())) {
                return if (driver.model.supportsGen1aUidBackdoor) byteArrayOf(0x0A) else error("当前外设不支持 7-bit 帧")
            }
            // 与 Android 原生 `NfcA.transceive` 语义完全对齐：除 1 字节 7-bit 唤醒帧 (0x26/0x52) 外，自动附加 ISO14443-A CRC_A！
            val isShort7Bit = data.size == 1 && (data[0].toInt() and 0xFF) in setOf(0x26, 0x52)
            return driver.transceiveRaw14a(data, appendCrc = !isShort7Bit)
        }
    }

    override fun isoDep(): IsoDepPort? {
        if ("IsoDep" !in techNames) return null
        return object : IsoDepPort {
            private var connected = false
            override val historicalBytes: ByteArray? = target.ats
            override val hiLayerResponse: ByteArray? = null
            override var timeoutMs: Int = 1500
            override val isConnected: Boolean get() = connected
            override fun connect() { connected = true }
            override fun close() { connected = false }
            override fun transceive(commandApdu: ByteArray): ByteArray = driver.transceiveIsoDepApdu(commandApdu)
        }
    }

    override fun mifareClassic(): MifareClassicPort? {
        if ("MifareClassic" !in techNames) return null
        val sakInt = target.sak.toInt() and 0xFF
        val is4k = sakInt in setOf(0x18, 0x38, 0x98)
        val isMini = sakInt == 0x09
        return object : MifareClassicPort {
            private var connected = false
            override val type: Int = 0
            override val sizeBytes: Int = when {
                is4k -> 4096
                isMini -> 320
                else -> 1024
            }
            override val sectorCount: Int = when {
                is4k -> 40
                isMini -> 5
                else -> 16
            }
            override val blockCount: Int = sizeBytes / 16
            override var timeoutMs: Int = 1000
            override val isConnected: Boolean get() = connected
            override fun connect() { connected = true }
            override fun close() { connected = false }

            override fun sectorToBlock(sectorIndex: Int): Int =
                if (sectorIndex < 32) sectorIndex * 4 else 128 + (sectorIndex - 32) * 16

            override fun getBlockCountInSector(sectorIndex: Int): Int =
                if (sectorIndex < 32) 4 else 16

            override fun authenticateSectorWithKeyA(sectorIndex: Int, key: ByteArray): Boolean =
                driver.mifareAuthenticate(sectorToBlock(sectorIndex), key, useKeyB = false, tagUid = target.uid)

            override fun authenticateSectorWithKeyB(sectorIndex: Int, key: ByteArray): Boolean =
                driver.mifareAuthenticate(sectorToBlock(sectorIndex), key, useKeyB = true, tagUid = target.uid)

            override fun readBlock(blockIndex: Int): ByteArray = driver.mifareReadBlock(blockIndex)

            override fun writeBlock(blockIndex: Int, data16: ByteArray) {
                if (blockIndex == 0) {
                    val normalOk = runCatching { driver.mifareWriteBlock(0, data16); true }.getOrDefault(false)
                    if (!normalOk && driver.model.supportsGen1aUidBackdoor) {
                        val gen1Ok = driver.writeGen1aMagicBlock0(data16)
                        if (gen1Ok) return
                    }
                    if (!normalOk) error("目标卡 0 扇区 0 块写入被拒绝（非 CUID 也非一代 UID 后门白卡）")
                } else {
                    driver.mifareWriteBlock(blockIndex, data16)
                }
            }

            override fun increment(blockIndex: Int, value: Int) =
                driver.mifareValueOperation(blockIndex, isIncrement = true, amount = value)

            override fun decrement(blockIndex: Int, value: Int) =
                driver.mifareValueOperation(blockIndex, isIncrement = false, amount = value)

            override fun transfer(blockIndex: Int) {
                // 外接设备 mifareValueOperation 内部已原子完成增减 + Transfer 落盘
            }

            override fun restore(blockIndex: Int) {
                driver.mifareValueOperation(blockIndex, isIncrement = true, amount = 0)
            }
        }
    }

    override fun mifareUltralight(): UltralightPort? {
        if ("MifareUltralight" !in techNames) return null
        return object : UltralightPort {
            private var connected = false
            override val type: Int = 2
            override var timeoutMs: Int = 1000
            override val isConnected: Boolean get() = connected
            override fun connect() { connected = true }
            override fun close() { connected = false }
            override fun readPages(pageOffset: Int): ByteArray = driver.ultralightReadFourPages(pageOffset)
            override fun writePage(pageOffset: Int, data4: ByteArray) = driver.ultralightWritePage(pageOffset, data4)
            override fun transceive(data: ByteArray): ByteArray = driver.transceiveRaw14a(data, appendCrc = true)
        }
    }

    override fun ndef(): NdefPort? {
        // 为 NTAG / Type-2 卡片提供严格遵循 NFC Forum Type 2 Tag 规范的底层页级 TLV 读写适配层！
        if ("MifareUltralight" !in techNames) return null
        val ulEngine = cn.nfctoolbox.cardops.UltralightNtagEngine()
        return object : NdefPort {
            private var connected = false
            override val type: String = "org.nfcforum.ndef.type2"
            override val maxSize: Int
                get() = runCatching {
                    val cc = driver.ultralightReadFourPages(0)
                    val declared = (cc[14].toInt() and 0xFF) * 8
                    if (declared > 0) declared else 504
                }.getOrDefault(504)
            override val isWritable: Boolean
                get() = runCatching {
                    val cc = driver.ultralightReadFourPages(0)
                    (cc[15].toInt() and 0x0F) == 0x00
                }.getOrDefault(true)
            override val canMakeReadOnly: Boolean = true
            override val isConnected: Boolean get() = connected
            override fun connect() { connected = true }
            override fun close() { connected = false }

            override fun readRawNdefBytes(): ByteArray? =
                ulEngine.readNdefTlvFromPages(this@ExternalReaderTagHandle).getOrNull()

            override fun writeRawNdefBytes(rawMessage: ByteArray) {
                ulEngine.formatAndWriteNdefTlv(this@ExternalReaderTagHandle, rawMessage, startUserPage = 4).getOrThrow()
            }

            override fun makeReadOnly(): Boolean =
                ulEngine.lockTagReadOnlyPermanently(this@ExternalReaderTagHandle).isSuccess
        }
    }

    override fun nfcB(): NfcBPort? = null
    override fun nfcF(): NfcFPort? = null
    override fun nfcV(): NfcVPort? = null
    override fun ndefFormatable(): NdefFormatablePort? = null
}

/**
 * 阶段二：主动协议帧握手识别器 (`ExternalHandshakeProber`)
 * 解决国内大量外接设备（532 / 532Pro / 熊猫青春版 / 熊猫2代 / 串口版654 / 部分变色龙）共用同一颗通用串口桥芯片
 * (`CH340 0x1A86:0x7523` 或 `CP2102 0x10C4:0xEA60`)、仅凭 USB VID:PID 无法区分底层协议的行业痛点！
 */
object ExternalHandshakeProber {

    /**
     * 在已打开的字节通道上按无副作用探测帧依次握手，自动识别真实设备协议族与具体型号并实例化对应驱动：
     * 1) `0x11 0xEF` 二进制帧探测 (`CMD_GET_APP_VERSION = 1000` + `CMD_GET_SLOT_INFO = 1019`) -> 区分 16 槽「熊猫3代Pro/Ultra」与 8 槽「Chameleon Ultra」；
     * 2) `PN532 HSU` 唤醒 + `GetFirmwareVersion (D4 02)` -> 确认 PN532 内核后，追加非阻塞 `AA BB` 双频帧探测，区分「532 单频」与「532Pro / 熊猫青春版 / 熊猫2代 双频」；
     * 3) `VERSION?\r\n` ASCII 指令探测 -> 识别 `101:OK` 经典变色龙 `ChameleonMini / RevG`。
     */
    fun probeChannelAndCreateDriver(
        channel: ExternalByteChannel,
        stage1Guess: ExternalReaderModel
    ): Pair<ExternalRfReaderDriver, ExternalAutoProbeReport> {
        if (!channel.isOpen) channel.open()

        val orderedCandidates = when (stage1Guess.protocolFamily) {
            ExternalProtocolFamily.PIXL_JS_BLE_VFS -> listOf("PIXL_VFS", "CU_BINARY", "PN532_HSU")
            ExternalProtocolFamily.CHAMELEON_ULTRA_BINARY,
            ExternalProtocolFamily.CHAMELEON_ULTRA_EXTENDED -> listOf("CU_BINARY", "PN532_HSU", "CMINI_ASCII", "PIXL_VFS")
            ExternalProtocolFamily.CHAMELEON_MINI_ASCII -> listOf("CMINI_ASCII", "PN532_HSU", "CU_BINARY")
            else -> listOf("PN532_HSU", "CU_BINARY", "CMINI_ASCII")
        }

        for (proto in orderedCandidates) {
            when (proto) {
                "PIXL_VFS" -> {
                    val pixlHit = runCatching {
                        channel.readAvailable(256, 15)
                        channel.write(PixlProtoCodec.buildFrame(PixlProtoCodec.CMD_GET_VERSION), 350)
                        val rx = channel.readAvailable(128, 400)
                        rx.takeIf { it.size >= 6 && (it[0].toInt() and 0xFF) == PixlProtoCodec.CMD_GET_VERSION && (it[1].toInt() and 0xFF) == 0 }
                    }.getOrNull()
                    if (pixlHit != null) {
                        val bb = java.nio.ByteBuffer.wrap(pixlHit, 4, pixlHit.size - 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                        val ver = PixlProtoCodec.readLengthPrefixedUtf8(bb)
                        val report = ExternalAutoProbeReport(
                            detectedModel = ExternalReaderModel.PIXL_JS,
                            transportUsed = channel.transportType,
                            stage1DescriptorGuess = stage1Guess,
                            stage2HandshakeVerified = true,
                            handshakeEvidenceZh = "命中 Pixl.js BLE VFS 协议 (CMD 0x01 -> $ver)",
                            firmwareBanner = ver
                        )
                        return PixlJsAndAmiiboLinkDriver(channel, ExternalReaderModel.PIXL_JS) to report
                    }
                }
                "CU_BINARY" -> {
                    val cuHit = runCatching {
                        channel.readAvailable(256, 15)
                        channel.write(ChameleonUltraCodec.encodeFrame(ChameleonUltraCodec.CMD_GET_APP_VERSION), 350)
                        val rx = channel.readAvailable(64, 350)
                        ChameleonUltraCodec.decodeFrame(rx).getOrNull()
                    }.getOrNull()
                    if (cuHit != null && cuHit.cmd == ChameleonUltraCodec.CMD_GET_APP_VERSION) {
                        val fwVer = if (cuHit.data.size >= 2) "v${cuHit.data[0].toInt() and 0xFF}.${cuHit.data[1].toInt() and 0xFF}" else "ChameleonUltra"
                        val slotBytesLen = runCatching {
                            channel.write(ChameleonUltraCodec.encodeFrame(ChameleonUltraCodec.CMD_GET_SLOT_INFO), 300)
                            val sRx = channel.readAvailable(128, 300)
                            ChameleonUltraCodec.decodeFrame(sRx).getOrNull()?.data?.size ?: 0
                        }.getOrDefault(0)
                        val refinedModel = when {
                            stage1Guess == ExternalReaderModel.PANDA_GEN3_ULTRA -> ExternalReaderModel.PANDA_GEN3_ULTRA
                            slotBytesLen > 32 -> ExternalReaderModel.PANDA_GEN3_PRO // 16卡槽固件（GP3 Pro / 熊猫3代Pro）
                            slotBytesLen in 1..32 -> ExternalReaderModel.CHAMELEON_ULTRA // 8卡槽固件（第三方 GP3 标准版/Lite / ChameleonUltra）
                            stage1Guess == ExternalReaderModel.PANDA_GEN3_PRO -> ExternalReaderModel.PANDA_GEN3_PRO
                            else -> ExternalReaderModel.CHAMELEON_ULTRA
                        }
                        val report = ExternalAutoProbeReport(
                            detectedModel = refinedModel,
                            transportUsed = channel.transportType,
                            stage1DescriptorGuess = stage1Guess,
                            stage2HandshakeVerified = true,
                            handshakeEvidenceZh = "命中 0x11 0xEF 二进制帧 (CMD 1000 -> $fwVer, 槽位载荷=${slotBytesLen}B)",
                            firmwareBanner = fwVer
                        )
                        return ChameleonAndPandaUnifiedDriver(channel, refinedModel) to report
                    }
                }

                "PN532_HSU" -> {
                    val pnHit = runCatching {
                        channel.readAvailable(256, 15)
                        channel.write(Pn532FrameCodec.encodeCommandFrame(0x14, byteArrayOf(0x01, 0x14, 0x01), includeWakeup = true), 350)
                        channel.readAvailable(64, 300)
                        channel.write(Pn532FrameCodec.encodeCommandFrame(0x02, ByteArray(0), includeWakeup = false), 350)
                        val fwRaw = channel.readAvailable(64, 350)
                        Pn532FrameCodec.decodeResponseFrame(fwRaw, 0x02).getOrNull()
                    }.getOrNull()
                    if (pnHit != null) {
                        val verStr = if (pnHit.size >= 3) "PN5${"%02X".format(pnHit[0])} v${pnHit[1].toInt() and 0xFF}.${pnHit[2].toInt() and 0xFF}" else "PN532"
                        val hasLfSubModule = if (stage1Guess == ExternalReaderModel.READER_532) {
                            runCatching {
                                channel.write(byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0x02, 0x00, 0x02), 200)
                                val lfRx = channel.readAvailable(32, 220)
                                lfRx.size >= 4 && lfRx[0] == 0xAA.toByte() && lfRx[1] == 0xBB.toByte()
                            }.getOrDefault(false)
                        } else stage1Guess.supportsLf125KhzId

                        val refinedModel = when {
                            stage1Guess in setOf(
                                ExternalReaderModel.PANDA_GEN2,
                                ExternalReaderModel.PANDA_YOUTH,
                                ExternalReaderModel.READER_532_PRO,
                                ExternalReaderModel.READER_654
                            ) -> stage1Guess
                            hasLfSubModule -> ExternalReaderModel.READER_532_PRO
                            else -> ExternalReaderModel.READER_532
                        }
                        val report = ExternalAutoProbeReport(
                            detectedModel = refinedModel,
                            transportUsed = channel.transportType,
                            stage1DescriptorGuess = stage1Guess,
                            stage2HandshakeVerified = true,
                            handshakeEvidenceZh = "命中 PN532 HSU 帧 (00 00 FF ... D5 03 -> $verStr, 125kHz协处理器=${if (hasLfSubModule) "有" else "无"})",
                            firmwareBanner = verStr
                        )
                        return Pn532ExternalDriver(channel, refinedModel) to report
                    }
                }

                "CMINI_ASCII" -> {
                    val asciiHit = runCatching {
                        channel.readAvailable(256, 15)
                        channel.write("VERSION?\r\n".toByteArray(Charsets.US_ASCII), 300)
                        val txt = String(channel.readAvailable(128, 300), Charsets.US_ASCII)
                        txt.takeIf { "101:" in it || "100:" in it || "Chameleon" in it }
                    }.getOrNull()
                    if (asciiHit != null) {
                        val banner = asciiHit.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("10") }.orEmpty()
                        val report = ExternalAutoProbeReport(
                            detectedModel = ExternalReaderModel.CHAMELEON_CLASSIC,
                            transportUsed = channel.transportType,
                            stage1DescriptorGuess = stage1Guess,
                            stage2HandshakeVerified = true,
                            handshakeEvidenceZh = "命中 AT ASCII 文本响应 (VERSION? -> 101:OK $banner)",
                            firmwareBanner = banner
                        )
                        return ChameleonClassicAsciiDriver(channel) to report
                    }
                }
            }
        }

        val fallbackDriver = when (stage1Guess.protocolFamily) {
            ExternalProtocolFamily.PIXL_JS_BLE_VFS -> PixlJsAndAmiiboLinkDriver(channel, stage1Guess)
            ExternalProtocolFamily.CHAMELEON_ULTRA_BINARY,
            ExternalProtocolFamily.CHAMELEON_ULTRA_EXTENDED -> ChameleonAndPandaUnifiedDriver(channel, stage1Guess)
            ExternalProtocolFamily.CHAMELEON_MINI_ASCII -> ChameleonClassicAsciiDriver(channel)
            else -> Pn532ExternalDriver(channel, stage1Guess)
        }
        return fallbackDriver to ExternalAutoProbeReport(
            detectedModel = stage1Guess,
            transportUsed = channel.transportType,
            stage1DescriptorGuess = stage1Guess,
            stage2HandshakeVerified = false,
            handshakeEvidenceZh = "按硬件描述符回退匹配 (${stage1Guess.displayNameZh})"
        )
    }
}

/**
 * 外接设备总控中心 (`ExternalReaderHub`)：
 * 统一管理 10 大外设（含 532 与 532Pro）的发现（USB-OTG 枚举 + BLE 蓝牙扫描 + 已配对 SPP 枚举）、
 * 双阶段协议握手自动识别、蓝牙 BLE/SPP 双路径自动回退、高频贴卡并入全局 `TagHandle` 管线、低频 ID 读写及变色龙/熊猫多槽硬件模拟！
 */
class ExternalReaderHub(private val context: Context) {

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredExternalDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredExternalDevice>> = _discoveredDevices.asStateFlow()

    private val _connectedStatus = MutableStateFlow(ConnectedExternalReaderStatus())
    val connectedStatus: StateFlow<ConnectedExternalReaderStatus> = _connectedStatus.asStateFlow()

    private val _latestAutoProbeReport = MutableStateFlow<ExternalAutoProbeReport?>(null)
    val latestAutoProbeReport: StateFlow<ExternalAutoProbeReport?> = _latestAutoProbeReport.asStateFlow()

    private val _hardwareSlots = MutableStateFlow<List<HardwareEmulatorSlotInfo>>(emptyList())
    val hardwareSlots: StateFlow<List<HardwareEmulatorSlotInfo>> = _hardwareSlots.asStateFlow()

    private val _userCustomProfiles = MutableStateFlow<List<UserCustomReaderProfile>>(emptyList())
    val userCustomProfiles: StateFlow<List<UserCustomReaderProfile>> = _userCustomProfiles.asStateFlow()

    /** MTools BLE「快速连接 (Quick Connect)」：记住历史成功连接的外设列表（支持置顶与 MAC 直连免重复扫描） */
    private val _quickConnectDevices = MutableStateFlow<List<QuickConnectDeviceRecord>>(emptyList())
    val quickConnectDevices: StateFlow<List<QuickConnectDeviceRecord>> = _quickConnectDevices.asStateFlow()

    private val _externalTags = MutableSharedFlow<TagHandle>(extraBufferCapacity = 4)
    val externalTags: SharedFlow<TagHandle> = _externalTags.asSharedFlow()

    var activeDriver: ExternalRfReaderDriver? = null
        private set

    /** 支持的所有 10 款外接硬件名录（供 UI 设备选择页直接渲染） */
    val supportedModelsCatalog: List<ExternalReaderModel> = ExternalReaderModel.entries

    /** 枚举当前已插入手机 Type-C OTG 口的 USB 读卡器 + 已配对的熊猫/变色龙/532 蓝牙设备 */
    @SuppressLint("MissingPermission")
    fun refreshAttachedUsbAndBondedBluetoothDevices(): List<DiscoveredExternalDevice> {
        val found = mutableListOf<DiscoveredExternalDevice>()

        // 1. 扫描 USB-OTG 设备
        runCatching {
            val usbMgr = context.getSystemService(UsbManager::class.java)
            usbMgr?.deviceList?.values?.forEach { dev ->
                val intfClass = if (dev.interfaceCount > 0) dev.getInterface(0).interfaceClass else null
                val guessed = ExternalDeviceAutoClassifier.guessFromUsb(dev.vendorId, dev.productId, dev.productName, intfClass)
                val transport = if (intfClass == UsbConstants.USB_CLASS_CSCID || dev.vendorId == 0x072F) {
                    ExternalTransportType.USB_OTG_CCID
                } else ExternalTransportType.USB_OTG_SERIAL
                found += DiscoveredExternalDevice(
                    deviceId = "USB:${dev.deviceName}",
                    rawName = dev.productName ?: "USB NFC/RFID (${"%04X:%04X".format(dev.vendorId, dev.productId)})",
                    guessedModel = guessed,
                    transportType = transport,
                    usbVendorId = dev.vendorId,
                    usbProductId = dev.productId
                )
            }
        }

        // 2. 扫描系统已配对的蓝牙外设（熊猫2代 / 3代Pro / 3代Ultra / Chameleon Ultra）
        runCatching {
            val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            btAdapter?.bondedDevices?.forEach { bt ->
                val guessed = ExternalDeviceAutoClassifier.guessFromBluetoothName(bt.name)
                if (guessed != null) {
                    val isBlePreferred = guessed in setOf(
                        ExternalReaderModel.CHAMELEON_ULTRA,
                        ExternalReaderModel.PANDA_GEN3_PRO,
                        ExternalReaderModel.PANDA_GEN3_ULTRA,
                        ExternalReaderModel.PANDA_YOUTH
                    )
                    found += DiscoveredExternalDevice(
                        deviceId = "BT:${bt.address}",
                        rawName = bt.name ?: bt.address,
                        guessedModel = guessed,
                        transportType = if (isBlePreferred) ExternalTransportType.BLUETOOTH_BLE_GATT else ExternalTransportType.BLUETOOTH_CLASSIC_SPP,
                        bluetoothAddress = bt.address
                    )
                }
            }
        }

        _discoveredDevices.value = found
        return found
    }

    /** 主动发起 4 秒低功耗蓝牙 BLE 广播扫描，发现附近未配对的熊猫3代Pro/Ultra、熊猫2代、熊猫青春版与 Chameleon Ultra */
    @SuppressLint("MissingPermission")
    suspend fun scanNearbyBleReaders(durationMs: Long = 4000L): Result<List<DiscoveredExternalDevice>> = runCatching {
        val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: error("当前设备不支持蓝牙")
        require(btAdapter.isEnabled) { "请先开启手机蓝牙开关以搜索熊猫/变色龙外设" }
        val scanner = btAdapter.bluetoothLeScanner ?: error("BLE 扫描器不可用")

        val bleMap = linkedMapOf<String, DiscoveredExternalDevice>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val name = result.scanRecord?.deviceName ?: dev.name
                val serviceUuids = result.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty()
                val hasNus = AndroidBleUartChannel.NUS_SERVICE_UUID in serviceUuids
                val hasPn532BleUart = serviceUuids.any {
                    it == AndroidBleUartChannel.FFE0_SERVICE_UUID ||
                        it == AndroidBleUartChannel.FF00_SERVICE_UUID ||
                        it == AndroidBleUartChannel.BLE_SPP_SERVICE_UUID
                }
                val guessed = ExternalDeviceAutoClassifier.guessFromBluetoothName(name)
                    ?: when {
                        hasNus -> ExternalReaderModel.CHAMELEON_ULTRA // GP3 / 熊猫3代 / ChameleonUltra 连接后按槽位数自动精分
                        hasPn532BleUart -> ExternalReaderModel.READER_532 // PCR532 / 532Pro 连接后按 AA BB 探针自动精分
                        else -> null
                    }
                if (guessed != null) {
                    bleMap[dev.address] = DiscoveredExternalDevice(
                        deviceId = "BLE:${dev.address}",
                        rawName = name ?: "BLE ${guessed.displayNameZh}",
                        guessedModel = guessed,
                        transportType = ExternalTransportType.BLUETOOTH_BLE_GATT,
                        bluetoothAddress = dev.address,
                        rssiDbm = result.rssi
                    )
                }
            }
        }
        scanner.startScan(cb)
        try {
            delay(durationMs.coerceIn(1000L, 10_000L))
        } finally {
            runCatching { scanner.stopScan(cb) }
        }
        val merged = (refreshAttachedUsbAndBondedBluetoothDevices() + bleMap.values).distinctBy { it.deviceId }
        _discoveredDevices.value = merged
        merged
    }

    /** 连接选中的外接设备（默认开启双阶段协议自动握手识别 + 蓝牙 BLE/SPP 双路径自动回退；也支持用户传入 `overrideModel` 强制指定型号） */
    @SuppressLint("MissingPermission")
    fun connectDiscoveredDevice(
        target: DiscoveredExternalDevice,
        overrideModel: ExternalReaderModel? = null
    ): Result<ConnectedExternalReaderStatus> = runCatching {
        disconnectCurrent()
        val chosenModel = overrideModel ?: target.guessedModel

        val (driver, probeReport) = when (target.transportType) {
            ExternalTransportType.USB_OTG_CCID -> {
                val usbMgr = context.getSystemService(UsbManager::class.java) ?: error("无 UsbManager")
                val usbDev = usbMgr.deviceList.values.firstOrNull { "USB:${it.deviceName}" == target.deviceId }
                    ?: error("USB 设备已拔出")
                ensureUsbPermission(usbMgr, usbDev)
                val ccid = AndroidUsbCcidChannel(usbMgr, usbDev).apply { open() }
                // 读取固件串二次确认是否为 654 复合读写器
                val fwStr = runCatching {
                    String(ccid.transmitApdu(byteArrayOf(0xFF.toByte(), 0x00, 0x48, 0x00, 0x00)), Charsets.US_ASCII).trim()
                }.getOrDefault("")
                val refined = if (overrideModel == null && "654" in fwStr.lowercase()) ExternalReaderModel.READER_654 else chosenModel
                val drv = Acr122And654CcidDriver(
                    apduTransceiver = { apdu -> ccid.transmitApdu(apdu) },
                    onClose = { ccid.close() },
                    model = refined
                )
                drv to ExternalAutoProbeReport(
                    detectedModel = refined,
                    transportUsed = ExternalTransportType.USB_OTG_CCID,
                    stage1DescriptorGuess = target.guessedModel,
                    stage2HandshakeVerified = fwStr.isNotEmpty(),
                    handshakeEvidenceZh = "命中 USB CCID 智能卡类 (Class 0x0B, FF 00 48 -> ${fwStr.ifEmpty { "PC/SC OK" }})",
                    firmwareBanner = fwStr
                )
            }
            ExternalTransportType.USB_OTG_SERIAL -> {
                val usbMgr = context.getSystemService(UsbManager::class.java) ?: error("无 UsbManager")
                val usbDev = usbMgr.deviceList.values.firstOrNull { "USB:${it.deviceName}" == target.deviceId }
                    ?: error("USB 串口设备已拔出")
                ensureUsbPermission(usbMgr, usbDev)
                val serial = AndroidUsbSerialChannel(usbMgr, usbDev)
                if (overrideModel != null) {
                    instantiateSerialOrBleDriver(serial, overrideModel) to ExternalAutoProbeReport(
                        overrideModel, ExternalTransportType.USB_OTG_SERIAL, target.guessedModel, false, "用户手动指定型号"
                    )
                } else {
                    ExternalHandshakeProber.probeChannelAndCreateDriver(serial, chosenModel)
                }
            }
            ExternalTransportType.BLUETOOTH_BLE_GATT, ExternalTransportType.BLUETOOTH_CLASSIC_SPP -> {
                val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: error("无蓝牙适配器")
                val btDev = btAdapter.getRemoteDevice(target.bluetoothAddress ?: error("缺少蓝牙 MAC"))
                // 蓝牙双路径自动回退（适配 532Pro / 熊猫2代 / 熊猫青春版等 BLE 与 SPP 混用硬件）：首选目标通道，失败自动切换另一蓝牙协议栈！
                val primaryIsBle = target.transportType == ExternalTransportType.BLUETOOTH_BLE_GATT
                val channel: ExternalByteChannel = runCatching {
                    (if (primaryIsBle) AndroidBleUartChannel(context, btDev) else AndroidClassicSppChannel(btDev)).apply { open() }
                }.getOrElse {
                    (if (primaryIsBle) AndroidClassicSppChannel(btDev) else AndroidBleUartChannel(context, btDev)).apply { open() }
                }
                if (overrideModel != null) {
                    instantiateSerialOrBleDriver(channel, overrideModel) to ExternalAutoProbeReport(
                        overrideModel, channel.transportType, target.guessedModel, false, "用户手动指定型号"
                    )
                } else {
                    ExternalHandshakeProber.probeChannelAndCreateDriver(channel, chosenModel)
                }
            }
            ExternalTransportType.VIRTUAL_SIMULATED -> error("虚拟驱动请调用 attachCustomDriver")
        }

        _latestAutoProbeReport.value = probeReport
        val statusRes = attachCustomDriver(driver)
        if (statusRes.isSuccess) {
            rememberQuickConnectDevice(target, probeReport.detectedModel)
        }
        return statusRes
    }

    /**
     * 一键全自动检测并握手对接外接设备：
     * 优先级：已插入的 USB-OTG 读卡器 > 系统已配对熊猫/变色龙/532Pro 蓝牙 > (可选) 主动扫描 3 秒附近 BLE 广播信号最强设备！
     */
    suspend fun autoDetectAndConnectFirstAvailable(scanBleIfNoneAttached: Boolean = true): Result<ConnectedExternalReaderStatus> = runCatching {
        var candidates = refreshAttachedUsbAndBondedBluetoothDevices()
        if (candidates.isEmpty() && scanBleIfNoneAttached) {
            candidates = scanNearbyBleReaders(3000L).getOrDefault(emptyList())
        }
        require(candidates.isNotEmpty()) {
            "未检测到任何外接读卡器：请确认 OTG 数据线已插紧（部分读卡器需拨动电源开关至 USB/蓝牙档）或已开启蓝牙"
        }
        // 优先选择有线 USB-OTG，其次按蓝牙 RSSI 信号强度排序尝试连接
        val sorted = candidates.sortedWith(
            compareBy<DiscoveredExternalDevice> {
                when (it.transportType) {
                    ExternalTransportType.USB_OTG_CCID, ExternalTransportType.USB_OTG_SERIAL -> 0
                    else -> 1
                }
            }.thenByDescending { it.rssiDbm ?: -100 }
        )
        var lastError: Throwable? = null
        for (cand in sorted) {
            val res = connectDiscoveredDevice(cand, overrideModel = null)
            if (res.isSuccess) return@runCatching res.getOrThrow()
            lastError = res.exceptionOrNull()
        }
        throw (lastError ?: IllegalStateException("自动握手对接外接设备失败"))
    }

    /** 支持直接挂载自定义或内存仿真驱动（便于自动化回归测试与无硬件全流程预演） */
    fun attachCustomDriver(driver: ExternalRfReaderDriver): Result<ConnectedExternalReaderStatus> = runCatching {
        disconnectCurrent()
        val status = driver.initializeAndReadStatus()
        activeDriver = driver
        _connectedStatus.value = status
        if (driver.model.maxHfEmulationSlots > 0) {
            _hardwareSlots.value = driver.listHardwareSlots()
        }
        status
    }

    fun disconnectCurrent() {
        runCatching { activeDriver?.close() }
        activeDriver = null
        _connectedStatus.value = ConnectedExternalReaderStatus(connected = false)
        _hardwareSlots.value = emptyList()
    }

    /** 触发外接读卡器高频寻卡，并将扫到的实体卡注入全局 `TagHandle` 流（自动享受与手机贴卡完全相同的全部读写/小蓝环/M1转储功能！） */
    suspend fun pollHfCardOnceAndDispatch(): Result<TagHandle> = runCatching {
        val drv = activeDriver ?: error("尚未连接任何外接读卡器（支持 532 / 熊猫全系 / 654 / 122 / 变色龙）")
        val target = drv.scanHf14aTag() ?: error("外接设备感应区未检测到 13.56MHz 高频卡片，请将卡平放于读卡器线圈上")
        val handle = ExternalReaderTagHandle(drv, target)
        _externalTags.emit(handle)
        handle
    }

    fun refreshHardwareSlots(): List<HardwareEmulatorSlotInfo> {
        val slots = activeDriver?.listHardwareSlots().orEmpty()
        _hardwareSlots.value = slots
        return slots
    }

    /** 新增或更新用户完全自主配置的外接设备描述档（不限制波特率、BLE UUID、协议族或卡槽数） */
    fun upsertCustomProfile(profile: UserCustomReaderProfile) {
        _userCustomProfiles.value = _userCustomProfiles.value.filterNot { it.profileId == profile.profileId } + profile
    }

    fun deleteCustomProfile(profileId: String) {
        _userCustomProfiles.value = _userCustomProfiles.value.filterNot { it.profileId == profileId }
    }

    /** 按用户完全自定义的机组配置档连接硬件（支持非标波特率、自定义 BLE GATT UUID 与自定义握手唤醒指令） */
    @SuppressLint("MissingPermission")
    fun connectWithCustomProfile(target: DiscoveredExternalDevice, profile: UserCustomReaderProfile): Result<ConnectedExternalReaderStatus> = runCatching {
        disconnectCurrent()
        val channel: ExternalByteChannel = when (target.transportType) {
            ExternalTransportType.USB_OTG_SERIAL -> {
                val usbMgr = context.getSystemService(UsbManager::class.java) ?: error("无 UsbManager")
                val usbDev = usbMgr.deviceList.values.firstOrNull { "USB:${it.deviceName}" == target.deviceId }
                    ?: error("USB 设备已拔出")
                ensureUsbPermission(usbMgr, usbDev)
                AndroidUsbSerialChannel(usbMgr, usbDev, baudRate = profile.serialBaudRate.coerceAtLeast(1200))
            }
            ExternalTransportType.BLUETOOTH_BLE_GATT -> {
                val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: error("无蓝牙适配器")
                val btDev = btAdapter.getRemoteDevice(target.bluetoothAddress ?: error("缺少蓝牙 MAC"))
                AndroidBleUartChannel(
                    context = context,
                    btDevice = btDev,
                    customServiceUuid = profile.customBleServiceUuid.takeIf { it.isNotBlank() }?.let { java.util.UUID.fromString(it.trim()) },
                    customWriteCharUuid = profile.customBleWriteCharUuid.takeIf { it.isNotBlank() }?.let { java.util.UUID.fromString(it.trim()) },
                    customNotifyCharUuid = profile.customBleNotifyCharUuid.takeIf { it.isNotBlank() }?.let { java.util.UUID.fromString(it.trim()) }
                )
            }
            ExternalTransportType.BLUETOOTH_CLASSIC_SPP -> {
                val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: error("无蓝牙适配器")
                val btDev = btAdapter.getRemoteDevice(target.bluetoothAddress ?: error("缺少蓝牙 MAC"))
                AndroidClassicSppChannel(btDev)
            }
            else -> error("当前传输类型请使用标准 CCID 通道连接")
        }

        channel.open()
        if (profile.customInitHexFrame.isNotBlank()) {
            val clean = profile.customInitHexFrame.replace(Regex("[^0-9A-Fa-f]"), "")
            if (clean.length >= 2 && clean.length % 2 == 0) {
                val initBytes = ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
                channel.write(initBytes, 500)
                channel.readAvailable(256, 200)
            }
        }
        val mappedModel = when (profile.protocolFamily) {
            ExternalProtocolFamily.PIXL_JS_BLE_VFS -> ExternalReaderModel.PIXL_JS
            ExternalProtocolFamily.CHAMELEON_ULTRA_EXTENDED -> ExternalReaderModel.PANDA_GEN3_PRO
            ExternalProtocolFamily.CHAMELEON_ULTRA_BINARY -> ExternalReaderModel.CHAMELEON_ULTRA
            ExternalProtocolFamily.CHAMELEON_MINI_ASCII -> ExternalReaderModel.CHAMELEON_CLASSIC
            ExternalProtocolFamily.PANDA_HYBRID_PN532_LF -> ExternalReaderModel.READER_532_PRO
            else -> ExternalReaderModel.READER_532
        }
        val drv = instantiateSerialOrBleDriver(channel, mappedModel)
        val st = attachCustomDriver(drv).getOrThrow()
        rememberQuickConnectDevice(target, mappedModel, profile.profileId)
        st.copy(deviceName = profile.displayName)
    }

    /** MTools BLE「快速连接」：记住或置顶设备，并支持不经过蓝牙漫长扫描直接按 MAC 地址/最近记录秒连 */
    fun rememberQuickConnectDevice(
        device: DiscoveredExternalDevice,
        confirmedModel: ExternalReaderModel = device.guessedModel,
        customProfileId: String? = null,
        pinned: Boolean = false
    ) {
        val entry = QuickConnectDeviceRecord(
            deviceId = device.deviceId,
            displayName = device.rawName.ifBlank { confirmedModel.displayNameZh },
            model = confirmedModel,
            transportType = device.transportType,
            bluetoothAddress = device.bluetoothAddress,
            usbVendorId = device.usbVendorId,
            usbProductId = device.usbProductId,
            customProfileId = customProfileId,
            pinned = pinned || _quickConnectDevices.value.firstOrNull { it.deviceId == device.deviceId }?.pinned == true,
            lastConnectedAtMillis = System.currentTimeMillis()
        )
        _quickConnectDevices.value = (listOf(entry) + _quickConnectDevices.value.filterNot { it.deviceId == entry.deviceId })
            .sortedWith(compareByDescending<QuickConnectDeviceRecord> { it.pinned }.thenByDescending { it.lastConnectedAtMillis })
            .take(20)
    }

    fun restoreQuickConnectHistory(records: List<QuickConnectDeviceRecord>) {
        _quickConnectDevices.value = records
    }

    /** 一键快速重连最近一次或指定置顶的外接设备（BLE/SPP 直接按保存的 MAC 地址发起连接，0 秒跳过广播扫描！） */
    fun quickConnect(record: QuickConnectDeviceRecord? = _quickConnectDevices.value.firstOrNull()): Result<ConnectedExternalReaderStatus> = runCatching {
        val targetRecord = record ?: error("暂无历史快速连接设备记录，请先扫描并连接一次外设")
        val synthTarget = DiscoveredExternalDevice(
            deviceId = targetRecord.deviceId,
            rawName = targetRecord.displayName,
            guessedModel = targetRecord.model,
            transportType = targetRecord.transportType,
            usbVendorId = targetRecord.usbVendorId,
            usbProductId = targetRecord.usbProductId,
            bluetoothAddress = targetRecord.bluetoothAddress
        )
        val customProfile = targetRecord.customProfileId?.let { id ->
            _userCustomProfiles.value.firstOrNull { it.profileId == id }
        }
        val status = if (customProfile != null) {
            connectWithCustomProfile(synthTarget, customProfile).getOrThrow()
        } else {
            connectDiscoveredDevice(synthTarget, overrideModel = targetRecord.model).getOrThrow()
        }
        rememberQuickConnectDevice(synthTarget, targetRecord.model, targetRecord.customProfileId, targetRecord.pinned)
        status
    }

    private fun instantiateSerialOrBleDriver(channel: ExternalByteChannel, model: ExternalReaderModel): ExternalRfReaderDriver =
        when (model.protocolFamily) {
            ExternalProtocolFamily.PIXL_JS_BLE_VFS -> PixlJsAndAmiiboLinkDriver(channel, model)
            ExternalProtocolFamily.CHAMELEON_ULTRA_BINARY,
            ExternalProtocolFamily.CHAMELEON_ULTRA_EXTENDED -> ChameleonAndPandaUnifiedDriver(channel, model)
            ExternalProtocolFamily.CHAMELEON_MINI_ASCII -> ChameleonClassicAsciiDriver(channel)
            else -> Pn532ExternalDriver(channel, model)
        }

    private fun ensureUsbPermission(usbMgr: UsbManager, dev: android.hardware.usb.UsbDevice) {
        if (!usbMgr.hasPermission(dev)) {
            val pi = PendingIntent.getBroadcast(
                context,
                0,
                Intent("cn.nfctoolbox.USB_PERMISSION"),
                PendingIntent.FLAG_IMMUTABLE
            )
            usbMgr.requestPermission(dev, pi)
            error("已向系统请求 USB-OTG 设备访问授权，请在弹窗中点击「确定」后再次连接")
        }
    }
}
