package cn.nfctoolbox.presentation

import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.nfctoolbox.NfcToolboxApp

/**
 * 阶段一最小宿主 Activity：
 * 已完整接管 NFC ReaderMode/ForegroundDispatch 生命周期、桌面快捷方式参数路由以及任务编排 Scheme 触发；
 * 正式多页中文 UI 将在下一阶段直接接入 NfcToolboxViewModel。
 */
class MainActivity : ComponentActivity() {

    private val appContainer by lazy { (application as NfcToolboxApp).container }
    private val viewModel: NfcToolboxViewModel by viewModels { NfcToolboxViewModel.Factory(appContainer) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            MaterialTheme {
                val state by viewModel.uiState.collectAsState()
                val hw by viewModel.hardwareStatus.collectAsState()
                val root by viewModel.rootState.collectAsState()

                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(text = "NFC 万能工具箱（核心引擎已就绪，待接入正式 UI）", style = MaterialTheme.typography.titleLarge)
                        Text(text = "NFC 硬件：${if (hw.hasNfcHardware) "支持 (开关=${hw.isNfcEnabled})" else "当前设备无 NFC"}")
                        Text(text = "Root 环境：${root.descriptionZh}")
                        Text(text = "当前状态：${state.statusBannerZh}")
                        if (state.latestReportSummaryZh.isNotBlank()) {
                            Text(text = state.latestReportSummaryZh, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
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
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            // 插上 OTG 读卡器时自动完成枚举、权限请求与双阶段协议握手连接！
            viewModel.autoDetectAndConnectExternalReader(scanBleIfNoneAttached = false)
        }
        appContainer.nfcController.onNewIntent(intent)

        // F10 桌面快捷方式直达路由
        intent.getStringExtra("shortcut_target")?.let { target ->
            when (target) {
                "READ_INSPECT" -> viewModel.switchMode(ActiveTagMode.READ_INSPECT)
                "MUSIC_VINYL", "XIAOMI_TAP" -> viewModel.switchMode(ActiveTagMode.WRITE_SINGLE_NDEF)
            }
        }

        // F11 碰卡自动执行任务编排 nfctoolbox://task/{workflowId}
        val dataUri = intent.data
        if (dataUri != null && dataUri.scheme == "nfctoolbox" && dataUri.host == "task") {
            val wfId = dataUri.lastPathSegment
            if (!wfId.isNullOrBlank()) {
                viewModel.executeSavedWorkflowIfTriggered(this, wfId)
            }
        }
    }
}
