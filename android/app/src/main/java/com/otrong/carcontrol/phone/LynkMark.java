package com.otrong.carcontrol.phone;

/** Owner supplied evidence. Automatic icon labels do not create or refresh a mark. */
record LynkMark(String slot, String fingerprint, String description, String category, String direction) {
    enum Observation { MATCHED, UNOBSERVABLE, SIGNATURE_CHANGED }

    static final java.util.List<String> CATEGORIES = java.util.List.of(
            "锁", "空调", "车窗微开", "车窗全开", "发动机", "快速降温", "快速升温",
            "天窗", "遮阳帘", "后备箱", "寻车", "净化", "除霜", "哨兵模式", "充电口");

    boolean matches(String slot, String fingerprint, String description) {
        return observe(slot, fingerprint, description) == Observation.MATCHED;
    }

    Observation observe(String slot, String fingerprint, String description) {
        if (fingerprint == null || fingerprint.isEmpty()) return Observation.UNOBSERVABLE;
        return this.slot.equals(slot) && this.fingerprint.equals(fingerprint) && this.description.equals(description)
                ? Observation.MATCHED : Observation.SIGNATURE_CHANGED;
    }
}
