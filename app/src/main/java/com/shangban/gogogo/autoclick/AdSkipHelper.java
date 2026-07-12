package com.shangban.gogogo.autoclick;
import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import com.elvishew.xlog.XLog;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 跳过广告辅助类
 * 独立于 AutoClickService，管理开屏广告的自动跳过逻辑。
 * 由 AutoClickService 调用，通过 canSkip() 判断是否可执行。
 */
public class AdSkipHelper {

    private final AccessibilityService service;
    private final AtomicBoolean clickActive; // 引用 AutoClickService 的连点状态
    private final Runnable stopClick;        // 模拟位置启动时停止连点
    private final Runnable stopGroup;        // 模拟位置启动时停止群组

    private boolean enabled = true;
    private volatile boolean locationActive = false;
    private volatile boolean skipFound = false;
    private final Handler handler;

    public AdSkipHelper(AccessibilityService service,
                        AtomicBoolean clickActive,
                        Runnable stopClick,
                        Runnable stopGroup) {
        this.service = service;
        this.clickActive = clickActive;
        this.stopClick = stopClick;
        this.stopGroup = stopGroup;
        handler = new Handler(Looper.getMainLooper());
    }

    // ==================== 外部控制 ====================

    /** 用户开关：是否启用跳过广告 */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** 模拟位置状态（优先级最高） */
    public void setLocationActive(boolean active) {
        this.locationActive = active;
    }

    /** 模拟位置启动时，需要同时停止连点 */
    public void onLocationStarted() {
        locationActive = true;
        if (clickActive.get()) {
            if (stopClick != null) stopClick.run();
        }
        if (stopGroup != null) stopGroup.run();
    }

    public void onLocationStopped() {
        locationActive = false;
    }

    /** Service 销毁时清理 handler 回调，避免残留 post 到已销毁的 Service */
    public void release() {
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
    }

    // ==================== 优先级检查 ====================

    /** 检查当前是否可以执行跳过广告 */
    public boolean canSkip() {
        return enabled && !locationActive && !clickActive.get();
    }

    // ==================== 入口：由 AutoClickService.onAccessibilityEvent 调用 ====================

    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!canSkip()) return;

        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return;
        }

        handler.removeCallbacksAndMessages(null);
        trySkipWithRetry(1);
    }

    // ==================== 跳过检测（多次重试） ====================

    private void trySkipWithRetry(final int attempt) {
        if (attempt > 6) return;

        try {
            AccessibilityNodeInfo root = service.getRootInActiveWindow();
            if (root == null) {
                handler.postDelayed(() -> trySkipWithRetry(attempt + 1), 1000);
                return;
            }

            boolean found = false;

            String[] targets = {"跳过", "关闭", "知道了", "不再关注", "x", "×", "忽略"};
            for (String text : targets) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(text);
                for (AccessibilityNodeInfo node : nodes) {
                    if (tryClickNode(node)) {
                        found = true;
                        break;
                    }
                    try { node.recycle(); } catch (Exception ignored) {}
                }
                if (found) break;
            }

            if (!found) {
                findAndClickSkip(root);
                if (skipFound) found = true;
            }

            try { root.recycle(); } catch (Exception ignored) {}

            if (found) return;

            handler.postDelayed(() -> trySkipWithRetry(attempt + 1), 1000);
        } catch (Exception e) {
            XLog.w("AdSkipHelper: skip detect error, retry", e);
            handler.postDelayed(() -> trySkipWithRetry(attempt + 1), 1000);
        }
    }

    private boolean isSkipKeyword(String lower) {
        return lower.contains("跳过") || lower.contains("关闭")
                || lower.contains("skip") || lower.contains("close");
    }

    // ==================== 节点点击 ====================

    private boolean tryClickNode(AccessibilityNodeInfo node) {
        if (node == null) return false;
        try {
            if (node.isVisibleToUser() && node.isClickable()) {
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            AccessibilityNodeInfo parent = node.getParent();
            if (parent != null && parent.isVisibleToUser() && parent.isClickable()) {
                boolean ok = parent.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                parent.recycle();
                return ok;
            }
            if (parent != null) parent.recycle();
        } catch (Exception ignored) {}
        return false;
    }

    // ==================== 全树遍历兜底 ====================

    private void findAndClickSkip(AccessibilityNodeInfo node) {
        skipFound = false;
        try { findAndClickSkip(node, 0); } catch (Exception ignored) {}
    }

    private void findAndClickSkip(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 12 || skipFound) return;

        try {
            CharSequence text = node.getText();
            CharSequence desc = node.getContentDescription();
            String lower = "";
            if (text != null) lower = text.toString().toLowerCase();
            if (desc != null) lower = desc.toString().toLowerCase();

            if (((text != null || desc != null) && isSkipKeyword(lower))) {
                if (tryClickNode(node)) {
                    skipFound = true;
                    return;
                }
            }

            if (skipFound) return;

            int childCount = Math.min(node.getChildCount(), 30);
            for (int i = 0; i < childCount; i++) {
                if (skipFound) return;
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) {
                    findAndClickSkip(child, depth + 1);
                    try { child.recycle(); } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
    }
}
