package cn.nfctoolbox.zeroui.data

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import kotlin.math.max

/**
 * Reads the live system wallpaper. Used by the "System wallpaper" home
 * background source; all files access is only requested when the platform
 * refuses the normal wallpaper APIs.
 */
object SystemWallpaper {

    fun load(context: Context): Drawable? {
        val manager = WallpaperManager.getInstance(context)
        try {
            manager.getDrawable()?.let { return it }
        } catch (_: SecurityException) {
        } catch (_: RuntimeException) {
        }
        return try {
            val descriptor = manager.getWallpaperFile(WallpaperManager.FLAG_SYSTEM) ?: return null
            descriptor.use {
                val bitmap = BitmapFactory.decodeFileDescriptor(it.fileDescriptor)
                bitmap?.let { b -> BitmapDrawable(context.resources, b) }
            }
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    fun isAvailable(context: Context): Boolean = load(context) != null

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    fun allFilesAccessSettingsIntent(context: Context): Intent =
        Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION")
            .setData(Uri.parse("package:${context.packageName}"))

    fun toBitmap(drawable: Drawable): Bitmap? {
        // The system hands out drawables whose bitmap it still owns and may
        // recycle at any time (wallpaper updates) — drawing it later crashes
        // with "trying to use a recycled bitmap". Always return our own copy.
        if (drawable is BitmapDrawable) {
            val src = drawable.bitmap ?: return null
            if (!src.isRecycled) {
                runCatching { return src.copy(Bitmap.Config.ARGB_8888, false) }
            }
        }
        val width = max(drawable.intrinsicWidth, 1)
        val height = max(drawable.intrinsicHeight, 1)
        return try {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap
        } catch (_: Throwable) {
            null
        }
    }
}
