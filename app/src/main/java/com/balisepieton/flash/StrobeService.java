package com.balisepieton.flash;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.Locale;

public class StrobeService extends Service implements StrobeController.Callback {

    public static final String PREFS_NAME = "balise_pieton_prefs";
    public static final String KEY_FREQ = "frequency_hz";
    public static final String KEY_SOS = "sos_mode";
    public static final String KEY_MODE = "flash_mode";
    public static final String KEY_VOLUME = "volume_enabled";
    public static final String KEY_STRENGTH = "strength_level";
    public static final String KEY_DUTY = "duty_cycle_pct";
    public static final String KEY_TIMER_MIN = "timer_minutes";
    public static final String KEY_BATTERY_CUTOFF_ENABLED = "battery_cutoff_enabled";
    public static final String KEY_BATTERY_CUTOFF_PCT = "battery_cutoff_pct";
    public static final String KEY_AUTO_START = "auto_start_enabled";
    public static final String KEY_SHAKE_ENABLED = "shake_enabled";
    public static final String KEY_SHAKE_SENSITIVITY = "shake_sensitivity";

    public static final String ACTION_START = "com.balisepieton.flash.ACTION_START";
    public static final String ACTION_STOP = "com.balisepieton.flash.ACTION_STOP";
    public static final String ACTION_TOGGLE = "com.balisepieton.flash.ACTION_TOGGLE";
    public static final String ACTION_SYNC = "com.balisepieton.flash.ACTION_SYNC";

    public static final String BROADCAST_STATE = "com.balisepieton.flash.BROADCAST_STATE";
    public static final String EXTRA_RUNNING = "extra_running";
    public static final String EXTRA_ERROR = "extra_error";

    private static final String CHANNEL_ID = "balise_strobe_channel";
    private static final int NOTIFICATION_ID = 1001;

    private static volatile boolean sRunning = false;
    private static volatile String sLastError = null;
    private static volatile long sTimerEndElapsedMs = 0L;

    public static class BatteryInfo {
        public final int percent;
        public final boolean charging;

        public BatteryInfo(int percent, boolean charging) {
            this.percent = percent;
            this.charging = charging;
        }
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private StrobeController strobeController;
    private ShakeDetector shakeDetector;
    private boolean batteryReceiverRegistered = false;
    private int activeTimerMinutesSetting = 0;

    private final Runnable timerStopRunnable = () -> {
        if (sRunning) {
            Context loc = LocaleHelper.wrap(StrobeService.this);
            sLastError = loc.getString(R.string.info_timer_finished);
            vibrateShort(70);
            stopStrobeAndService();
        }
    };

    private final Runnable notifTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!sRunning || sTimerEndElapsedMs <= 0L) {
                return;
            }
            updateNotification();
            mainHandler.postDelayed(this, 15_000L);
        }
    };

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!sRunning || intent == null) {
                return;
            }
            BatteryInfo info = parseBatteryIntent(intent);
            checkBatteryCutoff(info);
        }
    };

    public static boolean isRunning() {
        return sRunning;
    }

    public static String getLastError() {
        return sLastError;
    }

    public static void clearLastError() {
        sLastError = null;
    }

    public static long getRemainingTimerMs() {
        if (!sRunning || sTimerEndElapsedMs <= 0L) {
            return 0L;
        }
        long remaining = sTimerEndElapsedMs - SystemClock.elapsedRealtime();
        return Math.max(0L, remaining);
    }

    public static String formatCountdown(long remainingMs) {
        long totalSec = (remainingMs + 999L) / 1000L;
        long mins = totalSec / 60L;
        long secs = totalSec % 60L;
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }

    public static int readSavedFlashMode(SharedPreferences prefs) {
        if (prefs.contains(KEY_MODE)) {
            return prefs.getInt(KEY_MODE, StrobeController.MODE_NORMAL);
        }
        return prefs.getBoolean(KEY_SOS, false)
                ? StrobeController.MODE_SOS
                : StrobeController.MODE_NORMAL;
    }

    public static String getCurrentModeLabel(Context loc, SharedPreferences prefs) {
        int mode = readSavedFlashMode(prefs);
        if (mode == StrobeController.MODE_SOS) {
            return loc.getString(R.string.mode_sos);
        }
        if (mode == StrobeController.MODE_DOUBLE_FLASH) {
            return loc.getString(R.string.mode_double);
        }
        int freq = prefs.getInt(KEY_FREQ, 6);
        return freq == 0 ? loc.getString(R.string.mode_steady) : (freq + " Hz");
    }

    public static BatteryInfo readBatteryInfo(Context context) {
        try {
            Intent intent = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent != null) {
                return parseBatteryIntent(intent);
            }
        } catch (Exception ignored) {
        }
        return new BatteryInfo(-1, false);
    }

    private static BatteryInfo parseBatteryIntent(Intent intent) {
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        int pct = (level >= 0 && scale > 0) ? Math.round((level * 100f) / scale) : -1;
        return new BatteryInfo(pct, charging);
    }

    public static void sendCommand(Context context, String action) {
        Intent intent = new Intent(context, StrobeService.class);
        intent.setAction(action);

        boolean needsStartForeground = ACTION_START.equals(action)
                || (ACTION_TOGGLE.equals(action) && !sRunning);

        if (needsStartForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else if (sRunning || ACTION_STOP.equals(action) || ACTION_SYNC.equals(action)) {
            if (sRunning || ACTION_START.equals(action)) {
                try {
                    context.startService(intent);
                } catch (IllegalStateException e) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent);
                    }
                }
            } else if (ACTION_STOP.equals(action)) {
                context.stopService(intent);
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureNotificationChannel();
        strobeController = new StrobeController(this, this);
        shakeDetector = new ShakeDetector(this, () -> {
            if (sRunning) {
                vibrateShort(50);
                stopStrobeAndService();
            }
        });
        applyPrefsToController();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;

        if (ACTION_STOP.equals(action)) {
            sLastError = null;
            stopStrobeAndService();
            return START_NOT_STICKY;
        }

        if (ACTION_SYNC.equals(action)) {
            applyPrefsToController();
            if (sRunning) {
                SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
                int newTimerMin = prefs.getInt(KEY_TIMER_MIN, 0);
                if (newTimerMin != activeTimerMinutesSetting) {
                    scheduleAutoStopTimer(newTimerMin);
                }
                syncShakeDetector(prefs);
                if (checkBatteryCutoff(readBatteryInfo(this))) {
                    return START_NOT_STICKY;
                }
                updateNotification();
            }
            notifyExternalSurfaces();
            return sRunning ? START_STICKY : START_NOT_STICKY;
        }

        if (ACTION_TOGGLE.equals(action)) {
            if (strobeController.isRunning()) {
                sLastError = null;
                stopStrobeAndService();
                return START_NOT_STICKY;
            } else {
                startStrobeInForeground();
                return sRunning ? START_STICKY : START_NOT_STICKY;
            }
        }

        // Default or ACTION_START
        startStrobeInForeground();
        return sRunning ? START_STICKY : START_NOT_STICKY;
    }

    private void startStrobeInForeground() {
        sLastError = null;
        startForegroundCompat(buildNotification());

        if (checkBatteryCutoff(readBatteryInfo(this))) {
            return;
        }

        applyPrefsToController();
        strobeController.start();
        if (!strobeController.isRunning()) {
            stopStrobeAndService();
        } else {
            sRunning = true;
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            scheduleAutoStopTimer(prefs.getInt(KEY_TIMER_MIN, 0));
            registerBatteryGuard();
            syncShakeDetector(prefs);
            updateNotification();
            broadcastState(true, null);
            notifyExternalSurfaces();
        }
    }

    private void stopStrobeAndService() {
        sRunning = false;
        cancelAutoStopTimer();
        unregisterBatteryGuard();
        if (shakeDetector != null) {
            shakeDetector.stop();
        }
        if (strobeController != null) {
            strobeController.stop();
        }
        broadcastState(false, sLastError);
        notifyExternalSurfaces();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            //noinspection deprecation
            stopForeground(true);
        }
        stopSelf();
    }

    private void scheduleAutoStopTimer(int minutes) {
        cancelAutoStopTimer();
        activeTimerMinutesSetting = Math.max(0, minutes);
        if (activeTimerMinutesSetting > 0) {
            long durationMs = activeTimerMinutesSetting * 60_000L;
            sTimerEndElapsedMs = SystemClock.elapsedRealtime() + durationMs;
            mainHandler.postDelayed(timerStopRunnable, durationMs);
            mainHandler.postDelayed(notifTickRunnable, 15_000L);
        }
    }

    private void cancelAutoStopTimer() {
        mainHandler.removeCallbacks(timerStopRunnable);
        mainHandler.removeCallbacks(notifTickRunnable);
        sTimerEndElapsedMs = 0L;
        activeTimerMinutesSetting = 0;
    }

    private void registerBatteryGuard() {
        if (batteryReceiverRegistered) {
            return;
        }
        try {
            registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            batteryReceiverRegistered = true;
        } catch (Exception ignored) {
        }
    }

    private void unregisterBatteryGuard() {
        if (!batteryReceiverRegistered) {
            return;
        }
        try {
            unregisterReceiver(batteryReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        batteryReceiverRegistered = false;
    }

    private boolean checkBatteryCutoff(BatteryInfo info) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(KEY_BATTERY_CUTOFF_ENABLED, true);
        int cutoffPct = prefs.getInt(KEY_BATTERY_CUTOFF_PCT, 15);
        if (enabled && !info.charging && info.percent >= 0 && info.percent <= cutoffPct) {
            Context loc = LocaleHelper.wrap(this);
            sLastError = loc.getString(R.string.error_battery_cutoff, info.percent, cutoffPct);
            vibrateShort(70);
            stopStrobeAndService();
            return true;
        }
        return false;
    }

    private void syncShakeDetector(SharedPreferences prefs) {
        if (shakeDetector == null) {
            return;
        }
        boolean enabled = prefs.getBoolean(KEY_SHAKE_ENABLED, false);
        int sensitivity = prefs.getInt(KEY_SHAKE_SENSITIVITY, ShakeDetector.SENSITIVITY_MEDIUM);
        shakeDetector.setSensitivity(sensitivity);
        if (enabled && sRunning) {
            shakeDetector.start();
        } else {
            shakeDetector.stop();
        }
    }

    private void applyPrefsToController() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int freq = prefs.getInt(KEY_FREQ, 6);
        int mode = readSavedFlashMode(prefs);
        int maxStrength = strobeController.getMaxStrengthLevel();
        int strength = prefs.getInt(KEY_STRENGTH, maxStrength);
        int duty = prefs.getInt(KEY_DUTY, 50);

        strobeController.setStrengthLevel(strength);
        strobeController.setDutyCyclePercent(duty);
        if (mode == StrobeController.MODE_NORMAL) {
            strobeController.setFrequencyHz(freq);
        } else {
            strobeController.setFlashMode(mode);
        }
    }

    @Override
    public void onStateChanged(boolean running) {
        sRunning = running;
        broadcastState(running, sLastError);
        notifyExternalSurfaces();
        if (!running) {
            stopStrobeAndService();
        } else {
            updateNotification();
        }
    }

    @Override
    public void onError(String message) {
        sLastError = message;
        sRunning = false;
        broadcastState(false, message);
        notifyExternalSurfaces();
        stopStrobeAndService();
    }

    private void notifyExternalSurfaces() {
        BaliseWidgetProvider.updateAllWidgets(this);
        BaliseTileService.requestTileUpdate(this);
    }

    private void broadcastState(boolean running, String error) {
        Intent i = new Intent(BROADCAST_STATE);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_RUNNING, running);
        if (error != null) {
            i.putExtra(EXTRA_ERROR, error);
        }
        sendBroadcast(i);
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                Context loc = LocaleHelper.wrap(this);
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        loc.getString(R.string.notif_channel_name),
                        NotificationManager.IMPORTANCE_LOW
                );
                channel.setDescription(loc.getString(R.string.notif_channel_desc));
                channel.setShowBadge(false);
                nm.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification() {
        Context loc = LocaleHelper.wrap(this);
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String modeLabel = getCurrentModeLabel(loc, prefs);
        long remainingMs = getRemainingTimerMs();
        if (remainingMs > 0L) {
            modeLabel = modeLabel + " • " + formatCountdown(remainingMs);
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent contentPi = PendingIntent.getActivity(this, 0, openIntent, pendingFlags);

        Intent stopIntent = new Intent(this, StrobeService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stopIntent, pendingFlags);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        builder.setSmallIcon(R.drawable.ic_bolt)
                .setContentTitle(loc.getString(R.string.notif_title_active, modeLabel))
                .setContentText(loc.getString(R.string.notif_text_active))
                .setOngoing(true)
                .setContentIntent(contentPi)
                .addAction(new Notification.Action.Builder(null, loc.getString(R.string.btn_turn_off), stopPi).build());

        return builder.build();
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && sRunning) {
            nm.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void vibrateShort(long ms) {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                //noinspection deprecation
                v.vibrate(ms);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onDestroy() {
        sRunning = false;
        cancelAutoStopTimer();
        unregisterBatteryGuard();
        if (shakeDetector != null) {
            shakeDetector.stop();
        }
        if (strobeController != null) {
            strobeController.release();
        }
        notifyExternalSurfaces();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
