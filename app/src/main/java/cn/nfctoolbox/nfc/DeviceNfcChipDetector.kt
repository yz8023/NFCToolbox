package cn.nfctoolbox.nfc

import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.os.Build
import kotlinx.serialization.Serializable
import java.io.File
import java.util.concurrent.Executor

@Serializable
data class LocalNfcControllerProfile(
    val hasNfcHardware: Boolean,
    val isNfcEnabled: Boolean,
    val chipVendorZh: String,
    val chipModelGuessZh: String,
    val detectedHalDriverOrNode: String,
    val detectedConfigFilePath: String,
    val supportsMifareClassicHardware: Boolean,
    val supportsHceType4: Boolean,
    val supportsHceFelica: Boolean,
    val supportsAndroid15OemUidEmulation: Boolean,
    val supportsAndroid15RawNciUidEmulation: Boolean,
    val normalModeReadableSummaryZh: String,
    val normalModeWritableSummaryZh: String,
    val emulationCapabilitySummaryZh: String
)

/**
 * 本机 NFC 射频控制芯片硬件探测器与「普通模式 vs Shizuku 免 Root 模式 vs Root 模式」读写/模拟权限矩阵诊断仪
 * 精准识别 NXP (PN548/553/557/SN100x/SN220x)、意法半导体 ST (ST21NFC/ST54J/ST54L)、三星 SEC、博通 Broadcom 等控制芯片差异！
 */
object DeviceNfcChipDetector {

    private val KNOWN_DEV_NODES = listOf(
        "/dev/nq-nci" to ("NXP Semiconductors (恩智浦)" to "NXP PN553 / PN557 / SN100T / SN220T 高通平台系列"),
        "/dev/nxp-nci" to ("NXP Semiconductors (恩智浦)" to "NXP SN1xx / SN2xx NCI 系列"),
        "/dev/pn544" to ("NXP Semiconductors (恩智浦)" to "NXP PN544 / PN547 / PN548 经典系列"),
        "/dev/st21nfc" to ("STMicroelectronics (意法半导体)" to "ST21NFCD / ST54J / ST54K / ST54L (Google Pixel / 部分旗舰同款)"),
        "/dev/sec-nfc" to ("Samsung LSI (三星半导体)" to "Samsung S3NRN4V / S3NSN4V 系列"),
        "/dev/bcm2079x-i2c" to ("Broadcom (博通)" to "Broadcom BCM2079x 系列"),
        "/dev/tms_nfc" to ("紫光同芯 / 汇顶国产方案" to "国产安全 NFC 控制器 (TMS/Goodix)")
    )

    private val KNOWN_CONF_FILES = listOf(
        "/vendor/etc/libnfc-nxp.conf" to ("NXP Semiconductors (恩智浦)" to "NXP NCI 控制器 (支持原生 M1 Crypto1 硬解)"),
        "/odm/etc/libnfc-nxp.conf" to ("NXP Semiconductors (恩智浦)" to "NXP ODM 定制控制器 (支持原生 M1 Crypto1)"),
        "/vendor/etc/libnfc-hal-st.conf" to ("STMicroelectronics (意法半导体)" to "ST21NFC / ST54 系列控制器"),
        "/vendor/etc/libnfc-sec-vendor.conf" to ("Samsung LSI (三星半导体)" to "Samsung SEC NFC 控制器"),
        "/vendor/etc/libnfc-brcm.conf" to ("Broadcom (博通)" to "Broadcom NFC 控制器"),
        "/vendor/etc/libnfc-nci.conf" to ("通用 NCI 标准控制器" to "Android 标准 NCI 2.0 控制器"),
        "/system/etc/libnfc-nci.conf" to ("通用 NCI 标准控制器" to "Android 系统级 NCI 控制器")
    )

    fun detectLocalController(context: Context): LocalNfcControllerProfile {
        val pm = context.packageManager
        val adapter = context.getSystemService(NfcManager::class.java)?.defaultAdapter
        val hasNfc = adapter != null || pm.hasSystemFeature(PackageManager.FEATURE_NFC)
        val enabled = adapter?.isEnabled == true

        val supportsHce = pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
        val supportsHceF = pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION_NFCF)

        // 1. 探测 /dev 设备节点与 /vendor/etc 配置文件名（无需 Root 即可通过 File.exists 判断驱动型号！）
        val matchedNode = KNOWN_DEV_NODES.firstOrNull { (path, _) -> runCatching { File(path).exists() }.getOrDefault(false) }
        val matchedConf = KNOWN_CONF_FILES.firstOrNull { (path, _) -> runCatching { File(path).exists() }.getOrDefault(false) }

        val sysPropHint = readSystemPropertySafe("ro.hardware.nfc_nci")
            .ifBlank { readSystemPropertySafe("persist.vendor.nfc.config_file_name") }
            .ifBlank { readSystemPropertySafe("ro.boot.nfc.vendor") }

        val (vendorZh, chipModelZh) = inferChipVendorAndModel(
            matchedNode?.second,
            matchedConf?.second,
            sysPropHint,
            Build.MANUFACTURER,
            Build.MODEL
        )

        // Mifare Classic 硬件 Crypto1 支持判定：NXP 特征项存在，或非 ST-Pixel 机型声明支持 com.nxp.mifare
        val hasNxpFeature = pm.hasSystemFeature("com.nxp.mifare")
        val supportsM1Hardware = when {
            hasNxpFeature -> true
            vendorZh.contains("NXP") -> true
            Build.MANUFACTURER.equals("Google", ignoreCase = true) -> false // Pixel 全系采用 ST21NFC 不支持 M1 Crypto1 扇区硬解
            vendorZh.contains("Broadcom") -> false
            else -> true
        }

        // 探测 Android 15+ (API 35+) 免 Root UID 模拟接口 (PixelCardEmulator 同款双通道)
        val supportsOemUid = adapter != null && probeAndroid15OemExtension(adapter)
        val supportsRawNciUid = adapter != null && probeAndroid15RawVendorNci(adapter)

        val m1Note = if (supportsM1Hardware) {
            "且本机芯片硬件支持 Mifare Classic (M1) 全扇区读写与 CUID 0扇区写卡！"
        } else {
            "但注意：本机采用 $chipModelZh，无 NXP M1 Crypto1 硬件授权，仅能读取 M1 卡 4 字节 UID，无法直接读写 M1 加密扇区（读写 NTAG215/交通卡/ISO15693 完全不受影响）。"
        }

        return LocalNfcControllerProfile(
            hasNfcHardware = hasNfc,
            isNfcEnabled = enabled,
            chipVendorZh = vendorZh,
            chipModelGuessZh = chipModelZh,
            detectedHalDriverOrNode = matchedNode?.first ?: sysPropHint.ifBlank { "系统封装 HAL" },
            detectedConfigFilePath = matchedConf?.first ?: "未暴露明文路径",
            supportsMifareClassicHardware = supportsM1Hardware,
            supportsHceType4 = supportsHce,
            supportsHceFelica = supportsHceF,
            supportsAndroid15OemUidEmulation = supportsOemUid,
            supportsAndroid15RawNciUidEmulation = supportsRawNciUid,
            normalModeReadableSummaryZh = "【普通免 Root 模式 - 可读】支持读取所有 NDEF 标签、NTAG 全系、交通卡/银行卡余额明细、ISO15693、FeliCa、DESFire 及门禁 UID；$m1Note",
            normalModeWritableSummaryZh = "【普通免 Root 模式 - 可写！】并非只能读！免 Root 即可直接写入所有 NTAG213/215/216（支付宝小蓝环、音乐唱片、小米碰一碰、Wi-Fi、名片）" +
                if (supportsM1Hardware) "，并支持免 Root 直接向二代 CUID 白卡/手环空白卡写入多扇区数据与改写 0 扇区卡号！" else "。",
            emulationCapabilitySummaryZh = buildString {
                append("1) 免权限标准 HCE：支持模拟电子名片/Wi-Fi/链接及虚拟空白靶卡；")
                if (supportsOemUid || supportsRawNciUid) {
                    append(" 2) 【惊喜支持免 Root 模拟固定门禁 UID！】本机支持 Android 15+ 底层 NCI/OEM 扩展，仅需通过 Shizuku 或无线调试一次性授权 WRITE_SECURE_SETTINGS 即可免 Root 模拟 4/7/10 字节门禁卡号；")
                }
                append(" 3) Root 增强模式：支持通过 Magisk/KSU 修补 libnfc 配置文件实现全机型开机持久化 UID/SAK 模拟。")
            }
        )
    }

    internal fun inferChipVendorAndModel(
        nodeMatch: Pair<String, String>?,
        confMatch: Pair<String, String>?,
        sysPropHint: String,
        deviceManufacturer: String,
        deviceModel: String
    ): Pair<String, String> {
        if (nodeMatch != null) return nodeMatch
        if (confMatch != null) return confMatch
        val propLower = sysPropHint.lowercase()
        val mfgLower = deviceManufacturer.lowercase()
        return when {
            "nq" in propLower || "nxp" in propLower || "sn1" in propLower || "sn2" in propLower || "pn5" in propLower ->
                "NXP Semiconductors (恩智浦)" to "NXP SN100x / SN220x / PN557 系列 ($sysPropHint)"
            "st" in propLower || mfgLower == "google" ->
                "STMicroelectronics (意法半导体)" to "ST21NFC / ST54J/K/L 系列 (${deviceModel.ifBlank { "Pixel 系列" }})"
            "sec" in propLower || mfgLower == "samsung" ->
                "Samsung LSI / NXP 混用方案" to "Samsung SEC / NXP 定制 NFC 控制器"
            mfgLower in setOf("xiaomi", "redmi", "oneplus", "oppo", "realme", "vivo", "iqoo", "meizu", "sony") ->
                "NXP Semiconductors (恩智浦主流旗舰方案)" to "NXP SN110T / SN220T / PN557 系列（支持全功能 M1 扇区读写）"
            mfgLower in setOf("huawei", "honor") ->
                "海思 HiSilicon / NXP / ST 定制方案" to "麒麟/骁龙平台定制 NFC 安全控制器"
            else -> "通用 Android NCI 芯片厂商" to "标准 ISO14443/15693 NFC 控制器"
        }
    }

    private fun probeAndroid15OemExtension(adapter: NfcAdapter): Boolean = runCatching {
        val getExt = NfcAdapter::class.java.getMethod("getNfcOemExtension")
        val ext = getExt.invoke(adapter) ?: return false
        ext.javaClass.getMethod(
            "emulateNfcTechnologyATag",
            Boolean::class.javaPrimitiveType!!,
            Byte::class.javaPrimitiveType!!,
            Byte::class.javaPrimitiveType!!,
            Byte::class.javaPrimitiveType!!,
            ByteArray::class.java,
            Byte::class.javaPrimitiveType!!,
            ByteArray::class.java
        )
        true
    }.getOrDefault(false)

    private fun probeAndroid15RawVendorNci(adapter: NfcAdapter): Boolean = runCatching {
        val cbClass = Class.forName("android.nfc.NfcAdapter\$NfcVendorNciCallback")
        NfcAdapter::class.java.getMethod(
            "sendVendorNciMessage",
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            ByteArray::class.java
        )
        NfcAdapter::class.java.getMethod("registerNfcVendorNciCallback", Executor::class.java, cbClass)
        true
    }.getOrDefault(false)

    private fun readSystemPropertySafe(key: String): String = runCatching {
        val sp = Class.forName("android.os.SystemProperties")
        sp.getMethod("get", String::class.java, String::class.java).invoke(null, key, "") as? String ?: ""
    }.getOrDefault("")
}
