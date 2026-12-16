package com.otrong.carcontrol.phone;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class UiEventLog {
    static final int LIMIT = 40;

    private final List<GarageApp.UiEvent> events = new ArrayList<>();
    private final Consumer<Runnable> scheduleFlush;
    private final Consumer<List<GarageApp.UiEvent>> save;
    private boolean flushScheduled;
    private long generation;

    UiEventLog(Consumer<Runnable> scheduleFlush, Consumer<List<GarageApp.UiEvent>> save) {
        this.scheduleFlush = scheduleFlush;
        this.save = save;
    }

    synchronized void restore(List<GarageApp.UiEvent> saved) {
        events.addAll(saved);
    }

    synchronized List<GarageApp.UiEvent> snapshot() {
        return List.copyOf(events);
    }

    synchronized void append(GarageApp.UiEvent event) {
        events.add(event);
        if (events.size() > LIMIT) events.remove(0);
        if (event.warning()) {
            persist();
        } else if (!flushScheduled) {
            flushScheduled = true;
            long scheduledGeneration = generation;
            scheduleFlush.accept(() -> flush(scheduledGeneration));
        }
    }

    synchronized void clear() {
        events.clear();
        persist();
    }

    private synchronized void flush(long scheduledGeneration) {
        if (scheduledGeneration == generation) persist();
    }

    private void persist() {
        // A delayed callback from before a warning or clear must skip this batch.
        generation++;
        flushScheduled = false;
        save.accept(snapshot());
    }
}
