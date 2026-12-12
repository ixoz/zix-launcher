package dev.plainhome;

import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.UserManager;
import java.text.Collator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.IntentFilter;
import android.content.pm.LauncherApps;
import android.widget.RadioGroup;
import android.widget.RadioButton;
import android.os.Process;
import android.view.View;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class AppDrawer extends ContextWrapper {
    private final HomeActivity home;
    private LinearLayout page;
    private boolean active;
    private final List<AppCatalog.Entry> visible = new ArrayList<>();
    private static final ExecutorService loader = Executors.newSingleThreadExecutor();
    private static List<AppCatalog.Entry> cached = Collections.emptyList();
    private List<AppCatalog.Entry> apps = cached;
    private final java.util.Map<android.os.UserHandle, Long> userSerials = new java.util.HashMap<>();
    private int loadGeneration;
    private ArrayAdapter<String> rows;
    private EditText search;
    private DrawerIcons icons;
    private ListView list;
    private int textSizeLevel;
    private boolean catalogReady, userEditedSearch;
    private boolean downwardDrag, atListTop, closingTouch;
    private float downX, downY, topY;
    private android.view.VelocityTracker velocity;
    private final Runnable openSingleMatch = () -> {
        if (shouldAutoOpen()) launch(visible.get(0), search);
    };
    private DrawerIcons.Mode iconMode;
    private ColorChoice iconColor;
    private int textColor;
    private RadioGroup tabs;
    private TextView empty;
    private AppCatalog.WorkApps work = new AppCatalog.WorkApps();
    private boolean showWork;
    private final BroadcastReceiver profileChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { reload(); }
    };

    AppDrawer(HomeActivity home) {
        super(home);
        this.home = home;
        page = new LinearLayout(this);
        android.util.TypedValue background = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.windowBackground, background, true);
        if (background.resourceId != 0) page.setBackgroundResource(background.resourceId);
        else page.setBackgroundColor(background.data);
        page.setClickable(true);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(10), dp(24), 0);
        page.setFocusableInTouchMode(true);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        tabs = new RadioGroup(this);
        tabs.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton personalTab = tab("Personal");
        RadioButton workTab = tab("Work");
        tabs.check(showWork ? workTab.getId() : personalTab.getId());
        tabs.setVisibility(View.GONE);
        tabs.setOnCheckedChangeListener((group, checked) -> {
            cancelAutoOpen();
            showWork = checked == workTab.getId();
            filter(search.getText().toString());
        });
        page.addView(tabs);
        ImageButton menu = new ImageButton(this, null, android.R.attr.actionOverflowButtonStyle);
        menu.setContentDescription("Launcher settings");
        menu.setOnClickListener(view -> startActivity(new Intent(this, LauncherSettings.class)));


        search = new EditText(this);
        search.setHint("Search apps");
        search.setSingleLine();
        search.setTextSize(17);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_GO);
        search.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO || visible.isEmpty()) return false;
            launch(visible.get(0), search);
            return true;
        });
        header.addView(search, new LinearLayout.LayoutParams(0, dp(52), 1));
        header.addView(menu, new LinearLayout.LayoutParams(dp(48), dp(48)));
        page.addView(header);
        empty = new TextView(this);
        empty.setPadding(0, dp(12), 0, 0);
        page.addView(empty);

        list = new ListView(this);
        list.setDivider(null);
        list.setClipToPadding(false);
        list.setPadding(0, dp(8), 0, dp(8));
        iconMode = DrawerIcons.Mode.read(home.preferences());
        applyDrawerAppearance();
        rows = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1) {
            @Override public View getView(int position, View recycled, android.view.ViewGroup parent) {
                TextView row = (TextView)super.getView(position, recycled, parent);
                row.setTextSize(labelSize(textSizeLevel));
                row.setTextColor(textColor);
                icons.bind(row, visible.get(position), iconMode);
                return row;
            }
        };
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, view, position, id) -> launch(visible.get(position), view));
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            AppCatalog.Entry app = visible.get(position);
            cancelAutoOpen();
            new AlertDialog.Builder(this).setTitle(displayName(app))
                .setItems(new String[]{"Edit", "Add to Home"}, (dialog, selected) -> {
                    if (selected == 0) rename(app);
                    else home.addAppShortcut(app);
                }).show();
            return true;
        });
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        filter("");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                userEditedSearch = search.hasFocus() && home.hasWindowFocus();
                filter(s.toString());
                list.setSelection(0);
                scheduleAutoOpen();
            }
            @Override public void afterTextChanged(Editable text) {}
        });
    }

    private RadioButton tab(String label) {
        RadioButton tab = new RadioButton(this);
        tab.setId(View.generateViewId());
        tab.setText(label);
        tabs.addView(tab, new RadioGroup.LayoutParams(-2, dp(48)));
        return tab;
    }

    View view() { return page; }

    void start() {
        if (active) return;
        active = true;
        IntentFilter changes = new IntentFilter();
        changes.addAction(Intent.ACTION_MANAGED_PROFILE_ADDED);
        changes.addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED);
        changes.addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE);
        changes.addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE);
        changes.addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED);
        registerReceiver(profileChanges, changes);
    }

    void refresh() {
        iconMode = DrawerIcons.Mode.read(home.preferences());
        applyDrawerAppearance();
        rows.notifyDataSetChanged();
        reload();
    }

    void focus(boolean showKeyboard) {
        if (showKeyboard) {
            search.requestFocus();
            search.post(() -> {
                if (home.drawerIsOpen() && search.hasFocus())
                    getSystemService(InputMethodManager.class).showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
            });
        } else page.requestFocus();
    }

    void dismiss() {
        cancelAutoOpen();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    void reset() {
        tabs.check(tabs.getChildAt(0).getId());
        search.setText("");
        list.setSelection(0);
    }

    static int labelSize(int level) { return 15 + level; }

    private void applyDrawerAppearance() {
        ColorChoice color = ColorChoice.read(this, "themedIconColor");
        if (icons == null || iconColor != color) {
            if (icons != null) icons.close();
            iconColor = color;
            icons = new DrawerIcons(this, dp(24), dp(12));
        }
        textColor = ColorChoice.text(this);
        search.setTextColor(textColor);
        empty.setTextColor(textColor);
        textSizeLevel = home.preferences().getInt("drawerTextSize", 5);
        search.setTextSize(12 + textSizeLevel);
    }

    // A negative result leaves the touch sequence with the current child.
    float trackDismissal(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (velocity != null) velocity.recycle();
                velocity = android.view.VelocityTracker.obtain();
                velocity.addMovement(event);
                cancelAutoOpen();
                downX = event.getRawX();
                downY = topY = event.getRawY();
                downwardDrag = closingTouch = false;
                atListTop = !list.canScrollVertically(-1);
                return -1;
            case MotionEvent.ACTION_MOVE:
                if (velocity == null) return -1;
                velocity.addMovement(event);
                float x = event.getRawX(), y = event.getRawY();
                int slop = ViewConfiguration.get(this).getScaledTouchSlop();
                if (y - downY > slop && y - downY > Math.abs(x - downX)) downwardDrag = true;
                if (closingTouch) return Math.max(0, y - topY);
                if (list.canScrollVertically(-1)) atListTop = false;
                else {
                    if (!atListTop) topY = y;
                    atListTop = true;
                    if (downwardDrag && y - topY > slop && y - topY > Math.abs(x - downX)) {
                        closingTouch = true;
                        return y - topY;
                    }
                }
                return -1;
            default:
                return -1;
        }
    }

    float finishDismissal(MotionEvent event) {
        if (velocity == null) return 0;
        velocity.addMovement(event);
        velocity.computeCurrentVelocity(1000);
        float speed = velocity.getYVelocity();
        velocity.recycle();
        velocity = null;
        closingTouch = false;
        return speed;
    }

    private void cancelAutoOpen() {
        userEditedSearch = false;
        search.removeCallbacks(openSingleMatch);
    }

    private boolean shouldAutoOpen() {
        return userEditedSearch && catalogReady && home.drawerIsOpen()
            && home.hasWindowFocus() && search.hasFocus() && visible.size() == 1
            && search.getText().toString().trim().length() >= 2
            && home.preferences().getBoolean("autoOpenMatch", false);
    }

    private void scheduleAutoOpen() {
        search.removeCallbacks(openSingleMatch);
        if (shouldAutoOpen()) search.postDelayed(openSingleMatch, 450);
    }

    private void reload() {
        catalogReady = false;
        int generation = ++loadGeneration;
        loader.execute(() -> {
            List<AppCatalog.Entry> loaded = AppCatalog.apps(getApplicationContext());
            AppCatalog.WorkApps loadedWork = AppCatalog.workApps(getApplicationContext());
            home.runOnUiThread(() -> {
                if (!active || generation != loadGeneration) return;
                cached = loaded;
                apps = loaded;
                work = loadedWork;
                catalogReady = true;
                if (!work.present && showWork) tabs.check(tabs.getChildAt(0).getId());
                tabs.setVisibility(work.present ? View.VISIBLE : View.GONE);
                filter(search.getText().toString());
                scheduleAutoOpen();
                icons.warm(apps, work.entries, iconMode);
            });
        });
    }

    private SharedPreferences appNames() {
        return getSharedPreferences("appNames", MODE_PRIVATE);
    }

    private String nameKey(AppCatalog.Entry app) {
        long serial = userSerials.computeIfAbsent(app.user,
            user -> getSystemService(UserManager.class).getSerialNumberForUser(user));
        return (serial >= 0 ? Long.toString(serial) : app.user.toString())
            + "/" + app.component.flattenToShortString();
    }

    private String displayName(AppCatalog.Entry app) {
        return appNames().getString(nameKey(app), app.label);
    }

    private void rename(AppCatalog.Entry app) {
        String key = nameKey(app);
        EditText field = new EditText(this);
        field.setSingleLine();
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        field.setText(displayName(app));
        field.selectAll();
        LinearLayout content = new LinearLayout(this);
        content.setPadding(dp(24), dp(12), dp(24), 0);
        content.addView(field, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Edit app name").setView(content)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton("Reset name", (window, action) -> {
                appNames().edit().remove(key).apply();
                home.refreshShortcutNames();
                filter(search.getText().toString());
            })
            .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(window -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = field.getText().toString().trim();
            if (name.isEmpty()) {
                field.setError("Enter an app name");
                return;
            }
            appNames().edit().putString(key, name).apply();
            home.refreshShortcutNames();
            filter(search.getText().toString());
            dialog.dismiss();
        }));
        field.requestFocus();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
    }

    private void filter(String text) {
        String query = text.trim().toLowerCase(Locale.getDefault());
        visible.clear();
        List<AppCatalog.Entry> partial = new ArrayList<>();
        for (AppCatalog.Entry app : showWork ? work.entries : apps) {
            String name = displayName(app).toLowerCase(Locale.getDefault());
            if (name.startsWith(query)) visible.add(app);
            else if (name.contains(query)) partial.add(app);
        }
        if (visible.isEmpty()) visible.addAll(partial);
        Collator alphabet = Collator.getInstance();
        visible.sort((left, right) -> alphabet.compare(displayName(left), displayName(right)));
        List<String> labels = new ArrayList<>();
        for (AppCatalog.Entry app : visible) labels.add(displayName(app));
        empty.setVisibility(showWork && labels.isEmpty() ? View.VISIBLE : View.GONE);
        if (showWork && labels.isEmpty()) {
            empty.setText(work.paused ? "Work apps are paused" :
                query.isEmpty() ? "No work apps available" : "No matching work apps");
        }
        rows.setNotifyOnChange(false);
        rows.clear();
        rows.addAll(labels);
        rows.notifyDataSetChanged();
    }

    private void launch(AppCatalog.Entry app, View origin) {
        if (!home.drawerIsOpen()) return;
        cancelAutoOpen();
        try {
            getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(search.getWindowToken(), 0);
            ActivityOptions motion = ActivityOptions.makeScaleUpAnimation(origin, 0, 0,
                Math.max(1, origin.getWidth()), Math.max(1, origin.getHeight()));
            if (app.user.equals(Process.myUserHandle())) {
                home.startActivity(app.launchIntent(), motion.toBundle());
            } else {
                getSystemService(LauncherApps.class).startMainActivity(app.component, app.user, null, motion.toBundle());
            }
            home.closeDrawerAfterLaunch();
        } catch (ActivityNotFoundException | SecurityException | IllegalStateException exception) {
            Toast.makeText(this, "Unable to open " + displayName(app), Toast.LENGTH_SHORT).show();
        }
    }

    void stop() {
        if (!active) return;
        active = false;
        cancelAutoOpen();
        unregisterReceiver(profileChanges);
        ++loadGeneration;
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    void destroy() {
        stop();
        icons.close();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
