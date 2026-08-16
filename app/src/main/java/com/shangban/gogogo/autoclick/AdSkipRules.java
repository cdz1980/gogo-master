package com.shangban.gogogo.autoclick;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

import com.elvishew.xlog.XLog;

/**
 * 跳过广告规则引擎（参考李跳跳/轻启动思路）
 *
 * 匹配维度：
 *  - 文本/描述关键词：命中节点 text 或 contentDescription（小写包含匹配）
 *  - 资源 id 片段：命中节点 viewIdResourceName（如 skip_ad / tt_splash_skip）
 *
 * 规则来源：
 *  - 内置通用默认规则（DEFAULT_KEYWORDS / DEFAULT_IDS）
 *  - 全局自定义规则：global_keywords / global_ids（SharedPreferences，逗号分隔）
 *  - 按包名定制规则：package_rules(JSON)，key=包名，value={keywords:[],ids:[]}，
 *    与该包名的全局规则合并生效。用于"通用识别不行时，针对单个 App 单独调优"。
 *
 * 包名过滤：filter_mode=0 全局；1 白名单（仅 package_list 中的包跳过）；
 *           2 黑名单（package_list 中的包不跳过）。
 *
 * 说明：当前阶段 A 未做设置 UI，规则默认已写入 SharedPreferences；
 *       后续可由设置页编辑，或手动写入 ad_skip_rules 这个 SharedPreferences。
 */
public class AdSkipRules {
    // 默认通用文本关键词（命中 node 文本或 contentDescription）
    private static final String[] DEFAULT_KEYWORDS = {
            "跳过", "跳过广告", "跳过视频",
            "关闭", "关闭广告", "关闭视频",
            "领奖", "立即下载", "免费下载", "看视频领",
            "x", "×", "忽略", "不再关注", "不感兴趣", "不喜欢", "不再显示",
            "知道了", "了解",
            "skip", "skip ad", "close", "close ad", "dismiss"
    };
    // 默认通用资源 id 片段（主流广告 SDK 跳过/关闭按钮）
    private static final String[] DEFAULT_IDS = {
            "skip", "skip_ad", "skip_view", "skip_button", "skip_text", "skip_tv",
            "tt_splash_skip", "iv_skip", "iv_ad_skip",
            "img_skip", "img_close", "fl_skip", "ad_skip", "ad_close",
            "banner_close", "splash_skip", "splash_ad_skip", "btn_skip",
            "close_ad", "close_btn", "iv_close",
            "count_down", "tv_countdown", "tv_count_down", "skip_container",
            "ad_container", "skip_parent",
    };

    private static final String PREF_NAME = "ad_skip_rules";
    private static final String KEY_VERSION = "rules_version";       // 版本号，用于检测默认值更新
    private static final int RULES_VERSION = 3;                       // 每次修改 DEFAULT_* 时递增
    private static final String KEY_GLOBAL_KEYWORDS = "global_keywords";
    private static final String KEY_GLOBAL_IDS = "global_ids";
    private static final String KEY_FILTER_MODE = "filter_mode"; // 0 全局, 1 白名单, 2 黑名单
    private static final String KEY_PACKAGE_LIST = "package_list";
    private static final String KEY_PACKAGE_RULES = "package_rules"; // JSON: pkg -> {keywords:[],ids:[]}
    private static final String KEY_DEBUG_PKGS = "debug_pkgs"; // 调试抓节点树的包名列表（逗号分隔）
    private static final String KEY_SKIP_POSITIONS = "skip_positions"; // JSON: pkg -> {"x":x,"y":y}

    // 车来了（开屏广告暂无法通用跳过，先按包名单独调优）
    private static final String PKG_CHELAILE = "com.ygkj.chelaile.standard";
    private static final String PKG_CHELAILE_BIG = "com.ygkj.chelaile.standard.bigfont";
    private static final String PKG_ZHIHU = "com.zhihu.android";
    private static final String PKG_OKOK = "com.chipsea.btcontrol";
    private static final String DEFAULT_DEBUG_PKGS =
            PKG_CHELAILE + "," + PKG_CHELAILE_BIG + "," + PKG_ZHIHU + "," + PKG_OKOK;
    // 车来了默认规则：补充已知穿山甲/广点通资源 id 片段
    private static final String DEFAULT_PACKAGE_RULES =
            "{\"" + PKG_CHELAILE + "\":{\"keywords\":[\"跳过\",\"跳过广告\",\"跳过视频\",\"关闭\"],\"ids\":[\"skip\",\"iv_skip\",\"tt_splash_skip\",\"skip_view\",\"skip_button\",\"splash_skip\"]},"
          + "\"" + PKG_CHELAILE_BIG + "\":{\"keywords\":[\"跳过\",\"跳过广告\",\"跳过视频\",\"关闭\"],\"ids\":[\"skip\",\"iv_skip\",\"tt_splash_skip\",\"skip_view\",\"skip_button\",\"splash_skip\"]},"
          + "\"" + PKG_ZHIHU + "\":{\"keywords\":[\"跳过广告\",\"跳过\",\"关闭\"],\"ids\":[\"skip\",\"splash_ad_skip\",\"skip_view\",\"skip_button\",\"skip_text\",\"ad_skip\",\"splash_skip\",\"iv_skip\",\"skip_container\"]},"
          + "\"" + PKG_OKOK + "\":{\"keywords\":[\"跳过\",\"跳过广告\",\"关闭\"],\"ids\":[\"skip\",\"iv_skip\",\"tt_splash_skip\",\"skip_view\",\"skip_button\",\"splash_skip\"]}}";

    // ===== 各 App 手动标定的跳过按钮精确坐标（盲点用）=====
    // 适用于无障碍被 FLAG_SECURE 阻挡的场景
    // 格式：x,y（屏幕像素坐标，从左上角）
    // 如不精确，留空则使用网格扫描
    private static final String EXACT_CHELAILE = "";
    private static final String EXACT_CHELAILE_BIG = "";
    private static final String EXACT_ZHIHU = "";
    private static final String EXACT_OKOK = "";

    private final SharedPreferences sp;
    private final Set<String> globalKeywords = new HashSet<>();
    private final Set<String> globalIds = new HashSet<>();
    private int filterMode = 0;
    private final Set<String> packageList = new HashSet<>();
    private final Set<String> debugPkgs = new HashSet<>();
    private JSONObject packageRules = new JSONObject();

    public AdSkipRules(Context context) {
        sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        load();
    }

    private void load() {
        int storedVersion = sp.getInt(KEY_VERSION, 0);
        if (storedVersion < RULES_VERSION) {
            // 版本过期，重新写入当前默认值
            sp.edit()
                    .putInt(KEY_VERSION, RULES_VERSION)
                    .putString(KEY_GLOBAL_KEYWORDS, join(DEFAULT_KEYWORDS))
                    .putString(KEY_GLOBAL_IDS, join(DEFAULT_IDS))
                    .putString(KEY_PACKAGE_RULES, DEFAULT_PACKAGE_RULES)
                    .putString(KEY_DEBUG_PKGS, DEFAULT_DEBUG_PKGS)
                    .apply();
        }
        globalKeywords.addAll(split(sp.getString(KEY_GLOBAL_KEYWORDS, "")));
        globalIds.addAll(split(sp.getString(KEY_GLOBAL_IDS, "")));
        filterMode = sp.getInt(KEY_FILTER_MODE, 0);
        packageList.addAll(split(sp.getString(KEY_PACKAGE_LIST, "")));
        debugPkgs.addAll(split(sp.getString(KEY_DEBUG_PKGS, "")));
        try {
            packageRules = new JSONObject(sp.getString(KEY_PACKAGE_RULES, "{}"));
        } catch (JSONException e) {
            packageRules = new JSONObject();
        }
    }

    private static String join(String[] arr) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(arr[i]);
        }
        return sb.toString();
    }

    private static Set<String> split(String s) {
        Set<String> set = new HashSet<>();
        if (s == null || s.isEmpty()) return set;
        for (String part : s.split(",")) {
            String t = part.trim();
            if (!t.isEmpty()) set.add(t);
        }
        return set;
    }

    /** 该包名是否参与跳过 */
    public boolean shouldProcessPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        if (filterMode == 1) return packageList.contains(packageName); // 白名单
        if (filterMode == 2) return !packageList.contains(packageName); // 黑名单
        return true; // 全局
    }

    /** 该包名是否开启调试（抓节点树到日志） */
    public boolean isDebugPackage(String packageName) {
        return packageName != null && debugPkgs.contains(packageName);
    }

    /** 合并全局规则与该包名定制规则（关键词） */
    public Set<String> getKeywords(String pkg) {
        Set<String> set = new HashSet<>(globalKeywords);
        JSONObject rule = packageRules.optJSONObject(pkg != null ? pkg : "");
        if (rule != null) addArray(set, rule.optJSONArray("keywords"));
        return set;
    }

    /** 合并全局规则与该包名定制规则（资源 id 片段） */
    public Set<String> getIds(String pkg) {
        Set<String> set = new HashSet<>(globalIds);
        JSONObject rule = packageRules.optJSONObject(pkg != null ? pkg : "");
        if (rule != null) addArray(set, rule.optJSONArray("ids"));
        return set;
    }

    private static void addArray(Set<String> set, JSONArray arr) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i, "").trim();
            if (!v.isEmpty()) set.add(v);
        }
    }

    /**
     * 该包名是否需要盲点坐标点击
     * 判断条件：内置已知包 或 用户已保存跳过位置
     */
    public boolean isForceClickPackage(String pkg) {
        if (pkg == null) return false;
        return pkg.equals(PKG_CHELAILE)
                || pkg.equals(PKG_CHELAILE_BIG)
                || pkg.equals(PKG_ZHIHU)
                || pkg.equals(PKG_OKOK)
                || hasSavedPosition(pkg);
    }

    /**
     * 获取盲点坐标列表（针对 FLAG_SECURE 保护的开屏广告）
     * 优先级：用户保存 > 代码静态常量 > 网格扫描
     */
    public java.util.List<android.graphics.Point> getForceClickPoints(
            String pkg, int screenWidth, int screenHeight) {
        // 1. 优先：用户通过瞄准器保存的坐标
        android.graphics.Point saved = getSavedSkipPosition(pkg);
        if (saved != null) {
            java.util.List<android.graphics.Point> points = new java.util.ArrayList<>();
            points.add(saved);
            points.add(new android.graphics.Point(saved.x - 20, saved.y));
            points.add(new android.graphics.Point(saved.x + 20, saved.y));
            points.add(new android.graphics.Point(saved.x, saved.y - 15));
            points.add(new android.graphics.Point(saved.x, saved.y + 15));
            return points;
        }

        // 2. 次选：代码中的精确坐标常量
        String exact = getExactCoord(pkg);
        if (exact != null && !exact.isEmpty()) {
            java.util.List<android.graphics.Point> points = new java.util.ArrayList<>();
            String[] parts = exact.split(",");
            if (parts.length == 2) {
                try {
                    int x = Integer.parseInt(parts[0].trim());
                    int y = Integer.parseInt(parts[1].trim());
                    points.add(new android.graphics.Point(x, y));
                    points.add(new android.graphics.Point(x - 20, y));
                    points.add(new android.graphics.Point(x + 20, y));
                    points.add(new android.graphics.Point(x, y - 10));
                    points.add(new android.graphics.Point(x, y + 10));
                    return points;
                } catch (NumberFormatException ignored) {}
            }
        }

        // 3. 兜底：网格扫描右上角
        java.util.List<android.graphics.Point> points = new java.util.ArrayList<>();
        int right = screenWidth;
        for (int y = screenHeight / 46; y <= screenHeight / 17; y += screenHeight / 80) {
            for (int x = right - screenWidth / 10; x <= right - screenWidth / 30; x += screenWidth / 30) {
                points.add(new android.graphics.Point(x, y));
            }
        }
        return points;
    }

    /** 保存用户通过瞄准器标定的跳过按钮位置 */
    public void saveSkipPosition(String pkg, int x, int y) {
        try {
            JSONObject all = new JSONObject(sp.getString(KEY_SKIP_POSITIONS, "{}"));
            JSONObject pt = new JSONObject();
            pt.put("x", x);
            pt.put("y", y);
            all.put(pkg, pt);
            sp.edit().putString(KEY_SKIP_POSITIONS, all.toString()).apply();
            XLog.i("AdSkip: saved position for " + pkg + " = (" + x + "," + y + ")");
        } catch (JSONException e) {
            XLog.w("AdSkip: save position error", e);
        }
    }

    /** 读取用户标定的跳过按钮位置 */
    public android.graphics.Point getSavedSkipPosition(String pkg) {
        if (pkg == null) return null;
        try {
            JSONObject all = new JSONObject(sp.getString(KEY_SKIP_POSITIONS, "{}"));
            JSONObject pt = all.optJSONObject(pkg);
            if (pt != null) {
                return new android.graphics.Point(pt.getInt("x"), pt.getInt("y"));
            }
        } catch (JSONException ignored) {}
        return null;
    }

    /** 跳过成功后冷却时长（毫秒），避免回到主界面后再次点击同位置 */
    public static long getSkipCooldownMs() {
        return 60_000; // 60 秒
    }

    /** 该包是否有用户保存的跳过位置（有的话直接精确点击） */
    public boolean hasSavedPosition(String pkg) {
        return getSavedSkipPosition(pkg) != null;
    }

    private static String getExactCoord(String pkg) {
        if (PKG_CHELAILE.equals(pkg)) return EXACT_CHELAILE;
        if (PKG_CHELAILE_BIG.equals(pkg)) return EXACT_CHELAILE_BIG;
        if (PKG_ZHIHU.equals(pkg)) return EXACT_ZHIHU;
        if (PKG_OKOK.equals(pkg)) return EXACT_OKOK;
        return null;
    }

    /** 用给定规则集合判断节点是否应被跳过（静态，便于高频遍历复用集合） */
    public static boolean nodeMatches(AccessibilityNodeInfo node, Set<String> keywords, Set<String> ids) {
        if (node == null) return false;
        CharSequence text = node.getText();
        CharSequence desc = node.getContentDescription();
        CharSequence vid = node.getViewIdResourceName();
        String textLower = ((text != null ? text.toString() : "") + " "
                + (desc != null ? desc.toString() : "")).toLowerCase();
        String vidLower = vid != null ? vid.toString().toLowerCase() : "";

        for (String kw : keywords) {
            if (!kw.isEmpty() && textLower.contains(kw.toLowerCase())) return true;
        }
        for (String idf : ids) {
            if (!idf.isEmpty() && vidLower.contains(idf.toLowerCase())) return true;
        }
        return false;
    }
}
