package com.shangban.gogogo.autoclick;

/**
 * 自动点击模块内部广播 action 常量，集中定义以避免字面量拼写漂移。
 */
public final class AutoClickConstants {
    private AutoClickConstants() {}

    public static final String ACTION_SETTINGS_CHANGED = "com.shangban.gogogo.SETTINGS_CHANGED";
    public static final String ACTION_INDICATOR_SIZE_CHANGED = "com.shangban.gogogo.INDICATOR_SIZE_CHANGED";
    public static final String ACTION_SKIP_AD_TOGGLE = "com.shangban.gogogo.SKIP_AD_TOGGLE";
    public static final String ACTION_START_GROUP_LOOP = "com.shangban.gogogo.START_GROUP_LOOP";
    public static final String ACTION_GROUPS_UPDATED = "com.shangban.gogogo.GROUPS_UPDATED";
    public static final String ACTION_RECORD_COORD = "com.shangban.gogogo.RECORD_COORD";
}
