package cn.nfctoolbox.external

import cn.nfctoolbox.core.HexUtils.toHexString
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Pixl.js / Allmiibo / Ollmiibo / AmiiboLink 蓝牙 BLE 模拟器全协议驱动
 *
 * 严格遵循 `solosky/pixl.js` 官方固件与 `pixl.proto.js` 二进制线序规范：
 * 1. **Pixl.js BLE VFS 文件管理与 DFU 协议** (Nordic UART Service `6E400001-B5A3-F393-E0A9-E50E24DCCA9E`)：
 *    - 包头 4 字节小端：`[cmd: u8][status: u8][chunk: u16 LE]`，`chunk & 0x8000` 表示后续仍有分片；
 *    - `0x01` 获取版本与 BLE 地址；`0x02` 进入 Nordic Secure DFU 升级模式（发包收响应后静待设备侧主动断链）；
 *    - `0x10` 获取磁盘列表 (`E:/` SPI Flash / `I:/` Internal Flash)；`0x11` 格式化磁盘；
 *    - `0x12` 打开文件 (`mode=0x08` 只读, `mode=0x16` 截断创建写)；`0x13` 关闭文件；
 *    - `0x14` 分片流式读取 `.bin`；`0x15` 按 `MTU-5` (242B) 逐批写入 `.bin`；
 *    - `0x16` 列举目录；`0x17` 新建目录；`0x18` 删除文件/目录；`0x19` 重命名/移动；`0x1A` 更新备注/隐藏/只读/Amiibo ID 元数据。
 * 2. **AmiiboLink / AmiiLoop 快速无线刷入协议**：
 *    - `A1 B1 <01=随机UID | 02=顺序轮换 | 03=读写NTAG>` 模式切换；
 *    - `A0 B0` -> `AC AC 00 04 00 00 02 1C` -> `DD AA` 分片直传 540B NTAG215 `.bin` -> `BC BC` -> `CC DD`。
 */
@Serializable
data class PixlVersionInfo(
    val firmwareVersion: String,
    val bleAddress: String = ""
)

@Serializable
data class PixlDriveInfo(
    val status: Int,
    val label: String,
    val name: String,
    val totalBytes: Long,
    val usedBytes: Long
) {
    val freeBytes: Long get() = (totalBytes - usedBytes).coerceAtLeast(0L)
}

@Serializable
data class PixlFileMeta(
    val notes: String = "",
    val hidden: Boolean = false,
    val readOnly: Boolean = false,
    val amiiboHeadU32: Long = 0L,
    val amiiboTailU32: Long = 0L
)

@Serializable
data class PixlVfsEntry(
    val name: String,
    val fullPath: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val meta: PixlFileMeta = PixlFileMeta()
)

@Serializable
enum class AmiiboLinkWorkMode(val modeByte: Byte, val labelZh: String) {
    RANDOM_UID_AUTO(0x01, "自动随机 UID 模式 (无限刷)"),
    SEQUENTIAL_CYCLE(0x02, "顺序按键切换模式"),
    READ_WRITE_NTAG(0x03, "标准可读写 NTAG215 模式")
}

object PixlProtoCodec {
    const val CMD_GET_VERSION = 0x01
    const val CMD_ENTER_DFU = 0x02
    const val CMD_VFS_GET_DRIVE_LIST = 0x10
    const val CMD_VFS_FORMAT_DRIVE = 0x11
    const val CMD_VFS_OPEN_FILE = 0x12
    const val CMD_VFS_CLOSE_FILE = 0x13
    const val CMD_VFS_READ_FILE = 0x14
    const val CMD_VFS_WRITE_FILE = 0x15
    const val CMD_VFS_READ_FOLDER = 0x16
    const val CMD_VFS_CREATE_FOLDER = 0x17
    const val CMD_VFS_REMOVE = 0x18
    const val CMD_VFS_RENAME = 0x19
    const val CMD_VFS_UPDATE_META = 0x1A

    const val OPEN_MODE_READ_ONLY = 0x08
    const val OPEN_MODE_WRITE_CREATE_TRUNC = 0x16

    const val DEFAULT_ATT_MAX_PAYLOAD = 247
    const val HEADER_BYTES = 4
    const val MAX_WRITE_FILE_BATCH = DEFAULT_ATT_MAX_PAYLOAD - HEADER_BYTES - 1 // 242 bytes

    fun buildFrame(cmd: Int, status: Int = 0, chunk: Int = 0, payload: ByteArray = ByteArray(0)): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_BYTES + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put((cmd and 0xFF).toByte())
        buf.put((status and 0xFF).toByte())
        buf.putShort((chunk and 0xFFFF).toShort())
        buf.put(payload)
        return buf.array()
    }

    fun encodeLengthPrefixedUtf8(text: String): ByteArray {
        val utf8 = text.toByteArray(StandardCharsets.UTF_8)
        val buf = ByteBuffer.allocate(2 + utf8.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(utf8.size.toShort())
        buf.put(utf8)
        return buf.array()
    }

    fun readLengthPrefixedUtf8(buf: ByteBuffer): String {
        if (buf.remaining() < 2) return ""
        val len = buf.short.toInt() and 0xFFFF
        val safeLen = len.coerceAtMost(buf.remaining())
        val bytes = ByteArray(safeLen)
        buf.get(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }

    fun validateVfsPath(path: String) {
        val pathBytes = path.toByteArray(StandardCharsets.UTF_8)
        require(pathBytes.size <= 63) { "Pixl.js VFS 完整路径 UTF-8 长度不能超过 63 字节（当前 ${pathBytes.size} 字节）：$path" }
        if (path.length > 3) {
            val fileName = path.substringAfterLast('/')
            val nameBytes = fileName.toByteArray(StandardCharsets.UTF_8)
            require(nameBytes.size <= 47) { "Pixl.js 文件名 UTF-8 长度不能超过 47 字节（当前 ${nameBytes.size} 字节）：$fileName" }
        }
    }

    fun encodeMeta(meta: PixlFileMeta): ByteArray {
        val noteBytes = meta.notes.toByteArray(StandardCharsets.UTF_8)
        require(noteBytes.size <= 90) { "Pixl.js 文件备注 UTF-8 长度不能超过 90 字节（当前 ${noteBytes.size} 字节）" }
        val inner = ByteArrayOutputStream()
        if (noteBytes.isNotEmpty()) {
            inner.write(1)
            inner.write(noteBytes.size)
            inner.write(noteBytes)
        }
        inner.write(2)
        var flags = 0
        if (meta.hidden) flags = flags or 0x01
        if (meta.readOnly) flags = flags or 0x04
        inner.write(flags)

        if (meta.amiiboHeadU32 > 0L || meta.amiiboTailU32 > 0L) {
            inner.write(3)
            val idBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            idBuf.putInt(meta.amiiboHeadU32.toInt())
            idBuf.putInt(meta.amiiboTailU32.toInt())
            inner.write(idBuf.array())
        }
        val body = inner.toByteArray()
        return byteArrayOf((body.size and 0xFF).toByte()) + body
    }

    fun decodeMeta(buf: ByteBuffer): PixlFileMeta {
        if (!buf.hasRemaining()) return PixlFileMeta()
        val metaSize = buf.get().toInt() and 0xFF
        if (metaSize == 0 || metaSize == 0xFF || buf.remaining() < metaSize) {
            if (metaSize != 0 && metaSize != 0xFF && buf.remaining() > 0) {
                buf.position(buf.position() + buf.remaining())
            }
            return PixlFileMeta()
        }
        val sliceBytes = ByteArray(metaSize)
        buf.get(sliceBytes)
        val mb = ByteBuffer.wrap(sliceBytes).order(ByteOrder.LITTLE_ENDIAN)
        var notes = ""
        var hidden = false
        var readOnly = false
        var head = 0L
        var tail = 0L
        while (mb.hasRemaining()) {
            when (mb.get().toInt() and 0xFF) {
                1 -> {
                    if (mb.hasRemaining()) {
                        val nLen = (mb.get().toInt() and 0xFF).coerceAtMost(mb.remaining())
                        val nb = ByteArray(nLen)
                        mb.get(nb)
                        notes = String(nb, StandardCharsets.UTF_8)
                    }
                }
                2 -> {
                    if (mb.hasRemaining()) {
                        val f = mb.get().toInt() and 0xFF
                        hidden = (f and 0x01) != 0
                        readOnly = (f and 0x04) != 0
                    }
                }
                3 -> {
                    if (mb.remaining() >= 8) {
                        head = mb.int.toLong() and 0xFFFFFFFFL
                        tail = mb.int.toLong() and 0xFFFFFFFFL
                    } else {
                        mb.position(mb.limit())
                    }
                }
                else -> break
            }
        }
        return PixlFileMeta(
            notes = notes,
            hidden = hidden,
            readOnly = readOnly,
            amiiboHeadU32 = head,
            amiiboTailU32 = tail
        )
    }
}

class PixlJsAndAmiiboLinkDriver(
    val channel: ExternalByteChannel,
    override val model: ExternalReaderModel = ExternalReaderModel.PIXL_JS,
    private val deviceDisplayName: String = "Pixl.js"
) : ExternalRfReaderDriver {

    data class PixlResponsePacket(
        val cmd: Int,
        val status: Int,
        val lastChunk: Int,
        val payload: ByteArray
    )

    private fun drainUnreadInput() {
        runCatching { channel.readAvailable(512, 15) }
    }

    override fun initializeAndReadStatus(): ConnectedExternalReaderStatus {
        if (!channel.isOpen) channel.open()
        val ver = runCatching { getPixlVersion().getOrThrow() }.getOrNull()
        val drives = runCatching { listPixlDrives().getOrDefault(emptyList()) }.getOrDefault(emptyList())
        val storageNote = drives.firstOrNull()?.let { d ->
            " | 磁盘 ${d.label}:/${d.name} (${d.usedBytes / 1024}/${d.totalBytes / 1024} KB)"
        }.orEmpty()
        return ConnectedExternalReaderStatus(
            connected = true,
            model = model,
            transport = channel.transportType,
            deviceName = deviceDisplayName,
            firmwareVersion = ver?.firmwareVersion ?: "AmiiboLink / Pixl Compatible",
            chipIdHex = ver?.bleAddress.orEmpty(),
            currentModeZh = "BLE VFS 文件传输 / NTAG215 模拟就绪$storageNote"
        )
    }

    // ==================== 1. Pixl.js 官方 BLE VFS 完整文件管理操作 ====================

    fun getPixlVersion(): Result<PixlVersionInfo> = runCatching {
        val resp = transactPixlVfs(PixlProtoCodec.CMD_GET_VERSION)
        require(resp.status == 0) { "获取 Pixl.js 版本失败，状态码=0x%02X".format(resp.status) }
        val bb = ByteBuffer.wrap(resp.payload).order(ByteOrder.LITTLE_ENDIAN)
        val ver = PixlProtoCodec.readLengthPrefixedUtf8(bb)
        val addr = if (bb.hasRemaining()) PixlProtoCodec.readLengthPrefixedUtf8(bb) else ""
        PixlVersionInfo(firmwareVersion = ver, bleAddress = addr)
    }

    /**
     * 发送 `0x02` 请求进入 Nordic Secure DFU 蓝牙空中升级模式。
     * 注意：收到响应包后请勿立刻由主机强行 reset，设备固件将自行断开当前 NUS 连接并以 `MAC+1` 广播 `0xFE59` DFU 服务。
     */
    fun enterPixlDfuMode(): Result<String> = runCatching {
        val resp = transactPixlVfs(PixlProtoCodec.CMD_ENTER_DFU)
        require(resp.status == 0) { "请求进入 DFU 失败，状态码=0x%02X".format(resp.status) }
        "Pixl.js 已确认进入 DFU 固件升级模式（设备即将自动断开当前蓝牙并以 DFU 广播出现）"
    }

    fun listPixlDrives(): Result<List<PixlDriveInfo>> = runCatching {
        val resp = transactPixlVfs(PixlProtoCodec.CMD_VFS_GET_DRIVE_LIST)
        require(resp.status == 0) { "读取磁盘列表失败，状态码=0x%02X".format(resp.status) }
        val bb = ByteBuffer.wrap(resp.payload).order(ByteOrder.LITTLE_ENDIAN)
        if (!bb.hasRemaining()) return@runCatching emptyList()
        val count = bb.get().toInt() and 0xFF
        buildList {
            repeat(count) {
                if (bb.remaining() < 4) return@repeat
                val status = bb.get().toInt() and 0xFF
                val label = (bb.get().toInt() and 0xFF).toChar().toString()
                val name = PixlProtoCodec.readLengthPrefixedUtf8(bb)
                if (bb.remaining() >= 8) {
                    val total = bb.int.toLong() and 0xFFFFFFFFL
                    val used = bb.int.toLong() and 0xFFFFFFFFL
                    add(PixlDriveInfo(status = status, label = label, name = name, totalBytes = total, usedBytes = used))
                }
            }
        }
    }

    fun formatPixlDrive(driveLetter: Char = 'E'): Result<Unit> = runCatching {
        val resp = transactPixlVfs(PixlProtoCodec.CMD_VFS_FORMAT_DRIVE, byteArrayOf(driveLetter.code.toByte()), timeoutMs = 8000)
        require(resp.status == 0) { "格式化磁盘 $driveLetter:/ 失败，状态码=0x%02X".format(resp.status) }
    }

    fun listPixlFolder(folderPath: String = "E:/"): Result<List<PixlVfsEntry>> = runCatching {
        val normalized = folderPath.trim().ifEmpty { "E:/" }
        val resp = transactPixlVfs(
            cmd = PixlProtoCodec.CMD_VFS_READ_FOLDER,
            payload = PixlProtoCodec.encodeLengthPrefixedUtf8(normalized),
            timeoutMs = 3000
        )
        require(resp.status == 0) { "读取目录 $normalized 失败，状态码=0x%02X".format(resp.status) }
        val bb = ByteBuffer.wrap(resp.payload).order(ByteOrder.LITTLE_ENDIAN)
        val entries = mutableListOf<PixlVfsEntry>()
        val prefix = if (normalized.endsWith("/")) normalized else "$normalized/"
        while (bb.remaining() > 2) {
            val name = PixlProtoCodec.readLengthPrefixedUtf8(bb)
            if (bb.remaining() < 5) break
            val size = bb.int.toLong() and 0xFFFFFFFFL
            val type = bb.get().toInt() and 0xFF
            val meta = PixlProtoCodec.decodeMeta(bb)
            entries += PixlVfsEntry(
                name = name,
                fullPath = "$prefix$name",
                sizeBytes = size,
                isDirectory = (type == 1),
                meta = meta
            )
        }
        entries
    }

    fun createPixlFolder(folderPath: String): Result<Unit> = runCatching {
        PixlProtoCodec.validateVfsPath(folderPath)
        val resp = transactPixlVfs(PixlProtoCodec.CMD_VFS_CREATE_FOLDER, PixlProtoCodec.encodeLengthPrefixedUtf8(folderPath))
        require(resp.status == 0) { "新建文件夹 $folderPath 失败，状态码=0x%02X".format(resp.status) }
    }

    fun removePixlPath(path: String): Result<Unit> = runCatching {
        val resp = transactPixlVfs(PixlProtoCodec.CMD_VFS_REMOVE, PixlProtoCodec.encodeLengthPrefixedUtf8(path))
        require(resp.status == 0) { "删除 $path 失败，状态码=0x%02X".format(resp.status) }
    }

    fun renamePixlPath(oldPath: String, newPath: String): Result<Unit> = runCatching {
        PixlProtoCodec.validateVfsPath(oldPath)
        PixlProtoCodec.validateVfsPath(newPath)
        val payload = PixlProtoCodec.encodeLengthPrefixedUtf8(oldPath) + PixlProtoCodec.encodeLengthPrefixedUtf8(newPath)
        val resp = transactPixlVfs(PixlProtoCodec.CMD_VFS_RENAME, payload)
        require(resp.status == 0) { "重命名 $oldPath -> $newPath 失败，状态码=0x%02X".format(resp.status) }
    }

    fun updatePixlFileMeta(path: String, meta: PixlFileMeta): Result<Unit> = runCatching {
        val payload = PixlProtoCodec.encodeLengthPrefixedUtf8(path) + PixlProtoCodec.encodeMeta(meta)
        val resp = transactPixlVfs(PixlProtoCodec.CMD_VFS_UPDATE_META, payload)
        require(resp.status == 0) { "更新文件元数据失败，状态码=0x%02X".format(resp.status) }
    }

    /** 从 Pixl.js 磁盘完整下载读取一个 `.bin` / 配置文件（自动重组 `0x8000` 多分片流并安全关闭句柄） */
    fun downloadPixlFile(path: String): Result<ByteArray> = runCatching {
        val openPayload = PixlProtoCodec.encodeLengthPrefixedUtf8(path) + byteArrayOf(PixlProtoCodec.OPEN_MODE_READ_ONLY.toByte())
        val openResp = transactPixlVfs(PixlProtoCodec.CMD_VFS_OPEN_FILE, openPayload)
        require(openResp.status == 0 && openResp.payload.isNotEmpty()) {
            "打开文件 $path 失败，状态码=0x%02X".format(openResp.status)
        }
        val fileId = openResp.payload[0].toInt() and 0xFF
        try {
            val readResp = transactPixlVfs(
                cmd = PixlProtoCodec.CMD_VFS_READ_FILE,
                payload = byteArrayOf(fileId.toByte()),
                timeoutMs = 5000
            )
            require(readResp.status == 0) { "读取文件数据失败，状态码=0x%02X".format(readResp.status) }
            readResp.payload
        } finally {
            runCatching { transactPixlVfs(PixlProtoCodec.CMD_VFS_CLOSE_FILE, byteArrayOf(fileId.toByte())) }
        }
    }

    /** 向 Pixl.js 磁盘分片上传 `.bin` 卡片镜像文件（严格按 242B 批次顺序写入并关闭句柄，可选同步写入备注元数据） */
    fun uploadPixlFile(
        targetPath: String,
        fileBytes: ByteArray,
        optionalMeta: PixlFileMeta? = null,
        onProgress: ((writtenBytes: Int, totalBytes: Int) -> Unit)? = null
    ): Result<String> = runCatching {
        PixlProtoCodec.validateVfsPath(targetPath)
        val openPayload = PixlProtoCodec.encodeLengthPrefixedUtf8(targetPath) +
            byteArrayOf(PixlProtoCodec.OPEN_MODE_WRITE_CREATE_TRUNC.toByte())
        val openResp = transactPixlVfs(PixlProtoCodec.CMD_VFS_OPEN_FILE, openPayload)
        require(openResp.status == 0 && openResp.payload.isNotEmpty()) {
            "创建文件 $targetPath 失败，状态码=0x%02X".format(openResp.status)
        }
        val fileId = openResp.payload[0].toInt() and 0xFF
        try {
            var offset = 0
            while (offset < fileBytes.size) {
                val len = minOf(PixlProtoCodec.MAX_WRITE_FILE_BATCH, fileBytes.size - offset)
                val batchPayload = ByteArray(1 + len)
                batchPayload[0] = fileId.toByte()
                System.arraycopy(fileBytes, offset, batchPayload, 1, len)
                val wResp = transactPixlVfs(PixlProtoCodec.CMD_VFS_WRITE_FILE, batchPayload, timeoutMs = 3000)
                require(wResp.status == 0) { "写入分片(offset=$offset)失败，状态码=0x%02X".format(wResp.status) }
                offset += len
                onProgress?.invoke(offset, fileBytes.size)
            }
        } finally {
            val closeResp = transactPixlVfs(PixlProtoCodec.CMD_VFS_CLOSE_FILE, byteArrayOf(fileId.toByte()))
            require(closeResp.status == 0) { "关闭文件句柄失败，状态码=0x%02X".format(closeResp.status) }
        }
        if (optionalMeta != null) {
            updatePixlFileMeta(targetPath, optionalMeta).getOrThrow()
        }
        "已成功上传 ${fileBytes.size} 字节至 Pixl.js: $targetPath"
    }

    // ==================== 2. AmiiboLink / AmiiLoop 兼容模式无线直刷协议 ====================

    fun setAmiiboLinkMode(mode: AmiiboLinkWorkMode): Result<String> = runCatching {
        drainUnreadInput()
        channel.write(byteArrayOf(0xA1.toByte(), 0xB1.toByte(), mode.modeByte))
        val rx = channel.readAvailable(64, 800)
        "AmiiboLink 模式已切换为：${mode.labelZh} (响应=${rx.toHexString().ifEmpty { "ACK" }})"
    }

    /** 通过 AmiiboLink 协议向处于 AmiiboLink 界面的设备无线快速灌入 540 字节 NTAG215 `.bin` */
    fun uploadNtag215ViaAmiiboLink(bin540Bytes: ByteArray, chunkSize: Int = 160): Result<String> = runCatching {
        require(bin540Bytes.size in 532..572) {
            "NTAG215 / Amiibo 镜像长度通常为 540 字节（532~572 字节均兼容，当前 ${bin540Bytes.size} 字节）"
        }
        val normalized540 = ByteArray(540) { i -> if (i < bin540Bytes.size) bin540Bytes[i] else 0x00 }
        drainUnreadInput()
        // 1. 准备握手 A0 B0
        channel.write(byteArrayOf(0xA0.toByte(), 0xB0.toByte()))
        channel.readAvailable(64, 400)
        // 2. 声明总长度 0x021C (540B): AC AC 00 04 00 00 02 1C
        channel.write(byteArrayOf(0xAC.toByte(), 0xAC.toByte(), 0x00, 0x04, 0x00, 0x00, 0x02, 0x1C))
        channel.readAvailable(64, 400)
        // 3. 确认开始分片传输 AB AB 02 1C
        channel.write(byteArrayOf(0xAB.toByte(), 0xAB.toByte(), 0x02, 0x1C))
        channel.readAvailable(64, 400)
        // 4. 分片发送 DD AA [len:2B BE] [data] [seq:2B BE]
        var offset = 0
        var seq = 0
        while (offset < normalized540.size) {
            val len = minOf(chunkSize.coerceIn(20, 180), normalized540.size - offset)
            val pkt = ByteBuffer.allocate(2 + 2 + len + 2).order(ByteOrder.BIG_ENDIAN)
            pkt.put(0xDD.toByte()).put(0xAA.toByte())
            pkt.putShort(len.toShort())
            pkt.put(normalized540, offset, len)
            pkt.putShort(seq.toShort())
            channel.write(pkt.array())
            channel.readAvailable(64, 300)
            offset += len
            seq++
        }
        // 5. 提交完成 BC BC -> CC DD
        channel.write(byteArrayOf(0xBC.toByte(), 0xBC.toByte()))
        channel.readAvailable(64, 400)
        channel.write(byteArrayOf(0xCC.toByte(), 0xDD.toByte()))
        channel.readAvailable(64, 400)
        "已通过 AmiiboLink 无线协议刷入 540 字节 NTAG215 镜像（共 $seq 个分片）"
    }

    override fun setAmiiboAutoRotateUid(slotIndex1Based: Int, enabled: Boolean): Result<String> {
        return setAmiiboLinkMode(
            if (enabled) AmiiboLinkWorkMode.RANDOM_UID_AUTO else AmiiboLinkWorkMode.READ_WRITE_NTAG
        )
    }

    // Pixl.js 为纯 NTAG215 / 卡模拟与 VFS 存储设备，不含主动射频读卡线圈：
    override fun scanHf14aTag(): ScannedHf14aTarget? = null
    override fun mifareAuthenticate(blockIndex: Int, key6Bytes: ByteArray, useKeyB: Boolean, tagUid: ByteArray): Boolean = false
    override fun mifareReadBlock(blockIndex: Int): ByteArray = error("Pixl.js 为专用模拟终端，不含外部 M1 扇区读卡线圈")
    override fun mifareWriteBlock(blockIndex: Int, data16Bytes: ByteArray) = error("Pixl.js 为专用模拟终端，不含外部 M1 扇区写卡线圈")
    override fun writeGen1aMagicBlock0(block0Bytes16: ByteArray): Boolean = false
    override fun mifareValueOperation(blockIndex: Int, isIncrement: Boolean, amount: Int) = error("Pixl.js 不支持 M1 值块外部读写")
    override fun ultralightReadFourPages(startPage: Int): ByteArray = error("Pixl.js 为模拟设备，不支持外部读页")
    override fun ultralightWritePage(pageIndex: Int, data4Bytes: ByteArray) = error("Pixl.js 为模拟设备，不支持外部写页")
    override fun transceiveRaw14a(rawBytes: ByteArray, appendCrc: Boolean): ByteArray = error("Pixl.js 不支持外部 14A 读卡透传")
    override fun transceiveIsoDepApdu(apdu: ByteArray): ByteArray = error("Pixl.js 不支持外部 ISO-DEP APDU 读卡")

    override fun executeRawCustomCommand(opcodeOrCmd: Int, payload: ByteArray, timeoutMs: Int): ByteArray =
        transactPixlVfs(opcodeOrCmd, payload, timeoutMs).payload

    override fun close() = channel.close()

    /**
     * 发送 Pixl.js 二进制请求并按 `0x8000` chunk 规则自动重组服务端分片回包
     */
    fun transactPixlVfs(
        cmd: Int,
        payload: ByteArray = ByteArray(0),
        timeoutMs: Int = 2000
    ): PixlResponsePacket {
        drainUnreadInput()
        if (payload.size <= PixlProtoCodec.DEFAULT_ATT_MAX_PAYLOAD - PixlProtoCodec.HEADER_BYTES) {
            channel.write(PixlProtoCodec.buildFrame(cmd = cmd, status = 0, chunk = 0, payload = payload))
        } else {
            val maxSlice = PixlProtoCodec.DEFAULT_ATT_MAX_PAYLOAD - PixlProtoCodec.HEADER_BYTES
            var offset = 0
            var chunkIdx = 0
            while (offset < payload.size) {
                val len = minOf(maxSlice, payload.size - offset)
                val hasMore = (offset + len) < payload.size
                val chunkField = if (hasMore) (chunkIdx or 0x8000) else chunkIdx
                val slice = payload.copyOfRange(offset, offset + len)
                channel.write(PixlProtoCodec.buildFrame(cmd = cmd, status = 0, chunk = chunkField, payload = slice))
                offset += len
                chunkIdx++
            }
        }

        val bodyOut = ByteArrayOutputStream()
        var respCmd = cmd
        var respStatus = 0
        var lastChunk = 0
        val deadline = System.currentTimeMillis() + timeoutMs

        while (System.currentTimeMillis() < deadline) {
            val pkt = channel.readAvailable(512, 450)
            if (pkt.size < PixlProtoCodec.HEADER_BYTES) {
                if (pkt.isEmpty()) continue
                error("Pixl.js 返回包头不足 4 字节：${pkt.toHexString()}")
            }
            val bb = ByteBuffer.wrap(pkt).order(ByteOrder.LITTLE_ENDIAN)
            respCmd = bb.get().toInt() and 0xFF
            respStatus = bb.get().toInt() and 0xFF
            lastChunk = bb.short.toInt() and 0xFFFF
            val remaining = ByteArray(bb.remaining())
            bb.get(remaining)
            bodyOut.write(remaining)
            if ((lastChunk and 0x8000) == 0) {
                return PixlResponsePacket(
                    cmd = respCmd,
                    status = respStatus,
                    lastChunk = lastChunk,
                    payload = bodyOut.toByteArray()
                )
            }
        }
        error("等待 Pixl.js 指令 0x%02X 响应超时".format(cmd))
    }
}
