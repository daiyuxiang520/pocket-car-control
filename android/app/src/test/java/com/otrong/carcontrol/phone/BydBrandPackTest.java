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

public final class BydBrandPackTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static Path brandPacksDir() {
        return List.of("../../brand-packs", "../brand-packs", "brand-packs").stream()
                .map(Path::of).filter(Files::isDirectory).findFirst().orElseThrow();
    }

    private static JSONObject bydJson() throws Exception {
        return new JSONObject(new String(Files.readAllBytes(brandPacksDir().resolve("byd.json")), StandardCharsets.UTF_8));
    }

    @Test public void verifiesSignedBydPackMetadataAndSixControlActions() throws Exception {
        byte[] signed = Files.readAllBytes(brandPacksDir().resolve("byd-v1.brandpack"));
        BrandPack pack = BrandPackStore.verified(signed);
        assertTrue(pack.hasVerifiedPayload());
        assertEquals("BYD", pack.id());
        assertEquals("比亚迪", pack.name());
        assertEquals(1, pack.version());
        assertEquals(180, pack.minPhoneVersionCode());
        assertEquals("9.18.1", pack.officialVersionName());
        assertEquals("com.byd.aeri.caranywhere", pack.packageName());
        assertEquals("com.byd.aeri.module_widget.WidgetProvider", pack.provider());
        assertEquals(581L, pack.officialVersion());
        assertEquals("635f87782e9eee0cae4e7c8806237ce7a0829c5a5a13e47f01f0af8263293b48", pack.certificate());
        assertEquals("layout_widget", pack.layout());
        assertEquals("tv_car_name", pack.vehicleName());
        assertEquals("tv_no_login", pack.login());
        assertEquals(List.of("tv_no_card", "widget_ll_modify_mode"), pack.noCars());
        assertEquals("tv_km", pack.total());
        assertEquals("tv_km_d", pack.totalUnit());
        assertEquals("tv_xh_d", pack.totalLabel());
        assertEquals("tv_elc_unit", pack.battery());
        assertEquals(List.of("pb_ev_per", "pb_ev_per_low"), pack.electricBars());
        assertEquals("tv_oil_unit", pack.fuel());
        assertEquals(List.of("pb_oil_per", "pb_oil_per_low"), pack.fuelBars());
        assertEquals("tv_charge_tip", pack.motion());
        assertEquals(List.of("tv_refresh_time"), pack.times());

        var controls = pack.controls();
        assertNotNull(controls);
        assertTrue(controls.isIconButtons());
        assertTrue(controls.minutePrecision());
        assertEquals("ly_lookup", controls.vehicleContainer());
        assertEquals("iv_edit_bg", controls.settings());
        assertEquals(List.of("iv_refresh", "btn_refresh", "tv_refresh_time"), controls.refreshViews());
        assertEquals(List.of("img_refresh", "img_refresh_white"), controls.loading());
        assertEquals(4, controls.slots().size());

        var icons = controls.icons();
        assertEquals(new WidgetIcons.Match(CarAction.UNLOCK, "", null), icons.get("open_door"));
        assertEquals(new WidgetIcons.Match(CarAction.UNLOCK, "", null), icons.get("open_door_white"));
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, "", ControlDirection.LOCK), icons.get("close_door"));
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, "", ControlDirection.LOCK), icons.get("close_door_white"));
        assertEquals(new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.OPEN), icons.get("open_air"));
        assertEquals(new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.CLOSE), icons.get("sutdown_air"));
        assertEquals(new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.OPEN), icons.get("open_backdoor"));
        assertEquals(new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.CLOSE), icons.get("close_backdoor"));
        assertEquals(new WidgetIcons.Match(CarAction.WINDOW_OPEN, "", ControlDirection.CLOSE), icons.get("close_window"));
        assertEquals(new WidgetIcons.Match(CarAction.FIND, "", null), icons.get("bb"));
        assertEquals(new WidgetIcons.Match(CarAction.FIND, "", null), icons.get("open_light"));
        assertFalse(icons.containsKey("remote_drive"));
        assertFalse(icons.containsKey("shutdown_car"));
        assertFalse(icons.containsKey("change_car"));
    }

    @Test public void readsBevAndDmHybridTelemetryRejectsPlaceholderBarsAndBlocksOverlays() throws Exception {
        BrandPack pack = BrandPack.parse(bydJson());
        long now = LocalDateTime.of(2026, 12, 17, 10, 0, 0).atZone(ZONE).toInstant().toEpochMilli();

        // 1. DM-i / PHEV layout with full-width colon timestamp ("更新于：12-17 08:56") and charging countdown
        Map<String, String> texts = new HashMap<>();
        Set<String> visible = new HashSet<>(List.of("ly_lookup"));
        Map<String, Integer> bars = new HashMap<>();
        texts.put("tv_car_name", "秦L DM-i");
        texts.put("tv_km", "836");
        texts.put("tv_km_d", "km");
        texts.put("tv_xh_d", "续航");
        texts.put("tv_elc_unit", "90%");
        texts.put("tv_oil_unit", "80%");
        texts.put("tv_charge_tip", "充电剩余1小时20分钟");
        texts.put("tv_refresh_time", "更新于：12-17 08:56");
        bars.put("pb_ev_per", 90);
        bars.put("pb_oil_per", 80);

        VehicleStatus dmi = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> names.stream().filter(bars::containsKey).map(bars::get).findFirst().orElse(null),
                now, ZONE, true);
        assertEquals(Integer.valueOf(836), dmi.totalKm());
        assertNull(dmi.electricKm());
        assertNull(dmi.fuelKm());
        assertEquals(Integer.valueOf(90), dmi.electricPercent());
        assertEquals(Integer.valueOf(80), dmi.fuelPercent());
        assertEquals("充电剩余1小时20分钟", dmi.motion());
        assertTrue(VehiclePlugState.indicatesPlug(dmi.motion()));
        assertTrue(VehiclePlugState.indicatesPlug("11小时50分钟后充满"));
        assertEquals(LocalDateTime.of(2026, 12, 17, 8, 56, 0).atZone(ZONE).toInstant().toEpochMilli(), dmi.updatedAt());

        // 2. Pure EV (BEV) layout with clock-only timestamp ("更新于：09:30") and hidden oil section
        texts.put("tv_car_name", "海豹EV");
        texts.put("tv_km", "550");
        texts.put("tv_elc_unit", "82%");
        texts.remove("tv_oil_unit");
        bars.remove("pb_oil_per");
        texts.put("tv_charge_tip", "");
        texts.put("tv_refresh_time", "更新于：09:30");

        VehicleStatus bev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> names.stream().filter(bars::containsKey).map(bars::get).findFirst().orElse(null),
                now, ZONE, true);
        assertEquals(Integer.valueOf(550), bev.totalKm());
        assertEquals(Integer.valueOf(82), bev.electricPercent());
        assertNull(bev.fuelPercent());
        assertEquals(LocalDateTime.of(2026, 12, 17, 9, 30, 0).atZone(ZONE).toInstant().toEpochMilli(), bev.updatedAt());

        // 2b. Transparent/dark BEV card ("豹豹巴士", "523", "95%", "更新于： 12-18 21:43" with space after full-width colon)
        long dec18Evening = LocalDateTime.of(2026, 12, 18, 21, 50, 0).atZone(ZONE).toInstant().toEpochMilli();
        texts.put("tv_car_name", "豹豹巴士");
        texts.put("tv_km", "523");
        texts.put("tv_elc_unit", "95%");
        texts.put("tv_refresh_time", "更新于： 12-18 21:43");
        VehicleStatus transparentBev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> names.stream().filter(bars::containsKey).map(bars::get).findFirst().orElse(null),
                dec18Evening, ZONE, true);
        assertEquals(Integer.valueOf(523), transparentBev.totalKm());
        assertEquals(Integer.valueOf(95), transparentBev.electricPercent());
        assertNull(transparentBev.fuelPercent());
        assertEquals(LocalDateTime.of(2026, 12, 18, 21, 43, 0).atZone(ZONE).toInstant().toEpochMilli(),
                transparentBev.updatedAt());

        // 3. Uninitialized placeholder card ("---" / "--%" with default 0 progress bars) -> EMPTY
        texts.put("tv_km", "---");
        texts.put("tv_elc_unit", "--%");
        texts.put("tv_oil_unit", "--%");
        bars.put("pb_ev_per", 0);
        bars.put("pb_oil_per", 0);
        assertEquals(VehicleStatus.EMPTY, pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> names.stream().filter(bars::containsKey).map(bars::get).findFirst().orElse(null),
                now, ZONE, true));

        // 4. Unbound car ("tv_no_card") or repair mode ("widget_ll_modify_mode") or login ("tv_no_login") -> EMPTY
        texts.put("tv_km", "550");
        texts.put("tv_elc_unit", "82%");
        for (String overlay : List.of("tv_no_login", "tv_no_card", "widget_ll_modify_mode")) {
            visible.add(overlay);
            assertEquals(VehicleStatus.EMPTY, pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                    names -> 82, now, ZONE, true));
            visible.remove(overlay);
        }
    }

    @Test public void supportsBydDedicatedUnlockLockCloseWindowAndVoiceRoutes() throws Exception {
        BrandConfig byd = new BrandConfig(BrandPack.parse(bydJson()));
        assertEquals(BrandConfig.BYD_NAMESPACE, byd.namespace);
        assertTrue(MiHomeVoice.supported(byd.namespace));
        assertEquals(8, MiHomeVoice.commands(byd.namespace).length);

        MiHomeVoice miHome = new MiHomeVoice();
        var unlock = miHome.parse(byd, new VoiceAdapter.Notice(MiHomeVoice.PACKAGE, "1", 1000L, "BYD_EXTERNAL:UNLOCK", null, null));
        assertNotNull(unlock);
        assertEquals(CarAction.UNLOCK, unlock.action());
        assertNull(unlock.direction());

        var lock = miHome.parse(byd, new VoiceAdapter.Notice(MiHomeVoice.PACKAGE, "2", 1000L, "BYD_EXTERNAL:LOCK", null, null));
        assertNotNull(lock);
        assertEquals(CarAction.LOCK, lock.action());
        assertEquals(ControlDirection.LOCK, lock.direction());

        var closeWindow = miHome.parse(byd, new VoiceAdapter.Notice(MiHomeVoice.PACKAGE, "3", 1000L, "BYD_EXTERNAL:WINDOW_CLOSE", null, null));
        assertNotNull(closeWindow);
        assertEquals(CarAction.WINDOW_OPEN, closeWindow.action());
        assertEquals(ControlDirection.CLOSE, closeWindow.direction());

        assertNull(miHome.parse(byd, new VoiceAdapter.Notice(MiHomeVoice.PACKAGE, "4", 1000L, "BYD_EXTERNAL:WINDOW_OPEN", null, null)));

        var oppo = new OppoVoiceAdapter().parse(byd,
                new VoiceAdapter.Notice(OppoVoiceAdapter.PACKAGE, "5", 1000L, "BYD_EXTERNAL:OPEN_CONFIRMATION", null, null));
        assertNotNull(oppo);
        assertEquals(ActionRouter.VoiceRoute.CONFIRMATION_PAGE, ActionRouter.classifyVoice(oppo, byd));
    }
}
