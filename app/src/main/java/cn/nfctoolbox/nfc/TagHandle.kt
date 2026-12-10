package cn.nfctoolbox.nfc

interface TagHandle {
    val uid: ByteArray
    val techNames: List<String>
    val hardwareSupportsMifareClassic: Boolean

    fun nfcA(): NfcAPort?
    fun nfcB(): NfcBPort?
    fun nfcF(): NfcFPort?
    fun nfcV(): NfcVPort?
    fun isoDep(): IsoDepPort?
    fun mifareClassic(): MifareClassicPort?
    fun mifareUltralight(): UltralightPort?
    fun ndef(): NdefPort?
    fun ndefFormatable(): NdefFormatablePort?
}

interface CloseableTechPort : AutoCloseable {
    fun connect()
    val isConnected: Boolean
}

interface NfcAPort : CloseableTechPort {
    val atqa: ByteArray
    val sak: Short
    var timeoutMs: Int
    fun transceive(data: ByteArray): ByteArray
}

interface NfcBPort : CloseableTechPort {
    val applicationData: ByteArray?
    val protocolInfo: ByteArray?
    fun transceive(data: ByteArray): ByteArray
}

interface NfcFPort : CloseableTechPort {
    val manufacturer: ByteArray?
    val systemCode: ByteArray?
    var timeoutMs: Int
    fun transceive(data: ByteArray): ByteArray
}

interface NfcVPort : CloseableTechPort {
    val dsfId: Byte
    val responseFlags: Byte
    fun transceive(data: ByteArray): ByteArray
}

interface IsoDepPort : CloseableTechPort {
    val historicalBytes: ByteArray?
    val hiLayerResponse: ByteArray?
    var timeoutMs: Int
    fun transceive(commandApdu: ByteArray): ByteArray
}

interface MifareClassicPort : CloseableTechPort {
    val type: Int
    val sizeBytes: Int
    val sectorCount: Int
    val blockCount: Int
    var timeoutMs: Int
    fun sectorToBlock(sectorIndex: Int): Int
    fun getBlockCountInSector(sectorIndex: Int): Int
    fun authenticateSectorWithKeyA(sectorIndex: Int, key: ByteArray): Boolean
    fun authenticateSectorWithKeyB(sectorIndex: Int, key: ByteArray): Boolean
    fun readBlock(blockIndex: Int): ByteArray
    fun writeBlock(blockIndex: Int, data16: ByteArray)
    fun increment(blockIndex: Int, value: Int)
    fun decrement(blockIndex: Int, value: Int)
    fun transfer(blockIndex: Int)
    fun restore(blockIndex: Int)
}

interface UltralightPort : CloseableTechPort {
    val type: Int
    var timeoutMs: Int
    fun readPages(pageOffset: Int): ByteArray
    fun writePage(pageOffset: Int, data4: ByteArray)
    fun transceive(data: ByteArray): ByteArray
}

interface NdefPort : CloseableTechPort {
    val type: String?
    val maxSize: Int
    val isWritable: Boolean
    val canMakeReadOnly: Boolean
    fun readRawNdefBytes(): ByteArray?
    fun writeRawNdefBytes(rawMessage: ByteArray)
    fun makeReadOnly(): Boolean
}

interface NdefFormatablePort : CloseableTechPort {
    fun formatRawNdef(rawMessage: ByteArray)
    fun formatReadOnlyRawNdef(rawMessage: ByteArray)
}

inline fun <P : CloseableTechPort, R> P.useConnected(block: (P) -> R): R {
    if (!isConnected) connect()
    return try {
        block(this)
    } finally {
        runCatching { close() }
    }
}
