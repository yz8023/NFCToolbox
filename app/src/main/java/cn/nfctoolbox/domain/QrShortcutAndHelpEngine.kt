package cn.nfctoolbox.domain

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Color
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.WifiAuthType
import cn.nfctoolbox.model.WifiEncryptionType
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * F12：将任意 NFC 写入内容同步生成标准二维码 / Code128 条形码备份（同时支持 Android Bitmap 与纯文本矢量 SVG）
 */
object QrBarcodeGenerator {

    /** 将 NDEF 记录模型智能转换为通用扫码器可直接识别的标准载荷（如 WIFI:T:WPA;S:... / BEGIN:VCARD / URL） */
    fun ndefModelToQrPayload(model: NdefRecordModel): String = when (model) {
        is NdefRecordModel.WifiNetwork -> {
            val auth = when {
                model.authType == WifiAuthType.OPEN -> "nopass"
                model.encryptionType == WifiEncryptionType.WEP || model.authType == WifiAuthType.SHARED -> "WEP"
                else -> "WPA"
            }
            "WIFI:T:$auth;S:${escapeWifi(model.ssid)};P:${escapeWifi(model.password)};H:${model.isHidden};;"
        }
        is NdefRecordModel.ContactVCard -> buildString {
            appendLine("BEGIN:VCARD")
            appendLine("VERSION:3.0")
            appendLine("FN:${model.fullName}")
            if (model.phone.isNotBlank()) appendLine("TEL:${model.phone}")
            if (model.organization.isNotBlank()) appendLine("ORG:${model.organization}")
            if (model.email.isNotBlank()) appendLine("EMAIL:${model.email}")
            append("END:VCARD")
        }
        is NdefRecordModel.Url -> model.url
        is NdefRecordModel.PhoneCall -> "tel:${model.phoneNumber}"
        is NdefRecordModel.Sms -> "SMSTO:${model.phoneNumber}:${model.message}"
        is NdefRecordModel.Email -> "mailto:${model.to}?subject=${model.subject}&body=${model.body}"
        is NdefRecordModel.GeoLocation -> "geo:${model.latitude},${model.longitude}"
        is NdefRecordModel.PlainText -> model.text
        is NdefRecordModel.AppLaunch -> model.fallbackDownloadUrl?.takeIf { it.isNotBlank() }
            ?: model.customSchemeUri?.takeIf { it.isNotBlank() }
            ?: "market://details?id=${model.packageName}"
        else -> model.summaryZh
    }

    /** 生成纯矢量 SVG 字符串（不依赖 Android UI 渲染管线，方便导出备份文件或单测校验） */
    fun generateQrSvg(content: String, sizePx: Int = 360): String {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2
        )
        val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        val w = matrix.width
        val h = matrix.height
        val sb = StringBuilder()
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $w $h" width="$sizePx" height="$sizePx" shape-rendering="crispEdges">""")
        sb.append("""<rect width="100%" height="100%" fill="#FFFFFF"/>""")
        sb.append("""<path fill="#000000" d="""")
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (matrix.get(x, y)) sb.append("M$x,${y}h1v1h-1z")
            }
        }
        sb.append(""""/></svg>""")
        return sb.toString()
    }

    /** 生成纯矢量一维 Code128 条形码 SVG 字符串 */
    fun generateCode128Svg(content: String, widthPx: Int = 420, heightPx: Int = 120): String {
        val hints = mapOf(EncodeHintType.MARGIN to 2)
        val matrix = MultiFormatWriter().encode(content, BarcodeFormat.CODE_128, 0, 0, hints)
        val w = matrix.width
        val h = matrix.height.coerceAtLeast(40)
        val sb = StringBuilder()
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $w $h" width="$widthPx" height="$heightPx" shape-rendering="crispEdges">""")
        sb.append("""<rect width="100%" height="100%" fill="#FFFFFF"/>""")
        sb.append("""<path fill="#000000" d="""")
        for (x in 0 until w) {
            if (matrix.get(x, 0)) sb.append("M$x,0h1v${h}h-1z")
        }
        sb.append(""""/></svg>""")
        return sb.toString()
    }

    /** 生成 Android Bitmap（支持 QR_CODE 与 CODE_128 一维条码） */
    fun generateBitmap(content: String, format: BarcodeFormat = BarcodeFormat.QR_CODE, width: Int = 512, height: Int = 512): Bitmap {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 2
        )
        val matrix = MultiFormatWriter().encode(content, format, width, height, hints)
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    private fun escapeWifi(s: String): String =
        s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")
}

/** F10：桌面快捷方式动态注册与固定到桌面助手 */
object ShortcutHelper {
    fun requestPinFeatureShortcut(context: Context, featureId: String, labelZh: String): Boolean {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        val launchIntent = Intent(Intent.ACTION_VIEW)
            .setClassName(context.packageName, "cn.nfctoolbox.presentation.MainActivity")
            .putExtra("shortcut_target", featureId)
        val info = ShortcutInfo.Builder(context, "pin_$featureId")
            .setShortLabel(labelZh)
            .setLongLabel("打开 NFC 万能工具箱 - $labelZh")
            .setIntent(launchIntent)
            .build()
        return sm.requestPinShortcut(info, null)
    }
}

/** F15：中文帮助文档、常见协议科普与法律合规提示知识库 */
data class HelpArticle(val id: String, val categoryZh: String, val titleZh: String, val contentMarkdownZh: String)

object HelpKnowledgeBase {
    val ARTICLES = listOf(
        HelpArticle(
            id = "legal_compliance",
            categoryZh = "法律与合规必读",
            titleZh = "使用边界与数据隐私声明",
            contentMarkdownZh = """
                1. **合法授权原则**：本工具仅限用于您本人享有合法所有权或已取得物业/管理方明确授权的卡片备份、物联网快捷指令、音乐唱片及设备互联。严禁用于未授权门禁、考勤、消费储值卡或涉密证件的复制与改写。
                2. **不内置破解字典**：加密 Mifare Classic 卡片需要您已知扇区密钥或自行导入合法密钥本，App 绝不内置暴力破解词典。
                3. **100% 本地隐私**：所有读取历史、扇区 Dump、密钥字典与设备 MAC 均保存在您手机沙盒本地 SQLite 数据库中，绝不上传至任何服务器。
            """.trimIndent()
        ),
        HelpArticle(
            id = "uid_cuid_fuid_guide",
            categoryZh = "门禁与魔术卡科普",
            titleZh = "UID / CUID / FUID / UFUID 卡片区别与避坑指南",
            contentMarkdownZh = """
                - **普通 M1 原厂卡**：0 扇区 0 块（含 4 字节 UID 与第 5 字节异或校验 BCC）出厂即锁死只读，无法改写卡号。
                - **一代 UID 卡 (Gen1a)**：通过特殊的 7-bit `0x40 / 0x43` 后门指令改写 0 块；部分手机 NFC 控制器不支持发送非标准 7-bit 帧，且容易被新版防复制门禁防火墙识破。
                - **二代 CUID 卡 (Gen2，推荐)**：直接使用标准 Mifare Classic `writeBlock(0)` 认证写入 0 块，**手机 NFC 兼容性最好**，可反复擦写。本工具写入时会自动重算第 5 字节 BCC 校验，防止写错 BCC 导致卡片报废锁死。
                - **FUID / UFUID 卡**：写完锁死型单次封卡，一旦锁死后退化为标准 M1 卡以绕过严格门禁防火墙检测。
            """.trimIndent()
        ),
        HelpArticle(
            id = "protocol_atqa_sak",
            categoryZh = "NFC 协议科普",
            titleZh = "ATQA / SAK / NDEF / NTAG 芯片选型指南",
            contentMarkdownZh = """
                - **ATQA & SAK**：ISO14443-A 防冲突阶段的应答码。例如 `ATQA=0004, SAK=08` 代表 Mifare Classic 1K；`ATQA=0044, SAK=00` 代表 NTAG/Ultralight 系列；`SAK=20` 代表支持 ISO-DEP (APDU) 的 CPU 智能卡（如交通联合卡、银联卡、DESFire）。
                - **日常快捷指令/音乐唱片/小米碰一碰选什么白卡？** 强烈推荐购买 **NTAG215（504 字节可用）** 或 **NTAG216（888 字节可用）**：安卓与苹果全机型通读、无需加密认证、容量充裕，还支持 4 字节 PWD 写保护防他人篡改。
            """.trimIndent()
        ),
        HelpArticle(
            id = "root_emulation_guide",
            categoryZh = "Root 增强指南",
            titleZh = "Root 模拟门禁卡 UID 原理与恢复方法",
            contentMarkdownZh = """
                - **原理**：Android 原生 HCE 每次刷卡默认生成随机 `08xxxxxx` UID。获取 Root 权限后，本工具会备份并修补系统 NFC 芯片配置（如 `libnfc-nci.conf` / `libnfc-nxp.conf` 中的 NCI `LA_NFCID1 (0x33)` 参数），并通过 **Magisk Systemless 模块** 或 **临时挂载** 生效，重启系统 NFC 服务后手机即可模拟指定 4/7 字节 UID。
                - **无损恢复**：随时可在 Root 面板点击「一键恢复原始 NFC 配置」卸载挂载或删除模块并重启 NFC 服务。
            """.trimIndent()
        )
    )
}
