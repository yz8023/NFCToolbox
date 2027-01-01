package cn.nfctoolbox.data;

import android.database.Cursor;
import android.os.CancellationSignal;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
public final class CardAliasDao_Impl implements CardAliasDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<CardAliasEntity> __insertionAdapterOfCardAliasEntity;

  private final SharedSQLiteStatement __preparedStmtOfDelete;

  public CardAliasDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfCardAliasEntity = new EntityInsertionAdapter<CardAliasEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `card_aliases` (`uidHex`,`aliasName`,`categoryTag`,`categoryCode`,`colorHex`,`updatedAtMs`) VALUES (?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final CardAliasEntity entity) {
        statement.bindString(1, entity.getUidHex());
        statement.bindString(2, entity.getAliasName());
        statement.bindString(3, entity.getCategoryTag());
        statement.bindString(4, entity.getCategoryCode());
        statement.bindString(5, entity.getColorHex());
        statement.bindLong(6, entity.getUpdatedAtMs());
      }
    };
    this.__preparedStmtOfDelete = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM card_aliases WHERE uidHex = ?";
        return _query;
      }
    };
  }

  @Override
  public Object upsert(final CardAliasEntity entity, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfCardAliasEntity.insert(entity);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAll(final List<CardAliasEntity> items,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfCardAliasEntity.insert(items);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object delete(final String uidHex, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDelete.acquire();
        int _argIndex = 1;
        _stmt.bindString(_argIndex, uidHex);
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
          __preparedStmtOfDelete.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Flow<List<CardAliasEntity>> observeAll() {
    final String _sql = "SELECT * FROM card_aliases ORDER BY updatedAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"card_aliases"}, new Callable<List<CardAliasEntity>>() {
      @Override
      @NonNull
      public List<CardAliasEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfAliasName = CursorUtil.getColumnIndexOrThrow(_cursor, "aliasName");
          final int _cursorIndexOfCategoryTag = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryTag");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfColorHex = CursorUtil.getColumnIndexOrThrow(_cursor, "colorHex");
          final int _cursorIndexOfUpdatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "updatedAtMs");
          final List<CardAliasEntity> _result = new ArrayList<CardAliasEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final CardAliasEntity _item;
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpAliasName;
            _tmpAliasName = _cursor.getString(_cursorIndexOfAliasName);
            final String _tmpCategoryTag;
            _tmpCategoryTag = _cursor.getString(_cursorIndexOfCategoryTag);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final String _tmpColorHex;
            _tmpColorHex = _cursor.getString(_cursorIndexOfColorHex);
            final long _tmpUpdatedAtMs;
            _tmpUpdatedAtMs = _cursor.getLong(_cursorIndexOfUpdatedAtMs);
            _item = new CardAliasEntity(_tmpUidHex,_tmpAliasName,_tmpCategoryTag,_tmpCategoryCode,_tmpColorHex,_tmpUpdatedAtMs);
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
  public Flow<List<CardAliasEntity>> observeByCategory(final String categoryCode) {
    final String _sql = "SELECT * FROM card_aliases WHERE categoryCode = ? ORDER BY updatedAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, categoryCode);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"card_aliases"}, new Callable<List<CardAliasEntity>>() {
      @Override
      @NonNull
      public List<CardAliasEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfAliasName = CursorUtil.getColumnIndexOrThrow(_cursor, "aliasName");
          final int _cursorIndexOfCategoryTag = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryTag");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfColorHex = CursorUtil.getColumnIndexOrThrow(_cursor, "colorHex");
          final int _cursorIndexOfUpdatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "updatedAtMs");
          final List<CardAliasEntity> _result = new ArrayList<CardAliasEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final CardAliasEntity _item;
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpAliasName;
            _tmpAliasName = _cursor.getString(_cursorIndexOfAliasName);
            final String _tmpCategoryTag;
            _tmpCategoryTag = _cursor.getString(_cursorIndexOfCategoryTag);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final String _tmpColorHex;
            _tmpColorHex = _cursor.getString(_cursorIndexOfColorHex);
            final long _tmpUpdatedAtMs;
            _tmpUpdatedAtMs = _cursor.getLong(_cursorIndexOfUpdatedAtMs);
            _item = new CardAliasEntity(_tmpUidHex,_tmpAliasName,_tmpCategoryTag,_tmpCategoryCode,_tmpColorHex,_tmpUpdatedAtMs);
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
  public Object listAll(final Continuation<? super List<CardAliasEntity>> $completion) {
    final String _sql = "SELECT * FROM card_aliases ORDER BY updatedAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<CardAliasEntity>>() {
      @Override
      @NonNull
      public List<CardAliasEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfAliasName = CursorUtil.getColumnIndexOrThrow(_cursor, "aliasName");
          final int _cursorIndexOfCategoryTag = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryTag");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfColorHex = CursorUtil.getColumnIndexOrThrow(_cursor, "colorHex");
          final int _cursorIndexOfUpdatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "updatedAtMs");
          final List<CardAliasEntity> _result = new ArrayList<CardAliasEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final CardAliasEntity _item;
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpAliasName;
            _tmpAliasName = _cursor.getString(_cursorIndexOfAliasName);
            final String _tmpCategoryTag;
            _tmpCategoryTag = _cursor.getString(_cursorIndexOfCategoryTag);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final String _tmpColorHex;
            _tmpColorHex = _cursor.getString(_cursorIndexOfColorHex);
            final long _tmpUpdatedAtMs;
            _tmpUpdatedAtMs = _cursor.getLong(_cursorIndexOfUpdatedAtMs);
            _item = new CardAliasEntity(_tmpUidHex,_tmpAliasName,_tmpCategoryTag,_tmpCategoryCode,_tmpColorHex,_tmpUpdatedAtMs);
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
  public Object findByUid(final String uidHex,
      final Continuation<? super CardAliasEntity> $completion) {
    final String _sql = "SELECT * FROM card_aliases WHERE uidHex = ? LIMIT 1";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, uidHex);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<CardAliasEntity>() {
      @Override
      @Nullable
      public CardAliasEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfUidHex = CursorUtil.getColumnIndexOrThrow(_cursor, "uidHex");
          final int _cursorIndexOfAliasName = CursorUtil.getColumnIndexOrThrow(_cursor, "aliasName");
          final int _cursorIndexOfCategoryTag = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryTag");
          final int _cursorIndexOfCategoryCode = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryCode");
          final int _cursorIndexOfColorHex = CursorUtil.getColumnIndexOrThrow(_cursor, "colorHex");
          final int _cursorIndexOfUpdatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "updatedAtMs");
          final CardAliasEntity _result;
          if (_cursor.moveToFirst()) {
            final String _tmpUidHex;
            _tmpUidHex = _cursor.getString(_cursorIndexOfUidHex);
            final String _tmpAliasName;
            _tmpAliasName = _cursor.getString(_cursorIndexOfAliasName);
            final String _tmpCategoryTag;
            _tmpCategoryTag = _cursor.getString(_cursorIndexOfCategoryTag);
            final String _tmpCategoryCode;
            _tmpCategoryCode = _cursor.getString(_cursorIndexOfCategoryCode);
            final String _tmpColorHex;
            _tmpColorHex = _cursor.getString(_cursorIndexOfColorHex);
            final long _tmpUpdatedAtMs;
            _tmpUpdatedAtMs = _cursor.getLong(_cursorIndexOfUpdatedAtMs);
            _result = new CardAliasEntity(_tmpUidHex,_tmpAliasName,_tmpCategoryTag,_tmpCategoryCode,_tmpColorHex,_tmpUpdatedAtMs);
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
