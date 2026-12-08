package cn.nfctoolbox.data;

import androidx.annotation.NonNull;
import androidx.room.DatabaseConfiguration;
import androidx.room.InvalidationTracker;
import androidx.room.RoomDatabase;
import androidx.room.RoomOpenHelper;
import androidx.room.migration.AutoMigrationSpec;
import androidx.room.migration.Migration;
import androidx.room.util.DBUtil;
import androidx.room.util.TableInfo;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;


@SuppressWarnings({"unchecked", "deprecation"})
public final class AppDatabase_Impl extends AppDatabase {
  private volatile CardCategoryDao _cardCategoryDao;

  private volatile ReadHistoryDao _readHistoryDao;

  private volatile WriteHistoryDao _writeHistoryDao;

  private volatile WriteTemplateDao _writeTemplateDao;

  private volatile CardAliasDao _cardAliasDao;

  private volatile XiaomiDeviceDao _xiaomiDeviceDao;

  private volatile KeyDictionaryDao _keyDictionaryDao;

  private volatile MifareDumpDao _mifareDumpDao;

  private volatile TaskWorkflowDao _taskWorkflowDao;

  private volatile EmulationCardSlotDao _emulationCardSlotDao;

  @Override
  @NonNull
  protected SupportSQLiteOpenHelper createOpenHelper(@NonNull final DatabaseConfiguration config) {
    final SupportSQLiteOpenHelper.Callback _openCallback = new RoomOpenHelper(config, new RoomOpenHelper.Delegate(4) {
      @Override
      public void createAllTables(@NonNull final SupportSQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `card_categories` (`categoryCode` TEXT NOT NULL, `displayNameZh` TEXT NOT NULL, `iconKey` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `isBuiltIn` INTEGER NOT NULL, PRIMARY KEY(`categoryCode`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `read_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `timestampMs` INTEGER NOT NULL, `uidHex` TEXT NOT NULL, `cardTypeZh` TEXT NOT NULL, `categoryCode` TEXT NOT NULL, `remark` TEXT NOT NULL, `fullReportJson` TEXT NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS `write_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `timestampMs` INTEGER NOT NULL, `targetUidHex` TEXT NOT NULL, `operationTypeZh` TEXT NOT NULL, `categoryCode` TEXT NOT NULL, `summaryZh` TEXT NOT NULL, `recordsJson` TEXT NOT NULL, `verifiedSuccess` INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS `write_templates` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `categoryZh` TEXT NOT NULL, `recordsJson` TEXT NOT NULL, `pinned` INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS `card_aliases` (`uidHex` TEXT NOT NULL, `aliasName` TEXT NOT NULL, `categoryTag` TEXT NOT NULL, `categoryCode` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`uidHex`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `xiaomi_devices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deviceName` TEXT NOT NULL, `deviceTypeName` TEXT NOT NULL, `bluetoothMac` TEXT NOT NULL, `wifiMac` TEXT NOT NULL, `formatModeName` TEXT NOT NULL, `actionCode` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS `key_dictionary` (`keyHex` TEXT NOT NULL, `groupName` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`keyHex`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `mifare_dumps` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `uidHex` TEXT NOT NULL, `categoryCode` TEXT NOT NULL, `cardSizeBytes` INTEGER NOT NULL, `mctContent` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS `task_workflows` (`workflowId` TEXT NOT NULL, `title` TEXT NOT NULL, `stepsJson` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`workflowId`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `emulation_card_slots` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `slotName` TEXT NOT NULL, `uidHex` TEXT NOT NULL, `categoryCode` TEXT NOT NULL, `sakByte` INTEGER NOT NULL, `hceNdefHex` TEXT NOT NULL, `fullReportJson` TEXT NOT NULL DEFAULT '', `ndefRecordsJson` TEXT NOT NULL DEFAULT '', `isActive` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)");
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '00278adf2cc1c88819b95957b15520b4')");
      }

      @Override
      public void dropAllTables(@NonNull final SupportSQLiteDatabase db) {
        db.execSQL("DROP TABLE IF EXISTS `card_categories`");
        db.execSQL("DROP TABLE IF EXISTS `read_history`");
        db.execSQL("DROP TABLE IF EXISTS `write_history`");
        db.execSQL("DROP TABLE IF EXISTS `write_templates`");
        db.execSQL("DROP TABLE IF EXISTS `card_aliases`");
        db.execSQL("DROP TABLE IF EXISTS `xiaomi_devices`");
        db.execSQL("DROP TABLE IF EXISTS `key_dictionary`");
        db.execSQL("DROP TABLE IF EXISTS `mifare_dumps`");
        db.execSQL("DROP TABLE IF EXISTS `task_workflows`");
        db.execSQL("DROP TABLE IF EXISTS `emulation_card_slots`");
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onDestructiveMigration(db);
          }
        }
      }

      @Override
      public void onCreate(@NonNull final SupportSQLiteDatabase db) {
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onCreate(db);
          }
        }
      }

      @Override
      public void onOpen(@NonNull final SupportSQLiteDatabase db) {
        mDatabase = db;
        internalInitInvalidationTracker(db);
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onOpen(db);
          }
        }
      }

      @Override
      public void onPreMigrate(@NonNull final SupportSQLiteDatabase db) {
        DBUtil.dropFtsSyncTriggers(db);
      }

      @Override
      public void onPostMigrate(@NonNull final SupportSQLiteDatabase db) {
      }

      @Override
      @NonNull
      public RoomOpenHelper.ValidationResult onValidateSchema(
          @NonNull final SupportSQLiteDatabase db) {
        final HashMap<String, TableInfo.Column> _columnsCardCategories = new HashMap<String, TableInfo.Column>(5);
        _columnsCardCategories.put("categoryCode", new TableInfo.Column("categoryCode", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCardCategories.put("displayNameZh", new TableInfo.Column("displayNameZh", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCardCategories.put("iconKey", new TableInfo.Column("iconKey", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCardCategories.put("sortOrder", new TableInfo.Column("sortOrder", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCardCategories.put("isBuiltIn", new TableInfo.Column("isBuiltIn", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysCardCategories = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesCardCategories = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoCardCategories = new TableInfo("card_categories", _columnsCardCategories, _foreignKeysCardCategories, _indicesCardCategories);
        final TableInfo _existingCardCategories = TableInfo.read(db, "card_categories");
        if (!_infoCardCategories.equals(_existingCardCategories)) {
          return new RoomOpenHelper.ValidationResult(false, "card_categories(cn.nfctoolbox.data.CardCategoryEntity).\n"
                  + " Expected:\n" + _infoCardCategories + "\n"
                  + " Found:\n" + _existingCardCategories);
        }
        final HashMap<String, TableInfo.Column> _columnsReadHistory = new HashMap<String, TableInfo.Column>(7);
        _columnsReadHistory.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsReadHistory.put("timestampMs", new TableInfo.Column("timestampMs", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsReadHistory.put("uidHex", new TableInfo.Column("uidHex", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsReadHistory.put("cardTypeZh", new TableInfo.Column("cardTypeZh", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsReadHistory.put("categoryCode", new TableInfo.Column("categoryCode", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsReadHistory.put("remark", new TableInfo.Column("remark", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsReadHistory.put("fullReportJson", new TableInfo.Column("fullReportJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysReadHistory = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesReadHistory = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoReadHistory = new TableInfo("read_history", _columnsReadHistory, _foreignKeysReadHistory, _indicesReadHistory);
        final TableInfo _existingReadHistory = TableInfo.read(db, "read_history");
        if (!_infoReadHistory.equals(_existingReadHistory)) {
          return new RoomOpenHelper.ValidationResult(false, "read_history(cn.nfctoolbox.data.ReadHistoryEntity).\n"
                  + " Expected:\n" + _infoReadHistory + "\n"
                  + " Found:\n" + _existingReadHistory);
        }
        final HashMap<String, TableInfo.Column> _columnsWriteHistory = new HashMap<String, TableInfo.Column>(8);
        _columnsWriteHistory.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteHistory.put("timestampMs", new TableInfo.Column("timestampMs", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteHistory.put("targetUidHex", new TableInfo.Column("targetUidHex", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteHistory.put("operationTypeZh", new TableInfo.Column("operationTypeZh", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteHistory.put("categoryCode", new TableInfo.Column("categoryCode", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteHistory.put("summaryZh", new TableInfo.Column("summaryZh", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteHistory.put("recordsJson", new TableInfo.Column("recordsJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteHistory.put("verifiedSuccess", new TableInfo.Column("verifiedSuccess", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysWriteHistory = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesWriteHistory = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoWriteHistory = new TableInfo("write_history", _columnsWriteHistory, _foreignKeysWriteHistory, _indicesWriteHistory);
        final TableInfo _existingWriteHistory = TableInfo.read(db, "write_history");
        if (!_infoWriteHistory.equals(_existingWriteHistory)) {
          return new RoomOpenHelper.ValidationResult(false, "write_history(cn.nfctoolbox.data.WriteHistoryEntity).\n"
                  + " Expected:\n" + _infoWriteHistory + "\n"
                  + " Found:\n" + _existingWriteHistory);
        }
        final HashMap<String, TableInfo.Column> _columnsWriteTemplates = new HashMap<String, TableInfo.Column>(5);
        _columnsWriteTemplates.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteTemplates.put("name", new TableInfo.Column("name", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteTemplates.put("categoryZh", new TableInfo.Column("categoryZh", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteTemplates.put("recordsJson", new TableInfo.Column("recordsJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsWriteTemplates.put("pinned", new TableInfo.Column("pinned", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysWriteTemplates = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesWriteTemplates = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoWriteTemplates = new TableInfo("write_templates", _columnsWriteTemplates, _foreignKeysWriteTemplates, _indicesWriteTemplates);
        final TableInfo _existingWriteTemplates = TableInfo.read(db, "write_templates");
        if (!_infoWriteTemplates.equals(_existingWriteTemplates)) {
          return new RoomOpenHelper.ValidationResult(false, "write_templates(cn.nfctoolbox.data.WriteTemplateEntity).\n"
                  + " Expected:\n" + _infoWriteTemplates + "\n"
                  + " Found:\n" + _existingWriteTemplates);
        }
        final HashMap<String, TableInfo.Column> _columnsCardAliases = new HashMap<String, TableInfo.Column>(6);
        _columnsCardAliases.put("uidHex", new TableInfo.Column("uidHex", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCardAliases.put("aliasName", new TableInfo.Column("aliasName", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCardAliases.put("categoryTag", new TableInfo.Column("categoryTag", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCardAliases.put("categoryCode", new TableInfo.Column("categoryCode", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCardAliases.put("colorHex", new TableInfo.Column("colorHex", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCardAliases.put("updatedAtMs", new TableInfo.Column("updatedAtMs", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysCardAliases = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesCardAliases = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoCardAliases = new TableInfo("card_aliases", _columnsCardAliases, _foreignKeysCardAliases, _indicesCardAliases);
        final TableInfo _existingCardAliases = TableInfo.read(db, "card_aliases");
        if (!_infoCardAliases.equals(_existingCardAliases)) {
          return new RoomOpenHelper.ValidationResult(false, "card_aliases(cn.nfctoolbox.data.CardAliasEntity).\n"
                  + " Expected:\n" + _infoCardAliases + "\n"
                  + " Found:\n" + _existingCardAliases);
        }
        final HashMap<String, TableInfo.Column> _columnsXiaomiDevices = new HashMap<String, TableInfo.Column>(8);
        _columnsXiaomiDevices.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsXiaomiDevices.put("deviceName", new TableInfo.Column("deviceName", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsXiaomiDevices.put("deviceTypeName", new TableInfo.Column("deviceTypeName", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsXiaomiDevices.put("bluetoothMac", new TableInfo.Column("bluetoothMac", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsXiaomiDevices.put("wifiMac", new TableInfo.Column("wifiMac", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsXiaomiDevices.put("formatModeName", new TableInfo.Column("formatModeName", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsXiaomiDevices.put("actionCode", new TableInfo.Column("actionCode", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsXiaomiDevices.put("updatedAtMs", new TableInfo.Column("updatedAtMs", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysXiaomiDevices = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesXiaomiDevices = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoXiaomiDevices = new TableInfo("xiaomi_devices", _columnsXiaomiDevices, _foreignKeysXiaomiDevices, _indicesXiaomiDevices);
        final TableInfo _existingXiaomiDevices = TableInfo.read(db, "xiaomi_devices");
        if (!_infoXiaomiDevices.equals(_existingXiaomiDevices)) {
          return new RoomOpenHelper.ValidationResult(false, "xiaomi_devices(cn.nfctoolbox.data.XiaomiDeviceEntity).\n"
                  + " Expected:\n" + _infoXiaomiDevices + "\n"
                  + " Found:\n" + _existingXiaomiDevices);
        }
        final HashMap<String, TableInfo.Column> _columnsKeyDictionary = new HashMap<String, TableInfo.Column>(3);
        _columnsKeyDictionary.put("keyHex", new TableInfo.Column("keyHex", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsKeyDictionary.put("groupName", new TableInfo.Column("groupName", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsKeyDictionary.put("addedAtMs", new TableInfo.Column("addedAtMs", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysKeyDictionary = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesKeyDictionary = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoKeyDictionary = new TableInfo("key_dictionary", _columnsKeyDictionary, _foreignKeysKeyDictionary, _indicesKeyDictionary);
        final TableInfo _existingKeyDictionary = TableInfo.read(db, "key_dictionary");
        if (!_infoKeyDictionary.equals(_existingKeyDictionary)) {
          return new RoomOpenHelper.ValidationResult(false, "key_dictionary(cn.nfctoolbox.data.KeyDictionaryEntity).\n"
                  + " Expected:\n" + _infoKeyDictionary + "\n"
                  + " Found:\n" + _existingKeyDictionary);
        }
        final HashMap<String, TableInfo.Column> _columnsMifareDumps = new HashMap<String, TableInfo.Column>(7);
        _columnsMifareDumps.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsMifareDumps.put("title", new TableInfo.Column("title", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsMifareDumps.put("uidHex", new TableInfo.Column("uidHex", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsMifareDumps.put("categoryCode", new TableInfo.Column("categoryCode", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsMifareDumps.put("cardSizeBytes", new TableInfo.Column("cardSizeBytes", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsMifareDumps.put("mctContent", new TableInfo.Column("mctContent", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsMifareDumps.put("createdAtMs", new TableInfo.Column("createdAtMs", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysMifareDumps = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesMifareDumps = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoMifareDumps = new TableInfo("mifare_dumps", _columnsMifareDumps, _foreignKeysMifareDumps, _indicesMifareDumps);
        final TableInfo _existingMifareDumps = TableInfo.read(db, "mifare_dumps");
        if (!_infoMifareDumps.equals(_existingMifareDumps)) {
          return new RoomOpenHelper.ValidationResult(false, "mifare_dumps(cn.nfctoolbox.data.MifareDumpEntity).\n"
                  + " Expected:\n" + _infoMifareDumps + "\n"
                  + " Found:\n" + _existingMifareDumps);
        }
        final HashMap<String, TableInfo.Column> _columnsTaskWorkflows = new HashMap<String, TableInfo.Column>(5);
        _columnsTaskWorkflows.put("workflowId", new TableInfo.Column("workflowId", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsTaskWorkflows.put("title", new TableInfo.Column("title", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsTaskWorkflows.put("stepsJson", new TableInfo.Column("stepsJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsTaskWorkflows.put("enabled", new TableInfo.Column("enabled", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsTaskWorkflows.put("updatedAtMs", new TableInfo.Column("updatedAtMs", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysTaskWorkflows = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesTaskWorkflows = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoTaskWorkflows = new TableInfo("task_workflows", _columnsTaskWorkflows, _foreignKeysTaskWorkflows, _indicesTaskWorkflows);
        final TableInfo _existingTaskWorkflows = TableInfo.read(db, "task_workflows");
        if (!_infoTaskWorkflows.equals(_existingTaskWorkflows)) {
          return new RoomOpenHelper.ValidationResult(false, "task_workflows(cn.nfctoolbox.data.TaskWorkflowEntity).\n"
                  + " Expected:\n" + _infoTaskWorkflows + "\n"
                  + " Found:\n" + _existingTaskWorkflows);
        }
        final HashMap<String, TableInfo.Column> _columnsEmulationCardSlots = new HashMap<String, TableInfo.Column>(10);
        _columnsEmulationCardSlots.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEmulationCardSlots.put("slotName", new TableInfo.Column("slotName", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEmulationCardSlots.put("uidHex", new TableInfo.Column("uidHex", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEmulationCardSlots.put("categoryCode", new TableInfo.Column("categoryCode", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEmulationCardSlots.put("sakByte", new TableInfo.Column("sakByte", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEmulationCardSlots.put("hceNdefHex", new TableInfo.Column("hceNdefHex", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEmulationCardSlots.put("fullReportJson", new TableInfo.Column("fullReportJson", "TEXT", true, 0, "''", TableInfo.CREATED_FROM_ENTITY));
        _columnsEmulationCardSlots.put("ndefRecordsJson", new TableInfo.Column("ndefRecordsJson", "TEXT", true, 0, "''", TableInfo.CREATED_FROM_ENTITY));
        _columnsEmulationCardSlots.put("isActive", new TableInfo.Column("isActive", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEmulationCardSlots.put("createdAtMs", new TableInfo.Column("createdAtMs", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysEmulationCardSlots = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesEmulationCardSlots = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoEmulationCardSlots = new TableInfo("emulation_card_slots", _columnsEmulationCardSlots, _foreignKeysEmulationCardSlots, _indicesEmulationCardSlots);
        final TableInfo _existingEmulationCardSlots = TableInfo.read(db, "emulation_card_slots");
        if (!_infoEmulationCardSlots.equals(_existingEmulationCardSlots)) {
          return new RoomOpenHelper.ValidationResult(false, "emulation_card_slots(cn.nfctoolbox.data.EmulationCardSlotEntity).\n"
                  + " Expected:\n" + _infoEmulationCardSlots + "\n"
                  + " Found:\n" + _existingEmulationCardSlots);
        }
        return new RoomOpenHelper.ValidationResult(true, null);
      }
    }, "00278adf2cc1c88819b95957b15520b4", "1457bdb9a2d505e8712d44e752c29e3d");
    final SupportSQLiteOpenHelper.Configuration _sqliteConfig = SupportSQLiteOpenHelper.Configuration.builder(config.context).name(config.name).callback(_openCallback).build();
    final SupportSQLiteOpenHelper _helper = config.sqliteOpenHelperFactory.create(_sqliteConfig);
    return _helper;
  }

  @Override
  @NonNull
  protected InvalidationTracker createInvalidationTracker() {
    final HashMap<String, String> _shadowTablesMap = new HashMap<String, String>(0);
    final HashMap<String, Set<String>> _viewTables = new HashMap<String, Set<String>>(0);
    return new InvalidationTracker(this, _shadowTablesMap, _viewTables, "card_categories","read_history","write_history","write_templates","card_aliases","xiaomi_devices","key_dictionary","mifare_dumps","task_workflows","emulation_card_slots");
  }

  @Override
  public void clearAllTables() {
    super.assertNotMainThread();
    final SupportSQLiteDatabase _db = super.getOpenHelper().getWritableDatabase();
    try {
      super.beginTransaction();
      _db.execSQL("DELETE FROM `card_categories`");
      _db.execSQL("DELETE FROM `read_history`");
      _db.execSQL("DELETE FROM `write_history`");
      _db.execSQL("DELETE FROM `write_templates`");
      _db.execSQL("DELETE FROM `card_aliases`");
      _db.execSQL("DELETE FROM `xiaomi_devices`");
      _db.execSQL("DELETE FROM `key_dictionary`");
      _db.execSQL("DELETE FROM `mifare_dumps`");
      _db.execSQL("DELETE FROM `task_workflows`");
      _db.execSQL("DELETE FROM `emulation_card_slots`");
      super.setTransactionSuccessful();
    } finally {
      super.endTransaction();
      _db.query("PRAGMA wal_checkpoint(FULL)").close();
      if (!_db.inTransaction()) {
        _db.execSQL("VACUUM");
      }
    }
  }

  @Override
  @NonNull
  protected Map<Class<?>, List<Class<?>>> getRequiredTypeConverters() {
    final HashMap<Class<?>, List<Class<?>>> _typeConvertersMap = new HashMap<Class<?>, List<Class<?>>>();
    _typeConvertersMap.put(CardCategoryDao.class, CardCategoryDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(ReadHistoryDao.class, ReadHistoryDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(WriteHistoryDao.class, WriteHistoryDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(WriteTemplateDao.class, WriteTemplateDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(CardAliasDao.class, CardAliasDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(XiaomiDeviceDao.class, XiaomiDeviceDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(KeyDictionaryDao.class, KeyDictionaryDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(MifareDumpDao.class, MifareDumpDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(TaskWorkflowDao.class, TaskWorkflowDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(EmulationCardSlotDao.class, EmulationCardSlotDao_Impl.getRequiredConverters());
    return _typeConvertersMap;
  }

  @Override
  @NonNull
  public Set<Class<? extends AutoMigrationSpec>> getRequiredAutoMigrationSpecs() {
    final HashSet<Class<? extends AutoMigrationSpec>> _autoMigrationSpecsSet = new HashSet<Class<? extends AutoMigrationSpec>>();
    return _autoMigrationSpecsSet;
  }

  @Override
  @NonNull
  public List<Migration> getAutoMigrations(
      @NonNull final Map<Class<? extends AutoMigrationSpec>, AutoMigrationSpec> autoMigrationSpecs) {
    final List<Migration> _autoMigrations = new ArrayList<Migration>();
    return _autoMigrations;
  }

  @Override
  public CardCategoryDao cardCategoryDao() {
    if (_cardCategoryDao != null) {
      return _cardCategoryDao;
    } else {
      synchronized(this) {
        if(_cardCategoryDao == null) {
          _cardCategoryDao = new CardCategoryDao_Impl(this);
        }
        return _cardCategoryDao;
      }
    }
  }

  @Override
  public ReadHistoryDao readHistoryDao() {
    if (_readHistoryDao != null) {
      return _readHistoryDao;
    } else {
      synchronized(this) {
        if(_readHistoryDao == null) {
          _readHistoryDao = new ReadHistoryDao_Impl(this);
        }
        return _readHistoryDao;
      }
    }
  }

  @Override
  public WriteHistoryDao writeHistoryDao() {
    if (_writeHistoryDao != null) {
      return _writeHistoryDao;
    } else {
      synchronized(this) {
        if(_writeHistoryDao == null) {
          _writeHistoryDao = new WriteHistoryDao_Impl(this);
        }
        return _writeHistoryDao;
      }
    }
  }

  @Override
  public WriteTemplateDao writeTemplateDao() {
    if (_writeTemplateDao != null) {
      return _writeTemplateDao;
    } else {
      synchronized(this) {
        if(_writeTemplateDao == null) {
          _writeTemplateDao = new WriteTemplateDao_Impl(this);
        }
        return _writeTemplateDao;
      }
    }
  }

  @Override
  public CardAliasDao cardAliasDao() {
    if (_cardAliasDao != null) {
      return _cardAliasDao;
    } else {
      synchronized(this) {
        if(_cardAliasDao == null) {
          _cardAliasDao = new CardAliasDao_Impl(this);
        }
        return _cardAliasDao;
      }
    }
  }

  @Override
  public XiaomiDeviceDao xiaomiDeviceDao() {
    if (_xiaomiDeviceDao != null) {
      return _xiaomiDeviceDao;
    } else {
      synchronized(this) {
        if(_xiaomiDeviceDao == null) {
          _xiaomiDeviceDao = new XiaomiDeviceDao_Impl(this);
        }
        return _xiaomiDeviceDao;
      }
    }
  }

  @Override
  public KeyDictionaryDao keyDictionaryDao() {
    if (_keyDictionaryDao != null) {
      return _keyDictionaryDao;
    } else {
      synchronized(this) {
        if(_keyDictionaryDao == null) {
          _keyDictionaryDao = new KeyDictionaryDao_Impl(this);
        }
        return _keyDictionaryDao;
      }
    }
  }

  @Override
  public MifareDumpDao mifareDumpDao() {
    if (_mifareDumpDao != null) {
      return _mifareDumpDao;
    } else {
      synchronized(this) {
        if(_mifareDumpDao == null) {
          _mifareDumpDao = new MifareDumpDao_Impl(this);
        }
        return _mifareDumpDao;
      }
    }
  }

  @Override
  public TaskWorkflowDao taskWorkflowDao() {
    if (_taskWorkflowDao != null) {
      return _taskWorkflowDao;
    } else {
      synchronized(this) {
        if(_taskWorkflowDao == null) {
          _taskWorkflowDao = new TaskWorkflowDao_Impl(this);
        }
        return _taskWorkflowDao;
      }
    }
  }

  @Override
  public EmulationCardSlotDao emulationCardSlotDao() {
    if (_emulationCardSlotDao != null) {
      return _emulationCardSlotDao;
    } else {
      synchronized(this) {
        if(_emulationCardSlotDao == null) {
          _emulationCardSlotDao = new EmulationCardSlotDao_Impl(this);
        }
        return _emulationCardSlotDao;
      }
    }
  }
}
