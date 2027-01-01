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
public final class MifareDumpDao_Impl implements MifareDumpDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<MifareDumpEntity> __insertionAdapterOfMifareDumpEntity;

  private final SharedSQLiteStatement __preparedStmtOfDeleteById;

  public MifareDumpDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfMifareDumpEntity = new EntityInsertionAdapter<MifareDumpEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `mifare_dumps` (`id`,`title`,`uidHex`,`categoryCode`,`cardSizeBytes`,`mctContent`,`createdAtMs`) VALUES (nullif(?, 0),?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final MifareDumpEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getTitle());
        statement.bindString(3, entity.getUidHex());
        statement.bindString(4, entity.getCategoryCode());
        statement.bindLong(5, entity.getCardSizeBytes());
        statement.bindString(6, entity.getMctContent());
        statement.bindLong(7, entity.getCreatedAtMs());
      }
    };
    this.__preparedStmtOfDeleteById = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM mifare_dumps WHERE id = ?";
        return _query;
      }
    };
  }

  @Override
  public Object upsert(final MifareDumpEntity entity,
      final Continuation<? super Long> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Long>() {
      @Override
      @NonNull
      public Long call() throws Exception {
        __db.beginTransaction();
        try {
          final Long _result = __insertionAdapterOfMifareDumpEntity.insertAndReturnId(entity);
          __db.setTransactionSuccessful();
          return _result;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAll(final List<MifareDumpEntity> items,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfMifareDumpEntity.insert(items);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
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
  public Flow<List<MifareDumpEntity>> observeAll() {
    final String _sql = "SELECT * FROM mifare_dumps ORDER BY createdAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"mifare_dumps"}, new Callable<List<MifareDumpEntity>>() {
      @Override
      @NonNull
      public List<MifareDumpEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfTitle = CursorUtil.getColumnIndexOrThrow(_cursor, "title");
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfCardSizeBytes = CursorUtil.getColumnIndexOrThrow(_cursor, "cardSizeBytes");
          final int _cursorIndexOfMctContent = CursorUtil.getColumnIndexOrThrow(_cursor, "mctContent");
          final int _cursorIndexOfCreatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "createdAtMs");
          final List<MifareDumpEntity> _result = new ArrayList<MifareDumpEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final MifareDumpEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpTitle;
            _tmpTitle = _cursor.getString(_cursorIndexOfTitle);
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final int _tmpCardSizeBytes;
            _tmpCardSizeBytes = _cursor.getInt(_cursorIndexOfCardSizeBytes);
            final String _tmpMctContent;
            _tmpMctContent = _cursor.getString(_cursorIndexOfMctContent);
            final long _tmpCreatedAtMs;
            _tmpCreatedAtMs = _cursor.getLong(_cursorIndexOfCreatedAtMs);
            _item = new MifareDumpEntity(_tmpId,_tmpTitle,_tmpUidHex,_tmpCategoryCode,_tmpCardSizeBytes,_tmpMctContent,_tmpCreatedAtMs);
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
  public Flow<List<MifareDumpEntity>> observeByCategory(final String categoryCode) {
    final String _sql = "SELECT * FROM mifare_dumps WHERE categoryCode = ? ORDER BY createdAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, categoryCode);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"mifare_dumps"}, new Callable<List<MifareDumpEntity>>() {
      @Override
      @NonNull
      public List<MifareDumpEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfTitle = CursorUtil.getColumnIndexOrThrow(_cursor, "title");
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfCardSizeBytes = CursorUtil.getColumnIndexOrThrow(_cursor, "cardSizeBytes");
          final int _cursorIndexOfMctContent = CursorUtil.getColumnIndexOrThrow(_cursor, "mctContent");
          final int _cursorIndexOfCreatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "createdAtMs");
          final List<MifareDumpEntity> _result = new ArrayList<MifareDumpEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final MifareDumpEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpTitle;
            _tmpTitle = _cursor.getString(_cursorIndexOfTitle);
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final int _tmpCardSizeBytes;
            _tmpCardSizeBytes = _cursor.getInt(_cursorIndexOfCardSizeBytes);
            final String _tmpMctContent;
            _tmpMctContent = _cursor.getString(_cursorIndexOfMctContent);
            final long _tmpCreatedAtMs;
            _tmpCreatedAtMs = _cursor.getLong(_cursorIndexOfCreatedAtMs);
            _item = new MifareDumpEntity(_tmpId,_tmpTitle,_tmpUidHex,_tmpCategoryCode,_tmpCardSizeBytes,_tmpMctContent,_tmpCreatedAtMs);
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
  public Object listAll(final Continuation<? super List<MifareDumpEntity>> $completion) {
    final String _sql = "SELECT * FROM mifare_dumps ORDER BY createdAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<MifareDumpEntity>>() {
      @Override
      @NonNull
      public List<MifareDumpEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfTitle = CursorUtil.getColumnIndexOrThrow(_cursor, "title");
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfCardSizeBytes = CursorUtil.getColumnIndexOrThrow(_cursor, "cardSizeBytes");
          final int _cursorIndexOfMctContent = CursorUtil.getColumnIndexOrThrow(_cursor, "mctContent");
          final int _cursorIndexOfCreatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "createdAtMs");
          final List<MifareDumpEntity> _result = new ArrayList<MifareDumpEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final MifareDumpEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpTitle;
            _tmpTitle = _cursor.getString(_cursorIndexOfTitle);
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final int _tmpCardSizeBytes;
            _tmpCardSizeBytes = _cursor.getInt(_cursorIndexOfCardSizeBytes);
            final String _tmpMctContent;
            _tmpMctContent = _cursor.getString(_cursorIndexOfMctContent);
            final long _tmpCreatedAtMs;
            _tmpCreatedAtMs = _cursor.getLong(_cursorIndexOfCreatedAtMs);
            _item = new MifareDumpEntity(_tmpId,_tmpTitle,_tmpUidHex,_tmpCategoryCode,_tmpCardSizeBytes,_tmpMctContent,_tmpCreatedAtMs);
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
