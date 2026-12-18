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

public final class VoyahBrandPackTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static Path brandPacksDir() {
        return List.of("../../brand-packs", "../brand-packs", "brand-packs").stream()
                .map(Path::of).filter(Files::isDirectory).findFirst().orElseThrow();
    }

    private static JSONObject voyahJson() throws Exception {
        return new JSONObject(new String(Files.readAllBytes(brandPacksDir().resolve("voyah.json")), StandardCharsets.UTF_8));
    }

    @Test public void verifiesSignedVoyahPackDualTimeChannelsAndControlSlots() throws Exception {
        byte[] signed = Files.readAllBytes(brandPacksDir().resolve("voyah-v1.brandpack"));
        BrandPack pack = BrandPackStore.verified(signed);
        assertTrue(pack.hasVerifiedPayload());
        assertEquals("VOYAH", pack.id());
        assertEquals("岚图", pack.name());
        assertEquals(1, pack.version());
        assertEquals(179, pack.minPhoneVersionCode());
        assertEquals("6.3.0", pack.officialVersionName());
        assertEquals("com.voyah.fassistant", pack.packageName());
        assertEquals("com.voyah.fassistant.widget.BigCarWidgetProviderNewStyle", pack.provider());
        assertEquals(20261125L, pack.officialVersion());
        assertEquals("b8f9aa9d4185045fd56381376844de6639c4de79a850d84f48ff348b781587ea", pack.certificate());
        assertEquals("layout_widget_car_newstyle", pack.layout());
        assertEquals("ll_default_view", pack.login());
        assertEquals("tv_car_mileage", pack.total());
        assertEquals("tv_widget_power", pack.electric());
        assertEquals("tv_widget_battery", pack.battery());
        assertEquals(List.of("progressbar_widget_battery"), pack.electricBars());
        assertEquals("tv_widget_gas", pack.fuel());
        assertEquals(List.of("tv_widget_change_time", "tv_widget_range_change_time"), pack.charges());
        assertEquals(List.of("tv_widget_refresh_time", "tv_widget_range_refresh_time"), pack.times());

        var controls = pack.controls();
        assertNotNull(controls);
        assertTrue(controls.isIconButtons());
        assertTrue(controls.minutePrecision());
        assertEquals("rl_car_info", controls.vehicleContainer());
        assertEquals(4, controls.slots().size());

        var icons = controls.icons();
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED, ControlDirection.UNLOCK), icons.get("clock_n"));
        assertEquals(new WidgetIcons.Match(CarAction.LOCK, WidgetTree.UNLOCKED, ControlDirection.LOCK), icons.get("clock_s"));
        assertEquals(new WidgetIcons.Match(CarAction.WINDOW_OPEN, "", ControlDirection.OPEN), icons.get("windos_n"));
        assertEquals(new WidgetIcons.Match(CarAction.WINDOW_OPEN, "", ControlDirection.CLOSE), icons.get("windos_s"));
        assertEquals(new WidgetIcons.Match(CarAction.FIND, "", null), icons.get("search_n"));
        assertEquals(new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.OPEN), icons.get("icon_widget_air_conditioner_new"));
        assertEquals(new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.CLOSE), icons.get("icon_widget_air_conditioner_new_s"));
        assertFalse(icons.containsKey("icon_widget_scan_qr"));
    }

    @Test public void readsBevAndPhevTelemetryAcrossDualTimeViewsAndBlocksGuestOverlay() throws Exception {
        BrandPack pack = BrandPack.parse(voyahJson());
        long now = LocalDateTime.of(2026, 12, 17, 10, 0, 0).atZone(ZONE).toInstant().toEpochMilli();

        // 1. BEV layout: tv_car_mileage=350, tv_widget_battery=80%, tv_widget_refresh_time="更新于 08:18"
        Map<String, String> texts = new HashMap<>();
        Set<String> visible = new HashSet<>(List.of("rl_car_info"));
        Map<String, Integer> bars = new HashMap<>();
        texts.put("tv_car_mileage", "350");
        texts.put("tv_widget_battery", "80%");
        texts.put("tv_cltc", "CLTC");
        texts.put("tv_widget_refresh_time", "更新于 08:18");
        bars.put("progressbar_widget_battery", 80);

        VehicleStatus bev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> bars.get("progressbar_widget_battery"), now, ZONE, true);
        assertEquals(Integer.valueOf(350), bev.totalKm());
        assertEquals(Integer.valueOf(80), bev.electricPercent());
        assertNull(bev.fuelKm());
        assertEquals(LocalDateTime.of(2026, 12, 17, 8, 18, 0).atZone(ZONE).toInstant().toEpochMilli(), bev.updatedAt());

        // 2. PHEV/EREV layout: tv_car_mileage=350, tv_widget_power=70, tv_widget_gas=280, tv_widget_range_refresh_time="更新于 09:42"
        texts.remove("tv_widget_refresh_time");
        texts.put("tv_widget_power", "70");
        texts.put("tv_widget_gas", "280");
        texts.put("tv_widget_range_refresh_time", "更新于 09:42");
        texts.put("tv_widget_range_change_time", "预计45分钟充满");
        VehicleStatus phev = pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> bars.get("progressbar_widget_battery"), now, ZONE, true);
        assertEquals(Integer.valueOf(350), phev.totalKm());
        assertEquals(Integer.valueOf(70), phev.electricKm());
        assertEquals(Integer.valueOf(280), phev.fuelKm());
        assertEquals("CLTC · 预计45分钟充满", phev.motion());
        assertEquals(LocalDateTime.of(2026, 12, 17, 9, 42, 0).atZone(ZONE).toInstant().toEpochMilli(), phev.updatedAt());

        // 3. Guest overlay visible -> EMPTY
        visible.add("ll_default_view");
        assertEquals(VehicleStatus.EMPTY, pack.read(k -> texts.getOrDefault(k, ""), visible::contains,
                names -> bars.get("progressbar_widget_battery"), now, ZONE, true));
    }

    @Test public void supportsVoyahMiHomeAndOppoVoiceCommands() throws Exception {
        BrandConfig voyah = new BrandConfig(BrandPack.parse(voyahJson()));
        assertEquals(BrandConfig.VOYAH_NAMESPACE, voyah.namespace);
        assertTrue(MiHomeVoice.supported(voyah.namespace));
        assertEquals(9, MiHomeVoice.commands(voyah.namespace).length);

        MiHomeVoice miHome = new MiHomeVoice();
        var lock = miHome.parse(voyah, new VoiceAdapter.Notice(MiHomeVoice.PACKAGE, "1", 1000L, "VOYAH_EXTERNAL:LOCK", null, null));
        assertNotNull(lock);
        assertEquals(CarAction.LOCK, lock.action());
        assertEquals(ControlDirection.LOCK, lock.direction());

        var unlock = miHome.parse(voyah, new VoiceAdapter.Notice(MiHomeVoice.PACKAGE, "2", 1000L, "VOYAH_EXTERNAL:UNLOCK", null, null));
        assertNotNull(unlock);
        assertEquals(CarAction.LOCK, unlock.action());
        assertEquals(ControlDirection.UNLOCK, unlock.direction());

        assertNull(miHome.parse(voyah, new VoiceAdapter.Notice(MiHomeVoice.PACKAGE, "3", 1000L, "VOYAH_EXTERNAL:TRUNK", null, null)));

        var oppo = new OppoVoiceAdapter().parse(voyah,
                new VoiceAdapter.Notice(OppoVoiceAdapter.PACKAGE, "4", 1000L, "VOYAH_EXTERNAL:OPEN_CONFIRMATION", null, null));
        assertNotNull(oppo);
        assertEquals(ActionRouter.VoiceRoute.CONFIRMATION_PAGE, ActionRouter.classifyVoice(oppo, voyah));
    }
}
