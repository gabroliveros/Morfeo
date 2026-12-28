package com.morfeo.app;

import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class AcousticDetectorTest {
    private static final int FRAME_SIZE = 2048;

    @Test
    public void ignoresSilenceTrafficLikeNoiseAndTonalSounds() {
        AcousticDetector detector = new AcousticDetector();
        short[] silence = new short[FRAME_SIZE];
        short[] trafficLikeNoise = noise(FRAME_SIZE, 0.2);
        short[] motorHum = harmonicSound(FRAME_SIZE, 110, 0.16, 0.7);
        short[] birdOrInsectTone = tone(FRAME_SIZE, 6000, 0.3);

        assertNull(acceptFourFrames(detector, silence));
        assertNull(acceptFourFrames(detector, trafficLikeNoise));
        assertNull(acceptFourFrames(detector, motorHum));
        assertNull(acceptFourFrames(detector, birdOrInsectTone));
        assertNull(detector.finish());
    }

    @Test
    public void recordsHarmonicSpeechAndKeepsItsPausesInOneLongerClip() {
        AcousticDetector detector = new AcousticDetector();
        short[] voice = voicedSpeech(FRAME_SIZE);
        acceptFourVariableFrames(detector, voice);
        for (int i = 0; i < 4; i++) {
            assertNull(detector.accept(new short[FRAME_SIZE], FRAME_SIZE));
        }
        acceptFourVariableFrames(detector, voice);

        AcousticDetector.Event event = detector.finish();

        assertEquals("Voz", event.kind);
        assertEquals(FRAME_SIZE * 12, event.samples.length);
    }

    @Test
    public void recordsRoughLowFrequencySnoringButNotAStablePureTone() {
        AcousticDetector detector = new AcousticDetector();
        short[] snore = harmonicSound(FRAME_SIZE, 140, 0.17, 0.55);
        acceptFourVariableFrames(detector, snore);

        AcousticDetector.Event event = detector.finish();

        assertEquals("Ronquido", event.kind);
        assertEquals(FRAME_SIZE * 4, event.samples.length);

        AcousticDetector motorDetector = new AcousticDetector();
        short[] motorTone = tone(FRAME_SIZE, 140, 0.2);
        for (int i = 0; i < 8; i++) {
            motorDetector.accept(motorTone, motorTone.length);
        }
        assertNull(motorDetector.finish());
    }

    @Test
    public void ignoresEventsThatDoNotLastLongEnoughToConfirm() {
        AcousticDetector detector = new AcousticDetector();
        short[] voice = voicedSpeech(FRAME_SIZE);

        for (int i = 0; i < 3; i++) {
            detector.accept(voice, voice.length);
        }

        assertNull(detector.finish());
    }

    private static AcousticDetector.Event acceptFourFrames(
            AcousticDetector detector, short[] samples) {
        AcousticDetector.Event event = null;
        for (int i = 0; i < 4; i++) {
            AcousticDetector.Event current = detector.accept(samples, samples.length);
            if (current != null) {
                event = current;
            }
        }
        return event;
    }

    private static void acceptFourVariableFrames(AcousticDetector detector, short[] samples) {
        double[] levels = {0.65, 1.05, 0.8, 1.15};
        for (double level : levels) {
            short[] frame = new short[samples.length];
            for (int i = 0; i < samples.length; i++) {
                frame[i] = (short) (samples[i] * level);
            }
            detector.accept(frame, frame.length);
        }
    }

    private static short[] voicedSpeech(int length) {
        short[] samples = new short[length];
        for (int i = 0; i < length; i++) {
            double value = 0;
            for (int harmonic = 1; harmonic <= 32; harmonic++) {
                double frequency = 125.0 * harmonic;
                if (frequency >= 4000) {
                    break;
                }
                double firstFormant = Math.exp(-square((frequency - 550) / 240));
                double secondFormant = 0.8 * Math.exp(-square((frequency - 1550) / 430));
                double thirdFormant = 0.45 * Math.exp(-square((frequency - 2700) / 600));
                value += (firstFormant + secondFormant + thirdFormant)
                        * Math.sin(2.0 * Math.PI * frequency * i / 16000);
            }
            samples[i] = (short) (value * 1200);
        }
        return samples;
    }

    private static short[] harmonicSound(int length, int fundamental, double amplitude, double decay) {
        short[] samples = new short[length];
        for (int i = 0; i < length; i++) {
            double value = 0;
            for (int harmonic = 1; harmonic <= 8; harmonic++) {
                value += Math.sin(2.0 * Math.PI * fundamental * harmonic * i / 16000)
                        * amplitude * Math.pow(decay, harmonic - 1);
            }
            samples[i] = (short) (value * 32767);
        }
        return samples;
    }

    private static short[] noise(int length, double amplitude) {
        short[] samples = new short[length];
        Random random = new Random(7);
        for (int i = 0; i < length; i++) {
            samples[i] = (short) ((random.nextDouble() * 2 - 1) * 32767 * amplitude);
        }
        return samples;
    }

    private static short[] tone(int length, int frequency, double amplitude) {
        short[] samples = new short[length];
        for (int i = 0; i < length; i++) {
            samples[i] = (short) (Math.sin(2.0 * Math.PI * frequency * i / 16000) * 32767 * amplitude);
        }
        return samples;
    }

    private static double square(double value) {
        return value * value;
    }
}
