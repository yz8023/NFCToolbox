package cn.nfctoolbox.zeroui.settings

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.File
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.Text
import cn.nfctoolbox.R
import cn.nfctoolbox.zeroui.update.openDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val MinWallZoom = 0.6f
private const val MaxWallZoom = 3f
private val WallCanvasHeight = 340.dp
private val WallAvatarSize = 56.dp

private val WallOffsetSaver = listSaver(
    save = { listOf(it.x, it.y) },
    restore = { Offset(it[0], it[1]) },
)

/** One person credited on the About page. */
data class Contributor(val login: String, val roleRes: Int, val url: String)

/**
 * Wall of contributor avatars arranged on a honeycomb lattice, zoomable and
 * pannable — the display style of the SukiSU manager's contributor wall.
 * Avatars load from GitHub and fall back to the login initial; tapping a
 * bubble opens the contributor's profile through [onSelect].
 */
@Composable
fun ContributorWall(
    contributors: List<Contributor>,
    onSelect: (Contributor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val geometry = remember(contributors.size, density) {
        with(density) { wallGeometry(contributors.size, WallAvatarSize.toPx(), 6.dp.toPx()) }
    }
    var viewport by remember { mutableStateOf(Size.Unspecified) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var offset by rememberSaveable(stateSaver = WallOffsetSaver) { mutableStateOf(Offset.Zero) }
    val wallDescription = stringResource(R.string.contributors_title)

    val transformState = rememberTransformableState { centroid, zoomChange, panChange, _ ->
        if (viewport == Size.Unspecified) return@rememberTransformableState
        val nextZoom = (zoom * zoomChange).coerceIn(MinWallZoom, MaxWallZoom)
        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        val anchor = if (centroid == Offset.Unspecified) Offset.Zero else centroid - center
        val next = (offset - anchor) * (nextZoom / zoom) + anchor + panChange
        offset = next.constrainTo(geometry.panLimit(viewport, wallFitScale(viewport, geometry) * nextZoom))
        zoom = nextZoom
    }

    LaunchedEffect(viewport) {
        offset = offset.constrainTo(geometry.panLimit(viewport, wallFitScale(viewport, geometry) * zoom))
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val canvasHeight = maxWidth.coerceAtMost(WallCanvasHeight)
        val viewportSize = with(density) { Size(maxWidth.toPx(), canvasHeight.toPx()) }
        viewport = viewportSize

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(canvasHeight)
                .clip(RoundedCornerShape(24.dp))
                .wallEdgeFade()
                .transformable(state = transformState, canPan = { zoom > 1f })
                .semantics { contentDescription = wallDescription },
            contentAlignment = Alignment.Center,
        ) {
            contributors.forEachIndexed { index, contributor ->
                val pos = geometry.centers.getOrNull(index) ?: Offset.Zero
                val avatar = rememberContributorAvatar(contributor.login)
                Box(
                    modifier = Modifier
                        .size(WallAvatarSize)
                        .graphicsLayer {
                            val scale = wallFitScale(viewportSize, geometry) * zoom
                            scaleX = scale
                            scaleY = scale
                            translationX = pos.x * scale + offset.x
                            translationY = pos.y * scale + offset.y
                        }
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.surface)
                        .border(BorderStroke(1.dp, MiuixTheme.colorScheme.dividerLine), CircleShape)
                        .clickable { onSelect(contributor) }
                        .semantics { contentDescription = contributor.login },
                    contentAlignment = Alignment.Center,
                ) {
                    if (avatar != null) {
                        Image(
                            bitmap = avatar,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(WallAvatarSize),
                        )
                    } else {
                        Text(
                            text = contributor.login.first().uppercase(),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

/** Contributor list page: the wall plus a hint and the profile links. */
@Composable
fun ContributorsPage(pad: PaddingValues) {
    val context = LocalContext.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pad) {
        item { Spacer(Modifier.height(8.dp)) }
        item { SectionTitle(stringResource(R.string.contributors_title)) }
        item {
            ContributorWall(
                contributors = Contributors,
                onSelect = { contributor -> openDownload(context, contributor.url) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        item {
            Text(
                text = stringResource(R.string.contributor_wall_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

private val Contributors = listOf(
    Contributor("Forinxy", R.string.contributor_role_author, "https://github.com/Forinxy"),
    Contributor("Xocio", R.string.contributor_role_original_author, "https://github.com/Xocio"),
)

/**
 * Avatar cache: memory hits are instant, disk entries stay valid for seven
 * days — opening the wall repeatedly no longer refetches from GitHub.
 */
private object AvatarCache {
    private const val TtlMs = 7 * 24 * 60 * 60 * 1000L
    private val memory = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()
    private var dir: File? = null

    fun directory(context: android.content.Context): File =
        dir ?: File(context.cacheDir, "avatars").apply { mkdirs() }.also { dir = it }

    fun get(login: String, context: android.content.Context): ImageBitmap? {
        memory[login]?.let { return it }
        val file = File(directory(context), "$login.png")
        if (!file.isFile || System.currentTimeMillis() - file.lastModified() > TtlMs) return null
        return runCatching {
            BitmapFactory.decodeFile(file.path)?.asImageBitmap()
        }.getOrNull()?.also { memory[login] = it }
    }

    fun put(login: String, bitmap: ImageBitmap, context: android.content.Context) {
        memory[login] = bitmap
        runCatching {
            val src = bitmap.asAndroidBitmap()
            val copy = src.copy(Bitmap.Config.ARGB_8888, false)
            File(directory(context), "$login.png")
                .outputStream().use { copy.compress(Bitmap.CompressFormat.PNG, 92, it) }
            copy.recycle()
        }
    }
}

/** Loads a GitHub avatar for [login]; null keeps the initial-letter fallback. */
@Composable
private fun rememberContributorAvatar(login: String): ImageBitmap? {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(initialValue = AvatarCache.get(login, context), login) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val connection = URL("https://github.com/$login.png").openConnection()
                        as HttpURLConnection
                    connection.connectTimeout = 6000
                    connection.readTimeout = 8000
                    try {
                        BitmapFactory.decodeStream(connection.inputStream)?.asImageBitmap()
                            ?.also { AvatarCache.put(login, it, context) }
                    } finally {
                        connection.disconnect()
                    }
                }.getOrNull()
            }
        }
    }.value
}

private fun Modifier.wallEdgeFade(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val fade = 36.dp.toPx().coerceAtMost(size.minDimension / 4f)
        fun stops(fraction: Float) = arrayOf(
            0f to Color.Transparent,
            fraction * 0.4f to Color.Black.copy(alpha = 0.35f),
            fraction to Color.Black,
            1f - fraction to Color.Black,
            1f - fraction * 0.4f to Color.Black.copy(alpha = 0.35f),
            1f to Color.Transparent,
        )
        val horizontal = Brush.horizontalGradient(*stops(fade / size.width))
        val vertical = Brush.verticalGradient(*stops(fade / size.height))
        onDrawWithContent {
            drawContent()
            drawRect(horizontal, blendMode = BlendMode.DstIn)
            drawRect(vertical, blendMode = BlendMode.DstIn)
        }
    }

private data class WallGeometry(
    val centers: List<Offset>,
    val contentSize: Size,
)

private fun wallFitScale(viewport: Size, geometry: WallGeometry): Float =
    min(viewport.width / geometry.contentSize.width, viewport.height / geometry.contentSize.height)
        .coerceAtMost(1f)

private fun WallGeometry.panLimit(viewport: Size, scale: Float): Offset = Offset(
    max(0f, (contentSize.width * scale - viewport.width) / 2f),
    max(0f, (contentSize.height * scale - viewport.height) / 2f),
)

private fun Offset.constrainTo(limit: Offset): Offset = Offset(
    x.coerceIn(-limit.x, limit.x),
    y.coerceIn(-limit.y, limit.y),
)

/** Honeycomb lattice positions for [count] bubbles, centred on the origin. */
private fun wallGeometry(count: Int, avatarSize: Float, gap: Float): WallGeometry {
    if (count <= 0) return WallGeometry(emptyList(), Size(avatarSize, avatarSize))
    var radius = 0
    while (1 + 3 * radius * (radius + 1) < count) radius++
    val spacing = avatarSize + gap
    val pairs = buildList {
        for (r in -radius..radius) {
            for (q in -radius..radius) {
                if (abs(q + r) <= radius && (r > 0 || r == 0 && q > 0)) {
                    val point = Offset((q + r / 2f) * spacing, r * spacing * sqrt(3f) / 2f)
                    add((q * q + q * r + r * r) to point)
                }
            }
        }
    }.sortedWith(compareBy<Pair<Int, Offset>> { it.first }.thenBy { atan2(it.second.y, it.second.x) })
    // Pick outer positions in opposite pairs so a partial ring does not skew
    // the whole wall to one side.
    val centers = (listOf(Offset.Zero) + pairs.flatMap { listOf(it.second, -it.second) }).take(count)
    val minX = centers.minOf { it.x }
    val maxX = centers.maxOf { it.x }
    val minY = centers.minOf { it.y }
    val maxY = centers.maxOf { it.y }
    val center = Offset((minX + maxX) / 2f, (minY + maxY) / 2f)
    return WallGeometry(
        centers = centers.map { it - center },
        contentSize = Size(maxX - minX + avatarSize, maxY - minY + avatarSize),
    )
}
