package com.otrong.carcontrol.phone;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class LiAutoTest {
    @Test public void secondClickRequiresLivePromptAndCanBeConsumedOnce() {
        var confirmation = new LiAuto.Confirmation(1000);
        assertFalse(confirmation.consume(1000, false));
        assertTrue(confirmation.consume(3999, true));
        assertFalse(confirmation.consume(3999, true));
    }

    @Test public void cancelledAndExpiredConfirmationsCannotClick() {
        var cancelled = new LiAuto.Confirmation(1000);
        cancelled.cancel();
        assertFalse(cancelled.consume(1001, true));
        assertFalse(new LiAuto.Confirmation(1000).consume(4000, true));
    }
}
