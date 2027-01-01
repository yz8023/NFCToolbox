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
public final class WriteHistoryDao_Impl implements WriteHistoryDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<WriteHistoryEntity> __insertionAdapterOfWriteHistoryEntity;

  private final SharedSQLiteStatement __preparedStmtOfClearAll;

  public WriteHistoryDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfWriteHistoryEntity = new EntityInsertionAdapter<WriteHistoryEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `write_history` (`id`,`timestampMs`,`targetUidHex`,`operationTypeZh`,`categoryCode`,`summaryZh`,`recordsJson`,`verifiedSuccess`) VALUES (nullif(?, 0),?,?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final WriteHistoryEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindLong(2, entity.getTimestampMs());
        statement.bindString(3, entity.getTargetUidHex());
        statement.bindString(4, entity.getOperationTypeZh());
        statement.bindString(5, entity.getCategoryCode());
        statement.bindString(6, entity.getSummaryZh());
        statement.bindString(7, entity.getRecordsJson());
        final int _tmp = entity.getVerifiedSuccess() ? 1 : 0;
        statement.bindLong(8, _tmp);
      }
    };
    this.__preparedStmtOfClearAll = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM write_history";
        return _query;
      }
    };
  }

  @Override
  public Object insert(final WriteHistoryEntity entity,
      final Continuation<? super Long> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Long>() {
      @Override
      @NonNull
      public Long call() throws Exception {
        __db.beginTransaction();
        try {
          final Long _result = __insertionAdapterOfWriteHistoryEntity.insertAndReturnId(entity);
          __db.setTransactionSuccessful();
          return _result;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAll(final List<WriteHistoryEntity> items,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfWriteHistoryEntity.insert(items);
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

  @Override
  public Flow<List<WriteHistoryEntity>> observeAll() {
    final String _sql = "SELECT * FROM write_history ORDER BY timestampMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"write_history"}, new Callable<List<WriteHistoryEntity>>() {
      @Override
      @NonNull
      public List<WriteHistoryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfTimestampMs = CursorUtil.getColumnIndexOrThrow(_cursor, "timestampMs");
          final int _cursorIndexOfTargetUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "targetUidHex");
          final int _cursorIndexOfOperationTypeZh = CursorUtil.getColumnIndexOrThrow(_cursor, "operationTypeZh");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfSummaryZh = CursorUtil.getColumnIndexOrThrow(_cursor, "summaryZh");
          final int _cursorIndexOfRecordsJson = CursorUtil.getColumnIndexOrThrow(_cursor, "recordsJson");
          final int _cursorIndexOfVerifiedSuccess = CursorUtil.getColumnIndexOrThrow(_cursor, "verifiedSuccess");
          final List<WriteHistoryEntity> _result = new ArrayList<WriteHistoryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final WriteHistoryEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final long _tmpTimestampMs;
            _tmpTimestampMs = _cursor.getLong(_cursorIndexOfTimestampMs);
            final String _tmpTargetUidHex;
            _tmpTargetUidHex = _cursor.getString(_cursorIndexOfTargetUidHex);
            final String _tmpOperationTypeZh;
            _tmpOperationTypeZh = _cursor.getString(_cursorIndexOfOperationTypeZh);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final String _tmpSummaryZh;
            _tmpSummaryZh = _cursor.getString(_cursorIndexOfSummaryZh);
            final String _tmpRecordsJson;
            _tmpRecordsJson = _cursor.getString(_cursorIndexOfRecordsJson);
            final boolean _tmpVerifiedSuccess;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfVerifiedSuccess);
            _tmpVerifiedSuccess = _tmp != 0;
            _item = new WriteHistoryEntity(_tmpId,_tmpTimestampMs,_tmpTargetUidHex,_tmpOperationTypeZh,_tmpCategoryCode,_tmpSummaryZh,_tmpRecordsJson,_tmpVerifiedSuccess);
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
  public Object listAll(final Continuation<? super List<WriteHistoryEntity>> $completion) {
    final String _sql = "SELECT * FROM write_history ORDER BY timestampMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<WriteHistoryEntity>>() {
      @Override
      @NonNull
      public List<WriteHistoryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfTimestampMs = CursorUtil.getColumnIndexOrThrow(_cursor, "timestampMs");
          final int _cursorIndexOfTargetUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "targetUidHex");
          final int _cursorIndexOfOperationTypeZh = CursorUtil.getColumnIndexOrThrow(_cursor, "operationTypeZh");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfSummaryZh = CursorUtil.getColumnIndexOrThrow(_cursor, "summaryZh");
          final int _cursorIndexOfRecordsJson = CursorUtil.getColumnIndexOrThrow(_cursor, "recordsJson");
          final int _cursorIndexOfVerifiedSuccess = CursorUtil.getColumnIndexOrThrow(_cursor, "verifiedSuccess");
          final List<WriteHistoryEntity> _result = new ArrayList<WriteHistoryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final WriteHistoryEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final long _tmpTimestampMs;
            _tmpTimestampMs = _cursor.getLong(_cursorIndexOfTimestampMs);
            final String _tmpTargetUidHex;
            _tmpTargetUidHex = _cursor.getString(_cursorIndexOfTargetUidHex);
            final String _tmpOperationTypeZh;
            _tmpOperationTypeZh = _cursor.getString(_cursorIndexOfOperationTypeZh);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final String _tmpSummaryZh;
            _tmpSummaryZh = _cursor.getString(_cursorIndexOfSummaryZh);
            final String _tmpRecordsJson;
            _tmpRecordsJson = _cursor.getString(_cursorIndexOfRecordsJson);
            final boolean _tmpVerifiedSuccess;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfVerifiedSuccess);
            _tmpVerifiedSuccess = _tmp != 0;
            _item = new WriteHistoryEntity(_tmpId,_tmpTimestampMs,_tmpTargetUidHex,_tmpOperationTypeZh,_tmpCategoryCode,_tmpSummaryZh,_tmpRecordsJson,_tmpVerifiedSuccess);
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

  @NonNull
  public static List<Class<?>> getRequiredConverters() {
    return Collections.emptyList();
  }
}
