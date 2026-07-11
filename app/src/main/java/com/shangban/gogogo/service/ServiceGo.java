package com.shangban.gogogo.service;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.location.provider.ProviderProperties;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Message;
import android.os.Process;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.reflect.Field;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;

import com.elvishew.xlog.XLog;
import com.shangban.gogogo.MainActivity;
import com.shangban.gogogo.R;
import com.shangban.gogogo.joystick.JoyStick;

public class ServiceGo extends Service {
    // 定位相关变量
    public static final double DEFAULT_LAT = 36.667662;
    public static final double DEFAULT_LNG = 117.027707;
    public static final double DEFAULT_ALT = 55.0D;
    public static final float DEFAULT_BEA = 0.0F;
    private double mCurLat = DEFAULT_LAT;
    private double mCurLng = DEFAULT_LNG;
    private double mCurAlt = DEFAULT_ALT;
    private float mCurBea = DEFAULT_BEA;
    private double mSpeed = 1.2;        /* 默认的速度，单位 m/s */
    private static final int HANDLER_MSG_ID = 0;
    private static final String SERVICE_GO_HANDLER_NAME = "ServiceGoLocation";
    private LocationManager mLocManager;
    private HandlerThread mLocHandlerThread;
    private Handler mLocHandler;
    private boolean isStop = false;
    // 随机噪声，让位置有小幅波动，更接近真实GPS
    private final Random mRandom = new Random();
    private final SimpleDateFormat mNmeaTimeFormat = new SimpleDateFormat("HHmmss.SSS", Locale.US);
    private final SimpleDateFormat mNmeaDateFormat = new SimpleDateFormat("ddMMyy", Locale.US);
    // 常用的 GPS 卫星 PRN 编号池（实际在轨卫星）
    private static final int[] PRN_POOL = {
            1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20,
            21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32
    };
    private int[] mSelectedPrns;
    private int[] mSatElevations;
    private int[] mSatAzimuths;
    private float[] mSatSnrs;
    private int mSatCount = 8;
    // 通知栏消息
    private static final int SERVICE_GO_NOTE_ID = 1;
    private static final String SERVICE_GO_NOTE_ACTION_JOYSTICK_SHOW = "ShowJoyStick";
    private static final String SERVICE_GO_NOTE_ACTION_JOYSTICK_HIDE = "HideJoyStick";
    private static final String SERVICE_GO_NOTE_CHANNEL_ID = "SERVICE_GO_NOTE";
    private static final String SERVICE_GO_NOTE_CHANNEL_NAME = "SERVICE_GO_NOTE";
    private NoteActionReceiver mActReceiver;
    // 摇杆相关
    private JoyStick mJoyStick;

    private final ServiceGoBinder mBinder = new ServiceGoBinder();

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    @Override
    public void onCreate() {
        super.onCreate();

        mLocManager = (LocationManager) this.getSystemService(Context.LOCATION_SERVICE);

        removeTestProviderNetwork();
        addTestProviderNetwork();

        removeTestProviderGPS();
        addTestProviderGPS();

        removeTestProviderPassive();
        addTestProviderPassive();

        // 部分 App（含今日水印相机）使用融合定位，加一个 FUSED_PROVIDER
        removeTestProviderFused();
        addTestProviderFused();

        initSatellites();

        initGoLocation();

        initNotification();

        initJoyStick();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        mCurLng = intent.getDoubleExtra(MainActivity.LNG_MSG_ID, DEFAULT_LNG);
        mCurLat = intent.getDoubleExtra(MainActivity.LAT_MSG_ID, DEFAULT_LAT);
        mCurAlt = intent.getDoubleExtra(MainActivity.ALT_MSG_ID, DEFAULT_ALT);

        mJoyStick.setCurrentPosition(mCurLng, mCurLat, mCurAlt);

        return super.onStartCommand(intent, flags, startId);
    }

    @Override
    public void onDestroy() {
        isStop = true;
        mLocHandler.removeMessages(HANDLER_MSG_ID);
        mLocHandlerThread.quit();

        mJoyStick.destroy();

        removeTestProviderNetwork();
        removeTestProviderGPS();
        removeTestProviderPassive();
        removeTestProviderFused();

        unregisterReceiver(mActReceiver);
        stopForeground(STOP_FOREGROUND_REMOVE);

        super.onDestroy();
    }

    private void initNotification() {
        mActReceiver = new NoteActionReceiver();
        IntentFilter filter = new IntentFilter();
        filter.addAction(SERVICE_GO_NOTE_ACTION_JOYSTICK_SHOW);
        filter.addAction(SERVICE_GO_NOTE_ACTION_JOYSTICK_HIDE);
        registerReceiver(mActReceiver, filter);

        NotificationChannel mChannel = new NotificationChannel(SERVICE_GO_NOTE_CHANNEL_ID, SERVICE_GO_NOTE_CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT);
        NotificationManager notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);

        if (notificationManager != null) {
            notificationManager.createNotificationChannel(mChannel);
        }

        //准备intent
        Intent clickIntent = new Intent(this, MainActivity.class);
        PendingIntent clickPI = PendingIntent.getActivity(this, 1, clickIntent, PendingIntent.FLAG_IMMUTABLE);
        Intent showIntent = new Intent(SERVICE_GO_NOTE_ACTION_JOYSTICK_SHOW);
        PendingIntent showPendingPI = PendingIntent.getBroadcast(this, 0, showIntent, PendingIntent.FLAG_IMMUTABLE);
        Intent hideIntent = new Intent(SERVICE_GO_NOTE_ACTION_JOYSTICK_HIDE);
        PendingIntent hidePendingPI = PendingIntent.getBroadcast(this, 0, hideIntent, PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new NotificationCompat.Builder(this, SERVICE_GO_NOTE_CHANNEL_ID)
                .setChannelId(SERVICE_GO_NOTE_CHANNEL_ID)
                .setContentTitle(getResources().getString(R.string.app_name))
                .setContentText(getResources().getString(R.string.app_service_tips))
                .setContentIntent(clickPI)
                .addAction(new NotificationCompat.Action(null, getResources().getString(R.string.note_show), showPendingPI))
                .addAction(new NotificationCompat.Action(null, getResources().getString(R.string.note_hide), hidePendingPI))
                .setSmallIcon(R.mipmap.ic_launcher)
                .build();

        startForeground(SERVICE_GO_NOTE_ID, notification);
    }

    private void initJoyStick() {
        mJoyStick = new JoyStick(this);
        mJoyStick.setListener(new JoyStick.JoyStickClickListener() {
            @Override
            public void onMoveInfo(double speed, double disLng, double disLat, double angle) {
                mSpeed = speed;
                // 根据当前的经纬度和距离，计算下一个经纬度
                // Latitude: 1 deg = 110.574 km // 纬度的每度的距离大约为 110.574km
                // Longitude: 1 deg = 111.320*cos(latitude) km  // 经度的每度的距离从0km到111km不等
                // 具体见：http://wp.mlab.tw/?p=2200
                mCurLng += disLng / (111.320 * Math.cos(Math.abs(mCurLat) * Math.PI / 180));
                mCurLat += disLat / 110.574;
                mCurBea = (float) angle;
            }

            @Override
            public void onPositionInfo(double lng, double lat, double alt) {
                mCurLng = lng;
                mCurLat = lat;
                mCurAlt = alt;
            }
        });
        mJoyStick.show();
    }

    private void initGoLocation() {
        // 创建 HandlerThread 实例，第一个参数是线程的名字
        mLocHandlerThread = new HandlerThread(SERVICE_GO_HANDLER_NAME, Process.THREAD_PRIORITY_FOREGROUND);
        // 启动 HandlerThread 线程
        mLocHandlerThread.start();
        // Handler 对象与 HandlerThread 的 Looper 对象的绑定
        mLocHandler = new Handler(mLocHandlerThread.getLooper()) {
            // 这里的Handler对象可以看作是绑定在HandlerThread子线程中，所以handlerMessage里的操作是在子线程中运行的
            @Override
            public void handleMessage(@NonNull Message msg) {
                try {
                    // 首次定位立即发送，不延迟，之后每100ms更新
                    if (msg.arg1 != 0) {
                        Thread.sleep(100);
                    }

                    if (!isStop) {
                        setLocationNetwork();
                        setLocationGPS();
                        setLocationPassive();
                        setLocationFused();
                        writeCoordsForXposed(); // 写入共享坐标，供 Xposed 模块读取

                        sendEmptyMessage(HANDLER_MSG_ID);
                    }
                } catch (InterruptedException e) {
                    XLog.e("SERVICEGO: ERROR - handleMessage");
                    Thread.currentThread().interrupt();
                }
            }
        };

        // 先立即发一次位置（arg1=0 标记首次，不 sleep），让 今日水印相机等应用能立即收到
        Message firstMsg = mLocHandler.obtainMessage(HANDLER_MSG_ID);
        firstMsg.arg1 = 0; // 首次标记
        mLocHandler.sendMessage(firstMsg);
    }

    // 初始化卫星信息（模拟8~10颗可见卫星，每隔几分钟重新选星更真实）
    private void initSatellites() {
        mSatCount = 8 + mRandom.nextInt(3); // 8~10颗卫星
        mSelectedPrns = new int[mSatCount];
        mSatElevations = new int[mSatCount];
        mSatAzimuths = new int[mSatCount];
        mSatSnrs = new float[mSatCount];

        boolean[] used = new boolean[PRN_POOL.length];
        int cnt = 0;
        while (cnt < mSatCount) {
            int idx = mRandom.nextInt(PRN_POOL.length);
            if (!used[idx]) {
                used[idx] = true;
                mSelectedPrns[cnt] = PRN_POOL[idx];
                mSatElevations[cnt] = 5 + mRandom.nextInt(80);   // 仰角 5~85度
                mSatAzimuths[cnt] = mRandom.nextInt(360);          // 方位角 0~359度
                mSatSnrs[cnt] = 22 + mRandom.nextFloat() * 26;    // 信噪比 22~48 dBHz
                cnt++;
            }
        }
    }

    // 生成并注入 GGA/GSA/GSV/RMC 四条 NMEA 语句，模拟真实GPS信号
    // 使用反射调用 setTestProviderNmea（API 16+，但在新版SDK中已被隐藏）
    private void injectNmeaSentences() {
        try {
            String gga = buildGGA();
            String gsa = buildGSA();
            String rmc = buildRMC();

            // 通过反射获取 setTestProviderNmea 方法（运行时存在，编译SDK中可能被隐藏）
            java.lang.reflect.Method setNmea = LocationManager.class.getDeclaredMethod(
                    "setTestProviderNmea", String.class, String.class, long.class);
            long timestamp = SystemClock.elapsedRealtimeNanos();

            setNmea.invoke(mLocManager, LocationManager.GPS_PROVIDER, gga, timestamp);
            setNmea.invoke(mLocManager, LocationManager.GPS_PROVIDER, gsa, timestamp);
            setNmea.invoke(mLocManager, LocationManager.GPS_PROVIDER, rmc, timestamp);

            String[] gsvs = buildGSV();
            for (String gsv : gsvs) {
                setNmea.invoke(mLocManager, LocationManager.GPS_PROVIDER, gsv, timestamp);
            }
        } catch (Exception e) {
            // NMEA 注入为辅助手段，失败不影响主定位
        }
    }

    // $GPGGA - 全球定位系统固定数据（时间、位置、卫星数、海拔）
    private String buildGGA() {
        String latStr = nmeaLatStr(mCurLat);
        String lonStr = nmeaLonStr(mCurLng);
        String latDir = mCurLat >= 0 ? "N" : "S";
        String lonDir = mCurLng >= 0 ? "E" : "W";
        String time = mNmeaTimeFormat.format(new Date());
        String hdop = String.format(Locale.US, "%.1f", 0.5f + mRandom.nextFloat() * 1.5f);
        String alt = String.format(Locale.US, "%.1f", mCurAlt + (mRandom.nextDouble() - 0.5) * 3);
        String geoid = String.format(Locale.US, "%.1f", 35.0 + mRandom.nextDouble() * 10);
        String raw = String.format(Locale.US, "GPGGA,%s,%s,%s,%s,%s,1,%02d,%s,%s,M,%s,M,,",
                time, latStr, latDir, lonStr, lonDir, mSatCount, hdop, alt, geoid);
        return "$" + raw + "*" + nmeaChecksum(raw);
    }

    // $GPGSA - 精度因子与活跃卫星
    private String buildGSA() {
        StringBuilder sb = new StringBuilder("GPGSA,A,3");
        for (int i = 0; i < mSatCount; i++) {
            sb.append(String.format(Locale.US, ",%02d", mSelectedPrns[i]));
        }
        for (int i = mSatCount; i < 12; i++) {
            sb.append(",");
        }
        float pdop = 1.0f + mRandom.nextFloat() * 2.0f;
        float hdop = 0.5f + mRandom.nextFloat() * 1.0f;
        float vdop = 0.8f + mRandom.nextFloat() * 1.5f;
        sb.append(String.format(Locale.US, ",%.1f,%.1f,%.1f", pdop, hdop, vdop));
        String raw = sb.toString();
        return "$" + raw + "*" + nmeaChecksum(raw);
    }

    // $GPGSV - 可见卫星信息（可能分多条）
    private String[] buildGSV() {
        int msgs = (mSatCount + 3) / 4;
        String[] result = new String[msgs];
        for (int m = 0; m < msgs; m++) {
            StringBuilder sb = new StringBuilder("GPGSV");
            sb.append(String.format(Locale.US, ",%d,%d,%02d", msgs, m + 1, mSatCount));
            int start = m * 4;
            int end = Math.min(start + 4, mSatCount);
            for (int i = start; i < end; i++) {
                sb.append(String.format(Locale.US, ",%02d,%02d,%03d,%.0f",
                        mSelectedPrns[i], mSatElevations[i], mSatAzimuths[i], mSatSnrs[i]));
            }
            String raw = sb.toString();
            result[m] = "$" + raw + "*" + nmeaChecksum(raw);
        }
        return result;
    }

    // $GPRMC - 推荐最小定位信息
    private String buildRMC() {
        String time = mNmeaTimeFormat.format(new Date());
        String date = mNmeaDateFormat.format(new Date());
        String latStr = nmeaLatStr(mCurLat);
        String lonStr = nmeaLonStr(mCurLng);
        String latDir = mCurLat >= 0 ? "N" : "S";
        String lonDir = mCurLng >= 0 ? "E" : "W";
        float speedKnots = (float) (mSpeed * 1.94384f);  // m/s → 海里/小时
        float magVar = 5.0f + mRandom.nextFloat() * 10.0f;
        String raw = String.format(Locale.US, "GPRMC,%s,A,%s,%s,%s,%s,%.1f,%.1f,%s,,%.1f,W",
                time, latStr, latDir, lonStr, lonDir, speedKnots, mCurBea, date, magVar);
        return "$" + raw + "*" + nmeaChecksum(raw);
    }

    // 纬度 → NMEA 度分格式 ddmm.mmmm
    private String nmeaLatStr(double lat) {
        double abs = Math.abs(lat);
        int deg = (int) abs;
        double min = (abs - deg) * 60.0;
        return String.format(Locale.US, "%02d%07.4f", deg, min);
    }

    // 经度 → NMEA 度分格式 dddmm.mmmm
    private String nmeaLonStr(double lon) {
        double abs = Math.abs(lon);
        int deg = (int) abs;
        double min = (abs - deg) * 60.0;
        return String.format(Locale.US, "%03d%07.4f", deg, min);
    }

    // NMEA 校验和：$ 与 * 之间所有字符的异或（大写十六进制）
    private String nmeaChecksum(String nmea) {
        int checksum = 0;
        for (int i = 0; i < nmea.length(); i++) {
            checksum ^= (byte) nmea.charAt(i);
        }
        return String.format(Locale.US, "%02X", checksum & 0xFF);
    }

    // 将当前坐标写入文件，供 Xposed 模块在微信/水印相机等 App 中读取
    private void writeCoordsForXposed() {
        try {
            // 写入 /data/data/com.shangban.gogogo/files/mock_coords.txt
            // 格式: lng,lat,alt,speed,bearing
            File dir = new File(getFilesDir(), ".");
            File file = new File(dir, "mock_coords.txt");
            PrintWriter pw = new PrintWriter(new FileWriter(file, false));
            pw.printf(Locale.US, "%f,%f,%f,%f,%f%n", mCurLng, mCurLat, mCurAlt, mSpeed, mCurBea);
            pw.close();
        } catch (Exception e) {
            // 写文件失败不影响主功能
        }
    }

    private void removeTestProviderGPS() {
        try {
            if (mLocManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false);
                mLocManager.removeTestProvider(LocationManager.GPS_PROVIDER);
            }
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - removeTestProviderGPS");
        }
    }

    // 注意下面临时添加 @SuppressLint("wrongconstant") 以处理 addTestProvider 参数值的 lint 错误
    @SuppressLint("wrongconstant")
    private void addTestProviderGPS() {
        try {
            // 注意，由于 android api 问题，下面的参数会提示错误(以下参数是通过相关API获取的真实GPS参数，不是随便写的)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mLocManager.addTestProvider(LocationManager.GPS_PROVIDER, false, true, false,
                        false, true, true, true, ProviderProperties.POWER_USAGE_HIGH, ProviderProperties.ACCURACY_FINE);
            } else {
                mLocManager.addTestProvider(LocationManager.GPS_PROVIDER, false, true, false,
                        false, true, true, true, Criteria.POWER_HIGH, Criteria.ACCURACY_FINE);
            }
            if (!mLocManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true);
            }
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - addTestProviderGPS");
        }
    }

    // 每次循环微调卫星信噪比，模拟真实卫星信号波动
    private void updateSatelliteSnr() {
        for (int i = 0; i < mSatCount; i++) {
            float delta = (mRandom.nextFloat() - 0.5f) * 4.0f; // ±2 dBHz 波动
            mSatSnrs[i] = Math.max(18, Math.min(50, mSatSnrs[i] + delta));
            // 每50次循环（约5秒）微调一次仰角/方位角，模拟卫星运动
            if (mRandom.nextInt(50) == 0) {
                mSatElevations[i] = Math.max(3, Math.min(87, mSatElevations[i] + (mRandom.nextInt(7) - 3)));
                mSatAzimuths[i] = (mSatAzimuths[i] + mRandom.nextInt(5) - 2 + 360) % 360;
            }
        }
    }

    // 通过反射强行抹掉 Location 的模拟标记，让 isFromMockProvider() 返回 false
    // Color OS 自身已有处理，此方法作为后备增强
    private void bypassMockProviderFlag(Location loc) {
        try {
            // Android 6~12 常用字段名
            Field mockField = Location.class.getDeclaredField("mMock");
            mockField.setAccessible(true);
            mockField.set(loc, false);
        } catch (Exception ignored) {
        }
        try {
            // Android 13+ 可能的字段名
            Field mockField = Location.class.getDeclaredField("mIsFromMockProvider");
            mockField.setAccessible(true);
            mockField.set(loc, false);
        } catch (Exception ignored) {
        }
    }

    private void setLocationGPS() {
        try {
            // 添加微小随机抖动（1~3米），模拟真实GPS天然波动
            double jitterLat = (mRandom.nextDouble() - 0.5) * 0.00003;  // ~1-3米纬度抖动
            double jitterLng = (mRandom.nextDouble() - 0.5) * 0.00003;  // ~1-3米经度抖动

            // 每次更新前微调卫星信噪比
            updateSatelliteSnr();

            // 尽可能模拟真实的 GPS 数据
            Location loc = new Location(LocationManager.GPS_PROVIDER);
            loc.setAccuracy(3.0f + mRandom.nextFloat() * 5.0f);         // 精度 3~8 米
            loc.setAltitude(mCurAlt + (mRandom.nextDouble() - 0.5) * 2); // 高度微小抖动±1米
            loc.setBearing(mCurBea);                                      // 方向（度）
            loc.setLatitude(mCurLat + jitterLat);                         // 纬度（度）
            loc.setLongitude(mCurLng + jitterLng);                        // 经度（度）
            loc.setTime(System.currentTimeMillis());                     // 本地时间
            loc.setSpeed((float) mSpeed);
            loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            // API 26+ 添加速度/方向精度，使定位更真实
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try { loc.setSpeedAccuracyMetersPerSecond(0.5f + mRandom.nextFloat()); } catch (Exception ignored) {}
                try { loc.setBearingAccuracyDegrees(3.0f + mRandom.nextFloat() * 10.0f); } catch (Exception ignored) {}
                try { loc.setVerticalAccuracyMeters(2.0f + mRandom.nextFloat() * 5.0f); } catch (Exception ignored) {}
            }
            Bundle bundle = new Bundle();
            bundle.putInt("satellites", mSatCount);                      // 卫星数量与实际NMEA一致
            bundle.putInt("satellites_used", mSatCount);
            bundle.putInt("satellites_in_view", mSatCount);
            bundle.putFloat("gnss_snr_avg", mSatSnrs[0]);               // GNSS 平均信噪比
            // 加入 HDOP/VDOP/PDOP 值，模拟 GNSS 定位质量
            bundle.putFloat("H_DOP", 0.5f + mRandom.nextFloat() * 1.5f);
            bundle.putFloat("V_DOP", 0.8f + mRandom.nextFloat() * 2.0f);
            bundle.putFloat("P_DOP", 1.0f + mRandom.nextFloat() * 2.5f);
            loc.setExtras(bundle);

            // 反射抹除模拟标记，绕过 isFromMockProvider() 检测
            bypassMockProviderFlag(loc);

            mLocManager.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc);

            // 每次更新位置时，同时注入NMEA数据（让应用能监听到卫星信号）
            injectNmeaSentences();
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - setLocationGPS");
        }
    }

    private void removeTestProviderNetwork() {
        try {
            if (mLocManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.NETWORK_PROVIDER, false);
                mLocManager.removeTestProvider(LocationManager.NETWORK_PROVIDER);
            }
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - removeTestProviderNetwork");
        }
    }

    // 注意下面临时添加 @SuppressLint("wrongconstant") 以处理 addTestProvider 参数值的 lint 错误
    @SuppressLint("wrongconstant")
    private void addTestProviderNetwork() {
        try {
            // 注意，由于 android api 问题，下面的参数会提示错误(以下参数是通过相关API获取的真实NETWORK参数，不是随便写的)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mLocManager.addTestProvider(LocationManager.NETWORK_PROVIDER, true, false,
                        true, true, true, true,
                        true, ProviderProperties.POWER_USAGE_LOW, ProviderProperties.ACCURACY_COARSE);
            } else {
                mLocManager.addTestProvider(LocationManager.NETWORK_PROVIDER, true, false,
                        true, true, true, true,
                        true, Criteria.POWER_LOW, Criteria.ACCURACY_COARSE);
            }
            if (!mLocManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.NETWORK_PROVIDER, true);
            }
        } catch (SecurityException e) {
            XLog.e("SERVICEGO: ERROR - addTestProviderNetwork");
        }
    }

    private void setLocationNetwork() {
        try {
            // Network 定位也加抖动，与 GPS 保持一致
            double jitterLat = (mRandom.nextDouble() - 0.5) * 0.00005;
            double jitterLng = (mRandom.nextDouble() - 0.5) * 0.00005;

            // 尽可能模拟真实的 NETWORK 数据
            Location loc = new Location(LocationManager.NETWORK_PROVIDER);
            loc.setAccuracy(20.0f + mRandom.nextFloat() * 30.0f);  // Network 精度较低 20~50米
            loc.setAltitude(mCurAlt + (mRandom.nextDouble() - 0.5) * 5);
            loc.setBearing(mCurBea);                                   // 方向（度）
            loc.setLatitude(mCurLat + jitterLat);                      // 纬度（度）
            loc.setLongitude(mCurLng + jitterLng);                     // 经度（度）
            loc.setTime(System.currentTimeMillis());                   // 本地时间
            loc.setSpeed((float) mSpeed);
            loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());

            mLocManager.setTestProviderLocation(LocationManager.NETWORK_PROVIDER, loc);
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - setLocationNetwork");
        }
    }

    // ==================== PASSIVE_PROVIDER 模拟 ====================
    private void removeTestProviderPassive() {
        try {
            if (mLocManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.PASSIVE_PROVIDER, false);
                mLocManager.removeTestProvider(LocationManager.PASSIVE_PROVIDER);
            }
        } catch (Exception e) {
            // PASSIVE 有时不可移除，忽略
        }
    }

    @SuppressLint("wrongconstant")
    private void addTestProviderPassive() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mLocManager.addTestProvider(LocationManager.PASSIVE_PROVIDER, false, true, false,
                        false, true, true, true, ProviderProperties.POWER_USAGE_HIGH, ProviderProperties.ACCURACY_FINE);
            } else {
                mLocManager.addTestProvider(LocationManager.PASSIVE_PROVIDER, false, true, false,
                        false, true, true, true, Criteria.POWER_HIGH, Criteria.ACCURACY_FINE);
            }
            if (!mLocManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.PASSIVE_PROVIDER, true);
            }
        } catch (Exception e) {
            // PASSIVE 有时不可添加，忽略
        }
    }

    private void setLocationPassive() {
        try {
            Location loc = new Location(LocationManager.PASSIVE_PROVIDER);
            loc.setAccuracy(Criteria.ACCURACY_FINE);
            loc.setAltitude(mCurAlt);
            loc.setBearing(mCurBea);
            loc.setLatitude(mCurLat);
            loc.setLongitude(mCurLng);
            loc.setTime(System.currentTimeMillis());
            loc.setSpeed((float) mSpeed);
            loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());

            mLocManager.setTestProviderLocation(LocationManager.PASSIVE_PROVIDER, loc);
        } catch (Exception e) {
            // PASSIVE 注入失败不影响主功能
        }
    }

    // ==================== FUSED_PROVIDER 模拟 ====================
    private void removeTestProviderFused() {
        try {
            if (mLocManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.FUSED_PROVIDER, false);
                mLocManager.removeTestProvider(LocationManager.FUSED_PROVIDER);
            }
        } catch (Exception e) {
            // FUSED 通常不可移除，忽略
        }
    }

    @SuppressLint("wrongconstant")
    private void addTestProviderFused() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mLocManager.addTestProvider(LocationManager.FUSED_PROVIDER, true, true, false,
                        false, true, true, true, ProviderProperties.POWER_USAGE_HIGH, ProviderProperties.ACCURACY_FINE);
            } else {
                mLocManager.addTestProvider(LocationManager.FUSED_PROVIDER, true, true, false,
                        false, true, true, true, Criteria.POWER_HIGH, Criteria.ACCURACY_FINE);
            }
            if (!mLocManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.FUSED_PROVIDER, true);
            }
        } catch (Exception e) {
            // FUSED 通常不可添加，忽略
        }
    }

    private void setLocationFused() {
        try {
            Location loc = new Location(LocationManager.FUSED_PROVIDER);
            loc.setAccuracy(5.0f + mRandom.nextFloat() * 10.0f);
            loc.setAltitude(mCurAlt + (mRandom.nextDouble() - 0.5) * 2);
            loc.setBearing(mCurBea);
            loc.setLatitude(mCurLat);
            loc.setLongitude(mCurLng);
            loc.setTime(System.currentTimeMillis());
            loc.setSpeed((float) mSpeed);
            loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            Bundle bundle = new Bundle();
            bundle.putInt("satellites", mSatCount);
            loc.setExtras(bundle);

            mLocManager.setTestProviderLocation(LocationManager.FUSED_PROVIDER, loc);
        } catch (Exception e) {
            // FUSED 注入失败不影响主功能
        }
    }

    public class NoteActionReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (action != null) {
                if (action.equals(SERVICE_GO_NOTE_ACTION_JOYSTICK_SHOW)) {
                    mJoyStick.show();
                }

                if (action.equals(SERVICE_GO_NOTE_ACTION_JOYSTICK_HIDE)) {
                    mJoyStick.hide();
                }
            }
        }
    }

    public class ServiceGoBinder extends Binder {
        public void setPosition(double lng, double lat, double alt) {
            mLocHandler.removeMessages(HANDLER_MSG_ID);
            mCurLng = lng;
            mCurLat = lat;
            mCurAlt = alt;
            mLocHandler.sendEmptyMessage(HANDLER_MSG_ID);
            mJoyStick.setCurrentPosition(mCurLng, mCurLat, mCurAlt);
        }
    }
}


