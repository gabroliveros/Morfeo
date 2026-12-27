package com.morfeo.app;

import java.util.ArrayList;
import java.util.List;

final class AcousticDetector {
    private static final int CONFIRMATION_FRAMES = 3;
    private static final int SILENCE_FRAMES_TO_END = 5;
    private static final int MAX_EVENT_FRAMES = 150;
    private static final float MIN_RMS = 0.004f;
    private static final float MIN_PEAK = 0.012f;

    static final class Event {
        final String kind;
        final short[] samples;

        Event(String kind, short[] samples) {
            this.kind = kind;
            this.samples = samples;
        }
    }

    private final List<short[]> pendingFrames = new ArrayList<>();
    private final List<short[]> eventFrames = new ArrayList<>();
    private String pendingKind;
    private String eventKind;
    private int quietFrames;
    private double lastRms;
    private double lastPeak;

    double getLastRms() {
        return lastRms;
    }

    double getLastPeak() {
        return lastPeak;
    }

    Event accept(short[] samples, int length) {
        if (length <= 0) {
            return null;
        }
        short[] frame = new short[length];
        System.arraycopy(samples, 0, frame, 0, length);
        String kind = classify(frame);

        if (eventFrames.isEmpty()) {
            if (kind == null) {
                pendingFrames.clear();
                pendingKind = null;
                return null;
            }
            if (pendingFrames.isEmpty()) {
                pendingKind = kind;
            }
            pendingFrames.add(frame);
            if (pendingFrames.size() >= CONFIRMATION_FRAMES) {
                eventFrames.addAll(pendingFrames);
                pendingFrames.clear();
                eventKind = pendingKind;
                pendingKind = null;
            }
            return null;
        }

        eventFrames.add(frame);
        if (kind == null) {
            quietFrames++;
        } else {
            quietFrames = 0;
        }

        if (quietFrames >= SILENCE_FRAMES_TO_END || eventFrames.size() >= MAX_EVENT_FRAMES) {
            int trailingFrames = Math.min(quietFrames, eventFrames.size());
            for (int i = 0; i < trailingFrames; i++) {
                eventFrames.remove(eventFrames.size() - 1);
            }
            return finishEvent();
        }
        return null;
    }

    Event finish() {
        pendingFrames.clear();
        pendingKind = null;
        if (eventFrames.isEmpty()) {
            return null;
        }
        return finishEvent();
    }

    private Event finishEvent() {
        int sampleCount = 0;
        for (short[] frame : eventFrames) {
            sampleCount += frame.length;
        }
        if (sampleCount == 0) {
            reset();
            return null;
        }
        short[] joined = new short[sampleCount];
        int offset = 0;
        for (short[] frame : eventFrames) {
            System.arraycopy(frame, 0, joined, offset, frame.length);
            offset += frame.length;
        }
        Event event = new Event(eventKind, joined);
        reset();
        return event;
    }

    private void reset() {
        eventFrames.clear();
        eventKind = null;
        quietFrames = 0;
    }

    private String classify(short[] samples) {
        double energy = 0;
        int crossings = 0;
        int peak = 0;
        short previous = samples[0];
        for (short sample : samples) {
            double normalized = sample / 32768.0;
            energy += normalized * normalized;
            int magnitude = Math.abs((int) sample);
            peak = Math.max(peak, magnitude);
            if ((sample < 0 && previous >= 0) || (sample >= 0 && previous < 0)) {
                crossings++;
            }
            previous = sample;
        }
        double rms = Math.sqrt(energy / samples.length);
        lastRms = rms;
        lastPeak = peak / 32768.0;
        double zeroCrossingRate = (double) crossings / samples.length;
        if (rms < MIN_RMS || peak < MIN_PEAK * 32768 || zeroCrossingRate > 0.30) {
            return null;
        }
        return zeroCrossingRate < 0.055 ? "Ronquido" : "Voz";
    }
}
