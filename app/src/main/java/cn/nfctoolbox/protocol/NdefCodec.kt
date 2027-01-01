package cn.nfctoolbox.protocol

import cn.nfctoolbox.core.HexUtils.formatMacAddress
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.normalizeMacAddress
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.*
import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

object NdefCodec {

    const val TNF_EMPTY: Short = 0x00
    const val TNF_WELL_KNOWN: Short = 0x01
    const val TNF_MIME_MEDIA: Short = 0x02
    const val TNF_ABSOLUTE_URI: Short = 0x03
    const val TNF_EXTERNAL_TYPE: Short = 0x04

    private val URI_PREFIXES = listOf(
        "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:",
        "ftp://anonymous:anonymous@", "ftp://ftp.", "ftps://", "sftp://", "smb://",
        "nfs://", "ftp://", "dav://", "news:", "telnet://", "imap:", "rtsp://", "urn:",
        "pop:", "sip:", "sips:", "tftp:", "btspp://", "btl2cap://", "btgoep://",
        "tcpobex://", "irdaobex://", "file://", "urn:epc:id:", "urn:epc:tag:",
        "urn:epc:pat:", "urn:epc:raw:", "urn:epc:", "urn:nfc:"
    )

    data class RawNdefRecord(
        val tnf: Short,
        val type: ByteArray,
        val id: ByteArray = ByteArray(0),
        val payload: ByteArray
    )

    fun encodeRawMessage(records: List<RawNdefRecord>): ByteArray {
        val actual = if (records.isEmpty()) {
            listOf(RawNdefRecord(TNF_EMPTY, ByteArray(0), ByteArray(0), ByteArray(0)))
        } else records
        val out = ByteArrayOutputStream()
        actual.forEachIndexed { idx, rec ->
            val mb = if (idx == 0) 0x80 else 0x00
            val me = if (idx == actual.lastIndex) 0x40 else 0x00
            val sr = if (rec.payload.size <= 255) 0x10 else 0x00
            val il = if (rec.id.isNotEmpty()) 0x08 else 0x00
            val header = mb or me or sr or il or (rec.tnf.toInt() and 0x07)
            out.write(header)
            out.write(rec.type.size and 0xFF)
            if (sr != 0) {
                out.write(rec.payload.size and 0xFF)
            } else {
                val lenBuf = ByteBuffer.allocate(4).putInt(rec.payload.size).array()
                out.write(lenBuf)
            }
            if (il != 0) out.write(rec.id.size and 0xFF)
            out.write(rec.type)
            if (il != 0) out.write(rec.id)
            out.write(rec.payload)
        }
        return out.toByteArray()
    }

    fun decodeRawMessage(bytes: ByteArray): List<RawNdefRecord> {
        if (bytes.isEmpty()) return emptyList()
        val result = mutableListOf<RawNdefRecord>()
        var offset = 0
        while (offset < bytes.size) {
            val header = bytes[offset++].toInt() and 0xFF
            val me = (header and 0x40) != 0
            val sr = (header and 0x10) != 0
            val il = (header and 0x08) != 0
            val tnf = (header and 0x07).toShort()

            if (offset >= bytes.size) break
            val typeLen = bytes[offset++].toInt() and 0xFF
            val payloadLen = if (sr) {
                if (offset >= bytes.size) break
                bytes[offset++].toInt() and 0xFF
            } else {
                if (offset + 4 > bytes.size) break
                val len = ByteBuffer.wrap(bytes, offset, 4).int
                offset += 4
                len
            }
            val idLen = if (il) {
                if (offset >= bytes.size) break
                bytes[offset++].toInt() and 0xFF
            } else 0

            if (offset + typeLen + idLen + payloadLen > bytes.size) break
            val type = bytes.copyOfRange(offset, offset + typeLen); offset += typeLen
            val id = bytes.copyOfRange(offset, offset + idLen); offset += idLen
            val payload = bytes.copyOfRange(offset, offset + payloadLen); offset += payloadLen

            result += RawNdefRecord(tnf, type, id, payload)
            if (me) break
        }
        return result
    }

    /** NDEF 编码结果缓存：相同模型列表序列化后缓存，避免重复编解码 */
    private val _encodeCache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
    private val _encodeCacheMaxSize = 64

    private fun modelsCacheKey(models: List<NdefRecordModel>): String {
        // 用模型摘要构造缓存键，避免对大列表做全量序列化
        return models.joinToString("|") { it.categoryTitleZh + ":" + it.summaryZh }
    }

    fun encodeModelsToNdefBytes(models: List<NdefRecordModel>): ByteArray {
        val key = modelsCacheKey(models)
        _encodeCache[key]?.let { return it }
        val rawList = models.flatMap { modelToRawRecords(it) }
        val result = encodeRawMessage(rawList)
        if (_encodeCache.size >= _encodeCacheMaxSize) {
            // 简单 LRU：移除最早插入的条目
            val firstKey = _encodeCache.keys.firstOrNull()
            if (firstKey != null) _encodeCache.remove(firstKey)
        }
        _encodeCache[key] = result
        return result
    }

    /** 清空编码缓存（内存回收时调用） */
    fun clearEncodeCache() {
        _encodeCache.clear()
    }

    fun modelToRawRecords(model: NdefRecordModel): List<RawNdefRecord> = when (model) {
        is NdefRecordModel.PlainText -> listOf(buildTextRecord(model.text, model.languageCode, model.utf16))
        is NdefRecordModel.Url -> listOf(buildUriRecord(model.url))
        is NdefRecordModel.SearchEngine -> {
            val encoded = URLEncoder.encode(model.keyword, "UTF-8")
            listOf(buildUriRecord(model.engine.urlTemplate.replace("{q}", encoded)))
        }
        is NdefRecordModel.VideoLink -> listOf(buildUriRecord(model.url))
        is NdefRecordModel.AudioLink -> listOf(buildUriRecord(model.url))
        is NdefRecordModel.AppLaunch -> buildList {
            if (!model.customSchemeUri.isNullOrBlank()) {
                add(buildUriRecord(model.customSchemeUri))
            }
            if (!model.fallbackDownloadUrl.isNullOrBlank()) {
                add(buildUriRecord(model.fallbackDownloadUrl.trim()))
            }
            if (model.includeAar || (model.customSchemeUri.isNullOrBlank() && model.fallbackDownloadUrl.isNullOrBlank())) {
                add(
                    RawNdefRecord(
                        tnf = TNF_EXTERNAL_TYPE,
                        type = "android.com:pkg".toByteArray(StandardCharsets.US_ASCII),
                        payload = model.packageName.toByteArray(StandardCharsets.UTF_8)
                    )
                )
            }
        }
        is NdefRecordModel.Email -> {
            val query = buildList {
                if (model.subject.isNotBlank()) add("subject=${urlEncode(model.subject)}")
                if (model.body.isNotBlank()) add("body=${urlEncode(model.body)}")
            }.joinToString("&")
            val uri = if (query.isEmpty()) "mailto:${model.to}" else "mailto:${model.to}?$query"
            listOf(buildUriRecord(uri))
        }
        is NdefRecordModel.ContactVCard -> listOf(buildVCardRecord(model))
        is NdefRecordModel.PhoneCall -> listOf(buildUriRecord("tel:${model.phoneNumber.trim()}"))
        is NdefRecordModel.Sms -> {
            val uri = if (model.message.isBlank()) {
                "sms:${model.phoneNumber.trim()}"
            } else {
                "sms:${model.phoneNumber.trim()}?body=${urlEncode(model.message)}"
            }
            listOf(buildUriRecord(uri))
        }
        is NdefRecordModel.GeoLocation -> {
            val uri = if (model.label.isBlank()) {
                "geo:${model.latitude},${model.longitude}"
            } else {
                "geo:${model.latitude},${model.longitude}?q=${model.latitude},${model.longitude}(${urlEncode(model.label)})"
            }
            listOf(buildUriRecord(uri))
        }
        is NdefRecordModel.CustomLocationUri -> listOf(buildUriRecord(model.uri))
        is NdefRecordModel.MapNavigation -> listOf(buildUriRecord(buildNavigationUri(model)))
        is NdefRecordModel.EmergencyContact -> buildList {
            add(buildUriRecord("tel:${model.emergencyPhone.trim()}"))
            val note = "紧急联系人: ${model.contactName} | 电话: ${model.emergencyPhone}" +
                (if (model.bloodType.isNotBlank()) " | 血型: ${model.bloodType}" else "") +
                (if (model.medicalNote.isNotBlank()) " | 医疗备注: ${model.medicalNote}" else "")
            add(buildTextRecord(note, "zh-CN", false))
        }
        is NdefRecordModel.BluetoothPairing -> listOf(buildBluetoothOobRecord(model))
        is NdefRecordModel.WifiNetwork -> listOf(buildWifiWpsRecord(model))
        is NdefRecordModel.SmartPoster -> listOf(buildSmartPosterRecord(model))
        is NdefRecordModel.ExternalType -> listOf(
            RawNdefRecord(
                tnf = TNF_EXTERNAL_TYPE,
                type = "${model.domain.lowercase()}:${model.type}".toByteArray(StandardCharsets.US_ASCII),
                payload = if (model.isHex) model.payloadHexOrUtf8.hexToByteArray() else model.payloadHexOrUtf8.toByteArray(StandardCharsets.UTF_8)
            )
        )
        is NdefRecordModel.MimeMedia -> listOf(
            RawNdefRecord(
                tnf = TNF_MIME_MEDIA,
                type = model.mimeType.lowercase().toByteArray(StandardCharsets.US_ASCII),
                payload = if (model.isHex) model.payloadHexOrUtf8.hexToByteArray() else model.payloadHexOrUtf8.toByteArray(StandardCharsets.UTF_8)
            )
        )
        NdefRecordModel.Empty -> listOf(RawNdefRecord(TNF_EMPTY, ByteArray(0), ByteArray(0), ByteArray(0)))
    }

    fun decodeNdefBytesToModels(bytes: ByteArray): List<NdefRecordModel> =
        decodeRawMessage(bytes).map { parseSingleRawRecord(it) }

    fun parseSingleRawRecord(rec: RawNdefRecord): NdefRecordModel {
        val typeStr = String(rec.type, StandardCharsets.US_ASCII)
        return when (rec.tnf) {
            TNF_EMPTY -> NdefRecordModel.Empty
            TNF_WELL_KNOWN -> when (typeStr) {
                "T" -> parseTextRecord(rec.payload)
                "U" -> classifyDecodedUri(parseUriPayload(rec.payload))
                "Sp" -> parseSmartPosterRecord(rec.payload)
                else -> NdefRecordModel.MimeMedia("well-known/$typeStr", rec.payload.toHexString(), isHex = true)
            }
            TNF_ABSOLUTE_URI -> classifyDecodedUri(typeStr)
            TNF_MIME_MEDIA -> when (typeStr.lowercase()) {
                "application/vnd.wfa.wsc" -> parseWifiWpsRecord(rec.payload)
                "application/vnd.bluetooth.ep.oob", "application/vnd.bluetooth.le.oob" ->
                    parseBluetoothOobRecord(rec.payload, isBle = typeStr.contains(".le."))
                "text/vcard", "text/x-vcard" -> parseVCardPayload(String(rec.payload, StandardCharsets.UTF_8))
                else -> {
                    val isPrintable = rec.payload.all { b -> val c = b.toInt() and 0xFF; c == 9 || c == 10 || c == 13 || c in 32..126 || c >= 128 }
                    if (isPrintable) NdefRecordModel.MimeMedia(typeStr, String(rec.payload, StandardCharsets.UTF_8), isHex = false)
                    else NdefRecordModel.MimeMedia(typeStr, rec.payload.toHexString(), isHex = true)
                }
            }
            TNF_EXTERNAL_TYPE -> {
                if (typeStr == "android.com:pkg") {
                    NdefRecordModel.AppLaunch(packageName = String(rec.payload, StandardCharsets.UTF_8), includeAar = true)
                } else {
                    val parts = typeStr.split(":", limit = 2)
                    val domain = parts.getOrElse(0) { "ext" }
                    val extType = parts.getOrElse(1) { typeStr }
                    NdefRecordModel.ExternalType(domain, extType, rec.payload.toHexString(), isHex = true)
                }
            }
            else -> NdefRecordModel.MimeMedia("tnf-${rec.tnf}/$typeStr", rec.payload.toHexString(), isHex = true)
        }
    }

    private fun buildTextRecord(text: String, lang: String, utf16: Boolean): RawNdefRecord {
        val langBytes = lang.take(63).toByteArray(StandardCharsets.US_ASCII)
        val charset = if (utf16) StandardCharsets.UTF_16BE else StandardCharsets.UTF_8
        val textBytes = text.toByteArray(charset)
        val status = ((if (utf16) 0x80 else 0x00) or langBytes.size).toByte()
        return RawNdefRecord(
            tnf = TNF_WELL_KNOWN,
            type = "T".toByteArray(StandardCharsets.US_ASCII),
            payload = byteArrayOf(status) + langBytes + textBytes
        )
    }

    private fun parseTextRecord(payload: ByteArray): NdefRecordModel.PlainText {
        if (payload.isEmpty()) return NdefRecordModel.PlainText("")
        val status = payload[0].toInt() and 0xFF
        val utf16 = (status and 0x80) != 0
        val langLen = status and 0x3F
        if (1 + langLen > payload.size) return NdefRecordModel.PlainText(String(payload, StandardCharsets.UTF_8))
        val lang = String(payload, 1, langLen, StandardCharsets.US_ASCII)
        val charset = if (utf16) StandardCharsets.UTF_16BE else StandardCharsets.UTF_8
        val text = String(payload, 1 + langLen, payload.size - 1 - langLen, charset)
        return NdefRecordModel.PlainText(text, lang.ifBlank { "zh-CN" }, utf16)
    }

    fun buildUriRecord(uri: String): RawNdefRecord {
        var matchedIndex = 0
        var rest = uri
        for (i in 1 until URI_PREFIXES.size) {
            val prefix = URI_PREFIXES[i]
            if (uri.startsWith(prefix, ignoreCase = true)) {
                matchedIndex = i
                rest = uri.substring(prefix.length)
                break
            }
        }
        val restBytes = rest.toByteArray(StandardCharsets.UTF_8)
        return RawNdefRecord(
            tnf = TNF_WELL_KNOWN,
            type = "U".toByteArray(StandardCharsets.US_ASCII),
            payload = byteArrayOf(matchedIndex.toByte()) + restBytes
        )
    }

    private fun parseUriPayload(payload: ByteArray): String {
        if (payload.isEmpty()) return ""
        val prefixIdx = payload[0].toInt() and 0xFF
        val prefix = URI_PREFIXES.getOrElse(prefixIdx) { "" }
        return prefix + String(payload, 1, payload.size - 1, StandardCharsets.UTF_8)
    }

    private fun classifyDecodedUri(uri: String): NdefRecordModel {
        val lower = uri.lowercase()
        return when {
            lower.startsWith("tel:") -> NdefRecordModel.PhoneCall(uri.substring(4))
            lower.startsWith("sms:") -> {
                val raw = uri.substring(4)
                val num = raw.substringBefore('?')
                val body = raw.substringAfter("body=", "").let { if (it.isEmpty()) "" else urlDecode(it.substringBefore('&')) }
                NdefRecordModel.Sms(num, body)
            }
            lower.startsWith("mailto:") -> {
                val raw = uri.substring(7)
                val to = raw.substringBefore('?')
                val params = raw.substringAfter('?', "")
                val subject = extractQueryParam(params, "subject")
                val body = extractQueryParam(params, "body")
                NdefRecordModel.Email(to, subject, body)
            }
            lower.startsWith("geo:") -> {
                val coords = uri.substring(4).substringBefore('?').split(',')
                val lat = coords.getOrNull(0)?.toDoubleOrNull() ?: 0.0
                val lng = coords.getOrNull(1)?.toDoubleOrNull() ?: 0.0
                val label = Regex("\\((.*?)\\)").find(uri)?.groupValues?.getOrNull(1)?.let { urlDecode(it) }.orEmpty()
                NdefRecordModel.GeoLocation(lat, lng, label)
            }
            lower.startsWith("amapuri://") || lower.startsWith("androidamap://") ->
                NdefRecordModel.CustomLocationUri(uri, "高德地图导航/位置")
            lower.startsWith("baidumap://") ->
                NdefRecordModel.CustomLocationUri(uri, "百度地图导航/位置")
            lower.startsWith("http://") || lower.startsWith("https://") -> NdefRecordModel.Url(uri)
            else -> NdefRecordModel.CustomLocationUri(uri, "应用协议 URI")
        }
    }

    private fun buildNavigationUri(nav: NdefRecordModel.MapNavigation): String {
        val nameEnc = urlEncode(nav.destinationName)
        return when (nav.mapVendor) {
            MapVendor.AMAP -> "amapuri://route/plan/?dlat=${nav.latitude}&dlon=${nav.longitude}&dname=$nameEnc&dev=0&t=0"
            MapVendor.BAIDU_MAP -> "baidumap://map/direction?destination=latlng:${nav.latitude},${nav.longitude}|name:$nameEnc&mode=${nav.mode}&src=cn.nfctoolbox"
            MapVendor.TENCENT_MAP -> "qqmap://map/routeplan?type=drive&to=$nameEnc&tocoord=${nav.latitude},${nav.longitude}"
            MapVendor.GOOGLE_MAPS -> "google.navigation:q=${nav.latitude},${nav.longitude}"
        }
    }

    private fun buildWifiWpsRecord(wifi: NdefRecordModel.WifiNetwork): RawNdefRecord {
        val cred = ByteArrayOutputStream()
        fun writeTlv(tag: Int, value: ByteArray) {
            cred.write((tag ushr 8) and 0xFF)
            cred.write(tag and 0xFF)
            cred.write((value.size ushr 8) and 0xFF)
            cred.write(value.size and 0xFF)
            cred.write(value)
        }
        fun shortBytes(v: Int) = byteArrayOf(((v ushr 8) and 0xFF).toByte(), (v and 0xFF).toByte())

        writeTlv(0x1026, byteArrayOf(0x01))
        writeTlv(0x1045, wifi.ssid.toByteArray(StandardCharsets.UTF_8))
        writeTlv(0x1003, shortBytes(wifi.authType.wpsCode))
        writeTlv(0x100F, shortBytes(wifi.encryptionType.wpsCode))
        writeTlv(0x1027, wifi.password.toByteArray(StandardCharsets.UTF_8))
        writeTlv(0x1020, byteArrayOf(-1, -1, -1, -1, -1, -1))

        val credBytes = cred.toByteArray()
        val root = ByteArrayOutputStream()
        root.write(0x10); root.write(0x0E)
        root.write((credBytes.size ushr 8) and 0xFF)
        root.write(credBytes.size and 0xFF)
        root.write(credBytes)

        return RawNdefRecord(
            tnf = TNF_MIME_MEDIA,
            type = "application/vnd.wfa.wsc".toByteArray(StandardCharsets.US_ASCII),
            payload = root.toByteArray()
        )
    }

    private fun parseWifiWpsRecord(payload: ByteArray): NdefRecordModel.WifiNetwork {
        var ssid = ""
        var password = ""
        var authCode = WifiAuthType.WPA2_PSK.wpsCode
        var encCode = WifiEncryptionType.AES.wpsCode

        fun scanTlv(buf: ByteArray) {
            var pos = 0
            while (pos + 4 <= buf.size) {
                val tag = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
                val len = ((buf[pos + 2].toInt() and 0xFF) shl 8) or (buf[pos + 3].toInt() and 0xFF)
                pos += 4
                if (pos + len > buf.size) break
                val value = buf.copyOfRange(pos, pos + len)
                pos += len
                when (tag) {
                    0x100E -> scanTlv(value)
                    0x1045 -> ssid = String(value, StandardCharsets.UTF_8)
                    0x1027 -> password = String(value, StandardCharsets.UTF_8)
                    0x1003 -> if (value.size >= 2) authCode = ((value[0].toInt() and 0xFF) shl 8) or (value[1].toInt() and 0xFF)
                    0x100F -> if (value.size >= 2) encCode = ((value[0].toInt() and 0xFF) shl 8) or (value[1].toInt() and 0xFF)
                }
            }
        }
        scanTlv(payload)
        val auth = WifiAuthType.entries.find { it.wpsCode == authCode } ?: WifiAuthType.WPA2_PSK
        val enc = WifiEncryptionType.entries.find { it.wpsCode == encCode } ?: WifiEncryptionType.AES
        return NdefRecordModel.WifiNetwork(ssid = ssid, password = password, authType = auth, encryptionType = enc)
    }

    private fun buildBluetoothOobRecord(bt: NdefRecordModel.BluetoothPairing): RawNdefRecord {
        val macBigEndian = normalizeMacAddress(bt.macAddress)
        val macLittleEndian = macBigEndian.reversedArray()
        val eir = ByteArrayOutputStream()

        if (bt.deviceName.isNotBlank()) {
            val nameBytes = bt.deviceName.toByteArray(StandardCharsets.UTF_8)
            eir.write(nameBytes.size + 1)
            eir.write(0x09)
            eir.write(nameBytes)
        }
        if (!bt.isBle && bt.deviceClassHex.length == 6) {
            val cod = bt.deviceClassHex.hexToByteArray()
            eir.write(4)
            eir.write(0x0D)
            eir.write(cod)
        }
        val eirBytes = eir.toByteArray()
        val totalLen = 2 + 6 + eirBytes.size
        val payload = ByteArrayOutputStream()
        payload.write(totalLen and 0xFF)
        payload.write((totalLen ushr 8) and 0xFF)
        payload.write(macLittleEndian)
        payload.write(eirBytes)

        val mime = if (bt.isBle) "application/vnd.bluetooth.le.oob" else "application/vnd.bluetooth.ep.oob"
        return RawNdefRecord(
            tnf = TNF_MIME_MEDIA,
            type = mime.toByteArray(StandardCharsets.US_ASCII),
            payload = payload.toByteArray()
        )
    }

    private fun parseBluetoothOobRecord(payload: ByteArray, isBle: Boolean): NdefRecordModel.BluetoothPairing {
        if (payload.size < 8) return NdefRecordModel.BluetoothPairing("00:00:00:00:00:00", isBle = isBle)
        val macBigEndian = payload.copyOfRange(2, 8).reversedArray()
        var name = ""
        var codHex = "040424"
        var pos = 8
        while (pos < payload.size) {
            val fieldLen = payload[pos++].toInt() and 0xFF
            if (fieldLen == 0 || pos + fieldLen > payload.size) break
            val eirType = payload[pos].toInt() and 0xFF
            val data = payload.copyOfRange(pos + 1, pos + fieldLen)
            pos += fieldLen
            when (eirType) {
                0x08, 0x09 -> name = String(data, StandardCharsets.UTF_8)
                0x0D -> if (data.size == 3) codHex = data.toHexString()
            }
        }
        return NdefRecordModel.BluetoothPairing(formatMacAddress(macBigEndian), name, isBle, codHex)
    }

    private fun buildVCardRecord(card: NdefRecordModel.ContactVCard): RawNdefRecord {
        val sb = StringBuilder()
        sb.appendLine("BEGIN:VCARD")
        sb.appendLine("VERSION:3.0")
        sb.appendLine("FN:${card.fullName}")
        if (card.phone.isNotBlank()) sb.appendLine("TEL;TYPE=CELL:${card.phone}")
        if (card.organization.isNotBlank()) sb.appendLine("ORG:${card.organization}")
        if (card.title.isNotBlank()) sb.appendLine("TITLE:${card.title}")
        if (card.email.isNotBlank()) sb.appendLine("EMAIL:${card.email}")
        if (card.address.isNotBlank()) sb.appendLine("ADR:;;${card.address};;;;")
        if (card.website.isNotBlank()) sb.appendLine("URL:${card.website}")
        if (card.note.isNotBlank()) sb.appendLine("NOTE:${card.note}")
        sb.append("END:VCARD")
        return RawNdefRecord(
            tnf = TNF_MIME_MEDIA,
            type = "text/vcard".toByteArray(StandardCharsets.US_ASCII),
            payload = sb.toString().toByteArray(StandardCharsets.UTF_8)
        )
    }

    private fun parseVCardPayload(vcard: String): NdefRecordModel.ContactVCard {
        var fn = ""; var tel = ""; var org = ""; var title = ""; var email = ""; var adr = ""; var url = ""; var note = ""
        vcard.lineSequence().forEach { line ->
            val upper = line.uppercase()
            val value = line.substringAfter(':', "").trim()
            when {
                upper.startsWith("FN:") || upper.startsWith("FN;") -> fn = value
                upper.startsWith("TEL") -> if (tel.isEmpty()) tel = value
                upper.startsWith("ORG") -> org = value
                upper.startsWith("TITLE") -> title = value
                upper.startsWith("EMAIL") -> email = value
                upper.startsWith("ADR") -> adr = value.trim(';')
                upper.startsWith("URL") -> url = value
                upper.startsWith("NOTE") -> note = value
            }
        }
        return NdefRecordModel.ContactVCard(
            fullName = fn, phone = tel, organization = org, title = title,
            email = email, address = adr, website = url, note = note,
            isBusinessCard = org.isNotBlank() || title.isNotBlank()
        )
    }

    private fun buildSmartPosterRecord(sp: NdefRecordModel.SmartPoster): RawNdefRecord {
        val innerRecords = listOf(
            buildUriRecord(sp.uri),
            buildTextRecord(sp.title, sp.languageCode, false),
            RawNdefRecord(TNF_WELL_KNOWN, "act".toByteArray(StandardCharsets.US_ASCII), payload = byteArrayOf(sp.action.code))
        )
        return RawNdefRecord(
            tnf = TNF_WELL_KNOWN,
            type = "Sp".toByteArray(StandardCharsets.US_ASCII),
            payload = encodeRawMessage(innerRecords)
        )
    }

    private fun parseSmartPosterRecord(payload: ByteArray): NdefRecordModel.SmartPoster {
        val inner = decodeRawMessage(payload)
        var uri = ""
        var title = ""
        var lang = "zh-CN"
        var action = SmartPosterAction.DO_ACTION
        for (r in inner) {
            val t = String(r.type, StandardCharsets.US_ASCII)
            when {
                r.tnf == TNF_WELL_KNOWN && t == "U" -> uri = parseUriPayload(r.payload)
                r.tnf == TNF_WELL_KNOWN && t == "T" -> {
                    val txt = parseTextRecord(r.payload)
                    title = txt.text; lang = txt.languageCode
                }
                r.tnf == TNF_WELL_KNOWN && t == "act" && r.payload.isNotEmpty() -> {
                    action = SmartPosterAction.entries.find { it.code == r.payload[0] } ?: SmartPosterAction.DO_ACTION
                }
            }
        }
        return NdefRecordModel.SmartPoster(uri, title, lang, action)
    }

    private fun urlEncode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun urlDecode(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
    private fun extractQueryParam(query: String, key: String): String =
        query.split('&').firstOrNull { it.startsWith("$key=", ignoreCase = true) }
            ?.substringAfter('=')?.let { urlDecode(it) }.orEmpty()
}
