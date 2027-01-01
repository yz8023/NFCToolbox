package cn.nfctoolbox.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import cn.nfctoolbox.root.SavedWifiCredential
import com.zeroui.kit.components.SettingIconStyle
import com.zeroui.kit.theme.DarkMode
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ListDensity
import com.zeroui.kit.theme.MotionMode
import com.zeroui.kit.theme.PaletteStyle
import com.zeroui.kit.theme.ThemeSettings
import com.zeroui.kit.theme.TopBarStyle
import com.zeroui.kit.theme.UiStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "nfctoolbox_settings")

enum class ThemeMode { FOLLOW_SYSTEM, LIGHT, DARK }
enum class AppLanguage(val tag: String) { FOLLOW_SYSTEM(""), ZH_CN("zh-CN"), EN_US("en") }
enum class BottomNavLayout { DOCKED, FLOATING, LIQUID_GLASS }

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    val language: AppLanguage = AppLanguage.ZH_CN,
    val vibrateOnTagDetected: Boolean = true,
    val autoVerifyWrite: Boolean = true,
    val rootEnhancedEnabled: Boolean = true,
    val unrestrictedExpertMode: Boolean = false,
    // NEW-UI (ZeroTheme) 外观与视觉配置
    val uiStyle: UiStyle = UiStyle.Miuix,
    val glassMode: GlassMode = GlassMode.Liquid,
    val glassIntensity: Int = 100,
    val glassBlurRadiusDp: Float = 10f,
    val glassRefractionAmountDp: Float = 24f,
    val glassPrimaryMix: Float = 0.12f,
    val dynamicMonet: Boolean = false,
    val seedColor: Int = 0xFF0068FF.toInt(),
    val paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    val globalDye: Boolean = false,
    val pureBlack: Boolean = false,
    val uiScale: Int = 96,
    val listDensity: ListDensity = ListDensity.Standard,
    val topBarStyle: TopBarStyle = TopBarStyle.Compact,
    val topBarBlur: Boolean = true,
    val smoothCorners: Boolean = true,
    val motionMode: MotionMode = MotionMode.System,
    val iconStyle: SettingIconStyle = SettingIconStyle.Filled,
    val bottomNavLayout: BottomNavLayout = BottomNavLayout.LIQUID_GLASS,
    val customWifiCredentialsJson: String = "[]"
) {
    fun toZeroThemeSettings(): ThemeSettings = ThemeSettings(
        style = uiStyle,
        darkMode = when (themeMode) {
            ThemeMode.FOLLOW_SYSTEM -> DarkMode.System
            ThemeMode.LIGHT -> DarkMode.Light
            ThemeMode.DARK -> DarkMode.Dark
        },
        dynamicColor = dynamicMonet,
        seedColor = if (dynamicMonet) 0 else seedColor,
        palette = paletteStyle,
        pureBlack = pureBlack,
        motion = motionMode,
        uiScale = uiScale.coerceIn(85, 115),
        glassMode = glassMode,
        glassIntensity = glassIntensity.coerceIn(0, 100),
        glassBlurRadiusDp = glassBlurRadiusDp,
        glassRefractionAmountDp = glassRefractionAmountDp,
        glassPrimaryMix = glassPrimaryMix.coerceIn(0f, 0.45f),
        globalDye = globalDye,
        listDensity = listDensity,
        topBar = topBarStyle,
        topBarBlur = topBarBlur,
        smoothCorners = smoothCorners,
        haptics = vibrateOnTagDetected,
        iconStyle = iconStyle
    )
}

/** 本地隐私存储 + 多语言切换 + NEW-UI (Miuix / Material 3 / Liquid Glass) 全量主题持久化 */
class AppPreferences(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private val KEY_THEME = stringPreferencesKey("theme_mode")
    private val KEY_LANG = stringPreferencesKey("app_language")
    private val KEY_VIBRATE = booleanPreferencesKey("vibrate_on_tag")
    private val KEY_VERIFY = booleanPreferencesKey("auto_verify_write")
    private val KEY_ROOT_ENHANCED = booleanPreferencesKey("root_enhanced_enabled")
    private val KEY_UNRESTRICTED = booleanPreferencesKey("unrestricted_expert_mode")

    private val KEY_UI_STYLE = stringPreferencesKey("zero_ui_style")
    private val KEY_GLASS_MODE = stringPreferencesKey("zero_glass_mode")
    private val KEY_GLASS_INTENSITY = intPreferencesKey("zero_glass_intensity")
    private val KEY_GLASS_BLUR = floatPreferencesKey("zero_glass_blur")
    private val KEY_GLASS_MIX = floatPreferencesKey("zero_glass_mix")
    private val KEY_DYNAMIC_MONET = booleanPreferencesKey("zero_dynamic_monet")
    private val KEY_SEED_COLOR = intPreferencesKey("zero_seed_color")
    private val KEY_PALETTE = stringPreferencesKey("zero_palette_style")
    private val KEY_GLOBAL_DYE = booleanPreferencesKey("zero_global_dye")
    private val KEY_PURE_BLACK = booleanPreferencesKey("zero_pure_black")
    private val KEY_UI_SCALE = intPreferencesKey("zero_ui_scale")
    private val KEY_DENSITY = stringPreferencesKey("zero_list_density")
    private val KEY_TOP_BAR = stringPreferencesKey("zero_top_bar")
    private val KEY_TOP_BAR_BLUR = booleanPreferencesKey("zero_top_bar_blur")
    private val KEY_SMOOTH_CORNERS = booleanPreferencesKey("zero_smooth_corners")
    private val KEY_NAV_LAYOUT = stringPreferencesKey("zero_nav_layout")
    private val KEY_CUSTOM_WIFI = stringPreferencesKey("user_saved_wifi_list")

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[KEY_THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.FOLLOW_SYSTEM,
            language = prefs[KEY_LANG]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() } ?: AppLanguage.ZH_CN,
            vibrateOnTagDetected = prefs[KEY_VIBRATE] ?: true,
            autoVerifyWrite = prefs[KEY_VERIFY] ?: true,
            rootEnhancedEnabled = prefs[KEY_ROOT_ENHANCED] ?: true,
            unrestrictedExpertMode = prefs[KEY_UNRESTRICTED] ?: false,
            uiStyle = prefs[KEY_UI_STYLE]?.let { runCatching { UiStyle.valueOf(it) }.getOrNull() } ?: UiStyle.Miuix,
            glassMode = prefs[KEY_GLASS_MODE]?.let { runCatching { GlassMode.valueOf(it) }.getOrNull() } ?: GlassMode.Liquid,
            glassIntensity = prefs[KEY_GLASS_INTENSITY] ?: 100,
            glassBlurRadiusDp = prefs[KEY_GLASS_BLUR] ?: 10f,
            glassPrimaryMix = prefs[KEY_GLASS_MIX] ?: 0.12f,
            dynamicMonet = prefs[KEY_DYNAMIC_MONET] ?: false,
            seedColor = prefs[KEY_SEED_COLOR] ?: 0xFF0068FF.toInt(),
            paletteStyle = prefs[KEY_PALETTE]?.let { runCatching { PaletteStyle.valueOf(it) }.getOrNull() } ?: PaletteStyle.TonalSpot,
            globalDye = prefs[KEY_GLOBAL_DYE] ?: false,
            pureBlack = prefs[KEY_PURE_BLACK] ?: false,
            uiScale = prefs[KEY_UI_SCALE] ?: 96,
            listDensity = prefs[KEY_DENSITY]?.let { runCatching { ListDensity.valueOf(it) }.getOrNull() } ?: ListDensity.Standard,
            topBarStyle = prefs[KEY_TOP_BAR]?.let { runCatching { TopBarStyle.valueOf(it) }.getOrNull() } ?: TopBarStyle.Compact,
            topBarBlur = prefs[KEY_TOP_BAR_BLUR] ?: true,
            smoothCorners = prefs[KEY_SMOOTH_CORNERS] ?: true,
            bottomNavLayout = prefs[KEY_NAV_LAYOUT]?.let { runCatching { BottomNavLayout.valueOf(it) }.getOrNull() } ?: BottomNavLayout.LIQUID_GLASS,
            customWifiCredentialsJson = prefs[KEY_CUSTOM_WIFI] ?: "[]"
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[KEY_THEME] = mode.name }
        val nightMode = when (mode) {
            ThemeMode.FOLLOW_SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
        }
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }

    suspend fun setLanguage(lang: AppLanguage) {
        context.dataStore.edit { it[KEY_LANG] = lang.name }
        val locales = if (lang.tag.isEmpty()) LocaleListCompat.getEmptyLocaleList()
        else LocaleListCompat.forLanguageTags(lang.tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    suspend fun setVibrateOnTagDetected(enabled: Boolean) {
        context.dataStore.edit { it[KEY_VIBRATE] = enabled }
    }

    suspend fun setAutoVerifyWrite(enabled: Boolean) {
        context.dataStore.edit { it[KEY_VERIFY] = enabled }
    }

    suspend fun setRootEnhancedEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_ROOT_ENHANCED] = enabled }
    }

    suspend fun setUnrestrictedExpertMode(enabled: Boolean) {
        context.dataStore.edit { it[KEY_UNRESTRICTED] = enabled }
    }

    suspend fun setUiStyle(style: UiStyle) {
        context.dataStore.edit { it[KEY_UI_STYLE] = style.name }
    }

    suspend fun setGlassMode(mode: GlassMode) {
        context.dataStore.edit { it[KEY_GLASS_MODE] = mode.name }
    }

    suspend fun setGlassIntensity(percent: Int) {
        context.dataStore.edit { it[KEY_GLASS_INTENSITY] = percent.coerceIn(0, 100) }
    }

    suspend fun setGlassPrimaryMix(mix: Float) {
        context.dataStore.edit { it[KEY_GLASS_MIX] = mix.coerceIn(0f, 0.45f) }
    }

    suspend fun setDynamicMonet(enabled: Boolean) {
        context.dataStore.edit { it[KEY_DYNAMIC_MONET] = enabled }
    }

    suspend fun setSeedColor(argb: Int) {
        context.dataStore.edit { it[KEY_SEED_COLOR] = argb }
    }

    suspend fun setPaletteStyle(style: PaletteStyle) {
        context.dataStore.edit { it[KEY_PALETTE] = style.name }
    }

    suspend fun setGlobalDye(enabled: Boolean) {
        context.dataStore.edit { it[KEY_GLOBAL_DYE] = enabled }
    }

    suspend fun setPureBlack(enabled: Boolean) {
        context.dataStore.edit { it[KEY_PURE_BLACK] = enabled }
    }

    suspend fun setUiScale(scalePercent: Int) {
        context.dataStore.edit { it[KEY_UI_SCALE] = scalePercent.coerceIn(85, 115) }
    }

    suspend fun setListDensity(density: ListDensity) {
        context.dataStore.edit { it[KEY_DENSITY] = density.name }
    }

    suspend fun setTopBarStyle(style: TopBarStyle) {
        context.dataStore.edit { it[KEY_TOP_BAR] = style.name }
    }

    suspend fun setTopBarBlur(enabled: Boolean) {
        context.dataStore.edit { it[KEY_TOP_BAR_BLUR] = enabled }
    }

    suspend fun setSmoothCorners(enabled: Boolean) {
        context.dataStore.edit { it[KEY_SMOOTH_CORNERS] = enabled }
    }

    suspend fun setBottomNavLayout(layout: BottomNavLayout) {
        context.dataStore.edit { it[KEY_NAV_LAYOUT] = layout.name }
    }

    suspend fun resetAppearanceDefaults() {
        context.dataStore.edit {
            it[KEY_THEME] = ThemeMode.FOLLOW_SYSTEM.name
            it[KEY_UI_STYLE] = UiStyle.Miuix.name
            it[KEY_GLASS_MODE] = GlassMode.Liquid.name
            it[KEY_GLASS_INTENSITY] = 100
            it[KEY_GLASS_MIX] = 0.12f
            it[KEY_DYNAMIC_MONET] = false
            it[KEY_SEED_COLOR] = 0xFF0068FF.toInt()
            it[KEY_PURE_BLACK] = false
            it[KEY_UI_SCALE] = 96
            it[KEY_NAV_LAYOUT] = BottomNavLayout.LIQUID_GLASS.name
        }
    }

    suspend fun upsertUserWifiCredential(cred: SavedWifiCredential) {
        context.dataStore.edit { prefs ->
            val current = runCatching {
                json.decodeFromString<List<SavedWifiCredential>>(prefs[KEY_CUSTOM_WIFI] ?: "[]")
            }.getOrDefault(emptyList()).toMutableList()
            current.removeAll { it.ssid == cred.ssid }
            current.add(0, cred)
            prefs[KEY_CUSTOM_WIFI] = json.encodeToString(current)
        }
    }

    suspend fun deleteUserWifiCredential(ssid: String) {
        context.dataStore.edit { prefs ->
            val current = runCatching {
                json.decodeFromString<List<SavedWifiCredential>>(prefs[KEY_CUSTOM_WIFI] ?: "[]")
            }.getOrDefault(emptyList()).filterNot { it.ssid == ssid }
            prefs[KEY_CUSTOM_WIFI] = json.encodeToString(current)
        }
    }
}
