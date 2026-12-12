package dev.plainhome;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

public abstract class LauncherActivity extends Activity {
    private int appliedTheme;
    private float backStartX, backStartY;
    private int backEdge;

    boolean edgeBackAvailable() { return true; }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                backEdge = 0;
                if (!edgeBackAvailable() || !preferences().getBoolean("edgeSwipeBack", false)) break;
                backStartX = event.getRawX();
                backStartY = event.getRawY();
                View decor = getWindow().getDecorView();
                int[] location = new int[2];
                decor.getLocationOnScreen(location);
                float x = backStartX - location[0];
                float edgeWidth = 24 * getResources().getDisplayMetrics().density;
                if (x <= edgeWidth) backEdge = 1;
                else if (x >= decor.getWidth() - edgeWidth) backEdge = -1;
                break;
            case MotionEvent.ACTION_MOVE:
                float travel = event.getRawX() - backStartX;
                float vertical = Math.abs(event.getRawY() - backStartY);
                if (vertical > Math.abs(travel) && vertical > 24 * getResources().getDisplayMetrics().density)
                    backEdge = 0;
                break;
            case MotionEvent.ACTION_UP:
                float inward = (event.getRawX() - backStartX) * backEdge;
                backEdge = 0;
                if (inward >= 56 * getResources().getDisplayMetrics().density
                        && inward > 1.5f * Math.abs(event.getRawY() - backStartY)) {
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    onBackPressed();
                    return true;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                backEdge = 0;
                break;
        }
        return super.dispatchTouchEvent(event);
    }

    SharedPreferences preferences() {
        // Preserve preferences written by HomeActivity in earlier versions.
        return getSharedPreferences("HomeActivity", MODE_PRIVATE);
    }

    @Override
    public void onCreate(Bundle state) {
        appliedTheme = LauncherTheme.read(this).style;
        setTheme(appliedTheme);
        super.onCreate(state);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (appliedTheme != LauncherTheme.read(this).style) recreate();
    }

    boolean hideNavigationBar() {
        return preferences().getBoolean("hideNavigationBar", false);
    }

    boolean hideStatusBar() {
        return preferences().getBoolean("hideStatusBar", false);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applySystemBars();
    }

    @SuppressWarnings("deprecation")
    void applySystemBars() {
        boolean hideNavigation = hideNavigationBar();
        boolean hideStatus = hideStatusBar();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller == null) return;
            controller.setSystemBarsBehavior(hideNavigation || hideStatus
                ? WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                : WindowInsetsController.BEHAVIOR_DEFAULT);
            int hidden = 0;
            if (hideNavigation) hidden |= WindowInsets.Type.navigationBars();
            if (hideStatus) hidden |= WindowInsets.Type.statusBars();
            int visible = (WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars()) & ~hidden;
            if (hidden != 0) controller.hide(hidden);
            if (visible != 0) controller.show(visible);
        } else {
            View decor = getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility() & ~(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN);
            if (hideNavigation) flags |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            if (hideStatus) flags |= View.SYSTEM_UI_FLAG_FULLSCREEN;
            if (hideNavigation || hideStatus) flags |= View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            decor.setSystemUiVisibility(flags);
        }
        getWindow().getDecorView().requestApplyInsets();
    }
}
