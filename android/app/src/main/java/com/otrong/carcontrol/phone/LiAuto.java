package com.otrong.carcontrol.phone;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class LiAuto {
    private LiAuto() {}

    record Profile(String vehicleContainer, String alternateLayout, String refresh, String iconPrefix,
                   String prompt, List<BrandConfig.Slot> slots, Map<String, String> slotLabels,
                   Map<String, CarAction> labels, Map<String, WidgetIcons.Match> icons) {
        static Profile parse(JSONObject value, int version) throws JSONException {
            if (version < 2 || !"li_auto".equals(value.getString("profile")))
                throw new JSONException("不支持的车控配置");
            var slots = new ArrayList<BrandConfig.Slot>();
            var slotLabels = new LinkedHashMap<String, String>();
            var slotsJson = value.getJSONArray("slots");
            if (slotsJson.length() != 4) throw new JSONException("车控位置数量无效");
            for (int i = 0; i < slotsJson.length(); i++) {
                var slot = slotsJson.getJSONObject(i);
                String container = BrandPack.resource(slot, "container");
                if (slotLabels.put(container, BrandPack.resource(slot, "label")) != null)
                    throw new JSONException("车控位置重复");
                slots.add(new BrandConfig.Slot(container, BrandPack.resource(slot, "icon"), null));
            }
            var labels = new LinkedHashMap<String, CarAction>();
            var icons = new LinkedHashMap<String, WidgetIcons.Match>();
            var actions = value.getJSONArray("actions");
            for (int i = 0; i < actions.length(); i++) {
                var entry = actions.getJSONObject(i);
                var action = CarAction.fromId(entry.getString("id"));
                if (action == null || labels.containsValue(action)
                        || labels.put(BrandPack.field(entry, "label", "[^\\p{C}]{1,24}"), action) != null)
                    throw new JSONException("无效或重复的车控动作");
                if (action == CarAction.LOCK) {
                    addIcons(icons, entry, "unlock", new WidgetIcons.Match(action, WidgetTree.LOCKED));
                    addIcons(icons, entry, "lock", new WidgetIcons.Match(action, WidgetTree.UNLOCKED));
                } else if (action == CarAction.FIND) {
                    addIcons(icons, entry, "tap", new WidgetIcons.Match(action, ""));
                } else {
                    addIcons(icons, entry, "open", new WidgetIcons.Match(action, "", ControlDirection.OPEN));
                    addIcons(icons, entry, "close", new WidgetIcons.Match(action, "", ControlDirection.CLOSE));
                }
            }
            if (icons.isEmpty()) throw new JSONException("缺少车控图标");
            return new Profile(BrandPack.resource(value, "vehicleContainer"), BrandPack.resource(value, "alternateLayout"),
                    BrandPack.resource(value, "refresh"), BrandPack.resource(value, "iconPrefix"),
                    BrandPack.field(value, "prompt", "[^\\p{C}]{1,24}"), List.copyOf(slots), Map.copyOf(slotLabels),
                    Map.copyOf(labels), Map.copyOf(icons));
        }

        private static void addIcons(Map<String, WidgetIcons.Match> icons, JSONObject entry, String key,
                                     WidgetIcons.Match match) throws JSONException {
            var names = entry.getJSONArray(key);
            if (names.length() == 0) throw new JSONException("缺少车控方向图标");
            for (int i = 0; i < names.length(); i++) {
                String name = names.getString(i);
                if (!name.matches("[a-zA-Z_][a-zA-Z0-9_]{0,79}") || icons.put(name, match) != null)
                    throw new JSONException("无效或重复的车控图标");
            }
        }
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
        return action == CarAction.LI_REMOTE || action == CarAction.LOCK || action == CarAction.TRUNK || action == CarAction.WINDOW_OPEN;
    }

    static boolean available(boolean login, boolean car, String name, String status) {
        return !login && car && !name.isEmpty() && !name.equals("--") && !name.equals("无车辆") && !name.equals("选择我的车辆")
                && !status.matches(".*(未登录|登录已?失效|未选择车辆|无可用车辆|过期|暂无车辆|无车辆|未绑定|离线|升级中|OTA|不可用|行驶中).*");
    }

    static WidgetIcons.Match match(CarAction action, String label, WidgetIcons.Match icon, String status) {
        if (action == null) return null;
        if (action == CarAction.FIND) return icon != null && icon.action() == action ? icon : null;
        WidgetIcons.Match unknown = new WidgetIcons.Match(action, "");
        if (icon == null || icon.action() != action) return unknown;
        // 8.28.3 normally leaves widget_text empty. The router still requires a new
        // refresh timestamp and explicit confirmation against this exact target.
        if (status.trim().isEmpty()) return icon;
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

}
