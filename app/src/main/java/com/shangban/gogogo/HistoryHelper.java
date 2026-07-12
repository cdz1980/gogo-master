package com.shangban.gogogo;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;
import android.widget.SimpleAdapter;

import com.shangban.gogogo.R;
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

    /** 构造历史记录列表适配器（与 HistoryActivity / JoyStick 共用，消除重复的 SimpleAdapter 构造） */
    public static SimpleAdapter buildHistoryAdapter(Context context, List<Map<String, Object>> data) {
        return new SimpleAdapter(
                context,
                data,
                R.layout.history_item,
                new String[]{HistoryActivity.KEY_ID, HistoryActivity.KEY_LOCATION, HistoryActivity.KEY_TIME,
                        HistoryActivity.KEY_LNG_LAT_WGS, HistoryActivity.KEY_LNG_LAT_CUSTOM},
                new int[]{R.id.LocationID, R.id.LocationText, R.id.TimeText, R.id.WGSLatLngText, R.id.BDLatLngText});
    }

    /** 按关键字过滤历史记录（toString 包含匹配），供搜索框复用 */
    public static List<Map<String, Object>> filterRecords(List<Map<String, Object>> source, String query) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (query == null) return result;
        for (Map<String, Object> item : source) {
            if (item.toString().indexOf(query) > 0) {
                result.add(item);
            }
        }
        return result;
    }

    /** 解析 "[经度:xxx 纬度:yyy]" 格式字符串，返回 {经度, 纬度} */
    public static double[] parseLatLng(String text) {
        if (text == null) return null;
        int start = text.indexOf('[');
        int end = text.indexOf(']');
        if (start < 0 || end < 0 || end <= start) return null;
        String body = text.substring(start + 1, end);
        String[] parts = body.split(" ");
        if (parts.length < 2) return null;
        double lng = Double.parseDouble(parts[0].substring(parts[0].indexOf(':') + 1));
        double lat = Double.parseDouble(parts[1].substring(parts[1].indexOf(':') + 1));
        return new double[]{lng, lat};
    }
}
