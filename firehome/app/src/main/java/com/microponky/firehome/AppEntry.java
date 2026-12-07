package com.microponky.firehome;

import android.graphics.drawable.Drawable;

/**
 * Lightweight immutable-style model for a launcher tile (dock or all-apps grid).
 */
public final class AppEntry {

    public static final int TYPE_APP = 0;
    public static final int TYPE_FIRE_TV_HOME = 1;
    public static final int TYPE_SETTINGS = 2;

    public final String packageName;
    public final String activityName;
    public final String label;
    public final Drawable icon;
    public final boolean isBanner;
    public final int accentColor;
    public final int type;

    public AppEntry(
            String packageName,
            String activityName,
            String label,
            Drawable icon,
            boolean isBanner,
            int accentColor,
            int type) {
        this.packageName = packageName;
        this.activityName = activityName;
        this.label = label;
        this.icon = icon;
        this.isBanner = isBanner;
        this.accentColor = accentColor;
        this.type = type;
    }

    public boolean isSpecialTile() {
        return type != TYPE_APP;
    }
}
