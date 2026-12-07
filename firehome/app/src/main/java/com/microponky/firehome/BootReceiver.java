package com.microponky.firehome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Starts HomeWatcherService on boot whenever the watcher is not paused.
 * HomeWatcherService automatically uses logcat when READ_LOGS is granted
 * or UsageStatsManager polling fallback otherwise.
 */
public final class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            if (!PrefsStore.isWatcherPaused(context)) {
                HomeWatcherService.startServiceCompat(context);
            }
        }
    }
}
