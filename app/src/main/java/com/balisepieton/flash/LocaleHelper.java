package com.balisepieton.flash;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.Locale;

public final class LocaleHelper {

    public static final String KEY_LANGUAGE = "app_language";
    public static final String LANG_SYSTEM = "system";

    private LocaleHelper() {}

    public static String getSavedLanguage(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(StrobeService.PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_LANGUAGE, LANG_SYSTEM);
    }

    public static void saveLanguage(Context context, String langCode) {
        SharedPreferences prefs = context.getSharedPreferences(StrobeService.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_LANGUAGE, langCode).apply();
    }

    public static Context wrap(Context base) {
        String saved = getSavedLanguage(base);
        Locale targetLocale;
        if (LANG_SYSTEM.equals(saved)) {
            targetLocale = Resources.getSystem().getConfiguration().getLocales().get(0);
            if (targetLocale == null) {
                targetLocale = Locale.ENGLISH;
            }
        } else {
            targetLocale = Locale.forLanguageTag(saved);
        }

        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(targetLocale);
        config.setLayoutDirection(targetLocale);
        return base.createConfigurationContext(config);
    }
}
