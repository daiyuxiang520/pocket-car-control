package com.otrong.carcontrol.phone;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class UiEventLogTest {
    private final List<Runnable> delayed = new ArrayList<>();
    private final List<List<GarageApp.UiEvent>> writes = new ArrayList<>();
    private final UiEventLog log = new UiEventLog(delayed::add, writes::add);
    private final GarageApp.UiEvent first = new GarageApp.UiEvent(1, "first", "", false);
    private final GarageApp.UiEvent second = new GarageApp.UiEvent(2, "second", "", false);

    @Test public void ordinaryEventsAreVisibleAndShareOneWriteOfTheLatestSnapshot() {
        log.append(first);
        log.append(second);

        assertEquals(List.of(first, second), log.snapshot());
        assertTrue(writes.isEmpty());
        assertEquals(1, delayed.size());

        delayed.get(0).run();
        assertEquals(List.of(List.of(first, second)), writes);
    }

    @Test public void warningFlushesImmediatelyAndInvalidatesOldCallback() {
        GarageApp.UiEvent warning = new GarageApp.UiEvent(3, "warning", "", true);
        log.append(first);
        log.append(warning);
        assertEquals(List.of(List.of(first, warning)), writes);

        log.append(second);
        delayed.get(0).run();
        assertEquals(List.of(List.of(first, warning)), writes);
        delayed.get(1).run();
        assertEquals(List.of(List.of(first, warning), List.of(first, warning, second)), writes);
    }

    @Test public void clearPersistsEmptyLogAndOldCallbackCannotWriteAgain() {
        log.restore(List.of(first));
        log.append(second);
        log.clear();
        assertTrue(log.snapshot().isEmpty());
        assertEquals(List.of(List.of()), writes);

        log.append(first);
        delayed.get(0).run();
        assertEquals(List.of(List.of()), writes);
        delayed.get(1).run();
        assertEquals(List.of(List.of(), List.of(first)), writes);
    }
}
