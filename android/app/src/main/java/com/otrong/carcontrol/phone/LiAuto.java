package com.otrong.carcontrol.phone;

import java.time.ZoneId;
import java.time.Instant;

final class LiAuto {
    private LiAuto() {}

    static CarAction action(String label) {
        return switch (label) {
            case "车锁" -> CarAction.LOCK;
            case "空调" -> CarAction.CLIMATE;
            case "尾门" -> CarAction.TRUNK;
            case "车窗" -> CarAction.WINDOW_VENT;
            case "寻车" -> CarAction.FIND;
            case "极速制冷" -> CarAction.COOL;
            case "极速制热" -> CarAction.HEAT;
            case "除雪除冰" -> CarAction.DEFROST;
            default -> null;
        };
    }

    static final class Confirmation {
        private final long started;
        private boolean done;

        Confirmation(long started) { this.started = started; }

        void cancel() { done = true; }

        boolean consume(long now, boolean prompt) {
            if (done || !prompt || now < started || now - started >= 3000) return false;
            done = true;
            return true;
        }
    }

    static boolean twice(CarAction action) {
        return action == CarAction.LOCK || action == CarAction.TRUNK || action == CarAction.WINDOW_VENT;
    }

    static boolean available(boolean login, boolean car, String name, String status) {
        return !login && car && !name.isEmpty() && !name.equals("--")
                && !status.matches(".*(未登录|登录失效|过期|暂无车辆|无车辆|未绑定|离线|升级中|OTA|不可用|行驶中).*");
    }

    static WidgetIcons.Match match(String label, WidgetIcons.Match icon, String status) {
        CarAction action = action(label);
        if (action == null) return null;
        if (action == CarAction.FIND) return new WidgetIcons.Match(action, "");
        WidgetIcons.Match unknown = new WidgetIcons.Match(action, "");
        if (icon == null || icon.action() != action) return unknown;
        ControlDirection observed = null;
        for (String part : status.split("[,，、;；|·\\s]+")) {
            ControlDirection next = null;
            if (action == CarAction.LOCK) {
                next = switch (part) {
                    case "已锁车", "已上锁", "已锁定", "车门已锁", "车锁已锁", "车辆已锁" -> ControlDirection.UNLOCK;
                    case "未锁车", "未上锁", "已解锁", "车门未锁", "车锁已解锁", "车辆未锁" -> ControlDirection.LOCK;
                    default -> null;
                };
            } else if (part.startsWith(label)) {
                next = switch (part.substring(label.length())) {
                    case "已关闭", "关闭", "已关", "未开启" -> ControlDirection.OPEN;
                    case "已开启", "开启", "已开", "已打开", "已微开" -> ControlDirection.CLOSE;
                    default -> null;
                };
            }
            if (next == null) continue;
            if (observed != null && observed != next) return unknown;
            observed = next;
        }
        ControlDirection expected = action == CarAction.LOCK
                ? ControlDirection.forLockState(icon.lockState()) : icon.direction();
        return observed != null && observed == expected ? icon : unknown;
    }

    static VehicleStatus read(String electric, String battery, String fuel, String charge, String status,
                              String time, long now, ZoneId zone) {
        String stamp = time.replaceFirst("^(更新于|更新时间[:：]?|今天) *", "");
        if (stamp.matches("[0-9]{1,2}:[0-9]{2}(:[0-9]{2})?")) {
            stamp = Instant.ofEpochMilli(now).atZone(zone).toLocalDate() + " " + stamp;
        }
        var result = WidgetReadings.parse(BrandConfig.LIXIANG, distance(""),
                new WidgetReadings.Energy(distance(electric),
                        new WidgetReadings.Distance(battery, battery.matches("[0-9]+") ? "%" : "").percent()),
                new WidgetReadings.Energy(distance(fuel), null),
                status + (charge.isEmpty() ? "" : " · " + charge), stamp, now, zone);
        if (result.updatedAt() == 0) return VehicleStatus.EMPTY;
        long updated = result.updatedAt();
        if (stamp.matches(".* [0-9]{1,2}:[0-9]{2}:[0-5][0-9]"))
            updated += 1000L * Integer.parseInt(stamp.substring(stamp.length() - 2));
        if (updated > now) return VehicleStatus.EMPTY;
        return new VehicleStatus(null, result.electricKm(), result.fuelKm(), result.electricPercent(),
                null, result.motion(), updated, time);
    }

    private static WidgetReadings.Distance distance(String text) {
        return new WidgetReadings.Distance(text, text.matches("[0-9]+") ? "km" : "");
    }
}
