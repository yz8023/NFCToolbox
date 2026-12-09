package cn.nfctoolbox.domain

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.tts.TextToSpeech
import cn.nfctoolbox.cardops.NdefOperationsEngine
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.nfc.TagHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.net.HttpURLConnection
import java.net.URI
import java.time.LocalTime
import java.util.Locale

data class BatchWriteSessionState(
    val active: Boolean = false,
    val recordsToWrite: List<NdefRecordModel> = emptyList(),
    val targetCount: Int = 0,
    val successCount: Int = 0,
    val failureCount: Int = 0,
    val skipDuplicateUid: Boolean = true,
    val writtenUids: Set<String> = emptySet(),
    val lastMessageZh: String = "未启动批量写入"
)

class BatchWriteCoordinator(
    private val ndefOps: NdefOperationsEngine = NdefOperationsEngine()
) {
    private val _state = MutableStateFlow(BatchWriteSessionState())
    val state: StateFlow<BatchWriteSessionState> = _state

    fun startBatch(records: List<NdefRecordModel>, targetCount: Int = 0, skipDuplicateUid: Boolean = true) {
        _state.value = BatchWriteSessionState(
            active = true,
            recordsToWrite = records,
            targetCount = targetCount,
            skipDuplicateUid = skipDuplicateUid,
            lastMessageZh = "批量写入就绪，请依次将空白标签贴近手机背面"
        )
    }

    fun stopBatch() {
        _state.value = _state.value.copy(active = false, lastMessageZh = "批量写入已结束")
    }

    fun onTagTappedInBatch(tag: TagHandle): Boolean {
        val cur = _state.value
        if (!cur.active) return false
        val uidHex = tag.uid.joinToString("") { "%02X".format(it) }
        if (cur.skipDuplicateUid && uidHex in cur.writtenUids) {
            _state.value = cur.copy(lastMessageZh = "跳过已写入过的重复卡片 ($uidHex)，请更换下一张卡")
            return false
        }

        val res = ndefOps.writeRecordsWithVerification(tag, cur.recordsToWrite, verifyAfterWrite = true)
        return res.fold(
            onSuccess = { verifyRes ->
                val newWritten = cur.writtenUids + uidHex
                val newSuccess = cur.successCount + 1
                val reachedLimit = cur.targetCount > 0 && newSuccess >= cur.targetCount
                _state.value = cur.copy(
                    active = !reachedLimit,
                    successCount = newSuccess,
                    writtenUids = newWritten,
                    lastMessageZh = if (reachedLimit) {
                        "已完成全部 $newSuccess 张卡片批量写入！"
                    } else {
                        "第 $newSuccess 张 ($uidHex) 写入成功，请贴下一张卡"
                    }
                )
                verifyRes.verifiedMatch
            },
            onFailure = { err ->
                _state.value = cur.copy(
                    failureCount = cur.failureCount + 1,
                    lastMessageZh = "卡片 ($uidHex) 写入失败：${err.message}"
                )
                false
            }
        )
    }
}

/**
 * F11 全能升级版：支持时间段条件自动分支 + 智能家居 HTTP Webhook + 中文语音 TTS 播报 + 手电筒控制的自动化任务编排引擎
 */
@Serializable
sealed class WorkflowStep {
    @Serializable data class LaunchUriOrScheme(val uri: String) : WorkflowStep()
    @Serializable data class SetMediaVolumePercent(val percent: Int) : WorkflowStep()
    @Serializable data class SetRingerMode(val mode: Int) : WorkflowStep()
    @Serializable data class CopyClipboard(val label: String, val content: String) : WorkflowStep()
    @Serializable data class OpenSystemPanel(val panelType: String) : WorkflowStep()
    @Serializable data class DelayMs(val durationMs: Long) : WorkflowStep()
    @Serializable data class SpeakTts(val textZh: String) : WorkflowStep()
    @Serializable data class TriggerHttpWebhook(
        val url: String,
        val method: String = "POST",
        val jsonBody: String = ""
    ) : WorkflowStep()
    @Serializable data class SetFlashlightTorch(val enabled: Boolean) : WorkflowStep()
    @Serializable data class TimeWindowBranch(
        val startHour: Int,
        val startMinute: Int = 0,
        val endHour: Int,
        val endMinute: Int = 0,
        val matchedSteps: List<WorkflowStep>,
        val otherwiseSteps: List<WorkflowStep> = emptyList()
    ) : WorkflowStep()
    @Serializable data class WifiSsidBranch(
        val expectedSsid: String,
        val matchedSteps: List<WorkflowStep>,
        val otherwiseSteps: List<WorkflowStep> = emptyList()
    ) : WorkflowStep()
    @Serializable data class BatteryThresholdBranch(
        val belowOrEqualPercent: Int,
        val lowBatterySteps: List<WorkflowStep>,
        val sufficientBatterySteps: List<WorkflowStep> = emptyList()
    ) : WorkflowStep()
    @Serializable data class VibrateFeedback(
        val durationMs: Long = 80L
    ) : WorkflowStep()
}

class TaskOrchestrator {

    private var ttsEngine: TextToSpeech? = null

    fun buildWorkflowTriggerRecords(workflowId: String, workflowTitle: String): List<NdefRecordModel> = listOf(
        NdefRecordModel.CustomLocationUri("nfctoolbox://task/$workflowId", "任务编排：$workflowTitle"),
        NdefRecordModel.AppLaunch("cn.nfctoolbox", includeAar = true)
    )

    /** 纯函数判定当前时刻是否命中时间窗口（支持跨零点窗口，如 22:00 ~ 次日 06:30） */
    fun isTimeInWindow(now: LocalTime, startHour: Int, startMinute: Int, endHour: Int, endMinute: Int): Boolean {
        val start = LocalTime.of(startHour.coerceIn(0, 23), startMinute.coerceIn(0, 59))
        val end = LocalTime.of(endHour.coerceIn(0, 23), endMinute.coerceIn(0, 59))
        return if (!start.isAfter(end)) {
            !now.isBefore(start) && !now.isAfter(end)
        } else {
            // 跨午夜区间 (例如 22:00 到 06:00)
            !now.isBefore(start) || !now.isAfter(end)
        }
    }

    suspend fun executeWorkflow(context: Context, steps: List<WorkflowStep>, nowOverride: LocalTime? = null): List<String> {
        val logs = mutableListOf<String>()
        for ((idx, step) in steps.withIndex()) {
            runCatching {
                when (step) {
                    is WorkflowStep.LaunchUriOrScheme -> {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(step.uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        logs += "步骤 ${idx + 1}：已打开 ${step.uri}"
                    }
                    is WorkflowStep.SetMediaVolumePercent -> {
                        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val target = (max * step.percent.coerceIn(0, 100)) / 100
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                        logs += "步骤 ${idx + 1}：媒体音量已调至 ${step.percent}%"
                    }
                    is WorkflowStep.SetRingerMode -> {
                        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                        am.ringerMode = step.mode.coerceIn(0, 2)
                        logs += "步骤 ${idx + 1}：响铃模式已切换 (${step.mode})"
                    }
                    is WorkflowStep.CopyClipboard -> {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(step.label, step.content))
                        logs += "步骤 ${idx + 1}：已复制「${step.label}」至剪贴板"
                    }
                    is WorkflowStep.OpenSystemPanel -> {
                        val action = when (step.panelType.uppercase()) {
                            "WIFI" -> Settings.Panel.ACTION_WIFI
                            "NFC" -> Settings.Panel.ACTION_NFC
                            else -> Settings.ACTION_BLUETOOTH_SETTINGS
                        }
                        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        logs += "步骤 ${idx + 1}：已唤起系统 ${step.panelType} 面板"
                    }
                    is WorkflowStep.DelayMs -> {
                        delay(step.durationMs.coerceIn(0L, 10_000L))
                        logs += "步骤 ${idx + 1}：等待 ${step.durationMs}ms 完成"
                    }
                    is WorkflowStep.SpeakTts -> {
                        speakChineseTts(context, step.textZh)
                        logs += "步骤 ${idx + 1}：语音播报「${step.textZh}」"
                    }
                    is WorkflowStep.TriggerHttpWebhook -> {
                        val code = sendHttpWebhook(step.url, step.method, step.jsonBody)
                        logs += "步骤 ${idx + 1}：智能家居 Webhook 响应 HTTP $code"
                    }
                    is WorkflowStep.SetFlashlightTorch -> {
                        val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                        val camId = camMgr.cameraIdList.firstOrNull()
                        if (camId != null) camMgr.setTorchMode(camId, step.enabled)
                        logs += "步骤 ${idx + 1}：手电筒已${if (step.enabled) "开启" else "关闭"}"
                    }
                    is WorkflowStep.TimeWindowBranch -> {
                        val now = nowOverride ?: LocalTime.now()
                        val matched = isTimeInWindow(now, step.startHour, step.startMinute, step.endHour, step.endMinute)
                        val subLogs = executeWorkflow(context, if (matched) step.matchedSteps else step.otherwiseSteps, now)
                        logs += "步骤 ${idx + 1}：时间分支 (${if (matched) "命中窗口" else "默认分支"}) -> ${subLogs.joinToString()}"
                    }
                    is WorkflowStep.WifiSsidBranch -> {
                        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                        @Suppress("DEPRECATION")
                        val curSsid = wm?.connectionInfo?.ssid?.trim('"').orEmpty()
                        val matched = curSsid.equals(step.expectedSsid.trim('"'), ignoreCase = true)
                        val subLogs = executeWorkflow(context, if (matched) step.matchedSteps else step.otherwiseSteps, nowOverride)
                        logs += "步骤 ${idx + 1}：Wi-Fi 分支 (${if (matched) "已连 ${step.expectedSsid}" else "未连指定网络"}) -> ${subLogs.joinToString()}"
                    }
                    is WorkflowStep.BatteryThresholdBranch -> {
                        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                        val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
                        val isLow = level <= step.belowOrEqualPercent
                        val subLogs = executeWorkflow(context, if (isLow) step.lowBatterySteps else step.sufficientBatterySteps, nowOverride)
                        logs += "步骤 ${idx + 1}：电量分支 (当前 $level%) -> ${subLogs.joinToString()}"
                    }
                    is WorkflowStep.VibrateFeedback -> {
                        val vib = context.getSystemService(Vibrator::class.java)
                        vib?.vibrate(VibrationEffect.createOneShot(step.durationMs.coerceIn(20L, 2000L), VibrationEffect.DEFAULT_AMPLITUDE))
                        logs += "步骤 ${idx + 1}：震动反馈 ${step.durationMs}ms"
                    }
                }
            }.onFailure {
                logs += "步骤 ${idx + 1} 失败：${it.message}"
            }
        }
        return logs
    }

    private fun speakChineseTts(context: Context, text: String) {
        val current = ttsEngine
        if (current != null) {
            current.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nfc_tts_${System.currentTimeMillis()}")
            return
        }
        ttsEngine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsEngine?.language = Locale.SIMPLIFIED_CHINESE
                ttsEngine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nfc_tts_init")
            }
        }
    }

    private suspend fun sendHttpWebhook(url: String, method: String, jsonBody: String): Int = withContext(Dispatchers.IO) {
        val conn = (URI.create(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = method.uppercase()
            connectTimeout = 4000
            readTimeout = 4000
            if (jsonBody.isNotBlank() && requestMethod in setOf("POST", "PUT")) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            }
        }
        try {
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }
}
