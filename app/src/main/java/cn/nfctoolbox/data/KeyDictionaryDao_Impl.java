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
public final class KeyDictionaryDao_Impl implements KeyDictionaryDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<KeyDictionaryEntity> __insertionAdapterOfKeyDictionaryEntity;

  private final SharedSQLiteStatement __preparedStmtOfDeleteKey;

  private final SharedSQLiteStatement __preparedStmtOfClearAll;

  public KeyDictionaryDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfKeyDictionaryEntity = new EntityInsertionAdapter<KeyDictionaryEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR IGNORE INTO `key_dictionary` (`keyHex`,`groupName`,`addedAtMs`) VALUES (?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final KeyDictionaryEntity entity) {
        statement.bindString(1, entity.getKeyHex());
        statement.bindString(2, entity.getGroupName());
        statement.bindLong(3, entity.getAddedAtMs());
      }
    };
    this.__preparedStmtOfDeleteKey = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM key_dictionary WHERE keyHex = ?";
        return _query;
      }
    };
    this.__preparedStmtOfClearAll = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM key_dictionary";
        return _query;
      }
    };
  }

  @Override
  public Object insertAll(final List<KeyDictionaryEntity> keys,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfKeyDictionaryEntity.insert(keys);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object deleteKey(final String keyHex, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDeleteKey.acquire();
        int _argIndex = 1;
        _stmt.bindString(_argIndex, keyHex);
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
          __preparedStmtOfDeleteKey.release(_stmt);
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
  public Flow<List<KeyDictionaryEntity>> observeAll() {
    final String _sql = "SELECT * FROM key_dictionary ORDER BY addedAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"key_dictionary"}, new Callable<List<KeyDictionaryEntity>>() {
      @Override
      @NonNull
      public List<KeyDictionaryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfKeyHex = CursorUtil.getColumnIndexOrThrow(_cursor, "keyHex");
          final int _cursorIndexOfGroupName = CursorUtil.getColumnIndexOrThrow(_cursor, "groupName");
          final int _cursorIndexOfAddedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "addedAtMs");
          final List<KeyDictionaryEntity> _result = new ArrayList<KeyDictionaryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final KeyDictionaryEntity _item;
            final String _tmpKeyHex;
            _tmpKeyHex = _cursor.getString(_cursorIndexOfKeyHex);
            final String _tmpGroupName;
            _tmpGroupName = _cursor.getString(_cursorIndexOfGroupName);
            final long _tmpAddedAtMs;
            _tmpAddedAtMs = _cursor.getLong(_cursorIndexOfAddedAtMs);
            _item = new KeyDictionaryEntity(_tmpKeyHex,_tmpGroupName,_tmpAddedAtMs);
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
  public Object listAll(final Continuation<? super List<KeyDictionaryEntity>> $completion) {
    final String _sql = "SELECT * FROM key_dictionary ORDER BY addedAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<KeyDictionaryEntity>>() {
      @Override
      @NonNull
      public List<KeyDictionaryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfKeyHex = CursorUtil.getColumnIndexOrThrow(_cursor, "keyHex");
          final int _cursorIndexOfGroupName = CursorUtil.getColumnIndexOrThrow(_cursor, "groupName");
          final int _cursorIndexOfAddedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "addedAtMs");
          final List<KeyDictionaryEntity> _result = new ArrayList<KeyDictionaryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final KeyDictionaryEntity _item;
            final String _tmpKeyHex;
            _tmpKeyHex = _cursor.getString(_cursorIndexOfKeyHex);
            final String _tmpGroupName;
            _tmpGroupName = _cursor.getString(_cursorIndexOfGroupName);
            final long _tmpAddedAtMs;
            _tmpAddedAtMs = _cursor.getLong(_cursorIndexOfAddedAtMs);
            _item = new KeyDictionaryEntity(_tmpKeyHex,_tmpGroupName,_tmpAddedAtMs);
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
  public Object getAllKeysHex(final Continuation<? super List<String>> $completion) {
    final String _sql = "SELECT keyHex FROM key_dictionary";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<String>>() {
      @Override
      @NonNull
      public List<String> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final List<String> _result = new ArrayList<String>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final String _item;
            _item = _cursor.getString(0);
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
