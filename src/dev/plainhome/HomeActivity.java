package dev.plainhome;

import android.app.AlertDialog;
import android.animation.ValueAnimator;
import android.view.animation.PathInterpolator;
import android.app.admin.DevicePolicyManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.Context;
import android.content.ComponentName;
import android.content.pm.LauncherApps;
import android.os.UserManager;
import android.os.UserHandle;
import android.os.Process;
import android.text.TextUtils;
import android.util.TypedValue;
import org.json.JSONException;
import org.json.JSONObject;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Point;
import android.graphics.Canvas;
import android.view.DragEvent;
import java.util.Map;
import java.util.LinkedHashMap;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.os.Bundle;
import android.os.Build;
import android.util.SizeF;
import java.util.Collections;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

public final class HomeActivity extends LauncherActivity {
    private static final int HOST = 1, BIND = 10, CONFIGURE = 11;
    private static final String PENDING = "pendingWidget";
    private AppWidgetHost host;
    private AppWidgetManager manager;
    private WidgetBoard widgets;
    private FrameLayout editControls, root;
    private View picker;
    private AppDrawer drawer;
    private ValueAnimator drawerAnimation;
    private float drawerProgress;
    private boolean drawerOpen, draggingDrawerClosed;
    private int edgeDirection, dragStartPage;
    private final Runnable turnPage = () -> {
        if (edgeDirection > 0 && widgets.page == widgets.lastPage) widgets.extraPage = true;
        widgets.showPage(widgets.page + edgeDirection, true);
    };
    private static final int NEW_WIDGET = -1;
    private static final class Placement {
        int id, width, height, anchorX, anchorY;
        AppWidgetProviderInfo provider;
        Rect target;
        Map<Integer, Rect> original = new LinkedHashMap<>();
        Map<Integer, Rect> positions;
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        host = new AppWidgetHost(this, HOST) {
            @Override protected AppWidgetHostView onCreateView(Context context, int id, AppWidgetProviderInfo info) {
                return new EditableWidgetView(context);
            }
        };
        manager = AppWidgetManager.getInstance(this);
        widgets = new WidgetBoard(this);
        widgets.drawerSwipe = new WidgetBoard.DrawerSwipe() {
            @Override public void move(float distance) {
                if (drawerAnimation != null) drawerAnimation.cancel();
                drawer.view().setVisibility(View.VISIBLE);
                setDrawerProgress(distance / drawerHeight());
            }

            @Override public void release(float distance, boolean cancelled) {
                float threshold = Math.min(dp(92), drawerHeight() * 0.22f);
                settleDrawer(!cancelled && distance >= threshold);
            }
        };
        widgets.doubleTapBlank = this::lockOnDoubleTap;
        widgets.setContentDescription("Home. Swipe up for apps or sideways for another page.");
        widgets.setOnLongClickListener(v -> { closeEditor(); homeOptions(); return true; });
        widgets.setOnClickListener(v -> closeEditor());
        root = new FrameLayout(this);
        root.addView(widgets);
        drawer = new AppDrawer(this);
        root.addView(drawer.view());
        drawer.view().setVisibility(View.GONE);
        drawer.view().addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
            setDrawerProgress(drawerProgress));
        root.setOnDragListener((v,e) -> handlePlacement(e));
        fitWorkspaceToSystemBars();
        setContentView(root);
        root.requestApplyInsets();
        if (state == null) handleAction(getIntent());
        else {
            widgets.page = state.getInt("homePage", 0);
            if (state.getBoolean("drawerOpen")) {
                drawerOpen = true;
                drawer.view().setVisibility(View.VISIBLE);
                setDrawerProgress(1f);
                widgets.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("homePage", widgets.page);
        out.putBoolean("drawerOpen", drawerOpen);
    }

    @SuppressWarnings("deprecation")
    private void fitWorkspaceToSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            View decor = getWindow().getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars() | WindowInsets.Type.captionBar() | WindowInsets.Type.displayCutout()
                        | (hideStatusBar() ? 0 : WindowInsets.Type.statusBars()));
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            } else {
                android.view.DisplayCutout cutout = insets.getDisplayCutout();
                v.setPadding(Math.max(insets.getStableInsetLeft(), cutout == null ? 0 : cutout.getSafeInsetLeft()),
                    Math.max(hideStatusBar() ? 0 : insets.getStableInsetTop(), cutout == null ? 0 : cutout.getSafeInsetTop()),
                    Math.max(insets.getStableInsetRight(), cutout == null ? 0 : cutout.getSafeInsetRight()),
                    Math.max(insets.getStableInsetBottom(), cutout == null ? 0 : cutout.getSafeInsetBottom()));
            }
            return insets;
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (drawer.view().getVisibility() == View.VISIBLE) closeDrawerAfterLaunch();
        handleAction(intent);
    }

    private void handleAction(Intent intent) {
        if ("dev.plainhome.PICK_WIDGET".equals(intent.getAction())) pickWidget();
    }

    private void lockOnDoubleTap() {
        if (editControls != null || picker != null || !preferences().getBoolean("doubleTapLock", false)) return;
        if (!ScreenLock.isActive(this)) return;
        try {
            getSystemService(DevicePolicyManager.class).lockNow();
        } catch (SecurityException unavailable) {
            message("Screen lock permission is unavailable");
        }
    }

    boolean drawerIsOpen() { return drawerOpen && !draggingDrawerClosed && drawerAnimation == null; }

    private int drawerHeight() {
        return Math.max(1, root.getHeight() - root.getPaddingTop() - root.getPaddingBottom());
    }

    private void setDrawerProgress(float progress) {
        drawerProgress = Math.max(0f, Math.min(1f, progress));
        drawer.view().setTranslationY(drawerHeight() * (1f - drawerProgress));
        drawer.view().setAlpha(Math.min(1f, drawerProgress * 1.4f));
    }

    private void openDrawer() {
        drawer.view().setVisibility(View.VISIBLE);
        settleDrawer(true);
    }

    private void settleDrawer(boolean open) {
        boolean wasOpen = drawerOpen;
        drawerOpen = open;
        if (drawerAnimation != null) drawerAnimation.cancel();
        if (!open) drawer.dismiss();
        float target = open ? 1f : 0f;
        ValueAnimator animator = ValueAnimator.ofFloat(drawerProgress, target);
        drawerAnimation = animator;
        boolean animate = ValueAnimator.areAnimatorsEnabled() && drawerProgress != target;
        animator.setDuration(animate ? 160 + Math.round(170 * Math.abs(target - drawerProgress)) : 0);
        animator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        animator.addUpdateListener(animation -> setDrawerProgress((float) animation.getAnimatedValue()));
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator animation) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (cancelled || drawerAnimation != animation) return;
                drawerAnimation = null;
                widgets.setImportantForAccessibility(open ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
                if (!open) hideDrawer();
                else if (!wasOpen) drawer.focus(preferences().getBoolean("showDrawerKeyboard", false));
            }
        });
        animator.start();
    }

    private void hideDrawer() {
        drawer.view().setVisibility(View.GONE);
        drawer.reset();
        widgets.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    void closeDrawerAfterLaunch() {
        if (drawerAnimation != null) drawerAnimation.cancel();
        drawerAnimation = null;
        drawerOpen = draggingDrawerClosed = false;
        drawer.dismiss();
        setDrawerProgress(0);
        hideDrawer();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (drawer == null || (!drawerOpen && !draggingDrawerClosed)) return super.dispatchTouchEvent(event);
        if (drawerAnimation != null) return true;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            float speed = drawer.finishDismissal(event);
            if (!draggingDrawerClosed) return super.dispatchTouchEvent(event);
            draggingDrawerClosed = false;
            boolean close = action == MotionEvent.ACTION_UP && (drawerProgress <= 0.75f
                || (drawerProgress < 0.96f && speed > dp(650)));
            settleDrawer(!close);
            return true;
        }
        float distance = drawer.trackDismissal(event);
        if (distance < 0) return super.dispatchTouchEvent(event);
        if (!draggingDrawerClosed) {
            draggingDrawerClosed = true;
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }
        setDrawerProgress(1f - distance / drawerHeight());
        return true;
    }

    private boolean layoutLocked() {
        return preferences().getBoolean("lockHomeLayout", false);
    }

    private boolean canEditLayout() {
        if (!layoutLocked()) return true;
        message("Home layout is locked");
        return false;
    }

    private void homeOptions() {
        boolean locked = layoutLocked();
        String[] items = locked ? new String[]{"Unlock layout", "All apps", "Settings"}
            : new String[]{"Lock layout", "All apps", "Settings", "Add widget", "Remove item"};
        new AlertDialog.Builder(this).setItems(items, (dialog, index) -> {
            switch (index) {
                case 0:
                    preferences().edit().putBoolean("lockHomeLayout", !locked).apply();
                    closeEditor();
                    message(locked ? "Home layout unlocked" : "Home layout locked");
                    break;
                case 1: openDrawer(); break;
                case 2: startActivity(new Intent(this, LauncherSettings.class)); break;
                case 3: pickWidget(); break;
                case 4: removeWidget(); break;
            }
        }).show();
    }

    private void pickWidget() {
        if (picker != null || !canEditLayout()) return;
        closeEditor();
        picker = new WidgetPicker(this).build();
        android.util.TypedValue background = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.windowBackground, background, true);
        if (background.resourceId != 0) picker.setBackgroundResource(background.resourceId);
        else picker.setBackgroundColor(background.data);
        picker.setClickable(true);
        root.addView(picker);
    }

    private void closePicker() {
        if (picker != null) {
            getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(picker.getWindowToken(), 0);
            root.removeView(picker);
        }
        picker = null;
    }

    @Override boolean edgeBackAvailable() {
        return drawerOpen || picker != null || editControls != null;
    }

    @Override public void onBackPressed() {
        if (drawer.view().getVisibility() == View.VISIBLE) settleDrawer(false);
        else if (picker != null) closePicker();
        else if (editControls != null) closeEditor();
        else if (widgets.page > 0) widgets.showPage(0, true);
        else super.onBackPressed();
    }

    void pickWithoutDrag(AppWidgetProviderInfo provider) {
        if (!canEditLayout()) return;
        closePicker();
        bind(provider, null);
    }

    boolean dragFromPicker(View source, AppWidgetProviderInfo provider) {
        if (!canEditLayout()) return false;
        Placement p = new Placement();
        p.id = NEW_WIDGET;
        p.provider = provider;
        Rect padding = AppWidgetHostView.getDefaultPaddingForWidget(this, provider.provider, null);
        p.width = Math.min(widgets.columnWidth() * WidgetBoard.COLUMNS - widgets.gutter,
            defaultWidth(provider, padding.left + padding.right, widgets.columnWidth()));
        p.height = Math.min(widgets.maxTileHeight(), defaultHeight(provider) + padding.top + padding.bottom);
        p.anchorX = p.width / 2; p.anchorY = p.height / 2;
        if (!startPlacement(source, p)) return false;
        getSystemService(android.view.inputmethod.InputMethodManager.class)
            .hideSoftInputFromWindow(picker.getWindowToken(), 0);
        picker.setVisibility(View.INVISIBLE);
        return true;
    }

    private boolean dragTile(FrameLayout tile, float x, float y) {
        if (layoutLocked()) return false;
        WidgetBoard.Cell cell = (WidgetBoard.Cell)tile.getLayoutParams();
        Placement p = new Placement();
        p.id = cell.id; p.width = tile.getWidth(); p.height = tile.getHeight();
        p.anchorX = clamp(Math.round(x), 0, p.width);
        p.anchorY = clamp(Math.round(y), 0, p.height);
        if (!startPlacement(tile, p)) return false;
        tile.setAlpha(0f);
        return true;
    }

    private boolean startPlacement(View source, Placement p) {
        for (int i = 0; i < widgets.getChildCount(); i++) {
            WidgetBoard.Cell c = (WidgetBoard.Cell)widgets.getChildAt(i).getLayoutParams();
            p.original.put(c.id, new Rect(c.bounds));
        }
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(source) {
            @Override public void onProvideShadowMetrics(Point size, Point touch) {
                size.set(p.width, p.height); touch.set(p.anchorX, p.anchorY);
            }
            @Override public void onDrawShadow(Canvas canvas) {
                canvas.save();
                canvas.scale((float)p.width / source.getWidth(), (float)p.height / source.getHeight());
                source.draw(canvas);
                canvas.restore();
            }
        };
        dragStartPage = widgets.page;
        edgeDirection = 0;
        return source.startDragAndDrop(null, shadow, p, View.DRAG_FLAG_OPAQUE);
    }

    private boolean handlePlacement(DragEvent event) {
        if (!(event.getLocalState() instanceof Placement)) return false;
        Placement p = (Placement)event.getLocalState();
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_LOCATION:
            case DragEvent.ACTION_DROP:
                int[] board = new int[2], window = new int[2];
                widgets.getLocationInWindow(board); root.getLocationInWindow(window);
                int unit = widgets.columnWidth();
                int w = Math.min(WidgetBoard.COLUMNS, (p.width + widgets.gutter + unit - 1) / unit);
                int h = (p.height + widgets.gutter + widgets.rowHeight - 1) / widgets.rowHeight;
                int x = clamp(Math.round((event.getX() + window[0] - board[0] - widgets.gutter - p.anchorX) / unit),
                    0, WidgetBoard.COLUMNS - w);
                int localY = Math.round((event.getY() + window[1] - board[1] - widgets.gutter - p.anchorY) / widgets.rowHeight);
                int y = widgets.page * widgets.rowsPerPage() + clamp(localY, 0, widgets.rowsPerPage() - h);
                float fingerX = event.getX() + window[0] - board[0];
                int direction = fingerX >= widgets.getWidth()-dp(36) ? 1 : fingerX <= dp(36) ? -1 : 0;
                if (event.getAction() == DragEvent.ACTION_DRAG_LOCATION && direction != edgeDirection) {
                    root.removeCallbacks(turnPage);
                    edgeDirection = direction;
                    if (direction != 0) root.postDelayed(turnPage, 450);
                }
                Rect target = new Rect(x, y, x + w, y + h);
                if (!target.equals(p.target)) {
                    p.target = target;
                    p.positions = DropLayout.place(p.original, p.id, target, widgets.rowsPerPage());
                    for (int i = 0; i < widgets.getChildCount(); i++) {
                        View tile = widgets.getChildAt(i);
                        WidgetBoard.Cell c = (WidgetBoard.Cell)tile.getLayoutParams();
                        if (c.id == p.id) continue;
                        Rect next = p.positions.get(c.id);
                        if (next != null) tile.animate().translationX(widgets.pixelX(next) - widgets.pixelX(c.bounds))
                            .translationY(widgets.pixelY(next) - widgets.pixelY(c.bounds)).setDuration(140).start();
                    }
                }
                if (event.getAction() == DragEvent.ACTION_DROP) {
                    if (p.provider == null) { savePlacement(p.positions); revealWidget(p.id); }
                    else { closePicker(); bind(p.provider, p.positions); }
                }
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                root.removeCallbacks(turnPage); edgeDirection = 0;
                return true;
            case DragEvent.ACTION_DRAG_ENDED:
                root.removeCallbacks(turnPage); edgeDirection = 0;
                widgets.extraPage = false;
                if (!event.getResult()) widgets.showPage(dragStartPage, true);
                widgets.requestLayout();
                for (int i = 0; i < widgets.getChildCount(); i++) {
                    View tile = widgets.getChildAt(i);
                    tile.animate().cancel(); tile.setTranslationX(0); tile.setTranslationY(0); tile.setAlpha(1);
                }
                if (picker != null) picker.setVisibility(View.VISIBLE);
                return true;
            default: return true;
        }
    }

    private void savePlacement(Map<Integer, Rect> positions) {
        SharedPreferences.Editor save = preferences().edit();
        for (int i = 0; i < widgets.getChildCount(); i++) {
            WidgetBoard.Cell c = (WidgetBoard.Cell)widgets.getChildAt(i).getLayoutParams();
            Rect next = positions.get(c.id);
            if (next == null) continue;
            c.column = next.left; c.row = next.top;
            c.savedPage = next.top / widgets.rowsPerPage(); c.localRow = next.top % widgets.rowsPerPage();
            save.putInt("page:" + c.id, c.savedPage).putInt("localRow:" + c.id, c.localRow);
            save.putInt("column:" + c.id, c.column).putInt("row:" + c.id, c.row);
        }
        save.apply();
        widgets.requestLayout();
    }

    private String label(AppWidgetProviderInfo info) {
        return info.loadLabel(getPackageManager());
    }

    private void bind(AppWidgetProviderInfo provider, Map<Integer, Rect> positions) {
        if (!canEditLayout()) return;
        discardPending();
        int id = host.allocateAppWidgetId();
        SharedPreferences.Editor pending = preferences().edit().putInt(PENDING, id);
        if (positions != null) for (Map.Entry<Integer, Rect> entry : positions.entrySet()) {
            int key = entry.getKey() == NEW_WIDGET ? id : entry.getKey();
            pending.putInt("pending-column:" + key, entry.getValue().left)
                .putInt("pending-row:" + key, entry.getValue().top)
                .putInt("pending-page:" + key, entry.getValue().top / widgets.rowsPerPage())
                .putInt("pending-localRow:" + key, entry.getValue().top % widgets.rowsPerPage());
        }
        pending.commit();
        try {
            if (manager.bindAppWidgetIdIfAllowed(id, provider.getProfile(), provider.provider, null)) {
                configure(id);
            } else {
                startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, provider.getProfile()), BIND);
            }
        } catch (SecurityException | ActivityNotFoundException e) {
            discardPending();
            message("This widget could not be added");
        }
    }

    private void configure(int id) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null) { discardPending(); return; }
        if (info.configure == null) { finishWidget(); return; }
        try {
            host.startAppWidgetConfigureActivityForResult(this, id, 0, CONFIGURE, null);
        } catch (ActivityNotFoundException | SecurityException e) {
            discardPending();
            message("Widget setup is unavailable");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != BIND && request != CONFIGURE) return;
        int id = preferences().getInt(PENDING, -1);
        if (id < 0) return;
        if (result != RESULT_OK) discardPending();
        else if (request == BIND) configure(id);
        else finishWidget();
    }

    private void discardPending() {
        int id = preferences().getInt(PENDING, -1);
        if (id >= 0) host.deleteAppWidgetId(id);
        completePending(false);
    }

    private void finishWidget() {
        int id = preferences().getInt(PENDING, -1);
        completePending(true);
        renderWidgets();
        revealWidget(id);
    }

    private void revealWidget(int id) {
        widgets.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                widgets.getViewTreeObserver().removeOnPreDrawListener(this);
                for (int i = 0; i < widgets.getChildCount(); i++) {
                    View tile = widgets.getChildAt(i);
                    if (((WidgetBoard.Cell)tile.getLayoutParams()).id != id) continue;
                    widgets.showPage(((WidgetBoard.Cell)tile.getLayoutParams()).bounds.top / widgets.rowsPerPage(), true);
                    break;
                }
                return true;
            }
        });
    }

    private void completePending(boolean commitPositions) {
        SharedPreferences.Editor edit = preferences().edit().remove(PENDING);
        for (String key : preferences().getAll().keySet()) {
            if (key.startsWith("pending-")) {
                if (commitPositions) edit.putInt(key.substring(8), preferences().getInt(key, 0));
                edit.remove(key);
            }
        }
        edit.apply();
    }

    private int defaultHeight(AppWidgetProviderInfo info) {
        int height = info.minHeight;
        if (Build.VERSION.SDK_INT >= 31 && info.targetCellHeight > 0) {
            int preferred = dp(72 * info.targetCellHeight);
            if (info.maxResizeHeight > 0) preferred = Math.min(preferred, info.maxResizeHeight);
            height = Math.max(height, preferred);
        }
        return height > 0 ? height : dp(72);
    }

    private int defaultWidth(AppWidgetProviderInfo info, int padding, int unit) {
        int span = Build.VERSION.SDK_INT >= 31 && info.targetCellWidth > 0
            ? Math.min(WidgetBoard.COLUMNS, info.targetCellWidth) : 2;
        return Math.max(unit * span - widgets.gutter, info.minWidth + padding);
    }

    void addAppShortcut(AppCatalog.Entry app) {
        if (!canEditLayout()) return;
        UserManager users = getSystemService(UserManager.class);
        long serial = users.getSerialNumberForUser(app.user);
        if (serial < 0) { message("App profile is unavailable"); return; }
        int id = preferences().getInt("nextShortcutId", -2);
        int page = widgets.page;
        int row = 0, column = 0;
        int heightRows = Math.min(2, widgets.rowsPerPage());
        List<Rect> occupied = new ArrayList<>();
        for (int i = 0; i < widgets.getChildCount(); i++) {
            occupied.add(((WidgetBoard.Cell) widgets.getChildAt(i).getLayoutParams()).bounds);
        }
        boolean found = false;
        for (; !found; page++) {
            for (row = 0; row <= widgets.rowsPerPage() - heightRows && !found; row++) {
                for (column = 0; column <= WidgetBoard.COLUMNS - 2; column++) {
                    Rect spot = new Rect(column, page * widgets.rowsPerPage() + row, column + 2,
                        page * widgets.rowsPerPage() + row + heightRows);
                    boolean free = true;
                    for (Rect other : occupied) {
                        if (Rect.intersects(spot, other)) { free = false; break; }
                    }
                    if (free) { found = true; break; }
                }
            }
        }
        try {
            JSONObject data = new JSONObject().put("app", app.component.flattenToShortString())
                .put("profile", serial).put("label", app.label);
            preferences().edit().putString("shortcut:" + id, data.toString())
                .putInt("nextShortcutId", id - 1).putInt("page:" + id, page - 1)
                .putInt("localRow:" + id, row - 1).putInt("column:" + id, column).apply();
        } catch (JSONException invalid) {
            message("Unable to add this app shortcut");
            return;
        }
        closeDrawerAfterLaunch();
        renderWidgets();
        revealWidget(id);
    }

    void refreshShortcutNames() {
        for (int i = 0; i < widgets.getChildCount(); i++) {
            FrameLayout tile = (FrameLayout)widgets.getChildAt(i);
            int id = ((WidgetBoard.Cell)tile.getLayoutParams()).id;
            if (id > -2) continue;
            try {
                JSONObject data = new JSONObject(preferences().getString("shortcut:" + id, ""));
                ((TextView)tile.getChildAt(0)).setText(shortcutName(data));
            } catch (JSONException ignored) { }
        }
    }

    private String shortcutName(JSONObject data) {
        String key = data.optLong("profile") + "/" + data.optString("app");
        return getSharedPreferences("appNames", MODE_PRIVATE).getString(key, data.optString("label"));
    }

    private void renderShortcuts(int unit) {
        int last = preferences().getInt("nextShortcutId", -2);
        for (int id = -2; id > last; id--) {
            String saved = preferences().getString("shortcut:" + id, null);
            if (saved == null) continue;
            try {
                JSONObject data = new JSONObject(saved);
                ComponentName component = ComponentName.unflattenFromString(data.optString("app"));
                if (component == null) continue;
                WidgetBoard.Cell cell = readCell(id, unit * 2 - widgets.gutter, widgets.rowHeight * 2 - widgets.gutter);
                FrameLayout tile = new FrameLayout(this);
                TextView text = new TextView(this);
                text.setGravity(Gravity.CENTER);
                text.setMaxLines(1);
                text.setEllipsize(TextUtils.TruncateAt.END);
                text.setPadding(dp(4), 0, dp(4), 0);
                text.setAutoSizeTextTypeUniformWithConfiguration(10, 72, 1, TypedValue.COMPLEX_UNIT_SP);
                text.setTextColor(ColorChoice.text(this));
                text.setText(shortcutName(data));
                text.setOnClickListener(v -> launchShortcut(component, data.optLong("profile"), shortcutName(data)));
                text.setOnLongClickListener(v -> {
                    editWidget(tile, null, text.getText().toString());
                    return true;
                });
                tile.addView(text, new FrameLayout.LayoutParams(-1, -1));
                widgets.addView(tile, cell);
            } catch (JSONException ignored) { /* Skip malformed saved items. */ }
        }
    }

    private void launchShortcut(ComponentName component, long serial, String name) {
        UserHandle user = getSystemService(UserManager.class).getUserForSerialNumber(serial);
        if (user == null) { message("App profile is unavailable"); return; }
        try {
            if (Process.myUserHandle().equals(user)) startActivity(Intent.makeMainActivity(component));
            else getSystemService(LauncherApps.class).startMainActivity(component, user, null, null);
        } catch (ActivityNotFoundException | SecurityException | IllegalStateException unavailable) {
            message("Unable to open " + name);
        }
    }

    private WidgetBoard.Cell readCell(int id, int width, int height) {
        int savedWidth = preferences().getInt("width:" + id, -1);
        int savedHeight = preferences().getInt("height:" + id, -1);
        WidgetBoard.Cell cell = new WidgetBoard.Cell(id, savedWidth > 0 ? dp(savedWidth) : width,
            savedHeight > 0 ? dp(savedHeight) : height);
        cell.savedPage = preferences().getInt("page:" + id, -1);
        cell.localRow = preferences().getInt("localRow:" + id, 0);
        cell.column = preferences().getInt("column:" + id, -1);
        cell.row = preferences().getInt("row:" + id, -1);
        return cell;
    }

    private void renderWidgets() {
        editControls = null;
        widgets.removeAllViews();
        int pending = preferences().getInt(PENDING, -1);
        int available = widgets.getWidth() > 0 ? widgets.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int unit = Math.max(1, (available - 2 * widgets.gutter) / WidgetBoard.COLUMNS);
        for (int id : host.getAppWidgetIds()) {
            AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
            if (id == pending || info == null) continue;
            AppWidgetHostView view = host.createView(this, id, info);
            int height = defaultHeight(info) + view.getPaddingTop() + view.getPaddingBottom();
            int width = defaultWidth(info, view.getPaddingLeft() + view.getPaddingRight(), unit);
            WidgetBoard.Cell cell = readCell(id, width, height);
            FrameLayout tile = new FrameLayout(this);
            tile.addView(view, new FrameLayout.LayoutParams(-1, -1));
            widgets.addView(tile, cell);
            ((EditableWidgetView)view).moveListener = (x,y) -> dragTile(tile, x, y);
            view.setOnLongClickListener(v -> { editWidget(tile, view, label(info)); return true; });
            tile.setOnHoverListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_HOVER_ENTER && editControls == null && !layoutLocked())
                    editWidget(tile, view, label(info));
                return false;
            });
            view.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
                if (r-l == or-ol && b-t == ob-ot) return;
                float density = getResources().getDisplayMetrics().density;
                int widthDp = Math.round((r-l)/density);
                int heightDp = Math.round((b-t)/density);
                if (Build.VERSION.SDK_INT >= 31) {
                    view.updateAppWidgetSize(new Bundle(),
                        Collections.singletonList(new SizeF(widthDp, heightDp)));
                } else {
                    view.updateAppWidgetSize(null, widthDp, heightDp, widthDp, heightDp);
                }
            });
        }
        renderShortcuts(unit);
    }

    private void closeEditor() {
        if (editControls != null && editControls.getParent() instanceof FrameLayout)
            ((FrameLayout)editControls.getParent()).removeView(editControls);
        editControls = null;
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private void editWidget(FrameLayout tile, AppWidgetHostView widget, String name) {
        if (!canEditLayout()) return;
        closeEditor();
        FrameLayout overlay = new FrameLayout(this);
        editControls = overlay;
        overlay.setBackground(shape(0x1225a897, 0xff31a594, 8));
        tile.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        drag(overlay, tile, widget, 0, 0);
        boolean resizable = widget == null || (widget.getAppWidgetInfo().resizeMode & AppWidgetProviderInfo.RESIZE_BOTH) != 0;
        if (resizable) {
            corner(overlay, tile, widget, -1, -1);
            corner(overlay, tile, widget, -1, 1);
            corner(overlay, tile, widget, 1, 1);
        }
        FrameLayout remove = new FrameLayout(this);
        remove.setContentDescription("Remove " + name);
        TextView cross = new TextView(this);
        cross.setText("×");
        cross.setTextSize(19);
        cross.setTextColor(Color.WHITE);
        cross.setGravity(Gravity.CENTER);
        cross.setIncludeFontPadding(false);
        cross.setBackground(shape(0xff323837, Color.WHITE, 20));
        remove.addView(cross, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        overlay.addView(remove, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.RIGHT));
        remove.setOnClickListener(v -> deleteWidget(((WidgetBoard.Cell)tile.getLayoutParams()).id));
    }

    private void corner(FrameLayout overlay, FrameLayout tile, AppWidgetHostView widget, int x, int y) {
        FrameLayout target = new FrameLayout(this);
        View dot = new View(this);
        dot.setBackground(shape(0xff218575, Color.WHITE, 10));
        target.addView(dot, new FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER));
        int gravity = (x < 0 ? Gravity.LEFT : Gravity.RIGHT) | (y < 0 ? Gravity.TOP : Gravity.BOTTOM);
        overlay.addView(target, new FrameLayout.LayoutParams(dp(40), dp(40), gravity));
        target.setContentDescription("Resize widget");
        drag(target, tile, widget, x, y);
    }

    private void drag(View target, FrameLayout tile, AppWidgetHostView widget, int edgeX, int edgeY) {
        target.setOnTouchListener(new View.OnTouchListener() {
            float startX, startY;
            int width, height, col, row;
            boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (layoutLocked()) return false;
                WidgetBoard.Cell c = (WidgetBoard.Cell) tile.getLayoutParams();
                boolean move = edgeX == 0;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        startX = e.getRawX(); startY = e.getRawY();
                        width = tile.getWidth(); height = tile.getHeight();
                        col = c.bounds.left; row = c.bounds.top; moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(e.getRawX() - startX), dy = Math.round(e.getRawY() - startY);
                        if (!moved && Math.max(Math.abs(dx), Math.abs(dy)) < dp(5)) return true;
                        moved = true;
                        int cellWidth = widgets.columnWidth();
                        if (move) {
                            return dragTile(tile, e.getX(), e.getY());
                        } else {
                            AppWidgetProviderInfo info = widget == null ? null : widget.getAppWidgetInfo();
                            c.column = col; c.row = row;
                            if (info == null || (info.resizeMode & AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0) {
                                int padding = widget == null ? 0 : widget.getPaddingLeft() + widget.getPaddingRight();
                                int max = (edgeX < 0 ? col + c.bounds.width() : WidgetBoard.COLUMNS - col) * cellWidth - widgets.gutter;
                                if (edgeX < 0) max = col * cellWidth + width;
                                if (info != null && Build.VERSION.SDK_INT >= 31 && info.maxResizeWidth > 0)
                                    max = Math.min(max, info.maxResizeWidth + padding);
                                c.width = clamp(width + edgeX * dx, Math.max(dp(48), info == null ? 0 : info.minResizeWidth + padding), max);
                                if (edgeX < 0) c.column = Math.max(0, col + Math.round((float)(width - c.width) / cellWidth));
                            }
                            if (info == null || (info.resizeMode & AppWidgetProviderInfo.RESIZE_VERTICAL) != 0) {
                                int padding = widget == null ? 0 : widget.getPaddingTop() + widget.getPaddingBottom();
                                int max = edgeY < 0 ? (row % widgets.rowsPerPage()) * widgets.rowHeight + height
                                    : widgets.maxTileHeight() - (row % widgets.rowsPerPage()) * widgets.rowHeight;
                                if (info != null && Build.VERSION.SDK_INT >= 31 && info.maxResizeHeight > 0)
                                    max = Math.min(max, info.maxResizeHeight + padding);
                                c.height = clamp(height + edgeY * dy, Math.max(dp(48), info == null ? 0 : info.minResizeHeight + padding), max);
                                if (edgeY < 0) c.row = Math.max(0, row + Math.round((float)(height - c.height) / widgets.rowHeight));
                            }
                        }
                        c.savedPage = c.row / widgets.rowsPerPage(); c.localRow = c.row % widgets.rowsPerPage();
                        tile.requestLayout();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                        if (moved) {
                            float density = getResources().getDisplayMetrics().density;
                            preferences().edit().putInt("width:" + c.id, Math.round(c.width / density))
                                .putInt("height:" + c.id, Math.round(c.height / density))
                                .putInt("column:" + c.id, c.column).putInt("row:" + c.id, c.row)
                                .putInt("page:" + c.id, c.savedPage).putInt("localRow:" + c.id, c.localRow).apply();
                        } else if (move && e.getActionMasked() == MotionEvent.ACTION_UP) closeEditor();
                        return true;
                    default: return true;
                }
            }
        });
    }

    private int clamp(int value, int min, int max) {
        return Math.min(max, Math.max(min, value));
    }

    private void deleteWidget(int id) {
        if (!canEditLayout()) return;
        if (id >= 0) host.deleteAppWidgetId(id);
        preferences().edit().remove("shortcut:" + id).remove("width:" + id).remove("height:" + id).remove("column:" + id).remove("row:" + id).remove("page:" + id).remove("localRow:" + id).apply();
        renderWidgets();
    }

    private void removeWidget() {
        if (!canEditLayout()) return;
        List<Integer> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < widgets.getChildCount(); i++) {
            FrameLayout tile = (FrameLayout)widgets.getChildAt(i);
            View item = tile.getChildAt(0);
            ids.add(((WidgetBoard.Cell)tile.getLayoutParams()).id);
            names.add(item instanceof AppWidgetHostView
                ? label(((AppWidgetHostView)item).getAppWidgetInfo()) : ((TextView)item).getText().toString());
        }
        if (ids.isEmpty()) { message("No items on Home"); return; }
        new AlertDialog.Builder(this).setTitle("Remove item").setItems(names.toArray(new String[0]),
            (dialog,index) -> {
                deleteWidget(ids.get(index));
            }).show();
    }

    @Override protected void onStart() {
        super.onStart();
        drawer.start();
        host.startListening();
        BuiltInWidgets.refresh(this);
        renderWidgets();
    }
    @Override public void onResume() {
        super.onResume();
        drawer.refresh();
    }

    @Override protected void onStop() {
        drawer.stop();
        root.removeCallbacks(turnPage);
        host.stopListening();
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (drawerAnimation != null) drawerAnimation.cancel();
        drawer.destroy();
        super.onDestroy();
    }

    private void message(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }
}
