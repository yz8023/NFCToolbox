package cn.nfctoolbox.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class TagFamily(val displayNameZh: String) {
    MIFARE_CLASSIC_MINI("MIFARE Classic Mini (0.3K)"),
    MIFARE_CLASSIC_1K("MIFARE Classic 1K (M1 S50)"),
    MIFARE_CLASSIC_4K("MIFARE Classic 4K (M1 S70)"),
    MIFARE_PLUS("MIFARE Plus"),
    MIFARE_ULTRALIGHT("MIFARE Ultralight"),
    MIFARE_ULTRALIGHT_C("MIFARE Ultralight C"),
    MIFARE_ULTRALIGHT_EV1("MIFARE Ultralight EV1"),
    NTAG_210("NXP NTAG210"),
    NTAG_212("NXP NTAG212"),
    NTAG_213("NXP NTAG213"),
    NTAG_215("NXP NTAG215"),
    NTAG_216("NXP NTAG216"),
    NTAG_424_DNA("NXP NTAG424 DNA"),
    MIFARE_DESFIRE("MIFARE DESFire / EV1 / EV2 / EV3"),
    CHINA_TRANSIT_CPU("中国交通联合 / 城市一卡通 CPU 卡"),
    CHINA_BANK_UPAY("银联闪付 / PBOC 金融 IC 卡"),
    ISO_DEP_SMARTCARD("ISO-DEP (ISO14443-4) 智能 CPU 卡"),
    FELICA("Sony FeliCa (JIS X 6319-4)"),
    ISO15693_VICINITY("ISO/IEC 15693 邻近卡 (ICODE SLIX 等)"),
    ISO14443_B("ISO/IEC 14443-B 卡片"),
    NFC_BARCODE("NFC Barcode 标签"),
    UNKNOWN_NFCA("未知 ISO14443-A 标签"),
    UNKNOWN("未知 NFC 标签")
}

@Serializable
enum class SignatureVerifyStatus(val labelZh: String) {
    GENUINE_NXP("NXP 原厂正品签名验证通过"),
    INVALID_CLONE("签名校验未通过（国产兼容卡/克隆卡/CUID）"),
    SIGNATURE_PRESENT_UNVERIFIED("读取到签名但无匹配公钥曲线"),
    NOT_SUPPORTED("当前卡型不支持原厂 ECC 签名")
}

@Serializable
data class SectorAuthSummary(
    val sectorIndex: Int,
    val readable: Boolean,
    val writableDataBlocks: Boolean,
    val writableTrailer: Boolean,
    val matchedKeyA: String? = null,
    val matchedKeyB: String? = null,
    val protectedByCustomKey: Boolean = false,
    val accessDescriptionZh: String = ""
)

@Serializable
data class MemoryInfoSummary(
    val totalBytes: Int,
    val usableBytes: Int,
    val usedBytes: Int,
    val freeBytes: Int,
    val sectorCount: Int = 0,
    val blockOrPageCount: Int = 0,
    val bytesPerUnit: Int = 0
) {
    val usageDisplayZh: String get() = "$usedBytes / $usableBytes 字节（总物理容量 $totalBytes 字节，剩余 $freeBytes 字节）"
}

/** 交通卡 / 银联电子现金只读解析模型（参考 NFSee / farebot） */
@Serializable
data class TransitTransactionRecord(
    val seqNumber: Int,
    val amountCents: Int,
    val amountYuanText: String,
    val txTypeZh: String,
    val timestampFormatted: String,
    val terminalIdHex: String
)

@Serializable
data class TransitGateRecord(
    val recordIndex: Int,
    val gateStatusZh: String,
    val stationOrGateHex: String,
    val lineOrOperatorCodeHex: String,
    val timestampFormatted: String
)

@Serializable
data class TransitCardInfo(
    val cardBrandZh: String,
    val cityNameZh: String,
    val cityCodeHex: String = "",
    val issuerNameZh: String = "",
    val operatorNameZh: String = "",
    val aidHex: String = "",
    val idmHex: String = "",
    val pmmHex: String = "",
    val cardNumber: String,
    val balanceCents: Int,
    val balanceYuanFormatted: String,
    val issueDate: String = "",
    val expiryDate: String = "",
    val gateRecords: List<TransitGateRecord> = emptyList(),
    val recentTransactions: List<TransitTransactionRecord> = emptyList(),
    val highRiskWarningZh: String = "【高危安全警告】交通卡、储值卡与金融卡受硬件密钥与国家法规保护，本工具仅做 100% 纯只读解析，已底层拦截一切写卡修改操作！严禁使用任何外部设备强行篡改扇区或金额数据，否则将导致卡片永久锁死报废或触发风控追责，后果自负！"
)

/** A1 ~ A16 完整读取与技术参数汇总模型 */
@Serializable
data class TagInspectionReport(
    val timestampMs: Long,
    val uidHex: String,
    val uidColonHex: String,
    val uidByteLength: Int,
    val wiegandForward10D: String? = null,
    val wiegandReverse10D: String? = null,
    val manufacturerNameZh: String,
    val cardAlias: String? = null,
    val tagFamily: TagFamily,
    val cardModelDetailZh: String,
    val magicCardHintZh: String? = null,
    val technologies: List<String>,
    val protocols: List<String>,
    val atqaHex: String? = null,
    val sakHex: String? = null,
    val atsHex: String? = null,
    val dsfIdHex: String? = null,
    val respFlagsHex: String? = null,
    val systemCodeHex: String? = null,
    val originalitySignatureHex: String? = null,
    val signatureStatus: SignatureVerifyStatus = SignatureVerifyStatus.NOT_SUPPORTED,
    val ntagHardwareCounter: Int? = null,
    val dataFormatZh: String,
    val memoryInfo: MemoryInfoSummary,
    val isPasswordProtected: Boolean,
    val isReadable: Boolean,
    val isWritable: Boolean,
    val isReadOnlyLocked: Boolean,
    val isEmptyCard: Boolean,
    val isNdefFormatted: Boolean,
    val canMakeReadOnly: Boolean,
    val hardwareSupportsMifareClassic: Boolean = true,
    val readableRegionsZh: String,
    val writableRegionsZh: String,
    val sectorAuthSummaries: List<SectorAuthSummary> = emptyList(),
    val ndefRecords: List<NdefRecordModel> = emptyList(),
    val transitOrAppHintZh: String? = null,
    val transitCardInfo: TransitCardInfo? = null
)

/** B1 ~ B19 全量 NDEF 记录统一代数数据类型 */
@Serializable
sealed class NdefRecordModel {
    abstract val categoryTitleZh: String
    abstract val summaryZh: String

    @Serializable data class PlainText(val text: String, val languageCode: String = "zh-CN", val utf16: Boolean = false) : NdefRecordModel() {
        override val categoryTitleZh = "文本"
        override val summaryZh get() = "[$languageCode] $text"
    }
    @Serializable data class Url(val url: String) : NdefRecordModel() {
        override val categoryTitleZh = "网址 URL"
        override val summaryZh get() = url
    }
    @Serializable data class SearchEngine(val keyword: String, val engine: SearchEngineType = SearchEngineType.BAIDU) : NdefRecordModel() {
        override val categoryTitleZh = "搜索引擎"
        override val summaryZh get() = "${engine.labelZh}搜索：$keyword"
    }
    @Serializable data class VideoLink(val url: String, val platformHint: String = "视频") : NdefRecordModel() {
        override val categoryTitleZh = "视频链接"
        override val summaryZh get() = "[$platformHint] $url"
    }
    @Serializable data class AudioLink(val url: String, val titleHint: String = "音频") : NdefRecordModel() {
        override val categoryTitleZh = "音频链接"
        override val summaryZh get() = "[$titleHint] $url"
    }
    @Serializable data class AppLaunch(
        val packageName: String,
        val customSchemeUri: String? = null,
        val includeAar: Boolean = true,
        val fallbackDownloadUrl: String? = null,
        val appDisplayName: String = ""
    ) : NdefRecordModel() {
        override val categoryTitleZh = "打开应用程序"
        override val summaryZh get() = buildString {
            val label = if (appDisplayName.isNotBlank()) "$appDisplayName ($packageName)" else packageName
            append(customSchemeUri?.let { "应用 $label [$it]" } ?: "启动应用 $label")
            if (!fallbackDownloadUrl.isNullOrBlank()) {
                append(" · 未安装跳下载: $fallbackDownloadUrl")
            }
        }
    }
    @Serializable data class Email(val to: String, val subject: String = "", val body: String = "") : NdefRecordModel() {
        override val categoryTitleZh = "发送邮件"
        override val summaryZh get() = "收件人: $to 主题: $subject"
    }
    @Serializable data class ContactVCard(
        val fullName: String,
        val phone: String,
        val organization: String = "",
        val title: String = "",
        val email: String = "",
        val address: String = "",
        val website: String = "",
        val note: String = "",
        val isBusinessCard: Boolean = false
    ) : NdefRecordModel() {
        override val categoryTitleZh get() = if (isBusinessCard) "电子名片" else "联系人"
        override val summaryZh get() = "$fullName ($phone) $organization".trim()
    }
    @Serializable data class PhoneCall(val phoneNumber: String) : NdefRecordModel() {
        override val categoryTitleZh = "拨打电话"
        override val summaryZh get() = "tel:$phoneNumber"
    }
    @Serializable data class Sms(val phoneNumber: String, val message: String = "") : NdefRecordModel() {
        override val categoryTitleZh = "发送短信"
        override val summaryZh get() = "短信至 $phoneNumber: $message"
    }
    @Serializable data class GeoLocation(val latitude: Double, val longitude: Double, val label: String = "") : NdefRecordModel() {
        override val categoryTitleZh = "地理位置/坐标点"
        override val summaryZh get() = "($latitude, $longitude) $label".trim()
    }
    @Serializable data class CustomLocationUri(val uri: String, val remark: String = "") : NdefRecordModel() {
        override val categoryTitleZh = "自定义位置"
        override val summaryZh get() = "$remark $uri".trim()
    }
    @Serializable data class MapNavigation(
        val destinationName: String,
        val latitude: Double,
        val longitude: Double,
        val mapVendor: MapVendor = MapVendor.AMAP,
        val mode: String = "driving"
    ) : NdefRecordModel() {
        override val categoryTitleZh = "地图导航"
        override val summaryZh get() = "${mapVendor.labelZh}导航至 $destinationName ($latitude, $longitude)"
    }
    @Serializable data class EmergencyContact(
        val contactName: String,
        val emergencyPhone: String,
        val bloodType: String = "",
        val medicalNote: String = ""
    ) : NdefRecordModel() {
        override val categoryTitleZh = "紧急联系人"
        override val summaryZh get() = "紧急联系 $contactName ($emergencyPhone) $medicalNote".trim()
    }
    @Serializable data class BluetoothPairing(
        val macAddress: String,
        val deviceName: String = "",
        val isBle: Boolean = false,
        val deviceClassHex: String = "040424"
    ) : NdefRecordModel() {
        override val categoryTitleZh = "蓝牙配对连接"
        override val summaryZh get() = "蓝牙 ${if (isBle) "BLE" else "Classic"}: $deviceName ($macAddress)"
    }
    @Serializable data class WifiNetwork(
        val ssid: String,
        val password: String,
        val authType: WifiAuthType = WifiAuthType.WPA2_PSK,
        val encryptionType: WifiEncryptionType = WifiEncryptionType.AES,
        val isHidden: Boolean = false
    ) : NdefRecordModel() {
        override val categoryTitleZh = "WiFi 网络连接"
        override val summaryZh get() = "WiFi: $ssid (${authType.name})"
    }
    @Serializable data class SmartPoster(
        val uri: String,
        val title: String,
        val languageCode: String = "zh-CN",
        val action: SmartPosterAction = SmartPosterAction.DO_ACTION
    ) : NdefRecordModel() {
        override val categoryTitleZh = "智能海报 (Smart Poster)"
        override val summaryZh get() = "$title -> $uri"
    }
    @Serializable
    data class ExternalType(
        val domain: String,
        @SerialName("externalType") val type: String,
        val payloadHexOrUtf8: String,
        val isHex: Boolean = false
    ) : NdefRecordModel() {
        override val categoryTitleZh = "NFC 外部类型记录"
        override val summaryZh get() = "$domain:$type"
    }
    @Serializable data class MimeMedia(val mimeType: String, val payloadHexOrUtf8: String, val isHex: Boolean = false) : NdefRecordModel() {
        override val categoryTitleZh = "MIME 媒体记录"
        override val summaryZh get() = mimeType
    }
    @Serializable data object Empty : NdefRecordModel() {
        override val categoryTitleZh = "空记录"
        override val summaryZh = "TNF_EMPTY 空记录"
    }
}

@Serializable
enum class SearchEngineType(val labelZh: String, val urlTemplate: String) {
    BAIDU("百度", "https://www.baidu.com/s?wd={q}"),
    BING("必应", "https://cn.bing.com/search?q={q}"),
    GOOGLE("Google", "https://www.google.com/search?q={q}"),
    BILIBILI("哔哩哔哩", "https://search.bilibili.com/all?keyword={q}"),
    XIAOHONGSHU("小红书", "https://www.xiaohongshu.com/search_result?keyword={q}"),
    ZHIHU("知乎", "https://www.zhihu.com/search?type=content&q={q}")
}

@Serializable
enum class MapVendor(val labelZh: String) {
    AMAP("高德地图"),
    BAIDU_MAP("百度地图"),
    TENCENT_MAP("腾讯地图"),
    GOOGLE_MAPS("Google Maps")
}

@Serializable
enum class WifiAuthType(val wpsCode: Int) {
    OPEN(0x0001),
    WPA_PSK(0x0002),
    SHARED(0x0004),
    WPA2_PSK(0x0020),
    WPA_WPA2_MIXED(0x0022)
}

@Serializable
enum class WifiEncryptionType(val wpsCode: Int) {
    NONE(0x0001),
    WEP(0x0002),
    TKIP(0x0004),
    AES(0x0008),
    TKIP_AES_MIXED(0x000C)
}

@Serializable
enum class SmartPosterAction(val code: Byte) {
    DO_ACTION(0x00),
    SAVE_FOR_LATER(0x01),
    OPEN_FOR_EDITING(0x02)
}

/** M1 扇区 KeyA 命中状态（严守 0 内置密钥红线：仅描述是否命中用户已提供的密钥） */
@Serializable
enum class SectorKeyStatus { HIT, MISS, UNKNOWN }

/** M1 扇区块读取状态 */
@Serializable
enum class SectorBlockReadStatus { SUCCESS, PARTIAL, FAILED, UNREAD }

@Serializable
data class MifareSectorData(
    val sectorIndex: Int,
    val blocks: List<String?>,
    val keyAHex: String? = null,
    val keyBHex: String? = null,
    val keyAStatus: SectorKeyStatus = SectorKeyStatus.UNKNOWN,
    val keyBStatus: SectorKeyStatus = SectorKeyStatus.UNKNOWN,
    val blockReadStatus: SectorBlockReadStatus = SectorBlockReadStatus.UNREAD
)

@Serializable
data class MifareCardDump(
    val uidHex: String,
    val cardSizeBytes: Int,
    val sectors: List<MifareSectorData>,
    val createdAtMs: Long = System.currentTimeMillis(),
    val remark: String = ""
)

@Serializable
data class BlockDiffItem(
    val sectorIndex: Int,
    val blockIndexInSector: Int,
    val absoluteBlockIndex: Int,
    val leftHex: String?,
    val rightHex: String?,
    val diffRoleZh: String
)

/** 魔术门禁白卡代系识别枚举 */
@Serializable
enum class MagicCardGeneration(val labelZh: String) {
    GEN1A_UID_BACKDOOR("一代 UID 魔术卡 (支持 0x40/0x43 后门指令)"),
    GEN2_CUID_DIRECT("二代 CUID / UFUID 魔术卡 (支持普通认证直写 0 扇区 0 块)"),
    GEN3_APDU_MAGIC("三代 Gen3 APDU 改号卡 (支持 90F0CCCC10 指令)"),
    GEN4_ULTIMATE_GTU("四代 Gen4 Ultimate Magic Card / GTU 全能魔术卡 (支持 0xCF 协议)"),
    STANDARD_LOCKED_M1("标准锁死 M1 原厂/FUID 已封卡 (0 块只读不可改)")
}

/** 门禁滚动码 / 防刷死风险评估报告 */
@Serializable
enum class RollingRiskLevel(val labelZh: String) {
    SAFE_STATIC_UID("低风险：纯 UID 空白扇区门禁卡（未见动态加密扇区）"),
    MEDIUM_STATIC_ENCRYPTED("中风险：静态数据扇区卡（含非零业务数据，但未见明显动态滚动特征）"),
    HIGH_DYNAMIC_SUSPECTED("高风险预警：检测到疑似值块/时间戳/刷卡计数器（可能含滚动码或储值，复制后慎刷原系统！）"),
    CONFIRMED_ROLLING_CODE("极高危确诊：实测刷卡前后扇区数据发生动态滚动变化，复制子卡刷门禁极易导致母卡失效！")
}

@Serializable
data class RollingCodeAuditReport(
    val riskLevel: RollingRiskLevel,
    val findingsZh: List<String>,
    val changedBlocksAfterSwipe: List<BlockDiffItem> = emptyList(),
    val adviceZh: String
)

/** 密钥字典跑卡实时进度模型 */
@Serializable
data class KeyScanProgress(
    val running: Boolean = false,
    val currentSector: Int = 0,
    val totalSectors: Int = 0,
    val triedKeyCount: Int = 0,
    val totalKeyCount: Int = 0,
    val matchedSectorsCount: Int = 0,
    val messageZh: String = "空闲"
)

/** Mifare Classic 扇区认证模式：撞密钥模式（词库批量碰撞） vs 自定义密钥模式（已知特定密钥直验） */
@Serializable
enum class MifareKeyAuthMode(val labelZh: String, val descriptionZh: String) {
    KEY_COLLISION_DICT(
        labelZh = "撞密钥模式 (词库批量)",
        descriptionZh = "使用已导入的密钥本批量碰撞各扇区 A/B 密钥（内置 MRU 命中优先缓存与射频冷却保护）"
    ),
    CUSTOM_KNOWN_KEY(
        labelZh = "自定义密钥模式 (已知密钥)",
        descriptionZh = "直接输入已知的全局 Key A / Key B 或逐扇区指定规则，跳过词库盲撞实现毫秒级极速读写"
    )
}

/** 自定义已知密钥配置：支持全局默认 Key A / Key B 及逐扇区覆盖规则（如 0:A=...,B=... 或 1-3:A=...） */
@Serializable
data class CustomMifareKeyConfig(
    val defaultKeyAHex: String = "",
    val defaultKeyBHex: String = "",
    val perSectorRulesText: String = "",
    val fallbackToVaultOnMiss: Boolean = false
)

@Serializable
enum class XiaomiDeviceType(val code: Byte, val labelZh: String) {
    TV(0x01, "小米电视 / 投影仪"),
    PAD(0x02, "小米平板"),
    PC(0x03, "小米笔记本 / 电脑"),
    CAR(0x04, "小米汽车 (澎湃智驾)"),
    SPEAKER(0x05, "小爱音箱 / 音频接力")
}

@Serializable
enum class XiaomiFormatMode(val labelZh: String) {
    MI_CONNECT_TLV_AND_AAR("小米妙享标准 TLV + 服务唤醒 (推荐)"),
    MILINK_URI_SCHEME("小米投屏 URI Scheme 兼容格式"),
    BLUETOOTH_OOB_WITH_MI_AAR("蓝牙快速配对 OOB + 小米服务唤醒")
}

@Serializable
data class XiaomiTapConfig(
    val deviceName: String,
    val deviceType: XiaomiDeviceType,
    val bluetoothMac: String,
    val wifiMac: String? = null,
    val actionCode: Int = 1,
    val formatMode: XiaomiFormatMode = XiaomiFormatMode.MI_CONNECT_TLV_AND_AAR
)

@Serializable
data class SchemeRule(
    val ruleId: String,
    val platformName: String,
    val category: String,
    val packageName: String,
    val regexPattern: String,
    val schemeTemplate: String,
    val fallbackWebTemplate: String = "",
    val sampleInput: String = "",
    val expectedScheme: String = "",
    val supportsVinylAutoplay: Boolean = false
)

@Serializable
data class ParsedSchemeResult(
    val matchedRule: SchemeRule,
    val extractedId: String,
    val generatedSchemeUri: String,
    val fallbackWebUrl: String,
    val extractedTitleHint: String = ""
)
