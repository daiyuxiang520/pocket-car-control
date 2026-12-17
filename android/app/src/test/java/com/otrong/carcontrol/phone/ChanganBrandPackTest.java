package com.otrong.carcontrol.phone;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.Assert.*;

public final class ChanganBrandPackTest {
    @Test public void signedReleasePacksUseTheirOwnConfirmationPolicies() throws Exception {
        Path dir = List.of("../../brand-packs", "../brand-packs", "brand-packs").stream()
                .map(Path::of).filter(Files::isDirectory).findFirst().orElseThrow();
        for (String file : List.of("lixiang", "deepal-v2", "changan")) {
            var pack = BrandPackStore.verified(Files.readAllBytes(dir.resolve(file + ".brandpack")));
            var config = new BrandConfig(pack);
            assertTrue(config.externalControl());
            assertEquals(file.equals("lixiang"), config.requiresSecondTap(CarAction.LOCK));
            assertEquals(!file.equals("deepal-v2"), config.controls != null);
            if (file.equals("deepal-v2")) assertEquals(2, pack.version());
        }
    }

    private static JSONObject changan() throws Exception {
        for (String name : List.of("../../brand-packs/changan.json", "../brand-packs/changan.json", "brand-packs/changan.json")) {
            Path path = Path.of(name);
            if (Files.exists(path))
                return new JSONObject(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
        }
        throw new AssertionError("brand-packs/changan.json not found");
    }

    @Test public void parsesChanganIconButtonsPackWithoutGuessingDisabledButtons() throws Exception {
        BrandPack pack = BrandPack.parse(changan());
        assertEquals("CHANGAN", pack.id());
        assertEquals("长安引力域", pack.name());
        assertEquals("com.changan.uni", pack.packageName());
        assertEquals("com.changan.uni.widget.CarWidget4x2", pack.provider());
        assertEquals(321, pack.officialVersion());
        assertEquals("widget_trad_car_4x2", pack.layout());
        assertEquals("tv_car_name", pack.vehicleName());
        assertEquals("layout_no_login", pack.login());
        assertEquals("tv_remaining_distance", pack.electric());
        assertEquals("tv_power_percent", pack.battery());
        assertEquals("tv_remaining_fuel", pack.fuel());
        assertEquals("widget_tv_control_state", pack.charge());
        assertEquals("widget_tv_state", pack.motion());
        assertEquals("tv_update", pack.time());
        assertNull(pack.owner());
        var controls = pack.controls();
        assertEquals("icon_buttons", controls.profile());
        assertTrue(controls.isIconButtons());
        assertFalse(controls.isLiAuto());
        assertTrue(controls.minutePrecision());
        assertTrue(controls.loading().contains("widget_anim_refresh"));
        assertEquals("widget_bt_refresh", controls.refresh());
        assertEquals("layout_content", controls.vehicleContainer());
        assertEquals("widget_icon_", controls.iconPrefix());
        assertEquals("", controls.prompt());
        assertEquals(List.of("widget_bt1_container", "widget_bt2_container", "widget_bt3_container", "widget_bt4_container"),
                new BrandConfig(pack).slots);
        assertEquals("闭锁", controls.actionLabels().get(CarAction.LOCK));
        assertEquals("解锁", controls.actionLabels().get(CarAction.UNLOCK));
        assertEquals("空调", controls.actionLabels().get(CarAction.CLIMATE_TOGGLE));
        assertEquals("寻车/鸣笛", controls.actionLabels().get(CarAction.FIND));
        assertEquals(CarAction.LOCK, controls.icons().get("lock").action());
        assertEquals(ControlDirection.LOCK, controls.icons().get("lock").direction());
        assertEquals(CarAction.LOCK, controls.icons().get("lock_sel").action());
        assertEquals(ControlDirection.LOCK, controls.icons().get("lock_sel").direction());
        assertEquals(CarAction.UNLOCK, controls.icons().get("unlock").action());
        assertNull(controls.icons().get("unlock").direction());
        assertEquals(CarAction.UNLOCK, controls.icons().get("unlock_sel").action());
        assertEquals(CarAction.CLIMATE_TOGGLE, controls.icons().get("air").action());
        assertEquals(CarAction.FIND, controls.icons().get("find_car").action());
        assertEquals(CarAction.FIND, controls.icons().get("find_car_sel").action());
        for (String disabled : List.of("lock_dis", "unlock_dis", "air_dis", "find_car_dis")) {
            assertFalse(disabled, controls.icons().containsKey(disabled));
        }
        BrandConfig config = new BrandConfig(pack);
        assertTrue(config.external());
        assertFalse(config.readOnly());
        assertEquals(List.of("widget_bt_refresh"), config.refreshViews);
        assertEquals(List.of("widget_anim_refresh"), config.loading);
        assertEquals(controls.slots(), config.slotModels);
        assertEquals("widget_bt1_container", config.slots.get(0));
        assertEquals("widget_bt1", config.slotModels.get(0).icon());
        assertEquals("widget_bt1_anim", config.slotModels.get(0).progress());
        assertEquals(controls, config.controls);
    }

    @Test public void lockBlocksBothLockAndUnlockUntilObservationFinishes() throws Exception {
        var config = new BrandConfig(BrandPack.parse(changan()));
        assertFalse(config.requiresSecondTap(CarAction.LOCK));
        assertFalse(config.requiresSecondTap(CarAction.UNLOCK));
        var pending = new ControlDispatches<Object>();
        var command = new Object();
        String lock = ControlDispatches.function(CarAction.LOCK);
        String unlock = ControlDispatches.function(CarAction.UNLOCK);
        pending.add(lock, command, false);
        assertEquals(ControlDispatches.Block.FUNCTION, pending.block(lock, false));
        assertEquals(ControlDispatches.Block.FUNCTION, pending.block(unlock, false));
        assertFalse(pending.remove(lock, new Object()));
        assertTrue(pending.remove(lock, command));
        assertEquals(ControlDispatches.Block.NONE, pending.block(unlock, false));
    }

    @Test public void rejectsUnsafeOrAmbiguousIconButtonConfigurations() throws Exception {
        assertThrows(JSONException.class, () -> BrandPack.parse(changan().put("version", 0)));
        assertThrows(JSONException.class, () -> BrandPack.parse(changan().put("id", "GALAXY")));

        JSONObject missingDirection = changan();
        missingDirection.getJSONObject("controls").getJSONArray("actions").getJSONObject(0).remove("direction");
        assertThrows(JSONException.class, () -> BrandPack.parse(missingDirection));

        JSONObject unlockDirection = changan();
        unlockDirection.getJSONObject("controls").getJSONArray("actions").getJSONObject(1).put("direction", "lock");
        assertThrows(JSONException.class, () -> BrandPack.parse(unlockDirection));

        JSONObject duplicateTap = changan();
        duplicateTap.getJSONObject("controls").getJSONArray("actions").getJSONObject(1)
                .put("tap", new JSONArray().put("lock"));
        assertThrows(JSONException.class, () -> BrandPack.parse(duplicateTap));

        JSONObject legacyProfile = changan();
        legacyProfile.getJSONObject("controls").put("profile", "li_auto");
        assertThrows(JSONException.class, () -> BrandPack.parse(legacyProfile));

        JSONObject badPrecision = changan();
        badPrecision.getJSONObject("controls").put("timePrecision", "millisecond");
        assertThrows(JSONException.class, () -> BrandPack.parse(badPrecision));

        JSONObject badIcon = changan();
        badIcon.getJSONObject("controls").getJSONArray("actions").getJSONObject(2)
                .put("tap", new JSONArray().put("widget-icon-air"));
        assertThrows(JSONException.class, () -> BrandPack.parse(badIcon));
    }

    @Test public void changanActionsUseDedicatedWireNamesAndExistingFunctions() throws Exception {
        assertSame(CarAction.UNLOCK, CarAction.fromId("unlock"));
        assertSame(CarAction.CLIMATE_TOGGLE, CarAction.fromId("climate_toggle"));
        assertEquals("解锁", CarAction.UNLOCK.label);
        assertEquals("空调", CarAction.CLIMATE_TOGGLE.label);
        assertFalse(CarAction.UNLOCK.isSwitch());
        assertFalse(CarAction.CLIMATE_TOGGLE.isSwitch());
        for (ControlDirection direction : ControlDirection.values()) {
            assertFalse(CarAction.UNLOCK.acceptsDirection(direction));
            assertFalse(CarAction.CLIMATE_TOGGLE.acceptsDirection(direction));
        }
        assertEquals(CarAction.LOCK.id, ControlDispatches.function(CarAction.UNLOCK, null));
        assertEquals(CarAction.CLIMATE.id, ControlDispatches.function(CarAction.CLIMATE_TOGGLE, null));
        BandMessage unlockPrepare = BandMessage.decode(new JSONObject().put("v", 1).put("id", "test-123")
                .put("type", "prepare").put("action", "unlock").toString().getBytes(StandardCharsets.UTF_8));
        assertNotNull(unlockPrepare);
        assertNull(unlockPrepare.direction());
        BandMessage climatePrepare = BandMessage.decode(new JSONObject().put("v", 1).put("id", "test-123")
                .put("type", "prepare").put("action", "climate_toggle").toString().getBytes(StandardCharsets.UTF_8));
        assertNotNull(climatePrepare);
        assertNull(climatePrepare.direction());
    }
}