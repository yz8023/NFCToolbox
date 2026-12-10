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
import java.lang.Integer;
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
public final class WriteTemplateDao_Impl implements WriteTemplateDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<WriteTemplateEntity> __insertionAdapterOfWriteTemplateEntity;

  private final SharedSQLiteStatement __preparedStmtOfDeleteById;

  public WriteTemplateDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfWriteTemplateEntity = new EntityInsertionAdapter<WriteTemplateEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `write_templates` (`id`,`name`,`categoryZh`,`recordsJson`,`pinned`) VALUES (nullif(?, 0),?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final WriteTemplateEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getName());
        statement.bindString(3, entity.getCategoryZh());
        statement.bindString(4, entity.getRecordsJson());
        final int _tmp = entity.getPinned() ? 1 : 0;
        statement.bindLong(5, _tmp);
      }
    };
    this.__preparedStmtOfDeleteById = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM write_templates WHERE id = ?";
        return _query;
      }
    };
  }

  @Override
  public Object upsert(final WriteTemplateEntity entity,
      final Continuation<? super Long> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Long>() {
      @Override
      @NonNull
      public Long call() throws Exception {
        __db.beginTransaction();
        try {
          final Long _result = __insertionAdapterOfWriteTemplateEntity.insertAndReturnId(entity);
          __db.setTransactionSuccessful();
          return _result;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAll(final List<WriteTemplateEntity> items,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfWriteTemplateEntity.insert(items);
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
  public Flow<List<WriteTemplateEntity>> observeAll() {
    final String _sql = "SELECT * FROM write_templates ORDER BY pinned DESC, id DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"write_templates"}, new Callable<List<WriteTemplateEntity>>() {
      @Override
      @NonNull
      public List<WriteTemplateEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfCategoryZh = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryZh");
          final int _cursorIndexOfRecordsJson = CursorUtil.getColumnIndexOrThrow(_cursor, "recordsJson");
          final int _cursorIndexOfPinned = CursorUtil.getColumnIndexOrThrow(_cursor, "pinned");
          final List<WriteTemplateEntity> _result = new ArrayList<WriteTemplateEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final WriteTemplateEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpName;
            _tmpName = _cursor.getString(_cursorIndexOfName);
            final String _tmpCategoryZh;
            _tmpCategoryZh = _cursor.getString(_cursorIndexOfCategoryZh);
            final String _tmpRecordsJson;
            _tmpRecordsJson = _cursor.getString(_cursorIndexOfRecordsJson);
            final boolean _tmpPinned;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfPinned);
            _tmpPinned = _tmp != 0;
            _item = new WriteTemplateEntity(_tmpId,_tmpName,_tmpCategoryZh,_tmpRecordsJson,_tmpPinned);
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
  public Flow<List<WriteTemplateEntity>> observeByCategory(final String categoryZh) {
    final String _sql = "SELECT * FROM write_templates WHERE categoryZh = ? ORDER BY pinned DESC, id DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, categoryZh);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"write_templates"}, new Callable<List<WriteTemplateEntity>>() {
      @Override
      @NonNull
      public List<WriteTemplateEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfCategoryZh = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryZh");
          final int _cursorIndexOfRecordsJson = CursorUtil.getColumnIndexOrThrow(_cursor, "recordsJson");
          final int _cursorIndexOfPinned = CursorUtil.getColumnIndexOrThrow(_cursor, "pinned");
          final List<WriteTemplateEntity> _result = new ArrayList<WriteTemplateEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final WriteTemplateEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpName;
            _tmpName = _cursor.getString(_cursorIndexOfName);
            final String _tmpCategoryZh;
            _tmpCategoryZh = _cursor.getString(_cursorIndexOfCategoryZh);
            final String _tmpRecordsJson;
            _tmpRecordsJson = _cursor.getString(_cursorIndexOfRecordsJson);
            final boolean _tmpPinned;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfPinned);
            _tmpPinned = _tmp != 0;
            _item = new WriteTemplateEntity(_tmpId,_tmpName,_tmpCategoryZh,_tmpRecordsJson,_tmpPinned);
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
  public Object listAll(final Continuation<? super List<WriteTemplateEntity>> $completion) {
    final String _sql = "SELECT * FROM write_templates ORDER BY pinned DESC, id DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<WriteTemplateEntity>>() {
      @Override
      @NonNull
      public List<WriteTemplateEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfCategoryZh = CursorUtil.getColumnIndexOrThrow(_cursor, "categoryZh");
          final int _cursorIndexOfRecordsJson = CursorUtil.getColumnIndexOrThrow(_cursor, "recordsJson");
          final int _cursorIndexOfPinned = CursorUtil.getColumnIndexOrThrow(_cursor, "pinned");
          final List<WriteTemplateEntity> _result = new ArrayList<WriteTemplateEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final WriteTemplateEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpName;
            _tmpName = _cursor.getString(_cursorIndexOfName);
            final String _tmpCategoryZh;
            _tmpCategoryZh = _cursor.getString(_cursorIndexOfCategoryZh);
            final String _tmpRecordsJson;
            _tmpRecordsJson = _cursor.getString(_cursorIndexOfRecordsJson);
            final boolean _tmpPinned;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfPinned);
            _tmpPinned = _tmp != 0;
            _item = new WriteTemplateEntity(_tmpId,_tmpName,_tmpCategoryZh,_tmpRecordsJson,_tmpPinned);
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
  public Object count(final Continuation<? super Integer> $completion) {
    final String _sql = "SELECT COUNT(*) FROM write_templates";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<Integer>() {
      @Override
      @NonNull
      public Integer call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final Integer _result;
          if (_cursor.moveToFirst()) {
            final int _tmp;
            _tmp = _cursor.getInt(0);
            _result = _tmp;
          } else {
            _result = 0;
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
