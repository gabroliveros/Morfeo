package com.morfeo.app;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class UpdateDownloadReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
            return;
        }
        long completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
        long expectedId = context.getSharedPreferences("morfeo_updates", Context.MODE_PRIVATE)
                .getLong(UpdateCheckJobService.DOWNLOAD_ID, -1);
        if (completedId < 0 || completedId != expectedId) {
            return;
        }

        NotificationHelper.createChannels(context);
        DownloadManager manager = context.getSystemService(DownloadManager.class);
        if (manager.getUriForDownloadedFile(completedId) == null) {
            NotificationHelper.showUpdateFailure(context);
            return;
        }
        NotificationHelper.showUpdateReady(context, completedId);
    }
}
