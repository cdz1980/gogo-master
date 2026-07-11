package com.shangban.gogogo.xposed;

import android.location.GnssStatus;
import android.location.GpsStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Field;
import java.util.Random;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * GoGoGo 模拟定位 Xposed 模块入口
 *
 * 读取 gogogo 主 App 写入的坐标文件，注入到所有进程的定位 API 中。
 * 在 LSPosed 中启用后，需勾选目标 App（微信、今日水印相机等）。
 */
public class XposedInit implements IXposedHookLoadPackage {

    private static final String GOGOGO_PACKAGE = "com.shangban.gogogo";
    private static final String COORDS_PATH = "/data/data/" + GOGOGO_PACKAGE + "/files/mock_coords.txt";

    private static final Random sRandom = new Random();
    private static int sSatCount = 8;
    private static int[] sSatPrns;
    private static int[] sSatElevations;
    private static int[] sSatAzimuths;
    private static float[] sSatSnrs;

    static {
        initSatellites();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        // 跳过模块自身
        if (lpparam.packageName.equals(GOGOGO_PACKAGE)) return;

        XposedBridge.log("[GoGoGo] Hook: " + lpparam.packageName);

        // 1. 绕过 isFromMockProvider()
        XposedHelpers.findAndHookMethod(Location.class, "isFromMockProvider",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (hasCoords()) param.setResult(false);
                    }
                });

        // 2. getLastKnownLocation()
        XposedHelpers.findAndHookMethod(LocationManager.class, "getLastKnownLocation",
                String.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (hasCoords()) {
                            Location loc = buildLocation((String) param.args[0]);
                            if (loc != null) param.setResult(loc);
                        }
                    }
                });

        // 3. requestLocationUpdates(String, long, float, LocationListener)
        XposedHelpers.findAndHookMethod(LocationManager.class, "requestLocationUpdates",
                String.class, long.class, float.class, LocationListener.class,
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!hasCoords()) return;
                        LocationListener listener = (LocationListener) param.args[3];
                        if (listener != null) {
                            Location loc = buildLocation((String) param.args[0]);
                            if (loc != null) listener.onLocationChanged(loc);
                        }
                    }
                });

        // 4. GpsStatus 检测
        XposedHelpers.findAndHookMethod(LocationManager.class, "addGpsStatusListener",
                GpsStatus.Listener.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!hasCoords()) return;
                        GpsStatus.Listener listener = (GpsStatus.Listener) param.args[0];
                        if (listener != null) {
                            listener.onGpsStatusChanged(GpsStatus.GPS_EVENT_FIRST_FIX);
                            listener.onGpsStatusChanged(GpsStatus.GPS_EVENT_SATELLITE_STATUS);
                        }
                    }
                });

        // 5. GnssStatus (API 24+) - 注入假卫星状态（用反射避免 compileSdk 32 找不到 Builder）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                XposedHelpers.findAndHookMethod(
                        "android.location.GnssStatus$Callback",
                        lpparam.classLoader,
                        "onSatelliteStatusChanged",
                        GnssStatus.class,
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                // 仅在 API 33+ 构造假卫星状态（运行时检查）
                                if (hasCoords()) {
                                    injectFakeGnssStatus(param);
                                }
                            }
                        });
            } catch (Throwable ignored) {
            }
        }
    }

    // ==================== 工具方法 ====================

    // 通过反射构建 GnssStatus（GnssStatus.Builder 需要 API 33，这里运行时反射调用）
    private static void injectFakeGnssStatus(XC_MethodHook.MethodHookParam param) {
        try {
            if (Build.VERSION.SDK_INT < 33) return;

            Class<?> builderClass = Class.forName("android.location.GnssStatus$Builder");
            Object builder = builderClass.getDeclaredConstructor().newInstance();

            // addSatellite(int prn, int constellationType, int svn, float elevation,
            //             float azimuth, float snr, boolean hasAlmanac, boolean hasEphemeris, boolean usedInFix)
            java.lang.reflect.Method addSat = builderClass.getMethod("addSatellite",
                    int.class, int.class, int.class, float.class, float.class,
                    float.class, boolean.class, boolean.class, boolean.class);

            for (int i = 0; i < sSatCount; i++) {
                addSat.invoke(builder, sSatPrns[i], 1, 0,
                        (float) sSatElevations[i], (float) sSatAzimuths[i],
                        sSatSnrs[i], true, true, true);
            }

            java.lang.reflect.Method build = builderClass.getMethod("build");
            param.args[0] = build.invoke(builder);
        } catch (Exception ignored) {
        }
    }

    private static boolean hasCoords() {
        return new File(COORDS_PATH).exists();
    }

    private static double[] readCoords() {
        try {
            File f = new File(COORDS_PATH);
            if (!f.exists()) return null;
            BufferedReader r = new BufferedReader(new FileReader(f));
            String line = r.readLine();
            r.close();
            if (line == null || line.isEmpty()) return null;
            String[] parts = line.split(",");
            if (parts.length < 2) return null;
            return new double[]{
                    Double.parseDouble(parts[0].trim()),  // lng
                    Double.parseDouble(parts[1].trim()),  // lat
                    parts.length > 2 ? Double.parseDouble(parts[2].trim()) : 55.0,  // alt
                    parts.length > 3 ? Double.parseDouble(parts[3].trim()) : 1.2,   // speed
                    parts.length > 4 ? Double.parseDouble(parts[4].trim()) : 0.0     // bearing
            };
        } catch (Exception e) {
            XposedBridge.log("[GoGoGo] 读坐标失败: " + e.getMessage());
            return null;
        }
    }

    private static Location buildLocation(String provider) {
        double[] c = readCoords();
        if (c == null) return null;

        double jitter = (sRandom.nextDouble() - 0.5) * 0.00003;
        Location loc = new Location(provider != null ? provider : LocationManager.GPS_PROVIDER);
        loc.setAccuracy(3.0f + sRandom.nextFloat() * 5.0f);
        loc.setAltitude(c[2] + (sRandom.nextDouble() - 0.5) * 2);
        loc.setBearing((float) c[4]);
        loc.setLatitude(c[1] + jitter);
        loc.setLongitude(c[0] + jitter);
        loc.setTime(System.currentTimeMillis());
        loc.setSpeed((float) c[3]);
        loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());

        Bundle bundle = new Bundle();
        bundle.putInt("satellites", sSatCount);
        bundle.putInt("satellites_used", sSatCount);
        loc.setExtras(bundle);

        // 反射抹除模拟标记
        try { Field f = Location.class.getDeclaredField("mMock"); f.setAccessible(true); f.set(loc, false); } catch (Exception ignored) {}
        try { Field f = Location.class.getDeclaredField("mIsFromMockProvider"); f.setAccessible(true); f.set(loc, false); } catch (Exception ignored) {}

        return loc;
    }

    private static void initSatellites() {
        int[] pool = {1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31,32};
        sSatCount = 8 + sRandom.nextInt(3);
        sSatPrns = new int[sSatCount];
        sSatElevations = new int[sSatCount];
        sSatAzimuths = new int[sSatCount];
        sSatSnrs = new float[sSatCount];
        boolean[] used = new boolean[pool.length];
        int cnt = 0;
        while (cnt < sSatCount) {
            int idx = sRandom.nextInt(pool.length);
            if (!used[idx]) {
                used[idx] = true;
                sSatPrns[cnt] = pool[idx];
                sSatElevations[cnt] = 5 + sRandom.nextInt(80);
                sSatAzimuths[cnt] = sRandom.nextInt(360);
                sSatSnrs[cnt] = 22 + sRandom.nextFloat() * 26;
                cnt++;
            }
        }
    }
}
