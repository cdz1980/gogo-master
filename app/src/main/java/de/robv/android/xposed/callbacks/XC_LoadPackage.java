package de.robv.android.xposed.callbacks;

import de.robv.android.xposed.XCallback;

/**
 * Xposed API 编译桩
 */
public class XC_LoadPackage extends XCallback {

    public XC_LoadPackage() {
        super();
    }

    public XC_LoadPackage(int priority) {
        super(priority);
    }

    @Override
    protected void beforeHookedMethod(XCallback.Param param) throws Throwable {
    }

    @Override
    protected void afterHookedMethod(XCallback.Param param) throws Throwable {
    }

    public static class LoadPackageParam extends XCallback.Param {
        public String packageName;
        public String processName;
        public ClassLoader classLoader;
        public boolean isFirstApplication;
    }

    /**
     * 处理包加载的回调
     */
    public abstract static class PackageLoadedCallback extends XCallback {
        public PackageLoadedCallback() {
            super();
        }

        public PackageLoadedCallback(int priority) {
            super(priority);
        }

        public abstract void handleLoadPackage(LoadPackageParam lpparam) throws Throwable;
    }
}
