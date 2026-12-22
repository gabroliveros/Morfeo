package com.morfeo.app;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

public final class MonitorAlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        if (AlarmScheduler.ACTION_START.equals(intent.getAction())) {
            beginMonitoring(context);
        } else if (AlarmScheduler.ACTION_END.equals(intent.getAction())) {
            ScheduleStore store = new ScheduleStore(context);
            if (store.isScheduleEnabled() && AlarmScheduler.canScheduleExactAlarms(context)) {
                try {
                    AlarmScheduler.scheduleStart(context);
                } catch (IllegalStateException | SecurityException error) {
                    NotificationHelper.showStartRequired(
                            context,
                            "No se pudo programar la próxima noche. Revisa el permiso de alarmas exactas.");
                }
            }
            try {
                context.startForegroundService(new Intent(context, SleepMonitorService.class)
                        .setAction(SleepMonitorService.ACTION_END));
            } catch (IllegalStateException | SecurityException error) {
                showBlockedStart(context);
            }
        }
    }

    private static void beginMonitoring(Context context) {
        ScheduleStore store = new ScheduleStore(context);
        if (!store.isScheduleEnabled()) {
            return;
        }
        if (AlarmScheduler.canScheduleExactAlarms(context)) {
            try {
                AlarmScheduler.scheduleStart(context);
                AlarmScheduler.scheduleEnd(context);
            } catch (IllegalStateException | SecurityException error) {
                NotificationHelper.showStartRequired(
                        context,
                        "No se pudo programar el cierre del monitoreo. Revisa el permiso de alarmas exactas.");
                return;
            }
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            NotificationHelper.showStartRequired(context, "Concede el permiso de micrófono y vuelve a activar el horario.");
            return;
        }
        NotificationHelper.createChannels(context);
        try {
            context.startForegroundService(new Intent(context, SleepMonitorService.class)
                    .setAction(SleepMonitorService.ACTION_START)
                    .putExtra(SleepMonitorService.EXTRA_CLEAR_PREVIOUS_CLIPS, true));
        } catch (IllegalStateException | SecurityException error) {
            showBlockedStart(context);
        }
    }

    private static void showBlockedStart(Context context) {
        NotificationHelper.showStartRequired(
                context,
                "Android no permitió iniciar el micrófono en segundo plano. Abre Morfeo para comenzar.");
    }

}
