package cn.nfctoolbox.nfc

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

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

    @Volatile
    var skipSystemNdefCheck: Boolean = false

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

    fun enableInActivity(activity: Activity) {
        refreshHardwareStatus()
        val nfcAdapter = adapter ?: return
        if (!nfcAdapter.isEnabled) return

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
        val nfcAdapter = adapter ?: return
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
