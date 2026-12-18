package com.otrong.carcontrol.phone;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.view.View;
import java.util.function.IntConsumer;

/** Configurable slot identities shared by 4.2.9 through 4.3.3+. */
final class LynkWidgets extends GalaxyWidgets {

    record LockReading(ControlDirection direction, Boolean locked) {
        private static final LockReading UNKNOWN = new LockReading(null, null);
    }

    record LockCheck(CarAction action, Target target, ControlDirection direction, Boolean locked,
                     long observedAt, boolean needsRefresh, String reason) {
        LockCheck(String reason, boolean needsRefresh) { this(null, null, null, null, 0L, needsRefresh, reason); }

        boolean newerThan(long priorRevision, long sentAt) {
            return target != null && target.revision() > priorRevision && observedAt > sentAt;
        }

        boolean confirms(int cardId, String slot, long priorRevision, long sentAt, ControlDirection expected) {
            return newerThan(priorRevision, sentAt) && target.cardId() == cardId && target.slot().equals(slot)
                    && locked != null && locked == (expected == ControlDirection.LOCK);
        }
    }

    enum SlotState {
        READY(""), LOADING("loading"), UNKNOWN("unknown"), CONFIRMING("");

        final String wireValue;

        SlotState(String wireValue) { this.wireValue = wireValue; }
    }

    // Vehicle state is independent of whether the official toggle has a current click target.
    static final String STATE_UNKNOWN = "state_unknown";

    static final class SlotHistory {
        private String fingerprint = "";
        long generation;
        String label = "";
        long signatureChangedAt = -1;
        long markInvalidatedAt = -1;

        boolean changedFrom(String current) {
            return !current.isEmpty() && !fingerprint.isEmpty() && !fingerprint.equals(current);
        }

        boolean observe(String current) {
            if (current.isEmpty()) return false;
            boolean changed = changedFrom(current);
            if (changed) {
                generation++;
                label = "";
            }
            fingerprint = current;
            return changed;
        }
    }

    LynkWidgets(Context context, SharedPreferences prefs, Handler main, IntConsumer onChange, BrandConfig config) {
        super(context, prefs, main, onChange, config);
    }

    LockCheck checkAutomaticLock(long now) {
        return checkAutomaticLock(now, null, false);
    }

    LockCheck checkAutomaticLock(long now, ControlDirection allowStaleDirection) {
        return checkAutomaticLock(now, allowStaleDirection, false);
    }

    LockCheck checkAutomaticLock(long now, ControlDirection allowStaleDirection, boolean allowInferredStaleUnlock) {
        Card card = primary();
        if (card == null) return new LockCheck("请先在首页绑定领克官方小组件", false);
        long observedAt = freshLockObservedAt(card, now);
        long cachedAt = cachedLockObservedAt(now);
        boolean allowUnboundedStale = allowStaleDirection == ControlDirection.UNLOCK;
        boolean fallbackValidReading = (observedAt <= 0 || observedAt > now)
                && (KeyLockRefreshCoordinator.canFallbackToStaleState(
                        allowStaleDirection, allowUnboundedStale, now, cachedAt)
                        || allowUnboundedStale && allowInferredStaleUnlock);
        if ((observedAt <= 0 || observedAt > now) && !fallbackValidReading) {
            return new LockCheck("等待领克小组件返回新车况", true);
        }
        CarAction action = null;
        Target target = null;
        for (var entry : resolve().entrySet()) {
            var candidate = entry.getValue().target();
            if (!entry.getValue().ready() || candidate == null || !candidate.isLynkLock()) continue;
            if (target != null) return new LockCheck("小组件有多个车锁按钮，请核对", false);
            action = entry.getKey();
            target = candidate;
        }
        if (target != null) {
            for (WidgetTree.Button button : buttons(card)) {
                if (!target.slot().equals(button.slot()) || !target.fingerprint().equals(button.fingerprint())) continue;
                var reading = automaticLockReading(target.direction(), button.label(), button.lynkLockAppearance());
                if (observedAt <= 0 || observedAt > now) {
                    if (reading.direction() != allowStaleDirection && !(allowUnboundedStale && allowInferredStaleUnlock)) {
                        return new LockCheck("等待领克小组件返回新车况", true);
                    }
                    observedAt = cachedAt;
                }
                if (fallbackValidReading && !Boolean.TRUE.equals(reading.locked()) && !allowInferredStaleUnlock) {
                    return new LockCheck("等待领克小组件确认车辆已锁", true);
                }
                return new LockCheck(action, target, reading.direction(), reading.locked(), observedAt, false,
                        reading.direction() == null ? "领克小组件车锁方向未核对" : "");
            }
        }
        return new LockCheck("领克小组件车锁按钮不可用", false);
    }

    static LockReading automaticLockReading(ControlDirection marked, String label, LynkWidgetIcons.LockAppearance appearance) {
        ControlDirection explicit = switch (label == null ? "" : label) {
            case "锁车", "上锁", "闭锁", "锁定车辆", "上锁车辆", "上锁车门" -> ControlDirection.LOCK;
            case "解锁", "解锁车辆", "解锁车门" -> ControlDirection.UNLOCK;
            default -> null;
        };
        if (explicit != null && marked != null && explicit != marked) return LockReading.UNKNOWN;
        ControlDirection direction = explicit != null ? explicit : marked;
        Boolean describedLock = explicitLocked(label);
        Boolean depictedLock = appearance == null ? null : switch (appearance) {
            case LOCKED -> true;
            case UNLOCKED -> false;
            case UNKNOWN -> null;
        };
        if (depictedLock != null && describedLock != null && !depictedLock.equals(describedLock)) return LockReading.UNKNOWN;
        Boolean locked = describedLock != null ? describedLock : depictedLock;
        if (direction == null && depictedLock != null) direction = depictedLock ? ControlDirection.UNLOCK : ControlDirection.LOCK;
        if (direction != null && (direction != ControlDirection.LOCK && direction != ControlDirection.UNLOCK
                || locked != null && locked == (direction == ControlDirection.LOCK))) return LockReading.UNKNOWN;
        return new LockReading(direction, locked);
    }

    static ControlDirection automaticToggleDirection(ControlDirection marked, String label,
                                                     LynkWidgetIcons.ToggleAppearance appearance) {
        ControlDirection explicit = explicitToggleDirection(label);
        if (explicit != null && marked != null && explicit != marked) return null;
        ControlDirection direction = explicit != null ? explicit : marked;
        ControlDirection depicted = appearance == null ? null : switch (appearance) {
            case OFF -> ControlDirection.OPEN;
            case ON -> ControlDirection.CLOSE;
            case UNKNOWN -> null;
        };
        if (depicted != null && direction != null && depicted != direction) return null;
        ControlDirection resolved = direction != null ? direction : depicted;
        return resolved == ControlDirection.OPEN || resolved == ControlDirection.CLOSE ? resolved : null;
    }

    static ControlDirection explicitToggleDirection(String label) {
        if (label == null) return null;
        return switch (label) {
            case "开启空调", "打开空调", "空调已关闭",
                    "开窗", "打开车窗", "开启车窗", "车窗已关闭", "微开车窗", "全开车窗", "打开透气", "开启透气",
                    "打开后备箱", "开启后备箱", "解锁后备箱", "打开尾门", "开启尾门", "解锁尾门",
                    "启动发动机", "开启发动机", "启动引擎", "开启引擎",
                    "打开天窗", "开启天窗", "打开遮阳帘", "开启遮阳帘",
                    "打开极速升温", "开启极速升温", "打开快速升温", "开启快速升温",
                    "打开极速降温", "开启极速降温", "打开快速降温", "开启快速降温",
                    "开启净化", "开启空气净化", "打开座舱通风", "开启座舱通风",
                    "开启除霜", "打开除霜",
                    "开启哨兵模式", "打开哨兵模式", "开启停车守卫", "打开停车守卫",
                    "打开充电口", "开启充电口", "打开充电口盖", "开启充电口盖" -> ControlDirection.OPEN;
            case "关闭空调", "空调已开启",
                    "关窗", "关闭车窗", "车窗已打开", "关闭透气",
                    "关闭后备箱", "关闭尾门",
                    "关闭发动机", "关闭引擎",
                    "关闭天窗", "关闭遮阳帘",
                    "关闭极速升温", "关闭快速升温",
                    "关闭极速降温", "关闭快速降温",
                    "关闭净化", "关闭空气净化", "关闭座舱通风",
                    "关闭除霜",
                    "关闭哨兵模式", "关闭停车守卫",
                    "关闭充电口", "关闭充电口盖" -> ControlDirection.CLOSE;
            default -> null;
        };
    }

    static Boolean explicitLocked(String label) {
        if (label == null) return null;
        return switch (label) {
            case "车门已上锁", "车辆已上锁", "车门已锁", "车辆已锁", "车门已闭锁", "车辆已闭锁" -> true;
            case "车门已解锁", "车辆已解锁", "车门未锁", "车辆未锁" -> false;
            default -> null;
        };
    }

    static Binding binding(WidgetTree.Button button) {
        CarAction action = actionForSlot(button.slot());
        return action == null ? null : new Binding(button.slot(), button.fingerprint(), action.id, "");
    }

    static CarAction actionForSlot(String slot) {
        return switch (slot) {
            case "fr_unlock" -> CarAction.LYNK_UNLOCK;
            case "fr_window" -> CarAction.LYNK_WINDOW;
            case "fr_kjck" -> CarAction.LYNK_KJCK;
            case "fr_ccqk" -> CarAction.LYNK_CCQK;
            default -> null;
        };
    }

    static SlotState slotState(WidgetTree tree, View root, String slot,
                               WidgetTree.Button button, boolean ownerMarked) {
        if (tree.confirmationVisible(root)) return SlotState.CONFIRMING;
        if (tree.loading(root) || tree.slotLoading(root, slot)) return SlotState.LOADING;
        if (button == null || (!ownerMarked && button.match() == null && button.lynkIcon() == null)) {
            return SlotState.UNKNOWN;
        }
        return SlotState.READY;
    }
}
