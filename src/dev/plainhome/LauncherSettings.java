package dev.plainhome;

import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.content.pm.PackageManager;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.SeekBar;
import android.widget.TextView;
import android.view.View;

public final class LauncherSettings extends LauncherActivity {
    private static final int ACTIVATE_SCREEN_LOCK = 40;
    private Switch lockToggle;
    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        String section = getIntent().getStringExtra("section");
        if ("theme".equals(section)) {
            setContentView(R.layout.theme_settings);
            showThemes();
        } else if ("icons".equals(section)) {
            setContentView(R.layout.icon_settings);
            showIcons();
        } else if ("colors".equals(section)) {
            setContentView(R.layout.color_settings);
            bindColor(R.id.text_color, R.id.text_color_swatch, "drawerTextColor", true);
            bindColor(R.id.icon_color, R.id.icon_color_swatch, "themedIconColor",
                DrawerIcons.Mode.read(preferences()) == DrawerIcons.Mode.THEMED);
        } else if ("display".equals(section)) {
            setContentView(R.layout.display_settings);
            showDisplay();
        } else if ("keyboard".equals(section)) {
            setContentView(R.layout.keyboard_settings);
            bindSwitch(R.id.show_drawer_keyboard, "showDrawerKeyboard");
            bindSwitch(R.id.auto_open_match, "autoOpenMatch");
        } else if ("navigation".equals(section)) {
            setContentView(R.layout.navigation_settings);
            showNavigation();
        } else if ("misc".equals(section)) {
            setContentView(R.layout.misc_settings);
            bindSwitch(R.id.edge_back, "edgeSwipeBack");
            setupScreenLock();
        } else if ("widgets".equals(section)) {
            setContentView(R.layout.widget_settings);
            showWidgetSettings();
        } else {
            setContentView(R.layout.settings);
            findViewById(R.id.open_theme).setOnClickListener(v -> openSection("theme"));
            findViewById(R.id.open_icons).setOnClickListener(v -> openSection("icons"));
            findViewById(R.id.open_colors).setOnClickListener(v -> openSection("colors"));
            findViewById(R.id.open_display).setOnClickListener(v -> openSection("display"));
            findViewById(R.id.open_keyboard).setOnClickListener(v -> openSection("keyboard"));
            findViewById(R.id.open_navigation).setOnClickListener(v -> openSection("navigation"));
            findViewById(R.id.open_widgets).setOnClickListener(v -> openSection("widgets"));
            findViewById(R.id.open_misc).setOnClickListener(v -> openSection("misc"));
            findViewById(R.id.default_home).setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)));
        }
    }

    private void openSection(String section) {
        startActivity(new Intent(this, LauncherSettings.class).putExtra("section", section));
    }

    private void showThemes() {
        RadioGroup themes = findViewById(R.id.theme_choices);
        LauncherTheme current = LauncherTheme.read(this);
        int selected = R.id.dark;
        if (current == LauncherTheme.LIGHT) selected = R.id.light;
        if (current == LauncherTheme.AMOLED) selected = R.id.amoled;
        themes.check(selected);
        themes.setOnCheckedChangeListener((group, id) -> {
            LauncherTheme theme = LauncherTheme.DARK;
            if (id == R.id.light) theme = LauncherTheme.LIGHT;
            if (id == R.id.amoled) theme = LauncherTheme.AMOLED;
            if (theme == LauncherTheme.read(this)) return;
            preferences().edit().putString("theme", theme.name()).apply();
            BuiltInWidgets.refresh(this);
            recreate();
        });
    }

    private void showIcons() {
        RadioGroup icons = findViewById(R.id.icon_choices);
        DrawerIcons.Mode current = DrawerIcons.Mode.read(preferences());
        int selected = R.id.icons_hidden;
        if (current == DrawerIcons.Mode.THEMED) selected = R.id.icons_themed;
        if (current == DrawerIcons.Mode.DEFAULT_COLORS) selected = R.id.icons_default_colors;
        icons.check(selected);
        icons.setOnCheckedChangeListener((group, checked) -> {
            DrawerIcons.Mode mode = DrawerIcons.Mode.HIDDEN;
            if (checked == R.id.icons_themed) mode = DrawerIcons.Mode.THEMED;
            if (checked == R.id.icons_default_colors) mode = DrawerIcons.Mode.DEFAULT_COLORS;
            preferences().edit().putString("drawerIconMode", mode.name()).apply();
        });
    }

    private void bindColor(int id, int swatchId, String key, boolean enabled) {
        View row = findViewById(id);
        row.setEnabled(enabled);
        row.setAlpha(enabled ? 1f : 0.45f);
        updateColorRow(row, swatchId, key);
        if (!enabled) return;
        row.setOnClickListener(view -> {
            boolean text = id == R.id.text_color;
            ColorChoice current = ColorChoice.read(this, key);
            LinearLayout palette = new LinearLayout(this);
            palette.setOrientation(LinearLayout.VERTICAL);
            palette.setPadding(pixels(20), pixels(8), pixels(20), pixels(8));
            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(text ? "Text color" : "Themed icon color").setView(palette)
                .setNegativeButton(android.R.string.cancel, null).create();
            LinearLayout line = null;
            ColorChoice[] choices = ColorChoice.values();
            for (int i = 0; i < choices.length; i++) {
                if (i % 3 == 0) {
                    line = new LinearLayout(this);
                    palette.addView(line);
                }
                ColorChoice choice = choices[i];
                TextView tile = new TextView(this);
                tile.setGravity(Gravity.CENTER);
                tile.setText(choice == current ? "✓" : "");
                int color = resolveColor(choice, text);
                tile.setTextColor(LauncherTheme.read(this) == LauncherTheme.LIGHT ? 0xffffffff : 0xff161616);
                tile.setTextSize(20);
                tile.setBackground(swatch(color));
                tile.setContentDescription(choice.label);
                tile.setSelected(choice == current);
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, pixels(56), 1f);
                size.setMargins(pixels(8), pixels(8), pixels(8), pixels(8));
                line.addView(tile, size);
                tile.setOnClickListener(ignored -> {
                    preferences().edit().putString(key, choice.name()).apply();
                    updateColorRow(row, swatchId, key);
                    if (text) BuiltInWidgets.refresh(this);
                    dialog.dismiss();
                });
            }
            dialog.show();
        });
    }

    private void updateColorRow(View row, int swatchId, String key) {
        boolean text = row.getId() == R.id.text_color;
        ColorChoice choice = ColorChoice.read(this, key);
        row.findViewById(swatchId).setBackground(swatch(resolveColor(choice, text)));
        row.setContentDescription((text ? "Text color" : "Themed icon color") + ", " + choice.label);
    }

    private int resolveColor(ColorChoice choice, boolean text) {
        LauncherTheme theme = LauncherTheme.read(this);
        return choice.color(theme, text ? theme.text : DrawerIcons.defaultInk(theme));
    }

    private GradientDrawable swatch(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private int pixels(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void setupScreenLock() {
        lockToggle = findViewById(R.id.double_tap_lock);
        lockToggle.setEnabled(getPackageManager().hasSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN));
        syncScreenLock();
    }

    @Override public void onResume() {
        super.onResume();
        if (lockToggle != null) syncScreenLock();
    }

    private void syncScreenLock() {
        lockToggle.setOnCheckedChangeListener(null);
        lockToggle.setChecked(ScreenLock.isActive(this) && preferences().getBoolean("doubleTapLock", false));
        lockToggle.setOnCheckedChangeListener((button, enabled) -> {
            if (!enabled) {
                preferences().edit().putBoolean("doubleTapLock", false).apply();
                if (ScreenLock.isActive(this)) getSystemService(DevicePolicyManager.class)
                    .removeActiveAdmin(ScreenLock.component(this));
            } else if (ScreenLock.isActive(this)) {
                preferences().edit().putBoolean("doubleTapLock", true).apply();
            } else {
                try {
                    startActivityForResult(new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ScreenLock.component(this))
                        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            "Allow ZIX Launcher to lock your phone when you double-tap empty space on Home."),
                        ACTIVATE_SCREEN_LOCK);
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    Toast.makeText(this, "Screen lock approval is unavailable", Toast.LENGTH_SHORT).show();
                    syncScreenLock();
                }
            }
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ACTIVATE_SCREEN_LOCK) {
            preferences().edit().putBoolean("doubleTapLock", ScreenLock.isActive(this)).apply();
            if (lockToggle != null) syncScreenLock();
        }
    }

    private void showDisplay() {
        SeekBar slider = findViewById(R.id.text_size);
        TextView value = findViewById(R.id.text_size_value);
        TextView preview = findViewById(R.id.text_size_preview);
        int selected = preferences().getInt("drawerTextSize", 5);
        slider.setProgress(selected);
        updateTextPreview(value, preview, selected);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                updateTextPreview(value, preview, progress);
                if (fromUser) preferences().edit().putInt("drawerTextSize", progress).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
    }

    private void updateTextPreview(TextView value, TextView preview, int size) {
        value.setText("Drawer text size · " + size + " / 10");
        preview.setTextSize(AppDrawer.labelSize(size));
    }

    private void bindSwitch(int id, String preference) {
        Switch toggle = findViewById(id);
        toggle.setChecked(preferences().getBoolean(preference, false));
        toggle.setOnCheckedChangeListener((button, enabled) ->
            preferences().edit().putBoolean(preference, enabled).apply());
    }

    private void showNavigation() {
        Switch status = findViewById(R.id.status_bar);
        status.setChecked(hideStatusBar());
        status.setOnCheckedChangeListener((button, hide) -> {
            preferences().edit().putBoolean("hideStatusBar", hide).apply();
            applySystemBars();
        });

        Switch navigation = findViewById(R.id.navigation);
        navigation.setChecked(hideNavigationBar());
        navigation.setOnCheckedChangeListener((button, hide) -> {
            preferences().edit().putBoolean("hideNavigationBar", hide).apply();
            applySystemBars();
        });
    }

    private void showWidgetSettings() {
        Switch lock = findViewById(R.id.lock_layout);
        View add = findViewById(R.id.add_widget);
        lock.setChecked(preferences().getBoolean("lockHomeLayout", false));
        add.setEnabled(!lock.isChecked());
        lock.setOnCheckedChangeListener((button, enabled) -> {
            preferences().edit().putBoolean("lockHomeLayout", enabled).apply();
            add.setEnabled(!enabled);
        });
        add.setOnClickListener(v -> startActivity(
            new Intent(this, HomeActivity.class).setAction("dev.plainhome.PICK_WIDGET")));
    }
}
