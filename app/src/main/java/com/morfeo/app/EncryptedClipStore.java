package com.morfeo.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class EncryptedClipStore {
    private static final String DIRECTORY = "night_clips";
    private static final String KEY_ALIAS_SETTING = "clip_key_alias";
    private static final int MAGIC = 0x4D4F5246;
    private static final int SAMPLE_RATE = 16000;
    private final File directory;
    private final SharedPreferences preferences;
    private String keyAlias;

    static final class AudioClip {
        final File file;
        final long timestamp;
        final String kind;

        AudioClip(File file, long timestamp, String kind) {
            this.file = file;
            this.timestamp = timestamp;
            this.kind = kind;
        }
    }

    EncryptedClipStore(Context context) throws IOException {
        preferences = context.getSharedPreferences("morfeo_preferences", Context.MODE_PRIVATE);
        keyAlias = preferences.getString(KEY_ALIAS_SETTING, null);
        if (keyAlias == null) {
            keyAlias = newKeyAlias();
            if (!preferences.edit().putString(KEY_ALIAS_SETTING, keyAlias).commit()) {
                throw new IOException("No se pudo preparar la clave privada de Morfeo.");
            }
        }
        directory = new File(context.getFilesDir(), DIRECTORY);
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("No se pudo preparar el almacenamiento privado de Morfeo.");
        }
    }

    synchronized AudioClip save(String kind, short[] samples, int sampleCount)
            throws IOException, GeneralSecurityException {
        if (sampleCount <= 0 || sampleCount > samples.length) {
            throw new IllegalArgumentException("La grabación no contiene muestras válidas.");
        }
        String safeKind = "Ronquido".equals(kind) ? "ronquido" : "voz";
        long timestamp = System.currentTimeMillis();
        File destination = new File(directory, timestamp + "-" + safeKind + "-" + UUID.randomUUID() + ".mrf");
        File temporary = new File(directory, destination.getName() + ".tmp");
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            try (FileOutputStream fileOutput = new FileOutputStream(temporary)) {
                writeInt(fileOutput, MAGIC);
                fileOutput.write(cipher.getIV());
                try (CipherOutputStream encryptedOutput = new CipherOutputStream(fileOutput, cipher)) {
                    writeWav(samples, sampleCount, encryptedOutput);
                }
            }
            if (!temporary.renameTo(destination)) {
                throw new IOException("No se pudo finalizar el archivo cifrado.");
            }
            return new AudioClip(destination, timestamp, safeKind);
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                throw new IOException("No se pudo limpiar el archivo temporal de audio.");
            }
        }
    }

    synchronized List<AudioClip> list() {
        File[] files = directory.listFiles();
        List<AudioClip> clips = new ArrayList<>();
        if (files == null) {
            return clips;
        }
        for (File file : files) {
            String name = file.getName();
            if (!file.isFile() || !name.endsWith(".mrf")) {
                continue;
            }
            String[] parts = name.substring(0, name.length() - 4).split("-", 3);
            if (parts.length != 3) {
                continue;
            }
            try {
                long timestamp = Long.parseLong(parts[0]);
                String kind = "ronquido".equals(parts[1]) ? "Ronquido" : "voz".equals(parts[1]) ? "Voz" : null;
                if (kind != null) {
                    clips.add(new AudioClip(file, timestamp, kind));
                }
            } catch (NumberFormatException ignored) {
                // Ignore filenames that do not match Morfeo's clip format.
            }
        }
        Collections.sort(clips, new Comparator<AudioClip>() {
            @Override
            public int compare(AudioClip left, AudioClip right) {
                return Long.compare(left.timestamp, right.timestamp);
            }
        });
        return clips;
    }

    synchronized byte[] readWav(AudioClip clip) throws IOException, GeneralSecurityException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        copyDecrypted(clip, output);
        return output.toByteArray();
    }

    synchronized void exportM4a(Context context, AudioClip clip, OutputStream output)
            throws IOException, GeneralSecurityException {
        AudioExporter.exportM4a(context, readWav(clip), output);
    }

    synchronized void deleteAll() throws IOException {
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(keyAlias)) {
                keyStore.deleteEntry(keyAlias);
            }
        } catch (GeneralSecurityException error) {
            throw new IOException("No se pudo destruir la clave cifrada de esta noche.", error);
        }
        File[] files = directory.listFiles();
        if (files == null) {
            throw new IOException("No se pudo revisar el almacenamiento de Morfeo.");
        }
        for (File file : files) {
            if (file.isFile() && !file.delete()) {
                throw new IOException("No se pudo borrar un fragmento de audio.");
            }
        }
        keyAlias = newKeyAlias();
        if (!preferences.edit().putString(KEY_ALIAS_SETTING, keyAlias).commit()) {
            throw new IOException("No se pudo renovar la clave privada de Morfeo.");
        }
    }

    private void copyDecrypted(AudioClip clip, OutputStream output)
            throws IOException, GeneralSecurityException {
        if (!clip.file.getParentFile().equals(directory) || !clip.file.isFile()) {
            throw new IOException("El fragmento ya no está disponible.");
        }
        try (DataInputStream input = new DataInputStream(new FileInputStream(clip.file))) {
            if (input.readInt() != MAGIC) {
                throw new IOException("El fragmento tiene un formato no válido.");
            }
            byte[] iv = new byte[12];
            input.readFully(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
            try (CipherInputStream decrypted = new CipherInputStream(input, cipher)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = decrypted.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
            }
        }
    }

    private SecretKey getOrCreateKey() throws GeneralSecurityException, IOException {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        java.security.Key key = keyStore.getKey(keyAlias, null);
        if (key instanceof SecretKey) {
            return (SecretKey) key;
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }

    private static String newKeyAlias() {
        return "morfeo.clip." + UUID.randomUUID();
    }

    private static void writeWav(short[] samples, int count, OutputStream output) throws IOException {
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
