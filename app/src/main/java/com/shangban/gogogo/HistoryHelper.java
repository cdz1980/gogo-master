package com.shangban.gogogo;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import com.shangban.gogogo.database.DataBaseHistoryLocation;
import com.shangban.gogogo.utils.GoUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 历史记录数据库工具
 * 提供位置历史记录的查询功能
 */
public class HistoryHelper {

    /** 从数据库查询所有位置历史记录 */
    public static List<Map<String, Object>> fetchAllRecords(Context context) {
        List<Map<String, Object>> records = new ArrayList<>();
        SQLiteDatabase db = null;

        try {
            DataBaseHistoryLocation helper = new DataBaseHistoryLocation(context.getApplicationContext());
            db = helper.getWritableDatabase();

            try (Cursor cursor = db.query(DataBaseHistoryLocation.TABLE_NAME, null,
                    DataBaseHistoryLocation.DB_COLUMN_ID + " > ?", new String[]{"0"},
                    null, null, DataBaseHistoryLocation.DB_COLUMN_TIMESTAMP + " DESC", null)) {

                while (cursor.moveToNext()) {
                    Map<String, Object> item = new HashMap<>();
                    int ID = cursor.getInt(0);
                    String Location = cursor.getString(1);
                    String Longitude = cursor.getString(2);
                    String Latitude = cursor.getString(3);
                    long TimeStamp = cursor.getInt(4);
                    String BD09Longitude = cursor.getString(5);
                    String BD09Latitude = cursor.getString(6);

                    double doubleLongitude = roundTo11(Longitude);
                    double doubleLatitude = roundTo11(Latitude);
                    double doubleBDLongitude = roundTo11(BD09Longitude);
                    double doubleBDLatitude = roundTo11(BD09Latitude);

                    item.put(HistoryActivity.KEY_ID, Integer.toString(ID));
                    item.put(HistoryActivity.KEY_LOCATION, Location);
                    item.put(HistoryActivity.KEY_TIME, GoUtils.timeStamp2Date(Long.toString(TimeStamp)));
                    item.put(HistoryActivity.KEY_LNG_LAT_WGS, "[经度:" + doubleLongitude + " 纬度:" + doubleLatitude + "]");
                    item.put(HistoryActivity.KEY_LNG_LAT_CUSTOM, "[经度:" + doubleBDLongitude + " 纬度:" + doubleBDLatitude + "]");
                    records.add(item);
                }
            }
        } catch (Exception e) {
            Log.e("HISTORY", "ERROR - fetchAllRecords");
        } finally {
            if (db != null) db.close();
        }

        return records;
    }

    /** 将坐标字符串按 HALF_UP 舍入到 11 位小数 */
    private static double roundTo11(String value) {
        return BigDecimal.valueOf(Double.parseDouble(value))
                .setScale(11, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
