package com.morfeo.app;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ScheduleWindowTest {
    @Test
    public void checksDaytimeScheduleBoundaries() {
        assertFalse(ScheduleWindow.isActive(9 * 60, 17 * 60, 9 * 60 - 1));
        assertTrue(ScheduleWindow.isActive(9 * 60, 17 * 60, 9 * 60));
        assertTrue(ScheduleWindow.isActive(9 * 60, 17 * 60, 16 * 60 + 59));
        assertFalse(ScheduleWindow.isActive(9 * 60, 17 * 60, 17 * 60));
    }

    @Test
    public void checksOvernightScheduleAcrossMidnight() {
        assertFalse(ScheduleWindow.isActive(22 * 60, 7 * 60, 21 * 60 + 59));
        assertTrue(ScheduleWindow.isActive(22 * 60, 7 * 60, 22 * 60));
        assertTrue(ScheduleWindow.isActive(22 * 60, 7 * 60, 6 * 60 + 59));
        assertFalse(ScheduleWindow.isActive(22 * 60, 7 * 60, 7 * 60));
    }
}
