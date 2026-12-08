package com.microponky.firehome;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

/**
 * Guaranteed Auto-Start on Fire OS 5.2.9.5 & Android TV Reboot:
 *   1. Starts HomeWatcherService immediately (foreground LMK-immune).
 *   2. Fires immediate PendingIntent.send() + +1500ms follow-up.
 *   3. Schedules a +6500ms post-stopAppSwitches() AlarmManager.setExact() takeover
 *      (after Amazon's 5-second boot lock clears) so FireGlass Home opens reliably on every reboot.
 */
public final class BootReceiver extends BroadcastReceiver {

    private static final int REQ_CODE_BOOT_IMMEDIATE = 2001;
    private static final int REQ_CODE_BOOT_EARLY = 2002;
    private static final int REQ_CODE_BOOT_POST_LOCK = 2003;
    private static final long BOOT_EARLY_DELAY_MS = 1500L;
    private static final long BOOT_POST_LOCK_DELAY_MS = 6500L;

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
            HomeWatcherService.startServiceCompat(appCtx);
            HomeWatcherService.showBootCurtain(appCtx);

            Intent launchIntent = new Intent(appCtx, MainActivity.class);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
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
