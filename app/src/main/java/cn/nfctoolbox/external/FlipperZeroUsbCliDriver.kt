package cn.nfctoolbox.external

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import cn.nfctoolbox.core.HexUtils

/**
 * Flipper Zero 的 USB CDC 串口 CLI 驱动。
 *
 * 通过 Android USB 宿主模式与 Flipper Zero 建立 CDC（通信设备类）串口连接，
 * 以行文本命令交互：`power on/off`、`version`、`nfc`、`nfc write <remote>` 等。
 *
 * 严守「0 内置密钥」铁律：本驱动只负责命令通道，不涉及任何密钥内容。
 */
class FlipperZeroUsbCliDriver {

    @Volatile private var connection: UsbDeviceConnection? = null
    @Volatile private var inEndpoint: UsbEndpoint? = null
    @Volatile private var outEndpoint: UsbEndpoint? = null

    /** 是否已建立串口连接。 */
    val isOpen: Boolean get() = connection != null

    /** 打开 Flipper Zero 的 CDC 串口连接并定位 IN/OUT 端点。 */
    fun open(usbManager: UsbManager, device: UsbDevice): Result<Unit> = runCatching {
        close()
        val conn = usbManager.openDevice(device)
            ?: throw IllegalStateException("无法打开 Flipper Zero USB 设备连接（请检查 OTG 线缆与授权）")
        var inEp: UsbEndpoint? = null
        var outEp: UsbEndpoint? = null
        for (i in 0 until device.interfaceCount) {
            val iface: UsbInterface = device.getInterface(i) ?: continue
            if (iface.interfaceClass != 10) continue // CDC 数据接口
            for (e in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(e) ?: continue
                if (ep.type != 2) continue // 批量传输
                if (ep.direction == UsbEndpoint.DIRECTION_IN) inEp = ep else outEp = ep
            }
        }
        if (inEp == null || outEp == null) {
            conn.close()
            throw IllegalStateException(
                "Flipper Zero 未暴露标准 CDC 数据端点（可能处于存储模式，请在设备端切换到串口模式）"
            )
        }
        connection = conn
        inEndpoint = inEp
        outEndpoint = outEp
    }

    /** 关闭串口连接并清空端点。 */
    fun close() {
        connection?.close()
        connection = null
        inEndpoint = null
        outEndpoint = null
    }

    /** 发送一行命令并读取响应，等待直到超时或读到 `>` 结束符。 */
    internal fun sendCommand(command: String, timeoutMs: Long = 4000): Result<String> = runCatching {
        val conn = connection
            ?: throw IllegalStateException("Flipper Zero 串口未连接")
        val out = outEndpoint ?: throw IllegalStateException("Flipper Zero 发送端点缺失")
        val inEp = inEndpoint ?: throw IllegalStateException("Flipper Zero 接收端点缺失")
        val payload = (command.trim() + "\n").toByteArray(Charsets.UTF_8)
        var sent = 0
        while (sent < payload.size) {
            val n = conn.bulkTransfer(out, payload, sent, payload.size - sent, CMD_TIMEOUT)
            if (n <= 0) throw IllegalStateException("Flipper Zero 串口写入失败")
            sent += n
        }
        val buf = ByteArray(4096)
        var read = 0
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val n = conn.bulkTransfer(inEp, buf, read, buf.size - read, 500)
            if (n > 0) {
                read += n
                if (String(buf, 0, read, Charsets.UTF_8).contains(">")) break
            }
        }
        String(buf, 0, read, Charsets.UTF_8).trim()
    }

    /** 上电。 */
    fun powerOn(): Result<String> = sendCommand("power on")

    /** 断电。 */
    fun powerOff(): Result<String> = sendCommand("power off")

    /** 查询 Flipper Zero 固件版本。 */
    fun version(): Result<String> = sendCommand("version")

    /**
     * 向 Flipper Zero 触发烧录指定 Amiibo 镜像。
     * 需先将镜像文件拷贝至设备 SD 卡 `/ext/nfc/Amiibo/` 目录。
     */
    fun pushAmiiboDump(remoteName: String, dumpHex: String): Result<String> = runCatching {
        val remote = "/ext/nfc/Amiibo/$remoteName"
        val resp = sendCommand("nfc write $remote").getOrThrow()
        if (resp.contains("error") || resp.contains("fail") || resp.contains("No such")) {
            throw IllegalStateException(
                "Flipper Zero 未找到 $remote：请先将 $remoteName 拷贝至设备 SD 卡的 /ext/nfc/Amiibo/ 目录，再重试"
            )
        }
        "已向 Flipper Zero 触发烧录：$remote"
    }

    /** 查询 NFC 子系统状态。 */
    fun nfcStatus(): Result<String> = sendCommand("nfc")

    /** 从文本中提取十六进制字符。 */
    fun extractHex(text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            if (('0' <= ch && ch < ':') || ('a' <= ch && ch < 'g') || ('A' <= ch && ch < 'G')) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private companion object {
        const val DEFAULT_BAUDRATE = 230400
        const val CMD_TIMEOUT = 4000

        /** 判断 USB 设备是否为 Flipper Zero（VID 1155 / PID 22336）。 */
        fun isFlipperZero(device: UsbDevice): Boolean =
            device.vendorId == 1155 && device.productId == 22336

        /** 判断设备名是否疑似 Flipper。 */
        fun looksLikeFlipper(name: String): Boolean =
            name.lowercase().contains("flipper")

        /** 字节数组转十六进制字符串。 */
        fun toHex(bytes: ByteArray): String = bytes.toHexString()
    }
}
