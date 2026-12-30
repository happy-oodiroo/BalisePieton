package com.balisepieton.flash;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;

public class ShakeDetector implements SensorEventListener {

    public static final int SENSITIVITY_LIGHT = 0;
    public static final int SENSITIVITY_MEDIUM = 1;
    public static final int SENSITIVITY_STRONG = 2;

    private static final long MIN_PEAK_GAP_MS = 120L;
    private static final long MAX_PEAK_WINDOW_MS = 650L;
    private static final long GLOBAL_COOLDOWN_MS = 1400L;

    private static volatile long sLastTriggerElapsedMs = 0L;

    public interface OnShakeListener {
        void onShake();
    }

    private final SensorManager sensorManager;
    private final Sensor accelerometer;
    private final OnShakeListener listener;

    private boolean active = false;
    private int sensitivity = SENSITIVITY_MEDIUM;
    private long firstPeakElapsedMs = 0L;

    public ShakeDetector(Context context, OnShakeListener listener) {
        this.sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        this.accelerometer = sensorManager != null
                ? sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                : null;
        this.listener = listener;
    }

    public boolean isSupported() {
        return accelerometer != null;
    }

    public void setSensitivity(int sensitivity) {
        this.sensitivity = Math.max(SENSITIVITY_LIGHT, Math.min(SENSITIVITY_STRONG, sensitivity));
    }

    public void start() {
        if (active || sensorManager == null || accelerometer == null) {
            return;
        }
        firstPeakElapsedMs = 0L;
        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        active = true;
    }

    public void stop() {
        if (!active || sensorManager == null) {
            return;
        }
        sensorManager.unregisterListener(this);
        active = false;
        firstPeakElapsedMs = 0L;
    }

    private float getThresholdG() {
        switch (sensitivity) {
            case SENSITIVITY_LIGHT:
                return 1.85f;
            case SENSITIVITY_STRONG:
                return 2.95f;
            case SENSITIVITY_MEDIUM:
            default:
                return 2.35f;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.values == null || event.values.length < 3) {
            return;
        }
        float gx = event.values[0] / SensorManager.GRAVITY_EARTH;
        float gy = event.values[1] / SensorManager.GRAVITY_EARTH;
        float gz = event.values[2] / SensorManager.GRAVITY_EARTH;
        float gForce = (float) Math.sqrt(gx * gx + gy * gy + gz * gz);

        if (gForce < getThresholdG()) {
            return;
        }

        long now = SystemClock.elapsedRealtime();
        if (now - sLastTriggerElapsedMs < GLOBAL_COOLDOWN_MS) {
            return;
        }

        if (firstPeakElapsedMs == 0L || (now - firstPeakElapsedMs) > MAX_PEAK_WINDOW_MS) {
            firstPeakElapsedMs = now;
        } else if ((now - firstPeakElapsedMs) >= MIN_PEAK_GAP_MS) {
            firstPeakElapsedMs = 0L;
            sLastTriggerElapsedMs = now;
            if (listener != null) {
                listener.onShake();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Not needed
    }
}
