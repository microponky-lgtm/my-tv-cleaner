package com.microponky.firehome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Phone-controlled live configuration receiver for My TV Cleaner companion app.
 *
 * Accepts ADB/intent broadcasts for action com.microponky.firehome.ACTION_UPDATE_CONFIG
 * with optional String extras:
 *   - hidden:        comma-separated packages to replace hidden list ("__CLEAR__" clears all)
 *   - add_hidden:    comma-separated packages to append to hidden list
 *   - remove_hidden: comma-separated packages to remove from hidden list
 *   - pinned:        comma-separated packages (up to 6) for dock order ("__CLEAR__" clears all)
 *   - wallpaper:     "midnight_glass", "twilight_mist", "aurora_ribbon", "ember_dusk",
 *                    "ocean_depth", or "pure_oled" (legacy v0.9.0 IDs auto-normalized)
 *   - widgets:       "1"/"on"/"true" to enable Gathin telemetry strip; "0"/"off"/"false" to disable
 *
 * Persists changes to PrefsStore and emits com.microponky.firehome.CONFIG_CHANGED
 * so MainActivity reloads live in < 200ms.
 */
public final class ConfigReceiver extends BroadcastReceiver {

    public static final String ACTION_UPDATE_CONFIG = "com.microponky.firehome.ACTION_UPDATE_CONFIG";
    public static final String ACTION_CONFIG_CHANGED = "com.microponky.firehome.CONFIG_CHANGED";

    public static final String EXTRA_HIDDEN = "hidden";
    public static final String EXTRA_ADD_HIDDEN = "add_hidden";
    public static final String EXTRA_REMOVE_HIDDEN = "remove_hidden";
    public static final String EXTRA_PINNED = "pinned";
    public static final String EXTRA_WALLPAPER = "wallpaper";
    public static final String EXTRA_WIDGETS = "widgets";

    public static final String SENTINEL_CLEAR = "__CLEAR__";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        if (!ACTION_UPDATE_CONFIG.equals(intent.getAction())) {
            return;
        }

        boolean changed = false;

        if (intent.hasExtra(EXTRA_HIDDEN)) {
            String raw = intent.getStringExtra(EXTRA_HIDDEN);
            Set<String> hidden = new HashSet<>();
            if (raw != null && !SENTINEL_CLEAR.equals(raw.trim())) {
                parseIntoCollection(raw, hidden);
            }
            PrefsStore.saveHiddenPackages(context, hidden);
            if (!hidden.isEmpty()) {
                removeHiddenFromPinned(context, hidden);
            }
            changed = true;
        }

        if (intent.hasExtra(EXTRA_ADD_HIDDEN)) {
            String raw = intent.getStringExtra(EXTRA_ADD_HIDDEN);
            if (raw != null && !raw.trim().isEmpty()) {
                Set<String> hidden = PrefsStore.getHiddenPackages(context);
                Set<String> added = new HashSet<>();
                parseIntoCollection(raw, added);
                if (!added.isEmpty()) {
                    hidden.addAll(added);
                    PrefsStore.saveHiddenPackages(context, hidden);
                    removeHiddenFromPinned(context, added);
                    changed = true;
                }
            }
        }

        if (intent.hasExtra(EXTRA_REMOVE_HIDDEN)) {
            String raw = intent.getStringExtra(EXTRA_REMOVE_HIDDEN);
            if (raw != null && !raw.trim().isEmpty()) {
                Set<String> hidden = PrefsStore.getHiddenPackages(context);
                Set<String> toRemove = new HashSet<>();
                parseIntoCollection(raw, toRemove);
                if (!toRemove.isEmpty()) {
                    hidden.removeAll(toRemove);
                    PrefsStore.saveHiddenPackages(context, hidden);
                    changed = true;
                }
            }
        }

        if (intent.hasExtra(EXTRA_PINNED)) {
            String raw = intent.getStringExtra(EXTRA_PINNED);
            List<String> pinned = new ArrayList<>();
            if (raw != null && !SENTINEL_CLEAR.equals(raw.trim())) {
                String[] parts = raw.split(",");
                for (String part : parts) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty() && !pinned.contains(trimmed)) {
                        pinned.add(trimmed);
                        if (pinned.size() >= PrefsStore.MAX_DOCK_APPS) {
                            break;
                        }
                    }
                }
            }
            PrefsStore.savePinnedPackages(context, pinned);
            changed = true;
        }

        if (intent.hasExtra(EXTRA_WALLPAPER)) {
            String theme = intent.getStringExtra(EXTRA_WALLPAPER);
            if (theme != null && !theme.trim().isEmpty()) {
                PrefsStore.saveWallpaperTheme(context, theme);
                changed = true;
            }
        }

        if (intent.hasExtra(EXTRA_WIDGETS)) {
            String raw = intent.getStringExtra(EXTRA_WIDGETS);
            if (raw != null) {
                String val = raw.trim().toLowerCase(Locale.US);
                if ("1".equals(val) || "on".equals(val) || "true".equals(val)) {
                    PrefsStore.setWidgetsEnabled(context, true);
                    changed = true;
                } else if ("0".equals(val) || "off".equals(val) || "false".equals(val)) {
                    PrefsStore.setWidgetsEnabled(context, false);
                    changed = true;
                }
            }
        }

        if (changed) {
            try {
                Intent notify = new Intent(ACTION_CONFIG_CHANGED);
                notify.setPackage(context.getPackageName());
                context.sendBroadcast(notify);
            } catch (Exception ignored) {
                // Safe fallback
            }
        }
    }

    private static void parseIntoCollection(String csv, Set<String> out) {
        String[] parts = csv.split(",");
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
    }

    private static void removeHiddenFromPinned(Context context, Set<String> hiddenSet) {
        if (!PrefsStore.isPinnedInitialized(context)) {
            return;
        }
        List<String> pinned = PrefsStore.getPinnedPackages(context);
        boolean modified = false;
        for (int i = pinned.size() - 1; i >= 0; i--) {
            if (hiddenSet.contains(pinned.get(i))) {
                pinned.remove(i);
                modified = true;
            }
        }
        if (modified) {
            PrefsStore.savePinnedPackages(context, pinned);
        }
    }
}
