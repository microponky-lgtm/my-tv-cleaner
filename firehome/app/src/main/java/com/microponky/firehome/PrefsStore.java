package com.microponky.firehome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Minimal SharedPreferences persistence for pinned dock apps, hidden apps, and watcher pause state.
 */
public final class PrefsStore {

    public static final int MAX_DOCK_APPS = 6;

    private static final String PREFS_NAME = "fireglass_prefs";
    private static final String KEY_PINNED = "pinned_packages";
    private static final String KEY_PINNED_INIT = "pinned_initialized";
    private static final String KEY_HIDDEN = "hidden_packages";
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
        for (String pkg : packages) {
            if (pkg == null || pkg.trim().isEmpty()) {
                continue;
            }
            if (count >= MAX_DOCK_APPS) {
                break;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(pkg.trim());
            count++;
        }
        prefs(context).edit()
                .putString(KEY_PINNED, sb.toString())
                .putBoolean(KEY_PINNED_INIT, true)
                .apply();
    }

    public static Set<String> getHiddenPackages(Context context) {
        Set<String> stored = prefs(context).getStringSet(KEY_HIDDEN, null);
        if (stored == null) {
            return new HashSet<>();
        }
        return new HashSet<>(stored);
    }

    public static void saveHiddenPackages(Context context, Set<String> hidden) {
        prefs(context).edit()
                .putStringSet(KEY_HIDDEN, new HashSet<>(hidden))
                .apply();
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
