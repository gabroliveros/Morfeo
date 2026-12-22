package com.morfeo.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class NotificationHelper {
    private static final String CHANNEL_MONITORING = "monitoring";
    private static final String CHANNEL_REPORTS = "reports";
    static final int MONITORING_ID = 101;
    private static final int REPORT_ID = 102;

    private NotificationHelper() {
    }

    static void createChannels(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL_MONITORING,
                "Monitoreo activo",
                NotificationManager.IMPORTANCE_LOW));
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL_REPORTS,
                "Avisos de Morfeo",
                NotificationManager.IMPORTANCE_DEFAULT));
    }

    static Notification monitoring(Context context) {
        return build(context, CHANNEL_MONITORING, "Morfeo está escuchando",
                "Solo guarda fragmentos cuando detecta voz o ronquidos.", true);
    }

    static Notification scheduledStandby(Context context) {
        return build(context, CHANNEL_MONITORING, "Horario de Morfeo activo",
                "El micrófono está apagado hasta la hora de inicio.", true);
    }

    static void updateMonitoring(Context context, Notification notification) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.notify(MONITORING_ID, notification);
    }

    static void showReportReady(Context context, String message) {
        notify(context, REPORT_ID, build(context, CHANNEL_REPORTS, "Tu reporte de Morfeo está listo",
                message, false));
    }

    static void showStartRequired(Context context, String message) {
        notify(context, REPORT_ID, build(context, CHANNEL_REPORTS, "Morfeo necesita que lo abras",
                message, false));
    }

    static void removeMonitoring(Context context) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        manager.cancel(MONITORING_ID);
    }

    private static Notification build(Context context, String channel, String title, String text, boolean ongoing) {
        Intent open = new Intent(context, MainActivity.class);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(context, channel);
        builder.setSmallIcon(R.drawable.ic_morfeo)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(contentIntent)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing);
        return builder.build();
    }

    private static void notify(Context context, int id, Notification notification) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        manager.notify(id, notification);
    }
}
