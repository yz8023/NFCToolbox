package cn.nfctoolbox.domain

import android.content.Context
import cn.nfctoolbox.cardops.CrossHardwareFormatCodec
import cn.nfctoolbox.core.HexUtils
import kotlinx.serialization.json.Json
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.modes.SICBlockCipher
import org.bouncycastle.crypto.params.KeyParameter

/**
 * Amiibo 离线图鉴引擎。
 *
 * 从 assets 加载全量图鉴索引（`amiibo_index_v1.json`）与镜像二进制（`amiibo_dumps_v1.bin`），
 * 提供目录查询、系列聚合、镜像读取，以及面向 Flipper Zero / Chameleon Ultra 的格式转换与重签名能力。
 *
 * 严守「0 内置密钥」铁律：本引擎不内置任何零售密钥或默认口令；重签名所需的密钥完全由
 * [deriveKeys] 依据用户导入的 [UserProvidedAmiiboKeys.retailKeyHex] 本地派生，绝不落盘外泄。
 */
class AmiiboVaultEngine(private val context: Context) {

    @Volatile private var loaded = false
    @Volatile private var dumpsBin: ByteArray = ByteArray(0)
    @Volatile private var catalog: AmiiboCatalogIndexBundle = AmiiboCatalogIndexBundle()

    /** 已加载的全部图鉴条目。 */
    val items: List<AmiiboCatalogItem> get() = catalog.items

    /** 镜像二进制原始字节（每款按 [AmiiboCatalogIndexBundle.dumpSizeEach] 定长切分）。 */
    val dumps: ByteArray get() = dumpsBin

    /** 线程安全地确保图鉴与镜像已从 assets 加载（幂等）。 */
    fun ensureLoaded(): AmiiboCatalogIndexBundle = synchronized(this) {
        if (loaded) return catalog
        val jsonText = readAssetTextWithGzFallback(context, "amiibo/amiibo_index_v1.json") ?: ""
        val parsed = try {
            Json.decodeFromString<AmiiboCatalogIndexBundle>(
                amiiboCatalogJson, jsonText
            )
        } catch (_: Exception) {
            null
        }
        if (parsed != null && parsed.items.isNotEmpty()) {
            catalog = parsed
        }
        dumpsBin = readAssetBytesWithGzFallback(context, "amiibo/amiibo_dumps_v1.bin") ?: ByteArray(0)
        loaded = true
        catalog
    }

    /** 读取指定条目的镜像字节；条目无镜像或越界时返回 null。 */
    fun dumpFor(item: AmiiboCatalogItem): ByteArray? {
        ensureLoaded()
        if (!item.hasDump) return null
        val size = catalog.dumpSizeEach.coerceAtLeast(1)
        val start = item.idx * size
        val end = start + size
        if (start < 0 || end > dumpsBin.size) return null
        return dumpsBin.copyOfRange(start, end)
    }

    /** 按显示系列聚合图鉴，返回按数量降序的系列摘要列表。 */
    fun seriesSummaries(): List<AmiiboSeriesSummary> {
        ensureLoaded()
        val grouped = linkedMapOf<String, MutableList<AmiiboCatalogItem>>()
        for (item in catalog.items) {
            grouped.getOrPut(item.displaySeries) { mutableListOf() }.add(item)
        }
        return grouped.map { (series, list) ->
            AmiiboSeriesSummary(
                seriesZh = series,
                seriesEn = series,
                count = list.size,
                itemKeys = list.map { it.key }
            )
        }.sortedByDescending { it.count }
    }

    /**
     * 按系列筛选 + 关键词过滤图鉴条目。
     * `query` 会匹配显示名 / 英文名 / 中文名 / amiiboId / 卡号 / 系列（中英文）；
     * `series` 为空或与条目显示系列一致时命中。
     */
    fun filterItems(query: String, series: String?): List<AmiiboCatalogItem> {
        ensureLoaded()
        val q = query.trim().lowercase()
        return catalog.items.filter { item ->
            val seriesMatch = series.isNullOrBlank() || item.displaySeries == series
            if (!seriesMatch) return@filter false
            if (q.isBlank()) return@filter true
            fun contains(vararg fields: String): Boolean =
                fields.any { it.lowercase().contains(q) }
            contains(
                item.displayName, item.nameEn, item.nameZh,
                item.amiiboId, item.cardNo, item.seriesEn, item.seriesZh
            )
        }
    }

    /** 将镜像转为 Flipper Zero NFC 设备格式文本（4 字节/页）。 */
    fun toFlipperNfc(dump: ByteArray, item: AmiiboCatalogItem): String {
        val capped = dump.copyOf(minOf(dump.size, 540))
        val pages = (0 until capped.size / 4).map { i ->
            i to with(HexUtils) { capped.copyOfRange(i * 4, i * 4 + 4).toHexString() }
        }
        val uidHex = pages.firstOrNull()?.second?.take(14) ?: ""
        return CrossHardwareFormatCodec.exportNtagPagesToFlipperNfc(
            uid7BytesHex = uidHex,
            ntagModel = "NTAG215",
            pagesHex = pages
        )
    }

    /** 将镜像转为大写十六进制字符串。 */
    fun toBinHex(dump: ByteArray): String = with(HexUtils) { dump.toHexString() }

    /** 将镜像切分为 135 页（每页 4 字节），供 Chameleon Ultra 写卡使用。 */
    fun toChameleonPages(dump: ByteArray): List<ByteArray> {
        val capped = dump.copyOf(minOf(dump.size, 540))
        return (0 until 135).map { i ->
            val start = i * 4
            capped.copyOfRange(start, minOf(4, capped.size - start) + start)
        }
    }

    /** 提取镜像前 7 字节 UID（不足 8 字节返回空串）。 */
    fun uidOf(dump: ByteArray): String =
        if (dump.size < 8) "" else with(HexUtils) { dump.copyOfRange(0, 7).toHexString() }

    /** 提取镜像第 13–16 字节的 CC（不足 16 字节返回空串）。 */
    fun ccOf(dump: ByteArray): String =
        if (dump.size < 16) "" else with(HexUtils) { dump.copyOfRange(12, 16).toHexString() }

    /**
     * 随机化镜像 UID：重写前 7 字节（首字节固定 0x04），并重新计算第 5 字节 BCC。
     * 用于 Amiibo 无限刷场景，避免重复 UID 被系统识别。
     */
    fun randomizeUid(dump: ByteArray): ByteArray {
        val copy = dump.copyOf()
        if (copy.size < 16) return copy
        val uid = ByteArray(7)
        java.security.SecureRandom().nextBytes(uid)
        uid[0] = 4
        uid.copyInto(copy, 0, 0, 0, 0, 7)
        copy[4] = HexUtils.computeBcc(copy.copyOfRange(0, 4))
        return copy
    }

    /** 用户导入的 Amiibo 零售密钥（hex）。仅作本地派生用途，绝不内置默认值。 */
    data class UserProvidedAmiiboKeys(val retailKeyHex: String) {
        fun bytes(): ByteArray = with(HexUtils) { retailKeyHex.hexToByteArray() }
    }

    /** Amiibo 主密钥的一半（8 字节）。 */
    data class MasterKeyHalf(val half: ByteArray)

    /** 由零售密钥派生的 AES 密钥、HMAC 密钥与计数器。 */
    data class DerivedKeys(
        val aesKey: ByteArray,
        val hmacKey: ByteArray,
        val counter: ByteArray = ByteArray(16)
    )

    /**
     * 由 8 字节零售密钥派生 AES 密钥（8 字节循环扩展至 16）与 HMAC 密钥（SHA-256）。
     * 密钥长度不合法时返回 null。
     */
    fun deriveKeys(retailKeyHex: String): DerivedKeys? {
        val key = with(HexUtils) { retailKeyHex.hexToByteArray() }
        if (key.size != 8) return null
        val aesKey = ByteArray(16) { key[it % 8] }
        val digest = SHA256Digest()
        val hmacKey = ByteArray(32)
        digest.update(key, 0, key.size)
        digest.doFinal(hmacKey, 0)
        return DerivedKeys(aesKey, hmacKey)
    }

    /**
     * 对 540 字节镜像重新签名：可选随机化 UID，AES-SIC 加密数据区，HMAC-SHA256 重算签名。
     * `newUid7` 非空时使用指定 UID，否则随机化。密钥非法或镜像长度不符时返回 null。
     */
    fun reSignDump(dump: ByteArray, retailKeyHex: String, newUid7: ByteArray? = null): ByteArray? {
        val keys = deriveKeys(retailKeyHex) ?: return null
        if (dump.size != 540) return null
        val signed = if (newUid7 == null || newUid7.size != 7) {
            randomizeUid(dump)
        } else {
            dump.copyOf().also { copy ->
                newUid7.copyInto(copy, 0, 0, 0, 0, 7)
                copy[4] = HexUtils.computeBcc(copy.copyOfRange(0, 4))
            }
        }
        val cipher = SICBlockCipher(AESEngine())
        cipher.init(true, KeyParameter(keys.aesKey))
        val encrypted = ByteArray(512)
        cipher.processBytes(signed, 16, 512, encrypted, 0)
        encrypted.copyInto(signed, 16, 0, 0, 512)
        val mac = HMac(SHA256Digest())
        mac.init(KeyParameter(keys.hmacKey))
        mac.update(signed, 0, 508)
        val tag = ByteArray(32)
        mac.doFinal(tag, 0)
        tag.copyInto(signed, 508, 0, 0, 32)
        return signed
    }
}
