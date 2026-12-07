package com.microponky.firehome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Minimal SharedPreferences persistence for pinned dock apps, hidden apps,
 * wallpaper theme selection, and HomeWatcherService pause state.
 */
public final class PrefsStore {

    public static final int MAX_DOCK_APPS = 6;

    public static final String THEME_TWILIGHT_LAKE = "twilight_lake";
    public static final String THEME_AURORA_NIGHT = "aurora_night";
    public static final String THEME_OBSIDIAN = "obsidian";

    private static final String PREFS_NAME = "fireglass_prefs";
    private static final String KEY_PINNED = "pinned_packages";
    private static final String KEY_PINNED_INIT = "pinned_initialized";
    private static final String KEY_HIDDEN = "hidden_packages";
    private static final String KEY_HIDDEN_INIT = "hidden_initialized";
    private static final String KEY_WALLPAPER_THEME = "wallpaper_theme";
    private static final String KEY_WATCHER_PAUSED = "watcher_paused";

    private PrefsStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isPinnedInitialized(Context context) {
        return prefs(context).getBoolean(KEY_PINNED_INIT, false);
    }

    public static List<String> getPinnedPackages(Context context) {
        String raw = prefs(context).getString(KEY_PINNED, "");
        List<String> list = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return list;
        }
        String[] parts = raw.split(",");
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !list.contains(trimmed)) {
                list.add(trimmed);
            }
        }
        return list;
    }

    public static void savePinnedPackages(Context context, List<String> packages) {
        StringBuilder sb = new StringBuilder();
        int count = 0;
        if (packages != null) {
            for (String pkg : packages) {
                if (pkg == null) {
                    continue;
                }
                String trimmed = pkg.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (count >= MAX_DOCK_APPS) {
                    break;
                }
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(trimmed);
                count++;
            }
        }
        prefs(context).edit()
                .putString(KEY_PINNED, sb.toString())
                .putBoolean(KEY_PINNED_INIT, true)
                .apply();
    }

    public static boolean isHiddenInitialized(Context context) {
        return prefs(context).getBoolean(KEY_HIDDEN_INIT, false);
    }

    public static Set<String> getHiddenPackages(Context context) {
        Set<String> stored = prefs(context).getStringSet(KEY_HIDDEN, null);
        if (stored == null) {
            return new HashSet<>();
        }
        return new HashSet<>(stored);
    }

    public static void saveHiddenPackages(Context context, Set<String> hidden) {
        Set<String> copy = new HashSet<>();
        if (hidden != null) {
            for (String pkg : hidden) {
                if (pkg != null) {
                    String trimmed = pkg.trim();
                    if (!trimmed.isEmpty()) {
                        copy.add(trimmed);
                    }
                }
            }
        }
        prefs(context).edit()
                .putStringSet(KEY_HIDDEN, copy)
                .putBoolean(KEY_HIDDEN_INIT, true)
                .apply();
    }

    public static String getWallpaperTheme(Context context) {
        String stored = prefs(context).getString(KEY_WALLPAPER_THEME, THEME_TWILIGHT_LAKE);
        return normalizeTheme(stored);
    }

    public static void saveWallpaperTheme(Context context, String theme) {
        prefs(context).edit()
                .putString(KEY_WALLPAPER_THEME, normalizeTheme(theme))
                .apply();
    }

    public static String normalizeTheme(String raw) {
        if (raw == null) {
            return THEME_TWILIGHT_LAKE;
        }
        String t = raw.trim().toLowerCase(Locale.US);
        if (THEME_AURORA_NIGHT.equals(t)) {
            return THEME_AURORA_NIGHT;
        }
        if (THEME_OBSIDIAN.equals(t)) {
            return THEME_OBSIDIAN;
        }
        return THEME_TWILIGHT_LAKE;
    }

    public static boolean isWatcherPaused(Context context) {
        return prefs(context).getBoolean(KEY_WATCHER_PAUSED, false);
    }

    public static void setWatcherPaused(Context context, boolean paused) {
        prefs(context).edit()
                .putBoolean(KEY_WATCHER_PAUSED, paused)
                .apply();
    }
}
