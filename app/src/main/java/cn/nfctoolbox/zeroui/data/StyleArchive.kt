package cn.nfctoolbox.zeroui.data

import android.content.Context
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.UiStyle

/**
 * The interface style a configuration belongs to. Unlinked, each style keeps
 * its OWN full config: switching styles archives the outgoing one and
 * restores the target's archived config, so every style survives a round
 * trip exactly as it was left.
 */
fun AppSettings.styleSlot(): String = when {
    glassMode == GlassMode.Liquid -> StyleArchive.SlotLiquid
    glassMode == GlassMode.Frosted -> StyleArchive.SlotFrosted
    uiStyle == UiStyle.Material -> StyleArchive.SlotMaterial
    else -> StyleArchive.SlotMiuix
}

/**
 * Per-style configuration archive. The styles (liquid / frosted / material /
 * miuix) each keep their OWN customization: switching styles swaps the whole
 * stored config instead of resetting parameters to a shared baseline.
 */
object StyleArchive {

    const val SlotLiquid = "liquid"
    const val SlotFrosted = "frosted"
    const val SlotMaterial = "material"
    const val SlotMiuix = "miuix"

    /** All archiveable slots in display order (frosted last, defensive). */
    val Slots = listOf(SlotLiquid, SlotMaterial, SlotMiuix, SlotFrosted)

    private const val FileName = "style_archive"

    private fun prefs(context: Context) =
        context.getSharedPreferences(FileName, Context.MODE_PRIVATE)

    /** Stores [settings] as the config of [slot]. */
    fun store(context: Context, slot: String, settings: AppSettings) {
        prefs(context).edit()
            .putString(slot, SettingsCodec.encode(settings))
            .apply()
    }

    /** The archived config of [slot]; falls back to pre-1.0.1 glass-mode keys. */
    fun read(context: Context, slot: String): AppSettings? =
        prefs(context).getString(slot, null)?.let { raw ->
            runCatching { SettingsCodec.decode(raw) { _, _ -> } }.getOrNull()
        } ?: when (slot) {
            // Archives written before the slot model used GlassMode enum names.
            SlotLiquid -> readLegacy(context, "Liquid")
            SlotFrosted -> readLegacy(context, "Frosted")
            else -> null
        }

    private fun readLegacy(context: Context, key: String): AppSettings? =
        prefs(context).getString(key, null)?.let { raw ->
            runCatching { SettingsCodec.decode(raw) { _, _ -> } }.getOrNull()
        }

    /** Config to save for [slot]: its archive, or the current one as fallback. */
    fun configFor(context: Context, slot: String, current: AppSettings): AppSettings =
        if (slot == current.styleSlot()) current else read(context, slot) ?: current

    /** Applies [settings] as the config of [slot]; activates it when current. */
    fun apply(
        context: Context,
        slot: String,
        settings: AppSettings,
        currentSlot: String,
        restore: (AppSettings) -> Unit,
    ) {
        store(context, slot, settings)
        if (slot == currentSlot) restore(settings)
    }

    /** Drops every archived config (appearance reset). */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
