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

public final class Batch2BrandPacksTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static Path brandPacksDir() {
        return List.of("../../brand-packs", "../brand-packs", "brand-packs").stream()
                .map(Path::of).filter(Files::isDirectory).findFirst().orElseThrow();
    }

    private static JSONObject packJson(String slug) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(brandPacksDir().resolve(slug + ".json")), StandardCharsets.UTF_8));
    }

    private static BrandPack verifiedPack(String slug) throws Exception {
        return BrandPackStore.verified(Files.readAllBytes(brandPacksDir().resolve(slug + "-v1.brandpack")));
    }

    @Test public void verifiesAvatrPackTelemetryActionsAndSwingDoorExclusion() throws Exception {
        BrandPack pack = verifiedPack("avatr");
        assertTrue(pack.hasVerifiedPayload());
        assertEquals("AVATR", pack.id());
        assertEquals("阿维塔", pack.name());
        assertEquals(185, pack.minPhoneVersionCode());
        assertEquals("com.avatar.buyer.client", pack.packageName());
        assertEquals("com.avatar.car.ui.widget.CarWidgetProvider", pack.provider());
        assertEquals(129L, pack.officialVersion());
        assertEquals("2378587d71f6feb44575567889367c16d34112844d6cb52b62ffefb10197b596", pack.certificate());
        assertEquals("widget_car", pack.layout());
        assertTrue(pack.matchesLayout("widget_car"));
        assertFalse(pack.matchesLayout("widget_car_2_2"));

        // Trust checks vendor signing certificate without hard official App version lock
        assertTrue(pack.evaluateOfficialState(true, true, 129L, "4.9.3").trusted());
        assertTrue(pack.evaluateOfficialState(true, true, 135L, "5.0.0").trusted());
        assertTrue(pack.evaluateOfficialState(true, true, 120L, "4.8.0").trusted());
        assertFalse(pack.evaluateOfficialState(true, false, 129L, "4.9.3").trusted());

        var controls = pack.controls();
        assertNotNull(controls);
        assertEquals("rl_4_2", controls.vehicleContainer());
        assertEquals("btn_iv_set", controls.settings());
        assertEquals(List.of("tv_update_time"), controls.refreshViews());
        assertTrue(controls.loading().isEmpty()); // tv_control_note is visible in XML and must never be in loading
        assertEquals(4, controls.slots().size());

        var icons = controls.icons();
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED, ControlDirection.UNLOCK), icons.get("car_lock_off_widget"));
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.UNLOCKED, ControlDirection.LOCK), icons.get("car_lock_on"));
        assertEquals(new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.OPEN), icons.get("icon_control_ac_widget"));
        assertEquals(new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.CLOSE), icons.get("icon_control_ac_on"));
        assertEquals(new WidgetIcons.Match(CarAction.WINDOW_OPEN, "", ControlDirection.OPEN), icons.get("car_window_off_widget"));
        assertEquals(new WidgetIcons.Match(CarAction.WINDOW_OPEN, "", ControlDirection.CLOSE), icons.get("car_window_on"));
        assertEquals(new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.OPEN), icons.get("trunk_off_widget"));
        assertEquals(new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.CLOSE), icons.get("trunk_on"));
        assertEquals(new WidgetIcons.Match(CarAction.LI_FRUNK, "", ControlDirection.OPEN), icons.get("front_hatch_off_widget"));
        assertEquals(new WidgetIcons.Match(CarAction.LI_FRUNK, "", ControlDirection.CLOSE), icons.get("front_hatch_on"));
        assertEquals(new WidgetIcons.Match(CarAction.FIND, "", null), icons.get("find_car_off_widget"));
        assertEquals(new WidgetIcons.Match(CarAction.FIND, "", null), icons.get("icon_search_car_flash_widget"));

        // Swing doors, BLE key, spoiler, and charge port stay excluded
        for (String excluded : List.of("left_door_off_widget", "right_door_off_widget", "icon_control_ble_widget", "tail_off_widget", "charge_port_off_widget")) {
            assertFalse(excluded, icons.containsKey(excluded));
        }

        // BEV telemetry with full dated seconds timestamp ("更新于 2026-12-18 14:13:25") and sentry status
        long now = LocalDateTime.of(2026, 12, 18, 14, 15, 0).atZone(ZONE).toInstant().toEpochMilli();
        Map<String, String> texts = new HashMap<>();
        Set<String> visible = new HashSet<>(List.of("rl_4_2"));
        texts.put("tv_drive_km", "480");
        texts.put("tv_drive_p_km", "km");
        texts.put("tv_power_percent", "98");
        texts.put("tv_car_state", "驻车");
        texts.put("tv_guard_on", "哨兵已开启");
        texts.put("tv_update_time", "更新于 2026-12-18 14:13:25");

        VehicleStatus bev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, now, ZONE, true);
        assertEquals(Integer.valueOf(480), bev.totalKm());
        assertEquals(Integer.valueOf(98), bev.electricPercent());
        assertEquals("驻车 · 哨兵已开启", bev.motion());
        assertEquals(LocalDateTime.of(2026, 12, 18, 14, 13, 25).atZone(ZONE).toInstant().toEpochMilli(), bev.updatedAt());

        // EREV telemetry (Avatr 07 / 12 Kunlun EREV) with clock-only timestamp ("更新于 14:14")
        texts.put("tv_drive_km", "1020");
        texts.put("tv_electric_drivekm", "210");
        texts.put("tv_oil_drivekm", "810");
        texts.put("tv_power_percent", "92");
        texts.put("tv_update_time", "更新于 14:14");
        VehicleStatus erev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, now, ZONE, true);
        assertEquals(Integer.valueOf(1020), erev.totalKm());
        assertEquals(Integer.valueOf(210), erev.electricKm());
        assertEquals(Integer.valueOf(810), erev.fuelKm());
        assertEquals(Integer.valueOf(92), erev.electricPercent());

        // Guest overlay blocks reading
        visible.add("rl_no_login");
        assertEquals(VehicleStatus.EMPTY, pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, now, ZONE, true));
    }

    @Test public void verifiesXpengPackMultiAlternateLayoutsBevSuperErevAndNineActions() throws Exception {
        BrandPack pack = verifiedPack("xpeng");
        assertTrue(pack.hasVerifiedPayload());
        assertEquals("XPENG", pack.id());
        assertEquals("小鹏汽车", pack.name());
        assertEquals(185, pack.minPhoneVersionCode());
        assertEquals("com.xiaopeng.mycarinfo", pack.packageName());
        assertEquals("com.xiaopeng.common.car.widget.provider.WidgetProviderWideV2", pack.provider());
        assertEquals("162fb40e0725bcfcc0932a4d6bcd9606973b6443ebe1d2fa84ae735867286ee7", pack.certificate());

        // Standard, light, and night WideV2 layouts match; legacy V1 and 2x2 small do not
        assertTrue(pack.matchesLayout("widget_wide_v2"));
        assertTrue(pack.matchesLayout("widget_wide_v2_light"));
        assertTrue(pack.matchesLayout("widget_wide_v2_night"));
        assertFalse(pack.matchesLayout("widget_wide"));
        assertFalse(pack.matchesLayout("widget_small"));
        assertFalse(pack.matchesLayout(""));

        var icons = pack.controls().icons();
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED, ControlDirection.UNLOCK), icons.get("car_lock_close_night"));
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.UNLOCKED, ControlDirection.LOCK), icons.get("car_unlock_open"));
        assertEquals(new WidgetIcons.Match(CarAction.COOL, "", ControlDirection.OPEN), icons.get("air_cool_close"));
        assertEquals(new WidgetIcons.Match(CarAction.HEAT, "", ControlDirection.OPEN), icons.get("air_heat_close_light"));
        assertEquals(new WidgetIcons.Match(CarAction.PURIFY, "", ControlDirection.OPEN), icons.get("air_deodorize_night"));
        assertEquals(new WidgetIcons.Match(CarAction.SENTRY, "", ControlDirection.OPEN), icons.get("sentinel_close"));
        assertEquals(new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.CLOSE), icons.get("trunk_open_middle"));
        assertFalse(icons.containsKey("unlock")); // V1 monochrome unlock excluded to preserve L1 separation
        assertFalse(icons.containsKey("slider_door_close"));
        assertFalse(icons.containsKey("charge_home"));

        long novNow = LocalDateTime.of(2026, 11, 3, 12, 35, 0).atZone(ZONE).toInstant().toEpochMilli();
        Map<String, String> texts = new HashMap<>();
        Set<String> visible = new HashSet<>(List.of("widget_info"));
        texts.put("plate_number", "粤A·88884");
        texts.put("odometer_info", "522");
        texts.put("charge_soc", "84%");
        texts.put("calender", "更新于 11/03 12:30");

        VehicleStatus bev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> 84, novNow, ZONE, true);
        assertEquals(Integer.valueOf(522), bev.totalKm());
        assertEquals(Integer.valueOf(84), bev.electricPercent());

        // Kunpeng Super EREV sub-ranges + SeekBar battery fallback
        texts.put("odometer_info", "1380");
        texts.put("charge_soc", "");
        texts.put("tv_super_charge", "410");
        texts.put("tv_super_fuel", "970");
        VehicleStatus erev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> names.contains("charge_seekbar") ? 91 : null, novNow, ZONE, true);
        assertEquals(Integer.valueOf(1380), erev.totalKm());
        assertEquals(Integer.valueOf(410), erev.electricKm());
        assertEquals(Integer.valueOf(970), erev.fuelKm());
        assertEquals(Integer.valueOf(91), erev.electricPercent());

        // Logout and no-car overlays block telemetry
        visible.add("login_hasnocar_wide_v2");
        assertEquals(VehicleStatus.EMPTY, pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, novNow, ZONE, true));
    }

    @Test public void verifiesMgPackFuelPercentFieldAndAdaptingVehicleGate() throws Exception {
        BrandPack pack = verifiedPack("mg");
        assertTrue(pack.hasVerifiedPayload());
        assertEquals("MG", pack.id());
        assertEquals("MG", pack.name());
        assertEquals(185, pack.minPhoneVersionCode());
        assertEquals("com.saicmotor.mg", pack.packageName());
        assertEquals("com.saic.modulewidget.MiddleAppWidget", pack.provider());
        assertEquals("fbba64c01fc3727f4861ded7ab0796f2dcf05b87bdda8799c897ec9e168e32db", pack.certificate());
        assertEquals("tv_middle_widget_fuel_level", pack.fuelPercentField());

        var icons = pack.controls().icons();
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED, ControlDirection.UNLOCK), icons.get("icon_lock_normal"));
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.UNLOCKED, ControlDirection.LOCK), icons.get("appwidget_icon_lock_on"));
        assertEquals(new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.OPEN), icons.get("appwidget_icon_ac_off"));
        assertEquals(new WidgetIcons.Match(CarAction.LI_WHEEL, "", ControlDirection.OPEN), icons.get("appwidget_icon_steering_wheel_heating_off"));
        assertEquals(new WidgetIcons.Match(CarAction.LI_WHEEL, "", ControlDirection.CLOSE), icons.get("appwidget_icon_steering_wheel_heating_on"));

        // MG7 / PHEV card preview: "MG7 2026款", 349 km, battery "72", fuelPercent "89" (must parse as 89%, NOT 89 km!)
        long decNow = LocalDateTime.of(2026, 12, 16, 18, 30, 0).atZone(ZONE).toInstant().toEpochMilli();
        Map<String, String> texts = new HashMap<>();
        Set<String> visible = new HashSet<>(List.of("middle_widget_normal_layout"));
        texts.put("tv_middle_widget_title", "MG7 2026款");
        texts.put("tv_middle_widget_mileage", "349");
        texts.put("tv_middle_widget_battery_level", "72");
        texts.put("tv_middle_widget_fuel_level", "89");
        texts.put("tv_middle_widget_update_str", "更新于 12/16 18:26");

        VehicleStatus phev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, decNow, ZONE, true);
        assertEquals(Integer.valueOf(349), phev.totalKm());
        assertNull(phev.electricKm());
        assertNull(phev.fuelKm());
        assertEquals(Integer.valueOf(72), phev.electricPercent());
        assertEquals(Integer.valueOf(89), phev.fuelPercent());

        // Pure ICE (battery hidden/"--")
        texts.put("tv_middle_widget_battery_level", "--");
        VehicleStatus ice = pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, decNow, ZONE, true);
        assertEquals(Integer.valueOf(349), ice.totalKm());
        assertNull(ice.electricPercent());
        assertEquals(Integer.valueOf(89), ice.fuelPercent());

        // Unadapted g25 vehicle container ("车型适配中 待开放") blocks reading
        visible.add("ll_middle_widget_vehicle_g25");
        assertEquals(VehicleStatus.EMPTY, pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, decNow, ZONE, true));
    }

    @Test public void verifiesXiaomiPackSocPercentModeRangeModeUpdatedJustNowAndMaintenanceGate() throws Exception {
        BrandPack pack = verifiedPack("xiaomi");
        assertTrue(pack.hasVerifiedPayload());
        assertEquals("XIAOMI", pack.id());
        assertEquals("小米汽车", pack.name());
        assertEquals(185, pack.minPhoneVersionCode());
        assertEquals("com.mi.car.mobile", pack.packageName());
        assertEquals("com.mi.car.mobile.homewidget.HomeWidgetMiddleProvider", pack.provider());
        assertEquals("b66337476ba58a70c33841fbc652c67e6a385c3d166b8ae4c9142109245b6504", pack.certificate());
        assertTrue(pack.matchesLayout("home_widget_middle_layout"));
        assertTrue(pack.matchesLayout("home_widget_middle_layout_mi"));
        assertFalse(pack.matchesLayout("home_widget_small_layout"));

        var icons = pack.controls().icons();
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED, ControlDirection.UNLOCK), icons.get("lock"));
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.UNLOCKED, ControlDirection.LOCK), icons.get("unlock"));
        assertEquals(new WidgetIcons.Match(CarAction.LI_FRUNK, "", ControlDirection.OPEN), icons.get("front_box_close"));
        assertEquals(new WidgetIcons.Match(CarAction.WINDOW_VENT, "", ControlDirection.OPEN), icons.get("ventilate_close"));
        assertEquals(new WidgetIcons.Match(CarAction.WINDOW_OPEN, "", ControlDirection.CLOSE), icons.get("window_open"));
        assertEquals(new WidgetIcons.Match(CarAction.SENTRY, "", ControlDirection.OPEN), icons.get("sentry_close"));
        assertFalse(icons.containsKey("charge_port_close"));
        assertFalse(icons.containsKey("remote_boot_close"));

        long now = LocalDateTime.of(2026, 12, 18, 12, 2, 15).atZone(ZONE).toInstant().toEpochMilli();
        Map<String, String> texts = new HashMap<>();
        // Note: ll_maintenance_mode is visible by default in Xiaomi's static XML, so it must NOT block normal ll_login cards!
        Set<String> visible = new HashSet<>(List.of("ll_login", "ll_maintenance_mode"));
        texts.put("tv_car_mile", "82");
        texts.put("tv_car_mile_unit", "%");
        texts.put("tv_car_status", "P  B2-2060");
        texts.put("tv_widget_desc", "更新于12:00");

        VehicleStatus socMode = pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, now, ZONE, true);
        assertNull(socMode.totalKm());
        assertEquals(Integer.valueOf(82), socMode.electricPercent());
        assertEquals("P  B2-2060", socMode.motion());

        // Range km mode + English "Updated just now"
        texts.put("tv_car_mile", "645");
        texts.put("tv_car_mile_unit", "km");
        texts.put("tv_widget_warning_desc", "充电中 · 剩余35分钟");
        texts.put("tv_widget_desc", "Updated just now");
        VehicleStatus kmMode = pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, now, ZONE, true);
        assertEquals(Integer.valueOf(645), kmMode.totalKm());
        assertEquals(now, kmMode.updatedAt());
        assertTrue(VehiclePlugState.indicatesPlug(kmMode.motion()));

        // EREV dual range mode
        texts.put("tv_car_mile", "1210");
        texts.put("tv_car_ev_mile", "235");
        texts.put("tv_car_fuel_mile", "975");
        VehicleStatus erev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, now, ZONE, true);
        assertEquals(Integer.valueOf(1210), erev.totalKm());
        assertEquals(Integer.valueOf(235), erev.electricKm());
        assertEquals(Integer.valueOf(975), erev.fuelKm());

        // Actual maintenance overlay ("ll_car_info_maintenance") blocks telemetry
        visible.add("ll_car_info_maintenance");
        assertEquals(VehicleStatus.EMPTY, pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, now, ZONE, true));
    }

    @Test public void verifiesQiyuanPackErevBevAndElevenActions() throws Exception {
        BrandPack pack = verifiedPack("qiyuan");
        assertTrue(pack.hasVerifiedPayload());
        assertEquals("QIYUAN", pack.id());
        assertEquals("长安启源", pack.name());
        assertEquals(185, pack.minPhoneVersionCode());
        assertEquals("com.changan.oushangCos1", pack.packageName());
        assertEquals("com.changan.qiyuan.widget.CarMediumWidgetProvider", pack.provider());
        assertEquals("09bd0c258f8d24b0e07930a6018f35d939f63edb97970bb30ba03e81c52b6520", pack.certificate());

        var icons = pack.controls().icons();
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED, ControlDirection.UNLOCK), icons.get("icon_lock_unselected"));
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.UNLOCKED, ControlDirection.LOCK), icons.get("icon_lock_opened"));
        assertEquals(new WidgetIcons.Match(CarAction.SUNROOF, "", ControlDirection.OPEN), icons.get("icon_top_window_unselected"));
        assertEquals(new WidgetIcons.Match(CarAction.DEFROST, "", ControlDirection.CLOSE), icons.get("icon_frost_clean_opened"));
        assertEquals(new WidgetIcons.Match(CarAction.PURIFY, "", ControlDirection.OPEN), icons.get("icon_air_clean_unselected"));
        assertEquals(new WidgetIcons.Match(CarAction.COOL, "", ControlDirection.CLOSE), icons.get("icon_cold_opened"));
        assertEquals(new WidgetIcons.Match(CarAction.HEAT, "", ControlDirection.OPEN), icons.get("icon_hot_unselected"));
        assertEquals(new WidgetIcons.Match(CarAction.SENTRY, "", ControlDirection.CLOSE), icons.get("icon_watch_opened"));
        // Picker-only *_selected grey icons stay excluded
        assertFalse(icons.containsKey("icon_lock_selected"));
        assertFalse(icons.containsKey("icon_seat_hot_unselected"));

        // Qiyuan preview layout ("阿福的电动飞度", 319 km, 150km electric + 169km fuel, "车锁未关", "更新于 08.04 12:00")
        long augNow = LocalDateTime.of(2026, 8, 4, 12, 3, 0).atZone(ZONE).toInstant().toEpochMilli();
        Map<String, String> texts = new HashMap<>();
        Set<String> visible = new HashSet<>(List.of("layout_content"));
        texts.put("tv_car_name", "阿福的电动飞度");
        texts.put("tv_remaining_distance", "319");
        texts.put("tv_remaining_power", "150km");
        texts.put("tv_remaining_fuel", "169km");
        texts.put("widget_tv_state", "车锁未关");
        texts.put("tv_update", "更新于 08.04 12:00");

        VehicleStatus erev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> names.contains("pb_power_percent") ? 68 : null, augNow, ZONE, true);
        assertEquals(Integer.valueOf(319), erev.totalKm());
        assertEquals(Integer.valueOf(150), erev.electricKm());
        assertEquals(Integer.valueOf(169), erev.fuelKm());
        assertEquals(Integer.valueOf(68), erev.electricPercent());
        assertEquals("车锁未关", erev.motion());

        visible.add("layout_without_car");
        assertEquals(VehicleStatus.EMPTY, pack.read(k -> texts.getOrDefault(k, ""), visible::contains, names -> null, augNow, ZONE, true));
    }

    @Test public void expandsDisabledIconSuffixesAndSupportsVoiceAcrossAllFiveNewNamespaces() throws Exception {
        // Verify WidgetIcons.disabledCandidates maps MG, Xiaomi, Changan, Qiyuan state suffixes to *_dis and *_disable
        assertTrue(WidgetIcons.disabledCandidates("icon_lock_normal").contains("icon_lock_disable"));
        assertTrue(WidgetIcons.disabledCandidates("appwidget_icon_ac_off").contains("appwidget_icon_ac_disable"));
        assertTrue(WidgetIcons.disabledCandidates("air_condition_close").contains("air_condition_disable"));
        assertTrue(WidgetIcons.disabledCandidates("lock").contains("lock_disable"));
        assertTrue(WidgetIcons.disabledCandidates("lock_sel").contains("lock_dis"));

        MiHomeVoice miHome = new MiHomeVoice();
        OppoVoiceAdapter oppo = new OppoVoiceAdapter();

        // 1. Avatr voice including LI_FRUNK ("前备厢")
        BrandConfig avatr = new BrandConfig(BrandPack.parse(packJson("avatr")));
        assertEquals(BrandConfig.AVATR_NAMESPACE, avatr.namespace);
        var avatrFrunk = miHome.parse(avatr, new VoiceAdapter.Notice(
                MiHomeVoice.PACKAGE, "a1", 1000L, "AVATR_EXTERNAL:LI_FRUNK", null, null));
        assertNotNull(avatrFrunk);
        assertEquals(CarAction.LI_FRUNK, avatrFrunk.action());
        assertEquals(ActionRouter.VoiceRoute.LEGACY_MI_HOME_CONTROL, ActionRouter.classifyVoice(avatrFrunk, avatr));

        // 2. XPeng voice including COOL, HEAT, PURIFY, SENTRY
        BrandConfig xpeng = new BrandConfig(BrandPack.parse(packJson("xpeng")));
        assertEquals(BrandConfig.XPENG_NAMESPACE, xpeng.namespace);
        for (String cmd : List.of("COOL", "HEAT", "PURIFY", "SENTRY", "TRUNK", "LOCK", "UNLOCK")) {
            assertNotNull(cmd, miHome.parse(xpeng, new VoiceAdapter.Notice(
                    MiHomeVoice.PACKAGE, "x_" + cmd, 1000L, "XPENG_EXTERNAL:" + cmd, null, null)));
        }

        // 3. MG voice including LI_WHEEL ("方向盘加热")
        BrandConfig mg = new BrandConfig(BrandPack.parse(packJson("mg")));
        assertEquals(BrandConfig.MG_NAMESPACE, mg.namespace);
        var mgWheel = miHome.parse(mg, new VoiceAdapter.Notice(
                MiHomeVoice.PACKAGE, "m1", 1000L, "MG_EXTERNAL:LI_WHEEL", null, null));
        assertNotNull(mgWheel);
        assertEquals(CarAction.LI_WHEEL, mgWheel.action());

        // 4. Xiaomi voice including LI_FRUNK, WINDOW_VENT, DEFROST, SENTRY
        BrandConfig xiaomi = new BrandConfig(BrandPack.parse(packJson("xiaomi")));
        assertEquals(BrandConfig.XIAOMI_NAMESPACE, xiaomi.namespace);
        for (String cmd : List.of("LI_FRUNK", "WINDOW_VENT", "WINDOW_OPEN", "WINDOW_CLOSE", "DEFROST", "SENTRY")) {
            assertNotNull(cmd, miHome.parse(xiaomi, new VoiceAdapter.Notice(
                    MiHomeVoice.PACKAGE, "mi_" + cmd, 1000L, "XIAOMI_EXTERNAL:" + cmd, null, null)));
        }

        // 5. Qiyuan voice including SUNROOF, DEFROST, PURIFY, COOL, HEAT, SENTRY
        BrandConfig qiyuan = new BrandConfig(BrandPack.parse(packJson("qiyuan")));
        assertEquals(BrandConfig.QIYUAN_NAMESPACE, qiyuan.namespace);
        for (String cmd : List.of("SUNROOF", "DEFROST", "PURIFY", "COOL", "HEAT", "SENTRY", "FIND")) {
            assertNotNull(cmd, miHome.parse(qiyuan, new VoiceAdapter.Notice(
                    MiHomeVoice.PACKAGE, "q_" + cmd, 1000L, "QIYUAN_EXTERNAL:" + cmd, null, null)));
        }

        // Verify Oppo Breeno OPEN_CONFIRMATION across all 5 brands
        for (BrandConfig cfg : List.of(avatr, xpeng, mg, xiaomi, qiyuan)) {
            var notice = oppo.parse(cfg, new VoiceAdapter.Notice(
                    OppoVoiceAdapter.PACKAGE, "o_" + cfg.id, 1000L, cfg.namespace + ":OPEN_CONFIRMATION", null, null));
            assertNotNull(cfg.id, notice);
            assertEquals(ActionRouter.VoiceRoute.CONFIRMATION_PAGE, ActionRouter.classifyVoice(notice, cfg));
        }
    }
}
