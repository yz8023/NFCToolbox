package cn.nfctoolbox.presentation

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cn.nfctoolbox.AppContainer
import cn.nfctoolbox.cardops.*
import cn.nfctoolbox.core.AccessCardNumberCodec
import cn.nfctoolbox.core.CandidateUidMatch
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.core.UidFormatBreakdown
import cn.nfctoolbox.data.*
import cn.nfctoolbox.domain.*
import cn.nfctoolbox.external.*
import cn.nfctoolbox.model.*
import cn.nfctoolbox.nfc.LocalNfcControllerProfile
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.protocol.NdefCodec
import cn.nfctoolbox.protocol.Ntag424SdmAndUltralightCCrypto
import cn.nfctoolbox.protocol.Ntag424SdmVerifyResult
import cn.nfctoolbox.root.CardEmulationHceService
import cn.nfctoolbox.root.EmulationActiveTier
import cn.nfctoolbox.root.ExternalRfFieldReceiver
import cn.nfctoolbox.root.HceApduLogEntry
import cn.nfctoolbox.root.NearbyWifiItem
import cn.nfctoolbox.root.NfcQuickAppWidget
import cn.nfctoolbox.root.ProcessSuShellRunner
import cn.nfctoolbox.root.RfFieldEvent
import cn.nfctoolbox.root.RootWifiCredentialReader
import cn.nfctoolbox.root.SavedWifiCredential
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ListDensity
import com.zeroui.kit.theme.PaletteStyle
import com.zeroui.kit.theme.TopBarStyle
import com.zeroui.kit.theme.UiStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class ActiveTagMode {
    READ_INSPECT,
    WRITE_SINGLE_NDEF,
    WRITE_ASCII_MIRROR_URL,
    BATCH_WRITE,
    COPY_READ_SOURCE,
    COPY_WRITE_TARGET,
    FORMAT_BLANK_NDEF,
    ERASE_TAG_DATA,
    LOCK_READ_ONLY,
    SEAL_UFUID_CARD,
    NTAG_SET_PASSWORD,
    NTAG_CLEAR_PASSWORD,
    MIFARE_READ_DUMP,
    MIFARE_WRITE_DUMP,
    MIFARE_WRITE_UID_BLOCK0,
    MIFARE_DETECT_MAGIC_GENERATION,
    MIFARE_VALUE_BLOCK_OP,
    ROLLING_CODE_SNAPSHOT_BEFORE,
    ROLLING_CODE_COMPARE_AFTER,
    DESFIRE_INSPECT_APPS,
    NTAG_WRITE_RAW_BIN,
    ULTRALIGHT_C_3DES_AUTH,
    RF_STABILITY_BENCHMARK,
    WRITE_ALIPAY_TOUCH_TAG,
    READ_ALIPAY_BLUE_RING_TEMPLATE,
    GEN4_READ_CONFIG,
    GEN4_EXECUTE_GUI_CONFIG,
    UNIVERSAL_UID_CHANGER,
    CONTINUOUS_TAG_SCANNER
}

data class PendingValueBlockRequest(
    val sectorIndex: Int = 1,
    val blockInSector: Int = 0,
    val keyHex: String = "",
    val useKeyB: Boolean = true,
    val initNewValue: Int? = null,
    val deltaIncrement: Int = 0,
    val addressByte: Byte = 0x01
)

data class PendingNtagPasswordRequest(
    val password4Hex: String = "",
    val pack2Hex: String = "0000",
    val startProtectedPage: Int = 4,
    val protectReadAlso: Boolean = false
)

enum class CardEmulationRunMode(val titleZh: String, val subtitleZh: String) {
    LOCAL_REPLAY(
        titleZh = "本地回放",
        subtitleZh = "本机内免实体卡回放已存卡片快照、预览协议结构并一键触发应用/网页/Wi-Fi动作"
    ),
    TAG_EMULATION(
        titleZh = "标签仿真",
        subtitleZh = "暂停读卡轮询、切入被动监听态对外广播标准 HCE NDEF 载荷或 Android 15+/Root 门禁 UID"
    )
}

data class PendingAsciiMirrorRequest(
    val baseUrlWithQueryKey: String = "https://example.com/nfc?m="
)

data class ToolboxUiState(
    val activeMode: ActiveTagMode = ActiveTagMode.READ_INSPECT,
    val busy: Boolean = false,
    val statusBannerZh: String = "请将 NFC 卡片贴近手机背面感应区",
    val latestReport: TagInspectionReport? = null,
    val latestReportJson: String = "",
    val latestReportSummaryZh: String = "",
    val pendingWriteRecords: List<NdefRecordModel> = emptyList(),
    val pendingWriteBudget: NdefBudgetReport? = null,
    val verifyAfterWrite: Boolean = true,
    val latestDump: MifareCardDump? = null,
    val rollingCodeBaselineDump: MifareCardDump? = null,
    val latestRollingCodeReport: RollingCodeAuditReport? = null,
    val latestMagicGeneration: MagicCardGeneration? = null,
    val latestValueBlockInt: Int? = null,
    val latestDesfireDetail: DesfireCardDetail? = null,
    val latestRfBenchmark: RfBenchmarkReport? = null,
    val latestNtagBinInspection: NtagBinInspection? = null,
    val latestNtag424VerifyResult: Ntag424SdmVerifyResult? = null,
    val latestDiffItems: List<BlockDiffItem> = emptyList(),
    val latestParsedScheme: ParsedSchemeResult? = null,
    val latestQrSvg: String? = null,
    val latestBarcodeSvg: String? = null,
    val pendingMagicUid4Hex: String = "12345678",
    val pendingUltralightCKey16Hex: String = "",
    val pendingNtagRawBinBytes: ByteArray? = null,
    val pendingNtagBinWriteCc: Boolean = false,
    val pendingNtagBinApplyLock: Boolean = false,
    val writeDumpIncludeBlock0: Boolean = true,
    val writeDumpIncludeTrailers: Boolean = false,
    val selectedMifareSectors: Set<Int>? = null,
    val selectedCategoryFilter: String = "ALL",
    val emulationRunMode: CardEmulationRunMode = CardEmulationRunMode.TAG_EMULATION,
    val activeEmulationTier: EmulationActiveTier = EmulationActiveTier.NONE,
    val latestSelfTapDiagnosis: SelfTapDiagnosis? = null,
    val alipayBlueRingTemplate: AlipayBlueRingTemplateConfig = AlipayBlueRingTemplateConfig(),
    val alipayRingHistory: List<AlipayRingHistoryItem> = emptyList(),
    val latestAlipayRingBuild: AlipayRingBuildResult? = null,
    val latestDecodedAlipayRing: DecodedAlipayRingInfo? = null,
    val pendingAlipayLockPolicy: AlipayTagLockPolicy = AlipayTagLockPolicy.LEAVE_UNLOCKED,
    val pendingAlipayPassword4Hex: String = "",
    val unrestrictedExpertMode: Boolean = false,
    val latestRawExternalResponseHex: String = "",
    val exportedMfkey32LogText: String = "",
    val latestMultiSectorAssessment: MultiSectorEmulationAssessment? = null,
    val latestDeviceLoadSnapshot: DeviceLoadSnapshot? = null,
    val latestClassificationEvidence: CardClassificationEvidence? = null,
    val latestLfIdScanResult: LfIdCardScanResult? = null,
    val latestDetectionLogs: List<ReaderAuthDetectionEntry> = emptyList(),
    val pendingValueBlockReq: PendingValueBlockRequest = PendingValueBlockRequest(),
    val pendingNtagPwdReq: PendingNtagPasswordRequest = PendingNtagPasswordRequest(),
    val pendingAsciiMirrorReq: PendingAsciiMirrorRequest = PendingAsciiMirrorRequest(),
    // MTools BLE + Gen4 GUI + Pixl.js + 部分备份新增状态（严守 0 内置密钥/密码红线）
    val gen4GuiConfig: Gen4GuiConfigRequest = Gen4GuiConfigRequest(),
    val latestGen4Readback: Gen4CardReadbackInfo? = null,
    val latestGen4ExecutionReport: Gen4ExecutionReport? = null,
    val pendingUniversalUidHex: String = "",
    val pendingUniversalUidMode: MagicUidWriteMode = MagicUidWriteMode.GEN2_CUID_SECTOR0,
    val pendingSealUfuid: Boolean = false,
    val latestHexCalculatorResult: HexCalculatorResult? = null,
    val terminalLogs: List<TerminalLogEntry> = emptyList(),
    val commandSnippets: List<CommandSnippet> = emptyList(),
    val continuousScannedTags: List<ScannedTagLogItem> = emptyList(),
    val pixlDrives: List<PixlDriveInfo> = emptyList(),
    val pixlCurrentDir: String = "E:/",
    val pixlFolderEntries: List<PixlVfsEntry> = emptyList(),
    val cardHistoryKeys: Map<String, CardHistoryKeyRecord> = emptyMap(),
    val latestBackupPreview: BackupManifestPreview? = null,
    // Root 本机 Wi-Fi + 周围热点扫描状态
    val savedWifiCredentials: List<SavedWifiCredential> = emptyList(),
    val nearbyWifiNetworks: List<NearbyWifiItem> = emptyList(),
    val wifiScanStatusZh: String = "点击「刷新扫描」读取周围热点与本机已保存 Wi-Fi 密码",
    val wifiScanning: Boolean = false,
    // M1 双认证模式（撞密钥模式 vs 自定义已知密钥模式）与一键获取当前定位状态
    val mifareAuthMode: MifareKeyAuthMode = MifareKeyAuthMode.KEY_COLLISION_DICT,
    val customMifareKeyConfig: CustomMifareKeyConfig = CustomMifareKeyConfig(),
    val latestDeviceLocation: DeviceLocationSnapshot? = null,
    val locationFetching: Boolean = false
)

/**
 * 面向后续 UI 阶段（Compose / Material3）的 100% 全量业务逻辑状态中枢：
 * 完整暴露 A1–A20、B1–B30、C1–C5、D1–D6、E1–E6、F1–F15、交通全明细与防改守卫、
 * PixelCardEmulator 同款 Android 15+ 免 Root / Root 读后实时模拟、本机免卡自刷回环、
 * 支付宝小蓝环一键制作与二维码离线解码、本机 NFC 芯片硬件识别、温控负压多线程密钥导入、
 * M1 多扇区按需读写、卡品智能分类及 AES-256-GCM 离线加密备份。
 */
class NfcToolboxViewModel(private val c: AppContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(ToolboxUiState())
    val uiState: StateFlow<ToolboxUiState> = _uiState.asStateFlow()

    // 底层硬件、本机芯片型号、外部读卡器场强、Root/免Root状态、扫描进度、APDU 日志与批处理流
    val localChipProfile: LocalNfcControllerProfile = c.localChipProfile
    val externalRfFieldState: StateFlow<RfFieldEvent> = ExternalRfFieldReceiver.fieldState
    val keyScanTuningConfig: StateFlow<KeyScanTuningConfig> = c.loadGovernor.tuningConfig
    val hardwareStatus = c.nfcController.hardwareStatus
    val rootState = c.rootManager.rootState
    val nciLogs = c.rootManager.nciLogs
    val apduTraceLogs = c.rawIoEngine.traceLogs
    val batchState = c.batchCoordinator.state
    val mifareScanProgress: StateFlow<KeyScanProgress> = c.mifareEngine.scanProgress
    val hceReceivedVirtualWrites: StateFlow<List<NdefRecordModel>> = CardEmulationHceService.receivedVirtualWrites
    val hceApduTraceLogs: StateFlow<List<HceApduLogEntry>> = CardEmulationHceService.apduTraceLogs
    val readerPausedForEmulation: StateFlow<Boolean> = c.nfcController.readerPausedForEmulation

    // 外接专业设备流（532 / 532Pro / 熊猫🐼2代 / 熊猫🐼3代Pro / 熊猫🐼3代Ultra / 熊猫🐼青春版 / 654 / 122 / 变色龙 / Chameleon Ultra）
    val supportedExternalModels: List<ExternalReaderModel> = c.externalReaderHub.supportedModelsCatalog
    val discoveredExternalDevices: StateFlow<List<DiscoveredExternalDevice>> = c.externalReaderHub.discoveredDevices
    val connectedExternalReader: StateFlow<ConnectedExternalReaderStatus> = c.externalReaderHub.connectedStatus
    val externalAutoProbeReport: StateFlow<ExternalAutoProbeReport?> = c.externalReaderHub.latestAutoProbeReport
    val externalHardwareSlots: StateFlow<List<HardwareEmulatorSlotInfo>> = c.externalReaderHub.hardwareSlots
    val userCustomReaderProfiles: StateFlow<List<UserCustomReaderProfile>> = c.externalReaderHub.userCustomProfiles
    val quickConnectDevices: StateFlow<List<QuickConnectDeviceRecord>> = c.externalReaderHub.quickConnectDevices

    private val continuousScannerSession = ContinuousTagScannerSession(deduplicateByUid = true)
    @Volatile
    private var latestTagRef: TagHandle? = null

    // 标准化 6 层卡品自动分类规范表 + 动态按实际已读卡片生成的分类列表（绝不预建空分类！）
    val standardClassificationRulebook: List<CardClassificationRuleSpec> = CardProductClassifier.STANDARD_RULEBOOK
    val readHistory = c.historyAndTemplateRepo.readHistoryFlow.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    private val customSavedCategories = c.historyAndTemplateRepo.categoriesFlow.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val cardCategories: StateFlow<List<CardCategoryEntity>> = combine(readHistory, customSavedCategories) { items, customCats ->
        val customByCode = customCats.associateBy { it.categoryCode }
        val builtInByCode = CardProductClassifier.BUILT_IN_CATEGORIES.associateBy { it.categoryCode }
        val activeCodes = items.map { it.categoryCode }.distinct()
        activeCodes.mapIndexed { idx, code ->
            customByCode[code]
                ?: builtInByCode[code]
                ?: CardCategoryEntity(
                    categoryCode = code,
                    displayNameZh = CardProductClassifier.categoryNameOf(code),
                    iconKey = "nfc",
                    sortOrder = 200 + idx,
                    isBuiltIn = false
                )
        }.sortedBy { it.sortOrder }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    // 所有可选目标分类目录（仅在用户主动手动修改某张已读卡片的分类归属时供下拉选择）
    val allAssignableCategoryCatalog: StateFlow<List<CardCategoryEntity>> = customSavedCategories.map { custom ->
        val merged = linkedMapOf<String, CardCategoryEntity>()
        CardProductClassifier.BUILT_IN_CATEGORIES.forEach { merged[it.categoryCode] = it }
        custom.filter { !it.isBuiltIn }.forEach { merged[it.categoryCode] = it }
        merged.values.sortedBy { it.sortOrder }
    }.stateIn(viewModelScope, SharingStarted.Lazily, CardProductClassifier.BUILT_IN_CATEGORIES)
    val filteredReadHistory = combine(readHistory, _uiState.map { it.selectedCategoryFilter }.distinctUntilChanged()) { items, cat ->
        if (cat.isBlank() || cat == "ALL") items else items.filter { it.categoryCode == cat }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val writeHistory = c.historyAndTemplateRepo.writeHistoryFlow.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val templates = c.historyAndTemplateRepo.templatesFlow.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val cardAliases = c.historyAndTemplateRepo.aliasesFlow.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val xiaomiDevices = c.database.xiaomiDeviceDao().observeAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val savedKeys = c.database.keyDictionaryDao().observeAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val savedDumps = c.database.mifareDumpDao().observeAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val savedWorkflows = c.database.taskWorkflowDao().observeAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val emulationSlots = c.database.emulationCardSlotDao().observeAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // 中国高频生活预设库与帮助知识库
    val chinaLifestylePresets: List<ChinaQuickPreset> = ChinaLifestyleAndSmartHomeEngine.BUILTIN_CHINA_PRESETS
    val helpKnowledgeArticles: List<HelpArticle> = HelpKnowledgeBase.ARTICLES
    val userSettings: StateFlow<UserSettings> = c.preferences.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.Lazily,
        UserSettings()
    )

    private var cachedCopySourceTag: TagHandle? = null
    private var activeTagJob: Job? = null

    init {
        // 启动时加载持久化的「无限制专家模式」，避免 App 重启后开关自动跳回关闭
        viewModelScope.launch {
            c.preferences.settingsFlow.collect { settings ->
                val persisted = settings.unrestrictedExpertMode
                if (persisted && !cn.nfctoolbox.protocol.TransitWriteSafetyGuard.globalUnrestrictedExpertMode) {
                    cn.nfctoolbox.protocol.TransitWriteSafetyGuard.globalUnrestrictedExpertMode = true
                    _uiState.update { it.copy(unrestrictedExpertMode = true) }
                }
            }
        }
        viewModelScope.launch {
            merge(c.nfcController.discoveredTags, c.externalReaderHub.externalTags)
                .collect { tag -> handleDiscoveredTag(tag) }
        }
    }

    fun switchMode(mode: ActiveTagMode) {
        c.nfcController.skipSystemNdefCheck = mode in setOf(
            ActiveTagMode.MIFARE_READ_DUMP,
            ActiveTagMode.MIFARE_WRITE_DUMP,
            ActiveTagMode.MIFARE_WRITE_UID_BLOCK0,
            ActiveTagMode.MIFARE_DETECT_MAGIC_GENERATION,
            ActiveTagMode.MIFARE_VALUE_BLOCK_OP,
            ActiveTagMode.ROLLING_CODE_SNAPSHOT_BEFORE,
            ActiveTagMode.ROLLING_CODE_COMPARE_AFTER,
            ActiveTagMode.SEAL_UFUID_CARD,
            ActiveTagMode.FORMAT_BLANK_NDEF
        )
        _uiState.update { it.copy(activeMode = mode, statusBannerZh = "当前模式：${mode.name}，请贴近卡片") }
    }

    /** 随时取消耗时较长的 M1 多扇区密钥字典读取任务 */
    fun cancelCurrentTagOperation() {
        activeTagJob?.cancel()
        _uiState.update { it.copy(busy = false, statusBannerZh = "已取消当前读卡/扫描任务") }
    }

    /**
     * 从 M1 全扇区转储离线提取 NDEF：拼接各扇区数据块（跳过每扇区尾部密钥块），
     * 扫描首个 0x03 TLV 载荷并解码。用于基础读卡后从转储扇区补全 NDEF 内容（AppLaunch/URL 等）。
     */
    private fun extractNdefFromDump(dump: MifareCardDump): List<NdefRecordModel> {
        val out = java.io.ByteArrayOutputStream()
        for (sec in dump.sectors) {
            val blocks = sec.blocks
            // 每扇区最后一个块为密钥块（Key A/B + 权限位），不参与 NDEF 拼接
            for (i in blocks.indices) {
                if (i == blocks.lastIndex) continue
                val hex = blocks[i] ?: continue
                out.write(hex.hexToByteArray())
            }
        }
        val parsed = firstNdefTlvPayload(out.toByteArray()) ?: return emptyList()
        return NdefCodec.decodeNdefBytesToModels(parsed)
    }

    /** 扫描字节流中首个类型为 0x03（NDEF）的 TLV，返回其载荷；无则返回 null。 */
    private fun firstNdefTlvPayload(bytes: ByteArray): ByteArray? {
        var idx = 0
        while (idx < bytes.size) {
            val t = bytes[idx].toInt() and 0xFF
            if (t == 0x00) { idx++; continue }
            if (t == 0xFE) return null
            if (idx + 1 >= bytes.size) return null
            val b1 = bytes[idx + 1].toInt() and 0xFF
            val (len, valStart) = if (b1 == 0xFF) {
                if (idx + 3 >= bytes.size) return null
                (((bytes[idx + 2].toInt() and 0xFF) shl 8) or (bytes[idx + 3].toInt() and 0xFF)) to (idx + 4)
            } else {
                b1 to (idx + 2)
            }
            if (t == 0x03) {
                return if (len > 0 && valStart + len <= bytes.size) bytes.copyOfRange(valStart, valStart + len) else null
            }
            idx = valStart + len
        }
        return null
    }

    // ==================== 1. NFC 贴卡全模式异步路由处理 ====================

    private fun handleDiscoveredTag(tag: TagHandle) {
        latestTagRef = tag
        activeTagJob?.cancel()
        activeTagJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true) }
            val uidHex = tag.uid.toHexString()
            val curState = _uiState.value
            val customFlatKeys = DumpAndKeyCodec.flattenCustomKeys(curState.customMifareKeyConfig)
            val cardPriorityKeys = curState.cardHistoryKeys[uidHex]?.flattenedPriorityKeys().orEmpty()
            val vaultKeys = c.database.keyDictionaryDao().getAllKeysHex()
            val userKeys = when (curState.mifareAuthMode) {
                MifareKeyAuthMode.CUSTOM_KNOWN_KEY -> {
                    if (curState.customMifareKeyConfig.fallbackToVaultOnMiss) {
                        (customFlatKeys + cardPriorityKeys + vaultKeys).distinct()
                    } else {
                        customFlatKeys.ifEmpty { (cardPriorityKeys + vaultKeys).distinct() }
                    }
                }
                MifareKeyAuthMode.KEY_COLLISION_DICT -> (cardPriorityKeys + customFlatKeys + vaultKeys).distinct()
            }
            val alias = c.database.cardAliasDao().findByUid(uidHex)?.aliasName

            when (_uiState.value.activeMode) {
                ActiveTagMode.READ_INSPECT -> {
                    var report = c.tagInspector.inspect(tag, userKeys, alias)

                    // 基础读卡即对 M1 卡自动执行全扇区转储：
                    // 1) 转储结果写入 latestDump，让读取页「扇区数据」区块直接展示扇区内容；
                    // 2) 从转储扇区离线补全 NDEF 记录，让 AppLaunch/URL 等内容完整显示。
                    // 转储失败不阻断基础读卡，仅记录警告到状态横幅。
                    var dumpWarningZh = ""
                    var autoDump: MifareCardDump? = null
                    if (report.tagFamily.name.startsWith("MIFARE_CLASSIC")) {
                        val cooldown = c.loadGovernor.tuningConfig.value.rfAttemptCooldownMs
                        c.mifareEngine.readFullDumpSuspend(
                            tag = tag,
                            dictionaryKeysHex = userKeys,
                            rfAttemptCooldownMs = cooldown,
                            authMode = curState.mifareAuthMode,
                            customKeyConfig = curState.customMifareKeyConfig
                        ).onSuccess { dump ->
                            autoDump = dump
                            // 用转储扇区提取的 NDEF 补全 report（仅在原记录为空或更少时补全，避免覆盖更完整结果）
                            val dumpNdef = extractNdefFromDump(dump)
                            if (dumpNdef.isNotEmpty() && report.ndefRecords.size < dumpNdef.size) {
                                report = report.copy(ndefRecords = dumpNdef)
                            }
                        }.onFailure {
                            dumpWarningZh = " · ⚠️ 扇区转储失败（可稍后重试或手动 M1 转储）"
                        }
                    }

                    val classEv = CardProductClassifier.classifyInspectedReportDetailed(report)
                    c.historyAndTemplateRepo.recordTagRead(report, overrideCategoryCode = classEv.categoryCode)
                    val multiAssessment = c.loadGovernor.assessMultiSectorEmulation(report)
                    val decodedAlipay = AlipayTouchAndRingEngine.inspectExistingAlipayRing(report.ndefRecords)

                    // 若读取到的卡片包含本机自动化工作流 nfctoolbox://task/{id}，即使 App 在前台也自动触发对应动作链！
                    val taskUri = report.ndefRecords.firstNotNullOfOrNull { rec ->
                        when (rec) {
                            is NdefRecordModel.CustomLocationUri -> rec.uri.takeIf { it.startsWith("nfctoolbox://task", true) }
                            is NdefRecordModel.Url -> rec.url.takeIf { it.startsWith("nfctoolbox://task", true) }
                            is NdefRecordModel.SmartPoster -> rec.uri.takeIf { it.startsWith("nfctoolbox://task", true) }
                            else -> null
                        }
                    }
                    val autoTaskHint = if (taskUri != null) {
                        val wfId = android.net.Uri.parse(taskUri).let { u ->
                            u.lastPathSegment?.takeIf { it.isNotBlank() } ?: u.getQueryParameter("id")
                        }
                        if (!wfId.isNullOrBlank()) {
                            executeSavedWorkflowIfTriggered(c.app, wfId)
                            " · ⚡ 已自动触发场景「$wfId」"
                        } else ""
                    } else ""

                    _uiState.update {
                        it.copy(
                            busy = false,
                            latestReport = report,
                            latestReportJson = c.tagInspector.exportReportJson(report),
                            latestReportSummaryZh = c.tagInspector.formatReportSummaryZh(report),
                            latestMultiSectorAssessment = multiAssessment,
                            latestClassificationEvidence = classEv,
                            latestDecodedAlipayRing = decodedAlipay,
                            latestDump = autoDump ?: it.latestDump,
                            statusBannerZh = "读取完成 [${classEv.categoryNameZh}]：${report.cardModelDetailZh} (${report.uidColonHex})" +
                                autoTaskHint +
                                dumpWarningZh +
                                (report.transitCardInfo?.let { " · ⚠️ 交通卡严禁修改" } ?: "")
                        )
                    }
                }

                ActiveTagMode.WRITE_SINGLE_NDEF -> {
                    val records = _uiState.value.pendingWriteRecords
                    val res = c.ndefOpsEngine.writeRecordsWithVerification(
                        tag = tag,
                        records = records,
                        verifyAfterWrite = _uiState.value.verifyAfterWrite,
                        userMifareCurrentKeyHex = userKeys.firstOrNull().orEmpty()
                    )
                    res.onSuccess { v ->
                        c.historyAndTemplateRepo.recordTagWrite(v.targetUidHex, "单次写入", records, v.verifiedMatch)
                        // 写入成功后立即同步刷新内存与卡包快照，彻底清除上一张卡片遗留的支付宝/旧内容缓存！
                        val refreshed = runCatching { c.tagInspector.inspect(tag, userKeys, alias) }.getOrNull()
                        if (refreshed != null) {
                            val classEv = CardProductClassifier.classifyInspectedReportDetailed(refreshed)
                            c.historyAndTemplateRepo.recordTagRead(refreshed, overrideCategoryCode = classEv.categoryCode)
                            val decodedAlipay = AlipayTouchAndRingEngine.inspectExistingAlipayRing(refreshed.ndefRecords)
                            _uiState.update {
                                it.copy(
                                    busy = false,
                                    activeMode = ActiveTagMode.READ_INSPECT,
                                    latestReport = refreshed,
                                    latestReportJson = c.tagInspector.exportReportJson(refreshed),
                                    latestReportSummaryZh = c.tagInspector.formatReportSummaryZh(refreshed),
                                    latestClassificationEvidence = classEv,
                                    latestDecodedAlipayRing = decodedAlipay,
                                    statusBannerZh = "${v.messageZh} · 已自动更新为「${CardProductClassifier.deriveSemanticPrimaryTitle(refreshed)}」"
                                )
                            }
                        } else {
                            val decodedAlipay = AlipayTouchAndRingEngine.inspectExistingAlipayRing(records)
                            _uiState.update {
                                it.copy(
                                    busy = false,
                                    activeMode = ActiveTagMode.READ_INSPECT,
                                    latestDecodedAlipayRing = decodedAlipay,
                                    statusBannerZh = v.messageZh
                                )
                            }
                        }
                    }.onFailure { e ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "写入失败：${e.message}") }
                    }
                }

                ActiveTagMode.WRITE_ASCII_MIRROR_URL -> {
                    val baseUrl = _uiState.value.pendingAsciiMirrorReq.baseUrlWithQueryKey
                    val res = c.ultralightEngine.writeUrlWithHardwareAsciiMirror(tag, baseUrl)
                    _uiState.update {
                        it.copy(
                            busy = false,
                            activeMode = ActiveTagMode.READ_INSPECT,
                            statusBannerZh = res.getOrElse { e -> "ASCII 硬件镜像写入失败：${e.message}" }
                        )
                    }
                }

                ActiveTagMode.BATCH_WRITE -> {
                    val ok = c.batchCoordinator.onTagTappedInBatch(tag)
                    if (ok) {
                        c.historyAndTemplateRepo.recordTagWrite(uidHex, "批量写入", c.batchCoordinator.state.value.recordsToWrite, true)
                    }
                    _uiState.update { it.copy(busy = false, statusBannerZh = c.batchCoordinator.state.value.lastMessageZh) }
                }

                ActiveTagMode.COPY_READ_SOURCE -> {
                    cachedCopySourceTag = tag
                    _uiState.update {
                        it.copy(busy = false, activeMode = ActiveTagMode.COPY_WRITE_TARGET, statusBannerZh = "已读取源卡 ($uidHex)，请贴上目标空白/CUID 卡")
                    }
                }

                ActiveTagMode.COPY_WRITE_TARGET -> {
                    val src = cachedCopySourceTag
                    if (src == null) {
                        _uiState.update { it.copy(busy = false, statusBannerZh = "请先读取源卡") }
                    } else {
                        val res = c.ndefOpsEngine.cloneCardSmart(src, tag, userKeys, cloneUidBlock0IfPossible = true)
                        _uiState.update { it.copy(busy = false, statusBannerZh = res.getOrElse { e -> "复制失败：${e.message}" }) }
                    }
                }

                ActiveTagMode.FORMAT_BLANK_NDEF -> {
                    val res = c.ndefOpsEngine.formatBlankNdef(tag)
                    _uiState.update {
                        it.copy(busy = false, statusBannerZh = res.fold({ "NDEF 格式化成功 ($uidHex)" }, { e -> "格式化失败：${e.message}" }))
                    }
                }

                ActiveTagMode.ERASE_TAG_DATA -> {
                    val res = c.ndefOpsEngine.eraseTagData(tag, userKeys)
                    _uiState.update {
                        it.copy(busy = false, statusBannerZh = res.fold({ "卡片数据区清空成功 ($uidHex)" }, { e -> "清空失败：${e.message}" }))
                    }
                }

                ActiveTagMode.LOCK_READ_ONLY -> {
                    val res = c.ultralightEngine.lockTagReadOnlyPermanently(tag)
                    _uiState.update {
                        it.copy(busy = false, statusBannerZh = res.fold({ "已永久锁定卡片为只读 ($uidHex)" }, { e -> "锁定失败：${e.message}" }))
                    }
                }

                ActiveTagMode.SEAL_UFUID_CARD -> {
                    val res = MagicCardOps.sealUfuidCardPermanently(tag)
                    _uiState.update {
                        it.copy(busy = false, statusBannerZh = res.fold({ "UFUID 永久封卡完成 ($uidHex)" }, { e -> "UFUID 封卡失败：${e.message}" }))
                    }
                }

                ActiveTagMode.NTAG_SET_PASSWORD -> {
                    val req = _uiState.value.pendingNtagPwdReq
                    val pwdBytes = runCatching { req.password4Hex.hexToByteArray() }.getOrElse { ByteArray(0) }
                    val packBytes = runCatching { req.pack2Hex.hexToByteArray() }.getOrElse { byteArrayOf(0, 0) }
                    val res = c.ultralightEngine.configureNtagPassword(
                        tag = tag,
                        password4Bytes = pwdBytes,
                        pack2Bytes = packBytes,
                        protectBothReadAndWrite = req.protectReadAlso,
                        startProtectedPage = req.startProtectedPage
                    )
                    _uiState.update {
                        it.copy(busy = false, statusBannerZh = res.fold({ "NTAG 密码保护设置成功 ($uidHex)" }, { e -> "设置密码失败：${e.message}" }))
                    }
                }

                ActiveTagMode.NTAG_CLEAR_PASSWORD -> {
                    val req = _uiState.value.pendingNtagPwdReq
                    val pwdBytes = runCatching { req.password4Hex.hexToByteArray() }.getOrElse { ByteArray(0) }
                    val res = c.ultralightEngine.clearNtagPassword(tag, pwdBytes)
                    _uiState.update {
                        it.copy(busy = false, statusBannerZh = res.fold({ "已解除 NTAG 密码保护 ($uidHex)" }, { e -> "解除密码失败：${e.message}" }))
                    }
                }

                ActiveTagMode.MIFARE_READ_DUMP -> {
                    val cooldown = c.loadGovernor.tuningConfig.value.rfAttemptCooldownMs
                    val selectedSecs = _uiState.value.selectedMifareSectors
                    c.mifareEngine.readFullDumpSuspend(
                        tag = tag,
                        dictionaryKeysHex = userKeys,
                        selectedSectors = selectedSecs,
                        rfAttemptCooldownMs = cooldown,
                        authMode = curState.mifareAuthMode,
                        customKeyConfig = curState.customMifareKeyConfig
                    ).onSuccess { dump ->
                        val staticAudit = RollingCodeAuditor.auditSingleCardDump(dump)
                        val multiAssessment = _uiState.value.latestReport?.let { rep ->
                            c.loadGovernor.assessMultiSectorEmulation(rep, dump)
                        }
                        c.database.mifareDumpDao().upsert(
                            MifareDumpEntity(
                                title = "M1_${dump.uidHex}_${System.currentTimeMillis() % 10000}",
                                uidHex = dump.uidHex,
                                cardSizeBytes = dump.cardSizeBytes,
                                mctContent = DumpAndKeyCodec.exportToMctText(dump)
                            )
                        )
                        val cardKeyRec = MifareKeyIntelligence.buildCardHistoryKeyRecord(dump)
                        _uiState.update {
                            it.copy(
                                busy = false,
                                latestDump = dump,
                                latestRollingCodeReport = staticAudit,
                                latestMultiSectorAssessment = multiAssessment ?: it.latestMultiSectorAssessment,
                                cardHistoryKeys = if (cardKeyRec.sectorKeys.isNotEmpty()) {
                                    it.cardHistoryKeys + (dump.uidHex.uppercase() to cardKeyRec)
                                } else it.cardHistoryKeys,
                                statusBannerZh = "扇区转储成功 (${curState.mifareAuthMode.labelZh})：${dump.sectors.size} 扇区 (${staticAudit.riskLevel.labelZh})"
                            )
                        }
                    }.onFailure { e ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "扇区读取失败：${e.message}") }
                    }
                }

                ActiveTagMode.MIFARE_WRITE_DUMP -> {
                    val dump = _uiState.value.latestDump
                    if (dump == null) {
                        _uiState.update { it.copy(busy = false, statusBannerZh = "尚未选择要写入的 Dump") }
                    } else {
                        val res = c.mifareEngine.writeDumpToTarget(
                            targetTag = tag,
                            sourceDump = dump,
                            targetKeysHex = userKeys,
                            writeBlock0Uid = _uiState.value.writeDumpIncludeBlock0,
                            writeSectorTrailers = _uiState.value.writeDumpIncludeTrailers,
                            selectedSectors = _uiState.value.selectedMifareSectors,
                            unrestrictedMode = _uiState.value.unrestrictedExpertMode,
                            authMode = curState.mifareAuthMode,
                            customKeyConfig = curState.customMifareKeyConfig
                        )
                        _uiState.update {
                            it.copy(busy = false, statusBannerZh = res.fold({ n -> "成功写入 $n 个数据块" }, { e -> "写 Dump 失败：${e.message}" }))
                        }
                    }
                }

                ActiveTagMode.MIFARE_WRITE_UID_BLOCK0 -> {
                    val res = c.mifareEngine.writeBlock0MagicUid(tag, _uiState.value.pendingMagicUid4Hex.hexToByteArray(), knownKeysHex = userKeys)
                    _uiState.update {
                        it.copy(busy = false, statusBannerZh = res.getOrElse { e -> "0 扇区改写失败：${e.message}" })
                    }
                }

                ActiveTagMode.MIFARE_DETECT_MAGIC_GENERATION -> {
                    val magicGen = MagicCardOps.detectMagicCardGeneration(tag, userKeys)
                    _uiState.update {
                        it.copy(busy = false, latestMagicGeneration = magicGen, statusBannerZh = "魔术白卡探测结果：${magicGen.labelZh}")
                    }
                }

                ActiveTagMode.MIFARE_VALUE_BLOCK_OP -> {
                    val req = _uiState.value.pendingValueBlockReq
                    val res = c.mifareEngine.operateValueBlock(
                        tag = tag,
                        sectorIndex = req.sectorIndex,
                        blockInSector = req.blockInSector,
                        keyHex = req.keyHex,
                        useKeyB = req.useKeyB,
                        initNewValue = req.initNewValue,
                        deltaIncrement = req.deltaIncrement,
                        addressByte = req.addressByte
                    )
                    res.onSuccess { currentVal ->
                        _uiState.update {
                            it.copy(busy = false, latestValueBlockInt = currentVal, statusBannerZh = "值块操作成功：当前计数值/余额 = $currentVal")
                        }
                    }.onFailure { e ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "值块操作失败：${e.message}") }
                    }
                }

                ActiveTagMode.ROLLING_CODE_SNAPSHOT_BEFORE -> {
                    c.mifareEngine.readFullDumpSuspend(tag, userKeys).onSuccess { dump ->
                        _uiState.update {
                            it.copy(
                                busy = false,
                                rollingCodeBaselineDump = dump,
                                activeMode = ActiveTagMode.ROLLING_CODE_COMPARE_AFTER,
                                statusBannerZh = "已采集刷卡前快照 ($uidHex)，请在真实门禁刷一次母卡后再贴回手机检测"
                            )
                        }
                    }.onFailure { e ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "采集基准快照失败：${e.message}") }
                    }
                }

                ActiveTagMode.ROLLING_CODE_COMPARE_AFTER -> {
                    val before = _uiState.value.rollingCodeBaselineDump
                    if (before == null) {
                        _uiState.update { it.copy(busy = false, statusBannerZh = "请先采集刷卡前基准快照") }
                    } else {
                        c.mifareEngine.readFullDumpSuspend(tag, userKeys).onSuccess { after ->
                            val audit = RollingCodeAuditor.auditBeforeAndAfterSwipe(before, after)
                            _uiState.update {
                                it.copy(
                                    busy = false,
                                    latestRollingCodeReport = audit,
                                    activeMode = ActiveTagMode.READ_INSPECT,
                                    statusBannerZh = audit.adviceZh
                                )
                            }
                        }.onFailure { e ->
                            _uiState.update { it.copy(busy = false, statusBannerZh = "刷卡后读取失败：${e.message}") }
                        }
                    }
                }

                ActiveTagMode.DESFIRE_INSPECT_APPS -> {
                    VicinityFeliCaDesfireEngine.inspectDesfireCard(tag).onSuccess { detail ->
                        _uiState.update {
                            it.copy(
                                busy = false,
                                latestDesfireDetail = detail,
                                statusBannerZh = "DESFire 解析成功：预估容量 ${detail.estimatedStorageBytes}B，发现 ${detail.applicationIdsHex.size} 个 AID 应用"
                            )
                        }
                    }.onFailure { e ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "DESFire 解析失败：${e.message}") }
                    }
                }

                ActiveTagMode.NTAG_WRITE_RAW_BIN -> {
                    val bin = _uiState.value.pendingNtagRawBinBytes
                    if (bin == null) {
                        _uiState.update { it.copy(busy = false, statusBannerZh = "请先选择有效的 NTAG .bin 镜像文件") }
                    } else {
                        val res = NtagRawBinEngine.writeRawBinSafelyToNtag(
                            targetTag = tag,
                            binBytes = bin,
                            writeCcPage3 = _uiState.value.pendingNtagBinWriteCc,
                            applyLockBytesLast = _uiState.value.pendingNtagBinApplyLock,
                            ultralightEngine = c.ultralightEngine
                        )
                        _uiState.update {
                            it.copy(
                                busy = false,
                                activeMode = ActiveTagMode.READ_INSPECT,
                                statusBannerZh = res.getOrElse { e -> "NTAG .bin 烧录失败：${e.message}" }
                            )
                        }
                    }
                }

                ActiveTagMode.ULTRALIGHT_C_3DES_AUTH -> {
                    val keyBytes = runCatching { _uiState.value.pendingUltralightCKey16Hex.hexToByteArray() }.getOrElse { ByteArray(0) }
                    val res = Ntag424SdmAndUltralightCCrypto.authenticateUltralightC3Des(tag, keyBytes)
                    _uiState.update {
                        it.copy(busy = false, statusBannerZh = res.getOrElse { e -> "Ultralight C 认证失败：${e.message}" })
                    }
                }

                ActiveTagMode.RF_STABILITY_BENCHMARK -> {
                    val bench = c.rawIoEngine.benchmarkTagRfStability(tag, rounds = 25)
                    _uiState.update {
                        it.copy(
                            busy = false,
                            latestRfBenchmark = bench,
                            statusBannerZh = "射频压测完成：成功率 ${bench.successRatePercent}%，平均耗时 ${"%.1f".format(bench.avgLatencyMs)}ms — ${bench.signalGradeZh}"
                        )
                    }
                }

                ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG -> {
                    val buildRes = _uiState.value.latestAlipayRingBuild
                    if (buildRes == null) {
                        _uiState.update { it.copy(busy = false, statusBannerZh = "请先上传收钱码图片或输入收款链接生成小蓝环载荷") }
                    } else {
                        val pwd4 = runCatching { _uiState.value.pendingAlipayPassword4Hex.hexToByteArray() }
                            .getOrElse { ByteArray(4) }
                        val firstUserKey = userKeys.firstOrNull().orEmpty()
                        val res = AlipayTouchAndRingEngine.writeAlipayTouchTagSafely(
                            targetTag = tag,
                            buildResult = buildRes,
                            lockPolicy = _uiState.value.pendingAlipayLockPolicy,
                            password4BytesIfNeeded = pwd4,
                            ndefOps = c.ndefOpsEngine,
                            ultralightEngine = c.ultralightEngine,
                            mifareEngine = c.mifareEngine,
                            userConfiguredM1KeyHex = firstUserKey
                        )
                        res.onSuccess { msg ->
                            c.historyAndTemplateRepo.recordTagWrite(uidHex, "制作支付宝碰一碰标签", buildRes.records, true)
                            _uiState.update { it.copy(busy = false, activeMode = ActiveTagMode.READ_INSPECT, statusBannerZh = msg) }
                        }.onFailure { e ->
                            _uiState.update { it.copy(busy = false, statusBannerZh = "制作支付宝碰一碰失败：${e.message}") }
                        }
                    }
                }

                ActiveTagMode.READ_ALIPAY_BLUE_RING_TEMPLATE -> {
                    val report = c.tagInspector.inspect(tag, userKeys, alias)
                    val decodedAlipay = AlipayTouchAndRingEngine.inspectExistingAlipayRing(report.ndefRecords)
                    AlipayTouchAndRingEngine.extractTemplateFromPhysicalBlueRing(report.ndefRecords).onSuccess { extractedTpl ->
                        // 若用户此前已扫码/输入了自己的新收款码参数，则优先保留用户的新收款码并套入刚从实体蓝环读出的商家模板+参数；
                        // 若用户尚未输入新收款码，则直接用实体蓝环内原有的码值自动补齐标准双步骤待写数据！
                        val userExistingToken = _uiState.value.latestAlipayRingBuild?.extractedCodeToken.orEmpty()
                        val autoBuild = AlipayTouchAndRingEngine.buildAlipayRingFromInput(
                            rawQrUrlOrCode = userExistingToken,
                            templateConfig = extractedTpl
                        ).getOrNull()
                        val updatedHistory = if (autoBuild != null) {
                            prependAlipayHistory(_uiState.value.alipayRingHistory, autoBuild)
                        } else _uiState.value.alipayRingHistory

                        _uiState.update {
                            it.copy(
                                busy = false,
                                activeMode = if (autoBuild != null) ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG else ActiveTagMode.READ_INSPECT,
                                latestReport = report,
                                latestDecodedAlipayRing = decodedAlipay,
                                alipayBlueRingTemplate = extractedTpl,
                                latestAlipayRingBuild = autoBuild ?: it.latestAlipayRingBuild,
                                pendingWriteRecords = autoBuild?.records ?: it.pendingWriteRecords,
                                alipayRingHistory = updatedHistory,
                                statusBannerZh = if (autoBuild != null) {
                                    "已从 NFC 蓝环读取补充完成（参数: ${autoBuild.extractedCodeToken}），可直接贴新卡写入！"
                                } else {
                                    "${extractedTpl.sourceDescriptionZh}，请继续扫码或粘贴您的收款码完成拼接"
                                }
                            )
                        }
                    }.onFailure { e ->
                        _uiState.update {
                            it.copy(
                                busy = false,
                                activeMode = ActiveTagMode.READ_INSPECT,
                                latestReport = report,
                                statusBannerZh = "NFC 读取蓝环提取失败：${e.message}"
                            )
                        }
                    }
                }

                ActiveTagMode.GEN4_READ_CONFIG -> {
                    val pwd = _uiState.value.gen4GuiConfig.password4Hex
                    Gen4UltimateMagicEngine.readGen4Config(tag, pwd).onSuccess { info ->
                        val updatedCfg = _uiState.value.gen4GuiConfig.copy(
                            mifareFamily = info.mifareFamily,
                            uidLength = info.uidLength,
                            ultralightSubMode = info.ultralightSubMode,
                            shadowMode = info.shadowMode,
                            uidHex = info.uidHex.ifBlank { _uiState.value.gen4GuiConfig.uidHex },
                            sakHex = info.sakHex,
                            atqaHex = info.atqaWireHex,
                            atsHex = info.atsHex,
                            factoryInfoHex = info.factoryInfoHex.ifBlank { _uiState.value.gen4GuiConfig.factoryInfoHex },
                            blocksCount = info.blocksCount,
                            optionalUlVersion8Hex = info.ulVersion8Hex
                        )
                        _uiState.update {
                            it.copy(
                                busy = false,
                                activeMode = ActiveTagMode.READ_INSPECT,
                                gen4GuiConfig = updatedCfg,
                                latestGen4Readback = info,
                                statusBannerZh = info.summaryZh
                            )
                        }
                    }.onFailure { e ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "Gen4 读取失败：${e.message}") }
                    }
                }

                ActiveTagMode.GEN4_EXECUTE_GUI_CONFIG -> {
                    val req = _uiState.value.gen4GuiConfig
                    Gen4UltimateMagicEngine.executeGen4GuiConfig(tag, req).onSuccess { execReport ->
                        _uiState.update {
                            it.copy(
                                busy = false,
                                activeMode = ActiveTagMode.READ_INSPECT,
                                latestGen4ExecutionReport = execReport,
                                statusBannerZh = execReport.summaryZh
                            )
                        }
                    }.onFailure { e ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "Gen4 配置写入失败：${e.message}") }
                    }
                }

                ActiveTagMode.UNIVERSAL_UID_CHANGER -> {
                    val st = _uiState.value
                    val res = MagicCardOps.changeUidUniversal(
                        tag = tag,
                        targetUidHex = st.pendingUniversalUidHex,
                        preferredMode = st.pendingUniversalUidMode,
                        sector0Key6Hex = userKeys.firstOrNull(),
                        gen4Password4Hex = st.gen4GuiConfig.password4Hex,
                        sakHex = st.gen4GuiConfig.sakHex,
                        atqaWireHex = st.gen4GuiConfig.atqaHex,
                        factoryInfo8Hex = st.gen4GuiConfig.factoryInfoHex.ifBlank { "6263646566676869" },
                        sealUfuidAfterWrite = st.pendingSealUfuid
                    )
                    _uiState.update {
                        it.copy(
                            busy = false,
                            activeMode = if (res.isSuccess) ActiveTagMode.READ_INSPECT else it.activeMode,
                            statusBannerZh = res.getOrElse { e -> "UID 改写失败：${e.message}" }
                        )
                    }
                }

                ActiveTagMode.CONTINUOUS_TAG_SCANNER -> {
                    val report = c.tagInspector.inspect(tag, userKeys, alias)
                    val logged = continuousScannerSession.recordInspectedTag(report)
                    _uiState.update {
                        it.copy(
                            busy = false,
                            latestReport = report,
                            continuousScannedTags = continuousScannerSession.snapshot(),
                            statusBannerZh = "连续扫描 #${logged.sequenceNo}：UID=${logged.uidHex} (8H10D=${logged.card10DReversed8H10D}, 累计=${logged.hitCount}次)"
                        )
                    }
                }
            }
        }
    }

    // ==================== 2. NDEF 写入、容量预算、动态镜像、批量写卡、密码与魔术卡参数配置 ====================

    fun setVerifyAfterWrite(enabled: Boolean) {
        _uiState.update { it.copy(verifyAfterWrite = enabled) }
    }

    fun prepareWriteRecords(records: List<NdefRecordModel>, alsoGenerateQrBackup: Boolean = true) {
        val budget = NdefCapacityEstimator.estimateBudget(records)
        val qrSvg = if (alsoGenerateQrBackup && records.isNotEmpty()) {
            runCatching { QrBarcodeGenerator.generateQrSvg(QrBarcodeGenerator.ndefModelToQrPayload(records.first())) }.getOrNull()
        } else null
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.WRITE_SINGLE_NDEF,
                pendingWriteRecords = records,
                pendingWriteBudget = budget,
                latestQrSvg = qrSvg,
                statusBannerZh = "已准备 ${records.size} 条记录 (占 ${budget.type2TlvTotalBytes} 字节)，请贴卡写入"
            )
        }
    }

    fun prepareAsciiMirrorUrlWrite(baseUrlWithQueryKey: String) {
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.WRITE_ASCII_MIRROR_URL,
                pendingAsciiMirrorReq = PendingAsciiMirrorRequest(baseUrlWithQueryKey),
                statusBannerZh = "已准备 NTAG21x 硬件 UID+刷卡计数器动态镜像 URL，请贴近 NTAG213/215/216 标签"
            )
        }
    }

    fun startBatchWrite(records: List<NdefRecordModel>, targetCount: Int = 0, skipDuplicateUid: Boolean = true) {
        c.batchCoordinator.startBatch(records, targetCount, skipDuplicateUid)
        _uiState.update {
            it.copy(activeMode = ActiveTagMode.BATCH_WRITE, statusBannerZh = c.batchCoordinator.state.value.lastMessageZh)
        }
    }

    fun stopBatchWrite() {
        c.batchCoordinator.stopBatch()
        _uiState.update { it.copy(activeMode = ActiveTagMode.READ_INSPECT, statusBannerZh = "已退出批量连续写卡模式") }
    }

    fun configurePendingMagicUid(uid4Hex: String) {
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.MIFARE_WRITE_UID_BLOCK0,
                pendingMagicUid4Hex = uid4Hex.replace(":", "").trim().uppercase(),
                statusBannerZh = "已准备将魔术卡 UID 改写为 $uid4Hex，请贴近 CUID/Gen1a/Gen3 卡片"
            )
        }
    }

    fun configurePendingValueBlockOperation(req: PendingValueBlockRequest) {
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.MIFARE_VALUE_BLOCK_OP,
                pendingValueBlockReq = req,
                statusBannerZh = "已准备对扇区 ${req.sectorIndex} 块 ${req.blockInSector} 执行值块操作，请贴卡"
            )
        }
    }

    fun configurePendingNtagPassword(req: PendingNtagPasswordRequest, clearPasswordMode: Boolean = false) {
        val mode = if (clearPasswordMode) ActiveTagMode.NTAG_CLEAR_PASSWORD else ActiveTagMode.NTAG_SET_PASSWORD
        _uiState.update {
            it.copy(activeMode = mode, pendingNtagPwdReq = req, statusBannerZh = "请贴近 NTAG21x 标签以${if (clearPasswordMode) "解除" else "设置"}密码保护")
        }
    }

    fun selectDumpForWriting(dump: MifareCardDump, includeBlock0: Boolean = true, includeTrailers: Boolean = false) {
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.MIFARE_WRITE_DUMP,
                latestDump = dump,
                writeDumpIncludeBlock0 = includeBlock0,
                writeDumpIncludeTrailers = includeTrailers,
                statusBannerZh = "已选中 Dump (${dump.uidHex})，请贴近目标卡片写入"
            )
        }
    }

    // ==================== 3. 音乐唱片、全平台 Scheme、远程规则热更新、小米/华为一碰连、生活贴与挪车码 ====================

    fun parseAndPrepareMusicVinyl(shareInput: String, style: VinylWriteStyle = VinylWriteStyle.SCHEME_PLUS_AAR) {
        val parsed = c.schemeAndMusicEngine.parseShareLinkToScheme(shareInput)
        c.schemeAndMusicEngine.buildMusicVinylRecords(shareInput, style).onSuccess { recs ->
            _uiState.update { it.copy(latestParsedScheme = parsed) }
            prepareWriteRecords(recs)
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = "音乐链接解析失败：${e.message}") }
        }
    }

    fun parseAndPrepareAppScheme(shareInput: String, includeAar: Boolean = true) {
        val parsed = c.schemeAndMusicEngine.parseShareLinkToScheme(shareInput)
        if (parsed != null) {
            val recs = listOf(
                NdefRecordModel.AppLaunch(
                    packageName = parsed.matchedRule.packageName,
                    customSchemeUri = parsed.generatedSchemeUri,
                    includeAar = includeAar
                )
            )
            _uiState.update { it.copy(latestParsedScheme = parsed) }
            prepareWriteRecords(recs)
        } else {
            _uiState.update { it.copy(statusBannerZh = "未能从输入口令识别到受支持的 App 链接，可先尝试展开短链") }
        }
    }

    fun expandShortUrlAndPrepareScheme(shortUrlOrShareText: String, includeAar: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在展开短链接重定向...") }
            val (cleanUrl, _) = c.schemeAndMusicEngine.extractUrlFromShareText(shortUrlOrShareText)
            c.schemeAndMusicEngine.expandShortUrlOnline(cleanUrl).onSuccess { longUrl ->
                _uiState.update { it.copy(busy = false) }
                parseAndPrepareAppScheme(longUrl, includeAar)
            }.onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "短链展开失败：${e.message}") }
            }
        }
    }

    fun updateSchemeRulesFromRemoteUrl(jsonUrl: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在拉取远程 Scheme 规则表...") }
            c.schemeAndMusicEngine.fetchAndUpdateRulesFromRemoteUrl(jsonUrl, c.customSchemeRulesFile).onSuccess { count ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "已成功热更新并持久化 $count 条全平台跳转规则") }
            }.onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "规则更新失败：${e.message}") }
            }
        }
    }

    fun upsertCustomSchemeRule(rule: SchemeRule) {
        viewModelScope.launch(Dispatchers.IO) {
            c.schemeAndMusicEngine.upsertCustomRule(rule, c.customSchemeRulesFile)
            _uiState.update { it.copy(statusBannerZh = "已保存自定义规则：${rule.platformName}") }
        }
    }

    fun prepareXiaomiTapWrite(config: XiaomiTapConfig, saveToDevices: Boolean = true) {
        val recs = XiaomiTapConnectEngine.buildXiaomiTapRecords(config)
        if (saveToDevices) {
            viewModelScope.launch(Dispatchers.IO) {
                c.database.xiaomiDeviceDao().upsert(
                    XiaomiDeviceEntity(
                        deviceName = config.deviceName,
                        deviceTypeName = config.deviceType.name,
                        bluetoothMac = config.bluetoothMac,
                        wifiMac = config.wifiMac.orEmpty(),
                        formatModeName = config.formatMode.name,
                        actionCode = config.actionCode
                    )
                )
            }
        }
        prepareWriteRecords(recs)
    }

    fun prepareHuaweiOneHopWrite(bluetoothMac: String, wifiP2pMac: String? = null, deviceModelCode: String = "0001") {
        val recs = ChinaLifestyleAndSmartHomeEngine.buildHuaweiOneHopRecords(bluetoothMac, wifiP2pMac, deviceModelCode)
        prepareWriteRecords(recs)
    }

    fun prepareChinaLifestylePreset(preset: ChinaQuickPreset) {
        val recs = ChinaLifestyleAndSmartHomeEngine.buildPresetRecords(preset)
        prepareWriteRecords(recs)
    }

    fun prepareParkingMoveCard(config: ParkingMoveCardConfig) {
        val (records, printableQrSvg) = ChinaLifestyleAndSmartHomeEngine.buildParkingMoveCard(config)
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.WRITE_SINGLE_NDEF,
                pendingWriteRecords = records,
                latestQrSvg = printableQrSvg,
                statusBannerZh = "已生成临时停车挪车贴数据及双模二维码 SVG，请贴近 NFC 车贴写入"
            )
        }
    }

    fun prepareSmartHomeWebhookTag(
        sceneNameZh: String,
        webhookOrMijiaUrl: String,
        silentBackgroundTriggerViaApp: Boolean = false,
        workflowIdIfSilent: String = ""
    ) {
        val recs = ChinaLifestyleAndSmartHomeEngine.buildSmartHomeWebhookRecords(
            sceneNameZh = sceneNameZh,
            webhookOrMijiaUrl = webhookOrMijiaUrl,
            silentBackgroundTriggerViaApp = silentBackgroundTriggerViaApp,
            workflowIdIfSilent = workflowIdIfSilent
        )
        prepareWriteRecords(recs)
    }

    // ==================== 4. 跨硬件格式互导 (MCT / Binary / Flipper Zero .nfc / PM3 & Chameleon .json) ====================

    fun exportDumpText(dump: MifareCardDump, format: String): String {
        return when (format.lowercase()) {
            "flipper", "nfc" -> CrossHardwareFormatCodec.exportMifareToFlipperNfc(dump)
            "pm3", "chameleon", "json" -> CrossHardwareFormatCodec.exportMifareToPm3ChameleonJson(dump)
            "eml" -> DumpAndKeyCodec.exportToEmlText(dump)
            else -> DumpAndKeyCodec.exportToMctText(dump)
        }
    }

    fun exportDumpBinary(dump: MifareCardDump): ByteArray = DumpAndKeyCodec.exportToBinaryMfd(dump)

    fun importDumpFromTextAutoDetect(title: String, content: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val trimmed = content.trim()
            val result = runCatching {
                when {
                    trimmed.startsWith("Filetype: Flipper NFC device") -> CrossHardwareFormatCodec.importMifareFromFlipperNfc(trimmed)
                    trimmed.startsWith("{") -> CrossHardwareFormatCodec.importMifareFromPm3ChameleonJson(trimmed)
                    trimmed.startsWith("+Sector:", ignoreCase = true) -> DumpAndKeyCodec.importFromMctText(trimmed)
                    else -> DumpAndKeyCodec.importFromEmlText(trimmed)
                }
            }
            result.onSuccess { dump ->
                c.database.mifareDumpDao().upsert(
                    MifareDumpEntity(
                        title = title.ifBlank { "导入_${dump.uidHex}" },
                        uidHex = dump.uidHex,
                        cardSizeBytes = dump.cardSizeBytes,
                        mctContent = DumpAndKeyCodec.exportToMctText(dump)
                    )
                )
                _uiState.update { it.copy(latestDump = dump, statusBannerZh = "成功导入卡片镜像 (${dump.uidHex}，共 ${dump.sectors.size} 扇区)") }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "导入卡片镜像失败：${e.message}") }
            }
        }
    }

    fun compareTwoDumps(left: MifareCardDump, right: MifareCardDump) {
        val diffs = DumpAndKeyCodec.compareDumps(left, right)
        _uiState.update {
            it.copy(latestDiffItems = diffs, statusBannerZh = "对比完成：共发现 ${diffs.size} 个差异数据块")
        }
    }

    // ==================== 5. 离线加密全量保险箱 (.nfcbak AES-256-GCM)、历史、模板、密钥与二维码 ====================

    suspend fun exportEncryptedVaultBackup(password: String): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            c.backupManager.createEncryptedBackup(password, c.schemeAndMusicEngine.getAllRules())
        }

    fun importEncryptedVaultBackup(encryptedBytes: ByteArray, password: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在解密并校验本地保险箱备份...") }
            c.backupManager.restoreEncryptedBackup(encryptedBytes, password).onSuccess { snapshot ->
                if (snapshot.customSchemeRules.isNotEmpty()) {
                    val rulesJson = Json.encodeToString(snapshot.customSchemeRules)
                    c.schemeAndMusicEngine.loadRulesFromJson(rulesJson)
                    runCatching { c.customSchemeRulesFile.writeText(rulesJson) }
                }
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusBannerZh = "保险箱恢复成功：历史 ${snapshot.readHistory.size} 条、Dump ${snapshot.dumps.size} 份、密钥 ${snapshot.keys.size} 条、卡槽 ${snapshot.emulationSlots.size} 个"
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "备份恢复失败：${e.message}") }
            }
        }
    }

    suspend fun exportReadHistory(format: HistoryExportFormat): String =
        withContext(Dispatchers.IO) { c.historyAndTemplateRepo.exportAllReadHistory(format) }

    fun updateReadHistoryRemark(id: Long, remark: String) {
        viewModelScope.launch(Dispatchers.IO) { c.historyAndTemplateRepo.updateReadRemark(id, remark) }
    }

    fun updateReadHistoryFullReport(id: Long, updatedReport: TagInspectionReport, remark: String) {
        viewModelScope.launch(Dispatchers.IO) { c.historyAndTemplateRepo.updateFullReadReport(id, updatedReport, remark) }
    }

    fun importKeyDictionaryText(rawText: String, groupName: String = "用户导入") {
        viewModelScope.launch(Dispatchers.IO) {
            val keys = DumpAndKeyCodec.parseKeyDictionaryText(rawText)
            c.database.keyDictionaryDao().insertAll(keys.map { KeyDictionaryEntity(keyHex = it, groupName = groupName) })
            _uiState.update { it.copy(statusBannerZh = "已导入 ${keys.size} 条合法 6 字节密钥") }
        }
    }

    fun saveWriteTemplate(name: String, categoryZh: String, records: List<NdefRecordModel>, pinned: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            c.historyAndTemplateRepo.saveTemplate(name, categoryZh, records, pinned)
            _uiState.update { it.copy(statusBannerZh = "已保存写卡模板：$name") }
        }
    }

    fun applyTemplateToWriteQueue(template: WriteTemplateEntity) {
        val recs = c.historyAndTemplateRepo.decodeTemplateRecords(template)
        prepareWriteRecords(recs)
    }

    fun bindCardAlias(uidHex: String, aliasName: String, categoryTag: String = "门禁/日常") {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.cardAliasDao().upsert(CardAliasEntity(uidHex = uidHex.uppercase(), aliasName = aliasName, categoryTag = categoryTag))
        }
    }

    fun generateQrAndBarcodePreview(content: String) {
        val qr = runCatching { QrBarcodeGenerator.generateQrSvg(content) }.getOrNull()
        val code128 = runCatching { QrBarcodeGenerator.generateCode128Svg(content) }.getOrNull()
        _uiState.update { it.copy(latestQrSvg = qr, latestBarcodeSvg = code128) }
    }

    fun sendRawApdu(tag: TagHandle, channel: RawIoChannel, hexCmd: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.rawIoEngine.transceiveHex(tag, channel, hexCmd)
        }
    }

    fun runApduScriptInSingleSession(tag: TagHandle, scriptLines: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            c.rawIoEngine.executeApduScriptInSingleSession(tag, scriptLines).onSuccess { entries ->
                _uiState.update { it.copy(statusBannerZh = "APDU 连续脚本执行完毕，共交互 ${entries.size} 步") }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "APDU 脚本中断：${e.message}") }
            }
        }
    }

    /** 门禁卡面喷码 <-> 4 字节物理 UID 双向换算与反推 */
    fun reverseAccessCardSurfaceNumber(printedInput: String): List<CandidateUidMatch> =
        AccessCardNumberCodec.reverseSurfaceNumberToCandidateUids(printedInput)

    fun inspectUidAllFormats(uidHex: String): UidFormatBreakdown? =
        runCatching { AccessCardNumberCodec.inspectUidAllFormats(uidHex.hexToByteArray()) }.getOrNull()

    /** NTAG 424 DNA 金融级动态防伪 SUN 参数离线校验 */
    fun verifyNtag424SunParameters(
        piccData32Hex: String,
        cmac16Hex: String,
        metaReadKey32Hex: String,
        fileReadKey32Hex: String = metaReadKey32Hex,
        macInputAscii: String = ""
    ) {
        Ntag424SdmAndUltralightCCrypto.verifyNtag424SunParameters(
            encryptedPiccData32Hex = piccData32Hex,
            providedCmac16Hex = cmac16Hex,
            sdmMetaReadKeyHex = metaReadKey32Hex,
            sdmFileReadKeyHex = fileReadKey32Hex,
            macInputAsciiBytes = macInputAscii.toByteArray(Charsets.US_ASCII)
        ).onSuccess { res ->
            _uiState.update { it.copy(latestNtag424VerifyResult = res, statusBannerZh = res.summaryZh) }
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = "NTAG424 校验失败：${e.message}") }
        }
    }

    /** AES-256-GCM 私密加密胶囊 NDEF 构造与解密（异步后台线程派生密钥，绝不阻塞主线程导致 ANR 或崩溃） */
    fun prepareEncryptedSecretCapsuleWrite(
        secretPlainText: String,
        password: String,
        publicHintZh: String = "加密私密胶囊",
        onResultToast: ((String) -> Unit)? = null
    ) {
        if (secretPlainText.isBlank()) {
            val msg = "请先填写需要加密保护的私密正文内容"
            _uiState.update { it.copy(statusBannerZh = msg) }
            onResultToast?.invoke(msg)
            return
        }
        if (password.isEmpty()) {
            val msg = "请输入加密口令（支持任意长度字符/数字）"
            _uiState.update { it.copy(statusBannerZh = msg) }
            onResultToast?.invoke(msg)
            return
        }
        _uiState.update { it.copy(busy = true, statusBannerZh = "正在后台执行 AES-256-GCM 密钥派生与离线加密封装...") }
        viewModelScope.launch(Dispatchers.Default) {
            runCatching {
                EncryptedNdefNoteCodec.buildEncryptedSecretRecord(secretPlainText, password, publicHintZh.ifBlank { "加密私密胶囊" })
            }.onSuccess { rec ->
                val budget = NdefCapacityEstimator.estimateBudget(listOf(rec))
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            busy = false,
                            activeMode = ActiveTagMode.WRITE_SINGLE_NDEF,
                            pendingWriteRecords = listOf(rec),
                            pendingWriteBudget = budget,
                            latestQrSvg = null,
                            statusBannerZh = "AES-256 私密胶囊已封装完成（共 ${budget.type2TlvTotalBytes} 字节），请贴空白 NFC 卡写入"
                        )
                    }
                    onResultToast?.invoke("AES-256 私密胶囊已生成，请贴近 NFC 标签写入")
                }
            }.onFailure { e ->
                val errMsg = "构建私密胶囊失败：${e.message ?: e::class.java.simpleName}"
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(busy = false, statusBannerZh = errMsg) }
                    onResultToast?.invoke(errMsg)
                }
            }
        }
    }

    fun decryptSecretCapsuleRecord(record: NdefRecordModel.ExternalType, password: String): Result<Pair<String, String>> =
        EncryptedNdefNoteCodec.decryptSecretRecord(record, password)

    /** NTAG213/215/216 原始 .bin 镜像检测与安全防砖烧录准备 */
    fun prepareNtagRawBinWrite(binBytes: ByteArray, writeCcPage3: Boolean = false, applyLockBytesLast: Boolean = false) {
        NtagRawBinEngine.inspectRawBin(binBytes).onSuccess { info ->
            _uiState.update {
                it.copy(
                    activeMode = ActiveTagMode.NTAG_WRITE_RAW_BIN,
                    latestNtagBinInspection = info,
                    pendingNtagRawBinBytes = binBytes,
                    pendingNtagBinWriteCc = writeCcPage3,
                    pendingNtagBinApplyLock = applyLockBytesLast,
                    statusBannerZh = "已载入 ${info.summaryZh}，请贴近空白 NTAG 标签烧录"
                )
            }
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = "解析 .bin 镜像失败：${e.message}") }
        }
    }

    /** 免 Root 手机碰手机 HCE 隔空分享名片/Wi-Fi/链接，以及虚拟空白靶卡接收模式开关 */
    fun shareRecordsViaPhoneHce(records: List<NdefRecordModel>) {
        CardEmulationHceService.allowExternalWrite = false
        CardEmulationHceService.emulatedNdefPayload = NdefCodec.encodeModelsToNdefBytes(records)
        c.nfcController.setTagEmulationListenMode(true)
        _uiState.update {
            it.copy(
                emulationRunMode = CardEmulationRunMode.TAG_EMULATION,
                activeEmulationTier = if (it.activeEmulationTier == EmulationActiveTier.NONE) EmulationActiveTier.STANDARD_HCE_ONLY else it.activeEmulationTier,
                statusBannerZh = "【标签仿真】已开启并暂停读卡轮询：请用另一台手机或读卡设备贴近本机背面读取"
            )
        }
    }

    fun setHceVirtualWritableTagMode(enabled: Boolean) {
        CardEmulationHceService.allowExternalWrite = enabled
        c.nfcController.setTagEmulationListenMode(enabled)
        _uiState.update {
            it.copy(
                activeEmulationTier = if (enabled && it.activeEmulationTier == EmulationActiveTier.NONE) EmulationActiveTier.STANDARD_HCE_ONLY else it.activeEmulationTier,
                statusBannerZh = if (enabled) "虚拟空白靶卡模式已开启（已切入被动监听）：本机现可接收外部设备发来的 NDEF 写入指令"
                else "已关闭虚拟靶卡外部写入权限，恢复读卡监听模式"
            )
        }
    }

    fun setEmulationRunMode(mode: CardEmulationRunMode) {
        if (mode == CardEmulationRunMode.LOCAL_REPLAY) {
            // 切到【本地回放】时若正处于外部监听仿真，自动恢复主动读卡
            c.nfcController.setTagEmulationListenMode(false)
        }
        _uiState.update {
            it.copy(
                emulationRunMode = mode,
                statusBannerZh = "已切换模拟引擎为【${mode.titleZh}】：${mode.subtitleZh}"
            )
        }
    }

    fun clearHceApduTraceLogs() {
        CardEmulationHceService.clearApduLogs()
    }

    // ==================== 6. 条件自动化工作流与 Root 多卡槽钱包 / 控制中心联动 ====================

    fun saveTaskWorkflow(workflowId: String, title: String, steps: List<WorkflowStep>, enabled: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.taskWorkflowDao().upsert(
                TaskWorkflowEntity(
                    workflowId = workflowId,
                    title = title,
                    stepsJson = Json.encodeToString(steps),
                    enabled = enabled
                )
            )
            _uiState.update { it.copy(statusBannerZh = "自动化任务「$title」已保存，可写入触发 URI: nfctoolbox://task/$workflowId") }
        }
    }

    fun executeSavedWorkflowIfTriggered(context: Context, workflowId: String) {
        viewModelScope.launch {
            val wf = c.database.taskWorkflowDao().getById(workflowId) ?: return@launch
            if (!wf.enabled) return@launch
            val steps = runCatching { Json.decodeFromString<List<WorkflowStep>>(wf.stepsJson) }.getOrDefault(emptyList())
            val logs = c.taskOrchestrator.executeWorkflow(context, steps)
            _uiState.update { it.copy(statusBannerZh = "任务「${wf.title}」执行完毕：${logs.lastOrNull().orEmpty()}") }
        }
    }

    fun saveEmulationCardSlot(
        slotName: String,
        uidHex: String,
        sakByte: Int = 0x08,
        ndefRecordsForHce: List<NdefRecordModel> = emptyList(),
        categoryCode: String = "ACCESS_DOOR",
        fullReportJson: String = ""
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val normUid = c.historyAndTemplateRepo.normalizeUid(uidHex).ifBlank { "04000000" }
            val existingHist = c.database.readHistoryDao().findByUid(normUid).firstOrNull()
            val resolvedReportJson = fullReportJson.ifBlank { existingHist?.fullReportJson.orEmpty() }
            val resolvedReport = resolvedReportJson.takeIf { it.isNotBlank() }?.let {
                runCatching { lenientJson.decodeFromString<TagInspectionReport>(it) }.getOrNull()
            }
            val effectiveRecords = ndefRecordsForHce.ifEmpty { resolvedReport?.ndefRecords.orEmpty() }
            val hceHex = if (effectiveRecords.isNotEmpty()) {
                NdefCodec.encodeModelsToNdefBytes(effectiveRecords).toHexString()
            } else ""
            val recordsJson = if (effectiveRecords.isNotEmpty()) {
                Json.encodeToString(effectiveRecords)
            } else ""
            val resolvedCategory = if (categoryCode != "ACCESS_DOOR") categoryCode
            else existingHist?.categoryCode
                ?: resolvedReport?.let { CardProductClassifier.classifyInspectedReport(it) }
                ?: categoryCode
            val resolvedName = slotName.trim().ifBlank {
                resolvedReport?.let { CardProductClassifier.deriveSemanticPrimaryTitle(it) }
                    ?: "卡片_${normUid.takeLast(4)}"
            }
            val existingSlot = c.database.emulationCardSlotDao().findByUid(normUid)
            c.database.emulationCardSlotDao().upsert(
                EmulationCardSlotEntity(
                    id = existingSlot?.id ?: 0,
                    slotName = resolvedName,
                    uidHex = normUid,
                    categoryCode = resolvedCategory,
                    sakByte = resolvedReport?.sakHex?.toIntOrNull(16) ?: sakByte,
                    hceNdefHex = hceHex,
                    fullReportJson = resolvedReportJson,
                    ndefRecordsJson = recordsJson,
                    isActive = existingSlot?.isActive ?: false
                )
            )
            _uiState.update { it.copy(statusBannerZh = "已存入模拟卡槽：$resolvedName ($normUid)") }
        }
    }

    /** 将卡包历史记录一键完整装入模拟卡槽（保留完整 NDEF + 体检快照，支持【本地回放】与【标签仿真】双模） */
    fun saveHistoryItemToEmulationSlot(item: ReadHistoryEntity) {
        val parsed = runCatching { lenientJson.decodeFromString<TagInspectionReport>(item.fullReportJson) }.getOrNull()
        val semanticName = item.remark.trim().ifBlank {
            parsed?.let { CardProductClassifier.deriveSemanticPrimaryTitle(it) } ?: item.cardTypeZh
        }
        saveEmulationCardSlot(
            slotName = semanticName,
            uidHex = item.uidHex,
            sakByte = parsed?.sakHex?.toIntOrNull(16) ?: 0x08,
            ndefRecordsForHce = parsed?.ndefRecords.orEmpty(),
            categoryCode = item.categoryCode,
            fullReportJson = item.fullReportJson
        )
    }

    /** 解码模拟卡槽携带的 NDEF 记录集（同时兼容 ndefRecordsJson、hceNdefHex 与 fullReportJson） */
    fun resolveSlotNdefRecords(slot: EmulationCardSlotEntity): List<NdefRecordModel> {
        if (slot.ndefRecordsJson.isNotBlank()) {
            runCatching { lenientJson.decodeFromString<List<NdefRecordModel>>(slot.ndefRecordsJson) }
                .getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        if (slot.hceNdefHex.isNotBlank()) {
            runCatching { NdefCodec.decodeNdefBytesToModels(slot.hceNdefHex.hexToByteArray()) }
                .getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        if (slot.fullReportJson.isNotBlank()) {
            runCatching { lenientJson.decodeFromString<TagInspectionReport>(slot.fullReportJson).ndefRecords }
                .getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return emptyList()
    }

    /** 【模式一：本地回放】在本机直接回放已保存模拟卡槽的完整卡片数据，并可选立即触发动作（无需第二台手机或写卡） */
    fun replayEmulationSlotLocally(
        context: Context,
        slot: EmulationCardSlotEntity,
        executeActionImmediately: Boolean = false
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            c.nfcController.setTagEmulationListenMode(false)
            c.database.emulationCardSlotDao().markOnlyActive(slot.id)
            val records = resolveSlotNdefRecords(slot)
            val storedReport = slot.fullReportJson.takeIf { it.isNotBlank() }?.let {
                runCatching { lenientJson.decodeFromString<TagInspectionReport>(it) }.getOrNull()
            } ?: c.database.readHistoryDao().findByUid(c.historyAndTemplateRepo.normalizeUid(slot.uidHex))
                .firstOrNull()?.fullReportJson?.let {
                    runCatching { lenientJson.decodeFromString<TagInspectionReport>(it) }.getOrNull()
                }

            val report = storedReport?.copy(cardAlias = slot.slotName)
                ?: if (records.isNotEmpty()) {
                    val sim = SelfTapLoopbackEngine.buildLoopbackVirtualTag(records)
                    c.tagInspector.inspect(sim, cardAlias = slot.slotName).copy(
                        uidHex = slot.uidHex,
                        uidColonHex = slot.uidHex.chunked(2).joinToString(":")
                    )
                } else {
                    TagInspectionReport(
                        timestampMs = System.currentTimeMillis(),
                        uidHex = slot.uidHex,
                        uidColonHex = slot.uidHex.chunked(2).joinToString(":"),
                        uidByteLength = slot.uidHex.length / 2,
                        manufacturerNameZh = "本地模拟卡槽",
                        cardAlias = slot.slotName,
                        tagFamily = TagFamily.MIFARE_CLASSIC_1K,
                        cardModelDetailZh = "已保存模拟卡槽 (SAK=0x%02X)".format(slot.sakByte),
                        technologies = listOf("NfcA"),
                        protocols = listOf("ISO/IEC 14443-3A"),
                        sakHex = "%02X".format(slot.sakByte and 0xFF),
                        dataFormatZh = "本地模拟卡槽镜像",
                        memoryInfo = MemoryInfoSummary(1024, 752, 0, 752, 16, 64, 16),
                        isPasswordProtected = false,
                        isReadable = true,
                        isWritable = false,
                        isReadOnlyLocked = false,
                        isEmptyCard = true,
                        isNdefFormatted = false,
                        canMakeReadOnly = false,
                        readableRegionsZh = "卡号 UID 可回放",
                        writableRegionsZh = "只读快照"
                    )
                }

            val classEv = CardProductClassifier.classifyInspectedReportDetailed(report)
            val decodedAlipay = AlipayTouchAndRingEngine.inspectExistingAlipayRing(report.ndefRecords)
            val selfDiag = if (report.ndefRecords.isNotEmpty()) {
                SelfTapLoopbackEngine.diagnoseOnThisPhone(context, report.ndefRecords)
            } else null

            _uiState.update {
                it.copy(
                    emulationRunMode = CardEmulationRunMode.LOCAL_REPLAY,
                    activeEmulationTier = EmulationActiveTier.NONE,
                    latestReport = report,
                    latestReportJson = c.tagInspector.exportReportJson(report),
                    latestReportSummaryZh = c.tagInspector.formatReportSummaryZh(report),
                    latestClassificationEvidence = classEv,
                    latestDecodedAlipayRing = decodedAlipay,
                    latestSelfTapDiagnosis = selfDiag,
                    statusBannerZh = "【本地回放】已载入「${slot.slotName}」(${slot.uidHex})" +
                        if (report.ndefRecords.isNotEmpty()) " · 共 ${report.ndefRecords.size} 条业务记录可直接触发" else " · 纯 UID 门禁快照"
                )
            }

            if (executeActionImmediately && report.ndefRecords.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    val execRes = SelfTapLoopbackEngine.executeSelfTapNow(
                        context = context,
                        records = report.ndefRecords,
                        taskOrchestrator = c.taskOrchestrator,
                        onWorkflowTriggered = { wfId -> executeSavedWorkflowIfTriggered(context, wfId) }
                    )
                    _uiState.update { st ->
                        st.copy(statusBannerZh = execRes.getOrElse { e -> "本地动作触发提示：${e.message}" })
                    }
                }
            }
        }
    }

    /** 【模式二：标签仿真】开启对外射频被动监听（自动暂停 ReaderMode + 绑定首选 HCE 路由 + 联动 Android 15+/Root UID） */
    fun activateEmulationCardSlot(
        context: Context,
        slot: EmulationCardSlotEntity,
        modeOverride: CardEmulationRunMode? = null
    ) {
        val targetMode = modeOverride ?: _uiState.value.emulationRunMode
        if (targetMode == CardEmulationRunMode.LOCAL_REPLAY) {
            replayEmulationSlotLocally(context, slot, executeActionImmediately = false)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            c.database.emulationCardSlotDao().markOnlyActive(slot.id)
            val records = resolveSlotNdefRecords(slot)
            CardEmulationHceService.allowExternalWrite = false
            if (records.isNotEmpty()) {
                CardEmulationHceService.emulatedNdefPayload = NdefCodec.encodeModelsToNdefBytes(records)
            } else if (slot.hceNdefHex.isNotBlank()) {
                runCatching { CardEmulationHceService.emulatedNdefPayload = slot.hceNdefHex.hexToByteArray() }
            } else {
                // 即使纯 UID 卡也同步构造一条卡片身份文本载荷供标准 Type-4 HCE 读卡器验证通信
                CardEmulationHceService.emulatedNdefPayload = NdefCodec.encodeModelsToNdefBytes(
                    listOf(NdefRecordModel.PlainText("NFCToolbox Emulated Slot: ${slot.slotName} (UID=${slot.uidHex})"))
                )
            }

            // 关键：立即暂停主动 ReaderMode 并开启前台 HCE 优先路由，确保外部手机/读卡器贴靠即读！
            c.nfcController.setTagEmulationListenMode(true)

            val cleanUid = c.historyAndTemplateRepo.normalizeUid(slot.uidHex)
            val noRootRes = if (cleanUid.length in setOf(8, 14, 20)) {
                c.noRootUidEmulator.activateNoRootUid(cleanUid, slot.sakByte.toByte())
            } else Result.failure(IllegalArgumentException("非标准长度 UID"))

            val (tier, msg) = if (noRootRes.isSuccess) {
                val t = noRootRes.getOrThrow()
                t to "【标签仿真】已就绪 (${t.labelZh})：请将手机背面贴近门禁读卡器或另一台手机读取「${slot.slotName}」"
            } else {
                val rootRes = if (cleanUid.length in setOf(8, 14, 20)) {
                    c.rootManager.applyRootUidEmulation(cleanUid, slot.sakByte, persistSystemlessModule = false)
                } else Result.failure(IllegalStateException("跳过"))
                if (rootRes.isSuccess) {
                    EmulationActiveTier.ROOT_LIBNFC_CONF to "【标签仿真】Root 固定 UID 已就绪：当前广播「${slot.slotName}」(${slot.uidHex})"
                } else {
                    val boundaryNote = if (records.isNotEmpty()) {
                        "已载入 ${records.size} 条 NDEF 记录，外部手机/读卡器贴近本机背面即可秒读"
                    } else {
                        "当前处于标准 HCE 随机 UID 仿真（若刷固定 UID 门禁需 Android 15+ Shizuku 或 Root）"
                    }
                    EmulationActiveTier.STANDARD_HCE_ONLY to "【标签仿真】HCE 被动监听已激活：「${slot.slotName}」· $boundaryNote"
                }
            }
            NfcQuickAppWidget.requestUpdateAll(context, "当前仿真：${slot.slotName} (${slot.uidHex})")
            _uiState.update {
                it.copy(
                    emulationRunMode = CardEmulationRunMode.TAG_EMULATION,
                    activeEmulationTier = tier,
                    statusBannerZh = msg
                )
            }
        }
    }

    fun deleteEmulationCardSlot(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.emulationCardSlotDao().deleteById(id)
        }
    }

    // ==================== 7. 八大进阶增强入口：读后实时模拟、本机自刷、支付宝小蓝环、温控节流、多扇区与卡品分类 ====================

    /** 【功能 1】读取完卡片后一键「立即实时模拟」：自动联动标签仿真监听态 + Android 15+ 免Root OEM/NCI -> Root -> 标准 HCE！ */
    fun instantEmulateLatestReadCard(alsoSaveToSlot: Boolean = true) {
        val report = _uiState.value.latestReport
        if (report == null) {
            _uiState.update { it.copy(statusBannerZh = "请先贴卡读取一张卡片，随后即可一键实时模拟") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在启动标签仿真 (${report.uidColonHex})...") }
            // 暂停主动读卡轮询以便外部读卡器/手机能检测到本机卡模拟信号
            c.nfcController.setTagEmulationListenMode(true)
            val res = c.rootManager.instantEmulateInspectedCard(report, c.noRootUidEmulator)
            val cat = CardProductClassifier.classifyInspectedReport(report)
            val semanticSlotName = CardProductClassifier.deriveSemanticPrimaryTitle(report)
            val hceHex = if (report.ndefRecords.isNotEmpty()) {
                NdefCodec.encodeModelsToNdefBytes(report.ndefRecords).toHexString()
            } else ""
            val recordsJson = if (report.ndefRecords.isNotEmpty()) {
                Json.encodeToString(report.ndefRecords)
            } else ""
            val fullJson = c.tagInspector.exportReportJson(report)

            if (alsoSaveToSlot) {
                val normUid = c.historyAndTemplateRepo.normalizeUid(report.uidHex)
                val existing = c.database.emulationCardSlotDao().findByUid(normUid)
                c.database.emulationCardSlotDao().deactivateAll()
                c.database.emulationCardSlotDao().upsert(
                    EmulationCardSlotEntity(
                        id = existing?.id ?: 0,
                        slotName = semanticSlotName,
                        uidHex = normUid,
                        categoryCode = cat,
                        sakByte = report.sakHex?.toIntOrNull(16) ?: 0x08,
                        hceNdefHex = hceHex,
                        fullReportJson = fullJson,
                        ndefRecordsJson = recordsJson,
                        isActive = true
                    )
                )
            }

            res.onSuccess { (tier, message) ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        emulationRunMode = CardEmulationRunMode.TAG_EMULATION,
                        activeEmulationTier = tier,
                        statusBannerZh = "$message（已自动暂停读卡轮询，切入被动监听态）"
                    )
                }
            }.onFailure { e ->
                // 即使纯 UID 在无 Root/Android 14 机器上无法固定硬件 UID，也将卡片保存至卡槽并开启 HCE 被动监听演示
                CardEmulationHceService.allowExternalWrite = false
                if (report.ndefRecords.isEmpty()) {
                    CardEmulationHceService.emulatedNdefPayload = NdefCodec.encodeModelsToNdefBytes(
                        listOf(NdefRecordModel.PlainText("NFCToolbox Card: $semanticSlotName (${report.uidHex})"))
                    )
                }
                _uiState.update {
                    it.copy(
                        busy = false,
                        emulationRunMode = CardEmulationRunMode.TAG_EMULATION,
                        activeEmulationTier = EmulationActiveTier.STANDARD_HCE_ONLY,
                        statusBannerZh = "已开启标准 HCE 监听并保存卡槽「$semanticSlotName」（注：${e.message}）"
                    )
                }
            }
        }
    }

    /** 停止全部底层卡片模拟、退出被动监听态恢复主动读卡轮询，并无损还原原机 NFC 快照参数 */
    fun stopAllEmulationAndRestoreDefault() {
        viewModelScope.launch(Dispatchers.IO) {
            c.nfcController.setTagEmulationListenMode(false)
            CardEmulationHceService.allowExternalWrite = false
            c.database.emulationCardSlotDao().deactivateAll()
            val noRootMsg = c.noRootUidEmulator.deactivateAndRestoreNoRootUid().getOrNull()
            val rootMsg = if (_uiState.value.activeEmulationTier == EmulationActiveTier.ROOT_LIBNFC_CONF) {
                c.rootManager.restoreOriginalNfcConfig().getOrNull()
            } else null
            _uiState.update {
                it.copy(
                    activeEmulationTier = EmulationActiveTier.NONE,
                    statusBannerZh = (rootMsg ?: noRootMsg ?: "已停用标签仿真") + " · 已恢复主动读卡轮询"
                )
            }
        }
    }

    /** 一键尝试通过已运行的 Shizuku 授予免 Root 卡片模拟所需的 WRITE_SECURE_SETTINGS 权限 */
    fun tryGrantNoRootShizukuPermission() {
        viewModelScope.launch(Dispatchers.IO) {
            val res = c.noRootUidEmulator.tryAutoGrantWriteSecureSettings()
            _uiState.update { it.copy(statusBannerZh = res.getOrElse { e -> e.message ?: "授权失败" }) }
        }
    }

    fun getAdbWriteSecureSettingsCommand(): String = c.noRootUidEmulator.getManualAdbGrantCommand()

    /** 【功能 2】本机免卡「自刷卡测试器」：无需第二台手机或实体白卡，直接在本机预检并真实触发测试（如启动王者荣耀/音乐/小蓝环）！ */
    fun diagnoseSelfTapOnThisPhone(context: Context, recordsOverride: List<NdefRecordModel>? = null) {
        val targetRecords = recordsOverride
            ?: _uiState.value.pendingWriteRecords.ifEmpty { _uiState.value.latestReport?.ndefRecords.orEmpty() }
        val diag = SelfTapLoopbackEngine.diagnoseOnThisPhone(context, targetRecords)
        _uiState.update { it.copy(latestSelfTapDiagnosis = diag, statusBannerZh = diag.detailExplanationZh) }
    }

    fun executeSelfTapOnThisPhone(context: Context, recordsOverride: List<NdefRecordModel>? = null) {
        val targetRecords = recordsOverride
            ?: _uiState.value.pendingWriteRecords.ifEmpty { _uiState.value.latestReport?.ndefRecords.orEmpty() }
        viewModelScope.launch {
            val res = SelfTapLoopbackEngine.executeSelfTapNow(
                context = context,
                records = targetRecords,
                taskOrchestrator = c.taskOrchestrator,
                onWorkflowTriggered = { wfId -> executeSavedWorkflowIfTriggered(context, wfId) }
            )
            _uiState.update { it.copy(statusBannerZh = res.getOrElse { e -> "本机自刷未触发：${e.message}" }) }
        }
    }

    /** 【功能 3 & 5】本机负压/温控采样、并发线程与射频冷却间隔调节、无内置词库的多线程外部密钥导入、多扇区按需选择 */
    fun refreshDeviceLoadSnapshot() {
        val snap = c.loadGovernor.sampleDeviceLoad(c.app)
        _uiState.update { it.copy(latestDeviceLoadSnapshot = snap, statusBannerZh = snap.loadAdviceZh) }
    }

    fun updateKeyScanConcurrencyAndCooldown(workerThreads: Int, rfCooldownMs: Long, autoThrottle: Boolean = true) {
        c.loadGovernor.updateTuningConfig(workerThreads, rfCooldownMs, autoThrottle)
        _uiState.update {
            it.copy(statusBannerZh = "已更新密钥扫描调度：并发线程=${c.loadGovernor.tuningConfig.value.workerThreads}，射频冷却间隔=${rfCooldownMs}ms")
        }
    }

    fun importExternalKeyDictionaryParallel(rawText: String, groupName: String = "用户外部导入") {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在按本机负压策略多线程解析与去重外部密钥...") }
            val uniqueKeys = c.loadGovernor.parseUserKeyStreamParallel(rawText, c.app)
            c.database.keyDictionaryDao().insertAll(uniqueKeys.map { KeyDictionaryEntity(keyHex = it, groupName = groupName) })
            _uiState.update {
                it.copy(busy = false, statusBannerZh = "外部密钥导入完成：共去重入库 ${uniqueKeys.size} 条合法 6 字节密钥（本软件绝不内置破解词库）")
            }
        }
    }

    /** 设置按需读取或按需写入的 M1 指定扇区集合（传 null 代表操作全部扇区） */
    fun configureSelectedMifareSectors(sectors: Set<Int>?) {
        _uiState.update {
            it.copy(
                selectedMifareSectors = sectors?.takeIf { s -> s.isNotEmpty() },
                statusBannerZh = if (sectors.isNullOrEmpty()) "已切换为：读写全部扇区"
                else "已指定按需操作多扇区：${sectors.sorted().joinToString(",")}"
            )
        }
    }

    /** 【功能 7】卡品分类筛选、自定义分类创建与卡片分类改派 */
    fun selectCategoryFilter(categoryCode: String) {
        _uiState.update { it.copy(selectedCategoryFilter = categoryCode) }
    }

    fun createOrUpdateCustomCategory(code: String, displayNameZh: String, iconKey: String = "label") {
        viewModelScope.launch(Dispatchers.IO) {
            c.historyAndTemplateRepo.addOrUpdateCustomCategory(code, displayNameZh, iconKey)
            _uiState.update { it.copy(statusBannerZh = "已保存卡品分类：$displayNameZh") }
        }
    }

    fun deleteCustomCategory(code: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.historyAndTemplateRepo.deleteCustomCategory(code)
        }
    }

    fun assignReadHistoryCategory(historyId: Long, categoryCode: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.historyAndTemplateRepo.updateReadCategory(historyId, categoryCode)
        }
    }

    /**
     * 【功能 8】支付宝「碰一碰 / 小蓝环收款贴」精准解析 · 蓝环参数自定义 / NFC实卡读取补充 · 严格两步写入
     * 1. 提取 https://qr.alipay.com/fkx14683e6wzxxymurum0eb?t=... 中的 fkx14683e6wzxxymurum0eb
     * 2. 拼接至默认模板（无蓝环）或商家自定义/NFC读取的蓝环模板（支持 noT% 等商家参数）
     * 3. 严格锁定两步顺序写入：① https://render.alipay.com/p/s/ulink/sn?... -> ② com.eg.android.AlipayGphone（绝不可反！）
     */
    fun buildAlipayRingFromInput(
        rawQrUrlOrCode: String,
        mode: AlipayRingEncodingMode = AlipayRingEncodingMode.OFFICIAL_BLUE_RING_ULINK_AND_AAR,
        lockPolicy: AlipayTagLockPolicy = AlipayTagLockPolicy.LEAVE_UNLOCKED,
        password4Hex: String = "",
        templateOverride: AlipayBlueRingTemplateConfig? = null
    ) {
        val effectiveTemplate = templateOverride ?: _uiState.value.alipayBlueRingTemplate
        AlipayTouchAndRingEngine.buildAlipayRingFromInput(
            rawQrUrlOrCode = rawQrUrlOrCode,
            mode = mode,
            templateConfig = effectiveTemplate
        ).onSuccess { res ->
            _uiState.update {
                it.copy(
                    activeMode = ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG,
                    alipayBlueRingTemplate = effectiveTemplate,
                    latestAlipayRingBuild = res,
                    pendingWriteRecords = res.records,
                    pendingAlipayLockPolicy = lockPolicy,
                    pendingAlipayPassword4Hex = password4Hex,
                    alipayRingHistory = prependAlipayHistory(it.alipayRingHistory, res),
                    statusBannerZh = "已提取参数 [${res.extractedCodeToken}] 并生成严格双步骤待写数据 (${res.totalType2Bytes} 字节)"
                )
            }
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = "解析或拼接支付宝收款码失败：${e.message}") }
        }
    }

    fun decodeAlipayQrBitmapAndPrepareRing(
        qrBitmap: Bitmap,
        mode: AlipayRingEncodingMode = AlipayRingEncodingMode.OFFICIAL_BLUE_RING_ULINK_AND_AAR,
        lockPolicy: AlipayTagLockPolicy = AlipayTagLockPolicy.LEAVE_UNLOCKED,
        password4Hex: String = "",
        templateOverride: AlipayBlueRingTemplateConfig? = null
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            AlipayTouchAndRingEngine.decodeQrFromBitmap(qrBitmap).onSuccess { decodedUrl ->
                buildAlipayRingFromInput(decodedUrl, mode, lockPolicy, password4Hex, templateOverride)
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "未能从图片识别出收款码二维码：${e.message}") }
            }
        }
    }

    /** 商家手动自定义蓝环基底模板或粘贴蓝环商家参数（如 noT% 之后的参数）；若当前已提取了收款码则实时自动重拼链接 */
    fun updateAlipayBlueRingTemplate(
        prefixTemplateUrl: String = AlipayTouchAndRingEngine.DEFAULT_BLUE_RING_URL_PREFIX,
        blueRingMerchantParam: String = "",
        customFullUrlOverride: String = ""
    ) {
        val newTpl = AlipayBlueRingTemplateConfig(
            prefixTemplateUrl = prefixTemplateUrl.ifBlank { AlipayTouchAndRingEngine.DEFAULT_BLUE_RING_URL_PREFIX },
            blueRingMerchantParam = blueRingMerchantParam.trim(),
            existingCodeTokenFromNfc = _uiState.value.alipayBlueRingTemplate.existingCodeTokenFromNfc,
            customFullUrlOverride = customFullUrlOverride.trim(),
            sourceDescriptionZh = if (blueRingMerchantParam.isNotBlank() || customFullUrlOverride.isNotBlank() ||
                prefixTemplateUrl.trim() != AlipayTouchAndRingEngine.DEFAULT_BLUE_RING_URL_PREFIX
            ) "商家自定义蓝环配置" else "默认模板（无实体蓝环通用）"
        )
        val existingRawInput = _uiState.value.latestAlipayRingBuild?.rawQrInput.orEmpty()
        if (existingRawInput.isNotBlank() || newTpl.customFullUrlOverride.isNotBlank()) {
            buildAlipayRingFromInput(
                rawQrUrlOrCode = existingRawInput,
                lockPolicy = _uiState.value.pendingAlipayLockPolicy,
                password4Hex = _uiState.value.pendingAlipayPassword4Hex,
                templateOverride = newTpl
            )
        } else {
            _uiState.update {
                it.copy(
                    alipayBlueRingTemplate = newTpl,
                    statusBannerZh = "已更新蓝环模板配置（${newTpl.sourceDescriptionZh}）"
                )
            }
        }
    }

    /** 一键恢复默认无蓝环标准模板 */
    fun resetAlipayBlueRingTemplateToDefault() {
        updateAlipayBlueRingTemplate(
            prefixTemplateUrl = AlipayTouchAndRingEngine.DEFAULT_BLUE_RING_URL_PREFIX,
            blueRingMerchantParam = "",
            customFullUrlOverride = ""
        )
    }

    /** 开启「NFC 直接贴实体蓝环读取提取商家参数并补充」模式 */
    fun startReadPhysicalBlueRingMode() {
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.READ_ALIPAY_BLUE_RING_TEMPLATE,
                statusBannerZh = "请将已有的支付宝实体小蓝环或旧收款贴靠近手机 NFC / 外接读卡器以读取提取补充"
            )
        }
    }

    /** 若用户刚在普通读卡模式下读过一张蓝环，无需重刷卡，直接一键提取其商家模板/参数并融合补充 */
    fun applyLatestReadCardAsAlipayBlueRingTemplate(optionalNewQrInput: String = "") {
        val records = _uiState.value.latestReport?.ndefRecords.orEmpty()
        AlipayTouchAndRingEngine.extractTemplateFromPhysicalBlueRing(records).onSuccess { tpl ->
            val qrInput = optionalNewQrInput.ifBlank { _uiState.value.latestAlipayRingBuild?.rawQrInput.orEmpty() }
            buildAlipayRingFromInput(
                rawQrUrlOrCode = qrInput,
                lockPolicy = _uiState.value.pendingAlipayLockPolicy,
                password4Hex = _uiState.value.pendingAlipayPassword4Hex,
                templateOverride = tpl
            )
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = e.message ?: "当前已读卡片不包含可提取的蓝环数据") }
        }
    }

    fun clearAlipayRingHistory() {
        _uiState.update { it.copy(alipayRingHistory = emptyList(), statusBannerZh = "已清空碰一碰收款码拼接历史记录") }
    }

    /** 统一应用任意「支付宝碰一下 / 小程序」场景构建结果并进入贴卡即写态 */
    fun applyAlipaySceneBuildResult(
        result: Result<AlipayRingBuildResult>,
        lockPolicy: AlipayTagLockPolicy = _uiState.value.pendingAlipayLockPolicy,
        password4Hex: String = _uiState.value.pendingAlipayPassword4Hex
    ) {
        result.onSuccess { res ->
            _uiState.update {
                it.copy(
                    activeMode = ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG,
                    latestAlipayRingBuild = res,
                    pendingWriteRecords = res.records,
                    pendingWriteBudget = NdefCapacityEstimator.estimateBudget(res.records),
                    pendingAlipayLockPolicy = lockPolicy,
                    pendingAlipayPassword4Hex = password4Hex,
                    alipayRingHistory = prependAlipayHistory(it.alipayRingHistory, res),
                    statusBannerZh = "已生成「${res.sceneType.titleZh}」待写载荷 (${res.totalType2Bytes}B)，直接贴空白卡即可写入！"
                )
            }
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = "生成失败：${e.message}") }
        }
    }

    /** 一键生成并准备碰一碰社交/音乐主页名片 */
    fun prepareSocialHomepageBusinessCard(
        platform: SocialCardPlatform,
        rawUrlOrIdInput: String,
        preferDirectScheme: Boolean = true,
        includeTargetAppAar: Boolean = true
    ) {
        SocialBusinessCardEngine.buildSocialHomepageRecords(
            platform = platform,
            rawUrlOrIdInput = rawUrlOrIdInput,
            preferDirectScheme = preferDirectScheme,
            includeTargetAppAar = includeTargetAppAar
        ).onSuccess { records ->
            prepareWriteRecords(records)
            _uiState.update {
                it.copy(statusBannerZh = "已生成「${platform.titleZh}」碰一碰名片 (${records.size} 条记录)，请贴空白 NFC 贴纸写入")
            }
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = e.message ?: "生成社交名片失败") }
        }
    }

    private fun prependAlipayHistory(
        current: List<AlipayRingHistoryItem>,
        res: AlipayRingBuildResult
    ): List<AlipayRingHistoryItem> {
        val key = "${res.extractedCodeToken}|${res.usedBlueRingMerchantParam}"
        val filtered = current.filterNot { "${it.extractedCodeToken}|${it.blueRingMerchantParam}" == key }
        val item = AlipayRingHistoryItem(
            rawQrInput = res.rawQrInput,
            extractedCodeToken = res.extractedCodeToken,
            blueRingMerchantParam = res.usedBlueRingMerchantParam,
            generatedFullUrl = res.generatedOuterUrlOrScheme,
            alipayPackageAar = res.targetAppPackage
        )
        return (listOf(item) + filtered).take(50)
    }

    fun startRootUidEmulation(uidHex: String, sakByte: Int = 0x08, ndefForHce: List<NdefRecordModel>? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!ndefForHce.isNullOrEmpty()) {
                CardEmulationHceService.emulatedNdefPayload = NdefCodec.encodeModelsToNdefBytes(ndefForHce)
            }
            val res = c.rootManager.applyRootUidEmulation(uidHex, sakByte)
            _uiState.update { it.copy(statusBannerZh = res.getOrElse { e -> e.message ?: "Root 模拟失败" }) }
        }
    }

    fun restoreRootDefaultNfc() {
        viewModelScope.launch(Dispatchers.IO) {
            val res = c.rootManager.restoreOriginalNfcConfig()
            _uiState.update { it.copy(statusBannerZh = res.getOrElse { e -> e.message ?: "恢复失败" }) }
        }
    }

    fun restartSystemNfcService(hardKillDaemon: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = c.rootManager.restartNfcSystemService(hardKillDaemon)
            _uiState.update {
                it.copy(statusBannerZh = res.fold({ "已通过 Root 重启系统 NFC 服务" }, { e -> "重启失败：${e.message}" }))
            }
        }
    }

    fun refreshNciLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            c.rootManager.captureNciDebugSnapshot()
        }
    }

    // ==================== 8. 十大外接专业设备中心 (532 / 532Pro / 熊猫全系 / 654 / 122 / 变色龙 / Chameleon Ultra) ====================

    /** 一键全自动探测并握手对接外设（插上 OTG 自动触发，或点击按钮自动完成 USB -> 已配对蓝牙 -> 附近 BLE 扫描 + 协议帧握手） */
    fun autoDetectAndConnectExternalReader(scanBleIfNoneAttached: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在自动检测并握手识别外接读卡器/变色龙...") }
            c.externalReaderHub.autoDetectAndConnectFirstAvailable(scanBleIfNoneAttached).onSuccess { st ->
                val probe = c.externalReaderHub.latestAutoProbeReport.value
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusBannerZh = "已自动识别并连接：${st.deviceName} (${st.firmwareVersion})" +
                            (probe?.let { p -> " · ${p.handshakeEvidenceZh}" }.orEmpty())
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "自动对接提示：${e.message}") }
            }
        }
    }

    /** 刷新当前插入手机 Type-C OTG 的 USB 读卡器与已配对的熊猫/变色龙蓝牙外设 */
    fun refreshUsbAndPairedExternalReaders() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = c.externalReaderHub.refreshAttachedUsbAndBondedBluetoothDevices()
            _uiState.update {
                it.copy(statusBannerZh = if (list.isEmpty()) "未检测到已插入的 OTG 读卡器或已配对蓝牙外设，可点击蓝牙扫描搜索附近熊猫/变色龙" else "已发现 ${list.size} 台可用外接设备")
            }
        }
    }

    /** 主动扫描附近低功耗蓝牙 BLE 外设（熊猫🐼3代Pro / 熊猫🐼3代Ultra / 熊猫🐼2代 / 熊猫🐼青春版 / Chameleon Ultra） */
    fun scanBleExternalReaders(durationMs: Long = 4000L) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在无线扫描附近的熊猫/变色龙 BLE 读卡器...") }
            c.externalReaderHub.scanNearbyBleReaders(durationMs).onSuccess { list ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "BLE 扫描完成：共发现 ${list.size} 台外接读写/变色龙设备") }
            }.onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "蓝牙扫描提示：${e.message}") }
            }
        }
    }

    /** 连接指定的外接读卡器或变色龙设备（支持手动覆写型号，如将通用 CH340 串口指定为 532 / 654 / 熊猫青春版） */
    fun connectExternalReader(target: DiscoveredExternalDevice, overrideModel: ExternalReaderModel? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在握手连接 ${overrideModel?.displayNameZh ?: target.guessedModel.displayNameZh}...") }
            c.externalReaderHub.connectDiscoveredDevice(target, overrideModel).onSuccess { st ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusBannerZh = "外设已连接：${st.deviceName} (${st.firmwareVersion})" +
                            (st.batteryPercent?.let { p -> " · 电量 $p%" }.orEmpty())
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "连接外设失败：${e.message}") }
            }
        }
    }

    fun disconnectExternalReader() {
        c.externalReaderHub.disconnectCurrent()
        _uiState.update { it.copy(statusBannerZh = "已安全断开外接读卡器连接，恢复使用手机内置 NFC") }
    }

    /** 使用已连接的外接读卡器执行高频寻卡并自动触发当前选中的任何读写/克隆/小蓝环/M1转储模式！ */
    fun triggerExternalReaderHfAction() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在通过外接读卡器感应 13.56MHz 高频卡片...") }
            c.externalReaderHub.pollHfCardOnceAndDispatch().onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = e.message ?: "外接设备未读到卡片") }
            }
        }
    }

    /**
     * 一键自动读卡：无需手动选择卡型。优先感应 13.56MHz 高频卡（M1/NTAG/Ultralight/DESFire/IC 等全部自动识别），
     * 若未读到且设备支持低频，则自动尝试 125kHz ID 卡。用户只管贴卡，卡型由软件自动判定。
     */
    fun autoReadExternalCard() {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver
            if (drv == null) {
                _uiState.update { it.copy(statusBannerZh = "请先连接外接读卡器（532 / 熊猫 / 654 / 变色龙）") }
                return@launch
            }
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在自动识别卡片（高频优先，无需手动选卡型）...") }
            // 1) 先试高频（自动识别所有 13.56MHz 卡型）
            val hfRes = c.externalReaderHub.pollHfCardOnceAndDispatch()
            if (hfRes.isSuccess) {
                _uiState.update { it.copy(statusBannerZh = "高频卡片已感应，正在自动解析卡型与内容...") }
                return@launch
            }
            // 2) 高频未读到，若设备支持低频则自动尝试 ID 卡
            if (drv.model.supportsLf125KhzId) {
                _uiState.update { it.copy(statusBannerZh = "高频未感应到卡片，自动尝试低频 ID 卡...") }
                val lfRes = runCatching { drv.scanLfIdCard(LfIdCardFormat.EM410X_125KHZ) }.getOrNull()
                if (lfRes != null) {
                    val lfEv = CardProductClassifier.classifyLfIdCardDetailed(lfRes)
                    c.historyAndTemplateRepo.recordLfIdRead(lfRes, drv.model.displayNameZh)
                    _uiState.update {
                        it.copy(
                            busy = false,
                            latestLfIdScanResult = lfRes,
                            latestClassificationEvidence = lfEv,
                            statusBannerZh = "自动读取成功 [${lfEv.categoryNameZh}]：${lfRes.summaryZh}"
                        )
                    }
                    return@launch
                }
                _uiState.update { it.copy(busy = false, statusBannerZh = "贴卡后仍未感应到卡片，请调整卡片位置重试") }
            } else {
                _uiState.update { it.copy(busy = false, statusBannerZh = "未感应到高频卡片（${drv.model.displayNameZh} 仅支持 13.56MHz 高频，不支持低频 ID）") }
            }
        }
    }

    /** 外接设备专属绝技 1：读取 125kHz ~ 500kHz 低频/偏频门禁 ID 卡 (EM4100 / HID Prox / Viking / 偏频卡) */
    fun scanExternalLfIdCard(format: LfIdCardFormat = LfIdCardFormat.EM410X_125KHZ) {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver
            if (drv == null) {
                _uiState.update { it.copy(statusBannerZh = "请先连接支持低频 ID 的外设（熊猫全系 / 654 / Chameleon Ultra）") }
                return@launch
            }
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在通过 ${drv.model.displayNameZh} 扫描 ${format.labelZh}...") }
            val res = runCatching { drv.scanLfIdCard(format) }.getOrNull()
            if (res != null) {
                val lfEv = CardProductClassifier.classifyLfIdCardDetailed(res)
                c.historyAndTemplateRepo.recordLfIdRead(res, drv.model.displayNameZh)
                _uiState.update {
                    it.copy(
                        busy = false,
                        latestLfIdScanResult = res,
                        latestClassificationEvidence = lfEv,
                        statusBannerZh = "低频 ID 读取成功 [${lfEv.categoryNameZh}]：${res.summaryZh}"
                    )
                }
            } else {
                _uiState.update { it.copy(busy = false, statusBannerZh = "未在外接设备低频线圈上感应到 ID 卡") }
            }
        }
    }

    /** 外接设备专属绝技 2：将 5 字节 (10位Hex) ID 卡号烧录写入 T5577 空白复制卡 */
    fun writeExternalLfIdToT5577(id10Hex: String, password8Hex: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver
            if (drv == null) {
                _uiState.update { it.copy(statusBannerZh = "请先连接支持 T5577 写卡的外接设备") }
                return@launch
            }
            val cleanHex = id10Hex.replace(Regex("[:\\s\\-]"), "").uppercase()
            val idBytes = runCatching { cleanHex.hexToByteArray() }.getOrElse { ByteArray(0) }
            val pwdBytes = password8Hex?.takeIf { it.length == 8 }?.let { runCatching { it.hexToByteArray() }.getOrNull() }
            val res = drv.writeLfIdToT5577(idBytes, pwdBytes)
            _uiState.update { it.copy(statusBannerZh = res.getOrElse { e -> "T5577 写卡失败：${e.message}" }) }
        }
    }

    /** 外接设备专属绝技 3：一键将加密 M1 多扇区完整镜像烧录至「变色龙 / Chameleon Ultra / 熊猫3代Pro / 熊猫3代Ultra」硬件卡槽实现 100% 全扇区加密模拟！ */
    fun uploadDumpToExternalHardwareSlot(
        slotIndex1Based: Int,
        dump: MifareCardDump? = _uiState.value.latestDump,
        nickname: String = "",
        enableDetectionLog: Boolean = true
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver
            if (drv == null) {
                _uiState.update { it.copy(statusBannerZh = "请先连接变色龙 / Chameleon Ultra / 熊猫3代Pro / 熊猫3代Ultra") }
                return@launch
            }
            if (dump == null) {
                _uiState.update { it.copy(statusBannerZh = "请先读取或选择一份 Mifare 扇区 Dump 镜像") }
                return@launch
            }
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在向 ${drv.model.displayNameZh} 卡槽 #$slotIndex1Based 写入全扇区加密模拟数据...") }
            val res = drv.uploadMifareDumpToSlot(slotIndex1Based, dump, nickname, enableDetectionLog)
            c.externalReaderHub.refreshHardwareSlots()
            _uiState.update { it.copy(busy = false, statusBannerZh = res.getOrElse { e -> "上传硬件卡槽失败：${e.message}" }) }
        }
    }

    /** 将低频 ID 卡号存入变色龙 / 熊猫3代Pro / 熊猫3代Ultra 低频模拟卡槽 */
    fun uploadLfIdToExternalHardwareSlot(slotIndex1Based: Int, id10Hex: String, nickname: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver ?: return@launch
            val idBytes = runCatching { id10Hex.replace(":", "").trim().hexToByteArray() }.getOrElse { ByteArray(0) }
            val res = drv.uploadLfIdToSlot(slotIndex1Based, idBytes, nickname)
            c.externalReaderHub.refreshHardwareSlots()
            _uiState.update { it.copy(statusBannerZh = res.getOrElse { e -> "上传低频模拟卡槽失败：${e.message}" }) }
        }
    }

    fun switchExternalHardwareActiveSlot(slotIndex1Based: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver ?: return@launch
            drv.switchActiveSlot(slotIndex1Based).onSuccess {
                c.externalReaderHub.refreshHardwareSlots()
                _uiState.update { it.copy(statusBannerZh = "已切换 ${drv.model.displayNameZh} 当前激活模拟卡槽至 #$slotIndex1Based") }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "切换硬件卡槽失败：${e.message}") }
            }
        }
    }

    /** 熊猫3代Pro / 熊猫3代Ultra / Chameleon Ultra 专属：开启或关闭 Amiibo 无限刷自动随机换 UID 模式 */
    fun setExternalAmiiboAutoRotate(slotIndex1Based: Int, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver ?: return@launch
            val res = drv.setAmiiboAutoRotateUid(slotIndex1Based, enabled)
            _uiState.update { it.copy(statusBannerZh = res.getOrElse { e -> e.message ?: "设置失败" }) }
        }
    }

    /** 拉取变色龙 / 熊猫 / GP3 硬件在门禁刷卡头现场采集的 18 字节认证交互日志，并同步生成开放 `.mfkey32.log` 文本（不封锁任何外部算密对接） */
    fun pullExternalReaderDetectionLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver ?: return@launch
            val logs = drv.readAuthDetectionLogs()
            val mfkeyText = ExternalKeyRecoveryBridge.exportDetectionLogsAsMfkey32Text(logs)
            _uiState.update {
                it.copy(
                    latestDetectionLogs = logs,
                    exportedMfkey32LogText = mfkeyText,
                    statusBannerZh = if (logs.isEmpty()) "硬件探测日志为空" else "已拉取 ${logs.size} 条门禁头认证探测记录（可一键导出 .mfkey32.log 或转发给您的外部算密工具）"
                )
            }
        }
    }

    // ==================== 9. 开放架构接口：用户自定义机组 · 底层指令零封锁透传 · 外部算密桥接 ====================

    /** 开关「无限制专家模式」（遵循「可提示不参与，但绝不封锁功能」原则：由用户自主接管尾块/特殊卡种底层读写与模拟） */
    fun setUnrestrictedExpertMode(enabled: Boolean) {
        cn.nfctoolbox.protocol.TransitWriteSafetyGuard.globalUnrestrictedExpertMode = enabled
        viewModelScope.launch { c.preferences.setUnrestrictedExpertMode(enabled) }
        _uiState.update {
            it.copy(
                unrestrictedExpertMode = enabled,
                statusBannerZh = if (enabled) "已开启无限制专家模式：底层指令与全扇区/特殊卡种操作已完全放行" else "已恢复标准防误刷保护模式"
            )
        }
    }

    /** 保存用户完全自定义的外接读写器/变色龙硬件描述档（自定义 VID:PID、波特率、BLE UUID、协议族、初始化帧） */
    fun saveUserCustomReaderProfile(profile: UserCustomReaderProfile) {
        c.externalReaderHub.upsertCustomProfile(profile)
        _uiState.update { it.copy(statusBannerZh = "已保存自定义外接设备配置：${profile.displayName}") }
    }

    fun deleteUserCustomReaderProfile(profileId: String) {
        c.externalReaderHub.deleteCustomProfile(profileId)
    }

    fun connectExternalWithCustomProfile(target: DiscoveredExternalDevice, profile: UserCustomReaderProfile) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在按用户自定义配置 [${profile.displayName}] 连接设备...") }
            c.externalReaderHub.connectWithCustomProfile(target, profile).onSuccess { st ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "自定义设备已连接：${st.deviceName} (${st.firmwareVersion})") }
            }.onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "自定义设备连接失败：${e.message}") }
            }
        }
    }

    /** 零封锁底层固件指令直通（支持 GP3/ChameleonUltra 任意 CMD 如 2002~2012、PN532 任意 D4 指令、ACR122 隧道指令） */
    fun sendRawExternalCommand(opcodeOrCmd: Int, payloadHex: String = "", timeoutMs: Int = 3000) {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver
            if (drv == null) {
                _uiState.update { it.copy(statusBannerZh = "请先连接外接设备") }
                return@launch
            }
            val clean = payloadHex.replace(Regex("[:\\s\\-]"), "")
            val payload = if (clean.isEmpty()) ByteArray(0) else runCatching { clean.hexToByteArray() }.getOrElse {
                _uiState.update { it.copy(statusBannerZh = "载荷 Hex 格式非法") }
                return@launch
            }
            runCatching { drv.executeRawCustomCommand(opcodeOrCmd, payload, timeoutMs) }
                .onSuccess { resp ->
                    val hex = resp.toHexString()
                    _uiState.update { it.copy(latestRawExternalResponseHex = hex, statusBannerZh = "指令 #$opcodeOrCmd 响应 (${resp.size}B)：$hex") }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(statusBannerZh = "指令 #$opcodeOrCmd 执行返回：${e.message}") }
                }
        }
    }

    /** 零封锁物理通道原始字节流直通（Raw Hex In -> Raw Hex Out，兼容任何私有固件或 PM3 NG 帧） */
    fun sendRawExternalWireHex(rawWireHex: String, timeoutMs: Int = 2000) {
        viewModelScope.launch(Dispatchers.IO) {
            val drv = c.externalReaderHub.activeDriver ?: return@launch
            val tx = runCatching { rawWireHex.replace(Regex("[:\\s\\-]"), "").hexToByteArray() }.getOrNull() ?: return@launch
            runCatching { drv.transceiveRawWireBytes(tx, timeoutMs) }.onSuccess { rx ->
                val hex = rx.toHexString()
                _uiState.update { it.copy(latestRawExternalResponseHex = hex, statusBannerZh = "原始帧收发完成 (${rx.size}B)：$hex") }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "原始帧发送失败：${e.message}") }
            }
        }
    }

    /** 用户自主配置外部算密服务地址（如本地 Termux 127.0.0.1 端口或自建节点；本软件默认留空不内置） */
    fun configureUserExternalSolverEndpoint(endpointUrl: String) {
        ExternalKeyRecoveryBridge.userConfiguredSolverEndpointUrl = endpointUrl.trim()
        _uiState.update {
            it.copy(statusBannerZh = if (endpointUrl.isBlank()) "已清空外部算密端点配置" else "已保存用户自定义算密端点：$endpointUrl")
        }
    }

    /** 将当前侦测日志打包转发给用户自己配置的外部算密器/插件，并将算出的密钥自动回填入用户密钥本 */
    fun dispatchDetectionLogsToUserSolverAndImportKeys() {
        viewModelScope.launch(Dispatchers.IO) {
            val logs = _uiState.value.latestDetectionLogs
            if (logs.isEmpty()) {
                _uiState.update { it.copy(statusBannerZh = "当前没有可转发的门禁侦测日志，请先拉取外设日志") }
                return@launch
            }
            val bundle = ExternalSolverRequestBundle(
                requestType = "MFKEY32_DETECTION_LOGS",
                uidHex = logs.first().uidHex,
                detectionEntries = logs
            )
            ExternalKeyRecoveryBridge.dispatchToUserConfiguredSolver(bundle).onSuccess { keys ->
                val entities = keys.map { KeyDictionaryEntity(keyHex = it, groupName = "外部算密回填") }
                if (entities.isNotEmpty()) c.database.keyDictionaryDao().insertAll(entities)
                _uiState.update { it.copy(statusBannerZh = "外部算密完成：已自动导入 ${keys.size} 把密钥至本地密钥本") }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = e.message ?: "外部算密调用失败") }
            }
        }
    }

    /** 从任意外部算密工具输出的文本 / 剪贴板 / JSON 中一键提取全部 12 位密钥并写入本地密钥库 */
    fun importKeysFromExternalSolverOutput(rawText: String, sourceLabel: String = "用户导入密钥") {
        viewModelScope.launch(Dispatchers.IO) {
            val keys = ExternalKeyRecoveryBridge.parseRecoveredKeysFromExternalOutput(rawText)
            if (keys.isEmpty()) {
                _uiState.update { it.copy(statusBannerZh = "未在输入内容中识别到有效的 12 位十六进制密钥") }
                return@launch
            }
            c.database.keyDictionaryDao().insertAll(keys.map { KeyDictionaryEntity(keyHex = it, groupName = sourceLabel) })
            _uiState.update { it.copy(statusBannerZh = "已成功导入 ${keys.size} 把用户密钥") }
        }
    }

    // ==================== 11. Gen4 GUI (Ultimate Magic Card)、MTools BLE 全家桶、Pixl.js 与部分数据备份 ====================

    fun updateGen4GuiConfig(transform: (Gen4GuiConfigRequest) -> Gen4GuiConfigRequest) {
        _uiState.update { it.copy(gen4GuiConfig = transform(it.gen4GuiConfig)) }
    }

    fun randomizeGen4Uid() {
        _uiState.update { st ->
            val rnd = Gen4UltimateMagicEngine.generateRandomValidUidHex(st.gen4GuiConfig.uidLength)
            st.copy(
                gen4GuiConfig = st.gen4GuiConfig.copy(uidHex = rnd),
                statusBannerZh = "已随机生成合规 ${st.gen4GuiConfig.uidLength.labelEn} UID：$rnd"
            )
        }
    }

    fun autoRecommendGen4Preset(prefer4kWhenClassic: Boolean = false) {
        _uiState.update { st ->
            val updated = Gen4UltimateMagicEngine.recommendPreset(st.gen4GuiConfig, prefer4kWhenClassic)
            st.copy(
                gen4GuiConfig = updated,
                statusBannerZh = "已匹配推荐参数：SAK=${updated.sakHex}, ATQA=${updated.atqaHex}, 块数=${updated.blocksCount}"
            )
        }
    }

    fun fillGen4GuiFromLatestInspectedCard() {
        val rep = _uiState.value.latestReport
        if (rep == null) {
            _uiState.update { it.copy(statusBannerZh = "暂无已读取的原卡信息，请先读一张原卡后再一键提取") }
            return
        }
        _uiState.update { st ->
            val filled = Gen4UltimateMagicEngine.populateFromInspectionReport(rep, st.gen4GuiConfig.password4Hex)
            st.copy(gen4GuiConfig = filled, statusBannerZh = "已从原卡 (${rep.uidHex}) 提取全部参数至 Gen4 GUI")
        }
    }

    fun armGen4ReadConfig() {
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.GEN4_READ_CONFIG,
                statusBannerZh = "已就绪：请将 Gen4 Ultimate Magic Card 贴近手机或外接读卡器读取当前配置"
            )
        }
    }

    fun armGen4ExecuteConfig() {
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.GEN4_EXECUTE_GUI_CONFIG,
                statusBannerZh = "Gen4 配置已锁定就绪：请将 Gen4 魔术卡贴近感应区执行全量烧录"
            )
        }
    }

    fun executeGen4ViaConnectedExternalReader() {
        viewModelScope.launch(Dispatchers.IO) {
            c.externalReaderHub.pollHfCardOnceAndDispatch().onSuccess { extTag ->
                Gen4UltimateMagicEngine.executeGen4GuiConfig(extTag, _uiState.value.gen4GuiConfig).onSuccess { rep ->
                    _uiState.update { it.copy(latestGen4ExecutionReport = rep, statusBannerZh = rep.summaryZh) }
                }.onFailure { e ->
                    _uiState.update { it.copy(statusBannerZh = "外设执行 Gen4 配置失败：${e.message}") }
                }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = e.message ?: "外设未检测到卡片") }
            }
        }
    }

    fun armUniversalUidChanger(targetUidHex: String, mode: MagicUidWriteMode, sealUfuidAfter: Boolean = false) {
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.UNIVERSAL_UID_CHANGER,
                pendingUniversalUidHex = targetUidHex,
                pendingUniversalUidMode = mode,
                pendingSealUfuid = sealUfuidAfter,
                statusBannerZh = "UID 改写器已就绪 (${mode.labelZh} -> $targetUidHex)：请贴近目标魔术卡"
            )
        }
    }

    fun calculateHexAndChecksums(hexInput: String) {
        HexAndCrcCalculatorEngine.analyzeHex(hexInput).onSuccess { res ->
            _uiState.update { it.copy(latestHexCalculatorResult = res, statusBannerZh = "HEX 计算完成：CRC14A=${res.crc16Iso14443ALittleEndianHex}, XOR=${res.xor1ByteHex}, LRC=${res.twosComplementLrcHex}") }
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = e.message ?: "HEX 计算输入有误") }
        }
    }

    fun highlightMifareDumpBlock(
        sectorIndex: Int,
        blockIndexInSector: Int,
        blocksInSector: Int,
        blockHex32: String,
        uidLengthBytes: Int = 4,
        baselineBlockHex32: String? = null
    ): List<HighlightedByteSpan> = DumpByteSyntaxHighlighter.highlightMifareBlock(
        sectorIndex = sectorIndex,
        blockIndexInSector = blockIndexInSector,
        blocksInSector = blocksInSector,
        blockHex32 = blockHex32,
        uidLengthBytes = uidLengthBytes,
        baselineBlockHex32 = baselineBlockHex32
    )

    fun highlightUltralightPage(pageIndex: Int, totalPages: Int, pageHex8: String): List<HighlightedByteSpan> =
        DumpByteSyntaxHighlighter.highlightUltralightPage(pageIndex, totalPages, pageHex8)

    fun executeTerminalCliCommand(commandLine: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val entry = CliTerminalAndSnippetEngine.executeCliCommand(
                rawCommandLine = commandLine,
                activeTag = latestTagRef,
                externalDriver = c.externalReaderHub.activeDriver
            )
            _uiState.update {
                it.copy(
                    terminalLogs = (it.terminalLogs + entry).takeLast(300),
                    statusBannerZh = entry.messageZh.lineSequence().firstOrNull().orEmpty()
                )
            }
        }
    }

    fun saveCommandSnippet(snippet: CommandSnippet) {
        _uiState.update { st ->
            st.copy(
                commandSnippets = st.commandSnippets.filterNot { it.snippetId == snippet.snippetId } + snippet,
                statusBannerZh = "已保存指令片段：${snippet.title}"
            )
        }
    }

    fun deleteCommandSnippet(snippetId: String) {
        _uiState.update { st ->
            st.copy(commandSnippets = st.commandSnippets.filterNot { it.snippetId == snippetId })
        }
    }

    fun runCommandSnippet(snippet: CommandSnippet, extraVars: Map<String, String> = emptyMap()) {
        val st = _uiState.value
        val mergedVars = buildMap {
            put("UID", st.latestReport?.uidHex.orEmpty())
            put("PWD", st.gen4GuiConfig.password4Hex)
            putAll(extraVars)
        }
        val rendered = CliTerminalAndSnippetEngine.renderSnippetTemplate(snippet.cliCommandTemplate, mergedVars)
        executeTerminalCliCommand(rendered)
    }

    fun startContinuousTagScanner(deduplicateByUid: Boolean = true) {
        continuousScannerSession.deduplicateByUid = deduplicateByUid
        _uiState.update {
            it.copy(
                activeMode = ActiveTagMode.CONTINUOUS_TAG_SCANNER,
                continuousScannedTags = continuousScannerSession.snapshot(),
                statusBannerZh = "连续标签扫描器已启动（去重=${if (deduplicateByUid) "开启" else "关闭"}），请连续贴卡盘点"
            )
        }
    }

    fun clearContinuousTagScanner() {
        continuousScannerSession.clear()
        _uiState.update { it.copy(continuousScannedTags = emptyList(), statusBannerZh = "已清空连续扫描列表") }
    }

    fun exportContinuousScannerCsv(): String = continuousScannerSession.exportCsv()

    fun extractAndImportKeysFromDump(dump: MifareCardDump, targetGroupName: String = "转储提取_${dump.uidHex}") {
        viewModelScope.launch(Dispatchers.IO) {
            val keys = MifareKeyIntelligence.extractUniqueKeysFromDump(dump)
            if (keys.isEmpty()) {
                _uiState.update { it.copy(statusBannerZh = "该转储中未检测到可提取的有效扇区密钥") }
                return@launch
            }
            c.database.keyDictionaryDao().insertAll(keys.map { KeyDictionaryEntity(keyHex = it, groupName = targetGroupName) })
            val cardRec = MifareKeyIntelligence.buildCardHistoryKeyRecord(dump)
            _uiState.update {
                it.copy(
                    cardHistoryKeys = it.cardHistoryKeys + (dump.uidHex.uppercase() to cardRec),
                    statusBannerZh = "已从转储提取并去重导入 ${keys.size} 把密钥至分组「$targetGroupName」"
                )
            }
        }
    }

    fun quickConnectExternalReader(record: QuickConnectDeviceRecord? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            c.externalReaderHub.quickConnect(record).onSuccess { st ->
                _uiState.update { it.copy(statusBannerZh = "快速连接成功：${st.deviceName} (${st.firmwareVersion})") }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "快速连接失败：${e.message}") }
            }
        }
    }

    // --- Pixl.js / Allmiibo / AmiiboLink 无线文件与模拟控制 ---

    fun refreshPixlStorageAndFolder(folderPath: String = _uiState.value.pixlCurrentDir) {
        viewModelScope.launch(Dispatchers.IO) {
            val pixl = c.externalReaderHub.activeDriver as? PixlJsAndAmiiboLinkDriver
            if (pixl == null) {
                _uiState.update { it.copy(statusBannerZh = "请先通过蓝牙连接 Pixl.js / Allmiibo 设备") }
                return@launch
            }
            val drives = pixl.listPixlDrives().getOrDefault(emptyList())
            pixl.listPixlFolder(folderPath).onSuccess { entries ->
                _uiState.update {
                    it.copy(
                        pixlDrives = drives,
                        pixlCurrentDir = folderPath,
                        pixlFolderEntries = entries,
                        statusBannerZh = "Pixl.js 目录 $folderPath 读取成功（共 ${entries.size} 项）"
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "读取 Pixl.js 目录失败：${e.message}") }
            }
        }
    }

    fun uploadBinToPixlJs(targetPath: String, binBytes: ByteArray, note: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            val pixl = c.externalReaderHub.activeDriver as? PixlJsAndAmiiboLinkDriver
            if (pixl == null) {
                _uiState.update { it.copy(statusBannerZh = "请先连接 Pixl.js 设备") }
                return@launch
            }
            val meta = if (note.isNotBlank()) PixlFileMeta(notes = note) else null
            pixl.uploadPixlFile(targetPath, binBytes, meta).onSuccess { msg ->
                _uiState.update { it.copy(statusBannerZh = msg) }
                refreshPixlStorageAndFolder(_uiState.value.pixlCurrentDir)
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "上传至 Pixl.js 失败：${e.message}") }
            }
        }
    }

    fun setPixlAmiiboLinkMode(mode: AmiiboLinkWorkMode) {
        viewModelScope.launch(Dispatchers.IO) {
            val pixl = c.externalReaderHub.activeDriver as? PixlJsAndAmiiboLinkDriver
            if (pixl == null) {
                _uiState.update { it.copy(statusBannerZh = "请先连接 Pixl.js / AmiiboLink 设备") }
                return@launch
            }
            pixl.setAmiiboLinkMode(mode).onSuccess { msg ->
                _uiState.update { it.copy(statusBannerZh = msg) }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "切换 AmiiboLink 模式失败：${e.message}") }
            }
        }
    }

    // --- 全量备份 & 部分选择性备份 / 预览 / 增量或覆盖恢复 ---

    private fun currentAuxiliaryVaultItems(): AuxiliaryVaultItems = AuxiliaryVaultItems(
        customSchemeRules = c.schemeAndMusicEngine.getAllRules(),
        customReaderProfiles = c.externalReaderHub.userCustomProfiles.value,
        quickConnectDevices = c.externalReaderHub.quickConnectDevices.value,
        commandSnippets = _uiState.value.commandSnippets,
        cardHistoryKeys = _uiState.value.cardHistoryKeys.values.toList()
    )

    suspend fun exportSelectiveEncryptedVaultBackup(
        password: String,
        scope: BackupScopeFilter = BackupScopeFilter.fullAll()
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        c.backupManager.createSelectiveEncryptedBackup(password, scope, currentAuxiliaryVaultItems())
    }

    suspend fun exportSelectivePlainJsonBackup(
        scope: BackupScopeFilter = BackupScopeFilter.fullAll()
    ): Result<String> = withContext(Dispatchers.IO) {
        c.backupManager.exportSelectivePlainJson(scope, currentAuxiliaryVaultItems())
    }

    fun previewEncryptedVaultBackup(nfcbakBytes: ByteArray, password: String) {
        c.backupManager.previewEncryptedBackup(nfcbakBytes, password).onSuccess { manifest ->
            _uiState.update { it.copy(latestBackupPreview = manifest, statusBannerZh = "备份预览：${manifest.summaryZh}") }
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = "预览备份失败：${e.message}") }
        }
    }

    fun importSelectiveEncryptedVaultBackup(
        encryptedBytes: ByteArray,
        password: String,
        modulesToRestore: Set<BackupDataModule>? = null,
        strategy: RestoreConflictStrategy = RestoreConflictStrategy.MERGE_UPSERT
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在解密并按所选模块恢复备份...") }
            c.backupManager.restoreSelectiveEncryptedBackup(
                nfcbakBytes = encryptedBytes,
                password = password,
                modulesToRestore = modulesToRestore,
                strategy = strategy
            ).onSuccess { snapshot ->
                applyRestoredAuxiliaryItems(snapshot, modulesToRestore, strategy)
                val summary = EncryptedBackupCodec.summarizeSnapshot(snapshot).summaryZh
                _uiState.update { it.copy(busy = false, statusBannerZh = "部分/全量恢复完成：$summary") }
            }.onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "恢复失败：${e.message}") }
            }
        }
    }

    private fun applyRestoredAuxiliaryItems(
        snapshot: FullVaultSnapshot,
        modulesToRestore: Set<BackupDataModule>?,
        strategy: RestoreConflictStrategy
    ) {
        val effective = modulesToRestore ?: snapshot.includedModules.toSet()
        val replace = strategy == RestoreConflictStrategy.REPLACE_SELECTED_MODULES

        if (BackupDataModule.CUSTOM_SCHEME_RULES in effective && snapshot.customSchemeRules.isNotEmpty()) {
            val rulesJson = Json.encodeToString(snapshot.customSchemeRules)
            c.schemeAndMusicEngine.loadRulesFromJson(rulesJson)
            runCatching { c.customSchemeRulesFile.writeText(rulesJson) }
        }
        if (BackupDataModule.EXTERNAL_READER_PROFILES in effective) {
            if (replace) {
                c.externalReaderHub.userCustomProfiles.value.forEach { c.externalReaderHub.deleteCustomProfile(it.profileId) }
            }
            snapshot.customReaderProfiles.forEach { c.externalReaderHub.upsertCustomProfile(it) }
            if (snapshot.quickConnectDevices.isNotEmpty()) {
                val mergedQuick = if (replace) snapshot.quickConnectDevices
                else (snapshot.quickConnectDevices + c.externalReaderHub.quickConnectDevices.value).distinctBy { it.deviceId }
                c.externalReaderHub.restoreQuickConnectHistory(mergedQuick)
            }
        }
        if (BackupDataModule.COMMAND_SNIPPETS in effective) {
            _uiState.update { st ->
                val merged = if (replace) snapshot.commandSnippets
                else (st.commandSnippets.filterNot { old -> snapshot.commandSnippets.any { it.snippetId == old.snippetId } } + snapshot.commandSnippets)
                st.copy(commandSnippets = merged)
            }
        }
        if (BackupDataModule.MIFARE_KEYS in effective && snapshot.cardHistoryKeys.isNotEmpty()) {
            _uiState.update { st ->
                val incomingMap = snapshot.cardHistoryKeys.associateBy { it.uidHex.uppercase() }
                st.copy(cardHistoryKeys = if (replace) incomingMap else (st.cardHistoryKeys + incomingMap))
            }
        }
    }

    // ==================== 12. UI 便捷交互与细粒度数据维护扩展 ====================

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            c.preferences.setThemeMode(mode)
        }
    }

    fun updateAppLanguage(lang: AppLanguage) {
        viewModelScope.launch {
            c.preferences.setLanguage(lang)
        }
    }

    fun deleteReadHistoryItem(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.readHistoryDao().deleteById(id)
        }
    }

    fun deleteReadHistoryBatch(ids: List<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            c.historyAndTemplateRepo.deleteReadHistoryBatch(ids)
            _uiState.update { it.copy(statusBannerZh = "已批量删除 ${ids.size} 张卡片记录") }
        }
    }

    fun assignReadHistoryCategoryBatch(ids: List<Long>, categoryCode: String) {
        if (ids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            c.historyAndTemplateRepo.updateReadCategoryBatch(ids, categoryCode)
            val catName = CardProductClassifier.categoryNameOf(categoryCode)
            _uiState.update { it.copy(statusBannerZh = "已将所选 ${ids.size} 张卡片移动至「$catName」") }
        }
    }

    fun deduplicateWalletReadHistoryNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val removed = c.historyAndTemplateRepo.deduplicateAllReadHistoryByUid()
            _uiState.update {
                it.copy(
                    statusBannerZh = if (removed > 0) "已完成卡号去重合并，清理重复记录 $removed 条"
                    else "当前卡包无重复 UID 记录，所有卡片均唯一"
                )
            }
        }
    }

    suspend fun exportSelectedReadHistory(ids: List<Long>, format: HistoryExportFormat): String =
        withContext(Dispatchers.IO) { c.historyAndTemplateRepo.exportSelectedReadHistory(ids, format) }

    suspend fun exportSelectedWalletCardsPackage(
        ids: List<Long>,
        password: String
    ): Result<Pair<String, ByteArray>> = withContext(Dispatchers.IO) {
        val scope = BackupScopeFilter(
            modules = setOf(BackupDataModule.CATEGORIES, BackupDataModule.READ_HISTORY, BackupDataModule.ALIASES),
            onlyReadHistoryIds = ids.takeIf { it.isNotEmpty() }?.toSet()
        )
        if (password.isBlank()) {
            c.backupManager.exportSelectivePlainJson(scope, currentAuxiliaryVaultItems()).map { json ->
                "nfctoolbox_cards_${System.currentTimeMillis() / 1000}.json" to json.toByteArray(Charsets.UTF_8)
            }
        } else {
            c.backupManager.createSelectiveEncryptedBackup(password, scope, currentAuxiliaryVaultItems()).map { enc ->
                "nfctoolbox_cards_${System.currentTimeMillis() / 1000}.nfcbak" to enc
            }
        }
    }

    /** 自动识别并导入卡片包（自动兼容无密码明文 `.json` 快照、读卡报表数组 JSON、以及任意非空口令的 `.nfcbak` 加密包） */
    fun importWalletCardsAutoFormat(rawBytes: ByteArray, password: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在导入卡片数据并执行 UID 去重合并...") }
            val magic = if (rawBytes.size >= 8) String(rawBytes.copyOfRange(0, 8), Charsets.US_ASCII) else ""
            if (magic == "NFCBAK01") {
                if (password.isEmpty()) {
                    _uiState.update { it.copy(busy = false, statusBannerZh = "检测到 .nfcbak 加密文件，请输入导入密码（支持任意长度和字符）") }
                    return@launch
                }
                c.backupManager.restoreSelectiveEncryptedBackup(
                    nfcbakBytes = rawBytes,
                    password = password,
                    modulesToRestore = null,
                    strategy = RestoreConflictStrategy.MERGE_UPSERT
                ).onSuccess { snap ->
                    applyRestoredAuxiliaryItems(snap, null, RestoreConflictStrategy.MERGE_UPSERT)
                    _uiState.update {
                        it.copy(
                            busy = false,
                            statusBannerZh = "加密备份导入完成（已自动按 UID 合并去重）：卡片 ${snap.readHistory.size} 张、卡槽 ${snap.emulationSlots.size} 个"
                        )
                    }
                }.onFailure { e ->
                    _uiState.update { it.copy(busy = false, statusBannerZh = "解密导入失败：${e.message}") }
                }
            } else {
                val text = runCatching { String(rawBytes, Charsets.UTF_8).trim() }.getOrDefault("")
                if (text.startsWith("[")) {
                    // 兼容直接导入 HistoryFormatter 导出的 ExportedHistoryItem 数组 JSON
                    runCatching {
                        val exportedList = lenientJson.decodeFromString<List<ExportedHistoryItem>>(text)
                        var count = 0
                        for (item in exportedList) {
                            val rep = item.report
                            if (rep != null) {
                                c.historyAndTemplateRepo.recordTagRead(rep, item.remark, item.categoryCode)
                                count++
                            }
                        }
                        count
                    }.onSuccess { cnt ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "已从报表 JSON 导入并去重合并 $cnt 张卡片") }
                    }.onFailure { e ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "解析卡片数组 JSON 失败：${e.message}") }
                    }
                } else {
                    c.backupManager.restoreSelectivePlainJson(
                        rawJson = text,
                        modulesToRestore = null,
                        strategy = RestoreConflictStrategy.MERGE_UPSERT
                    ).onSuccess { snap ->
                        applyRestoredAuxiliaryItems(snap, null, RestoreConflictStrategy.MERGE_UPSERT)
                        _uiState.update {
                            it.copy(busy = false, statusBannerZh = "明文 JSON 导入完成（已按 UID 去重）：卡片 ${snap.readHistory.size} 张")
                        }
                    }.onFailure { e ->
                        _uiState.update { it.copy(busy = false, statusBannerZh = "导入卡片文件失败：${e.message}") }
                    }
                }
            }
        }
    }

    fun saveBatchItemsToEmulationSlots(items: List<ReadHistoryEntity>) {
        viewModelScope.launch(Dispatchers.IO) {
            items.forEach { item -> saveHistoryItemToEmulationSlot(item) }
            _uiState.update { it.copy(statusBannerZh = "已批量将 ${items.size} 张卡片同步至模拟卡槽") }
        }
    }

    fun clearAllReadHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.readHistoryDao().clearAll()
            _uiState.update { it.copy(statusBannerZh = "已清空全部读卡历史记录") }
        }
    }

    fun deleteWriteTemplate(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.writeTemplateDao().deleteById(id)
        }
    }

    fun deleteSavedKey(keyHex: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.keyDictionaryDao().deleteKey(keyHex)
        }
    }

    fun clearAllSavedKeys() {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.keyDictionaryDao().clearAll()
            _uiState.update { it.copy(statusBannerZh = "已清空本地用户密钥库") }
        }
    }

    fun deleteSavedDump(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.mifareDumpDao().deleteById(id)
        }
    }

    fun loadSavedDumpToWorkbench(entity: MifareDumpEntity) {
        runCatching { DumpAndKeyCodec.importFromMctText(entity.mctContent) }.onSuccess { parsed ->
            val staticAudit = RollingCodeAuditor.auditSingleCardDump(parsed)
            _uiState.update {
                it.copy(
                    latestDump = parsed.copy(remark = entity.title),
                    latestRollingCodeReport = staticAudit,
                    statusBannerZh = "已载入扇区转储「${entity.title}」(${parsed.uidHex}，${parsed.sectors.size} 扇区)"
                )
            }
        }.onFailure { e ->
            _uiState.update { it.copy(statusBannerZh = "解析转储失败：${e.message}") }
        }
    }

    fun updateCurrentDumpBlock(sectorIndex: Int, blockIndexInSector: Int, newHex32: String) {
        val cur = _uiState.value.latestDump ?: return
        val clean = newHex32.replace(Regex("[\\s:\\-]"), "").uppercase()
        if (clean.length != 32 || !cn.nfctoolbox.core.HexUtils.isValidHex(clean)) {
            _uiState.update { it.copy(statusBannerZh = "块数据必须为 16 字节（32 位十六进制字符）") }
            return
        }
        if (!_uiState.value.unrestrictedExpertMode) {
            val secObj = cur.sectors.firstOrNull { it.sectorIndex == sectorIndex }
            if (secObj != null && blockIndexInSector == secObj.blocks.lastIndex) {
                val access3 = clean.substring(12, 18).hexToByteArray()
                if (!AccessBitsCodec.isValidAccessBits(access3)) {
                    _uiState.update {
                        it.copy(statusBannerZh = "防锁死保护：尾块 Access Bits 奇偶取反校验非法，已拦截修改（可在设置开启专家无限制模式覆盖）")
                    }
                    return
                }
            }
        }
        val updatedSectors = cur.sectors.map { sec ->
            if (sec.sectorIndex != sectorIndex) sec
            else sec.copy(
                blocks = sec.blocks.mapIndexed { idx, old -> if (idx == blockIndexInSector) clean else old }
            )
        }
        val updatedDump = cur.copy(sectors = updatedSectors)
        _uiState.update {
            it.copy(
                latestDump = updatedDump,
                statusBannerZh = "已更新内存扇区 $sectorIndex 块 $blockIndexInSector，可点击写回卡片或保存镜像"
            )
        }
    }

    fun saveCurrentDumpToLibrary(title: String) {
        val cur = _uiState.value.latestDump ?: return
        viewModelScope.launch(Dispatchers.IO) {
            c.database.mifareDumpDao().upsert(
                MifareDumpEntity(
                    title = title.ifBlank { "M1_${cur.uidHex}" },
                    uidHex = cur.uidHex,
                    cardSizeBytes = cur.cardSizeBytes,
                    mctContent = DumpAndKeyCodec.exportToMctText(cur)
                )
            )
            _uiState.update { it.copy(statusBannerZh = "已保存转储至本地镜像库：$title") }
        }
    }

    fun deleteSavedWorkflow(workflowId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.taskWorkflowDao().deleteById(workflowId)
        }
    }

    fun toggleWorkflowEnabled(entity: TaskWorkflowEntity, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.taskWorkflowDao().upsert(entity.copy(enabled = enabled, updatedAtMs = System.currentTimeMillis()))
        }
    }

    private val lenientJson = Json { ignoreUnknownKeys = true }

    fun viewReadHistoryReport(entity: ReadHistoryEntity) {
        runCatching {
            lenientJson.decodeFromString<TagInspectionReport>(entity.fullReportJson)
        }.onSuccess { report ->
            val classEv = CardProductClassifier.classifyInspectedReportDetailed(report)
            val multiAssessment = c.loadGovernor.assessMultiSectorEmulation(report)
            val decodedAlipay = AlipayTouchAndRingEngine.inspectExistingAlipayRing(report.ndefRecords)
            _uiState.update {
                it.copy(
                    latestReport = report,
                    latestReportJson = c.tagInspector.exportReportJson(report),
                    latestReportSummaryZh = c.tagInspector.formatReportSummaryZh(report),
                    latestClassificationEvidence = classEv,
                    latestMultiSectorAssessment = multiAssessment,
                    latestDecodedAlipayRing = decodedAlipay,
                    statusBannerZh = "已加载历史卡片详情：${entity.remark.ifBlank { report.cardModelDetailZh }} (${report.uidColonHex})"
                )
            }
        }.onFailure {
            _uiState.update { it.copy(statusBannerZh = "已选中记录：${entity.cardTypeZh} (${entity.uidHex}) · ${entity.remark}") }
        }
    }

    fun sendApduHexOnLatestTag(channel: RawIoChannel, hexCmd: String) {
        val tag = latestTagRef
        if (tag == null) {
            _uiState.update { it.copy(statusBannerZh = "请先贴近一张 NFC 卡片以建立射频句柄，或使用终端 CLI 外设直发") }
            return
        }
        sendRawApdu(tag, channel, hexCmd)
    }

    fun runApduScriptOnLatestTag(scriptText: String) {
        val tag = latestTagRef
        if (tag == null) {
            _uiState.update { it.copy(statusBannerZh = "请先将 ISO-DEP 智能卡贴紧手机背面感应区后再执行连续脚本") }
            return
        }
        val lines = scriptText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        runApduScriptInSingleSession(tag, lines)
    }

    fun clearApduTraceLogs() {
        c.rawIoEngine.clearLogs()
    }

    fun clearTerminalLogs() {
        _uiState.update { it.copy(terminalLogs = emptyList()) }
    }

    fun createPixlFolder(folderPath: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val pixl = c.externalReaderHub.activeDriver as? PixlJsAndAmiiboLinkDriver ?: return@launch
            pixl.createPixlFolder(folderPath).onSuccess {
                _uiState.update { it.copy(statusBannerZh = "已创建 Pixl.js 目录：$folderPath") }
                refreshPixlStorageAndFolder(_uiState.value.pixlCurrentDir)
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "创建目录失败：${e.message}") }
            }
        }
    }

    fun deletePixlEntry(fullPath: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val pixl = c.externalReaderHub.activeDriver as? PixlJsAndAmiiboLinkDriver ?: return@launch
            pixl.removePixlPath(fullPath).onSuccess {
                _uiState.update { it.copy(statusBannerZh = "已删除 Pixl.js 路径：$fullPath") }
                refreshPixlStorageAndFolder(_uiState.value.pixlCurrentDir)
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "删除失败：${e.message}") }
            }
        }
    }

    fun enterPixlDfuUpgradeMode() {
        viewModelScope.launch(Dispatchers.IO) {
            val pixl = c.externalReaderHub.activeDriver as? PixlJsAndAmiiboLinkDriver ?: return@launch
            pixl.enterPixlDfuMode().onSuccess { msg ->
                _uiState.update { it.copy(statusBannerZh = msg) }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBannerZh = "进入 DFU 失败：${e.message}") }
            }
        }
    }

    fun injectLoopbackDemoInspection(records: List<NdefRecordModel>) {
        viewModelScope.launch(Dispatchers.IO) {
            val sim = SelfTapLoopbackEngine.buildLoopbackVirtualTag(records)
            handleDiscoveredTag(sim)
        }
    }

    fun importSelectivePlainJsonVaultBackup(
        rawJson: String,
        modulesToRestore: Set<BackupDataModule>? = null,
        strategy: RestoreConflictStrategy = RestoreConflictStrategy.MERGE_UPSERT
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在解析并按所选模块恢复 JSON 备份...") }
            c.backupManager.restoreSelectivePlainJson(
                rawJson = rawJson,
                modulesToRestore = modulesToRestore,
                strategy = strategy
            ).onSuccess { snapshot ->
                applyRestoredAuxiliaryItems(snapshot, modulesToRestore, strategy)
                val summary = EncryptedBackupCodec.summarizeSnapshot(snapshot).summaryZh
                _uiState.update { it.copy(busy = false, statusBannerZh = "JSON 备份恢复完成：$summary") }
            }.onFailure { e ->
                _uiState.update { it.copy(busy = false, statusBannerZh = "JSON 恢复失败：${e.message}") }
            }
        }
    }

    // ========================================================================
    // NEW-UI (ZeroTheme) 外观个性化设置方法
    // ========================================================================

    fun setAppThemeMode(mode: ThemeMode) {
        updateThemeMode(mode)
    }

    fun setZeroUiStyle(style: UiStyle) {
        viewModelScope.launch { c.preferences.setUiStyle(style) }
    }

    fun setZeroGlassMode(mode: GlassMode) {
        viewModelScope.launch { c.preferences.setGlassMode(mode) }
    }

    fun setZeroGlassIntensity(percent: Int) {
        viewModelScope.launch { c.preferences.setGlassIntensity(percent) }
    }

    fun setZeroGlassPrimaryMix(mix: Float) {
        viewModelScope.launch { c.preferences.setGlassPrimaryMix(mix) }
    }

    fun setZeroDynamicMonet(enabled: Boolean) {
        viewModelScope.launch { c.preferences.setDynamicMonet(enabled) }
    }

    fun setZeroSeedColor(argb: Int) {
        viewModelScope.launch { c.preferences.setSeedColor(argb) }
    }

    fun setZeroPaletteStyle(style: PaletteStyle) {
        viewModelScope.launch { c.preferences.setPaletteStyle(style) }
    }

    fun setZeroGlobalDye(enabled: Boolean) {
        viewModelScope.launch { c.preferences.setGlobalDye(enabled) }
    }

    fun setZeroPureBlack(enabled: Boolean) {
        viewModelScope.launch { c.preferences.setPureBlack(enabled) }
    }

    fun setZeroUiScale(scalePercent: Int) {
        viewModelScope.launch { c.preferences.setUiScale(scalePercent) }
    }

    fun setZeroListDensity(density: ListDensity) {
        viewModelScope.launch { c.preferences.setListDensity(density) }
    }

    fun setZeroTopBarStyle(style: TopBarStyle) {
        viewModelScope.launch { c.preferences.setTopBarStyle(style) }
    }

    fun setZeroTopBarBlur(enabled: Boolean) {
        viewModelScope.launch { c.preferences.setTopBarBlur(enabled) }
    }

    fun setZeroSmoothCorners(enabled: Boolean) {
        viewModelScope.launch { c.preferences.setSmoothCorners(enabled) }
    }

    fun setBottomNavLayout(layout: BottomNavLayout) {
        viewModelScope.launch { c.preferences.setBottomNavLayout(layout) }
    }

    fun setVibrateOnTag(enabled: Boolean) {
        viewModelScope.launch { c.preferences.setVibrateOnTagDetected(enabled) }
    }

    fun setAutoVerifyWrite(enabled: Boolean) {
        viewModelScope.launch { c.preferences.setAutoVerifyWrite(enabled) }
    }

    fun resetZeroAppearanceDefaults() {
        viewModelScope.launch { c.preferences.resetAppearanceDefaults() }
    }

    // ========================================================================
    // Root 本机 Wi-Fi 凭据提取（通用两轮 + 兜底脚本两轮）+ 周围热点扫描 + 一键写入 NFC
    // ========================================================================

    private val wifiShellRunner = ProcessSuShellRunner()

    fun refreshLocalAndNearbyWifi(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(wifiScanning = true, wifiScanStatusZh = "正在扫描周围 Wi-Fi 并读取本机已保存密码...") }

            // 1. 读取用户在 App 内手动录入或覆盖过的密码记录（优先级高于系统原始记录，支持长按改密）
            val userCachedList = runCatching {
                lenientJson.decodeFromString<List<SavedWifiCredential>>(userSettings.value.customWifiCredentialsJson)
            }.getOrDefault(emptyList())

            // 2. Root 四级检测本机已保存密码（通用2次 + 兜底2次）
            val rootSummary = RootWifiCredentialReader.readSavedWifiCredentials(wifiShellRunner)

            // 3. 合并去重（用户手动覆盖的同名 SSID 密码优先）
            val mergedMap = linkedMapOf<String, SavedWifiCredential>()
            userCachedList.forEach { mergedMap[it.ssid] = it }
            rootSummary.credentials.forEach { cred ->
                if (cred.ssid !in mergedMap) mergedMap[cred.ssid] = cred
            }

            // 4. 扫描周围当前可见的 Wi-Fi 热点并自动标记已保存密码/已连接状态
            val nearby = RootWifiCredentialReader.scanNearbyWifiNetworks(
                context = context,
                shellRunner = wifiShellRunner,
                savedMap = mergedMap
            )

            _uiState.update {
                it.copy(
                    wifiScanning = false,
                    savedWifiCredentials = mergedMap.values.toList(),
                    nearbyWifiNetworks = nearby,
                    wifiScanStatusZh = "${rootSummary.channelUsedZh} · 当前范围内发现 ${nearby.size} 个热点"
                )
            }
        }
    }

    fun saveAndPrepareWifiTagWrite(
        context: Context,
        ssid: String,
        password: String,
        authType: WifiAuthType = if (password.isBlank()) WifiAuthType.OPEN else WifiAuthType.WPA2_PSK,
        isHidden: Boolean = false,
        persistToUserCache: Boolean = true
    ) {
        val cleanSsid = ssid.trim()
        if (cleanSsid.isEmpty()) {
            _uiState.update { it.copy(statusBannerZh = "Wi-Fi 名称 (SSID) 不能为空") }
            return
        }
        val enc = if (authType == WifiAuthType.OPEN) WifiEncryptionType.NONE else WifiEncryptionType.AES
        val cred = SavedWifiCredential(
            ssid = cleanSsid,
            password = password,
            authType = authType,
            encryptionType = enc,
            isHidden = isHidden,
            sourceZh = "手动设置/更新"
        )
        viewModelScope.launch {
            if (persistToUserCache) {
                c.preferences.upsertUserWifiCredential(cred)
            }
            prepareWriteRecords(
                listOf(
                    NdefRecordModel.WifiNetwork(
                        ssid = cleanSsid,
                        password = password,
                        authType = authType,
                        encryptionType = enc,
                        isHidden = isHidden
                    )
                )
            )
            _uiState.update {
                it.copy(statusBannerZh = "已生成「$cleanSsid」一碰连 Wi-Fi 配置（标准 WPS 协议，任何安卓手机无需装本软件贴卡即连），请贴空白 NFC 标签写入！")
            }
            refreshLocalAndNearbyWifi(context)
        }
    }

    fun deleteUserSavedWifi(context: Context, ssid: String) {
        viewModelScope.launch {
            c.preferences.deleteUserWifiCredential(ssid)
            refreshLocalAndNearbyWifi(context)
        }
    }

    // ========================================================================
    // M1 双认证模式（撞密钥模式 vs 自定义已知密钥模式）& 外部文件批量导入密钥
    // ========================================================================

    fun setMifareKeyAuthMode(mode: MifareKeyAuthMode) {
        _uiState.update {
            it.copy(
                mifareAuthMode = mode,
                statusBannerZh = "已切换 M1 认证模式：${mode.labelZh}"
            )
        }
    }

    fun updateCustomMifareKeyConfig(
        defaultKeyAHex: String = _uiState.value.customMifareKeyConfig.defaultKeyAHex,
        defaultKeyBHex: String = _uiState.value.customMifareKeyConfig.defaultKeyBHex,
        perSectorRulesText: String = _uiState.value.customMifareKeyConfig.perSectorRulesText,
        fallbackToVaultOnMiss: Boolean = _uiState.value.customMifareKeyConfig.fallbackToVaultOnMiss
    ) {
        val cfg = CustomMifareKeyConfig(
            defaultKeyAHex = defaultKeyAHex.trim().uppercase(),
            defaultKeyBHex = defaultKeyBHex.trim().uppercase(),
            perSectorRulesText = perSectorRulesText,
            fallbackToVaultOnMiss = fallbackToVaultOnMiss
        )
        _uiState.update { it.copy(customMifareKeyConfig = cfg) }
    }

    /** 将用户在「自定义密钥模式」中手动输入的有效 12 位密钥一键归档入本地密钥库 */
    fun saveCurrentCustomKeysToVault(groupName: String = "手动自定义密钥") {
        val keys = DumpAndKeyCodec.flattenCustomKeys(_uiState.value.customMifareKeyConfig)
        if (keys.isEmpty()) {
            _uiState.update { it.copy(statusBannerZh = "请先输入至少一条有效的 12 位十六进制自定义密钥") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            c.database.keyDictionaryDao().insertAll(keys.map { KeyDictionaryEntity(keyHex = it, groupName = groupName.ifBlank { "手动自定义密钥" }) })
            _uiState.update { it.copy(statusBannerZh = "已将 ${keys.size} 把手动自定义密钥保存至密钥本「$groupName」") }
        }
    }

    /** 从系统文件选择器选中的 `.keys` / `.dic` / `.txt` / `.json` / `.nfc` / `.mct` 文件批量去重导入密钥 */
    fun importMifareKeysFromFileContent(
        rawFileContent: String,
        fileDisplayName: String = "",
        groupNameOverride: String = ""
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(busy = true, statusBannerZh = "正在多线程流式解析并去重文件密钥...") }
            val uniqueKeys = c.loadGovernor.parseUserKeyStreamParallel(rawFileContent, c.app)
            if (uniqueKeys.isEmpty()) {
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusBannerZh = "未在所选文件中识别到合法的 6 字节 (12位Hex) 密钥，请检查文件格式"
                    )
                }
                return@launch
            }
            val group = groupNameOverride.trim().ifBlank {
                fileDisplayName.substringBeforeLast('.').take(24).ifBlank { "文件批量导入" }
            }
            c.database.keyDictionaryDao().insertAll(uniqueKeys.map { KeyDictionaryEntity(keyHex = it, groupName = group) })
            _uiState.update {
                it.copy(
                    busy = false,
                    statusBannerZh = "文件批量导入完成：已从「${fileDisplayName.ifBlank { "外部文件" }}」去重入库 ${uniqueKeys.size} 把密钥至分组「$group」"
                )
            }
        }
    }

    // ========================================================================
    // 一键获取手机当前 GPS / 网络融合定位并直接装填待写 NFC 位置标签
    // ========================================================================

    fun fetchCurrentDeviceLocation(
        context: Context,
        autoPrepareTagMode: CurrentLocationWriteKind? = null,
        customPlaceLabel: String = "",
        mapVendor: MapVendor = MapVendor.AMAP,
        onFetched: ((DeviceLocationSnapshot) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    locationFetching = true,
                    statusBannerZh = "正在定位当前设备经纬度坐标..."
                )
            }
            DeviceLocationFetcher.fetchCurrentLocation(context).onSuccess { snap ->
                val finalLabel = customPlaceLabel.trim()
                    .ifBlank { snap.resolvedPlaceLabel }
                    .ifBlank { "当前位置" }
                onFetched?.invoke(snap)
                if (autoPrepareTagMode != null) {
                    val records: List<NdefRecordModel> = when (autoPrepareTagMode) {
                        CurrentLocationWriteKind.STANDARD_GEO_POINT -> listOf(
                            NdefRecordModel.GeoLocation(
                                latitude = snap.formattedLat.toDouble(),
                                longitude = snap.formattedLon.toDouble(),
                                label = finalLabel
                            )
                        )
                        CurrentLocationWriteKind.MAP_NAVIGATION_DEST -> buildList<NdefRecordModel> {
                            add(
                                NdefRecordModel.MapNavigation(
                                    destinationName = finalLabel,
                                    latitude = snap.formattedLat.toDouble(),
                                    longitude = snap.formattedLon.toDouble(),
                                    mapVendor = mapVendor
                                )
                            )
                            if (mapVendor == MapVendor.AMAP) {
                                add(NdefRecordModel.AppLaunch("com.autonavi.minimap", includeAar = true))
                            }
                        }
                    }
                    val budget = NdefCapacityEstimator.estimateBudget(records)
                    val qrSvg = runCatching {
                        QrBarcodeGenerator.generateQrSvg(QrBarcodeGenerator.ndefModelToQrPayload(records.first()))
                    }.getOrNull()
                    _uiState.update {
                        it.copy(
                            locationFetching = false,
                            latestDeviceLocation = snap,
                            activeMode = ActiveTagMode.WRITE_SINGLE_NDEF,
                            pendingWriteRecords = records,
                            pendingWriteBudget = budget,
                            latestQrSvg = qrSvg,
                            statusBannerZh = "已获取当前定位 (${snap.formattedLat}, ${snap.formattedLon} · $finalLabel) 并进入待写卡状态，请贴近 NFC 标签写入！"
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            locationFetching = false,
                            latestDeviceLocation = snap,
                            statusBannerZh = "定位成功：纬度 ${snap.formattedLat}, 经度 ${snap.formattedLon}" +
                                (if (snap.resolvedPlaceLabel.isNotBlank()) " (${snap.resolvedPlaceLabel})" else "")
                        )
                    }
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        locationFetching = false,
                        statusBannerZh = "获取当前定位失败：${e.message}"
                    )
                }
            }
        }
    }

    enum class CurrentLocationWriteKind {
        STANDARD_GEO_POINT,
        MAP_NAVIGATION_DEST
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = NfcToolboxViewModel(container) as T
    }
}
