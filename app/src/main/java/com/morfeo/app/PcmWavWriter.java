package com.morfeo.app;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class PcmWavWriter {
    private static final int SOURCE_SAMPLE_RATE = 16000;
    private static final int EXPORT_SAMPLE_RATE = 44100;
    private static final int MAX_MONO_SAMPLE_COUNT = (Integer.MAX_VALUE - 36) / 2;
    private static final int MAX_EXPORT_SAMPLE_COUNT = (Integer.MAX_VALUE - 36) / 4;

    private PcmWavWriter() {
    }

    static void write(short[] samples, int count, OutputStream output) throws IOException {
        if (count <= 0 || count > samples.length || count > MAX_MONO_SAMPLE_COUNT) {
            throw new IllegalArgumentException("La grabación no contiene muestras válidas.");
        }
        int dataLength = count * 2;
        writeHeader(output, dataLength, SOURCE_SAMPLE_RATE, 1);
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

    static void exportCompatible(byte[] sourceWav, OutputStream output) throws IOException {
        int sourceSampleCount = validateSourceWav(sourceWav);
        long exportSampleCountLong = ((long) sourceSampleCount * EXPORT_SAMPLE_RATE
                + SOURCE_SAMPLE_RATE / 2) / SOURCE_SAMPLE_RATE;
        if (exportSampleCountLong <= 0 || exportSampleCountLong > MAX_EXPORT_SAMPLE_COUNT) {
            throw new IOException("La grabación es demasiado larga para exportarla como WAV.");
        }
        int exportSampleCount = (int) exportSampleCountLong;
        writeHeader(output, exportSampleCount * 4, EXPORT_SAMPLE_RATE, 2);

        ByteBuffer pcm = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
        int offset = 0;
        while (offset < exportSampleCount) {
            pcm.clear();
            int amount = Math.min(pcm.capacity() / 4, exportSampleCount - offset);
            for (int i = 0; i < amount; i++) {
                int exportIndex = offset + i;
                double sourcePosition = (double) exportIndex * SOURCE_SAMPLE_RATE / EXPORT_SAMPLE_RATE;
                int firstIndex = Math.min((int) sourcePosition, sourceSampleCount - 1);
                int secondIndex = Math.min(firstIndex + 1, sourceSampleCount - 1);
                double fraction = sourcePosition - firstIndex;
                short first = readSample(sourceWav, firstIndex);
                short second = readSample(sourceWav, secondIndex);
                short sample = (short) Math.round(first + (second - first) * fraction);
                pcm.putShort(sample);
                pcm.putShort(sample);
            }
            output.write(pcm.array(), 0, amount * 4);
            offset += amount;
        }
    }

    static int validateSourceWav(byte[] wav) throws IOException {
        if (wav.length < 44
                || !hasTag(wav, 0, "RIFF")
                || !hasTag(wav, 8, "WAVE")
                || !hasTag(wav, 12, "fmt ")
                || !hasTag(wav, 36, "data")
                || readInt(wav, 4) != wav.length - 8
                || readInt(wav, 16) != 16
                || readShort(wav, 20) != 1
                || readShort(wav, 22) != 1
                || readInt(wav, 24) != SOURCE_SAMPLE_RATE
                || readInt(wav, 28) != SOURCE_SAMPLE_RATE * 2
                || readShort(wav, 32) != 2
                || readShort(wav, 34) != 16) {
            throw new IOException("El fragmento no contiene un WAV PCM mono válido.");
        }
        int dataLength = readInt(wav, 40);
        if (dataLength <= 0 || (dataLength & 1) != 0 || dataLength != wav.length - 44) {
            throw new IOException("El fragmento WAV está vacío o incompleto.");
        }
        return dataLength / 2;
    }

    private static boolean hasTag(byte[] data, int offset, String expected) {
        for (int i = 0; i < expected.length(); i++) {
            if (data[offset + i] != expected.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static short readSample(byte[] wav, int index) {
        int offset = 44 + index * 2;
        return (short) ((wav[offset] & 0xFF) | (wav[offset + 1] << 8));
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

    private static void writeHeader(OutputStream output, int dataLength, int sampleRate, int channels)
            throws IOException {
        output.write(new byte[] {'R', 'I', 'F', 'F'});
        writeInt(output, 36 + dataLength);
        output.write(new byte[] {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
        writeInt(output, 16);
        writeShort(output, 1);
        writeShort(output, channels);
        writeInt(output, sampleRate);
        writeInt(output, sampleRate * channels * 2);
        writeShort(output, channels * 2);
        writeShort(output, 16);
        output.write(new byte[] {'d', 'a', 't', 'a'});
        writeInt(output, dataLength);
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
