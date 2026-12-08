package cn.nfctoolbox.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** 卡品分类字典表（预置 11 大核心卡品 + 支持用户无限新增自定义分类） */
@Serializable
@Entity(tableName = "card_categories")
data class CardCategoryEntity(
    @PrimaryKey val categoryCode: String,
    val displayNameZh: String,
    val iconKey: String = "nfc",
    val sortOrder: Int = 100,
    val isBuiltIn: Boolean = false
)

/** A17–A19：读取历史表（支持备注、卡品分类归档、手动修正后的完整 JSON 快照持久化） */
@Serializable
@Entity(tableName = "read_history")
data class ReadHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val uidHex: String,
    val cardTypeZh: String,
    val categoryCode: String = "ACCESS_DOOR",
    val remark: String,
    val fullReportJson: String
)

/** B30：写入操作历史表 */
@Serializable
@Entity(tableName = "write_history")
data class WriteHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val targetUidHex: String,
    val operationTypeZh: String,
    val categoryCode: String = "CUSTOM_TAG",
    val summaryZh: String,
    val recordsJson: String,
    val verifiedSuccess: Boolean
)

/** B29 & E5：常用写入与快捷指令模板表 */
@Serializable
@Entity(tableName = "write_templates")
data class WriteTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val categoryZh: String,
    val recordsJson: String,
    val pinned: Boolean = false
)

/** F8：卡片备注别名与卡品分类映射表 */
@Serializable
@Entity(tableName = "card_aliases")
data class CardAliasEntity(
    @PrimaryKey val uidHex: String,
    val aliasName: String,
    val categoryTag: String = "门禁/日常",
    val categoryCode: String = "ACCESS_DOOR",
    val colorHex: String = "#1976D2",
    val updatedAtMs: Long = System.currentTimeMillis()
)

/** D6：小米碰一碰设备库表 */
@Serializable
@Entity(tableName = "xiaomi_devices")
data class XiaomiDeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceName: String,
    val deviceTypeName: String,
    val bluetoothMac: String,
    val wifiMac: String = "",
    val formatModeName: String = "AUTO_COMPATIBLE",
    val actionCode: Int = 1,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/** 用户自主导入的合法 Mifare 密钥表（绝不内置任何破解词库！） */
@Serializable
@Entity(tableName = "key_dictionary")
data class KeyDictionaryEntity(
    @PrimaryKey val keyHex: String,
    val groupName: String = "用户导入",
    val addedAtMs: Long = System.currentTimeMillis()
)

/** Mifare 扇区镜像表（支持卡品分类筛选） */
@Serializable
@Entity(tableName = "mifare_dumps")
data class MifareDumpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val uidHex: String,
    val categoryCode: String = "ACCESS_DOOR",
    val cardSizeBytes: Int,
    val mctContent: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

/** 条件自动化任务工作流表 */
@Serializable
@Entity(tableName = "task_workflows")
data class TaskWorkflowEntity(
    @PrimaryKey val workflowId: String,
    val title: String,
    val stepsJson: String,
    val enabled: Boolean = true,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/** 多卡槽门禁/功能卡模拟钱包表（同时服务本地回放、免 Root Android 15+、Root libnfc 与标准 HCE 标签仿真） */
@Serializable
@Entity(tableName = "emulation_card_slots")
data class EmulationCardSlotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val slotName: String,
    val uidHex: String,
    val categoryCode: String = "ACCESS_DOOR",
    val sakByte: Int = 0x08,
    val hceNdefHex: String = "",
    val fullReportJson: String = "",
    val ndefRecordsJson: String = "",
    val isActive: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Dao
interface CardCategoryDao {
    @Query("SELECT * FROM card_categories ORDER BY sortOrder ASC, displayNameZh ASC")
    fun observeAll(): Flow<List<CardCategoryEntity>>

    @Query("SELECT * FROM card_categories ORDER BY sortOrder ASC, displayNameZh ASC")
    suspend fun listAll(): List<CardCategoryEntity>

    @Query("SELECT COUNT(*) FROM card_categories")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CardCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CardCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CardCategoryEntity)

    @Query("DELETE FROM card_categories WHERE categoryCode = :code AND isBuiltIn = 0")
    suspend fun deleteCustomCategory(code: String)
}

@Dao
interface ReadHistoryDao {
    @Query("SELECT * FROM read_history ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<ReadHistoryEntity>>

    @Query("SELECT * FROM read_history WHERE categoryCode = :categoryCode ORDER BY timestampMs DESC")
    fun observeByCategory(categoryCode: String): Flow<List<ReadHistoryEntity>>

    @Query("SELECT * FROM read_history ORDER BY timestampMs DESC")
    suspend fun listAll(): List<ReadHistoryEntity>

    @Query("SELECT * FROM read_history WHERE uidHex = :uidHex ORDER BY timestampMs DESC")
    suspend fun findByUid(uidHex: String): List<ReadHistoryEntity>

    @Query("SELECT * FROM read_history WHERE id IN (:ids) ORDER BY timestampMs DESC")
    suspend fun listByIds(ids: List<Long>): List<ReadHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ReadHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ReadHistoryEntity>)

    @Query("UPDATE read_history SET remark = :remark WHERE id = :id")
    suspend fun updateRemark(id: Long, remark: String)

    @Query("UPDATE read_history SET categoryCode = :categoryCode WHERE id = :id")
    suspend fun updateCategory(id: Long, categoryCode: String)

    @Query("UPDATE read_history SET categoryCode = :categoryCode WHERE id IN (:ids)")
    suspend fun updateCategoryBatch(ids: List<Long>, categoryCode: String)

    @Query("UPDATE read_history SET fullReportJson = :fullReportJson, cardTypeZh = :cardTypeZh, uidHex = :uidHex, remark = :remark WHERE id = :id")
    suspend fun updateFullRecord(id: Long, uidHex: String, cardTypeZh: String, remark: String, fullReportJson: String)

    @Query("UPDATE read_history SET timestampMs = :timestampMs, cardTypeZh = :cardTypeZh, categoryCode = :categoryCode, remark = :remark, fullReportJson = :fullReportJson WHERE id = :id")
    suspend fun updateMergedRecord(
        id: Long,
        timestampMs: Long,
        cardTypeZh: String,
        categoryCode: String,
        remark: String,
        fullReportJson: String
    )

    @Query("DELETE FROM read_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM read_history WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM read_history")
    suspend fun clearAll()
}

@Dao
interface WriteHistoryDao {
    @Query("SELECT * FROM write_history ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<WriteHistoryEntity>>

    @Query("SELECT * FROM write_history ORDER BY timestampMs DESC")
    suspend fun listAll(): List<WriteHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: WriteHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<WriteHistoryEntity>)

    @Query("DELETE FROM write_history")
    suspend fun clearAll()
}

@Dao
interface WriteTemplateDao {
    @Query("SELECT * FROM write_templates ORDER BY pinned DESC, id DESC")
    fun observeAll(): Flow<List<WriteTemplateEntity>>

    @Query("SELECT * FROM write_templates WHERE categoryZh = :categoryZh ORDER BY pinned DESC, id DESC")
    fun observeByCategory(categoryZh: String): Flow<List<WriteTemplateEntity>>

    @Query("SELECT * FROM write_templates ORDER BY pinned DESC, id DESC")
    suspend fun listAll(): List<WriteTemplateEntity>

    @Query("SELECT COUNT(*) FROM write_templates")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WriteTemplateEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<WriteTemplateEntity>)

    @Query("DELETE FROM write_templates WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CardAliasDao {
    @Query("SELECT * FROM card_aliases ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<CardAliasEntity>>

    @Query("SELECT * FROM card_aliases WHERE categoryCode = :categoryCode ORDER BY updatedAtMs DESC")
    fun observeByCategory(categoryCode: String): Flow<List<CardAliasEntity>>

    @Query("SELECT * FROM card_aliases ORDER BY updatedAtMs DESC")
    suspend fun listAll(): List<CardAliasEntity>

    @Query("SELECT * FROM card_aliases WHERE uidHex = :uidHex LIMIT 1")
    suspend fun findByUid(uidHex: String): CardAliasEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CardAliasEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CardAliasEntity>)

    @Query("DELETE FROM card_aliases WHERE uidHex = :uidHex")
    suspend fun delete(uidHex: String)
}

@Dao
interface XiaomiDeviceDao {
    @Query("SELECT * FROM xiaomi_devices ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<XiaomiDeviceEntity>>

    @Query("SELECT * FROM xiaomi_devices ORDER BY updatedAtMs DESC")
    suspend fun listAll(): List<XiaomiDeviceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: XiaomiDeviceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<XiaomiDeviceEntity>)

    @Query("DELETE FROM xiaomi_devices WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface KeyDictionaryDao {
    @Query("SELECT * FROM key_dictionary ORDER BY addedAtMs DESC")
    fun observeAll(): Flow<List<KeyDictionaryEntity>>

    @Query("SELECT * FROM key_dictionary ORDER BY addedAtMs DESC")
    suspend fun listAll(): List<KeyDictionaryEntity>

    @Query("SELECT keyHex FROM key_dictionary")
    suspend fun getAllKeysHex(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(keys: List<KeyDictionaryEntity>)

    @Query("DELETE FROM key_dictionary WHERE keyHex = :keyHex")
    suspend fun deleteKey(keyHex: String)

    @Query("DELETE FROM key_dictionary")
    suspend fun clearAll()
}

@Dao
interface MifareDumpDao {
    @Query("SELECT * FROM mifare_dumps ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<MifareDumpEntity>>

    @Query("SELECT * FROM mifare_dumps WHERE categoryCode = :categoryCode ORDER BY createdAtMs DESC")
    fun observeByCategory(categoryCode: String): Flow<List<MifareDumpEntity>>

    @Query("SELECT * FROM mifare_dumps ORDER BY createdAtMs DESC")
    suspend fun listAll(): List<MifareDumpEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MifareDumpEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<MifareDumpEntity>)

    @Query("DELETE FROM mifare_dumps WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TaskWorkflowDao {
    @Query("SELECT * FROM task_workflows ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<TaskWorkflowEntity>>

    @Query("SELECT * FROM task_workflows ORDER BY updatedAtMs DESC")
    suspend fun listAll(): List<TaskWorkflowEntity>

    @Query("SELECT * FROM task_workflows WHERE workflowId = :id LIMIT 1")
    suspend fun getById(id: String): TaskWorkflowEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TaskWorkflowEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<TaskWorkflowEntity>)

    @Query("DELETE FROM task_workflows WHERE workflowId = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface EmulationCardSlotDao {
    @Query("SELECT * FROM emulation_card_slots ORDER BY id ASC")
    fun observeAll(): Flow<List<EmulationCardSlotEntity>>

    @Query("SELECT * FROM emulation_card_slots WHERE categoryCode = :categoryCode ORDER BY id ASC")
    fun observeByCategory(categoryCode: String): Flow<List<EmulationCardSlotEntity>>

    @Query("SELECT * FROM emulation_card_slots ORDER BY id ASC")
    suspend fun listAll(): List<EmulationCardSlotEntity>

    @Query("SELECT * FROM emulation_card_slots WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveSlot(): EmulationCardSlotEntity?

    @Query("SELECT * FROM emulation_card_slots WHERE uidHex = :uidHex LIMIT 1")
    suspend fun findByUid(uidHex: String): EmulationCardSlotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: EmulationCardSlotEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<EmulationCardSlotEntity>)

    @Query("UPDATE emulation_card_slots SET isActive = 0")
    suspend fun deactivateAll()

    @Query("UPDATE emulation_card_slots SET isActive = 1 WHERE id = :id")
    suspend fun activateById(id: Long)

    @Transaction
    suspend fun markOnlyActive(id: Long) {
        deactivateAll()
        activateById(id)
    }

    @Query("DELETE FROM emulation_card_slots WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Database(
    entities = [
        CardCategoryEntity::class,
        ReadHistoryEntity::class,
        WriteHistoryEntity::class,
        WriteTemplateEntity::class,
        CardAliasEntity::class,
        XiaomiDeviceEntity::class,
        KeyDictionaryEntity::class,
        MifareDumpEntity::class,
        TaskWorkflowEntity::class,
        EmulationCardSlotEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardCategoryDao(): CardCategoryDao
    abstract fun readHistoryDao(): ReadHistoryDao
    abstract fun writeHistoryDao(): WriteHistoryDao
    abstract fun writeTemplateDao(): WriteTemplateDao
    abstract fun cardAliasDao(): CardAliasDao
    abstract fun xiaomiDeviceDao(): XiaomiDeviceDao
    abstract fun keyDictionaryDao(): KeyDictionaryDao
    abstract fun mifareDumpDao(): MifareDumpDao
    abstract fun taskWorkflowDao(): TaskWorkflowDao
    abstract fun emulationCardSlotDao(): EmulationCardSlotDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val existingCols = mutableSetOf<String>()
                db.query("PRAGMA table_info(`emulation_card_slots`)").use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIdx >= 0) existingCols += cursor.getString(nameIdx)
                    }
                }
                if ("fullReportJson" !in existingCols) {
                    db.execSQL("ALTER TABLE emulation_card_slots ADD COLUMN fullReportJson TEXT NOT NULL DEFAULT ''")
                }
                if ("ndefRecordsJson" !in existingCols) {
                    db.execSQL("ALTER TABLE emulation_card_slots ADD COLUMN ndefRecordsJson TEXT NOT NULL DEFAULT ''")
                }
            }
        }

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "nfc_toolbox.db"
                )
                    .addMigrations(MIGRATION_3_4)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
