package cn.nfctoolbox.zeroui.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Downloads a wallpaper image over the network (20MB cap), decodes it with a
 * downsample so the result never exceeds 2560px on the long edge, and imports
 * it into the local history through [HomeBackground].
 *
 * Also resolves pasted gallery-pack share links (搜图神器 style) directly to
 * the original image URLs, so a share message can be applied as a wallpaper
 * without opening the landing page or installing anything.
 */
object NetworkWallpaper {

    private const val ConnectTimeout = 12000
    private const val ReadTimeout = 20000
    private const val MaxBytes = 20 * 1024 * 1024
    private const val MaxDimension = 2560
    private const val MaxApiBytes = 512 * 1024
    private const val MaxRedirects = 6
    private const val ShareEndpoint =
        "https://community-backend.soutushenqi.com/cykj_community/shares/content"

    /** Splits a multiline URL list into valid https URLs. */
    fun urls(raw: String): List<String> =
        raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { isHttpUrl(it) }
            .toList()

    private fun isHttpUrl(value: String): Boolean = try {
        URL(value).protocol.equals("https", ignoreCase = true)
    } catch (_: Throwable) {
        false
    }

    /**
     * Finds a pasted gallery-pack share link (any host, `stsq`/`yqbz`/… type)
     * inside arbitrary text; plain image URLs return null.
     */
    fun detectShare(text: String): ShareLink? =
        SharePattern.find(text)?.let { match ->
            ShareLink(match.groupValues[1], match.groupValues[2])
        }

    /**
     * Resolves a share link to the original full-size image URLs through the
     * same API the share page itself uses — no app install, no landing page.
     * Returns an empty list when the share expired or the network failed.
     */
    suspend fun resolveShare(link: ShareLink): List<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val key = link.id.drop(1)
                if (key.isEmpty()) return@runCatching emptyList()
                val url = URL(
                    "$ShareEndpoint?key=$key" +
                        "&productType=${link.type.uppercase()}" +
                        "&pageNum=0&shareType=PICTURE&pageSize=10",
                )
                val body = getText(url) ?: return@runCatching emptyList()
                val contents = JSONObject(body).getJSONArray("contents")
                (0 until contents.length())
                    .mapNotNull { index ->
                        runCatching { JSONObject(contents.getString(index)) }.getOrNull()
                    }
                    .sortedBy { it.optInt("order", 0) }
                    .mapNotNull { obj -> obj.optString("imageUrl").takeIf { it.startsWith("http") } }
                    .distinct()
            }.getOrDefault(emptyList())
        }

    /** Downloads [url] into the local wallpaper history; keeps [keep] name. */
    suspend fun import(context: Context, url: String, keep: String): String? =
        withContext(Dispatchers.IO) {
            val file = File(context.cacheDir, "wallpaper_download.tmp")
            try {
                // Callers show a toast on null; a failed download (HTTP error,
                // empty body, junk payload) must never escape as a crash. The
                // reason lands in the app log so failures are diagnosable.
                val downloaded = runCatching { download(URL(url.trim()), file) }
                    .onFailure { OpLog.record("wallpaper download failed: ${it.message}") }
                if (downloaded.isFailure) {
                    null
                } else {
                    runCatching { HomeBackground.importWallpaper(context, file, keep) }
                        .onFailure { OpLog.record("wallpaper decode failed: ${it.message}") }
                        .getOrNull()
                }
            } finally {
                file.delete()
            }
        }

    /** Downloads and decodes [url] into a downsampled bitmap (display only). */
    suspend fun fetchBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
        val file = File.createTempFile("wallpaper_mem_", ".tmp")
        try {
            download(URL(url.trim()), file)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            check(bounds.outWidth > 0 && bounds.outHeight > 0) { "not an image" }
            var sample = 1
            while (bounds.outWidth / sample > MaxDimension || bounds.outHeight / sample > MaxDimension) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.path, options)
                ?: error("decode failed")
        } finally {
            file.delete()
        }
    }

    /**
     * Share APIs require a custom `timestamp` header: unix seconds followed by
     * `((334 xor seconds) % 1000)` zero-padded to three digits.
     */
    private fun timestampHeader(): String {
        val seconds = System.currentTimeMillis() / 1000
        val suffix = ((334L xor seconds) % 1000L).toInt()
        return "$seconds" + suffix.toString().padStart(3, '0')
    }

    /** GET [url] with the share-API headers; null when the call fails. */
    private fun getText(url: URL): String? {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = ConnectTimeout
            connection.readTimeout = ReadTimeout
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "NEW-UI-Wallpaper/1.0")
            connection.setRequestProperty("timestamp", timestampHeader())
            connection.connect()
            require(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }
            val out = ByteArrayOutputStream()
            connection.getInputStream().use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    require(out.size() <= MaxApiBytes) { "share response too large" }
                }
            }
            return out.toString("UTF-8")
        } catch (_: Throwable) {
            return null
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Streams [url] into [target], capped at [MaxBytes]. Redirects are followed
     * manually (up to [MaxRedirects]) because random-wallpaper CDNs may land on
     * plain http; user-typed lists stay https-only through [urls].
     */
    private fun download(url: URL, target: File) {
        var current = url
        repeat(MaxRedirects) {
            val connection = current.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = ConnectTimeout
                connection.readTimeout = ReadTimeout
                connection.instanceFollowRedirects = false
                connection.requestMethod = "GET"
                connection.setRequestProperty("Accept", "image/*")
                connection.setRequestProperty("User-Agent", "NEW-UI-Wallpaper/1.0")
                connection.connect()
                val code = connection.responseCode
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    val location = connection.getHeaderField("Location")
                        ?: error("redirect without location")
                    // Random-wallpaper APIs redirect in odd shapes: protocol-
                    // relative ("//host/img") and absolute paths both appear.
                    current = when {
                        location.startsWith("//") -> URL("$current".substringBefore("//") + location)
                        location.startsWith("http") -> URL(location)
                        else -> URL(current, location)
                    }
                    OpLog.record("wallpaper redirect -> ${current.host}")
                    return@repeat
                }
                require(code in 200..299) { "HTTP $code" }
                val declared = connection.contentLengthLong
                require(declared <= 0 || declared <= MaxBytes) { "image over 20MB" }
                connection.getInputStream().use { input ->
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(16384)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            require(total <= MaxBytes) { "image over 20MB" }
                            output.write(buffer, 0, read)
                        }
                        require(total > 0) { "empty response" }
                    }
                }
                return
            } finally {
                connection.disconnect()
            }
        }
        error("too many redirects")
    }
}

/** A pasted gallery-pack share: the route type (`stsq`, `yqbz`, …) and id. */
data class ShareLink(val type: String, val id: String)

/** Matches `…/{type}/galleryPack/{id}` inside a pasted share message. */
private val SharePattern = Regex(
    """https?://\S+?/([A-Za-z0-9_-]+)/galleryPack/([A-Za-z0-9]+)""",
    RegexOption.IGNORE_CASE,
)
