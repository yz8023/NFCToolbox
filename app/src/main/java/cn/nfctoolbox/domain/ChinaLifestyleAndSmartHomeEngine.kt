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
