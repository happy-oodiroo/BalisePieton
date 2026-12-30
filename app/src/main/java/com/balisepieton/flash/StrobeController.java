package com.balisepieton.flash;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

public class StrobeController {

    public static final int MODE_NORMAL = 0;
    public static final int MODE_SOS = 1;
    public static final int MODE_DOUBLE_FLASH = 2;

    public interface Callback {
        void onStateChanged(boolean running);
        void onError(String message);
    }

    private static final int MIN_FREQ_HZ = 0; // 0 = steady torch
    private static final int MAX_FREQ_HZ = 15;
    private static final int MIN_DUTY_PCT = 10;
    private static final int MAX_DUTY_PCT = 90;

    // SOS timing in ms: alternating ON, OFF durations
    // ... (3 dots), --- (3 dashes), ... (3 dots)
    private static final long[] SOS_PATTERN_MS = new long[] {
        140, 140, 140, 140, 140, 420,
        420, 140, 420, 140, 420, 420,
        140, 140, 140, 140, 140, 1100
    };

    private final Context appContext;
    private final CameraManager cameraManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final HandlerThread workerThread;
    private final Handler workerHandler;
    private final Callback callback;

    private String torchCameraId;
    private int maxStrengthLevel = 1;
    private volatile int strengthLevel = 1;
    private volatile int frequencyHz = 6;
    private volatile int dutyCyclePercent = 50;
    private volatile int flashMode = MODE_NORMAL;
    private volatile boolean running = false;

    private boolean currentTorchOn = false;
    private int patternIndex = 0;

    private final Runnable strobeTask = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            int mode = flashMode;
            if (mode == MODE_SOS) {
                boolean turnOn = (patternIndex % 2 == 0);
                long delayMs = SOS_PATTERN_MS[patternIndex % SOS_PATTERN_MS.length];
                patternIndex = (patternIndex + 1) % SOS_PATTERN_MS.length;
                if (applyTorch(turnOn)) {
                    workerHandler.postDelayed(this, delayMs);
                }
            } else if (mode == MODE_DOUBLE_FLASH) {
                // Aviation / bike double-burst: ON -> short OFF -> ON -> long pause
                int step = patternIndex % 4;
                patternIndex = (patternIndex + 1) % 4;
                boolean turnOn = (step == 0 || step == 2);
                long pulseOnMs = Math.max(40L, Math.round(80.0 * (dutyCyclePercent / 50.0)));
                long shortGapMs = 95L;
                long longPauseMs = Math.max(360L, 920L - (2L * pulseOnMs) - shortGapMs);
                long delayMs = turnOn ? pulseOnMs : (step == 1 ? shortGapMs : longPauseMs);
                if (applyTorch(turnOn)) {
                    workerHandler.postDelayed(this, delayMs);
                }
            } else if (frequencyHz <= 0) {
                // Steady light mode
                applyTorch(true);
            } else {
                boolean nextState = !currentTorchOn;
                if (applyTorch(nextState)) {
                    double periodMs = 1000.0 / frequencyHz;
                    long onMs = Math.max(25L, Math.round(periodMs * (dutyCyclePercent / 100.0)));
                    long offMs = Math.max(25L, Math.round(periodMs) - onMs);
                    long delayMs = nextState ? onMs : offMs;
                    workerHandler.postDelayed(this, delayMs);
                }
            }
        }
    };

    public StrobeController(Context context, Callback callback) {
        this.appContext = context.getApplicationContext();
        this.cameraManager = (CameraManager) appContext.getSystemService(Context.CAMERA_SERVICE);
        this.callback = callback;
        this.workerThread = new HandlerThread("BaliseStrobeWorker");
        this.workerThread.start();
        this.workerHandler = new Handler(workerThread.getLooper());
        discoverFlashCamera();
    }

    private void discoverFlashCamera() {
        if (cameraManager == null) {
            return;
        }
        String bestBackId = null;
        int bestBackMaxStrength = 0;
        String bestAnyId = null;
        int bestAnyMaxStrength = 0;

        try {
            for (String id : cameraManager.getCameraIdList()) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(id);
                Boolean hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (hasFlash == null || !hasFlash) {
                    continue;
                }
                int maxLevel = getMaxStrengthFromCharacteristics(chars);
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    if (bestBackId == null || maxLevel > bestBackMaxStrength) {
                        bestBackId = id;
                        bestBackMaxStrength = maxLevel;
                    }
                }
                if (bestAnyId == null || maxLevel > bestAnyMaxStrength) {
                    bestAnyId = id;
                    bestAnyMaxStrength = maxLevel;
                }
            }
            if (bestBackId != null) {
                torchCameraId = bestBackId;
                maxStrengthLevel = Math.max(1, bestBackMaxStrength);
            } else if (bestAnyId != null) {
                torchCameraId = bestAnyId;
                maxStrengthLevel = Math.max(1, bestAnyMaxStrength);
            }
            strengthLevel = maxStrengthLevel;
        } catch (CameraAccessException ignored) {
            torchCameraId = null;
            maxStrengthLevel = 1;
            strengthLevel = 1;
        }
    }

    public static class HardwareInfo {
        public final boolean hasFlash;
        public final int maxStrengthLevel;

        public HardwareInfo(boolean hasFlash, int maxStrengthLevel) {
            this.hasFlash = hasFlash;
            this.maxStrengthLevel = maxStrengthLevel;
        }
    }

    public static HardwareInfo queryHardwareInfo(Context context) {
        CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        if (cm == null) {
            return new HardwareInfo(false, 1);
        }
        String bestBackId = null;
        int bestBackMax = 0;
        String bestAnyId = null;
        int bestAnyMax = 0;
        try {
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics chars = cm.getCameraCharacteristics(id);
                Boolean hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (hasFlash == null || !hasFlash) {
                    continue;
                }
                int maxLevel = 1;
                if (Build.VERSION.SDK_INT >= 33) {
                    Integer max = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL);
                    if (max != null && max > 1) {
                        maxLevel = max;
                    }
                }
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    if (bestBackId == null || maxLevel > bestBackMax) {
                        bestBackId = id;
                        bestBackMax = maxLevel;
                    }
                }
                if (bestAnyId == null || maxLevel > bestAnyMax) {
                    bestAnyId = id;
                    bestAnyMax = maxLevel;
                }
            }
            if (bestBackId != null) {
                return new HardwareInfo(true, Math.max(1, bestBackMax));
            }
            if (bestAnyId != null) {
                return new HardwareInfo(true, Math.max(1, bestAnyMax));
            }
        } catch (CameraAccessException ignored) {
        }
        return new HardwareInfo(false, 1);
    }

    private int getMaxStrengthFromCharacteristics(CameraCharacteristics chars) {
        if (Build.VERSION.SDK_INT >= 33) {
            Integer max = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL);
            if (max != null && max > 1) {
                return max;
            }
        }
        return 1;
    }

    public boolean hasFlash() {
        return torchCameraId != null;
    }

    public int getMaxStrengthLevel() {
        return maxStrengthLevel;
    }

    public int getStrengthLevel() {
        return strengthLevel;
    }

    public void setStrengthLevel(int level) {
        int clamped = Math.max(1, Math.min(maxStrengthLevel, level));
        this.strengthLevel = clamped;
        if (running && flashMode == MODE_NORMAL && frequencyHz == 0) {
            workerHandler.post(() -> applyTorch(true));
        }
    }

    public int getDutyCyclePercent() {
        return dutyCyclePercent;
    }

    public void setDutyCyclePercent(int percent) {
        int clamped = Math.max(MIN_DUTY_PCT, Math.min(MAX_DUTY_PCT, percent));
        this.dutyCyclePercent = clamped;
    }

    public int getFrequencyHz() {
        return frequencyHz;
    }

    public void setFrequencyHz(int hz) {
        int clamped = Math.max(MIN_FREQ_HZ, Math.min(MAX_FREQ_HZ, hz));
        this.frequencyHz = clamped;
        this.flashMode = MODE_NORMAL;
        if (running) {
            restartLoop();
        }
    }

    public int getFlashMode() {
        return flashMode;
    }

    public void setFlashMode(int mode) {
        if (mode != MODE_NORMAL && mode != MODE_SOS && mode != MODE_DOUBLE_FLASH) {
            mode = MODE_NORMAL;
        }
        this.flashMode = mode;
        if (running) {
            restartLoop();
        }
    }

    public boolean isRunning() {
        return running;
    }

    public void start() {
        if (!hasFlash()) {
            notifyError(LocaleHelper.wrap(appContext).getString(R.string.error_no_flash));
            return;
        }
        if (running) {
            return;
        }
        running = true;
        patternIndex = 0;
        notifyState(true);
        restartLoop();
    }

    public void stop() {
        boolean wasRunning = running;
        running = false;
        workerHandler.removeCallbacks(strobeTask);
        workerHandler.post(() -> applyTorchSilent(false));
        if (wasRunning) {
            notifyState(false);
        }
    }

    public void toggle() {
        if (running) {
            stop();
        } else {
            start();
        }
    }

    public void release() {
        running = false;
        workerHandler.removeCallbacksAndMessages(null);
        workerHandler.post(() -> {
            applyTorchSilent(false);
            workerThread.quitSafely();
        });
    }

    private void restartLoop() {
        workerHandler.removeCallbacks(strobeTask);
        workerHandler.post(() -> {
            if (!running) {
                return;
            }
            patternIndex = 0;
            currentTorchOn = false;
            strobeTask.run();
        });
    }

    private boolean applyTorch(boolean turnOn) {
        if (cameraManager == null || torchCameraId == null) {
            return false;
        }
        try {
            if (turnOn && Build.VERSION.SDK_INT >= 33 && maxStrengthLevel > 1) {
                cameraManager.turnOnTorchWithStrengthLevel(torchCameraId, strengthLevel);
            } else {
                cameraManager.setTorchMode(torchCameraId, turnOn);
            }
            currentTorchOn = turnOn;
            return true;
        } catch (CameraAccessException | SecurityException | IllegalArgumentException e) {
            running = false;
            currentTorchOn = false;
            workerHandler.removeCallbacks(strobeTask);
            notifyState(false);
            notifyError(LocaleHelper.wrap(appContext).getString(R.string.error_flash_busy));
            return false;
        }
    }

    private void applyTorchSilent(boolean turnOn) {
        if (cameraManager == null || torchCameraId == null) {
            return;
        }
        try {
            cameraManager.setTorchMode(torchCameraId, turnOn);
        } catch (Exception ignored) {
        }
        currentTorchOn = turnOn;
    }

    private void notifyState(boolean isRunning) {
        if (callback != null) {
            mainHandler.post(() -> callback.onStateChanged(isRunning));
        }
    }

    private void notifyError(String message) {
        if (callback != null) {
            mainHandler.post(() -> callback.onError(message));
        }
    }
}
