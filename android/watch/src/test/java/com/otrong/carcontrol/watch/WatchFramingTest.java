package com.otrong.carcontrol.watch;

import com.otrong.carcontrol.protocol.WatchFraming;

import org.junit.Test;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

public final class WatchFramingTest {
    @Test public void readsMultipleFramesFromOneBufferedSessionAndIgnoresCrAndEmptyLines() throws IOException {
        var input = new BufferedInputStream(new ByteArrayInputStream(utf8("\r\n\n手\r表\r\nphone\npartial")));

        assertArrayEquals(utf8("手表"), WatchFraming.readFrame(input));
        assertArrayEquals(utf8("phone"), WatchFraming.readFrame(input));
        assertNull(WatchFraming.readFrame(input));
    }

    @Test public void enforcesUtf8ByteLimitAndRecoversAfterOversizedFrame() throws IOException {
        String atLimit = "é".repeat(WatchFraming.MAX_FRAME_BYTES / 2);
        String oversized = atLimit + "x";
        var out = new ByteArrayOutputStream();
        out.write(utf8(oversized + "\n"));
        WatchFraming.writeFrame(out, atLimit);
        WatchFraming.writeFrame(out, "status");
        var input = new BufferedInputStream(new ByteArrayInputStream(out.toByteArray()));

        assertArrayEquals(utf8(atLimit), WatchFraming.readFrame(input));
        assertArrayEquals(utf8("status"), WatchFraming.readFrame(input));
        assertNull(WatchFraming.readFrame(input));
        assertThrows(IOException.class, () -> WatchFraming.writeFrame(out, oversized));
        assertThrows(IOException.class, () -> WatchFraming.writeFrame(out, ""));
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
