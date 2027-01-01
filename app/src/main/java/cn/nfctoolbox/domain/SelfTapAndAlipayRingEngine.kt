package cn.nfctoolbox.domain

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.VibrationEffect
import android.os.Vibrator
import cn.nfctoolbox.cardops.MifareClassicEngine
import cn.nfctoolbox.cardops.NdefCapacityEstimator
import cn.nfctoolbox.cardops.NdefOperationsEngine
import cn.nfctoolbox.cardops.UltralightNtagEngine
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.nfc.SimulatedNtag215TagHandle
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.protocol.NdefCodec
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import kotlinx.serialization.Serializable
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

// ============================================================================
// 模块一：本机免实体卡「自刷卡测试器」 (Self-Tap Loopback & Dry-Run Engine)
// 解决痛点：用户制作/复制了「打开王者荣耀」「播放音乐唱片」「自动化指令」卡片但手头没有第二台手机或多余白卡，
// 可直接在当前单台手机上点击「本机模拟自刷测试」，一键完成预检诊断 + 真实触发本机跳转验证！
// ============================================================================

@Serializable
data class SelfTapDiagnosis(
    val canExecuteDirectlyOnThisPhone: Boolean,
    val targetPackageOrScheme: String,
    val targetAppInstalled: Boolean,
    val resolvedHandlerLabelZh: String,
    val recordCount: Int,
    val detailExplanationZh: String
)

object SelfTapLoopbackEngine {

    /** 预检诊断：不实际跳出应用，先检测如果拿这张卡贴本机背面，本机系统会唤起哪个已安装应用或服务 */
    fun diagnoseOnThisPhone(context: Context, records: List<NdefRecordModel>): SelfTapDiagnosis {
        if (records.isEmpty()) {
            return SelfTapDiagnosis(false, "", false, "空标签", 0, "当前待测卡片没有包含任何可执行记录")
        }
        val pm = context.packageManager
        val primary = records.first()

        return when (primary) {
            is NdefRecordModel.AppLaunch -> {
                val pkgInstalled = isPackageInstalled(pm, primary.packageName)
                val schemeUri = primary.customSchemeUri
                val schemeResolved = if (!schemeUri.isNullOrBlank()) {
                    pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse(schemeUri)), 0).isNotEmpty()
                } else false
                val ok = pkgInstalled || schemeResolved
                SelfTapDiagnosis(
                    canExecuteDirectlyOnThisPhone = ok,
                    targetPackageOrScheme = schemeUri ?: primary.packageName,
                    targetAppInstalled = pkgInstalled,
                    resolvedHandlerLabelZh = if (pkgInstalled) "本机已安装应用 (${primary.packageName})" else if (schemeResolved) "系统协议处理器 ($schemeUri)" else "未安装目标应用",
                    recordCount = records.size,
                    detailExplanationZh = if (ok) {
                        "自检通过：贴卡后将免选择框直接拉起目标应用 (${primary.packageName})！"
                    } else {
                        "提示：当前手机尚未安装 ${primary.packageName}（例如王者荣耀/对应客户端），真机刷卡时会回退打开应用商店下载页。"
                    }
                )
            }
            is NdefRecordModel.CustomLocationUri -> {
                val isInternalWorkflow = primary.uri.startsWith("nfctoolbox://task/")
                val handlers = pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse(primary.uri)), 0)
                val ok = isInternalWorkflow || handlers.isNotEmpty()
                SelfTapDiagnosis(
                    canExecuteDirectlyOnThisPhone = ok,
                    targetPackageOrScheme = primary.uri,
                    targetAppInstalled = ok,
                    resolvedHandlerLabelZh = if (isInternalWorkflow) "本机 NFC 万能工具箱自动化工作流" else "自定义协议处理器 (${handlers.size} 个)",
                    recordCount = records.size,
                    detailExplanationZh = if (ok) "自检通过：本机可直接响应此自定义协议跳转！" else "未在本机找到响应 ${primary.uri} 的客户端"
                )
            }
            is NdefRecordModel.Url, is NdefRecordModel.VideoLink, is NdefRecordModel.AudioLink, is NdefRecordModel.SearchEngine, is NdefRecordModel.SmartPoster -> {
                val uriStr = QrBarcodeGenerator.ndefModelToQrPayload(primary)
                SelfTapDiagnosis(
                    canExecuteDirectlyOnThisPhone = true,
                    targetPackageOrScheme = uriStr,
                    targetAppInstalled = true,
                    resolvedHandlerLabelZh = "系统浏览器或关联客户端",
                    recordCount = records.size,
                    detailExplanationZh = "自检通过：将在本机直接打开链接 $uriStr"
                )
            }
            is NdefRecordModel.PhoneCall, is NdefRecordModel.Sms, is NdefRecordModel.Email, is NdefRecordModel.GeoLocation, is NdefRecordModel.MapNavigation -> {
                val uriStr = QrBarcodeGenerator.ndefModelToQrPayload(primary)
                SelfTapDiagnosis(
                    canExecuteDirectlyOnThisPhone = true,
                    targetPackageOrScheme = uriStr,
                    targetAppInstalled = true,
                    resolvedHandlerLabelZh = "系统拨号/短信/地图组件",
                    recordCount = records.size,
                    detailExplanationZh = "自检通过：将唤起本机系统组件处理 $uriStr"
                )
            }
            else -> SelfTapDiagnosis(
                canExecuteDirectlyOnThisPhone = true,
                targetPackageOrScheme = primary.categoryTitleZh,
                targetAppInstalled = true,
                resolvedHandlerLabelZh = "本机内建卡片解析器",
                recordCount = records.size,
                detailExplanationZh = "自检通过：包含「${primary.categoryTitleZh}」数据载荷，可通过本机虚拟回环注入完整验证"
            )
        }
    }

    /**
     * 立即在本机执行一次真实的「虚拟贴卡自刷」：
     * 模拟真机 NFC 系统分发器 (`NfcDispatcher`) 优先级：震动反馈 -> 本机工作流拦截 -> Scheme 直达 -> 包名主入口启动 (`如打开王者荣耀 com.tencent.tmgp.sgame`) -> 通用 URI 视图！
     */
    suspend fun executeSelfTapNow(
        context: Context,
        records: List<NdefRecordModel>,
        taskOrchestrator: TaskOrchestrator? = null,
        onWorkflowTriggered: (suspend (String) -> Unit)? = null
    ): Result<String> = runCatching {
        require(records.isNotEmpty()) { "卡片记录为空，无法执行自刷测试" }

        // 触发与真机贴卡完全一致的清脆震动反馈
        runCatching {
            context.getSystemService(Vibrator::class.java)
                ?.vibrate(VibrationEffect.createOneShot(55, VibrationEffect.DEFAULT_AMPLITUDE))
        }

        val pm = context.packageManager
        // 检查是否含有 AAR 辅助包名记录（例如支付宝小蓝环第1条是 ulink URL，第2条是 AAR 包名！）
        val aarPkg = records.filterIsInstance<NdefRecordModel.AppLaunch>()
            .firstOrNull { it.customSchemeUri.isNullOrBlank() }?.packageName

        val primary = records.first()

        // 1. 若为本机自动化任务 URI (nfctoolbox://task/{id})
        if (primary is NdefRecordModel.CustomLocationUri && primary.uri.startsWith("nfctoolbox://task/")) {
            val wfId = Uri.parse(primary.uri).lastPathSegment.orEmpty()
            if (onWorkflowTriggered != null && wfId.isNotBlank()) {
                onWorkflowTriggered(wfId)
                return@runCatching "本机自刷成功：已直接触发自动化任务 [$wfId]"
            }
        }

        // 2. 若为应用启动记录（如打开王者荣耀、网易云唱片、微信扫一扫、带未安装下载跳转的应用贴等）
        if (primary is NdefRecordModel.AppLaunch) {
            if (!primary.customSchemeUri.isNullOrBlank()) {
                val schemeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(primary.customSchemeUri)).apply {
                    if (primary.packageName.isNotBlank() && isPackageInstalled(pm, primary.packageName)) {
                        setPackage(primary.packageName)
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (schemeIntent.resolveActivity(pm) != null) {
                    context.startActivity(schemeIntent)
                    return@runCatching "本机自刷成功：已通过直达协议唤起 ${primary.packageName.ifBlank { primary.customSchemeUri }}"
                }
            }
            if (primary.packageName.isNotBlank()) {
                val launchIntent = pm.getLaunchIntentForPackage(primary.packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (launchIntent != null) {
                    context.startActivity(launchIntent)
                    return@runCatching "本机自刷成功：已直接启动本机应用 (${primary.packageName})"
                }
                if (!primary.fallbackDownloadUrl.isNullOrBlank()) {
                    val dlIntent = Intent(Intent.ACTION_VIEW, Uri.parse(primary.fallbackDownloadUrl.trim())).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(dlIntent)
                    return@runCatching "本机未安装 ${primary.packageName}，已自动跳转至补充下载链接：${primary.fallbackDownloadUrl}"
                }
                error("本机未安装目标应用 (${primary.packageName})，且未配置备用下载链接")
            }
        }

        // 3. 若为 URL / 支付宝小蓝环 ulink / 拨号 / 地图 / 短信等 URI 类记录
        val uriPayload = when (primary) {
            is NdefRecordModel.Url -> primary.url
            is NdefRecordModel.CustomLocationUri -> primary.uri
            is NdefRecordModel.SmartPoster -> primary.uri
            is NdefRecordModel.PhoneCall -> "tel:${primary.phoneNumber}"
            is NdefRecordModel.Sms -> "smsto:${primary.phoneNumber}"
            is NdefRecordModel.GeoLocation -> "geo:${primary.latitude},${primary.longitude}"
            is NdefRecordModel.MapNavigation -> QrBarcodeGenerator.ndefModelToQrPayload(primary)
            else -> null
        }

        if (!uriPayload.isNullOrBlank()) {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(uriPayload)).apply {
                // 关键细节还原 Android NfcDispatcher：如果第 2 条记录指定了 AAR 包名且已安装，则强制定向给该 App 免弹窗！
                if (!aarPkg.isNullOrBlank() && isPackageInstalled(pm, aarPkg)) {
                    setPackage(aarPkg)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(viewIntent)
            return@runCatching "本机自刷成功：已模拟贴卡触发 $uriPayload" + (aarPkg?.let { " (定向唤醒 $it)" }.orEmpty())
        }

        "本机自刷完成：已校验「${primary.categoryTitleZh}」载荷（${primary.summaryZh}）"
    }

    /** 构造一张装好指定记录的内存虚拟 NTAG215 标签，供无真卡时直接灌入本机读卡/克隆管线做全闭环自测 */
    fun buildLoopbackVirtualTag(records: List<NdefRecordModel>, uid7Hex: String = "04888888888880"): SimulatedNtag215TagHandle {
        val sim = SimulatedNtag215TagHandle(uid7Hex.hexToByteArray())
        val raw = NdefCodec.encodeModelsToNdefBytes(records)
        sim.ndef().apply {
            connect()
            writeRawNdefBytes(raw)
            close()
        }
        return sim
    }

    private fun isPackageInstalled(pm: android.content.pm.PackageManager, pkg: String): Boolean =
        if (pkg.isBlank()) false else runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)
}

// ============================================================================
// 模块二：支付宝「碰一碰 / 小蓝环收款贴」精准解析 · 蓝环参数自定义 / NFC实卡读取补充 · 严格双步骤写入引擎
// 严格遵循核心工作流：
// 1) 从用户提供的收款码图片（离线二维码解码）或粘贴链接（如 https://qr.alipay.com/fkx14683e6wzxxymurum0eb?t=1796448538698）
//    精准提取收款码参数 token（如 fkx14683e6wzxxymurum0eb）；
// 2) 拼接到蓝环基底链接中：
//    - 无实体蓝环时使用默认基底：
//      https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=alipay%3A%2F%2Fnfc%2Fapp%3Fid%3D10000007%26actionType%3Droute%26codeContent%3Dhttps%253A%252F%252Fqr.alipay.com%252F
//      拼接后即：
//      https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=alipay%3A%2F%2Fnfc%2Fapp%3Fid%3D10000007%26actionType%3Droute%26codeContent%3Dhttps%253A%252F%252Fqr.alipay.com%252Ffkx14683e6wzxxymurum0eb
//    - 有实体蓝环（商家）：支持手动自定义自己的蓝环模板 / 粘贴 noT% 等蓝环商家参数，也支持直接用手机或外接读卡器 NFC 贴近实体蓝环自动读取提取商家前缀与参数并一键补充收款码；
// 3) 最终写入严格固定为两步 NDEF 记录，顺序绝对不可颠倒：
//    - 第 1 条（index = 0, MB=1, ME=0）：URL 记录 -> 拼接后的 https://render.alipay.com/p/s/ulink/sn?... 完整链接
//    - 第 2 条（index = 1, MB=0, ME=1）：AAR 应用启动记录 -> com.eg.android.AlipayGphone
// ============================================================================

@Serializable
enum class AlipayTouchSceneType(
    val titleZh: String,
    val badgeZh: String,
    val ulinkRoute: String,
    val descriptionZh: String
) {
    TAP_PAYMENT(
        titleZh = "碰一下支付 / 收钱码",
        badgeZh = "ulink/sn",
        ulinkRoute = "sn",
        descriptionZh = "支持个人收钱码与商家碰一下蓝环（可选附加或去除 ?noT=ntagtqp 标识）"
    ),
    RED_PACKET(
        titleZh = "碰一下领红包码",
        badgeZh = "ulink/nrps",
        ulinkRoute = "nrps",
        descriptionZh = "专属 nrps 红包通道 + ?noT=ntagtqp（需 23 位纸质红包码；30 位虚拟红包码不支持 nrps）"
    ),
    ACCOUNT_QR_OR_ADD_FRIEND(
        titleZh = "账号二维码 / 直接加好友",
        badgeZh = "名片/20000186",
        ulinkRoute = "sn",
        descriptionZh = "支持扫码支付宝个人名片二维码跳转，或填写 2088 UserId + 账号实现碰一下直接加好友"
    ),
    EXPRESS_PICKUP(
        titleZh = "碰一下取快递",
        badgeZh = "驿站/快递柜",
        ulinkRoute = "dc0",
        descriptionZh = "支持扫驿站/丰巢/菜鸟蓝环或取件码，也支持无码一键直达菜鸟裹裹身份码页"
    ),
    FOOD_ORDERING(
        titleZh = "碰一下点餐",
        badgeZh = "ulink/dc0",
        ulinkRoute = "dc0",
        descriptionZh = "使用官方 dc0 点餐通道封装桌码链接或商家点单小程序，顾客碰一下桌贴直达点餐"
    ),
    MINI_PROGRAM(
        titleZh = "碰一下打开小程序",
        badgeZh = "Scheme直达",
        ulinkRoute = "dc0",
        descriptionZh = "支持支付宝 16 位小程序 AppId+页面路径+参数，以及微信/通用小程序 URL Scheme"
    )
}

@Serializable
enum class MiniProgramPlatformType(val labelZh: String, val packageName: String) {
    ALIPAY_MINI_APP("支付宝小程序 (AppId / Scheme + ulink 双保险)", AlipayTouchAndRingEngine.ALIPAY_PACKAGE),
    WECHAT_MINI_APP("微信小程序 (weixin://dl/business/?t=... 或短链)", "com.tencent.mm"),
    CUSTOM_SCHEME_MINI_APP("通用 App / 小程序自定义 Scheme", "")
}

@Serializable
enum class AlipayRingEncodingMode(val labelZh: String, val descriptionZh: String) {
    OFFICIAL_BLUE_RING_ULINK_AND_AAR(
        "标准碰一碰双步骤格式（URL 在前 + 支付宝 AAR 在后，顺序锁定）",
        "第 1 步写入 https://render.alipay.com/p/s/ulink/<通道>?... 完整链接，第 2 步写入打开应用 com.eg.android.AlipayGphone（顺序严禁颠倒）"
    )
}

@Serializable
enum class AlipayTagLockPolicy(val labelZh: String) {
    PASSWORD_WRITE_LOCK("设置 4 字节防篡改写保护密码（推荐：防他人偷换收款码，自己凭密码可重刷）"),
    PERMANENT_READ_ONLY("硬件永久锁定为只读（适合贴在店外柜台，锁定后不可更改）"),
    LEAVE_UNLOCKED("暂不加锁（默认直接写入，方便随时擦写更新）")
}

/**
 * 蓝环模板与商家参数配置：
 * - 无蓝环用户保持默认（prefixTemplateUrl = DEFAULT_BLUE_RING_URL_PREFIX，blueRingMerchantParam = ""）即可；
 * - 有蓝环的商家可自定义 prefixTemplateUrl / blueRingMerchantParam（如 noT% 后的参数），或通过 NFC 贴实体蓝环一键读取填充！
 */
@Serializable
data class AlipayBlueRingTemplateConfig(
    val prefixTemplateUrl: String = AlipayTouchAndRingEngine.DEFAULT_BLUE_RING_URL_PREFIX,
    val blueRingMerchantParam: String = "",
    val existingCodeTokenFromNfc: String = "",
    val customFullUrlOverride: String = "",
    val sourceDescriptionZh: String = "默认模板（无实体蓝环通用）"
)

@Serializable
data class AlipayRingHistoryItem(
    val rawQrInput: String,
    val extractedCodeToken: String,
    val blueRingMerchantParam: String,
    val generatedFullUrl: String,
    val alipayPackageAar: String = AlipayTouchAndRingEngine.ALIPAY_PACKAGE,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class AlipayRingBuildResult(
    /** 原始扫码得到的完整链接（如 https://qr.alipay.com/fkx14683e6wzxxymurum0eb?t=1796448538698） */
    val rawQrInput: String,
    /** 提取出的纯收款码参数 xx 部分（如 fkx14683e6wzxxymurum0eb） */
    val extractedCodeToken: String,
    /** 归一化后的 https://qr.alipay.com/{token} */
    val extractedQrUrl: String,
    /** 当前生效的蓝环基底前缀模板 */
    val usedPrefixTemplate: String,
    /** 当前生效的蓝环商家附加参数（无则为空） */
    val usedBlueRingMerchantParam: String,
    /** 第 1 步最终写入的完整链接（https://render.alipay.com/p/s/ulink/sn?...） */
    val generatedOuterUrlOrScheme: String,
    /** 第 2 步最终写入的目标应用包名（默认 com.eg.android.AlipayGphone） */
    val targetAppPackage: String = AlipayTouchAndRingEngine.ALIPAY_PACKAGE,
    /** 严格保序的两条 NDEF 记录：[0] = Url/URI, [1] = AAR */
    val records: List<NdefRecordModel>,
    val totalType2Bytes: Int,
    val fitsNtag213: Boolean,
    val fitsNtag215: Boolean,
    val securityReminderZh: String,
    val sceneType: AlipayTouchSceneType = AlipayTouchSceneType.TAP_PAYMENT,
    val validationWarningZh: String? = null
)

@Serializable
data class DecodedAlipayRingInfo(
    val appId: String,
    val actionType: String,
    val innerCodeContentUrl: String,
    /** 从已读实体蓝环中提取出的收款码参数（如 fkx...，若蓝环为空白商家环则为空串） */
    val extractedCodeToken: String,
    /** 从已读实体蓝环中无损剥离出的前缀模板（保留商家自定义参数） */
    val extractedPrefixTemplate: String,
    /** 从已读实体蓝环中无损剥离出的尾部商家参数（如 %253FnoT%253D... 或 &noT%3D...） */
    val extractedBlueRingMerchantParam: String,
    /** 原始完整第 1 条链接 */
    val rawOuterUrl: String,
    /** 是否包含第 2 条 com.eg.android.AlipayGphone AAR */
    val hasAlipayAar: Boolean,
    /** 两步顺序是否严格正确（第 1 条为 URL 且第 2 条为 com.eg.android.AlipayGphone，未颠倒） */
    val isStrictOrderValid: Boolean
)

object AlipayTouchAndRingEngine {

    const val ALIPAY_PACKAGE = "com.eg.android.AlipayGphone"

    /**
     * 默认蓝环链接前缀模板（当用户没有实体蓝环时默认使用；把提取出的 fkx... 码值直接拼在末尾即可）
     */
    const val DEFAULT_BLUE_RING_URL_PREFIX =
        "https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=alipay%3A%2F%2Fnfc%2Fapp%3Fid%3D10000007%26actionType%3Droute%26codeContent%3Dhttps%253A%252F%252Fqr.alipay.com%252F"

    /**
     * 离线从用户相册保存的「收款码图片」像素矩阵中直接识别二维码内容（无需联网上传图片）
     */
    fun decodeQrFromArgbPixels(width: Int, height: Int, argbPixels: IntArray): Result<String> = runCatching {
        require(width > 16 && height > 16 && argbPixels.size >= width * height) { "图片尺寸无效" }
        val hints = mapOf(
            DecodeHintType.CHARACTER_SET to "UTF-8",
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)
        )
        val reader = MultiFormatReader().apply { setHints(hints) }
        val fullSource = RGBLuminanceSource(width, height, argbPixels)

        runCatching { return@runCatching reader.decodeWithState(BinaryBitmap(HybridBinarizer(fullSource))).text }
            .onSuccess { return Result.success(it) }
        reader.reset()

        runCatching { return@runCatching reader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(fullSource))).text }
            .onSuccess { return Result.success(it) }
        reader.reset()

        if (fullSource.isCropSupported) {
            val cw = (width * 0.7).toInt()
            val ch = (height * 0.7).toInt()
            val cropped = fullSource.crop((width - cw) / 2, (height - ch) / 2, cw, ch)
            runCatching { return@runCatching reader.decodeWithState(BinaryBitmap(HybridBinarizer(cropped))).text }
                .onSuccess { return Result.success(it) }
            reader.reset()
        }

        val invertedPixels = IntArray(width * height) { idx ->
            val p = argbPixels[idx]
            (p and -0x1000000) or (p.inv() and 0x00FFFFFF)
        }
        val invSource = RGBLuminanceSource(width, height, invertedPixels)
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(invSource))).text
    }

    /** Android Bitmap 便捷重载：直接传入相册选中的收款码 Bitmap 解码出原始链接 */
    fun decodeQrFromBitmap(bitmap: Bitmap): Result<String> {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return decodeQrFromArgbPixels(w, h, pixels)
    }

    /**
     * 【核心步骤 1】从收款码链接或输入文本中精准提取 `qr.alipay.com/` 后面的收款码参数（如 `fkx14683e6wzxxymurum0eb`），
     * 自动剥离 `?t=1796448538698` 等查询尾巴！
     */
    fun extractPaymentCodeToken(rawInput: String): Result<String> = runCatching {
        val sanitized = rawInput
            .replace("\u2421", "")
            .replace("\u200B", "")
            .replace("␡", "")
            .trim()
        require(sanitized.isNotEmpty()) { "请输入或扫描支付宝收款码链接" }

        // 1. 若输入是已嵌套的 render.alipay.com/...qr.alipay.com%252F{token}... 或 qr.alipay.com%2F{token}
        val encodedMatch = Regex(
            """qr\.alipay\.com(?:%252F|%2F|/)([A-Za-z0-9_\-]+)""",
            RegexOption.IGNORE_CASE
        ).find(sanitized)
        if (encodedMatch != null) {
            return@runCatching encodedMatch.groupValues[1]
        }

        // 2. 若输入是标准 https://qr.alipay.com/fkx14683e6wzxxymurum0eb?t=1796448538698 或无协议头 qr.alipay.com/fkx...
        val directMatch = Regex(
            """(?:https?://)?qr\.alipay\.com/([A-Za-z0-9_\-]+)""",
            RegexOption.IGNORE_CASE
        ).find(sanitized)
        if (directMatch != null) {
            return@runCatching directMatch.groupValues[1]
        }

        // 3. 若用户直接输入或粘贴了提取好的纯参数（如 fkx14683e6wzxxymurum0eb）
        if (Regex("""^[A-Za-z0-9_\-]{6,64}$""").matches(sanitized)) {
            return@runCatching sanitized
        }

        error("无法从输入内容中提取收款码参数，请确认格式为 https://qr.alipay.com/xxxx")
    }

    /**
     * 【核心步骤 2】拼接生成第 1 步完整蓝环直达 URL：
     * - 无蓝环默认：`DEFAULT_BLUE_RING_URL_PREFIX + codeToken`
     *   -> `https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=alipay%3A%2F%2Fnfc%2Fapp%3Fid%3D10000007%26actionType%3Droute%26codeContent%3Dhttps%253A%252F%252Fqr.alipay.com%252Ffkx14683e6wzxxymurum0eb`
     * - 有蓝环商家自定义 / NFC 读取模板：支持自定义前缀、`{CODE}` 占位符、整条蓝环链接替换码值位，以及附加 `noT%` 等商家蓝环参数！
     */
    fun assembleBlueRingStep1Url(
        codeToken: String,
        templateConfig: AlipayBlueRingTemplateConfig = AlipayBlueRingTemplateConfig()
    ): String {
        val cleanToken = codeToken.trim()

        // 若商家手动指定了整条最终覆盖 URL
        if (templateConfig.customFullUrlOverride.isNotBlank()) {
            var full = ensureHttpsPrefix(templateConfig.customFullUrlOverride.trim())
            if (cleanToken.isNotBlank() && full.contains("{CODE}", ignoreCase = true)) {
                full = full.replace(Regex("""\{CODE\}""", RegexOption.IGNORE_CASE), cleanToken)
            }
            return full
        }

        require(cleanToken.isNotBlank()) { "收款码参数（如 fkx...）不能为空，请先扫码/粘贴收款码或读取实体蓝环" }

        val rawPrefix = templateConfig.prefixTemplateUrl.trim().ifBlank { DEFAULT_BLUE_RING_URL_PREFIX }
        val normalizedPrefix = ensureHttpsPrefix(rawPrefix)

        // 将提取出的收款码参数填入模板对应位置
        val baseWithToken = when {
            normalizedPrefix.contains("{CODE}", ignoreCase = true) -> {
                normalizedPrefix.replace(Regex("""\{CODE\}""", RegexOption.IGNORE_CASE), cleanToken)
            }
            else -> {
                // 若用户把一整条已含旧码值的蓝环链接粘贴进了模板框，精准替换 qr.alipay.com%252F 后的旧码值并保留其后缀
                val fullRingSplit = splitBlueRingUrlAroundToken(normalizedPrefix)
                if (fullRingSplit != null && fullRingSplit.second.isNotEmpty()) {
                    fullRingSplit.first + cleanToken + fullRingSplit.third
                } else {
                    normalizedPrefix + cleanToken
                }
            }
        }

        // 附加可选的商家蓝环尾部参数（绝不使用网页演示里破坏 scheme 嵌套层级的裸 & 拼接！）
        val ringParam = templateConfig.blueRingMerchantParam.trim()
        if (ringParam.isEmpty()) return baseWithToken

        return when {
            // 1. 从真机 NFC 实体蓝环无损读取出的原始编码后缀（如 %253FnoT%253D... 或外层 &chInfo=...），原样字节级拼接
            ringParam.startsWith("%") || ringParam.startsWith("&") || ringParam.startsWith("?") -> {
                baseWithToken + ringParam
            }
            // 2. 若商家填写的是未编码的内层参数（如 noT=xxxx），按 codeContent 双层嵌套规范编码为 %253FnoT%253Dxxxx 拼在码值之后
            ringParam.contains("=") && baseWithToken.contains("codeContent=", ignoreCase = true) -> {
                val once = URLEncoder.encode("?$ringParam", StandardCharsets.UTF_8.name())
                val twice = URLEncoder.encode(once, StandardCharsets.UTF_8.name())
                baseWithToken + twice
            }
            // 3. 若商家填写的是已单层或双层转义的 noT%253Dxxxx / noT%3Dxxxx
            ringParam.startsWith("noT%253D", ignoreCase = true) -> "$baseWithToken%253F$ringParam"
            ringParam.startsWith("noT%3D", ignoreCase = true) -> "$baseWithToken%253F${ringParam.replace("%3D", "%253D", ignoreCase = true)}"
            else -> baseWithToken + ringParam
        }
    }

    /**
     * 【核心步骤 2 + 步骤 3】一键从收款码链接/码值构建严格保序的两步写入载荷：
     * - 第 1 条记录（Record #0）：`NdefRecordModel.Url(fullRenderUlinkUrl)`
     * - 第 2 条记录（Record #1）：`NdefRecordModel.AppLaunch("com.eg.android.AlipayGphone")`
     * **顺序在构建期与写入期双重强制校验，绝对不可颠倒！**
     */
    fun buildAlipayRingFromInput(
        rawQrUrlOrCode: String,
        mode: AlipayRingEncodingMode = AlipayRingEncodingMode.OFFICIAL_BLUE_RING_ULINK_AND_AAR,
        templateConfig: AlipayBlueRingTemplateConfig = AlipayBlueRingTemplateConfig()
    ): Result<AlipayRingBuildResult> = runCatching {
        val trimmedInput = rawQrUrlOrCode.trim()
        // 支持：若用户先用 NFC 读了实体蓝环（已有原码值），且未输入新收款码，则直接沿用实体蓝环里的码值进行补全/克隆
        val extractedToken = if (trimmedInput.isNotEmpty()) {
            extractPaymentCodeToken(trimmedInput).getOrThrow()
        } else if (templateConfig.existingCodeTokenFromNfc.isNotBlank()) {
            templateConfig.existingCodeTokenFromNfc.trim()
        } else if (templateConfig.customFullUrlOverride.isNotBlank()) {
            ""
        } else {
            error("请先扫描/粘贴收款码链接（如 https://qr.alipay.com/xxxx），或用 NFC 读取已有蓝环")
        }

        val fullStep1Url = assembleBlueRingStep1Url(extractedToken, templateConfig)
        val normalizedShortQrUrl = if (extractedToken.isNotBlank()) "https://qr.alipay.com/$extractedToken" else fullStep1Url

        // 严格固定两步顺序：[0] = 完整链接 URL，[1] = 打开支付宝 com.eg.android.AlipayGphone（绝不可反！）
        val strictRecords = buildStrictOrderedAlipayRecords(fullStep1Url)
        verifyStrictAlipayRecordOrderOrThrow(strictRecords)

        val budget = NdefCapacityEstimator.estimateBudget(strictRecords)
        AlipayRingBuildResult(
            rawQrInput = trimmedInput.ifBlank { normalizedShortQrUrl },
            extractedCodeToken = extractedToken,
            extractedQrUrl = normalizedShortQrUrl,
            usedPrefixTemplate = templateConfig.prefixTemplateUrl.ifBlank { DEFAULT_BLUE_RING_URL_PREFIX },
            usedBlueRingMerchantParam = templateConfig.blueRingMerchantParam,
            generatedOuterUrlOrScheme = fullStep1Url,
            targetAppPackage = ALIPAY_PACKAGE,
            records = strictRecords,
            totalType2Bytes = budget.type2TlvTotalBytes,
            fitsNtag213 = budget.type2TlvTotalBytes <= 144,
            fitsNtag215 = budget.type2TlvTotalBytes <= 504,
            securityReminderZh = "写入顺序已锁定：① 跳转链接 -> ② 打开支付宝 ($ALIPAY_PACKAGE)；建议使用 NTAG215/216 或 M1 1K 标签写入。"
        )
    }

    /**
     * 构造严格不可颠倒的两条 NDEF 记录：
     * 步骤 1 (index 0): https://render.alipay.com/p/s/ulink/sn?...
     * 步骤 2 (index 1): android.com:pkg -> com.eg.android.AlipayGphone
     */
    fun buildStrictOrderedAlipayRecords(step1FullUrl: String): List<NdefRecordModel> {
        val normalizedUrl = ensureHttpsPrefix(step1FullUrl.trim())
        return listOf(
            NdefRecordModel.Url(normalizedUrl),
            NdefRecordModel.AppLaunch(packageName = ALIPAY_PACKAGE, customSchemeUri = null, includeAar = true)
        )
    }

    /**
     * 字节级与模型级双重顺序强校验：确保第 1 条一定是 URL 链接、第 2 条一定是 com.eg.android.AlipayGphone AAR，绝不允许写反！
     */
    fun verifyStrictAlipayRecordOrderOrThrow(records: List<NdefRecordModel>) {
        require(records.size == 2) {
            "支付宝碰一碰必须严格包含 2 个步骤记录（当前为 ${records.size} 条）：① 蓝环链接 URL + ② 打开应用 $ALIPAY_PACKAGE"
        }
        val first = records[0]
        val second = records[1]
        require(first is NdefRecordModel.Url && first.url.startsWith("https://", ignoreCase = true)) {
            "顺序错误拦截：第 1 步必须是 https://render.alipay.com/... 链接，不能把打开应用放在第 1 步！"
        }
        require(
            second is NdefRecordModel.AppLaunch &&
                second.packageName == ALIPAY_PACKAGE &&
                second.customSchemeUri.isNullOrBlank()
        ) {
            "顺序错误拦截：第 2 步必须是打开支付宝应用 ($ALIPAY_PACKAGE) AAR 记录！"
        }

        // 进一步校验编码后的底层原始 NDEF 记录帧头顺序（Record[0]: MB=1, TNF=0x01 "U"; Record[1]: ME=1, TNF=0x04 "android.com:pkg"）
        val rawRecords = NdefCodec.decodeRawMessage(NdefCodec.encodeModelsToNdefBytes(records))
        require(rawRecords.size == 2) { "底层 NDEF 编码记录数异常 (${rawRecords.size})" }
        require(rawRecords[0].tnf == NdefCodec.TNF_WELL_KNOWN && String(rawRecords[0].type, StandardCharsets.US_ASCII) == "U") {
            "底层 NDEF 顺序校验失败：第 1 帧不是标准 URI 记录"
        }
        require(
            rawRecords[1].tnf == NdefCodec.TNF_EXTERNAL_TYPE &&
                String(rawRecords[1].type, StandardCharsets.US_ASCII) == "android.com:pkg" &&
                String(rawRecords[1].payload, StandardCharsets.UTF_8) == ALIPAY_PACKAGE
        ) {
            "底层 NDEF 顺序校验失败：第 2 帧不是 $ALIPAY_PACKAGE AAR 记录"
        }
    }

    /**
     * 【NFC 直接读取实体蓝环 / 半成品标签并提取商家模板与补充信息】
     * 支持场景：
     * 1. 用户是商家、手头有官方实体小蓝环：手机或外接读卡器 NFC 贴一下实体蓝环，无损提取出该蓝环的「前缀模板 + 原有码值 + noT% 等商家专属参数」，
     *    既可直接替换为新收款码写入多张贴纸，也可原样补全克隆；
     * 2. 用户手头有一张只写了裸 `https://qr.alipay.com/fkx...` 或缺了 `com.eg.android.AlipayGphone`、或顺序写反了的半成品卡：
     *    NFC 读取后自动提取码值并补齐为标准严格顺序双记录！
     */
    fun extractTemplateFromPhysicalBlueRing(records: List<NdefRecordModel>): Result<AlipayBlueRingTemplateConfig> = runCatching {
        require(records.isNotEmpty()) { "读取到的 NFC 卡片为空标签，未包含可提取的蓝环或收款码数据" }
        val info = inspectExistingAlipayRing(records)
        if (info != null) {
            return@runCatching AlipayBlueRingTemplateConfig(
                prefixTemplateUrl = info.extractedPrefixTemplate.ifBlank { DEFAULT_BLUE_RING_URL_PREFIX },
                blueRingMerchantParam = info.extractedBlueRingMerchantParam,
                existingCodeTokenFromNfc = info.extractedCodeToken,
                customFullUrlOverride = if (info.extractedCodeToken.isBlank() && info.rawOuterUrl.startsWith("https://render.alipay.com", true)) {
                    info.rawOuterUrl
                } else "",
                sourceDescriptionZh = if (info.extractedBlueRingMerchantParam.isNotBlank()) {
                    "已从 NFC 实体蓝环提取商家专属参数 (${info.extractedBlueRingMerchantParam.take(24)}...)"
                } else {
                    "已从 NFC 标签提取蓝环配置"
                }
            )
        }

        // 兼容：若贴的是一张只写了普通收款码 https://qr.alipay.com/fkx... 的旧贴纸，自动提取码值并套用默认蓝环模板补齐！
        val rawUrl = records.firstNotNullOfOrNull { rec ->
            when (rec) {
                is NdefRecordModel.Url -> rec.url
                is NdefRecordModel.CustomLocationUri -> rec.uri
                else -> null
            }
        } ?: error("该卡片中未发现支付宝蓝环链接或 qr.alipay.com 收款码")

        val token = extractPaymentCodeToken(rawUrl).getOrThrow()
        AlipayBlueRingTemplateConfig(
            prefixTemplateUrl = DEFAULT_BLUE_RING_URL_PREFIX,
            blueRingMerchantParam = "",
            existingCodeTokenFromNfc = token,
            sourceDescriptionZh = "已从旧 NFC 标签提取收款码 ($token) 并自动补充蓝环模板与支付宝启动项"
        )
    }

    /** 反向解析已有的支付宝「小蓝环」标签：无损拆分前缀模板、收款码 token、尾部蓝环商家参数，并检查两步顺序是否正确 */
    fun inspectExistingAlipayRing(records: List<NdefRecordModel>): DecodedAlipayRingInfo? {
        val hasAar = records.any { it is NdefRecordModel.AppLaunch && it.packageName == ALIPAY_PACKAGE }
        val urlIndex = records.indexOfFirst { rec ->
            when (rec) {
                is NdefRecordModel.Url -> rec.url.contains("alipay.com", ignoreCase = true)
                is NdefRecordModel.AppLaunch -> rec.customSchemeUri?.contains("alipay", ignoreCase = true) == true
                is NdefRecordModel.CustomLocationUri -> rec.uri.contains("alipay", ignoreCase = true)
                else -> false
            }
        }
        if (urlIndex < 0) return null
        val aarIndex = records.indexOfFirst {
            it is NdefRecordModel.AppLaunch && it.packageName == ALIPAY_PACKAGE && it.customSchemeUri.isNullOrBlank()
        }

        val urlCandidate = when (val rec = records[urlIndex]) {
            is NdefRecordModel.Url -> rec.url
            is NdefRecordModel.AppLaunch -> rec.customSchemeUri.orEmpty()
            is NdefRecordModel.CustomLocationUri -> rec.uri
            else -> return null
        }

        // 无损切分前缀 / token / 商家后缀（如 %253FnoT%253D...）；若原卡只是裸 qr.alipay.com 则自动升级套用默认 render.alipay.com 模板！
        val split = splitBlueRingUrlAroundToken(urlCandidate)
        val isWrappedRenderUrl = urlCandidate.contains("render.alipay.com", ignoreCase = true)
        val prefixTemplate = if (isWrappedRenderUrl && split != null) split.first else DEFAULT_BLUE_RING_URL_PREFIX
        val token = split?.second.orEmpty()
        val merchantSuffix = if (isWrappedRenderUrl) split?.third.orEmpty() else ""

        val innerScheme = if (urlCandidate.contains("scheme=", ignoreCase = true)) {
            val rawParam = urlCandidate.substringAfter("scheme=").substringBefore("&")
            runCatching { URLDecoder.decode(rawParam, StandardCharsets.UTF_8.name()) }.getOrDefault(rawParam)
        } else if (urlCandidate.startsWith("alipay", ignoreCase = true)) {
            urlCandidate
        } else if (urlCandidate.contains("qr.alipay.com", ignoreCase = true)) {
            urlCandidate
        } else return null

        val idVal = Regex("[?&]id=([^&]+)").find(innerScheme)?.groupValues?.getOrNull(1).orEmpty()
        val actVal = Regex("[?&]actionType=([^&]+)").find(innerScheme)?.groupValues?.getOrNull(1).orEmpty()
        val codeRaw = Regex("[?&]codeContent=([^&]+)").find(innerScheme)?.groupValues?.getOrNull(1).orEmpty()
        val decodedCode = if (codeRaw.isNotBlank()) {
            runCatching { URLDecoder.decode(codeRaw, StandardCharsets.UTF_8.name()) }.getOrDefault(codeRaw)
        } else innerScheme

        val strictOrderOk = records.size == 2 && urlIndex == 0 && aarIndex == 1
        return DecodedAlipayRingInfo(
            appId = idVal,
            actionType = actVal,
            innerCodeContentUrl = decodedCode,
            extractedCodeToken = token,
            extractedPrefixTemplate = prefixTemplate,
            extractedBlueRingMerchantParam = merchantSuffix,
            rawOuterUrl = urlCandidate,
            hasAlipayAar = hasAar,
            isStrictOrderValid = strictOrderOk
        )
    }

    /**
     * 真机原生硬件级一站式写入支付宝碰一碰标签（100% 基于 Android `android.nfc.tech.*` 与外接硬件射频通道，绝不使用任何 Web NFC 网页接口）：
     * - 写入前与写入后双重执行 `verifyStrictAlipayRecordOrderOrThrow` + 底层字节级回读比对（`verifiedMatch` 必须为 true，否则立即报错！）；
     * - 完美支持真机 NTAG215/216（含原厂 `01 03` Lock Control TLV 芯片）、Type-4 CPU 标签、外接读卡器及空白 M1 卡单次射频会话原子 MAD+TLV 烧录！
     */
    fun writeAlipayTouchTagSafely(
        targetTag: TagHandle,
        buildResult: AlipayRingBuildResult,
        lockPolicy: AlipayTagLockPolicy = AlipayTagLockPolicy.LEAVE_UNLOCKED,
        password4BytesIfNeeded: ByteArray = ByteArray(4),
        ndefOps: NdefOperationsEngine = NdefOperationsEngine(),
        ultralightEngine: UltralightNtagEngine = UltralightNtagEngine(),
        mifareEngine: MifareClassicEngine = MifareClassicEngine(),
        userConfiguredM1KeyHex: String = ""
    ): Result<String> = runCatching {
        // 1. 若为支付宝专属模式，写入前强制校验两步顺序未被打乱；若为微信/通用小程序 Scheme，校验非空即可
        if (buildResult.targetAppPackage == ALIPAY_PACKAGE &&
            buildResult.records.firstOrNull().let { it is NdefRecordModel.Url && it.url.startsWith("https://", true) }
        ) {
            verifyStrictAlipayRecordOrderOrThrow(buildResult.records)
        } else {
            require(buildResult.records.isNotEmpty()) { "待写小程序或协议记录不能为空" }
        }

        // 2. 通过原生 Android NFC / 外接硬件通道写入并强制执行字节级回读一致性校验！
        val lockPermanent = lockPolicy == AlipayTagLockPolicy.PERMANENT_READ_ONLY
        val writeRes = ndefOps.writeRecordsWithVerification(
            tag = targetTag,
            records = buildResult.records,
            verifyAfterWrite = true,
            lockReadOnlyAfterWrite = lockPermanent,
            userMifareCurrentKeyHex = userConfiguredM1KeyHex
        ).getOrThrow()
        require(writeRes.verifiedMatch) {
            "高危拦截：卡片回读数据与待写入的支付宝碰一碰双记录不一致，请贴稳卡片在手机 NFC 天线区后重试！"
        }

        val lockMsg = when (lockPolicy) {
            AlipayTagLockPolicy.PASSWORD_WRITE_LOCK -> {
                if (targetTag.mifareUltralight() != null) {
                    ultralightEngine.configureNtagPassword(
                        tag = targetTag,
                        password4Bytes = password4BytesIfNeeded,
                        protectBothReadAndWrite = false,
                        startProtectedPage = 4
                    ).fold(
                        onSuccess = { "，并已启用 NTAG 防篡改写保护密码锁" },
                        onFailure = { "（当前卡型不支持 NTAG 密码锁）" }
                    )
                } else "（M1/手环卡可使用自定义 Key B 保护扇区）"
            }
            AlipayTagLockPolicy.PERMANENT_READ_ONLY -> "，并已永久锁定为硬件只读状态"
            AlipayTagLockPolicy.LEAVE_UNLOCKED -> ""
        }

        "支付宝碰一碰原生射频写入并回读校验成功（共 ${writeRes.bytesWritten} 字节，严格按 ① 蓝环链接 -> ② $ALIPAY_PACKAGE 顺序落盘）$lockMsg"
    }

    private fun ensureHttpsPrefix(url: String): String = when {
        url.startsWith("https://", ignoreCase = true) -> "https://" + url.substring(8)
        url.startsWith("http://", ignoreCase = true) -> "https://" + url.substring(7)
        else -> "https://$url"
    }

    /**
     * 将包含 `qr.alipay.com%252F`（或 `%2F` / `/`）的蓝环链接无损拆分为：
     * Triple(前缀含斜杠转义, 收款码token, 尾部蓝环商家参数如 %253FnoT%253D...)
     */
    internal fun splitBlueRingUrlAroundToken(url: String): Triple<String, String, String>? {
        val regex = Regex("""^(.*?qr\.alipay\.com(?:%252F|%2F|/))([A-Za-z0-9_\-]*)(.*)$""", RegexOption.IGNORE_CASE)
        val m = regex.find(url.trim()) ?: return null
        return Triple(m.groupValues[1], m.groupValues[2], m.groupValues[3])
    }

    /** 标准双层嵌套 `render.alipay.com/p/s/ulink/{route}` 封装器（1:1 对齐支付宝碰一下小蓝环 & NFC Tools PRO 协议） */
    fun wrapCodeContentIntoUlink(route: String, targetContentUrlOrScheme: String): String {
        val encOnce = URLEncoder.encode(targetContentUrlOrScheme.trim(), StandardCharsets.UTF_8.name())
        val innerScheme = "alipay://nfc/app?id=10000007&actionType=route&codeContent=$encOnce"
        val encScheme = URLEncoder.encode(innerScheme, StandardCharsets.UTF_8.name())
        return "https://render.alipay.com/p/s/ulink/$route?s=dc&scheme=$encScheme"
    }

    /** 将完整的 `alipays://...` 或 `alipay://...` 协议包装进 `render.alipay.com/p/s/ulink/{route}` */
    fun wrapRawSchemeIntoUlink(route: String, alipayScheme: String): String {
        val encScheme = URLEncoder.encode(alipayScheme.trim(), StandardCharsets.UTF_8.name())
        return "https://render.alipay.com/p/s/ulink/$route?s=dc&scheme=$encScheme"
    }

    /**
     * 【红包码专属构建器 (`ulink/nrps` + `?noT=ntagtqp`)】
     * - 自动校验 23 位实体纸质红包码 (`qr.alipay.com/[a-z0-9]{23}`) vs 30 位电子红包码；
     * - 对 30 位虚拟红包码给出明确风险提示（支付宝 `nrps` 碰一下通道仅识别随官方贴纸附赠的 23 位纸质红包码）。
     */
    fun buildRedPacketRingFromInput(rawRedPacketQrOrCode: String): Result<AlipayRingBuildResult> = runCatching {
        val token = extractPaymentCodeToken(rawRedPacketQrOrCode).getOrThrow()
        val warning = when {
            token.length == 30 ->
                "⚠️ 检测到 30 位电子虚拟红包码 ($token)：支付宝碰一下红包通道 (ulink/nrps) 通常仅支持官方物料附赠的 23 位纸质红包码，虚拟红包码碰卡可能提示无效。"
            token.length != 23 ->
                "提示：标准纸质红包码长度通常为 23 位小写字母+数字（当前识别长度 ${token.length} 位），请确认提取自纸质红包二维码。"
            else -> null
        }
        val innerTarget = "https://qr.alipay.com/$token?noT=ntagtqp"
        val step1Url = wrapCodeContentIntoUlink("nrps", innerTarget)
        val records = buildStrictOrderedAlipayRecords(step1Url)
        verifyStrictAlipayRecordOrderOrThrow(records)
        val budget = NdefCapacityEstimator.estimateBudget(records)
        AlipayRingBuildResult(
            rawQrInput = rawRedPacketQrOrCode.trim(),
            extractedCodeToken = token,
            extractedQrUrl = "https://qr.alipay.com/$token",
            usedPrefixTemplate = "https://render.alipay.com/p/s/ulink/nrps?s=dc&scheme=...",
            usedBlueRingMerchantParam = "?noT=ntagtqp",
            generatedOuterUrlOrScheme = step1Url,
            targetAppPackage = ALIPAY_PACKAGE,
            records = records,
            totalType2Bytes = budget.type2TlvTotalBytes,
            fitsNtag213 = budget.type2TlvTotalBytes <= 144,
            fitsNtag215 = budget.type2TlvTotalBytes <= 504,
            securityReminderZh = "已按红包码专属通道 (ulink/nrps + ?noT=ntagtqp) 生成双记录标签！可单独烧录一张红包贴，或配合收款贴组成「先领红包再付款」双码台卡。",
            sceneType = AlipayTouchSceneType.RED_PACKET,
            validationWarningZh = warning
        )
    }

    /**
     * 【碰一下支付构建器（带 `noT=ntagtqp` 开关）】
     * - `includeNotTag = true`：附带 `?noT=ntagtqp`（适合已开通碰一下收款权益的用户/商家）；
     * - `includeNotTag = false`：去除碰一下标识（适合未申请碰一下的普通个人收钱码，一碰稳定跳转普通收银台）。
     */
    fun buildTapPaymentWithOption(
        rawPaymentQrOrCode: String,
        includeNotTag: Boolean = true
    ): Result<AlipayRingBuildResult> = runCatching {
        val token = extractPaymentCodeToken(rawPaymentQrOrCode).getOrThrow()
        val innerTarget = if (includeNotTag) "https://qr.alipay.com/$token?noT=ntagtqp" else "https://qr.alipay.com/$token"
        val step1Url = wrapCodeContentIntoUlink("sn", innerTarget)
        val records = buildStrictOrderedAlipayRecords(step1Url)
        verifyStrictAlipayRecordOrderOrThrow(records)
        val budget = NdefCapacityEstimator.estimateBudget(records)
        AlipayRingBuildResult(
            rawQrInput = rawPaymentQrOrCode.trim(),
            extractedCodeToken = token,
            extractedQrUrl = "https://qr.alipay.com/$token",
            usedPrefixTemplate = DEFAULT_BLUE_RING_URL_PREFIX,
            usedBlueRingMerchantParam = if (includeNotTag) "?noT=ntagtqp" else "",
            generatedOuterUrlOrScheme = step1Url,
            targetAppPackage = ALIPAY_PACKAGE,
            records = records,
            totalType2Bytes = budget.type2TlvTotalBytes,
            fitsNtag213 = budget.type2TlvTotalBytes <= 144,
            fitsNtag215 = budget.type2TlvTotalBytes <= 504,
            securityReminderZh = if (includeNotTag) {
                "已附带碰一下标识 (?noT=ntagtqp)；若未开通官方碰一下服务导致报错，可勾选「去除碰一下标识」重试。"
            } else {
                "已去除碰一下标识，兼容任意个人收钱码一碰直达付款页。"
            },
            sceneType = AlipayTouchSceneType.TAP_PAYMENT
        )
    }

    /**
     * 【支付宝账号二维码跳转 & 碰一下直接加好友】
     * - 模式 A（扫码或粘贴支付宝「我的二维码名片」链接，如 `https://qr.alipay.com/...` 或 `https://u.alipay.com/...`）：
     *   通过 `ulink/sn` 路由碰一下直接打开对方支付宝个人主页/添加好友页；
     * - 模式 B（输入 16 位 `2088...` UserId + 登录账号手机号/邮箱）：
     *   生成 `alipays://platformapi/startapp?appId=20000186&actionType=addfriend&userId=...&loginId=...&source=by_f_v&alert=true`
     *   封装进 `ulink/sn` + `com.eg.android.AlipayGphone`，一碰直接发起加好友（若对方关闭加好友验证则秒加成功）！
     */
    fun buildAccountOrAddFriendRing(
        qrOrProfileLink: String = "",
        directUserId2088: String = "",
        directLoginId: String = ""
    ): Result<AlipayRingBuildResult> = runCatching {
        val cleanUid = directUserId2088.trim()
        val cleanLogin = directLoginId.trim()
        val cleanLink = qrOrProfileLink.trim()

        val (step1Url, tokenSummary, shortDisplay) = if (cleanUid.isNotBlank()) {
            require(cleanUid.matches(Regex("""^2088\d{12}$"""))) {
                "支付宝 UserId (PID) 应为 2088 开头的 16 位纯数字（当前：$cleanUid）；若不清楚 PID，可直接用上方扫码扫您的支付宝个人名片二维码！"
            }
            val loginParam = if (cleanLogin.isNotBlank()) "&loginId=${URLEncoder.encode(cleanLogin, "UTF-8")}" else ""
            val addFriendScheme = "alipays://platformapi/startapp?appId=20000186&actionType=addfriend&userId=$cleanUid$loginParam&source=by_f_v&alert=true"
            Triple(
                wrapRawSchemeIntoUlink("sn", addFriendScheme),
                "UID:$cleanUid",
                addFriendScheme
            )
        } else {
            require(cleanLink.isNotBlank()) { "请扫描/粘贴您的支付宝个人二维码链接，或填写 2088 开头的 UserId" }
            val normalizedUrl = if (cleanLink.startsWith("http", true) || cleanLink.startsWith("alipay", true)) {
                cleanLink
            } else {
                "https://qr.alipay.com/$cleanLink"
            }
            val shortLabel = extractPaymentCodeToken(normalizedUrl).getOrDefault(normalizedUrl.takeLast(18))
            Triple(
                wrapCodeContentIntoUlink("sn", normalizedUrl),
                shortLabel,
                normalizedUrl
            )
        }

        val records = buildStrictOrderedAlipayRecords(step1Url)
        verifyStrictAlipayRecordOrderOrThrow(records)
        val budget = NdefCapacityEstimator.estimateBudget(records)
        AlipayRingBuildResult(
            rawQrInput = cleanLink.ifBlank { cleanUid },
            extractedCodeToken = tokenSummary,
            extractedQrUrl = shortDisplay,
            usedPrefixTemplate = "https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=...",
            usedBlueRingMerchantParam = "",
            generatedOuterUrlOrScheme = step1Url,
            targetAppPackage = ALIPAY_PACKAGE,
            records = records,
            totalType2Bytes = budget.type2TlvTotalBytes,
            fitsNtag213 = budget.type2TlvTotalBytes <= 144,
            fitsNtag215 = budget.type2TlvTotalBytes <= 504,
            securityReminderZh = "已生成支付宝账号名片 / 直接加好友碰一下标签（关闭支付宝隐私设置中的「加我为朋友时需要验证」即可碰一下免验证秒加好友）。",
            sceneType = AlipayTouchSceneType.ACCOUNT_QR_OR_ADD_FRIEND
        )
    }

    /**
     * 【碰一下取快递 (`EXPRESS_PICKUP`)】
     * - 若用户用 NFC 读取了菜鸟驿站/丰巢/兔喜蓝环或扫了柜机取件二维码链接，原样无损封装至 `ulink/dc0`；
     * - 若留空一键制作通用家门/玄关贴纸，默认直达支付宝「菜鸟裹裹查件与取件身份码」小程序 (`appId=2019010862863929`)！
     */
    fun buildExpressPickupRing(stationUrlOrScheme: String = ""): Result<AlipayRingBuildResult> = runCatching {
        val trimmed = stationUrlOrScheme.trim()
        val (step1Url, tokenLabel, innerSummary) = when {
            trimmed.startsWith("https://render.alipay.com/p/s/ulink/", ignoreCase = true) ->
                Triple(trimmed, "驿站实体蓝环克隆", trimmed)
            trimmed.startsWith("alipay", ignoreCase = true) ->
                Triple(wrapRawSchemeIntoUlink("dc0", trimmed), "快递取件Scheme", trimmed)
            trimmed.isNotBlank() -> {
                val url = ensureHttpsPrefix(trimmed)
                Triple(wrapCodeContentIntoUlink("dc0", url), "驿站取件专贴", url)
            }
            else -> {
                val cainiaoScheme = "alipays://platformapi/startapp?appId=2019010862863929"
                Triple(wrapRawSchemeIntoUlink("dc0", cainiaoScheme), "菜鸟取件身份码", cainiaoScheme)
            }
        }
        val records = buildStrictOrderedAlipayRecords(step1Url)
        verifyStrictAlipayRecordOrderOrThrow(records)
        val budget = NdefCapacityEstimator.estimateBudget(records)
        AlipayRingBuildResult(
            rawQrInput = trimmed.ifBlank { "菜鸟裹裹通用取件身份码" },
            extractedCodeToken = tokenLabel,
            extractedQrUrl = innerSummary,
            usedPrefixTemplate = "https://render.alipay.com/p/s/ulink/dc0?s=dc&scheme=...",
            usedBlueRingMerchantParam = "",
            generatedOuterUrlOrScheme = step1Url,
            targetAppPackage = ALIPAY_PACKAGE,
            records = records,
            totalType2Bytes = budget.type2TlvTotalBytes,
            fitsNtag213 = budget.type2TlvTotalBytes <= 144,
            fitsNtag215 = budget.type2TlvTotalBytes <= 504,
            securityReminderZh = "已生成「碰一下取快递」标签：支持驿站实体小蓝环克隆或一碰秒开菜鸟待取包裹与取件码。",
            sceneType = AlipayTouchSceneType.EXPRESS_PICKUP
        )
    }

    /**
     * 【碰一下点餐 (`FOOD_ORDERING` - 官方 `ulink/dc0` 通道)】
     * 将餐厅桌贴二维码解析出的点餐链接（美团/饿了么/支付宝扫码点单/收银系统桌码 URL）通过 `dc0` 通道生成碰一下桌贴。
     */
    fun buildFoodOrderingRing(tableOrderQrUrl: String, tableRemark: String = ""): Result<AlipayRingBuildResult> = runCatching {
        val trimmed = tableOrderQrUrl.trim()
        require(trimmed.isNotBlank()) { "请扫描或粘贴餐桌点餐二维码链接" }
        val step1Url = when {
            trimmed.startsWith("https://render.alipay.com/p/s/ulink/", ignoreCase = true) -> trimmed
            trimmed.startsWith("alipay", ignoreCase = true) -> wrapRawSchemeIntoUlink("dc0", trimmed)
            else -> wrapCodeContentIntoUlink("dc0", ensureHttpsPrefix(trimmed))
        }
        val records = buildStrictOrderedAlipayRecords(step1Url)
        verifyStrictAlipayRecordOrderOrThrow(records)
        val budget = NdefCapacityEstimator.estimateBudget(records)
        val label = if (tableRemark.isNotBlank()) "桌号:${tableRemark.trim()}" else "扫码点餐桌贴"
        AlipayRingBuildResult(
            rawQrInput = trimmed,
            extractedCodeToken = label,
            extractedQrUrl = trimmed,
            usedPrefixTemplate = "https://render.alipay.com/p/s/ulink/dc0?s=dc&scheme=...",
            usedBlueRingMerchantParam = "",
            generatedOuterUrlOrScheme = step1Url,
            targetAppPackage = ALIPAY_PACKAGE,
            records = records,
            totalType2Bytes = budget.type2TlvTotalBytes,
            fitsNtag213 = budget.type2TlvTotalBytes <= 144,
            fitsNtag215 = budget.type2TlvTotalBytes <= 504,
            securityReminderZh = "已使用官方点餐通道 (ulink/dc0) 封装点餐桌码，顾客手机解锁碰一下直接进入对应桌号点单页！",
            sceneType = AlipayTouchSceneType.FOOD_ORDERING
        )
    }

    /**
     * 【碰一下打开小程序 (`MINI_PROGRAM` - Scheme 协议引擎)】
     * 支持：
     * 1) 支付宝小程序：填写 16 位 `appId` + 可选页面路径 `page` + 可选启动参数 `query`，或直接粘贴 `alipays://platformapi/startapp?...`；
     * 2) 微信小程序：粘贴 `weixin://dl/business/?t=...` URL Scheme 或 `#小程序://...` / `https://wxaurl.cn/...` 短链；
     * 3) 任意第三方 App 小程序 / 自定义 Scheme + 可选包名 AAR。
     */
    fun buildMiniProgramTag(
        platform: MiniProgramPlatformType,
        appIdOrRawScheme: String,
        pagePath: String = "",
        queryParams: String = "",
        customPackageOverride: String = ""
    ): Result<AlipayRingBuildResult> = runCatching {
        val raw = appIdOrRawScheme.trim()
        require(raw.isNotBlank()) { "请输入小程序 AppId 或完整 URL Scheme 链接" }

        when (platform) {
            MiniProgramPlatformType.ALIPAY_MINI_APP -> {
                val alipayScheme = if (raw.startsWith("alipay", ignoreCase = true)) {
                    raw
                } else if (raw.startsWith("http", ignoreCase = true)) {
                    return@runCatching buildFoodOrderingRing(raw, "支付宝小程序").getOrThrow()
                        .copy(sceneType = AlipayTouchSceneType.MINI_PROGRAM)
                } else {
                    buildString {
                        append("alipays://platformapi/startapp?appId=")
                        append(URLEncoder.encode(raw, "UTF-8"))
                        if (pagePath.isNotBlank()) {
                            append("&page=")
                            append(URLEncoder.encode(pagePath.trim(), "UTF-8"))
                        }
                        if (queryParams.isNotBlank()) {
                            append("&query=")
                            append(URLEncoder.encode(queryParams.trim(), "UTF-8"))
                        }
                    }
                }
                val ulinkUrl = wrapRawSchemeIntoUlink("dc0", alipayScheme)
                val records = buildStrictOrderedAlipayRecords(ulinkUrl)
                verifyStrictAlipayRecordOrderOrThrow(records)
                val budget = NdefCapacityEstimator.estimateBudget(records)
                AlipayRingBuildResult(
                    rawQrInput = alipayScheme,
                    extractedCodeToken = "小程序:${raw.take(18)}",
                    extractedQrUrl = alipayScheme,
                    usedPrefixTemplate = "https://render.alipay.com/p/s/ulink/dc0?s=dc&scheme=...",
                    usedBlueRingMerchantParam = "",
                    generatedOuterUrlOrScheme = ulinkUrl,
                    targetAppPackage = ALIPAY_PACKAGE,
                    records = records,
                    totalType2Bytes = budget.type2TlvTotalBytes,
                    fitsNtag213 = budget.type2TlvTotalBytes <= 144,
                    fitsNtag215 = budget.type2TlvTotalBytes <= 504,
                    securityReminderZh = "已生成支付宝小程序碰一下标签（ulink + AAR 双保险，兼容安卓/鸿蒙/iOS）",
                    sceneType = AlipayTouchSceneType.MINI_PROGRAM
                )
            }
            MiniProgramPlatformType.WECHAT_MINI_APP, MiniProgramPlatformType.CUSTOM_SCHEME_MINI_APP -> {
                val pkg = customPackageOverride.trim().ifBlank { platform.packageName }
                val records = buildList {
                    if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
                        add(NdefRecordModel.Url(raw))
                        if (pkg.isNotBlank()) add(NdefRecordModel.AppLaunch(pkg, includeAar = true))
                    } else {
                        add(NdefRecordModel.AppLaunch(packageName = pkg, customSchemeUri = raw, includeAar = pkg.isNotBlank()))
                    }
                }
                val budget = NdefCapacityEstimator.estimateBudget(records)
                AlipayRingBuildResult(
                    rawQrInput = raw,
                    extractedCodeToken = platform.labelZh.substringBefore(" "),
                    extractedQrUrl = raw,
                    usedPrefixTemplate = "URI Scheme + AAR",
                    usedBlueRingMerchantParam = "",
                    generatedOuterUrlOrScheme = raw,
                    targetAppPackage = pkg.ifBlank { "系统协议分发" },
                    records = records,
                    totalType2Bytes = budget.type2TlvTotalBytes,
                    fitsNtag213 = budget.type2TlvTotalBytes <= 144,
                    fitsNtag215 = budget.type2TlvTotalBytes <= 504,
                    securityReminderZh = "已生成小程序 URL Scheme 直达标签（总计 ${budget.type2TlvTotalBytes} 字节）",
                    sceneType = AlipayTouchSceneType.MINI_PROGRAM
                )
            }
        }
    }

    /**
     * 导出兼容第三方 **NFC Tools PRO** 的 `.json` 配置文件（支持导出单个码或像 AliPayNfcTagGenerator 一样同时导出 `[收款码, 红包码]` 双码数组！）
     */
    fun exportNfcToolsProProfileJson(builds: List<AlipayRingBuildResult>): String {
        require(builds.isNotEmpty()) { "至少需要 1 个已构建标签才可导出" }
        val dateFmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        val nowStr = dateFmt.format(java.util.Date())
        val itemsJson = builds.map { b ->
            val cleanStripHttps = b.generatedOuterUrlOrScheme.removePrefix("https://").removePrefix("http://")
            val name = "${b.sceneType.titleZh}_${b.extractedCodeToken.take(10)}"
            """{"tag":{"profile":{"name":"$name","date":"$nowStr","length":2,"size":${b.totalType2Bytes},"data":[{"requestType":"2","field1":"$cleanStripHttps","field2":"1"},{"requestType":"3","field1":"${b.targetAppPackage}"}]}}}"""
        }
        return if (itemsJson.size == 1) itemsJson.first() else "[${itemsJson.joinToString(",")}]"
    }
}
