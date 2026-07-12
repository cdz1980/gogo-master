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
            "跳过", "跳过广告", "跳过视频", "关闭", "关闭广告",
            "领奖", "立即下载", "免费下载", "看视频领", "x", "×", "忽略", "不再关注",
            "skip", "skip ad", "close", "close ad", "dismiss"
    };
    // 默认通用资源 id 片段（主流广告 SDK 跳过/关闭按钮）
    private static final String[] DEFAULT_IDS = {
            "skip", "skip_ad", "tt_splash_skip", "iv_skip", "iv_ad_skip",
            "img_skip", "img_close", "fl_skip", "ad_skip", "ad_close",
            "banner_close", "splash_skip", "btn_skip", "close_ad", "close_btn", "iv_close"
    };

    private static final String PREF_NAME = "ad_skip_rules";
    private static final String KEY_GLOBAL_KEYWORDS = "global_keywords";
    private static final String KEY_GLOBAL_IDS = "global_ids";
    private static final String KEY_FILTER_MODE = "filter_mode"; // 0 全局, 1 白名单, 2 黑名单
    private static final String KEY_PACKAGE_LIST = "package_list";
    private static final String KEY_PACKAGE_RULES = "package_rules"; // JSON: pkg -> {keywords:[],ids:[]}

    private final SharedPreferences sp;
    private final Set<String> globalKeywords = new HashSet<>();
    private final Set<String> globalIds = new HashSet<>();
    private int filterMode = 0;
    private final Set<String> packageList = new HashSet<>();
    private JSONObject packageRules = new JSONObject();

    public AdSkipRules(Context context) {
        sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        load();
    }

    private void load() {
        if (!sp.contains(KEY_GLOBAL_KEYWORDS)) {
            sp.edit()
                    .putString(KEY_GLOBAL_KEYWORDS, join(DEFAULT_KEYWORDS))
                    .putString(KEY_GLOBAL_IDS, join(DEFAULT_IDS))
                    .apply();
        }
        globalKeywords.addAll(split(sp.getString(KEY_GLOBAL_KEYWORDS, "")));
        globalIds.addAll(split(sp.getString(KEY_GLOBAL_IDS, "")));
        filterMode = sp.getInt(KEY_FILTER_MODE, 0);
        packageList.addAll(split(sp.getString(KEY_PACKAGE_LIST, "")));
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
