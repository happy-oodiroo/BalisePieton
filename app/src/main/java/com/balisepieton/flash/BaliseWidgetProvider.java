package com.balisepieton.flash;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.widget.RemoteViews;

public class BaliseWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_WIDGET_TOGGLE = "com.balisepieton.flash.WIDGET_TOGGLE";
    public static final String ACTION_WIDGET_FREQ_DOWN = "com.balisepieton.flash.WIDGET_FREQ_DOWN";
    public static final String ACTION_WIDGET_FREQ_UP = "com.balisepieton.flash.WIDGET_FREQ_UP";

    private static final int MAX_FREQ = 15;

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViews(context));
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (ACTION_WIDGET_TOGGLE.equals(action)) {
            StrobeService.sendCommand(context, StrobeService.ACTION_TOGGLE);
            updateAllWidgets(context);
        } else if (ACTION_WIDGET_FREQ_DOWN.equals(action)) {
            stepFrequency(context, -1);
        } else if (ACTION_WIDGET_FREQ_UP.equals(action)) {
            stepFrequency(context, 1);
        }
    }

    private void stepFrequency(Context context, int delta) {
        SharedPreferences prefs = context.getSharedPreferences(StrobeService.PREFS_NAME, Context.MODE_PRIVATE);
        int current = prefs.getInt(StrobeService.KEY_FREQ, 6);
        int next = Math.max(0, Math.min(MAX_FREQ, current + delta));
        prefs.edit()
                .putInt(StrobeService.KEY_FREQ, next)
                .putInt(StrobeService.KEY_MODE, StrobeController.MODE_NORMAL)
                .putBoolean(StrobeService.KEY_SOS, false)
                .apply();

        if (StrobeService.isRunning()) {
            StrobeService.sendCommand(context, StrobeService.ACTION_SYNC);
        }
        Intent broadcast = new Intent(StrobeService.BROADCAST_STATE);
        broadcast.setPackage(context.getPackageName());
        broadcast.putExtra(StrobeService.EXTRA_RUNNING, StrobeService.isRunning());
        context.sendBroadcast(broadcast);
        updateAllWidgets(context);
        BaliseTileService.requestTileUpdate(context);
    }

    public static void updateAllWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) {
            return;
        }
        ComponentName component = new ComponentName(context, BaliseWidgetProvider.class);
        int[] ids = manager.getAppWidgetIds(component);
        if (ids != null && ids.length > 0) {
            RemoteViews views = buildRemoteViews(context);
            for (int id : ids) {
                manager.updateAppWidget(id, views);
            }
        }
    }

    private static RemoteViews buildRemoteViews(Context context) {
        Context loc = LocaleHelper.wrap(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_balise);

        SharedPreferences prefs = context.getSharedPreferences(StrobeService.PREFS_NAME, Context.MODE_PRIVATE);
        boolean running = StrobeService.isRunning();
        boolean dark = ThemeHelper.isDarkActive(context);

        String modeText = StrobeService.getCurrentModeLabel(loc, prefs);
        String statusText = (running ? loc.getString(R.string.status_on) : loc.getString(R.string.status_off))
                + " • " + modeText;

        views.setInt(
                R.id.widgetRoot,
                "setBackgroundResource",
                dark ? R.drawable.bg_widget_dark : R.drawable.bg_widget_light
        );

        int primaryTextColor = context.getColor(dark ? R.color.text_primary_dark : R.color.text_primary_light);
        int secondaryTextColor = context.getColor(dark ? R.color.text_secondary_dark : R.color.text_secondary_light);
        int activeAccentColor = context.getColor(dark ? R.color.accent_amber : R.color.accent_amber_light_mode);

        views.setTextViewText(R.id.tvWidgetTitle, loc.getString(R.string.app_name));
        views.setTextColor(R.id.tvWidgetTitle, primaryTextColor);
        views.setTextViewText(R.id.tvWidgetStatus, statusText);
        views.setTextColor(R.id.tvWidgetStatus, running ? activeAccentColor : secondaryTextColor);

        int powerBgRes;
        if (running) {
            powerBgRes = R.drawable.bg_power_on;
        } else {
            powerBgRes = dark ? R.drawable.bg_widget_power_off_dark : R.drawable.bg_widget_power_off_light;
        }
        views.setInt(R.id.widgetBtnPower, "setBackgroundResource", powerBgRes);
        views.setImageViewResource(
                R.id.ivWidgetBolt,
                (running || !dark) ? R.drawable.ic_bolt_dark : R.drawable.ic_bolt
        );

        int stepBgRes = dark ? R.drawable.bg_widget_step_dark : R.drawable.bg_widget_step_light;
        views.setInt(R.id.widgetBtnMinus, "setBackgroundResource", stepBgRes);
        views.setInt(R.id.widgetBtnPlus, "setBackgroundResource", stepBgRes);
        views.setTextColor(R.id.widgetBtnMinus, primaryTextColor);
        views.setTextColor(R.id.widgetBtnPlus, primaryTextColor);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);

        Intent toggleIntent = new Intent(context, BaliseWidgetProvider.class);
        toggleIntent.setAction(ACTION_WIDGET_TOGGLE);
        views.setOnClickPendingIntent(
                R.id.widgetBtnPower,
                PendingIntent.getBroadcast(context, 10, toggleIntent, flags)
        );

        Intent minusIntent = new Intent(context, BaliseWidgetProvider.class);
        minusIntent.setAction(ACTION_WIDGET_FREQ_DOWN);
        views.setOnClickPendingIntent(
                R.id.widgetBtnMinus,
                PendingIntent.getBroadcast(context, 11, minusIntent, flags)
        );

        Intent plusIntent = new Intent(context, BaliseWidgetProvider.class);
        plusIntent.setAction(ACTION_WIDGET_FREQ_UP);
        views.setOnClickPendingIntent(
                R.id.widgetBtnPlus,
                PendingIntent.getBroadcast(context, 12, plusIntent, flags)
        );

        Intent openAppIntent = new Intent(context, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        views.setOnClickPendingIntent(
                R.id.widgetCenterArea,
                PendingIntent.getActivity(context, 13, openAppIntent, flags)
        );

        return views;
    }
}
