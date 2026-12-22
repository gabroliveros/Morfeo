package com.morfeo.app;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class AudioExporter {
    private static final int SAMPLE_RATE = 16000;
    private static final int WAV_HEADER_SIZE = 44;
    private static final int AAC_BIT_RATE = 32000;

    private AudioExporter() {
    }

    static void exportAac(byte[] wav, OutputStream output) throws IOException {
        if (wav.length <= WAV_HEADER_SIZE
                || wav[0] != 'R' || wav[1] != 'I' || wav[2] != 'F' || wav[3] != 'F'
                || wav[8] != 'W' || wav[9] != 'A' || wav[10] != 'V' || wav[11] != 'E'
                || readShort(wav, 20) != 1
                || readShort(wav, 22) != 1
                || readInt(wav, 24) != SAMPLE_RATE
                || readShort(wav, 34) != 16) {
            throw new IOException("El fragmento no tiene un formato PCM compatible.");
        }

        int sampleCount = (wav.length - WAV_HEADER_SIZE) / 2;
        if (sampleCount == 0) {
            throw new IOException("El fragmento está vacío.");
        }

        encode(wav, sampleCount, output);
    }

    private static void encode(byte[] wav, int sampleCount, OutputStream output) throws IOException {
        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        boolean encoderStarted = false;
        try {
            MediaFormat format = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1);
            format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            format.setInteger(MediaFormat.KEY_BIT_RATE, AAC_BIT_RATE);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            encoderStarted = true;

            int sampleOffset = 0;
            boolean inputEnded = false;
            boolean outputEnded = false;
            boolean outputFormatChanged = false;
            MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
            while (!outputEnded) {
                if (!inputEnded) {
                    int inputIndex = encoder.dequeueInputBuffer(10000);
                    if (inputIndex >= 0) {
                        ByteBuffer inputBuffer = encoder.getInputBuffer(inputIndex);
                        if (inputBuffer == null) {
                            throw new IOException("El codificador no proporcionó un búfer de audio.");
                        }
                        inputBuffer.clear();
                        inputBuffer.order(ByteOrder.LITTLE_ENDIAN);
                        int samplesToWrite = Math.min(inputBuffer.remaining() / 2, sampleCount - sampleOffset);
                        long presentationTimeUs = sampleOffset * 1000000L / SAMPLE_RATE;
                        if (samplesToWrite > 0) {
                            inputBuffer.put(wav, WAV_HEADER_SIZE + sampleOffset * 2, samplesToWrite * 2);
                            encoder.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    samplesToWrite * 2,
                                    presentationTimeUs,
                                    0);
                            sampleOffset += samplesToWrite;
                        } else {
                            encoder.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    presentationTimeUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEnded = true;
                        }
                    }
                }

                int outputIndex = encoder.dequeueOutputBuffer(bufferInfo, 10000);
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (outputFormatChanged) {
                        throw new IOException("El formato del codificador cambió inesperadamente.");
                    }
                    outputFormatChanged = true;
                } else if (outputIndex >= 0) {
                    ByteBuffer encoded = encoder.getOutputBuffer(outputIndex);
                    if (encoded == null) {
                        throw new IOException("El codificador no produjo audio reproducible.");
                    }
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0;
                    }
                    if (bufferInfo.size > 0) {
                        encoded.position(bufferInfo.offset);
                        encoded.limit(bufferInfo.offset + bufferInfo.size);
                        output.write(AacAdtsHeader.create(bufferInfo.size));
                        byte[] payload = new byte[bufferInfo.size];
                        encoded.get(payload);
                        output.write(payload);
                    }
                    outputEnded = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    encoder.releaseOutputBuffer(outputIndex, false);
                }
            }
            output.flush();
        } catch (IllegalStateException | IllegalArgumentException error) {
            throw new IOException("No se pudo codificar el fragmento de audio.", error);
        } finally {
            if (encoderStarted) {
                try {
                    encoder.stop();
                } catch (IllegalStateException ignored) {
                    // The encoder may already have stopped after a codec failure.
                }
            }
            encoder.release();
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
