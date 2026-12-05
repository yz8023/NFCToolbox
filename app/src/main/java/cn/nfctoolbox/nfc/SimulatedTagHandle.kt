package cn.nfctoolbox.nfc

import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SimulatedMifare1KTagHandle(
    initialUid4: ByteArray = "12345678".hexToByteArray(),
    private val allowCuidBlock0Write: Boolean = true,
    private val allowGen1aBackdoor: Boolean = false,
    private val allowGen3Apdu: Boolean = false,
    initialTrailerKey6: ByteArray = ByteArray(6)
) : TagHandle {

    private val blocks = Array(64) { blockIdx ->
        when {
            blockIdx == 0 -> initialUid4 + byteArrayOf(HexUtils.computeBcc(initialUid4)) + "0804006263646566676869".hexToByteArray()
            blockIdx % 4 == 3 -> initialTrailerKey6.copyOf(6) + byteArrayOf(0xFF.toByte(), 0x07, 0x80.toByte(), 0x69) + initialTrailerKey6.copyOf(6)
            else -> ByteArray(16)
        }
    }

    private var volatileTransferRegister: ByteArray = ByteArray(16)
    var rawNdefBuffer: ByteArray? = null
    var ndefLockedReadOnly: Boolean = false

    override val uid: ByteArray get() = blocks[0].copyOfRange(0, 4)
    override val techNames: List<String> = listOf("NfcA", "MifareClassic", "Ndef")
    override val hardwareSupportsMifareClassic: Boolean = true

    override fun nfcA(): NfcAPort = object : NfcAPort {
        private var connected = false
        override val atqa: ByteArray = byteArrayOf(0x04, 0x00)
        override val sak: Short = 0x08
        override var timeoutMs: Int = 500
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }
        override fun transceive(data: ByteArray): ByteArray {
            val hex = data.toHexString()
            return when {
                hex == "40" || hex == "43" -> if (allowGen1aBackdoor) byteArrayOf(0x0A) else error("NAK: 非一代 UID 后门卡")
                hex.startsWith("90FCCCCC") || hex.startsWith("90FBCCCC") -> if (allowGen3Apdu) "9000".hexToByteArray() else error("NAK: 非 Gen3 卡")
                hex.startsWith("90F0CCCC10") && data.size >= 21 -> {
                    check(allowGen3Apdu) { "非 Gen3 卡禁止 APDU 改写 0 块" }
                    blocks[0] = data.copyOfRange(5, 21)
                    "9000".hexToByteArray()
                }
                else -> byteArrayOf(0x0A)
            }
        }
    }

    override fun mifareClassic(): MifareClassicPort = object : MifareClassicPort {
        private var connected = false
        private var authedSector = -1
        override val type: Int = 0
        override val sizeBytes: Int = 1024
        override val sectorCount: Int = 16
        override val blockCount: Int = 64
        override var timeoutMs: Int = 500
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false; authedSector = -1 }
        override fun sectorToBlock(sectorIndex: Int): Int = sectorIndex * 4
        override fun getBlockCountInSector(sectorIndex: Int): Int = 4

        override fun authenticateSectorWithKeyA(sectorIndex: Int, key: ByteArray): Boolean {
            val trailer = blocks[sectorIndex * 4 + 3]
            val ok = trailer.copyOfRange(0, 6).contentEquals(key)
            if (ok) authedSector = sectorIndex
            return ok
        }

        override fun authenticateSectorWithKeyB(sectorIndex: Int, key: ByteArray): Boolean {
            val trailer = blocks[sectorIndex * 4 + 3]
            val ok = trailer.copyOfRange(10, 16).contentEquals(key)
            if (ok) authedSector = sectorIndex
            return ok
        }

        override fun readBlock(blockIndex: Int): ByteArray {
            check(authedSector == blockIndex / 4) { "扇区未认证" }
            val raw = blocks[blockIndex].copyOf()
            if (blockIndex % 4 == 3) {
                for (i in 0 until 6) raw[i] = 0
            }
            return raw
        }

        override fun writeBlock(blockIndex: Int, data16: ByteArray) {
            check(authedSector == blockIndex / 4) { "扇区未认证" }
            require(data16.size == 16)
            if (blockIndex == 0 && !allowCuidBlock0Write) error("非 CUID 卡禁止写 0 块")
            blocks[blockIndex] = data16.copyOf()
        }

        override fun increment(blockIndex: Int, value: Int) {
            check(authedSector == blockIndex / 4) { "扇区未认证" }
            require(value >= 0)
            val cur = ByteBuffer.wrap(blocks[blockIndex], 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val addr = blocks[blockIndex][12]
            volatileTransferRegister = encodeSimValueBlock(cur + value, addr)
        }

        override fun decrement(blockIndex: Int, value: Int) {
            check(authedSector == blockIndex / 4) { "扇区未认证" }
            require(value >= 0)
            val cur = ByteBuffer.wrap(blocks[blockIndex], 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val addr = blocks[blockIndex][12]
            volatileTransferRegister = encodeSimValueBlock(cur - value, addr)
        }

        override fun restore(blockIndex: Int) {
            check(authedSector == blockIndex / 4) { "扇区未认证" }
            volatileTransferRegister = blocks[blockIndex].copyOf()
        }

        override fun transfer(blockIndex: Int) {
            check(authedSector == blockIndex / 4) { "扇区未认证" }
            blocks[blockIndex] = volatileTransferRegister.copyOf()
        }

        private fun encodeSimValueBlock(v: Int, addr: Byte): ByteArray {
            val buf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            val inv = v.inv()
            val aInv = (addr.toInt().inv() and 0xFF).toByte()
            buf.putInt(v).putInt(inv).putInt(v)
            buf.put(addr).put(aInv).put(addr).put(aInv)
            return buf.array()
        }
    }

    override fun ndef(): NdefPort = object : NdefPort {
        private var connected = false
        override val type: String = "com.nxp.ndef.mifareclassic"
        override val maxSize: Int = 716
        override val isWritable: Boolean get() = !ndefLockedReadOnly
        override val canMakeReadOnly: Boolean = true
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }
        override fun readRawNdefBytes(): ByteArray? = rawNdefBuffer?.copyOf()
        override fun writeRawNdefBytes(rawMessage: ByteArray) {
            check(!ndefLockedReadOnly) { "只读状态不可写" }
            rawNdefBuffer = rawMessage.copyOf()
        }
        override fun makeReadOnly(): Boolean {
            ndefLockedReadOnly = true
            return true
        }
    }

    override fun nfcB(): NfcBPort? = null
    override fun nfcF(): NfcFPort? = null
    override fun nfcV(): NfcVPort? = null
    override fun isoDep(): IsoDepPort? = null
    override fun mifareUltralight(): UltralightPort? = null
    override fun ndefFormatable(): NdefFormatablePort? = null
}

class SimulatedNtag215TagHandle(
    override val uid: ByteArray = "04AABBCCDDEE80".hexToByteArray(),
    private val signature32: ByteArray = ByteArray(32) { (it + 1).toByte() },
    var hardwareCounter24Bit: Int = 42
) : TagHandle {

    private val pages = Array(135) { page ->
        when (page) {
            0 -> byteArrayOf(uid[0], uid[1], uid[2], 0x88.toByte())
            1 -> byteArrayOf(uid[3], uid[4], uid[5], uid[6])
            2 -> byteArrayOf(0x48, 0x00, 0x00, 0x00)
            3 -> byteArrayOf(0xE1.toByte(), 0x10, 0x3E, 0x00)
            131 -> byteArrayOf(0x00, 0x00, 0x00, 0xFF.toByte())
            132 -> byteArrayOf(0x10, 0x05, 0x00, 0x00) // NFC_CNT_EN 默认支持读取
            else -> ByteArray(4)
        }
    }

    private var ndefBytes: ByteArray? = null
    private var readOnly = false

    override val techNames: List<String> = listOf("NfcA", "MifareUltralight", "Ndef")
    override val hardwareSupportsMifareClassic: Boolean = true

    override fun nfcA(): NfcAPort = object : NfcAPort {
        private var connected = false
        override val atqa: ByteArray = byteArrayOf(0x44, 0x00)
        override val sak: Short = 0x00
        override var timeoutMs: Int = 500
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }
        override fun transceive(data: ByteArray): ByteArray = handleNtagCmd(data)
    }

    override fun mifareUltralight(): UltralightPort = object : UltralightPort {
        private var connected = false
        override val type: Int = 2
        override var timeoutMs: Int = 500
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }
        override fun readPages(pageOffset: Int): ByteArray {
            val out = ByteArray(16)
            for (i in 0 until 4) {
                val p = pages[(pageOffset + i).coerceAtMost(pages.lastIndex)]
                System.arraycopy(p, 0, out, i * 4, 4)
            }
            return out
        }
        override fun writePage(pageOffset: Int, data4: ByteArray) {
            require(data4.size == 4)
            pages[pageOffset] = data4.copyOf()
        }
        override fun transceive(data: ByteArray): ByteArray = handleNtagCmd(data)
    }

    private fun handleNtagCmd(data: ByteArray): ByteArray = when (data.firstOrNull()?.toInt()?.and(0xFF)) {
        0x60 -> byteArrayOf(0x00, 0x04, 0x04, 0x02, 0x01, 0x00, 0x11, 0x03)
        0x3C -> signature32.copyOf()
        0x39 -> byteArrayOf(
            (hardwareCounter24Bit and 0xFF).toByte(),
            ((hardwareCounter24Bit ushr 8) and 0xFF).toByte(),
            ((hardwareCounter24Bit ushr 16) and 0xFF).toByte()
        )
        0x1B -> pages[134].copyOfRange(0, 2)
        else -> byteArrayOf(0x0A)
    }

    override fun ndef(): NdefPort = object : NdefPort {
        private var connected = false
        override val type: String = "org.nfcforum.ndef.type2"
        override val maxSize: Int = 504
        override val isWritable: Boolean get() = !readOnly
        override val canMakeReadOnly: Boolean = true
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }
        override fun readRawNdefBytes(): ByteArray? = ndefBytes?.copyOf()
        override fun writeRawNdefBytes(rawMessage: ByteArray) {
            check(!readOnly)
            ndefBytes = rawMessage.copyOf()
        }
        override fun makeReadOnly(): Boolean { readOnly = true; return true }
    }

    override fun nfcB(): NfcBPort? = null
    override fun nfcF(): NfcFPort? = null
    override fun nfcV(): NfcVPort? = null
    override fun isoDep(): IsoDepPort? = null
    override fun mifareClassic(): MifareClassicPort? = null
    override fun ndefFormatable(): NdefFormatablePort? = null
}

/** 模拟全国交通一卡通 (T-Union) CPU 卡，供单测与无卡调试验证余额、城市码及交易明细解析 */
class SimulatedTUnionTransitTagHandle(
    override val uid: ByteArray = "08112233".hexToByteArray(),
    private val balanceCents: Int = 3580 // 35.80 元
) : TagHandle {
    override val techNames: List<String> = listOf("NfcA", "IsoDep")
    override val hardwareSupportsMifareClassic: Boolean = true

    override fun nfcA(): NfcAPort = object : NfcAPort {
        private var connected = false
        override val atqa: ByteArray = byteArrayOf(0x04, 0x00)
        override val sak: Short = 0x20
        override var timeoutMs: Int = 500
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }
        override fun transceive(data: ByteArray): ByteArray = "9000".hexToByteArray()
    }

    override fun isoDep(): IsoDepPort = object : IsoDepPort {
        private var connected = false
        override val historicalBytes: ByteArray = "4D544F4B454E".hexToByteArray()
        override val hiLayerResponse: ByteArray? = null
        override var timeoutMs: Int = 800
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }

        override fun transceive(commandApdu: ByteArray): ByteArray {
            val hex = commandApdu.toHexString()
            return when {
                // SELECT T-Union AID
                hex.startsWith("00A4040008A000000632010105") -> "6F108408A000000632010105A5049F0801029000".hexToByteArray()
                // READ BINARY 0x15 公共应用基本信息 (发卡城市码 2000=上海, 卡号 3104998877665544332, 启用 20240101, 截止 20340101)
                hex.startsWith("00B09500") ->
                    ("00002000FF0000000000" + "03104998877665544332" + "20240101" + "20340101" + "00009000").hexToByteArray()
                // GET BALANCE 805C000204
                hex.startsWith("805C000204") ->
                    ByteBuffer.allocate(4).putInt(balanceCents).array() + "9000".hexToByteArray()
                // READ RECORD 0x17 复合轨道交通闸机进出站记录 (00B201BC00 -> 01=进站闸机, 线路0002, 闸机终端A1B2C3D4E5F6, 时间20261204081230)
                hex == "00B201BC00" ->
                    ("01" + "0002" + "A1B2C3D4E5F6" + "20261204081230" + "00009000").hexToByteArray()
                // READ RECORD 0x18 交易明细第 1 条（消费 4.00 元 = 400 分，20261204 08:30:15，终端 112233445566）
                hex == "00B201C417" || hex == "00B201C400" ->
                    ("0012" + "000000" + "00000190" + "09" + "112233445566" + "20261204083015" + "9000").hexToByteArray()
                // READ RECORD 0x18 交易明细第 2 条（充值 50.00 元 = 5000 分）
                hex == "00B202C417" || hex == "00B202C400" ->
                    ("0011" + "000000" + "00001388" + "02" + "AABBCCDDEEFF" + "20261201192000" + "9000").hexToByteArray()
                else -> "6A83".hexToByteArray()
            }
        }
    }

    override fun nfcB(): NfcBPort? = null
    override fun nfcF(): NfcFPort? = null
    override fun nfcV(): NfcVPort? = null
    override fun mifareClassic(): MifareClassicPort? = null
    override fun mifareUltralight(): UltralightPort? = null
    override fun ndef(): NdefPort? = null
    override fun ndefFormatable(): NdefFormatablePort? = null
}

/** 模拟 ISO15693 (ICODE SLIX, 28 块 * 4 字节 = 112 字节) 邻近卡 */
class SimulatedNfcVTagHandle(
    override val uid: ByteArray = "E004010055667788".hexToByteArray() // ISO15693 UID 末字节 0xE0
) : TagHandle {
    private val blocks = Array(28) { ByteArray(4) }
    private val locked = BooleanArray(28)

    override val techNames: List<String> = listOf("NfcV")
    override val hardwareSupportsMifareClassic: Boolean = true

    override fun nfcV(): NfcVPort = object : NfcVPort {
        private var connected = false
        override val dsfId: Byte = 0x00
        override val responseFlags: Byte = 0x00
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }

        override fun transceive(data: ByteArray): ByteArray {
            if (data.size < 2) return byteArrayOf(0x01, 0x0F)
            val flags = data[0].toInt() and 0xFF
            val cmd = data[1].toInt() and 0xFF
            val addressed = (flags and 0x20) != 0
            val payloadOffset = if (addressed) 10 else 2
            return when (cmd) {
                0x2B -> { // GET SYSTEM INFORMATION
                    byteArrayOf(0x00, 0x0F) + uid + byteArrayOf(0x00, 0x00, (blocks.size - 1).toByte(), 0x03, 0x01)
                }
                0x20 -> { // READ SINGLE BLOCK
                    val blk = data[payloadOffset].toInt() and 0xFF
                    byteArrayOf(0x00) + blocks[blk]
                }
                0x21 -> { // WRITE SINGLE BLOCK
                    val blk = data[payloadOffset].toInt() and 0xFF
                    check(!locked[blk]) { "块 $blk 已锁定" }
                    blocks[blk] = data.copyOfRange(payloadOffset + 1, payloadOffset + 5)
                    byteArrayOf(0x00)
                }
                0x22 -> { // LOCK BLOCK
                    val blk = data[payloadOffset].toInt() and 0xFF
                    locked[blk] = true
                    byteArrayOf(0x00)
                }
                else -> byteArrayOf(0x01, 0x01)
            }
        }
    }

    override fun nfcA(): NfcAPort? = null
    override fun nfcB(): NfcBPort? = null
    override fun nfcF(): NfcFPort? = null
    override fun isoDep(): IsoDepPort? = null
    override fun mifareClassic(): MifareClassicPort? = null
    override fun mifareUltralight(): UltralightPort? = null
    override fun ndef(): NdefPort? = null
    override fun ndefFormatable(): NdefFormatablePort? = null
}

/**
 * 内存高仿真四代魔术卡 (`Gen4 — Ultimate Magic Card / GTU`)：
 * 精确实现官方 `0xCF <pwd4>` 全套指令 (`32` Shadow, `34` ATS, `35` ATQA/SAK, `68` UIDLen, `69` ULProto,
 * `6A` ULSubMode, `6B` MaxBlock, `C6` DumpConfig, `CC` Version, `CD` WriteBlock, `CE` ReadBlock,
 * `CF` DirectBlock0Write, `FE` ChangePassword) 以及 Ultralight 模式下的 `0x30` 读页与 `0xA2` 写页！
 */
class SimulatedGen4MagicTagHandle(
    initialPassword4Hex: String
) : TagHandle {
    var activePassword4Hex: String = HexUtils.cleanHex(initialPassword4Hex)
        private set

    var ulProtocol: Int = 0x00 // 00=Classic, 01=Ultralight
    var uidLenCode: Int = 0x00 // 00=4B, 01=7B, 02=10B
    var shadowMode: Int = 0x00 // 00=OFF, 01=ON, 02=Disabled, 03=Ignore
    var atsBytes: ByteArray = ByteArray(0)
    var atqaWire: ByteArray = byteArrayOf(0x04, 0x00)
    var sakByte: Int = 0x08
    var ulSubMode: Int = 0x01 // 00=UL_EV1, 01=NTAG, 02=UL_C, 03=UL
    var maxRwBlock: Int = 0x3F
    var block0DirectWritable: Boolean = false

    private val blocks16 = Array(256) { idx ->
        if (idx == 0) "01020304040804001122334455667788".hexToByteArray() else ByteArray(16)
    }
    private val ulPages4 = Array(256) { ByteArray(4) }

    override val uid: ByteArray
        get() = if (ulProtocol == 0x01) {
            ulPages4[0].copyOfRange(0, 3) + ulPages4[1]
        } else {
            val len = when (uidLenCode) { 1 -> 7; 2 -> 10; else -> 4 }
            blocks16[0].copyOfRange(0, len)
        }

    override val techNames: List<String> = listOf("NfcA", "MifareClassic")
    override val hardwareSupportsMifareClassic: Boolean = true

    override fun nfcA(): NfcAPort = object : NfcAPort {
        private var connected = false
        override val atqa: ByteArray get() = atqaWire.copyOf()
        override val sak: Short get() = sakByte.toShort()
        override var timeoutMs: Int = 500
        override val isConnected: Boolean get() = connected
        override fun connect() { connected = true }
        override fun close() { connected = false }

        override fun transceive(data: ByteArray): ByteArray {
            if (data.size >= 6 && (data[0].toInt() and 0xFF) == 0xCF) {
                val suppliedPwd = data.copyOfRange(1, 5).toHexString()
                check(suppliedPwd.equals(activePassword4Hex, ignoreCase = true)) { "Gen4 密码错误" }
                val op = data[5].toInt() and 0xFF
                return when (op) {
                    0xCC -> "00000002AA".hexToByteArray()
                    0x32 -> { shadowMode = data[6].toInt() and 0xFF; "9000".hexToByteArray() }
                    0x34 -> {
                        val len = (data[6].toInt() and 0xFF).coerceIn(0, 16)
                        atsBytes = if (len == 0) ByteArray(0) else data.copyOfRange(7, 7 + len)
                        "9000".hexToByteArray()
                    }
                    0x35 -> {
                        atqaWire = data.copyOfRange(6, 8)
                        sakByte = data[8].toInt() and 0xFF
                        "9000".hexToByteArray()
                    }
                    0x68 -> { uidLenCode = data[6].toInt() and 0xFF; "9000".hexToByteArray() }
                    0x69 -> { ulProtocol = data[6].toInt() and 0xFF; "9000".hexToByteArray() }
                    0x6A -> { ulSubMode = data[6].toInt() and 0xFF; "9000".hexToByteArray() }
                    0x6B -> { maxRwBlock = data[6].toInt() and 0xFF; "9000FD07".hexToByteArray() }
                    0xCF -> { block0DirectWritable = (data[6].toInt() and 0xFF) == 0x00; "9000".hexToByteArray() }
                    0xFE -> {
                        activePassword4Hex = data.copyOfRange(6, 10).toHexString()
                        "9000".hexToByteArray()
                    }
                    0xCD -> {
                        val blk = data[6].toInt() and 0xFF
                        blocks16[blk] = data.copyOfRange(7, 23)
                        "9000".hexToByteArray()
                    }
                    0xCE -> {
                        val blk = data[6].toInt() and 0xFF
                        blocks16[blk].copyOf()
                    }
                    0xC6 -> {
                        val cfg = ByteArray(32)
                        cfg[0] = ulProtocol.toByte()
                        cfg[1] = uidLenCode.toByte()
                        val pwdBytes = activePassword4Hex.hexToByteArray()
                        System.arraycopy(pwdBytes, 0, cfg, 2, 4)
                        cfg[6] = shadowMode.toByte()
                        cfg[7] = atsBytes.size.toByte()
                        System.arraycopy(atsBytes, 0, cfg, 8, atsBytes.size.coerceAtMost(16))
                        cfg[24] = atqaWire[0]
                        cfg[25] = atqaWire[1]
                        cfg[26] = sakByte.toByte()
                        cfg[27] = ulSubMode.toByte()
                        cfg[28] = maxRwBlock.toByte()
                        cfg
                    }
                    else -> "9000".hexToByteArray()
                }
            }
            // Ultralight 读 4 页 (0x30) / 写单页 (0xA2)
            if (data.size == 2 && (data[0].toInt() and 0xFF) == 0x30) {
                val p = data[1].toInt() and 0xFF
                return ulPages4[p] + ulPages4[(p + 1) and 0xFF] + ulPages4[(p + 2) and 0xFF] + ulPages4[(p + 3) and 0xFF]
            }
            if (data.size == 6 && (data[0].toInt() and 0xFF) == 0xA2) {
                val p = data[1].toInt() and 0xFF
                ulPages4[p] = data.copyOfRange(2, 6)
                return byteArrayOf(0x0A)
            }
            return byteArrayOf(0x0A)
        }
    }

    override fun nfcB(): NfcBPort? = null
    override fun nfcF(): NfcFPort? = null
    override fun nfcV(): NfcVPort? = null
    override fun isoDep(): IsoDepPort? = null
    override fun mifareClassic(): MifareClassicPort? = null
    override fun mifareUltralight(): UltralightPort? = null
    override fun ndef(): NdefPort? = null
    override fun ndefFormatable(): NdefFormatablePort? = null
}
