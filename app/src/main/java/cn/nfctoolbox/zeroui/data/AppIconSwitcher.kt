package cn.nfctoolbox.zeroui.data

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import cn.nfctoolbox.R

/**
 * Switches the launcher activity-alias that is currently enabled, so the
 * user can pick one of several icon designs without reinstalling.
 */
object AppIconSwitcher {

    private const val PrefsName = "launcher_icon"
    private const val KeyLastActive = "last_active"

    data class IconOption(
        val key: String,
        val labelRes: Int,
        val alias: String,
        val manifestEnabled: Boolean,
        val previewRes: Int,
    )

    val all: List<IconOption> = listOf(
        IconOption("default", R.string.icon_label_default, ".presentation.MainActivityLauncher", true, R.mipmap.ic_launcher),
        IconOption("galaxy", R.string.icon_label_galaxy, ".presentation.IconGalaxy", false, R.mipmap.ic_launcher_galaxy),
        IconOption("coral", R.string.icon_label_coral, ".presentation.IconCoral", false, R.mipmap.ic_launcher_coral),
        IconOption("aurora", R.string.icon_label_aurora, ".presentation.IconAurora", false, R.mipmap.ic_launcher_aurora),
        IconOption("onyx", R.string.icon_label_onyx, ".presentation.IconOnyx", false, R.mipmap.ic_launcher_onyx),
        IconOption("motion", R.string.icon_label_motion, ".presentation.IconMotion", false, R.drawable.ic_launcher_motion_vec),
    )

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)

    private fun component(context: Context, option: IconOption): ComponentName =
        ComponentName(context.packageName, context.packageName + option.alias)

    private fun isEnabled(context: Context, option: IconOption): Boolean =
        when (context.packageManager.getComponentEnabledSetting(component(context, option))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> option.manifestEnabled
        }

    fun current(context: Context): IconOption? = all.firstOrNull { isEnabled(context, it) }

    fun apply(context: Context, target: IconOption): Boolean = try {
        val pm = context.packageManager
        pm.setComponentEnabledSetting(
            component(context, target),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        for (option in all) {
            if (option != target) {
                pm.setComponentEnabledSetting(
                    component(context, option),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
        prefs(context).edit().putString(KeyLastActive, target.key).apply()
        OpLog.record("icon.switch ${target.key}")
        true
    } catch (_: Throwable) {
        false
    }

    fun isVisible(context: Context): Boolean = current(context) != null

    fun setVisible(context: Context, visible: Boolean) {
        val pm = context.packageManager
        if (!visible) {
            for (option in all) {
                pm.setComponentEnabledSetting(
                    component(context, option),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            OpLog.record("icon.setVisible false")
            return
        }
        val restore = all.firstOrNull { it.key == prefs(context).getString(KeyLastActive, null) }
            ?: all.first()
        pm.setComponentEnabledSetting(
            component(context, restore),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        OpLog.record("icon.setVisible true (${restore.key})")
    }
}
