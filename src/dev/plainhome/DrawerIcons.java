package dev.plainhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Renders drawer-sized icons off the UI thread, using the launcher palette. */
final class DrawerIcons {
    enum Mode {
        HIDDEN, THEMED, DEFAULT_COLORS;

        static Mode read(SharedPreferences preferences) {
            String choice = preferences.getString("drawerIconMode", "");
            for (Mode mode : values()) {
                if (mode.name().equals(choice)) return mode;
            }
            return preferences.getBoolean("drawerIcons", false) ? THEMED : HIDDEN;
        }
    }

    private final Context context;
    private final int size, gap, ink, surface;
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private static final ExecutorService preloader = Executors.newSingleThreadExecutor();
    private static final class Binding {
        volatile boolean active = true;
    }
    private volatile int warmGeneration;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    DrawerIcons(Context context, int size, int gap) {
        this.context = context.getApplicationContext();
        this.size = size;
        this.gap = gap;
        LauncherTheme theme = LauncherTheme.read(context);
        ink = ColorChoice.read(context, "themedIconColor").color(theme,
            defaultInk(theme));
        surface = theme == LauncherTheme.LIGHT ? 0xffd9eddf : 0xff344b40;
    }

    static int defaultInk(LauncherTheme theme) {
        return theme == LauncherTheme.LIGHT ? 0xff244b38 : 0xffd4f2df;
    }

    void close() { worker.shutdownNow(); }

    void warm(List<AppCatalog.Entry> personal, List<AppCatalog.Entry> work, Mode mode) {
        int generation = ++warmGeneration;
        if (mode == Mode.HIDDEN) return;
        preloader.execute(() -> {
            for (List<AppCatalog.Entry> entries : java.util.Arrays.asList(personal, work)) {
                for (AppCatalog.Entry entry : entries) {
                    if (worker.isShutdown() || generation != warmGeneration) return;
                    load(entry, mode, key(entry, mode));
                }
            }
        });
    }

    private String key(AppCatalog.Entry entry, Mode mode) {
        return mode.name() + "/" + size + "/" + (mode == Mode.THEMED ? ink + ":" + surface : "")
            + "/" + entry.user + "/" + entry.component.flattenToString();
    }

    private Bitmap load(AppCatalog.Entry entry, Mode mode, String key) {
        Bitmap icon = cache.get(key);
        if (icon == null) {
            try {
                icon = render(entry.icon(context), mode);
            } catch (RuntimeException unavailable) {
                return render(context.getPackageManager().getDefaultActivityIcon(), mode);
            }
            cache.put(key, icon);
        }
        return icon;
    }

    void bind(TextView row, AppCatalog.Entry entry, Mode mode) {
        if (row.getTag() instanceof Binding) ((Binding)row.getTag()).active = false;
        if (mode == Mode.HIDDEN) {
            row.setTag(null);
            row.setCompoundDrawablesRelative(null, null, null, null);
            row.setCompoundDrawablePadding(0);
            return;
        }
        String key = key(entry, mode);
        Bitmap cached = cache.get(key);
        show(row, cached);
        row.setTag(null);
        if (cached != null) return;
        Binding binding = new Binding();
        row.setTag(binding);
        worker.execute(() -> {
            if (!binding.active) return;
            Bitmap result = load(entry, mode, key);
            main.post(() -> {
                if (!worker.isShutdown() && row.getTag() == binding) show(row, result);
            });
        });
    }

    private void show(TextView row, Bitmap bitmap) {
        Drawable icon = bitmap == null ? new ColorDrawable(Color.TRANSPARENT)
            : new BitmapDrawable(context.getResources(), bitmap);
        icon.setBounds(0, 0, size, size);
        row.setCompoundDrawablePadding(gap);
        row.setCompoundDrawablesRelative(icon, null, null, null);
    }

    private Bitmap render(Drawable original, Mode mode) {
        Drawable art = original == null ? context.getPackageManager().getDefaultActivityIcon() : original.mutate();
        Bitmap output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        if (mode == Mode.DEFAULT_COLORS) {
            int width = Math.max(1, art.getIntrinsicWidth());
            int height = Math.max(1, art.getIntrinsicHeight());
            float scale = (float) size / Math.max(width, height);
            int scaledWidth = Math.max(1, Math.round(width * scale));
            int scaledHeight = Math.max(1, Math.round(height * scale));
            int left = (size - scaledWidth) / 2;
            int top = (size - scaledHeight) / 2;
            art.setBounds(left, top, left + scaledWidth, top + scaledHeight);
            art.draw(canvas);
            return output;
        }
        if (Build.VERSION.SDK_INT >= 33 && art instanceof AdaptiveIconDrawable) {
            Drawable mono = ((AdaptiveIconDrawable)art).getMonochrome();
            if (mono != null) {
                mono = mono.mutate();
                mono.setTint(ink);
                Drawable themed = new AdaptiveIconDrawable(new ColorDrawable(surface), mono);
                themed.setBounds(0, 0, size, size);
                themed.draw(canvas);
                return output;
            }
        }
        // Map luminance to two theme colors, preserving detail in legacy and full-color icons.
        float[] matrix = new float[20];
        for (int channel = 0; channel < 3; channel++) {
            int shift = 16 - 8 * channel;
            int low = (surface >> shift) & 255, high = (ink >> shift) & 255;
            float scale = (high - low) / 255f;
            matrix[5 * channel] = 0.213f * scale;
            matrix[5 * channel + 1] = 0.715f * scale;
            matrix[5 * channel + 2] = 0.072f * scale;
            matrix[5 * channel + 4] = low;
        }
        matrix[18] = 1;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(surface);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        paint.setColor(Color.WHITE);
        paint.setColorFilter(new ColorMatrixColorFilter(matrix));
        int layer = canvas.saveLayer(0, 0, size, size, paint);
        int inset = art instanceof AdaptiveIconDrawable ? 0 : Math.round(size * 0.10f);
        art.setBounds(inset, inset, size - inset, size - inset);
        art.draw(canvas);
        canvas.restoreToCount(layer);
        return output;
    }
}
