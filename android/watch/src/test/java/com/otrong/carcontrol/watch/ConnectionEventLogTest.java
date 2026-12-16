package com.otrong.carcontrol.watch;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class ConnectionEventLogTest {
    private final List<List<ConnectionEventLog.Entry>> writes = new ArrayList<>();
    private final ConnectionEventLog log = new ConnectionEventLog(writes::add);

    @Test public void routineTrafficIsVisibleInMemoryWithoutDiskWrites() {
        var send = entry("send", "status");
        var receive = entry("recv", "status");
        var hello = entry("recv", "hello");
        var connected = entry("bt_connected", "");
        for (var event : List.of(send, receive, hello, connected)) log.append(event);

        assertEquals(List.of(send, receive, hello, connected), log.recent());
        assertTrue(writes.isEmpty());
    }

    @Test public void onlyImportantEventsAreSavedAndPollingCannotEvictThemFromDisk() {
        var legacy = entry("recv", "hello");
        var disconnect = entry("disconnect", "status");
        log.restore(List.of(legacy, disconnect));
        assertEquals(List.of(legacy, disconnect), log.recent());
        for (int i = 0; i < ConnectionEventLog.LIMIT; i++) log.append(entry("recv", "status"));
        assertTrue(writes.isEmpty());

        var timeout = entry("timeout", "status");
        var failure = entry("send_failed", "status");
        var drop = entry("drop", "status");
        var image = entry("car_img_fail", "car_image");
        var receipt = entry("recv", "execute");
        for (var event : List.of(timeout, failure, drop, image, receipt)) log.append(event);

        assertEquals(5, writes.size());
        var saved = writes.get(4);
        assertEquals(List.of(disconnect, timeout, failure, drop, image, receipt), saved);
        var restarted = new ConnectionEventLog(writes::add);
        restarted.restore(saved);
        assertEquals(saved, restarted.recent());
    }

    private static ConnectionEventLog.Entry entry(String event, String type) {
        return new ConnectionEventLog.Entry(1, event, "", type, "");
    }
}
