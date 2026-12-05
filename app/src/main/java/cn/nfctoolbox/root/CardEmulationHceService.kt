package cn.nfctoolbox.root

import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.protocol.NdefCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.nio.ByteBuffer

/**
 * 纯函数式可独立测试的 NFC Forum Type 4 Tag APDU 协议状态机：
 * 1) 完整支持 P2=0x00 / 0x0C / 0x04 的 EF 选择，兼容 iOS CoreNFC 与全系安卓协议栈；
 * 2) 支持 READ BINARY (00 B0) 与 UPDATE BINARY (00 D6 虚拟空白靶卡接收模式)。
 */
class Type4NdefHceStateMachine {

    private enum class SelectedFile { NONE, CC_FILE, NDEF_FILE }

    private var selectedFile = SelectedFile.NONE
    private val writeScratchBuffer = ByteArray(CardEmulationHceService.MAX_NDEF_FILE_BYTES + 2)

    fun resetSession() {
        selectedFile = SelectedFile.NONE
    }

    fun handleApdu(commandApdu: ByteArray?): ByteArray {
        if (commandApdu == null || commandApdu.size < 4) return CardEmulationHceService.SW_NOT_FOUND
        val cla = commandApdu[0].toInt() and 0xFF
        val ins = commandApdu[1].toInt() and 0xFF
        val p1 = commandApdu[2].toInt() and 0xFF
        val p2 = commandApdu[3].toInt() and 0xFF
        CardEmulationHceService.lastApduTrace = commandApdu.toHexString()

        // 1. SELECT AID by Name (00 A4 04 00 ...)
        if (cla == 0x00 && ins == 0xA4 && p1 == 0x04) {
            selectedFile = SelectedFile.NONE
            syncScratchFromCurrentPayload()
            return CardEmulationHceService.SW_OK
        }

        // 2. SELECT EF File by ID (00 A4 00 [00|0C|04] 02 E103/E104)
        if (cla == 0x00 && ins == 0xA4 && p1 == 0x00 && commandApdu.size >= 7) {
            val fileId = commandApdu.copyOfRange(5, 7).toHexString()
            return when (fileId) {
                "E103" -> { selectedFile = SelectedFile.CC_FILE; CardEmulationHceService.SW_OK }
                "E104" -> { selectedFile = SelectedFile.NDEF_FILE; syncScratchFromCurrentPayload(); CardEmulationHceService.SW_OK }
                else -> CardEmulationHceService.SW_NOT_FOUND
            }
        }

        // 3. READ BINARY (00 B0 offsetH offsetL Le)
        if (cla == 0x00 && ins == 0xB0 && commandApdu.size >= 5) {
            val offset = (p1 shl 8) or p2
            val le = (commandApdu[4].toInt() and 0xFF).let { if (it == 0) 256 else it }
            val source = when (selectedFile) {
                SelectedFile.CC_FILE -> buildCapabilityContainerBytes()
                SelectedFile.NDEF_FILE -> {
                    val msg = CardEmulationHceService.emulatedNdefPayload
                    ByteBuffer.allocate(2 + msg.size).putShort(msg.size.toShort()).put(msg).array()
                }
                SelectedFile.NONE -> return CardEmulationHceService.SW_NOT_FOUND
            }
            if (offset >= source.size) return CardEmulationHceService.SW_NOT_FOUND
            val end = (offset + le).coerceAtMost(source.size)
            return source.copyOfRange(offset, end) + CardEmulationHceService.SW_OK
        }

        // 4. UPDATE BINARY (00 D6 offsetH offsetL Lc [Data...]) — 虚拟空白靶卡接收写入模式
        if (cla == 0x00 && ins == 0xD6 && selectedFile == SelectedFile.NDEF_FILE) {
            if (!CardEmulationHceService.allowExternalWrite) return CardEmulationHceService.SW_WRITE_FORBIDDEN
            if (commandApdu.size < 5) return CardEmulationHceService.SW_WRONG_LENGTH
            val offset = (p1 shl 8) or p2
            val lc = commandApdu[4].toInt() and 0xFF
            if (commandApdu.size < 5 + lc || offset + lc > writeScratchBuffer.size) return CardEmulationHceService.SW_WRONG_LENGTH

            System.arraycopy(commandApdu, 5, writeScratchBuffer, offset, lc)
            if (offset == 0 && lc >= 2) {
                val nlen = ((writeScratchBuffer[0].toInt() and 0xFF) shl 8) or (writeScratchBuffer[1].toInt() and 0xFF)
                if (nlen in 1..CardEmulationHceService.MAX_NDEF_FILE_BYTES) {
                    val newMsg = writeScratchBuffer.copyOfRange(2, 2 + nlen)
                    CardEmulationHceService.emulatedNdefPayload = newMsg
                    CardEmulationHceService.publishVirtualWrite(newMsg)
                }
            }
            return CardEmulationHceService.SW_OK
        }

        return CardEmulationHceService.SW_OK
    }

    private fun buildCapabilityContainerBytes(): ByteArray {
        val writeAccessHex = if (CardEmulationHceService.allowExternalWrite) "00" else "FF"
        return ("000F2000FF00FF0406E104100000" + writeAccessHex).hexToByteArray()
    }

    private fun syncScratchFromCurrentPayload() {
        val msg = CardEmulationHceService.emulatedNdefPayload
        val len = msg.size.coerceAtMost(CardEmulationHceService.MAX_NDEF_FILE_BYTES)
        writeScratchBuffer[0] = ((len ushr 8) and 0xFF).toByte()
        writeScratchBuffer[1] = (len and 0xFF).toByte()
        System.arraycopy(msg, 0, writeScratchBuffer, 2, len)
    }
}

/**
 * 全能双模 Android HCE (Host Card Emulation) 卡模拟服务（无需 Root 同样可用！）
 */
class CardEmulationHceService : HostApduService() {

    companion object {
        internal val SW_OK = "9000".hexToByteArray()
        internal val SW_NOT_FOUND = "6A82".hexToByteArray()
        internal val SW_WRITE_FORBIDDEN = "6985".hexToByteArray()
        internal val SW_WRONG_LENGTH = "6700".hexToByteArray()
        internal const val MAX_NDEF_FILE_BYTES = 4096

        @Volatile
        var emulatedNdefPayload: ByteArray = NdefCodec.encodeRawMessage(
            listOf(NdefCodec.buildUriRecord("https://nfctoolbox.local"))
        )

        @Volatile
        var allowExternalWrite: Boolean = false

        @Volatile
        var lastApduTrace: String = ""

        private val _receivedVirtualWrites = MutableStateFlow<List<NdefRecordModel>>(emptyList())
        val receivedVirtualWrites: StateFlow<List<NdefRecordModel>> = _receivedVirtualWrites

        internal fun publishVirtualWrite(rawMsg: ByteArray) {
            runCatching { NdefCodec.decodeNdefBytesToModels(rawMsg) }.onSuccess { parsed ->
                _receivedVirtualWrites.value = parsed
            }
        }
    }

    private val stateMachine = Type4NdefHceStateMachine()

    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray =
        stateMachine.handleApdu(commandApdu)

    override fun onDeactivated(reason: Int) {
        stateMachine.resetSession()
    }
}
