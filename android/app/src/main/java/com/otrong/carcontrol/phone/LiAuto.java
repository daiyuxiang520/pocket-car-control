package com.otrong.carcontrol.phone;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class LiAuto {
    private LiAuto() {}

    record Profile(String profile, String vehicleContainer, String alternateLayout, List<String> alternateLayouts,
                   String refresh, List<String> refreshViews, String settings, List<String> settingsViews, String iconPrefix,
                   String prompt, List<BrandConfig.Slot> slots, Map<String, String> slotLabels,
                   Map<String, CarAction> labels, Map<String, WidgetIcons.Match> icons,
                   Map<CarAction, String> actionLabels, List<String> loading, boolean minutePrecision) {
        boolean isLiAuto() {
            return "li_auto".equals(profile);
        }

        boolean isIconButtons() {
            return "icon_buttons".equals(profile);
        }

        static Profile parse(JSONObject value, int version) throws JSONException {
            String profile = value.getString("profile");
            if ("li_auto".equals(profile)) {
                if (version < 2) throw new JSONException("不支持的车控配置");
                return parseLiAuto(value);
            }
            if ("icon_buttons".equals(profile)) return parseIconButtons(value);
            throw new JSONException("不支持的车控配置");
        }

        private static Profile parseLiAuto(JSONObject value) throws JSONException {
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
            String refresh = BrandPack.resource(value, "refresh");
            List<String> settingsViews = parseOptionalViews(value, "settings");
            String settings = settingsViews.isEmpty() ? "" : settingsViews.get(0);
            String altLayout = BrandPack.resource(value, "alternateLayout");
            return new Profile("li_auto", BrandPack.resource(value, "vehicleContainer"),
                    altLayout, List.of(altLayout), refresh, List.of(refresh), settings, settingsViews,
                    BrandPack.resource(value, "iconPrefix"), BrandPack.field(value, "prompt", "[^\\p{C}]{1,24}"),
                    List.copyOf(slots), Collections.unmodifiableMap(new LinkedHashMap<>(slotLabels)),
                    Collections.unmodifiableMap(new LinkedHashMap<>(labels)),
                    Collections.unmodifiableMap(new LinkedHashMap<>(icons)),
                    Map.of(), List.of(), false);
        }

        private static Profile parseIconButtons(JSONObject value) throws JSONException {
            var slots = new ArrayList<BrandConfig.Slot>();
            var containers = new java.util.HashSet<String>();
            var slotIcons = new java.util.HashSet<String>();
            var slotsJson = value.getJSONArray("slots");
            if (slotsJson.length() < 1 || slotsJson.length() > 6) throw new JSONException("车控位置数量无效");
            for (int i = 0; i < slotsJson.length(); i++) {
                var slot = slotsJson.getJSONObject(i);
                String container = BrandPack.resource(slot, "container");
                String icon = BrandPack.resource(slot, "icon");
                String progress = slot.has("progress") ? BrandPack.resource(slot, "progress") : "";
                String activeIcon = slot.has("activeIcon") ? BrandPack.resource(slot, "activeIcon") : "";
                if (!containers.add(container) || !slotIcons.add(icon)
                        || (!activeIcon.isEmpty() && !slotIcons.add(activeIcon)))
                    throw new JSONException("车控位置重复");
                slots.add(new BrandConfig.Slot(container, icon, progress, activeIcon));
            }
            var actionLabels = new LinkedHashMap<CarAction, String>();
            var icons = new LinkedHashMap<String, WidgetIcons.Match>();
            var actions = value.getJSONArray("actions");
            if (actions.length() < 1 || actions.length() > 12) throw new JSONException("车控动作数量无效");
            for (int i = 0; i < actions.length(); i++) {
                var entry = actions.getJSONObject(i);
                var action = CarAction.fromId(entry.getString("id"));
                if (action == null || actionLabels.containsKey(action))
                    throw new JSONException("无效或重复的车控动作");
                actionLabels.put(action, BrandPack.field(entry, "label", "[^\\p{C}]{1,24}"));
                boolean hasDirectional = entry.has("open") || entry.has("close");
                boolean hasLockStates = entry.has("unlock") || entry.has("lock");
                if (hasLockStates) {
                    if (action != CarAction.LOCK || hasDirectional || entry.has("tap") || entry.has("direction")) {
                        throw new JSONException("无效的车控方向配置");
                    }
                    if (entry.has("unlock")) {
                        addIcons(icons, entry, "unlock",
                                new WidgetIcons.Match(action, WidgetTree.LOCKED, ControlDirection.UNLOCK));
                    }
                    if (entry.has("lock")) {
                        addIcons(icons, entry, "lock",
                                new WidgetIcons.Match(action, WidgetTree.UNLOCKED, ControlDirection.LOCK));
                    }
                    continue;
                }
                if (hasDirectional) {
                    if (entry.has("tap") || entry.has("direction") || !supportsOpenClose(action)) {
                        throw new JSONException("无效的车控方向配置");
                    }
                    if (entry.has("open")) {
                        addIcons(icons, entry, "open", new WidgetIcons.Match(action, "", ControlDirection.OPEN));
                    }
                    if (entry.has("close")) {
                        addIcons(icons, entry, "close", new WidgetIcons.Match(action, "", ControlDirection.CLOSE));
                    }
                    continue;
                }
                ControlDirection direction = null;
                if (entry.has("direction")) {
                    direction = ControlDirection.fromId(BrandPack.field(entry, "direction", "[a-z_]+"));
                    if (direction == null) throw new JSONException("无效的车控方向");
                }
                if (action == CarAction.LOCK) {
                    if (direction == null) throw new JSONException("车锁动作需要方向");
                } else if (direction != null && !action.acceptsDirection(direction)) {
                    throw new JSONException("车控动作不支持该方向");
                }
                addIcons(icons, entry, "tap", new WidgetIcons.Match(action, "", direction));
            }
            if (icons.isEmpty()) throw new JSONException("缺少车控图标");
            String timePrecision = value.optString("timePrecision", "second");
            if (!"second".equals(timePrecision) && !"minute".equals(timePrecision))
                throw new JSONException("无效的车控时间精度");
            List<String> refreshViews = parseRefreshViews(value);
            List<String> settingsViews = parseOptionalViews(value, "settings");
            String settings = settingsViews.isEmpty() ? "" : settingsViews.get(0);
            List<String> alternateLayouts = parseOptionalViews(value, "alternateLayout");
            String alternateLayout = alternateLayouts.isEmpty() ? "" : alternateLayouts.get(0);
            return new Profile("icon_buttons", BrandPack.resource(value, "vehicleContainer"),
                    alternateLayout, alternateLayouts,
                    refreshViews.get(0), refreshViews, settings, settingsViews,
                    BrandPack.resource(value, "iconPrefix"), "",
                    List.copyOf(slots), Map.of(), Map.of(),
                    Collections.unmodifiableMap(new LinkedHashMap<>(icons)),
                    Collections.unmodifiableMap(new LinkedHashMap<>(actionLabels)),
                    value.has("loading") ? resources(value, "loading") : List.of(), "minute".equals(timePrecision));
        }

        private static boolean supportsOpenClose(CarAction action) {
            return action == CarAction.TRUNK || action.isWindow() || action.isSwitch();
        }

        private static List<String> parseRefreshViews(JSONObject value) throws JSONException {
            Object raw = value.get("refresh");
            if (raw instanceof org.json.JSONArray) {
                List<String> list = resources(value, "refresh");
                if (list.isEmpty()) throw new JSONException("缺少刷新资源");
                return list;
            }
            return List.of(BrandPack.resource(value, "refresh"));
        }

        private static List<String> parseOptionalViews(JSONObject value, String key) throws JSONException {
            if (!value.has(key) || value.isNull(key)) return List.of();
            Object raw = value.get(key);
            if (raw instanceof org.json.JSONArray) {
                List<String> list = resources(value, key);
                if (list.isEmpty()) throw new JSONException("缺少配置资源 " + key);
                return list;
            }
            return List.of(BrandPack.resource(value, key));
        }

        private static List<String> resources(JSONObject value, String key) throws JSONException {
            var array = value.getJSONArray(key);
            if (array.length() > 8) throw new JSONException("无效字段 " + key);
            var names = new ArrayList<String>();
            for (int i = 0; i < array.length(); i++) {
                String name = array.getString(i);
                if (!name.matches("[a-zA-Z_][a-zA-Z_0-9]{0,79}") || names.contains(name))
                    throw new JSONException("无效字段 " + key);
                names.add(name);
            }
            return List.copyOf(names);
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
                && !status.matches(".*(未登录|登录已?失效|未选择车辆|无可用车辆|过期|暂无车辆|无车辆|未绑定|离线|升级中|OTA|不可用|当前车辆不支持|车端已关闭数据分享|开启你的蔚来之旅|开启乐道之旅|开启您的爱车之旅|维修中|行驶中).*");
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
