package com.balisepieton.flash;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

public final class ThemeHelper {

    public static final String KEY_THEME_MODE = "theme_mode";
    public static final String MODE_DARK = "dark";
    public static final String MODE_LIGHT = "light";
    public static final String MODE_SYSTEM = "system";

    private ThemeHelper() {}

    public static String getSavedMode(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(StrobeService.PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_THEME_MODE, MODE_SYSTEM);
    }

    public static void saveMode(Context context, String mode) {
        SharedPreferences prefs = context.getSharedPreferences(StrobeService.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_THEME_MODE, mode).apply();
    }

    public static boolean isDarkActive(Context context) {
        String mode = getSavedMode(context);
        if (MODE_DARK.equals(mode)) {
            return true;
        }
        if (MODE_LIGHT.equals(mode)) {
            return false;
        }
        int nightFlags = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightFlags == Configuration.UI_MODE_NIGHT_YES;
    }

    public static int resolveThemeResId(Context context) {
        return isDarkActive(context) ? R.style.AppTheme_Dark : R.style.AppTheme_Light;
    }
}
