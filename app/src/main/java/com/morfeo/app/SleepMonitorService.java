package com.morfeo.app;

import android.Manifest;
import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.IBinder;

import java.io.IOException;
import java.security.GeneralSecurityException;

public final class SleepMonitorService extends Service {
    private static final int SAMPLE_RATE = 16000;
    private static final int FRAME_SAMPLES = 2048;
    static volatile boolean isCapturing;
    private volatile boolean recording;
    private volatile AudioRecord audioRecord;
    private Thread captureThread;
    private int savedCount;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationHelper.createChannels(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (recording) {
            return START_STICKY;
        }
        Notification notification = NotificationHelper.monitoring(this);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                        NotificationHelper.MONITORING_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NotificationHelper.MONITORING_ID, notification);
            }
        } catch (IllegalStateException | SecurityException error) {
            NotificationHelper.showStartRequired(
                    this,
                    "Android no permitió activar el micrófono en segundo plano. Abre Morfeo para comenzar.");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopForeground(true);
            NotificationHelper.showStartRequired(this, "Concede el permiso de micrófono para iniciar.");
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            EncryptedClipStore clipStore = new EncryptedClipStore(this);
            clipStore.deleteAll();
            savedCount = 0;
            recording = true;
            isCapturing = true;
            captureThread = new Thread(() -> capture(clipStore), "MorfeoAudioCapture");
            captureThread.start();
        } catch (IOException error) {
            failBeforeCapture("No se pudo preparar el almacenamiento privado: " + error.getMessage());
        }
        return START_NOT_STICKY;
    }

    private void capture(EncryptedClipStore clipStore) {
        String failure = null;
        AudioRecord recorder = null;
        AcousticDetector detector = new AcousticDetector();
        try {
            int minimumBuffer = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (minimumBuffer <= 0) {
                throw new IllegalStateException("El micrófono no admite el formato de audio requerido.");
            }
            recorder = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minimumBuffer, FRAME_SAMPLES * 4));
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IllegalStateException("No se pudo inicializar el micrófono.");
            }
            audioRecord = recorder;
            recorder.startRecording();
            short[] frame = new short[FRAME_SAMPLES];
            while (recording) {
                int count = recorder.read(frame, 0, frame.length, AudioRecord.READ_BLOCKING);
                if (!recording) {
                    break;
                }
                if (count < 0) {
                    throw new IllegalStateException("La lectura del micrófono falló (" + count + ").");
                }
                AcousticDetector.Event event = detector.accept(frame, count);
                if (event != null) {
                    clipStore.save(event.kind, event.samples, event.samples.length);
                    savedCount++;
                }
            }
            AcousticDetector.Event finalEvent = detector.finish();
            if (finalEvent != null) {
                clipStore.save(finalEvent.kind, finalEvent.samples, finalEvent.samples.length);
                savedCount++;
            }
        } catch (SecurityException
                 | IOException
                 | GeneralSecurityException
                 | IllegalStateException
                 | IllegalArgumentException error) {
            failure = "El monitoreo se detuvo: " + error.getMessage();
        } finally {
            recording = false;
            isCapturing = false;
            audioRecord = null;
            if (recorder != null) {
                recorder.release();
            }
            NotificationHelper.removeMonitoring(this);
            if (failure == null) {
                NotificationHelper.showReportReady(this, savedCount + " fragmento(s) cifrado(s) disponibles para revisar.");
            } else {
                NotificationHelper.showStartRequired(this, failure);
            }
            stopSelf();
        }
    }

    private void failBeforeCapture(String message) {
        recording = false;
        isCapturing = false;
        stopForeground(true);
        NotificationHelper.showStartRequired(this, message);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        recording = false;
        AudioRecord recorder = audioRecord;
        if (recorder != null) {
            try {
                recorder.stop();
            } catch (IllegalStateException ignored) {
                // The capture thread may already have stopped the recorder.
            }
        }
        if (captureThread == null) {
            isCapturing = false;
        }
        stopForeground(true);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
