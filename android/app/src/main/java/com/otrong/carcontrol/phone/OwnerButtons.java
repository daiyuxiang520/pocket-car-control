package com.otrong.carcontrol.phone;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

record OwnerButtons(List<BrandConfig.Slot> slots, List<String> refreshViews,
                    Map<String, WidgetIcons.Match> icons) {
    private static final Map<String, WidgetIcons.Match> STATES = createStates();
    private static final Set<String> REQUIRED_STATES = Set.of(
            "locked", "unlocked", "climateOff", "climateOn", "find", "windowToggle");
    private static final List<Map.Entry<String, String>> OPTIONAL_PAIRED_STATES = List.of(
            Map.entry("trunkOff", "trunkOn"),
            Map.entry("sentryOff", "sentryOn"));
    private static final List<Map.Entry<CarAction, String>> FEATURE_ORDER = List.of(
            Map.entry(CarAction.LOCK, "车锁"),
            Map.entry(CarAction.CLIMATE, "空调"),
            Map.entry(CarAction.TRUNK, "后备箱"),
            Map.entry(CarAction.FIND, "寻车"),
            Map.entry(CarAction.WINDOW_TOGGLE, "切换车窗"),
            Map.entry(CarAction.SENTRY, "哨兵模式"));

    private static Map<String, WidgetIcons.Match> createStates() {
        var states = new LinkedHashMap<String, WidgetIcons.Match>();
        states.put("locked", new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED));
        states.put("unlocked", new WidgetIcons.Match(CarAction.LOCK, WidgetTree.UNLOCKED));
        states.put("climateOff", new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.OPEN));
        states.put("climateOn", new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.CLOSE));
        states.put("trunkOff", new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.OPEN));
        states.put("trunkOn", new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.CLOSE));
        states.put("find", new WidgetIcons.Match(CarAction.FIND, ""));
        states.put("windowToggle", new WidgetIcons.Match(CarAction.WINDOW_TOGGLE, ""));
        states.put("sentryOff", new WidgetIcons.Match(CarAction.SENTRY, "", ControlDirection.OPEN));
        states.put("sentryOn", new WidgetIcons.Match(CarAction.SENTRY, "", ControlDirection.CLOSE));
        return Map.copyOf(states);
    }

    boolean hasAction(CarAction action) {
        if (action == null) return false;
        for (WidgetIcons.Match match : icons.values()) {
            if (match.action() == action) return true;
        }
        return false;
    }

    List<String> featureLabels() {
        var labels = new ArrayList<String>();
        for (var entry : FEATURE_ORDER) {
            if (hasAction(entry.getKey())) labels.add(entry.getValue());
        }
        return List.copyOf(labels);
    }

    boolean hasQuickTileAction() {
        for (CarAction supported : QuickTiles.supportedActions()) {
            if (hasAction(supported)) return true;
        }
        return false;
    }

    static OwnerButtons parse(JSONObject value) throws JSONException {
        var entries = value.getJSONArray("slots");
        if (entries.length() != 4) throw new JSONException("需要四个车控槽位");
        var slots = new ArrayList<BrandConfig.Slot>();
        var names = new HashSet<String>();
        for (int i = 0; i < entries.length(); i++) {
            var entry = entries.getJSONObject(i);
            var slot = new BrandConfig.Slot(BrandPack.resource(entry, "container"),
                    BrandPack.resource(entry, "icon"), BrandPack.resource(entry, "progress"));
            if (!names.add(slot.container()) || !names.add(slot.icon()) || !names.add(slot.progress()))
                throw new JSONException("车控槽位资源重复");
            slots.add(slot);
        }
        var refresh = BrandPack.resources(value, "refresh");
        if (refresh.isEmpty()) throw new JSONException("缺少刷新资源");
        var icons = new LinkedHashMap<String, WidgetIcons.Match>();
        var states = value.getJSONObject("icons");
        for (Iterator<String> it = states.keys(); it.hasNext(); ) {
            String key = it.next();
            if (!STATES.containsKey(key)) throw new JSONException("车控图标状态不完整");
        }
        for (String required : REQUIRED_STATES) {
            if (!states.has(required)) throw new JSONException("车控图标状态不完整");
        }
        for (var pair : OPTIONAL_PAIRED_STATES) {
            if (states.has(pair.getKey()) != states.has(pair.getValue())) {
                throw new JSONException("车控图标状态不完整");
            }
        }
        for (var state : STATES.entrySet()) {
            if (!states.has(state.getKey())) continue;
            var variants = BrandPack.resources(states, state.getKey());
            if (variants.isEmpty()) throw new JSONException("缺少车控图标");
            for (String variant : variants) {
                if (icons.putIfAbsent(variant, state.getValue()) != null)
                    throw new JSONException("车控图标资源重复");
            }
        }
        return new OwnerButtons(List.copyOf(slots), refresh, Map.copyOf(icons));
    }
}
