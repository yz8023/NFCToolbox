package cn.nfctoolbox.domain

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.formatMacAddress
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.*
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class PairedBluetoothDeviceItem(
    val name: String,
    val macAddress: String
)

/**
 * D1 ~ D6：小米投屏 / 小米妙享 / 澎湃智联碰一碰连接协议构造器与已配对设备扫描器
 * 支持设备类型：电视(TV)、平板(PAD)、电脑(PC)、汽车(CAR)、音箱(SPEAKER)
 */
object XiaomiTapConnectEngine {

    const val MI_CONNECT_PACKAGE = "com.xiaomi.mi_connect_service"
    const val MILINK_PACKAGE = "com.milink.service"

    /**
     * D4：构造小米碰一碰标签 NDEF 记录列表
     * 提供三种实测兼容模式，适配不同 MIUI / HyperOS 版本与小米互联服务组件
     */
    fun buildXiaomiTapRecords(config: XiaomiTapConfig): List<NdefRecordModel> {
        val btMacBytes = HexUtils.normalizeMacAddress(config.bluetoothMac)
        val btMacFormatted = formatMacAddress(btMacBytes)
        val wifiMacBytes = config.wifiMac?.takeIf { it.isNotBlank() }?.let { HexUtils.normalizeMacAddress(it) }

        return when (config.formatMode) {
            XiaomiFormatMode.MI_CONNECT_TLV_AND_AAR -> {
                // 小米妙享 / MiConnect NFC Handover TLV 结构：
                // Magic "MI" (0x4D 0x49) + Version (0x02) + TLV 字段 (0x01=DeviceType, 0x02=Action, 0x03=BT_MAC, 0x04=WIFI_MAC, 0x05=Name)
                val tlv = ByteArrayOutputStream().apply {
                    write(0x4D); write(0x49); write(0x02)
                    fun putField(tag: Int, data: ByteArray) {
                        write(tag and 0xFF)
                        write(data.size and 0xFF)
                        write(data)
                    }
                    putField(0x01, byteArrayOf(config.deviceType.code))
                    putField(0x02, byteArrayOf((config.actionCode and 0xFF).toByte()))
                    putField(0x03, btMacBytes)
                    if (wifiMacBytes != null) putField(0x04, wifiMacBytes)
                    val nameBytes = config.deviceName.take(32).toByteArray(StandardCharsets.UTF_8)
                    if (nameBytes.isNotEmpty()) putField(0x05, nameBytes)
                }.toByteArray()

                val nameEnc = URLEncoder.encode(config.deviceName, "UTF-8")
                val miUri = "https://www.mi.com/nfc-connect?type=${config.deviceType.name.lowercase()}&btmac=$btMacFormatted&action=${config.actionCode}&name=$nameEnc&raw=${tlv.toHexString()}"

                listOf(
                    NdefRecordModel.CustomLocationUri(miUri, "小米碰一碰互联 URI"),
                    NdefRecordModel.ExternalType("xiaomi.com", "miconnect", tlv.toHexString(), isHex = true),
                    NdefRecordModel.AppLaunch(MI_CONNECT_PACKAGE, includeAar = true)
                )
            }

            XiaomiFormatMode.MILINK_URI_SCHEME -> {
                val nameEnc = URLEncoder.encode(config.deviceName, "UTF-8")
                val wifiParam = wifiMacBytes?.let { "&wifimac=${formatMacAddress(it)}" }.orEmpty()
                val scheme = "milink://connect?deviceType=${config.deviceType.code}&btmac=$btMacFormatted$wifiParam&name=$nameEnc&action=${config.actionCode}"
                listOf(
                    NdefRecordModel.CustomLocationUri(scheme, "小米妙享投屏指令"),
                    NdefRecordModel.AppLaunch(MILINK_PACKAGE, includeAar = true)
                )
            }

            XiaomiFormatMode.BLUETOOTH_OOB_WITH_MI_AAR -> {
                val codHex = when (config.deviceType) {
                    XiaomiDeviceType.TV -> "08043C"      // 电视/音视频显示设备类
                    XiaomiDeviceType.PC -> "0C010C"      // 笔记本电脑类
                    XiaomiDeviceType.PAD -> "0C0110"     // 平板掌上电脑类
                    XiaomiDeviceType.CAR -> "080420"     // 车载免提音频类
                    XiaomiDeviceType.SPEAKER -> "040414" // 音箱扬声器类
                }
                listOf(
                    NdefRecordModel.BluetoothPairing(btMacFormatted, config.deviceName, isBle = false, deviceClassHex = codHex),
                    NdefRecordModel.AppLaunch(MI_CONNECT_PACKAGE, includeAar = true)
                )
            }
        }
    }

    /** D3：从系统蓝牙适配器读取已配对设备列表供用户一键选取填充 MAC 地址 */
    @SuppressLint("MissingPermission")
    fun listPairedBluetoothDevices(context: Context): List<PairedBluetoothDeviceItem> = runCatching {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val bonded = mgr?.adapter?.bondedDevices ?: emptySet()
        bonded.map { dev ->
            PairedBluetoothDeviceItem(
                name = dev.name ?: "未命名蓝牙设备",
                macAddress = dev.address ?: "00:00:00:00:00:00"
            )
        }.sortedBy { it.name }
    }.getOrDefault(emptyList())
}
