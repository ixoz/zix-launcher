package dev.plainhome;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.view.MotionEvent;
import android.view.GestureDetector;
import android.view.ViewConfiguration;
import android.widget.OverScroller;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

/** A six-column workspace. Coordinates and saved positions are independent of screen density. */
final class WidgetBoard extends ViewGroup {
    static final int COLUMNS = 6;
    final int rowHeight, gutter;

    static final class Cell extends ViewGroup.LayoutParams {
        final int id;
        final Rect bounds = new Rect();
        int column = -1, row = -1, savedPage = -1, localRow;
        Cell(int id, int width, int height) {
            super(width, height);
            this.id = id;
        }
    }

    int page, lastPage;
    boolean extraPage;
    interface DrawerSwipe {
        void move(float distance);
        void release(float distance, boolean cancelled);
    }
    DrawerSwipe drawerSwipe;
    Runnable doubleTapBlank;
    private final GestureDetector blankTaps;
    private final OverScroller scroller;
    private final int slop;
    private float downX, downY;
    private int startOffset, gesture;
    private boolean widgetCanScroll;

    WidgetBoard(Context context) {
        super(context);
        blankTaps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onDoubleTapEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_UP && doubleTapBlank != null)
                    doubleTapBlank.run();
                return true;
            }
        });
        blankTaps.setIsLongpressEnabled(false);
        scroller = new OverScroller(context);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        float density = getResources().getDisplayMetrics().density;
        rowHeight = Math.round(24 * density);
        gutter = Math.round(4 * density);
    }

    private int viewportHeight;
    int pixelX(Rect bounds) {
        return gutter + (bounds.top / rowsPerPage()) * getWidth() + bounds.left * columnWidth();
    }

    int pixelY(Rect bounds) { return gutter + (bounds.top % rowsPerPage()) * rowHeight; }

    void showPage(int requested, boolean animate) {
        page = Math.max(0, Math.min(lastPage + (extraPage ? 1 : 0), requested));
        scroller.forceFinished(true);
        int destination = page * getWidth();
        if (animate && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            scroller.startScroll(getScrollX(), 0, destination - getScrollX(), 0, 220);
            postInvalidateOnAnimation();
        } else scrollTo(destination, 0);
    }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.getCurrX(), 0);
            postInvalidateOnAnimation();
        }
    }

    private boolean scrollableAt(View view, float x, float y) {
        if (view.canScrollVertically(1) || view.canScrollVertically(-1)) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = group.getChildCount()-1; i >= 0; i--) {
                View child = group.getChildAt(i);
                float cx = x + view.getScrollX() - child.getX(), cy = y + view.getScrollY() - child.getY();
                if (cx >= 0 && cy >= 0 && cx < child.getWidth() && cy < child.getHeight())
                    return scrollableAt(child, cx, cy);
            }
        }
        return false;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            scroller.forceFinished(true);
            downX = event.getX(); downY = event.getY(); startOffset = getScrollX(); gesture = 0;
            widgetCanScroll = scrollableAt(this, downX, downY);
        }
        return super.dispatchTouchEvent(event);
    }

    private void detect(MotionEvent event) {
        if (gesture != 0 || event.getActionMasked() != MotionEvent.ACTION_MOVE) return;
        float dx = event.getX()-downX, dy = event.getY()-downY;
        if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) gesture = 1;
        else if (!widgetCanScroll && -dy > slop && -dy > Math.abs(dx)) gesture = 2;
        if (gesture != 0) cancelLongPress();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        detect(event);
        return gesture != 0;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        blankTaps.onTouchEvent(event);
        detect(event);
        if (gesture == 0) return super.onTouchEvent(event);
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            blankTaps.onTouchEvent(cancel);
            cancel.recycle();
        }
        float dx = event.getX()-downX;
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE && gesture == 1)
            scrollTo(Math.max(0, Math.min(lastPage * getWidth(), startOffset - Math.round(dx))), 0);
        if (gesture == 2 && event.getActionMasked() == MotionEvent.ACTION_MOVE)
            drawerSwipe.move(Math.max(0, downY - event.getY()));
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            if (gesture == 2) drawerSwipe.release(Math.max(0, downY - event.getY()), false);
            if (gesture == 1) {
                int target = Math.round((float)startOffset / Math.max(1,getWidth()));
                if (Math.abs(dx) > Math.max(2*slop,getWidth()/9)) target += dx < 0 ? 1 : -1;
                showPage(target, true);
            }
            gesture = 0;
        } else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            if (gesture == 2) drawerSwipe.release(0, true);
            showPage(page, true); gesture = 0;
        }
        return true;
    }

    int rowsPerPage() { return Math.max(1, (viewportHeight - 2 * gutter) / rowHeight); }
    int maxTileHeight() { return Math.max(1, rowsPerPage() * rowHeight - gutter); }

    int columnWidth() { return Math.max(1, (getWidth() - 2 * gutter) / COLUMNS); }

    private boolean vacant(Rect proposed, List<Rect> occupied) {
        for (Rect other : occupied) if (Rect.intersects(proposed, other)) return false;
        return true;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        viewportHeight = MeasureSpec.getSize(heightSpec);
        int width = MeasureSpec.getSize(widthSpec);
        int unit = Math.max(1, (width - 2 * gutter) / COLUMNS);
        List<Rect> occupied = new ArrayList<>();
        int bottom = 0;
        // Reserve explicitly positioned widgets before packing unpositioned ones.
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                Cell c = (Cell) child.getLayoutParams();
                if ((c.column >= 0) != (pass == 0)) continue;
                int w = Math.min(COLUMNS, Math.max(1, (c.width + gutter + unit - 1) / unit));
                int height = Math.min(c.height, maxTileHeight());
                int h = Math.max(1, (height + gutter + rowHeight - 1) / rowHeight);
                int x = Math.max(0, Math.min(COLUMNS - w, c.column));
                int y = c.savedPage >= 0 ? c.savedPage * rowsPerPage() + Math.min(c.localRow, rowsPerPage()-1) : Math.max(0, c.row);
                y -= Math.max(0, y % rowsPerPage() + h - rowsPerPage());
                c.bounds.set(x, y, x + w, y + h);
                if (c.column < 0 || !vacant(c.bounds, occupied)) {
                    x = 0; y = 0;
                    c.bounds.offsetTo(x, y);
                    while (!vacant(c.bounds, occupied)) {
                        if (++x + w > COLUMNS) {
                            x = 0; y++;
                            if (y % rowsPerPage() + h > rowsPerPage()) y += rowsPerPage() - y % rowsPerPage();
                        }
                        c.bounds.offsetTo(x, y);
                    }
                }
                occupied.add(c.bounds);
                bottom = Math.max(bottom, c.bounds.bottom);
                child.measure(MeasureSpec.makeMeasureSpec(Math.min(c.width, w * unit - gutter), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            }
        }
        lastPage = Math.max(0, bottom - 1) / rowsPerPage();
        setMeasuredDimension(width, viewportHeight);
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (changed || page > lastPage + (extraPage ? 1 : 0)) showPage(page, false);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            Cell cell = (Cell) child.getLayoutParams();
            int x = pixelX(cell.bounds);
            int y = pixelY(cell.bounds);
            child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
        }
    }
}
