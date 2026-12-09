package com.morfeo.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

final class AlarmScheduler {
    static final String ACTION_START = "com.morfeo.app.action.START_MONITORING";
    static final String ACTION_END = "com.morfeo.app.action.END_MONITORING";
    private static final int START_REQUEST = 41;
    private static final int END_REQUEST = 42;

    private AlarmScheduler() {
    }

    static boolean canScheduleExactAlarms(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms();
    }

    static void scheduleStart(Context context) {
        ScheduleStore store = new ScheduleStore(context);
        scheduleAtNextTime(context, ACTION_START, START_REQUEST, store.getStartMinute());
    }

    static void scheduleEnd(Context context) {
        ScheduleStore store = new ScheduleStore(context);
        int endMinute = store.getEndMinute();
        int startMinute = store.getStartMinute();
        Calendar now = Calendar.getInstance();
        int nowMinute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        Calendar target = Calendar.getInstance();
        target.set(Calendar.HOUR_OF_DAY, endMinute / 60);
        target.set(Calendar.MINUTE, endMinute % 60);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);
        if (endMinute <= startMinute) {
            target.add(Calendar.DAY_OF_YEAR, 1);
        } else if (target.getTimeInMillis() <= System.currentTimeMillis()) {
            if (nowMinute >= endMinute) {
                target.setTimeInMillis(System.currentTimeMillis() + 1000);
            } else {
                target.add(Calendar.DAY_OF_YEAR, 1);
            }
        }
        setExact(context, ACTION_END, END_REQUEST, target.getTimeInMillis());
    }

    static void cancel(Context context) {
        cancelStart(context);
        cancelEnd(context);
    }

    static void cancelStart(Context context) {
        cancelAlarm(context, ACTION_START, START_REQUEST);
    }

    static void cancelEnd(Context context) {
        cancelAlarm(context, ACTION_END, END_REQUEST);
    }

    private static void scheduleAtNextTime(Context context, String action, int requestCode, int minute) {
        Calendar target = Calendar.getInstance();
        target.set(Calendar.HOUR_OF_DAY, minute / 60);
        target.set(Calendar.MINUTE, minute % 60);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);
        if (target.getTimeInMillis() <= System.currentTimeMillis()) {
            target.add(Calendar.DAY_OF_YEAR, 1);
        }
        setExact(context, action, requestCode, target.getTimeInMillis());
    }

    private static void setExact(Context context, String action, int requestCode, long triggerAtMillis) {
        if (!canScheduleExactAlarms(context)) {
            throw new IllegalStateException("Android no ha concedido permiso para alarmas exactas.");
        }
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        manager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent(context, action, requestCode));
    }

    private static void cancelAlarm(Context context, String action, int requestCode) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        manager.cancel(pendingIntent(context, action, requestCode));
    }

    private static PendingIntent pendingIntent(Context context, String action, int requestCode) {
        Intent intent = new Intent(context, MonitorAlarmReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
