package cn.nfctoolbox.domain

import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.SmartPosterAction
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

@Serializable
data class ChinaQuickPreset(
    val id: String,
    val titleZh: String,
    val categoryZh: String,
    val packageName: String,
    val schemeUri: String,
    val descriptionZh: String
)

/**
 * 碰一碰社交 / 音乐人个人主页名片平台枚举与智能转换器：
 * 完整覆盖用户所需的 9 大平台主页：小红书、微博、哔哩哔哩、快手、QQ音乐、网易云、酷狗/酷狗概念版歌手主页、汽水音乐、波点音乐！
 */
@Serializable
enum class SocialCardPlatform(
    val titleZh: String,
    val badgeCategoryZh: String,
    val packageName: String,
    val idLabelZh: String,
    val placeholderZh: String,
    val schemeTemplate: String,
    val webUrlTemplate: String
) {
    XIAOHONGSHU_HOME(
        titleZh = "小红书主页",
        badgeCategoryZh = "社交主页",
        packageName = "com.xingin.xhs",
        idLabelZh = "粘贴小红书主页分享链接 或 24位用户ID",
        placeholderZh = "如 https://www.xiaohongshu.com/user/profile/5f12d8cf0000000001004c15",
        schemeTemplate = "xhsdiscover://user/{ID}",
        webUrlTemplate = "https://www.xiaohongshu.com/user/profile/{ID}"
    ),
    WEIBO_HOME(
        titleZh = "微博主页",
        badgeCategoryZh = "社交主页",
        packageName = "com.sina.weibo",
        idLabelZh = "粘贴微博主页链接 或 数字 UID",
        placeholderZh = "如 https://weibo.com/u/1669879400 或 1669879400",
        schemeTemplate = "sinaweibo://userinfo?uid={ID}",
        webUrlTemplate = "https://weibo.com/u/{ID}"
    ),
    BILIBILI_SPACE(
        titleZh = "哔哩哔哩主页",
        badgeCategoryZh = "社交主页",
        packageName = "tv.danmaku.bili",
        idLabelZh = "粘贴 B站个人空间链接 或 数字 UID",
        placeholderZh = "如 https://space.bilibili.com/946974 或 946974",
        schemeTemplate = "bilibili://space/{ID}",
        webUrlTemplate = "https://space.bilibili.com/{ID}"
    ),
    KUAISHOU_HOME(
        titleZh = "快手主页",
        badgeCategoryZh = "社交主页",
        packageName = "com.smile.gifmaker",
        idLabelZh = "粘贴快手个人主页分享链接 或 用户ID",
        placeholderZh = "如 https://www.kuaishou.com/profile/3x89abcdef 或数字ID",
        schemeTemplate = "kwai://profile/{ID}",
        webUrlTemplate = "https://www.kuaishou.com/profile/{ID}"
    ),
    QQ_MUSIC_HOME(
        titleZh = "QQ音乐主页",
        badgeCategoryZh = "音乐主页",
        packageName = "com.tencent.qqmusic",
        idLabelZh = "粘贴 QQ音乐个人主页 / 歌手主页分享链接 或 SingerMid",
        placeholderZh = "如 https://y.qq.com/n/ryqq/singer/0025NhlN2yWrP4 或分享短链",
        schemeTemplate = "qqmusic://qq.com/ui/openUrl?p=%7B%22url%22%3A%22{ENC_URL}%22%7D",
        webUrlTemplate = "https://y.qq.com/n/ryqq/singer/{ID}"
    ),
    NETEASE_MUSIC_HOME(
        titleZh = "网易云主页",
        badgeCategoryZh = "音乐主页",
        packageName = "com.netease.cloudmusic",
        idLabelZh = "粘贴网易云个人主页 / 音乐人歌手页链接 或 数字ID",
        placeholderZh = "如 https://music.163.com/#/user/home?id=32953014 或 artist?id=6452",
        schemeTemplate = "orpheus://user/{ID}",
        webUrlTemplate = "https://music.163.com/#/user/home?id={ID}"
    ),
    KUGOU_SINGER_HOME(
        titleZh = "酷狗歌手主页",
        badgeCategoryZh = "音乐主页",
        packageName = "com.kugou.android",
        idLabelZh = "粘贴酷狗音乐歌手主页 / 个人主页分享链接 或 SingerID",
        placeholderZh = "如 https://m.kugou.com/singer/info/3520/ 或 3520",
        schemeTemplate = "",
        webUrlTemplate = "https://m.kugou.com/singer/info/{ID}/"
    ),
    KUGOU_CONCEPT_SINGER_HOME(
        titleZh = "酷狗概念版歌手主页",
        badgeCategoryZh = "音乐主页",
        packageName = "com.kugou.android.lite",
        idLabelZh = "粘贴酷狗概念版歌手主页 / 频道主页分享链接 或 SingerID",
        placeholderZh = "如 https://t1.kugou.com/... 或歌手ID 3520",
        schemeTemplate = "",
        webUrlTemplate = "https://m.kugou.com/singer/info/{ID}/"
    ),
    QISHUI_MUSIC_HOME(
        titleZh = "汽水音乐主页",
        badgeCategoryZh = "音乐主页",
        packageName = "com.luna.music",
        idLabelZh = "粘贴汽水音乐音乐人/个人主页分享链接 或 ArtistID",
        placeholderZh = "如 https://qishui.douyin.com/s/... 或音乐人ID",
        schemeTemplate = "",
        webUrlTemplate = "https://qishui.douyin.com/s/{ID}/"
    ),
    BODIAN_MUSIC_HOME(
        titleZh = "波点音乐主页",
        badgeCategoryZh = "音乐主页",
        packageName = "cn.wenyu.bodian",
        idLabelZh = "粘贴波点音乐个人空间 / 歌手主页分享链接 或 UID",
        placeholderZh = "如 https://h5app.kuwo.cn/m/bodian/... 或用户UID",
        schemeTemplate = "",
        webUrlTemplate = "https://bodian.kuwo.cn/"
    )
}

object SocialBusinessCardEngine {

    /** 从口令文本或长短链中提取纯 URL 或纯 ID */
    private fun extractCleanUrlOrId(rawInput: String): String {
        val trimmed = rawInput.trim()
        val urlMatch = Regex("""https?://[A-Za-z0-9\-._~:/?#\[\]@!$&'()*+,;=%]+""").find(trimmed)
        return urlMatch?.value?.trimEnd(')', '）', ',', '，', '。', ';', '！', '!') ?: trimmed
    }

    /**
     * 生成「碰一碰社交/音乐主页名片」标准 NDEF 记录组：
     * - `preferDirectScheme = true`：若平台支持精确原生直达 Scheme（小红书/微博/B站/快手/网易云/QQ音乐），写入 `Scheme URI + AAR`，
     *   未支持固定 Scheme 或输入的是短链（如汽水 `qishui.douyin.com/s/...`、波点/酷狗概念版 H5 唤端页）则写入 `HTTPS URL + 对应客户端包名 AAR`，
     *   系统贴卡时直接交给已安装的酷狗/酷狗概念版/汽水/波点客户端无感打开，未安装时自动降级浏览器打开主页！
     * - 同时支持可选叠加一条电子名片 vCard 备注或标题。
     */
    fun buildSocialHomepageRecords(
        platform: SocialCardPlatform,
        rawUrlOrIdInput: String,
        preferDirectScheme: Boolean = true,
        includeTargetAppAar: Boolean = true
    ): Result<List<NdefRecordModel>> = runCatching {
        val extracted = extractCleanUrlOrId(rawUrlOrIdInput)
        require(extracted.isNotBlank()) { "请输入或粘贴「${platform.titleZh}」的分享链接或账号/歌手 ID" }

        val isHttpUrl = extracted.startsWith("http://", true) || extracted.startsWith("https://", true)
        val isRawCustomScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(extracted) && !isHttpUrl

        if (isRawCustomScheme) {
            return@runCatching listOf(
                NdefRecordModel.AppLaunch(
                    packageName = platform.packageName,
                    customSchemeUri = extracted,
                    includeAar = includeTargetAppAar && platform.packageName.isNotBlank(),
                    appDisplayName = platform.titleZh
                )
            )
        }

        when (platform) {
            SocialCardPlatform.XIAOHONGSHU_HOME -> {
                val id = Regex("""(?:user/profile/|user/)([0-9a-fA-F]{16,32})""").find(extracted)?.groupValues?.get(1)
                    ?: extracted.takeIf { !isHttpUrl }
                if (preferDirectScheme && !id.isNullOrBlank()) {
                    listOf(
                        NdefRecordModel.AppLaunch(
                            packageName = platform.packageName,
                            customSchemeUri = "xhsdiscover://user/$id",
                            includeAar = includeTargetAppAar,
                            fallbackDownloadUrl = if (!includeTargetAppAar) "https://www.xiaohongshu.com/user/profile/$id" else null,
                            appDisplayName = platform.titleZh
                        )
                    )
                } else {
                    val webUrl = if (isHttpUrl) extracted else "https://www.xiaohongshu.com/user/profile/$extracted"
                    buildWebPlusAarRecords(webUrl, platform, includeTargetAppAar)
                }
            }

            SocialCardPlatform.WEIBO_HOME -> {
                val uid = Regex("""weibo\.(?:com|cn)/(?:u/|profile/)(\d+)""").find(extracted)?.groupValues?.get(1)
                    ?: extracted.takeIf { it.all(Char::isDigit) }
                if (preferDirectScheme && !uid.isNullOrBlank()) {
                    listOf(
                        NdefRecordModel.AppLaunch(
                            packageName = platform.packageName,
                            customSchemeUri = "sinaweibo://userinfo?uid=$uid",
                            includeAar = includeTargetAppAar,
                            appDisplayName = platform.titleZh
                        )
                    )
                } else {
                    val webUrl = if (isHttpUrl) extracted else "https://weibo.com/u/$extracted"
                    buildWebPlusAarRecords(webUrl, platform, includeTargetAppAar)
                }
            }

            SocialCardPlatform.BILIBILI_SPACE -> {
                val uid = Regex("""space\.bilibili\.com/(\d+)""").find(extracted)?.groupValues?.get(1)
                    ?: extracted.takeIf { it.all(Char::isDigit) }
                if (preferDirectScheme && !uid.isNullOrBlank()) {
                    listOf(
                        NdefRecordModel.AppLaunch(
                            packageName = platform.packageName,
                            customSchemeUri = "bilibili://space/$uid",
                            includeAar = includeTargetAppAar,
                            appDisplayName = platform.titleZh
                        )
                    )
                } else {
                    val webUrl = if (isHttpUrl) extracted else "https://space.bilibili.com/$extracted"
                    buildWebPlusAarRecords(webUrl, platform, includeTargetAppAar)
                }
            }

            SocialCardPlatform.KUAISHOU_HOME -> {
                val id = Regex("""(?:kuaishou\.com/profile/|userId=)([0-9A-Za-z_\-]+)""").find(extracted)?.groupValues?.get(1)
                    ?: extracted.takeIf { !isHttpUrl }
                if (preferDirectScheme && !id.isNullOrBlank()) {
                    listOf(
                        NdefRecordModel.AppLaunch(
                            packageName = platform.packageName,
                            customSchemeUri = "kwai://profile/$id",
                            includeAar = includeTargetAppAar,
                            appDisplayName = platform.titleZh
                        )
                    )
                } else {
                    val webUrl = if (isHttpUrl) extracted else "https://www.kuaishou.com/profile/$extracted"
                    buildWebPlusAarRecords(webUrl, platform, includeTargetAppAar)
                }
            }

            SocialCardPlatform.NETEASE_MUSIC_HOME -> {
                val artistId = Regex("""artist(?:\?id=|/)(\d+)""").find(extracted)?.groupValues?.get(1)
                val userId = Regex("""user/home\?.*?id=(\d+)""").find(extracted)?.groupValues?.get(1)
                    ?: extracted.takeIf { it.all(Char::isDigit) }
                if (preferDirectScheme && (!artistId.isNullOrBlank() || !userId.isNullOrBlank())) {
                    val scheme = if (!artistId.isNullOrBlank()) "orpheus://artist/$artistId" else "orpheus://user/$userId"
                    listOf(
                        NdefRecordModel.AppLaunch(
                            packageName = platform.packageName,
                            customSchemeUri = scheme,
                            includeAar = includeTargetAppAar,
                            appDisplayName = platform.titleZh
                        )
                    )
                } else {
                    val webUrl = if (isHttpUrl) extracted else "https://music.163.com/#/user/home?id=$extracted"
                    buildWebPlusAarRecords(webUrl, platform, includeTargetAppAar)
                }
            }

            SocialCardPlatform.QQ_MUSIC_HOME -> {
                val webUrl = if (isHttpUrl) extracted else "https://y.qq.com/n/ryqq/singer/$extracted"
                if (preferDirectScheme) {
                    val enc = java.net.URLEncoder.encode("""{"url":"$webUrl"}""", "UTF-8")
                    listOf(
                        NdefRecordModel.AppLaunch(
                            packageName = platform.packageName,
                            customSchemeUri = "qqmusic://qq.com/ui/openUrl?p=$enc",
                            includeAar = includeTargetAppAar,
                            appDisplayName = platform.titleZh
                        )
                    )
                } else {
                    buildWebPlusAarRecords(webUrl, platform, includeTargetAppAar)
                }
            }

            SocialCardPlatform.KUGOU_SINGER_HOME,
            SocialCardPlatform.KUGOU_CONCEPT_SINGER_HOME -> {
                val singerId = Regex("""singer/(?:info/|home/)?(\d+)""").find(extracted)?.groupValues?.get(1)
                    ?: extracted.takeIf { it.all(Char::isDigit) }
                val webUrl = when {
                    isHttpUrl -> extracted
                    !singerId.isNullOrBlank() -> "https://m.kugou.com/singer/info/$singerId/"
                    else -> "https://m.kugou.com/singer/info/$extracted/"
                }
                buildWebPlusAarRecords(webUrl, platform, includeTargetAppAar)
            }

            SocialCardPlatform.QISHUI_MUSIC_HOME -> {
                val artistId = Regex("""(?:artist_id=|artist/)(\d+)""").find(extracted)?.groupValues?.get(1)
                if (preferDirectScheme && !artistId.isNullOrBlank()) {
                    listOf(
                        NdefRecordModel.AppLaunch(
                            packageName = platform.packageName,
                            customSchemeUri = "snssdk2613://artist?artist_id=$artistId",
                            includeAar = includeTargetAppAar,
                            appDisplayName = platform.titleZh
                        )
                    )
                } else {
                    val webUrl = if (isHttpUrl) extracted else "https://qishui.douyin.com/s/$extracted/"
                    buildWebPlusAarRecords(webUrl, platform, includeTargetAppAar)
                }
            }

            SocialCardPlatform.BODIAN_MUSIC_HOME -> {
                val webUrl = if (isHttpUrl) {
                    extracted
                } else {
                    "https://h5app.kuwo.cn/m/bodian/user.html?uid=$extracted"
                }
                buildWebPlusAarRecords(webUrl, platform, includeTargetAppAar)
            }
        }
    }

    private fun buildWebPlusAarRecords(
        webUrl: String,
        platform: SocialCardPlatform,
        includeAar: Boolean
    ): List<NdefRecordModel> = buildList {
        add(NdefRecordModel.Url(webUrl))
        if (includeAar && platform.packageName.isNotBlank()) {
            add(NdefRecordModel.AppLaunch(packageName = platform.packageName, includeAar = true, appDisplayName = platform.titleZh))
        }
    }
}

@Serializable
data class ParkingMoveCardConfig(
    val plateNumber: String,
    val ownerPhoneOrVirtual: String,
    val politeMessageZh: String = "临时停靠，给您带来不便敬请谅解，碰一碰即可联系我立即挪车！",
    val enableSmsFallback: Boolean = true
)

/**
 * 1. 国内高频生活「一碰直达」免抓包预设库（支付、乘车、单车、健康政务、打车、影音）
 * 2. NFC 临时停车挪车牌（一碰拨号 + 短信 + 智能海报 + 配套高清矢量二维码）
 * 3. 华为鸿蒙 HarmonyOS OneHop 一碰传实验格式构造器
 * 4. 智能家居（米家场景 URL / HomeAssistant Webhook）NFC 贴纸构造器
 */
object ChinaLifestyleAndSmartHomeEngine {

    val BUILTIN_CHINA_PRESETS = listOf(
        ChinaQuickPreset("alipay_paycode", "支付宝付款码", "支付出行", "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?appId=20000056", "一碰秒亮支付宝付款码"),
        ChinaQuickPreset("alipay_collect", "支付宝收钱码", "支付出行", "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?appId=20000123", "小店台卡一碰打开支付宝收钱页"),
        ChinaQuickPreset("alipay_scan", "支付宝扫一扫", "支付出行", "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?appId=10000007", "一碰直接唤起支付宝扫码相机"),
        ChinaQuickPreset("alipay_transit", "支付宝乘车码", "支付出行", "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?appId=200011235", "地铁公交进站前碰一碰秒开乘车码"),
        ChinaQuickPreset("alipay_express", "支付宝取快递(菜鸟)", "支付出行", "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?appId=2019010862863929", "驿站/柜机旁碰一下秒开取件身份码"),
        ChinaQuickPreset("alipay_vcard", "支付宝我的名片", "效率生活", "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?appId=20000228", "碰一下打开支付宝个人二维码名片"),
        ChinaQuickPreset("alipay_ant_forest", "支付宝蚂蚁森林收能量", "生活趣味", "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?appId=60000002", "早晨碰一碰收蚂蚁森林能量"),
        ChinaQuickPreset("wechat_scan", "微信扫一扫", "支付出行", "com.tencent.mm", "weixin://dl/scan", "一碰唤起微信扫一扫"),
        ChinaQuickPreset("unionpay_transit", "云闪付乘车码", "支付出行", "com.unionpay", "upwallet://rn/rn_transit_code", "一碰唤起银联云闪付公交地铁码"),
        ChinaQuickPreset("hello_bike_scan", "哈啰单车扫码开锁", "支付出行", "com.jingyao.easybike", "hellobike://hellobike.com/scan_qr", "一碰直接打开哈啰单车开锁相机"),
        ChinaQuickPreset("meituan_scan", "美团扫码/骑单车", "支付出行", "com.sankuai.meituan", "imeituan://www.meituan.com/scanQRCode", "一碰唤起美团扫码骑行或团购核销"),
        ChinaQuickPreset("didi_ride", "滴滴出行一键叫车", "支付出行", "com.sdu.didi.psnger", "diditaxi://OneKeyCall", "快速进入滴滴打车界面"),
        ChinaQuickPreset("jd_orders", "京东查快递物流", "效率生活", "com.jingdong.app.mall", "openapp.jdmobile://virtual?params=%7B%22category%22%3A%22jump%22%2C%22des%22%3A%22orderlist%22%7D", "一碰直达京东待收货物流页"),
        ChinaQuickPreset("netease_private_fm", "网易云音乐私人漫游 FM", "影音娱乐", "com.netease.cloudmusic", "orpheus://radio", "桌面贴纸一碰开启私人雷达漫游电台"),
        ChinaQuickPreset("bilibili_dynamic", "哔哩哔哩关注动态流", "影音娱乐", "tv.danmaku.bili", "bilibili://following/home_bottom_tab_activity_tab", "一碰查看关注的 UP 主最新更新"),
        ChinaQuickPreset("xiaohongshu_publish", "小红书灵感速记发布", "效率生活", "com.xingin.xhs", "xhsdiscover://post", "一碰快速记录图文笔记")
    )

    fun buildPresetRecords(preset: ChinaQuickPreset): List<NdefRecordModel> = listOf(
        NdefRecordModel.AppLaunch(preset.packageName, preset.schemeUri, includeAar = true)
    )

    /** 生成「NFC 临时停车挪车牌」多记录组合 + 配套扫码备份二维码矢量 SVG */
    fun buildParkingMoveCard(config: ParkingMoveCardConfig): Pair<List<NdefRecordModel>, String> {
        val cleanPhone = config.ownerPhoneOrVirtual.trim()
        val records = buildList {
            add(
                NdefRecordModel.SmartPoster(
                    uri = "tel:$cleanPhone",
                    title = "【挪车联系 ${config.plateNumber}】${config.politeMessageZh}",
                    action = SmartPosterAction.DO_ACTION
                )
            )
            if (config.enableSmsFallback) {
                add(NdefRecordModel.Sms(cleanPhone, "您好，您的爱车 (${config.plateNumber}) 临时挡道，麻烦方便时过来挪一下车，十分感谢！"))
            }
        }
        val qrSvg = QrBarcodeGenerator.generateQrSvg("tel:$cleanPhone")
        return records to qrSvg
    }

    /** 华为鸿蒙 OneHop / 碰一碰多屏协同实验性 NDEF TLV 构造器（供多品牌设备实测） */
    fun buildHuaweiOneHopRecords(bluetoothMac: String, wifiP2pMac: String? = null, deviceModelCode: String = "0001"): List<NdefRecordModel> {
        val btBytes = HexUtils.normalizeMacAddress(bluetoothMac)
        val tlv = ByteArrayOutputStream().apply {
            // OneHop 常见属性标签: 0x01=Version, 0x02=BT MAC, 0x03=ModelID, 0x04=WiFi MAC
            write(0x01); write(0x01); write(0x02)
            write(0x02); write(0x06); write(btBytes)
            val modelBytes = deviceModelCode.padStart(4, '0').take(4).toByteArray(StandardCharsets.US_ASCII)
            write(0x03); write(modelBytes.size); write(modelBytes)
            wifiP2pMac?.takeIf { it.isNotBlank() }?.let {
                val wBytes = HexUtils.normalizeMacAddress(it)
                write(0x04); write(0x06); write(wBytes)
            }
        }.toByteArray()

        return listOf(
            NdefRecordModel.MimeMedia("application/vnd.huawei.onehop", tlv.toHexString(), isHex = true),
            NdefRecordModel.AppLaunch("com.huawei.pcassistant", includeAar = true)
        )
    }

    /** 智能家居场景贴纸构造：支持 HomeAssistant Webhook URL / 米家场景 URL / 本机工作流静默触发 */
    fun buildSmartHomeWebhookRecords(
        sceneNameZh: String,
        webhookOrMijiaUrl: String,
        silentBackgroundTriggerViaApp: Boolean = false,
        workflowIdIfSilent: String = ""
    ): List<NdefRecordModel> = if (silentBackgroundTriggerViaApp && workflowIdIfSilent.isNotBlank()) {
        listOf(
            NdefRecordModel.CustomLocationUri("nfctoolbox://task/$workflowIdIfSilent", "智能家居：$sceneNameZh"),
            NdefRecordModel.AppLaunch("cn.nfctoolbox", includeAar = true)
        )
    } else {
        listOf(
            NdefRecordModel.SmartPoster(webhookOrMijiaUrl, "智能家居场景：$sceneNameZh")
        )
    }
}
