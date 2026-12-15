package com.otrong.carcontrol.watch;

import java.util.ArrayList;
import java.util.List;

/** A manual address filters; an automatically remembered address only sorts. */
final class PhoneCandidates {
    record Device(String address, String name, boolean phoneLikely) {}
    static List<Device> order(List<Device> paired, String manual, String remembered) {
        List<Device> result = new ArrayList<>();
        for (Device device : paired) {
            if (manual.isEmpty() || manual.equals(device.address())) result.add(device);
        }
        result.sort((a, b) -> {
            boolean first = a.address().equals(remembered);
            boolean second = b.address().equals(remembered);
            if (first != second) return first ? -1 : 1;
            if (a.phoneLikely() != b.phoneLikely()) return a.phoneLikely() ? -1 : 1;
            return a.name().compareToIgnoreCase(b.name());
        });
        return result;
    }
}
