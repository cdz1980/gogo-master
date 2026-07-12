package com.shangban.gogogo.autoclick;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.shangban.gogogo.R;

import java.util.ArrayList;
import java.util.List;

public class GroupEditActivity extends AppCompatActivity {

    private EditText etGroupName;
    private EditText etLoopInterval;
    private EditText etDefaultDelay;
    private ListView lvPoints;
    private Button btnAddPoint;
    private Button btnSaveGroup;
    private Button btnStartRecord;
    private TextView tvRecordStatus;

    private ClickGroupManager groupManager;
    private ClickGroup currentGroup;
    private int groupIndex;
    private ArrayAdapter<String> pointsAdapter;
    private List<String> pointDisplayList = new ArrayList<>();
    private boolean isRecording = false;

    private List<ClickPoint> tempPoints = new ArrayList<>();
    private BroadcastReceiver coordReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 纯代码创建布局
        LinearLayout mainLayout = new LinearLayout(this);
        mainLayout.setOrientation(LinearLayout.VERTICAL);
        mainLayout.setPadding(40, 30, 40, 30);

        // 标题
        TextView title = new TextView(this);
        title.setText("编辑坐标组");
        title.setTextSize(20);
        title.setPadding(0, 0, 0, 20);
        mainLayout.addView(title);

        // 滚动区域
        ScrollView scrollView = new ScrollView(this);
        LinearLayout contentLayout = new LinearLayout(this);
        contentLayout.setOrientation(LinearLayout.VERTICAL);

        // 组名称
        TextView label1 = new TextView(this);
        label1.setText("组名称");
        label1.setPadding(0, 10, 0, 5);
        contentLayout.addView(label1);

        etGroupName = new EditText(this);
        etGroupName.setHint("输入组名称");
        contentLayout.addView(etGroupName);

        // 循环间隔
        TextView label2 = new TextView(this);
        label2.setText("循环间隔(秒)");
        label2.setPadding(0, 15, 0, 5);
        contentLayout.addView(label2);

        etLoopInterval = new EditText(this);
        etLoopInterval.setHint("默认" + ClickGroup.DEFAULT_LOOP_INTERVAL + "秒，0=不循环");
        etLoopInterval.setText(String.valueOf(ClickGroup.DEFAULT_LOOP_INTERVAL));
        contentLayout.addView(etLoopInterval);

        // 默认点间延迟
        TextView label3 = new TextView(this);
        label3.setText("默认点间延迟(毫秒)");
        label3.setPadding(0, 15, 0, 5);
        contentLayout.addView(label3);

        etDefaultDelay = new EditText(this);
        etDefaultDelay.setHint("默认" + ClickGroup.DEFAULT_POINT_DELAY + "毫秒");
        etDefaultDelay.setText(String.valueOf(ClickGroup.DEFAULT_POINT_DELAY));
        contentLayout.addView(etDefaultDelay);

        // 坐标点列标题
        TextView label4 = new TextView(this);
        label4.setText("坐标点列表");
        label4.setPadding(0, 20, 0, 10);
        contentLayout.addView(label4);

        // 按钮行
        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);

        btnAddPoint = new Button(this);
        btnAddPoint.setText("添加坐标");
        buttonRow.addView(btnAddPoint, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        btnStartRecord = new Button(this);
        btnStartRecord.setText("开始录制");
        buttonRow.addView(btnStartRecord, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        contentLayout.addView(buttonRow);

        // 录制状态
        tvRecordStatus = new TextView(this);
        tvRecordStatus.setText("录制中... 移动瞄准器后长按'录制'按钮记录坐标");
        tvRecordStatus.setTextColor(0xFFFF0000);
        tvRecordStatus.setVisibility(View.GONE);
        tvRecordStatus.setPadding(0, 10, 0, 10);
        contentLayout.addView(tvRecordStatus);

        // 坐标点列表
        lvPoints = new ListView(this);
        contentLayout.addView(lvPoints, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 400));

        scrollView.addView(contentLayout);
        mainLayout.addView(scrollView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // 保存按钮
        btnSaveGroup = new Button(this);
        btnSaveGroup.setText("保存组");
        mainLayout.addView(btnSaveGroup);

        setContentView(mainLayout);

        groupManager = new ClickGroupManager(this);
        groupIndex = getIntent().getIntExtra("group_index", -1);
        if (groupIndex >= 0) {
            currentGroup = groupManager.getGroup(groupIndex);
        }

        setupAdapters();

        if (currentGroup != null) {
            loadGroupData();
        }

        setupListeners();
    }

    private void setupAdapters() {
        pointsAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, pointDisplayList);
        lvPoints.setAdapter(pointsAdapter);

        // 点击坐标点：修改延迟
        lvPoints.setOnItemClickListener((parent, view, position, id) -> {
            if (isRecording) return;
            ClickPoint targetPoint;
            if (currentGroup != null && position < currentGroup.getPointCount()) {
                targetPoint = currentGroup.getPoints().get(position);
            } else {
                return;
            }
            showEditDelayDialog(targetPoint, position);
        });

        // 长按坐标点：删除
        lvPoints.setOnItemLongClickListener((parent, view, position, id) -> {
            if (isRecording) {
                tempPoints.remove(position);
                updatePointList();
                Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
            } else if (currentGroup != null) {
                currentGroup.removePoint(position);
                updatePointListFromGroup();
                Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
            }
            return true;
        });
    }

    private void showEditDelayDialog(ClickPoint point, int position) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 20);

        final EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(point.getDelayMs()));
        input.setSelectAllOnFocus(true);
        layout.addView(input);

        TextView hint = new TextView(this);
        hint.setText("点 " + (position + 1) + ": (" + point.getX() + "," + point.getY() + ")\n设置该点到下一个点的延迟(毫秒)");
        hint.setTextSize(12);
        hint.setPadding(0, 10, 0, 0);
        layout.addView(hint);

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("修改延迟")
                .setView(layout)
                .setPositiveButton("确定", (d, w) -> {
                    try {
                        int newDelay = Integer.parseInt(input.getText().toString());
                        newDelay = Math.max(50, Math.min(60000, newDelay));
                        point.setDelayMs(newDelay);
                        if (currentGroup != null) {
                            updatePointListFromGroup();
                        } else {
                            updatePointList();
                        }
                        Toast.makeText(this, "延迟已改为 " + newDelay + "ms", Toast.LENGTH_SHORT).show();
                    } catch (NumberFormatException e) {
                        Toast.makeText(this, "请输入有效数字", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void updatePointList() {
        refreshPointList(tempPoints);
    }

    private void updatePointListFromGroup() {
        refreshPointList(currentGroup.getPoints());
    }

    private void refreshPointList(List<ClickPoint> points) {
        pointDisplayList.clear();
        for (int i = 0; i < points.size(); i++) {
            ClickPoint p = points.get(i);
            pointDisplayList.add((i + 1) + ". (" + p.getX() + "," + p.getY() + ") 延迟:" + p.getDelayMs() + "ms");
        }
        pointsAdapter.notifyDataSetChanged();
    }

    private void loadGroupData() {
        etGroupName.setText(currentGroup.getName());
        etLoopInterval.setText(String.valueOf(currentGroup.getLoopInterval()));
        etDefaultDelay.setText(String.valueOf(currentGroup.getDefaultPointDelay()));
        updatePointListFromGroup();
    }

    private void setupListeners() {
        btnAddPoint.setOnClickListener(v -> {
            Toast.makeText(this, "请移动瞄准器到目标位置，然后长按悬浮窗的'录制'按钮记录坐标", Toast.LENGTH_LONG).show();
            startRecordingMode();
        });

        btnStartRecord.setOnClickListener(v -> {
            if (isRecording) {
                stopRecordingMode();
            } else {
                startRecordingMode();
            }
        });

        btnSaveGroup.setOnClickListener(v -> saveGroup());
    }

    private void startRecordingMode() {
        isRecording = true;
        tvRecordStatus.setVisibility(View.VISIBLE);
        btnStartRecord.setText("停止录制");
        tempPoints.clear();
        updatePointList();
        registerCoordReceiver();
    }

    private void stopRecordingMode() {
        isRecording = false;
        tvRecordStatus.setVisibility(View.GONE);
        btnStartRecord.setText("开始录制");
        try {
            if (coordReceiver != null) {
                unregisterReceiver(coordReceiver);
                coordReceiver = null;
            }
        } catch (Exception e) {}
    }

    private void registerCoordReceiver() {
        coordReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (AutoClickConstants.ACTION_RECORD_COORD.equals(intent.getAction())) {
                    int x = intent.getIntExtra("x", 0);
                    int y = intent.getIntExtra("y", 0);
                    int defaultDelay;
                    try {
                        defaultDelay = Integer.parseInt(etDefaultDelay.getText().toString());
                    } catch (NumberFormatException e) {
                        defaultDelay = 1000;
                    }
                    ClickPoint point = new ClickPoint(x, y, defaultDelay);
                    tempPoints.add(point);
                    updatePointList();
                    Toast.makeText(GroupEditActivity.this, "已记录坐标: " + x + "," + y, Toast.LENGTH_SHORT).show();
                }
            }
        };
        IntentFilter filter = new IntentFilter(AutoClickConstants.ACTION_RECORD_COORD);
        registerReceiver(coordReceiver, filter);
    }

    private void saveGroup() {
        String name = etGroupName.getText().toString().trim();
        if (name.isEmpty()) {
            name = "组" + (groupManager.getGroupCount() + 1);
        }

        int loopInterval;
        int defaultDelay;
        try {
            loopInterval = Integer.parseInt(etLoopInterval.getText().toString());
            defaultDelay = Integer.parseInt(etDefaultDelay.getText().toString());
        } catch (NumberFormatException e) {
            loopInterval = ClickGroup.DEFAULT_LOOP_INTERVAL;
            defaultDelay = ClickGroup.DEFAULT_POINT_DELAY;
        }

        ClickGroup group;
        if (currentGroup != null) {
            group = currentGroup;
            group.setName(name);
            group.setLoopInterval(loopInterval);
            group.setDefaultPointDelay(defaultDelay);
            if (!tempPoints.isEmpty()) {
                group.setPoints(tempPoints);
            }
        } else {
            group = new ClickGroup(name);
            group.setLoopInterval(loopInterval);
            group.setDefaultPointDelay(defaultDelay);
            if (!tempPoints.isEmpty()) {
                group.setPoints(tempPoints);
            }
        }

        if (group.getPoints().isEmpty()) {
            Toast.makeText(this, "请至少添加一个坐标点", Toast.LENGTH_SHORT).show();
            return;
        }

        if (groupIndex >= 0) {
            groupManager.updateGroup(groupIndex, group);
        } else {
            groupManager.addGroup(group);
        }

        Intent intent = new Intent(AutoClickConstants.ACTION_GROUPS_UPDATED);
        sendBroadcast(intent);

        Toast.makeText(this, "保存成功", Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (coordReceiver != null) {
                unregisterReceiver(coordReceiver);
            }
        } catch (Exception e) {}
    }
}