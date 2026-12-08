package cn.nfctoolbox.nfc

import android.nfc.NdefMessage
import android.nfc.Tag
import android.nfc.tech.*

class AndroidTagHandle(
    val rawTag: Tag,
    override val hardwareSupportsMifareClassic: Boolean = true
) : TagHandle {

    override val uid: ByteArray get() = rawTag.id ?: ByteArray(0)
    override val techNames: List<String> get() = rawTag.techList.map { it.substringAfterLast('.') }

    override fun nfcA(): NfcAPort? = NfcA.get(rawTag)?.let { tech ->
        object : NfcAPort {
            override val atqa: ByteArray get() = tech.atqa ?: ByteArray(2)
            override val sak: Short get() = tech.sak
            override var timeoutMs: Int
                get() = tech.timeout
                set(value) { tech.timeout = value }
            override val isConnected: Boolean get() = tech.isConnected
            override fun connect() = tech.connect()
            override fun close() = tech.close()
            override fun transceive(data: ByteArray): ByteArray = tech.transceive(data)
        }
    }

    override fun nfcB(): NfcBPort? = NfcB.get(rawTag)?.let { tech ->
        object : NfcBPort {
            override val applicationData: ByteArray? get() = tech.applicationData
            override val protocolInfo: ByteArray? get() = tech.protocolInfo
            override val isConnected: Boolean get() = tech.isConnected
            override fun connect() = tech.connect()
            override fun close() = tech.close()
            override fun transceive(data: ByteArray): ByteArray = tech.transceive(data)
        }
    }

    override fun nfcF(): NfcFPort? = NfcF.get(rawTag)?.let { tech ->
        object : NfcFPort {
            override val manufacturer: ByteArray? get() = tech.manufacturer
            override val systemCode: ByteArray? get() = tech.systemCode
            override var timeoutMs: Int
                get() = tech.timeout
                set(value) { tech.timeout = value }
            override val isConnected: Boolean get() = tech.isConnected
            override fun connect() = tech.connect()
            override fun close() = tech.close()
            override fun transceive(data: ByteArray): ByteArray = tech.transceive(data)
        }
    }

    override fun nfcV(): NfcVPort? = NfcV.get(rawTag)?.let { tech ->
        object : NfcVPort {
            override val dsfId: Byte get() = tech.dsfId
            override val responseFlags: Byte get() = tech.responseFlags
            override val isConnected: Boolean get() = tech.isConnected
            override fun connect() = tech.connect()
            override fun close() = tech.close()
            override fun transceive(data: ByteArray): ByteArray = tech.transceive(data)
        }
    }

    override fun isoDep(): IsoDepPort? = IsoDep.get(rawTag)?.let { tech ->
        object : IsoDepPort {
            override val historicalBytes: ByteArray? get() = tech.historicalBytes
            override val hiLayerResponse: ByteArray? get() = tech.hiLayerResponse
            override var timeoutMs: Int
                get() = tech.timeout
                set(value) { tech.timeout = value }
            override val isConnected: Boolean get() = tech.isConnected
            override fun connect() = tech.connect()
            override fun close() = tech.close()
            override fun transceive(commandApdu: ByteArray): ByteArray = tech.transceive(commandApdu)
        }
    }

    override fun mifareClassic(): MifareClassicPort? = runCatching { MifareClassic.get(rawTag) }.getOrNull()?.let { tech ->
        object : MifareClassicPort {
            override val type: Int get() = tech.type
            override val sizeBytes: Int get() = tech.size
            override val sectorCount: Int get() = tech.sectorCount
            override val blockCount: Int get() = tech.blockCount
            override var timeoutMs: Int
                get() = tech.timeout
                set(value) { tech.timeout = value }
            override val isConnected: Boolean get() = tech.isConnected
            override fun connect() = tech.connect()
            override fun close() = tech.close()
            override fun sectorToBlock(sectorIndex: Int): Int = tech.sectorToBlock(sectorIndex)
            override fun getBlockCountInSector(sectorIndex: Int): Int = tech.getBlockCountInSector(sectorIndex)
            override fun authenticateSectorWithKeyA(sectorIndex: Int, key: ByteArray): Boolean =
                tech.authenticateSectorWithKeyA(sectorIndex, key)
            override fun authenticateSectorWithKeyB(sectorIndex: Int, key: ByteArray): Boolean =
                tech.authenticateSectorWithKeyB(sectorIndex, key)
            override fun readBlock(blockIndex: Int): ByteArray = tech.readBlock(blockIndex)
            override fun writeBlock(blockIndex: Int, data16: ByteArray) = tech.writeBlock(blockIndex, data16)
            override fun increment(blockIndex: Int, value: Int) = tech.increment(blockIndex, value)
            override fun decrement(blockIndex: Int, value: Int) = tech.decrement(blockIndex, value)
            override fun transfer(blockIndex: Int) = tech.transfer(blockIndex)
            override fun restore(blockIndex: Int) = tech.restore(blockIndex)
        }
    }

    override fun mifareUltralight(): UltralightPort? = MifareUltralight.get(rawTag)?.let { tech ->
        object : UltralightPort {
            override val type: Int get() = tech.type
            override var timeoutMs: Int
                get() = tech.timeout
                set(value) { tech.timeout = value }
            override val isConnected: Boolean get() = tech.isConnected
            override fun connect() = tech.connect()
            override fun close() = tech.close()
            override fun readPages(pageOffset: Int): ByteArray = tech.readPages(pageOffset)
            override fun writePage(pageOffset: Int, data4: ByteArray) = tech.writePage(pageOffset, data4)
            override fun transceive(data: ByteArray): ByteArray = tech.transceive(data)
        }
    }

    override fun ndef(): NdefPort? = Ndef.get(rawTag)?.let { tech ->
        object : NdefPort {
            override val type: String? get() = tech.type
            override val maxSize: Int get() = tech.maxSize
            override val isWritable: Boolean get() = tech.isWritable
            override val canMakeReadOnly: Boolean get() = tech.canMakeReadOnly()
            override val isConnected: Boolean get() = tech.isConnected
            override fun connect() = tech.connect()
            override fun close() = tech.close()
            override fun readRawNdefBytes(): ByteArray? =
                (runCatching { tech.ndefMessage }.getOrNull() ?: tech.cachedNdefMessage)?.toByteArray()
            override fun writeRawNdefBytes(rawMessage: ByteArray) =
                tech.writeNdefMessage(NdefMessage(rawMessage))
            override fun makeReadOnly(): Boolean = tech.makeReadOnly()
        }
    }

    override fun ndefFormatable(): NdefFormatablePort? = NdefFormatable.get(rawTag)?.let { tech ->
        object : NdefFormatablePort {
            override val isConnected: Boolean get() = tech.isConnected
            override fun connect() = tech.connect()
            override fun close() = tech.close()
            override fun formatRawNdef(rawMessage: ByteArray) =
                tech.format(NdefMessage(rawMessage))
            override fun formatReadOnlyRawNdef(rawMessage: ByteArray) =
                tech.formatReadOnly(NdefMessage(rawMessage))
        }
    }
}
