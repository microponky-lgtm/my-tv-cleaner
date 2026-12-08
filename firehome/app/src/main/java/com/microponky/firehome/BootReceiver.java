package com.microponky.firehome;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

/**
 * Safe Post-Boot Auto-Start for Fire OS 5.2.9.5 & Android TV:
 * Listens ONLY to safe post-boot broadcasts (never pre-boot network events) and never
 * attaches a WindowManager overlay during boot, keeping SystemServer 100% stable.
 */
public final class BootReceiver extends BroadcastReceiver {

    private static final int REQ_CODE_BOOT_IMMEDIATE = 2001;
    private static final int REQ_CODE_BOOT_POST_LOCK = 2003;
    private static final long BOOT_POST_LOCK_DELAY_MS = 6000L;

    private static volatile boolean sBootHandled = false;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        boolean isBootAction = Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)
                || Intent.ACTION_USER_PRESENT.equals(action);
        if (!isBootAction) {
            return;
        }
        if (PrefsStore.isWatcherPaused(context)) {
            return;
        }
        if (Intent.ACTION_USER_PRESENT.equals(action) && sBootHandled) {
            return;
        }
        sBootHandled = true;

        Context appCtx = context.getApplicationContext();
        HomeWatcherService.startServiceCompat(appCtx);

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

        // Single clean post-stopAppSwitches() follow-up alarm
        try {
            PendingIntent pi = PendingIntent.getActivity(
                    appCtx, REQ_CODE_BOOT_POST_LOCK, launchIntent, piFlags);
            AlarmManager am = (AlarmManager) appCtx.getSystemService(Context.ALARM_SERVICE);
            if (am != null && pi != null) {
                long triggerAt = SystemClock.elapsedRealtime() + BOOT_POST_LOCK_DELAY_MS;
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
