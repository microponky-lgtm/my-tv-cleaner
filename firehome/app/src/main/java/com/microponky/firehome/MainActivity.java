package com.microponky.firehome;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * FireGlass Home v1.3.0 — Zero-lag 60fps pure-Java Gathin-grade liquid glass launcher
 * built for Amazon Fire TV Stick 2nd Gen (Fire OS 5.2.9.5 / API 22 / 1 GB RAM / Mali-450).
 */
public final class MainActivity extends Activity {

    private static final long CLOCK_REFRESH_MS = 15000L;
    private static final long FOCUS_ANIM_MS = 220L;
    private static final long TITLE_FADE_MS = 220L;
    private static final long OVERLAY_FADE_MS = 110L;
    private static final float TILE_FOCUS_SCALE = 1.06f;
    private static final float PILL_FOCUS_SCALE = 1.06f;
    private static final float MENU_ROW_FOCUS_SCALE = 1.02f;
    private static final long SETTINGS_WATCHER_PAUSE_MS = 1500L;

    // Ordered Fire OS Settings components — avoids generic Android settings action (CTSDummySettingsHandler)
    private static final ComponentName[] SETTINGS_COMPONENTS = new ComponentName[] {
            new ComponentName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.MainSettingsActivity"),
            new ComponentName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.SettingsActivity"),
            new ComponentName("com.amazon.tv.settings.v2", "com.amazon.tv.settings.v2.tv.device.DeviceActivity"),
            new ComponentName("com.amazon.tv.settings", "com.amazon.tv.settings.hud.HudActivity"),
            new ComponentName("com.amazon.tv.settings.v2", "com.amazon.tv.settings.v2.tv.applications.ApplicationsActivity"),
            new ComponentName("com.amazon.tv.settings", "com.amazon.tv.settings.tv.BuellerDeviceSettingsActivity"),
            new ComponentName("com.amazon.tv.settings", "com.amazon.tv.settings.tv.AllApplicationsSettingsActivity")
    };

    private static final ComponentName NETWORK_ACTIVITY_COMPONENT = new ComponentName(
            "com.amazon.tv.settings.v2",
            "com.amazon.tv.settings.v2.tv.network.NetworkActivity");

    private static final String[] WALLPAPER_THEME_IDS = new String[] {
            PrefsStore.THEME_MIDNIGHT_GLASS,
            PrefsStore.THEME_TWILIGHT_MIST,
            PrefsStore.THEME_AURORA_RIBBON,
            PrefsStore.THEME_EMBER_DUSK,
            PrefsStore.THEME_OCEAN_DEPTH,
            PrefsStore.THEME_PURE_OLED
    };

    private static final int[] WALLPAPER_THEME_LABEL_RES = new int[] {
            R.string.theme_midnight_glass,
            R.string.theme_twilight_mist,
            R.string.theme_aurora_ribbon,
            R.string.theme_ember_dusk,
            R.string.theme_ocean_depth,
            R.string.theme_pure_oled
    };

    // Context menu action IDs & Wallpaper/Widgets sub-panel focus indices
    private static final int ACT_MOVE_LEFT = 1;
    private static final int ACT_MOVE_RIGHT = 2;
    private static final int ACT_WALLPAPER_WIDGETS = 8;

    private static final int SUB_FOCUS_CLOCK = -6;
    private static final int SUB_FOCUS_24H = -5;
    private static final int SUB_FOCUS_WIFI = -4;
    private static final int SUB_FOCUS_RAM = -3;
    private static final int SUB_FOCUS_STORAGE = -2;
    private static final int SUB_FOCUS_DOCK_COLS = -1;

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mBgExecutor = Executors.newSingleThreadExecutor();
    private final DecelerateInterpolator mDecelerate = new DecelerateInterpolator();
    private final OvershootInterpolator mOvershoot = new OvershootInterpolator(0.9f);
    private final OvershootInterpolator mGlideInterpolator = new OvershootInterpolator(0.75f);

    private final SimpleDateFormat mTimeFormat12 = new SimpleDateFormat("h:mm a", Locale.getDefault());
    private final SimpleDateFormat mTimeFormat24 = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat mDateFormat = new SimpleDateFormat("EEEE d MMMM", Locale.getDefault());

    // Core layout views
    private ImageView mWallpaperView;
    private ScrollView mScrollView;
    private FrameLayout mScrollStage;
    private View mFocusMorphFrame;
    private Drawable mFocusMorphTileBg;
    private Drawable mFocusMorphPillBg;
    private boolean mFocusMorphIsPill = false;
    private int mFocusMorphW = 0;
    private int mFocusMorphH = 0;
    private final Rect mTempStageBounds = new Rect();
    private LinearLayout mHeroViewport;
    private TextView mGreetingView;
    private LinearLayout mClockLine;
    private TextView mClockView;
    private TextView mDateView;
    private View mWifiPill;
    private View mSettingsPill;
    private View mWifiDotView;
    private TextView mFocusedTitleView;
    private FrameLayout mDockContainer;
    private LinearLayout mDockRow;
    private GridLayout mAllAppsGrid;

    // Gathin-style live widget strip (individually toggleable chips)
    private LinearLayout mWidgetStrip;
    private LinearLayout mWidgetWifiChip;
    private View mWidgetWifiDot;
    private TextView mWidgetWifiText;
    private LinearLayout mWidgetRamChip;
    private View mWidgetRamDot;
    private TextView mWidgetRamText;
    private LinearLayout mWidgetStorageChip;
    private View mWidgetStorageDot;
    private TextView mWidgetStorageText;

    // Layer 3: Frosted-glass context menu / wallpaper & widgets overlay
    private FrameLayout mOverlayRoot;
    private LinearLayout mOverlayBody;
    private boolean mOverlayVisible = false;
    private boolean mOverlayInSubPanel = false;
    private AppEntry mOverlayEntry = null;
    private boolean mOverlayIsDock = false;
    private int mOverlayDockIndex = -1;
    private View mFocusBeforeOverlay = null;

    // Stateless outline providers + dedicated per-dot status drawables (ZERO shared drawables across views)
    private static final int COLOR_DOT_GREEN = 0xFF34D399;
    private static final int COLOR_DOT_AMBER = 0xFFFBBF24;
    private static final int COLOR_DOT_RED = 0xFFF87171;

    private ViewOutlineProvider mTileOutlineProvider;
    private ViewOutlineProvider mBadgeOutlineProvider;
    private GradientDrawable mWifiDotDrawable;
    private GradientDrawable mWidgetWifiDotDrawable;
    private GradientDrawable mWidgetRamDotDrawable;
    private GradientDrawable mWidgetStorageDotDrawable;

    // Current app lists & navigation state
    private List<AppEntry> mCurrentDockApps = new ArrayList<>();
    private List<AppEntry> mCurrentGridApps = new ArrayList<>();
    private int mActiveGridColumns = PrefsStore.DEFAULT_DOCK_COLUMNS;
    private int mDockTileHeightPx = 0;
    private int mLastFocusedDockIndex = 0;
    private String mLoadedWallpaperTheme = null;
    private boolean mReceiversRegistered = false;

    private final Runnable mClockTicker = new Runnable() {
        @Override
        public void run() {
            updateClock();
            refreshWidgetTelemetryAsync();
            mMainHandler.postDelayed(this, CLOCK_REFRESH_MS);
        }
    };

    private final BroadcastReceiver mSystemReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) {
                return;
            }
            String action = intent.getAction();
            if (ConnectivityManager.CONNECTIVITY_ACTION.equals(action)) {
                updateWifiIndicator();
                refreshWidgetTelemetryAsync();
            } else if (Intent.ACTION_TIME_TICK.equals(action)
                    || Intent.ACTION_TIME_CHANGED.equals(action)
                    || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
                updateClock();
            }
        }
    };

    private final BroadcastReceiver mPackageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reloadAppsAsync();
        }
    };

    private final BroadcastReceiver mConfigReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String desiredTheme = PrefsStore.getWallpaperTheme(MainActivity.this);
            if (!desiredTheme.equals(mLoadedWallpaperTheme)) {
                loadWallpaperAsync(desiredTheme);
            }
            updateClock();
            syncWidgetStripVisibility();
            reloadAppsAsync();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        initOutlineProviders();
        buildUi();
        updateClock();
        updateWifiIndicator();
        syncWidgetStripVisibility();
        loadWallpaperAsync(PrefsStore.getWallpaperTheme(this));
        reloadAppsAsync();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        overridePendingTransition(0, 0);
        HomeWatcherService.dismissCurtain();
        if (mOverlayVisible) {
            closeOverlay();
        }
        returnToDockSmooth();
    }

    @Override
    protected void onResume() {
        super.onResume();
        overridePendingTransition(0, 0);
        HomeWatcherService.dismissCurtain();
        // Explicitly opening FireGlass Home resumes the 3-layer instant watcher
        HomeWatcherService.resumeAndStart(this);
        registerLiveReceivers();
        updateClock();
        updateWifiIndicator();
        syncWidgetStripVisibility();
        String currentTheme = PrefsStore.getWallpaperTheme(this);
        if (!currentTheme.equals(mLoadedWallpaperTheme)) {
            loadWallpaperAsync(currentTheme);
        }
        mMainHandler.removeCallbacks(mClockTicker);
        mMainHandler.postDelayed(mClockTicker, CLOCK_REFRESH_MS);
    }

    @Override
    protected void onPause() {
        mMainHandler.removeCallbacks(mClockTicker);
        unregisterLiveReceivers();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        mMainHandler.removeCallbacksAndMessages(null);
        mBgExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (mOverlayVisible) {
            if (mOverlayInSubPanel) {
                mOverlayInSubPanel = false;
                renderContextMenuSheet(ACT_WALLPAPER_WIDGETS);
            } else {
                closeOverlay();
            }
            return;
        }
        // Never exit the launcher; smoothly return to the dock
        returnToDockSmooth();
    }

    private void returnToDockSmooth() {
        if (mScrollView != null) {
            mScrollView.smoothScrollTo(0, 0);
        }
        focusDockSlot(mLastFocusedDockIndex);
    }

    private void focusDockSlot(int index) {
        if (mDockRow == null || mDockRow.getChildCount() == 0) {
            return;
        }
        int safeIdx = clamp(index, 0, mDockRow.getChildCount() - 1);
        mLastFocusedDockIndex = safeIdx;
        View target = mDockRow.getChildAt(safeIdx);
        if (target != null) {
            target.requestFocus();
        }
    }

    private void initOutlineProviders() {
        final float tileRadiusPx = dp(16);
        mTileOutlineProvider = new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), tileRadiusPx);
            }
        };

        final float badgeRadiusPx = dp(10);
        mBadgeOutlineProvider = new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), badgeRadiusPx);
            }
        };
    }

    /**
     * Single luminous 3-layer Liquid-Glass Morphing Focus Frame drawable (transparent center so
     * app artwork remains 100% crisp while the glowing sapphire + ice + white rim glides across
     * Dock tiles, All Apps tiles, and Header Pills at locked 60fps on Mali-450).
     */
    private LayerDrawable newFocusMorphDrawable(boolean isPill) {
        GradientDrawable outerHalo = new GradientDrawable();
        outerHalo.setShape(GradientDrawable.RECTANGLE);
        outerHalo.setCornerRadius(isPill ? dp(22) : dp(20));
        outerHalo.setColor(0x00000000);
        outerHalo.setStroke(dp(3), 0x5638BDF8);

        GradientDrawable midBloom = new GradientDrawable();
        midBloom.setShape(GradientDrawable.RECTANGLE);
        midBloom.setCornerRadius(isPill ? dp(20) : dp(18));
        midBloom.setColor(0x00000000);
        midBloom.setStroke(dp(2), 0x7CE0F2FE);

        GradientDrawable crispRim = new GradientDrawable();
        crispRim.setShape(GradientDrawable.RECTANGLE);
        crispRim.setCornerRadius(isPill ? dp(19) : dp(17));
        crispRim.setColor(0x00000000);
        crispRim.setStroke(dpFloat(2.5f), 0xF8FFFFFF);

        LayerDrawable halo = new LayerDrawable(new Drawable[] {outerHalo, midBloom, crispRim});
        int insetMid = dpFloat(1.5f);
        int insetInner = dp(3);
        halo.setLayerInset(1, insetMid, insetMid, insetMid, insetMid);
        halo.setLayerInset(2, insetInner, insetInner, insetInner, insetInner);
        return halo;
    }

    private GradientDrawable newTileIdleRimDrawable() {
        return createGlassDrawable(0x00000000, 0x2EFFFFFF, dp(1), dp(16));
    }

    private GradientDrawable newFocusGlassSheenDrawable() {
        return new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x44FFFFFF, 0x12FFFFFF, 0x00FFFFFF});
    }

    private GradientDrawable newTileSpecularSheen() {
        return new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x24FFFFFF, 0x00FFFFFF});
    }

    private GradientDrawable newFireTvHomeSheen() {
        return new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x26FFE4B5, 0x00FFFFFF});
    }

    private GradientDrawable newAppstoreBgDrawable() {
        return createGradientCardDrawable(0xF04A2B0A, 0xF21E162B, 0xF50D1222);
    }

    private GradientDrawable newSettingsBgDrawable() {
        return createGradientCardDrawable(0xF026354D, 0xF2141E30, 0xF50B1120);
    }

    private GradientDrawable newFireTvHomeBgDrawable() {
        return createGradientCardDrawable(0xF0472A0E, 0xF2201729, 0xF50E1220);
    }

    private GradientDrawable newAppstoreIconBadge() {
        return createGlassDrawable(0x18FFFFFF, 0x28FFFFFF, dp(1), dp(10));
    }

    private LayerDrawable newPillBgUnfocused() {
        return createLiquidGlassLayer(0x66163C6B, 0x58BAE6FD, dpFloat(1.2f), dp(18), 0x32FFFFFF, dp(16));
    }

    private LayerDrawable newPillBgFocused() {
        return createLiquidGlassLayer(0xC82E8AE6, 0xF8FFFFFF, dp(2), dp(18), 0x48FFFFFF, dp(16));
    }

    private LayerDrawable newWidgetChipBg() {
        return createLiquidGlassLayer(0x520B142A, 0x40FFFFFF, dpFloat(1.1f), dp(13), 0x2AFFFFFF, dp(12));
    }

    private LayerDrawable newGlassSheetBg() {
        return createLiquidGlassLayer(0xEB0B142A, 0x45FFFFFF, dpFloat(1.2f), dp(24), 0x2AFFFFFF, dp(160));
    }

    private GradientDrawable newMenuRowBgUnfocused() {
        return createGlassDrawable(0x14FFFFFF, 0x22FFFFFF, dp(1), dp(13));
    }

    private LayerDrawable newMenuRowBgFocused() {
        return createLiquidGlassLayer(0x4038BDF8, 0xF5FFFFFF, dp(2), dp(13), 0x2EFFFFFF, dp(18));
    }

    private GradientDrawable newTogglePillBg(boolean isOn) {
        return createGlassDrawable(isOn ? COLOR_DOT_GREEN : 0xFF64748B, 0x00000000, 0, dp(10));
    }

    private GradientDrawable newDockColsPillBg() {
        return createGlassDrawable(0xFF38BDF8, 0x00000000, 0, dp(10));
    }

    private GradientDrawable newAccentCardDrawable(int accentColor) {
        int topLeft = blendColors(0xFF121B32, accentColor, 0.32f);
        int mid = blendColors(0xFF0E1528, accentColor, 0.14f);
        int bottomRight = 0xF50A1022;
        return createGradientCardDrawable(
                (0xF0 << 24) | (topLeft & 0x00FFFFFF),
                (0xF2 << 24) | (mid & 0x00FFFFFF),
                bottomRight);
    }

    private GradientDrawable createGradientCardDrawable(int startColor, int centerColor, int endColor) {
        return new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {startColor, centerColor, endColor});
    }

    private GradientDrawable createCircleDrawable(int color) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(color);
        return gd;
    }

    private int blendColors(int baseColor, int overlayColor, float ratio) {
        float inv = 1f - ratio;
        int r = Math.round(((baseColor >> 16) & 0xFF) * inv + ((overlayColor >> 16) & 0xFF) * ratio);
        int g = Math.round(((baseColor >> 8) & 0xFF) * inv + ((overlayColor >> 8) & 0xFF) * ratio);
        int b = Math.round((baseColor & 0xFF) * inv + (overlayColor & 0xFF) * ratio);
        return Color.rgb(clamp(r, 0, 255), clamp(g, 0, 255), clamp(b, 0, 255));
    }

    private void registerLiveReceivers() {
        if (mReceiversRegistered) {
            return;
        }
        try {
            IntentFilter sysFilter = new IntentFilter();
            sysFilter.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
            sysFilter.addAction(Intent.ACTION_TIME_TICK);
            sysFilter.addAction(Intent.ACTION_TIME_CHANGED);
            sysFilter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            registerReceiverCompat(mSystemReceiver, sysFilter, true);

            IntentFilter pkgFilter = new IntentFilter();
            pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
            pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
            pkgFilter.addAction(Intent.ACTION_PACKAGE_REPLACED);
            pkgFilter.addDataScheme("package");
            registerReceiverCompat(mPackageReceiver, pkgFilter, true);

            IntentFilter cfgFilter = new IntentFilter(ConfigReceiver.ACTION_CONFIG_CHANGED);
            registerReceiverCompat(mConfigReceiver, cfgFilter, false);

            mReceiversRegistered = true;
        } catch (Exception ignored) {
            // Safe fallback if registration fails
        }
    }

    private void registerReceiverCompat(BroadcastReceiver receiver, IntentFilter filter, boolean exported) {
        if (Build.VERSION.SDK_INT >= 33) {
            int flags = exported ? Context.RECEIVER_EXPORTED : Context.RECEIVER_NOT_EXPORTED;
            registerReceiver(receiver, filter, flags);
        } else {
            registerReceiver(receiver, filter);
        }
    }

    private void unregisterLiveReceivers() {
        if (!mReceiversRegistered) {
            return;
        }
        try {
            unregisterReceiver(mSystemReceiver);
            unregisterReceiver(mPackageReceiver);
            unregisterReceiver(mConfigReceiver);
        } catch (Exception ignored) {
        }
        mReceiversRegistered = false;
    }

    private void loadWallpaperAsync(final String theme) {
        mBgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = WallpaperRenderer.getWallpaper(theme);
                mMainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing() && mWallpaperView != null && bmp != null && !bmp.isRecycled()) {
                            mWallpaperView.setImageBitmap(bmp);
                            mLoadedWallpaperTheme = PrefsStore.normalizeTheme(theme);
                        }
                    }
                });
            }
        });
    }

    private void buildUi() {
        DisplayMetrics dm = getResources().getDisplayMetrics();

        FrameLayout root = new FrameLayout(this);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.setBackgroundResource(R.drawable.bg_obsidian);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // Layer 1: Single cached 960x540 cinematic wallpaper, hardware-scaled
        mWallpaperView = new ImageView(this);
        mWallpaperView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        mWallpaperView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(mWallpaperView);

        // Layer 2: Smooth scrollable 2-page column (Page 1 = Full-Viewport Hero + Bottom Dock; Page 2 = Grid)
        mScrollView = new ScrollView(this);
        mScrollView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        mScrollView.setVerticalScrollBarEnabled(false);
        mScrollView.setFillViewport(true);
        mScrollView.setSmoothScrollingEnabled(true);
        mScrollView.setClipChildren(false);
        mScrollView.setClipToPadding(false);

        LinearLayout rootColumn = new LinearLayout(this);
        rootColumn.setOrientation(LinearLayout.VERTICAL);
        rootColumn.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        rootColumn.setClipChildren(false);
        rootColumn.setClipToPadding(false);

        // [Page 1] Full-Viewport Hero Page with Bottom-Anchored 6-Slot Dock
        mHeroViewport = new LinearLayout(this);
        mHeroViewport.setOrientation(LinearLayout.VERTICAL);
        mHeroViewport.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dm.heightPixels));
        mHeroViewport.setPadding(dp(44), dp(24), dp(44), dp(24));
        mHeroViewport.setClipChildren(false);
        mHeroViewport.setClipToPadding(false);

        mHeroViewport.addView(buildHeaderRow());
        mHeroViewport.addView(buildWidgetStrip());

        // Open atmospheric spacer (weight=1f) anchors the 6-slot dock cleanly to the bottom edge
        View heroAtmosphereSpacer = new View(this);
        heroAtmosphereSpacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f));
        mHeroViewport.addView(heroAtmosphereSpacer);

        // Focused app title + subtle menu hint right above the dock
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams titleRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        titleRowLp.bottomMargin = dp(10);
        titleRow.setLayoutParams(titleRowLp);

        mFocusedTitleView = new TextView(this);
        mFocusedTitleView.setText(getString(R.string.app_name));
        mFocusedTitleView.setTextColor(Color.WHITE);
        mFocusedTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f);
        mFocusedTitleView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        mFocusedTitleView.setSingleLine(true);
        mFocusedTitleView.setEllipsize(TextUtils.TruncateAt.END);
        mFocusedTitleView.setShadowLayer(8f, 0f, 2f, 0x80000000);
        mFocusedTitleView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(mFocusedTitleView);

        TextView hintView = new TextView(this);
        hintView.setText(getString(R.string.dock_hint));
        hintView.setTextColor(0x7AFFFFFF);
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        hintView.setPadding(dp(12), 0, dp(4), dp(5));
        hintView.setShadowLayer(4f, 0f, 1f, 0x66000000);
        titleRow.addView(hintView);

        mHeroViewport.addView(titleRow);

        // Bottom-anchored Dynamic-Width Frosted-Glass Dock Container (hugs 1..6 tiles centered)
        mDockContainer = new FrameLayout(this);
        LinearLayout.LayoutParams dockContainerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dockContainerLp.gravity = Gravity.CENTER_HORIZONTAL;
        mDockContainer.setLayoutParams(dockContainerLp);
        mDockContainer.setBackgroundResource(R.drawable.bg_dock);
        mDockContainer.setPadding(dp(10), dp(10), dp(10), dp(10));
        mDockContainer.setClipChildren(false);
        mDockContainer.setClipToPadding(false);

        mDockRow = new LinearLayout(this);
        mDockRow.setOrientation(LinearLayout.HORIZONTAL);
        mDockRow.setGravity(Gravity.CENTER_VERTICAL);
        mDockRow.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        mDockRow.setClipChildren(false);
        mDockRow.setClipToPadding(false);
        mDockContainer.addView(mDockRow);
        mHeroViewport.addView(mDockContainer);

        rootColumn.addView(mHeroViewport);

        // [Page 2] All Apps Grid Section — ZERO "ALL APPS" text header!
        FrameLayout gridSection = new FrameLayout(this);
        gridSection.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        gridSection.setPadding(dp(44), dp(16), dp(44), dp(48));
        gridSection.setClipChildren(false);
        gridSection.setClipToPadding(false);

        mActiveGridColumns = PrefsStore.getDockColumns(this);
        mAllAppsGrid = new GridLayout(this);
        mAllAppsGrid.setColumnCount(mActiveGridColumns);
        mAllAppsGrid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        mAllAppsGrid.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        mAllAppsGrid.setClipChildren(false);
        mAllAppsGrid.setClipToPadding(false);
        gridSection.addView(mAllAppsGrid);

        rootColumn.addView(gridSection);

        // Stage wrapper holding rootColumn + single GPU-composited sliding liquid-glass focus frame
        mScrollStage = new FrameLayout(this);
        mScrollStage.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        mScrollStage.setClipChildren(false);
        mScrollStage.setClipToPadding(false);
        mScrollStage.addView(rootColumn);

        mFocusMorphTileBg = newFocusMorphDrawable(false);
        mFocusMorphPillBg = newFocusMorphDrawable(true);
        mFocusMorphIsPill = false;
        mFocusMorphW = dp(100);
        mFocusMorphH = dp(100);

        mFocusMorphFrame = new View(this);
        mFocusMorphFrame.setFocusable(false);
        mFocusMorphFrame.setClickable(false);
        mFocusMorphFrame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mFocusMorphFrame.setBackground(mFocusMorphTileBg);
        mFocusMorphFrame.setAlpha(0f);
        mFocusMorphFrame.setTranslationZ(dp(10));
        mFocusMorphFrame.setLayoutParams(new FrameLayout.LayoutParams(
                mFocusMorphW,
                mFocusMorphH,
                Gravity.TOP | Gravity.LEFT));
        mScrollStage.addView(mFocusMorphFrame);

        mScrollView.addView(mScrollStage);
        root.addView(mScrollView);

        // Layer 3: Translucent Frosted-Glass Context Menu & Wallpaper/Widgets Overlay
        root.addView(buildOverlayLayer(dm));

        setContentView(root);
    }

    private LinearLayout buildHeaderRow() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.TOP);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        header.setClipChildren(false);
        header.setClipToPadding(false);

        // Left block: Greeting + single-line "8:49 PM | MONDAY 7 DECEMBER"
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mGreetingView = new TextView(this);
        mGreetingView.setTextColor(0xCCFFFFFF);
        mGreetingView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        mGreetingView.setLetterSpacing(0.18f);
        mGreetingView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mGreetingView.setShadowLayer(4f, 0f, 1f, 0x66000000);
        leftCol.addView(mGreetingView);

        mClockLine = new LinearLayout(this);
        mClockLine.setOrientation(LinearLayout.HORIZONTAL);
        mClockLine.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams clockLineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clockLineLp.topMargin = dp(2);
        mClockLine.setLayoutParams(clockLineLp);

        mClockView = new TextView(this);
        mClockView.setTextColor(Color.WHITE);
        mClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f);
        mClockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mClockView.setSingleLine(true);
        mClockView.setShadowLayer(6f, 0f, 2f, 0x70000000);
        mClockLine.addView(mClockView);

        TextView divider = new TextView(this);
        divider.setText("|");
        divider.setTextColor(0x7AFFFFFF);
        divider.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        divider.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        divLp.leftMargin = dp(10);
        divLp.rightMargin = dp(10);
        divider.setLayoutParams(divLp);
        mClockLine.addView(divider);

        mDateView = new TextView(this);
        mDateView.setTextColor(0xE6FFFFFF);
        mDateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        mDateView.setLetterSpacing(0.08f);
        mDateView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mDateView.setSingleLine(true);
        mDateView.setShadowLayer(4f, 0f, 1f, 0x66000000);
        mClockLine.addView(mDateView);

        leftCol.addView(mClockLine);
        header.addView(leftCol);

        // Right block: Frosted glass Wi-Fi & Settings pills
        LinearLayout rightRow = new LinearLayout(this);
        rightRow.setOrientation(LinearLayout.HORIZONTAL);
        rightRow.setGravity(Gravity.CENTER_VERTICAL);
        rightRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        rightRow.setClipChildren(false);
        rightRow.setClipToPadding(false);

        mWifiPill = buildStatusPill(true);
        LinearLayout.LayoutParams wifiLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(34));
        wifiLp.rightMargin = dp(10);
        mWifiPill.setLayoutParams(wifiLp);
        rightRow.addView(mWifiPill);

        mSettingsPill = buildStatusPill(false);
        mSettingsPill.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(34)));
        rightRow.addView(mSettingsPill);

        header.addView(rightRow);
        return header;
    }

    private View buildStatusPill(final boolean isWifi) {
        final LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(14), 0, dp(16), 0);
        pill.setFocusable(true);
        pill.setClickable(true);

        final Drawable pillBgUnfocused = newPillBgUnfocused();
        final Drawable pillBgFocused = newPillBgFocused();
        pill.setBackground(pillBgUnfocused);

        if (isWifi) {
            WifiIconView wifiIcon = new WifiIconView(this);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(16), dp(14));
            iconLp.rightMargin = dp(6);
            wifiIcon.setLayoutParams(iconLp);
            pill.addView(wifiIcon);

            mWifiDotView = new View(this);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(6), dp(6));
            dotLp.rightMargin = dp(6);
            mWifiDotView.setLayoutParams(dotLp);
            mWifiDotDrawable = createCircleDrawable(COLOR_DOT_RED);
            mWifiDotView.setBackground(mWifiDotDrawable);
            pill.addView(mWifiDotView);
        } else {
            GearIconView gearIcon = new GearIconView(this, Color.WHITE);
            LinearLayout.LayoutParams gearLp = new LinearLayout.LayoutParams(dp(15), dp(15));
            gearLp.rightMargin = dp(7);
            gearIcon.setLayoutParams(gearLp);
            pill.addView(gearIcon);
        }

        TextView label = new TextView(this);
        label.setText(isWifi ? R.string.pill_wifi : R.string.pill_settings);
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pill.addView(label);

        pill.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                animateScale(v, hasFocus ? PILL_FOCUS_SCALE : 1.0f);
                v.setBackground(hasFocus ? pillBgFocused : pillBgUnfocused);
                v.setTranslationZ(hasFocus ? dp(4) : 0f);
                if (hasFocus) {
                    glideFocusFrameTo(v, true);
                }
            }
        });

        pill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSystemSettings(isWifi);
            }
        });

        // Deterministic single-click DPAD_DOWN from Header Pill -> last focused dock slot
        pill.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (mDockRow != null && mDockRow.getChildCount() > 0) {
                        if (mScrollView != null) {
                            mScrollView.smoothScrollTo(0, 0);
                        }
                        focusDockSlot(mLastFocusedDockIndex);
                        return true;
                    }
                }
                return false;
            }
        });

        return pill;
    }

    /**
     * Lightweight Gathin-style individually toggleable telemetry widget strip
     * (non-focusable, 0 D-pad friction, singleLine + ellipsize=END + maxWidth=220dp).
     */
    private LinearLayout buildWidgetStrip() {
        mWidgetStrip = new LinearLayout(this);
        mWidgetStrip.setOrientation(LinearLayout.HORIZONTAL);
        mWidgetStrip.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        stripLp.topMargin = dp(10);
        mWidgetStrip.setLayoutParams(stripLp);
        mWidgetStrip.setFocusable(false);

        // Chip 1: Wi-Fi status
        mWidgetWifiDotDrawable = createCircleDrawable(COLOR_DOT_GREEN);
        mWidgetWifiChip = createTelemetryChip(true, mWidgetWifiDotDrawable);
        mWidgetWifiDot = mWidgetWifiChip.getChildAt(0);
        mWidgetWifiText = (TextView) mWidgetWifiChip.getChildAt(1);
        mWidgetWifiText.setText(R.string.widget_wifi_online);
        mWidgetStrip.addView(mWidgetWifiChip);

        // Chip 2: Free RAM
        mWidgetRamDotDrawable = createCircleDrawable(COLOR_DOT_GREEN);
        mWidgetRamChip = createTelemetryChip(true, mWidgetRamDotDrawable);
        mWidgetRamDot = mWidgetRamChip.getChildAt(0);
        mWidgetRamText = (TextView) mWidgetRamChip.getChildAt(1);
        mWidgetRamText.setText(getString(R.string.widget_ram_free, 0));
        mWidgetStrip.addView(mWidgetRamChip);

        // Chip 3: Free Storage
        mWidgetStorageDotDrawable = createCircleDrawable(COLOR_DOT_GREEN);
        mWidgetStorageChip = createTelemetryChip(false, mWidgetStorageDotDrawable);
        mWidgetStorageDot = mWidgetStorageChip.getChildAt(0);
        mWidgetStorageText = (TextView) mWidgetStorageChip.getChildAt(1);
        mWidgetStorageText.setText(getString(R.string.widget_storage_mb, 0));
        mWidgetStrip.addView(mWidgetStorageChip);

        return mWidgetStrip;
    }

    private LinearLayout createTelemetryChip(boolean addRightMargin, GradientDrawable dotDrawable) {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setFocusable(false);
        chip.setClickable(false);
        chip.setBackground(newWidgetChipBg());
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        chip.setMinimumHeight(dp(26));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        if (addRightMargin) {
            lp.rightMargin = dp(8);
        }
        chip.setLayoutParams(lp);

        View dot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(6), dp(6));
        dotLp.rightMargin = dp(6);
        dot.setLayoutParams(dotLp);
        dot.setBackground(dotDrawable);
        chip.addView(dot);

        TextView text = new TextView(this);
        text.setTextColor(0xF0FFFFFF);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setMaxWidth(dp(220));
        chip.addView(text);

        return chip;
    }

    private boolean isAnyTelemetryWidgetEnabled() {
        return PrefsStore.isWidgetWifiEnabled(this)
                || PrefsStore.isWidgetRamEnabled(this)
                || PrefsStore.isWidgetStorageEnabled(this);
    }

    private void syncWidgetStripVisibility() {
        boolean clockOn = PrefsStore.isWidgetClockEnabled(this);
        if (mGreetingView != null) {
            mGreetingView.setVisibility(clockOn ? View.VISIBLE : View.GONE);
        }
        if (mClockLine != null) {
            mClockLine.setVisibility(clockOn ? View.VISIBLE : View.GONE);
        }

        if (mWidgetStrip == null) {
            return;
        }

        boolean wifiOn = PrefsStore.isWidgetWifiEnabled(this);
        boolean ramOn = PrefsStore.isWidgetRamEnabled(this);
        boolean storageOn = PrefsStore.isWidgetStorageEnabled(this);

        if (mWidgetWifiChip != null) {
            mWidgetWifiChip.setVisibility(wifiOn ? View.VISIBLE : View.GONE);
            setChipRightMargin(mWidgetWifiChip, (ramOn || storageOn) ? dp(8) : 0);
        }
        if (mWidgetRamChip != null) {
            mWidgetRamChip.setVisibility(ramOn ? View.VISIBLE : View.GONE);
            setChipRightMargin(mWidgetRamChip, storageOn ? dp(8) : 0);
        }
        if (mWidgetStorageChip != null) {
            mWidgetStorageChip.setVisibility(storageOn ? View.VISIBLE : View.GONE);
            setChipRightMargin(mWidgetStorageChip, 0);
        }

        boolean anyTelemetry = wifiOn || ramOn || storageOn;
        mWidgetStrip.setVisibility(anyTelemetry ? View.VISIBLE : View.GONE);
        if (anyTelemetry) {
            refreshWidgetTelemetryAsync();
        }
    }

    private void setChipRightMargin(View chip, int marginPx) {
        ViewGroup.LayoutParams rawLp = chip.getLayoutParams();
        if (rawLp instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) rawLp;
            if (lp.rightMargin != marginPx) {
                lp.rightMargin = marginPx;
                chip.setLayoutParams(lp);
            }
        }
    }

    private void refreshWidgetTelemetryAsync() {
        if (!isAnyTelemetryWidgetEnabled() || mWidgetStrip == null) {
            return;
        }
        mBgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final TelemetrySnapshot snap = collectTelemetry();
                mMainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing() && mWidgetStrip != null && mWidgetStrip.getVisibility() == View.VISIBLE) {
                            applyTelemetry(snap);
                        }
                    }
                });
            }
        });
    }

    @SuppressWarnings("deprecation")
    private TelemetrySnapshot collectTelemetry() {
        boolean wifiConnected = false;
        String ssid = null;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                NetworkInfo info = cm.getActiveNetworkInfo();
                wifiConnected = info != null && info.isConnected();
            }
            if (wifiConnected) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    WifiInfo wi = wm.getConnectionInfo();
                    if (wi != null && wi.getSSID() != null) {
                        String raw = wi.getSSID().trim();
                        if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2) {
                            raw = raw.substring(1, raw.length() - 1);
                        }
                        if (!raw.isEmpty()
                                && !"<unknown ssid>".equalsIgnoreCase(raw)
                                && !"0x".equalsIgnoreCase(raw)) {
                            ssid = raw.length() > 14 ? raw.substring(0, 13) + "\u2026" : raw;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        long freeRamMb = 0L;
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                freeRamMb = Math.max(0L, mi.availMem / (1024L * 1024L));
            }
        } catch (Exception ignored) {
        }

        long freeStorageBytes = 0L;
        try {
            StatFs statFs = new StatFs(Environment.getDataDirectory().getPath());
            freeStorageBytes = Math.max(0L, statFs.getAvailableBytes());
        } catch (Exception ignored) {
        }

        return new TelemetrySnapshot(wifiConnected, ssid, freeRamMb, freeStorageBytes);
    }

    private void applyTelemetry(TelemetrySnapshot snap) {
        if (mWidgetWifiDotDrawable != null && mWidgetWifiText != null) {
            mWidgetWifiDotDrawable.setColor(snap.wifiConnected ? COLOR_DOT_GREEN : COLOR_DOT_RED);
            if (mWidgetWifiDot != null) {
                mWidgetWifiDot.invalidate();
            }
            if (!snap.wifiConnected) {
                mWidgetWifiText.setText(R.string.widget_wifi_offline);
            } else if (snap.ssid != null) {
                mWidgetWifiText.setText(getString(R.string.widget_wifi_connected, snap.ssid));
            } else {
                mWidgetWifiText.setText(R.string.widget_wifi_online);
            }
            if (mWidgetWifiChip != null) {
                mWidgetWifiChip.requestLayout();
                mWidgetWifiChip.invalidate();
            }
        }

        if (mWidgetRamDotDrawable != null && mWidgetRamText != null) {
            if (snap.freeRamMb >= 250L) {
                mWidgetRamDotDrawable.setColor(COLOR_DOT_GREEN);
            } else if (snap.freeRamMb >= 140L) {
                mWidgetRamDotDrawable.setColor(COLOR_DOT_AMBER);
            } else {
                mWidgetRamDotDrawable.setColor(COLOR_DOT_RED);
            }
            if (mWidgetRamDot != null) {
                mWidgetRamDot.invalidate();
            }
            mWidgetRamText.setText(getString(R.string.widget_ram_free, (int) snap.freeRamMb));
            if (mWidgetRamChip != null) {
                mWidgetRamChip.requestLayout();
                mWidgetRamChip.invalidate();
            }
        }

        if (mWidgetStorageDotDrawable != null && mWidgetStorageText != null) {
            long freeMb = snap.freeStorageBytes / (1024L * 1024L);
            if (freeMb >= 1024L) {
                mWidgetStorageDotDrawable.setColor(COLOR_DOT_GREEN);
                float gb = snap.freeStorageBytes / (1024f * 1024f * 1024f);
                mWidgetStorageText.setText(getString(R.string.widget_storage_gb, gb));
            } else {
                mWidgetStorageDotDrawable.setColor(freeMb >= 400L ? COLOR_DOT_AMBER : COLOR_DOT_RED);
                mWidgetStorageText.setText(getString(R.string.widget_storage_mb, (int) freeMb));
            }
            if (mWidgetStorageDot != null) {
                mWidgetStorageDot.invalidate();
            }
            if (mWidgetStorageChip != null) {
                mWidgetStorageChip.requestLayout();
                mWidgetStorageChip.invalidate();
            }
        }

        if (mWidgetStrip != null) {
            mWidgetStrip.requestLayout();
        }
    }

    private static final class TelemetrySnapshot {
        final boolean wifiConnected;
        final String ssid;
        final long freeRamMb;
        final long freeStorageBytes;

        TelemetrySnapshot(boolean wifiConnected, String ssid, long freeRamMb, long freeStorageBytes) {
            this.wifiConnected = wifiConnected;
            this.ssid = ssid;
            this.freeRamMb = freeRamMb;
            this.freeStorageBytes = freeStorageBytes;
        }
    }

    // -------------------------------------------------------------------------
    // App Loading, Bottom-Anchored Dock, Grid & Single-Click Focus State Machine
    // -------------------------------------------------------------------------

    private void reloadAppsAsync() {
        mBgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final AppRepository.LoadedApps loaded = AppRepository.load(MainActivity.this);
                mMainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing()) {
                            renderApps(loaded);
                        }
                    }
                });
            }
        });
    }

    private void renderApps(AppRepository.LoadedApps loaded) {
        mCurrentDockApps = new ArrayList<>(loaded.dockApps);
        mCurrentGridApps = new ArrayList<>(loaded.gridApps);

        rebuildDockAndGridLive();

        if (!mOverlayVisible) {
            if (mDockRow.getChildCount() > 0) {
                int focusIdx = clamp(mLastFocusedDockIndex, 0, mDockRow.getChildCount() - 1);
                updateFocusedHero(mCurrentDockApps.get(focusIdx));
                focusDockSlot(focusIdx);
            } else if (mAllAppsGrid.getChildCount() > 0) {
                updateFocusedHero(mCurrentGridApps.get(0));
                mAllAppsGrid.getChildAt(0).requestFocus();
            }
        }
    }

    /**
     * Rebuilds BOTH the bottom dock and the All Apps grid cleanly whenever dockColumns (4, 5, or 6)
     * or the app lists change, preserving exact proportional 16:9 sizing and clean borders.
     */
    private void rebuildDockAndGridLive() {
        rebuildDockRowLive();
        rebuildGridLive();
    }

    /**
     * Builds the bottom dock with fixed 16:9 tile dimensions computed from dockColumns (4, 5, or 6)
     * and usable screen width (dm.widthPixels - dp(96)). Because mDockContainer and mDockRow use
     * WRAP_CONTENT centered horizontally, 1..6 pinned apps always retain exact 16:9 aspect ratios
     * and unclipped glass focus halos without ever stretching.
     */
    private void rebuildDockRowLive() {
        mDockRow.removeAllViews();
        int dockCount = mCurrentDockApps.size();
        if (mDockContainer != null) {
            mDockContainer.setVisibility(dockCount > 0 ? View.VISIBLE : View.GONE);
        }
        if (dockCount == 0) {
            if (mDockContainer != null) {
                mDockContainer.requestLayout();
                mDockContainer.invalidate();
            }
            return;
        }

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int dockCols = PrefsStore.getDockColumns(this);
        int effectiveCols = Math.max(dockCols, dockCount);
        int usableWidthPx = dm.widthPixels - dp(96);
        int innerUsablePx = Math.max(dp(240), usableWidthPx - dp(20));
        int tileMarginPx = dp(3);
        int tileWidthPx = Math.max(dp(104), (innerUsablePx - (effectiveCols * tileMarginPx * 2)) / effectiveCols);
        int tileHeightPx = Math.round(tileWidthPx * 9f / 16f);
        mDockTileHeightPx = tileHeightPx;

        for (int i = 0; i < dockCount; i++) {
            AppEntry entry = mCurrentDockApps.get(i);
            View tile = createTileView(entry, true, i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tileWidthPx, tileHeightPx);
            lp.leftMargin = tileMarginPx;
            lp.rightMargin = tileMarginPx;
            tile.setLayoutParams(lp);
            mDockRow.addView(tile);
        }

        mDockRow.requestLayout();
        mDockRow.invalidate();
        if (mDockContainer != null) {
            mDockContainer.requestLayout();
            mDockContainer.invalidate();
        }
    }

    /**
     * Builds the All Apps grid using the active dockColumns (4, 5, or 6) with consistent
     * proportional 16:9 tile dimensions and dedicated per-tile drawables.
     */
    private void rebuildGridLive() {
        int gridCols = PrefsStore.getDockColumns(this);
        mActiveGridColumns = gridCols;

        mAllAppsGrid.removeAllViews();
        mAllAppsGrid.setColumnCount(gridCols);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int usableWidthPx = dm.widthPixels - dp(88);
        int tileMarginPx = dp(4);
        int tileWidthPx = Math.max(dp(104), (usableWidthPx - (gridCols * 2 * tileMarginPx)) / gridCols);
        int tileHeightPx = Math.round(tileWidthPx * 9f / 16f);
        if (mDockTileHeightPx <= 0) {
            mDockTileHeightPx = tileHeightPx;
        }

        int gridCount = mCurrentGridApps.size();
        for (int i = 0; i < gridCount; i++) {
            AppEntry entry = mCurrentGridApps.get(i);
            View tile = createTileView(entry, false, i);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams(
                    GridLayout.spec(i / gridCols),
                    GridLayout.spec(i % gridCols));
            glp.width = tileWidthPx;
            glp.height = tileHeightPx;
            glp.setMargins(tileMarginPx, tileMarginPx, tileMarginPx, tileMarginPx);
            tile.setLayoutParams(glp);
            mAllAppsGrid.addView(tile);
        }

        mAllAppsGrid.requestLayout();
        mAllAppsGrid.invalidate();
    }

    /**
     * Unclipped Liquid Glass tile hierarchy paired with the sliding mFocusMorphFrame:
     * Outer FrameLayout (clipChildren=false, lifts smoothly 1.06x inside the gliding glass frame)
     *   -> Inner FrameLayout (margin=4dp, 16dp ViewOutlineProvider, clipToOutline=true,
     *      artwork + dedicated focus glassSheenView (alpha 0f -> 1f) + dedicated idleRim)
     */
    private View createTileView(final AppEntry entry, final boolean isDock, final int index) {
        final FrameLayout tileWrapper = new FrameLayout(this);
        tileWrapper.setFocusable(true);
        tileWrapper.setClickable(true);
        tileWrapper.setClipChildren(false);
        tileWrapper.setClipToPadding(false);

        // Layer 1: Inner clipped 16dp artwork card inset by 4dp for unclipped halo glow
        FrameLayout innerCard = new FrameLayout(this);
        FrameLayout.LayoutParams innerLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        int haloInset = dp(4);
        innerLp.setMargins(haloInset, haloInset, haloInset, haloInset);
        innerCard.setLayoutParams(innerLp);
        innerCard.setOutlineProvider(mTileOutlineProvider);
        innerCard.setClipToOutline(true);

        if (entry.type == AppEntry.TYPE_FIRE_TV_HOME) {
            innerCard.setBackground(newFireTvHomeBgDrawable());
            addSpecularSheen(innerCard, newFireTvHomeSheen());
            innerCard.addView(buildVectorSpecialContent(new HomeIconView(this, 0xFFFBBF24), entry.label));
        } else if (entry.type == AppEntry.TYPE_SETTINGS) {
            innerCard.setBackground(newSettingsBgDrawable());
            addSpecularSheen(innerCard, newTileSpecularSheen());
            innerCard.addView(buildVectorSpecialContent(new GearIconView(this, 0xFFE2E8F0), entry.label));
        } else if (entry.icon != null && entry.isBanner) {
            ImageView iv = new ImageView(this);
            iv.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.icon);
            innerCard.addView(iv);
        } else if (AppRepository.PKG_AMAZON_APPSTORE.equals(entry.packageName)) {
            innerCard.setBackground(newAppstoreBgDrawable());
            addSpecularSheen(innerCard, newTileSpecularSheen());
            innerCard.addView(buildNonBannerAppContent(entry, true));
        } else {
            innerCard.setBackground(newAccentCardDrawable(entry.accentColor));
            addSpecularSheen(innerCard, newTileSpecularSheen());
            innerCard.addView(buildNonBannerAppContent(entry, false));
        }

        // Dynamic top-edge liquid-glass specular sheen that glides in smoothly on focus
        final View glassSheenView = new View(this);
        int focusSheenH = Math.max(dp(26), Math.round(mDockTileHeightPx * 0.48f));
        glassSheenView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                focusSheenH,
                Gravity.TOP));
        glassSheenView.setBackground(newFocusGlassSheenDrawable());
        glassSheenView.setAlpha(0f);
        innerCard.addView(glassSheenView);

        // Subtle 1dp glass edge rim on unfocused cards (dedicated per tile)
        View idleRim = new View(this);
        idleRim.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        idleRim.setBackground(newTileIdleRimDrawable());
        innerCard.addView(idleRim);

        tileWrapper.addView(innerCard);

        tileWrapper.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                v.animate().cancel();
                glassSheenView.animate().cancel();

                float targetScale = hasFocus ? TILE_FOCUS_SCALE : 1.0f;
                float targetAlpha = hasFocus ? 1f : 0f;

                v.animate()
                        .scaleX(targetScale)
                        .scaleY(targetScale)
                        .setDuration(FOCUS_ANIM_MS)
                        .setInterpolator(hasFocus ? mOvershoot : mDecelerate)
                        .start();
                glassSheenView.animate()
                        .alpha(targetAlpha)
                        .setDuration(FOCUS_ANIM_MS)
                        .setInterpolator(mDecelerate)
                        .start();

                v.setTranslationZ(hasFocus ? dp(8) : 0f);
                if (hasFocus) {
                    glideFocusFrameTo(v, false);
                    updateFocusedHero(entry);
                    if (isDock) {
                        mLastFocusedDockIndex = index;
                    } else if (index >= mActiveGridColumns) {
                        ensureGridTileVisible(v);
                    }
                }
            }
        });

        tileWrapper.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchEntry(entry);
            }
        });

        tileWrapper.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                openContextOverlay(entry, isDock, isDock ? index : -1);
                return true;
            }
        });

        tileWrapper.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_MENU && event.getAction() == KeyEvent.ACTION_UP) {
                    openContextOverlay(entry, isDock, isDock ? index : -1);
                    return true;
                }
                if (event.getAction() != KeyEvent.ACTION_DOWN) {
                    return false;
                }
                if (isDock) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        int gridCount = mAllAppsGrid.getChildCount();
                        if (gridCount > 0) {
                            int targetIdx = Math.min(index, gridCount - 1);
                            View target = mAllAppsGrid.getChildAt(targetIdx);
                            if (target != null) {
                                target.requestFocus();
                            }
                            if (mScrollView != null) {
                                mScrollView.smoothScrollTo(0, computeGridScrollY());
                            }
                            return true;
                        }
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        mLastFocusedDockIndex = index;
                        int half = Math.max(1, mDockRow.getChildCount() / 2);
                        View targetPill = (index < half) ? mWifiPill : mSettingsPill;
                        if (targetPill != null) {
                            targetPill.requestFocus();
                        }
                        if (mScrollView != null) {
                            mScrollView.smoothScrollTo(0, 0);
                        }
                        return true;
                    }
                } else {
                    // Grid Row 1: single-click DPAD_UP returns to matching dock slot
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP && index < mActiveGridColumns) {
                        int dockCount = mDockRow.getChildCount();
                        if (dockCount > 0) {
                            int dockCol = Math.min(index, dockCount - 1);
                            focusDockSlot(dockCol);
                            if (mScrollView != null) {
                                mScrollView.smoothScrollTo(0, 0);
                            }
                            return true;
                        }
                    }
                }
                return false;
            }
        });

        return tileWrapper;
    }

    private void addSpecularSheen(FrameLayout innerCard, Drawable sheenDrawable) {
        View sheen = new View(this);
        int sheenH = Math.max(dp(24), Math.round(mDockTileHeightPx * 0.44f));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                sheenH,
                Gravity.TOP);
        sheen.setLayoutParams(lp);
        sheen.setBackground(sheenDrawable);
        innerCard.addView(sheen);
    }

    private LinearLayout buildVectorSpecialContent(View vectorIcon, String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(8), dp(6), dp(8), dp(6));
        box.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        int iconDim = dp(28);
        vectorIcon.setLayoutParams(new LinearLayout.LayoutParams(iconDim, iconDim));
        box.addView(vectorIcon);

        TextView label = createCardLabel(title);
        box.addView(label);
        return box;
    }

    private LinearLayout buildNonBannerAppContent(AppEntry entry, boolean useSoftBadge) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(8), dp(5), dp(8), dp(5));
        box.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        if (entry.icon != null) {
            if (useSoftBadge) {
                FrameLayout badge = new FrameLayout(this);
                int badgeSize = dp(34);
                badge.setLayoutParams(new LinearLayout.LayoutParams(badgeSize, badgeSize));
                badge.setBackground(newAppstoreIconBadge());
                badge.setPadding(dp(4), dp(4), dp(4), dp(4));
                badge.setOutlineProvider(mBadgeOutlineProvider);
                badge.setClipToOutline(true);

                ImageView iv = new ImageView(this);
                iv.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageDrawable(entry.icon);
                badge.addView(iv);
                box.addView(badge);
            } else {
                ImageView iv = new ImageView(this);
                int iconSize = dp(34);
                iv.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageDrawable(entry.icon);
                box.addView(iv);
            }
        }

        box.addView(createCardLabel(entry.label));
        return box;
    }

    private TextView createCardLabel(String title) {
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(0xF2FFFFFF);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setShadowLayer(4f, 0f, 1f, 0x80000000);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        label.setLayoutParams(lp);
        return label;
    }

    private int computeGridScrollY() {
        if (mDockContainer == null) {
            return 0;
        }
        int dockTop = mDockContainer.getTop();
        return Math.max(0, dockTop - dp(24));
    }

    /**
     * Computes exact layout bounds of target relative to mScrollStage (immune to scroll offset
     * and active scale transforms so rapid D-pad navigation never drifts).
     */
    private boolean getBoundsInStage(View target, Rect out) {
        if (target == null || mScrollStage == null || out == null) {
            return false;
        }
        int w = target.getWidth();
        int h = target.getHeight();
        if (w <= 0 || h <= 0) {
            return false;
        }
        int x = 0;
        int y = 0;
        View current = target;
        while (current != null && current != mScrollStage) {
            x += current.getLeft();
            y += current.getTop();
            ViewParent parent = current.getParent();
            if (!(parent instanceof View)) {
                return false;
            }
            current = (View) parent;
        }
        if (current != mScrollStage) {
            return false;
        }
        out.set(x, y, x + w, y + h);
        return true;
    }

    /**
     * Glides mFocusMorphFrame smoothly to wrap the focused tile or header pill.
     * - Same-size moves (Dock -> Dock, Grid -> Grid): zero requestLayout(), pure GPU ViewPropertyAnimator.
     * - Cross-zone moves (Dock <-> Grid <-> Header Pill): single LayoutParams resize + smooth glide.
     */
    private void glideFocusFrameTo(final View target, final boolean isPill) {
        if (mFocusMorphFrame == null || target == null || mOverlayVisible) {
            return;
        }
        if (!getBoundsInStage(target, mTempStageBounds)) {
            target.post(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !mOverlayVisible && target.hasFocus()) {
                        glideFocusFrameTo(target, isPill);
                    }
                }
            });
            return;
        }

        int rawW = mTempStageBounds.width();
        int rawH = mTempStageBounds.height();
        float scale = isPill ? PILL_FOCUS_SCALE : TILE_FOCUS_SCALE;
        int extraPad = isPill ? dp(6) : dp(2);
        int targetW = Math.round(rawW * scale) + extraPad;
        int targetH = Math.round(rawH * scale) + extraPad;
        float targetX = mTempStageBounds.left - ((targetW - rawW) * 0.5f);
        float targetY = mTempStageBounds.top - ((targetH - rawH) * 0.5f);

        if (mFocusMorphIsPill != isPill) {
            mFocusMorphIsPill = isPill;
            mFocusMorphFrame.setBackground(isPill ? mFocusMorphPillBg : mFocusMorphTileBg);
        }

        if (mFocusMorphW != targetW || mFocusMorphH != targetH) {
            mFocusMorphW = targetW;
            mFocusMorphH = targetH;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mFocusMorphFrame.getLayoutParams();
            lp.width = targetW;
            lp.height = targetH;
            mFocusMorphFrame.setLayoutParams(lp);
        }

        mFocusMorphFrame.animate().cancel();
        if (mFocusMorphFrame.getAlpha() < 0.05f) {
            mFocusMorphFrame.setTranslationX(targetX);
            mFocusMorphFrame.setTranslationY(targetY);
            mFocusMorphFrame.animate()
                    .alpha(1f)
                    .setDuration(160L)
                    .setInterpolator(mDecelerate)
                    .start();
        } else {
            mFocusMorphFrame.animate()
                    .translationX(targetX)
                    .translationY(targetY)
                    .alpha(1f)
                    .setDuration(FOCUS_ANIM_MS)
                    .setInterpolator(mGlideInterpolator)
                    .start();
        }
    }

    private void hideFocusFrame() {
        if (mFocusMorphFrame != null) {
            mFocusMorphFrame.animate().cancel();
            mFocusMorphFrame.setAlpha(0f);
        }
    }

    private void ensureGridTileVisible(View tile) {
        if (mScrollView == null || mHeroViewport == null || tile == null) {
            return;
        }
        int tileTopInContent = mHeroViewport.getHeight() + dp(16) + tile.getTop();
        int viewportH = mScrollView.getHeight();
        if (viewportH <= 0) {
            return;
        }
        int targetScrollY = Math.max(computeGridScrollY(), tileTopInContent - (viewportH / 2) + (tile.getHeight() / 2));
        mScrollView.smoothScrollTo(0, targetScrollY);
    }

    // -------------------------------------------------------------------------
    // Layer 3: Custom Frosted-Glass TV Context Menu & Wallpaper/Widgets Overlay
    // -------------------------------------------------------------------------

    private FrameLayout buildOverlayLayer(DisplayMetrics dm) {
        mOverlayRoot = new FrameLayout(this);
        mOverlayRoot.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        mOverlayRoot.setBackgroundColor(0xB8040814);
        mOverlayRoot.setVisibility(View.GONE);
        mOverlayRoot.setClickable(true);
        mOverlayRoot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
            }
        });

        int sheetWidth = Math.min(dp(360), (int) (dm.widthPixels * 0.85f));
        FrameLayout sheetCard = new FrameLayout(this);
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                sheetWidth,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        sheetLp.topMargin = dp(24);
        sheetLp.bottomMargin = dp(24);
        sheetCard.setLayoutParams(sheetLp);
        sheetCard.setBackground(newGlassSheetBg());
        sheetCard.setClickable(true);

        ScrollView sheetScroll = new ScrollView(this);
        sheetScroll.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sheetScroll.setVerticalScrollBarEnabled(false);

        mOverlayBody = new LinearLayout(this);
        mOverlayBody.setOrientation(LinearLayout.VERTICAL);
        mOverlayBody.setPadding(dp(20), dp(18), dp(20), dp(14));
        mOverlayBody.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        mOverlayBody.setClipChildren(false);
        mOverlayBody.setClipToPadding(false);

        sheetScroll.addView(mOverlayBody);
        sheetCard.addView(sheetScroll);
        mOverlayRoot.addView(sheetCard);
        return mOverlayRoot;
    }

    private void openContextOverlay(AppEntry entry, boolean isDock, int dockIndex) {
        mOverlayEntry = entry;
        mOverlayIsDock = isDock;
        mOverlayDockIndex = dockIndex;
        mOverlayInSubPanel = false;
        mFocusBeforeOverlay = getCurrentFocus();

        if (mScrollView != null) {
            mScrollView.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }

        renderContextMenuSheet(-1);

        hideFocusFrame();
        mOverlayVisible = true;
        mOverlayRoot.setAlpha(0f);
        mOverlayRoot.setVisibility(View.VISIBLE);
        mOverlayRoot.animate().cancel();
        mOverlayRoot.animate()
                .alpha(1f)
                .setDuration(OVERLAY_FADE_MS)
                .setInterpolator(mDecelerate)
                .start();
    }

    private void closeOverlay() {
        if (!mOverlayVisible) {
            return;
        }
        mOverlayVisible = false;
        mOverlayInSubPanel = false;
        mOverlayRoot.animate().cancel();
        mOverlayRoot.setVisibility(View.GONE);

        if (mScrollView != null) {
            mScrollView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        }

        View restoredTarget = null;
        if (mOverlayIsDock && mOverlayDockIndex >= 0 && mDockRow != null && mOverlayDockIndex < mDockRow.getChildCount()) {
            focusDockSlot(mOverlayDockIndex);
            restoredTarget = mDockRow.getChildAt(clamp(mOverlayDockIndex, 0, mDockRow.getChildCount() - 1));
        } else if (mFocusBeforeOverlay != null && mFocusBeforeOverlay.isAttachedToWindow()) {
            mFocusBeforeOverlay.requestFocus();
            restoredTarget = mFocusBeforeOverlay;
        } else {
            focusDockSlot(mLastFocusedDockIndex);
            if (mDockRow != null && mDockRow.getChildCount() > 0) {
                restoredTarget = mDockRow.getChildAt(clamp(mLastFocusedDockIndex, 0, mDockRow.getChildCount() - 1));
            }
        }
        if (restoredTarget != null) {
            boolean isPill = (restoredTarget == mWifiPill || restoredTarget == mSettingsPill);
            glideFocusFrameTo(restoredTarget, isPill);
        }
        mFocusBeforeOverlay = null;
    }

    private void renderContextMenuSheet(int preferredFocusActionId) {
        if (mOverlayBody == null || mOverlayEntry == null) {
            return;
        }
        mOverlayBody.removeAllViews();

        // Header Block: 38dp icon + Title + Subtitle
        String subtitle;
        if (mOverlayEntry.isSpecialTile()) {
            subtitle = getString(R.string.subtitle_system_shortcut);
        } else if (mOverlayIsDock && mOverlayDockIndex >= 0) {
            subtitle = getString(R.string.subtitle_pinned_slot, mOverlayDockIndex + 1, Math.max(1, mCurrentDockApps.size()));
        } else {
            subtitle = getString(R.string.subtitle_all_apps);
        }
        mOverlayBody.addView(buildOverlayHeader(mOverlayEntry, mOverlayEntry.label, subtitle));
        mOverlayBody.addView(buildOverlayDivider());

        View firstFocusable = null;
        View preferredFocusView = null;

        // 1 & 2. Move Left / Move Right (dock tiles only)
        if (mOverlayIsDock && mOverlayDockIndex >= 0) {
            boolean canLeft = mOverlayDockIndex > 0;
            boolean canRight = mOverlayDockIndex < mCurrentDockApps.size() - 1;

            View leftRow = buildMenuActionRow("\u2190", getString(R.string.action_move_left), canLeft, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    moveDockTileLive(-1);
                }
            });
            mOverlayBody.addView(leftRow);
            if (canLeft && firstFocusable == null) {
                firstFocusable = leftRow;
            }
            if (preferredFocusActionId == ACT_MOVE_LEFT && canLeft) {
                preferredFocusView = leftRow;
            }

            View rightRow = buildMenuActionRow("\u2192", getString(R.string.action_move_right), canRight, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    moveDockTileLive(1);
                }
            });
            mOverlayBody.addView(rightRow);
            if (canRight && firstFocusable == null) {
                firstFocusable = rightRow;
            }
            if (preferredFocusActionId == ACT_MOVE_RIGHT && canRight) {
                preferredFocusView = rightRow;
            }
            // If preferred move button hit boundary, focus the sibling move button
            if (preferredFocusView == null && preferredFocusActionId == ACT_MOVE_LEFT && canRight) {
                preferredFocusView = rightRow;
            } else if (preferredFocusView == null && preferredFocusActionId == ACT_MOVE_RIGHT && canLeft) {
                preferredFocusView = leftRow;
            }
        }

        // 3, 4, 5. Pin/Unpin, Hide App, App Info (non-special apps)
        if (!mOverlayEntry.isSpecialTile()) {
            if (mOverlayIsDock) {
                View unpinRow = buildMenuActionRow("\u2715", getString(R.string.action_unpin), true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        List<String> pinned = PrefsStore.getPinnedPackages(MainActivity.this);
                        pinned.remove(mOverlayEntry.packageName);
                        PrefsStore.savePinnedPackages(MainActivity.this, pinned);
                        mOverlayIsDock = false;
                        mOverlayDockIndex = -1;
                        closeOverlay();
                        reloadAppsAsync();
                    }
                });
                mOverlayBody.addView(unpinRow);
                if (firstFocusable == null) {
                    firstFocusable = unpinRow;
                }
            } else {
                View pinRow = buildMenuActionRow("\u2605", getString(R.string.action_pin), true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        List<String> pinned = PrefsStore.getPinnedPackages(MainActivity.this);
                        if (pinned.size() >= PrefsStore.MAX_DOCK_APPS) {
                            Toast.makeText(MainActivity.this, R.string.toast_dock_full, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (!pinned.contains(mOverlayEntry.packageName)) {
                            pinned.add(mOverlayEntry.packageName);
                            PrefsStore.savePinnedPackages(MainActivity.this, pinned);
                            closeOverlay();
                            reloadAppsAsync();
                        }
                    }
                });
                mOverlayBody.addView(pinRow);
                if (firstFocusable == null) {
                    firstFocusable = pinRow;
                }
            }

            View hideRow = buildMenuActionRow("\u25CC", getString(R.string.action_hide), true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Set<String> hiddenSet = PrefsStore.getHiddenPackages(MainActivity.this);
                    hiddenSet.add(mOverlayEntry.packageName);
                    PrefsStore.saveHiddenPackages(MainActivity.this, hiddenSet);
                    List<String> pinned = PrefsStore.getPinnedPackages(MainActivity.this);
                    if (pinned.remove(mOverlayEntry.packageName)) {
                        PrefsStore.savePinnedPackages(MainActivity.this, pinned);
                    }
                    mOverlayIsDock = false;
                    mOverlayDockIndex = -1;
                    closeOverlay();
                    reloadAppsAsync();
                }
            });
            mOverlayBody.addView(hideRow);

            View infoRow = buildMenuActionRow("\u24D8", getString(R.string.action_app_info), true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeOverlay();
                    HomeWatcherService.pauseTemporarily(MainActivity.this, SETTINGS_WATCHER_PAUSE_MS);
                    Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    info.setData(Uri.parse("package:" + mOverlayEntry.packageName));
                    tryStartActivity(info);
                }
            });
            mOverlayBody.addView(infoRow);
        }

        // 6. Restore Hidden Apps (shown when hidden count > 0)
        Set<String> hidden = PrefsStore.getHiddenPackages(this);
        if (!hidden.isEmpty()) {
            View restoreRow = buildMenuActionRow(
                    "\u21BA",
                    getString(R.string.action_show_hidden, hidden.size()),
                    true,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Set<String> hiddenSet = PrefsStore.getHiddenPackages(MainActivity.this);
                            hiddenSet.clear();
                            PrefsStore.saveHiddenPackages(MainActivity.this, hiddenSet);
                            closeOverlay();
                            reloadAppsAsync();
                        }
                    });
            mOverlayBody.addView(restoreRow);
            if (firstFocusable == null) {
                firstFocusable = restoreRow;
            }
        }

        // 7. Wallpaper & Widgets (switches cleanly to Sub-Panel B inside same glass sheet)
        View wallpaperRow = buildMenuActionRow(
                "\u25D0",
                getString(R.string.action_wallpaper_widgets),
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        mOverlayInSubPanel = true;
                        renderWallpaperWidgetsSubPanel(SUB_FOCUS_CLOCK);
                    }
                });
        mOverlayBody.addView(wallpaperRow);
        if (firstFocusable == null) {
            firstFocusable = wallpaperRow;
        }
        if (preferredFocusActionId == ACT_WALLPAPER_WIDGETS) {
            preferredFocusView = wallpaperRow;
        }

        // 8. Fire TV Settings (always available)
        View settingsRow = buildMenuActionRow(
                "\u2699",
                getString(R.string.action_fire_tv_settings),
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        closeOverlay();
                        openSystemSettings(false);
                    }
                });
        mOverlayBody.addView(settingsRow);
        if (firstFocusable == null) {
            firstFocusable = settingsRow;
        }

        final View toFocus = (preferredFocusView != null) ? preferredFocusView : firstFocusable;
        if (toFocus != null) {
            toFocus.requestFocus();
        }
    }

    /**
     * Swaps the focused dock tile left or right live behind the translucent glass sheet
     * without closing the menu, keeping focus on the Move button for rapid multi-slot slides.
     */
    private void moveDockTileLive(int delta) {
        if (!mOverlayIsDock || mOverlayDockIndex < 0) {
            return;
        }
        int targetIndex = mOverlayDockIndex + delta;
        if (targetIndex < 0 || targetIndex >= mCurrentDockApps.size()) {
            return;
        }

        Collections.swap(mCurrentDockApps, mOverlayDockIndex, targetIndex);
        List<String> newPinned = new ArrayList<>();
        for (AppEntry e : mCurrentDockApps) {
            newPinned.add(e.packageName);
        }
        PrefsStore.savePinnedPackages(this, newPinned);

        mOverlayDockIndex = targetIndex;
        mLastFocusedDockIndex = targetIndex;
        rebuildDockRowLive();
        if (targetIndex < mDockRow.getChildCount()) {
            mFocusBeforeOverlay = mDockRow.getChildAt(targetIndex);
        }
        renderContextMenuSheet(delta < 0 ? ACT_MOVE_LEFT : ACT_MOVE_RIGHT);
    }

    /**
     * Sub-Panel B: Individual Adjustable Widgets, Dock Columns (4 / 5 / 6), & 6 Wallpapers
     * inside the same translucent frosted-glass sheet.
     */
    private void renderWallpaperWidgetsSubPanel(int focusIndex) {
        if (mOverlayBody == null) {
            return;
        }
        mOverlayBody.removeAllViews();

        mOverlayBody.addView(buildOverlayHeader(
                null,
                "\u2190  " + getString(R.string.action_wallpaper_widgets),
                getString(R.string.subtitle_back_return)));
        mOverlayBody.addView(buildOverlayDivider());

        View focusTarget = null;

        // Section 1: Individual Widgets & Dock Columns
        mOverlayBody.addView(buildSubSectionLabel(getString(R.string.section_widgets_dock)));

        final boolean clockOn = PrefsStore.isWidgetClockEnabled(this);
        View clockRow = buildToggleRow(getString(R.string.widget_toggle_clock), clockOn, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PrefsStore.setWidgetClockEnabled(MainActivity.this, !clockOn);
                syncWidgetStripVisibility();
                renderWallpaperWidgetsSubPanel(SUB_FOCUS_CLOCK);
            }
        });
        mOverlayBody.addView(clockRow);
        if (focusIndex == SUB_FOCUS_CLOCK) {
            focusTarget = clockRow;
        }

        final boolean clock24h = PrefsStore.isClock24h(this);
        View clock24Row = buildToggleRow(getString(R.string.widget_toggle_24h), clock24h, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PrefsStore.setClock24h(MainActivity.this, !clock24h);
                updateClock();
                renderWallpaperWidgetsSubPanel(SUB_FOCUS_24H);
            }
        });
        mOverlayBody.addView(clock24Row);
        if (focusIndex == SUB_FOCUS_24H) {
            focusTarget = clock24Row;
        }

        final boolean wifiOn = PrefsStore.isWidgetWifiEnabled(this);
        View wifiRow = buildToggleRow(getString(R.string.widget_toggle_wifi), wifiOn, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PrefsStore.setWidgetWifiEnabled(MainActivity.this, !wifiOn);
                syncWidgetStripVisibility();
                renderWallpaperWidgetsSubPanel(SUB_FOCUS_WIFI);
            }
        });
        mOverlayBody.addView(wifiRow);
        if (focusIndex == SUB_FOCUS_WIFI) {
            focusTarget = wifiRow;
        }

        final boolean ramOn = PrefsStore.isWidgetRamEnabled(this);
        View ramRow = buildToggleRow(getString(R.string.widget_toggle_ram), ramOn, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PrefsStore.setWidgetRamEnabled(MainActivity.this, !ramOn);
                syncWidgetStripVisibility();
                renderWallpaperWidgetsSubPanel(SUB_FOCUS_RAM);
            }
        });
        mOverlayBody.addView(ramRow);
        if (focusIndex == SUB_FOCUS_RAM) {
            focusTarget = ramRow;
        }

        final boolean storageOn = PrefsStore.isWidgetStorageEnabled(this);
        View storageRow = buildToggleRow(getString(R.string.widget_toggle_storage), storageOn, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PrefsStore.setWidgetStorageEnabled(MainActivity.this, !storageOn);
                syncWidgetStripVisibility();
                renderWallpaperWidgetsSubPanel(SUB_FOCUS_STORAGE);
            }
        });
        mOverlayBody.addView(storageRow);
        if (focusIndex == SUB_FOCUS_STORAGE) {
            focusTarget = storageRow;
        }

        final int dockCols = PrefsStore.getDockColumns(this);
        View dockColsRow = buildValueBadgeRow(
                getString(R.string.dock_columns_label),
                String.valueOf(dockCols),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        int next = (dockCols == 4) ? 5 : (dockCols == 5 ? 6 : 4);
                        PrefsStore.setDockColumns(MainActivity.this, next);
                        rebuildDockAndGridLive();
                        if (mOverlayIsDock && mOverlayDockIndex >= 0 && mOverlayDockIndex < mDockRow.getChildCount()) {
                            mFocusBeforeOverlay = mDockRow.getChildAt(mOverlayDockIndex);
                        }
                        renderWallpaperWidgetsSubPanel(SUB_FOCUS_DOCK_COLS);
                    }
                });
        mOverlayBody.addView(dockColsRow);
        if (focusIndex == SUB_FOCUS_DOCK_COLS) {
            focusTarget = dockColsRow;
        }

        mOverlayBody.addView(buildOverlayDivider());

        // Section 2: 6 Curated Wallpaper Theme Rows with Live Color Swatch
        mOverlayBody.addView(buildSubSectionLabel(getString(R.string.section_wallpapers)));

        String activeTheme = PrefsStore.getWallpaperTheme(this);
        for (int i = 0; i < WALLPAPER_THEME_IDS.length; i++) {
            final int idx = i;
            final String themeId = WALLPAPER_THEME_IDS[i];
            boolean isActive = themeId.equals(activeTheme);
            View themeRow = buildThemeSwatchRow(
                    themeId,
                    getString(WALLPAPER_THEME_LABEL_RES[i]),
                    isActive,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            PrefsStore.saveWallpaperTheme(MainActivity.this, themeId);
                            loadWallpaperAsync(themeId);
                            renderWallpaperWidgetsSubPanel(idx);
                        }
                    });
            mOverlayBody.addView(themeRow);
            if (focusIndex == i) {
                focusTarget = themeRow;
            }
        }

        if (focusTarget == null) {
            focusTarget = clockRow;
        }
        focusTarget.requestFocus();
    }

    private LinearLayout buildOverlayHeader(AppEntry entry, String title, String subtitle) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (entry != null) {
            FrameLayout iconBox = new FrameLayout(this);
            int size = dp(38);
            LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(size, size);
            boxLp.rightMargin = dp(12);
            iconBox.setLayoutParams(boxLp);
            iconBox.setOutlineProvider(mBadgeOutlineProvider);
            iconBox.setClipToOutline(true);

            if (entry.type == AppEntry.TYPE_FIRE_TV_HOME) {
                iconBox.setBackground(newFireTvHomeBgDrawable());
                HomeIconView hi = new HomeIconView(this, 0xFFFBBF24);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER);
                hi.setLayoutParams(ilp);
                iconBox.addView(hi);
            } else if (entry.type == AppEntry.TYPE_SETTINGS) {
                iconBox.setBackground(newSettingsBgDrawable());
                GearIconView gi = new GearIconView(this, 0xFFE2E8F0);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER);
                gi.setLayoutParams(ilp);
                iconBox.addView(gi);
            } else {
                iconBox.setBackground(newAccentCardDrawable(entry.accentColor));
                if (entry.icon != null) {
                    ImageView iv = new ImageView(this);
                    iv.setLayoutParams(new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
                    iv.setScaleType(entry.isBanner ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
                    iv.setImageDrawable(entry.icon);
                    iconBox.addView(iv);
                }
            }
            header.addView(iconBox);
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleTv = new TextView(this);
        titleTv.setText(title);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleTv);

        TextView subTv = new TextView(this);
        subTv.setText(subtitle);
        subTv.setTextColor(0x99FFFFFF);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        subTv.setSingleLine(true);
        textCol.addView(subTv);

        header.addView(textCol);
        return header;
    }

    private View buildOverlayDivider() {
        View divider = new View(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1));
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(12);
        divider.setLayoutParams(lp);
        divider.setBackgroundColor(0x1EFFFFFF);
        return divider;
    }

    private LinearLayout buildMenuActionRow(
            String iconGlyph,
            String label,
            boolean enabled,
            View.OnClickListener clickListener) {
        final LinearLayout row = createBaseMenuRow(enabled, clickListener);

        TextView glyphTv = new TextView(this);
        glyphTv.setText(iconGlyph);
        glyphTv.setTextColor(0xD9FFFFFF);
        glyphTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        glyphTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(22), ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.rightMargin = dp(10);
        glyphTv.setLayoutParams(glp);
        row.addView(glyphTv);

        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextColor(0xE6FFFFFF);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        labelTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        labelTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(labelTv);

        return row;
    }

    private TextView buildSubSectionLabel(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(0x88FFFFFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        tv.setLetterSpacing(0.14f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.leftMargin = dp(2);
        tv.setLayoutParams(lp);
        return tv;
    }

    private LinearLayout buildToggleRow(String label, boolean isOn, View.OnClickListener clickListener) {
        LinearLayout row = createBaseMenuRow(true, clickListener);

        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextColor(0xE6FFFFFF);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        labelTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        labelTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(labelTv);

        TextView pill = new TextView(this);
        pill.setText(isOn ? R.string.state_on : R.string.state_off);
        pill.setTextColor(isOn ? 0xFF041410 : Color.WHITE);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        pill.setPadding(dp(10), dp(3), dp(10), dp(3));
        pill.setBackground(newTogglePillBg(isOn));
        row.addView(pill);

        return row;
    }

    private LinearLayout buildValueBadgeRow(String label, String badgeText, View.OnClickListener clickListener) {
        LinearLayout row = createBaseMenuRow(true, clickListener);

        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextColor(0xE6FFFFFF);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        labelTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        labelTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(labelTv);

        TextView badge = new TextView(this);
        badge.setText(badgeText);
        badge.setTextColor(0xFF061524);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badge.setPadding(dp(12), dp(3), dp(12), dp(3));
        badge.setBackground(newDockColsPillBg());
        row.addView(badge);

        return row;
    }

    private LinearLayout buildThemeSwatchRow(
            String themeId,
            String label,
            boolean isActive,
            View.OnClickListener clickListener) {
        LinearLayout row = createBaseMenuRow(true, clickListener);

        View swatch = new View(this);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(26), dp(16));
        swLp.rightMargin = dp(12);
        swatch.setLayoutParams(swLp);
        int[] colors = WallpaperRenderer.getThemePreviewColors(themeId);
        GradientDrawable swBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        swBg.setCornerRadius(dp(5));
        swBg.setStroke(dp(1), 0x44FFFFFF);
        swatch.setBackground(swBg);
        row.addView(swatch);

        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextColor(0xE6FFFFFF);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        labelTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelTv.setSingleLine(true);
        labelTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(labelTv);

        if (isActive) {
            TextView check = new TextView(this);
            check.setText("\u2713");
            check.setTextColor(0xFF38BDF8);
            check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            check.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            row.addView(check);
        }

        return row;
    }

    private LinearLayout createBaseMenuRow(boolean enabled, View.OnClickListener clickListener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(40));
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);
        final Drawable rowBgUnfocused = newMenuRowBgUnfocused();
        final Drawable rowBgFocused = newMenuRowBgFocused();
        row.setBackground(rowBgUnfocused);
        row.setFocusable(enabled);
        row.setClickable(enabled);
        row.setAlpha(enabled ? 1.0f : 0.35f);

        if (enabled) {
            row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    v.setBackground(hasFocus ? rowBgFocused : rowBgUnfocused);
                    animateScale(v, hasFocus ? MENU_ROW_FOCUS_SCALE : 1.0f);
                }
            });
            row.setOnClickListener(clickListener);
        }
        return row;
    }

    // -------------------------------------------------------------------------
    // App Launching & Fire OS Settings Resolution (Direct Fire OS Components)
    // -------------------------------------------------------------------------

    private void launchEntry(AppEntry entry) {
        if (entry.type == AppEntry.TYPE_FIRE_TV_HOME) {
            // Instant escape hatch: permanently pause HomeWatcherService and open stock Fire TV Home
            HomeWatcherService.pauseWatcher(this);
            try {
                Intent stockHome = getPackageManager()
                        .getLaunchIntentForPackage(AppRepository.PKG_FIRE_TV_LAUNCHER);
                if (stockHome == null) {
                    stockHome = new Intent(Intent.ACTION_MAIN);
                    stockHome.addCategory(Intent.CATEGORY_HOME);
                    stockHome.setPackage(AppRepository.PKG_FIRE_TV_LAUNCHER);
                }
                stockHome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(stockHome);
            } catch (Exception e) {
                Toast.makeText(this, R.string.toast_launch_failed, Toast.LENGTH_SHORT).show();
            }
            return;
        }

        if (entry.type == AppEntry.TYPE_SETTINGS) {
            openSystemSettings(false);
            return;
        }

        try {
            Intent launch = null;
            if (entry.activityName != null && !entry.activityName.isEmpty()) {
                launch = new Intent(Intent.ACTION_MAIN);
                launch.setComponent(new ComponentName(entry.packageName, entry.activityName));
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            if (launch == null) {
                launch = getPackageManager().getLeanbackLaunchIntentForPackage(entry.packageName);
            }
            if (launch == null) {
                launch = getPackageManager().getLaunchIntentForPackage(entry.packageName);
            }
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
            } else {
                Toast.makeText(this, R.string.toast_launch_failed, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, R.string.toast_launch_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Opens Fire OS Settings or Wi-Fi Settings safely via explicit exported components
     * (avoiding Amazon's CTSDummySettingsHandler redirect to Fire TV Home).
     * Pauses HomeWatcherService for 1500 ms and checks pm.resolveActivity + exported per component.
     */
    private void openSystemSettings(boolean isWifi) {
        HomeWatcherService.pauseTemporarily(this, SETTINGS_WATCHER_PAUSE_MS);
        PackageManager pm = getPackageManager();

        if (isWifi) {
            if (tryStartExportedComponent(pm, NETWORK_ACTIVITY_COMPONENT)) {
                return;
            }
            if (tryStartActivity(new Intent(Settings.ACTION_WIFI_SETTINGS))) {
                return;
            }
            if (tryStartActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS))) {
                return;
            }
            Toast.makeText(this, R.string.toast_launch_failed, Toast.LENGTH_SHORT).show();
            return;
        }

        for (ComponentName cn : SETTINGS_COMPONENTS) {
            if (tryStartExportedComponent(pm, cn)) {
                return;
            }
        }

        // Final fallback: Fire OS NetworkActivity or Android Wi-Fi Settings
        if (tryStartExportedComponent(pm, NETWORK_ACTIVITY_COMPONENT)) {
            return;
        }
        if (tryStartActivity(new Intent(Settings.ACTION_WIFI_SETTINGS))) {
            return;
        }
        Toast.makeText(this, R.string.toast_launch_failed, Toast.LENGTH_SHORT).show();
    }

    private boolean tryStartExportedComponent(PackageManager pm, ComponentName component) {
        try {
            Intent intent = new Intent();
            intent.setComponent(component);
            ResolveInfo ri = pm.resolveActivity(intent, 0);
            if (ri != null && ri.activityInfo != null && ri.activityInfo.exported) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                return true;
            }
        } catch (Exception ignored) {
            // Try next Fire OS Settings candidate
        }
        return false;
    }

    private boolean tryStartActivity(Intent intent) {
        if (intent == null) {
            return false;
        }
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    // -------------------------------------------------------------------------
    // Helpers, Clock, Wi-Fi & Hardware-Drawn Vector Icons
    // -------------------------------------------------------------------------

    private void updateFocusedHero(AppEntry entry) {
        if (mFocusedTitleView != null && entry != null) {
            CharSequence current = mFocusedTitleView.getText();
            if (current == null || !TextUtils.equals(current, entry.label)) {
                mFocusedTitleView.animate().cancel();
                mFocusedTitleView.setText(entry.label);
                mFocusedTitleView.setAlpha(0.45f);
                mFocusedTitleView.animate()
                        .alpha(1f)
                        .setDuration(TITLE_FADE_MS)
                        .setInterpolator(mDecelerate)
                        .start();
            }
        }
    }

    private GradientDrawable createGlassDrawable(int fillColor, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusPx);
        if (strokePx > 0) {
            gd.setStroke(strokePx, strokeColor);
        }
        return gd;
    }

    /**
     * Pre-allocated 2-layer Liquid Glassmorphism drawable: translucent base + crisp luminous border
     * paired with a top-edge specular sheen gradient (zero blur shaders, 60fps Mali-450 safe).
     */
    private LayerDrawable createLiquidGlassLayer(
            int fillColor,
            int strokeColor,
            int strokePx,
            float radiusPx,
            int sheenTopColor,
            int sheenBottomInsetPx) {
        GradientDrawable base = createGlassDrawable(fillColor, strokeColor, strokePx, radiusPx);

        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {sheenTopColor, 0x00FFFFFF});
        float innerR = Math.max(0f, radiusPx - dp(1));
        sheen.setCornerRadii(new float[] {innerR, innerR, innerR, innerR, 0f, 0f, 0f, 0f});

        LayerDrawable layer = new LayerDrawable(new Drawable[] {base, sheen});
        int inset = Math.max(1, dp(1));
        layer.setLayerInset(1, inset, inset, inset, Math.max(inset, sheenBottomInsetPx));
        return layer;
    }

    private void animateScale(View v, float targetScale) {
        v.animate().cancel();
        v.animate()
                .scaleX(targetScale)
                .scaleY(targetScale)
                .setDuration(FOCUS_ANIM_MS)
                .setInterpolator(mDecelerate)
                .start();
    }

    private void updateClock() {
        Calendar cal = Calendar.getInstance();
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        int greetingRes;
        if (hour < 12) {
            greetingRes = R.string.greeting_morning;
        } else if (hour < 17) {
            greetingRes = R.string.greeting_afternoon;
        } else {
            greetingRes = R.string.greeting_evening;
        }
        mGreetingView.setText(greetingRes);

        Date now = cal.getTime();
        SimpleDateFormat activeTimeFmt = PrefsStore.isClock24h(this) ? mTimeFormat24 : mTimeFormat12;
        mClockView.setText(activeTimeFmt.format(now).toUpperCase(Locale.getDefault()));
        mDateView.setText(mDateFormat.format(now).toUpperCase(Locale.getDefault()));
    }

    @SuppressWarnings("deprecation")
    private void updateWifiIndicator() {
        if (mWifiDotView == null) {
            return;
        }
        boolean connected = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                NetworkInfo info = cm.getActiveNetworkInfo();
                connected = info != null && info.isConnected();
            }
        } catch (Exception ignored) {
            connected = false;
        }
        if (mWifiDotDrawable != null) {
            mWifiDotDrawable.setColor(connected ? COLOR_DOT_GREEN : COLOR_DOT_RED);
            mWifiDotView.invalidate();
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int dpFloat(float value) {
        return Math.max(1, Math.round(value * getResources().getDisplayMetrics().density));
    }

    /**
     * Crisp hardware-drawn Wi-Fi arcs icon (zero font-glyph fallback bugs on Fire OS 5).
     */
    private static final class WifiIconView extends View {
        private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mArcRect = new RectF();

        WifiIconView(Context context) {
            super(context);
            mStrokePaint.setColor(Color.WHITE);
            mStrokePaint.setStyle(Paint.Style.STROKE);
            mStrokePaint.setStrokeCap(Paint.Cap.ROUND);
            mFillPaint.setColor(Color.WHITE);
            mFillPaint.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float cx = w * 0.5f;
            float baseY = h * 0.86f;
            float stroke = Math.max(1.5f, h * 0.11f);
            mStrokePaint.setStrokeWidth(stroke);

            float r1 = h * 0.72f;
            mArcRect.set(cx - r1, baseY - r1, cx + r1, baseY + r1);
            canvas.drawArc(mArcRect, 225f, 90f, false, mStrokePaint);

            float r2 = h * 0.45f;
            mArcRect.set(cx - r2, baseY - r2, cx + r2, baseY + r2);
            canvas.drawArc(mArcRect, 225f, 90f, false, mStrokePaint);

            canvas.drawCircle(cx, baseY - stroke * 0.4f, stroke * 0.72f, mFillPaint);
        }
    }

    /**
     * Crisp hardware-drawn Settings gear icon (used in Header Settings Pill & Settings Tile).
     */
    private static final class GearIconView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GearIconView(Context context, int color) {
            super(context);
            mPaint.setColor(color);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float minDim = Math.min(w, h);
            float ringR = minDim * 0.27f;
            float innerTooth = minDim * 0.34f;
            float outerTooth = minDim * 0.45f;

            mPaint.setStrokeWidth(Math.max(1.6f, minDim * 0.12f));
            canvas.drawCircle(cx, cy, ringR, mPaint);

            mPaint.setStrokeWidth(Math.max(1.6f, minDim * 0.13f));
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4.0;
                float cos = (float) Math.cos(angle);
                float sin = (float) Math.sin(angle);
                canvas.drawLine(
                        cx + cos * innerTooth,
                        cy + sin * innerTooth,
                        cx + cos * outerTooth,
                        cy + sin * outerTooth,
                        mPaint);
            }
        }
    }

    /**
     * Crisp hardware-drawn Fire TV Home house icon (rounded roof + doorway — zero Unicode glyphs).
     */
    private static final class HomeIconView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mRoofPath = new Path();
        private final RectF mDoorRect = new RectF();

        HomeIconView(Context context, int color) {
            super(context);
            mPaint.setColor(color);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeCap(Paint.Cap.ROUND);
            mPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float minDim = Math.min(w, h);
            float stroke = Math.max(1.8f, minDim * 0.095f);
            mPaint.setStrokeWidth(stroke);

            // Roof chevron
            mRoofPath.reset();
            mRoofPath.moveTo(w * 0.14f, h * 0.48f);
            mRoofPath.lineTo(w * 0.50f, h * 0.16f);
            mRoofPath.lineTo(w * 0.86f, h * 0.48f);
            canvas.drawPath(mRoofPath, mPaint);

            // House walls + base
            mRoofPath.reset();
            mRoofPath.moveTo(w * 0.24f, h * 0.44f);
            mRoofPath.lineTo(w * 0.24f, h * 0.84f);
            mRoofPath.lineTo(w * 0.76f, h * 0.84f);
            mRoofPath.lineTo(w * 0.76f, h * 0.44f);
            canvas.drawPath(mRoofPath, mPaint);

            // Centered doorway arch
            mDoorRect.set(w * 0.42f, h * 0.58f, w * 0.58f, h * 0.84f);
            canvas.drawRoundRect(mDoorRect, minDim * 0.06f, minDim * 0.06f, mPaint);
        }
    }
}
