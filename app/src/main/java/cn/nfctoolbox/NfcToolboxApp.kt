package cn.nfctoolbox

import android.app.Application
import cn.nfctoolbox.cardops.*
import cn.nfctoolbox.data.AppDatabase
import cn.nfctoolbox.data.AppPreferences
import cn.nfctoolbox.data.EncryptedBackupManager
import cn.nfctoolbox.data.HistoryAndTemplateRepository
import cn.nfctoolbox.domain.AppSchemeAndMusicEngine
import cn.nfctoolbox.domain.BatchWriteCoordinator
import cn.nfctoolbox.domain.TaskOrchestrator
import cn.nfctoolbox.external.ExternalReaderHub
import cn.nfctoolbox.nfc.DeviceNfcChipDetector
import cn.nfctoolbox.nfc.LocalNfcControllerProfile
import cn.nfctoolbox.nfc.NfcController
import cn.nfctoolbox.root.NoRootUidEmulationEngine
import cn.nfctoolbox.root.RootNfcManager
import cn.nfctoolbox.zeroui.data.AppLog
import cn.nfctoolbox.zeroui.data.CrashLogger
import cn.nfctoolbox.zeroui.data.SettingsRepository
import cn.nfctoolbox.zeroui.data.SharedPreferencesSettingsStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class AppContainer(val app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val zeroSettings: SettingsRepository = SettingsRepository(SharedPreferencesSettingsStorage(app))
    val database = AppDatabase.getInstance(app)
    val preferences = AppPreferences(app)
    val nfcController = NfcController(app)
    val localChipProfile: LocalNfcControllerProfile by lazy {
        DeviceNfcChipDetector.detectLocalController(app)
    }

    val tagInspector = TagInspector()
    val loadGovernor = DeviceLoadAndConcurrencyGovernor()
    val mifareEngine = MifareClassicEngine()
    val ultralightEngine = UltralightNtagEngine()
    val ndefOpsEngine = NdefOperationsEngine(ultralightEngine, mifareEngine)
    val rawIoEngine = RawIoApduEngine()

    val historyAndTemplateRepo = HistoryAndTemplateRepository(database)
    val backupManager = EncryptedBackupManager(database)
    val schemeAndMusicEngine = AppSchemeAndMusicEngine()
    val batchCoordinator = BatchWriteCoordinator(ndefOpsEngine)
    val taskOrchestrator = TaskOrchestrator()
    val rootManager = RootNfcManager()
    val noRootUidEmulator = NoRootUidEmulationEngine(app)
    val externalReaderHub = ExternalReaderHub(app)

    val customSchemeRulesFile: File
        get() = File(app.filesDir, "scheme_rules_override.json")

    init {
        appScope.launch {
            // 1. 启动时从 assets/scheme_rules.json 加载内置全场景规则表
            runCatching {
                app.assets.open("scheme_rules.json").bufferedReader().use { reader ->
                    schemeAndMusicEngine.loadRulesFromJson(reader.readText())
                }
            }
            // 2. 若本地存在热更新或用户自定义的持久化规则表，自动叠加覆盖
            runCatching {
                if (customSchemeRulesFile.exists()) {
                    schemeAndMusicEngine.loadRulesFromJson(customSchemeRulesFile.readText())
                }
            }
            historyAndTemplateRepo.ensureStarterTemplatesSeeded()
            historyAndTemplateRepo.deduplicateAllReadHistoryByUid()
            rootManager.detectRootAndEnvironment()
        }
    }
}

class NfcToolboxApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AppLog.install(this)
        container = AppContainer(this)
        CrashLogger.install(this, container.zeroSettings.settings.value.crashLog)
    }
}
