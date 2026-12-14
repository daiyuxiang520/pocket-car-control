package com.otrong.carcontrol.watch;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public final class WatchRecoveryTest {
    @Test public void onlyFirstConsecutiveStatusTimeoutRetries() {
        WatchRecovery recovery = new WatchRecovery();
        assertTrue(recovery.retryTimeout("status"));
        assertTrue(recovery.syncing());
        assertFalse(recovery.retryTimeout("status"));
        recovery.statusReceived();
        assertFalse(recovery.syncing());
        assertTrue(recovery.retryTimeout("status"));
        recovery.statusReceived();
        assertTrue(recovery.retryTimeout("status"));
    }

    @Test public void executionAndPreparationNeverRetryOrConsumeStatusBudget() {
        WatchRecovery recovery = new WatchRecovery();
        for (String type : List.of("prepare", "execute", "cancel", "refresh", "hello")) {
            assertFalse(recovery.retryTimeout(type));
            assertFalse(recovery.retryTimeout(type));
        }
        assertFalse(recovery.syncing());
        assertTrue(recovery.retryTimeout("status"));
    }

    @Test public void hiddenAndStaleQueuedCommandsAreNeverSentOnResume() {
        assertFalse(WatchRecovery.canSend(false, 1, 1));
        assertFalse(WatchRecovery.canSend(true, 1, 2));
        assertFalse(WatchRecovery.canSend(false, 1, 2));
        assertTrue(WatchRecovery.canSend(true, 2, 2));
    }

    @Test public void graceIncludesNinetySecondsButExpiresAfterwards() {
        assertFalse(WatchRecovery.withinGrace(-1, 0));
        assertFalse(WatchRecovery.withinGrace(100, 99));
        for (long gap : new long[]{0, 30_000, 89_999, 90_000}) {
            assertTrue(WatchRecovery.withinGrace(100, 100 + gap));
        }
        assertFalse(WatchRecovery.withinGrace(100, 90_101));
        assertFalse(WatchRecovery.withinGrace(100, 300_100));
    }

    @Test public void rememberedPhoneFirstWithEveryFallbackRetained() {
        var car = new PhoneCandidates.Device("car", "A car", false);
        var phone = new PhoneCandidates.Device("phone", "B phone", true);
        var last = new PhoneCandidates.Device("last", "Z phone", true);
        var paired = List.of(car, phone, last);
        assertEquals(List.of(last, phone, car), PhoneCandidates.order(paired, "", "last"));
        assertEquals(List.of(phone, last, car), PhoneCandidates.order(paired, "", "unpaired"));
        assertEquals(List.of(car), PhoneCandidates.order(paired, "car", "last"));
        assertTrue(PhoneCandidates.order(paired, "unpaired", "last").isEmpty());
        // Clearing the manual choice restores the remembered phone and other candidates.
        assertEquals(3, PhoneCandidates.order(paired, "", "last").size());
        assertTrue(PhoneCandidates.order(List.of(), "", "last").isEmpty());
    }
}
