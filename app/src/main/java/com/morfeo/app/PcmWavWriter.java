package com.morfeo.app;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class PcmWavWriter {
    private static final int SAMPLE_RATE = 16000;
    private static final int MAX_SAMPLE_COUNT = (Integer.MAX_VALUE - 36) / 2;

    private PcmWavWriter() {
    }

    static void write(short[] samples, int count, OutputStream output) throws IOException {
        if (count <= 0 || count > samples.length || count > MAX_SAMPLE_COUNT) {
            throw new IllegalArgumentException("La grabación no contiene muestras válidas.");
        }
        int dataLength = count * 2;
        output.write(new byte[] {'R', 'I', 'F', 'F'});
        writeInt(output, 36 + dataLength);
        output.write(new byte[] {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
        writeInt(output, 16);
        writeShort(output, 1);
        writeShort(output, 1);
        writeInt(output, SAMPLE_RATE);
        writeInt(output, SAMPLE_RATE * 2);
        writeShort(output, 2);
        writeShort(output, 16);
        output.write(new byte[] {'d', 'a', 't', 'a'});
        writeInt(output, dataLength);

        ByteBuffer pcm = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
        int offset = 0;
        while (offset < count) {
            pcm.clear();
            int amount = Math.min(pcm.capacity() / 2, count - offset);
            for (int i = 0; i < amount; i++) {
                pcm.putShort(samples[offset + i]);
            }
            output.write(pcm.array(), 0, amount * 2);
            offset += amount;
        }
    }

    private static void writeInt(OutputStream output, int value) throws IOException {
        output.write(value & 0xFF);
        output.write((value >>> 8) & 0xFF);
        output.write((value >>> 16) & 0xFF);
        output.write((value >>> 24) & 0xFF);
    }

    private static void writeShort(OutputStream output, int value) throws IOException {
        output.write(value & 0xFF);
        output.write((value >>> 8) & 0xFF);
    }
}
