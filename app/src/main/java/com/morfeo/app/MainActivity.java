package com.morfeo.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.CheckBox;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQUEST_PERMISSIONS = 20;
    private static final int REQUEST_EXPORT_SELECTED = 22;
    private static final int COLOR_BG = 0xFF10111E;
    private static final int COLOR_SURFACE = 0xFF1C1D2D;
    private static final int COLOR_LIGHT = 0xFF282A3D;
    private static final int COLOR_LAVENDER = 0xFFC6B9FF;
    private static final int COLOR_MINT = 0xFF9BE7D3;
    private static final int COLOR_PRIMARY_TEXT = 0xFFF5F2FF;
    private static final int COLOR_SECONDARY_TEXT = 0xFFAAA8BE;

    private final ExecutorService audioExecutor = Executors.newSingleThreadExecutor();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Set<String> selectedClipNames = new HashSet<>();
    private final Map<String, TextView> playbackButtons = new HashMap<>();
    private final Runnable monitoringStateRefresh = new Runnable() {
        @Override
        public void run() {
            boolean monitoring = SleepMonitorService.isCapturing;
            if (monitoring) {
                monitoringStartPending = false;
            }
            boolean startTimedOut = monitoringStartPending
                    && System.currentTimeMillis() >= monitoringStartDeadline;
            if (startTimedOut) {
                monitoringStartPending = false;
            }
            refreshScreen();
            if (monitoring || (monitoringStartPending && !startTimedOut)) {
                uiHandler.postDelayed(this, monitoring ? 1000 : 250);
            } else if (startTimedOut) {
                showStatus("No se activó el micrófono. Revisa el permiso y las notificaciones de Morfeo.");
            }
        }
    };
    private ScheduleStore scheduleStore;
    private LinearLayout eventList;
    private TextView statusTitle;
    private TextView statusDescription;
    private TextView startTime;
    private TextView endTime;
    private TextView scheduleButton;
    private TextView monitorButton;
    private TextView scheduleStatus;
    private TextView reportCount;
    private TextView saveSelectedButton;
    private String pendingAction;
    private boolean waitingForExactAlarmSettings;
    private boolean monitoringStartPending;
    private long monitoringStartDeadline;
    private List<EncryptedClipStore.AudioClip> pendingSelectedExports;
    private volatile AudioTrack audioTrack;
    private volatile long playbackToken;
    private volatile String playingClipName;
    private volatile boolean playbackPaused;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        scheduleStore = new ScheduleStore(this);
        NotificationHelper.createChannels(this);
        if (!scheduleStore.isScheduleEnabled()) {
            AlarmScheduler.cancel(this);
        }
        setContentView(createScreen());
        refreshScreen();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingForExactAlarmSettings) {
            waitingForExactAlarmSettings = false;
            if (AlarmScheduler.canScheduleExactAlarms(this)) {
                continuePendingAction();
            } else {
                pendingAction = null;
                showStatus("Activa las alarmas exactas en Ajustes para respetar el horario elegido.");
            }
        }
        if (scheduleStore.isScheduleEnabled()) {
            try {
                ensureScheduledMonitoring(false);
            } catch (IllegalStateException | SecurityException error) {
                showStatus("No se pudo reactivar el monitoreo programado: " + error.getMessage());
            }
        }
        refreshScreen();
    }

    @Override
    protected void onDestroy() {
        stopPlayback();
        audioExecutor.shutdownNow();
        uiHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private View createScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(COLOR_BG);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            int topInset;
            int bottomInset;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets systemBars = insets.getInsets(WindowInsets.Type.systemBars());
                topInset = systemBars.top;
                bottomInset = systemBars.bottom;
            } else {
                topInset = insets.getSystemWindowInsetTop();
                bottomInset = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(0, topInset, 0, bottomInset);
            return insets;
        });

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(18), dp(22), dp(28));
        scroll.addView(page);

        TextView eyebrow = text("TU RITUAL DE DESCANSO", 11, COLOR_MINT, true);
        eyebrow.setLetterSpacing(0.13f);
        page.addView(eyebrow);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setPadding(0, dp(7), 0, dp(18));
        page.addView(heading);
        LinearLayout titleColumn = new LinearLayout(this);
        titleColumn.setOrientation(LinearLayout.VERTICAL);
        heading.addView(titleColumn, new LinearLayout.LayoutParams(0, -2, 1));
        titleColumn.addView(text("Morfeo", 36, COLOR_PRIMARY_TEXT, true));
        TextView subtitle = text("Escucha lo importante. Olvida el resto.", 14, COLOR_SECONDARY_TEXT, false);
        titleColumn.addView(subtitle);
        MoonView moon = new MoonView();
        LinearLayout.LayoutParams moonParams = new LinearLayout.LayoutParams(dp(64), dp(64));
        moonParams.leftMargin = dp(8);
        heading.addView(moon, moonParams);

        LinearLayout statusCard = card();
        statusCard.setPadding(dp(18), dp(17), dp(18), dp(18));
        page.addView(statusCard, bottomMargin(17));
        LinearLayout statusHeader = new LinearLayout(this);
        statusHeader.setGravity(Gravity.CENTER_VERTICAL);
        statusCard.addView(statusHeader);
        View statusDot = new View(this);
        statusDot.setBackground(round(COLOR_MINT, 100));
        statusHeader.addView(statusDot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        TextView tonight = text("  ESTA NOCHE", 11, COLOR_MINT, true);
        tonight.setLetterSpacing(0.1f);
        statusHeader.addView(tonight);
        statusTitle = text("Listo para descansar", 21, COLOR_PRIMARY_TEXT, true);
        LinearLayout.LayoutParams statusTitleParams = bottomMargin(5);
        statusTitleParams.topMargin = dp(11);
        statusCard.addView(statusTitle, statusTitleParams);
        statusDescription = text("El micrófono permanece apagado hasta que empiece tu horario.", 13, COLOR_SECONDARY_TEXT, false);
        statusCard.addView(statusDescription);

        monitorButton = button("Comenzar a escuchar", COLOR_LAVENDER, COLOR_BG);
        monitorButton.setOnClickListener(view -> {
            if (monitoringStartPending) {
                return;
            }
            if (SleepMonitorService.isCapturing) {
                stopMonitoring();
            } else {
                requestPermissionsFor("start");
            }
        });
        LinearLayout.LayoutParams monitorButtonParams = bottomMargin(22);
        monitorButtonParams.height = dp(64);
        page.addView(monitorButton, monitorButtonParams);

        LinearLayout scheduleCard = card();
        scheduleCard.setPadding(dp(18), dp(17), dp(18), dp(17));
        page.addView(scheduleCard, bottomMargin(22));
        LinearLayout scheduleHeader = new LinearLayout(this);
        scheduleHeader.setGravity(Gravity.CENTER_VERTICAL);
        scheduleCard.addView(scheduleHeader, bottomMargin(13));
        TextView scheduleTitle = text("Horario", 19, COLOR_PRIMARY_TEXT, true);
        scheduleHeader.addView(scheduleTitle, new LinearLayout.LayoutParams(0, -2, 1));
        scheduleStatus = text("", 12, COLOR_MINT, true);
        scheduleHeader.addView(scheduleStatus);
        startTime = timeRow(scheduleCard, "INICIO", true);
        endTime = timeRow(scheduleCard, "FIN", false);
        scheduleButton = button("Activar horario", COLOR_LIGHT, COLOR_LAVENDER);
        scheduleButton.setOnClickListener(view -> {
            if (scheduleStore.isScheduleEnabled()) {
                boolean monitoring = SleepMonitorService.isCapturing;
                scheduleStore.setScheduleEnabled(false);
                AlarmScheduler.cancel(this);
                if (!monitoring) {
                    stopService(new Intent(this, SleepMonitorService.class));
                }
                showStatus("Horario desactivado.");
                refreshScreen();
            } else {
                requestPermissionsFor("schedule");
            }
        });
        LinearLayout.LayoutParams scheduleButtonParams = new LinearLayout.LayoutParams(-1, dp(47));
        scheduleButtonParams.topMargin = dp(14);
        scheduleCard.addView(scheduleButton, scheduleButtonParams);

        TextView privacy = text(
                "PRIVADO POR DISEÑO  ·  El análisis ocurre en este teléfono. "
                        + "Los fragmentos detectados se cifran y se borran al iniciar la siguiente noche.",
                12,
                COLOR_SECONDARY_TEXT,
                false);
        privacy.setPadding(dp(3), 0, dp(3), dp(22));
        page.addView(privacy);

        LinearLayout reportCard = card();
        reportCard.setPadding(dp(18), dp(17), dp(18), dp(18));
        page.addView(reportCard);
        LinearLayout reportHeader = new LinearLayout(this);
        reportHeader.setGravity(Gravity.CENTER_VERTICAL);
        reportCard.addView(reportHeader, bottomMargin(4));
        reportHeader.addView(text("Reporte de la noche", 19, COLOR_PRIMARY_TEXT, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        reportCount = text("", 12, COLOR_MINT, true);
        reportHeader.addView(reportCount);
        TextView reportHint = text(
                "Selecciona los fragmentos que quieras y guárdalos juntos al terminar.",
                13,
                COLOR_SECONDARY_TEXT,
                false);
        reportCard.addView(reportHint, bottomMargin(8));
        eventList = new LinearLayout(this);
        eventList.setOrientation(LinearLayout.VERTICAL);
        reportCard.addView(eventList);

        TextView limitation = text(
                "La detección acústica es aproximada; puede confundir sonidos parecidos y no sustituye una evaluación médica.",
                11,
                COLOR_SECONDARY_TEXT,
                false);
        limitation.setPadding(dp(3), dp(18), dp(3), 0);
        page.addView(limitation);
        return scroll;
    }

    private TextView timeRow(LinearLayout parent, String label, boolean isStart) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(round(COLOR_LIGHT, 14));
        LinearLayout.LayoutParams rowParams = bottomMargin(8);
        parent.addView(row, rowParams);
        TextView caption = text(label, 11, COLOR_SECONDARY_TEXT, true);
        caption.setLetterSpacing(0.08f);
        row.addView(caption, new LinearLayout.LayoutParams(0, -2, 1));
        TextView time = text("", 17, COLOR_PRIMARY_TEXT, true);
        row.addView(time);
        row.setOnClickListener(view -> {
            int current = isStart ? scheduleStore.getStartMinute() : scheduleStore.getEndMinute();
            new TimePickerDialog(this, (picker, hour, minute) -> {
                int chosenMinute = hour * 60 + minute;
                if (isStart) {
                    scheduleStore.setStartMinute(chosenMinute);
                } else {
                    scheduleStore.setEndMinute(chosenMinute);
                }
                if (scheduleStore.isScheduleEnabled()) {
                    try {
                        ensureScheduledMonitoring(false);
                    } catch (IllegalStateException | SecurityException error) {
                        showStatus("No se pudo actualizar el horario: " + error.getMessage());
                    }
                }
                refreshScreen();
            }, current / 60, current % 60, true).show();
        });
        return time;
    }

    private void refreshScreen() {
        if (statusTitle == null) {
            return;
        }
        boolean monitoring = SleepMonitorService.isCapturing;
        boolean scheduled = scheduleStore.isScheduleEnabled();
        statusTitle.setText(monitoringStartPending
                ? "Activando el micrófono"
                : monitoring ? "Morfeo está escuchando" : scheduled ? "Tu horario está preparado" : "Listo para descansar");
        statusDescription.setText(monitoringStartPending
                ? "Preparando una prueba de grabación..."
                : monitoring
                ? String.format(
                        Locale.getDefault(),
                        "Audio recibido: %.1f s · nivel actual %.1f%% · pico %.1f%%. Solo guarda voz o ronquidos.",
                        (double) SleepMonitorService.capturedSampleCount / 16000,
                        SleepMonitorService.currentInputRms * 100,
                        SleepMonitorService.peakInputRms * 100)
                : scheduled
                ? "El micrófono se encenderá en tu horario. Morfeo mantiene el servicio preparado."
                : SleepMonitorService.capturedSampleCount > 0
                ? String.format(
                        Locale.getDefault(),
                        "Horario desactivado; las horas visibles están guardadas. Última prueba: %.1f s de audio, pico %.1f%%.",
                        (double) SleepMonitorService.capturedSampleCount / 16000,
                        SleepMonitorService.peakInputRms * 100)
                : "Horario desactivado; las horas visibles están guardadas. Puedes iniciar una prueba manual.");
        monitorButton.setText(monitoringStartPending
                ? "Iniciando..."
                : monitoring ? "Detener monitoreo" : "Comenzar a escuchar");
        monitorButton.setEnabled(!monitoringStartPending);
        startTime.setText(formatMinute(scheduleStore.getStartMinute()));
        endTime.setText(formatMinute(scheduleStore.getEndMinute()));
        scheduleButton.setText(scheduled ? "Desactivar horario" : "Activar horario");
        scheduleStatus.setText(scheduled ? "ACTIVO" : "DESACTIVADO");
        renderClips();
    }

    private void renderClips() {
        eventList.removeAllViews();
        playbackButtons.clear();
        saveSelectedButton = null;
        List<EncryptedClipStore.AudioClip> clips;
        try {
            clips = new EncryptedClipStore(this).list();
        } catch (IOException error) {
            reportCount.setText(R.string.report_error);
            eventList.addView(text(
                    getString(R.string.report_read_error, error.getMessage()),
                    13,
                    COLOR_SECONDARY_TEXT,
                    false));
            return;
        }
        reportCount.setText(getResources().getQuantityString(
                R.plurals.report_count, clips.size(), clips.size()));
        Set<String> availableClipNames = new HashSet<>();
        for (EncryptedClipStore.AudioClip clip : clips) {
            availableClipNames.add(clip.file.getName());
        }
        selectedClipNames.retainAll(availableClipNames);
        if (clips.isEmpty()) {
            TextView empty = text(
                    SleepMonitorService.isCapturing
                            ? "Todavía no se han detectado sonidos."
                            : "Aún no hay fragmentos. Cuando Morfeo detecte voz o ronquidos, aparecerán aquí.",
                    13,
                    COLOR_SECONDARY_TEXT,
                    false);
            empty.setPadding(0, dp(9), 0, dp(4));
            eventList.addView(empty);
            return;
        }
        for (EncryptedClipStore.AudioClip clip : clips) {
            eventList.addView(createClipRow(clip), bottomMargin(8));
        }
        updatePlaybackButtons();
        if (SleepMonitorService.isCapturing) {
            return;
        }
        saveSelectedButton = button("Guardar seleccionados", COLOR_LAVENDER, COLOR_BG);
        LinearLayout.LayoutParams saveSelectedParams = new LinearLayout.LayoutParams(-1, dp(48));
        saveSelectedParams.topMargin = dp(6);
        saveSelectedParams.bottomMargin = dp(8);
        eventList.addView(saveSelectedButton, saveSelectedParams);
        saveSelectedButton.setOnClickListener(view -> exportSelectedClips());
        updateSelectedSaveButton();
        TextView clear = button("Borrar reporte", COLOR_LIGHT, COLOR_LAVENDER);
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(-1, dp(44));
        clearParams.topMargin = dp(6);
        eventList.addView(clear, clearParams);
        clear.setOnClickListener(view -> confirmDeleteReport());
    }

    private View createClipRow(EncryptedClipStore.AudioClip clip) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(9), dp(8), dp(9));
        row.setBackground(round(COLOR_LIGHT, 13));
        CheckBox select = new CheckBox(this);
        select.setButtonTintList(ColorStateList.valueOf(
                selectedClipNames.contains(clip.file.getName()) ? COLOR_LAVENDER : COLOR_SECONDARY_TEXT));
        select.setContentDescription("Seleccionar fragmento de " + clip.kind);
        select.setChecked(selectedClipNames.contains(clip.file.getName()));
        row.addView(select, new LinearLayout.LayoutParams(dp(44), dp(48)));
        select.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                selectedClipNames.add(clip.file.getName());
            } else {
                selectedClipNames.remove(clip.file.getName());
            }
            updateSelectedSaveButton();
        });
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        details.addView(text(clip.kind, 14, COLOR_PRIMARY_TEXT, true));
        details.addView(text(
                new SimpleDateFormat("HH:mm  ·  dd MMM", Locale.getDefault()).format(new Date(clip.timestamp)),
                11,
                COLOR_SECONDARY_TEXT,
                false));
        String clipName = clip.file.getName();
        TextView play = smallButton(clipName.equals(playingClipName) && !playbackPaused ? "Ⅱ" : "▶");
        playbackButtons.put(clipName, play);
        row.addView(play, squareButtonParams());
        play.setContentDescription(clipName.equals(playingClipName) && !playbackPaused
                ? "Pausar reproducción"
                : "Reproducir fragmento");
        play.setOnClickListener(view -> togglePlayback(clip));
        return row;
    }

    private void updateSelectedSaveButton() {
        if (saveSelectedButton == null) {
            return;
        }
        int selectedCount = selectedClipNames.size();
        saveSelectedButton.setText(selectedCount == 0
                ? "Selecciona fragmentos para guardar"
                : "Guardar seleccionados (" + selectedCount + ")");
        saveSelectedButton.setEnabled(selectedCount > 0);
        saveSelectedButton.setAlpha(selectedCount > 0 ? 1f : 0.55f);
    }

    private void updatePlaybackButtons() {
        for (Map.Entry<String, TextView> entry : playbackButtons.entrySet()) {
            boolean playing = entry.getKey().equals(playingClipName) && !playbackPaused;
            entry.getValue().setText(playing ? "Ⅱ" : "▶");
            entry.getValue().setContentDescription(playing
                    ? "Pausar reproducción"
                    : "Reproducir fragmento");
        }
    }

    private void requestPermissionsFor(String action) {
        pendingAction = action;
        java.util.ArrayList<String> missing = new java.util.ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (missing.isEmpty()) {
            continuePendingAction();
        } else {
            requestPermissions(missing.toArray(new String[0]), REQUEST_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_PERMISSIONS) {
            return;
        }
        boolean allGranted = grantResults.length > 0;
        for (String permission : permissions) {
            allGranted &= checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
        }
        if (allGranted) {
            continuePendingAction();
        } else {
            pendingAction = null;
            showStatus("Concede micrófono y notificaciones para usar el monitoreo de forma visible.");
        }
    }

    private void continuePendingAction() {
        if ("start".equals(pendingAction)) {
            pendingAction = null;
            startMonitoring();
        } else if ("schedule".equals(pendingAction)) {
            if (!AlarmScheduler.canScheduleExactAlarms(this)) {
                requestExactAlarmAccess();
                return;
            }
            pendingAction = null;
            enableSchedule();
        }
    }

    private void requestExactAlarmAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            enableSchedule();
            return;
        }
        waitingForExactAlarmSettings = true;
        showStatus("Permite las alarmas exactas para que Morfeo respete el horario.");
        try {
            startActivity(new Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException error) {
            waitingForExactAlarmSettings = false;
            pendingAction = null;
            showStatus("No se pudieron abrir los ajustes de alarmas exactas.");
        }
    }

    private void enableSchedule() {
        try {
            scheduleStore.setScheduleEnabled(true);
            ensureScheduledMonitoring(true);
            showStatus("Horario activado. El micrófono se encenderá y apagará automáticamente.");
        } catch (IllegalStateException | SecurityException error) {
            scheduleStore.setScheduleEnabled(false);
            AlarmScheduler.cancel(this);
            stopService(new Intent(this, SleepMonitorService.class));
            showStatus("No se pudo activar el horario: " + error.getMessage());
        }
        refreshScreen();
    }

    private void ensureScheduledMonitoring(boolean clearPreviousClips) {
        AlarmScheduler.scheduleStart(this);
        boolean monitoring = SleepMonitorService.isCapturing;
        boolean withinSchedule = AlarmScheduler.isWithinSchedule(this);
        if (monitoring || withinSchedule) {
            AlarmScheduler.scheduleEnd(this);
        }
        String action = withinSchedule && !monitoring
                ? SleepMonitorService.ACTION_START
                : SleepMonitorService.ACTION_SCHEDULE;
        Intent service = new Intent(this, SleepMonitorService.class)
                .setAction(action)
                .putExtra(
                        SleepMonitorService.EXTRA_CLEAR_PREVIOUS_CLIPS,
                        clearPreviousClips && withinSchedule && !monitoring);
        startForegroundService(service);
    }

    private void startMonitoring() {
        if (SleepMonitorService.isCapturing || monitoringStartPending) {
            return;
        }
        monitoringStartPending = true;
        monitoringStartDeadline = System.currentTimeMillis() + 15000;
        refreshScreen();
        try {
            Intent service = new Intent(this, SleepMonitorService.class)
                    .putExtra(SleepMonitorService.EXTRA_CLEAR_PREVIOUS_CLIPS, true);
            startForegroundService(service);
        } catch (IllegalStateException | SecurityException error) {
            monitoringStartPending = false;
            uiHandler.removeCallbacks(monitoringStateRefresh);
            refreshScreen();
            showStatus("Android no permitió iniciar el micrófono: " + error.getMessage());
            return;
        }
        uiHandler.removeCallbacks(monitoringStateRefresh);
        uiHandler.post(monitoringStateRefresh);
    }

    private void stopMonitoring() {
        try {
            startForegroundService(new Intent(this, SleepMonitorService.class)
                    .setAction(SleepMonitorService.ACTION_END));
        } catch (IllegalStateException | SecurityException error) {
            showStatus("No se pudo detener el monitoreo correctamente: " + error.getMessage());
        }
        monitoringStartPending = false;
        uiHandler.removeCallbacks(monitoringStateRefresh);
        uiHandler.post(monitoringStateRefresh);
    }

    private void exportSelectedClips() {
        if (SleepMonitorService.isCapturing) {
            showStatus("Detén el monitoreo antes de guardar el reporte.");
            return;
        }
        if (selectedClipNames.isEmpty()) {
            showStatus("Selecciona al menos un fragmento.");
            return;
        }
        try {
            List<EncryptedClipStore.AudioClip> selected = new ArrayList<>();
            for (EncryptedClipStore.AudioClip clip : new EncryptedClipStore(this).list()) {
                if (selectedClipNames.contains(clip.file.getName())) {
                    selected.add(clip);
                }
            }
            if (selected.isEmpty()) {
                showStatus("Los fragmentos seleccionados ya no están disponibles.");
                refreshScreen();
                return;
            }
            pendingSelectedExports = selected;
            Intent chooseFolder = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            chooseFolder.addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(chooseFolder, REQUEST_EXPORT_SELECTED);
        } catch (IOException error) {
            showStatus("No se pudo leer el reporte: " + error.getMessage());
        } catch (ActivityNotFoundException error) {
            showStatus("No hay un selector de carpetas disponible en este teléfono.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_EXPORT_SELECTED) {
            return;
        }
        List<EncryptedClipStore.AudioClip> selected = pendingSelectedExports;
        pendingSelectedExports = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null || selected == null) {
            return;
        }
        Uri treeUri = data.getData();
        audioExecutor.execute(() -> exportSelectedClipsToFolder(treeUri, selected));
    }

    private void exportSelectedClipsToFolder(
            Uri treeUri, List<EncryptedClipStore.AudioClip> clips) {
        int exportedCount = 0;
        String failure = null;
        try {
            String treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri folder = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId);
            EncryptedClipStore clipStore = new EncryptedClipStore(this);
            for (EncryptedClipStore.AudioClip clip : clips) {
                Uri destination = null;
                try {
                    String fileName = "Morfeo-" + clip.timestamp + "-"
                            + clip.kind.toLowerCase(Locale.ROOT) + ".wav";
                    destination = DocumentsContract.createDocument(
                            getContentResolver(), folder, "audio/wav", fileName);
                    if (destination == null) {
                        throw new IOException("El teléfono no pudo crear el archivo WAV.");
                    }
                    try (OutputStream output = getContentResolver().openOutputStream(destination, "w")) {
                        if (output == null) {
                            throw new IOException("No se pudo abrir el archivo WAV de destino.");
                        }
                        clipStore.exportWav(clip, output);
                    }
                    exportedCount++;
                } catch (IOException | GeneralSecurityException | SecurityException error) {
                    failure = error.getMessage();
                    if (destination != null) {
                        try {
                            DocumentsContract.deleteDocument(getContentResolver(), destination);
                        } catch (IOException | SecurityException cleanupError) {
                            error.addSuppressed(cleanupError);
                        }
                    }
                    break;
                }
            }
        } catch (IOException | IllegalArgumentException | SecurityException error) {
            failure = error.getMessage();
        }
        int savedCount = exportedCount;
        String failureMessage = failure;
        runOnUiThread(() -> {
            if (failureMessage == null) {
                selectedClipNames.clear();
                refreshScreen();
                showStatus(savedCount + " archivo(s) WAV guardado(s) en la carpeta elegida.");
            } else if (savedCount == 0) {
                showStatus("No se pudo guardar el reporte: " + failureMessage);
            } else {
                showStatus("Se guardaron " + savedCount + " de " + clips.size()
                        + " archivos; el resto falló: " + failureMessage);
            }
        });
    }

    private void togglePlayback(EncryptedClipStore.AudioClip clip) {
        if (clip.file.getName().equals(playingClipName)) {
            AudioTrack current = audioTrack;
            if (current == null) {
                stopPlayback();
                return;
            }
            try {
                if (playbackPaused) {
                    current.play();
                    playbackPaused = false;
                } else {
                    current.pause();
                    playbackPaused = true;
                }
                updatePlaybackButtons();
            } catch (IllegalStateException error) {
                stopPlayback();
                showStatus("No se pudo cambiar el estado de reproducción: " + error.getMessage());
            }
            return;
        }
        stopPlayback();
        playingClipName = clip.file.getName();
        long requestToken = playbackToken;
        updatePlaybackButtons();
        audioExecutor.execute(() -> playClip(clip, requestToken));
    }

    private void playClip(EncryptedClipStore.AudioClip clip, long requestToken) {
        AudioTrack player = null;
        try {
            byte[] wav = new EncryptedClipStore(this).readWav(clip);
            int sampleCount = PcmWavWriter.validateSourceWav(wav);
            ByteBuffer pcm = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
            pcm.position(44);
            short[] monoSamples = new short[sampleCount];
            for (int i = 0; i < sampleCount; i++) {
                monoSamples[i] = pcm.getShort();
            }
            long stereoSampleCount = (long) sampleCount * 44100 / 16000;
            if (stereoSampleCount > Integer.MAX_VALUE / 2) {
                throw new IOException("El fragmento es demasiado largo para reproducirlo.");
            }
            short[] samples = new short[(int) stereoSampleCount * 2];
            for (int i = 0; i < stereoSampleCount; i++) {
                double sourcePosition = (double) i * 16000 / 44100;
                int firstIndex = Math.min((int) sourcePosition, sampleCount - 1);
                int secondIndex = Math.min(firstIndex + 1, sampleCount - 1);
                double fraction = sourcePosition - firstIndex;
                short sample = (short) Math.round(
                        monoSamples[firstIndex]
                                + (monoSamples[secondIndex] - monoSamples[firstIndex]) * fraction);
                samples[i * 2] = sample;
                samples[i * 2 + 1] = sample;
            }
            int minimum = AudioTrack.getMinBufferSize(
                    44100, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            if (minimum <= 0) {
                throw new IOException("El dispositivo no admite la reproducción de audio.");
            }
            player = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(44100)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build())
                    .setBufferSizeInBytes(Math.max(minimum, 16384))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            if (requestToken != playbackToken) {
                player.release();
                return;
            }
            audioTrack = player;
            player.play();
            int offset = 0;
            while (offset < samples.length && requestToken == playbackToken) {
                int count = player.write(samples, offset, samples.length - offset, AudioTrack.WRITE_BLOCKING);
                if (count < 0 && requestToken != playbackToken) {
                    break;
                }
                if (count <= 0) {
                    throw new IOException("No se pudo reproducir el fragmento.");
                }
                offset += count;
            }
            int playbackFrameCount = samples.length / 2;
            while (requestToken == playbackToken
                    && player.getPlaybackHeadPosition() < playbackFrameCount) {
                try {
                    Thread.sleep(20);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    if (requestToken == playbackToken) {
                        throw new IOException("La reproducción fue interrumpida.", error);
                    }
                    break;
                }
            }
        } catch (IOException | GeneralSecurityException | IllegalStateException error) {
            if (requestToken == playbackToken) {
                runOnUiThread(() -> showStatus("No se pudo reproducir: " + error.getMessage()));
            }
        } finally {
            if (player != null) {
                if (audioTrack == player) {
                    audioTrack = null;
                }
                try {
                    player.stop();
                } catch (IllegalStateException ignored) {
                    // Playback may already have stopped.
                }
                player.release();
            }
            if (requestToken == playbackToken) {
                playingClipName = null;
                playbackPaused = false;
                runOnUiThread(this::updatePlaybackButtons);
            }
        }
    }

    private void stopPlayback() {
        playbackToken++;
        playingClipName = null;
        playbackPaused = false;
        AudioTrack current = audioTrack;
        audioTrack = null;
        if (current != null) {
            try {
                current.pause();
                current.flush();
                current.stop();
            } catch (IllegalStateException ignored) {
                // Playback may already have completed.
            }
        }
        updatePlaybackButtons();
    }

    private void confirmDeleteReport() {
        if (SleepMonitorService.isCapturing) {
            showStatus("Detén el monitoreo antes de borrar el reporte.");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Borrar reporte")
                .setMessage("Se borrarán de forma permanente todos los fragmentos cifrados de esta noche.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Borrar", (dialog, which) -> {
                    try {
                        stopPlayback();
                        new EncryptedClipStore(this).deleteAll();
                        refreshScreen();
                        showStatus("Reporte borrado.");
                    } catch (IOException error) {
                        showStatus("No se pudo borrar el reporte: " + error.getMessage());
                    }
                })
                .show();
    }

    private void showStatus(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(COLOR_SURFACE, 20));
        return card;
    }

    private TextView button(String label, int background, int foreground) {
        TextView button = text(label, 14, foreground, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(round(background, 15));
        button.setClickable(true);
        button.setFocusable(true);
        return button;
    }

    private TextView smallButton(String label) {
        TextView button = text(label, 12, COLOR_LAVENDER, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setBackground(round(COLOR_SURFACE, 11));
        button.setClickable(true);
        button.setFocusable(true);
        return button;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(sizeSp);
        text.setTextColor(color);
        text.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        text.setIncludeFontPadding(true);
        return text;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private LinearLayout.LayoutParams bottomMargin(int marginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(marginDp);
        return params;
    }

    private LinearLayout.LayoutParams squareButtonParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(38), dp(38));
        params.leftMargin = dp(6);
        return params;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String formatMinute(int minute) {
        return String.format(Locale.getDefault(), "%02d:%02d", minute / 60, minute % 60);
    }

    private final class MoonView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        MoonView() {
            super(MainActivity.this);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float centerX = getWidth() / 2f;
            float centerY = getHeight() / 2f;
            paint.setColor(0xFF282A3D);
            canvas.drawCircle(centerX, centerY, dp(30), paint);
            paint.setColor(COLOR_LAVENDER);
            canvas.drawCircle(centerX - dp(2), centerY, dp(15), paint);
            paint.setColor(0xFF282A3D);
            canvas.drawCircle(centerX + dp(5), centerY - dp(5), dp(13), paint);
            paint.setColor(COLOR_MINT);
            canvas.drawCircle(centerX + dp(18), centerY - dp(16), dp(2), paint);
            canvas.drawCircle(centerX - dp(20), centerY + dp(12), dp(1.5f), paint);
        }
    }
}
