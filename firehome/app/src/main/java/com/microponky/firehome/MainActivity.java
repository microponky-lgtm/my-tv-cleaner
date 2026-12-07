package com.microponky.firehome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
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
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * FireGlass Home v0.9.0 — Zero-lag 60fps pure-Java Gathin-grade glass launcher
 * built for Amazon Fire TV Stick 2nd Gen (Fire OS 5.2.9.5 / API 22 / 1 GB RAM / Mali-450).
 */
public final class MainActivity extends Activity {

    private static final int GRID_COLUMNS = 6;
    private static final long CLOCK_REFRESH_MS = 15000L;
    private static final long FOCUS_ANIM_MS = 80L;
    private static final float TILE_FOCUS_SCALE = 1.06f;
    private static final float PILL_FOCUS_SCALE = 1.06f;
    private static final long SETTINGS_WATCHER_PAUSE_MS = 6000L;

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mBgExecutor = Executors.newSingleThreadExecutor();
    private final DecelerateInterpolator mDecelerate = new DecelerateInterpolator();

    private final SimpleDateFormat mTimeFormat = new SimpleDateFormat("h:mm a", Locale.getDefault());
    private final SimpleDateFormat mDateFormat = new SimpleDateFormat("EEEE d MMMM", Locale.getDefault());

    private ImageView mWallpaperView;
    private ScrollView mScrollView;
    private TextView mGreetingView;
    private TextView mClockView;
    private TextView mDateView;
    private View mWifiDotView;
    private TextView mFocusedTitleView;
    private LinearLayout mDockRow;
    private GridLayout mAllAppsGrid;

    // Pre-allocated zero-GC drawables & shared outline provider (0 allocations on D-pad movement)
    private GradientDrawable mTileBgDefault;
    private GradientDrawable mTileOverlayFocused;
    private GradientDrawable mPillBgUnfocused;
    private GradientDrawable mPillBgFocused;
    private GradientDrawable mWifiDotConnected;
    private GradientDrawable mWifiDotDisconnected;
    private ViewOutlineProvider mTileOutlineProvider;

    private String mLoadedWallpaperTheme = null;
    private View mFirstDockTile;
    private boolean mReceiversRegistered = false;

    private final Runnable mClockTicker = new Runnable() {
        @Override
        public void run() {
            updateClock();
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
            reloadAppsAsync();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        initSharedDrawables();
        buildUi();
        updateClock();
        updateWifiIndicator();
        loadWallpaperAsync(PrefsStore.getWallpaperTheme(this));
        reloadAppsAsync();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        overridePendingTransition(0, 0);
        // Explicitly opening FireGlass Home resumes the triple-safe READ_LOGS watcher
        HomeWatcherService.resumeAndStart(this);
        registerLiveReceivers();
        updateClock();
        updateWifiIndicator();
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
        // Never exit the home screen accidentally; return smoothly to the dock
        if (mScrollView != null) {
            mScrollView.smoothScrollTo(0, 0);
        }
        if (mFirstDockTile != null) {
            mFirstDockTile.requestFocus();
        }
    }

    private void initSharedDrawables() {
        final float tileRadiusPx = dp(14);
        mTileOutlineProvider = new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), tileRadiusPx);
            }
        };

        mTileBgDefault = createGlassDrawable(0x660D1529, 0x2EFFFFFF, dp(1), tileRadiusPx);
        mTileOverlayFocused = createGlassDrawable(0x00000000, 0xF5F0FAFF, dpFloat(2.5f), tileRadiusPx);

        float pillRadiusPx = dp(18);
        mPillBgUnfocused = createGlassDrawable(0x8A2778C6, 0x70BEE6FF, dp(1), pillRadiusPx);
        mPillBgFocused = createGlassDrawable(0xD43A96EC, 0xF5FFFFFF, dp(2), pillRadiusPx);

        mWifiDotConnected = new GradientDrawable();
        mWifiDotConnected.setShape(GradientDrawable.OVAL);
        mWifiDotConnected.setColor(0xFF34D399);

        mWifiDotDisconnected = new GradientDrawable();
        mWifiDotDisconnected.setShape(GradientDrawable.OVAL);
        mWifiDotDisconnected.setColor(0xFFF87171);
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
        FrameLayout root = new FrameLayout(this);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.setBackgroundResource(R.drawable.bg_obsidian);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // Layer 1: Single cached scenic 960x540 wallpaper, hardware-scaled (0 ms per D-pad press)
        mWallpaperView = new ImageView(this);
        mWallpaperView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        mWallpaperView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(mWallpaperView);

        // Layer 2: Smooth scrollable content column
        mScrollView = new ScrollView(this);
        mScrollView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        mScrollView.setVerticalScrollBarEnabled(false);
        mScrollView.setFillViewport(true);
        mScrollView.setSmoothScrollingEnabled(true);
        mScrollView.setClipChildren(false);
        mScrollView.setClipToPadding(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        content.setPadding(dp(44), dp(24), dp(44), dp(44));
        content.setClipChildren(false);
        content.setClipToPadding(false);

        // Top Header: GOOD EVENING + single-line "8:49 PM | MONDAY 7 DECEMBER" on left;
        // translucent sky-blue frosted glass Wi-Fi & Settings pills on right
        content.addView(buildHeaderRow());

        // Hero spacer showcasing the Twilight Lake & Pine Forest above the dock
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int heroSpacerHeight = Math.max(dp(96), (int) (dm.heightPixels * 0.25f));
        View heroSpacer = new View(this);
        heroSpacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                heroSpacerHeight));
        content.addView(heroSpacer);

        // Center-left large focused app title + subtle menu hint
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams titleRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        titleRowLp.bottomMargin = dp(12);
        titleRow.setLayoutParams(titleRowLp);

        mFocusedTitleView = new TextView(this);
        mFocusedTitleView.setText(getString(R.string.app_name));
        mFocusedTitleView.setTextColor(Color.WHITE);
        mFocusedTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f);
        mFocusedTitleView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        mFocusedTitleView.setSingleLine(true);
        mFocusedTitleView.setEllipsize(TextUtils.TruncateAt.END);
        mFocusedTitleView.setShadowLayer(8f, 0f, 2f, 0x80000000);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mFocusedTitleView.setLayoutParams(titleLp);
        titleRow.addView(mFocusedTitleView);

        TextView hintView = new TextView(this);
        hintView.setText(getString(R.string.dock_hint));
        hintView.setTextColor(0x88FFFFFF);
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        hintView.setPadding(dp(12), 0, dp(4), dp(5));
        hintView.setShadowLayer(4f, 0f, 1f, 0x66000000);
        titleRow.addView(hintView);

        content.addView(titleRow);

        // 6-column Frosted-Glass Dock Bar (26dp rounded capsule with specular top rim)
        FrameLayout dockContainer = new FrameLayout(this);
        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dockContainer.setLayoutParams(dockLp);
        dockContainer.setBackgroundResource(R.drawable.bg_dock);
        dockContainer.setPadding(dp(14), dp(14), dp(14), dp(14));
        dockContainer.setClipChildren(false);
        dockContainer.setClipToPadding(false);

        mDockRow = new LinearLayout(this);
        mDockRow.setOrientation(LinearLayout.HORIZONTAL);
        mDockRow.setGravity(Gravity.CENTER_VERTICAL);
        mDockRow.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        mDockRow.setClipChildren(false);
        mDockRow.setClipToPadding(false);
        dockContainer.addView(mDockRow);
        content.addView(dockContainer);

        // Below the Dock: All Apps section label + 6-column rounded-tile grid peeking cleanly
        TextView allAppsLabel = new TextView(this);
        allAppsLabel.setText(getString(R.string.section_all_apps));
        allAppsLabel.setTextColor(0x99FFFFFF);
        allAppsLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        allAppsLabel.setLetterSpacing(0.18f);
        allAppsLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        allAppsLabel.setShadowLayer(4f, 0f, 1f, 0x66000000);
        LinearLayout.LayoutParams allAppsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        allAppsLp.topMargin = dp(18);
        allAppsLp.bottomMargin = dp(10);
        allAppsLp.leftMargin = dp(4);
        allAppsLabel.setLayoutParams(allAppsLp);
        content.addView(allAppsLabel);

        mAllAppsGrid = new GridLayout(this);
        mAllAppsGrid.setColumnCount(GRID_COLUMNS);
        mAllAppsGrid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        mAllAppsGrid.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        mAllAppsGrid.setClipChildren(false);
        mAllAppsGrid.setClipToPadding(false);
        content.addView(mAllAppsGrid);

        mScrollView.addView(content);
        root.addView(mScrollView);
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

        // Left block: GOOD EVENING on top, single-line "8:49 PM | MONDAY 7 DECEMBER" below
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

        LinearLayout clockLine = new LinearLayout(this);
        clockLine.setOrientation(LinearLayout.HORIZONTAL);
        clockLine.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams clockLineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clockLineLp.topMargin = dp(2);
        clockLine.setLayoutParams(clockLineLp);

        mClockView = new TextView(this);
        mClockView.setTextColor(Color.WHITE);
        mClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f);
        mClockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mClockView.setSingleLine(true);
        mClockView.setShadowLayer(6f, 0f, 2f, 0x70000000);
        clockLine.addView(mClockView);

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
        clockLine.addView(divider);

        mDateView = new TextView(this);
        mDateView.setTextColor(0xE6FFFFFF);
        mDateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        mDateView.setLetterSpacing(0.08f);
        mDateView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mDateView.setSingleLine(true);
        mDateView.setShadowLayer(4f, 0f, 1f, 0x66000000);
        clockLine.addView(mDateView);

        leftCol.addView(clockLine);
        header.addView(leftCol);

        // Right block: Sleek translucent sky-blue frosted glass pills (Wi-Fi & Settings)
        LinearLayout rightRow = new LinearLayout(this);
        rightRow.setOrientation(LinearLayout.HORIZONTAL);
        rightRow.setGravity(Gravity.CENTER_VERTICAL);
        rightRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        rightRow.setClipChildren(false);
        rightRow.setClipToPadding(false);

        View wifiPill = buildStatusPill(true);
        LinearLayout.LayoutParams wifiLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(34));
        wifiLp.rightMargin = dp(10);
        wifiPill.setLayoutParams(wifiLp);
        rightRow.addView(wifiPill);

        View settingsPill = buildStatusPill(false);
        settingsPill.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(34)));
        rightRow.addView(settingsPill);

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
        pill.setBackground(mPillBgUnfocused);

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
            pill.addView(mWifiDotView);
        } else {
            GearIconView gearIcon = new GearIconView(this);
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
                v.setBackground(hasFocus ? mPillBgFocused : mPillBgUnfocused);
            }
        });

        pill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSystemSettings(isWifi);
            }
        });

        return pill;
    }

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
        mDockRow.removeAllViews();
        mAllAppsGrid.removeAllViews();
        mFirstDockTile = null;

        int dockTileHeightPx = dp(82);
        int dockCount = loaded.dockApps.size();
        for (int i = 0; i < dockCount; i++) {
            AppEntry entry = loaded.dockApps.get(i);
            View tile = createTileView(entry, true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dockTileHeightPx, 1f);
            lp.leftMargin = dp(6);
            lp.rightMargin = dp(6);
            tile.setLayoutParams(lp);
            mDockRow.addView(tile);
            if (i == 0) {
                mFirstDockTile = tile;
            }
        }

        // Compute clean 6-column tile width matching 16:9 TV banners
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int usableWidthPx = dm.widthPixels - dp(88);
        int tileMarginPx = dp(7);
        int tileWidthPx = Math.max(dp(104), (usableWidthPx - (GRID_COLUMNS * 2 * tileMarginPx)) / GRID_COLUMNS);
        int tileHeightPx = dp(82);

        int gridCount = loaded.gridApps.size();
        for (int i = 0; i < gridCount; i++) {
            AppEntry entry = loaded.gridApps.get(i);
            View tile = createTileView(entry, false);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = tileWidthPx;
            glp.height = tileHeightPx;
            glp.setMargins(tileMarginPx, tileMarginPx, tileMarginPx, tileMarginPx);
            tile.setLayoutParams(glp);
            mAllAppsGrid.addView(tile);
        }

        // Default focus onto the first dock tile on startup
        if (mFirstDockTile != null) {
            AppEntry first = loaded.dockApps.get(0);
            updateFocusedHero(first);
            mFirstDockTile.requestFocus();
        } else if (mAllAppsGrid.getChildCount() > 0) {
            mAllAppsGrid.getChildAt(0).requestFocus();
        }
    }

    private View createTileView(final AppEntry entry, final boolean isDock) {
        final FrameLayout card = new FrameLayout(this);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackground(mTileBgDefault);
        // Hardware-accelerated 14dp rounded clipping (API 21+, zero square banner overflow)
        card.setOutlineProvider(mTileOutlineProvider);
        card.setClipToOutline(true);

        if (entry.type == AppEntry.TYPE_FIRE_TV_HOME) {
            card.addView(buildSpecialTileContent("\u2302", entry.label, 0xFFF59E0B));
        } else if (entry.type == AppEntry.TYPE_SETTINGS) {
            card.addView(buildSpecialTileContent("\u2699", entry.label, 0xFF94A3B8));
        } else if (entry.icon != null && entry.isBanner) {
            ImageView iv = new ImageView(this);
            iv.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.icon);
            card.addView(iv);
        } else {
            LinearLayout inner = new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            inner.setGravity(Gravity.CENTER);
            inner.setPadding(dp(8), dp(6), dp(8), dp(6));
            inner.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            if (entry.icon != null) {
                ImageView iv = new ImageView(this);
                int iconSize = dp(isDock ? 42 : 38);
                iv.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageDrawable(entry.icon);
                inner.addView(iv);
            }

            TextView name = new TextView(this);
            name.setText(entry.label);
            name.setTextColor(0xE6FFFFFF);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            nameLp.topMargin = dp(5);
            name.setLayoutParams(nameLp);
            inner.addView(name);

            card.addView(inner);
        }

        // Crisp 2.5dp bright white/ice focus border overlay — keeps banners razor-sharp, 0 allocations
        final View focusOverlay = new View(this);
        focusOverlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        focusOverlay.setBackground(mTileOverlayFocused);
        focusOverlay.setVisibility(View.INVISIBLE);
        card.addView(focusOverlay);

        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                animateScale(v, hasFocus ? TILE_FOCUS_SCALE : 1.0f);
                focusOverlay.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE);
                if (hasFocus) {
                    updateFocusedHero(entry);
                }
            }
        });

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchEntry(entry);
            }
        });

        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showTileMenuDialog(entry, isDock);
                return true;
            }
        });

        card.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_MENU && event.getAction() == KeyEvent.ACTION_UP) {
                    showTileMenuDialog(entry, isDock);
                    return true;
                }
                return false;
            }
        });

        return card;
    }

    private LinearLayout buildSpecialTileContent(String glyph, String title, int tint) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(8), dp(6), dp(8), dp(6));
        box.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        TextView iconText = new TextView(this);
        iconText.setText(glyph);
        iconText.setTextColor(tint);
        iconText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
        iconText.setGravity(Gravity.CENTER);
        box.addView(iconText);

        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(0xE6FFFFFF);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(3);
        label.setLayoutParams(lp);
        box.addView(label);

        return box;
    }

    private void launchEntry(AppEntry entry) {
        if (entry.type == AppEntry.TYPE_FIRE_TV_HOME) {
            // Instant escape hatch: permanently pause READ_LOGS watcher and open stock Fire TV Home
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

    private void showTileMenuDialog(final AppEntry entry, final boolean isDock) {
        final List<String> actions = new ArrayList<>();
        final List<Integer> actionIds = new ArrayList<>();

        if (!entry.isSpecialTile()) {
            if (isDock) {
                actions.add(getString(R.string.action_unpin));
                actionIds.add(1);
            } else {
                actions.add(getString(R.string.action_pin));
                actionIds.add(2);
            }
            actions.add(getString(R.string.action_hide));
            actionIds.add(3);
            actions.add(getString(R.string.action_app_info));
            actionIds.add(4);
        }

        Set<String> hidden = PrefsStore.getHiddenPackages(this);
        if (!hidden.isEmpty()) {
            actions.add(getString(R.string.action_show_hidden));
            actionIds.add(5);
        }

        actions.add(getString(R.string.action_wallpaper));
        actionIds.add(6);

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(entry.label)
                .setItems(actions.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int id = actionIds.get(which);
                        if (id == 1) {
                            List<String> pinned = PrefsStore.getPinnedPackages(MainActivity.this);
                            pinned.remove(entry.packageName);
                            PrefsStore.savePinnedPackages(MainActivity.this, pinned);
                            reloadAppsAsync();
                        } else if (id == 2) {
                            List<String> pinned = PrefsStore.getPinnedPackages(MainActivity.this);
                            if (pinned.size() >= PrefsStore.MAX_DOCK_APPS) {
                                Toast.makeText(MainActivity.this, R.string.toast_dock_full, Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (!pinned.contains(entry.packageName)) {
                                pinned.add(entry.packageName);
                                PrefsStore.savePinnedPackages(MainActivity.this, pinned);
                                reloadAppsAsync();
                            }
                        } else if (id == 3) {
                            Set<String> hiddenSet = PrefsStore.getHiddenPackages(MainActivity.this);
                            hiddenSet.add(entry.packageName);
                            PrefsStore.saveHiddenPackages(MainActivity.this, hiddenSet);
                            List<String> pinned = PrefsStore.getPinnedPackages(MainActivity.this);
                            if (pinned.remove(entry.packageName)) {
                                PrefsStore.savePinnedPackages(MainActivity.this, pinned);
                            }
                            reloadAppsAsync();
                        } else if (id == 4) {
                            HomeWatcherService.pauseTemporarily(MainActivity.this, SETTINGS_WATCHER_PAUSE_MS);
                            Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            info.setData(Uri.parse("package:" + entry.packageName));
                            tryStartActivity(info);
                        } else if (id == 5) {
                            Set<String> hiddenSet = PrefsStore.getHiddenPackages(MainActivity.this);
                            hiddenSet.clear();
                            PrefsStore.saveHiddenPackages(MainActivity.this, hiddenSet);
                            reloadAppsAsync();
                        } else if (id == 6) {
                            showWallpaperPickerDialog();
                        }
                    }
                })
                .show();
    }

    private void showWallpaperPickerDialog() {
        final String[] themes = new String[] {
                PrefsStore.THEME_TWILIGHT_LAKE,
                PrefsStore.THEME_AURORA_NIGHT,
                PrefsStore.THEME_OBSIDIAN
        };
        final String[] labels = new String[] {
                getString(R.string.theme_twilight_lake),
                getString(R.string.theme_aurora_night),
                getString(R.string.theme_obsidian)
        };
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.action_wallpaper)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String chosen = themes[which];
                        PrefsStore.saveWallpaperTheme(MainActivity.this, chosen);
                        loadWallpaperAsync(chosen);
                    }
                })
                .show();
    }

    /**
     * Opens Fire OS System Settings or Wi-Fi Settings safely by temporarily pausing
     * HomeWatcherService (6000ms) BEFORE launch so com.amazon.tv.launcher HUD transitions
     * never bounce back to FireGlass Home.
     */
    private void openSystemSettings(boolean isWifi) {
        HomeWatcherService.pauseTemporarily(this, SETTINGS_WATCHER_PAUSE_MS);

        if (isWifi) {
            if (tryStartActivity(new Intent(Settings.ACTION_WIFI_SETTINGS))) {
                return;
            }
            if (tryStartActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS))) {
                return;
            }
        }

        // Settings launch fallback chain tuned for Fire OS 5 (API 22) + Android TV
        if (tryStartActivity(new Intent(Settings.ACTION_SETTINGS))) {
            return;
        }
        Intent amazonSettingsLaunch = null;
        try {
            amazonSettingsLaunch = getPackageManager().getLaunchIntentForPackage("com.amazon.tv.settings");
        } catch (Exception ignored) {
        }
        if (tryStartActivity(amazonSettingsLaunch)) {
            return;
        }
        Intent hudIntent = new Intent();
        hudIntent.setComponent(new ComponentName(
                "com.amazon.tv.settings",
                "com.amazon.tv.settings.hud.HudActivity"));
        if (tryStartActivity(hudIntent)) {
            return;
        }
        Intent allAppsSettings = new Intent();
        allAppsSettings.setComponent(new ComponentName(
                "com.amazon.tv.settings",
                "com.amazon.tv.settings.tv.AllApplicationsSettingsActivity"));
        if (tryStartActivity(allAppsSettings)) {
            return;
        }
        if (tryStartActivity(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))) {
            return;
        }
        Toast.makeText(this, R.string.toast_launch_failed, Toast.LENGTH_SHORT).show();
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

    private void updateFocusedHero(AppEntry entry) {
        if (mFocusedTitleView != null && entry != null) {
            mFocusedTitleView.setText(entry.label);
        }
    }

    private GradientDrawable createGlassDrawable(int fillColor, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusPx);
        gd.setStroke(strokePx, strokeColor);
        return gd;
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
        mClockView.setText(mTimeFormat.format(now).toUpperCase(Locale.getDefault()));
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
        mWifiDotView.setBackground(connected ? mWifiDotConnected : mWifiDotDisconnected);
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

            // Outer arc
            float r1 = h * 0.72f;
            mArcRect.set(cx - r1, baseY - r1, cx + r1, baseY + r1);
            canvas.drawArc(mArcRect, 225f, 90f, false, mStrokePaint);

            // Middle arc
            float r2 = h * 0.45f;
            mArcRect.set(cx - r2, baseY - r2, cx + r2, baseY + r2);
            canvas.drawArc(mArcRect, 225f, 90f, false, mStrokePaint);

            // Bottom dot
            canvas.drawCircle(cx, baseY - stroke * 0.4f, stroke * 0.72f, mFillPaint);
        }
    }

    /**
     * Crisp hardware-drawn Settings gear icon (zero unicode glyph inconsistencies on Fire OS 5).
     */
    private static final class GearIconView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GearIconView(Context context) {
            super(context);
            mPaint.setColor(Color.WHITE);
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

            mPaint.setStrokeWidth(Math.max(1.6f, minDim * 0.13f));
            canvas.drawCircle(cx, cy, ringR, mPaint);

            mPaint.setStrokeWidth(Math.max(1.6f, minDim * 0.14f));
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
}
