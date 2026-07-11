package com.shangban.gogogo;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * 传感器控制器
 * 管理加速度计和地磁传感器，计算设备朝向角度
 */
public class SensorController {

    private SensorManager mSensorManager;
    private Sensor mSensorAccelerometer;
    private Sensor mSensorMagnetic;
    private float[] mAccValues = new float[3];
    private float[] mMagValues = new float[3];
    private final float[] mR = new float[9];
    private final float[] mDirectionValues = new float[3];

    /** 当前设备朝向角度 0~360 */
    public float mCurrentDirection = 0.0f;

    private final SensorEventListener mListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent sensorEvent) {
            if (sensorEvent.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
                mAccValues = sensorEvent.values;
            } else if (sensorEvent.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
                mMagValues = sensorEvent.values;
            }

            SensorManager.getRotationMatrix(mR, null, mAccValues, mMagValues);
            SensorManager.getOrientation(mR, mDirectionValues);
            mCurrentDirection = (float) Math.toDegrees(mDirectionValues[0]);
            if (mCurrentDirection < 0) {
                mCurrentDirection += 360;
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    /** 初始化并注册传感器监听 */
    public void init(Context context) {
        mSensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        if (mSensorManager == null) return;

        mSensorAccelerometer = mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (mSensorAccelerometer != null) {
            mSensorManager.registerListener(mListener, mSensorAccelerometer, SensorManager.SENSOR_DELAY_UI);
        }

        mSensorMagnetic = mSensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        if (mSensorMagnetic != null) {
            mSensorManager.registerListener(mListener, mSensorMagnetic, SensorManager.SENSOR_DELAY_UI);
        }
    }

    public void registerListener() {
        if (mSensorManager == null || mSensorAccelerometer == null || mSensorMagnetic == null) return;
        mSensorManager.registerListener(mListener, mSensorAccelerometer, SensorManager.SENSOR_DELAY_UI);
        mSensorManager.registerListener(mListener, mSensorMagnetic, SensorManager.SENSOR_DELAY_UI);
    }

    public void unregisterListener() {
        if (mSensorManager != null) {
            mSensorManager.unregisterListener(mListener);
        }
    }
}
