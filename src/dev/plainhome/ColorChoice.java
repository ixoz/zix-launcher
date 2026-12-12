package dev.plainhome;

import android.content.Context;

enum ColorChoice {
    DEFAULT("Theme default", 0, 0),
    GREEN("Green", 0xff24563d, 0xffb7e5c7),
    BLUE("Blue", 0xff204f86, 0xffadcfff),
    PURPLE("Purple", 0xff613887, 0xffdebdff),
    ORANGE("Orange", 0xff863c15, 0xffffbe96),
    PINK("Pink", 0xff8b3159, 0xfffac2d8);

    final String label;
    private final int light, dark;

    ColorChoice(String label, int light, int dark) {
        this.label = label;
        this.light = light;
        this.dark = dark;
    }

    int color(LauncherTheme theme, int fallback) {
        return this == DEFAULT ? fallback : theme == LauncherTheme.LIGHT ? light : dark;
    }

    static ColorChoice read(Context context, String key) {
        String value = context.getSharedPreferences("HomeActivity", Context.MODE_PRIVATE)
            .getString(key, DEFAULT.name());
        for (ColorChoice choice : values()) {
            if (choice.name().equals(value)) return choice;
        }
        return DEFAULT;
    }

    static int text(Context context) {
        LauncherTheme theme = LauncherTheme.read(context);
        return read(context, "drawerTextColor").color(theme, theme.text);
    }
}
