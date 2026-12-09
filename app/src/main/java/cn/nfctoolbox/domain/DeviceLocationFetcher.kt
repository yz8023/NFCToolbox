package cn.nfctoolbox.domain

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToLong

@Serializable
data class DeviceLocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val providerName: String = "network",
    val resolvedPlaceLabel: String = "",
    val fetchedAtMs: Long = System.currentTimeMillis()
) {
    val formattedLat: String get() = roundCoord6(latitude)
    val formattedLon: String get() = roundCoord6(longitude)

    companion object {
        fun roundCoord6(v: Double): String {
            val rounded = (v * 1_000_000.0).roundToLong() / 1_000_000.0
            return "%.6f".format(Locale.US, rounded)
        }
    }
}

/**
 * 纯原生 Android 系统定位采集器（零第三方 SDK 依赖）：
 * - 优先选取 3 分钟内高精度缓存定位，若缓存过期或为空则并发向 `FUSED_PROVIDER`（Android 12+）/ `GPS_PROVIDER` / `NETWORK_PROVIDER` 发起实时单次定位；
 * - 获取坐标后自动尝试系统离线/在线 `Geocoder` 反查街道/地标名称回填标签备注（失败或无网时静默回退“当前位置”）。
 */
object DeviceLocationFetcher {

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(
        context: Context,
        timeoutMs: Long = 8_000L
    ): Result<DeviceLocationSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasLocationPermission(context)) {
                "请先授予应用定位权限（精确或大致位置）后再获取当前坐标"
            }
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: error("无法访问系统定位服务 LocationManager")

            val candidates = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                add(LocationManager.GPS_PROVIDER)
                add(LocationManager.NETWORK_PROVIDER)
                add(LocationManager.PASSIVE_PROVIDER)
            }.distinct()

            val enabledProviders = candidates.filter { p ->
                runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)
            }

            val now = System.currentTimeMillis()
            val bestRecentCached = candidates
                .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .filter { loc -> (now - loc.time) <= 180_000L }
                .minByOrNull { loc -> if (loc.hasAccuracy()) loc.accuracy else 500f }

            val chosenLocation: Location = bestRecentCached
                ?: requestFreshLocationFromProviders(context, lm, enabledProviders, timeoutMs)
                ?: candidates
                    .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                    .maxByOrNull { it.time }
                ?: error(
                    if (enabledProviders.isEmpty()) "手机系统定位开关未开启，请先在下拉控制中心开启 GPS/位置信息"
                    else "暂时未能获取到定位信号，请移步窗边/室外或确认系统位置服务已开启"
                )

            val label = reverseGeocodeShortName(context, chosenLocation.latitude, chosenLocation.longitude)
            DeviceLocationSnapshot(
                latitude = chosenLocation.latitude,
                longitude = chosenLocation.longitude,
                accuracyMeters = if (chosenLocation.hasAccuracy()) chosenLocation.accuracy else null,
                providerName = chosenLocation.provider ?: "system",
                resolvedPlaceLabel = label
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocationFromProviders(
        context: Context,
        lm: LocationManager,
        providers: List<String>,
        timeoutMs: Long
    ): Location? {
        val activeProviders = providers.filter { it != LocationManager.PASSIVE_PROVIDER }
        if (activeProviders.isEmpty()) return null

        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                var completed = false

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val cancelSignals = mutableListOf<CancellationSignal>()
                    val executor = ContextCompat.getMainExecutor(context)
                    for (provider in activeProviders) {
                        val sig = CancellationSignal()
                        cancelSignals += sig
                        runCatching {
                            lm.getCurrentLocation(provider, sig, executor) { loc ->
                                if (loc != null && !completed && cont.isActive) {
                                    completed = true
                                    cancelSignals.forEach { runCatching { it.cancel() } }
                                    cont.resume(loc)
                                }
                            }
                        }
                    }
                    cont.invokeOnCancellation {
                        cancelSignals.forEach { runCatching { it.cancel() } }
                    }
                } else {
                    val listeners = mutableListOf<LocationListener>()
                    for (provider in activeProviders) {
                        val listener = object : LocationListener {
                            override fun onLocationChanged(location: Location) {
                                if (!completed && cont.isActive) {
                                    completed = true
                                    listeners.forEach { l -> runCatching { lm.removeUpdates(l) } }
                                    cont.resume(location)
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                            override fun onProviderEnabled(provider: String) = Unit
                            override fun onProviderDisabled(provider: String) = Unit
                        }
                        listeners += listener
                        runCatching {
                            @Suppress("DEPRECATION")
                            lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                        }
                    }
                    cont.invokeOnCancellation {
                        listeners.forEach { l -> runCatching { lm.removeUpdates(l) } }
                    }
                }
            }
        }
    }

    private fun reverseGeocodeShortName(context: Context, lat: Double, lon: Double): String {
        if (!Geocoder.isPresent()) return ""
        return runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            @Suppress("DEPRECATION")
            val addr = geocoder.getFromLocation(lat, lon, 1)?.firstOrNull() ?: return@runCatching ""
            buildList {
                addr.featureName?.takeIf { it.isNotBlank() && it.length <= 24 }?.let { add(it) }
                addr.thoroughfare?.takeIf { it.isNotBlank() && it !in this }?.let { add(it) }
                addr.subLocality?.takeIf { it.isNotBlank() && it !in this }?.let { add(it) }
                addr.locality?.takeIf { it.isNotBlank() && isEmpty() }?.let { add(it) }
            }.take(2).joinToString("·")
        }.getOrDefault("")
    }
}
