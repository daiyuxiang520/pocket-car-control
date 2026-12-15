package com.otrong.carcontrol.watch;

/** Pure decisions for status retries and bounded background retention. */
final class WatchRecovery {
    static final long GRACE_MS = 90_000;
    private int statusTimeouts;
    boolean retryTimeout(String type) {
        return "status".equals(type) && ++statusTimeouts < 2;
    }
    void statusReceived() { statusTimeouts = 0; }
    boolean syncing() { return statusTimeouts > 0; }
    static boolean canSend(boolean visible, int queuedGeneration, int currentGeneration) {
        return visible && queuedGeneration == currentGeneration;
    }
    static boolean withinGrace(long stoppedAt, long now) {
        return stoppedAt >= 0 && now >= stoppedAt && now - stoppedAt <= GRACE_MS;
    }
}
