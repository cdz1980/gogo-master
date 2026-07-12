package com.shangban.gogogo.autoclick;
import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import com.elvishew.xlog.XLog;

import java.util.List;
import java.util.Set;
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
    private final AdSkipRules rules;         // 跳过规则引擎

    private boolean enabled = true;
    private volatile boolean locationActive = false;
    private volatile boolean skipFound = false;
    private final Handler handler;

    public AdSkipHelper(AccessibilityService service,
                        AtomicBoolean clickActive,
                        Runnable stopClick,
                        Runnable stopGroup,
                        AdSkipRules rules) {
        this.service = service;
        this.clickActive = clickActive;
        this.stopClick = stopClick;
        this.stopGroup = stopGroup;
        this.rules = rules;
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

        CharSequence pkgSeq = event.getPackageName();
        String pkg = pkgSeq != null ? pkgSeq.toString() : "";
        if (!rules.shouldProcessPackage(pkg)) return;

        handler.removeCallbacksAndMessages(null);
        trySkipWithRetry(1, pkg);
    }

    // ==================== 跳过检测（多次重试） ====================

    private void trySkipWithRetry(final int attempt, final String pkg) {
        if (attempt > 8) return;

        try {
            AccessibilityNodeInfo root = service.getRootInActiveWindow();
            if (root == null) {
                scheduleRetry(attempt, pkg);
                return;
            }

            Set<String> keywords = rules.getKeywords(pkg);
            Set<String> ids = rules.getIds(pkg);
            boolean found = findAndClick(root, pkg, keywords, ids, 0);

            try { root.recycle(); } catch (Exception ignored) {}

            if (found) return;
            scheduleRetry(attempt, pkg);
        } catch (Exception e) {
            XLog.w("AdSkipHelper: skip detect error, retry", e);
            scheduleRetry(attempt, pkg);
        }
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

    // ==================== 全树遍历匹配跳过 ====================

    private void scheduleRetry(int attempt, String pkg) {
        handler.postDelayed(() -> trySkipWithRetry(attempt + 1, pkg), 300);
    }

    private boolean findAndClick(AccessibilityNodeInfo node, String pkg,
                                 Set<String> keywords, Set<String> ids, int depth) {
        if (node == null || depth > 15 || skipFound) return false;

        if (AdSkipRules.nodeMatches(node, keywords, ids)) {
            if (tryClickNode(node)) {
                skipFound = true;
                return true;
            }
        }

        int childCount = Math.min(node.getChildCount(), 50);
        for (int i = 0; i < childCount; i++) {
            if (skipFound) break;
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                if (findAndClick(child, pkg, keywords, ids, depth + 1)) {
                    try { child.recycle(); } catch (Exception ignored) {}
                    return true;
                }
                try { child.recycle(); } catch (Exception ignored) {}
            }
        }
        return false;
    }
}
