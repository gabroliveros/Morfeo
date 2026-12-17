package com.morfeo.app;

import android.app.DownloadManager;
import android.app.JobParameters;
import android.app.JobService;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class UpdateCheckJobService extends JobService {
    private static final String TAG = "MorfeoUpdates";
    private static final String RELEASE_URL =
            "https://api.github.com/repos/gabroliveros/Morfeo/releases/latest";
    private static final String PREFERENCES = "morfeo_updates";
    static final String DOWNLOAD_ID = "download_id";
    private volatile Thread worker;
    private volatile HttpURLConnection connection;

    @Override
    public boolean onStartJob(JobParameters parameters) {
        worker = new Thread(() -> {
            boolean retry = false;
            try {
                checkForUpdate();
            } catch (IOException error) {
                Log.e(TAG, "No se pudo consultar la versión publicada en GitHub.", error);
                retry = true;
            } catch (JSONException | SecurityException error) {
                Log.e(TAG, "La respuesta de actualización no se pudo procesar.", error);
            } finally {
                worker = null;
                jobFinished(parameters, retry);
            }
        }, "MorfeoUpdateCheck");
        worker.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters parameters) {
        Thread currentWorker = worker;
        if (currentWorker != null) {
            currentWorker.interrupt();
        }
        HttpURLConnection currentConnection = connection;
        if (currentConnection != null) {
            currentConnection.disconnect();
        }
        return true;
    }

    private void checkForUpdate() throws IOException, JSONException {
        JSONObject release = requestLatestRelease();
        if (release == null) {
            return;
        }
        String tag = release.optString("tag_name", "");
        if (compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) {
            return;
        }
        String apkUrl = findApk(release.optJSONArray("assets"));
        if (apkUrl == null) {
            Log.i(TAG, "La versión " + tag + " no incluye un APK descargable.");
            return;
        }
        try {
            URI downloadUri = new URI(apkUrl);
            if (!"https".equalsIgnoreCase(downloadUri.getScheme())
                    || !"github.com".equalsIgnoreCase(downloadUri.getHost())) {
                throw new IOException("GitHub publicó una URL de descarga no válida.");
            }
        } catch (URISyntaxException error) {
            throw new IOException("GitHub publicó una URL de descarga no válida.", error);
        }

        DownloadManager manager = getSystemService(DownloadManager.class);
        android.content.SharedPreferences preferences =
                getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        long previousDownload = preferences.getLong(DOWNLOAD_ID, -1);
        int previousStatus = getDownloadStatus(manager, previousDownload);
        if (previousStatus == DownloadManager.STATUS_PENDING
                || previousStatus == DownloadManager.STATUS_RUNNING
                || (previousStatus == DownloadManager.STATUS_SUCCESSFUL
                && tag.equals(preferences.getString("download_tag", null)))) {
            return;
        }
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle("Actualización de Morfeo")
                .setDescription("Descargando la versión " + tag)
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(
                        this, Environment.DIRECTORY_DOWNLOADS, "morfeo-update.apk");
        long downloadId = manager.enqueue(request);
        getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putLong(DOWNLOAD_ID, downloadId)
                .putString("download_tag", tag)
                .apply();
    }

    private JSONObject requestLatestRelease() throws IOException, JSONException {
        HttpURLConnection request = (HttpURLConnection) new URL(RELEASE_URL).openConnection();
        connection = request;
        request.setRequestMethod("GET");
        request.setConnectTimeout(15000);
        request.setReadTimeout(15000);
        request.setRequestProperty("Accept", "application/vnd.github+json");
        request.setRequestProperty("User-Agent", "Morfeo-Android");
        try {
            int responseCode = request.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_NOT_FOUND) {
                return null;
            }
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw new IOException("GitHub respondió con HTTP " + responseCode + ".");
            }
            try (InputStream input = request.getInputStream();
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(input, StandardCharsets.UTF_8))) {
                StringBuilder body = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    body.append(line);
                }
                return new JSONObject(body.toString());
            }
        } finally {
            connection = null;
            request.disconnect();
        }
    }

    private static String findApk(JSONArray assets) throws JSONException {
        if (assets == null) {
            return null;
        }
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String name = asset.optString("name", "").toLowerCase(Locale.ROOT);
            if (name.endsWith(".apk")) {
                return asset.optString("browser_download_url", null);
            }
        }
        return null;
    }

    private static int compareVersions(String candidate, String installed) {
        int[] left = versionParts(candidate);
        int[] right = versionParts(installed);
        if (left == null || right == null) {
            return -1;
        }
        for (int i = 0; i < 3; i++) {
            if (left[i] != right[i]) {
                return Integer.compare(left[i], right[i]);
            }
        }
        return 0;
    }

    private static int[] versionParts(String value) {
        String normalized = value.startsWith("v") || value.startsWith("V")
                ? value.substring(1) : value;
        String[] parts = normalized.split("\\.");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new int[] {
                    Integer.parseInt(parts[0]),
                    Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2])
            };
        } catch (NumberFormatException error) {
            return null;
        }
    }

    private static int getDownloadStatus(DownloadManager manager, long downloadId) {
        if (downloadId < 0) {
            return -1;
        }
        DownloadManager.Query query = new DownloadManager.Query().setFilterById(downloadId);
        try (android.database.Cursor cursor = manager.query(query)) {
            if (cursor == null || !cursor.moveToFirst()) {
                return -1;
            }
            return cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
        }
    }
}
