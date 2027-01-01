package cn.nfctoolbox.external

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 统一双向字节流物理传输层抽象：
 * 解耦底层「USB-OTG 串口 (CH340/CP210x/FTDI/PL2303/CDC)」、「USB CCID 智能卡块通道」、「BLE GATT 无线串口 (NUS & FFE0)」与「经典蓝牙 SPP」，
 * 让上层 9 款外接设备的协议驱动既能在真机零依赖运行，也能在纯 JVM 单元测试中 100% 确定性验证！
 */
interface ExternalByteChannel : AutoCloseable {
    val isOpen: Boolean
    val transportType: ExternalTransportType
    fun open()
    fun write(data: ByteArray, timeoutMs: Int = 1500)
    fun readAvailable(maxBytes: Int = 512, timeoutMs: Int = 1500): ByteArray
    override fun close()
}

/**
 * 1. 纯 Kotlin 零第三方依赖 Android USB-OTG 多芯片串口驱动 (`AndroidUsbSerialChannel`)
 * 原生支持：
 * - USB CDC-ACM (Chameleon Ultra / ChameleonMini / 熊猫3代Ultra)
 * - 沁恒 CH340 / CH341 / CH9102 (532 / PCR532 / 654 / 熊猫青春版 / 熊猫2代 最常见桥接芯片)
 * - Silicon Labs CP2102 / CP2104
 * - FTDI FT232R / FT231X（自动剥离每包前 2 字节 Modem Status 头！）
 * - Prolific PL2303
 */
class AndroidUsbSerialChannel(
    private val usbManager: UsbManager,
    private val usbDevice: UsbDevice,
    private val baudRate: Int = 115200
) : ExternalByteChannel {

    override val transportType = ExternalTransportType.USB_OTG_SERIAL
    private var connection: UsbDeviceConnection? = null
    private var claimedInterfaces = mutableListOf<UsbInterface>()
    private var bulkIn: UsbEndpoint? = null
    private var bulkOut: UsbEndpoint? = null
    private val isFtdi = usbDevice.vendorId == 0x0403

    override val isOpen: Boolean get() = connection != null && bulkIn != null && bulkOut != null

    override fun open() {
        val conn = usbManager.openDevice(usbDevice)
            ?: error("无法打开 USB 设备 (${usbDevice.deviceName})，请先在系统弹窗点击允许 USB 访问权限")

        for (i in 0 until usbDevice.interfaceCount) {
            val intf = usbDevice.getInterface(i)
            if (conn.claimInterface(intf, true)) {
                claimedInterfaces += intf
                for (epIdx in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(epIdx)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_IN && bulkIn == null) bulkIn = ep
                        if (ep.direction == UsbConstants.USB_DIR_OUT && bulkOut == null) bulkOut = ep
                    }
                }
            }
        }
        require(bulkIn != null && bulkOut != null) { "未在 USB 设备上找到可用的 Bulk IN/OUT 数据端点" }
        configureUsbBridgeBaudRate(conn, usbDevice.vendorId, baudRate)
        connection = conn
    }

    override fun write(data: ByteArray, timeoutMs: Int) {
        val conn = connection ?: error("USB 串口尚未打开")
        val epOut = bulkOut ?: error("缺少 Bulk OUT 端点")
        var offset = 0
        while (offset < data.size) {
            val chunkLen = minOf(epOut.maxPacketSize.coerceAtLeast(64), data.size - offset)
            val slice = data.copyOfRange(offset, offset + chunkLen)
            val sent = conn.bulkTransfer(epOut, slice, slice.size, timeoutMs)
            require(sent >= 0) { "USB 串口发送超时或断开 (offset=$offset)" }
            offset += sent
        }
    }

    override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray {
        val conn = connection ?: error("USB 串口尚未打开")
        val epIn = bulkIn ?: error("缺少 Bulk IN 端点")
        val buf = ByteArray(maxBytes.coerceAtLeast(64))
        val n = conn.bulkTransfer(epIn, buf, buf.size, timeoutMs)
        if (n <= 0) return ByteArray(0)
        // FTDI 芯片每个最大包头固定携带 2 字节 Modem 状态字节，必须自动剥除
        if (isFtdi) {
            val packetSize = epIn.maxPacketSize.coerceAtLeast(64)
            val out = ByteArrayOutputStream()
            var pos = 0
            while (pos < n) {
                val frameEnd = minOf(pos + packetSize, n)
                if (frameEnd - pos > 2) {
                    out.write(buf, pos + 2, frameEnd - (pos + 2))
                }
                pos += packetSize
            }
            return out.toByteArray()
        }
        return buf.copyOfRange(0, n)
    }

    override fun close() {
        val conn = connection
        connection = null
        if (conn != null) {
            claimedInterfaces.forEach { runCatching { conn.releaseInterface(it) } }
            claimedInterfaces.clear()
            runCatching { conn.close() }
        }
    }

    private fun configureUsbBridgeBaudRate(conn: UsbDeviceConnection, vid: Int, baud: Int) {
        when (vid) {
            0x1A86 -> { // QinHeng CH340 / CH341 初始化与 115200 波特率设置 (0xCC03)
                conn.controlTransfer(0x40, 0xA1, 0, 0, null, 0, 500)
                val factor = if (baud == 115200) 0xCC03 else 0xB202
                conn.controlTransfer(0x40, 0x9A, 0x1312, factor, null, 0, 500)
                conn.controlTransfer(0x40, 0x9A, 0x0F2C, 0x0008, null, 0, 500)
                conn.controlTransfer(0x40, 0xA4, 0xFF9F, 0, null, 0, 500)
            }
            0x10C4 -> { // Silicon Labs CP210x IFC_ENABLE + SET_BAUDRATE
                conn.controlTransfer(0x41, 0x00, 0x0001, 0, null, 0, 500)
                val baudBytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(baud).array()
                conn.controlTransfer(0x41, 0x1E, 0, 0, baudBytes, 4, 500)
            }
            0x0403 -> { // FTDI Reset + SetBaudRate (3000000 / 115200 = 26 = 0x001A)
                conn.controlTransfer(0x40, 0x00, 0, 0, null, 0, 500)
                val div = (3_000_000 / baud).coerceAtLeast(1)
                conn.controlTransfer(0x40, 0x03, div, 0, null, 0, 500)
            }
            else -> { // 标准 CDC-ACM / PL2303 SET_LINE_CODING (0x20) + SET_CONTROL_LINE_STATE DTR|RTS (0x22)
                val lineCoding = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(baud)
                    .put(0.toByte()) // 1 stop bit
                    .put(0.toByte()) // no parity
                    .put(8.toByte()) // 8 data bits
                    .array()
                conn.controlTransfer(0x21, 0x20, 0, 0, lineCoding, lineCoding.size, 500)
                conn.controlTransfer(0x21, 0x22, 0x0003, 0, null, 0, 500)
            }
        }
    }
}

/**
 * 2. 标准 USB CCID 智能卡读写器块协议驱动 (`AndroidUsbCcidChannel`)
 * 专为 122 (`ACS ACR122U / ACR1252U`) 与 654 (CCID 模式) 打造：
 * 严格遵循 USB-CCID Rev 1.1 规范：自动封装 10 字节小端头 `PC_to_RDR_IccPowerOn (0x62)` 与 `PC_to_RDR_XfrBlock (0x6F)`，并解析 `RDR_to_PC_DataBlock (0x80)`！
 */
class AndroidUsbCcidChannel(
    private val usbManager: UsbManager,
    private val usbDevice: UsbDevice
) : AutoCloseable {

    private var connection: UsbDeviceConnection? = null
    private var ccidIntf: UsbInterface? = null
    private var bulkIn: UsbEndpoint? = null
    private var bulkOut: UsbEndpoint? = null
    private var seq: Byte = 0

    val isOpen: Boolean get() = connection != null

    fun open() {
        val conn = usbManager.openDevice(usbDevice)
            ?: error("无法打开 CCID 读卡器 (${usbDevice.deviceName})，请授予 USB 权限")
        for (i in 0 until usbDevice.interfaceCount) {
            val intf = usbDevice.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_CSCID || i == 0) {
                if (conn.claimInterface(intf, true)) {
                    ccidIntf = intf
                    for (e in 0 until intf.endpointCount) {
                        val ep = intf.getEndpoint(e)
                        if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                            if (ep.direction == UsbConstants.USB_DIR_IN) bulkIn = ep
                            if (ep.direction == UsbConstants.USB_DIR_OUT) bulkOut = ep
                        }
                    }
                    if (bulkIn != null && bulkOut != null) break
                }
            }
        }
        require(bulkIn != null && bulkOut != null) { "CCID 读卡器未暴露有效的 Bulk 端点" }
        connection = conn
        // 发送初始 IccPowerOn 激活非接射频槽
        runCatching { powerOnSlot() }
    }

    fun powerOnSlot(slot: Byte = 0): ByteArray {
        val frame = buildCcidHeader(0x62.toByte(), 0, slot)
        sendRawBulk(frame, 1000)
        return receiveCcidDataBlock(1500)
    }

    fun transmitApdu(apdu: ByteArray, slot: Byte = 0, timeoutMs: Int = 2000): ByteArray {
        val frame = buildCcidHeader(0x6F.toByte(), apdu.size, slot) + apdu
        sendRawBulk(frame, timeoutMs)
        return receiveCcidDataBlock(timeoutMs)
    }

    override fun close() {
        val conn = connection
        connection = null
        if (conn != null) {
            ccidIntf?.let { runCatching { conn.releaseInterface(it) } }
            runCatching { conn.close() }
        }
    }

    private fun buildCcidHeader(msgType: Byte, length: Int, slot: Byte): ByteArray {
        val curSeq = seq++
        return ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN)
            .put(msgType)
            .putInt(length)
            .put(slot)
            .put(curSeq)
            .put(0.toByte())
            .putShort(0.toShort())
            .array()
    }

    private fun sendRawBulk(bytes: ByteArray, timeoutMs: Int) {
        val conn = connection ?: error("CCID 未连接")
        val ep = bulkOut ?: error("无 BulkOut")
        var off = 0
        while (off < bytes.size) {
            val len = minOf(ep.maxPacketSize.coerceAtLeast(64), bytes.size - off)
            val sent = conn.bulkTransfer(ep, bytes.copyOfRange(off, off + len), len, timeoutMs)
            require(sent >= 0) { "CCID Bulk 写入失败" }
            off += sent
        }
    }

    private fun receiveCcidDataBlock(timeoutMs: Int): ByteArray {
        val conn = connection ?: error("CCID 未连接")
        val ep = bulkIn ?: error("无 BulkIn")
        while (true) {
            val firstBuf = ByteArray(512)
            val n = conn.bulkTransfer(ep, firstBuf, firstBuf.size, timeoutMs)
            require(n >= 10) { "CCID 读卡器响应不足 10 字节 (n=$n)" }
            val bStatus = firstBuf[7].toInt() and 0xFF
            val timeExt = (bStatus shr 6) and 0x03
            if (timeExt == 0x02) continue // CCID Time Extension 请求，继续等待下一帧

            val dataLen = ByteBuffer.wrap(firstBuf, 1, 4).order(ByteOrder.LITTLE_ENDIAN).int
            require(dataLen in 0..4096) { "CCID 返回异常长度: $dataLen" }
            val out = ByteArrayOutputStream(dataLen)
            out.write(firstBuf, 10, minOf(n - 10, dataLen))
            while (out.size() < dataLen) {
                val more = ByteArray(512)
                val m = conn.bulkTransfer(ep, more, more.size, timeoutMs)
                require(m > 0) { "CCID 分片接收中断" }
                out.write(more, 0, minOf(m, dataLen - out.size()))
            }
            return out.toByteArray()
        }
    }
}

/**
 * 3. 低功耗蓝牙 BLE 无线串口通道 (`AndroidBleUartChannel`)
 * 自动兼容两套主流 BLE GATT 透传特征：
 * - **Nordic UART Service (`6E400001-...`)**：Chameleon Ultra / Lite、熊猫🐼3代Ultra
 * - **HM-10 / 透传 BLE (`0000FFE0-...` / `0000FFF0-...`)**：熊猫🐼2代、熊猫🐼3代Pro、熊猫🐼青春版、蓝牙版 532
 */
@SuppressLint("MissingPermission")
class AndroidBleUartChannel(
    private val context: Context,
    private val btDevice: BluetoothDevice,
    private val customServiceUuid: UUID? = null,
    private val customWriteCharUuid: UUID? = null,
    private val customNotifyCharUuid: UUID? = null
) : ExternalByteChannel {

    override val transportType = ExternalTransportType.BLUETOOTH_BLE_GATT

    private var gatt: BluetoothGatt? = null
    private var txChar: BluetoothGattCharacteristic? = null
    private var negotiatedMtuPayload: Int = 20
    private val connectedFlag = AtomicBoolean(false)
    private val rxQueue = LinkedBlockingQueue<Byte>(8192)

    override val isOpen: Boolean get() = connectedFlag.get() && gatt != null && txChar != null

    override fun open() {
        val readyLatch = CountDownLatch(1)
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    g.requestMtu(247)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    connectedFlag.set(false)
                    readyLatch.countDown()
                }
            }

            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS && mtu > 23) {
                    negotiatedMtuPayload = (mtu - 3).coerceAtMost(244)
                }
                g.discoverServices()
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    readyLatch.countDown()
                    return
                }
                // 0. 最高优先：若用户配置了自定义机组的 BLE Service/Characteristic UUID，完全按用户指定连接！
                if (customServiceUuid != null) {
                    val cSvc = g.getService(customServiceUuid)
                    if (cSvc != null) {
                        txChar = customWriteCharUuid?.let { cSvc.getCharacteristic(it) }
                            ?: cSvc.characteristics.firstOrNull {
                                (it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0
                            }
                        val rx = customNotifyCharUuid?.let { cSvc.getCharacteristic(it) }
                            ?: cSvc.characteristics.firstOrNull {
                                (it.properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0
                            }
                        connectedFlag.set(txChar != null)
                        if (rx != null && enableNotification(g, rx)) return
                        readyLatch.countDown()
                        return
                    }
                }
                // 1. 优先匹配 Nordic UART (6E400001：Chameleon Ultra / GP3 / 熊猫3代标准固件)
                val nus = g.getService(NUS_SERVICE_UUID)
                if (nus != null) {
                    txChar = nus.getCharacteristic(NUS_TX_WRITE_UUID)
                    val rx = nus.getCharacteristic(NUS_RX_NOTIFY_UUID)
                    connectedFlag.set(txChar != null)
                    if (rx != null && enableNotification(g, rx)) return // 等待 onDescriptorWrite 完成再放行，防止首帧丢失！
                    readyLatch.countDown()
                    return
                }
                // 2. 匹配 PCR532 / PCR532 Pro / 第三方 GP3 常见透传蓝牙芯片服务 (FFE0 HM-10/JDY、FF00 HC-42、FFF0、00001101 BLE-SPP)
                val knownUartServices = listOf(FFE0_SERVICE_UUID, FF00_SERVICE_UUID, FFF0_SERVICE_UUID, BLE_SPP_SERVICE_UUID)
                    .mapNotNull { g.getService(it) }
                // 3. 兜底自动嗅探任意非系统标准 GATT 服务（排除 0x1800/0x1801/0x180A），只要同时具备 Notify 与 Write 特征即可作为第三方改壳版 UART 通道！
                val fallbackServices = g.services.filter { svc ->
                    val u = svc.uuid.toString().lowercase()
                    !u.startsWith("00001800-") && !u.startsWith("00001801-") && !u.startsWith("0000180a-") && svc !in knownUartServices
                }
                for (svc in (knownUartServices + fallbackServices)) {
                    val chars = svc.characteristics
                    val rx = chars.firstOrNull {
                        (it.properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0
                    }
                    val tx = chars.firstOrNull {
                        (it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0
                    }
                    if (tx != null && rx != null) {
                        txChar = tx
                        connectedFlag.set(true)
                        if (enableNotification(g, rx)) return
                        break
                    }
                }
                readyLatch.countDown()
            }

            override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                readyLatch.countDown()
            }

            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                characteristic.value?.forEach { rxQueue.offer(it) }
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                value.forEach { rxQueue.offer(it) }
            }
        }

        gatt = btDevice.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        require(readyLatch.await(8, TimeUnit.SECONDS) && isOpen) {
            "连接蓝牙外设 (${btDevice.name ?: btDevice.address}) 超时或未发现 UART 通信服务"
        }
    }

    @Suppress("DEPRECATION")
    override fun write(data: ByteArray, timeoutMs: Int) {
        val g = gatt ?: error("BLE 未连接")
        val ch = txChar ?: error("缺少 BLE 写入特征")
        var off = 0
        while (off < data.size) {
            val len = minOf(negotiatedMtuPayload, data.size - off)
            val slice = data.copyOfRange(off, off + len)
            ch.writeType = if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0)
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            ch.value = slice
            g.writeCharacteristic(ch)
            off += len
            if (off < data.size) Thread.sleep(8)
        }
    }

    override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray {
        val first = rxQueue.poll(timeoutMs.toLong(), TimeUnit.MILLISECONDS) ?: return ByteArray(0)
        val out = ByteArrayOutputStream()
        out.write(first.toInt() and 0xFF)
        while (out.size() < maxBytes) {
            val next = rxQueue.poll(12, TimeUnit.MILLISECONDS) ?: break
            out.write(next.toInt() and 0xFF)
        }
        return out.toByteArray()
    }

    override fun close() {
        connectedFlag.set(false)
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
        rxQueue.clear()
    }

    @Suppress("DEPRECATION")
    private fun enableNotification(g: BluetoothGatt, rx: BluetoothGattCharacteristic): Boolean {
        g.setCharacteristicNotification(rx, true)
        val cccd = rx.getDescriptor(CCCD_UUID)
        if (cccd != null) {
            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            return g.writeDescriptor(cccd)
        }
        return false
    }

    companion object {
        val NUS_SERVICE_UUID: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
        val NUS_TX_WRITE_UUID: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
        val NUS_RX_NOTIFY_UUID: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
        val FFE0_SERVICE_UUID: UUID = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB")
        val FF00_SERVICE_UUID: UUID = UUID.fromString("0000FF00-0000-1000-8000-00805F9B34FB")
        val FFF0_SERVICE_UUID: UUID = UUID.fromString("0000FFF0-0000-1000-8000-00805F9B34FB")
        val BLE_SPP_SERVICE_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
    }
}

/**
 * 4. 经典蓝牙 RFCOMM SPP 串口通道 (`AndroidClassicSppChannel`)
 * 兼容早期蓝牙版 PN532 与 熊猫2代 (`PCR GP V2.0`) 经典串口配对模式
 */
@SuppressLint("MissingPermission")
class AndroidClassicSppChannel(private val btDevice: BluetoothDevice) : ExternalByteChannel {
    override val transportType = ExternalTransportType.BLUETOOTH_CLASSIC_SPP
    private var socket: BluetoothSocket? = null

    override val isOpen: Boolean get() = socket?.isConnected == true

    override fun open() {
        val s = btDevice.createRfcommSocketToServiceRecord(SPP_UUID)
        s.connect()
        socket = s
    }

    override fun write(data: ByteArray, timeoutMs: Int) {
        val out = socket?.outputStream ?: error("SPP 蓝牙未连接")
        out.write(data)
        out.flush()
    }

    override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray {
        val ins = socket?.inputStream ?: error("SPP 蓝牙未连接")
        val deadline = System.currentTimeMillis() + timeoutMs
        while (ins.available() <= 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        val avail = ins.available()
        if (avail <= 0) return ByteArray(0)
        val buf = ByteArray(minOf(avail, maxBytes))
        val n = ins.read(buf)
        return if (n > 0) buf.copyOfRange(0, n) else ByteArray(0)
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
