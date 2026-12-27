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
import java.util.Calendar;

public final class SleepMonitorService extends Service {
    static final String ACTION_SCHEDULE = "com.morfeo.app.action.SCHEDULE_MONITORING";
    static final String ACTION_START = "com.morfeo.app.action.START_MONITORING";
    static final String ACTION_END = "com.morfeo.app.action.END_MONITORING";
    static final String EXTRA_CLEAR_PREVIOUS_CLIPS = "clear_previous_clips";
    private static final int SAMPLE_RATE = 16000;
    private static final int FRAME_SAMPLES = 2048;
    static volatile boolean isCapturing;
    static volatile long capturedSampleCount;
    static volatile double currentInputRms;
    static volatile double peakInputRms;
    private volatile boolean recording;
    private volatile AudioRecord audioRecord;
    private Thread captureThread;
    private int savedCount;
    private boolean foregroundStarted;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationHelper.createChannels(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        ScheduleStore scheduleStore = new ScheduleStore(this);

        if (ACTION_END.equals(action)) {
            boolean wasRecording = recording;
            stopCapture();
            if (scheduleStore.isScheduleEnabled()) {
                if (!startForegroundIfNeeded(true)) {
                    return START_NOT_STICKY;
                }
                return START_STICKY;
            }
            if (!wasRecording) {
                stopSelf();
                return START_NOT_STICKY;
            }
            return START_STICKY;
        }

        if (ACTION_SCHEDULE.equals(action) && !scheduleStore.isScheduleEnabled()) {
            stopSelf();
            return START_NOT_STICKY;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            NotificationHelper.showStartRequired(this, "Concede el permiso de micrófono para iniciar.");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!startForegroundIfNeeded(scheduleStore.isScheduleEnabled())) {
            return START_NOT_STICKY;
        }

        if (ACTION_SCHEDULE.equals(action)) {
            NotificationHelper.updateMonitoring(
                    this,
                    recording
                            ? NotificationHelper.monitoring(this)
                            : NotificationHelper.scheduledStandby(this));
            return START_STICKY;
        }
        if (intent == null) {
            if (!scheduleStore.isScheduleEnabled()) {
                stopSelf();
                return START_NOT_STICKY;
            }
            if (isInsideSchedule(scheduleStore)) {
                startCapture(false);
            } else {
                NotificationHelper.updateMonitoring(
                        this, NotificationHelper.scheduledStandby(this));
            }
        } else {
            startCapture(intent.getBooleanExtra(EXTRA_CLEAR_PREVIOUS_CLIPS, true));
        }
        return START_STICKY;
    }

    private boolean startForegroundIfNeeded(boolean scheduled) {
        if (foregroundStarted) {
            return true;
        }
        Notification notification = scheduled
                ? NotificationHelper.scheduledStandby(this)
                : NotificationHelper.monitoring(this);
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
                    "Android no pudo preparar el monitoreo. Abre Morfeo y vuelve a activar el horario.");
            stopSelf();
            return false;
        }
        foregroundStarted = true;
        return true;
    }

    private void startCapture(boolean clearPreviousClips) {
        if (recording) {
            return;
        }
        try {
            EncryptedClipStore clipStore = new EncryptedClipStore(this);
            if (clearPreviousClips) {
                clipStore.deleteAll();
            }
            savedCount = 0;
            capturedSampleCount = 0;
            currentInputRms = 0;
            peakInputRms = 0;
            recording = true;
            isCapturing = true;
            NotificationHelper.updateMonitoring(this, NotificationHelper.monitoring(this));
            captureThread = new Thread(() -> capture(clipStore), "MorfeoAudioCapture");
            captureThread.start();
        } catch (IOException error) {
            failBeforeCapture("No se pudo preparar el almacenamiento privado: " + error.getMessage());
        }
    }

    private static boolean isInsideSchedule(ScheduleStore store) {
        Calendar now = Calendar.getInstance();
        int minuteOfDay = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return ScheduleWindow.isActive(
                store.getStartMinute(), store.getEndMinute(), minuteOfDay);
    }

    private void stopCapture() {
        recording = false;
        AudioRecord recorder = audioRecord;
        if (recorder != null) {
            try {
                recorder.stop();
            } catch (IllegalStateException ignored) {
                // The capture thread may already have stopped the recorder.
            }
        }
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
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minimumBuffer, FRAME_SAMPLES * 4));
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IllegalStateException("No se pudo inicializar el micrófono.");
            }
            audioRecord = recorder;
            recorder.startRecording();
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                throw new IllegalStateException("El micrófono no inició la captura.");
            }
            short[] frame = new short[FRAME_SAMPLES];
            while (recording) {
                int count = recorder.read(frame, 0, frame.length, AudioRecord.READ_BLOCKING);
                if (!recording) {
                    break;
                }
                if (count < 0) {
                    throw new IllegalStateException("La lectura del micrófono falló (" + count + ").");
                }
                if (count == 0) {
                    throw new IllegalStateException("El micrófono no entregó muestras de audio.");
                }
                AcousticDetector.Event event = detector.accept(frame, count);
                capturedSampleCount += count;
                currentInputRms = detector.getLastRms();
                peakInputRms = Math.max(peakInputRms, detector.getLastPeak());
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
            boolean scheduled = new ScheduleStore(this).isScheduleEnabled();
            if (scheduled) {
                NotificationHelper.updateMonitoring(
                        this, NotificationHelper.scheduledStandby(this));
            } else {
                NotificationHelper.removeMonitoring(this);
                stopForeground(true);
                foregroundStarted = false;
                stopSelf();
            }
            if (failure == null) {
                double seconds = (double) capturedSampleCount / SAMPLE_RATE;
                NotificationHelper.showReportReady(
                        this,
                        savedCount + " fragmento(s); "
                                + String.format(
                                        java.util.Locale.getDefault(),
                                        "%.1f s de audio, pico %.1f%%.",
                                        seconds,
                                        peakInputRms * 100));
            } else {
                NotificationHelper.showStartRequired(this, failure);
            }
        }
    }

    private void failBeforeCapture(String message) {
        recording = false;
        isCapturing = false;
        if (new ScheduleStore(this).isScheduleEnabled()) {
            NotificationHelper.updateMonitoring(
                    this, NotificationHelper.scheduledStandby(this));
        } else {
            stopForeground(true);
            foregroundStarted = false;
        }
        NotificationHelper.showStartRequired(this, message);
        if (!new ScheduleStore(this).isScheduleEnabled()) {
            stopSelf();
        }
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
        if (foregroundStarted) {
            stopForeground(true);
            foregroundStarted = false;
        }
        NotificationHelper.removeMonitoring(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
