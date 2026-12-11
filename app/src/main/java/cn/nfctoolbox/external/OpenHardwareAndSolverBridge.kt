package cn.nfctoolbox.external

import cn.nfctoolbox.core.HexUtils
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * 用户完全自主配置的自定义外接硬件描述档 (`UserCustomReaderProfile`)：
 * 遵循「不设限、不锁死内置列表」原则——用户可针对任意未收录的第三方改版读卡器/变色龙/蓝牙模块，
 * 自由配置 USB VID:PID、串口波特率、BLE 自定义 Service/TX/RX UUID、底层协议族、卡槽数量与初始化指令！
 */
@Serializable
data class UserCustomReaderProfile(
    val profileId: String,
    val displayName: String,
    val protocolFamily: ExternalProtocolFamily = ExternalProtocolFamily.PN532_HSU_UART,
    val preferredTransport: ExternalTransportType = ExternalTransportType.USB_OTG_SERIAL,
    val usbVendorId: Int? = null,
    val usbProductId: Int? = null,
    val serialBaudRate: Int = 115200,
    val bluetoothNamePattern: String = "",
    val customBleServiceUuid: String = "",
    val customBleWriteCharUuid: String = "",
    val customBleNotifyCharUuid: String = "",
    val maxHfSlots: Int = 8,
    val maxLfSlots: Int = 8,
    val supportsLfId: Boolean = true,
    val supportsGen1aBackdoor: Boolean = true,
    val customInitHexFrame: String = ""
)

/**
 * 面向外部算密工具 / 用户脚本 / 本地服务 / 插件的标准化开放数据包 (`ExternalSolverRequestBundle`)：
 * 遵循「本软件不内置任何密钥与破解算法，但绝不封锁数据流转与外部工具协同」原则：
 * 将外接设备（如 GP3 / Chameleon Ultra / 熊猫 / 532）采集到的读卡头认证日志 (`nt/nr/ar`) 或固件原始挑战帧无损打包导出，
 * 并允许外部算密组件把恢复出的 6 字节密钥无缝导回用户密钥本！
 */
@Serializable
data class ExternalSolverRequestBundle(
    val requestType: String, // "MFKEY32_DETECTION_LOGS" | "RAW_FIRMWARE_ACQUIRE"
    val uidHex: String,
    val prngStatusNote: String = "",
    val detectionEntries: List<ReaderAuthDetectionEntry> = emptyList(),
    val rawFirmwareCmdId: Int? = null,
    val rawFirmwarePayloadHex: String = ""
)

@Serializable
data class ExternalSolverResponseBundle(
    val recoveredKeysHex: List<String> = emptyList(),
    val sectorKeyMap: Map<Int, String> = emptyMap(),
    val solverMessage: String = ""
)

/** 进程内可插拔外部密钥求解器回调接口（默认不内置实现，完全向第三方模块或用户自定义脚本开放注册） */
fun interface ExternalKeySolverPlugin {
    suspend fun solve(request: ExternalSolverRequestBundle): ExternalSolverResponseBundle
}

/**
 * 开放算密桥接与侦测数据无损互导中心 (`ExternalKeyRecoveryBridge`)
 */
object ExternalKeyRecoveryBridge {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile
    var registeredPlugin: ExternalKeySolverPlugin? = null

    /** 用户自主配置的外部算密服务地址（如本地 Termux `http://127.0.0.1:8787/solve` 或自建局域网算密节点；默认为空，绝不连任何内置第三方服务器！） */
    @Volatile
    var userConfiguredSolverEndpointUrl: String = ""

    /**
     * 导出为通用 Flipper Zero / MTools / 开源 mfkey32 工具直接可读的标准 `.mfkey32.log` 文本格式：
     * 每行格式：`Sec X key A/B cuid XXXXXXXX nt0 XXXXXXXX nr0 XXXXXXXX ar0 XXXXXXXX ...`
     */
    fun exportDetectionLogsAsMfkey32Text(entries: List<ReaderAuthDetectionEntry>): String {
        if (entries.isEmpty()) return ""
        return buildString {
            // 按 (uid, sector, isKeyB) 分组配对双次或单次挑战记录
            val grouped = entries.groupBy { Triple(it.uidHex.uppercase(), it.sectorNumber, it.isKeyB) }
            for ((keyTriple, list) in grouped) {
                val (uid, sec, isKeyB) = keyTriple
                val keyType = if (isKeyB) "B" else "A"
                if (list.size >= 2) {
                    val e0 = list[0]
                    val e1 = list[1]
                    appendLine(
                        "Sec $sec key $keyType cuid $uid " +
                            "nt0 ${e0.tagChallengeNtHex} nr0 ${e0.readerNonceNrHex} ar0 ${e0.readerResponseArHex} " +
                            "nt1 ${e1.tagChallengeNtHex} nr1 ${e1.readerNonceNrHex} ar1 ${e1.readerResponseArHex}"
                    )
                } else {
                    val e0 = list[0]
                    appendLine(
                        "Sec $sec key $keyType cuid $uid " +
                            "nt0 ${e0.tagChallengeNtHex} nr0 ${e0.readerNonceNrHex} ar0 ${e0.readerResponseArHex}"
                    )
                }
            }
        }.trimEnd()
    }

    /** 导出为开放标准 JSON 请求包，供任意外部工具 / Intent / 脚本消费 */
    fun exportBundleAsJson(bundle: ExternalSolverRequestBundle): String =
        json.encodeToString(bundle)

    /** 从任意外部工具回传的文本 / JSON 中自动提取所有合法的 6 字节 (12位Hex) 密钥，零格式封锁 */
    fun parseRecoveredKeysFromExternalOutput(rawOutput: String): List<String> {
        val trimmed = rawOutput.trim()
        if (trimmed.isEmpty()) return emptyList()
        // 1. 优先尝试按标准 ExternalSolverResponseBundle JSON 解析
        runCatching {
            val parsed = json.decodeFromString<ExternalSolverResponseBundle>(trimmed)
            val all = (parsed.recoveredKeysHex + parsed.sectorKeyMap.values)
                .map { it.trim().uppercase() }
                .filter { HexUtils.isValidHex(it, 6) }
                .distinct()
            if (all.isNotEmpty()) return all
        }
        // 2. 兼容任意命令行 / 剪贴板 / 纯文本输出：正则提取全部独立的 12 位十六进制密钥串
        return Regex("(?<![0-9A-Fa-f])[0-9A-Fa-f]{12}(?![0-9A-Fa-f])")
            .findAll(trimmed)
            .map { it.value.uppercase() }
            .distinct()
            .toList()
    }

    /**
     * 将侦测包转发给「用户自行注册的插件」或「用户自行填写的本地/局域网 HTTP 算密端点」：
     * 本项目自身不内置任何破解代码，也不向任何未由用户主动配置的URL发包。
     */
    suspend fun dispatchToUserConfiguredSolver(request: ExternalSolverRequestBundle): Result<List<String>> = runCatching {
        registeredPlugin?.let { plugin ->
            val resp = plugin.solve(request)
            return@runCatching (resp.recoveredKeysHex + resp.sectorKeyMap.values)
                .map { it.trim().uppercase() }
                .filter { HexUtils.isValidHex(it, 6) }
                .distinct()
        }

        val endpoint = userConfiguredSolverEndpointUrl.trim()
        require(endpoint.isNotEmpty()) {
            "当前未配置外部算密服务地址或插件（您可先导出 .mfkey32.log / JSON 交由外部工具处理后再导回密钥，或在设置中配置您自己的本地算密端点）"
        }

        val payload = json.encodeToString(request)
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 30000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.readText().orEmpty()
            require(code in 200..299) { "外部算密端点返回 HTTP $code: ${body.take(160)}" }
            parseRecoveredKeysFromExternalOutput(body)
        } finally {
            conn.disconnect()
        }
    }
}
