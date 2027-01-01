package cn.nfctoolbox.zeroui.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import com.zeroui.kit.theme.GlassMode
import java.io.File
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONObject

/**
 * Appearance snapshots: full parameter backups of the current look. A
 * snapshot stores the encoded settings plus a wallpaper thumbnail, so the
 * gallery can show a preview ("what you get") before reusing it.
 */
object AppearanceSnapshots {

    private const val DIR = "appearance_snapshots"
    private const val MAX = 12

    /** One saved appearance; [id] names the JSON and its thumbnail. */
    data class Snapshot(val id: String, val time: Long)

    private fun dir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    /** All snapshots, newest first. */
    fun all(context: Context): List<Snapshot> =
        dir(context).listFiles { file -> file.extension == "json" }
            ?.map { Snapshot(it.nameWithoutExtension, it.lastModified()) }
            ?.sortedByDescending { it.time }
            ?: emptyList()

    /**
     * One snapshot payload: the per-STYLE configs plus the link relation
     * between them. [legacy] holds a pre-v2 snapshot (one bare config, saved
     * before per-style backups existed); it applies to the current style.
     */
    data class SnapshotPayload(
        val linked: Boolean,
        val configs: Map<String, AppSettings>,
        val legacy: AppSettings? = null,
    )

    /**
     * Saves the given config PER STYLE plus the link flag as a new snapshot;
     * [wallpaper] (nullable) is copied into a small thumbnail for the preview
     * card.
     */
    fun save(
        context: Context,
        configs: Map<String, AppSettings>,
        wallpaper: File?,
        linked: Boolean,
    ): String {
        val id = "snap${System.currentTimeMillis()}"
        val payload = JSONObject()
        payload.put("schemaVersion", 2)
        payload.put("linked", linked)
        val modes = JSONObject()
        configs.forEach { (slot, settings) ->
            modes.put(slot, SettingsCodec.encode(settings))
        }
        payload.put("modes", modes)
        File(dir(context), "$id.json").writeText(payload.toString())
        // The background travels WITH the snapshot: copy every included
        // style's wallpaper image so a restore can bring it back anywhere.
        val snapshotDir = dir(context)
        configs.forEach { (slot, settings) ->
            if (settings.homeBackground.isEmpty()) return@forEach
            runCatching {
                HomeBackground.file(context, settings.homeBackground)?.let { src ->
                    if (src.exists()) {
                        src.copyTo(File(snapshotDir, "$id.$slot.${src.extension}"), overwrite = true)
                    }
                }
            }
        }
        if (wallpaper != null && wallpaper.exists()) {
            runCatching {
                val bitmap = HomeBackground.decode(wallpaper, 360) ?: return@runCatching
                File(dir(context), "$id.png").outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 88, out)
                }
                bitmap.recycle()
            }
        }
        all(context).drop(MAX).forEach { delete(context, it.id) }
        return id
    }

    /** Decodes the payload of [id]; empty configs with a null legacy = unreadable. */
    fun loadPayload(context: Context, id: String): SnapshotPayload = runCatching {
        val file = File(dir(context), "$id.json")
        if (!file.exists()) return@runCatching SnapshotPayload(true, emptyMap())
        val raw = file.readText()
        val payload = JSONObject(raw)
        val modes = payload.optJSONObject("modes")
        if (modes == null) {
            // Pre-v2 snapshot: one bare encoded config for the current style.
            val legacy = runCatching { SettingsCodec.decode(raw) { _, _ -> } }.getOrNull()
            SnapshotPayload(true, emptyMap(), legacy)
        } else {
            val configs = StyleArchive.Slots.mapNotNull { slot ->
                val encoded = modes.optString(slot, "")
                if (encoded.isNotEmpty()) {
                    slot to runCatching { SettingsCodec.decode(encoded) { _, _ -> } }.getOrNull()
                } else {
                    null
                }
            }.toMap().filterValues { it != null }.mapValues { it.value!! }
            // v2.0 snapshots keyed by glass mode: re-slot each config by its
            // own style fields (the config carries uiStyle + glassMode).
            val bridged = configs.ifEmpty {
                GlassMode.entries.mapNotNull { mode ->
                    val encoded = modes.optString(mode.name, "")
                    if (encoded.isEmpty()) {
                        null
                    } else {
                        runCatching { SettingsCodec.decode(encoded) { _, _ -> } }.getOrNull()
                    }
                }.filterNotNull().associateBy { it.styleSlot() }
            }
            SnapshotPayload(payload.optBoolean("linked", true), bridged)
        }
    }.getOrDefault(SnapshotPayload(true, emptyMap()))

    /** Styles included in the snapshot, in display order. */
    fun themes(context: Context, id: String): List<String> =
        loadPayload(context, id).configs.keys
            .sortedBy { StyleArchive.Slots.indexOf(it).coerceAtLeast(999) }

    /** Thumbnail file of [id]; null when the snapshot has no wallpaper. */
    fun thumb(context: Context, id: String): File? =
        File(dir(context), "$id.png").takeIf { it.exists() }

    /** The wallpaper image stored in the snapshot for [slot]; null when none. */
    fun wallpaperFile(context: Context, id: String, slot: String): File? =
        dir(context).listFiles { file ->
            file.name.startsWith("$id.$slot.") && file.length() > 0
        }?.firstOrNull()

    /**
     * Restores the snapshot's own wallpaper for [slot] and returns [config]
     * with its background re-pointed at the imported history entry. Passing
     * [keep] protects the currently active background from being trimmed.
     */
    fun restoreConfigWithBackground(
        context: Context,
        id: String,
        slot: String,
        config: AppSettings,
        keep: String,
    ): AppSettings {
        val file = wallpaperFile(context, id, slot) ?: return config
        val imported = runCatching {
            HomeBackground.importWallpaper(context, file, keep)
        }.getOrNull() ?: return config
        return config.copy(homeBackground = imported)
    }

    /**
     * Packs [ids] (null = all) into a zip archive: per snapshot the config
     * json, its preview thumbnail and every stored background image.
     */
    fun zip(context: Context, ids: List<String>?): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val list = ids ?: all(context).map { it.id }
            list.forEach { id ->
                dir(context).listFiles { file -> file.name.startsWith("$id.") }
                    ?.sortedBy { it.name }
                    ?.forEach { file ->
                        zip.putNextEntry(ZipEntry("$id/${file.name}"))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
            }
        }
        return out.toByteArray()
    }

    /** Writes [bytes] as [name] into the SAF tree [treeUri]. */
    fun exportToTree(context: Context, treeUri: Uri, name: String, bytes: ByteArray): Uri? =
        runCatching {
            val doc = DocumentsContract.createDocument(
                context.contentResolver, treeUri, "application/zip", name,
            ) ?: return@runCatching null
            context.contentResolver.openOutputStream(doc)?.use { it.write(bytes) }
            doc
        }.getOrNull()

    /**
     * Exports [bytes] as [name] under the configured directory: a SAF tree
     * uri (content://…) goes through the DocumentsProvider, anything else is
     * a filesystem path resolved by [AppLog.resolveExportDir].
     */
    fun exportToConfigured(context: Context, configured: String, name: String, bytes: ByteArray): String? {
        val trimmed = configured.trim()
        if (trimmed.startsWith("content://")) {
            return exportToTree(context, Uri.parse(trimmed), name, bytes)?.toString()
        }
        val dir = resolveExportDir(context, trimmed) ?: return null
        return runCatching {
            dir.mkdirs()
            val file = File(dir, name)
            file.writeBytes(bytes)
            file.absolutePath
        }.getOrNull()
    }

    /**
     * Imports a zip pack produced by [zip] (or by any app built on this
     * template — the format is generic): per snapshot a config json, its
     * thumbnail and its background images. Returns the number of imported
     * snapshot configs; the MAX cap applies after import.
     */
    fun importZip(context: Context, bytes: ByteArray): Int {
        val target = dir(context)
        var imported = 0
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) {
                    // Entries are "snapXXX/snapXXX.json" style; take the base
                    // name so packs from other template-based apps import 1:1.
                    val name = entry.name.substringAfterLast('/')
                    if (name.startsWith("snap") && name.contains('.')) {
                        runCatching {
                            File(target, name).outputStream().use { zip.copyTo(it) }
                            if (name.endsWith(".json")) imported++
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        if (imported > 0) {
            // Same cap as saving: keep the newest snapshots only.
            all(context).drop(MAX).forEach { delete(context, it.id) }
        }
        return imported
    }

    /** Default archive file name, e.g. NEW-UI-appearance-1206-1533.zip. */
    fun exportFileName(): String =
        "NEW-UI-appearance-" +
            SimpleDateFormat("MMdd-HHmm", Locale.US).format(Date()) + ".zip"

    fun delete(context: Context, id: String) {
        File(dir(context), "$id.json").delete()
        File(dir(context), "$id.png").delete()
    }

    /** Label shown on the preview card, e.g. "06-07 14:22". */
    fun label(time: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(time))
}
