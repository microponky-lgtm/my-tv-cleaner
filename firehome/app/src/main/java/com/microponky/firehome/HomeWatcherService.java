package com.microponky.firehome;

import android.Manifest;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Ultra-fast, Triple-Safe READ_LOGS Home Watcher for Fire OS 5 (API 22):
 * 1. Never disables com.amazon.tv.launcher (zero root, zero brick risk).
 * 2. Verifies READ_LOGS via API-22-safe checkCallingOrSelfPermission; stops cleanly if ungranted.
 * 3. Respects permanent pause (Fire TV Home escape hatch) AND temporary pause (Settings / Wi-Fi).
 * 4. Matches START u0 for com.amazon.tv.launcher immediately (before Amazon Home paints) with
 *    350ms debounce and FLAG_ACTIVITY_NO_ANIMATION for instantaneous Home return.
 */
public final class HomeWatcherService extends Service {

    private static final long DEBOUNCE_MS = 350L;
    private static final String TARGET_STOCK_LAUNCHER = AppRepository.PKG_FIRE_TV_LAUNCHER;

    private static volatile boolean sPaused = false;
    private static volatile long sTempPauseUntilElapsedMs = 0L;

    private volatile boolean mRunning = false;
    private volatile Process mLogcatProcess;
    private Thread mWatcherThread;
    private long mLastTriggerElapsedMs = 0L;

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
     * Temporarily ignores com.amazon.tv.launcher events for durationMs without stopping
     * the watcher thread. Used when opening Fire OS Settings / Wi-Fi / App Info so the
     * watcher never yanks the user back to FireGlass Home while Settings initializes.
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

        startWatching();
        return START_STICKY;
    }

    private synchronized void startWatching() {
        if (mRunning && mWatcherThread != null && mWatcherThread.isAlive()) {
            return;
        }
        mRunning = true;
        mWatcherThread = new Thread(new Runnable() {
            @Override
            public void run() {
                runLogcatLoop();
            }
        }, "FireGlass-LogWatcher");
        mWatcherThread.setDaemon(true);
        mWatcherThread.start();
    }

    private void runLogcatLoop() {
        // Flush stale entries so an old launcher event does not trigger immediately
        try {
            Process flush = Runtime.getRuntime().exec(new String[] {"logcat", "-c"});
            flush.waitFor();
        } catch (Exception ignored) {
            // Safe to proceed even if flush is skipped
        }

        while (mRunning && !sPaused) {
            Process proc = null;
            BufferedReader reader = null;
            try {
                proc = Runtime.getRuntime().exec(new String[] {
                        "logcat", "-v", "brief", "ActivityManager:I", "*:S"
                });
                mLogcatProcess = proc;
                reader = new BufferedReader(new InputStreamReader(proc.getInputStream()), 2048);

                String line;
                while (mRunning && !sPaused && (line = reader.readLine()) != null) {
                    if (isStockLauncherEvent(line)) {
                        handleLauncherDetected();
                    }
                }
            } catch (Exception ignored) {
                // Back off briefly before retrying if logcat stream closed unexpectedly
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

    private boolean isStockLauncherEvent(String line) {
        if (line == null || !line.contains(TARGET_STOCK_LAUNCHER)) {
            return false;
        }
        // Prioritize START u0 so intercept fires before Amazon Home even paints
        return line.contains("START u0")
                || line.contains("Displayed " + TARGET_STOCK_LAUNCHER)
                || line.contains("Resumed")
                || line.contains("topResumedActivityChanged");
    }

    private void handleLauncherDetected() {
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

        try {
            Intent home = new Intent(this, MainActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(home);
        } catch (Exception ignored) {
            // Never crash background watcher thread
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
        stopWatching();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
