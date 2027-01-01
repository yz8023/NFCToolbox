package cn.nfctoolbox.data;

import android.database.Cursor;
import android.os.CancellationSignal;
import androidx.annotation.NonNull;
import androidx.room.CoroutinesRoom;
import androidx.room.EntityInsertionAdapter;
import androidx.room.RoomDatabase;
import androidx.room.RoomSQLiteQuery;
import androidx.room.SharedSQLiteStatement;
import androidx.room.util.CursorUtil;
import androidx.room.util.DBUtil;
import androidx.room.util.StringUtil;
import androidx.sqlite.db.SupportSQLiteStatement;
import java.lang.Class;
import java.lang.Exception;
import java.lang.Long;
import java.lang.Object;
import java.lang.Override;
import java.lang.String;
import java.lang.StringBuilder;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlinx.coroutines.flow.Flow;

@SuppressWarnings({"unchecked", "deprecation"})
public final class ReadHistoryDao_Impl implements ReadHistoryDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<ReadHistoryEntity> __insertionAdapterOfReadHistoryEntity;

  private final SharedSQLiteStatement __preparedStmtOfUpdateRemark;

  private final SharedSQLiteStatement __preparedStmtOfUpdateCategory;

  private final SharedSQLiteStatement __preparedStmtOfUpdateFullRecord;

  private final SharedSQLiteStatement __preparedStmtOfUpdateMergedRecord;

  private final SharedSQLiteStatement __preparedStmtOfDeleteById;

  private final SharedSQLiteStatement __preparedStmtOfClearAll;

  public ReadHistoryDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfReadHistoryEntity = new EntityInsertionAdapter<ReadHistoryEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `read_history` (`id`,`timestampMs`,`uidHex`,`cardTypeZh`,`categoryCode`,`remark`,`fullReportJson`) VALUES (nullif(?, 0),?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final ReadHistoryEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindLong(2, entity.getTimestampMs());
        statement.bindString(3, entity.getUidHex());
        statement.bindString(4, entity.getCardTypeZh());
        statement.bindString(5, entity.getCategoryCode());
        statement.bindString(6, entity.getRemark());
        statement.bindString(7, entity.getFullReportJson());
      }
    };
    this.__preparedStmtOfUpdateRemark = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        return "UPDATE read_history SET remark = ? WHERE id = ?";
      }
    };
    this.__preparedStmtOfUpdateCategory = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        return "UPDATE read_history SET categoryCode = ? WHERE id = ?";
      }
    };
    this.__preparedStmtOfUpdateFullRecord = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        return "UPDATE read_history SET fullReportJson = ?, cardTypeZh = ?, uidHex = ?, remark = ? WHERE id = ?";
      }
    };
    this.__preparedStmtOfUpdateMergedRecord = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        return "UPDATE read_history SET timestampMs = ?, cardTypeZh = ?, categoryCode = ?, remark = ?, fullReportJson = ? WHERE id = ?";
      }
    };
    this.__preparedStmtOfDeleteById = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        return "DELETE FROM read_history WHERE id = ?";
      }
    };
    this.__preparedStmtOfClearAll = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        return "DELETE FROM read_history";
      }
    };
  }

  @Override
  public Object insert(final ReadHistoryEntity entity,
      final Continuation<? super Long> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Long>() {
      @Override
      @NonNull
      public Long call() throws Exception {
        __db.beginTransaction();
        try {
          final Long _result = __insertionAdapterOfReadHistoryEntity.insertAndReturnId(entity);
          __db.setTransactionSuccessful();
          return _result;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAll(final List<ReadHistoryEntity> items,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfReadHistoryEntity.insert(items);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object updateRemark(final long id, final String remark,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfUpdateRemark.acquire();
        _stmt.bindString(1, remark);
        _stmt.bindLong(2, id);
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
          __preparedStmtOfUpdateRemark.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object updateCategory(final long id, final String categoryCode,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfUpdateCategory.acquire();
        _stmt.bindString(1, categoryCode);
        _stmt.bindLong(2, id);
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
          __preparedStmtOfUpdateCategory.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object updateCategoryBatch(final List<Long> ids, final String categoryCode,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        if (ids == null || ids.isEmpty()) {
          return Unit.INSTANCE;
        }
        final StringBuilder _sql = StringUtil.newStringBuilder();
        _sql.append("UPDATE read_history SET categoryCode = ? WHERE id IN (");
        StringUtil.appendPlaceholders(_sql, ids.size());
        _sql.append(")");
        final SupportSQLiteStatement _stmt = __db.compileStatement(_sql.toString());
        _stmt.bindString(1, categoryCode);
        int _argIndex = 2;
        for (Long _item : ids) {
          _stmt.bindLong(_argIndex, _item);
          _argIndex++;
        }
        __db.beginTransaction();
        try {
          _stmt.executeUpdateDelete();
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object updateFullRecord(final long id, final String uidHex, final String cardTypeZh,
      final String remark, final String fullReportJson,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfUpdateFullRecord.acquire();
        _stmt.bindString(1, fullReportJson);
        _stmt.bindString(2, cardTypeZh);
        _stmt.bindString(3, uidHex);
        _stmt.bindString(4, remark);
        _stmt.bindLong(5, id);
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
          __preparedStmtOfUpdateFullRecord.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object updateMergedRecord(final long id, final long timestampMs, final String cardTypeZh,
      final String categoryCode, final String remark, final String fullReportJson,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfUpdateMergedRecord.acquire();
        _stmt.bindLong(1, timestampMs);
        _stmt.bindString(2, cardTypeZh);
        _stmt.bindString(3, categoryCode);
        _stmt.bindString(4, remark);
        _stmt.bindString(5, fullReportJson);
        _stmt.bindLong(6, id);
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
          __preparedStmtOfUpdateMergedRecord.release(_stmt);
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
        _stmt.bindLong(1, id);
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
  public Object deleteByIds(final List<Long> ids, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        if (ids == null || ids.isEmpty()) {
          return Unit.INSTANCE;
        }
        final StringBuilder _sql = StringUtil.newStringBuilder();
        _sql.append("DELETE FROM read_history WHERE id IN (");
        StringUtil.appendPlaceholders(_sql, ids.size());
        _sql.append(")");
        final SupportSQLiteStatement _stmt = __db.compileStatement(_sql.toString());
        int _argIndex = 1;
        for (Long _item : ids) {
          _stmt.bindLong(_argIndex, _item);
          _argIndex++;
        }
        __db.beginTransaction();
        try {
          _stmt.executeUpdateDelete();
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object clearAll(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearAll.acquire();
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
          __preparedStmtOfClearAll.release(_stmt);
        }
      }
    }, $completion);
  }

  private ReadHistoryEntity readRow(final Cursor _cursor) {
    final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
    final int _cursorIndexOfTimestampMs = CursorUtil.getColumnIndexOrThrow(_cursor, "timestampMs");
    final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
    final int _cursorIndexOfCardTypeZh = CursorUtil.getColumnIndexOrThrow(_cursor, "cardTypeZh");
    final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
    final int _cursorIndexOfRemark = CursorUtil.getColumnIndexOrThrow(_cursor, "remark");
    final int _cursorIndexOfFullReportJson = CursorUtil.getColumnIndexOrThrow(_cursor, "fullReportJson");
    return new ReadHistoryEntity(
        _cursor.getLong(_cursorIndexOfId),
        _cursor.getLong(_cursorIndexOfTimestampMs),
        _cursor.getString(_cursorIndexOfUidHex),
        _cursor.getString(_cursorIndexOfCardTypeZh),
        _cursor.getString(_cursorIndexOfCategoryCode),
        _cursor.getString(_cursorIndexOfRemark),
        _cursor.getString(_cursorIndexOfFullReportJson)
    );
  }

  @Override
  public Flow<List<ReadHistoryEntity>> observeAll() {
    final String _sql = "SELECT * FROM read_history ORDER BY timestampMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"read_history"}, new Callable<List<ReadHistoryEntity>>() {
      @Override
      @NonNull
      public List<ReadHistoryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final List<ReadHistoryEntity> _result = new ArrayList<ReadHistoryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            _result.add(readRow(_cursor));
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
  public Flow<List<ReadHistoryEntity>> observeByCategory(final String categoryCode) {
    final String _sql = "SELECT * FROM read_history WHERE categoryCode = ? ORDER BY timestampMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    _statement.bindString(1, categoryCode);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"read_history"}, new Callable<List<ReadHistoryEntity>>() {
      @Override
      @NonNull
      public List<ReadHistoryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final List<ReadHistoryEntity> _result = new ArrayList<ReadHistoryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            _result.add(readRow(_cursor));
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
  public Object listAll(final Continuation<? super List<ReadHistoryEntity>> $completion) {
    final String _sql = "SELECT * FROM read_history ORDER BY timestampMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<ReadHistoryEntity>>() {
      @Override
      @NonNull
      public List<ReadHistoryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final List<ReadHistoryEntity> _result = new ArrayList<ReadHistoryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            _result.add(readRow(_cursor));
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
  public Object findByUid(final String uidHex, final Continuation<? super List<ReadHistoryEntity>> $completion) {
    final String _sql = "SELECT * FROM read_history WHERE uidHex = ? ORDER BY timestampMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    _statement.bindString(1, uidHex);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<ReadHistoryEntity>>() {
      @Override
      @NonNull
      public List<ReadHistoryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final List<ReadHistoryEntity> _result = new ArrayList<ReadHistoryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            _result.add(readRow(_cursor));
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
  public Object listByIds(final List<Long> ids, final Continuation<? super List<ReadHistoryEntity>> $completion) {
    if (ids == null || ids.isEmpty()) {
      return Collections.emptyList();
    }
    final StringBuilder _sql = StringUtil.newStringBuilder();
    _sql.append("SELECT * FROM read_history WHERE id IN (");
    StringUtil.appendPlaceholders(_sql, ids.size());
    _sql.append(") ORDER BY timestampMs DESC");
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql.toString(), ids.size());
    int _argIndex = 1;
    for (Long _item : ids) {
      _statement.bindLong(_argIndex, _item);
      _argIndex++;
    }
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<ReadHistoryEntity>>() {
      @Override
      @NonNull
      public List<ReadHistoryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final List<ReadHistoryEntity> _result = new ArrayList<ReadHistoryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            _result.add(readRow(_cursor));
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
