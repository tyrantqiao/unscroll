package com.unscroll;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class GuardAlert {
    private static final String CHANNEL = "guard_disconnected";
    private static final int ID = 101;

    static boolean enabled(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled() && (channel == null
                || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    static void clear(Context context) {
        context.getSystemService(NotificationManager.class).cancel(ID);
    }

    static void show(Context context) {
        if (!enabled(context)) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                "实时保护断开提醒", NotificationManager.IMPORTANCE_HIGH));
        Intent setup = new Intent(context, MainActivity.class).putExtra("openSetup", true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(context, ID, setup,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification alert = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle("Unscroll 实时保护已断开")
                .setContentText("计时和休息提醒已暂停，点此检查无障碍服务。")
                .setAutoCancel(true).setContentIntent(open).build();
        try {
            manager.notify(ID, alert);
        } catch (SecurityException ignored) {
            // Notification permission may have been revoked during shutdown.
        }
    }
}
