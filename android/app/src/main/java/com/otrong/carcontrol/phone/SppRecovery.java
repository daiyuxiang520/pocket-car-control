package com.otrong.carcontrol.phone;

final class SppRecovery {
    enum Decision { STOPPED, WAIT_PERMISSION, WAIT_BLUETOOTH, RESTART, HEALTHY }
    static Decision decide(boolean enabled, boolean permission, boolean bluetooth, boolean threadAlive) {
        if (!enabled) return Decision.STOPPED;
        if (!permission) return Decision.WAIT_PERMISSION;
        if (!bluetooth) return Decision.WAIT_BLUETOOTH;
        return threadAlive ? Decision.HEALTHY : Decision.RESTART;
    }
    static boolean resumeService(boolean enabled, boolean running, boolean permission) {
        return enabled && !running && permission;
    }
}
