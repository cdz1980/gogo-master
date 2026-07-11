package com.zcshou.autoclick;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.preference.PreferenceManager;

import com.zcshou.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class AutoClickService extends AccessibilityService {

    private static final String TAG = "AutoClickService";
    private static AutoClickService instance;

    WindowManager windowManager;
    View floatingView;
    View clickIndicator;
    WindowManager.LayoutParams floatingParams;
    WindowManager.LayoutParams indicatorParams;

    private Point clickPoint = new Point(500, 1000);
    private Handler mainHandler;
    SharedPreferences prefs;
    private Random random = new Random();

    // 用户设置的参数
    private int clickInterval = 50;
    private int touchDuration = 50;
    private int targetCps = 30;
    private int executeCount = 0;
    private int randomOffset = 5;
    private int swipeDuration = 300;
    private int indicatorSize = 80;

    // 手动校准偏移量
    private int manualOffsetX = 0;
    private int manualOffsetY = 0;

    // 跳过广告辅助
    private AdSkipHelper adSkipHelper;
    // 浮窗 UI 管理
    FloatingOverlay overlay;

    // 防检测波动范围
    private int clickIntervalVariance = 5;
    private int touchDurationVariance = 5;

    // 连续点击相关
    private AtomicBoolean isContinuousClicking = new AtomicBoolean(false);
    private AtomicInteger continuousClickCount = new AtomicInteger(0);
    private volatile boolean isRunning = false;
    private int activeThreads = 0;

    // 实际频率统计
    private long lastStatsTime = 0;
    private int statsClickCount = 0;
    private int actualCps = 0;

    // 多点循环相关
    ClickGroupManager groupManager;
    private boolean isGroupLoopRunning = false;
    private int currentGroupPointIndex = 0;
    private ClickGroup currentLoopGroup = null;

    // 录制相关
    private List<ClickPoint> recordingPoints = new ArrayList<>();
    private boolean isRecordMode = false;

    // 下拉选择框
    Spinner spinnerGroup;
    ArrayAdapter<String> groupAdapter;
    List<String> groupNames = new ArrayList<>();
    List<Integer> groupIndexList = new ArrayList<>();

    // 序列相关
    private ClickSequenceManager sequenceManager;

    // 广播接收器
    private BroadcastReceiver settingsReceiver;
    private BroadcastReceiver sizeChangeReceiver;
    private BroadcastReceiver groupReceiver;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        mainHandler = new Handler(Looper.getMainLooper());
        sequenceManager = new ClickSequenceManager(this);
        groupManager = new ClickGroupManager(this);

        loadSettings();
        registerSettingsReceiver();
        registerSizeChangeReceiver();
        registerGroupReceiver();
        overlay = new FloatingOverlay(this);
        overlay.createFloatingControl();
        // 按钮事件绑定 + 视图初始化（视图由 overlay 创建，绑定逻辑留在 service）
        setupFloatingButtons();
        overlay.setupDragListener(floatingView);
        overlay.initGroupSpinner();
        overlay.updateGroupSpinner();
        overlay.updateStatusDisplay("就绪");
        overlay.createClickIndicator();
    }

    private void registerSettingsReceiver() {
        settingsReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if ("com.zcshou.SETTINGS_CHANGED".equals(intent.getAction())) {
                    loadSettings();
                    updateStatusDisplay();
                    rebuildIndicator();
                    Toast.makeText(AutoClickService.this, "设置已更新", Toast.LENGTH_SHORT).show();
                }
            }
        };
        IntentFilter filter = new IntentFilter("com.zcshou.SETTINGS_CHANGED");
        LocalBroadcastManager.getInstance(this).registerReceiver(settingsReceiver, filter);
    }

    private void registerSizeChangeReceiver() {
        sizeChangeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if ("com.zcshou.INDICATOR_SIZE_CHANGED".equals(intent.getAction())) {
                    int newSize = intent.getIntExtra("indicator_size", indicatorSize);
                    if (newSize != indicatorSize && newSize >= 50 && newSize <= 150) {
                        indicatorSize = newSize;
                        rebuildIndicator();
                    }
                }
            }
        };
        IntentFilter filter = new IntentFilter("com.zcshou.INDICATOR_SIZE_CHANGED");
        LocalBroadcastManager.getInstance(this).registerReceiver(sizeChangeReceiver, filter);
    }

    private void registerGroupReceiver() {
        groupReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if ("com.zcshou.START_GROUP_LOOP".equals(action)) {
                    int groupIndex = intent.getIntExtra("group_index", -1);
                    if (groupIndex >= 0) {
                        startGroupLoop(groupIndex);
                    }
                } else if ("com.zcshou.GROUPS_UPDATED".equals(action)) {
                    groupManager.reload();
                    updateGroupSpinner();
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction("com.zcshou.START_GROUP_LOOP");
        filter.addAction("com.zcshou.GROUPS_UPDATED");
        registerReceiver(groupReceiver, filter);
    }

    private void loadSettings() {
        clickInterval = prefs.getInt("click_interval", 50);
        touchDuration = prefs.getInt("touch_duration", 50);
        targetCps = prefs.getInt("clicks_per_second", 20);
        executeCount = prefs.getInt("execute_count", 0);
        randomOffset = prefs.getInt("random_offset", 5);
        swipeDuration = prefs.getInt("swipe_duration", 300);
        indicatorSize = prefs.getInt("indicator_size", 80);
        manualOffsetX = prefs.getInt("manual_offset_x", 0);
        manualOffsetY = prefs.getInt("manual_offset_y", 0);

        clickInterval = Math.max(20, Math.min(100, clickInterval));
        touchDuration = Math.max(30, Math.min(80, touchDuration));
        targetCps = Math.max(1, Math.min(120, targetCps));
        randomOffset = Math.max(0, Math.min(30, randomOffset));
        indicatorSize = Math.max(50, Math.min(150, indicatorSize));
        swipeDuration = Math.max(50, Math.min(2000, swipeDuration));

        clickIntervalVariance = Math.min(5, clickInterval / 4);
        touchDurationVariance = Math.min(5, touchDuration / 4);

        clickPoint.x = prefs.getInt("click_x", 500);
        clickPoint.y = prefs.getInt("click_y", 1000);

        // skipAdEnabled = true 由默认值保证，不读保存的设置，确保每次启动是开
    }

    private void rebuildIndicator() {
        if (clickIndicator != null && windowManager != null) {
            windowManager.removeView(clickIndicator);
            createClickIndicator();
        }
    }

    private void createFloatingControl() {
        LayoutInflater inflater = LayoutInflater.from(this);
        floatingView = inflater.inflate(R.layout.floating_auto_click, null);

        int layoutType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ?
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY :
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;

        floatingParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );

        floatingParams.gravity = Gravity.TOP | Gravity.START;
        floatingParams.x = prefs.getInt("floating_x", 100);
        floatingParams.y = prefs.getInt("floating_y", 300);

        setupFloatingButtons();
        setupDragListener(floatingView);
        initGroupSpinner();
        updateStatusDisplay();

        windowManager.addView(floatingView, floatingParams);
    }

    private void initGroupSpinner() {
        spinnerGroup = floatingView.findViewById(R.id.spinner_group);
        updateGroupSpinner();
    }

    private void updateGroupSpinner() {
        if (spinnerGroup == null) return;
        groupNames.clear();
        groupIndexList.clear();
        List<ClickGroup> groups = groupManager.getAllGroups();
        for (int i = 0; i < groups.size(); i++) {
            ClickGroup group = groups.get(i);
            groupNames.add(group.getName() + " (" + group.getPointCount() + "点)");
            groupIndexList.add(i);
        }
        if (groupNames.isEmpty()) {
            groupNames.add("无组，请先创建");
            groupIndexList.add(-1);
        }
        groupAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, groupNames);
        groupAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerGroup.setAdapter(groupAdapter);

        int currentGroupIndex = groupManager.getCurrentGroupIndex();
        for (int i = 0; i < groupIndexList.size(); i++) {
            if (groupIndexList.get(i) == currentGroupIndex) {
                spinnerGroup.setSelection(i);
                break;
            }
        }
    }

    private void setupFloatingButtons() {
        Button btnStart = floatingView.findViewById(R.id.btn_start);
        Button btnStartGroup = floatingView.findViewById(R.id.btn_start_group);
        Button btnRecordMode = floatingView.findViewById(R.id.btn_record_mode);
        Button btnRecordPoint = floatingView.findViewById(R.id.btn_record_point);
        Button btnFinishRecord = floatingView.findViewById(R.id.btn_finish_record);
        Button btnSettings = floatingView.findViewById(R.id.btn_settings);
        Button btnClose = floatingView.findViewById(R.id.btn_close);

        // 开始/停止单点连续点击
        if (btnStart != null) {
            btnStart.setOnClickListener(v -> {
                if (isContinuousClicking.get()) {
                    stopContinuousClick();
                } else {
                    startContinuousClick();
                }
            });
        }

        // 开始多点循环点击
        if (btnStartGroup != null) {
            btnStartGroup.setOnClickListener(v -> {
                int selectedPos = spinnerGroup.getSelectedItemPosition();
                if (selectedPos >= 0 && selectedPos < groupIndexList.size()) {
                    int groupIndex = groupIndexList.get(selectedPos);
                    if (groupIndex >= 0) {
                        ClickGroup group = groupManager.getGroup(groupIndex);
                        if (group != null && !group.getPoints().isEmpty()) {
                            startGroupLoop(groupIndex);
                        } else {
                            Toast.makeText(this, "该组没有坐标点，请先添加", Toast.LENGTH_SHORT).show();
                        }
                    } else {
                        Toast.makeText(this, "请先在多点设置中创建组", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        // 录制模式按钮
        if (btnRecordMode != null) {
            btnRecordMode.setOnClickListener(v -> {
                enterRecordMode();
            });
        }

        // 记录坐标按钮（录制模式下显示）
        if (btnRecordPoint != null) {
            btnRecordPoint.setOnClickListener(v -> {
                recordCurrentPoint();
            });
        }

        // 完成录制按钮
        if (btnFinishRecord != null) {
            btnFinishRecord.setOnClickListener(v -> {
                finishRecordMode();
            });
        }

        // 设置按钮
        if (btnSettings != null) {
            btnSettings.setOnClickListener(v -> {
                if (isContinuousClicking.get()) {
                    stopContinuousClick();
                }
                openSettings();
            });
        }

        // 关闭按钮
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> {
                if (isContinuousClicking.get()) {
                    stopContinuousClick();
                }
                if (isGroupLoopRunning) {
                    stopGroupLoop();
                }
                if (isRecordMode) {
                    exitRecordMode();
                }
                closeFloatingControl();
            });
        }

        // 初始隐藏录制相关按钮
        if (btnRecordPoint != null) btnRecordPoint.setVisibility(View.GONE);
        if (btnFinishRecord != null) btnFinishRecord.setVisibility(View.GONE);
    }

    // 锁定瞄准器（开始点击时调用）
    private void lockIndicator() {
        indicatorParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE |
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        windowManager.updateViewLayout(clickIndicator, indicatorParams);
    }

    // 解锁瞄准器（停止点击时调用）
    private void unlockIndicator() {
        indicatorParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        windowManager.updateViewLayout(clickIndicator, indicatorParams);
    }

    private void enterRecordMode() {
        // 检查无障碍服务是否正常运行
        if (!isAccessibilityServiceEnabled()) {
            //Toast.makeText(this, "无障碍服务未正确开启，请先设置", Toast.LENGTH_LONG).show();
            guideToAccessibilitySettings();
            return;
        }

        isRecordMode = true;
        recordingPoints.clear();

        Button btnRecordMode = floatingView.findViewById(R.id.btn_record_mode);
        Button btnRecordPoint = floatingView.findViewById(R.id.btn_record_point);
        Button btnUndoPoint = floatingView.findViewById(R.id.btn_undo_point);
        Button btnFinishRecord = floatingView.findViewById(R.id.btn_finish_record);
        Button btnStart = floatingView.findViewById(R.id.btn_start);
        Button btnStartGroup = floatingView.findViewById(R.id.btn_start_group);
        Button btnSettings = floatingView.findViewById(R.id.btn_settings);
        TextView tvRecordCount = floatingView.findViewById(R.id.tv_record_count);

        if (btnRecordMode != null) btnRecordMode.setVisibility(View.GONE);
        if (btnRecordPoint != null) btnRecordPoint.setVisibility(View.VISIBLE);
        if (btnUndoPoint != null) btnUndoPoint.setVisibility(View.VISIBLE);
        if (btnFinishRecord != null) btnFinishRecord.setVisibility(View.VISIBLE);
        if (btnStart != null) btnStart.setVisibility(View.GONE);
        if (btnStartGroup != null) btnStartGroup.setVisibility(View.GONE);
        if (btnSettings != null) btnSettings.setVisibility(View.GONE);
        if (tvRecordCount != null) {
            tvRecordCount.setText("已记录: 0 个点");
            tvRecordCount.setVisibility(View.VISIBLE);
        }

        // 录制模式下确保瞄准器可拖动
        unlockIndicator();

        // 撤销按钮事件
        if (btnUndoPoint != null) {
            btnUndoPoint.setOnClickListener(v -> undoLastPoint());
        }

        showTemporaryMessage("录制模式：移动瞄准器后点击'记录坐标'");
        Toast.makeText(this, "录制模式已开启，移动瞄准器后点击'记录坐标'按钮", Toast.LENGTH_LONG).show();
    }

    private void undoLastPoint() {
        if (!isRecordMode || recordingPoints.isEmpty()) return;

        ClickPoint removed = recordingPoints.remove(recordingPoints.size() - 1);
        updateRecordCountDisplay();
        showTemporaryMessage("已撤销: (" + removed.getX() + "," + removed.getY() + ")");
        Toast.makeText(this, "已撤销第 " + (recordingPoints.size() + 1) + " 个点", Toast.LENGTH_SHORT).show();
    }

    private void updateRecordCountDisplay() {
        if (floatingView != null) {
            TextView tvRecordCount = floatingView.findViewById(R.id.tv_record_count);
            if (tvRecordCount != null) {
                tvRecordCount.setText("已记录: " + recordingPoints.size() + " 个点");
            }
        }
    }

    private void recordCurrentPoint() {
        if (!isRecordMode) return;

        int x = clickPoint.x;
        int y = clickPoint.y;

        // 录制时默认延迟 1000ms，后续可在编辑页精确调整
        ClickPoint point = new ClickPoint(x, y, 1000);
        recordingPoints.add(point);

        updateRecordCountDisplay();
        showTemporaryMessage("已记录 " + recordingPoints.size() + ": (" + x + "," + y + ")");
        Toast.makeText(this, "已记录坐标 " + recordingPoints.size() + ": (" + x + "," + y + ")", Toast.LENGTH_SHORT).show();
    }

    private void finishRecordMode() {
        if (!isRecordMode) return;

        if (recordingPoints.isEmpty()) {
            Toast.makeText(this, "没有记录任何坐标点", Toast.LENGTH_SHORT).show();
            exitRecordMode();
            return;
        }

        exitRecordMode();
        showSaveGroupDialog();
    }

    private void exitRecordMode() {
        isRecordMode = false;

        Button btnRecordMode = floatingView.findViewById(R.id.btn_record_mode);
        Button btnRecordPoint = floatingView.findViewById(R.id.btn_record_point);
        Button btnUndoPoint = floatingView.findViewById(R.id.btn_undo_point);
        Button btnFinishRecord = floatingView.findViewById(R.id.btn_finish_record);
        Button btnStart = floatingView.findViewById(R.id.btn_start);
        Button btnStartGroup = floatingView.findViewById(R.id.btn_start_group);
        Button btnSettings = floatingView.findViewById(R.id.btn_settings);
        TextView tvRecordCount = floatingView.findViewById(R.id.tv_record_count);

        if (btnRecordMode != null) btnRecordMode.setVisibility(View.VISIBLE);
        if (btnRecordPoint != null) btnRecordPoint.setVisibility(View.GONE);
        if (btnUndoPoint != null) btnUndoPoint.setVisibility(View.GONE);
        if (btnFinishRecord != null) btnFinishRecord.setVisibility(View.GONE);
        if (btnStart != null) btnStart.setVisibility(View.VISIBLE);
        if (btnStartGroup != null) btnStartGroup.setVisibility(View.VISIBLE);
        if (btnSettings != null) btnSettings.setVisibility(View.VISIBLE);
        if (tvRecordCount != null) tvRecordCount.setVisibility(View.GONE);

        // 退出录制后，根据是否在点击决定锁定还是解锁
        if (!isContinuousClicking.get() && !isGroupLoopRunning) {
            unlockIndicator();
        }
    }

    private void showSaveGroupDialog() {
        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(this);
        builder.setTitle("保存坐标组");

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 20);

        TextView nameLabel = new TextView(this);
        nameLabel.setText("组名称:");
        nameLabel.setPadding(0, 0, 0, 5);
        layout.addView(nameLabel);

        final EditText etGroupName = new EditText(this);
        etGroupName.setHint("输入组名称");
        String defaultName = "组" + (groupManager.getGroupCount() + 1);
        etGroupName.setText(defaultName);
        layout.addView(etGroupName);

        TextView loopLabel = new TextView(this);
        loopLabel.setText("循环间隔(秒):");
        loopLabel.setPadding(0, 15, 0, 5);
        layout.addView(loopLabel);

        final EditText etLoopInterval = new EditText(this);
        etLoopInterval.setHint("默认330秒，0=不循环");
        etLoopInterval.setText("330");
        layout.addView(etLoopInterval);

        TextView pointsLabel = new TextView(this);
        pointsLabel.setText("坐标点数量: " + recordingPoints.size());
        pointsLabel.setPadding(0, 15, 0, 10);
        layout.addView(pointsLabel);

        builder.setView(layout);

        final String finalDefaultName = defaultName;
        builder.setPositiveButton("保存", (dialog, which) -> {
            String name = etGroupName.getText().toString().trim();
            if (name.isEmpty()) {
                name = finalDefaultName;
            }

            int loopInterval;
            try {
                loopInterval = Integer.parseInt(etLoopInterval.getText().toString());
            } catch (NumberFormatException e) {
                loopInterval = 330;
            }

            ClickGroup group = new ClickGroup(name);
            group.setLoopInterval(loopInterval);
            group.setPoints(new ArrayList<>(recordingPoints));

            groupManager.addGroup(group);
            updateGroupSpinner();

            Intent intent = new Intent("com.zcshou.GROUPS_UPDATED");
            sendBroadcast(intent);

            Toast.makeText(this, "组 \"" + name + "\" 已保存，共 " + recordingPoints.size() + " 个坐标点", Toast.LENGTH_LONG).show();
            recordingPoints.clear();
        });

        builder.setNegativeButton("取消", (dialog, which) -> {
            recordingPoints.clear();
        });

        android.app.AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
            } else {
                dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_PHONE);
            }
        }
        dialog.show();
    }

    private void showCalibrationDialog() {
        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(this);
        builder.setTitle("坐标校准");

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 20);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("当前偏移: X=" + manualOffsetX + ", Y=" + manualOffsetY + "\n正值向右/下，负值向左/上");
        tvInfo.setTextSize(14);
        tvInfo.setPadding(0, 0, 0, 20);
        layout.addView(tvInfo);

        final EditText inputX = new EditText(this);
        inputX.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        inputX.setText(String.valueOf(manualOffsetX));
        inputX.setHint("X偏移");
        layout.addView(inputX);

        final EditText inputY = new EditText(this);
        inputY.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        inputY.setText(String.valueOf(manualOffsetY));
        inputY.setHint("Y偏移");
        layout.addView(inputY);

        LinearLayout buttonLayout = new LinearLayout(this);
        buttonLayout.setOrientation(LinearLayout.HORIZONTAL);
        buttonLayout.setPadding(0, 20, 0, 0);

        Button btnApply = new Button(this);
        btnApply.setText("应用");
        btnApply.setOnClickListener(v -> {
            try {
                manualOffsetX = Integer.parseInt(inputX.getText().toString());
                manualOffsetY = Integer.parseInt(inputY.getText().toString());
                prefs.edit()
                        .putInt("manual_offset_x", manualOffsetX)
                        .putInt("manual_offset_y", manualOffsetY)
                        .apply();
                tvInfo.setText("当前偏移: X=" + manualOffsetX + ", Y=" + manualOffsetY + "\n正值向右/下，负值向左/上");
                Toast.makeText(this, "校准已应用", Toast.LENGTH_SHORT).show();
            } catch (NumberFormatException e) {
                Toast.makeText(this, "请输入有效数字", Toast.LENGTH_SHORT).show();
            }
        });

        Button btnReset = new Button(this);
        btnReset.setText("重置");
        btnReset.setOnClickListener(v -> {
            manualOffsetX = 0;
            manualOffsetY = 0;
            prefs.edit().putInt("manual_offset_x", 0).putInt("manual_offset_y", 0).apply();
            inputX.setText("0");
            inputY.setText("0");
            tvInfo.setText("当前偏移: X=0, Y=0\n正值向右/下，负值向左/上");
            Toast.makeText(this, "已重置", Toast.LENGTH_SHORT).show();
        });

        Button btnClose = new Button(this);
        btnClose.setText("关闭");

        buttonLayout.addView(btnApply);
        buttonLayout.addView(btnReset);
        buttonLayout.addView(btnClose);

        layout.addView(buttonLayout);

        builder.setView(layout);
        android.app.AlertDialog dialog = builder.create();
        btnClose.setOnClickListener(v -> dialog.dismiss());
        if (dialog.getWindow() != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
            } else {
                dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_PHONE);
            }
        }
        dialog.show();
    }

    // ==================== 单点连续点击 ====================

    private void startContinuousClick() {
        if (isContinuousClicking.get()) return;

        // 如果循环正在运行，先停止循环
        if (isGroupLoopRunning) {
            stopGroupLoop();
        }

        // 检查无障碍服务是否正常运行
        if (!isAccessibilityServiceEnabled()) {
            //Toast.makeText(this, "无障碍服务未正确开启，请先设置", Toast.LENGTH_LONG).show();
            guideToAccessibilitySettings();
            return;
        }

        // 开始点击时，锁定瞄准器，启用穿透模式
        lockIndicator();

        loadSettings();
        isContinuousClicking.set(true);
        isRunning = true;
        continuousClickCount.set(0);
        statsClickCount = 0;
        lastStatsTime = System.currentTimeMillis();
        actualCps = 0;

        int maxCpsPerThread = 20;
        int threadCount = (int) Math.ceil((double) targetCps / maxCpsPerThread);
        threadCount = Math.max(1, Math.min(10, threadCount));

        int intervalPerThread = (int) (threadCount * 1000.0 / targetCps);
        intervalPerThread = Math.max(20, Math.min(1000, intervalPerThread));

        activeThreads = threadCount;

        String msg = "目标:" + targetCps + "次/秒, 线程:" + threadCount + ", 间隔:" + intervalPerThread + "ms";
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();

        updateClickingStatus(true);
        updateActualFrequencyDisplay();

        for (int i = 0; i < threadCount; i++) {
            startClickThread(i, intervalPerThread);
        }

        startFrequencyStats();
    }

    private void startClickThread(final int threadId, final int intervalMs) {
        if (!isRunning) return;

        long startDelay = threadId * (intervalMs / Math.max(1, activeThreads));

        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isRunning) return;

                int currentCount = continuousClickCount.get();
                if (executeCount > 0 && currentCount >= executeCount) {
                    return;
                }

                performOneClick();

                int actualInterval = intervalMs;
                if (clickIntervalVariance > 0) {
                    actualInterval = intervalMs + random.nextInt(clickIntervalVariance * 2 + 1) - clickIntervalVariance;
                }
                actualInterval = Math.max(20, Math.min(500, actualInterval));

                if (isRunning) {
                    mainHandler.postDelayed(this, actualInterval);
                }
            }
        }, startDelay);
    }

    private void performOneClick() {
        if (!isRunning) return;

        int offsetX = randomOffset > 0 ? random.nextInt(randomOffset * 2 + 1) - randomOffset : 0;
        int offsetY = randomOffset > 0 ? random.nextInt(randomOffset * 2 + 1) - randomOffset : 0;
        int finalX = clickPoint.x + offsetX + manualOffsetX;
        int finalY = clickPoint.y + offsetY + manualOffsetY;

        int actualDuration = touchDuration;
        if (touchDurationVariance > 0) {
            actualDuration = touchDuration + random.nextInt(touchDurationVariance * 2 + 1) - touchDurationVariance;
        }
        actualDuration = Math.max(30, Math.min(80, actualDuration));

        performClick(finalX, finalY, actualDuration, () -> {
            continuousClickCount.incrementAndGet();
            statsClickCount++;
            updateProgress(continuousClickCount.get(), executeCount);

            if (executeCount > 0 && continuousClickCount.get() >= executeCount) {
                stopContinuousClick();
                mainHandler.post(() -> Toast.makeText(AutoClickService.this, "已完成" + executeCount + "次", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void startFrequencyStats() {
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isRunning) return;
                long now = System.currentTimeMillis();
                if (now - lastStatsTime >= 1000) {
                    actualCps = statsClickCount;
                    statsClickCount = 0;
                    lastStatsTime = now;
                    updateActualFrequencyDisplay();
                }
                mainHandler.postDelayed(this, 500);
            }
        }, 500);
    }

    private void stopContinuousClick() {
        isRunning = false;
        isContinuousClicking.set(false);
        activeThreads = 0;
        mainHandler.removeCallbacksAndMessages(null);
        updateActualFrequencyDisplay();
        Toast.makeText(this, "已停止 | 共" + continuousClickCount.get() + "次", Toast.LENGTH_SHORT).show();
        updateClickingStatus(false);

        // 停止点击后，解锁瞄准器，恢复可拖动
        unlockIndicator();
    }

    // ==================== 多点循环点击 ====================

    private void startGroupLoop(int groupIndex) {
        if (isGroupLoopRunning) {
            stopGroupLoop();
            return;
        }

        // 检查无障碍服务是否正常运行
        if (!isAccessibilityServiceEnabled()) {
            //Toast.makeText(this, "无障碍服务未正确开启，请先设置", Toast.LENGTH_LONG).show();
            guideToAccessibilitySettings();
            return;
        }

        // 开始循环点击时，锁定瞄准器
        lockIndicator();

        ClickGroup group = groupManager.getGroup(groupIndex);
        if (group == null || group.getPoints().isEmpty()) {
            Toast.makeText(this, "组不存在或没有坐标点", Toast.LENGTH_SHORT).show();
            unlockIndicator();
            return;
        }

        if (isContinuousClicking.get()) {
            stopContinuousClick();
        }

        isGroupLoopRunning = true;
        currentGroupPointIndex = 0;
        currentLoopGroup = group;

        String msg = "开始循环: " + group.getName() + " (" + group.getPointCount() + "个点)";
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();

        updateClickingStatus(true);
        updateLoopButton(true);
        updateGroupProgress(0, group.getPointCount());
        updateSequenceInfo("循环中");
        executeGroupPoint();
    }

    private void updateLoopButton(boolean isRunning) {
        if (floatingView != null) {
            Button btnStartGroup = floatingView.findViewById(R.id.btn_start_group);
            if (btnStartGroup != null) {
                if (isRunning) {
                    btnStartGroup.setText("停止循环");
                    btnStartGroup.setBackgroundResource(R.drawable.button_bg_red);
                } else {
                    btnStartGroup.setText("循环");
                    btnStartGroup.setBackgroundResource(R.drawable.button_bg_purple);
                }
            }
        }
    }

    private void updateSequenceInfo(String text) {
        if (floatingView != null) {
            TextView tv = floatingView.findViewById(R.id.tv_sequence_info);
            if (tv != null) {
                tv.setText(text);
            }
        }
    }

    private void startCountdown(int totalSeconds) {
        final int[] remaining = {totalSeconds};
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (!isGroupLoopRunning || remaining[0] <= 0) {
                    return;
                }
                updateSequenceInfo("下一轮: " + remaining[0] + "s");
                remaining[0]--;
                mainHandler.postDelayed(this, 1000);
            }
        });
    }

    private void executeGroupPoint() {
        if (!isGroupLoopRunning || currentLoopGroup == null) return;

        List<ClickPoint> points = currentLoopGroup.getPoints();
        if (currentGroupPointIndex >= points.size()) {
            int loopIntervalSec = currentLoopGroup.getLoopInterval();
            if (loopIntervalSec > 0) {
                startCountdown(loopIntervalSec);
                mainHandler.postDelayed(() -> {
                    if (isGroupLoopRunning) {
                        currentGroupPointIndex = 0;
                        updateSequenceInfo("循环中");
                        executeGroupPoint();
                    }
                }, loopIntervalSec * 1000L);
            } else {
                currentGroupPointIndex = 0;
                executeGroupPoint();
            }
            return;
        }

        ClickPoint point = points.get(currentGroupPointIndex);

        int offsetX = randomOffset > 0 ? random.nextInt(randomOffset * 2 + 1) - randomOffset : 0;
        int offsetY = randomOffset > 0 ? random.nextInt(randomOffset * 2 + 1) - randomOffset : 0;
        int finalX = point.getX() + offsetX + manualOffsetX;
        int finalY = point.getY() + offsetY + manualOffsetY;

        int duration = touchDuration;
        if (touchDurationVariance > 0) {
            duration = touchDuration + random.nextInt(touchDurationVariance * 2 + 1) - touchDurationVariance;
        }
        duration = Math.max(30, Math.min(80, duration));

        performClick(finalX, finalY, duration, () -> {
            currentGroupPointIndex++;
            updateGroupProgress(currentGroupPointIndex, currentLoopGroup.getPointCount());

            int delay = point.getDelayMs();
            mainHandler.postDelayed(this::executeGroupPoint, delay);
        });
    }

    private void updateGroupProgress(int current, int total) {
        if (floatingView != null) {
            TextView tvProgress = floatingView.findViewById(R.id.tv_progress);
            if (tvProgress != null) {
                if (currentLoopGroup != null) {
                    tvProgress.setText(currentLoopGroup.getName() + ": " + current + "/" + total);
                } else {
                    tvProgress.setText(current + "/" + total);
                }
            }
        }
    }

    private void stopGroupLoop() {
        isGroupLoopRunning = false;
        currentLoopGroup = null;
        mainHandler.removeCallbacksAndMessages(null);
        Toast.makeText(this, "已停止循环点击", Toast.LENGTH_SHORT).show();
        updateClickingStatus(false);
        updateLoopButton(false);
        updateProgress(0, 0);
        updateStatusDisplay();

        // 停止循环后，解锁瞄准器，恢复可拖动
        unlockIndicator();
    }

    // ==================== 通用方法 ====================

    private void performClick(int x, int y, int duration, Runnable onComplete) {
        Path clickPath = new Path();
        clickPath.moveTo(x, y);

        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        GestureDescription.StrokeDescription clickStroke =
                new GestureDescription.StrokeDescription(clickPath, 0, duration);
        gestureBuilder.addStroke(clickStroke);

        dispatchGesture(gestureBuilder.build(), new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                if (onComplete != null) onComplete.run();
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                if (onComplete != null) onComplete.run();
            }
        }, null);
    }

    private void updateProgress(int current, int total) {
        if (floatingView != null) {
            TextView tvProgress = floatingView.findViewById(R.id.tv_progress);
            if (tvProgress != null) {
                if (total > 0) {
                    tvProgress.setText(current + "/" + total);
                } else {
                    tvProgress.setText(String.valueOf(current));
                }
            }
        }
    }

    private void updateClickingStatus(boolean isRunning) {
        if (floatingView != null) {
            Button btnStart = floatingView.findViewById(R.id.btn_start);
            if (btnStart != null) {
                if (isRunning) {
                    btnStart.setText("停止");
                    btnStart.setBackgroundColor(0xFFFF4444);
                } else {
                    btnStart.setText("开始");
                    btnStart.setBackgroundColor(0xFF2196F3);
                }
            }
        }
    }

    private void updateActualFrequencyDisplay() {
        if (floatingView != null) {
            TextView tvSequenceInfo = floatingView.findViewById(R.id.tv_sequence_info);
            if (tvSequenceInfo != null) {
                if (isRunning && actualCps > 0) {
                    tvSequenceInfo.setText("实际:" + actualCps + "/秒");
                } else {
                    tvSequenceInfo.setText("目标:" + targetCps + "/秒");
                }
            }
        }
    }

    private void updateStatusDisplay() {
        if (floatingView != null) {
            TextView tvSequenceInfo = floatingView.findViewById(R.id.tv_sequence_info);
            if (tvSequenceInfo != null) {
                tvSequenceInfo.setText("目标:" + targetCps + "/秒");
            }

            TextView tvProgress = floatingView.findViewById(R.id.tv_progress);
            if (tvProgress != null) {
                if (executeCount > 0) {
                    tvProgress.setText("0/" + executeCount);
                } else {
                    tvProgress.setText("0");
                }
            }
        }
    }

    private void showTemporaryMessage(String msg) {
        if (floatingView != null) {
            final TextView tvTemp = floatingView.findViewById(R.id.tv_temp_message);
            if (tvTemp != null) {
                tvTemp.setText(msg);
                tvTemp.setVisibility(View.VISIBLE);
                mainHandler.postDelayed(() -> {
                    if (tvTemp != null) tvTemp.setVisibility(View.GONE);
                }, 1000);
            }
        }
    }

    private void createClickIndicator() {
        clickIndicator = new View(this);
        clickIndicator.setBackgroundResource(R.drawable.click_indicator);

        int layoutType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ?
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY :
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;

        // 初始状态：可拖动（不设置 NOT_TOUCHABLE）
        indicatorParams = new WindowManager.LayoutParams(
                indicatorSize, indicatorSize,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );

        indicatorParams.gravity = Gravity.TOP | Gravity.START;
        indicatorParams.x = clickPoint.x - indicatorSize / 2;
        indicatorParams.y = clickPoint.y - indicatorSize / 2;

        setupIndicatorDragListener();
        windowManager.addView(clickIndicator, indicatorParams);
    }

    private void setupIndicatorDragListener() {
        final float[] startX = new float[1];
        final float[] startY = new float[1];
        final int[] startLeft = new int[1];
        final int[] startTop = new int[1];

        clickIndicator.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX[0] = event.getRawX();
                    startY[0] = event.getRawY();
                    startLeft[0] = indicatorParams.x;
                    startTop[0] = indicatorParams.y;
                    return true;

                case MotionEvent.ACTION_MOVE:
                    float deltaX = event.getRawX() - startX[0];
                    float deltaY = event.getRawY() - startY[0];

                    int newX = startLeft[0] + (int) deltaX;
                    int newY = startTop[0] + (int) deltaY;

                    indicatorParams.x = newX;
                    indicatorParams.y = newY;
                    windowManager.updateViewLayout(clickIndicator, indicatorParams);

                    clickPoint.x = newX + indicatorSize / 2;
                    clickPoint.y = newY + indicatorSize / 2;

                    prefs.edit()
                            .putInt("click_x", clickPoint.x)
                            .putInt("click_y", clickPoint.y)
                            .apply();

                    showTemporaryMessage(clickPoint.x + "," + clickPoint.y);
                    return true;

                case MotionEvent.ACTION_UP:
                    return true;
            }
            return false;
        });
    }

    private void setupDragListener(View view) {
        final float[] initialTouchX = new float[1];
        final float[] initialTouchY = new float[1];
        final int[] initialX = new int[1];
        final int[] initialY = new int[1];

        view.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    initialTouchX[0] = event.getRawX();
                    initialTouchY[0] = event.getRawY();
                    initialX[0] = floatingParams.x;
                    initialY[0] = floatingParams.y;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int newX = initialX[0] + (int) (event.getRawX() - initialTouchX[0]);
                    int newY = initialY[0] + (int) (event.getRawY() - initialTouchY[0]);
                    floatingParams.x = newX;
                    floatingParams.y = newY;
                    windowManager.updateViewLayout(floatingView, floatingParams);
                    return true;
                case MotionEvent.ACTION_UP:
                    prefs.edit()
                            .putInt("floating_x", floatingParams.x)
                            .putInt("floating_y", floatingParams.y)
                            .apply();
                    return true;
            }
            return false;
        });
    }

    private void openSettings() {
        Intent intent = new Intent(this, AutoClickSettingsActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    private void closeFloatingControl() {
        if (isContinuousClicking.get()) {
            stopContinuousClick();
        }
        if (isGroupLoopRunning) {
            stopGroupLoop();
        }
        if (isRecordMode) {
            exitRecordMode();
        }

        if (floatingView != null && windowManager != null) {
            windowManager.removeView(floatingView);
            floatingView = null;
        }
        if (clickIndicator != null && windowManager != null) {
            windowManager.removeView(clickIndicator);
            clickIndicator = null;
        }
        // 不调用 stopSelf()，只隐藏悬浮窗，保持服务存活以便下次快速打开
    }

    /**
     * 重新显示悬浮窗（服务已运行时调用）
     */
    public void showFloatingControl() {
        if (floatingView != null || windowManager == null) return;

        LayoutInflater inflater = LayoutInflater.from(this);
        floatingView = inflater.inflate(R.layout.floating_auto_click, null);

        int layoutType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ?
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY :
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;

        floatingParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );

        floatingParams.gravity = Gravity.TOP | Gravity.START;
        floatingParams.x = prefs.getInt("floating_x", 100);
        floatingParams.y = prefs.getInt("floating_y", 300);

        setupFloatingButtons();
        setupDragListener(floatingView);
        initGroupSpinner();
        updateStatusDisplay();

        windowManager.addView(floatingView, floatingParams);

        // 重建瞄准器
        if (clickIndicator == null) {
            createClickIndicator();
        }
    }

    // ==================== 无障碍服务检查方法 ====================

    /**
     * 检查无障碍服务是否已正确开启
     */
    private boolean isAccessibilityServiceEnabled() {
        try {
            String serviceName = getPackageName() + "/" + AutoClickService.class.getCanonicalName();
            String enabledServices = android.provider.Settings.Secure.getString(
                    getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            );
            return enabledServices != null && enabledServices.contains(serviceName);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 引导用户去无障碍设置页面
     */
    private void guideToAccessibilitySettings() {
        Intent intent = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        //Toast.makeText(this, "请在无障碍列表中找到 \"" + getString(R.string.app_name) + "\" 并开启服务", Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        android.util.Log.d(TAG, "Accessibility service connected successfully");

        // 初始化跳过广告辅助
        adSkipHelper = new AdSkipHelper(this, isContinuousClicking,
                this::stopContinuousClick, this::stopGroupLoop);

        // 注册模拟位置广播监听（优先级管理）
        BroadcastReceiver locationReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if ("com.zcshou.gogogo.START_MOCK_LOCATION".equals(action)) {
                    if (adSkipHelper != null) adSkipHelper.onLocationStarted();
                } else if ("com.zcshou.gogogo.STOP_MOCK_LOCATION".equals(action)) {
                    if (adSkipHelper != null) adSkipHelper.onLocationStopped();
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction("com.zcshou.gogogo.START_MOCK_LOCATION");
        filter.addAction("com.zcshou.gogogo.STOP_MOCK_LOCATION");
        registerReceiver(locationReceiver, filter);

        // 注册跳过广告手动开关广播
        BroadcastReceiver skipToggleReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (adSkipHelper != null) {
                    adSkipHelper.setEnabled(intent.getBooleanExtra("skip_ad_enabled", true));
                }
            }
        };
        registerReceiver(skipToggleReceiver,
                new IntentFilter("com.zcshou.SKIP_AD_TOGGLE"));
    }

    public static AutoClickService getInstance() {
        return instance;
    }

    public boolean isClicking() {
        return isContinuousClicking.get();
    }

    public Point getClickPosition() {
        return clickPoint;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (adSkipHelper != null) {
            adSkipHelper.onAccessibilityEvent(event);
        }
    }

    @Override
    public void onInterrupt() {
        stopContinuousClick();
        stopGroupLoop();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (settingsReceiver != null) {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(settingsReceiver);
        }
        if (sizeChangeReceiver != null) {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(sizeChangeReceiver);
        }
        if (groupReceiver != null) {
            unregisterReceiver(groupReceiver);
        }
        instance = null;
        if (overlay != null) overlay.removeAll();
    }
}