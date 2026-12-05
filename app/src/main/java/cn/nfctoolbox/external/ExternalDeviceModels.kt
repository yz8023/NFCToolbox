package cn.nfctoolbox.external

import kotlinx.serialization.Serializable

/**
 * 全系 9 大外接专业 NFC / RFID 读写与硬件变色龙模拟设备型号定义：
 * 完整覆盖用户指定的：532、熊猫🐼2代、熊猫🐼3代Pro、熊猫🐼3代Ultra、熊猫🐼青春版、654、122、变色龙经典版、Chameleon Ultra！
 */
@Serializable
enum class ExternalReaderModel(
    val displayNameZh: String,
    val protocolFamily: ExternalProtocolFamily,
    val supportsHf1356Mhz: Boolean,
    val supportsLf125KhzId: Boolean,
    val supportsGen1aUidBackdoor: Boolean,
    val supportsCpuApdu: Boolean,
    val maxHfEmulationSlots: Int,
    val maxLfEmulationSlots: Int,
    val supportsAmiiboAutoRotate: Boolean,
    val supportsSubGhzRemoteBackup: Boolean,
    val capabilitySummaryZh: String
) {
    READER_532(
        displayNameZh = "532 读卡器 (PN532 / PCR532 单频 IC 版)",
        protocolFamily = ExternalProtocolFamily.PN532_HSU_UART,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = false,
        supportsGen1aUidBackdoor = true,
        supportsCpuApdu = true,
        maxHfEmulationSlots = 0,
        maxLfEmulationSlots = 0,
        supportsAmiiboAutoRotate = false,
        supportsSubGhzRemoteBackup = false,
        capabilitySummaryZh = "搭载 NXP PN532 射频芯片，支持 OTG 串口 (CH340/CP210x) 或蓝牙连接，弥补无 M1 硬解手机短板，原生支持一代 UID 后门卡(0x40/0x43)、CUID、UFUID 全扇区读写"
    ),
    READER_532_PRO(
        displayNameZh = "532Pro 读卡器 (PCR532 Pro / NFC PRO 蓝牙双频 IC+ID 版)",
        protocolFamily = ExternalProtocolFamily.PANDA_HYBRID_PN532_LF,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = true,
        supportsGen1aUidBackdoor = true,
        supportsCpuApdu = true,
        maxHfEmulationSlots = 0,
        maxLfEmulationSlots = 0,
        supportsAmiiboAutoRotate = false,
        supportsSubGhzRemoteBackup = false,
        capabilitySummaryZh = "PCR532 升级双模版（USB CH340 + 蓝牙 SPP/BLE 双路径自适应 + 内置锂电），IC 主控 PN532 支持 M1 1K/4K/一代UID/CUID 联机全读写（含认证失败自动唤醒防 HALT），并支持 125kHz ID 联机/实体按键脱机读写 T5577/8268"
    ),
    PANDA_YOUTH(
        displayNameZh = "熊猫🐼青春版 (便携双频 IC/ID 读写器)",
        protocolFamily = ExternalProtocolFamily.PANDA_HYBRID_PN532_LF,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = true,
        supportsGen1aUidBackdoor = true,
        supportsCpuApdu = true,
        maxHfEmulationSlots = 0,
        maxLfEmulationSlots = 0,
        supportsAmiiboAutoRotate = false,
        supportsSubGhzRemoteBackup = false,
        capabilitySummaryZh = "入门便携双频外设（Type-C OTG / 蓝牙），同时支持 13.56MHz IC 门禁扇区读写（含一代UID/CUID）与 125kHz 低频 ID 卡 (EM4100/T5577) 读写"
    ),
    PANDA_GEN2(
        displayNameZh = "熊猫🐼2代 (PCR Panda V2.0 蓝牙双频侦测一体机)",
        protocolFamily = ExternalProtocolFamily.PANDA_HYBRID_PN532_LF,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = true,
        supportsGen1aUidBackdoor = true,
        supportsCpuApdu = true,
        maxHfEmulationSlots = 8,
        maxLfEmulationSlots = 8,
        supportsAmiiboAutoRotate = false,
        supportsSubGhzRemoteBackup = false,
        capabilitySummaryZh = "支持蓝牙 BLE/SPP 与 USB 双模连接，具备 13.56MHz IC + 125kHz~500kHz 全频偏频 ID 读写，以及读卡头认证随机数侦测槽与 8 卡槽模拟"
    ),
    PANDA_GEN3_PRO(
        displayNameZh = "熊猫🐼3代Pro (16IC+16ID 变色龙·全频ID·蓝牙双模)",
        protocolFamily = ExternalProtocolFamily.CHAMELEON_ULTRA_EXTENDED,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = true,
        supportsGen1aUidBackdoor = true,
        supportsCpuApdu = true,
        maxHfEmulationSlots = 16,
        maxLfEmulationSlots = 16,
        supportsAmiiboAutoRotate = true,
        supportsSubGhzRemoteBackup = true,
        capabilitySummaryZh = "支持蓝牙 BLE 与 Type-C 连接，内置 16 张 IC 全扇区加密模拟槽 + 16 张 ID 模拟槽、125kHz~500kHz 偏频 ID 读写、Amiibo 无限刷自动换号及 315~915MHz 遥控按键槽管理"
    ),
    PANDA_GEN3_ULTRA(
        displayNameZh = "熊猫🐼3代Ultra (ChameleonUltra+PM3 双核旗舰版)",
        protocolFamily = ExternalProtocolFamily.CHAMELEON_ULTRA_EXTENDED,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = true,
        supportsGen1aUidBackdoor = true,
        supportsCpuApdu = true,
        maxHfEmulationSlots = 16,
        maxLfEmulationSlots = 16,
        supportsAmiiboAutoRotate = true,
        supportsSubGhzRemoteBackup = true,
        capabilitySummaryZh = "双核可切换架构（兼容 ChameleonUltra 协议与 PM3 NG 帧协议），支持离线独立读写、16 张全扇区加密 IC 模拟 + 16 张 ID 模拟、SAK28/88 门禁梯控、Amiibo 无限刷与全频段 ID"
    ),
    READER_654(
        displayNameZh = "654 读写器 (PN654 · ACR122+PCR532 双栈 CPU/IC 一体机)",
        protocolFamily = ExternalProtocolFamily.DUAL_CCID_AND_PN532,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = true,
        supportsGen1aUidBackdoor = true,
        supportsCpuApdu = true,
        maxHfEmulationSlots = 0,
        maxLfEmulationSlots = 0,
        supportsAmiiboAutoRotate = false,
        supportsSubGhzRemoteBackup = false,
        capabilitySummaryZh = "融合 ACR122U 标准 CCID 智能卡指令与 PCR532 底层帧透传，完美支持 SAK=0x20/0x28 (FM1208 CPU 模拟卡 APDU 初始化)、M1 全代系魔术卡及双频 ID 读写"
    ),
    READER_122(
        displayNameZh = "122 读写器 (ACS ACR122U / ACR1252U 标准 CCID)",
        protocolFamily = ExternalProtocolFamily.ACR122_PC_SC_CCID,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = false,
        supportsGen1aUidBackdoor = true,
        supportsCpuApdu = true,
        maxHfEmulationSlots = 0,
        maxLfEmulationSlots = 0,
        supportsAmiiboAutoRotate = false,
        supportsSubGhzRemoteBackup = false,
        capabilitySummaryZh = "经典 USB CCID 免驱非接触读写器，支持 PC/SC 伪 APDU (FF CA / FF 82 / FF 86 / FF B0 / FF D6)、蜂鸣器/双色灯控制及 FF 00 00 00 内置 PN532 原生指令隧道"
    ),
    CHAMELEON_CLASSIC(
        displayNameZh = "变色龙经典版 (ChameleonMini / Tiny RevE·RevG)",
        protocolFamily = ExternalProtocolFamily.CHAMELEON_MINI_ASCII,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = false,
        supportsGen1aUidBackdoor = false,
        supportsCpuApdu = false,
        maxHfEmulationSlots = 8,
        maxLfEmulationSlots = 0,
        supportsAmiiboAutoRotate = false,
        supportsSubGhzRemoteBackup = false,
        capabilitySummaryZh = "经典 AT 文本指令协议变色龙，支持 8 个独立高频卡槽全扇区 M1 / Ultralight 模拟、4B/7B UID 自由设定与门禁读卡头认证探测日志采集"
    ),
    CHAMELEON_ULTRA(
        displayNameZh = "Chameleon Ultra / Lite (开源双频 8 卡槽变色龙)",
        protocolFamily = ExternalProtocolFamily.CHAMELEON_ULTRA_BINARY,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = true,
        supportsGen1aUidBackdoor = true,
        supportsCpuApdu = true,
        maxHfEmulationSlots = 8,
        maxLfEmulationSlots = 8,
        supportsAmiiboAutoRotate = true,
        supportsSubGhzRemoteBackup = false,
        capabilitySummaryZh = "基于 nRF52840 的开源双频神器（Nordic UART BLE + USB CDC），支持 8 组独立 HF+LF 双模卡槽（支持加密 M1 全扇区硬件模拟！）、PRNG 漏洞检测、EM410X/HIDProx/Viking 读写与 T5577 烧录"
    ),
    PIXL_JS(
        displayNameZh = "Pixl.js / Allmiibo / AmiiboLink (无线 VFS 文件系统与 NTAG215 模拟器)",
        protocolFamily = ExternalProtocolFamily.PIXL_JS_BLE_VFS,
        supportsHf1356Mhz = true,
        supportsLf125KhzId = false,
        supportsGen1aUidBackdoor = false,
        supportsCpuApdu = false,
        maxHfEmulationSlots = 99,
        maxLfEmulationSlots = 0,
        supportsAmiiboAutoRotate = true,
        supportsSubGhzRemoteBackup = false,
        capabilitySummaryZh = "基于 nRF52832 (NUS BLE 6E400001) 的开源卡模拟与 Amiibo 无线终端，支持 BLE VFS 磁盘管理 (E:/, I:/ 分片上传下载 .bin、重命名、备注元数据、DFU 升级) 与 AmiiboLink 无线秒刷/自动随机 UID"
    )
}

@Serializable
enum class ExternalProtocolFamily {
    PN532_HSU_UART,
    ACR122_PC_SC_CCID,
    DUAL_CCID_AND_PN532,
    PANDA_HYBRID_PN532_LF,
    CHAMELEON_MINI_ASCII,
    CHAMELEON_ULTRA_BINARY,
    CHAMELEON_ULTRA_EXTENDED,
    PIXL_JS_BLE_VFS
}

@Serializable
enum class ExternalTransportType(val labelZh: String) {
    USB_OTG_SERIAL("USB-OTG 串口直连 (CH340 / CP210x / FTDI / PL2303 / CDC-ACM)"),
    USB_OTG_CCID("USB-OTG 智能卡 CCID 免驱通道 (ACR122U / 654)"),
    BLUETOOTH_BLE_GATT("低功耗蓝牙 BLE 无线连接 (Nordic UART / 熊猫 BLE)"),
    BLUETOOTH_CLASSIC_SPP("经典蓝牙 SPP 串口无线连接"),
    VIRTUAL_SIMULATED("内存虚拟外设回环通道（免硬件联调自测）")
}

@Serializable
data class DiscoveredExternalDevice(
    val deviceId: String,
    val rawName: String,
    val guessedModel: ExternalReaderModel,
    val transportType: ExternalTransportType,
    val usbVendorId: Int? = null,
    val usbProductId: Int? = null,
    val bluetoothAddress: String? = null,
    val rssiDbm: Int? = null
)

/** MTools BLE「快速连接 (Quick Connect)」历史连接与置顶设备元数据 */
@Serializable
data class QuickConnectDeviceRecord(
    val deviceId: String,
    val displayName: String,
    val model: ExternalReaderModel,
    val transportType: ExternalTransportType,
    val bluetoothAddress: String? = null,
    val usbVendorId: Int? = null,
    val usbProductId: Int? = null,
    val customProfileId: String? = null,
    val pinned: Boolean = false,
    val lastConnectedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class ConnectedExternalReaderStatus(
    val connected: Boolean = false,
    val model: ExternalReaderModel? = null,
    val transport: ExternalTransportType? = null,
    val deviceName: String = "",
    val firmwareVersion: String = "",
    val chipIdHex: String = "",
    val batteryMillivolts: Int? = null,
    val batteryPercent: Int? = null,
    val currentModeZh: String = "未连接",
    val activeSlotIndex1Based: Int? = null
)

@Serializable
enum class LfIdCardFormat(val labelZh: String, val chUltraTagType: Int) {
    EM410X_125KHZ("EM4100 / EM4102 标准 125kHz ID 卡 (5字节)", 100),
    HID_PROX_125KHZ("HID Prox 125kHz 门禁卡", 200),
    VIKING_125KHZ("Viking 125kHz 门禁卡", 170),
    PANDA_OFFSET_250KHZ("250kHz 偏频加密物业 ID 卡", 100),
    PANDA_OFFSET_375KHZ("375kHz 偏频加密物业 ID 卡", 100),
    PANDA_OFFSET_500KHZ("500kHz 偏频加密物业 ID 卡", 100)
}

@Serializable
data class LfIdCardScanResult(
    val format: LfIdCardFormat,
    val idHex: String,
    val idDecimal10D: String,
    val wiegand26Formatted: String,
    val frequencyKhz: Int = 125,
    val summaryZh: String
)

@Serializable
data class HardwareEmulatorSlotInfo(
    val slotIndex1Based: Int,
    val hfEnabled: Boolean,
    val lfEnabled: Boolean,
    val hfTagTypeCode: Int,
    val hfTagTypeLabelZh: String,
    val lfTagTypeCode: Int,
    val lfTagTypeLabelZh: String,
    val hfNickname: String = "",
    val lfNickname: String = "",
    val isActive: Boolean = false
)

/** 变色龙 / 熊猫系列门禁读卡头认证交互探测日志条目（18 字节标准结构：用于诊断门禁机实际校验哪个扇区与 KeyA/KeyB） */
@Serializable
data class ReaderAuthDetectionEntry(
    val blockNumber: Int,
    val sectorNumber: Int,
    val isKeyB: Boolean,
    val isNested: Boolean,
    val uidHex: String,
    val tagChallengeNtHex: String,
    val readerNonceNrHex: String,
    val readerResponseArHex: String
)

/** 外接设备双阶段自动探测与协议握手报告 */
@Serializable
data class ExternalAutoProbeReport(
    val detectedModel: ExternalReaderModel,
    val transportUsed: ExternalTransportType,
    val stage1DescriptorGuess: ExternalReaderModel,
    val stage2HandshakeVerified: Boolean,
    val handshakeEvidenceZh: String,
    val firmwareBanner: String = ""
)

/** 根据 USB VID:PID、接口类 (CCID vs Serial) 或蓝牙广播名称/UUID 智能推断对应的 10 大外接设备型号（阶段一硬件描述符识别） */
object ExternalDeviceAutoClassifier {

    fun guessFromUsb(vendorId: Int, productId: Int, productName: String?, interfaceClass: Int?): ExternalReaderModel {
        val nameLower = productName.orEmpty().lowercase()
        return when {
            vendorId == 0x6868 && productId == 0x8686 -> {
                if ("panda" in nameLower || "ultra pro" in nameLower) ExternalReaderModel.PANDA_GEN3_ULTRA
                else ExternalReaderModel.CHAMELEON_ULTRA
            }
            vendorId == 0x9AC4 || vendorId == 0x2D2D -> ExternalReaderModel.PANDA_GEN3_ULTRA
            vendorId == 0x16D0 && productId == 0x04B2 -> ExternalReaderModel.CHAMELEON_CLASSIC
            vendorId == 0x072F -> {
                if ("654" in nameLower) ExternalReaderModel.READER_654 else ExternalReaderModel.READER_122
            }
            interfaceClass == 0x0B -> ExternalReaderModel.READER_122 // USB CCID SmartCard (Class 0x0B)
            ("532" in nameLower && "pro" in nameLower) || "nfc pro" in nameLower || "nfcpro" in nameLower || "pm8" in nameLower ->
                ExternalReaderModel.READER_532_PRO
            ("panda" in nameLower || "gp3" in nameLower || "gp-3" in nameLower) && "ultra" in nameLower ->
                ExternalReaderModel.PANDA_GEN3_ULTRA
            "gp3" in nameLower || "gp-3" in nameLower || ("panda" in nameLower && ("v3" in nameLower || "3" in nameLower || "pro" in nameLower)) ->
                ExternalReaderModel.PANDA_GEN3_PRO
            "panda" in nameLower && ("youth" in nameLower || "lite" in nameLower) -> ExternalReaderModel.PANDA_YOUTH
            "panda" in nameLower || "gp2" in nameLower || "gp-2" in nameLower -> ExternalReaderModel.PANDA_GEN2
            "654" in nameLower -> ExternalReaderModel.READER_654
            else -> ExternalReaderModel.READER_532 // 默认通用 CH340/CP2102/FTDI/PL2303 串口先初判为 532，连接时自动执行阶段二协议帧主动握手细分！
        }
    }

    fun guessFromBluetoothName(btName: String?): ExternalReaderModel? {
        val n = btName?.trim()?.lowercase() ?: return null
        return when {
            "pixl" in n || "allmiibo" in n || "ollmiibo" in n || "amiibolink" in n || "amiiloop" in n || "omllbolink" in n || "wuzplay" in n ->
                ExternalReaderModel.PIXL_JS
            "chameleonultra" in n || "chameleonlite" in n || n.startsWith("cu-") -> ExternalReaderModel.CHAMELEON_ULTRA
            "chameleonmini" in n || "chameleontiny" in n || "gpmini" in n -> ExternalReaderModel.CHAMELEON_CLASSIC
            // 注意：必须优先匹配 PCR532 Pro / 532Pro / NFC PRO / PM8，防止被下方的 "pcr" + "pro" 误判为熊猫3代Pro！
            ("532" in n && "pro" in n) || "pcr532pro" in n || "nfc pro" in n || "nfcpro" in n || "xbcopy" in n || n == "pm8" ->
                ExternalReaderModel.READER_532_PRO
            "532" in n || "pn532" in n || "pcr532" in n -> ExternalReaderModel.READER_532
            // 完整兼容原厂与第三方「GP3 / GP3.0 / GP3Pro / GP3Lite / GP3Ultra」（即使蓝牙名不含 Panda/熊猫 字样也能精准识别！）
            ("gp3" in n || "gp-3" in n || "panda" in n || "pcr" in n || "熊猫" in n) && "ultra" in n ->
                ExternalReaderModel.PANDA_GEN3_ULTRA
            ("gp3" in n || "gp-3" in n) && "lite" in n ->
                ExternalReaderModel.CHAMELEON_ULTRA // 第三方 GP3 Lite 8卡槽变色龙固件（握手阶段还会按实际返回槽位数二次精修）
            "gp3" in n || "gp-3" in n || (("panda" in n || "pcr" in n || "熊猫" in n) && ("v3" in n || "3.0" in n || "pro" in n)) ->
                ExternalReaderModel.PANDA_GEN3_PRO
            ("panda" in n || "pcr" in n || "熊猫" in n) && ("youth" in n || "青春" in n) -> ExternalReaderModel.PANDA_YOUTH
            "panda" in n || "pcr" in n || "gp v2" in n || "gp2" in n || "gp-2" in n || "熊猫" in n -> ExternalReaderModel.PANDA_GEN2
            "654" in n || "pn654" in n -> ExternalReaderModel.READER_654
            "acr1" in n -> ExternalReaderModel.READER_122
            else -> null
        }
    }
}
