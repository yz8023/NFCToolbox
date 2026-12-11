package cn.nfctoolbox.zeroui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.zeroui.kit.components.SettingIconStyle
import com.zeroui.kit.navigation.PredictiveBackMode
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.MotionMode
import com.zeroui.kit.theme.UiStyle
import cn.nfctoolbox.zeroui.data.AppSettings
import cn.nfctoolbox.zeroui.data.StyleArchive
import cn.nfctoolbox.zeroui.data.styleSlot
import cn.nfctoolbox.zeroui.data.AppearanceCode
import com.zeroui.kit.theme.PaletteStyle

/** Read and write access to [AppSettings] for the settings pages. */
@Stable
class AppController(
    private val settingsState: State<AppSettings>,
    private val backgroundSeedState: IntState,
    private val update: ((AppSettings) -> AppSettings) -> Unit,
    private val reset: () -> Unit,
    private val context: android.content.Context? = null,
) {
    val settings: AppSettings get() = settingsState.value
    val backgroundSeed: Int get() = backgroundSeedState.intValue

    val themeMode: ThemeMode get() = settings.themeMode
    val glassMode: GlassMode get() = settings.glassMode
    val glassIntensity: Int get() = settings.glassIntensity
    val glassBlurRadiusDp: Float get() = settings.glassBlurRadiusDp
    val glassRefractionHeightDp: Float get() = settings.glassRefractionHeightDp
    val glassRefractionAmountDp: Float get() = settings.glassRefractionAmountDp
    val glassTintAlpha: Float get() = settings.glassTintAlpha
    val glassBorderAlpha: Float get() = settings.glassBorderAlpha
    val glassVibrancy: Boolean get() = settings.glassVibrancy
    val glassChromatic: Boolean get() = settings.glassChromatic
    val glassPrimaryMix: Float get() = settings.glassPrimaryMix
    val pressFeedbackScale: Float get() = settings.pressFeedbackScale
    val shakeFeedback: Boolean get() = settings.shakeFeedback
    val reboundDamping: Int get() = settings.reboundDamping
    val wallpaperSource: WallpaperSource get() = settings.wallpaperSource
    val wallpaperUrl: String get() = settings.wallpaperUrl
    val wallpaperCache: Boolean get() = settings.wallpaperCache
    val wallpaperRotate: Boolean get() = settings.wallpaperRotate
    val wallpaperRotateMinutes: Int get() = settings.wallpaperRotateMinutes
    val wallpaperUrlIndex: Int get() = settings.wallpaperUrlIndex
    val predictiveBackMode: PredictiveBackMode get() = settings.predictiveBack
    val iconStyle: SettingIconStyle get() = settings.iconStyle
    val monet: Boolean get() = settings.monet
    val monetKeyColor: Int get() = settings.monetKeyColor
    val monetPaletteStyle: PaletteStyle get() = settings.monetPaletteStyle
    val uiStyle: UiStyle get() = settings.uiStyle
    val homeBackground: String get() = settings.homeBackground
    val homeBackgroundDim: Int get() = settings.homeBackgroundDim
    val pureBlack: Boolean get() = settings.pureBlack
    val reduceMotionMode: MotionMode get() = settings.reduceMotion
    val extras: AppearanceExtras get() = settings.extras
    val styleLinked: Boolean get() = settings.styleLinked

    /**
     * Style-scoped write for appearance parameters. With the styles linked,
     * the edit applies to the live settings directly (all styles share it).
     * Unlinked, the edit is routed into the CURRENT STYLE's own config:
     * archived and applied, leaving the other styles untouched.
     */
    private fun edit(transform: (AppSettings) -> AppSettings) {
        val ctx = context
        if (settings.styleLinked || ctx == null) {
            update(transform)
            return
        }
        val slot = settings.styleSlot()
        val next = transform(settings)
        StyleArchive.store(ctx, slot, next)
        update { next.copy(welcomeCompleted = it.welcomeCompleted) }
    }

    /** Links or unlinks the three themes; unlinking seeds the current archive. */
    fun setStyleLinked(value: Boolean) {
        val ctx = context
        if (!value && ctx != null) StyleArchive.store(ctx, settings.styleSlot(), settings)
        update { it.copy(styleLinked = value) }
    }

    fun setThemeMode(value: ThemeMode) = edit { it.copy(themeMode = value) }
    /**
     * Atomically switches the interface style. [target] is the incoming
     * style's chrome baseline (style, glass mode and chrome extras built from
     * the current settings). Linked, one config governs everything and the
     * switch just installs the baseline. Unlinked, the outgoing style's FULL
     * config is archived first ("recorded, so the next visit restores it"),
     * then the incoming style resumes ITS archived config — or the baseline
     * when it was never customized. One call, one archive write: the three
     * styles never bleed into each other.
     */
    fun switchStyle(target: AppSettings) {
        val ctx = context
        val keepWelcome = settings.welcomeCompleted
        val linked = settings.styleLinked
        if (ctx == null || linked) {
            update { target.copy(welcomeCompleted = keepWelcome, styleLinked = linked) }
            return
        }
        val from = settings.styleSlot()
        val to = target.styleSlot()
        if (to == from) {
            update { target.copy(welcomeCompleted = keepWelcome, styleLinked = linked) }
            return
        }
        StyleArchive.store(ctx, from, settings)
        val next = (StyleArchive.read(ctx, to) ?: target)
            .copy(welcomeCompleted = keepWelcome, styleLinked = linked)
        StyleArchive.store(ctx, to, next)
        update { next }
    }
    fun setGlassIntensity(value: Int) = edit { it.copy(glassIntensity = value) }
    fun setGlassBlurRadiusDp(value: Float) = edit { it.copy(glassBlurRadiusDp = value) }
    fun setGlassRefractionHeightDp(value: Float) = edit { it.copy(glassRefractionHeightDp = value) }
    fun setGlassRefractionAmountDp(value: Float) = edit { it.copy(glassRefractionAmountDp = value) }
    fun setGlassTintAlpha(value: Float) = edit { it.copy(glassTintAlpha = value) }
    fun setGlassBorderAlpha(value: Float) = edit { it.copy(glassBorderAlpha = value) }
    fun setGlassVibrancy(value: Boolean) = edit { it.copy(glassVibrancy = value) }
    fun setGlassChromatic(value: Boolean) = edit { it.copy(glassChromatic = value) }
    fun setGlassPrimaryMix(value: Float) = edit { it.copy(glassPrimaryMix = value.coerceIn(0f, 0.5f)) }
    fun setPressFeedbackScale(value: Float) = edit { it.copy(pressFeedbackScale = value.coerceIn(1f, 0.92f)) }
    fun setShakeFeedback(value: Boolean) = edit { it.copy(shakeFeedback = value) }
    fun setReboundDamping(value: Int) = edit { it.copy(reboundDamping = value) }
    fun setWallpaperSource(value: WallpaperSource) = edit { it.copy(wallpaperSource = value) }
    fun setWallpaperUrl(value: String) = edit { it.copy(wallpaperUrl = value) }
    fun setWallpaperCache(value: Boolean) = edit { it.copy(wallpaperCache = value) }
    fun setWallpaperRotate(value: Boolean) = edit { it.copy(wallpaperRotate = value) }
    fun setWallpaperRotateMinutes(value: Int) = edit { it.copy(wallpaperRotateMinutes = value) }
    fun setWallpaperUrlIndex(value: Int) = edit { it.copy(wallpaperUrlIndex = value) }
    fun setPredictiveBackMode(value: PredictiveBackMode) = edit { it.copy(predictiveBack = value) }
    fun setIconStyle(value: SettingIconStyle) = edit { it.copy(iconStyle = value) }
    fun setMonet(value: Boolean) = edit { it.copy(monet = value) }
    /** A plain colour pick (preset/background/custom) is NOT a global dye. */
    fun setMonetKeyColor(value: Int) = edit { it.copy(monetKeyColor = value, monetGlobalDye = false) }

    /** The GLOBAL dye pick: this colour seeds every surface in the scheme. */
    fun setGlobalDyeColor(value: Int) = edit { it.copy(monetKeyColor = value, monetGlobalDye = true) }
    fun setMonetPaletteStyle(value: PaletteStyle) = edit { it.copy(monetPaletteStyle = value) }
    fun setUiStyle(value: UiStyle) = update { it.copy(uiStyle = value) }
    fun setHomeBackground(value: String) = edit { it.copy(homeBackground = value) }
    fun setHomeBackgroundDim(value: Int) = edit { it.copy(homeBackgroundDim = value) }
    fun setPureBlack(value: Boolean) = edit { it.copy(pureBlack = value) }
    fun setReduceMotionMode(value: MotionMode) = edit { it.copy(reduceMotion = value) }
    fun setExtras(value: AppearanceExtras) = edit { it.copy(extras = value) }

    /** Restores a saved appearance wholesale; onboarding state stays. */
    fun restoreSnapshot(value: AppSettings) =
        update { current -> value.copy(welcomeCompleted = current.welcomeCompleted) }

    /** Resets the appearance and drops every per-style archive with it. */
    fun resetAppearance() {
        context?.let(StyleArchive::clear)
        reset()
    }
    fun updateDockTuning(transform: (DockGlassTuning) -> DockGlassTuning) =
        edit { it.copy(extras = it.extras.copy(dockTuning = transform(it.extras.dockTuning))) }
    fun setLanguage(value: Int) = update { it.copy(language = value) }
    fun setCrashLog(value: Boolean) = update { it.copy(crashLog = value) }
    fun setAutoCheckUpdate(value: Boolean) = update { it.copy(autoCheckUpdate = value) }
    fun setLastUpdateCheck(value: Long) = update { it.copy(lastUpdateCheck = value) }
    fun setNavLayout(order: String, hidden: String) = update { it.copy(navOrder = order, navHidden = hidden) }
    fun setHomeLayout(order: String, hidden: String) = update { it.copy(homeOrder = order, homeHidden = hidden) }
    fun setHomeInfoSections(value: String) = update { it.copy(homeInfoSections = value) }
    fun setLogExportDir(value: String) = update { it.copy(logExportDir = value) }
    fun setSnapshotExportDir(value: String) = update { it.copy(snapshotExportDir = value) }
    fun replayWelcome() = update { it.copy(welcomeCompleted = false) }

    /** Applies the appearance code in [text]; returns false when there is none. */
    fun importAppearance(text: String): Boolean {
        val next = AppearanceCode.apply(settings, text) ?: return false
        update { next }
        return true
    }
}

/** Reads one value from the settings; the caller recomposes when that value changes. */
@Composable
fun <T> AppController.observe(selector: (AppSettings) -> T): T =
    remember(this) { derivedStateOf { selector(settings) } }.value

/** Settings access for the current composition. */
val LocalAppController = staticCompositionLocalOf<AppController> {
    error("AppController is not provided")
}
