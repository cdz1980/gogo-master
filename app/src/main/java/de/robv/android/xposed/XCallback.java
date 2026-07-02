package de.robv.android.xposed;

/**
 * Xposed API 编译桩
 */
public class XCallback implements Comparable<XCallback> {
    public final int priority;

    public XCallback() {
        this.priority = 50;
    }

    public XCallback(int priority) {
        this.priority = priority;
    }

    @Override
    public int compareTo(XCallback other) {
        if (this.priority < other.priority) return -1;
        if (this.priority > other.priority) return 1;
        return 0;
    }

    /**
     * 参数基类
     */
    public static class Param {
        public Object[] callbacks;

        public Param() {
        }
    }

    protected void beforeHookedMethod(Param param) throws Throwable {
    }

    protected void afterHookedMethod(Param param) throws Throwable {
    }
}
