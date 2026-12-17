package com.morfeo.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            UpdateScheduler.ensureScheduled(context);
        } catch (IllegalStateException | SecurityException error) {
            Log.e("MorfeoUpdates", "No se pudo restaurar la búsqueda semanal de actualizaciones.", error);
        }
        if ((Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || Intent.ACTION_TIME_CHANGED.equals(intent.getAction())
                || Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction()))
                && new ScheduleStore(context).isScheduleEnabled()
                && AlarmScheduler.canScheduleExactAlarms(context)) {
            try {
                AlarmScheduler.scheduleStart(context);
            } catch (IllegalStateException | SecurityException error) {
                NotificationHelper.showStartRequired(
                        context,
                        "No se pudo restaurar el horario tras reiniciar. Revisa las alarmas exactas.");
            }
        }
    }
}
