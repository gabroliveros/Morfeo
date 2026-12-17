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
    private static final int UPDATE_ID = 103;
    static final String EXTRA_UPDATE_DOWNLOAD_ID = "update_download_id";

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
        manager.createNotificationChannel(new NotificationChannel(
                "updates",
                "Actualizaciones",
                NotificationManager.IMPORTANCE_DEFAULT));
    }

    static Notification monitoring(Context context) {
        return build(context, CHANNEL_MONITORING, "Morfeo está escuchando",
                "Solo guarda fragmentos cuando detecta voz o ronquidos.", true);
    }

    static void showReportReady(Context context, String message) {
        notify(context, REPORT_ID, build(context, CHANNEL_REPORTS, "Tu reporte de Morfeo está listo",
                message, false));
    }

    static void showStartRequired(Context context, String message) {
        notify(context, REPORT_ID, build(context, CHANNEL_REPORTS, "Morfeo necesita que lo abras",
                message, false));
    }

    static void showUpdateReady(Context context, long downloadId) {
        Intent install = new Intent(context, UpdateInstallActivity.class)
                .putExtra(EXTRA_UPDATE_DOWNLOAD_ID, downloadId);
        PendingIntent installIntent = PendingIntent.getActivity(
                context, UPDATE_ID, install,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, "updates")
                .setSmallIcon(R.drawable.ic_morfeo)
                .setContentTitle("Actualización de Morfeo lista")
                .setContentText("Toca para revisar e instalar la nueva versión.")
                .setContentIntent(installIntent)
                .setAutoCancel(true)
                .build();
        notify(context, UPDATE_ID, notification);
    }

    static void showUpdateFailure(Context context) {
        notify(context, UPDATE_ID, build(
                context, CHANNEL_REPORTS, "No se pudo descargar la actualización de Morfeo",
                "Comprueba tu conexión e inténtalo más tarde.", false));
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
