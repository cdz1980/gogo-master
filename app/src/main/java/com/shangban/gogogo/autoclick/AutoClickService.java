package com.shangban.gogogo.autoclick;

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

import com.elvishew.xlog.XLog;
import com.shangban.gogogo.MainActivity;
import com.shangban.gogogo.R;
import com.shangban.gogogo.utils.GoUtils;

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
    private AdSkipRules adSkipRules;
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
                if (AutoClickConstants.ACTION_SETTINGS_CHANGED.equals(intent.getAction())) {
                    loadSettings();
                    updateStatusDisplay();
                    rebuildIndicator();
                    Toast.makeText(AutoClickService.this, "设置已更新", Toast.LENGTH_SHORT).show();
                }
            }
        };
        IntentFilter filter = new IntentFilter(AutoClickConstants.ACTION_SETTINGS_CHANGED);
        LocalBroadcastManager.getInstance(this).registerReceiver(settingsReceiver, filter);
    }

    private void registerSizeChangeReceiver() {
        sizeChangeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (AutoClickConstants.ACTION_INDICATOR_SIZE_CHANGED.equals(intent.getAction())) {
                    int newSize = intent.getIntExtra("indicator_size", indicatorSize);
                    if (newSize != indicatorSize && newSize >= 50 && newSize <= 150) {
                        indicatorSize = newSize;
                        rebuildIndicator();
                    }
                }
            }
        };
        IntentFilter filter = new IntentFilter(AutoClickConstants.ACTION_INDICATOR_SIZE_CHANGED);
        LocalBroadcastManager.getInstance(this).registerReceiver(sizeChangeReceiver, filter);
    }

    private void registerGroupReceiver() {
        groupReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (AutoClickConstants.ACTION_START_GROUP_LOOP.equals(action)) {
                    int groupIndex = intent.getIntExtra("group_index", -1);
                    if (groupIndex >= 0) {
                        startGroupLoop(groupIndex);
                    }
                } else if (AutoClickConstants.ACTION_GROUPS_UPDATED.equals(action)) {
                    groupManager.reload();
                    updateGroupSpinner();
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(AutoClickConstants.ACTION_START_GROUP_LOOP);
        filter.addAction(AutoClickConstants.ACTION_GROUPS_UPDATED);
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

    // 构建并挂载悬浮窗（消除 createFloatingControl 与 showFloatingControl 的重复 inflate/setup）
    private void inflateAndSetupFloating() {
        floatingView = LayoutInflater.from(this).inflate(R.layout.floating_auto_click, null);
        floatingParams = buildFloatingParams();
        setupFloatingButtons();
        setupDragListener(floatingView);
        initGroupSpinner();
        updateStatusDisplay();
        windowManager.addView(floatingView, floatingParams);
    }

    private void createFloatingControl() {
        inflateAndSetupFloating();
    }

    // 统一构建悬浮窗布局参数（消除 createFloatingControl 与 showFloatingControl 的重复，并修正 layoutType 死代码）
    private WindowManager.LayoutParams buildFloatingParams() {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = prefs.getInt("floating_x", 100);
        params.y = prefs.getInt("floating_y", 300);
        return params;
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

        // ===== 记录跳过按钮 =====
        Button btnRecordSkip = floatingView.findViewById(R.id.btn_record_skip);
        if (btnRecordSkip != null) {
            btnRecordSkip.setOnClickListener(v -> {
                if (isSkipRecordMode) {
                    // 第二次点击：保存当前瞄准器位置
                    saveSkipPosition();
                } else {
                    // 第一次点击：进入记录模式
                    enterSkipRecordMode();
                }
            });
        }
    }

    // ===== 跳过位置记录 =====

    private boolean isSkipRecordMode = false;

    private void enterSkipRecordMode() {
        isSkipRecordMode = true;
        // 显示瞄准器并解锁
        if (clickIndicator != null) {
            clickIndicator.setVisibility(View.VISIBLE);
            unlockIndicator();
        }
        Button btnRecordSkip = floatingView.findViewById(R.id.btn_record_skip);
        if (btnRecordSkip != null) {
            btnRecordSkip.setText("确认保存");
        }
        showTemporaryMessage("将瞄准器拖到跳过按钮上，点'确认保存'");
        Toast.makeText(this, "将瞄准器移到跳过按钮位置，然后点'确认保存'", Toast.LENGTH_LONG).show();
    }

    private void saveSkipPosition() {
        isSkipRecordMode = false;
        // 恢复按钮文字
        Button btnRecordSkip = floatingView.findViewById(R.id.btn_record_skip);
        if (btnRecordSkip != null) {
            btnRecordSkip.setText("记录跳过");
        }
        // 锁定瞄准器
        lockIndicator();
        // 获取当前瞄准器位置
        int x = clickPoint.x;
        int y = clickPoint.y;
        // 取当前前台 App 包名（从 AdSkipHelper 获取最近处理过的包）
        String pkg = "";
        if (adSkipHelper != null) {
            pkg = adSkipHelper.getLastProcessedPackage();
        }
        if (pkg == null || pkg.isEmpty()) {
            showTemporaryMessage("未检测到前台 App，请在目标 App 打开后再试");
            Toast.makeText(this, "未检测到前台 App", Toast.LENGTH_SHORT).show();
            return;
        }
        // 保存到规则
        if (adSkipRules != null) {
            adSkipRules.saveSkipPosition(pkg, x, y);
            showTemporaryMessage("已保存 " + pkg + " 跳过位置 (" + x + "," + y + ")");
            Toast.makeText(this, "已保存 " + pkg + " 跳过位置", Toast.LENGTH_SHORT).show();
            XLog.i("AutoClickService: saved skip position for " + pkg + " = (" + x + "," + y + ")");
        }
    }

    // 设置瞄准器是否可触摸（锁定=不可触摸，解锁=可触摸），消除 lock/unlock 的重复 flags 设置
    private void setIndicatorTouchable(boolean touchable) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (!touchable) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        indicatorParams.flags = flags;
        windowManager.updateViewLayout(clickIndicator, indicatorParams);
    }

    // 锁定瞄准器（开始点击时调用）
    private void lockIndicator() {
        setIndicatorTouchable(false);
    }

    // 解锁瞄准器（停止点击时调用）
    private void unlockIndicator() {
        setIndicatorTouchable(true);
    }

    private void enterRecordMode() {
        // 检查无障碍服务是否正常运行
        if (!GoUtils.isAccessibilityServiceEnabled(this, AutoClickService.class)) {
            //Toast.makeText(this, "无障碍服务未正确开启，请先设置", Toast.LENGTH_LONG).show();
            GoUtils.openAccessibilitySettings(this);
            return;
        }

        isRecordMode = true;
        recordingPoints.clear();

        applyRecordModeButtonVisibility(true);

        // 录制模式下确保瞄准器可拖动
        unlockIndicator();

        // 撤销按钮事件
        Button btnUndoPoint = floatingView.findViewById(R.id.btn_undo_point);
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

        applyRecordModeButtonVisibility(false);

        // 退出录制后，根据是否在点击决定锁定还是解锁
        if (!isContinuousClicking.get() && !isGroupLoopRunning) {
            unlockIndicator();
        }
    }

    // 录制模式进入/退出时统一切换浮窗按钮显隐（合并 enter/exit 的镜像逻辑）
    private void applyRecordModeButtonVisibility(boolean entering) {
        Button btnRecordMode = floatingView.findViewById(R.id.btn_record_mode);
        Button btnRecordPoint = floatingView.findViewById(R.id.btn_record_point);
        Button btnUndoPoint = floatingView.findViewById(R.id.btn_undo_point);
        Button btnFinishRecord = floatingView.findViewById(R.id.btn_finish_record);
        Button btnStart = floatingView.findViewById(R.id.btn_start);
        Button btnStartGroup = floatingView.findViewById(R.id.btn_start_group);
        Button btnSettings = floatingView.findViewById(R.id.btn_settings);
        TextView tvRecordCount = floatingView.findViewById(R.id.tv_record_count);

        if (btnRecordMode != null) btnRecordMode.setVisibility(entering ? View.GONE : View.VISIBLE);
        if (btnRecordPoint != null) btnRecordPoint.setVisibility(entering ? View.VISIBLE : View.GONE);
        if (btnUndoPoint != null) btnUndoPoint.setVisibility(entering ? View.VISIBLE : View.GONE);
        if (btnFinishRecord != null) btnFinishRecord.setVisibility(entering ? View.VISIBLE : View.GONE);
        if (btnStart != null) btnStart.setVisibility(entering ? View.GONE : View.VISIBLE);
        if (btnStartGroup != null) btnStartGroup.setVisibility(entering ? View.GONE : View.VISIBLE);
        if (btnSettings != null) btnSettings.setVisibility(entering ? View.GONE : View.VISIBLE);
        if (tvRecordCount != null) {
            tvRecordCount.setVisibility(entering ? View.VISIBLE : View.GONE);
            if (entering) tvRecordCount.setText("已记录: 0 个点");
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

            Intent intent = new Intent(AutoClickConstants.ACTION_GROUPS_UPDATED);
            sendBroadcast(intent);

            Toast.makeText(this, "组 \"" + name + "\" 已保存，共 " + recordingPoints.size() + " 个坐标点", Toast.LENGTH_LONG).show();
            recordingPoints.clear();
        });

        builder.setNegativeButton("取消", (dialog, which) -> {
            recordingPoints.clear();
        });

        android.app.AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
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
            dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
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
        if (!GoUtils.isAccessibilityServiceEnabled(this, AutoClickService.class)) {
            //Toast.makeText(this, "无障碍服务未正确开启，请先设置", Toast.LENGTH_LONG).show();
            GoUtils.openAccessibilitySettings(this);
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

        performClickAt(clickPoint.x, clickPoint.y, () -> {
            continuousClickCount.incrementAndGet();
            statsClickCount++;
            updateProgress(continuousClickCount.get(), executeCount);

            if (executeCount > 0 && continuousClickCount.get() >= executeCount) {
                stopContinuousClick();
                mainHandler.post(() -> Toast.makeText(AutoClickService.this, "已完成" + executeCount + "次", Toast.LENGTH_SHORT).show());
            }
        });
    }

    // 生成一次随机点击偏移（范围 [-randomOffset, randomOffset]），消除多处重复计算
    private int nextRandomOffset() {
        return randomOffset > 0 ? random.nextInt(randomOffset * 2 + 1) - randomOffset : 0;
    }

    // 计算本次触摸时长：叠加随机方差后钳制到 [30, 80] ms，消除多处重复计算
    private int computeTouchDuration() {
        int duration = touchDuration;
        if (touchDurationVariance > 0) {
            duration = touchDuration + random.nextInt(touchDurationVariance * 2 + 1) - touchDurationVariance;
        }
        return Math.max(30, Math.min(80, duration));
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
        if (!GoUtils.isAccessibilityServiceEnabled(this, AutoClickService.class)) {
            //Toast.makeText(this, "无障碍服务未正确开启，请先设置", Toast.LENGTH_LONG).show();
            GoUtils.openAccessibilitySettings(this);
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
        updateProgress(0, group.getPointCount());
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

        performClickAt(point.getX(), point.getY(), () -> {
            currentGroupPointIndex++;
            updateProgress(currentGroupPointIndex, currentLoopGroup.getPointCount());

            int delay = point.getDelayMs();
            mainHandler.postDelayed(this::executeGroupPoint, delay);
        });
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

    // 计算带随机/手动偏移后的坐标并点击（消除 performOneClick 与 executeGroupPoint 的重复）
    private void performClickAt(int baseX, int baseY, Runnable onComplete) {
        int finalX = baseX + nextRandomOffset() + manualOffsetX;
        int finalY = baseY + nextRandomOffset() + manualOffsetY;
        performClick(finalX, finalY, computeTouchDuration(), onComplete);
    }

    private void setProgressText(String text) {
        if (floatingView == null) return;
        TextView tvProgress = floatingView.findViewById(R.id.tv_progress);
        if (tvProgress != null) {
            tvProgress.setText(text);
        }
    }

    // 统一更新进度文本（合并原 updateGroupProgress：组循环时自动加组名前缀）
    private void updateProgress(int current, int total) {
        String prefix = (currentLoopGroup != null) ? currentLoopGroup.getName() + ": " : "";
        String text = total > 0 ? (current + "/" + total) : String.valueOf(current);
        setProgressText(prefix + text);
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
        if (isRunning && actualCps > 0) {
            updateSequenceInfo("实际:" + actualCps + "/秒");
        } else {
            updateSequenceInfo("目标:" + targetCps + "/秒");
        }
    }

    private void updateStatusDisplay() {
        updateSequenceInfo("目标:" + targetCps + "/秒");
        setProgressText(executeCount > 0 ? "0/" + executeCount : "0");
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

        int layoutType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;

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

        inflateAndSetupFloating();

        // 重建瞄准器
        if (clickIndicator == null) {
            createClickIndicator();
        }
    }





    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        android.util.Log.d(TAG, "Accessibility service connected successfully");

        // 初始化跳过广告规则与辅助
        adSkipRules = new AdSkipRules(this);
        adSkipHelper = new AdSkipHelper(this, isContinuousClicking,
                this::stopContinuousClick, this::stopGroupLoop, adSkipRules);

        // 注册模拟位置广播监听（优先级管理）
        BroadcastReceiver locationReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (MainActivity.ACTION_START_MOCK_LOCATION.equals(action)) {
                    if (adSkipHelper != null) adSkipHelper.onLocationStarted();
                } else if (MainActivity.ACTION_STOP_MOCK_LOCATION.equals(action)) {
                    if (adSkipHelper != null) adSkipHelper.onLocationStopped();
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(MainActivity.ACTION_START_MOCK_LOCATION);
        filter.addAction(MainActivity.ACTION_STOP_MOCK_LOCATION);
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
                new IntentFilter(AutoClickConstants.ACTION_SKIP_AD_TOGGLE));
    }

    public static AutoClickService getInstance() {
        return instance;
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
        if (adSkipHelper != null) adSkipHelper.release();
        if (overlay != null) overlay.removeAll();
    }
}