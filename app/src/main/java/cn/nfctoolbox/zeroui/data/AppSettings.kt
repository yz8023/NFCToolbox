package cn.nfctoolbox.zeroui.data

import androidx.compose.runtime.Immutable
import com.zeroui.kit.components.SettingIconStyle
import com.zeroui.kit.navigation.PredictiveBackMode
import com.zeroui.kit.theme.DarkMode
import com.zeroui.kit.theme.CardMaterial
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.MotionMode
import com.zeroui.kit.theme.ThemeSettings
import com.zeroui.kit.theme.TopBarStyle
import com.zeroui.kit.theme.UiStyle
import cn.nfctoolbox.zeroui.settings.AppearanceExtras
import cn.nfctoolbox.zeroui.settings.KeyColorFromBackground
import cn.nfctoolbox.zeroui.settings.ThemeMode
import cn.nfctoolbox.zeroui.settings.WallpaperSource
import kotlinx.serialization.Serializable
import com.zeroui.kit.theme.PaletteStyle

/** Persisted user settings. */
@Immutable
@Serializable
data class AppSettings(
    val welcomeCompleted: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.System,
    val uiStyle: UiStyle = UiStyle.Miuix,
    val monet: Boolean = false,
    val monetKeyColor: Int = 0,
    val monetPaletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    /** GLOBAL dye: the picked colour tints every surface, not just accents. */
    val monetGlobalDye: Boolean = false,
    val pureBlack: Boolean = false,
    val reduceMotion: MotionMode = MotionMode.System,
    val glassMode: GlassMode = GlassMode.Liquid,
    val glassIntensity: Int = 100,
    val glassBlurRadiusDp: Float = 16f,
    val glassRefractionHeightDp: Float = 12f,
    val glassRefractionAmountDp: Float = 16f,
    val glassTintAlpha: Float = 0.72f,
    val glassBorderAlpha: Float = 0.55f,
    val glassVibrancy: Boolean = true,
    val glassChromatic: Boolean = false,
    /** Micro-dye of the theme colour into glass surfaces (0..0.5). */
    val glassPrimaryMix: Float = 0.05f,
    /**
     * Theme link: when true all appearance parameters are shared by the three
     * glass themes; when false each theme keeps its own config (StyleArchive).
     */
    val styleLinked: Boolean = true,
    /** Press feedback strength; scale 1f = off. */
    val pressFeedbackScale: Float = 0.96f,
    /** Shake feedback on rejected interactions. */
    val shakeFeedback: Boolean = true,
    val reboundDamping: Int = 50,
    val predictiveBack: PredictiveBackMode = PredictiveBackMode.Custom,
    val iconStyle: SettingIconStyle = SettingIconStyle.Filled,
    val homeBackground: String = "",
    val homeBackgroundDim: Int = 52,
    val wallpaperSource: WallpaperSource = WallpaperSource.Local,
    val wallpaperUrl: String = "",
    val wallpaperCache: Boolean = true,
    val wallpaperRotate: Boolean = false,
    val wallpaperRotateMinutes: Int = 30,
    val wallpaperUrlIndex: Int = 0,
    val extras: AppearanceExtras = AppearanceExtras(),
    val language: Int = 0,
    val crashLog: Boolean = true,
    val autoCheckUpdate: Boolean = false,
    val lastUpdateCheck: Long = 0L,
    val navOrder: String = "",
    val navHidden: String = "",
    val homeOrder: String = "",
    val homeHidden: String = "",
    /** CSV of SystemInfo section keys shown on the home card; the template's
     *  final project decides which groups exist — nothing is dumped by default. */
    val homeInfoSections: String = "device",
    /** Custom export folder for developer logs; empty uses the default. */
    val logExportDir: String = "",
    /** Export folder for appearance zip archives; a SAF tree uri or a path. */
    val snapshotExportDir: String = "",
    /** One-time v6 chrome migration marker (see [migratedChrome]). */
    val chromeMigrated: Boolean = false,
    /** One-time v9 UI scale migration marker (see [migratedScale]). */
    val scaleMigrated: Boolean = false,
    /** One-time v1.3.2 legibility & comfort migration marker (see [migratedLegibility]). */
    val legibilityMigrated: Boolean = false,
)

/**
 * One-time upgrade pass: installs before v6 kept opaque chrome (white top bar,
 * white dock, solid cards) even with a wallpaper, because liquid glass was not
 * selectable as a style. Flip those defaults once so the wallpaper shows
 * through the whole screen; users can still switch back afterwards.
 */
fun AppSettings.migratedChrome(): AppSettings {
    if (chromeMigrated) return this
    val migratedExtras = extras.copy(
        topBarBlur = true,
        bgCards = if (extras.bgCards == CardMaterial.Solid) CardMaterial.Liquid else extras.bgCards,
    )
    val migratedGlass = if (glassMode == GlassMode.Off) GlassMode.Liquid else glassMode
    return copy(
        extras = migratedExtras,
        glassMode = migratedGlass,
        chromeMigrated = true,
    )
}

/**
 * One-time upgrade pass: the UI scale default used to be 100 and the new default
 * is 95. Existing installs keep their stored value, so migrate a stored 100 down
 * to 95 exactly once; any other stored value is the user's own choice and stays.
 */
fun AppSettings.migratedScale(): AppSettings {
    if (scaleMigrated) return this
    if (extras.uiScale != 100) return copy(scaleMigrated = true)
    return copy(extras = extras.copy(uiScale = 95), scaleMigrated = true)
}

/**
 * One-time v1.3.2 legibility upgrade pass: boosts overly transparent glass defaults
 * and switches oversized Large top bars to Compact while keeping explicit user tweaks intact.
 */
fun AppSettings.migratedLegibility(): AppSettings {
    if (legibilityMigrated) return this
    val upgradedTint = if (glassTintAlpha <= 0.4f) 0.72f else glassTintAlpha
    val upgradedBlur = if (glassBlurRadiusDp <= 8f) 16f else glassBlurRadiusDp
    val upgradedMix = if (glassPrimaryMix == 0.12f) 0.05f else glassPrimaryMix
    val upgradedDim = if (homeBackgroundDim == 40) 52 else homeBackgroundDim
    val upgradedExtras = if (extras.topBar == TopBarStyle.Large) {
        extras.copy(topBar = TopBarStyle.Compact)
    } else {
        extras
    }
    return copy(
        glassBlurRadiusDp = upgradedBlur,
        glassTintAlpha = upgradedTint,
        glassChromatic = false,
        glassPrimaryMix = upgradedMix,
        homeBackgroundDim = upgradedDim,
        extras = upgradedExtras,
        legibilityMigrated = true,
    )
}

/** Returns a copy with default appearance values and every other field unchanged. */
fun AppSettings.withDefaultAppearance(): AppSettings {
    val defaults = AppSettings()
    return copy(
        themeMode = defaults.themeMode,
        uiStyle = defaults.uiStyle,
        monet = defaults.monet,
        monetKeyColor = defaults.monetKeyColor,
        monetPaletteStyle = defaults.monetPaletteStyle,
        pureBlack = defaults.pureBlack,
        reduceMotion = defaults.reduceMotion,
        glassMode = defaults.glassMode,
        glassIntensity = defaults.glassIntensity,
        glassBlurRadiusDp = defaults.glassBlurRadiusDp,
        glassRefractionHeightDp = defaults.glassRefractionHeightDp,
        glassRefractionAmountDp = defaults.glassRefractionAmountDp,
        glassTintAlpha = defaults.glassTintAlpha,
        glassBorderAlpha = defaults.glassBorderAlpha,
        glassVibrancy = defaults.glassVibrancy,
        glassChromatic = defaults.glassChromatic,
        glassPrimaryMix = defaults.glassPrimaryMix,
        pressFeedbackScale = defaults.pressFeedbackScale,
        shakeFeedback = defaults.shakeFeedback,
        reboundDamping = defaults.reboundDamping,
        predictiveBack = defaults.predictiveBack,
        iconStyle = defaults.iconStyle,
        homeBackground = defaults.homeBackground,
        homeBackgroundDim = defaults.homeBackgroundDim,
        wallpaperSource = defaults.wallpaperSource,
        wallpaperUrl = defaults.wallpaperUrl,
        wallpaperCache = defaults.wallpaperCache,
        wallpaperRotate = defaults.wallpaperRotate,
        wallpaperRotateMinutes = defaults.wallpaperRotateMinutes,
        wallpaperUrlIndex = defaults.wallpaperUrlIndex,
        extras = defaults.extras,
    )
}

/** Maps the settings to the theme input. */
fun AppSettings.toThemeSettings(backgroundSeed: Int): ThemeSettings = ThemeSettings(
    style = uiStyle,
    darkMode = when (themeMode) {
        ThemeMode.System -> DarkMode.System
        ThemeMode.Light -> DarkMode.Light
        ThemeMode.Dark -> DarkMode.Dark
    },
    dynamicColor = monet,
    seedColor = if (monetKeyColor == KeyColorFromBackground) backgroundSeed else monetKeyColor,
    palette = monetPaletteStyle,
    pureBlack = pureBlack,
    motion = reduceMotion,
    uiScale = extras.uiScale,
    glassMode = glassMode,
    glassIntensity = glassIntensity,
    glassBlurRadiusDp = glassBlurRadiusDp,
    glassRefractionHeightDp = glassRefractionHeightDp,
    glassRefractionAmountDp = glassRefractionAmountDp,
    glassTintAlpha = glassTintAlpha,
    glassBorderAlpha = glassBorderAlpha,
    glassVibrancy = glassVibrancy,
    glassChromatic = glassChromatic,
    // THE dye slider's data path: without this mapping the theme input kept
    // the default and the slider changed nothing at either end.
    glassPrimaryMix = glassPrimaryMix,
    globalDye = monetGlobalDye,
    reboundDamping = reboundDamping,
    listDensity = extras.listDensity,
    topBar = extras.topBar,
    topBarBlur = extras.topBarBlur,
    smoothCorners = extras.smoothCorners,
    elasticScroll = extras.elasticScroll,
    haptics = extras.haptics,
    dialogPosition = extras.dialogPosition,
    iconStyle = iconStyle,
    predictiveBack = predictiveBack,
)
