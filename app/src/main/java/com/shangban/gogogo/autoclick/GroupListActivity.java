package com.shangban.gogogo.autoclick;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.shangban.gogogo.R;

import java.util.ArrayList;
import java.util.List;

public class GroupListActivity extends AppCompatActivity {

    private ListView lvGroups;
    private Button btnAddGroup;
    private Button btnEditGroup;
    private Button btnStartLoop;
    private TextView tvCurrentGroup;

    private ClickGroupManager groupManager;
    private ArrayAdapter<String> adapter;
    private List<String> groupNames = new ArrayList<>();
    private List<Integer> groupIndexList = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 纯代码创建布局
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 30, 40, 30);

        // 标题
        TextView title = new TextView(this);
        title.setText("多点循环设置");
        title.setTextSize(20);
        title.setPadding(0, 0, 0, 20);
        layout.addView(title);

        // 列表
        lvGroups = new ListView(this);
        layout.addView(lvGroups, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // 当前组显示
        tvCurrentGroup = new TextView(this);
        tvCurrentGroup.setText("当前组: 未选择");
        tvCurrentGroup.setPadding(0, 20, 0, 10);
        layout.addView(tvCurrentGroup);

        // 按钮
        btnAddGroup = new Button(this);
        btnAddGroup.setText("新建组");
        btnAddGroup.setOnClickListener(v -> {
            Intent intent = new Intent(this, GroupEditActivity.class);
            startActivity(intent);
        });
        layout.addView(btnAddGroup);

        btnEditGroup = new Button(this);
        btnEditGroup.setText("编辑组");
        btnEditGroup.setOnClickListener(v -> {
            ClickGroup current = getCurrentGroupOrNotify();
            if (current == null) return;
            Intent intent = new Intent(this, GroupEditActivity.class);
            intent.putExtra("group_index", groupManager.getCurrentGroupIndex());
            startActivity(intent);
        });
        layout.addView(btnEditGroup);

        btnStartLoop = new Button(this);
        btnStartLoop.setText("开始循环");
        btnStartLoop.setOnClickListener(v -> {
            ClickGroup current = getCurrentGroupOrNotify();
            if (current == null) return;
            if (current.getPoints().isEmpty()) {
                Toast.makeText(this, "当前组没有坐标点，请先添加", Toast.LENGTH_SHORT).show();
                return;
            }

            Intent intent = new Intent(AutoClickConstants.ACTION_START_GROUP_LOOP);
            intent.putExtra("group_index", groupManager.getCurrentGroupIndex());
            sendBroadcast(intent);

            Toast.makeText(this, "开始循环点击: " + current.getName(), Toast.LENGTH_SHORT).show();
            finish();
        });
        layout.addView(btnStartLoop);

        setContentView(layout);

        groupManager = new ClickGroupManager(this);
        loadGroups();

        lvGroups.setOnItemClickListener((parent, view, position, id) -> {
            int groupIndex = groupIndexList.get(position);
            if (groupIndex >= 0) {
                groupManager.setCurrentGroupIndex(groupIndex);
                updateCurrentGroupDisplay();
                Toast.makeText(this, "已选择: " + groupNames.get(position), Toast.LENGTH_SHORT).show();

                notifyGroupsUpdated();
            }
        });

        lvGroups.setOnItemLongClickListener((parent, view, position, id) -> {
            showDeleteConfirmDialog(position);
            return true;
        });
    }

    private void loadGroups() {
        groupNames.clear();
        groupIndexList.clear();
        List<ClickGroup> groups = groupManager.getAllGroups();
        for (int i = 0; i < groups.size(); i++) {
            ClickGroup group = groups.get(i);
            groupNames.add(group.getName() + " (" + group.getPointCount() + "个点)");
            groupIndexList.add(i);
        }
        if (groupNames.isEmpty()) {
            groupNames.add("暂无组，请点击新建组");
            groupIndexList.add(-1);
        }
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, groupNames);
        lvGroups.setAdapter(adapter);
        updateCurrentGroupDisplay();

        notifyGroupsUpdated();
    }

    private void updateCurrentGroupDisplay() {
        ClickGroup current = groupManager.getCurrentGroup();
        if (current != null) {
            tvCurrentGroup.setText("当前组: " + current.getName() +
                    " (" + current.getPointCount() + "个点)");
        } else {
            tvCurrentGroup.setText("当前组: 未选择");
        }
    }

    // 获取当前组，若未选择则提示并返回 null（收敛编辑/开始循环两处重复守卫）
    private ClickGroup getCurrentGroupOrNotify() {
        ClickGroup current = groupManager.getCurrentGroup();
        if (current == null) {
            Toast.makeText(this, "请先选择一个组", Toast.LENGTH_SHORT).show();
        }
        return current;
    }

    // 广播组列表已更新（收敛 loadGroups 与列表点击两处重复发送）
    private void notifyGroupsUpdated() {
        sendBroadcast(new Intent(AutoClickConstants.ACTION_GROUPS_UPDATED));
    }

    private void showDeleteConfirmDialog(int position) {
        int groupIndex = groupIndexList.get(position);
        if (groupIndex < 0) return;

        ClickGroup group = groupManager.getGroup(groupIndex);
        new AlertDialog.Builder(this)
                .setTitle("删除组")
                .setMessage("确定要删除 \"" + group.getName() + "\" 吗？")
                .setPositiveButton("确定", (d, w) -> {
                    groupManager.removeGroup(groupIndex);
                    loadGroups();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadGroups();
    }
}