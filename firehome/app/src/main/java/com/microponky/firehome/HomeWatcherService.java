package com.microponky.firehome;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.TranslateAnimation;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.Animation;
import android.view.animation.AlphaAnimation;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * FireGlass Home v1.2.0 — 3-Layer Zero-Delay, Zero-Flash Home Watcher Service
 * engineered for Fire OS 5.2.9.5 (API 22 / 196 MB free RAM) through Android 14 (API 34).
 *
 * Layer 1 (LMK Immunity): Runs as a silent foreground service (startForeground(1001, ...))
 *   with Notification.PRIORITY_MIN (guarded NotificationChannel on API 26+, plain Builder on API 22).
 * Layer 2 (Fastest Dual-Trigger Detection):
 *   - Primary (READ_LOGS granted): flushes `logcat -b system -c`, then streams
 *     `logcat -b system -v brief ActivityManager:I *:S` on a daemon thread, matching `START u0`
 *     with `android.intent.category.HOME` or `com.amazon.tv.launcher` while strictly whitelisting
 *     Settings / settings / Hud / com.amazon.tv.settings.
 *   - Secondary instant trigger: ACTION_CLOSE_SYSTEM_DIALOGS (reason="homekey").
 *   - Fallback (READ_LOGS not granted): 200ms UsageStatsManager.queryEvents() polling on a daemon
 *     thread checking MOVE_TO_FOREGROUND for com.amazon.tv.launcher.
 * Layer 3 (Instant <150ms Branded Zero-Flash Glass Curtain):
 *   - Immediately attaches a fullscreen non-focusable, non-touchable obsidian-indigo gradient
 *     curtain with a centered frosted glass "FireGlass Home" pill via WindowManager
 *     (TYPE_APPLICATION_OVERLAY on API 26+, TYPE_SYSTEM_ALERT on API 22) with a guaranteed
 *     6000 ms failsafe timeout and instant dismissCurtain() from MainActivity.
 *   - Launches MainActivity immediately via PendingIntent.send() with AlarmManager.setExact fallback.
 */
public final class HomeWatcherService extends Service {

    private static final int FOREGROUND_NOTIF_ID = 1001;
    private static final String CHANNEL_ID = "fireglass_home_watcher";
    private static final String CHANNEL_NAME = "FireGlass Home Watcher";

    private static final long DEBOUNCE_MS = 400L;
    private static final long CURTAIN_FAILSAFE_MS = 7500L;
    private static final long USAGE_POLL_INTERVAL_MS = 200L;
    private static final int REQ_CODE_HOME = 1001;

    private static final String TARGET_STOCK_LAUNCHER = AppRepository.PKG_FIRE_TV_LAUNCHER;
    private static final String CATEGORY_HOME_TOKEN = "android.intent.category.HOME";
    private static final String START_ACTIVITY_TOKEN = "START u0";
    private static final String EXTRA_REASON = "reason";
    private static final String REASON_HOME_KEY = "homekey";

    private static final Handler sMainHandler = new Handler(Looper.getMainLooper());
    private static final Object sCurtainLock = new Object();
    private static WindowManager sCurtainWindowManager = null;
    private static View sCurtainView = null;
    private static Runnable sPendingRetryEarly = null;
    private static Runnable sPendingRetryPostLock = null;

    private static final Runnable sCurtainFailsafe = new Runnable() {
        @Override
        public void run() {
            removeCurtainOnMainThread();
        }
    };

    private static volatile boolean sPaused = false;
    private static volatile long sTempPauseUntilElapsedMs = 0L;

    private final Object mTriggerLock = new Object();
    private long mLastTriggerElapsedMs = 0L;

    private volatile boolean mRunning = false;
    private volatile Process mLogcatProcess;
    private Thread mWatcherThread;
    private boolean mHomeKeyReceiverRegistered = false;
    private boolean mForegroundStarted = false;

    /**
     * Secondary instant trigger: intercepts Home button press via ACTION_CLOSE_SYSTEM_DIALOGS.
     */
    private final BroadcastReceiver mHomeKeyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) {
                return;
            }
            if (!Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(intent.getAction())) {
                return;
            }
            String reason = intent.getStringExtra(EXTRA_REASON);
            if (REASON_HOME_KEY.equals(reason)) {
                triggerInstantHomeReturn();
            }
        }
    };

    public static boolean hasReadLogsPermission(Context context) {
        try {
            return context.checkCallingOrSelfPermission(Manifest.permission.READ_LOGS)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Permanently pauses the watcher until the user opens FireGlass Home again.
     * Used by the Fire TV Home escape-hatch tile.
     */
    public static void pauseWatcher(Context context) {
        sPaused = true;
        PrefsStore.setWatcherPaused(context, true);
        dismissCurtain();
    }

    /**
     * Temporarily ignores Home/launcher events for durationMs without stopping the watcher.
     * Used when opening Fire OS Settings / Wi-Fi / App Info (1500 ms) so Settings opens smoothly
     * while pressing Home even 2 seconds later immediately returns to FireGlass Home.
     */
    public static void pauseTemporarily(Context context, long durationMs) {
        if (durationMs <= 0L) {
            return;
        }
        long until = SystemClock.elapsedRealtime() + durationMs;
        if (until > sTempPauseUntilElapsedMs) {
            sTempPauseUntilElapsedMs = until;
        }
    }

    public static void startServiceCompat(Context context) {
        if (context == null) {
            return;
        }
        try {
            Context appCtx = context.getApplicationContext();
            Intent svc = new Intent(appCtx, HomeWatcherService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                appCtx.startForegroundService(svc);
            } else {
                appCtx.startService(svc);
            }
        } catch (Exception ignored) {
            // Never crash on background start restrictions
        }
    }

    public static void resumeAndStart(Context context) {
        sPaused = false;
        sTempPauseUntilElapsedMs = 0L;
        PrefsStore.setWatcherPaused(context, false);
        startServiceCompat(context);
    }

    /**
     * Immediately removes the obsidian-indigo branded glass curtain overlay.
     * Called from MainActivity.onResume() and MainActivity.onNewIntent(),
     * as well as the guaranteed 6000 ms failsafe timeout.
     */
    public static void dismissCurtain() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            removeCurtainOnMainThread();
        } else {
            sMainHandler.post(new Runnable() {
                @Override
                public void run() {
                    removeCurtainOnMainThread();
                }
            });
        }
    }

    public static void showBootCurtain(final Context context) {
        showCurtain(context);
    }

    private static void showCurtain(final Context context) {
        final Context appCtx = context.getApplicationContext();
        Runnable showTask = new Runnable() {
            @Override
            public void run() {
                attachCurtainOnMainThread(appCtx);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            showTask.run();
        } else {
            sMainHandler.post(showTask);
        }
    }

    @SuppressWarnings("deprecation")
    private static void attachCurtainOnMainThread(Context appCtx) {
        synchronized (sCurtainLock) {
            sMainHandler.removeCallbacks(sCurtainFailsafe);
            if (sPendingRetryEarly != null) {
                sMainHandler.removeCallbacks(sPendingRetryEarly);
                sPendingRetryEarly = null;
            }
            if (sPendingRetryPostLock != null) {
                sMainHandler.removeCallbacks(sPendingRetryPostLock);
                sPendingRetryPostLock = null;
            }
            if (sCurtainView != null) {
                sMainHandler.postDelayed(sCurtainFailsafe, CURTAIN_FAILSAFE_MS);
                return;
            }
            try {
                WindowManager wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
                if (wm == null) {
                    return;
                }

                float density = appCtx.getResources().getDisplayMetrics().density;
                int dp1 = Math.max(1, Math.round(1f * density));
                int dp8 = Math.round(8f * density);
                int dp10 = Math.round(10f * density);
                int dp12 = Math.round(12f * density);
                int dp24 = Math.round(24f * density);
                int dp26 = Math.round(26f * density);

                // 100% OPAQUE obsidian-midnight backdrop — blocks 100% of Amazon ad bleed-through
                FrameLayout curtain = new FrameLayout(appCtx);
                GradientDrawable bg = new GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        new int[] {0xFF0B132B, 0xFF070B1A, 0xFF03050D});
                curtain.setBackground(bg);

                // Minimal, clean Apple-TV-style centered typography (zero boxy button look)
                LinearLayout centerBox = new LinearLayout(appCtx);
                centerBox.setOrientation(LinearLayout.VERTICAL);
                centerBox.setGravity(Gravity.CENTER_HORIZONTAL);

                TextView brandLabel = new TextView(appCtx);
                brandLabel.setText("FireGlass");
                brandLabel.setTextColor(0xF0FFFFFF);
                brandLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
                brandLabel.setLetterSpacing(0.14f);
                brandLabel.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
                brandLabel.setSingleLine(true);
                centerBox.addView(brandLabel);

                TextView subLabel = new TextView(appCtx);
                subLabel.setText("HOME");
                subLabel.setTextColor(0x7093C5FD);
                subLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                subLabel.setLetterSpacing(0.32f);
                subLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                subLabel.setSingleLine(true);
                LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                subLp.topMargin = dp8;
                subLabel.setLayoutParams(subLp);
                centerBox.addView(subLabel);

                // Subtle animated liquid-glass shimmer progress bar under "HOME"
                int trackW = Math.round(112f * density);
                int trackH = Math.max(2, Math.round(3f * density));
                int barW = Math.round(42f * density);

                FrameLayout shimmerTrack = new FrameLayout(appCtx);
                GradientDrawable trackBg = new GradientDrawable();
                trackBg.setShape(GradientDrawable.RECTANGLE);
                trackBg.setColor(0x24FFFFFF);
                trackBg.setCornerRadius(trackH);
                shimmerTrack.setBackground(trackBg);
                LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(trackW, trackH);
                trackLp.topMargin = Math.round(18f * density);
                shimmerTrack.setLayoutParams(trackLp);

                View shimmerBar = new View(appCtx);
                GradientDrawable barBg = new GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[] {0x0038BDF8, 0xFF7DD3FC, 0x0038BDF8});
                barBg.setCornerRadius(trackH);
                shimmerBar.setBackground(barBg);
                shimmerBar.setLayoutParams(new FrameLayout.LayoutParams(barW, trackH));
                shimmerTrack.addView(shimmerBar);

                TranslateAnimation slide = new TranslateAnimation(-barW, trackW, 0f, 0f);
                slide.setDuration(900L);
                slide.setRepeatCount(Animation.INFINITE);
                slide.setRepeatMode(Animation.RESTART);
                slide.setInterpolator(new AccelerateDecelerateInterpolator());
                shimmerBar.startAnimation(slide);

                AlphaAnimation breathe = new AlphaAnimation(0.72f, 1.0f);
                breathe.setDuration(850L);
                breathe.setRepeatCount(Animation.INFINITE);
                breathe.setRepeatMode(Animation.REVERSE);
                breathe.setInterpolator(new AccelerateDecelerateInterpolator());
                brandLabel.startAnimation(breathe);

                centerBox.addView(shimmerTrack);

                FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER);
                curtain.addView(centerBox, boxLp);

                int overlayType = (Build.VERSION.SDK_INT >= 26)
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_SYSTEM_ALERT;

                int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        overlayType,
                        flags,
                        PixelFormat.OPAQUE);

                wm.addView(curtain, lp);
                sCurtainWindowManager = wm;
                sCurtainView = curtain;
                sMainHandler.postDelayed(sCurtainFailsafe, CURTAIN_FAILSAFE_MS);
            } catch (Exception ignored) {
                // Safe fallback if SYSTEM_ALERT_WINDOW is not granted
                sCurtainWindowManager = null;
                sCurtainView = null;
            }
        }
    }

    private static void removeCurtainOnMainThread() {
        synchronized (sCurtainLock) {
            sMainHandler.removeCallbacks(sCurtainFailsafe);
            View curtain = sCurtainView;
            WindowManager wm = sCurtainWindowManager;
            sCurtainView = null;
            sCurtainWindowManager = null;
            if (curtain != null && wm != null) {
                try {
                    wm.removeViewImmediate(curtain);
                } catch (Exception e) {
                    try {
                        wm.removeView(curtain);
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        promoteToForeground();
        registerHomeKeyReceiver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        promoteToForeground();

        sPaused = PrefsStore.isWatcherPaused(this);
        if (sPaused) {
            stopWatching();
            dismissCurtain();
            stopSelf();
            return START_NOT_STICKY;
        }

        registerHomeKeyReceiver();
        startWatching();
        return START_STICKY;
    }

    private void promoteToForeground() {
        if (mForegroundStarted) {
            return;
        }
        try {
            Notification notif = buildNotification();
            if (notif != null) {
                startForeground(FOREGROUND_NOTIF_ID, notif);
                mForegroundStarted = true;
            }
        } catch (Exception ignored) {
            // Keep service running even if foreground promotion is restricted
        }
    }

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    NotificationChannel channel = new NotificationChannel(
                            CHANNEL_ID,
                            CHANNEL_NAME,
                            NotificationManager.IMPORTANCE_MIN);
                    channel.setShowBadge(false);
                    channel.setSound(null, null);
                    channel.enableLights(false);
                    channel.enableVibration(false);
                    nm.createNotificationChannel(channel);
                }
            } catch (Exception ignored) {
            }
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
            builder.setPriority(Notification.PRIORITY_MIN);
        }

        builder.setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(getString(R.string.watcher_notif_title))
                .setContentText(getString(R.string.watcher_notif_text))
                .setOngoing(true)
                .setLocalOnly(true);

        return builder.build();
    }

    @SuppressWarnings("deprecation")
    private synchronized void registerHomeKeyReceiver() {
        if (mHomeKeyReceiverRegistered) {
            return;
        }
        try {
            IntentFilter filter = new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(mHomeKeyReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(mHomeKeyReceiver, filter);
            }
            mHomeKeyReceiverRegistered = true;
        } catch (Exception ignored) {
            // Primary logcat / UsageStats fallback still guarantees Home return
        }
    }

    private synchronized void unregisterHomeKeyReceiver() {
        if (!mHomeKeyReceiverRegistered) {
            return;
        }
        try {
            unregisterReceiver(mHomeKeyReceiver);
        } catch (Exception ignored) {
        }
        mHomeKeyReceiverRegistered = false;
    }

    private synchronized void startWatching() {
        if (mRunning && mWatcherThread != null && mWatcherThread.isAlive()) {
            return;
        }
        mRunning = true;
        final boolean useLogcat = hasReadLogsPermission(this);
        mWatcherThread = new Thread(new Runnable() {
            @Override
            public void run() {
                if (useLogcat) {
                    runSystemLogcatLoop();
                } else {
                    runUsageStatsPollingLoop();
                }
            }
        }, useLogcat ? "FireGlass-SystemLogcatWatcher" : "FireGlass-UsageStatsWatcher");
        mWatcherThread.setDaemon(true);
        mWatcherThread.start();
    }

    /**
     * Primary Layer 2 detector (READ_LOGS granted):
     * Flushes `logcat -b system -c` and streams `logcat -b system -v brief ActivityManager:I *:S`,
     * matching `START u0` lines targeting `android.intent.category.HOME` or `com.amazon.tv.launcher`
     * while strictly whitelisting Settings & HUD activities.
     */
    private void runSystemLogcatLoop() {
        try {
            Process flush = Runtime.getRuntime().exec(new String[] {"logcat", "-b", "system", "-c"});
            flush.waitFor();
        } catch (Exception ignored) {
            // Safe to proceed even if flush is skipped
        }

        while (mRunning && !sPaused) {
            Process proc = null;
            BufferedReader reader = null;
            try {
                proc = Runtime.getRuntime().exec(new String[] {
                        "logcat", "-b", "system", "-v", "brief", "ActivityManager:I", "*:S"
                });
                mLogcatProcess = proc;
                reader = new BufferedReader(new InputStreamReader(proc.getInputStream()), 2048);

                String line;
                while (mRunning && !sPaused && (line = reader.readLine()) != null) {
                    if (isStockHomeStartLine(line)) {
                        triggerInstantHomeReturn();
                    }
                }
            } catch (Exception ignored) {
                if (mRunning && !sPaused) {
                    SystemClock.sleep(1000L);
                }
            } finally {
                if (reader != null) {
                    try {
                        reader.close();
                    } catch (Exception ignored) {
                    }
                }
                if (proc != null) {
                    try {
                        proc.destroy();
                    } catch (Exception ignored) {
                    }
                }
                mLogcatProcess = null;
            }
        }
    }

    /**
     * Fallback Layer 2 detector (when READ_LOGS is not granted):
     * Polls UsageStatsManager.queryEvents() every 200ms on a daemon thread for
     * MOVE_TO_FOREGROUND transitions into com.amazon.tv.launcher.
     */
    private void runUsageStatsPollingLoop() {
        UsageStatsManager usm = null;
        try {
            usm = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
        } catch (Exception ignored) {
        }
        if (usm == null) {
            return;
        }

        long lastQueryTimeMs = System.currentTimeMillis();
        UsageEvents.Event reusableEvent = new UsageEvents.Event();

        while (mRunning && !sPaused) {
            try {
                long nowMs = System.currentTimeMillis();
                long windowStart = Math.max(0L, lastQueryTimeMs - 50L);
                UsageEvents events = usm.queryEvents(windowStart, nowMs);
                lastQueryTimeMs = nowMs;

                if (events != null) {
                    boolean detectedStockHome = false;
                    while (events.hasNextEvent()) {
                        events.getNextEvent(reusableEvent);
                        if (reusableEvent.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                            String pkg = reusableEvent.getPackageName();
                            if (TARGET_STOCK_LAUNCHER.equals(pkg)) {
                                String cls = reusableEvent.getClassName();
                                if (!isWhitelistedSettingsText(cls)) {
                                    detectedStockHome = true;
                                }
                            }
                        }
                    }
                    if (detectedStockHome) {
                        triggerInstantHomeReturn();
                    }
                }
            } catch (Exception ignored) {
                // Never crash if PACKAGE_USAGE_STATS is not granted
            }
            SystemClock.sleep(USAGE_POLL_INTERVAL_MS);
        }
    }

    /**
     * Matches `START u0` ActivityManager lines for Home or stock Amazon launcher
     * while STRICTLY whitelisting Settings / HUD lines and ignoring FireGlass itself.
     */
    private boolean isStockHomeStartLine(String line) {
        if (line == null || !line.contains(START_ACTIVITY_TOKEN)) {
            return false;
        }
        if (!line.contains(CATEGORY_HOME_TOKEN) && !line.contains(TARGET_STOCK_LAUNCHER)) {
            return false;
        }
        if (line.contains(getPackageName())) {
            return false;
        }
        if (isWhitelistedSettingsText(line)) {
            return false;
        }
        return true;
    }

    private static boolean isWhitelistedSettingsText(String text) {
        if (text == null) {
            return false;
        }
        return text.contains("Settings")
                || text.contains("settings")
                || text.contains("Hud")
                || text.contains("com.amazon.tv.settings");
    }

    /**
     * Shared debounced trigger across all detection layers:
     * 1. Immediately raises the non-focusable, non-touchable obsidian-indigo branded glass curtain (<150ms)
     *    to mask any stock Fire TV Home flash.
     * 2. Launches MainActivity via PendingIntent.send() with AlarmManager.setExact fallback.
     */
    private void triggerInstantHomeReturn() {
        synchronized (mTriggerLock) {
            if (sPaused || PrefsStore.isWatcherPaused(this)) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (now < sTempPauseUntilElapsedMs) {
                return;
            }
            if (now - mLastTriggerElapsedMs < DEBOUNCE_MS) {
                return;
            }
            mLastTriggerElapsedMs = now;
        }

        // Layer 3: Instant branded zero-flash glass curtain
        showCurtain(this);

        Intent homeIntent = new Intent(this, MainActivity.class);
        homeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_NO_ANIMATION);

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            piFlags |= PendingIntent.FLAG_IMMUTABLE;
        }

        PendingIntent pi = null;
        try {
            pi = PendingIntent.getActivity(this, REQ_CODE_HOME, homeIntent, piFlags);
            if (pi != null) {
                pi.send();
                // Surgical follow-up waves: +250ms (instant if unblocked) & +5050ms (exact millisecond
                // Fire OS 5.2.9.5 stopAppSwitches() 5s lock expires). Auto-canceled on MainActivity.onResume().
                final PendingIntent retryPi = pi;
                synchronized (sCurtainLock) {
                    if (sPendingRetryEarly != null) sMainHandler.removeCallbacks(sPendingRetryEarly);
                    if (sPendingRetryPostLock != null) sMainHandler.removeCallbacks(sPendingRetryPostLock);
                    sPendingRetryEarly = new Runnable() {
                        @Override public void run() {
                            if (sCurtainView != null && !sPaused) {
                                try { retryPi.send(); } catch (Exception ignored2) {}
                            }
                        }
                    };
                    sPendingRetryPostLock = new Runnable() {
                        @Override public void run() {
                            if (sCurtainView != null && !sPaused) {
                                try { retryPi.send(); } catch (Exception ignored3) {}
                            }
                        }
                    };
                    sMainHandler.postDelayed(sPendingRetryEarly, 250L);
                    sMainHandler.postDelayed(sPendingRetryPostLock, 5050L);
                }
                return;
            }
        } catch (Exception ignored) {
            // Fall through to AlarmManager.setExact (+10 ms) bypass
        }

        if (pi != null) {
            try {
                AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
                if (am != null) {
                    am.setExact(
                            AlarmManager.ELAPSED_REALTIME,
                            SystemClock.elapsedRealtime() + 10L,
                            pi);
                    return;
                }
            } catch (Exception ignored) {
                // Fall through to direct startActivity as last resort
            }
        }

        try {
            startActivity(homeIntent);
        } catch (Exception ignored) {
            // Never crash background watcher service
        }
    }

    private synchronized void stopWatching() {
        mRunning = false;
        Process proc = mLogcatProcess;
        if (proc != null) {
            try {
                proc.destroy();
            } catch (Exception ignored) {
            }
            mLogcatProcess = null;
        }
        if (mWatcherThread != null) {
            mWatcherThread.interrupt();
            mWatcherThread = null;
        }
    }

    @Override
    public void onDestroy() {
        unregisterHomeKeyReceiver();
        stopWatching();
        dismissCurtain();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
