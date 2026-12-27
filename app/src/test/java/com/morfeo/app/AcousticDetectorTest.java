package com.morfeo.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class AcousticDetectorTest {
    @Test
    public void ignoresSilenceAndShortNoise() {
        AcousticDetector detector = new AcousticDetector();
        short[] silence = new short[2048];
        assertNull(detector.accept(silence, silence.length));

        short[] noise = tone(2048, 6000, 0.3);
        assertNull(detector.accept(noise, noise.length));
        assertNull(detector.accept(silence, silence.length));
        assertNull(detector.finish());
    }

    @Test
    public void recordsPersistentLowFrequencySoundAsSnoring() {
        AcousticDetector detector = new AcousticDetector();
        short[] snore = tone(2048, 180, 0.2);
        assertNull(detector.accept(snore, snore.length));
        assertNull(detector.accept(snore, snore.length));
        assertNull(detector.accept(snore, snore.length));
        AcousticDetector.Event event = null;
        for (int i = 0; i < 5; i++) {
            event = detector.accept(new short[2048], 2048);
        }
        assertEquals("Ronquido", event.kind);
        assertEquals(2048 * 3, event.samples.length);
    }

    @Test
    public void recordsHigherFrequencyVoicedSoundAsSpeech() {
        AcousticDetector detector = new AcousticDetector();
        short[] voice = tone(2048, 800, 0.2);
        detector.accept(voice, voice.length);
        detector.accept(voice, voice.length);
        detector.accept(voice, voice.length);
        AcousticDetector.Event event = null;
        for (int i = 0; i < 5; i++) {
            event = detector.accept(new short[2048], 2048);
        }
        assertEquals("Voz", event.kind);
    }

    @Test
    public void recordsQuietSpeechForManualMicrophoneTests() {
        AcousticDetector detector = new AcousticDetector();
        short[] quietVoice = tone(2048, 800, 0.015);
        detector.accept(quietVoice, quietVoice.length);
        detector.accept(quietVoice, quietVoice.length);
        detector.accept(quietVoice, quietVoice.length);

        AcousticDetector.Event event = detector.finish();

        assertEquals("Voz", event.kind);
        assertEquals(2048 * 3, event.samples.length);
    }

    private static short[] tone(int length, int frequency, double amplitude) {
        short[] samples = new short[length];
        for (int i = 0; i < length; i++) {
            samples[i] = (short) (Math.sin(2.0 * Math.PI * frequency * i / 16000) * 32767 * amplitude);
        }
        return samples;
    }
}
