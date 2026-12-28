package com.morfeo.app;

import java.util.ArrayList;
import java.util.List;

final class AcousticDetector {
    private static final int SAMPLE_RATE = 16000;
    private static final int FFT_SIZE = 2048;
    private static final int CONFIRMATION_FRAMES = 4;
    private static final int SILENCE_FRAMES_TO_END = 16;
    private static final int MAX_EVENT_FRAMES = 960;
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
            if (!kind.equals(pendingKind)) {
                pendingFrames.clear();
                pendingKind = kind;
            }
            pendingFrames.add(frame);
            if (pendingFrames.size() >= CONFIRMATION_FRAMES) {
                if (hasAmplitudeVariation(pendingFrames)) {
                    eventFrames.addAll(pendingFrames);
                    pendingFrames.clear();
                    eventKind = pendingKind;
                    pendingKind = null;
                } else {
                    pendingFrames.remove(0);
                }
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
        double mean = 0;
        short previous = samples[0];
        for (short sample : samples) {
            double normalized = sample / 32768.0;
            energy += normalized * normalized;
            mean += normalized;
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
        if (rms < MIN_RMS || peak < MIN_PEAK * 32768) {
            return null;
        }

        double[] real = new double[FFT_SIZE];
        double[] imaginary = new double[FFT_SIZE];
        mean /= samples.length;
        for (int i = 0; i < samples.length; i++) {
            double window = samples.length == 1
                    ? 1
                    : 0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (samples.length - 1));
            real[i] = (samples[i] / 32768.0 - mean) * window;
        }
        transform(real, imaginary);

        double lowEnergy = 0;
        double middleEnergy = 0;
        double highEnergy = 0;
        double totalEnergy = 0;
        double peakEnergy = 0;
        int upperBin = Math.min(FFT_SIZE / 2, 4000 * FFT_SIZE / SAMPLE_RATE);
        for (int bin = 1; bin <= FFT_SIZE / 2; bin++) {
            double binEnergy = real[bin] * real[bin] + imaginary[bin] * imaginary[bin];
            double frequency = (double) bin * SAMPLE_RATE / FFT_SIZE;
            totalEnergy += binEnergy;
            if (frequency >= 70 && frequency < 500) {
                lowEnergy += binEnergy;
            } else if (frequency >= 500 && frequency < 1500) {
                middleEnergy += binEnergy;
            } else if (frequency >= 1500 && frequency <= 4000) {
                highEnergy += binEnergy;
            }
            if (bin <= upperBin) {
                peakEnergy = Math.max(peakEnergy, binEnergy);
            }
        }
        if (totalEnergy == 0) {
            return null;
        }

        double pitchStrength = estimatePitchStrength(samples, mean);
        double crossingRate = (double) crossings / samples.length;
        double lowShare = lowEnergy / totalEnergy;
        double middleShare = middleEnergy / totalEnergy;
        double highShare = highEnergy / totalEnergy;
        double voiceBandShare = (lowEnergy + middleEnergy + highEnergy) / totalEnergy;
        double dominantPeakShare = peakEnergy / totalEnergy;
        boolean voice = pitchStrength >= 0.20
                && voiceBandShare >= 0.72
                && lowShare >= 0.08
                && middleShare >= 0.12
                && highShare >= 0.04
                && dominantPeakShare <= 0.42
                && crossingRate <= 0.25;
        if (voice) {
            return "Voz";
        }

        boolean snore = pitchStrength >= 0.32
                && lowShare >= 0.72
                && middleShare + highShare <= 0.28
                && dominantPeakShare <= 0.48
                && crossingRate <= 0.12;
        return snore ? "Ronquido" : null;
    }

    private static boolean hasAmplitudeVariation(List<short[]> frames) {
        double minimum = Double.MAX_VALUE;
        double maximum = 0;
        for (short[] frame : frames) {
            double energy = 0;
            for (short sample : frame) {
                double normalized = sample / 32768.0;
                energy += normalized * normalized;
            }
            double rms = Math.sqrt(energy / frame.length);
            minimum = Math.min(minimum, rms);
            maximum = Math.max(maximum, rms);
        }
        return maximum - minimum >= maximum * 0.12;
    }

    private static double estimatePitchStrength(short[] samples, double mean) {
        int minimumLag = SAMPLE_RATE / 400;
        int maximumLag = SAMPLE_RATE / 70;
        double strongestCorrelation = 0;
        for (int lag = minimumLag; lag <= maximumLag && lag < samples.length; lag++) {
            double correlation = 0;
            double firstEnergy = 0;
            double secondEnergy = 0;
            for (int i = lag; i < samples.length; i++) {
                double first = samples[i] / 32768.0 - mean;
                double second = samples[i - lag] / 32768.0 - mean;
                correlation += first * second;
                firstEnergy += first * first;
                secondEnergy += second * second;
            }
            double denominator = Math.sqrt(firstEnergy * secondEnergy);
            if (denominator > 0) {
                strongestCorrelation = Math.max(
                        strongestCorrelation, correlation / denominator);
            }
        }
        return strongestCorrelation;
    }

    private static void transform(double[] real, double[] imaginary) {
        int size = real.length;
        for (int i = 1, j = 0; i < size; i++) {
            int bit = size >> 1;
            while ((j & bit) != 0) {
                j ^= bit;
                bit >>= 1;
            }
            j ^= bit;
            if (i < j) {
                double realValue = real[i];
                real[i] = real[j];
                real[j] = realValue;
                double imaginaryValue = imaginary[i];
                imaginary[i] = imaginary[j];
                imaginary[j] = imaginaryValue;
            }
        }
        for (int length = 2; length <= size; length <<= 1) {
            double angle = -2.0 * Math.PI / length;
            double stepReal = Math.cos(angle);
            double stepImaginary = Math.sin(angle);
            for (int start = 0; start < size; start += length) {
                double factorReal = 1;
                double factorImaginary = 0;
                int halfLength = length / 2;
                for (int offset = 0; offset < halfLength; offset++) {
                    int even = start + offset;
                    int odd = even + halfLength;
                    double oddReal = real[odd] * factorReal - imaginary[odd] * factorImaginary;
                    double oddImaginary = real[odd] * factorImaginary + imaginary[odd] * factorReal;
                    real[odd] = real[even] - oddReal;
                    imaginary[odd] = imaginary[even] - oddImaginary;
                    real[even] += oddReal;
                    imaginary[even] += oddImaginary;
                    double nextReal = factorReal * stepReal - factorImaginary * stepImaginary;
                    factorImaginary = factorReal * stepImaginary + factorImaginary * stepReal;
                    factorReal = nextReal;
                }
            }
        }
    }
}
