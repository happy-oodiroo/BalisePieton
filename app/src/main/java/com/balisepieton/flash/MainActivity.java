package com.balisepieton.flash;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.StatusBarManager;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int MAX_FREQ = 15;
    private static final int MIN_BATTERY_CUTOFF = 5;
    private static final int MAX_BATTERY_CUTOFF = 50;
    private static final String STATE_ACTIVE_TAB = "active_tab";
    private static final int TAB_CONTROL = 0;
    private static final int TAB_SETTINGS = 1;

    private static boolean sSkipNextAutoStart = false;

    private SharedPreferences prefs;
    private Vibrator vibrator;
    private StrobeController.HardwareInfo hardwareInfo;
    private ShakeDetector shakeDetector;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private LinearLayout mainRootContainer;
    private LinearLayout fixedTopSection;
    private ScrollView mainScrollView;
    private View viewPowerHalo;
    private LinearLayout btnPower;
    private ImageView ivPowerIcon;
    private TextView tvPowerLabel;
    private LinearLayout statusPillContainer;
    private View viewStatusDot;
    private TextView tvStatusPill;
    private TextView tvErrorBanner;

    // Tabs & Panels
    private LinearLayout tabControl;
    private ImageView ivTabControl;
    private TextView tvTabControl;
    private LinearLayout tabSettings;
    private ImageView ivTabSettings;
    private TextView tvTabSettings;
    private LinearLayout panelControl;
    private LinearLayout panelSettings;

    // Control Panel Views
    private TextView tvFrequencyValue;
    private TextView tvFrequencyDesc;
    private SeekBar seekFrequency;
    private TextView btnFreqMinus;
    private TextView btnFreqPlus;
    private TextView chipSteady;
    private TextView chipSlow;
    private TextView chipMedium;
    private TextView chipFast;
    private TextView chipDouble;
    private TextView chipSos;

    private TextView tvTimerValue;
    private TextView tvTimerHint;
    private TextView chipTimerOff;
    private TextView chipTimer5;
    private TextView chipTimer10;
    private TextView chipTimer15;
    private TextView chipTimer30;
    private TextView chipTimer60;

    private TextView tvStrengthValue;
    private SeekBar seekStrength;
    private TextView tvStrengthNote;
    private TextView tvDutyValue;
    private SeekBar seekDutyCycle;

    // Settings Panel Views
    private TextView btnAddTile;
    private Switch switchAutoStart;
    private Switch switchShake;
    private LinearLayout shakeSensitivityContainer;
    private TextView chipShakeLight;
    private TextView chipShakeMedium;
    private TextView chipShakeStrong;

    private TextView tvBatteryCurrent;
    private Switch switchBatteryCutoff;
    private LinearLayout batteryThresholdContainer;
    private TextView tvBatteryCutoffValue;
    private TextView btnBatteryMinus;
    private SeekBar seekBatteryCutoff;
    private TextView btnBatteryPlus;

    private Switch switchVolumeControl;

    private LinearLayout chipThemeDark;
    private ImageView ivThemeDark;
    private TextView tvThemeDark;
    private LinearLayout chipThemeLight;
    private ImageView ivThemeLight;
    private TextView tvThemeLight;
    private LinearLayout chipThemeSystem;
    private ImageView ivThemeSystem;
    private TextView tvThemeSystem;

    private TextView chipLangAuto;
    private TextView chipLangEn;
    private TextView chipLangFr;
    private TextView chipLangAr;
    private TextView chipLangEs;
    private TextView chipLangPt;
    private TextView chipLangDe;
    private TextView chipLangIt;

    // Header & Overlay
    private LinearLayout btnAddWidget;
    private LinearLayout btnBlackScreen;
    private FrameLayout blackScreenOverlay;
    private TextView tvBlackScreenStatus;

    private AnimatorSet haloAnimator;
    private boolean isDarkTheme = true;
    private String currentLangSetting = LocaleHelper.LANG_SYSTEM;
    private int activeTab = TAB_CONTROL;

    private int frequencyHz = 6;
    private int flashMode = StrobeController.MODE_NORMAL;
    private int strengthLevel = 1;
    private int dutyCyclePercent = 50;
    private int timerMinutes = 0;
    private boolean autoStartEnabled = false;
    private boolean shakeEnabled = false;
    private int shakeSensitivity = ShakeDetector.SENSITIVITY_MEDIUM;
    private boolean batteryCutoffEnabled = true;
    private int batteryCutoffPercent = 15;
    private boolean volumeControlEnabled = true;

    private boolean volumeLongPressHandled = false;
    private boolean blackScreenActive = false;
    private long lastBlackScreenTapMs = 0L;

    private final Runnable countdownTicker = new Runnable() {
        @Override
        public void run() {
            updateTimerAndStatusDisplay();
            if (StrobeService.isRunning() && StrobeService.getRemainingTimerMs() > 0L) {
                uiHandler.postDelayed(this, 500L);
            }
        }
    };

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !StrobeService.BROADCAST_STATE.equals(intent.getAction())) {
                return;
            }
            String err = intent.getStringExtra(StrobeService.EXTRA_ERROR);
            if (err != null && !err.isEmpty()) {
                showError(err);
            } else if (StrobeService.isRunning()) {
                hideError();
            }
            loadPrefsIntoState();
            updateKeepScreenOn();
            updateAllUi();
            restartCountdownTickerIfNeeded();
        }
    };

    private final BroadcastReceiver batteryUiReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateBatteryDisplay();
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        currentLangSetting = LocaleHelper.getSavedLanguage(this);
        isDarkTheme = ThemeHelper.isDarkActive(this);
        setTheme(isDarkTheme ? R.style.AppTheme_Dark : R.style.AppTheme_Light);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        applySystemBarAppearance(isDarkTheme);

        if (savedInstanceState != null) {
            activeTab = savedInstanceState.getInt(STATE_ACTIVE_TAB, TAB_CONTROL);
        }

        prefs = getSharedPreferences(StrobeService.PREFS_NAME, MODE_PRIVATE);
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        hardwareInfo = StrobeController.queryHardwareInfo(this);
        shakeDetector = new ShakeDetector(this, () -> runOnUiThread(() -> {
            hideError();
            StrobeService.clearLastError();
            vibrate(50);
            StrobeService.sendCommand(MainActivity.this, StrobeService.ACTION_TOGGLE);
        }));

        bindViews();
        applySystemBarInsets();
        loadPrefsIntoState();
        setupListeners();
        setupStrengthControl();

        if (!hardwareInfo.hasFlash) {
            showError(getString(R.string.error_no_flash));
        }

        applyActiveTab(activeTab, false);
        updateAllUi();

        boolean skipAuto = sSkipNextAutoStart;
        sSkipNextAutoStart = false;
        if (savedInstanceState == null && !skipAuto && autoStartEnabled && hardwareInfo.hasFlash && !StrobeService.isRunning()) {
            StrobeService.clearLastError();
            StrobeService.sendCommand(this, StrobeService.ACTION_START);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_ACTIVE_TAB, activeTab);
    }

    @Override
    protected void onStart() {
        super.onStart();
        boolean shouldBeDark = ThemeHelper.isDarkActive(this);
        String savedLang = LocaleHelper.getSavedLanguage(this);
        if (shouldBeDark != isDarkTheme || !savedLang.equals(currentLangSetting)) {
            sSkipNextAutoStart = true;
            recreate();
            return;
        }
        IntentFilter filter = new IntentFilter(StrobeService.BROADCAST_STATE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, filter);
        }
        registerReceiver(batteryUiReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));

        loadPrefsIntoState();
        String lastErr = StrobeService.getLastError();
        if (lastErr != null) {
            showError(lastErr);
        }
        updateKeepScreenOn();
        updateAllUi();
        updateBatteryDisplay();
        restartCountdownTickerIfNeeded();
        BaliseWidgetProvider.updateAllWidgets(this);
        BaliseTileService.requestTileUpdate(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncLocalShakeDetector();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (shakeDetector != null) {
            shakeDetector.stop();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopHaloAnimation();
        uiHandler.removeCallbacks(countdownTicker);
        try {
            unregisterReceiver(stateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        try {
            unregisterReceiver(batteryUiReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        if (blackScreenActive) {
            setBlackScreenMode(false);
        }
    }

    private void applySystemBarAppearance(boolean dark) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
        } else {
            View decor = getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (dark) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            //noinspection deprecation
            decor.setSystemUiVisibility(flags);
        }
    }

    private void bindViews() {
        mainRootContainer = findViewById(R.id.mainRootContainer);
        fixedTopSection = findViewById(R.id.fixedTopSection);
        mainScrollView = findViewById(R.id.mainScrollView);
        viewPowerHalo = findViewById(R.id.viewPowerHalo);
        btnPower = findViewById(R.id.btnPower);
        ivPowerIcon = findViewById(R.id.ivPowerIcon);
        tvPowerLabel = findViewById(R.id.tvPowerLabel);
        statusPillContainer = findViewById(R.id.statusPillContainer);
        viewStatusDot = findViewById(R.id.viewStatusDot);
        tvStatusPill = findViewById(R.id.tvStatusPill);
        tvErrorBanner = findViewById(R.id.tvErrorBanner);

        tabControl = findViewById(R.id.tabControl);
        ivTabControl = findViewById(R.id.ivTabControl);
        tvTabControl = findViewById(R.id.tvTabControl);
        tabSettings = findViewById(R.id.tabSettings);
        ivTabSettings = findViewById(R.id.ivTabSettings);
        tvTabSettings = findViewById(R.id.tvTabSettings);
        panelControl = findViewById(R.id.panelControl);
        panelSettings = findViewById(R.id.panelSettings);

        tvFrequencyValue = findViewById(R.id.tvFrequencyValue);
        tvFrequencyDesc = findViewById(R.id.tvFrequencyDesc);
        seekFrequency = findViewById(R.id.seekFrequency);
        btnFreqMinus = findViewById(R.id.btnFreqMinus);
        btnFreqPlus = findViewById(R.id.btnFreqPlus);
        chipSteady = findViewById(R.id.chipSteady);
        chipSlow = findViewById(R.id.chipSlow);
        chipMedium = findViewById(R.id.chipMedium);
        chipFast = findViewById(R.id.chipFast);
        chipDouble = findViewById(R.id.chipDouble);
        chipSos = findViewById(R.id.chipSos);

        tvTimerValue = findViewById(R.id.tvTimerValue);
        tvTimerHint = findViewById(R.id.tvTimerHint);
        chipTimerOff = findViewById(R.id.chipTimerOff);
        chipTimer5 = findViewById(R.id.chipTimer5);
        chipTimer10 = findViewById(R.id.chipTimer10);
        chipTimer15 = findViewById(R.id.chipTimer15);
        chipTimer30 = findViewById(R.id.chipTimer30);
        chipTimer60 = findViewById(R.id.chipTimer60);

        tvStrengthValue = findViewById(R.id.tvStrengthValue);
        seekStrength = findViewById(R.id.seekStrength);
        tvStrengthNote = findViewById(R.id.tvStrengthNote);
        tvDutyValue = findViewById(R.id.tvDutyValue);
        seekDutyCycle = findViewById(R.id.seekDutyCycle);

        btnAddTile = findViewById(R.id.btnAddTile);
        switchAutoStart = findViewById(R.id.switchAutoStart);
        switchShake = findViewById(R.id.switchShake);
        shakeSensitivityContainer = findViewById(R.id.shakeSensitivityContainer);
        chipShakeLight = findViewById(R.id.chipShakeLight);
        chipShakeMedium = findViewById(R.id.chipShakeMedium);
        chipShakeStrong = findViewById(R.id.chipShakeStrong);

        tvBatteryCurrent = findViewById(R.id.tvBatteryCurrent);
        switchBatteryCutoff = findViewById(R.id.switchBatteryCutoff);
        batteryThresholdContainer = findViewById(R.id.batteryThresholdContainer);
        tvBatteryCutoffValue = findViewById(R.id.tvBatteryCutoffValue);
        btnBatteryMinus = findViewById(R.id.btnBatteryMinus);
        seekBatteryCutoff = findViewById(R.id.seekBatteryCutoff);
        btnBatteryPlus = findViewById(R.id.btnBatteryPlus);

        switchVolumeControl = findViewById(R.id.switchVolumeControl);

        chipThemeDark = findViewById(R.id.chipThemeDark);
        ivThemeDark = findViewById(R.id.ivThemeDark);
        tvThemeDark = findViewById(R.id.tvThemeDark);
        chipThemeLight = findViewById(R.id.chipThemeLight);
        ivThemeLight = findViewById(R.id.ivThemeLight);
        tvThemeLight = findViewById(R.id.tvThemeLight);
        chipThemeSystem = findViewById(R.id.chipThemeSystem);
        ivThemeSystem = findViewById(R.id.ivThemeSystem);
        tvThemeSystem = findViewById(R.id.tvThemeSystem);

        chipLangAuto = findViewById(R.id.chipLangAuto);
        chipLangEn = findViewById(R.id.chipLangEn);
        chipLangFr = findViewById(R.id.chipLangFr);
        chipLangAr = findViewById(R.id.chipLangAr);
        chipLangEs = findViewById(R.id.chipLangEs);
        chipLangPt = findViewById(R.id.chipLangPt);
        chipLangDe = findViewById(R.id.chipLangDe);
        chipLangIt = findViewById(R.id.chipLangIt);

        btnAddWidget = findViewById(R.id.btnAddWidget);
        btnBlackScreen = findViewById(R.id.btnBlackScreen);
        blackScreenOverlay = findViewById(R.id.blackScreenOverlay);
        tvBlackScreenStatus = findViewById(R.id.tvBlackScreenStatus);
    }

    private void applySystemBarInsets() {
        final int baseTopPadLeft = fixedTopSection.getPaddingLeft();
        final int baseTopPadTop = fixedTopSection.getPaddingTop();
        final int baseTopPadRight = fixedTopSection.getPaddingRight();
        final int baseTopPadBottom = fixedTopSection.getPaddingBottom();

        mainRootContainer.setOnApplyWindowInsetsListener((v, insets) -> {
            int top;
            int bottom;
            int left;
            int right;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                top = sys.top;
                bottom = sys.bottom;
                left = sys.left;
                right = sys.right;
            } else {
                //noinspection deprecation
                top = insets.getSystemWindowInsetTop();
                //noinspection deprecation
                bottom = insets.getSystemWindowInsetBottom();
                //noinspection deprecation
                left = insets.getSystemWindowInsetLeft();
                //noinspection deprecation
                right = insets.getSystemWindowInsetRight();
            }
            fixedTopSection.setPadding(
                    baseTopPadLeft + left,
                    baseTopPadTop + top,
                    baseTopPadRight + right,
                    baseTopPadBottom
            );
            mainScrollView.setPadding(left, 0, right, bottom);
            return insets;
        });
    }

    private void loadPrefsIntoState() {
        frequencyHz = Math.max(0, Math.min(MAX_FREQ, prefs.getInt(StrobeService.KEY_FREQ, 6)));
        flashMode = StrobeService.readSavedFlashMode(prefs);
        volumeControlEnabled = prefs.getBoolean(StrobeService.KEY_VOLUME, true);

        int maxStrength = hardwareInfo.maxStrengthLevel;
        strengthLevel = Math.max(1, Math.min(maxStrength, prefs.getInt(StrobeService.KEY_STRENGTH, maxStrength)));
        dutyCyclePercent = Math.max(10, Math.min(90, prefs.getInt(StrobeService.KEY_DUTY, 50)));
        timerMinutes = Math.max(0, prefs.getInt(StrobeService.KEY_TIMER_MIN, 0));

        autoStartEnabled = prefs.getBoolean(StrobeService.KEY_AUTO_START, false);
        shakeEnabled = prefs.getBoolean(StrobeService.KEY_SHAKE_ENABLED, false);
        shakeSensitivity = prefs.getInt(StrobeService.KEY_SHAKE_SENSITIVITY, ShakeDetector.SENSITIVITY_MEDIUM);

        batteryCutoffEnabled = prefs.getBoolean(StrobeService.KEY_BATTERY_CUTOFF_ENABLED, true);
        batteryCutoffPercent = Math.max(
                MIN_BATTERY_CUTOFF,
                Math.min(MAX_BATTERY_CUTOFF, prefs.getInt(StrobeService.KEY_BATTERY_CUTOFF_PCT, 15))
        );

        seekFrequency.setMax(MAX_FREQ);
        seekFrequency.setProgress(frequencyHz);
        seekDutyCycle.setMax(80);
        seekDutyCycle.setProgress(dutyCyclePercent - 10);
        tvDutyValue.setText(dutyCyclePercent + " %");

        switchAutoStart.setChecked(autoStartEnabled);
        switchShake.setChecked(shakeEnabled);
        shakeSensitivityContainer.setVisibility(shakeEnabled ? View.VISIBLE : View.GONE);

        switchBatteryCutoff.setChecked(batteryCutoffEnabled);
        batteryThresholdContainer.setVisibility(batteryCutoffEnabled ? View.VISIBLE : View.GONE);
        seekBatteryCutoff.setMax(MAX_BATTERY_CUTOFF - MIN_BATTERY_CUTOFF);
        seekBatteryCutoff.setProgress(batteryCutoffPercent - MIN_BATTERY_CUTOFF);
        tvBatteryCutoffValue.setText(batteryCutoffPercent + " %");

        switchVolumeControl.setChecked(volumeControlEnabled);
    }

    private void setupStrengthControl() {
        int maxStrength = hardwareInfo.maxStrengthLevel;
        if (maxStrength > 1) {
            seekStrength.setVisibility(View.VISIBLE);
            seekStrength.setMax(maxStrength - 1);
            seekStrength.setProgress(strengthLevel - 1);
            tvStrengthNote.setText(getString(R.string.strength_levels_supported, maxStrength));
            seekStrength.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!fromUser) {
                        return;
                    }
                    strengthLevel = progress + 1;
                    prefs.edit().putInt(StrobeService.KEY_STRENGTH, strengthLevel).apply();
                    updateStrengthLabel();
                    syncRunningService();
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {}

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        } else {
            seekStrength.setVisibility(View.GONE);
            if (Build.VERSION.SDK_INT < 33) {
                tvStrengthNote.setText(getString(R.string.strength_fixed_old_android, Build.VERSION.RELEASE));
            } else {
                tvStrengthNote.setText(getString(R.string.strength_fixed_single_level, Build.VERSION.RELEASE));
            }
        }
        updateStrengthLabel();

        seekDutyCycle.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                dutyCyclePercent = progress + 10;
                tvDutyValue.setText(dutyCyclePercent + " %");
                prefs.edit().putInt(StrobeService.KEY_DUTY, dutyCyclePercent).apply();
                syncRunningService();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }

    private void setupListeners() {
        btnPower.setOnClickListener(v -> {
            hideError();
            StrobeService.clearLastError();
            vibrate(35);
            StrobeService.sendCommand(this, StrobeService.ACTION_TOGGLE);
        });

        tabControl.setOnClickListener(v -> {
            vibrate(15);
            applyActiveTab(TAB_CONTROL, true);
        });
        tabSettings.setOnClickListener(v -> {
            vibrate(15);
            applyActiveTab(TAB_SETTINGS, true);
        });

        seekFrequency.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    applyFrequency(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnFreqMinus.setOnClickListener(v -> {
            vibrate(18);
            stepFrequency(-1);
        });
        btnFreqPlus.setOnClickListener(v -> {
            vibrate(18);
            stepFrequency(1);
        });

        chipSteady.setOnClickListener(v -> {
            vibrate(20);
            applyFrequency(0);
        });
        chipSlow.setOnClickListener(v -> {
            vibrate(20);
            applyFrequency(2);
        });
        chipMedium.setOnClickListener(v -> {
            vibrate(20);
            applyFrequency(5);
        });
        chipFast.setOnClickListener(v -> {
            vibrate(20);
            applyFrequency(10);
        });
        chipDouble.setOnClickListener(v -> {
            vibrate(22);
            applySpecialMode(StrobeController.MODE_DOUBLE_FLASH);
        });
        chipSos.setOnClickListener(v -> {
            vibrate(25);
            applySpecialMode(StrobeController.MODE_SOS);
        });

        // Timer chips
        chipTimerOff.setOnClickListener(v -> selectTimerMinutes(0));
        chipTimer5.setOnClickListener(v -> selectTimerMinutes(5));
        chipTimer10.setOnClickListener(v -> selectTimerMinutes(10));
        chipTimer15.setOnClickListener(v -> selectTimerMinutes(15));
        chipTimer30.setOnClickListener(v -> selectTimerMinutes(30));
        chipTimer60.setOnClickListener(v -> selectTimerMinutes(60));

        // Quick access settings
        btnAddTile.setOnClickListener(v -> {
            vibrate(20);
            requestAddQuickSettingsTile();
        });

        switchAutoStart.setOnCheckedChangeListener((buttonView, isChecked) -> {
            autoStartEnabled = isChecked;
            prefs.edit().putBoolean(StrobeService.KEY_AUTO_START, isChecked).apply();
        });

        switchShake.setOnCheckedChangeListener((buttonView, isChecked) -> {
            shakeEnabled = isChecked;
            prefs.edit().putBoolean(StrobeService.KEY_SHAKE_ENABLED, isChecked).apply();
            shakeSensitivityContainer.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            syncLocalShakeDetector();
            syncRunningService();
        });

        chipShakeLight.setOnClickListener(v -> selectShakeSensitivity(ShakeDetector.SENSITIVITY_LIGHT));
        chipShakeMedium.setOnClickListener(v -> selectShakeSensitivity(ShakeDetector.SENSITIVITY_MEDIUM));
        chipShakeStrong.setOnClickListener(v -> selectShakeSensitivity(ShakeDetector.SENSITIVITY_STRONG));

        // Battery cutoff settings
        switchBatteryCutoff.setOnCheckedChangeListener((buttonView, isChecked) -> {
            batteryCutoffEnabled = isChecked;
            prefs.edit().putBoolean(StrobeService.KEY_BATTERY_CUTOFF_ENABLED, isChecked).apply();
            batteryThresholdContainer.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            syncRunningService();
        });

        seekBatteryCutoff.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                applyBatteryCutoffPercent(progress + MIN_BATTERY_CUTOFF);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnBatteryMinus.setOnClickListener(v -> {
            vibrate(15);
            applyBatteryCutoffPercent(batteryCutoffPercent - 5);
        });
        btnBatteryPlus.setOnClickListener(v -> {
            vibrate(15);
            applyBatteryCutoffPercent(batteryCutoffPercent + 5);
        });

        // Volume keys
        switchVolumeControl.setOnCheckedChangeListener((buttonView, isChecked) -> {
            volumeControlEnabled = isChecked;
            prefs.edit().putBoolean(StrobeService.KEY_VOLUME, isChecked).apply();
        });

        // Theme chips
        chipThemeDark.setOnClickListener(v -> selectThemeMode(ThemeHelper.MODE_DARK));
        chipThemeLight.setOnClickListener(v -> selectThemeMode(ThemeHelper.MODE_LIGHT));
        chipThemeSystem.setOnClickListener(v -> selectThemeMode(ThemeHelper.MODE_SYSTEM));

        // Language chips
        chipLangAuto.setOnClickListener(v -> selectLanguage(LocaleHelper.LANG_SYSTEM));
        chipLangEn.setOnClickListener(v -> selectLanguage("en"));
        chipLangFr.setOnClickListener(v -> selectLanguage("fr"));
        chipLangAr.setOnClickListener(v -> selectLanguage("ar"));
        chipLangEs.setOnClickListener(v -> selectLanguage("es"));
        chipLangPt.setOnClickListener(v -> selectLanguage("pt"));
        chipLangDe.setOnClickListener(v -> selectLanguage("de"));
        chipLangIt.setOnClickListener(v -> selectLanguage("it"));

        // Header actions
        btnAddWidget.setOnClickListener(v -> {
            vibrate(20);
            requestPinHomeWidget();
        });

        btnBlackScreen.setOnClickListener(v -> {
            vibrate(20);
            setBlackScreenMode(true);
        });

        blackScreenOverlay.setOnClickListener(v -> {
            long now = SystemClock.elapsedRealtime();
            if (now - lastBlackScreenTapMs <= 420L) {
                lastBlackScreenTapMs = 0L;
                vibrate(20);
                setBlackScreenMode(false);
            } else {
                lastBlackScreenTapMs = now;
            }
        });
    }

    private void applyActiveTab(int tab, boolean scrollToTop) {
        activeTab = tab;
        boolean isControl = (tab == TAB_CONTROL);
        panelControl.setVisibility(isControl ? View.VISIBLE : View.GONE);
        panelSettings.setVisibility(isControl ? View.GONE : View.VISIBLE);

        int onAccent = getColor(R.color.on_accent_dark);
        int muted = getColor(isDarkTheme ? R.color.text_secondary_dark : R.color.text_secondary_light);

        tabControl.setBackgroundResource(isControl ? R.drawable.bg_chip_selected : 0);
        ivTabControl.setColorFilter(isControl ? onAccent : muted);
        tvTabControl.setTextColor(isControl ? onAccent : muted);

        tabSettings.setBackgroundResource(!isControl ? R.drawable.bg_chip_selected : 0);
        ivTabSettings.setColorFilter(!isControl ? onAccent : muted);
        tvTabSettings.setTextColor(!isControl ? onAccent : muted);

        if (scrollToTop) {
            mainScrollView.scrollTo(0, 0);
        }
    }

    private void applyFrequency(int hz) {
        frequencyHz = Math.max(0, Math.min(MAX_FREQ, hz));
        flashMode = StrobeController.MODE_NORMAL;
        seekFrequency.setProgress(frequencyHz);
        prefs.edit()
                .putInt(StrobeService.KEY_FREQ, frequencyHz)
                .putInt(StrobeService.KEY_MODE, StrobeController.MODE_NORMAL)
                .putBoolean(StrobeService.KEY_SOS, false)
                .apply();
        syncRunningService();
        BaliseWidgetProvider.updateAllWidgets(this);
        BaliseTileService.requestTileUpdate(this);
        updateAllUi();
    }

    private void applySpecialMode(int mode) {
        flashMode = mode;
        prefs.edit()
                .putInt(StrobeService.KEY_MODE, mode)
                .putBoolean(StrobeService.KEY_SOS, mode == StrobeController.MODE_SOS)
                .apply();
        syncRunningService();
        BaliseWidgetProvider.updateAllWidgets(this);
        BaliseTileService.requestTileUpdate(this);
        updateAllUi();
    }

    private void stepFrequency(int delta) {
        int next = Math.max(0, Math.min(MAX_FREQ, frequencyHz + delta));
        applyFrequency(next);
    }

    private void selectTimerMinutes(int minutes) {
        vibrate(18);
        timerMinutes = Math.max(0, minutes);
        prefs.edit().putInt(StrobeService.KEY_TIMER_MIN, timerMinutes).apply();
        syncRunningService();
        updateAllUi();
        restartCountdownTickerIfNeeded();
    }

    private void selectShakeSensitivity(int sensitivity) {
        vibrate(18);
        shakeSensitivity = sensitivity;
        prefs.edit().putInt(StrobeService.KEY_SHAKE_SENSITIVITY, sensitivity).apply();
        syncLocalShakeDetector();
        syncRunningService();
        updateShakeChips();
    }

    private void syncLocalShakeDetector() {
        if (shakeDetector == null) {
            return;
        }
        shakeDetector.setSensitivity(shakeSensitivity);
        if (shakeEnabled) {
            shakeDetector.start();
        } else {
            shakeDetector.stop();
        }
    }

    private void applyBatteryCutoffPercent(int pct) {
        batteryCutoffPercent = Math.max(MIN_BATTERY_CUTOFF, Math.min(MAX_BATTERY_CUTOFF, pct));
        seekBatteryCutoff.setProgress(batteryCutoffPercent - MIN_BATTERY_CUTOFF);
        tvBatteryCutoffValue.setText(batteryCutoffPercent + " %");
        prefs.edit().putInt(StrobeService.KEY_BATTERY_CUTOFF_PCT, batteryCutoffPercent).apply();
        syncRunningService();
    }

    private void updateBatteryDisplay() {
        StrobeService.BatteryInfo info = StrobeService.readBatteryInfo(this);
        if (info.percent >= 0) {
            tvBatteryCurrent.setText(getString(
                    info.charging ? R.string.battery_current_charging : R.string.battery_current_level,
                    info.percent
            ));
        }
    }

    private void selectThemeMode(String mode) {
        vibrate(18);
        ThemeHelper.saveMode(this, mode);
        BaliseWidgetProvider.updateAllWidgets(this);
        boolean nextDark = ThemeHelper.isDarkActive(this);
        if (nextDark != isDarkTheme) {
            sSkipNextAutoStart = true;
            recreate();
        } else {
            updateThemeChips();
        }
    }

    private void selectLanguage(String langCode) {
        vibrate(18);
        if (langCode.equals(currentLangSetting)) {
            return;
        }
        LocaleHelper.saveLanguage(this, langCode);
        BaliseWidgetProvider.updateAllWidgets(this);
        BaliseTileService.requestTileUpdate(this);
        syncRunningService();
        sSkipNextAutoStart = true;
        recreate();
    }

    private void requestAddQuickSettingsTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            StatusBarManager sbm = getSystemService(StatusBarManager.class);
            if (sbm != null) {
                sbm.requestAddTileService(
                        new ComponentName(this, BaliseTileService.class),
                        getString(R.string.app_name),
                        Icon.createWithResource(this, R.drawable.ic_bolt),
                        getMainExecutor(),
                        resultCode -> {
                            if (resultCode == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED
                                    || resultCode == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                                Toast.makeText(this, getString(R.string.toast_tile_added), Toast.LENGTH_SHORT).show();
                            }
                        }
                );
                return;
            }
        }
        Toast.makeText(this, getString(R.string.toast_add_tile_manual), Toast.LENGTH_LONG).show();
    }

    private void requestPinHomeWidget() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AppWidgetManager appWidgetManager = getSystemService(AppWidgetManager.class);
            ComponentName provider = new ComponentName(this, BaliseWidgetProvider.class);
            if (appWidgetManager != null && appWidgetManager.isRequestPinAppWidgetSupported()) {
                appWidgetManager.requestPinAppWidget(provider, null, null);
                return;
            }
        }
        Toast.makeText(this, getString(R.string.toast_add_widget_manual), Toast.LENGTH_LONG).show();
    }

    private void syncRunningService() {
        if (StrobeService.isRunning()) {
            StrobeService.sendCommand(this, StrobeService.ACTION_SYNC);
        }
    }

    private void restartCountdownTickerIfNeeded() {
        uiHandler.removeCallbacks(countdownTicker);
        if (StrobeService.isRunning() && StrobeService.getRemainingTimerMs() > 0L) {
            uiHandler.post(countdownTicker);
        }
    }

    private void setBlackScreenMode(boolean enabled) {
        blackScreenActive = enabled;
        blackScreenOverlay.setVisibility(enabled ? View.VISIBLE : View.GONE);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = enabled ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        updateKeepScreenOn();
        updateAllUi();
    }

    private void updateKeepScreenOn() {
        if (StrobeService.isRunning() || blackScreenActive) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void startHaloAnimation() {
        if (haloAnimator != null && haloAnimator.isRunning()) {
            return;
        }
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(viewPowerHalo, "scaleX", 0.88f, 1.06f);
        scaleX.setRepeatCount(ValueAnimator.INFINITE);
        scaleX.setRepeatMode(ValueAnimator.REVERSE);

        ObjectAnimator scaleY = ObjectAnimator.ofFloat(viewPowerHalo, "scaleY", 0.88f, 1.06f);
        scaleY.setRepeatCount(ValueAnimator.INFINITE);
        scaleY.setRepeatMode(ValueAnimator.REVERSE);

        ObjectAnimator alpha = ObjectAnimator.ofFloat(viewPowerHalo, "alpha", 0.35f, 0.95f);
        alpha.setRepeatCount(ValueAnimator.INFINITE);
        alpha.setRepeatMode(ValueAnimator.REVERSE);

        haloAnimator = new AnimatorSet();
        haloAnimator.playTogether(scaleX, scaleY, alpha);
        haloAnimator.setDuration(750L);
        haloAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        haloAnimator.start();
    }

    private void stopHaloAnimation() {
        if (haloAnimator != null) {
            haloAnimator.cancel();
            haloAnimator = null;
        }
        if (viewPowerHalo != null) {
            viewPowerHalo.setAlpha(0f);
            viewPowerHalo.setScaleX(0.9f);
            viewPowerHalo.setScaleY(0.9f);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (volumeControlEnabled &&
                (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (event.getRepeatCount() == 0) {
                volumeLongPressHandled = false;
                event.startTracking();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        if (volumeControlEnabled &&
                (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            volumeLongPressHandled = true;
            hideError();
            StrobeService.clearLastError();
            vibrate(55);
            StrobeService.sendCommand(this, StrobeService.ACTION_TOGGLE);
            return true;
        }
        return super.onKeyLongPress(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (volumeControlEnabled &&
                (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (!volumeLongPressHandled) {
                vibrate(18);
                if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                    stepFrequency(1);
                } else {
                    stepFrequency(-1);
                }
            }
            volumeLongPressHandled = false;
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        if (blackScreenActive) {
            setBlackScreenMode(false);
            return;
        }
        if (activeTab == TAB_SETTINGS) {
            applyActiveTab(TAB_CONTROL, true);
            return;
        }
        super.onBackPressed();
    }

    private void showError(String message) {
        tvErrorBanner.setText(message);
        tvErrorBanner.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        tvErrorBanner.setVisibility(View.GONE);
    }

    private void updateStrengthLabel() {
        int max = hardwareInfo.maxStrengthLevel;
        int pct = max > 1 ? Math.round((strengthLevel * 100f) / max) : 100;
        tvStrengthValue.setText(pct + " %");
    }

    private void updateShakeChips() {
        styleChip(chipShakeLight, shakeSensitivity == ShakeDetector.SENSITIVITY_LIGHT);
        styleChip(chipShakeMedium, shakeSensitivity == ShakeDetector.SENSITIVITY_MEDIUM);
        styleChip(chipShakeStrong, shakeSensitivity == ShakeDetector.SENSITIVITY_STRONG);
    }

    private void updateTimerChips() {
        styleChip(chipTimerOff, timerMinutes == 0);
        styleChip(chipTimer5, timerMinutes == 5);
        styleChip(chipTimer10, timerMinutes == 10);
        styleChip(chipTimer15, timerMinutes == 15);
        styleChip(chipTimer30, timerMinutes == 30);
        styleChip(chipTimer60, timerMinutes == 60);
    }

    private void updateThemeChips() {
        String mode = ThemeHelper.getSavedMode(this);
        styleThemeChip(chipThemeDark, ivThemeDark, tvThemeDark, ThemeHelper.MODE_DARK.equals(mode));
        styleThemeChip(chipThemeLight, ivThemeLight, tvThemeLight, ThemeHelper.MODE_LIGHT.equals(mode));
        styleThemeChip(chipThemeSystem, ivThemeSystem, tvThemeSystem, ThemeHelper.MODE_SYSTEM.equals(mode));
    }

    private void updateLanguageChips() {
        String saved = LocaleHelper.getSavedLanguage(this);
        styleChip(chipLangAuto, LocaleHelper.LANG_SYSTEM.equals(saved));
        styleChip(chipLangEn, "en".equals(saved));
        styleChip(chipLangFr, "fr".equals(saved));
        styleChip(chipLangAr, "ar".equals(saved));
        styleChip(chipLangEs, "es".equals(saved));
        styleChip(chipLangPt, "pt".equals(saved));
        styleChip(chipLangDe, "de".equals(saved));
        styleChip(chipLangIt, "it".equals(saved));
    }

    private void styleThemeChip(LinearLayout container, ImageView icon, TextView label, boolean selected) {
        int primaryTextColor = getColor(isDarkTheme ? R.color.text_primary_dark : R.color.text_primary_light);
        int onAccentColor = getColor(R.color.on_accent_dark);
        container.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_normal);
        int fg = selected ? onAccentColor : primaryTextColor;
        icon.setColorFilter(fg);
        label.setTextColor(fg);
    }

    private String getModeShortLabel() {
        if (flashMode == StrobeController.MODE_SOS) {
            return getString(R.string.mode_sos);
        }
        if (flashMode == StrobeController.MODE_DOUBLE_FLASH) {
            return getString(R.string.mode_double);
        }
        return frequencyHz == 0 ? getString(R.string.mode_steady) : (frequencyHz + " Hz");
    }

    private void updateTimerAndStatusDisplay() {
        boolean running = StrobeService.isRunning();
        String modeShort = getModeShortLabel();
        long remainingMs = StrobeService.getRemainingTimerMs();

        String statusText = (running ? getString(R.string.status_on) : getString(R.string.status_off))
                + " • " + modeShort;

        if (running && remainingMs > 0L) {
            String countdown = StrobeService.formatCountdown(remainingMs);
            statusText = statusText + " • " + countdown;
            tvTimerValue.setText(countdown);
            tvTimerHint.setText(getString(R.string.timer_running_hint, countdown));
        } else {
            if (timerMinutes == 0) {
                tvTimerValue.setText(R.string.timer_off);
            } else {
                tvTimerValue.setText(timerMinutes + " min");
            }
            tvTimerHint.setText(R.string.timer_idle_hint);
        }

        tvStatusPill.setText(statusText);
        tvBlackScreenStatus.setText(statusText);
    }

    private void updateAllUi() {
        boolean running = StrobeService.isRunning();
        int primaryTextColor = getColor(isDarkTheme ? R.color.text_primary_dark : R.color.text_primary_light);
        int secondaryTextColor = getColor(isDarkTheme ? R.color.text_secondary_dark : R.color.text_secondary_light);
        int activeAccentColor = getColor(isDarkTheme ? R.color.accent_amber : R.color.accent_amber_light_mode);
        int onAccentColor = getColor(R.color.on_accent_dark);

        btnPower.setBackgroundResource(running ? R.drawable.bg_power_on : R.drawable.bg_power_off);
        ivPowerIcon.setColorFilter(running ? onAccentColor : primaryTextColor);
        tvPowerLabel.setText(running ? R.string.btn_turn_off : R.string.btn_turn_on);
        tvPowerLabel.setTextColor(running ? onAccentColor : primaryTextColor);

        if (running && !blackScreenActive) {
            startHaloAnimation();
        } else {
            stopHaloAnimation();
        }

        String modeShort = getModeShortLabel();
        String modeDesc;
        if (flashMode == StrobeController.MODE_SOS) {
            modeDesc = getString(R.string.desc_sos);
        } else if (flashMode == StrobeController.MODE_DOUBLE_FLASH) {
            modeDesc = getString(R.string.desc_double);
        } else if (frequencyHz == 0) {
            modeDesc = getString(R.string.desc_steady);
        } else if (frequencyHz <= 3) {
            modeDesc = getString(R.string.desc_slow);
        } else if (frequencyHz <= 8) {
            modeDesc = getString(R.string.desc_medium);
        } else {
            modeDesc = getString(R.string.desc_fast);
        }

        tvFrequencyValue.setText(modeShort);
        tvFrequencyDesc.setText(modeDesc);

        statusPillContainer.setBackgroundResource(running ? R.drawable.bg_pill_on : R.drawable.bg_pill_off);
        viewStatusDot.setBackgroundResource(running ? R.drawable.bg_dot_on : R.drawable.bg_dot_off);
        tvStatusPill.setTextColor(running ? activeAccentColor : secondaryTextColor);

        updateTimerAndStatusDisplay();

        boolean isNormal = (flashMode == StrobeController.MODE_NORMAL);
        styleChip(chipSteady, isNormal && frequencyHz == 0);
        styleChip(chipSlow, isNormal && frequencyHz == 2);
        styleChip(chipMedium, isNormal && frequencyHz == 5);
        styleChip(chipFast, isNormal && frequencyHz == 10);
        styleChip(chipDouble, flashMode == StrobeController.MODE_DOUBLE_FLASH);
        styleChip(chipSos, flashMode == StrobeController.MODE_SOS);

        updateTimerChips();
        updateShakeChips();
        updateThemeChips();
        updateLanguageChips();
    }

    private void styleChip(TextView chip, boolean selected) {
        int primaryTextColor = getColor(isDarkTheme ? R.color.text_primary_dark : R.color.text_primary_light);
        int onAccentColor = getColor(R.color.on_accent_dark);
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_normal);
        chip.setTextColor(selected ? onAccentColor : primaryTextColor);
    }

    private void vibrate(long durationMs) {
        if (vibrator == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                //noinspection deprecation
                vibrator.vibrate(durationMs);
            }
        } catch (Exception ignored) {
        }
    }
}
