package com.shangban.gogogo.autoclick;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class ClickGroupManager {
    private static final String TAG = "ClickGroupManager";
    private static final String KEY_GROUPS = "click_groups";
    private static final String KEY_CURRENT_GROUP = "current_group_index";
    
    private List<ClickGroup> groups;
    private int currentGroupIndex;
    private SharedPreferences prefs;
    private Gson gson;
    
    public ClickGroupManager(Context context) {
        prefs = context.getSharedPreferences("click_groups", Context.MODE_PRIVATE);
        gson = new GsonBuilder().create();
        loadGroups();
    }
    
    private void loadGroups() {
        String json = prefs.getString(KEY_GROUPS, "");
        if (!json.isEmpty()) {
            Type type = new TypeToken<List<ClickGroup>>(){}.getType();
            List<ClickGroup> loaded = gson.fromJson(json, type);
            if (loaded != null) {
                groups = loaded;
            } else {
                groups = new ArrayList<>();
            }
        } else {
            groups = new ArrayList<>();
        }
        currentGroupIndex = prefs.getInt(KEY_CURRENT_GROUP, -1);
    }
    
    private void saveGroups() {
        String json = gson.toJson(groups);
        prefs.edit().putString(KEY_GROUPS, json).apply();
        Log.d(TAG, "保存组数据，共 " + groups.size() + " 组");
    }
    
    // 添加新组
    public void addGroup(ClickGroup group) {
        groups.add(group);
        saveGroups();
    }
    
    public void addGroup(String name) {
        groups.add(new ClickGroup(name));
        saveGroups();
    }
    
    // 删除组
    public void removeGroup(int index) {
        if (index >= 0 && index < groups.size()) {
            groups.remove(index);
            if (currentGroupIndex == index) {
                currentGroupIndex = -1;
                prefs.edit().putInt(KEY_CURRENT_GROUP, -1).apply();
            } else if (currentGroupIndex > index) {
                currentGroupIndex--;
                prefs.edit().putInt(KEY_CURRENT_GROUP, currentGroupIndex).apply();
            }
            saveGroups();
        }
    }
    
    // 更新组
    public void updateGroup(int index, ClickGroup group) {
        if (index >= 0 && index < groups.size()) {
            groups.set(index, group);
            saveGroups();
        }
    }
    
    // 获取组
    public ClickGroup getGroup(int index) {
        if (index >= 0 && index < groups.size()) {
            return groups.get(index);
        }
        return null;
    }
    
    public List<ClickGroup> getAllGroups() {
        return new ArrayList<>(groups);
    }
    
    public int getGroupCount() {
        return groups.size();
    }
    
    // 当前组操作
    public int getCurrentGroupIndex() {
        return currentGroupIndex;
    }
    
    public void setCurrentGroupIndex(int index) {
        this.currentGroupIndex = index;
        prefs.edit().putInt(KEY_CURRENT_GROUP, index).apply();
    }
    
    public ClickGroup getCurrentGroup() {
        if (currentGroupIndex >= 0 && currentGroupIndex < groups.size()) {
            return groups.get(currentGroupIndex);
        }
        return null;
    }
    
    // 导出组信息
    public String exportGroups() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < groups.size(); i++) {
            ClickGroup group = groups.get(i);
            sb.append(i + 1).append(". ").append(group.getName())
              .append(" (").append(group.getPointCount()).append("个点)\n");
        }
        return sb.toString();
    }

    // 从 SharedPreferences 重新加载组数据（用于多实例同步）
    public void reload() {
        loadGroups();
    }
}