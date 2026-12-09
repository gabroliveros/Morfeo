package com.morfeo.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

final class ScheduleStore {
    private static final String PREFS = "morfeo_preferences";
    private static final String START_MINUTE = "start_minute";
    private static final String END_MINUTE = "end_minute";
    private static final String SCHEDULE_ENABLED = "schedule_enabled";

    private final SharedPreferences preferences;

    ScheduleStore(Context context) {
        preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    int getStartMinute() {
        return preferences.getInt(START_MINUTE, 22 * 60 + 30);
    }

    int getEndMinute() {
        return preferences.getInt(END_MINUTE, 7 * 60);
    }

    boolean isScheduleEnabled() {
        return preferences.getBoolean(SCHEDULE_ENABLED, false);
    }

    void setStartMinute(int minute) {
        preferences.edit().putInt(START_MINUTE, clampMinute(minute)).apply();
    }

    void setEndMinute(int minute) {
        preferences.edit().putInt(END_MINUTE, clampMinute(minute)).apply();
    }

    void setScheduleEnabled(boolean enabled) {
        preferences.edit().putBoolean(SCHEDULE_ENABLED, enabled).apply();
    }

    private static int clampMinute(int minute) {
        return Math.max(0, Math.min(23 * 60 + 59, minute));
    }
}
