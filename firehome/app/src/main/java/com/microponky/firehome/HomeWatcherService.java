package com.microponky.firehome;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Instant, Zero-Brick Dual-Layer Home Watcher for Fire OS 5.2.9.5 (API 22) & Android TV:
 *
 * 1. Bypasses Android 5.1's 5,000 ms ActivityManagerService.stopAppSwitches() delay by
 *    launching MainActivity via PendingIntent.getActivity(...).send() (with AlarmManager.setExact
 *    +10 ms fallback in catch).
 * 2. Layer 1 (Instant ~20-80 ms): Dynamic BroadcastReceiver for Intent.ACTION_CLOSE_SYSTEM_DIALOGS
 *    matching reason="homekey".
 * 3. Layer 2 (Guaranteed on Fire OS 5 ~50-150 ms): Background thread streaming
 *    `logcat -b events -v raw -s am_focused_activity:I am_resume_activity:I am_new_intent:I`
 *    watching for com.amazon.tv.launcher while STRICTLY WHITELISTING Settings / Hud lines.
 * 4. 100% Zero-Brick Safety: never touches or disables com.amazon.tv.launcher, verifies READ_LOGS
 *    via API-22-safe checkCallingOrSelfPermission, honors permanent pause (Fire TV Home tile),
 *    temporary pause (8000 ms for Settings/Wi-Fi), and shared 400 ms debounce across both layers.
 */
public final class HomeWatcherService extends Service {

    private static final long DEBOUNCE_MS = 400L;
    private static final int REQ_CODE_HOME = 1001;
    private static final String TARGET_STOCK_LAUNCHER = AppRepository.PKG_FIRE_TV_LAUNCHER;
    private static final String EXTRA_REASON = "reason";
    private static final String REASON_HOME_KEY = "homekey";

    private static volatile boolean sPaused = false;
    private static volatile long sTempPauseUntilElapsedMs = 0L;

    private final Object mTriggerLock = new Object();
    private long mLastTriggerElapsedMs = 0L;

    private volatile boolean mRunning = false;
    private volatile Process mLogcatProcess;
    private Thread mWatcherThread;
    private boolean mHomeKeyReceiverRegistered = false;

    /**
     * Layer 1 (Instant ~20-80 ms): Intercepts Home button press via ACTION_CLOSE_SYSTEM_DIALOGS.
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
    }

    /**
     * Temporarily ignores Home/launcher events for durationMs without stopping the watcher.
     * Used when opening Fire OS Settings / Wi-Fi / App Info (8000 ms) so Settings never bounces.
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

    public static void resumeAndStart(Context context) {
        sPaused = false;
        sTempPauseUntilElapsedMs = 0L;
        PrefsStore.setWatcherPaused(context, false);
        if (!hasReadLogsPermission(context)) {
            return;
        }
        try {
            context.startService(new Intent(context.getApplicationContext(), HomeWatcherService.class));
        } catch (Exception ignored) {
            // Never crash on background start restrictions
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        registerHomeKeyReceiver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!hasReadLogsPermission(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        sPaused = PrefsStore.isWatcherPaused(this);
        if (sPaused) {
            stopWatching();
            stopSelf();
            return START_NOT_STICKY;
        }

        registerHomeKeyReceiver();
        startWatching();
        return START_STICKY;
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
            // Layer 2 logcat events stream still guarantees Home return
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
        mWatcherThread = new Thread(new Runnable() {
            @Override
            public void run() {
                runEventsLogcatLoop();
            }
        }, "FireGlass-EventsWatcher");
        mWatcherThread.setDaemon(true);
        mWatcherThread.start();
    }

    /**
     * Layer 2 (Guaranteed on Fire OS 5.2.9.5 ~50-150 ms): Streams the lightweight `events`
     * logcat buffer for activity focus/resume/new-intent transitions into stock Amazon Home.
     */
    private void runEventsLogcatLoop() {
        // Flush stale events buffer entries so old transitions never trigger on start
        try {
            Process flush = Runtime.getRuntime().exec(new String[] {"logcat", "-b", "events", "-c"});
            flush.waitFor();
        } catch (Exception ignored) {
            // Safe to proceed even if flush is skipped
        }

        while (mRunning && !sPaused) {
            Process proc = null;
            BufferedReader reader = null;
            try {
                proc = Runtime.getRuntime().exec(new String[] {
                        "logcat", "-b", "events", "-v", "raw", "-s",
                        "am_focused_activity:I",
                        "am_resume_activity:I",
                        "am_new_intent:I"
                });
                mLogcatProcess = proc;
                reader = new BufferedReader(new InputStreamReader(proc.getInputStream()), 2048);

                String line;
                while (mRunning && !sPaused && (line = reader.readLine()) != null) {
                    if (isStockLauncherEvent(line)) {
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
     * Matches stock Amazon Home transitions while STRICTLY whitelisting Settings & HUD
     * activities so opening Settings / Wi-Fi / App Info is NEVER hijacked back to FireGlass.
     */
    private boolean isStockLauncherEvent(String line) {
        if (line == null || !line.contains(TARGET_STOCK_LAUNCHER)) {
            return false;
        }
        // Strict Settings/HUD whitelist (case-sensitive + lowercase guards)
        if (line.contains("Settings")
                || line.contains("settings")
                || line.contains("Hud")
                || line.contains("com.amazon.tv.settings")) {
            return false;
        }
        return true;
    }

    /**
     * Shared debounced trigger for both Layer 1 (ACTION_CLOSE_SYSTEM_DIALOGS) and Layer 2
     * (events logcat). Uses PendingIntent.send() to bypass Android 5.1's 5-second
     * ActivityManagerService.stopAppSwitches() queue, with AlarmManager.setExact fallback.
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
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
