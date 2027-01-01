package cn.nfctoolbox.data

import cn.nfctoolbox.domain.AlipayTouchAndRingEngine
import cn.nfctoolbox.external.LfIdCardScanResult
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.TagFamily
import cn.nfctoolbox.model.TagInspectionReport
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class HistoryExportFormat { JSON, CSV, PLAIN_TEXT }

/** 标准化分类规则规范条目（供 UI 展示分类标准依据说明与审计） */
@Serializable
data class CardClassificationRuleSpec(
    val ruleId: String,
    val priorityLayer: String,
    val targetCategoryCode: String,
    val standardReference: String,
    val matchConditionZh: String
)

/** 单次读卡的标准化自动分类判定证据结果 */
@Serializable
data class CardClassificationEvidence(
    val categoryCode: String,
    val categoryNameZh: String,
    val priorityLayer: String,
    val ruleId: String,
    val standardReference: String,
    val matchedBasisZh: String,
    val confidence: Double
)

/**
 * 标准化六层确定性卡品智能分类引擎 (`CardProductClassifier`)：
 * 严格遵循国际/国内非接协议标准，按 L1（金融/交通最高安全级）-> L2（超级生态特征）-> L3（NFC Forum 标准 NDEF）
 * -> L4（密码学/特殊硬件页结构）-> L5（125~500kHz 低频 ID 调制协议）-> L6（ISO14443-3A M1 扇区/密钥拓扑）逐层判定！
 */
object CardProductClassifier {

    val BUILT_IN_CATEGORIES = listOf(
        CardCategoryEntity("ACCESS_DOOR", "小区/公司高频 IC 门禁卡", "door_front", 10, true),
        CardCategoryEntity("LF_ID_ACCESS", "低频/偏频 ID 门禁卡 (125~500kHz)", "contactless", 15, true),
        CardCategoryEntity("ELEVATOR_CARD", "电梯梯控 / 加密扇区储值卡", "elevator", 20, true),
        CardCategoryEntity("TRANSIT_CITY", "城市交通卡 (地铁/公交/八达通)", "directions_subway", 30, true),
        CardCategoryEntity("FINANCE_BANK", "银行卡 / EMV·银联闪付金融卡", "credit_card", 40, true),
        CardCategoryEntity("ALIPAY_TOUCH", "支付宝小蓝环 / 碰一下收钱贴", "payments", 50, true),
        CardCategoryEntity("MUSIC_VINYL", "音乐唱片墙 / 歌单贴", "album", 60, true),
        CardCategoryEntity("GAME_AND_APP", "游戏直达 / 快捷应用贴", "sports_esports", 70, true),
        CardCategoryEntity("XIAOMI_ECOSYSTEM", "小米/华为碰一碰生态贴", "smartphone", 80, true),
        CardCategoryEntity("SMART_HOME_TASK", "智能家居 / 自动化指令贴", "home_iot_device", 90, true),
        CardCategoryEntity("SOCIAL_WIFI_VCARD", "访客 Wi-Fi / 电子名片 / 挪车贴", "wifi", 100, true),
        CardCategoryEntity("AMIIBO_ENCRYPTED_OTHER", "潮玩手办 / 加密胶囊与其它", "shield_lock", 110, true)
    )

    /** 公开可查的 6 层标准化分类准则表 */
    val STANDARD_RULEBOOK: List<CardClassificationRuleSpec> = listOf(
        CardClassificationRuleSpec("STD-L1-EMV-BANK", "L1-金融应用层", "FINANCE_BANK", "ISO/IEC 7816-4 · EMVCo Contactless · JR/T 0025 (PBOC)", "2PAY.SYS.DDF01 (PPSE) 响应含银联 A000000333 / Visa A000000003 / Mastercard A000000004 等金融 AID 或 BER-TLV 卡号标签"),
        CardClassificationRuleSpec("STD-L1-TRANSIT-CPU", "L1-交通应用层", "TRANSIT_CITY", "JT/T 978 (全国交通一卡通 T-Union) · CJ/T 166 · JIS X 6319-4 (FeliCa)", "命中 A000000632010105 (T-Union) / 深圳通 / 岭南通 / 北京一卡通 DF01/EF15 或 Sony FeliCa 八达通/Suica 系统码"),
        CardClassificationRuleSpec("STD-L2-ALIPAY-RING", "L2-生态特征层", "ALIPAY_TOUCH", "Alipay Touch NDEF Spec (ulink + AAR)", "NDEF 含 render.alipay.com/p/s/ulink、alipays://platformapi 或 qr.alipay.com 收款码载荷 + com.eg.android.AlipayGphone"),
        CardClassificationRuleSpec("STD-L2-XIAOMI-ONEHOP", "L2-生态特征层", "XIAOMI_ECOSYSTEM", "Xiaomi MiConnect TLV / HarmonyOS OneHop", "NDEF 含 xiaomi.com:miconnect、application/vnd.xiaomi.*、com.xiaomi.mi_connect_service 或华为 OneHop 协同载荷"),
        CardClassificationRuleSpec("STD-L3-NDEF-MUSIC", "L3-NDEF标准类型层", "MUSIC_VINYL", "NFC Forum URI/AAR RTD", "AudioLink 音频链接或 orpheus:// (网易云)、qqmusic://、汽水/酷狗/Apple Music/Spotify 音乐包名与 Scheme"),
        CardClassificationRuleSpec("STD-L3-NDEF-AUTOMATION", "L3-NDEF标准类型层", "SMART_HOME_TASK", "NFC Forum URI RTD / HomeAssistant Webhook", "URI 匹配 nfctoolbox://task/{id} 条件工作流、mihome:// 或局域网智能家居 Webhook 指令"),
        CardClassificationRuleSpec("STD-L3-NDEF-SOCIAL-WIFI", "L3-NDEF标准类型层", "SOCIAL_WIFI_VCARD", "Wi-Fi Alliance WSC (application/vnd.wfa.wsc) · RFC 6350 vCard · Bluetooth OOB", "标准二进制 WPS Wi-Fi 配网、text/vcard 电子名片、蓝牙 OOB 配对、tel:/sms: 挪车电话短信或纯文本/通用网页"),
        CardClassificationRuleSpec("STD-L3-NDEF-APP-GAME", "L3-NDEF标准类型层", "GAME_AND_APP", "NFC Forum android.com:pkg (AAR) & Custom Scheme", "Android Application Record 启动包名（如王者荣耀/原神/B站/小红书等非音乐支付应用）或自定义深链"),
        CardClassificationRuleSpec("STD-L4-CRYPTO-FIGURINE", "L4-硬件密码结构层", "AMIIBO_ENCRYPTED_OTHER", "NTAG215 540B Memory Map · NXP AN12196 NTAG424 DNA · AES-256-GCM", "NDEF External nfctoolbox.cn:encnote 加密胶囊、NTAG424 DNA SUN 动态签名标签或 NTAG215 锁定位潮玩手办结构"),
        CardClassificationRuleSpec("STD-L5-LF-ID", "L5-低频射频调制层", "LF_ID_ACCESS", "EM4100/4102 (64-bit Manchester) · HID Prox FSK · Viking · T5577", "外接读卡器在 125kHz / 250kHz / 375kHz / 500kHz 低频线圈解调出的固定或可写 ID 卡号"),
        CardClassificationRuleSpec("STD-L6-M1-ENCRYPTED", "L6-ISO14443A扇区层", "ELEVATOR_CARD", "ISO/IEC 14443-3A (SAK 0x08/0x18/0x28) · NXP Crypto1 Sector Trailer", "MIFARE Classic 1K/4K/Mini 存在非公开默认密钥保护的加密业务扇区（常见于梯控、楼层权限、园区储值水卡）"),
        CardClassificationRuleSpec("STD-L6-HF-UID-ACCESS", "L6-ISO14443A物理层", "ACCESS_DOOR", "ISO/IEC 14443-3A UID/ATQA/SAK · ISO/IEC 15693", "全默认公开密钥扇区的纯卡号型 M1/UID/CUID 白卡，或无 NDEF 载荷的 NTAG/Ultralight/ICODE 纯 UID 门禁卡")
    )

    fun categoryNameOf(code: String): String =
        BUILT_IN_CATEGORIES.firstOrNull { it.categoryCode == code }?.displayNameZh ?: code

    /** 返回完整标准化分类判定证据（包含命中的标准层级、规则编号、国际/国内标准号与具体特征） */
    fun classifyInspectedReportDetailed(report: TagInspectionReport): CardClassificationEvidence {
        // L1-A: 金融银行卡（含国内银联闪付 PBOC 与国际 Visa/Mastercard/JCB/Amex EMV）
        val appHint = report.transitOrAppHintZh.orEmpty()
        val isEmvOrPbocHint = appHint.contains("Visa", true) || appHint.contains("Mastercard", true) ||
            appHint.contains("银联", true) || appHint.contains("金融", true) || appHint.contains("EMV", true) || appHint.contains("PBOC", true)
        if (report.tagFamily == TagFamily.CHINA_BANK_UPAY || isEmvOrPbocHint) {
            val scheme = appHint.ifBlank { "银联闪付 / EMV 非接金融卡" }
            return evidence("FINANCE_BANK", "L1-金融应用层", "STD-L1-EMV-BANK", "ISO/IEC 7816-4 · EMVCo / JR/T 0025", "检测到非接金融应用 ($scheme)", 0.99)
        }
        // L1-B: 城市交通卡（含全国交通一卡通 T-Union、地方通卡 CPU 及 Sony FeliCa 八达通/Suica）
        if (report.transitCardInfo != null || report.tagFamily == TagFamily.CHINA_TRANSIT_CPU || report.tagFamily == TagFamily.FELICA) {
            val brand = report.transitCardInfo?.cardBrandZh ?: if (report.tagFamily == TagFamily.FELICA) "Sony FeliCa (八达通/Suica)" else "城市交通 CPU 卡"
            return evidence("TRANSIT_CITY", "L1-交通应用层", "STD-L1-TRANSIT-CPU", "JT/T 978 · CJ/T 166 · JIS X 6319-4", "检测到交通电子钱包结构 ($brand)", 0.99)
        }
        // L2 & L3 & L4(NDEF): 若含有有效 NDEF 记录，按生态特征 -> 标准 RTD/MIME 细分
        if (report.ndefRecords.isNotEmpty()) {
            return classifyNdefRecordsDetailed(report.ndefRecords)
        }
        // L4-硬件特征: NTAG424 DNA 高安全防伪卡 或 NTAG215 受密码/锁定位保护的潮玩手办卡
        if (report.tagFamily == TagFamily.NTAG_424_DNA || (report.tagFamily == TagFamily.NTAG_215 && report.isPasswordProtected == true)) {
            return evidence("AMIIBO_ENCRYPTED_OTHER", "L4-硬件密码结构层", "STD-L4-CRYPTO-FIGURINE", "NTAG215 540B / NXP AN12196 NTAG424", "检测到受保护 NTAG215 / NTAG424 DNA 硬件结构", 0.90)
        }
        // L6: MIFARE Classic 扇区加密拓扑 vs 纯 UID 高频门禁卡
        return when (report.tagFamily) {
            TagFamily.MIFARE_CLASSIC_MINI, TagFamily.MIFARE_CLASSIC_1K, TagFamily.MIFARE_CLASSIC_4K -> {
                val encCount = report.sectorAuthSummaries.count { it.protectedByCustomKey }
                if (encCount > 0) {
                    evidence("ELEVATOR_CARD", "L6-ISO14443A扇区层", "STD-L6-M1-ENCRYPTED", "ISO/IEC 14443-3A · NXP Crypto1", "检测到 $encCount 个私有密钥加密扇区 (SAK=${report.sakHex ?: "08"})", 0.92)
                } else {
                    evidence("ACCESS_DOOR", "L6-ISO14443A物理层", "STD-L6-HF-UID-ACCESS", "ISO/IEC 14443-3A UID/ATQA/SAK", "M1 扇区均为公开默认密钥且无 NDEF，判定为高频 IC 门禁/考勤卡", 0.90)
                }
            }
            else -> evidence("ACCESS_DOOR", "L6-ISO14443A物理层", "STD-L6-HF-UID-ACCESS", "ISO/IEC 14443 / ISO/IEC 15693", "无上层金融/交通/NDEF 应用载荷 (${report.cardModelDetailZh})，归为高频门禁/身份标签", 0.85)
        }
    }

    /** 对外接设备读取的 125kHz ~ 500kHz 低频/偏频 ID 卡生成标准化分类证据 */
    fun classifyLfIdCardDetailed(lf: LfIdCardScanResult): CardClassificationEvidence =
        evidence(
            categoryCode = "LF_ID_ACCESS",
            layer = "L5-低频射频调制层",
            ruleId = "STD-L5-LF-ID",
            std = "EM4100/4102 · HID Prox · T5577 (${lf.frequencyKhz}kHz)",
            basis = "外接设备低频线圈解调成功：${lf.format.labelZh} (ID=${lf.idHex})",
            confidence = 0.98
        )

    fun classifyNdefRecordsDetailed(records: List<NdefRecordModel>): CardClassificationEvidence {
        if (records.isEmpty()) {
            return evidence("AMIIBO_ENCRYPTED_OTHER", "L4-硬件密码结构层", "STD-L4-CRYPTO-FIGURINE", "NFC Forum Empty NDEF", "空 NDEF 记录集", 0.70)
        }
        val first = records.first()
        if (first is NdefRecordModel.WifiNetwork) {
            return evidence("SOCIAL_WIFI_VCARD", "L3-NDEF标准类型层", "STD-L3-NDEF-SOCIAL-WIFI", "Wi-Fi Alliance WSC (application/vnd.wfa.wsc)", "命中标准二进制 Wi-Fi 一碰连配网凭证 (SSID=${first.ssid})", 0.99)
        }
        if (first is NdefRecordModel.ContactVCard) {
            return evidence("SOCIAL_WIFI_VCARD", "L3-NDEF标准类型层", "STD-L3-NDEF-SOCIAL-WIFI", "RFC 6350 vCard 3.0 (text/vcard)", "命中标准电子名片记录 (${first.fullName})", 0.99)
        }
        if (first is NdefRecordModel.BluetoothPairing) {
            return evidence("SOCIAL_WIFI_VCARD", "L3-NDEF标准类型层", "STD-L3-NDEF-SOCIAL-WIFI", "NFC Forum Bluetooth Secure Simple Pairing OOB", "命中蓝牙一碰快速配对记录 (${first.macAddress})", 0.99)
        }
        if (AlipayTouchAndRingEngine.inspectExistingAlipayRing(records) != null) {
            return evidence("ALIPAY_TOUCH", "L2-生态特征层", "STD-L2-ALIPAY-RING", "Alipay Touch ulink + AAR Spec", "命中支付宝碰一下收款/小蓝环双记录特征", 0.99)
        }
        if (records.any {
                val mime = (it as? NdefRecordModel.MimeMedia)?.mimeType.orEmpty()
                val ext = (it as? NdefRecordModel.ExternalType)?.type.orEmpty()
                val pkg = (it as? NdefRecordModel.AppLaunch)?.packageName.orEmpty()
                mime.contains("xiaomi", true) || mime.contains("onehop", true) ||
                    ext.contains("xiaomi", true) || ext.contains("huawei", true) ||
                    pkg in setOf("com.miui.tsmclient", "com.xiaomi.smarthome", "com.xiaomi.mi_connect_service", "com.huawei.pcassistant")
            }) {
            return evidence("XIAOMI_ECOSYSTEM", "L2-生态特征层", "STD-L2-XIAOMI-ONEHOP", "Xiaomi MiConnect / HarmonyOS OneHop", "命中小米妙享碰一碰或华为一碰连专属协议记录", 0.98)
        }

        return when (first) {
            is NdefRecordModel.WifiNetwork ->
                evidence("SOCIAL_WIFI_VCARD", "L3-NDEF标准类型层", "STD-L3-NDEF-SOCIAL-WIFI", "Wi-Fi Alliance WSC (application/vnd.wfa.wsc)", "命中标准二进制 Wi-Fi 一碰连配网凭证 (SSID=${first.ssid})", 0.99)
            is NdefRecordModel.ContactVCard ->
                evidence("SOCIAL_WIFI_VCARD", "L3-NDEF标准类型层", "STD-L3-NDEF-SOCIAL-WIFI", "RFC 6350 vCard 3.0 (text/vcard)", "命中标准电子名片记录 (${first.fullName})", 0.99)
            is NdefRecordModel.BluetoothPairing ->
                evidence("SOCIAL_WIFI_VCARD", "L3-NDEF标准类型层", "STD-L3-NDEF-SOCIAL-WIFI", "NFC Forum Bluetooth Secure Simple Pairing OOB", "命中蓝牙一碰快速配对记录 (${first.macAddress})", 0.99)
            is NdefRecordModel.PhoneCall, is NdefRecordModel.Sms, is NdefRecordModel.EmergencyContact ->
                evidence("SOCIAL_WIFI_VCARD", "L3-NDEF标准类型层", "STD-L3-NDEF-SOCIAL-WIFI", "NFC Forum URI RTD (tel: / sms:)", "命中电话/短信一碰触发（挪车贴/应急联系贴）", 0.96)
            is NdefRecordModel.AudioLink ->
                evidence("MUSIC_VINYL", "L3-NDEF标准类型层", "STD-L3-NDEF-MUSIC", "NFC Forum URI RTD (Audio)", "命中在线音乐/音频播放链接", 0.96)
            is NdefRecordModel.AppLaunch -> {
                val pkg = first.packageName.lowercase()
                val uri = first.customSchemeUri.orEmpty().lowercase()
                when {
                    pkg.contains("music") || pkg.contains("spotify") || pkg.contains("kugou") || pkg.contains("kuwo") || pkg.contains("luna") ||
                        uri.startsWith("orpheus:") || uri.startsWith("qqmusic:") || uri.startsWith("snssdk2613:") ->
                        evidence("MUSIC_VINYL", "L3-NDEF标准类型层", "STD-L3-NDEF-MUSIC", "NFC Forum AAR + Music DeepLink", "命中主流音乐平台唱片墙唤醒协议 ($pkg)", 0.98)
                    pkg.contains("alipay") || uri.startsWith("alipay") ->
                        evidence("ALIPAY_TOUCH", "L2-生态特征层", "STD-L2-ALIPAY-RING", "Alipay Scheme + AAR", "命中支付宝应用唤醒与协议", 0.97)
                    else ->
                        evidence("GAME_AND_APP", "L3-NDEF标准类型层", "STD-L3-NDEF-APP-GAME", "NFC Forum android.com:pkg (AAR)", "命中 Android 应用/游戏直达唤醒记录 ($pkg)", 0.95)
                }
            }
            is NdefRecordModel.CustomLocationUri -> {
                val u = first.uri.lowercase()
                when {
                    u.startsWith("nfctoolbox://task/") || u.contains("mihome") || u.contains("homeassistant") || u.contains("webhook") ->
                        evidence("SMART_HOME_TASK", "L3-NDEF标准类型层", "STD-L3-NDEF-AUTOMATION", "NFC Forum URI RTD (Automation/Webhook)", "命中自动化任务工作流或智能家居联动 URI", 0.97)
                    u.startsWith("orpheus:") || u.startsWith("qqmusic:") || u.contains("music.163.com") || u.contains("y.qq.com") ->
                        evidence("MUSIC_VINYL", "L3-NDEF标准类型层", "STD-L3-NDEF-MUSIC", "NFC Forum URI RTD (Music)", "命中音乐歌单/单曲深链", 0.96)
                    else ->
                        evidence("GAME_AND_APP", "L3-NDEF标准类型层", "STD-L3-NDEF-APP-GAME", "NFC Forum URI RTD (Custom Scheme)", "命中自定义应用 URI Scheme (${first.uri.take(36)})", 0.90)
                }
            }
            is NdefRecordModel.ExternalType -> {
                if (first.type.contains("secret", true) || first.type.contains("enc", true)) {
                    evidence("AMIIBO_ENCRYPTED_OTHER", "L4-硬件密码结构层", "STD-L4-CRYPTO-FIGURINE", "NFC Forum External Type + AES-256-GCM", "命中本地口令加密私密胶囊 (${first.type})", 0.99)
                } else {
                    evidence("GAME_AND_APP", "L3-NDEF标准类型层", "STD-L3-NDEF-APP-GAME", "NFC Forum External RTD", "命中外部扩展应用类型 (${first.type})", 0.88)
                }
            }
            is NdefRecordModel.MimeMedia -> {
                if (first.mimeType.contains("encrypted", true)) {
                    evidence("AMIIBO_ENCRYPTED_OTHER", "L4-硬件密码结构层", "STD-L4-CRYPTO-FIGURINE", "RFC 2046 Encrypted MIME", "命中加密二进制载荷 (${first.mimeType})", 0.95)
                } else {
                    evidence("SOCIAL_WIFI_VCARD", "L3-NDEF标准类型层", "STD-L3-NDEF-SOCIAL-WIFI", "RFC 2046 Media-Type NDEF", "命中通用 MIME 媒体分享记录 (${first.mimeType})", 0.85)
                }
            }
            else -> evidence("SOCIAL_WIFI_VCARD", "L3-NDEF标准类型层", "STD-L3-NDEF-SOCIAL-WIFI", "NFC Forum Text/URI/SmartPoster RTD", "命中标准文本/网页/导航信息分享标签", 0.88)
        }
    }

    fun classifyInspectedReport(report: TagInspectionReport): String =
        classifyInspectedReportDetailed(report).categoryCode

    fun classifyNdefRecords(records: List<NdefRecordModel>): String =
        classifyNdefRecordsDetailed(records).categoryCode

    /**
     * 提取卡片最直观的「功能/内容语义主标题」与「次级内容摘要」：
     * 让用户在读卡页与卡包页一眼看出「这张卡具体是干什么用的」（如 `Wi-Fi 一碰连 · Home_5G`、`支付宝碰一碰 · fkx...`），
     * 而将底层芯片型号（如 `NXP NTAG215`）退居次要辅助信息。
     */
    fun deriveSemanticPrimaryTitle(report: TagInspectionReport): String {
        val alias = report.cardAlias?.trim().orEmpty()
        if (alias.isNotBlank()) return alias
        report.transitCardInfo?.let { tc ->
            return "${tc.cardBrandZh} (${tc.cityNameZh})".replace(" ()", "")
        }
        if (report.ndefRecords.isNotEmpty()) {
            return deriveSemanticTitleFromNdef(report.ndefRecords)
        }
        val appHint = report.transitOrAppHintZh?.trim().orEmpty()
        if (appHint.isNotBlank()) return appHint
        val catEv = classifyInspectedReportDetailed(report)
        return when (catEv.categoryCode) {
            "ELEVATOR_CARD" -> "加密扇区门禁/梯控卡 (${report.uidHex.takeLast(4)})"
            "ACCESS_DOOR" -> if (report.isEmptyCard) "空白/纯卡号门禁卡 (${report.uidHex.takeLast(4)})" else "高频 IC 门禁卡 (${report.uidHex.takeLast(4)})"
            else -> catEv.categoryNameZh
        }
    }

    fun deriveSemanticTitleFromNdef(records: List<NdefRecordModel>): String {
        if (records.isEmpty()) return "空白 NDEF 标签"
        val first = records.first()
        if (first is NdefRecordModel.WifiNetwork) {
            return "Wi-Fi 一碰连 · ${first.ssid.ifBlank { "隐藏网络" }}"
        }
        if (first is NdefRecordModel.ContactVCard) {
            return "电子名片 · ${first.fullName.ifBlank { first.phone }}"
        }
        if (first is NdefRecordModel.BluetoothPairing) {
            return "蓝牙配对 · ${first.deviceName.ifBlank { first.macAddress }}"
        }
        AlipayTouchAndRingEngine.inspectExistingAlipayRing(records)?.let { ali ->
            val tokenSuffix = ali.extractedCodeToken.take(10).let { if (it.isNotBlank()) " · $it" else "" }
            return "支付宝碰一碰收款$tokenSuffix"
        }
        return when (first) {
            is NdefRecordModel.PlainText -> "文本贴 · ${first.text.lineSequence().firstOrNull().orEmpty().take(18)}"
            is NdefRecordModel.Url -> {
                val host = runCatching { java.net.URI(first.url).host }.getOrNull().orEmpty().removePrefix("www.")
                "网页直达 · ${host.ifBlank { first.url.take(22) }}"
            }
            is NdefRecordModel.SmartPoster -> "智能海报 · ${first.title.ifBlank { first.uri.take(18) }}"
            is NdefRecordModel.PhoneCall -> "一碰拨号 · ${first.phoneNumber}"
            is NdefRecordModel.Sms -> "一碰短信 · ${first.phoneNumber}"
            is NdefRecordModel.Email -> "一碰邮件 · ${first.to}"
            is NdefRecordModel.GeoLocation -> "位置坐标 · ${first.label.ifBlank { "${first.latitude},${first.longitude}" }}"
            is NdefRecordModel.MapNavigation -> "${first.mapVendor.labelZh}导航 · ${first.destinationName}"
            is NdefRecordModel.EmergencyContact -> "紧急联系卡 · ${first.contactName}"
            is NdefRecordModel.SearchEngine -> "${first.engine.labelZh}搜索 · ${first.keyword}"
            is NdefRecordModel.VideoLink -> "${first.platformHint}视频 · ${first.url.take(20)}"
            is NdefRecordModel.AudioLink -> "音乐播放 · ${first.titleHint}"
            is NdefRecordModel.AppLaunch -> {
                val pkg = first.packageName
                val friendlyApp = when {
                    pkg.contains("cloudmusic", true) -> "网易云音乐唱片贴"
                    pkg.contains("qqmusic", true) -> "QQ音乐唱片贴"
                    pkg.contains("luna", true) -> "汽水音乐唱片贴"
                    pkg.contains("sgame", true) -> "启动王者荣耀"
                    pkg.contains("yuanshen", true) || pkg.contains("genshin", true) -> "启动原神"
                    pkg.contains("bilibili", true) -> "启动哔哩哔哩"
                    pkg.contains("xingin", true) -> "启动小红书"
                    pkg.contains("mm", true) && pkg.contains("tencent", true) -> "启动微信"
                    pkg.contains("AlipayGphone", true) -> "启动支付宝"
                    else -> "应用直达 · ${pkg.substringAfterLast('.')}"
                }
                friendlyApp
            }
            is NdefRecordModel.CustomLocationUri -> {
                val u = first.uri
                when {
                    u.startsWith("nfctoolbox://task/", true) -> "自动化场景 · ${u.substringAfterLast('/')}"
                    first.remark.isNotBlank() -> first.remark
                    else -> "快捷指令 · ${u.substringBefore("://")}://"
                }
            }
            is NdefRecordModel.ExternalType -> {
                if (first.domain.equals("nfctoolbox.cn", true) && first.type.equals("encnote", true)) {
                    val hint = cn.nfctoolbox.cardops.EncryptedNdefNoteCodec.extractPublicHint(first).orEmpty()
                    if (hint.isNotBlank()) "AES-256 私密胶囊 · $hint" else "AES-256 私密胶囊"
                } else if (first.type.contains("xiaomi", true) || first.domain.contains("xiaomi", true)) {
                    "小米妙享碰一碰贴"
                } else {
                    "扩展协议标签 · ${first.type}"
                }
            }
            is NdefRecordModel.MimeMedia -> {
                if (first.mimeType.contains("xiaomi", true)) "小米碰一碰生态贴"
                else "媒体数据贴 · ${first.mimeType}"
            }
            is NdefRecordModel.Empty -> "空白 NDEF 标签"
            else -> first.categoryTitleZh
        }
    }

    fun deriveSemanticSubtitle(report: TagInspectionReport): String {
        val chipBrief = "${report.cardModelDetailZh} · ${report.memoryInfo.usedBytes}/${report.memoryInfo.usableBytes}B"
        report.transitCardInfo?.let { tc ->
            return "卡号 ${tc.cardNumber} · 余额 ${tc.balanceYuanFormatted} · ${report.cardModelDetailZh}"
        }
        if (report.ndefRecords.isNotEmpty()) {
            val first = report.ndefRecords.first()
            val contentSummary = when (first) {
                is NdefRecordModel.WifiNetwork ->
                    "热点 ${first.ssid} (${if (first.password.isBlank()) "开放免密" else first.authType.name})"
                is NdefRecordModel.PlainText -> first.text.take(36)
                else -> first.summaryZh.take(40)
            }
            return "$contentSummary · $chipBrief"
        }
        return "${report.cardModelDetailZh} (${report.manufacturerNameZh}) · SAK=${report.sakHex ?: "--"}"
    }

    private fun evidence(
        categoryCode: String,
        layer: String,
        ruleId: String,
        std: String,
        basis: String,
        confidence: Double
    ) = CardClassificationEvidence(
        categoryCode = categoryCode,
        categoryNameZh = categoryNameOf(categoryCode),
        priorityLayer = layer,
        ruleId = ruleId,
        standardReference = std,
        matchedBasisZh = basis,
        confidence = confidence
    )
}

@Serializable
data class ExportedHistoryItem(
    val id: Long,
    val timeFormatted: String,
    val uidHex: String,
    val cardTypeZh: String,
    val categoryCode: String,
    val remark: String,
    val report: TagInspectionReport?
)

/**
 * A17 读取历史记忆 + A18 备注编辑 + A19 详情全字段手动修正 + A20 JSON/CSV/文本导出 + B30 写入历史 + 卡品分类归档
 */
object HistoryFormatter {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val timeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

    fun exportReadHistory(items: List<ReadHistoryEntity>, format: HistoryExportFormat): String = when (format) {
        HistoryExportFormat.JSON -> {
            val mapped = items.map { e ->
                val parsed = runCatching { json.decodeFromString<TagInspectionReport>(e.fullReportJson) }.getOrNull()
                ExportedHistoryItem(e.id, timeFmt.format(Instant.ofEpochMilli(e.timestampMs)), e.uidHex, e.cardTypeZh, e.categoryCode, e.remark, parsed)
            }
            json.encodeToString(mapped)
        }
        HistoryExportFormat.CSV -> buildString {
            appendLine("ID,读取时间,UID,卡片类型,卡品分类,备注,ATQA,SAK,容量(已用/可用字节),密码保护,原厂签名状态")
            for (e in items) {
                val r = runCatching { json.decodeFromString<TagInspectionReport>(e.fullReportJson) }.getOrNull()
                val cols = listOf(
                    e.id.toString(),
                    timeFmt.format(Instant.ofEpochMilli(e.timestampMs)),
                    e.uidHex,
                    e.cardTypeZh,
                    e.categoryCode,
                    e.remark,
                    r?.atqaHex.orEmpty(),
                    r?.sakHex.orEmpty(),
                    r?.let { "${it.memoryInfo.usedBytes}/${it.memoryInfo.usableBytes}" }.orEmpty(),
                    r?.isPasswordProtected?.let { if (it) "是" else "否" }.orEmpty(),
                    r?.signatureStatus?.labelZh.orEmpty()
                )
                appendLine(cols.joinToString(",") { escapeCsv(it) })
            }
        }.trimEnd()
        HistoryExportFormat.PLAIN_TEXT -> buildString {
            items.forEachIndexed { idx, e ->
                appendLine("【记录 #${idx + 1}】时间：${timeFmt.format(Instant.ofEpochMilli(e.timestampMs))}")
                appendLine("UID：${e.uidHex} | 类型：${e.cardTypeZh} | 分类：${e.categoryCode}")
                if (e.remark.isNotBlank()) appendLine("备注：${e.remark}")
                val r = runCatching { json.decodeFromString<TagInspectionReport>(e.fullReportJson) }.getOrNull()
                if (r != null) {
                    appendLine("ATQA/SAK：${r.atqaHex ?: "--"}/${r.sakHex ?: "--"} | 容量：${r.memoryInfo.usageDisplayZh}")
                    if (r.ndefRecords.isNotEmpty()) {
                        r.ndefRecords.forEach { rec -> appendLine("  - [${rec.categoryTitleZh}] ${rec.summaryZh}") }
                    }
                }
                appendLine("----------------------------------------")
            }
        }.trimEnd()
    }

    private fun escapeCsv(field: String): String {
        val escaped = field.replace("\"", "\"\"")
        return if (escaped.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"$escaped\"" else escaped
    }
}

class HistoryAndTemplateRepository(private val db: AppDatabase) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    val categoriesFlow = db.cardCategoryDao().observeAll()
    val readHistoryFlow = db.readHistoryDao().observeAll()
    val writeHistoryFlow = db.writeHistoryDao().observeAll()
    val templatesFlow = db.writeTemplateDao().observeAll()
    val aliasesFlow = db.cardAliasDao().observeAll()

    fun observeReadHistoryByCategory(categoryCode: String?): Flow<List<ReadHistoryEntity>> =
        if (categoryCode.isNullOrBlank() || categoryCode == "ALL") readHistoryFlow
        else db.readHistoryDao().observeByCategory(categoryCode)

    fun normalizeUid(uid: String): String =
        uid.trim().uppercase().replace(" ", "").replace(":", "").replace("-", "")

    suspend fun recordTagRead(report: TagInspectionReport, initialRemark: String = "", overrideCategoryCode: String? = null): Long {
        val autoCategory = overrideCategoryCode ?: CardProductClassifier.classifyInspectedReport(report)
        val normUid = normalizeUid(report.uidHex).ifBlank { report.uidHex }
        val existing = if (normUid.isNotBlank()) db.readHistoryDao().findByUid(normUid) else emptyList()
        val aliasEntity = if (normUid.isNotBlank()) db.cardAliasDao().findByUid(normUid) else null
        val encodedJson = json.encodeToString(report)

        if (existing.isEmpty()) {
            return db.readHistoryDao().insert(
                ReadHistoryEntity(
                    timestampMs = report.timestampMs,
                    uidHex = normUid,
                    cardTypeZh = report.cardModelDetailZh,
                    categoryCode = autoCategory,
                    remark = initialRemark.ifBlank { aliasEntity?.aliasName.orEmpty() },
                    fullReportJson = encodedJson
                )
            )
        } else {
            val primary = existing.first()
            // 若旧备注并非自动生成的过期协议名（例如原卡从支付宝改写为 Wi-Fi 后不再保留旧自动标题），才保留用户自定义备注
            val preservedUserRemark = when {
                initialRemark.isNotBlank() -> initialRemark
                !aliasEntity?.aliasName.isNullOrBlank() -> aliasEntity!!.aliasName
                primary.remark.isNotBlank() &&
                    !(primary.categoryCode == "ALIPAY_TOUCH" && autoCategory != "ALIPAY_TOUCH" && primary.remark.contains("支付宝")) -> primary.remark
                else -> ""
            }
            db.readHistoryDao().updateMergedRecord(
                id = primary.id,
                timestampMs = report.timestampMs,
                cardTypeZh = report.cardModelDetailZh,
                categoryCode = autoCategory,
                remark = preservedUserRemark,
                fullReportJson = encodedJson
            )
            if (existing.size > 1) {
                db.readHistoryDao().deleteByIds(existing.drop(1).map { it.id })
            }
            return primary.id
        }
    }

    /** 将外接读卡器读出的 125~500kHz 低频 ID 卡自动归类为 `LF_ID_ACCESS` 并按卡号去重归档入统一读取历史库 */
    suspend fun recordLfIdRead(lf: LfIdCardScanResult, readerNameZh: String = "", initialRemark: String = ""): Long {
        val ev = CardProductClassifier.classifyLfIdCardDetailed(lf)
        val normUid = normalizeUid(lf.idHex).ifBlank { lf.idHex }
        val defaultRemark = initialRemark.ifBlank {
            "10位喷码=${lf.idDecimal10D} · 韦根=${lf.wiegand26Formatted}" + if (readerNameZh.isNotBlank()) " · 外设=$readerNameZh" else ""
        }
        val existing = if (normUid.isNotBlank()) db.readHistoryDao().findByUid(normUid) else emptyList()
        val encodedJson = json.encodeToString(lf)
        return if (existing.isEmpty()) {
            db.readHistoryDao().insert(
                ReadHistoryEntity(
                    timestampMs = System.currentTimeMillis(),
                    uidHex = normUid,
                    cardTypeZh = "${lf.format.labelZh} (${lf.frequencyKhz}kHz)",
                    categoryCode = ev.categoryCode,
                    remark = defaultRemark,
                    fullReportJson = encodedJson
                )
            )
        } else {
            val primary = existing.first()
            db.readHistoryDao().updateMergedRecord(
                id = primary.id,
                timestampMs = System.currentTimeMillis(),
                cardTypeZh = "${lf.format.labelZh} (${lf.frequencyKhz}kHz)",
                categoryCode = ev.categoryCode,
                remark = primary.remark.ifBlank { defaultRemark },
                fullReportJson = encodedJson
            )
            if (existing.size > 1) {
                db.readHistoryDao().deleteByIds(existing.drop(1).map { it.id })
            }
            primary.id
        }
    }

    /** 一键扫描并合并卡包中存量的同 UID 重复记录，返回清理掉的重复条数 */
    suspend fun deduplicateAllReadHistoryByUid(): Int {
        val all = db.readHistoryDao().listAll()
        if (all.size <= 1) return 0
        var removedCount = 0
        val byNormUid = all.groupBy { normalizeUid(it.uidHex) }
        for ((normUid, group) in byNormUid) {
            if (normUid.isBlank() || group.size <= 1) continue
            val sorted = group.sortedByDescending { it.timestampMs }
            val newest = sorted.first()
            val mergedRemark = sorted.firstNotNullOfOrNull { it.remark.takeIf { r -> r.isNotBlank() } }.orEmpty()
            if (newest.uidHex != normUid || newest.remark != mergedRemark) {
                db.readHistoryDao().updateFullRecord(
                    id = newest.id,
                    uidHex = normUid,
                    cardTypeZh = newest.cardTypeZh,
                    remark = mergedRemark,
                    fullReportJson = newest.fullReportJson
                )
            }
            val dupIds = sorted.drop(1).map { it.id }
            db.readHistoryDao().deleteByIds(dupIds)
            removedCount += dupIds.size
        }
        return removedCount
    }

    suspend fun deleteReadHistoryBatch(ids: List<Long>) {
        if (ids.isEmpty()) return
        db.readHistoryDao().deleteByIds(ids)
    }

    suspend fun updateReadCategoryBatch(ids: List<Long>, categoryCode: String) {
        if (ids.isEmpty()) return
        db.readHistoryDao().updateCategoryBatch(ids, categoryCode)
    }

    suspend fun exportSelectedReadHistory(ids: List<Long>, format: HistoryExportFormat): String {
        val items = if (ids.isEmpty()) db.readHistoryDao().listAll() else db.readHistoryDao().listByIds(ids)
        return HistoryFormatter.exportReadHistory(items, format)
    }

    suspend fun updateReadRemark(id: Long, remark: String) =
        db.readHistoryDao().updateRemark(id, remark)

    suspend fun updateReadCategory(id: Long, categoryCode: String) =
        db.readHistoryDao().updateCategory(id, categoryCode)

    suspend fun addOrUpdateCustomCategory(code: String, displayNameZh: String, iconKey: String = "label") {
        val normalizedCode = code.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_").ifBlank {
            "CUSTOM_${System.currentTimeMillis()}"
        }
        db.cardCategoryDao().upsert(
            CardCategoryEntity(
                categoryCode = normalizedCode,
                displayNameZh = displayNameZh.trim(),
                iconKey = iconKey,
                sortOrder = 200,
                isBuiltIn = false
            )
        )
    }

    suspend fun deleteCustomCategory(code: String) =
        db.cardCategoryDao().deleteCustomCategory(code)

    /** A19：手动修正与补充历史记录中的任意字段 */
    suspend fun updateFullReadReport(id: Long, updatedReport: TagInspectionReport, remark: String) =
        db.readHistoryDao().updateFullRecord(
            id = id,
            uidHex = updatedReport.uidHex,
            cardTypeZh = updatedReport.cardModelDetailZh,
            remark = remark,
            fullReportJson = json.encodeToString(updatedReport)
        )

    suspend fun exportAllReadHistory(format: HistoryExportFormat): String =
        HistoryFormatter.exportReadHistory(db.readHistoryDao().listAll(), format)

    suspend fun recordTagWrite(
        targetUidHex: String,
        operationTypeZh: String,
        records: List<NdefRecordModel>,
        verifiedSuccess: Boolean
    ): Long = db.writeHistoryDao().insert(
        WriteHistoryEntity(
            timestampMs = System.currentTimeMillis(),
            targetUidHex = targetUidHex,
            operationTypeZh = operationTypeZh,
            categoryCode = CardProductClassifier.classifyNdefRecords(records),
            summaryZh = records.joinToString("; ") { "[${it.categoryTitleZh}] ${it.summaryZh}" },
            recordsJson = json.encodeToString(records),
            verifiedSuccess = verifiedSuccess
        )
    )

    suspend fun saveTemplate(name: String, categoryZh: String, records: List<NdefRecordModel>, pinned: Boolean = false): Long =
        db.writeTemplateDao().upsert(
            WriteTemplateEntity(
                name = name,
                categoryZh = categoryZh,
                recordsJson = json.encodeToString(records),
                pinned = pinned
            )
        )

    fun decodeTemplateRecords(entity: WriteTemplateEntity): List<NdefRecordModel> =
        runCatching { json.decodeFromString<List<NdefRecordModel>>(entity.recordsJson) }.getOrDefault(emptyList())

    suspend fun ensureStarterTemplatesSeeded() {
        // 注意：绝不预先生成空卡包分类！卡包分类将严格按实际读取到的卡片类型动态聚合生成
        if (db.writeTemplateDao().count() > 0) return
        saveTemplate("家庭访客 WiFi 一碰连", "社交名片与Wi-Fi", listOf(NdefRecordModel.WifiNetwork("MyHome_5G", "12345678")), pinned = true)
        saveTemplate("网易云音乐黑胶唱片模板", "音乐唱片墙", listOf(NdefRecordModel.AppLaunch("com.netease.cloudmusic", "orpheus://song/186016?autoplay=1", true)), pinned = true)
        saveTemplate("一键启动王者荣耀", "游戏直达", listOf(NdefRecordModel.AppLaunch("com.tencent.tmgp.sgame", null, true)), pinned = true)
        saveTemplate("高德地图一键导航回家", "出行导航", listOf(NdefRecordModel.MapNavigation("家", 39.908823, 116.397470)))
        saveTemplate("个人电子名片", "社交名片与Wi-Fi", listOf(NdefRecordModel.ContactVCard("张三", "13800138000", "未来科技", "工程师", isBusinessCard = true)))
    }
}
