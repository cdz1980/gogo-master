package com.shangban.gogogo;

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.os.IBinder;
import android.provider.Settings;
import android.view.View;

import androidx.preference.PreferenceManager;

import com.google.android.material.snackbar.Snackbar;
import com.shangban.gogogo.service.ServiceGo;
import com.shangban.gogogo.utils.GoUtils;
import com.shangban.gogogo.utils.MapUtils;

/**
 * 模拟定位控制器
 * 管理 ServiceGo 的启动、停止、传送
 */
public class LocationController {

    private final MainActivity activity;
    private boolean isMockServStart = false;
    private ServiceGo.ServiceGoBinder mServiceBinder;
    private final ServiceConnection mConnection;
    private final SharedPreferences prefs;
    private static final String DEFAULT_ALTITUDE = "55.0";

    public interface Callback {
        void onStart();
        void onStop();
        void onLocationChanged(double lng, double lat);
    }

    public LocationController(MainActivity activity) {
        this.activity = activity;
        this.prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        this.mConnection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                mServiceBinder = (ServiceGo.ServiceGoBinder) service;
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {}
        };
    }

    public boolean isRunning() {
        return isMockServStart;
    }

    public ServiceConnection getConnection() {
        return mConnection;
    }

    /** 停止并清理（在 Activity onDestroy 中调用） */
    public void destroy() {
        if (isMockServStart) {
            unbindAndStopService();
        }
    }

    // 解绑并停止 ServiceGo（消除 destroy 与 stopGoLocation 的重复）
    private void unbindAndStopService() {
        activity.unbindService(mConnection);
        activity.stopService(new Intent(activity, ServiceGo.class));
        isMockServStart = false;
    }

    // ==================== 按钮点击处理 ====================

    public void onClick(View v) {
        if (!GoUtils.isNetworkAvailable(activity)) {
            Snackbar.make(v, "当前无网络连接，地图可能无法显示（GPS 模拟继续）", Snackbar.LENGTH_LONG)
                    .setAction("Action", null).show();
        }

        if (!GoUtils.isGpsOpened(activity)) {
            GoUtils.showEnableGpsDialog(activity);
            return;
        }

        if (!Settings.canDrawOverlays(activity.getApplicationContext())) {
            GoUtils.showEnableFloatWindowDialog(activity);
            return;
        }

        if (isMockServStart) {
            if (MainActivity.mMarkLatLngMap == null) {
                stopGoLocation();
                Snackbar.make(v, "模拟位置已终止", Snackbar.LENGTH_LONG)
                        .setAction("Action", null).show();
            } else {
                // 传送到新位置
                double[] latLng = MapUtils.bd2wgs(
                        MainActivity.mMarkLatLngMap.longitude,
                        MainActivity.mMarkLatLngMap.latitude);
                double alt = getAltitude();
                if (MainActivity.sLocationLocked) {
                    latLng[0] = MainActivity.LOCKED_LONGITUDE;
                    latLng[1] = MainActivity.LOCKED_LATITUDE;
                }
                if (mServiceBinder != null) {
                    mServiceBinder.setPosition(latLng[0], latLng[1], alt);
                }
                Snackbar.make(v, "已传送到新位置", Snackbar.LENGTH_LONG)
                        .setAction("Action", null).show();
                recordAndClearMark();
            }
        } else {
            if (!GoUtils.isAllowMockLocation(activity)) {
                GoUtils.showEnableMockLocationDialog(activity);
            } else {
                if (MainActivity.mMarkLatLngMap == null) {
                    Snackbar.make(v, "请先点击地图位置或者搜索位置", Snackbar.LENGTH_LONG)
                            .setAction("Action", null).show();
                } else {
                    startGoLocation();
                    Snackbar.make(v, "模拟位置已启动", Snackbar.LENGTH_LONG)
                            .setAction("Action", null).show();
                    activity.recordCurrentLocation(
                            MainActivity.mMarkLatLngMap.longitude,
                            MainActivity.mMarkLatLngMap.latitude);
                    MainActivity.mBaiduMap.clear();
                    MainActivity.mMarkLatLngMap = null;
                }
            }
        }
    }

    // 记录当前标记位置并清除地图标记（消除 onClick 中两处重复）
    private void recordAndClearMark() {
        activity.recordCurrentLocation(
                MainActivity.mMarkLatLngMap.longitude,
                MainActivity.mMarkLatLngMap.latitude);
        MainActivity.mBaiduMap.clear();
        MainActivity.mMarkLatLngMap = null;
    }

    private void startGoLocation() {
        Intent intent = new Intent(activity, ServiceGo.class);
        activity.bindService(intent, mConnection, android.content.Context.BIND_AUTO_CREATE);

        double[] latLng = MapUtils.bd2wgs(
                MainActivity.mMarkLatLngMap.longitude,
                MainActivity.mMarkLatLngMap.latitude);
        if (MainActivity.sLocationLocked) {
            latLng[0] = MainActivity.LOCKED_LONGITUDE;
            latLng[1] = MainActivity.LOCKED_LATITUDE;
        }
        intent.putExtra(MainActivity.LNG_MSG_ID, latLng[0]);
        intent.putExtra(MainActivity.LAT_MSG_ID, latLng[1]);
        double alt = getAltitude();
        intent.putExtra(MainActivity.ALT_MSG_ID, alt);

        activity.startForegroundService(intent);
        isMockServStart = true;

        activity.sendBroadcast(new Intent(MainActivity.ACTION_START_MOCK_LOCATION));
    }

    private void stopGoLocation() {
        unbindAndStopService();

        activity.sendBroadcast(new Intent(MainActivity.ACTION_STOP_MOCK_LOCATION));
    }

    // 从偏好读取模拟高度，集中处理默认值与类型转换（消除两处重复）
    private double getAltitude() {
        return Double.parseDouble(prefs.getString("setting_altitude", DEFAULT_ALTITUDE));
    }
}
