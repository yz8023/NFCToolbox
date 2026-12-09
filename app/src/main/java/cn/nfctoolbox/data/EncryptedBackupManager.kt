package cn.nfctoolbox.data

import cn.nfctoolbox.domain.CardHistoryKeyRecord
import cn.nfctoolbox.domain.CommandSnippet
import cn.nfctoolbox.external.QuickConnectDeviceRecord
import cn.nfctoolbox.external.UserCustomReaderProfile
import cn.nfctoolbox.model.SchemeRule
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 13 大可独立勾选的数据模块（同时支持「全量数据备份」与「细粒度部分数据备份 / 选择性恢复」）
 */
@Serializable
enum class BackupDataModule(val labelZh: String) {
    CATEGORIES("卡片自定义分类"),
    READ_HISTORY("读卡历史记录"),
    WRITE_HISTORY("写卡历史记录"),
    TEMPLATES("写卡模板库"),
    ALIASES("卡片备注与别名"),
    XIAOMI_DEVICES("智能家居碰一碰设备"),
    MIFARE_KEYS("Mifare 用户密钥库与按卡历史密钥"),
    MIFARE_DUMPS("M1 扇区转储库 (Dumps)"),
    WORKFLOWS("自动化任务工作流"),
    EMULATION_SLOTS("卡模拟槽位数据"),
    CUSTOM_SCHEME_RULES("自定义深链与小蓝环模板规则"),
    EXTERNAL_READER_PROFILES("外接读卡器自定义机组与快速连接"),
    COMMAND_SNIPPETS("终端 CLI 指令片段库")
}

/**
 * 恢复冲突处理策略：
 * - `MERGE_UPSERT`：增量合并（保留本机已有记录，同主键更新，不误删未包含的数据）
 * - `REPLACE_SELECTED_MODULES`：仅清空本次勾选恢复的模块旧数据并替换为备份内容（未勾选的其他模块 100% 原样保留！）
 */
@Serializable
enum class RestoreConflictStrategy(val labelZh: String) {
    MERGE_UPSERT("增量合并（保留本机其余数据）"),
    REPLACE_SELECTED_MODULES("覆盖所选模块（仅替换勾选模块，不影响未选模块）")
}

/**
 * 部分数据备份 / 选择性导出过滤器 (`BackupScopeFilter`)：
 * 既支持**按模块勾选**（如只备份「密钥库 + 转储库」），也支持**按分类或单条记录 ID 精准挑拣**（如只导出某 2 张门禁卡或某个分组的密钥）！
 */
@Serializable
data class BackupScopeFilter(
    val modules: Set<BackupDataModule> = BackupDataModule.entries.toSet(),
    val onlyCategoryCodes: Set<String>? = null,
    val onlyDumpIds: Set<Long>? = null,
    val onlyKeyGroups: Set<String>? = null,
    val onlyKeyHexes: Set<String>? = null,
    val onlyReadHistoryIds: Set<Long>? = null,
    val onlyTemplateIds: Set<Long>? = null,
    val onlyWorkflowIds: Set<String>? = null,
    val onlyEmulationSlotIds: Set<Long>? = null,
    val onlySnippetIds: Set<String>? = null
) {
    val isFullScope: Boolean
        get() = modules.size == BackupDataModule.entries.size &&
            onlyCategoryCodes == null && onlyDumpIds == null &&
            onlyKeyGroups == null && onlyKeyHexes == null &&
            onlyReadHistoryIds == null && onlyTemplateIds == null &&
            onlyWorkflowIds == null && onlyEmulationSlotIds == null &&
            onlySnippetIds == null

    companion object {
        fun fullAll(): BackupScopeFilter = BackupScopeFilter()

        fun modulesOnly(vararg selected: BackupDataModule): BackupScopeFilter =
            BackupScopeFilter(modules = selected.toSet())

        fun keysAndDumpsOnly(onlyKeyGroups: Set<String>? = null, onlyDumpIds: Set<Long>? = null): BackupScopeFilter =
            BackupScopeFilter(
                modules = setOf(BackupDataModule.MIFARE_KEYS, BackupDataModule.MIFARE_DUMPS),
                onlyKeyGroups = onlyKeyGroups,
                onlyDumpIds = onlyDumpIds
            )

        fun byCategoryOnly(vararg categoryCodes: String): BackupScopeFilter =
            BackupScopeFilter(
                modules = setOf(
                    BackupDataModule.CATEGORIES,
                    BackupDataModule.READ_HISTORY,
                    BackupDataModule.ALIASES,
                    BackupDataModule.MIFARE_DUMPS,
                    BackupDataModule.EMULATION_SLOTS
                ),
                onlyCategoryCodes = categoryCodes.toSet()
            )
    }
}

@Serializable
data class BackupManifestPreview(
    val version: Int,
    val exportedAtMs: Long,
    val isPartialBackup: Boolean,
    val includedModules: List<BackupDataModule>,
    val moduleItemCounts: Map<BackupDataModule, Int>,
    val summaryZh: String
)

@Serializable
data class FullVaultSnapshot(
    val version: Int = 4,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val isPartialBackup: Boolean = false,
    val includedModules: List<BackupDataModule> = BackupDataModule.entries.toList(),
    val categories: List<CardCategoryEntity> = emptyList(),
    val readHistory: List<ReadHistoryEntity> = emptyList(),
    val writeHistory: List<WriteHistoryEntity> = emptyList(),
    val templates: List<WriteTemplateEntity> = emptyList(),
    val aliases: List<CardAliasEntity> = emptyList(),
    val xiaomiDevices: List<XiaomiDeviceEntity> = emptyList(),
    val keys: List<KeyDictionaryEntity> = emptyList(),
    val cardHistoryKeys: List<CardHistoryKeyRecord> = emptyList(),
    val dumps: List<MifareDumpEntity> = emptyList(),
    val workflows: List<TaskWorkflowEntity> = emptyList(),
    val emulationSlots: List<EmulationCardSlotEntity> = emptyList(),
    val customSchemeRules: List<SchemeRule> = emptyList(),
    val customReaderProfiles: List<UserCustomReaderProfile> = emptyList(),
    val quickConnectDevices: List<QuickConnectDeviceRecord> = emptyList(),
    val commandSnippets: List<CommandSnippet> = emptyList()
)

@Serializable
data class AuxiliaryVaultItems(
    val customSchemeRules: List<SchemeRule> = emptyList(),
    val customReaderProfiles: List<UserCustomReaderProfile> = emptyList(),
    val quickConnectDevices: List<QuickConnectDeviceRecord> = emptyList(),
    val commandSnippets: List<CommandSnippet> = emptyList(),
    val cardHistoryKeys: List<CardHistoryKeyRecord> = emptyList()
)

/**
 * 全库 / 部分模块离线 AES-256-GCM 单文件加密备份与可移植 JSON 编解码器 (`.nfcbak` / `.json`)
 * 文件二进制结构：`[8B Magic "NFCBAK01"][16B Random Salt][12B GCM IV][Ciphertext + 16B AuthTag]`
 */
object EncryptedBackupCodec {

    private val MAGIC = "NFCBAK01".toByteArray(StandardCharsets.US_ASCII)
    private const val PBKDF2_ITERATIONS = 65_536
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_TAG_BITS = 128

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val prettyJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun encryptVaultToBytes(snapshot: FullVaultSnapshot, password: String): ByteArray {
        require(password.isNotEmpty()) { "请输入加密口令（支持任意长度和字符，若无需口令可选择明文 JSON 导出）" }
        val rng = SecureRandom()
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val secretKey = deriveAesKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plainBytes = json.encodeToString(snapshot).toByteArray(StandardCharsets.UTF_8)
        val encrypted = cipher.doFinal(plainBytes)

        return ByteArrayOutputStream(MAGIC.size + salt.size + iv.size + encrypted.size).apply {
            write(MAGIC)
            write(salt)
            write(iv)
            write(encrypted)
        }.toByteArray()
    }

    fun decryptVaultFromBytes(nfcbakBytes: ByteArray, password: String): FullVaultSnapshot {
        val headerSize = MAGIC.size + 16 + 12
        require(nfcbakBytes.size > headerSize + 16) { "备份文件损坏或长度非法" }
        val fileMagic = nfcbakBytes.copyOfRange(0, MAGIC.size)
        require(fileMagic.contentEquals(MAGIC)) { "文件头不匹配（非有效的 .nfcbak 加密备份包）" }

        val salt = nfcbakBytes.copyOfRange(8, 24)
        val iv = nfcbakBytes.copyOfRange(24, 36)
        val cipherBytes = nfcbakBytes.copyOfRange(36, nfcbakBytes.size)
        val secretKey = deriveAesKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plainBytes = runCatching { cipher.doFinal(cipherBytes) }.getOrElse {
            error("备份口令错误或文件完整性校验未通过")
        }
        return json.decodeFromString(String(plainBytes, StandardCharsets.UTF_8))
    }

    fun encodePortablePlainJson(snapshot: FullVaultSnapshot): String = prettyJson.encodeToString(snapshot)

    fun decodePortablePlainJson(rawJson: String): FullVaultSnapshot = json.decodeFromString(rawJson)

    /** 在不改写本地数据库的前提下，解密预览备份包内含哪些模块与具体条数（支持用户在恢复前再次勾选子集！） */
    fun summarizeSnapshot(snapshot: FullVaultSnapshot): BackupManifestPreview {
        val counts = linkedMapOf(
            BackupDataModule.CATEGORIES to snapshot.categories.size,
            BackupDataModule.READ_HISTORY to snapshot.readHistory.size,
            BackupDataModule.WRITE_HISTORY to snapshot.writeHistory.size,
            BackupDataModule.TEMPLATES to snapshot.templates.size,
            BackupDataModule.ALIASES to snapshot.aliases.size,
            BackupDataModule.XIAOMI_DEVICES to snapshot.xiaomiDevices.size,
            BackupDataModule.MIFARE_KEYS to (snapshot.keys.size + snapshot.cardHistoryKeys.size),
            BackupDataModule.MIFARE_DUMPS to snapshot.dumps.size,
            BackupDataModule.WORKFLOWS to snapshot.workflows.size,
            BackupDataModule.EMULATION_SLOTS to snapshot.emulationSlots.size,
            BackupDataModule.CUSTOM_SCHEME_RULES to snapshot.customSchemeRules.size,
            BackupDataModule.EXTERNAL_READER_PROFILES to (snapshot.customReaderProfiles.size + snapshot.quickConnectDevices.size),
            BackupDataModule.COMMAND_SNIPPETS to snapshot.commandSnippets.size
        ).filter { (mod, cnt) -> mod in snapshot.includedModules || cnt > 0 }

        val nonZeroDesc = counts.entries.filter { it.value > 0 }.joinToString("，") { "${it.key.labelZh} ${it.value} 条" }
        val modeLabel = if (snapshot.isPartialBackup) "部分选择性备份" else "全量完整备份"
        return BackupManifestPreview(
            version = snapshot.version,
            exportedAtMs = snapshot.exportedAtMs,
            isPartialBackup = snapshot.isPartialBackup,
            includedModules = snapshot.includedModules,
            moduleItemCounts = counts,
            summaryZh = "[$modeLabel v${snapshot.version}] ${nonZeroDesc.ifBlank { "空快照" }}"
        )
    }

    /** 对任意内存快照直接应用细粒度 `BackupScopeFilter` 裁剪（可用于纯内存测试或二次拆分导出） */
    fun filterSnapshot(source: FullVaultSnapshot, scope: BackupScopeFilter): FullVaultSnapshot {
        val m = scope.modules
        val catFilter = scope.onlyCategoryCodes
        return FullVaultSnapshot(
            version = source.version,
            exportedAtMs = System.currentTimeMillis(),
            isPartialBackup = !scope.isFullScope,
            includedModules = m.toList(),
            categories = if (BackupDataModule.CATEGORIES in m) {
                source.categories.filter { catFilter == null || it.categoryCode in catFilter }
            } else emptyList(),
            readHistory = if (BackupDataModule.READ_HISTORY in m) {
                source.readHistory.filter {
                    (catFilter == null || it.categoryCode in catFilter) &&
                        (scope.onlyReadHistoryIds == null || it.id in scope.onlyReadHistoryIds)
                }
            } else emptyList(),
            writeHistory = if (BackupDataModule.WRITE_HISTORY in m) source.writeHistory else emptyList(),
            templates = if (BackupDataModule.TEMPLATES in m) {
                source.templates.filter { scope.onlyTemplateIds == null || it.id in scope.onlyTemplateIds }
            } else emptyList(),
            aliases = if (BackupDataModule.ALIASES in m) {
                source.aliases.filter { catFilter == null || it.categoryCode in catFilter }
            } else emptyList(),
            xiaomiDevices = if (BackupDataModule.XIAOMI_DEVICES in m) source.xiaomiDevices else emptyList(),
            keys = if (BackupDataModule.MIFARE_KEYS in m) {
                source.keys.filter {
                    (scope.onlyKeyGroups == null || it.groupName in scope.onlyKeyGroups) &&
                        (scope.onlyKeyHexes == null || it.keyHex.uppercase() in scope.onlyKeyHexes.map { k -> k.uppercase() }.toSet())
                }
            } else emptyList(),
            cardHistoryKeys = if (BackupDataModule.MIFARE_KEYS in m) source.cardHistoryKeys else emptyList(),
            dumps = if (BackupDataModule.MIFARE_DUMPS in m) {
                source.dumps.filter {
                    (catFilter == null || it.categoryCode in catFilter) &&
                        (scope.onlyDumpIds == null || it.id in scope.onlyDumpIds)
                }
            } else emptyList(),
            workflows = if (BackupDataModule.WORKFLOWS in m) {
                source.workflows.filter { scope.onlyWorkflowIds == null || it.workflowId in scope.onlyWorkflowIds }
            } else emptyList(),
            emulationSlots = if (BackupDataModule.EMULATION_SLOTS in m) {
                source.emulationSlots.filter {
                    (catFilter == null || it.categoryCode in catFilter) &&
                        (scope.onlyEmulationSlotIds == null || it.id in scope.onlyEmulationSlotIds)
                }
            } else emptyList(),
            customSchemeRules = if (BackupDataModule.CUSTOM_SCHEME_RULES in m) source.customSchemeRules else emptyList(),
            customReaderProfiles = if (BackupDataModule.EXTERNAL_READER_PROFILES in m) source.customReaderProfiles else emptyList(),
            quickConnectDevices = if (BackupDataModule.EXTERNAL_READER_PROFILES in m) source.quickConnectDevices else emptyList(),
            commandSnippets = if (BackupDataModule.COMMAND_SNIPPETS in m) {
                source.commandSnippets.filter { scope.onlySnippetIds == null || it.snippetId in scope.onlySnippetIds }
            } else emptyList()
        )
    }

    private fun deriveAesKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val factory = runCatching {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        }.getOrElse {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
        }
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }
}

class EncryptedBackupManager(private val db: AppDatabase) {

    /** 全量加密备份（保留原签名 100% 兼容） */
    suspend fun createEncryptedBackup(
        password: String,
        currentRules: List<SchemeRule>,
        auxiliary: AuxiliaryVaultItems = AuxiliaryVaultItems(customSchemeRules = currentRules)
    ): Result<ByteArray> = createSelectiveEncryptedBackup(
        password = password,
        scope = BackupScopeFilter.fullAll(),
        auxiliary = auxiliary.copy(customSchemeRules = currentRules.ifEmpty { auxiliary.customSchemeRules })
    )

    /**
     * 部分 / 全量选择性加密备份 (`.nfcbak`)：
     * 用户可自由勾选任意模块（例如仅备份「Mifare 密钥 + 门禁转储」或「指令片段 + 自定义外设机组」），甚至只勾选某几个分类/某几张卡片！
     */
    suspend fun createSelectiveEncryptedBackup(
        password: String,
        scope: BackupScopeFilter,
        auxiliary: AuxiliaryVaultItems = AuxiliaryVaultItems()
    ): Result<ByteArray> = runCatching {
        val snapshot = collectScopedSnapshot(scope, auxiliary)
        EncryptedBackupCodec.encryptVaultToBytes(snapshot, password)
    }

    /** 导出不加密的可移植明文 JSON 快照（支持全量或任意勾选部分模块，便于跨工具查看或编辑） */
    suspend fun exportSelectivePlainJson(
        scope: BackupScopeFilter,
        auxiliary: AuxiliaryVaultItems = AuxiliaryVaultItems()
    ): Result<String> = runCatching {
        val snapshot = collectScopedSnapshot(scope, auxiliary)
        EncryptedBackupCodec.encodePortablePlainJson(snapshot)
    }

    /** 免导入预览加密备份包清单 */
    fun previewEncryptedBackup(nfcbakBytes: ByteArray, password: String): Result<BackupManifestPreview> = runCatching {
        val snap = EncryptedBackupCodec.decryptVaultFromBytes(nfcbakBytes, password)
        EncryptedBackupCodec.summarizeSnapshot(snap)
    }

    /** 全量恢复（兼容原有调用） */
    suspend fun restoreEncryptedBackup(nfcbakBytes: ByteArray, password: String): Result<FullVaultSnapshot> =
        restoreSelectiveEncryptedBackup(
            nfcbakBytes = nfcbakBytes,
            password = password,
            modulesToRestore = null, // null 表示恢复备份包中包含的全部模块
            strategy = RestoreConflictStrategy.MERGE_UPSERT
        )

    /**
     * 选择性恢复加密备份：
     * - 即使打开的是一个**全量备份包**，用户也可以在恢复时通过 `modulesToRestore` 只勾选恢复其中某几个模块（如只恢复密钥库，不改动当前历史记录）！
     * - 支持 `MERGE_UPSERT`（增量合并）与 `REPLACE_SELECTED_MODULES`（仅清空重装所选模块，其余模块完全保留）！
     */
    suspend fun restoreSelectiveEncryptedBackup(
        nfcbakBytes: ByteArray,
        password: String,
        modulesToRestore: Set<BackupDataModule>? = null,
        strategy: RestoreConflictStrategy = RestoreConflictStrategy.MERGE_UPSERT
    ): Result<FullVaultSnapshot> = runCatching {
        val fullDecoded = EncryptedBackupCodec.decryptVaultFromBytes(nfcbakBytes, password)
        applySnapshotToDatabase(fullDecoded, modulesToRestore, strategy)
    }

    /** 从明文 JSON 备份选择性恢复 */
    suspend fun restoreSelectivePlainJson(
        rawJson: String,
        modulesToRestore: Set<BackupDataModule>? = null,
        strategy: RestoreConflictStrategy = RestoreConflictStrategy.MERGE_UPSERT
    ): Result<FullVaultSnapshot> = runCatching {
        val decoded = EncryptedBackupCodec.decodePortablePlainJson(rawJson)
        applySnapshotToDatabase(decoded, modulesToRestore, strategy)
    }

    private suspend fun collectScopedSnapshot(
        scope: BackupScopeFilter,
        auxiliary: AuxiliaryVaultItems
    ): FullVaultSnapshot {
        val m = scope.modules
        val raw = FullVaultSnapshot(
            version = 5,
            exportedAtMs = System.currentTimeMillis(),
            isPartialBackup = !scope.isFullScope,
            includedModules = m.toList(),
            categories = if (BackupDataModule.CATEGORIES in m) db.cardCategoryDao().listAll() else emptyList(),
            readHistory = if (BackupDataModule.READ_HISTORY in m) db.readHistoryDao().listAll() else emptyList(),
            writeHistory = if (BackupDataModule.WRITE_HISTORY in m) db.writeHistoryDao().listAll() else emptyList(),
            templates = if (BackupDataModule.TEMPLATES in m) db.writeTemplateDao().listAll() else emptyList(),
            aliases = if (BackupDataModule.ALIASES in m) db.cardAliasDao().listAll() else emptyList(),
            xiaomiDevices = if (BackupDataModule.XIAOMI_DEVICES in m) db.xiaomiDeviceDao().listAll() else emptyList(),
            keys = if (BackupDataModule.MIFARE_KEYS in m) db.keyDictionaryDao().listAll() else emptyList(),
            cardHistoryKeys = if (BackupDataModule.MIFARE_KEYS in m) auxiliary.cardHistoryKeys else emptyList(),
            dumps = if (BackupDataModule.MIFARE_DUMPS in m) db.mifareDumpDao().listAll() else emptyList(),
            workflows = if (BackupDataModule.WORKFLOWS in m) db.taskWorkflowDao().listAll() else emptyList(),
            emulationSlots = if (BackupDataModule.EMULATION_SLOTS in m) db.emulationCardSlotDao().listAll() else emptyList(),
            customSchemeRules = if (BackupDataModule.CUSTOM_SCHEME_RULES in m) auxiliary.customSchemeRules else emptyList(),
            customReaderProfiles = if (BackupDataModule.EXTERNAL_READER_PROFILES in m) auxiliary.customReaderProfiles else emptyList(),
            quickConnectDevices = if (BackupDataModule.EXTERNAL_READER_PROFILES in m) auxiliary.quickConnectDevices else emptyList(),
            commandSnippets = if (BackupDataModule.COMMAND_SNIPPETS in m) auxiliary.commandSnippets else emptyList()
        )
        return EncryptedBackupCodec.filterSnapshot(raw, scope)
    }

    private suspend fun applySnapshotToDatabase(
        decoded: FullVaultSnapshot,
        modulesToRestore: Set<BackupDataModule>?,
        strategy: RestoreConflictStrategy
    ): FullVaultSnapshot {
        val effectiveModules = modulesToRestore ?: decoded.includedModules.toSet().ifEmpty { BackupDataModule.entries.toSet() }
        val filtered = EncryptedBackupCodec.filterSnapshot(decoded, BackupScopeFilter(modules = effectiveModules))
        val replace = strategy == RestoreConflictStrategy.REPLACE_SELECTED_MODULES

        if (BackupDataModule.CATEGORIES in effectiveModules) {
            if (replace) {
                db.cardCategoryDao().listAll().filter { !it.isBuiltIn }.forEach {
                    db.cardCategoryDao().deleteCustomCategory(it.categoryCode)
                }
            }
            if (filtered.categories.isNotEmpty()) db.cardCategoryDao().insertAll(filtered.categories)
        }

        if (BackupDataModule.READ_HISTORY in effectiveModules) {
            if (replace) {
                db.readHistoryDao().clearAll()
            }
            if (filtered.readHistory.isNotEmpty()) {
                for (incoming in filtered.readHistory) {
                    val normUid = incoming.uidHex.uppercase().replace(" ", "").replace(":", "")
                    val existing = if (normUid.isNotBlank()) db.readHistoryDao().findByUid(normUid) else emptyList()
                    if (existing.isEmpty()) {
                        db.readHistoryDao().insert(incoming.copy(id = 0, uidHex = normUid.ifBlank { incoming.uidHex }))
                    } else {
                        val primary = existing.first()
                        val mergedRemark = incoming.remark.ifBlank { primary.remark }
                        val useIncoming = incoming.timestampMs >= primary.timestampMs
                        db.readHistoryDao().updateMergedRecord(
                            id = primary.id,
                            timestampMs = maxOf(incoming.timestampMs, primary.timestampMs),
                            cardTypeZh = if (useIncoming) incoming.cardTypeZh else primary.cardTypeZh,
                            categoryCode = if (useIncoming) incoming.categoryCode else primary.categoryCode,
                            remark = mergedRemark,
                            fullReportJson = if (useIncoming) incoming.fullReportJson else primary.fullReportJson
                        )
                        if (existing.size > 1) {
                            db.readHistoryDao().deleteByIds(existing.drop(1).map { it.id })
                        }
                    }
                }
            }
        }

        if (BackupDataModule.WRITE_HISTORY in effectiveModules) {
            if (replace) db.writeHistoryDao().clearAll()
            if (filtered.writeHistory.isNotEmpty()) db.writeHistoryDao().insertAll(filtered.writeHistory)
        }

        if (BackupDataModule.TEMPLATES in effectiveModules) {
            if (replace) {
                db.writeTemplateDao().listAll().forEach { db.writeTemplateDao().deleteById(it.id) }
            }
            if (filtered.templates.isNotEmpty()) db.writeTemplateDao().insertAll(filtered.templates)
        }

        if (BackupDataModule.ALIASES in effectiveModules) {
            if (replace) {
                db.cardAliasDao().listAll().forEach { db.cardAliasDao().delete(it.uidHex) }
            }
            if (filtered.aliases.isNotEmpty()) db.cardAliasDao().insertAll(filtered.aliases)
        }

        if (BackupDataModule.XIAOMI_DEVICES in effectiveModules) {
            if (replace) {
                db.xiaomiDeviceDao().listAll().forEach { db.xiaomiDeviceDao().deleteById(it.id) }
            }
            if (filtered.xiaomiDevices.isNotEmpty()) db.xiaomiDeviceDao().insertAll(filtered.xiaomiDevices)
        }

        if (BackupDataModule.MIFARE_KEYS in effectiveModules) {
            if (replace) db.keyDictionaryDao().clearAll()
            if (filtered.keys.isNotEmpty()) db.keyDictionaryDao().insertAll(filtered.keys)
        }

        if (BackupDataModule.MIFARE_DUMPS in effectiveModules) {
            if (replace) {
                db.mifareDumpDao().listAll().forEach { db.mifareDumpDao().deleteById(it.id) }
            }
            if (filtered.dumps.isNotEmpty()) db.mifareDumpDao().insertAll(filtered.dumps)
        }

        if (BackupDataModule.WORKFLOWS in effectiveModules) {
            if (replace) {
                db.taskWorkflowDao().listAll().forEach { db.taskWorkflowDao().deleteById(it.workflowId) }
            }
            if (filtered.workflows.isNotEmpty()) db.taskWorkflowDao().insertAll(filtered.workflows)
        }

        if (BackupDataModule.EMULATION_SLOTS in effectiveModules) {
            if (replace) {
                db.emulationCardSlotDao().listAll().forEach { db.emulationCardSlotDao().deleteById(it.id) }
            }
            if (filtered.emulationSlots.isNotEmpty()) db.emulationCardSlotDao().insertAll(filtered.emulationSlots)
        }

        return filtered
    }
}
