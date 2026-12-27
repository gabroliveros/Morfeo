package com.morfeo.app;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class PcmWavWriterTest {
    @Test
    public void writesPlayableMonoPcmWavAt16000Hz() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        PcmWavWriter.write(new short[] {0x1234, (short) 0xFEDC}, 2, output);

        byte[] wav = output.toByteArray();
        assertEquals(48, wav.length);
        assertTag(wav, 0, "RIFF");
        assertEquals(40, readInt(wav, 4));
        assertTag(wav, 8, "WAVE");
        assertTag(wav, 12, "fmt ");
        assertEquals(1, readShort(wav, 20));
        assertEquals(1, readShort(wav, 22));
        assertEquals(16000, readInt(wav, 24));
        assertEquals(32000, readInt(wav, 28));
        assertEquals(16, readShort(wav, 34));
        assertTag(wav, 36, "data");
        assertEquals(4, readInt(wav, 40));
        assertEquals(0x34, wav[44] & 0xFF);
        assertEquals(0x12, wav[45] & 0xFF);
        assertEquals(0xDC, wav[46] & 0xFF);
        assertEquals(0xFE, wav[47] & 0xFF);
    }

    @Test
    public void rejectsEmptyOrOutOfRangeSamples() {
        assertThrows(IllegalArgumentException.class,
                () -> PcmWavWriter.write(new short[0], 0, new ByteArrayOutputStream()));
        assertThrows(IllegalArgumentException.class,
                () -> PcmWavWriter.write(new short[1], 2, new ByteArrayOutputStream()));
    }

    @Test
    public void exportsStandard44100HzStereoWav() throws IOException {
        ByteArrayOutputStream source = new ByteArrayOutputStream();
        PcmWavWriter.write(new short[] {1000, -1000}, 2, source);
        ByteArrayOutputStream exported = new ByteArrayOutputStream();

        PcmWavWriter.exportCompatible(source.toByteArray(), exported);

        byte[] wav = exported.toByteArray();
        assertTag(wav, 0, "RIFF");
        assertTag(wav, 8, "WAVE");
        assertEquals(wav.length - 8, readInt(wav, 4));
        assertEquals(2, readShort(wav, 22));
        assertEquals(44100, readInt(wav, 24));
        assertEquals(176400, readInt(wav, 28));
        assertEquals(4, readShort(wav, 32));
        assertEquals(16, readShort(wav, 34));
        assertEquals(wav.length - 44, readInt(wav, 40));
        assertEquals(24, readInt(wav, 40));
        assertEquals(2, PcmWavWriter.validateSourceWav(source.toByteArray()));
    }

    @Test
    public void rejectsTruncatedOrInvalidWavWhenExporting() throws IOException {
        ByteArrayOutputStream source = new ByteArrayOutputStream();
        PcmWavWriter.write(new short[] {1000, -1000}, 2, source);
        byte[] invalid = source.toByteArray();
        invalid[4] = 0;
        assertThrows(IOException.class,
                () -> PcmWavWriter.exportCompatible(invalid, new ByteArrayOutputStream()));
    }

    private static void assertTag(byte[] data, int offset, String expected) {
        for (int i = 0; i < expected.length(); i++) {
            assertEquals(expected.charAt(i), data[offset + i]);
        }
    }

    private static int readShort(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static int readInt(byte[] data, int offset) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }
}
