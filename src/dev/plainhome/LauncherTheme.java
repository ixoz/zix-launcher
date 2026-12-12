package dev.plainhome;

import android.content.Context;

enum LauncherTheme {
    LIGHT(R.style.PlainLight, R.drawable.widget_light, 0xff151817),
    DARK(R.style.PlainTheme, R.drawable.widget_panel, 0xfff1f1ea),
    AMOLED(R.style.PlainAmoled, R.drawable.widget_amoled, 0xffffffff);

    final int style;
    final int panel;
    final int text;

    LauncherTheme(int style, int panel, int text) {
        this.style = style;
        this.panel = panel;
        this.text = text;
    }

    static LauncherTheme read(Context context) {
        String value = context.getSharedPreferences("HomeActivity", Context.MODE_PRIVATE)
            .getString("theme", DARK.name());
        for (LauncherTheme theme : values()) {
            if (theme.name().equals(value)) return theme;
        }
        return DARK;
    }
}
