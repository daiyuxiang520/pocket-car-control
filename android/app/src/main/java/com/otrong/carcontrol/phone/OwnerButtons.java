package com.otrong.carcontrol.phone;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

record OwnerButtons(List<BrandConfig.Slot> slots, List<String> refreshViews,
                    Map<String, WidgetIcons.Match> icons) {
    private static final Map<String, WidgetIcons.Match> STATES = Map.of(
            "locked", new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED),
            "unlocked", new WidgetIcons.Match(CarAction.LOCK, WidgetTree.UNLOCKED),
            "climateOff", new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.OPEN),
            "climateOn", new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.CLOSE),
            "find", new WidgetIcons.Match(CarAction.FIND, ""),
            "windowToggle", new WidgetIcons.Match(CarAction.WINDOW_TOGGLE, ""));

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
        if (states.length() != STATES.size()) throw new JSONException("车控图标状态不完整");
        for (var state : STATES.entrySet()) {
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
