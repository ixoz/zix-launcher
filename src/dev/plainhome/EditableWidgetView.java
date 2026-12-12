package dev.plainhome;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

final class EditableWidgetView extends AppWidgetHostView {
    private float downX, downY;
    private long downTime;
    interface MoveListener { boolean start(float x, float y); }
    MoveListener moveListener;
    private boolean editing, dragging;
    private final Runnable hold = () -> {
        MotionEvent cancel = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(),
            MotionEvent.ACTION_CANCEL, downX, downY, 0);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
        editing = performLongClick();
        if (editing) getParent().requestDisallowInterceptTouchEvent(true);
    };

    EditableWidgetView(Context context) { super(context); }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                editing = false; dragging = false;
                downX = event.getX();
                downY = event.getY();
                downTime = event.getDownTime();
                removeCallbacks(hold);
                postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_MOVE:
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (Math.abs(event.getX() - downX) > slop || Math.abs(event.getY() - downY) > slop)
                {
                    removeCallbacks(hold);
                    if (editing && !dragging && moveListener != null)
                        dragging = moveListener.start(event.getX(), event.getY());
                }
                break;
            default:
                removeCallbacks(hold);
        }
        if (!editing) super.dispatchTouchEvent(event);
        return true;
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(hold);
        super.onDetachedFromWindow();
    }
}
