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
 * 6 curated wallpaper themes, individual adjustable widgets, dock columns (4/5/6),
 * HomeWatcherService pause state, and single-fire-per-reboot boot tracking.
 */
public final class PrefsStore {

    public static final int MAX_DOCK_APPS = 6;
    public static final int MIN_DOCK_COLUMNS = 4;
    public static final int DEFAULT_DOCK_COLUMNS = 6;

    // 6 Curated Cinematic Wallpapers
    public static final String THEME_MIDNIGHT_GLASS = "midnight_glass";
    public static final String THEME_TWILIGHT_MIST = "twilight_mist";
    public static final String THEME_AURORA_RIBBON = "aurora_ribbon";
    public static final String THEME_EMBER_DUSK = "ember_dusk";
    public static final String THEME_OCEAN_DEPTH = "ocean_depth";
    public static final String THEME_PURE_OLED = "pure_oled";

    // Legacy v0.9.0 theme IDs (normalized automatically)
    private static final String LEGACY_TWILIGHT_LAKE = "twilight_lake";
    private static final String LEGACY_AURORA_NIGHT = "aurora_night";
    private static final String LEGACY_OBSIDIAN = "obsidian";

    private static final String PREFS_NAME = "fireglass_prefs";
    private static final String KEY_PINNED = "pinned_packages";
    private static final String KEY_PINNED_INIT = "pinned_initialized";
    private static final String KEY_HIDDEN = "hidden_packages";
    private static final String KEY_HIDDEN_INIT = "hidden_initialized";
    private static final String KEY_WALLPAPER_THEME = "wallpaper_theme";
    private static final String KEY_WIDGETS_ENABLED = "widgets_enabled";
    private static final String KEY_WIDGET_CLOCK = "widget_clock";
    private static final String KEY_CLOCK_24H = "clock_24h";
    private static final String KEY_WIDGET_WIFI = "widget_wifi";
    private static final String KEY_WIDGET_RAM = "widget_ram";
    private static final String KEY_WIDGET_STORAGE = "widget_storage";
    private static final String KEY_DOCK_COLUMNS = "dock_columns";
    private static final String KEY_WATCHER_PAUSED = "watcher_paused";
    private static final String KEY_LAST_BOOT_ELAPSED_CHECK = "last_boot_elapsed_check";
    private static final String KEY_LAST_BOOT_EPOCH_MS = "last_boot_epoch_ms";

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
        String stored = prefs(context).getString(KEY_WALLPAPER_THEME, THEME_MIDNIGHT_GLASS);
        return normalizeTheme(stored);
    }

    public static void saveWallpaperTheme(Context context, String theme) {
        prefs(context).edit()
                .putString(KEY_WALLPAPER_THEME, normalizeTheme(theme))
                .apply();
    }

    public static String normalizeTheme(String raw) {
        if (raw == null) {
            return THEME_MIDNIGHT_GLASS;
        }
        String t = raw.trim().toLowerCase(Locale.US);
        if (THEME_MIDNIGHT_GLASS.equals(t) || LEGACY_OBSIDIAN.equals(t)) {
            return THEME_MIDNIGHT_GLASS;
        }
        if (THEME_TWILIGHT_MIST.equals(t) || LEGACY_TWILIGHT_LAKE.equals(t)) {
            return THEME_TWILIGHT_MIST;
        }
        if (THEME_AURORA_RIBBON.equals(t) || LEGACY_AURORA_NIGHT.equals(t)) {
            return THEME_AURORA_RIBBON;
        }
        if (THEME_EMBER_DUSK.equals(t)) {
            return THEME_EMBER_DUSK;
        }
        if (THEME_OCEAN_DEPTH.equals(t)) {
            return THEME_OCEAN_DEPTH;
        }
        if (THEME_PURE_OLED.equals(t)) {
            return THEME_PURE_OLED;
        }
        return THEME_MIDNIGHT_GLASS;
    }

    public static boolean isWidgetsEnabled(Context context) {
        return prefs(context).getBoolean(KEY_WIDGETS_ENABLED, true);
    }

    public static void setWidgetsEnabled(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_WIDGETS_ENABLED, enabled)
                .putBoolean(KEY_WIDGET_WIFI, enabled)
                .putBoolean(KEY_WIDGET_RAM, enabled)
                .putBoolean(KEY_WIDGET_STORAGE, enabled)
                .apply();
    }

    public static boolean isWidgetClockEnabled(Context context) {
        return prefs(context).getBoolean(KEY_WIDGET_CLOCK, true);
    }

    public static void setWidgetClockEnabled(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_WIDGET_CLOCK, enabled)
                .apply();
    }

    public static boolean isClock24h(Context context) {
        return prefs(context).getBoolean(KEY_CLOCK_24H, false);
    }

    public static void setClock24h(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_CLOCK_24H, enabled)
                .apply();
    }

    public static boolean isWidgetWifiEnabled(Context context) {
        SharedPreferences sp = prefs(context);
        if (sp.contains(KEY_WIDGET_WIFI)) {
            return sp.getBoolean(KEY_WIDGET_WIFI, true);
        }
        return sp.getBoolean(KEY_WIDGETS_ENABLED, true);
    }

    public static void setWidgetWifiEnabled(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_WIDGET_WIFI, enabled)
                .apply();
    }

    public static boolean isWidgetRamEnabled(Context context) {
        SharedPreferences sp = prefs(context);
        if (sp.contains(KEY_WIDGET_RAM)) {
            return sp.getBoolean(KEY_WIDGET_RAM, true);
        }
        return sp.getBoolean(KEY_WIDGETS_ENABLED, true);
    }

    public static void setWidgetRamEnabled(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_WIDGET_RAM, enabled)
                .apply();
    }

    public static boolean isWidgetStorageEnabled(Context context) {
        SharedPreferences sp = prefs(context);
        if (sp.contains(KEY_WIDGET_STORAGE)) {
            return sp.getBoolean(KEY_WIDGET_STORAGE, true);
        }
        return sp.getBoolean(KEY_WIDGETS_ENABLED, true);
    }

    public static void setWidgetStorageEnabled(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_WIDGET_STORAGE, enabled)
                .apply();
    }

    public static int getDockColumns(Context context) {
        return normalizeDockColumns(prefs(context).getInt(KEY_DOCK_COLUMNS, DEFAULT_DOCK_COLUMNS));
    }

    public static void setDockColumns(Context context, int columns) {
        prefs(context).edit()
                .putInt(KEY_DOCK_COLUMNS, normalizeDockColumns(columns))
                .apply();
    }

    public static int normalizeDockColumns(int columns) {
        if (columns <= 4) {
            return 4;
        }
        if (columns == 5) {
            return 5;
        }
        return 6;
    }

    public static boolean isWatcherPaused(Context context) {
        return prefs(context).getBoolean(KEY_WATCHER_PAUSED, false);
    }

    public static void setWatcherPaused(Context context, boolean paused) {
        prefs(context).edit()
                .putBoolean(KEY_WATCHER_PAUSED, paused)
                .apply();
    }

    public static long getLastBootElapsedCheck(Context context) {
        return prefs(context).getLong(KEY_LAST_BOOT_ELAPSED_CHECK, -1L);
    }

    public static long getLastBootEpochMs(Context context) {
        return prefs(context).getLong(KEY_LAST_BOOT_EPOCH_MS, -1L);
    }

    public static void recordBootLaunch(Context context, long elapsedRealtimeMs, long bootEpochMs) {
        prefs(context).edit()
                .putLong(KEY_LAST_BOOT_ELAPSED_CHECK, elapsedRealtimeMs)
                .putLong(KEY_LAST_BOOT_EPOCH_MS, bootEpochMs)
                .apply();
    }
}
