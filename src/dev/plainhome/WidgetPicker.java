package dev.plainhome;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.content.ContextWrapper;
import android.os.UserHandle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.text.Editable;
import android.text.TextWatcher;
import java.util.Locale;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class WidgetPicker extends ContextWrapper {
    private final HomeActivity home;
    WidgetPicker(HomeActivity home) { super(home); this.home = home; }
    private static final class Entry {
        final AppWidgetProviderInfo info;
        final String app, name;

        Entry(AppWidgetProviderInfo info, String app, String name) {
            this.info = info;
            this.app = app;
            this.name = name;
        }

        boolean sameApp(Entry other) {
            return info.provider.getPackageName().equals(other.info.provider.getPackageName())
                && info.getProfile().equals(other.info.getProfile());
        }
    }

    View build() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(12), dp(20), 0);
        TextView title = text("Add widget", 32);
        title.setAccessibilityHeading(true);
        page.addView(title);
        EditText search = new EditText(this);
        search.setSingleLine();
        search.setHint("Search widgets");
        page.addView(search);
        List<Entry> entries = entries();
        List<Entry> visible = new ArrayList<>(entries);
        TextView empty = text("No matching widgets", 16);
        page.addView(empty);
        ListView list = new ListView(this);
        list.setDivider(null);
        ArrayAdapter<Entry> adapter = new ArrayAdapter<Entry>(this, 0, visible) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                Entry entry = getItem(position);
                LinearLayout row = new LinearLayout(WidgetPicker.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, dp(12), 0, dp(8));
                if (position == 0 || !entry.sameApp(getItem(position - 1))) {
                    TextView header = text(entry.app, 21);
                    header.setAccessibilityHeading(true);
                    row.addView(header);
                }
                FrameLayout frame = new FrameLayout(WidgetPicker.this) {
                    @Override public boolean onInterceptTouchEvent(MotionEvent event) { return true; }
                };
                frame.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                frame.setPadding(dp(8), dp(8), dp(8), dp(8));
                frame.setBackgroundColor(LauncherTheme.read(WidgetPicker.this) == LauncherTheme.LIGHT
                    ? 0xffe9ebe8 : 0xff252828);
                row.addView(frame, new LinearLayout.LayoutParams(-1, dp(150)));
                View preview = preview(entry.info, frame);
                frame.addView(preview, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
                row.addView(text(entry.name, 16));
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setEmptyView(empty);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable text) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                String query = text.toString().trim().toLowerCase(Locale.getDefault());
                visible.clear();
                for (Entry entry : entries) {
                    String label = (entry.app + " " + entry.name).toLowerCase(Locale.getDefault());
                    if (label.contains(query)) visible.add(entry);
                }
                adapter.notifyDataSetChanged();
                list.setSelection(0);
            }
        });
        page.setFocusableInTouchMode(true);
        page.requestFocus();
        list.setOnItemClickListener((parent, view, index, id) -> {
            home.pickWithoutDrag(visible.get(index).info);
        });
        list.setOnItemLongClickListener((parent, row, index, id) ->
            home.dragFromPicker(row, visible.get(index).info));
        page.addView(list);
        return page;
    }

    private List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        LauncherApps launcher = getSystemService(LauncherApps.class);
        for (UserHandle profile : launcher.getProfiles()) {
            try {
                for (AppWidgetProviderInfo info : manager.getInstalledProvidersForProfile(profile)) {
                    if ((info.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0
                            || (info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER) != 0) continue;
                    String app = info.provider.getPackageName();
                    try {
                        ApplicationInfo application = launcher.getApplicationInfo(app, 0, profile);
                        app = application.loadLabel(getPackageManager()).toString();
                    } catch (PackageManager.NameNotFoundException ignored) { }
                    entries.add(new Entry(info, app, info.loadLabel(getPackageManager())));
                }
            } catch (SecurityException ignored) { /* Profile is unavailable. */ }
        }
        entries.sort(Comparator.comparing((Entry e) -> e.app, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(e -> e.info.provider.getPackageName())
            .thenComparingInt(e -> e.info.getProfile().hashCode())
            .thenComparing(e -> e.name, String.CASE_INSENSITIVE_ORDER));
        return entries;
    }

    private View preview(AppWidgetProviderInfo info, ViewGroup parent) {
        if (Build.VERSION.SDK_INT >= 31 && info.previewLayout != 0) {
            View layout = inflatePreview(info, info.previewLayout, parent);
            if (layout != null) return layout;
        }
        if (info.previewImage != 0) {
            try {
                Drawable image = info.loadPreviewImage(this, getResources().getDisplayMetrics().densityDpi);
                if (image != null) {
                    ImageView view = new ImageView(this);
                    view.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    view.setImageDrawable(image);
                    return view;
                }
            } catch (RuntimeException ignored) { /* Try the widget's initial layout. */ }
        }
        View layout = inflatePreview(info, info.initialLayout, parent);
        if (layout != null) return layout;
        TextView missing = text("Preview unavailable", 14);
        missing.setGravity(Gravity.CENTER);
        return missing;
    }

    private View inflatePreview(AppWidgetProviderInfo info, int layout, ViewGroup parent) {
        if (layout == 0) return null;
        try {
            return new RemoteViews(info.provider.getPackageName(), layout).apply(this, parent);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private TextView text(String value, int size) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setPadding(0, dp(4), 0, dp(6));
        return text;
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }
}
