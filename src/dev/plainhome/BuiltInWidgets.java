package dev.plainhome;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.RemoteViews;
import java.text.NumberFormat;

public abstract class BuiltInWidgets extends AppWidgetProvider {
    private static final IntentFilter BATTERY_CHANGED = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
    private static final BroadcastReceiver batteryListener = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            refreshBatteryWidgets(context, intent);
        }
    };
    private static boolean listening;
    private final int layout;

    private BuiltInWidgets(int layout) { this.layout = layout; }

    public static final class Battery extends BuiltInWidgets {
        public Battery() { super(R.layout.widget_battery); }
    }

    public static final class BatteryTime extends BuiltInWidgets {
        public BatteryTime() { super(R.layout.widget_battery_time); }
    }

    public static final class Time extends BuiltInWidgets {
        public Time() { super(R.layout.widget_time); }
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        Intent battery = layout == R.layout.widget_time ? null : batteryState(context);
        render(context, manager, ids, layout, battery);
        updateListener(context);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
            int id, Bundle options) {
        Intent battery = layout == R.layout.widget_time ? null : batteryState(context);
        render(context, manager, new int[]{id}, layout, battery);
    }

    @Override public void onDisabled(Context context) {
        updateListener(context);
    }

    static void refresh(Context context) {
        updateListener(context);
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        render(context, manager, ids(context, manager, Time.class), R.layout.widget_time, null);
        if (listening) refreshBatteryWidgets(context, batteryState(context));
    }

    private static void updateListener(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        boolean hasBatteryWidgets = ids(context, manager, Battery.class).length > 0
            || ids(context, manager, BatteryTime.class).length > 0;
        if (hasBatteryWidgets == listening) return;
        Context app = context.getApplicationContext();
        if (hasBatteryWidgets) app.registerReceiver(batteryListener, BATTERY_CHANGED);
        else app.unregisterReceiver(batteryListener);
        listening = hasBatteryWidgets;
    }

    private static Intent batteryState(Context context) {
        return context.registerReceiver(null, BATTERY_CHANGED);
    }

    private static int[] ids(Context context, AppWidgetManager manager, Class<?> provider) {
        return manager.getAppWidgetIds(new ComponentName(context, provider));
    }

    private static void refreshBatteryWidgets(Context context, Intent battery) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        render(context, manager, ids(context, manager, Battery.class), R.layout.widget_battery, battery);
        render(context, manager, ids(context, manager, BatteryTime.class), R.layout.widget_battery_time, battery);
    }

    private static void render(Context context, AppWidgetManager manager, int[] ids, int layout, Intent battery) {
        if (ids.length == 0) return;
        LauncherTheme theme = LauncherTheme.read(context);
        int color = ColorChoice.text(context);
        int level = battery == null ? -1 : battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = battery == null ? 0 : battery.getIntExtra(BatteryManager.EXTRA_SCALE, 0);
        String percent = scale > 0 && level >= 0
            ? NumberFormat.getPercentInstance().format(level / (double)scale) : "—%";
        for (int id : ids) {
            RemoteViews views = new RemoteViews(context.getPackageName(), layout);
            views.setInt(R.id.widget_card, "setBackgroundResource", theme.panel);
            if (layout != R.layout.widget_battery) views.setTextColor(R.id.widget_clock, color);
            if (layout != R.layout.widget_time) {
                views.setTextColor(R.id.widget_battery, color);
                views.setTextViewText(R.id.widget_battery, percent);
            }
            Bundle options = manager.getAppWidgetOptions(id);
            int width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 100);
            int height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 50);
            boolean combined = layout == R.layout.widget_battery_time;
            float size = Math.min(96, Math.max(12, Math.min(
                (width - 8) / (combined ? 5f : 3.5f),
                (height - 8) / (combined ? 2.3f : 1.4f))));
            if (layout != R.layout.widget_battery)
                views.setTextViewTextSize(R.id.widget_clock, TypedValue.COMPLEX_UNIT_SP, size);
            if (layout != R.layout.widget_time)
                views.setTextViewTextSize(R.id.widget_battery, TypedValue.COMPLEX_UNIT_SP, combined ? size * .7f : size);
            manager.updateAppWidget(id, views);
        }
    }
}
