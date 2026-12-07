package com.microponky.firehome;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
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
 * FireGlass Home — Ultra-light (< 60 KB) pure-Java Apple-TV / Gathin-style clean glass launcher
 * built for Amazon Fire TV Stick 2nd Gen (Fire OS 5.2.9.5 / Android 5.1.1 / API 22 / 1 GB RAM).
 */
public final class MainActivity extends Activity {

    private static final int GRID_COLUMNS = 5;
    private static final long CLOCK_REFRESH_MS = 15000L;

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mBgExecutor = Executors.newSingleThreadExecutor();
    private final DecelerateInterpolator mDecelerate = new DecelerateInterpolator();

    private final SimpleDateFormat mTimeFormat = new SimpleDateFormat("h:mm a", Locale.getDefault());
    private final SimpleDateFormat mDateFormat = new SimpleDateFormat("EEEE d MMMM", Locale.getDefault());

    private View mAmbientGlowView;
    private ScrollView mScrollView;
    private TextView mGreetingView;
    private TextView mClockView;
    private TextView mMetaView;
    private View mWifiDotView;
    private TextView mFocusedTitleView;
    private LinearLayout mDockRow;
    private GridLayout mAllAppsGrid;

    private int mCurrentAccentColor = 0xFF3B82F6;
    private ValueAnimator mGlowAnimator;
    private View mFirstDockTile;
    private boolean mReceiversRegistered = false;

    private final Runnable mClockTicker = new Runnable() {
        @Override
        public void run() {
            updateClockAndStorage();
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
                updateClockAndStorage();
            }
        }
    };

    private final BroadcastReceiver mPackageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reloadAppsAsync();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        updateClockAndStorage();
        updateWifiIndicator();
        applyAmbientGlow(mCurrentAccentColor, false);
        reloadAppsAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Explicitly opening FireGlass Home resumes the triple-safe READ_LOGS watcher
        HomeWatcherService.resumeAndStart(this);
        registerLiveReceivers();
        updateClockAndStorage();
        updateWifiIndicator();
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
        if (mGlowAnimator != null) {
            mGlowAnimator.cancel();
        }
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
            registerReceiver(mSystemReceiver, sysFilter);

            IntentFilter pkgFilter = new IntentFilter();
            pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
            pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
            pkgFilter.addAction(Intent.ACTION_PACKAGE_REPLACED);
            pkgFilter.addDataScheme("package");
            registerReceiver(mPackageReceiver, pkgFilter);
            mReceiversRegistered = true;
        } catch (Exception ignored) {
            // Safe fallback if registration fails
        }
    }

    private void unregisterLiveReceivers() {
        if (!mReceiversRegistered) {
            return;
        }
        try {
            unregisterReceiver(mSystemReceiver);
            unregisterReceiver(mPackageReceiver);
        } catch (Exception ignored) {
        }
        mReceiversRegistered = false;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.setBackgroundResource(R.drawable.bg_obsidian);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // Layer 1: Soft radial ambient color glow at the top that cross-fades per focused app
        mAmbientGlowView = new View(this);
        FrameLayout.LayoutParams glowLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(360));
        glowLp.gravity = Gravity.TOP;
        mAmbientGlowView.setLayoutParams(glowLp);
        root.addView(mAmbientGlowView);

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
        content.setPadding(dp(48), dp(28), dp(48), dp(48));
        content.setClipChildren(false);
        content.setClipToPadding(false);

        // Top Header: Greeting + Clock + Date/Storage on left; Wi-Fi + Settings pills on right
        content.addView(buildHeaderRow());

        // Hero spacer pushing focused title & frosted-glass dock into Gathin's signature position
        View heroSpacer = new View(this);
        heroSpacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(96)));
        content.addView(heroSpacer);

        // Center-left large focused app title + subtle menu hint
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams titleRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        titleRowLp.bottomMargin = dp(14);
        titleRow.setLayoutParams(titleRowLp);

        mFocusedTitleView = new TextView(this);
        mFocusedTitleView.setText(getString(R.string.app_name));
        mFocusedTitleView.setTextColor(Color.WHITE);
        mFocusedTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f);
        mFocusedTitleView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        mFocusedTitleView.setSingleLine(true);
        mFocusedTitleView.setEllipsize(TextUtils.TruncateAt.END);
        mFocusedTitleView.setShadowLayer(8f, 0f, 2f, 0x66000000);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mFocusedTitleView.setLayoutParams(titleLp);
        titleRow.addView(mFocusedTitleView);

        TextView hintView = new TextView(this);
        hintView.setText(getString(R.string.dock_hint));
        hintView.setTextColor(0x66FFFFFF);
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        hintView.setPadding(dp(12), 0, dp(4), dp(6));
        titleRow.addView(hintView);

        content.addView(titleRow);

        // Frosted-Glass Dock Bar holding top 6 pinned apps
        FrameLayout dockContainer = new FrameLayout(this);
        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dockContainer.setLayoutParams(dockLp);
        dockContainer.setBackgroundResource(R.drawable.bg_dock);
        dockContainer.setPadding(dp(16), dp(16), dp(16), dp(16));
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

        // Below the Dock: All Apps section label + 5-column rounded-tile grid peeking below
        TextView allAppsLabel = new TextView(this);
        allAppsLabel.setText(getString(R.string.section_all_apps));
        allAppsLabel.setTextColor(0x73FFFFFF);
        allAppsLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        allAppsLabel.setLetterSpacing(0.18f);
        allAppsLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams allAppsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        allAppsLp.topMargin = dp(26);
        allAppsLp.bottomMargin = dp(12);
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

        // Left block: Greeting, Clock, Date + Storage
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mGreetingView = new TextView(this);
        mGreetingView.setTextColor(0x99FFFFFF);
        mGreetingView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        mGreetingView.setLetterSpacing(0.18f);
        mGreetingView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        leftCol.addView(mGreetingView);

        mClockView = new TextView(this);
        mClockView.setTextColor(Color.WHITE);
        mClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 36f);
        mClockView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        LinearLayout.LayoutParams clockLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clockLp.topMargin = dp(2);
        mClockView.setLayoutParams(clockLp);
        leftCol.addView(mClockView);

        mMetaView = new TextView(this);
        mMetaView.setTextColor(0xB3FFFFFF);
        mMetaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        mMetaView.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = dp(2);
        mMetaView.setLayoutParams(metaLp);
        leftCol.addView(mMetaView);

        header.addView(leftCol);

        // Right block: ONLY two sleek frosted-glass pills (Wi-Fi & Settings)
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
                dp(36));
        wifiLp.rightMargin = dp(12);
        wifiPill.setLayoutParams(wifiLp);
        rightRow.addView(wifiPill);

        View settingsPill = buildStatusPill(false);
        settingsPill.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(36)));
        rightRow.addView(settingsPill);

        header.addView(rightRow);
        return header;
    }

    private View buildStatusPill(final boolean isWifi) {
        final LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(16), 0, dp(18), 0);
        pill.setFocusable(true);
        pill.setClickable(true);
        pill.setBackground(createGlassDrawable(0x2B141B30, 0x28FFFFFF, 1, 18));

        if (isWifi) {
            mWifiDotView = new View(this);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
            dotLp.rightMargin = dp(8);
            mWifiDotView.setLayoutParams(dotLp);
            pill.addView(mWifiDotView);
        } else {
            TextView gear = new TextView(this);
            gear.setText("\u2699");
            gear.setTextColor(0xD9FFFFFF);
            gear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            LinearLayout.LayoutParams gearLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            gearLp.rightMargin = dp(7);
            gear.setLayoutParams(gearLp);
            pill.addView(gear);
        }

        TextView label = new TextView(this);
        label.setText(isWifi ? R.string.pill_wifi : R.string.pill_settings);
        label.setTextColor(0xE6FFFFFF);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pill.addView(label);

        pill.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                animateScale(v, hasFocus ? 1.08f : 1.0f);
                v.setElevation(hasFocus ? dp(8) : 0f);
                v.setBackground(createGlassDrawable(
                        hasFocus ? 0x4D233054 : 0x2B141B30,
                        hasFocus ? 0xE6FFFFFF : 0x28FFFFFF,
                        hasFocus ? 2 : 1,
                        18));
            }
        });

        pill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isWifi) {
                    openSystemSettings(Settings.ACTION_WIFI_SETTINGS);
                } else {
                    openSystemSettings(Settings.ACTION_SETTINGS);
                }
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

        int dockCount = loaded.dockApps.size();
        for (int i = 0; i < dockCount; i++) {
            AppEntry entry = loaded.dockApps.get(i);
            View tile = createTileView(entry, true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(90), 1f);
            lp.leftMargin = dp(6);
            lp.rightMargin = dp(6);
            tile.setLayoutParams(lp);
            mDockRow.addView(tile);
            if (i == 0) {
                mFirstDockTile = tile;
            }
        }

        // Compute clean 5-column tile width based on logical screen width
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int usableWidthPx = dm.widthPixels - dp(96);
        int tileMarginPx = dp(8);
        int tileWidthPx = Math.max(dp(120), (usableWidthPx - (GRID_COLUMNS * 2 * tileMarginPx)) / GRID_COLUMNS);
        int tileHeightPx = dp(90);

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
            updateFocusedHero(first, false);
            mFirstDockTile.requestFocus();
        } else if (mAllAppsGrid.getChildCount() > 0) {
            mAllAppsGrid.getChildAt(0).requestFocus();
        }
    }

    private View createTileView(final AppEntry entry, final boolean isDock) {
        final FrameLayout card = new FrameLayout(this);
        card.setFocusable(true);
        card.setClickable(true);
        card.setClipChildren(true);
        card.setClipToPadding(true);
        card.setBackground(createTileBackground(entry, false));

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
            iv.setPadding(dp(2), dp(2), dp(2), dp(2));
            card.addView(iv);
        } else {
            LinearLayout inner = new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            inner.setGravity(Gravity.CENTER);
            inner.setPadding(dp(10), dp(8), dp(10), dp(8));
            inner.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            if (entry.icon != null) {
                ImageView iv = new ImageView(this);
                int iconSize = dp(isDock ? 46 : 42);
                iv.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageDrawable(entry.icon);
                inner.addView(iv);
            }

            TextView name = new TextView(this);
            name.setText(entry.label);
            name.setTextColor(0xD9FFFFFF);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            nameLp.topMargin = dp(6);
            name.setLayoutParams(nameLp);
            inner.addView(name);

            card.addView(inner);
        }

        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                animateScale(v, hasFocus ? 1.12f : 1.0f);
                v.setElevation(hasFocus ? dp(14) : 0f);
                v.setBackground(createTileBackground(entry, hasFocus));
                if (hasFocus) {
                    updateFocusedHero(entry, true);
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
        box.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        TextView iconText = new TextView(this);
        iconText.setText(glyph);
        iconText.setTextColor(tint);
        iconText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f);
        iconText.setGravity(Gravity.CENTER);
        box.addView(iconText);

        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(0xE6FFFFFF);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        label.setLayoutParams(lp);
        box.addView(label);

        return box;
    }

    private void launchEntry(AppEntry entry) {
        if (entry.type == AppEntry.TYPE_FIRE_TV_HOME) {
            // Instant escape hatch: pause READ_LOGS watcher and open stock Fire TV Home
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
            openSystemSettings(Settings.ACTION_SETTINGS);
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

        if (actions.isEmpty()) {
            return;
        }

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
                            try {
                                Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                                info.setData(Uri.parse("package:" + entry.packageName));
                                info.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(info);
                            } catch (Exception ignored) {
                            }
                        } else if (id == 5) {
                            Set<String> hiddenSet = PrefsStore.getHiddenPackages(MainActivity.this);
                            hiddenSet.clear();
                            PrefsStore.saveHiddenPackages(MainActivity.this, hiddenSet);
                            reloadAppsAsync();
                        }
                    }
                })
                .show();
    }

    private void openSystemSettings(String action) {
        try {
            Intent intent = new Intent(action);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            if (!Settings.ACTION_SETTINGS.equals(action)) {
                openSystemSettings(Settings.ACTION_SETTINGS);
            }
        }
    }

    private void updateFocusedHero(AppEntry entry, boolean animate) {
        if (mFocusedTitleView != null) {
            mFocusedTitleView.setText(entry.label);
        }
        applyAmbientGlow(entry.accentColor, animate);
    }

    private void applyAmbientGlow(int targetColor, boolean animate) {
        if (mAmbientGlowView == null) {
            return;
        }
        if (mGlowAnimator != null) {
            mGlowAnimator.cancel();
        }
        if (!animate || targetColor == mCurrentAccentColor) {
            mCurrentAccentColor = targetColor;
            setRadialGlowColor(targetColor);
            return;
        }
        final int startColor = mCurrentAccentColor;
        mCurrentAccentColor = targetColor;
        mGlowAnimator = ValueAnimator.ofObject(new ArgbEvaluator(), startColor, targetColor);
        mGlowAnimator.setDuration(360L);
        mGlowAnimator.setInterpolator(mDecelerate);
        mGlowAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                setRadialGlowColor((Integer) animation.getAnimatedValue());
            }
        });
        mGlowAnimator.start();
    }

    private void setRadialGlowColor(int accentRgb) {
        int r = Color.red(accentRgb);
        int g = Color.green(accentRgb);
        int b = Color.blue(accentRgb);
        int center = Color.argb(92, r, g, b);
        int mid = Color.argb(34, r, g, b);
        int edge = Color.argb(0, r, g, b);

        GradientDrawable gd = new GradientDrawable();
        gd.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        gd.setGradientCenter(0.32f, 0.0f);
        gd.setGradientRadius(dp(440));
        gd.setColors(new int[] {center, mid, edge});
        mAmbientGlowView.setBackground(gd);
    }

    private GradientDrawable createTileBackground(AppEntry entry, boolean focused) {
        int r = Color.red(entry.accentColor);
        int g = Color.green(entry.accentColor);
        int b = Color.blue(entry.accentColor);

        int fill = focused
                ? Color.argb(82, Math.min(255, r / 3 + 22), Math.min(255, g / 3 + 26), Math.min(255, b / 3 + 42))
                : Color.argb(64, 20, 27, 46);
        int stroke = focused ? 0xE6FFFFFF : 0x22FFFFFF;
        return createGlassDrawable(fill, stroke, focused ? 2 : 1, 16);
    }

    private GradientDrawable createGlassDrawable(int fillColor, int strokeColor, int strokeDp, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(strokeDp), strokeColor);
        return gd;
    }

    private void animateScale(View v, float targetScale) {
        ObjectAnimator sx = ObjectAnimator.ofFloat(v, View.SCALE_X, targetScale);
        ObjectAnimator sy = ObjectAnimator.ofFloat(v, View.SCALE_Y, targetScale);
        sx.setDuration(150L);
        sy.setDuration(150L);
        sx.setInterpolator(mDecelerate);
        sy.setInterpolator(mDecelerate);
        sx.start();
        sy.start();
    }

    private void updateClockAndStorage() {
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

        String dateStr = mDateFormat.format(now).toUpperCase(Locale.getDefault());
        String freeStr = formatFreeDataStorage();
        mMetaView.setText(dateStr + "  \u2022  " + freeStr);
    }

    private String formatFreeDataStorage() {
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            long availBytes = stat.getAvailableBytes();
            double gb = availBytes / (1024.0 * 1024.0 * 1024.0);
            if (gb >= 1.0) {
                return String.format(Locale.US, "%.1f GB FREE", gb);
            }
            long mb = availBytes / (1024L * 1024L);
            return mb + " MB FREE";
        } catch (Exception e) {
            return "STORAGE OK";
        }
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
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(connected ? 0xFF34D399 : 0xFFF87171);
        mWifiDotView.setBackground(dot);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
