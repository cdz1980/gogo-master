package com.shangban.gogogo.autoclick;

import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;

import com.shangban.gogogo.R;

import java.util.List;

/**
 * 自动点击浮窗 UI 管理
 * 直接操作 AutoClickService 的同包可见字段
 */
public class FloatingOverlay {

    private final AutoClickService service;
    private final WindowManager windowManager;
    private final SharedPreferences prefs;

    public FloatingOverlay(AutoClickService service) {
        this.service = service;
        this.windowManager = service.windowManager;
        this.prefs = service.prefs;
    }

    public void createFloatingControl() {
        service.floatingView = LayoutInflater.from(service)
                .inflate(R.layout.floating_auto_click, null);

        int layoutType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;

        service.floatingParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );

        service.floatingParams.gravity = Gravity.TOP | Gravity.START;
        service.floatingParams.x = prefs.getInt("floating_x", 100);
        service.floatingParams.y = prefs.getInt("floating_y", 300);

        windowManager.addView(service.floatingView, service.floatingParams);
    }

    public void createClickIndicator() {
        service.clickIndicator = new View(service);
        service.clickIndicator.setBackgroundResource(R.drawable.click_indicator);

        int size = prefs.getInt("indicator_size", 80);
        service.indicatorParams = new WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );

        service.indicatorParams.gravity = Gravity.TOP | Gravity.START;
        service.indicatorParams.x = prefs.getInt("click_x", 500) - size / 2;
        service.indicatorParams.y = prefs.getInt("click_y", 1000) - size / 2;

        windowManager.addView(service.clickIndicator, service.indicatorParams);
    }

    public void setupDragListener(View view) {
        final int[] ix = new int[1], iy = new int[1];
        final float[] tx = new float[1], ty = new float[1];

        view.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    ix[0] = service.floatingParams.x;
                    iy[0] = service.floatingParams.y;
                    tx[0] = event.getRawX();
                    ty[0] = event.getRawY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    service.floatingParams.x = ix[0] + (int) (event.getRawX() - tx[0]);
                    service.floatingParams.y = iy[0] + (int) (event.getRawY() - ty[0]);
                    windowManager.updateViewLayout(service.floatingView, service.floatingParams);
                    return true;
            }
            return false;
        });
    }

    public void removeAll() {
        if (service.floatingView != null) {
            windowManager.removeView(service.floatingView);
            service.floatingView = null;
        }
        if (service.clickIndicator != null) {
            windowManager.removeView(service.clickIndicator);
            service.clickIndicator = null;
        }
    }

    // ==================== 更新方法 ====================

    public void updateStatusDisplay(String text) {
        if (service.floatingView == null) return;
        TextView tv = service.floatingView.findViewById(R.id.tv_sequence_info);
        if (tv != null) tv.setText(text);
    }

    public void updateLoopButton(boolean running) {
        if (service.floatingView == null) return;
        Button btn = service.floatingView.findViewById(R.id.btn_start_group);
        if (btn != null) btn.setText(running ? "停止循环" : "开始循环");
    }

    public void updateClickingStatus(boolean running) {
        if (service.floatingView == null) return;
        Button btn = service.floatingView.findViewById(R.id.btn_start);
        if (btn != null) btn.setText(running ? "停止点击" : "开始点击");

        if (service.indicatorParams != null && service.clickIndicator != null) {
            service.indicatorParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | (running ? WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE : 0)
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            windowManager.updateViewLayout(service.clickIndicator, service.indicatorParams);
        }
    }

    public void initGroupSpinner() {
        if (service.floatingView != null)
            service.spinnerGroup = service.floatingView.findViewById(R.id.spinner_group);
    }

    public void updateGroupSpinner() {
        Spinner spinner = service.spinnerGroup;
        if (spinner == null) return;
        List<ClickGroup> groups = service.groupManager.getAllGroups();
        service.groupNames.clear();
        service.groupIndexList.clear();
        for (int i = 0; i < groups.size(); i++) {
            ClickGroup g = groups.get(i);
            service.groupNames.add(g.getName() + " (" + g.getPointCount() + "点)");
            service.groupIndexList.add(i);
        }
        if (service.groupNames.isEmpty()) {
            service.groupNames.add("无组，请先创建");
            service.groupIndexList.add(-1);
        }
        service.groupAdapter = new ArrayAdapter<>(service,
                android.R.layout.simple_spinner_item, service.groupNames);
        service.groupAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(service.groupAdapter);
    }
}
