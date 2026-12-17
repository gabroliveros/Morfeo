package com.morfeo.app;

import android.app.JobInfo;
import android.app.JobScheduler;
import android.content.ComponentName;
import android.content.Context;

final class UpdateScheduler {
    private static final int JOB_ID = 2301;
    private static final long CHECK_INTERVAL_MILLIS = 7L * 24 * 60 * 60 * 1000;

    private UpdateScheduler() {
    }

    static void ensureScheduled(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(JOB_ID) != null) {
            return;
        }
        JobInfo job = new JobInfo.Builder(
                JOB_ID,
                new ComponentName(context, UpdateCheckJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(CHECK_INTERVAL_MILLIS)
                .setPersisted(true)
                .build();
        if (scheduler.schedule(job) != JobScheduler.RESULT_SUCCESS) {
            throw new IllegalStateException("Android no pudo programar la búsqueda de actualizaciones.");
        }
    }
}
