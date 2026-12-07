package com.microponky.firehome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Discovers installed Fire TV / Android apps, deduplicates canonical app groups
 * (e.g. Prime Video com.amazon.avod vs com.amazon.firebat), applies clean label overrides,
 * auto-hides noisy Amazon bloat tiles on first run (100% unhideable), and manages the
 * auto-prioritized 6-app dock.
 *
 * Zero bitmap allocations during load for instant startup on 1 GB Fire OS 5.
 */
public final class AppRepository {

    public static final String PKG_FIRE_TV_LAUNCHER = "com.amazon.tv.launcher";
    public static final String PKG_AMAZON_APPSTORE = "com.amazon.venezia";
    public static final String PKG_SETTINGS_VIRTUAL = "com.microponky.firehome.SETTINGS";

    /**
     * Canonical deduplication groups: within each group, only the single best installed
     * package (preferring first package with isBanner == true, else first installed in order)
     * survives so duplicates like Prime Video (avod + firebat) NEVER appear twice.
     */
    private static final String[][] CANONICAL_DEDUP_GROUPS = new String[][] {
            {"com.amazon.avod", "com.amazon.avod.thirdpartyclient", "com.amazon.firebat"},
            {"in.startv.hotstar", "in.startv.hotstaronly", "com.jio.media.stb.ondemand"},
            {"com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta", "com.liskovsoft.smarttubetv"},
            {"com.sonyliv", "com.jiotv.sonyliv"}
    };

    /**
     * Auto-prioritized dock groups: Prime Video, JioHotstar/Hotstar, SmartTube,
     * SonyLIV, Downloader, Silk Browser. First matching installed package per group wins.
     */
    private static final String[][] DOCK_PRIORITY_GROUPS = new String[][] {
            {"com.amazon.avod", "com.amazon.avod.thirdpartyclient", "com.amazon.firebat"},
            {"in.startv.hotstar", "in.startv.hotstaronly", "com.jio.media.stb.ondemand"},
            {"com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta", "com.liskovsoft.smarttubetv"},
            {"com.sonyliv", "com.jiotv.sonyliv"},
            {"com.esaba.downloader"},
            {"com.amazon.cloud9"}
    };

    /**
     * Clean label overrides for packages whose raw Fire OS activity labels are messy
     * (e.g., "FireTV Player" -> "Prime Video").
     */
    private static final Map<String, String> LABEL_OVERRIDES = new HashMap<>();

    /**
     * Noisy Amazon bloat packages hidden by default on first run only.
     * Fully unhideable anytime from phone or TV Menu.
     */
    private static final Set<String> DEFAULT_HIDDEN_PACKAGES = new HashSet<>(Arrays.asList(
            "com.amazon.tahoe",
            "com.amazon.live.shopping",
            "com.amazon.tv.livetv",
            "com.amazon.minitv",
            "com.amazon.bueller.music",
            "com.amazon.bueller.photos",
            "com.amazon.alexa.shopping",
            "com.amazon.ags.app",
            "com.amazon.ssm",
            "com.amazon.tv.support",
            "com.amazon.tv.csapp",
            "com.amazon.tv.screensaver",
            "com.amazon.firetv.news",
            "com.amazon.imdb.tv.android.app"
    ));

    /**
     * Exact noisy labels (lowercase) matched for first-run default auto-hide.
     */
    private static final Set<String> DEFAULT_HIDDEN_LABELS = new HashSet<>(Arrays.asList(
            "amazon kids",
            "amazon live shopping",
            "amazon minitv",
            "amazon music",
            "amazon photos",
            "alexa shopping",
            "amazon game center",
            "fire tv feedback",
            "system status monitor",
            "screensaver",
            "news"
    ));

    private static final Map<String, Integer> CURATED_ACCENTS = new HashMap<>();

    static {
        LABEL_OVERRIDES.put("com.amazon.avod", "Prime Video");
        LABEL_OVERRIDES.put("com.amazon.avod.thirdpartyclient", "Prime Video");
        LABEL_OVERRIDES.put("com.amazon.firebat", "Prime Video");

        CURATED_ACCENTS.put("com.amazon.avod", 0xFF00A8E1);
        CURATED_ACCENTS.put("com.amazon.avod.thirdpartyclient", 0xFF00A8E1);
        CURATED_ACCENTS.put("com.amazon.firebat", 0xFF00A8E1);
        CURATED_ACCENTS.put("in.startv.hotstar", 0xFF1F80E0);
        CURATED_ACCENTS.put("in.startv.hotstaronly", 0xFF1F80E0);
        CURATED_ACCENTS.put("com.jio.media.stb.ondemand", 0xFF1F80E0);
        CURATED_ACCENTS.put("com.teamsmart.videomanager.tv", 0xFFFF2D55);
        CURATED_ACCENTS.put("com.liskovsoft.smarttubetv.beta", 0xFFFF2D55);
        CURATED_ACCENTS.put("com.liskovsoft.smarttubetv", 0xFFFF2D55);
        CURATED_ACCENTS.put("com.sonyliv", 0xFF7C3AED);
        CURATED_ACCENTS.put("com.jiotv.sonyliv", 0xFF7C3AED);
        CURATED_ACCENTS.put("com.esaba.downloader", 0xFFFF6B00);
        CURATED_ACCENTS.put("com.amazon.cloud9", 0xFF38BDF8);
        CURATED_ACCENTS.put(PKG_AMAZON_APPSTORE, 0xFFFF9900);
        CURATED_ACCENTS.put(PKG_FIRE_TV_LAUNCHER, 0xFFF59E0B);
        CURATED_ACCENTS.put(PKG_SETTINGS_VIRTUAL, 0xFF64748B);
        CURATED_ACCENTS.put("com.netflix.ninja", 0xFFE50914);
        CURATED_ACCENTS.put("com.google.android.youtube.tv", 0xFFFF0000);
        CURATED_ACCENTS.put("com.spotify.tv.android", 0xFF1DB954);
    }

    public static final class LoadedApps {
        public final List<AppEntry> dockApps;
        public final List<AppEntry> gridApps;

        public LoadedApps(List<AppEntry> dockApps, List<AppEntry> gridApps) {
            this.dockApps = dockApps;
            this.gridApps = gridApps;
        }
    }

    private AppRepository() {
    }

    public static LoadedApps load(Context context) {
        PackageManager pm = context.getPackageManager();
        String selfPkg = context.getPackageName();

        Map<String, AppEntry> discovered = new LinkedHashMap<>();

        // 1. Leanback TV apps first (preferred TV entry activities and banners)
        queryIntent(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, selfPkg, discovered);

        // 2. Standard launcher apps (catches sideloaded apps on Fire OS 5)
        queryIntent(pm, Intent.CATEGORY_LAUNCHER, selfPkg, discovered);

        // 3. Ensure Amazon Appstore is discoverable even when Fire OS hides its category
        ensurePackagePresent(pm, PKG_AMAZON_APPSTORE, context.getString(R.string.tile_appstore), discovered);

        // 4. Deduplicate canonical app groups (eliminates duplicate Prime Video, Hotstar, etc.)
        Map<String, String> aliasToWinner = deduplicateCanonicalGroups(discovered);

        // 5. First-run auto-hide of noisy Amazon bloat (only when hidden prefs not yet initialized)
        Set<String> hidden;
        boolean ranFirstTimeHideInit = false;
        if (!PrefsStore.isHiddenInitialized(context)) {
            hidden = buildInitialHiddenSet(context, discovered);
            PrefsStore.saveHiddenPackages(context, hidden);
            ranFirstTimeHideInit = true;
        } else {
            hidden = PrefsStore.getHiddenPackages(context);
        }

        // 6. Initialize or clean saved pinned dock apps
        List<String> pinned;
        if (!PrefsStore.isPinnedInitialized(context)) {
            pinned = buildInitialPinnedList(discovered, hidden);
            PrefsStore.savePinnedPackages(context, pinned);
        } else {
            pinned = PrefsStore.getPinnedPackages(context);
            boolean modified = remapAndDedupPinned(pinned, aliasToWinner);

            // If upgrading from older version, prune newly default-hidden bloat from dock once
            if (ranFirstTimeHideInit) {
                for (int i = pinned.size() - 1; i >= 0; i--) {
                    if (hidden.contains(pinned.get(i))) {
                        pinned.remove(i);
                        modified = true;
                    }
                }
                if (modified) {
                    fillPinnedUpToMax(pinned, discovered, hidden);
                }
            }
            if (modified) {
                PrefsStore.savePinnedPackages(context, pinned);
            }
        }

        // Partition into dock apps (up to 6) and remaining grid apps
        List<AppEntry> dockApps = new ArrayList<>();
        Map<String, Boolean> inDock = new HashMap<>();

        for (String pkg : pinned) {
            if (dockApps.size() >= PrefsStore.MAX_DOCK_APPS) {
                break;
            }
            AppEntry entry = discovered.get(pkg);
            if (entry != null && !hidden.contains(pkg)) {
                dockApps.add(entry);
                inDock.put(pkg, Boolean.TRUE);
            }
        }

        List<AppEntry> gridApps = new ArrayList<>();
        for (AppEntry entry : discovered.values()) {
            if (hidden.contains(entry.packageName)) {
                continue;
            }
            if (Boolean.TRUE.equals(inDock.get(entry.packageName))) {
                continue;
            }
            gridApps.add(entry);
        }

        Collections.sort(gridApps, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });

        // Always include dedicated Settings & Fire TV Home escape-hatch tiles in the All Apps grid
        boolean hasSettingsPkg = discovered.containsKey("com.android.settings")
                || discovered.containsKey("com.amazon.tv.settings.v2");
        if (!hasSettingsPkg) {
            gridApps.add(new AppEntry(
                    PKG_SETTINGS_VIRTUAL,
                    null,
                    context.getString(R.string.tile_settings),
                    null,
                    false,
                    0xFF64748B,
                    AppEntry.TYPE_SETTINGS
            ));
        }

        gridApps.add(new AppEntry(
                PKG_FIRE_TV_LAUNCHER,
                null,
                context.getString(R.string.tile_fire_tv_home),
                null,
                false,
                0xFFF59E0B,
                AppEntry.TYPE_FIRE_TV_HOME
        ));

        return new LoadedApps(dockApps, gridApps);
    }

    /**
     * Picks the single best installed package per canonical group (preferring banner artwork,
     * else group priority order), removes all suppressed duplicates from discovered, and returns
     * a map of suppressed alias -> winning canonical package for remapping saved pins.
     */
    private static Map<String, String> deduplicateCanonicalGroups(Map<String, AppEntry> discovered) {
        Map<String, String> aliasToWinner = new HashMap<>();
        for (String[] group : CANONICAL_DEDUP_GROUPS) {
            String winner = null;
            // Pass 1: prefer first installed package in group that has a true TV banner
            for (String candidate : group) {
                AppEntry entry = discovered.get(candidate);
                if (entry != null && entry.isBanner) {
                    winner = candidate;
                    break;
                }
            }
            // Pass 2: fallback to first installed package in group order
            if (winner == null) {
                for (String candidate : group) {
                    if (discovered.containsKey(candidate)) {
                        winner = candidate;
                        break;
                    }
                }
            }
            if (winner == null) {
                continue;
            }
            for (String candidate : group) {
                if (!candidate.equals(winner)) {
                    discovered.remove(candidate);
                    aliasToWinner.put(candidate, winner);
                }
            }
        }
        return aliasToWinner;
    }

    /**
     * Remaps any suppressed alias in saved pinned_packages to its winning canonical package
     * and deduplicates while preserving slot order.
     */
    private static boolean remapAndDedupPinned(List<String> pinned, Map<String, String> aliasToWinner) {
        if (pinned == null || pinned.isEmpty() || aliasToWinner.isEmpty()) {
            return false;
        }
        List<String> cleaned = new ArrayList<>();
        boolean modified = false;
        for (String pkg : pinned) {
            String resolved = aliasToWinner.containsKey(pkg) ? aliasToWinner.get(pkg) : pkg;
            if (!resolved.equals(pkg)) {
                modified = true;
            }
            if (!cleaned.contains(resolved)) {
                cleaned.add(resolved);
            } else {
                modified = true;
            }
        }
        if (modified) {
            pinned.clear();
            pinned.addAll(cleaned);
        }
        return modified;
    }

    private static Set<String> buildInitialHiddenSet(Context context, Map<String, AppEntry> discovered) {
        Set<String> initial = new HashSet<>(PrefsStore.getHiddenPackages(context));
        initial.addAll(DEFAULT_HIDDEN_PACKAGES);
        for (AppEntry entry : discovered.values()) {
            if (entry.label != null) {
                String lowerLabel = entry.label.trim().toLowerCase(Locale.US);
                if (DEFAULT_HIDDEN_LABELS.contains(lowerLabel)) {
                    initial.add(entry.packageName);
                }
            }
        }
        return initial;
    }

    private static List<String> buildInitialPinnedList(
            Map<String, AppEntry> discovered,
            Set<String> hidden) {
        List<String> result = new ArrayList<>();
        fillPinnedUpToMax(result, discovered, hidden);
        return result;
    }

    private static void fillPinnedUpToMax(
            List<String> result,
            Map<String, AppEntry> discovered,
            Set<String> hidden) {
        // Match priority groups first
        for (String[] group : DOCK_PRIORITY_GROUPS) {
            if (result.size() >= PrefsStore.MAX_DOCK_APPS) {
                break;
            }
            for (String candidate : group) {
                if (discovered.containsKey(candidate)
                        && !hidden.contains(candidate)
                        && !result.contains(candidate)) {
                    result.add(candidate);
                    break;
                }
            }
        }

        // Fill remaining dock slots (up to 6) with discovered non-hidden apps
        if (result.size() < PrefsStore.MAX_DOCK_APPS) {
            List<AppEntry> fallback = new ArrayList<>(discovered.values());
            Collections.sort(fallback, new Comparator<AppEntry>() {
                @Override
                public int compare(AppEntry a, AppEntry b) {
                    return a.label.compareToIgnoreCase(b.label);
                }
            });
            for (AppEntry entry : fallback) {
                if (result.size() >= PrefsStore.MAX_DOCK_APPS) {
                    break;
                }
                if (!hidden.contains(entry.packageName) && !result.contains(entry.packageName)) {
                    result.add(entry.packageName);
                }
            }
        }
    }

    private static void queryIntent(
            PackageManager pm,
            String category,
            String selfPkg,
            Map<String, AppEntry> out) {
        Intent query = new Intent(Intent.ACTION_MAIN);
        query.addCategory(category);
        List<ResolveInfo> list;
        try {
            list = pm.queryIntentActivities(query, 0);
        } catch (Exception e) {
            return;
        }
        if (list == null) {
            return;
        }
        for (ResolveInfo ri : list) {
            if (ri.activityInfo == null) {
                continue;
            }
            String pkg = ri.activityInfo.packageName;
            if (pkg == null || pkg.equals(selfPkg) || pkg.equals(PKG_FIRE_TV_LAUNCHER)) {
                continue;
            }
            if (out.containsKey(pkg)) {
                continue;
            }
            CharSequence rawLabel = ri.loadLabel(pm);
            String label = resolveCleanLabel(pkg, rawLabel != null ? rawLabel.toString() : null);

            Drawable banner = null;
            try {
                banner = ri.activityInfo.loadBanner(pm);
                if (banner == null && ri.activityInfo.applicationInfo != null) {
                    banner = pm.getApplicationBanner(ri.activityInfo.applicationInfo);
                }
            } catch (Exception ignored) {
                banner = null;
            }

            boolean isBanner = banner != null;
            Drawable visual = banner;
            if (visual == null) {
                try {
                    visual = ri.loadIcon(pm);
                } catch (Exception ignored) {
                    visual = null;
                }
            }

            int accent = resolveAccentColor(pkg);
            out.put(pkg, new AppEntry(
                    pkg,
                    ri.activityInfo.name,
                    label,
                    visual,
                    isBanner,
                    accent,
                    AppEntry.TYPE_APP
            ));
        }
    }

    private static void ensurePackagePresent(
            PackageManager pm,
            String pkg,
            String fallbackLabel,
            Map<String, AppEntry> out) {
        if (out.containsKey(pkg)) {
            return;
        }
        try {
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch == null) {
                return;
            }
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence cs = pm.getApplicationLabel(ai);
            String raw = (cs != null && cs.length() > 0) ? cs.toString() : fallbackLabel;
            String label = resolveCleanLabel(pkg, raw);
            Drawable banner = pm.getApplicationBanner(ai);
            boolean isBanner = banner != null;
            Drawable visual = isBanner ? banner : pm.getApplicationIcon(ai);
            int accent = resolveAccentColor(pkg);
            String actName = launch.getComponent() != null ? launch.getComponent().getClassName() : null;
            out.put(pkg, new AppEntry(pkg, actName, label, visual, isBanner, accent, AppEntry.TYPE_APP));
        } catch (Exception ignored) {
            // Package not installed on this device
        }
    }

    private static String resolveCleanLabel(String pkg, String rawLabel) {
        String override = LABEL_OVERRIDES.get(pkg);
        if (override != null) {
            return override;
        }
        String label = rawLabel != null ? rawLabel.trim() : "";
        if (label.isEmpty()) {
            return pkg;
        }
        if ("FireTV Player".equalsIgnoreCase(label) || "Fire TV Player".equalsIgnoreCase(label)) {
            return "Prime Video";
        }
        return label;
    }

    private static int resolveAccentColor(String pkg) {
        Integer curated = CURATED_ACCENTS.get(pkg);
        if (curated != null) {
            return curated;
        }
        String lower = pkg.toLowerCase(Locale.US);
        if (lower.contains("hotstar")) {
            return 0xFF1F80E0;
        }
        if (lower.contains("smarttube") || lower.contains("youtube")) {
            return 0xFFFF2D55;
        }
        if (lower.contains("prime") || lower.contains("avod")) {
            return 0xFF00A8E1;
        }
        if (lower.contains("sonyliv")) {
            return 0xFF7C3AED;
        }
        return 0xFF38BDF8;
    }
}
