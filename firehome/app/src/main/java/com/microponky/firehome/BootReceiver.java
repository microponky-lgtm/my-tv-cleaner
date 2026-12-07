package com.microponky.firehome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Starts HomeWatcherService on boot only if READ_LOGS is granted and watcher is not paused.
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
            if (!PrefsStore.isWatcherPaused(context)
                    && HomeWatcherService.hasReadLogsPermission(context)) {
                try {
                    context.startService(new Intent(context.getApplicationContext(), HomeWatcherService.class));
                } catch (Exception ignored) {
                    // Fail silently on restricted boot contexts
                }
            }
        }
    }
}
