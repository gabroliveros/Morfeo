package com.morfeo.app;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.io.FileInputStream;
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

    static void exportM4a(Context context, byte[] wav, OutputStream output) throws IOException {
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

        File temporary = File.createTempFile("morfeo-export-", ".m4a", context.getCacheDir());
        try {
            encode(wav, sampleCount, temporary);
            try (FileInputStream input = new FileInputStream(temporary)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
            }
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                throw new IOException("No se pudo limpiar el archivo temporal de audio.");
            }
        }
    }

    private static void encode(byte[] wav, int sampleCount, File destination) throws IOException {
        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        MediaMuxer muxer = null;
        boolean encoderStarted = false;
        boolean muxerStarted = false;
        try {
            MediaFormat format = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1);
            format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            format.setInteger(MediaFormat.KEY_BIT_RATE, AAC_BIT_RATE);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            encoderStarted = true;
            muxer = new MediaMuxer(destination.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            int trackIndex = -1;
            int sampleOffset = 0;
            boolean inputEnded = false;
            boolean outputEnded = false;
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
                    if (muxerStarted) {
                        throw new IOException("El formato del codificador cambió inesperadamente.");
                    }
                    trackIndex = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                    muxerStarted = true;
                } else if (outputIndex >= 0) {
                    ByteBuffer encoded = encoder.getOutputBuffer(outputIndex);
                    if (encoded == null) {
                        throw new IOException("El codificador no produjo audio reproducible.");
                    }
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0;
                    }
                    if (bufferInfo.size > 0) {
                        if (!muxerStarted) {
                            throw new IOException("El codificador no informó el formato de audio.");
                        }
                        encoded.position(bufferInfo.offset);
                        encoded.limit(bufferInfo.offset + bufferInfo.size);
                        muxer.writeSampleData(trackIndex, encoded, bufferInfo);
                    }
                    outputEnded = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    encoder.releaseOutputBuffer(outputIndex, false);
                }
            }
            if (!muxerStarted) {
                throw new IOException("No se pudo codificar el fragmento de audio.");
            }
        } catch (IllegalStateException | IllegalArgumentException error) {
            throw new IOException("No se pudo codificar el fragmento de audio.", error);
        } finally {
            if (muxer != null) {
                if (muxerStarted) {
                    try {
                        muxer.stop();
                    } catch (IllegalStateException ignored) {
                        // The muxer may already have stopped after a write failure.
                    }
                }
                muxer.release();
            }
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
