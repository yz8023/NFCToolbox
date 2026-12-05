package cn.nfctoolbox.root

import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

enum class RootAccessState(val descriptionZh: String) {
    GRANTED_MAGISK("已获取 Root 权限（检测到 Magisk 环境，支持 Systemless 无损模拟）"),
    GRANTED_KSU_OR_APATCH("已获取 Root 权限（检测到 KernelSU / APatch 环境，支持模块叠加模拟）"),
    GRANTED_GENERIC("已获取标准 su Root 权限（支持临时 Bind-Mount 模拟）"),
    NON_ROOT_FALLBACK("未开启或设备无 Root 权限（已自动降级为标准 Android NFC 全读写模式）")
}

data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String) {
    val isSuccess: Boolean get() = exitCode == 0
}

interface ShellRunner {
    suspend fun runSu(command: String, timeoutSec: Long = 8): ShellResult
}

class ProcessSuShellRunner : ShellRunner {
    override suspend fun runSu(command: String, timeoutSec: Long): ShellResult = withContext(Dispatchers.IO) {
        runCatching {
            val proc = ProcessBuilder("su", "-c", command).start()
            val finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return@runCatching ShellResult(-1, "", "Root 命令执行超时")
            }
            val out = proc.inputStream.bufferedReader().readText().trim()
            val err = proc.errorStream.bufferedReader().readText().trim()
            ShellResult(proc.exitValue(), out, err)
        }.getOrElse { e ->
            ShellResult(-2, "", e.message ?: "无法调用 su（非 Root 设备）")
        }
    }
}

/**
 * 纯函数式 NCI 配置文件解析与修补器（支持高通/NXP/ST/博通的 libnfc-nci.conf 与 libnfc-nxp.conf）
 * 修改 NCI Core Set Config 中的 LA_NFCID1 (Tag 0x33) 与 LA_SEL_INFO SAK (Tag 0x32)
 */
object NfcConfigPatcher {

    val CANDIDATE_CONFIG_PATHS = listOf(
        "/vendor/etc/libnfc-nci.conf",
        "/vendor/etc/libnfc-nxp.conf",
        "/system/vendor/etc/libnfc-nci.conf",
        "/odm/etc/libnfc-nci.conf",
        "/system/etc/libnfc-nci.conf",
        "/etc/libnfc-nci.conf"
    )

    fun patchNfcConfigWithCustomUid(originalConfigContent: String, uidHex: String, sakByte: Int = 0x08): String {
        val cleanUid = uidHex.replace(Regex("[:\\s\\-]"), "").uppercase()
        require(cleanUid.length in setOf(8, 14, 20) && HexUtils.isValidHex(cleanUid)) {
            "门禁模拟 UID 必须为 4 字节(8位Hex)、7 字节(14位Hex) 或 10 字节(20位Hex)"
        }
        val uidBytes = cleanUid.hexToByteArray()
        // NCI TLV: 0x33 (LA_NFCID1), Len, UID... + 0x32 (LA_SEL_INFO), 0x01, SAK
        val nciTlvBytes = byteArrayOf(0x33, uidBytes.size.toByte()) + uidBytes +
            byteArrayOf(0x32, 0x01, (sakByte and 0xFF).toByte())
        val hexBlock = nciTlvBytes.joinToString(", ") { "0x%02X".format(it.toInt() and 0xFF) }

        val cleanedLines = originalConfigContent.lineSequence()
            .filterNot { it.trim().startsWith("# [NFCToolbox-UID-Patch]") }
            .toMutableList()

        // 移除已有同名覆盖块避免冲突，在末尾追加标准 NCI 启动配置覆盖段
        val patchFooter = buildString {
            appendLine()
            appendLine("# [NFCToolbox-UID-Patch] Custom UID=${uidBytes.toHexString(":")} SAK=${"%02X".format(sakByte)}")
            appendLine("NFA_DM_START_UP_CFG={${nciTlvBytes.size}: $hexBlock}")
            appendLine("DEFAULT_SYS_CODE_ROUTE=0x00")
            appendLine("DEFAULT_AID_ROUTE=0x00")
        }
        return cleanedLines.joinToString("\n") + patchFooter
    }
}

/**
 * 全套 Root 能力管理器（含无 Root 自动安全降级、门禁卡 UID 模拟、系统服务控制、NCI 实时抓包）
 */
class RootNfcManager(
    private val shell: ShellRunner = ProcessSuShellRunner()
) {
    private val _rootState = MutableStateFlow(RootAccessState.NON_ROOT_FALLBACK)
    val rootState: StateFlow<RootAccessState> = _rootState

    private val _nciLogs = MutableStateFlow<List<String>>(emptyList())
    val nciLogs: StateFlow<List<String>> = _nciLogs

    private val magiskModuleDir = "/data/adb/modules/nfctoolbox_uid_emulation"

    /** 检测 Root 权限与框架环境；若无 Root 不抛异常，自动切入 NON_ROOT_FALLBACK */
    suspend fun detectRootAndEnvironment(): RootAccessState {
        val idRes = shell.runSu("id")
        if (!idRes.isSuccess || !idRes.stdout.contains("uid=0")) {
            _rootState.value = RootAccessState.NON_ROOT_FALLBACK
            return RootAccessState.NON_ROOT_FALLBACK
        }
        val envRes = shell.runSu("if [ -d /data/adb/modules ]; then if command -v magisk >/dev/null 2>&1; then echo MAGISK; else echo KSU; fi; else echo GENERIC; fi")
        val state = when (envRes.stdout.trim()) {
            "MAGISK" -> RootAccessState.GRANTED_MAGISK
            "KSU" -> RootAccessState.GRANTED_KSU_OR_APATCH
            else -> RootAccessState.GRANTED_GENERIC
        }
        _rootState.value = state
        return state
    }

    /** 定位当前手机实际生效的系统 NFC 配置文件路径 */
    suspend fun locateSystemNfcConfigPath(): String? {
        for (path in NfcConfigPatcher.CANDIDATE_CONFIG_PATHS) {
            if (File(path).exists()) return path
            val check = shell.runSu("[ -f '$path' ] && echo FOUND")
            if (check.stdout.contains("FOUND")) return path
        }
        return null
    }

    /**
     * Root 门禁卡 UID 模拟一键部署：
     * 1) 自动备份原系统配置至 /data/local/tmp/nfctoolbox_nfc_orig.bak
     * 2) 生成修补后的配置，优先创建 Systemless 模块叠加 + 立即执行临时 mount --bind 无需重启整机立刻生效
     * 3) 自动软重启系统 NFC 服务使新 UID 立即广播
     */
    suspend fun applyRootUidEmulation(uidHex: String, sakByte: Int = 0x08, persistSystemlessModule: Boolean = true): Result<String> = runCatching {
        val state = detectRootAndEnvironment()
        require(state != RootAccessState.NON_ROOT_FALLBACK) {
            "当前设备未授予 Root 权限，无法修改底层射频 UID（您仍可使用 CUID 实体白卡写入功能）"
        }
        val targetPath = locateSystemNfcConfigPath() ?: error("未在系统中找到 libnfc-nci.conf / libnfc-nxp.conf")
        val backupPath = "/data/local/tmp/nfctoolbox_nfc_orig.bak"

        // 首次备份原始配置（若已挂载过则优先读原始备份防叠加污染）
        shell.runSu("[ -f '$backupPath' ] || cp '$targetPath' '$backupPath'")
        val origRead = shell.runSu("cat '$backupPath'")
        require(origRead.isSuccess && origRead.stdout.isNotBlank()) { "读取系统 NFC 配置文件失败：${origRead.stderr}" }

        val patched = NfcConfigPatcher.patchNfcConfigWithCustomUid(origRead.stdout, uidHex, sakByte)
        val stageFile = "/data/local/tmp/nfctoolbox_patched.conf"
        // 使用 EOF 原生写入临时文件避免转义风险
        val writeRes = shell.runSu("cat << 'NFCTOOLBOX_EOF' > '$stageFile'\n$patched\nNFCTOOLBOX_EOF\nchmod 644 '$stageFile'")
        require(writeRes.isSuccess) { "写入临时修补配置失败：${writeRes.stderr}" }

        // 立即通过 bind mount 覆盖当前运行态文件（不破坏 EROFS 只读 /vendor 分区）
        shell.runSu("umount '$targetPath' 2>/dev/null || true; mount -o bind '$stageFile' '$targetPath'")

        // 若为 Magisk / KernelSU 环境且开启持久化，同步写入 Systemless 模块目录
        if (persistSystemlessModule && (state == RootAccessState.GRANTED_MAGISK || state == RootAccessState.GRANTED_KSU_OR_APATCH)) {
            val relOverlayPath = if (targetPath.startsWith("/vendor/")) "/system$targetPath" else targetPath
            val moduleFile = "$magiskModuleDir$relOverlayPath"
            val moduleParent = moduleFile.substringBeforeLast('/')
            val prop = """
                id=nfctoolbox_uid_emulation
                name=NFC 万能工具箱 UID 模拟覆盖模块
                version=v1.0
                versionCode=1
                author=NFCToolbox
                description=Systemless NFC UID/SAK Emulation ($uidHex)
            """.trimIndent()
            shell.runSu(
                "mkdir -p '$moduleParent' && cp '$stageFile' '$moduleFile' && chmod 644 '$moduleFile' && " +
                "cat << 'PROP_EOF' > '$magiskModuleDir/module.prop'\n$prop\nPROP_EOF"
            )
        }

        restartNfcSystemService().getOrThrow()
        "Root 模拟已激活：当前模拟 UID=$uidHex (SAK=${"%02X".format(sakByte)})，NFC 服务已完成重载"
    }

    /** 一键还原系统默认 NFC 配置并卸载挂载/模块 */
    suspend fun restoreOriginalNfcConfig(): Result<String> = runCatching {
        val state = detectRootAndEnvironment()
        require(state != RootAccessState.NON_ROOT_FALLBACK) { "未获取 Root 权限" }
        val targetPath = locateSystemNfcConfigPath()
        if (targetPath != null) {
            shell.runSu("umount '$targetPath' 2>/dev/null || true")
        }
        shell.runSu("rm -rf '$magiskModuleDir' '/data/local/tmp/nfctoolbox_patched.conf'")
        restartNfcSystemService().getOrThrow()
        "已完整恢复系统原始 NFC 射频配置并重载服务"
    }

    /** Root 控制重启系统 NFC 服务栈 */
    suspend fun restartNfcSystemService(hardKillDaemon: Boolean = false): Result<Unit> = runCatching {
        val cmd = if (hardKillDaemon) {
            "svc nfc disable; killall com.android.nfc 2>/dev/null || pkill -f android.hardware.nfc 2>/dev/null || true; sleep 1; svc nfc enable"
        } else {
            "svc nfc disable && sleep 1 && svc nfc enable"
        }
        val res = shell.runSu(cmd, timeoutSec = 12)
        require(res.isSuccess) { "重启 NFC 服务失败：${res.stderr}" }
    }

    /** Root 抓取底层 NCI 控制器与 NfcService 调试报文快照 */
    suspend fun captureNciDebugSnapshot(maxLines: Int = 150): Result<List<String>> = runCatching {
        val res = shell.runSu(
            "logcat -d -t $maxLines | grep -iE 'NfcService|NxpHal|StNfcHal|libnfc_nci|BrcmNfc|HostEmulation' || dumpsys nfc | head -n 80"
        )
        val lines = res.stdout.lines().filter { it.isNotBlank() }
        _nciLogs.value = lines
        lines
    }

    /**
     * 四级渐进式「读完即刻实时模拟 (`Instant Live Emulate`)」协调入口：
     * 1) 若当前设备为 Android 15+ 且已通过 Shizuku/ADB 授予 WRITE_SECURE_SETTINGS -> 毫秒级免 Root 实时模拟原卡 UID（优先 OEM 扩展，回退原始 NCI 并自动备份原机射频快照）；
     * 2) 若当前设备已获取 Root (Magisk/KSU/su) -> 自动挂载 libnfc 配置模拟原卡 UID + SAK；
     * 3) 同时若原卡包含 NDEF 数据（名片/支付宝小蓝环/音乐唱片/游戏启动），同步装载至本机 HCE Type-4 实时广播！
     */
    suspend fun instantEmulateInspectedCard(
        report: cn.nfctoolbox.model.TagInspectionReport,
        noRootEngine: NoRootUidEmulationEngine?,
        unrestrictedMode: Boolean = cn.nfctoolbox.protocol.TransitWriteSafetyGuard.globalUnrestrictedExpertMode
    ): Result<Pair<EmulationActiveTier, String>> = runCatching {
        if (!unrestrictedMode) {
            require(
                report.transitCardInfo == null &&
                    report.tagFamily != cn.nfctoolbox.model.TagFamily.CHINA_TRANSIT_CPU &&
                    report.tagFamily != cn.nfctoolbox.model.TagFamily.CHINA_BANK_UPAY
            ) {
                "防误操作保护：检测到交通/金融应用标识（如确为自有复合测试卡需强制广播 UID，可在设置中开启无限制专家模式）"
            }
        }

        // 1. 同步装载 NDEF 应用层数据至 HCE 服务（若有）
        if (report.ndefRecords.isNotEmpty()) {
            CardEmulationHceService.emulatedNdefPayload =
                cn.nfctoolbox.protocol.NdefCodec.encodeModelsToNdefBytes(report.ndefRecords)
            CardEmulationHceService.allowExternalWrite = false
        }

        val cleanUid = report.uidHex.replace(":", "").uppercase()
        val sakInt = report.sakHex?.toIntOrNull(16) ?: 0x08

        // 2. 优先尝试免 Root Android 15+ 实时模拟（无需重启 NFC 守护进程，毫秒级生效！）
        if (noRootEngine != null && cleanUid.length in setOf(8, 14, 20)) {
            if (!noRootEngine.hasWriteSecureSettingsPermission()) {
                noRootEngine.tryAutoGrantWriteSecureSettings()
            }
            if (noRootEngine.hasWriteSecureSettingsPermission()) {
                val tierRes = noRootEngine.activateNoRootUid(cleanUid, sakInt.toByte())
                if (tierRes.isSuccess) {
                    val tier = tierRes.getOrThrow()
                    return@runCatching tier to "实时模拟已激活（${tier.labelZh}）：当前广播 UID=${report.uidHex}" +
                        if (report.ndefRecords.isNotEmpty()) " + ${report.ndefRecords.size} 条 NDEF 记录" else ""
                }
            }
        }

        // 3. 回退尝试 Root libnfc 模拟
        if (cleanUid.length in setOf(8, 14, 20)) {
            val rootRes = applyRootUidEmulation(cleanUid, sakInt, persistSystemlessModule = false)
            if (rootRes.isSuccess) {
                return@runCatching EmulationActiveTier.ROOT_LIBNFC_CONF to rootRes.getOrThrow()
            }
        }

        // 4. 若既无 Android 15+ WRITE_SECURE_SETTINGS 也无 Root，则若含 NDEF 启用标准 HCE，否则提示一键授权方式
        if (report.ndefRecords.isNotEmpty()) {
            return@runCatching EmulationActiveTier.STANDARD_HCE_ONLY to
                "已启用免权限标准 HCE 模拟该卡的 ${report.ndefRecords.size} 条功能内容（注：固定门禁 UID 需 Android 15+ Shizuku 授权或 Root）"
        }

        val adbHint = noRootEngine?.getManualAdbGrantCommand() ?: "adb shell pm grant cn.nfctoolbox android.permission.WRITE_SECURE_SETTINGS"
        error("纯门禁 UID 模拟需要底层射频权限：Android 15+ 机型无需 Root，请通过 Shizuku 或执行 `$adbHint` 授权后即可实时模拟；Android 14 及以下机型需获取 Root 或使用本工具「写入 CUID 实体白卡」功能。")
    }
}

