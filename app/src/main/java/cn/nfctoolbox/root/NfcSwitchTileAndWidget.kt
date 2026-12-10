package cn.nfctoolbox.root

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import cn.nfctoolbox.NfcToolboxApp
import cn.nfctoolbox.R
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import kotlinx.coroutines.launch

/**
 * 1. Android 下拉控制中心快捷磁贴 (`NfcSwitchTileService`)：
 *    走到单元门口无需打开 App，下拉状态栏点一下磁贴即可在已保存的多张门禁卡槽之间循环切换并震动反馈！
 *    - 有 Root：自动激活对应卡槽的底层 UID/SAK + HCE 数据；
 *    - 无 Root：自动切换标准 HCE NDEF 模拟载荷。
 */
class NfcSwitchTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileDisplay()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? NfcToolboxApp ?: return
        val dao = app.container.database.emulationCardSlotDao()

        app.container.appScope.launch {
            val allSlots = dao.listAll()
            if (allSlots.isEmpty()) {
                updateTileText("NFC 切卡", "请先添加卡槽", Tile.STATE_INACTIVE)
                return@launch
            }
            val currentIdx = allSlots.indexOfFirst { it.isActive }
            val nextSlot = allSlots[(currentIdx + 1) % allSlots.size]
            dao.markOnlyActive(nextSlot.id)

            if (nextSlot.hceNdefHex.isNotBlank()) {
                runCatching { CardEmulationHceService.emulatedNdefPayload = nextSlot.hceNdefHex.hexToByteArray() }
            }
            val noRootOk = app.container.noRootUidEmulator
                .activateNoRootUid(nextSlot.uidHex, nextSlot.sakByte.toByte()).isSuccess
            if (!noRootOk) {
                app.container.rootManager.applyRootUidEmulation(nextSlot.uidHex, nextSlot.sakByte)
            }
            vibrateShort()
            updateTileText(nextSlot.slotName, nextSlot.uidHex, Tile.STATE_ACTIVE)
            NfcQuickAppWidget.requestUpdateAll(applicationContext, "${nextSlot.slotName} (${nextSlot.uidHex})")
        }
    }

    private fun refreshTileDisplay() {
        val app = applicationContext as? NfcToolboxApp ?: return
        app.container.appScope.launch {
            val active = app.container.database.emulationCardSlotDao().getActiveSlot()
            if (active != null) {
                updateTileText(active.slotName, active.uidHex, Tile.STATE_ACTIVE)
            } else {
                updateTileText("门禁/卡片模拟", "点击切换卡槽", Tile.STATE_INACTIVE)
            }
        }
    }

    private fun updateTileText(title: String, subtitle: String, state: Int) {
        val tile = qsTile ?: return
        tile.label = title
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        tile.state = state
        tile.updateTile()
    }

    private fun vibrateShort() {
        runCatching {
            val vib = getSystemService(Vibrator::class.java)
            vib?.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}

/**
 * 2. Android 桌面快捷小组件 (`NfcQuickAppWidget`)：
 *    桌面直显当前激活门禁卡/模拟状态，并提供「立即读卡」「循环切卡」「音乐唱片」一键触发入口
 */
class NfcQuickAppWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as? NfcToolboxApp
        if (app != null) {
            app.container.appScope.launch {
                val active = app.container.database.emulationCardSlotDao().getActiveSlot()
                val label = active?.let { "当前模拟：${it.slotName} (${it.uidHex})" } ?: "当前模拟：未激活卡槽"
                appWidgetIds.forEach { id ->
                    appWidgetManager.updateAppWidget(id, buildRemoteViews(context, label))
                }
            }
        } else {
            appWidgetIds.forEach { id ->
                appWidgetManager.updateAppWidget(id, buildRemoteViews(context, "NFC 万能工具箱"))
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_CYCLE_CARD) {
            val app = context.applicationContext as? NfcToolboxApp ?: return
            app.container.appScope.launch {
                val dao = app.container.database.emulationCardSlotDao()
                val slots = dao.listAll()
                if (slots.isNotEmpty()) {
                    val cur = slots.indexOfFirst { it.isActive }
                    val next = slots[(cur + 1) % slots.size]
                    dao.markOnlyActive(next.id)
                    val noRootOk = app.container.noRootUidEmulator
                        .activateNoRootUid(next.uidHex, next.sakByte.toByte()).isSuccess
                    if (!noRootOk) {
                        app.container.rootManager.applyRootUidEmulation(next.uidHex, next.sakByte)
                    }
                    requestUpdateAll(context, "当前模拟：${next.slotName} (${next.uidHex})")
                }
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_CYCLE_CARD = "cn.nfctoolbox.ACTION_WIDGET_CYCLE_CARD"

        fun requestUpdateAll(context: Context, statusLine: String) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, NfcQuickAppWidget::class.java))
            if (ids.isNotEmpty()) {
                val views = buildRemoteViews(context, statusLine)
                ids.forEach { mgr.updateAppWidget(it, views) }
            }
        }

        private fun buildRemoteViews(context: Context, statusLine: String): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_nfc_quick)
            views.setTextViewText(R.id.widget_status_text, statusLine)

            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            val readIntent = Intent(Intent.ACTION_VIEW)
                .setClassName(context.packageName, "cn.nfctoolbox.presentation.MainActivity")
                .putExtra("shortcut_target", "READ_INSPECT")
            views.setOnClickPendingIntent(R.id.widget_btn_read, PendingIntent.getActivity(context, 101, readIntent, piFlags))

            val vinylIntent = Intent(Intent.ACTION_VIEW)
                .setClassName(context.packageName, "cn.nfctoolbox.presentation.MainActivity")
                .putExtra("shortcut_target", "MUSIC_VINYL")
            views.setOnClickPendingIntent(R.id.widget_btn_vinyl, PendingIntent.getActivity(context, 102, vinylIntent, piFlags))

            val cycleIntent = Intent(context, NfcQuickAppWidget::class.java).setAction(ACTION_WIDGET_CYCLE_CARD)
            views.setOnClickPendingIntent(R.id.widget_btn_switch_card, PendingIntent.getBroadcast(context, 103, cycleIntent, piFlags))

            return views
        }
    }
}
