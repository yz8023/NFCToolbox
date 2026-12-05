package cn.nfctoolbox.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "nfctoolbox_settings")

enum class ThemeMode { FOLLOW_SYSTEM, LIGHT, DARK }
enum class AppLanguage(val tag: String) { FOLLOW_SYSTEM(""), ZH_CN("zh-CN"), EN_US("en") }

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    val language: AppLanguage = AppLanguage.ZH_CN,
    val vibrateOnTagDetected: Boolean = true,
    val autoVerifyWrite: Boolean = true,
    val rootEnhancedEnabled: Boolean = true
)

/** F6 本地隐私存储 + F7 多语言切换 + F8 深色模式跟随系统 */
class AppPreferences(private val context: Context) {

    private val KEY_THEME = stringPreferencesKey("theme_mode")
    private val KEY_LANG = stringPreferencesKey("app_language")
    private val KEY_VIBRATE = booleanPreferencesKey("vibrate_on_tag")
    private val KEY_VERIFY = booleanPreferencesKey("auto_verify_write")
    private val KEY_ROOT_ENHANCED = booleanPreferencesKey("root_enhanced_enabled")

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[KEY_THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.FOLLOW_SYSTEM,
            language = prefs[KEY_LANG]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() } ?: AppLanguage.ZH_CN,
            vibrateOnTagDetected = prefs[KEY_VIBRATE] ?: true,
            autoVerifyWrite = prefs[KEY_VERIFY] ?: true,
            rootEnhancedEnabled = prefs[KEY_ROOT_ENHANCED] ?: true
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

    suspend fun setAutoVerifyWrite(enabled: Boolean) {
        context.dataStore.edit { it[KEY_VERIFY] = enabled }
    }

    suspend fun setRootEnhancedEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_ROOT_ENHANCED] = enabled }
    }
}
