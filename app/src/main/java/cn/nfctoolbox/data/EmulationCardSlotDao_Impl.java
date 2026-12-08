package cn.nfctoolbox.data;

import android.database.Cursor;
import android.os.CancellationSignal;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.CoroutinesRoom;
import androidx.room.EntityInsertionAdapter;
import androidx.room.RoomDatabase;
import androidx.room.RoomDatabaseKt;
import androidx.room.RoomSQLiteQuery;
import androidx.room.SharedSQLiteStatement;
import androidx.room.util.CursorUtil;
import androidx.room.util.DBUtil;
import androidx.sqlite.db.SupportSQLiteStatement;
import java.lang.Class;
import java.lang.Exception;
import java.lang.Long;
import java.lang.Object;
import java.lang.Override;
import java.lang.String;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlinx.coroutines.flow.Flow;


@SuppressWarnings({"unchecked", "deprecation"})
public final class EmulationCardSlotDao_Impl implements EmulationCardSlotDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<EmulationCardSlotEntity> __insertionAdapterOfEmulationCardSlotEntity;

  private final SharedSQLiteStatement __preparedStmtOfDeactivateAll;

  private final SharedSQLiteStatement __preparedStmtOfActivateById;

  private final SharedSQLiteStatement __preparedStmtOfDeleteById;

  public EmulationCardSlotDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfEmulationCardSlotEntity = new EntityInsertionAdapter<EmulationCardSlotEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `emulation_card_slots` (`id`,`slotName`,`uidHex`,`categoryCode`,`sakByte`,`hceNdefHex`,`isActive`,`createdAtMs`) VALUES (nullif(?, 0),?,?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final EmulationCardSlotEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getSlotName());
        statement.bindString(3, entity.getUidHex());
        statement.bindString(4, entity.getCategoryCode());
        statement.bindLong(5, entity.getSakByte());
        statement.bindString(6, entity.getHceNdefHex());
        final int _tmp = entity.isActive() ? 1 : 0;
        statement.bindLong(7, _tmp);
        statement.bindLong(8, entity.getCreatedAtMs());
      }
    };
    this.__preparedStmtOfDeactivateAll = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "UPDATE emulation_card_slots SET isActive = 0";
        return _query;
      }
    };
    this.__preparedStmtOfActivateById = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "UPDATE emulation_card_slots SET isActive = 1 WHERE id = ?";
        return _query;
      }
    };
    this.__preparedStmtOfDeleteById = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM emulation_card_slots WHERE id = ?";
        return _query;
      }
    };
  }

  @Override
  public Object upsert(final EmulationCardSlotEntity entity,
      final Continuation<? super Long> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Long>() {
      @Override
      @NonNull
      public Long call() throws Exception {
        __db.beginTransaction();
        try {
          final Long _result = __insertionAdapterOfEmulationCardSlotEntity.insertAndReturnId(entity);
          __db.setTransactionSuccessful();
          return _result;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAll(final List<EmulationCardSlotEntity> items,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfEmulationCardSlotEntity.insert(items);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object markOnlyActive(final long id, final Continuation<? super Unit> $completion) {
    return RoomDatabaseKt.withTransaction(__db, (__cont) -> EmulationCardSlotDao.DefaultImpls.markOnlyActive(EmulationCardSlotDao_Impl.this, id, __cont), $completion);
  }

  @Override
  public Object deactivateAll(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDeactivateAll.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfDeactivateAll.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object activateById(final long id, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfActivateById.acquire();
        int _argIndex = 1;
        _stmt.bindLong(_argIndex, id);
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfActivateById.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object deleteById(final long id, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDeleteById.acquire();
        int _argIndex = 1;
        _stmt.bindLong(_argIndex, id);
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfDeleteById.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Flow<List<EmulationCardSlotEntity>> observeAll() {
    final String _sql = "SELECT * FROM emulation_card_slots ORDER BY id ASC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"emulation_card_slots"}, new Callable<List<EmulationCardSlotEntity>>() {
      @Override
      @NonNull
      public List<EmulationCardSlotEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfSlotName = CursorUtil.getColumnIndexOrThrow(_cursor, "slotName");
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfSakByte = CursorUtil.getColumnIndexOrThrow(_cursor, "sakByte");
          final int _cursorIndexOfHceNdefHex = CursorUtil.getColumnIndexOrThrow(_cursor, "hceNdefHex");
          final int _cursorIndexOfIsActive = CursorUtil.getColumnIndexOrThrow(_cursor, "isActive");
          final int _cursorIndexOfCreatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "createdAtMs");
          final List<EmulationCardSlotEntity> _result = new ArrayList<EmulationCardSlotEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final EmulationCardSlotEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpSlotName;
            _tmpSlotName = _cursor.getString(_cursorIndexOfSlotName);
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final int _tmpSakByte;
            _tmpSakByte = _cursor.getInt(_cursorIndexOfSakByte);
            final String _tmpHceNdefHex;
            _tmpHceNdefHex = _cursor.getString(_cursorIndexOfHceNdefHex);
            final boolean _tmpIsActive;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfIsActive);
            _tmpIsActive = _tmp != 0;
            final long _tmpCreatedAtMs;
            _tmpCreatedAtMs = _cursor.getLong(_cursorIndexOfCreatedAtMs);
            _item = new EmulationCardSlotEntity(_tmpId,_tmpSlotName,_tmpUidHex,_tmpCategoryCode,_tmpSakByte,_tmpHceNdefHex,_tmpIsActive,_tmpCreatedAtMs);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
        }
      }

      @Override
      protected void finalize() {
        _statement.release();
      }
    });
  }

  @Override
  public Flow<List<EmulationCardSlotEntity>> observeByCategory(final String categoryCode) {
    final String _sql = "SELECT * FROM emulation_card_slots WHERE categoryCode = ? ORDER BY id ASC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, categoryCode);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"emulation_card_slots"}, new Callable<List<EmulationCardSlotEntity>>() {
      @Override
      @NonNull
      public List<EmulationCardSlotEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfSlotName = CursorUtil.getColumnIndexOrThrow(_cursor, "slotName");
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfSakByte = CursorUtil.getColumnIndexOrThrow(_cursor, "sakByte");
          final int _cursorIndexOfHceNdefHex = CursorUtil.getColumnIndexOrThrow(_cursor, "hceNdefHex");
          final int _cursorIndexOfIsActive = CursorUtil.getColumnIndexOrThrow(_cursor, "isActive");
          final int _cursorIndexOfCreatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "createdAtMs");
          final List<EmulationCardSlotEntity> _result = new ArrayList<EmulationCardSlotEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final EmulationCardSlotEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpSlotName;
            _tmpSlotName = _cursor.getString(_cursorIndexOfSlotName);
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final int _tmpSakByte;
            _tmpSakByte = _cursor.getInt(_cursorIndexOfSakByte);
            final String _tmpHceNdefHex;
            _tmpHceNdefHex = _cursor.getString(_cursorIndexOfHceNdefHex);
            final boolean _tmpIsActive;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfIsActive);
            _tmpIsActive = _tmp != 0;
            final long _tmpCreatedAtMs;
            _tmpCreatedAtMs = _cursor.getLong(_cursorIndexOfCreatedAtMs);
            _item = new EmulationCardSlotEntity(_tmpId,_tmpSlotName,_tmpUidHex,_tmpCategoryCode,_tmpSakByte,_tmpHceNdefHex,_tmpIsActive,_tmpCreatedAtMs);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
        }
      }

      @Override
      protected void finalize() {
        _statement.release();
      }
    });
  }

  @Override
  public Object listAll(final Continuation<? super List<EmulationCardSlotEntity>> $completion) {
    final String _sql = "SELECT * FROM emulation_card_slots ORDER BY id ASC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<EmulationCardSlotEntity>>() {
      @Override
      @NonNull
      public List<EmulationCardSlotEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfSlotName = CursorUtil.getColumnIndexOrThrow(_cursor, "slotName");
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfSakByte = CursorUtil.getColumnIndexOrThrow(_cursor, "sakByte");
          final int _cursorIndexOfHceNdefHex = CursorUtil.getColumnIndexOrThrow(_cursor, "hceNdefHex");
          final int _cursorIndexOfIsActive = CursorUtil.getColumnIndexOrThrow(_cursor, "isActive");
          final int _cursorIndexOfCreatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "createdAtMs");
          final List<EmulationCardSlotEntity> _result = new ArrayList<EmulationCardSlotEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final EmulationCardSlotEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpSlotName;
            _tmpSlotName = _cursor.getString(_cursorIndexOfSlotName);
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final int _tmpSakByte;
            _tmpSakByte = _cursor.getInt(_cursorIndexOfSakByte);
            final String _tmpHceNdefHex;
            _tmpHceNdefHex = _cursor.getString(_cursorIndexOfHceNdefHex);
            final boolean _tmpIsActive;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfIsActive);
            _tmpIsActive = _tmp != 0;
            final long _tmpCreatedAtMs;
            _tmpCreatedAtMs = _cursor.getLong(_cursorIndexOfCreatedAtMs);
            _item = new EmulationCardSlotEntity(_tmpId,_tmpSlotName,_tmpUidHex,_tmpCategoryCode,_tmpSakByte,_tmpHceNdefHex,_tmpIsActive,_tmpCreatedAtMs);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getActiveSlot(final Continuation<? super EmulationCardSlotEntity> $completion) {
    final String _sql = "SELECT * FROM emulation_card_slots WHERE isActive = 1 LIMIT 1";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<EmulationCardSlotEntity>() {
      @Override
      @Nullable
      public EmulationCardSlotEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfSlotName = CursorUtil.getColumnIndexOrThrow(_cursor, "slotName");
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfSakByte = CursorUtil.getColumnIndexOrThrow(_cursor, "sakByte");
          final int _cursorIndexOfHceNdefHex = CursorUtil.getColumnIndexOrThrow(_cursor, "hceNdefHex");
          final int _cursorIndexOfIsActive = CursorUtil.getColumnIndexOrThrow(_cursor, "isActive");
          final int _cursorIndexOfCreatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "createdAtMs");
          final EmulationCardSlotEntity _result;
          if (_cursor.moveToFirst()) {
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpSlotName;
            _tmpSlotName = _cursor.getString(_cursorIndexOfSlotName);
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final int _tmpSakByte;
            _tmpSakByte = _cursor.getInt(_cursorIndexOfSakByte);
            final String _tmpHceNdefHex;
            _tmpHceNdefHex = _cursor.getString(_cursorIndexOfHceNdefHex);
            final boolean _tmpIsActive;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfIsActive);
            _tmpIsActive = _tmp != 0;
            final long _tmpCreatedAtMs;
            _tmpCreatedAtMs = _cursor.getLong(_cursorIndexOfCreatedAtMs);
            _result = new EmulationCardSlotEntity(_tmpId,_tmpSlotName,_tmpUidHex,_tmpCategoryCode,_tmpSakByte,_tmpHceNdefHex,_tmpIsActive,_tmpCreatedAtMs);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @NonNull
  public static List<Class<?>> getRequiredConverters() {
    return Collections.emptyList();
  }
}
