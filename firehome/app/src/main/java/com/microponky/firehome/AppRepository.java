package com.microponky.firehome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Discovers installed Fire TV / Android apps, manages auto-prioritized dock defaults,
 * and extracts lightweight ambient accent colors for the clean glass glow layer.
 */
public final class AppRepository {

    public static final String PKG_FIRE_TV_LAUNCHER = "com.amazon.tv.launcher";
    public static final String PKG_AMAZON_APPSTORE = "com.amazon.venezia";
    public static final String PKG_SETTINGS_VIRTUAL = "com.microponky.firehome.SETTINGS";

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

    private static final Map<String, Integer> CURATED_ACCENTS = new HashMap<>();

    static {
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
        Set<String> hidden = PrefsStore.getHiddenPackages(context);

        Map<String, AppEntry> discovered = new LinkedHashMap<>();

        // 1. Leanback TV apps first (preferred TV entry activities and banners)
        queryIntent(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, selfPkg, discovered);

        // 2. Standard launcher apps (catches sideloaded apps on Fire OS 5)
        queryIntent(pm, Intent.CATEGORY_LAUNCHER, selfPkg, discovered);

        // 3. Ensure Amazon Appstore is discoverable even when Fire OS hides its category
        ensurePackagePresent(pm, PKG_AMAZON_APPSTORE, context.getString(R.string.tile_appstore), discovered);

        // Initialize default pinned dock apps once based on installed priority apps
        List<String> pinned;
        if (!PrefsStore.isPinnedInitialized(context)) {
            pinned = buildInitialPinnedList(discovered, hidden);
            PrefsStore.savePinnedPackages(context, pinned);
        } else {
            pinned = PrefsStore.getPinnedPackages(context);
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

    private static List<String> buildInitialPinnedList(
            Map<String, AppEntry> discovered,
            Set<String> hidden) {
        List<String> result = new ArrayList<>();

        // Match priority groups first
        for (String[] group : DOCK_PRIORITY_GROUPS) {
            if (result.size() >= PrefsStore.MAX_DOCK_APPS) {
                break;
            }
            for (String candidate : group) {
                if (discovered.containsKey(candidate) && !hidden.contains(candidate)) {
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
        return result;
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
            String label = rawLabel != null ? rawLabel.toString().trim() : pkg;
            if (label.isEmpty()) {
                label = pkg;
            }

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

            int accent = resolveAccentColor(pkg, visual);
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
            String label = (cs != null && cs.length() > 0) ? cs.toString().trim() : fallbackLabel;
            Drawable banner = pm.getApplicationBanner(ai);
            boolean isBanner = banner != null;
            Drawable visual = isBanner ? banner : pm.getApplicationIcon(ai);
            int accent = resolveAccentColor(pkg, visual);
            String actName = launch.getComponent() != null ? launch.getComponent().getClassName() : null;
            out.put(pkg, new AppEntry(pkg, actName, label, visual, isBanner, accent, AppEntry.TYPE_APP));
        } catch (Exception ignored) {
            // Package not installed on this device
        }
    }

    private static int resolveAccentColor(String pkg, Drawable drawable) {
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
        if (drawable == null) {
            return 0xFF3B82F6;
        }
        return extractDominantColor(drawable);
    }

    /**
     * Ultra-lightweight 16x16 pixel sampler to pick a vibrant accent color with minimal RAM/CPU.
     */
    private static int extractDominantColor(Drawable drawable) {
        Bitmap bmp = null;
        boolean created = false;
        try {
            if (drawable instanceof BitmapDrawable) {
                Bitmap src = ((BitmapDrawable) drawable).getBitmap();
                if (src != null && !src.isRecycled()) {
                    bmp = Bitmap.createScaledBitmap(src, 16, 16, true);
                    created = (bmp != src);
                }
            }
            if (bmp == null) {
                bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
                created = true;
                Canvas canvas = new Canvas(bmp);
                drawable.setBounds(0, 0, 16, 16);
                drawable.draw(canvas);
            }

            float[] hsv = new float[3];
            long rSum = 0;
            long gSum = 0;
            long bSum = 0;
            long weightSum = 0;

            for (int y = 2; y < 14; y++) {
                for (int x = 2; x < 14; x++) {
                    int pixel = bmp.getPixel(x, y);
                    int alpha = Color.alpha(pixel);
                    if (alpha < 140) {
                        continue;
                    }
                    Color.colorToHSV(pixel, hsv);
                    // Skip near-black, near-white, or washed-out gray pixels
                    if (hsv[2] < 0.22f || (hsv[1] < 0.18f && hsv[2] > 0.85f)) {
                        continue;
                    }
                    int weight = (int) (1 + hsv[1] * 10);
                    rSum += (long) Color.red(pixel) * weight;
                    gSum += (long) Color.green(pixel) * weight;
                    bSum += (long) Color.blue(pixel) * weight;
                    weightSum += weight;
                }
            }

            if (weightSum == 0) {
                return 0xFF3B82F6;
            }
            int avg = Color.rgb(
                    (int) (rSum / weightSum),
                    (int) (gSum / weightSum),
                    (int) (bSum / weightSum));
            Color.colorToHSV(avg, hsv);
            // Boost saturation/value slightly so the obsidian ambient glow feels rich
            hsv[1] = Math.max(hsv[1], 0.55f);
            hsv[2] = Math.max(hsv[2], 0.72f);
            return Color.HSVToColor(hsv);
        } catch (Exception ignored) {
            return 0xFF3B82F6;
        } finally {
            if (created && bmp != null && !bmp.isRecycled()) {
                bmp.recycle();
            }
        }
    }
}
