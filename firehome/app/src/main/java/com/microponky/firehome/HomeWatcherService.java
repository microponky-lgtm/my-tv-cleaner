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
 * Triple-Safe READ_LOGS Home Watcher for Fire OS 5 (API 22):
 * 1. Verifies READ_LOGS via API-22-safe checkCallingOrSelfPermission; stops cleanly if ungranted.
 * 2. Respects explicit user pause (Fire TV Home escape hatch) in memory + SharedPreferences.
 * 3. Flushes stale logcat, watches ActivityManager for com.amazon.tv.launcher, and debounces >= 1200ms.
 */
public final class HomeWatcherService extends Service {

    private static final long DEBOUNCE_MS = 1200L;
    private static final String TARGET_STOCK_LAUNCHER = AppRepository.PKG_FIRE_TV_LAUNCHER;

    private static volatile boolean sPaused = false;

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

    public static void pauseWatcher(Context context) {
        sPaused = true;
        PrefsStore.setWatcherPaused(context, true);
    }

    public static void resumeAndStart(Context context) {
        sPaused = false;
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
        // Flush stale entries so an old launcher resume does not trigger immediately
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
                    SystemClock.sleep(1500L);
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
        // Match ActivityManager resume/display/start events for Amazon Fire TV stock launcher
        return line.contains("Displayed " + TARGET_STOCK_LAUNCHER)
                || line.contains("START u0")
                || line.contains("Resumed")
                || line.contains("topResumedActivityChanged");
    }

    private void handleLauncherDetected() {
        if (sPaused || PrefsStore.isWatcherPaused(this)) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - mLastTriggerElapsedMs < DEBOUNCE_MS) {
            return;
        }
        mLastTriggerElapsedMs = now;

        try {
            Intent home = new Intent(this, MainActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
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
