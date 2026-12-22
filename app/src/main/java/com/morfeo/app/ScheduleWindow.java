package com.morfeo.app;

final class ScheduleWindow {
    private ScheduleWindow() {
    }

    static boolean isActive(int startMinute, int endMinute, int minuteOfDay) {
        if (startMinute == endMinute) {
            return true;
        }
        if (startMinute < endMinute) {
            return minuteOfDay >= startMinute && minuteOfDay < endMinute;
        }
        return minuteOfDay >= startMinute || minuteOfDay < endMinute;
    }
}
