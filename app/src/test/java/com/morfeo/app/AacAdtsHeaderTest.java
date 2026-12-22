package com.morfeo.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class AacAdtsHeaderTest {
    @Test
    public void createsAacLcMonoHeaderAt16000Hz() {
        byte[] header = AacAdtsHeader.create(100);

        assertEquals(7, header.length);
        assertEquals(0xFF, header[0] & 0xFF);
        assertEquals(0xF1, header[1] & 0xFF);
        assertEquals(0x60, header[2] & 0xFF);
        assertEquals(0x40, header[3] & 0xFF);
        assertEquals(107, ((header[3] & 0x03) << 11)
                | ((header[4] & 0xFF) << 3)
                | ((header[5] & 0xE0) >> 5));
    }

    @Test
    public void rejectsFramesThatCannotFitInAdtsLengthField() {
        assertThrows(IllegalArgumentException.class, () -> AacAdtsHeader.create(0));
        assertThrows(IllegalArgumentException.class, () -> AacAdtsHeader.create(8192));
        assertThrows(IllegalArgumentException.class, () -> AacAdtsHeader.create(Integer.MAX_VALUE));
    }
}
