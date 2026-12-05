package cn.nfctoolbox.data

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

@Serializable
data class FullVaultSnapshot(
    val version: Int = 3,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val categories: List<CardCategoryEntity> = emptyList(),
    val readHistory: List<ReadHistoryEntity> = emptyList(),
    val writeHistory: List<WriteHistoryEntity> = emptyList(),
    val templates: List<WriteTemplateEntity> = emptyList(),
    val aliases: List<CardAliasEntity> = emptyList(),
    val xiaomiDevices: List<XiaomiDeviceEntity> = emptyList(),
    val keys: List<KeyDictionaryEntity> = emptyList(),
    val dumps: List<MifareDumpEntity> = emptyList(),
    val workflows: List<TaskWorkflowEntity> = emptyList(),
    val emulationSlots: List<EmulationCardSlotEntity> = emptyList(),
    val customSchemeRules: List<SchemeRule> = emptyList()
)

/**
 * 全库离线 AES-256-GCM 单文件加密备份与恢复引擎 (`.nfcbak`)
 * 文件二进制结构：[8B Magic "NFCBAK01"][16B Random Salt][12B GCM IV][Ciphertext + 16B AuthTag]
 * 严格本地运行，保障用户门禁 Dump、私有密钥本与读取历史换机/刷机无损迁移且防泄露！
 */
object EncryptedBackupCodec {

    private val MAGIC = "NFCBAK01".toByteArray(StandardCharsets.US_ASCII)
    private const val PBKDF2_ITERATIONS = 65_536
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_TAG_BITS = 128

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encryptVaultToBytes(snapshot: FullVaultSnapshot, password: String): ByteArray {
        require(password.length >= 4) { "加密口令至少需要 4 个字符" }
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

    private fun deriveAesKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }
}

class EncryptedBackupManager(private val db: AppDatabase) {

    suspend fun createEncryptedBackup(password: String, currentRules: List<SchemeRule>): Result<ByteArray> = runCatching {
        val snapshot = FullVaultSnapshot(
            categories = db.cardCategoryDao().listAll(),
            readHistory = db.readHistoryDao().listAll(),
            writeHistory = db.writeHistoryDao().listAll(),
            templates = db.writeTemplateDao().listAll(),
            aliases = db.cardAliasDao().listAll(),
            xiaomiDevices = db.xiaomiDeviceDao().listAll(),
            keys = db.keyDictionaryDao().listAll(),
            dumps = db.mifareDumpDao().listAll(),
            workflows = db.taskWorkflowDao().listAll(),
            emulationSlots = db.emulationCardSlotDao().listAll(),
            customSchemeRules = currentRules
        )
        EncryptedBackupCodec.encryptVaultToBytes(snapshot, password)
    }

    suspend fun restoreEncryptedBackup(nfcbakBytes: ByteArray, password: String): Result<FullVaultSnapshot> = runCatching {
        val snapshot = EncryptedBackupCodec.decryptVaultFromBytes(nfcbakBytes, password)
        if (snapshot.categories.isNotEmpty()) db.cardCategoryDao().insertAll(snapshot.categories)
        db.readHistoryDao().insertAll(snapshot.readHistory)
        db.writeHistoryDao().insertAll(snapshot.writeHistory)
        db.writeTemplateDao().insertAll(snapshot.templates)
        db.cardAliasDao().insertAll(snapshot.aliases)
        db.xiaomiDeviceDao().insertAll(snapshot.xiaomiDevices)
        db.keyDictionaryDao().insertAll(snapshot.keys)
        db.mifareDumpDao().insertAll(snapshot.dumps)
        db.taskWorkflowDao().insertAll(snapshot.workflows)
        db.emulationCardSlotDao().insertAll(snapshot.emulationSlots)
        snapshot
    }
}
