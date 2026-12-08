package com.microponky.firehome;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

/**
 * Fast Early-Boot Auto-Start on Fire OS 5.2.9.5 & Android TV Reboot (60-120s faster):
 *   - Listens for early boot/network broadcasts (CONNECTIVITY_CHANGE, WIFI_STATE_CHANGE,
 *     USER_PRESENT) in addition to BOOT_COMPLETED / LOCKED_BOOT_COMPLETED / QUICKBOOT_POWERON.
 *   - Guards with SystemClock.elapsedRealtime() < 150_000L + in-memory sBootLaunchTriggered +
 *     PrefsStore boot-epoch tracking so the FIRST early broadcast after reboot (~10-15s)
 *     immediately starts HomeWatcherService, raises the opaque FireGlass curtain, and schedules
 *     immediate + +1500ms + +6500ms MainActivity launches — ONLY ONCE per reboot.
 */
public final class BootReceiver extends BroadcastReceiver {

    private static final String ACTION_CONNECTIVITY_CHANGE = "android.net.conn.CONNECTIVITY_CHANGE";
    private static final String ACTION_WIFI_STATE_CHANGE = "android.net.wifi.STATE_CHANGE";
    private static final String ACTION_LOCKED_BOOT_COMPLETED = "android.intent.action.LOCKED_BOOT_COMPLETED";
    private static final String ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON";

    private static final long EARLY_BOOT_WINDOW_MS = 150_000L;
    private static final long SAME_BOOT_EPOCH_TOLERANCE_MS = 30_000L;

    private static final int REQ_CODE_BOOT_IMMEDIATE = 2001;
    private static final int REQ_CODE_BOOT_EARLY = 2002;
    private static final int REQ_CODE_BOOT_POST_LOCK = 2003;
    private static final long BOOT_EARLY_DELAY_MS = 1500L;
    private static final long BOOT_POST_LOCK_DELAY_MS = 6500L;

    private static volatile boolean sBootLaunchTriggered = false;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        boolean isExplicitBootAction = Intent.ACTION_BOOT_COMPLETED.equals(action)
                || ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                || ACTION_QUICKBOOT_POWERON.equals(action);
        boolean isEarlyBootAction = ACTION_CONNECTIVITY_CHANGE.equals(action)
                || ACTION_WIFI_STATE_CHANGE.equals(action)
                || Intent.ACTION_USER_PRESENT.equals(action);

        if (!isExplicitBootAction && !isEarlyBootAction) {
            return;
        }

        if (sBootLaunchTriggered) {
            return;
        }

        long uptimeMs = SystemClock.elapsedRealtime();
        if (isEarlyBootAction && uptimeMs >= EARLY_BOOT_WINDOW_MS) {
            // Ignore normal post-boot Wi-Fi reconnects / unlock events
            return;
        }

        Context appCtx = context.getApplicationContext();
        if (PrefsStore.isWatcherPaused(appCtx)) {
            return;
        }

        synchronized (BootReceiver.class) {
            if (sBootLaunchTriggered) {
                return;
            }
            long currentBootEpochMs = System.currentTimeMillis() - uptimeMs;
            long lastElapsed = PrefsStore.getLastBootElapsedCheck(appCtx);
            long lastEpoch = PrefsStore.getLastBootEpochMs(appCtx);
            if (lastElapsed >= 0L
                    && uptimeMs >= lastElapsed
                    && Math.abs(currentBootEpochMs - lastEpoch) < SAME_BOOT_EPOCH_TOLERANCE_MS) {
                // Already triggered during this exact boot session
                sBootLaunchTriggered = true;
                return;
            }
            sBootLaunchTriggered = true;
            PrefsStore.recordBootLaunch(appCtx, uptimeMs, currentBootEpochMs);
        }

        HomeWatcherService.startServiceCompat(appCtx);
        HomeWatcherService.showBootCurtain(appCtx);

        Intent launchIntent = new Intent(appCtx, MainActivity.class);
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_NO_ANIMATION);

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            piFlags |= PendingIntent.FLAG_IMMUTABLE;
        }

        try {
            PendingIntent immediatePi = PendingIntent.getActivity(
                    appCtx, REQ_CODE_BOOT_IMMEDIATE, launchIntent, piFlags);
            if (immediatePi != null) {
                immediatePi.send();
            }
        } catch (Exception ignored) {
            try {
                appCtx.startActivity(launchIntent);
            } catch (Exception ignored2) {
            }
        }

        scheduleBootAlarm(appCtx, launchIntent, piFlags, REQ_CODE_BOOT_EARLY, BOOT_EARLY_DELAY_MS);
        scheduleBootAlarm(appCtx, launchIntent, piFlags, REQ_CODE_BOOT_POST_LOCK, BOOT_POST_LOCK_DELAY_MS);
    }

    private static void scheduleBootAlarm(
            Context appCtx,
            Intent launchIntent,
            int piFlags,
            int reqCode,
            long delayMs) {
        try {
            PendingIntent pi = PendingIntent.getActivity(appCtx, reqCode, launchIntent, piFlags);
            AlarmManager am = (AlarmManager) appCtx.getSystemService(Context.ALARM_SERVICE);
            if (am != null && pi != null) {
                long triggerAt = SystemClock.elapsedRealtime() + delayMs;
                try {
                    am.setExact(AlarmManager.ELAPSED_REALTIME, triggerAt, pi);
                } catch (SecurityException se) {
                    am.set(AlarmManager.ELAPSED_REALTIME, triggerAt, pi);
                }
            }
        } catch (Exception ignored) {
        }
    }
}
