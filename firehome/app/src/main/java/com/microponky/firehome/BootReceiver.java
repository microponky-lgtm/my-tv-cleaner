package com.microponky.firehome;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

/**
 * Auto-starts FireGlass Home v1.2.0 on TV reboot whenever the watcher is not paused:
 *   1) Starts HomeWatcherService (logcat when READ_LOGS is granted, UsageStats fallback otherwise).
 *   2) Immediately launches MainActivity via PendingIntent.send().
 *   3) Schedules a +3000 ms AlarmManager.setExact follow-up launch so if Amazon's stock launcher
 *      finishes booting slightly after BOOT_COMPLETED, FireGlass Home takes over automatically.
 */
public final class BootReceiver extends BroadcastReceiver {

    private static final int REQ_CODE_BOOT_IMMEDIATE = 2001;
    private static final int REQ_CODE_BOOT_FOLLOWUP = 2002;
    private static final long BOOT_FOLLOWUP_DELAY_MS = 3000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            if (PrefsStore.isWatcherPaused(context)) {
                return;
            }

            Context appCtx = context.getApplicationContext();

            // 1. Start the foreground Home watcher service
            HomeWatcherService.startServiceCompat(appCtx);

            Intent launchIntent = new Intent(appCtx, MainActivity.class);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);

            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) {
                piFlags |= PendingIntent.FLAG_IMMUTABLE;
            }

            // 2. Immediate launch via PendingIntent.send()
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
                    // Safe fallback if boot-time activity launch is blocked
                }
            }

            // 3. Follow-up +3000 ms AlarmManager takeover in case Amazon's stock launcher finishes booting later
            try {
                PendingIntent followUpPi = PendingIntent.getActivity(
                        appCtx, REQ_CODE_BOOT_FOLLOWUP, launchIntent, piFlags);
                AlarmManager am = (AlarmManager) appCtx.getSystemService(Context.ALARM_SERVICE);
                if (am != null && followUpPi != null) {
                    long triggerAt = SystemClock.elapsedRealtime() + BOOT_FOLLOWUP_DELAY_MS;
                    try {
                        am.setExact(AlarmManager.ELAPSED_REALTIME, triggerAt, followUpPi);
                    } catch (SecurityException se) {
                        am.set(AlarmManager.ELAPSED_REALTIME, triggerAt, followUpPi);
                    }
                }
            } catch (Exception ignored) {
                // Never crash boot receiver
            }
        }
    }
}
