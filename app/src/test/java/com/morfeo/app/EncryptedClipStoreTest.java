package com.morfeo.app;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;

import static org.junit.Assert.assertEquals;

public class EncryptedClipStoreTest {
    @Test
    public void readsClipMagicInTheSameByteOrderUsedWhenSaving() throws IOException {
        byte[] storedMagic = {0x46, 0x52, 0x4F, 0x4D};

        int magic = EncryptedClipStore.readLittleEndianInt(
                new DataInputStream(new ByteArrayInputStream(storedMagic)));

        assertEquals(0x4D4F5246, magic);
    }
}
