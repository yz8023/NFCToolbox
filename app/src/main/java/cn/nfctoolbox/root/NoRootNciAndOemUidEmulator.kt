package cn.nfctoolbox.root

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.os.Build
import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 致敬并深度融合 `realtvop/PixelCardEmulator` (Apache-2.0) 核心机制：
 * 实现 **无需 Root**（仅需通过 Shizuku / 无线调试 / ADB 一次性授予 `WRITE_SECURE_SETTINGS`）的 Android 15+ 双后端自定义门禁 UID 实时模拟引擎！
 *
 * 四级渐进式门禁模拟架构：
 * 1) [免 Root 首选] Android 15+ `NfcOemExtension.emulateNfcTechnologyATag` 系统原生扩展接口；
 * 2) [免 Root 备选] Android 15+ `sendVendorNciMessage` 原始 NCI `CORE_SET_CONFIG` 寄存器直写（自动快照保存并完整还原 7 项控制器参数，确保停用模拟后 Google Wallet / 银联云闪付 100% 正常可用！）；
 * 3) [Root 全安卓版本兼容] `RootNfcManager` Magisk/KSU `libnfc-*.conf` 无损挂载；
 * 4) [零权限兜底] `CardEmulationHceService` 标准 Type-4 NDEF HCE 卡模拟。
 */
object RawNciProtocolCodec {
    const val CORE_GROUP = 0x00
    const val MSG_TYPE_CMD = 0x01
    const val OID_CORE_SET_CONFIG = 0x02
    const val OID_CORE_GET_CONFIG = 0x03

    const val PARAM_NFCC_CONFIG_CONTROL = 0x85
    const val PARAM_LA_BIT_FRAME_SDD = 0x30
    const val PARAM_LA_PLATFORM_CONFIG = 0x31
    const val PARAM_LA_SEL_INFO = 0x32
    const val PARAM_LA_NFCID1 = 0x33
    const val PARAM_LI_A_RATS_TB1 = 0x58
    const val PARAM_LI_A_HIST_BYTES = 0x59

    val SNAPSHOT_PARAM_IDS = listOf(
        PARAM_NFCC_CONFIG_CONTROL,
        PARAM_LA_BIT_FRAME_SDD,
        PARAM_LA_PLATFORM_CONFIG,
        PARAM_LA_SEL_INFO,
        PARAM_LA_NFCID1,
        PARAM_LI_A_RATS_TB1,
        PARAM_LI_A_HIST_BYTES
    )

    enum class VendorRfProfile(
        val bitFrameSdd: Byte,
        val platformConfig: Byte,
        val selInfo: Byte,
        val ratsTb1: Byte
    ) {
        GOOGLE_PIXEL(0x04, 0x00, 0x00, 0x00),
        CTS_TYPE4A_GENERAL(0x06, 0x0C, 0x20, 0x40);

        companion object {
            fun forManufacturer(manufacturer: String): VendorRfProfile =
                if (manufacturer.equals("google", ignoreCase = true)) GOOGLE_PIXEL else CTS_TYPE4A_GENERAL
        }
    }

    /** 构造 NCI CORE_SET_CONFIG (OID=0x02) 负载：[ParamCount][ID][Len][Value...]... */
    fun encodeCoreSetConfigPayload(params: List<Pair<Int, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(params.size and 0xFF)
        for ((id, bytes) in params) {
            out.write(id and 0xFF)
            out.write(bytes.size and 0xFF)
            out.write(bytes)
        }
        return out.toByteArray()
    }

    /** 解析 NCI CORE_GET_CONFIG (OID=0x03) 响应：[Status][ParamCount][ID][Len][Value...]... */
    fun decodeCoreGetConfigResponse(response: ByteArray): Result<Map<Int, ByteArray>> = runCatching {
        require(response.size >= 2) { "NCI CORE_GET_CONFIG 响应过短" }
        val status = response[0].toInt() and 0xFF
        require(status == 0x00) { "NCI CORE_GET_CONFIG 返回错误状态码: 0x${"%02X".format(status)}" }
        val count = response[1].toInt() and 0xFF
        val result = linkedMapOf<Int, ByteArray>()
        var offset = 2
        repeat(count) {
            require(offset + 2 <= response.size) { "NCI TLV 头部截断" }
            val id = response[offset++].toInt() and 0xFF
            val len = response[offset++].toInt() and 0xFF
            require(offset + len <= response.size) { "NCI 参数 0x${"%02X".format(id)} 值域截断" }
            result[id] = response.copyOfRange(offset, offset + len)
            offset += len
        }
        result
    }
}

@Serializable
enum class EmulationActiveTier(val labelZh: String) {
    NONE("未激活底层 UID 模拟"),
    ANDROID15_OEM_EXTENSION("免 Root · Android 15+ OEM 原生扩展模拟"),
    ANDROID15_RAW_VENDOR_NCI("免 Root · Android 15+ 原始 NCI 寄存器直写模拟"),
    ROOT_LIBNFC_CONF("Root · libnfc 配置文件无损挂载模拟"),
    STANDARD_HCE_ONLY("标准免权限 HCE Type-4 应用层模拟（随机 UID）")
}

@Serializable
data class RfFieldEvent(
    val fieldOn: Boolean = false,
    val lastDetectedEpochMs: Long = 0L,
    val totalFieldOnCount: Int = 0
)

/** 监听外部读卡器射频场靠近广播 (`com.android.nfc_extras.action.RF_FIELD_ON_DETECTED`) */
class ExternalRfFieldReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_RF_FIELD_ON -> {
                val cur = _fieldState.value
                _fieldState.value = RfFieldEvent(
                    fieldOn = true,
                    lastDetectedEpochMs = System.currentTimeMillis(),
                    totalFieldOnCount = cur.totalFieldOnCount + 1
                )
            }
            ACTION_RF_FIELD_OFF -> {
                _fieldState.value = _fieldState.value.copy(fieldOn = false)
            }
        }
    }

    companion object {
        const val ACTION_RF_FIELD_ON = "com.android.nfc_extras.action.RF_FIELD_ON_DETECTED"
        const val ACTION_RF_FIELD_OFF = "com.android.nfc_extras.action.RF_FIELD_OFF_DETECTED"

        private val _fieldState = MutableStateFlow(RfFieldEvent())
        val fieldState: StateFlow<RfFieldEvent> = _fieldState
    }
}

/**
 * 免 Root Android 15+ 双后端门禁 UID 模拟器 + Shizuku / ADB 权限诊断器
 */
class NoRootUidEmulationEngine(
    private val context: Context,
    private val rootShellFallback: ShellRunner = ProcessSuShellRunner()
) {
    private val prefs by lazy { context.getSharedPreferences("noroot_nci_snapshot", Context.MODE_PRIVATE) }
    private var foregroundActivityRef = WeakReference<Activity>(null)

    fun bindForegroundActivity(activity: Activity?) {
        foregroundActivityRef = WeakReference(activity)
    }

    fun hasWriteSecureSettingsPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** 生成一键复制的电脑 ADB / 本机无线调试授权指令 */
    fun getManualAdbGrantCommand(): String =
        "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    /** 尝试通过已运行的 Shizuku 服务或 Root 自动授予 WRITE_SECURE_SETTINGS */
    suspend fun tryAutoGrantWriteSecureSettings(): Result<String> = runCatching {
        if (hasWriteSecureSettingsPermission()) return@runCatching "已具备 WRITE_SECURE_SETTINGS 权限，无需重复授权"
        val cmd = "pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

        // 1. 尝试通过反射调用本机 Shizuku IShizukuService.newProcess（不强耦合编译期依赖但运行时直连 Shizuku！）
        val shizukuGranted = runCatching {
            val shizukuCls = Class.forName("rikka.shizuku.Shizuku")
            val ping = shizukuCls.getMethod("pingBinder").invoke(null) as? Boolean ?: false
            if (ping) {
                val newProc = shizukuCls.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                ).apply { isAccessible = true }
                val proc = newProc.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
                proc.waitFor(5, TimeUnit.SECONDS)
                hasWriteSecureSettingsPermission()
            } else false
        }.getOrDefault(false)
        if (shizukuGranted) return@runCatching "已通过 Shizuku 成功授予免 Root 卡片模拟权限！"

        // 2. 尝试通过 su 授权
        val suRes = rootShellFallback.runSu(cmd)
        if (suRes.isSuccess && hasWriteSecureSettingsPermission()) {
            return@runCatching "已自动授予 WRITE_SECURE_SETTINGS 权限"
        }

        error("尚未获得 WRITE_SECURE_SETTINGS 权限。请使用 Shizuku、无线调试，或在电脑执行：${getManualAdbGrantCommand()}")
    }

    /** 激活免 Root 自定义 UID 模拟（支持 4 / 7 / 10 字节 NFC-A UID，优先 OEM 扩展，自动回退原始 NCI） */
    fun activateNoRootUid(uidHex: String, sakOverride: Byte? = null): Result<EmulationActiveTier> = runCatching {
        val cleanUid = uidHex.replace(Regex("[:\\s\\-]"), "").uppercase()
        require(cleanUid.length in setOf(8, 14, 20) && HexUtils.isValidHex(cleanUid)) {
            "门禁模拟 UID 长度必须为 4 字节(8位Hex)、7 字节(14位Hex) 或 10 字节(20位Hex)"
        }
        require(hasWriteSecureSettingsPermission()) {
            "免 Root 改写射频 UID 需要先通过 Shizuku 或 ADB 一次性授予 WRITE_SECURE_SETTINGS：${getManualAdbGrantCommand()}"
        }
        val adapter = context.getSystemService(NfcManager::class.java)?.defaultAdapter
            ?: error("设备无 NFC 控制器")
        require(adapter.isEnabled) { "请先在系统设置中开启 NFC 开关" }

        val uidBytes = cleanUid.hexToByteArray()
        val profile = RawNciProtocolCodec.VendorRfProfile.forManufacturer(Build.MANUFACTURER)
        val selInfo = sakOverride ?: profile.selInfo

        // 路径 A：优先调用 Android 15+ NfcOemExtension.emulateNfcTechnologyATag
        val oemAttempt = runCatching {
            withPausedPollingBestEffort(adapter) {
                invokeOemEmulate(adapter, true, profile.bitFrameSdd, profile.platformConfig, selInfo, uidBytes, profile.ratsTb1)
            }
            prefs.edit().putString("active_backend", "oem").apply()
            EmulationActiveTier.ANDROID15_OEM_EXTENSION
        }
        if (oemAttempt.isSuccess) return@runCatching oemAttempt.getOrThrow()

        // 路径 B：回退至原始 Vendor NCI 寄存器直写（先完整快照原机参数以便无损恢复移动支付！）
        withPausedPollingBestEffort(adapter) {
            if (!prefs.getBoolean("raw_restore_pending", false)) {
                val snap = sendGetConfig(adapter, RawNciProtocolCodec.SNAPSHOT_PARAM_IDS)
                saveSnapshotToPrefs(snap)
            }
            val setParams = listOf(
                RawNciProtocolCodec.PARAM_NFCC_CONFIG_CONTROL to byteArrayOf(0x00),
                RawNciProtocolCodec.PARAM_LA_BIT_FRAME_SDD to byteArrayOf(profile.bitFrameSdd),
                RawNciProtocolCodec.PARAM_LA_PLATFORM_CONFIG to byteArrayOf(profile.platformConfig),
                RawNciProtocolCodec.PARAM_LA_SEL_INFO to byteArrayOf(selInfo),
                RawNciProtocolCodec.PARAM_LA_NFCID1 to uidBytes,
                RawNciProtocolCodec.PARAM_LI_A_RATS_TB1 to byteArrayOf(profile.ratsTb1)
            )
            sendSetConfig(adapter, setParams)
        }
        prefs.edit().putString("active_backend", "raw").apply()
        EmulationActiveTier.ANDROID15_RAW_VENDOR_NCI
    }

    /** 停用免 Root 模拟并 100% 还原原机 NCI 快照参数（保障 Google Pay / 银联云闪付恢复如初） */
    fun deactivateAndRestoreNoRootUid(): Result<String> = runCatching {
        val adapter = context.getSystemService(NfcManager::class.java)?.defaultAdapter
            ?: error("设备无 NFC 控制器")
        val backend = prefs.getString("active_backend", null)

        if (backend == "oem") {
            withPausedPollingBestEffort(adapter) {
                invokeOemEmulate(adapter, false, 0, 0, 0, ByteArray(0), 0)
            }
            prefs.edit().remove("active_backend").apply()
            return@runCatching "已停用 OEM 卡片模拟并恢复系统默认 NFC 状态"
        }

        if (backend == "raw" || prefs.getBoolean("raw_restore_pending", false)) {
            val snap = loadSnapshotFromPrefs()
            withPausedPollingBestEffort(adapter) {
                if (snap.isNotEmpty()) {
                    sendSetConfig(adapter, snap.entries.map { it.key to it.value })
                } else {
                    sendSetConfig(
                        adapter,
                        listOf(
                            RawNciProtocolCodec.PARAM_NFCC_CONFIG_CONTROL to byteArrayOf(0x01),
                            RawNciProtocolCodec.PARAM_LA_NFCID1 to ByteArray(0)
                        )
                    )
                }
            }
            prefs.edit().remove("active_backend").remove("raw_snapshot").putBoolean("raw_restore_pending", false).apply()
            return@runCatching "已停用原始 NCI 模拟并无损还原原机全部射频快照参数"
        }
        "当前未处于免 Root NCI 模拟状态"
    }

    private fun invokeOemEmulate(
        adapter: NfcAdapter,
        enabled: Boolean,
        bitFrameSdd: Byte,
        platformConfig: Byte,
        selInfo: Byte,
        nfcid1: ByteArray,
        rats: Byte
    ) {
        val ext = findReflectMethod(NfcAdapter::class.java, "getNfcOemExtension").invoke(adapter)
            ?: error("当前固件未暴露 NfcOemExtension")
        val emulate = findReflectMethod(
            ext.javaClass,
            "emulateNfcTechnologyATag",
            Boolean::class.javaPrimitiveType!!,
            Byte::class.javaPrimitiveType!!,
            Byte::class.javaPrimitiveType!!,
            Byte::class.javaPrimitiveType!!,
            ByteArray::class.java,
            Byte::class.javaPrimitiveType!!,
            ByteArray::class.java
        )
        val status = emulate.invoke(ext, enabled, bitFrameSdd, platformConfig, selInfo, nfcid1.copyOf(), rats, null) as? Int
        require(status == 0) { "NfcOemExtension 返回非零状态码: $status" }
    }

    private fun sendGetConfig(adapter: NfcAdapter, ids: List<Int>): Map<Int, ByteArray> {
        val req = byteArrayOf(ids.size.toByte()) + ids.map { it.toByte() }.toByteArray()
        val resp = transceiveRawNci(adapter, RawNciProtocolCodec.OID_CORE_GET_CONFIG, req)
        return RawNciProtocolCodec.decodeCoreGetConfigResponse(resp).getOrThrow()
    }

    private fun sendSetConfig(adapter: NfcAdapter, params: List<Pair<Int, ByteArray>>) {
        val payload = RawNciProtocolCodec.encodeCoreSetConfigPayload(params)
        val resp = transceiveRawNci(adapter, RawNciProtocolCodec.OID_CORE_SET_CONFIG, payload)
        val status = resp.firstOrNull()?.toInt()?.and(0xFF) ?: -1
        require(status == 0) { "NCI CORE_SET_CONFIG 被控制器拒绝 (Status=0x${"%02X".format(status)})" }
    }

    private fun transceiveRawNci(adapter: NfcAdapter, oid: Int, payload: ByteArray): ByteArray {
        val cbType = Class.forName("android.nfc.NfcAdapter\$NfcVendorNciCallback")
        val reg = findReflectMethod(NfcAdapter::class.java, "registerNfcVendorNciCallback", Executor::class.java, cbType)
        val unreg = findReflectMethod(NfcAdapter::class.java, "unregisterNfcVendorNciCallback", cbType)
        val send = findReflectMethod(
            NfcAdapter::class.java,
            "sendVendorNciMessage",
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            ByteArray::class.java
        )
        val respRef = AtomicReference<ByteArray>()
        val latch = CountDownLatch(1)
        val callback = Proxy.newProxyInstance(cbType.classLoader, arrayOf(cbType)) { proxy, method, args ->
            when (method.name) {
                "onVendorNciResponse" -> {
                    val gid = args?.getOrNull(0) as? Int
                    val rOid = args?.getOrNull(1) as? Int
                    val data = args?.getOrNull(2) as? ByteArray
                    if (gid == RawNciProtocolCodec.CORE_GROUP && rOid == oid && data != null) {
                        respRef.set(data.copyOf())
                        latch.countDown()
                    }
                    null
                }
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "NFCToolboxVendorNciCallback"
                else -> null
            }
        }
        reg.invoke(adapter, Executor { it.run() }, callback)
        try {
            val rc = send.invoke(adapter, RawNciProtocolCodec.MSG_TYPE_CMD, RawNciProtocolCodec.CORE_GROUP, oid, payload) as? Int
            require(rc == 0) { "sendVendorNciMessage 框架返回错误码: $rc" }
            require(latch.await(4, TimeUnit.SECONDS)) { "等待 NCI 控制器响应超时" }
            return respRef.get() ?: error("NCI 响应为空")
        } finally {
            runCatching { unreg.invoke(adapter, callback) }
        }
    }

    private fun <T> withPausedPollingBestEffort(adapter: NfcAdapter, block: () -> T): T {
        var resumeFn: (() -> Unit)? = null
        runCatching {
            val ext = findReflectMethod(NfcAdapter::class.java, "getNfcOemExtension").invoke(adapter)
            if (ext != null) {
                val pause = findReflectMethod(ext.javaClass, "pausePolling", Long::class.javaPrimitiveType!!)
                val resume = findReflectMethod(ext.javaClass, "resumePolling")
                pause.invoke(ext, 15_000L)
                resumeFn = { runCatching { resume.invoke(ext) } }
            }
        }
        if (resumeFn == null) {
            val act = foregroundActivityRef.get()
            if (act != null && Build.VERSION.SDK_INT >= 35) {
                runCatching {
                    val set = findReflectMethod(NfcAdapter::class.java, "setDiscoveryTechnology", Activity::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
                    val reset = findReflectMethod(NfcAdapter::class.java, "resetDiscoveryTechnology", Activity::class.java)
                    set.invoke(adapter, act, 0, 0)
                    resumeFn = { runCatching { reset.invoke(adapter, act) } }
                }
            }
        }
        return try {
            block()
        } finally {
            Thread.sleep(150)
            resumeFn?.invoke()
        }
    }

    private fun saveSnapshotToPrefs(map: Map<Int, ByteArray>) {
        val encoded = map.entries.joinToString(";") { "${"%02X".format(it.key)}=${it.value.toHexString()}" }
        prefs.edit().putString("raw_snapshot", encoded).putBoolean("raw_restore_pending", true).commit()
    }

    private fun loadSnapshotFromPrefs(): Map<Int, ByteArray> {
        val raw = prefs.getString("raw_snapshot", null) ?: return emptyMap()
        return raw.split(";").filter { it.contains("=") }.associate { entry ->
            val (k, v) = entry.split("=", limit = 2)
            k.toInt(16) to if (v.isEmpty()) ByteArray(0) else v.hexToByteArray()
        }
    }

    private fun findReflectMethod(cls: Class<*>, name: String, vararg types: Class<*>): Method {
        var cur: Class<*>? = cls
        while (cur != null) {
            runCatching { return cur.getDeclaredMethod(name, *types).apply { isAccessible = true } }
            cur = cur.superclass
        }
        return cls.getMethod(name, *types)
    }
}
