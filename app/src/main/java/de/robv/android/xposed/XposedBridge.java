package de.robv.android.xposed;

/**
 * Xposed API 编译桩
 */
public class XposedBridge {
    public static String TAG = "Xposed";

    public static void log(String text) {
        android.util.Log.i(TAG, text);
    }

    public static void log(Throwable t) {
        android.util.Log.e(TAG, android.util.Log.getStackTraceString(t));
    }

    public static void hookAllMethods(Class<?> clazz, String methodName, XC_MethodHook callback) {
    }

    public static void hookAllConstructors(Class<?> clazz, XC_MethodHook callback) {
    }
}
