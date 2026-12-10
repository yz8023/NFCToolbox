package cn.nfctoolbox.zeroui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.annotation.StringRes
import cn.nfctoolbox.R
import cn.nfctoolbox.zeroui.data.HomeBackground
import java.io.File

/**
 * Locally generated soft wallpapers for people who dislike busy images:
 * a near-white base with pastel halos and small dot glows, rendered on
 * device (no network, no assets). Deterministic rendering keeps the
 * history digest stable, so re-applying a preset keeps its strip position.
 */
object SoftWallpaper {

    /** One pastel glow: relative centre (0..1), relative radius, ARGB colour. */
    data class Halo(val cx: Float, val cy: Float, val r: Float, val argb: Int)

    data class Preset(
        val id: String,
        @StringRes val labelRes: Int,
        val base: Int,
        val halos: List<Halo>,
    )

    private fun argb(a: Int, r: Int, g: Int, b: Int) =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    val presets: List<Preset> = listOf(
        Preset("soft01", R.string.soft_wp_01, argb(255, 247, 245, 243), listOf(
            Halo(0.72f, 0.30f, 0.60f, argb(130, 255, 208, 180)),
            Halo(0.24f, 0.68f, 0.55f, argb(120, 180, 208, 246)),
            Halo(0.50f, 0.44f, 0.34f, argb(90, 255, 226, 205)),
            Halo(0.50f, 0.44f, 0.16f, argb(150, 255, 255, 255)),
        )),
        Preset("soft02", R.string.soft_wp_02, argb(255, 251, 247, 240), listOf(
            Halo(0.30f, 0.28f, 0.62f, argb(125, 255, 228, 198)),
            Halo(0.74f, 0.62f, 0.58f, argb(110, 255, 214, 216)),
            Halo(0.52f, 0.50f, 0.15f, argb(140, 255, 252, 244)),
        )),
        Preset("soft03", R.string.soft_wp_03, argb(255, 244, 246, 249), listOf(
            Halo(0.50f, 0.30f, 0.64f, argb(130, 214, 208, 255)),
            Halo(0.26f, 0.74f, 0.52f, argb(105, 198, 238, 224)),
            Halo(0.50f, 0.34f, 0.18f, argb(150, 255, 255, 255)),
        )),
        Preset("soft04", R.string.soft_wp_04, argb(255, 245, 247, 244), listOf(
            Halo(0.70f, 0.26f, 0.58f, argb(115, 206, 232, 210)),
            Halo(0.30f, 0.72f, 0.55f, argb(110, 246, 228, 200)),
            Halo(0.48f, 0.48f, 0.14f, argb(135, 255, 255, 255)),
        )),
        Preset("soft05", R.string.soft_wp_05, argb(255, 247, 244, 247), listOf(
            Halo(0.26f, 0.24f, 0.74f, argb(120, 250, 214, 222)),
            Halo(0.78f, 0.78f, 0.62f, argb(95, 206, 224, 250)),
            Halo(0.38f, 0.30f, 0.15f, argb(145, 255, 255, 255)),
        )),
        Preset("soft06", R.string.soft_wp_06, argb(255, 244, 245, 248), listOf(
            Halo(0.24f, 0.28f, 0.52f, argb(115, 188, 226, 232)),
            Halo(0.70f, 0.44f, 0.52f, argb(110, 252, 219, 196)),
            Halo(0.44f, 0.78f, 0.54f, argb(100, 196, 214, 248)),
            Halo(0.52f, 0.50f, 0.13f, argb(135, 255, 255, 255)),
        )),
        Preset("soft07", R.string.soft_wp_07, argb(255, 248, 245, 242), listOf(
            Halo(0.30f, 0.30f, 0.68f, argb(120, 250, 224, 190)),
            Halo(0.70f, 0.68f, 0.64f, argb(115, 206, 212, 246)),
            Halo(0.50f, 0.48f, 0.16f, argb(140, 255, 255, 255)),
        )),
        Preset("soft08", R.string.soft_wp_08, argb(255, 246, 246, 243), listOf(
            Halo(0.30f, 0.36f, 0.60f, argb(110, 204, 236, 222)),
            Halo(0.68f, 0.60f, 0.56f, argb(105, 250, 220, 220)),
            Halo(0.50f, 0.45f, 0.20f, argb(140, 255, 255, 255)),
        )),
        Preset("soft09", R.string.soft_wp_09, argb(255, 249, 245, 239), listOf(
            Halo(0.50f, 0.30f, 0.62f, argb(120, 240, 224, 208)),
            Halo(0.42f, 0.74f, 0.52f, argb(100, 246, 222, 212)),
            Halo(0.50f, 0.40f, 0.14f, argb(135, 255, 255, 255)),
        )),
    )

    fun preset(id: String): Preset? = presets.firstOrNull { it.id == id }

    /** Renders the preset at [width]x[height]; deterministic per (id, size). */
    fun render(preset: Preset, width: Int, height: Int): Bitmap {
        val w = width.coerceAtLeast(64)
        val h = height.coerceAtLeast(64)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(preset.base)
        val maxSide = maxOf(w, h).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (halo in preset.halos) {
            val r = halo.r * maxSide
            val cx = halo.cx * w
            val cy = halo.cy * h
            paint.shader = RadialGradient(
                cx, cy, r,
                intArrayOf(halo.argb, halo.argb, Color.TRANSPARENT),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(cx - r, cy - r, cx + r, cy + r, paint)
        }
        paint.shader = null
        return bitmap
    }

    fun thumb(preset: Preset, width: Int = 132, height: Int = 286): Bitmap =
        render(preset, width, height)

    /**
     * Renders at screen size and stores the image in the wallpaper history
     * (same pipeline as imports, so slots/snapshots keep working). Returns
     * the stored file name, or null on failure.
     */
    fun apply(context: Context, preset: Preset, keep: String): String? {
        val metrics = context.resources.displayMetrics
        val bitmap = render(preset, metrics.widthPixels, metrics.heightPixels)
        val tmp = File(context.cacheDir, "${preset.id}.png")
        runCatching {
            tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.getOrNull() ?: return null.also { bitmap.recycle() }
        bitmap.recycle()
        val imported = runCatching {
            HomeBackground.importWallpaper(context, tmp, keep)
        }.getOrNull()
        tmp.delete()
        return imported
    }
}
