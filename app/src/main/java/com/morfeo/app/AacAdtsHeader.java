package com.morfeo.app;

final class AacAdtsHeader {
    private static final int HEADER_SIZE = 7;
    private static final int AAC_LC_PROFILE = 1;
    private static final int SAMPLE_RATE_INDEX_16000 = 8;
    private static final int MONO_CHANNEL_CONFIGURATION = 1;

    private AacAdtsHeader() {
    }

    static byte[] create(int payloadSize) {
        if (payloadSize <= 0 || payloadSize > 0x1FFF - HEADER_SIZE) {
            throw new IllegalArgumentException("El fotograma AAC no cabe en una trama ADTS.");
        }
        int frameLength = payloadSize + HEADER_SIZE;
        return new byte[] {
                (byte) 0xFF,
                (byte) 0xF1,
                (byte) ((AAC_LC_PROFILE << 6)
                        | (SAMPLE_RATE_INDEX_16000 << 2)
                        | (MONO_CHANNEL_CONFIGURATION >> 2)),
                (byte) (((MONO_CHANNEL_CONFIGURATION & 3) << 6) | ((frameLength >> 11) & 3)),
                (byte) ((frameLength >> 3) & 0xFF),
                (byte) (((frameLength & 7) << 5) | 0x1F),
                (byte) 0xFC
        };
    }
}
