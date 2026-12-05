package cn.nfctoolbox.cardops

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.model.MifareCardDump
import cn.nfctoolbox.model.TagFamily
import cn.nfctoolbox.model.TagInspectionReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
data class DeviceLoadSnapshot(
    val cpuCores: Int,
    val availableRamMb: Long,
    val totalRamMb: Long,
    val isLowMemory: Boolean,
    val thermalStatusLevel: Int,
    val thermalDescriptionZh: String,
    val isPowerSaveMode: Boolean,
    val recommendedWorkerThreads: Int,
    val recommendedRfCooldownMs: Long,
    val loadAdviceZh: String
)

@Serializable
data class KeyScanTuningConfig(
    val workerThreads: Int = 4,
    val rfAttemptCooldownMs: Long = 2L,
    val autoThrottleOnHighLoad: Boolean = true
)

@Serializable
data class MultiSectorEmulationAssessment(
    val canCloneAllSectorsToPhysicalCuidOrBand: Boolean,
    val canPhoneEmulateUidDirectly: Boolean,
    val canPhoneEmulateEncryptedM1SectorsDirectly: Boolean,
    val encryptedSectorCount: Int,
    val explanationZh: String
)

/**
 * 1. 本机负载/温控负压实时监测与多线程调度调优器 (`DeviceLoadAndConcurrencyGovernor`)：
 *    - 绝不内置任何破解密码词库（严守合规红线），仅针对**用户自行导入的合法密钥文件**提供多线程并发分片清洗、去重与校验；
 *    - 实时检测手机 CPU 核心数、剩余可用内存、Android 系统温控等级 (`ThermalStatus`) 与省电状态，动态评估本机负压上限，并允许用户手动调整并发工作线程数与射频冷却间隔（防止高频认证打挂系统 `com.android.nfc` 守护进程！）。
 * 2. Mifare Classic 指定多扇区按需读写与多扇区模拟可行性评估器。
 */
class DeviceLoadAndConcurrencyGovernor {

    private val _tuningConfig = MutableStateFlow(
        KeyScanTuningConfig(
            workerThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6),
            rfAttemptCooldownMs = 2L,
            autoThrottleOnHighLoad = true
        )
    )
    val tuningConfig: StateFlow<KeyScanTuningConfig> = _tuningConfig

    fun updateTuningConfig(workerThreads: Int, rfAttemptCooldownMs: Long, autoThrottleOnHighLoad: Boolean = true) {
        // 不设死人为窄上限：允许用户根据自身设备与外接硬件性能自由配置并发线程数与冷却间隔
        _tuningConfig.value = KeyScanTuningConfig(
            workerThreads = workerThreads.coerceAtLeast(1),
            rfAttemptCooldownMs = rfAttemptCooldownMs.coerceAtLeast(0L),
            autoThrottleOnHighLoad = autoThrottleOnHighLoad
        )
    }

    /** 采集本机当前 CPU、内存与温控负压快照，并计算推荐线程数与射频节流间隔 */
    fun sampleDeviceLoad(context: Context?): DeviceLoadSnapshot {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        var availMb = 512L
        var totalMb = 4096L
        var lowMem = false
        var thermalLevel = 0
        var powerSave = false

        if (context != null) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                if (am != null) {
                    val mi = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(mi)
                    availMb = mi.availMem / (1024 * 1024)
                    totalMb = mi.totalMem / (1024 * 1024)
                    lowMem = mi.lowMemory
                }
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm != null) {
                    powerSave = pm.isPowerSaveMode
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        thermalLevel = pm.currentThermalStatus
                    }
                }
            }
        } else {
            val rt = Runtime.getRuntime()
            availMb = (rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())) / (1024 * 1024)
            totalMb = rt.maxMemory() / (1024 * 1024)
        }

        val thermalZh = when (thermalLevel) {
            0 -> "正常无温控 (NONE)"
            1 -> "轻微温升 (LIGHT)"
            2 -> "中度发热降频 (MODERATE)"
            3 -> "严重发热限频 (SEVERE)"
            else -> "高温负压保护 (CRITICAL/EMERGENCY)"
        }

        val underStress = lowMem || thermalLevel >= 2 || powerSave || availMb < 200
        val recThreads = if (underStress) (cores / 2).coerceIn(1, 2) else (cores - 1).coerceIn(2, 8)
        val recCooldown = when {
            thermalLevel >= 3 || lowMem -> 12L
            thermalLevel == 2 || powerSave -> 6L
            else -> 1L
        }

        return DeviceLoadSnapshot(
            cpuCores = cores,
            availableRamMb = availMb,
            totalRamMb = totalMb,
            isLowMemory = lowMem,
            thermalStatusLevel = thermalLevel,
            thermalDescriptionZh = thermalZh,
            isPowerSaveMode = powerSave,
            recommendedWorkerThreads = recThreads,
            recommendedRfCooldownMs = recCooldown,
            loadAdviceZh = if (underStress) {
                "检测到本机处于温控/低内存/省电负压状态，已自动建议降并发至 $recThreads 线程并增加 ${recCooldown}ms 射频保护间隔，避免 NFC 服务过载重启。"
            } else {
                "本机负载充裕（$cores 核 / 可用内存 ${availMb}MB），可安全开启 $recThreads 线程并发预处理及高速扇区扫描。"
            }
        )
    }

    /**
     * 多线程并发分片解析与去重用户自主导入的大体积密钥文本（如数万行用户自备测试密钥文件）：
     * 根据当前配置的 `workerThreads` 与本机负压状态自动分配协程并行度！
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    suspend fun parseUserKeyStreamParallel(
        rawContent: String,
        context: Context? = null
    ): List<String> = coroutineScope {
        val lines = rawContent.lines()
        if (lines.size < 500) {
            return@coroutineScope DumpAndKeyCodec.parseKeyDictionaryText(rawContent)
        }
        val cfg = _tuningConfig.value
        val effectiveThreads = if (cfg.autoThrottleOnHighLoad) {
            minOf(cfg.workerThreads, sampleDeviceLoad(context).recommendedWorkerThreads)
        } else cfg.workerThreads

        val dispatcher = Dispatchers.Default.limitedParallelism(effectiveThreads.coerceAtLeast(1))
        val chunkSize = ((lines.size + effectiveThreads - 1) / effectiveThreads).coerceAtLeast(100)

        lines.chunked(chunkSize).map { chunk ->
            async(dispatcher) {
                chunk.asSequence()
                    .map { it.substringBefore('#').substringBefore("//").trim().uppercase() }
                    .filter { HexUtils.isValidHex(it, 6) }
                    .toSet()
            }
        }.awaitAll()
            .flatten()
            .distinct()
    }

    /**
     * 针对用户提问「是否支持多扇区模拟？」给出毫不含糊的硬件级真实能力评估报告：
     * - 实体写入克隆：支持全扇区或任意指定多扇区读写（CUID 白卡 / 智能手环空白卡 / Flipper / 变色龙）；
     * - 手机直接射频模拟：准确区分纯 UID 多空扇区门禁卡 vs 含非零加密业务扇区 M1 卡！
     */
    fun assessMultiSectorEmulation(report: TagInspectionReport, dump: MifareCardDump? = null): MultiSectorEmulationAssessment {
        val isM1 = report.tagFamily in setOf(TagFamily.MIFARE_CLASSIC_MINI, TagFamily.MIFARE_CLASSIC_1K, TagFamily.MIFARE_CLASSIC_4K)
        if (!isM1) {
            return MultiSectorEmulationAssessment(
                canCloneAllSectorsToPhysicalCuidOrBand = report.isReadable,
                canPhoneEmulateUidDirectly = report.uidByteLength in setOf(4, 7, 10),
                canPhoneEmulateEncryptedM1SectorsDirectly = false,
                encryptedSectorCount = 0,
                explanationZh = "当前为 ${report.cardModelDetailZh}：支持手机直接模拟 UID + Type-4 NDEF 多记录载荷。"
            )
        }

        val nonEmptyCustomSectors = dump?.sectors?.count { sec ->
            sec.blocks.dropLast(1).withIndex().any { (bIdx, hex) ->
                !(sec.sectorIndex == 0 && bIdx == 0) && hex != null && hex.any { it != '0' }
            }
        } ?: report.sectorAuthSummaries.count { it.protectedByCustomKey || !it.readable }

        return if (nonEmptyCustomSectors == 0) {
            MultiSectorEmulationAssessment(
                canCloneAllSectorsToPhysicalCuidOrBand = true,
                canPhoneEmulateUidDirectly = true,
                canPhoneEmulateEncryptedM1SectorsDirectly = false,
                encryptedSectorCount = 0,
                explanationZh = "该 M1 卡全部 16/40 个扇区无加密业务数据（纯卡号门禁）！本机可直接通过「实时模拟 (Android 15+ 免Root / Root)」完美替代原卡刷门禁，也支持写入 CUID 卡或手环。"
            )
        } else {
            MultiSectorEmulationAssessment(
                canCloneAllSectorsToPhysicalCuidOrBand = true,
                canPhoneEmulateUidDirectly = true,
                canPhoneEmulateEncryptedM1SectorsDirectly = false,
                encryptedSectorCount = nonEmptyCustomSectors,
                explanationZh = "检测到 $nonEmptyCustomSectors 个含业务数据/私有密钥的扇区：本工具支持【连接外接变色龙 / Chameleon Ultra / 熊猫🐼3代Pro / 熊猫🐼3代Ultra 一键烧录硬件卡槽实现 100% 全扇区加密模拟】，或【多扇区全部/按需写入 CUID 白卡/手环】；而单靠手机内置 NFC 芯片受物理架构限制仅能无线模拟其 UID 卡号与 NDEF。"
            )
        }
    }
}
