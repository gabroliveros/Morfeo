package com.morfeo.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

public final class UpdateInstallActivity extends Activity {
    private boolean waitingForInstallPermission;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !getPackageManager().canRequestPackageInstalls()) {
            waitingForInstallPermission = true;
            try {
                startActivity(new Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException | SecurityException error) {
                Toast.makeText(this, "Permite instalar actualizaciones desde Morfeo en Ajustes.", Toast.LENGTH_LONG).show();
                finish();
            }
            return;
        }
        openInstaller();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingForInstallPermission
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && getPackageManager().canRequestPackageInstalls()) {
            waitingForInstallPermission = false;
            openInstaller();
        }
    }

    private void openInstaller() {
        long downloadId = getIntent().getLongExtra(
                NotificationHelper.EXTRA_UPDATE_DOWNLOAD_ID, -1);
        Uri apk = getSystemService(DownloadManager.class).getUriForDownloadedFile(downloadId);
        if (apk == null) {
            Toast.makeText(this, "No se encontró el APK descargado.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Intent install = new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(apk, "application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(install);
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(this, "Android no pudo abrir el instalador del APK.", Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
