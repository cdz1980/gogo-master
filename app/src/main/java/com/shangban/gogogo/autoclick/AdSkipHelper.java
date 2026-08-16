package com.shangban.gogogo.autoclick;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.annotation.RequiresApi;

import com.elvishew.xlog.XLog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 跳过广告辅助类
 * 独立于 AutoClickService，管理开屏广告的自动跳过逻辑。
 * 由 AutoClickService 调用，通过 canSkip() 判断是否可执行。
 */
public class AdSkipHelper {

    private final AccessibilityService service;
    private final Context ctx;
    private final AtomicBoolean clickActive;
    private final Runnable stopClick;
    private final Runnable stopGroup;
    private final AdSkipRules rules;

    private boolean enabled = true;
    private volatile boolean locationActive = false;
    private final Handler handler;

    // 手机屏幕尺寸（用于盲点坐标点击）
    private int screenWidth = 1080;
    private int screenHeight = 1920;
    // 已尝试过盲点点击的包名集合（避免每次事件都重复盲点）
    private final java.util.Set<String> forceClickTried = new java.util.HashSet<>();
    private String lastForceClickPkg = "";
    // 冷却记录：包名 -> 上次跳过时间戳，冷却期内不再处理该包
    private final java.util.Map<String, Long> skipCooldowns = new java.util.HashMap<>();

    // 调试文件输出
    private File debugLogFile;
    private int debugEventCount = 0;

    public AdSkipHelper(AccessibilityService service,
                        AtomicBoolean clickActive,
                        Runnable stopClick,
                        Runnable stopGroup,
                        AdSkipRules rules) {
        this.service = service;
        this.ctx = service.getApplicationContext();
        this.clickActive = clickActive;
        this.stopClick = stopClick;
        this.stopGroup = stopGroup;
        this.rules = rules;
        handler = new Handler(Looper.getMainLooper());

        // 获取屏幕尺寸
        try {
            android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            screenWidth = dm.widthPixels;
            screenHeight = dm.heightPixels;
        } catch (Exception ignored) {}

        initDebugLog();
        writeDebugLog("screen=" + screenWidth + "x" + screenHeight);
    }

    private void initDebugLog() {
        try {
            // 写入 /sdcard/Android/data/com.shangban.gogogo/files/ad_skip_debug.txt
            File dir = ctx.getExternalFilesDir(null);
            if (dir != null) {
                debugLogFile = new File(dir, "ad_skip_debug.txt");
                // 启动时清空旧日志
                if (debugLogFile.exists()) debugLogFile.delete();
                writeDebugLog("=== AdSkipHelper initialized ===");
            }
        } catch (Exception e) {
            XLog.w("AdSkipHelper: init debug log failed", e);
        }
    }

    /** 写入调试日志（同时写 XLog 和文件，文件在设备 /sdcard/Android/data/.../ad_skip_debug.txt） */
    private void writeDebugLog(String msg) {
        XLog.i("AdSkip: " + msg);
        if (debugLogFile == null) return;
        try {
            String time = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(new Date());
            String line = "[" + time + "] " + msg + "\n";
            FileOutputStream fos = new FileOutputStream(debugLogFile, true);
            OutputStreamWriter writer = new OutputStreamWriter(fos, StandardCharsets.UTF_8);
            writer.write(line);
            writer.close();
        } catch (Exception ignored) {}
    }

    // ==================== 外部控制 ====================

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        writeDebugLog("skip ad enabled=" + enabled);
    }

    public void setLocationActive(boolean active) {
        this.locationActive = active;
    }

    public void onLocationStarted() {
        locationActive = true;
        if (clickActive.get()) {
            if (stopClick != null) stopClick.run();
        }
        if (stopGroup != null) stopGroup.run();
        writeDebugLog("location started, clickActive=" + clickActive.get());
    }

    public void onLocationStopped() {
        locationActive = false;
    }

    private String lastProcessedPackage = "";

    /** 获取最近处理过的包名（供记录跳过功能使用） */
    public String getLastProcessedPackage() {
        return lastProcessedPackage;
    }

    public void release() {
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        writeDebugLog("=== AdSkipHelper released ===");
    }

    // ==================== 优先级检查 ====================

    public boolean canSkip() {
        boolean ok = enabled && !clickActive.get();
        if (!ok) {
            writeDebugLog("canSkip=false enabled=" + enabled + " clickActive=" + clickActive.get());
        }
        return ok;
    }

    // ==================== 入口 ====================

    public void onAccessibilityEvent(AccessibilityEvent event) {
        int type = event.getEventType();
        CharSequence pkgSeq = event.getPackageName();
        String pkg = pkgSeq != null ? pkgSeq.toString() : "";

        debugEventCount++;
        logEventArrival(pkg, type);

        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return;
        }

        // 记录最近处理的包名（给记录跳过功能用）
        lastProcessedPackage = pkg;

        if (!rules.shouldProcessPackage(pkg)) {
            writeDebugLog("skip pkg=" + pkg + " filtered by shouldProcessPackage");
            return;
        }

        // 冷却检查：60s 内跳过的包不再处理（避免切到主界面后再次误点）
        long now = System.currentTimeMillis();
        Long cooldownUntil = skipCooldowns.get(pkg);
        if (cooldownUntil != null && now < cooldownUntil) {
            return;
        }

        writeDebugLog(">>> processing pkg=" + pkg + " type=" + type + " event#" + debugEventCount);

        // 调试抓树不受 canSkip 限制
        if (rules.isDebugPackage(pkg)) {
            debugDumpTree(pkg);
        }

        if (!canSkip()) return;

        handler.removeCallbacksAndMessages(null);
        // 新的事件到来时，如果包名不同则重置 force-click 状态（同一包名热启动也能重新尝试）
        if (!pkg.equals(lastForceClickPkg)) {
            forceClickTried.clear();
            lastForceClickPkg = pkg;
        }
        trySkipWithRetry(1, pkg);
    }

    // ==================== 事件到达日志 ====================

    private final java.util.Map<String, Long> lastArrivalLog = new java.util.HashMap<>();

    private void logEventArrival(String pkg, int type) {
        if (pkg == null || pkg.isEmpty()) return;
        long now = System.currentTimeMillis();
        Long last = lastArrivalLog.get(pkg);
        if (last != null && now - last < 3000) return;
        lastArrivalLog.put(pkg, now);
        writeDebugLog("RX pkg=" + pkg + " type=" + type);
    }

    // ==================== 跳过检测（多次重试） ====================

    private void trySkipWithRetry(final int attempt, final String pkg) {
        if (attempt > 24) {
            writeDebugLog("exhausted retries pkg=" + pkg);
            return;
        }

        // 非目标 App 只尝试 1 次，不重试（避免微信等高频事件引发重试风暴）
        boolean isTarget = rules.isForceClickPackage(pkg);
        if (attempt > 1 && !isTarget) {
            return;
        }

        try {
            Set<String> keywords = rules.getKeywords(pkg);
            Set<String> ids = rules.getIds(pkg);

            boolean found = false;

            // 遍历所有窗口
            List<AccessibilityWindowInfo> windows = service.getWindows();
            if (windows != null && !windows.isEmpty()) {
                for (AccessibilityWindowInfo w : windows) {
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root == null) continue;
                    if (findAndClick(root, pkg, keywords, ids, 0)) {
                        found = true;
                        try { root.recycle(); } catch (Exception ignored) {}
                        break;
                    }
                    try { root.recycle(); } catch (Exception ignored) {}
                }
            }

            // 兜底：仅活动窗口
            if (!found) {
                AccessibilityNodeInfo root = service.getRootInActiveWindow();
                if (root != null) {
                    found = findAndClick(root, pkg, keywords, ids, 0);
                    try { root.recycle(); } catch (Exception ignored) {}
                } else {
                    writeDebugLog("attempt#" + attempt + " rootInActiveWindow=null");
                }
            }

            if (found) {
                writeDebugLog("SKIP SUCCESS pkg=" + pkg + " attempt=" + attempt);
                skipCooldowns.put(pkg, System.currentTimeMillis() + AdSkipRules.getSkipCooldownMs());
                return;
            }

            // 对受 FLAG_SECURE 保护的 App：立即开始盲点坐标点击
            // 手势用 handler 分散在 ~1 秒内发出，覆盖广告从加载到渲染的窗口期
            if (isTarget && !forceClickTried.contains(pkg)) {
                forceClickTried.add(pkg);
                writeDebugLog("force-clicking pkg=" + pkg + " screen=" + screenWidth + "x" + screenHeight);
                boolean forced = tryForceClick(pkg);
                writeDebugLog("force-click result=" + forced);
                if (forced) {
                    writeDebugLog("SKIP SUCCESS (force) pkg=" + pkg);
                    skipCooldowns.put(pkg, System.currentTimeMillis() + AdSkipRules.getSkipCooldownMs());
                    return;
                }
            }

            if (isTarget) {
                writeDebugLog("attempt#" + attempt + " not found, retrying pkg=" + pkg);
                scheduleRetry(attempt, pkg);
            }
        } catch (Exception e) {
            XLog.w("AdSkipHelper: skip detect error, retry", e);
            writeDebugLog("error attempt#" + attempt + ": " + e.getMessage());
            if (isTarget) {
                scheduleRetry(attempt, pkg);
            }
        }
    }

    // ==================== 盲点坐标点击（FLAG_SECURE 保护） ====================

    /** 对受保护 App 在右上角盲点区域执行坐标点击（异步，不阻塞主线程） */
    private boolean tryForceClick(String pkg) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false;
        final java.util.List<android.graphics.Point> points =
                rules.getForceClickPoints(pkg, screenWidth, screenHeight);
        if (points == null || points.isEmpty()) return false;
        // 用 handler 逐个延迟发送，每个间隔 80ms
        for (int i = 0; i < points.size(); i++) {
            final android.graphics.Point pt = points.get(i);
            handler.postDelayed(() -> {
                boolean ok = dispatchGestureClick(pt.x, pt.y);
                writeDebugLog("force click (" + pt.x + "," + pt.y + ") ok=" + ok);
            }, i * 80L);
        }
        writeDebugLog("force-click dispatched " + points.size() + " gestures for " + pkg);
        return true;
    }

    // ==================== 节点点击 ====================

    private boolean tryClickNode(AccessibilityNodeInfo node) {
        if (node == null) return false;
        try {
            // 方式1：直接 ACTION_CLICK
            if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                writeDebugLog("click via ACTION_CLICK");
                return true;
            }

            // 方式2：尝试父容器
            AccessibilityNodeInfo parent = node.getParent();
            if (parent != null) {
                if (parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    parent.recycle();
                    writeDebugLog("click via parent ACTION_CLICK");
                    return true;
                }
                parent.recycle();
            }

            // 方式3：手势模拟点击
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Rect rect = new Rect();
                node.getBoundsInScreen(rect);
                if (!rect.isEmpty()) {
                    int x = rect.centerX();
                    int y = rect.centerY();
                    boolean ok = dispatchGestureClick(x, y);
                    writeDebugLog("gesture click at (" + x + "," + y + ") result=" + ok);
                    return ok;
                }
            }
        } catch (Exception e) {
            writeDebugLog("tryClickNode error: " + e.getMessage());
        }
        return false;
    }

    @RequiresApi(api = Build.VERSION_CODES.N)
    private boolean dispatchGestureClick(int x, int y) {
        try {
            Path path = new Path();
            path.moveTo(x, y);
            GestureDescription.Builder builder = new GestureDescription.Builder();
            builder.addStroke(new GestureDescription.StrokeDescription(path, 0, 60));
            service.dispatchGesture(builder.build(), null, null);
            return true;
        } catch (Exception e) {
            writeDebugLog("dispatchGesture failed: " + e.getMessage());
            return false;
        }
    }

    // ==================== 全树遍历匹配跳过 ====================

    private void scheduleRetry(int attempt, String pkg) {
        handler.postDelayed(() -> trySkipWithRetry(attempt + 1, pkg), 300);
    }

    // ==================== 调试：抓节点树 ====================

    private long lastDebugDump = 0;
    private int debugDumpCount = 0;
    private static final int DEBUG_DUMP_MAX = 30;

    private void debugDumpTree(String pkg) {
        long now = System.currentTimeMillis();
        if (debugDumpCount >= DEBUG_DUMP_MAX) return;
        if (now - lastDebugDump < 2000) return;
        lastDebugDump = now;
        dumpAllWindows(pkg);
        if (debugDumpCount < DEBUG_DUMP_MAX) {
            handler.postDelayed(() -> dumpAllWindows(pkg), 600);
        }
        if (debugDumpCount < DEBUG_DUMP_MAX) {
            handler.postDelayed(() -> dumpAllWindows(pkg), 1200);
        }
    }

    private void dumpAllWindows(String pkg) {
        if (debugDumpCount >= DEBUG_DUMP_MAX) return;
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("=== Dump pkg=").append(pkg).append(" ===\n");

            List<AccessibilityWindowInfo> windows = service.getWindows();
            if (windows != null && !windows.isEmpty()) {
                for (AccessibilityWindowInfo w : windows) {
                    if (debugDumpCount >= DEBUG_DUMP_MAX) break;
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root == null) {
                        sb.append("  window type=").append(w.getType()).append(" root=null\n");
                        continue;
                    }
                    CharSequence wpkg = root.getPackageName();
                    sb.append("  window type=").append(w.getType())
                            .append(" winPkg=").append(wpkg).append("\n");
                    dumpNode(sb, root, 2);
                    debugDumpCount++;
                    root.recycle();
                }
            } else {
                AccessibilityNodeInfo root = service.getRootInActiveWindow();
                if (root == null) {
                    sb.append("  (no windows, rootInActiveWindow=null)\n");
                } else {
                    sb.append("  (active-only)\n");
                    dumpNode(sb, root, 2);
                    debugDumpCount++;
                    root.recycle();
                }
            }
            writeDebugLog(sb.toString());
        } catch (Exception e) {
            writeDebugLog("dumpAllWindows error: " + e.getMessage());
        }
    }

    private void dumpNode(StringBuilder sb, AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 20) return;
        for (int i = 0; i < depth; i++) sb.append("  ");
        sb.append(node.getClassName())
                .append(" click=").append(node.isClickable())
                .append(" vis=").append(node.isVisibleToUser())
                .append(" text=").append(node.getText())
                .append(" desc=").append(node.getContentDescription())
                .append(" id=").append(node.getViewIdResourceName())
                .append(" bounds=");
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        sb.append(r.toShortString());
        sb.append("\n");
        int n = Math.min(node.getChildCount(), 50);
        for (int i = 0; i < n; i++) {
            AccessibilityNodeInfo c = node.getChild(i);
            if (c != null) {
                dumpNode(sb, c, depth + 1);
                c.recycle();
            }
        }
    }

    // ==================== 查找并点击 ====================

    private boolean findAndClick(AccessibilityNodeInfo node, String pkg,
                                 Set<String> keywords, Set<String> ids, int depth) {
        if (node == null || depth > 15) return false;

        if (AdSkipRules.nodeMatches(node, keywords, ids)) {
            writeDebugLog("MATCH: " + node.getClassName()
                    + " text=" + node.getText()
                    + " id=" + node.getViewIdResourceName()
                    + " clickable=" + node.isClickable()
                    + " visible=" + node.isVisibleToUser());
            if (tryClickNode(node)) {
                return true;
            }
        }

        int childCount = Math.min(node.getChildCount(), 50);
        for (int i = 0; i < childCount; i++) {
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
