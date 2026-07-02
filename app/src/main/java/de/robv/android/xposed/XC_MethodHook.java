package de.robv.android.xposed;

import java.lang.reflect.Member;

/**
 * Xposed API 编译桩
 */
public class XC_MethodHook extends XCallback {

    public XC_MethodHook() {
        super();
    }

    public XC_MethodHook(int priority) {
        super(priority);
    }

    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
    }

    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
    }

    public static class MethodHookParam {
        public Object thisObject;
        public Object[] args;
        private Object result;
        private boolean hasHookReturnValue = false;
        private Throwable throwable;

        public Object getResult() {
            return result;
        }

        public void setResult(Object result) {
            this.result = result;
            this.hasHookReturnValue = true;
        }

        public boolean hasHookReturnValue() {
            return hasHookReturnValue;
        }

        public Throwable getThrowable() {
            return throwable;
        }

        public void setThrowable(Throwable throwable) {
            this.throwable = throwable;
        }

        public Object getObjectExtra(String key) {
            return null;
        }

        public void setObjectExtra(String key, Object o) {
        }
    }

    /**
     * Unhook inner class - 对应 XposedHelpers.findAndHookMethod 的返回类型
     */
    public static class Unhook {
        private final Member hookMethod;
        private final XC_MethodHook callback;

        public Unhook(Member hookMethod, XC_MethodHook callback) {
            this.hookMethod = hookMethod;
            this.callback = callback;
        }

        public Member getHookedMethod() {
            return hookMethod;
        }

        public XC_MethodHook getCallback() {
            return callback;
        }

        public void unhook() {
        }
    }
}
