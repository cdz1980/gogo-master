package com.shangban.gogogo.autoclick;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.preference.PreferenceManager;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class ClickSequenceManager {
    private static final String TAG = "ClickSequenceManager";
    private static final String KEY_CLICK_SEQUENCE = "click_sequence";
    private static final String KEY_SEQUENCE_INTERVAL = "sequence_interval";
    private static final String KEY_RECORD_INTERVAL = "record_interval";
    private static final String KEY_EXECUTE_COUNT = "execute_count"; // 执行次数，0表示无限

    private List<ClickPoint> clickSequence = new ArrayList<>();
    private SharedPreferences prefs;
    private Gson gson;

    public ClickSequenceManager(Context context) {
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        gson = new GsonBuilder().create();
        loadSequence();
    }

    private void loadSequence() {
        String json = prefs.getString(KEY_CLICK_SEQUENCE, "");
        if (!json.isEmpty()) {
            Type type = new TypeToken<List<ClickPoint>>(){}.getType();
            List<ClickPoint> loaded = gson.fromJson(json, type);
            if (loaded != null) {
                clickSequence = loaded;
                Log.d(TAG, "加载序列: " + clickSequence.size() + "个点");
            }
        }
    }

    private void saveSequence() {
        String json = gson.toJson(clickSequence);
        prefs.edit().putString(KEY_CLICK_SEQUENCE, json).apply();
        Log.d(TAG, "保存序列: " + clickSequence.size() + "个点");
    }

    public void addPoint(ClickPoint point) {
        point.setId(clickSequence.size());
        clickSequence.add(point);
        saveSequence();
    }

    public void addPoint(int x, int y, int delayMs) {
        addPoint(x, y, delayMs, 0);
    }

    public void addPoint(int x, int y, int delayMs, int touchDuration) {
        ClickPoint point = new ClickPoint(x, y, delayMs, touchDuration);
        point.setId(clickSequence.size());
        clickSequence.add(point);
        saveSequence();
    }

    public void removePoint(int index) {
        if (index >= 0 && index < clickSequence.size()) {
            clickSequence.remove(index);
            for (int i = 0; i < clickSequence.size(); i++) {
                clickSequence.get(i).setId(i);
            }
            saveSequence();
        }
    }

    public void updatePointDelay(int index, int delayMs) {
        if (index >= 0 && index < clickSequence.size()) {
            clickSequence.get(index).setDelayMs(delayMs);
            saveSequence();
        }
    }

    public void clearSequence() {
        clickSequence.clear();
        saveSequence();
    }

    public List<ClickPoint> getSequence() {
        return new ArrayList<>(clickSequence);
    }

    public int getSequenceSize() {
        return clickSequence.size();
    }

    public boolean isEmpty() {
        return clickSequence.isEmpty();
    }

    public long getLoopInterval() {
        return prefs.getLong(KEY_SEQUENCE_INTERVAL, 300000);
    }

    public void setLoopInterval(long intervalMs) {
        prefs.edit().putLong(KEY_SEQUENCE_INTERVAL, intervalMs).apply();
    }

    public long getRecordInterval() {
        return prefs.getLong(KEY_RECORD_INTERVAL, 2000);
    }

    public void setRecordInterval(long intervalMs) {
        prefs.edit().putLong(KEY_RECORD_INTERVAL, intervalMs).apply();
    }

    public int getExecuteCount() {
        return prefs.getInt(KEY_EXECUTE_COUNT, 0);
    }

    public void setExecuteCount(int count) {
        prefs.edit().putInt(KEY_EXECUTE_COUNT, count).apply();
    }

    public String exportSequence() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < clickSequence.size(); i++) {
            ClickPoint p = clickSequence.get(i);
            sb.append(i + 1).append(". (")
                    .append(p.getX()).append(",").append(p.getY())
                    .append(") 延迟: ").append(p.getDelayMs()).append("ms");
            if (p.getTouchDuration() > 0) {
                sb.append(" 时长: ").append(p.getTouchDuration()).append("ms");
            }
            sb.append("\n");
        }
        return sb.toString();
    }
}