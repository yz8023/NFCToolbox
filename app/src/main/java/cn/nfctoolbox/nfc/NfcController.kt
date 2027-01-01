package cn.nfctoolbox.nfc

import android.app.Activity
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.cardemulation.CardEmulation
import android.os.Build
import android.os.Bundle
import cn.nfctoolbox.root.CardEmulationHceService
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.lang.ref.WeakReference

data class NfcHardwareStatus(
    val hasNfcHardware: Boolean,
    val isNfcEnabled: Boolean,
    val hasHceSupport: Boolean,
    val supportsMifareClassicHardware: Boolean
)

class NfcController(private val appContext: Context) {

    private val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(appContext)

    private val _hardwareStatus = MutableStateFlow(probeHardwareStatus())
    val hardwareStatus: StateFlow<NfcHardwareStatus> = _hardwareStatus

    private val _discoveredTags = MutableSharedFlow<TagHandle>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val discoveredTags: SharedFlow<TagHandle> = _discoveredTags

    private val _readerPausedForEmulation = MutableStateFlow(false)
    /**
     * 真机关键机制：当开启对外「标签仿真」（HCE / UID 模拟）时，必须暂停前台 `enableReaderMode`，
     * 否则手机射频控制器持续处于主动发场轮询状态，无法切入被动卡模拟监听 (RF Listen Mode)！
     */
    val readerPausedForEmulation: StateFlow<Boolean> = _readerPausedForEmulation

    @Volatile
    var skipSystemNdefCheck: Boolean = false

    @Volatile
    private var foregroundActivityRef: WeakReference<Activity>? = null

    fun refreshHardwareStatus(): NfcHardwareStatus {
        val status = probeHardwareStatus()
        _hardwareStatus.value = status
        return status
    }

    private fun probeHardwareStatus(): NfcHardwareStatus {
        val pm = appContext.packageManager
        val hasNfc = adapter != null && pm.hasSystemFeature(PackageManager.FEATURE_NFC)
        val hasHce = pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
        val hasMifareHw = pm.hasSystemFeature("com.nxp.mifare") ||
            java.io.File("/dev/nq-nci").exists() ||
            java.io.File("/dev/nxp-nci").exists() ||
            java.io.File("/system/lib64/libnfc-nxp.so").exists() ||
            hasNfc
        return NfcHardwareStatus(
            hasNfcHardware = hasNfc,
            isNfcEnabled = adapter?.isEnabled == true,
            hasHceSupport = hasHce,
            supportsMifareClassicHardware = hasMifareHw
        )
    }

    /**
     * 动态切换前台「标签仿真 (RF Listen Mode)」与「读卡轮询 (Reader Mode)」：
     * - `emulating = true`：立即关闭 `ReaderMode` / `ForegroundDispatch`，并通过 `CardEmulation.setPreferredService` 将本应用 HCE 设为前台最高优先路由；
     * - `emulating = false`：解除 `preferredService` 锁定并立即恢复前台读卡模式。
     */
    fun setTagEmulationListenMode(emulating: Boolean) {
        _readerPausedForEmulation.value = emulating
        val act = foregroundActivityRef?.get() ?: return
        act.runOnUiThread {
            if (!act.isFinishing && !act.isDestroyed) {
                applyActivityNfcMode(act)
            }
        }
    }

    fun enableInActivity(activity: Activity) {
        foregroundActivityRef = WeakReference(activity)
        applyActivityNfcMode(activity)
    }

    private fun applyActivityNfcMode(activity: Activity) {
        refreshHardwareStatus()
        val nfcAdapter = adapter ?: return
        if (!nfcAdapter.isEnabled) return

        val hceComponent = ComponentName(activity, CardEmulationHceService::class.java)
        val cardEmulation = runCatching { CardEmulation.getInstance(nfcAdapter) }.getOrNull()

        if (_readerPausedForEmulation.value) {
            runCatching { nfcAdapter.disableReaderMode(activity) }
            runCatching { nfcAdapter.disableForegroundDispatch(activity) }
            runCatching { cardEmulation?.setPreferredService(activity, hceComponent) }
            return
        }

        runCatching { cardEmulation?.unsetPreferredService(activity) }

        var flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_NFC_BARCODE
        if (skipSystemNdefCheck) {
            flags = flags or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        }
        val extras = Bundle().apply {
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 350)
        }
        runCatching {
            nfcAdapter.enableReaderMode(activity, { tag -> dispatchRawTag(tag) }, flags, extras)
        }.onFailure {
            val intent = Intent(activity, activity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getActivity(activity, 0, intent, piFlags)
            nfcAdapter.enableForegroundDispatch(activity, pendingIntent, null, null)
        }
    }

    fun disableInActivity(activity: Activity) {
        if (foregroundActivityRef?.get() === activity) {
            foregroundActivityRef = null
        }
        val nfcAdapter = adapter ?: return
        runCatching { CardEmulation.getInstance(nfcAdapter)?.unsetPreferredService(activity) }
        runCatching { nfcAdapter.disableReaderMode(activity) }
        runCatching { nfcAdapter.disableForegroundDispatch(activity) }
    }

    fun onNewIntent(intent: Intent?) {
        if (intent == null) return
        val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        }
        if (tag != null) dispatchRawTag(tag)
    }

    fun dispatchTagHandleForTest(handle: TagHandle) {
        _discoveredTags.tryEmit(handle)
    }

    private fun dispatchRawTag(tag: Tag) {
        val status = _hardwareStatus.value
        _discoveredTags.tryEmit(AndroidTagHandle(tag, status.supportsMifareClassicHardware))
    }
}
