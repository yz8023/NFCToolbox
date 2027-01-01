package cn.nfctoolbox.zeroui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import cn.nfctoolbox.zeroui.data.HomeBackground
import cn.nfctoolbox.zeroui.settings.LocalAppController
import cn.nfctoolbox.zeroui.settings.observe
import cn.nfctoolbox.zeroui.settings.LocalAppearanceExtras
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import cn.nfctoolbox.zeroui.data.NetworkWallpaper
import cn.nfctoolbox.zeroui.data.SystemWallpaper
import cn.nfctoolbox.zeroui.settings.WallpaperSource
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Process-wide wallpaper cache. A single-slot cache made every call site
 * (shell, theme preview, glass preview, home fallback) refetch in turns —
 * with a live network source that meant one download per interface. A small
 * LRU keyed by the load key gives everyone the SAME bitmap.
 */
private object HomeBackgroundCache {
    private const val MAX = 6
    private val lru = LinkedHashMap<String, ImageBitmap>(MAX, 0.75f, true)

    fun peek(key: String): ImageBitmap? = synchronized(lru) { lru[key] }

    fun put(key: String, bitmap: ImageBitmap) {
        synchronized(lru) {
            lru[key] = bitmap
            while (lru.size > MAX) {
                val eldest = lru.keys.first()
                lru.remove(eldest)
            }
        }
    }
}

@Composable
fun rememberHomeBackground(): ImageBitmap? {
    val context = LocalContext.current
    val controller = LocalAppController.current
    val name = controller.observe { it.homeBackground }
    val source = controller.observe { it.wallpaperSource }
    val url = controller.observe { it.wallpaperUrl }
    val cacheToDisk = controller.observe { it.wallpaperCache }
    val rotate = controller.observe { it.wallpaperRotate }
    val rotateMinutes = controller.observe { it.wallpaperRotateMinutes }
    val urlIndex = controller.observe { it.wallpaperUrlIndex }
    val blur = LocalAppearanceExtras.current.bgBlur

    val urls = remember(url) { NetworkWallpaper.urls(url) }
    val liveIndex = if (urls.isEmpty()) 0 else urlIndex.coerceIn(0, urls.size - 1)

    // Timer rotation: network live mode advances the URL index; cached/local
    // modes pull the next file from disk into the current background slot.
    LaunchedEffect(rotate, rotateMinutes, source, urls.size) {
        if (!rotate) return@LaunchedEffect
        while (true) {
            delay(rotateMinutes.coerceAtLeast(1).minutes)
            when (source) {
                WallpaperSource.Network -> {
                    if (cacheToDisk && urls.isNotEmpty()) {
                        val next = urls[(liveIndex + 1) % urls.size]
                        val imported = withContext(Dispatchers.IO) {
                            NetworkWallpaper.import(context, next, keep = name)
                        }
                        if (imported != null) controller.setHomeBackground(imported)
                    } else if (urls.isNotEmpty()) {
                        val next = urls[(liveIndex + 1) % urls.size]
                        // Every refresh lands in history so a favourite can be
                        // found and kept later, same as a manual apply.
                        withContext(Dispatchers.IO) {
                            NetworkWallpaper.import(context, next, keep = name)
                        }
                        controller.setWallpaperUrlIndex((liveIndex + 1) % urls.size)
                    }
                }
                WallpaperSource.Local -> {
                    val history = withContext(Dispatchers.IO) { HomeBackground.history(context) }
                    if (history.isNotEmpty()) {
                        val currentPos = history.indexOfFirst { it.name == name }
                        val next = history[(currentPos + 1).coerceIn(0, history.size - 1)]
                        controller.setHomeBackground(next.name)
                    }
                }
                WallpaperSource.System -> Unit
            }
        }
    }

    val key = when (source) {
        WallpaperSource.System -> "system#$blur"
        WallpaperSource.Network ->
            if (cacheToDisk) "net-cache#$name#$blur" else "net-live#$liveIndex#$blur"
        WallpaperSource.Local -> "local:$name#$blur"
    }
    val bitmap by produceState(HomeBackgroundCache.peek(key), key) {
        value = HomeBackgroundCache.peek(key) ?: withContext(Dispatchers.IO) {
            when (source) {
                WallpaperSource.System -> SystemWallpaper.load(context)
                    ?.let { SystemWallpaper.toBitmap(it) }
                WallpaperSource.Network -> if (cacheToDisk) {
                    if (name.isEmpty()) null
                    else HomeBackground.file(context, name)?.let { HomeBackground.decode(it, 2048) }
                } else {
                    urls.getOrNull(liveIndex)?.let { NetworkWallpaper.fetchBitmap(it) }
                }
                WallpaperSource.Local ->
                    if (name.isEmpty()) null
                    else HomeBackground.file(context, name)?.let { HomeBackground.decode(it, 2048) }
            }?.let { src ->
                if (blur > 0) {
                    // Never recycle the decoded source: even though it looks
                    // freshly made here, recycling anything in the wallpaper
                    // pipeline risks a draw racing the recycle on a device
                    // (fatal "recycled bitmap"). GC reclaims it safely.
                    HomeBackground.blurred(src, blur)
                } else {
                    src
                }
            }
                ?.asImageBitmap()
                ?.takeIf { bitmap ->
                    // A recycled bitmap must never reach the cache or the UI.
                    runCatching { !bitmap.asAndroidBitmap().isRecycled }.getOrDefault(false)
                }
        }?.also {
            HomeBackgroundCache.put(key, it)
        }
    }
    return bitmap
}

@Composable
internal fun HomeBackgroundImage(
    bitmap: ImageBitmap?,
    dimPercent: Int,
    modifier: Modifier = Modifier,
    veil: Color = MiuixTheme.colorScheme.surface,
) {
    Crossfade(targetState = bitmap, modifier = modifier, animationSpec = tween(300), label = "homeBg") { image ->
        if (image != null) {
            Box(Modifier.fillMaxSize()) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                if (dimPercent > 0) {
                    Box(Modifier.fillMaxSize().background(veil.copy(alpha = dimPercent / 100f)))
                }
            }
        }
    }
}

/** Page background assembled from the current settings; null when there is none. */
@Composable
fun rememberPageBackground(): com.zeroui.kit.glass.PageBackground? {
    val bitmap = rememberHomeBackground() ?: return null
    val dim = LocalAppController.current.observe { it.homeBackgroundDim }
    val cards = LocalAppearanceExtras.current.bgCards
    return androidx.compose.runtime.remember(bitmap, dim, cards) {
        com.zeroui.kit.glass.PageBackground(bitmap, dim, cards)
    }
}
