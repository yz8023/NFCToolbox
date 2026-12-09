package cn.nfctoolbox.domain

import android.content.Context
import java.io.ByteArrayOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 离线 Amiibo 全量图鉴索引（`assets/amiibo/amiibo_index_v1.json`）。
 * 聚合去重自主流开源仓库，内置上千款目录条目（NTAG215 540B 镜像 + v3 2K 芯片条目）。
 * 严守「0 内置密钥」铁律：本结构仅描述公开图鉴目录，不包含任何解密密钥或默认口令。
 */
@Serializable
data class AmiiboCatalogIndexBundle(
    val version: String = "1",
    val totalCount: Int = 0,
    val officialCount: Int = 0,
    val specialVariantCount: Int = 0,
    val dumpSizeEach: Int = 540,
    val sources: List<String> = emptyList(),
    val items: List<AmiiboCatalogItem> = emptyList()
)

/** 单款 Amiibo 图鉴条目。`idx` 指向 [AmiiboVaultEngine] 中 `amiibo_dumps_v1.bin` 的镜像偏移（-1 表示无镜像）。 */
@Serializable
data class AmiiboCatalogItem(
    val key: String,
    val amiiboId: String = "",
    val seriesEn: String = "",
    val seriesZh: String = "",
    val subSeriesZh: String = "",
    val typeZh: String = "",
    val cardNo: String = "",
    val nameEn: String = "",
    val nameZh: String = "",
    val releaseDate: String = "",
    val isSpecialVariant: Boolean = false,
    val sourceRepo: String = "",
    val idx: Int = -1
) {
    val displayName: String
        get() = nameZh.ifBlank { nameEn }.ifBlank { amiiboId }

    val displaySeries: String
        get() = subSeriesZh.ifBlank { seriesZh }.ifBlank { seriesEn }

    val hasDump: Boolean get() = idx >= 0
}

/** 按系列聚合的图鉴摘要（用于侧栏系列筛选）。 */
@Serializable
data class AmiiboSeriesSummary(
    val seriesZh: String,
    val seriesEn: String,
    val count: Int,
    val itemKeys: List<String> = emptyList()
)

/**
 * 打开 assets 资源并兼容 `.gz` 兜底：
 * aapt2 打包时会把 `src/main/assets` 下的 `*.gz` 解压并去掉 `.gz` 后缀，
 * 因此运行时需先尝试原文件名，再尝试 `.gz` 文件名。
 */
fun openAssetWithGzFallback(context: Context, assetPath: String): java.io.InputStream? {
    val plain = try {
        context.assets.open(assetPath)
    } catch (_: java.io.IOException) {
        null
    }
    if (plain != null) return plain
    val gzPath = if (assetPath.endsWith(".gz")) assetPath else assetPath + ".gz"
    return try {
        context.assets.open(gzPath)
    } catch (_: java.io.IOException) {
        null
    }
}

/** 读取 assets 文本内容，自动识别 GZIP 并兜底 `.gz` 文件名。 */
fun readAssetTextWithGzFallback(context: Context, assetPath: String): String? {
    val stream = openAssetWithGzFallback(context, assetPath) ?: return null
    return stream.use { input ->
        val head = ByteArray(2)
        var read = 0
        while (read < 2) {
            val n = input.read(head, read, 2 - read)
            if (n <= 0) break
            read += n
        }
        if (read == 2 && head[0].toInt() == 0x1F && head[1].toInt() == 0x8B) {
            java.util.zip.GZIPInputStream(input).use { gzip ->
                gzip.bufferedReader(Charsets.UTF_8).readText()
            }
        } else {
            // 非 gzip：把已读的 2 字节与剩余内容拼回
            val rest = input.readBytes()
            ByteArrayOutputStream().also { out ->
                out.write(head, 0, read)
                out.write(rest)
            }.toString(Charsets.UTF_8)
        }
    }
}

/** 读取 assets 二进制内容，自动识别 GZIP 并兜底 `.gz` 文件名。 */
fun readAssetBytesWithGzFallback(context: Context, assetPath: String): ByteArray? {
    val stream = openAssetWithGzFallback(context, assetPath) ?: return null
    return stream.use { input ->
        val head = ByteArray(2)
        var read = 0
        while (read < 2) {
            val n = input.read(head, read, 2 - read)
            if (n <= 0) break
            read += n
        }
        if (read == 2 && head[0].toInt() == 0x1F && head[1].toInt() == 0x8B) {
            java.util.zip.GZIPInputStream(input).use { it.readBytes() }
        } else {
            ByteArrayOutputStream().also { out ->
                out.write(head, 0, read)
                out.write(input.readBytes())
            }.toByteArray()
        }
    }
}

/** 默认图鉴 JSON 解码器（宽松模式，忽略未知字段）。 */
val amiiboCatalogJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}
