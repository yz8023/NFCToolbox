package cn.nfctoolbox.presentation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import cn.nfctoolbox.NfcToolboxApp
import cn.nfctoolbox.presentation.ui.MainNavTab
import cn.nfctoolbox.presentation.ui.NfcToolboxMainApp
import cn.nfctoolbox.presentation.ui.SubToolRoute
import cn.nfctoolbox.zeroui.data.LocaleHelper
import cn.nfctoolbox.zeroui.settings.languageOf

/**
 * 宿主 Activity：
 * - 完整接管 Android NFC ReaderMode / 被动标签仿真监听态切换，以及 Android 15+ 免 Root 前台射频生命周期；
 * - 接管 USB OTG 读卡器热插拔自动握手、桌面长按快捷方式直达路由与 `nfctoolbox://task/...` 自动化编排触发；
 * - 承载 1:1 NEW-UI (`ZeroTheme` / `ShellGlassHost`) 个性化外观与全量中文界面 (`NfcToolboxMainApp`)。
 */
class MainActivity : ComponentActivity() {

    private val appContainer by lazy { (application as NfcToolboxApp).container }
    private val viewModel: NfcToolboxViewModel by viewModels { NfcToolboxViewModel.Factory(appContainer) }

    private var requestedInitialTab by mutableStateOf(MainNavTab.DASHBOARD_READ)
    private var requestedInitialSubRoute by mutableStateOf<SubToolRoute?>(null)

    private val blePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* 蓝牙外设扫描权限结果由 ExternalHardwareScreen / ViewModel 按需感知 */ }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase, languageOf(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val zeroRepo = appContainer.zeroSettings

        requestOptionalBlePermissionsIfNeeded()
        handleIncomingIntent(intent)

        setContent {
            NfcToolboxMainApp(
                viewModel = viewModel,
                zeroSettings = zeroRepo,
                initialTab = requestedInitialTab,
                initialSubRoute = requestedInitialSubRoute
            )
        }
    }

    override fun onResume() {
        super.onResume()
        appContainer.noRootUidEmulator.bindForegroundActivity(this)
        appContainer.nfcController.enableInActivity(this)
    }

    override fun onPause() {
        appContainer.noRootUidEmulator.bindForegroundActivity(null)
        appContainer.nfcController.disableInActivity(this)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun requestOptionalBlePermissionsIfNeeded() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            blePermissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            // 插上 OTG 读卡器时自动完成枚举、权限请求与双阶段协议握手连接
            viewModel.autoDetectAndConnectExternalReader(scanBleIfNoneAttached = false)
            requestedInitialTab = MainNavTab.HARDWARE_VAULT
            requestedInitialSubRoute = null
        }
        appContainer.nfcController.onNewIntent(intent)

        // F10 桌面长按快捷方式直达路由
        intent.getStringExtra("shortcut_target")?.let { target ->
            when (target) {
                "READ_INSPECT" -> {
                    viewModel.switchMode(ActiveTagMode.READ_INSPECT)
                    requestedInitialTab = MainNavTab.DASHBOARD_READ
                    requestedInitialSubRoute = null
                }
                "MUSIC_VINYL", "XIAOMI_TAP" -> {
                    requestedInitialTab = MainNavTab.WRITE_ECOSYSTEM
                    requestedInitialSubRoute = null
                }
                "ALIPAY_RING" -> {
                    requestedInitialSubRoute = SubToolRoute.ALIPAY_BLUE_RING
                }
            }
        }

        // F11 碰卡自动执行任务编排 nfctoolbox://task/{workflowId} 或 ?id={workflowId}
        val dataUri = intent.data
        if (dataUri != null && dataUri.scheme == "nfctoolbox" && dataUri.host == "task") {
            val wfId = dataUri.lastPathSegment?.takeIf { it.isNotBlank() }
                ?: dataUri.getQueryParameter("id")
            if (!wfId.isNullOrBlank()) {
                viewModel.executeSavedWorkflowIfTriggered(this, wfId)
            }
        }
    }
}
