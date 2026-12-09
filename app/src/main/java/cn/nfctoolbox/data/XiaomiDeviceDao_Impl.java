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
public final class XiaomiDeviceDao_Impl implements XiaomiDeviceDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<XiaomiDeviceEntity> __insertionAdapterOfXiaomiDeviceEntity;

  private final SharedSQLiteStatement __preparedStmtOfDeleteById;

  public XiaomiDeviceDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfXiaomiDeviceEntity = new EntityInsertionAdapter<XiaomiDeviceEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `xiaomi_devices` (`id`,`deviceName`,`deviceTypeName`,`bluetoothMac`,`wifiMac`,`formatModeName`,`actionCode`,`updatedAtMs`) VALUES (nullif(?, 0),?,?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final XiaomiDeviceEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getDeviceName());
        statement.bindString(3, entity.getDeviceTypeName());
        statement.bindString(4, entity.getBluetoothMac());
        statement.bindString(5, entity.getWifiMac());
        statement.bindString(6, entity.getFormatModeName());
        statement.bindLong(7, entity.getActionCode());
        statement.bindLong(8, entity.getUpdatedAtMs());
      }
    };
    this.__preparedStmtOfDeleteById = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM xiaomi_devices WHERE id = ?";
        return _query;
      }
    };
  }

  @Override
  public Object upsert(final XiaomiDeviceEntity entity,
      final Continuation<? super Long> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Long>() {
      @Override
      @NonNull
      public Long call() throws Exception {
        __db.beginTransaction();
        try {
          final Long _result = __insertionAdapterOfXiaomiDeviceEntity.insertAndReturnId(entity);
          __db.setTransactionSuccessful();
          return _result;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAll(final List<XiaomiDeviceEntity> items,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfXiaomiDeviceEntity.insert(items);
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
  public Flow<List<XiaomiDeviceEntity>> observeAll() {
    final String _sql = "SELECT * FROM xiaomi_devices ORDER BY updatedAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"xiaomi_devices"}, new Callable<List<XiaomiDeviceEntity>>() {
      @Override
      @NonNull
      public List<XiaomiDeviceEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfDeviceName = CursorUtil.getColumnIndexOrThrow(_cursor, "deviceName");
          final int _cursorIndexOfDeviceTypeName = CursorUtil.getColumnIndexOrThrow(_cursor, "deviceTypeName");
          final int _cursorIndexOfBluetoothMac = CursorUtil.getColumnIndexOrThrow(_cursor, "bluetoothMac");
          final int _cursorIndexOfWifiMac = CursorUtil.getColumnIndexOrThrow(_cursor, "wifiMac");
          final int _cursorIndexOfFormatModeName = CursorUtil.getColumnIndexOrThrow(_cursor, "formatModeName");
          final int _cursorIndexOfActionCode = CursorUtil.getColumnIndexOrThrow(_cursor, "actionCode");
          final int _cursorIndexOfUpdatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "updatedAtMs");
          final List<XiaomiDeviceEntity> _result = new ArrayList<XiaomiDeviceEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final XiaomiDeviceEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpDeviceName;
            _tmpDeviceName = _cursor.getString(_cursorIndexOfDeviceName);
            final String _tmpDeviceTypeName;
            _tmpDeviceTypeName = _cursor.getString(_cursorIndexOfDeviceTypeName);
            final String _tmpBluetoothMac;
            _tmpBluetoothMac = _cursor.getString(_cursorIndexOfBluetoothMac);
            final String _tmpWifiMac;
            _tmpWifiMac = _cursor.getString(_cursorIndexOfWifiMac);
            final String _tmpFormatModeName;
            _tmpFormatModeName = _cursor.getString(_cursorIndexOfFormatModeName);
            final int _tmpActionCode;
            _tmpActionCode = _cursor.getInt(_cursorIndexOfActionCode);
            final long _tmpUpdatedAtMs;
            _tmpUpdatedAtMs = _cursor.getLong(_cursorIndexOfUpdatedAtMs);
            _item = new XiaomiDeviceEntity(_tmpId,_tmpDeviceName,_tmpDeviceTypeName,_tmpBluetoothMac,_tmpWifiMac,_tmpFormatModeName,_tmpActionCode,_tmpUpdatedAtMs);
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
  public Object listAll(final Continuation<? super List<XiaomiDeviceEntity>> $completion) {
    final String _sql = "SELECT * FROM xiaomi_devices ORDER BY updatedAtMs DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<XiaomiDeviceEntity>>() {
      @Override
      @NonNull
      public List<XiaomiDeviceEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfDeviceName = CursorUtil.getColumnIndexOrThrow(_cursor, "deviceName");
          final int _cursorIndexOfDeviceTypeName = CursorUtil.getColumnIndexOrThrow(_cursor, "deviceTypeName");
          final int _cursorIndexOfBluetoothMac = CursorUtil.getColumnIndexOrThrow(_cursor, "bluetoothMac");
          final int _cursorIndexOfWifiMac = CursorUtil.getColumnIndexOrThrow(_cursor, "wifiMac");
          final int _cursorIndexOfFormatModeName = CursorUtil.getColumnIndexOrThrow(_cursor, "formatModeName");
          final int _cursorIndexOfActionCode = CursorUtil.getColumnIndexOrThrow(_cursor, "actionCode");
          final int _cursorIndexOfUpdatedAtMs = CursorUtil.getColumnIndexOrThrow(_cursor, "updatedAtMs");
          final List<XiaomiDeviceEntity> _result = new ArrayList<XiaomiDeviceEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final XiaomiDeviceEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpDeviceName;
            _tmpDeviceName = _cursor.getString(_cursorIndexOfDeviceName);
            final String _tmpDeviceTypeName;
            _tmpDeviceTypeName = _cursor.getString(_cursorIndexOfDeviceTypeName);
            final String _tmpBluetoothMac;
            _tmpBluetoothMac = _cursor.getString(_cursorIndexOfBluetoothMac);
            final String _tmpWifiMac;
            _tmpWifiMac = _cursor.getString(_cursorIndexOfWifiMac);
            final String _tmpFormatModeName;
            _tmpFormatModeName = _cursor.getString(_cursorIndexOfFormatModeName);
            final int _tmpActionCode;
            _tmpActionCode = _cursor.getInt(_cursorIndexOfActionCode);
            final long _tmpUpdatedAtMs;
            _tmpUpdatedAtMs = _cursor.getLong(_cursorIndexOfUpdatedAtMs);
            _item = new XiaomiDeviceEntity(_tmpId,_tmpDeviceName,_tmpDeviceTypeName,_tmpBluetoothMac,_tmpWifiMac,_tmpFormatModeName,_tmpActionCode,_tmpUpdatedAtMs);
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
