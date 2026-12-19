package com.otrong.carcontrol.phone;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public final class WulingBrandPackTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static Path brandPacksDir() {
        return List.of("../../brand-packs", "../brand-packs", "brand-packs").stream()
                .map(Path::of).filter(Files::isDirectory).findFirst().orElseThrow();
    }

    private static JSONObject wulingJson() throws Exception {
        return new JSONObject(new String(Files.readAllBytes(brandPacksDir().resolve("wuling.json")), StandardCharsets.UTF_8));
    }

    @Test public void parsesWulingRulesAndControlIcons() throws Exception {
        BrandPack pack = BrandPack.parse(wulingJson());
        assertEquals("WULING", pack.id());
        assertEquals("五菱汽车", pack.name());
        assertEquals("com.cloudy.linglingbang", pack.packageName());
        assertEquals("com.cloudy.linglingbang.app.widget.provider.CarWidgetControl4x2", pack.provider());
        assertEquals(1933L, pack.officialVersion());
        assertEquals("V8.2.25", pack.officialVersionName());
        assertEquals("1fcbb1295ae1575f1463dfd3d35d14e52b8556265a95eab90f9b297aa0ef5b3f", pack.certificate());
        assertEquals("layout_car_widget_control_4x2", pack.layout());
        assertEquals("tv_car_name", pack.vehicleName());
        assertEquals("tv_time", pack.times().get(0));
        assertTrue(pack.motion().isEmpty());
        assertEquals(List.of("bar_battery"), pack.electricBars());

        var controls = pack.controls();
        assertNotNull(controls);
        assertTrue(controls.isIconButtons());
        assertTrue(controls.minutePrecision());
        assertEquals("ly_control", controls.vehicleContainer());
        assertEquals("ic_travel_car_control_", controls.iconPrefix());
        assertEquals(List.of("tv_time", "im_refresh", "layout_refresh"), controls.refreshViews());
        assertEquals(4, controls.slots().size());

        var icons = controls.icons();
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED, ControlDirection.UNLOCK), icons.get("lock_normal"));
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.UNLOCKED, ControlDirection.LOCK), icons.get("lock_doing"));
        assertEquals(new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.OPEN), icons.get("daildoor_normal"));
        assertEquals(new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.CLOSE), icons.get("daildoor_doing"));
        assertEquals(new WidgetIcons.Match(CarAction.WINDOW_OPEN, "", ControlDirection.OPEN), icons.get("window_normal"));
        assertEquals(new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.OPEN), icons.get("air_normal"));
        assertEquals(new WidgetIcons.Match(CarAction.FIND, "", null), icons.get("find_normal"));
        assertFalse(icons.containsKey("lock_normal_dis"));
    }

    @Test public void readsBatteryAndChinesePeriodClockFromWidgetText() throws Exception {
        BrandPack pack = BrandPack.parse(wulingJson());
        long now = LocalDateTime.of(2026, 12, 19, 15, 0, 0).atZone(ZONE).toInstant().toEpochMilli();
        Map<String, String> texts = new HashMap<>();
        Set<String> visible = new HashSet<>(List.of("ly_control"));
        Map<String, Integer> bars = new HashMap<>();
        texts.put("tv_car_name", "五菱星光EV");
        texts.put("tv_time", "下午 2:45");
        texts.put("tv_battery_label", "剩余电量");
        texts.put("tv_battery", "51");
        texts.put("tv_battery_suffix", "%");
        bars.put("bar_battery", 51);

        VehicleStatus status = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> names.stream().filter(bars::containsKey).map(bars::get).findFirst().orElse(null),
                now, ZONE, true);
        assertNull(status.totalKm());
        assertEquals(Integer.valueOf(51), status.electricPercent());
        assertNull(status.fuelPercent());
        assertEquals(LocalDateTime.of(2026, 12, 19, 14, 45, 0).atZone(ZONE).toInstant().toEpochMilli(), status.updatedAt());
        assertTrue(status.motion().isEmpty());

        // 上午 9:05 同样可解析；无数据层可见时整卡拦截
        texts.put("tv_time", "上午 9:05");
        VehicleStatus morning = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> names.stream().filter(bars::containsKey).map(bars::get).findFirst().orElse(null),
                now, ZONE, true);
        assertEquals(LocalDateTime.of(2026, 12, 19, 9, 5, 0).atZone(ZONE).toInstant().toEpochMilli(), morning.updatedAt());

        visible.add("ly_control_no_data");
        VehicleStatus blocked = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> names.stream().filter(bars::containsKey).map(bars::get).findFirst().orElse(null),
                now, ZONE, true);
        assertEquals(VehicleStatus.EMPTY, blocked);
    }

    @Test public void rejectsWrongCertificateOrUnknownTime() throws Exception {
        JSONObject bad = new JSONObject(wulingJson().toString());
        bad.put("certificate", "0".repeat(64));
        assertEquals("0".repeat(64), BrandPack.parse(bad).certificate());

        BrandPack pack = BrandPack.parse(wulingJson());
        long now = LocalDateTime.of(2026, 12, 19, 15, 0, 0).atZone(ZONE).toInstant().toEpochMilli();
        Map<String, String> texts = new HashMap<>();
        Set<String> visible = new HashSet<>(List.of("ly_control"));
        texts.put("tv_car_name", "五菱星光EV");
        texts.put("tv_time", "--");
        texts.put("tv_battery", "51");
        texts.put("tv_battery_suffix", "%");
        VehicleStatus unknown = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> 51, now, ZONE, true);
        assertEquals(VehicleStatus.EMPTY, unknown);
    }
}
