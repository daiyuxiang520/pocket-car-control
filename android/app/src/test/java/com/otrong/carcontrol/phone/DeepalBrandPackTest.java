package com.otrong.carcontrol.phone;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class DeepalBrandPackTest {
    private static Path brandPacks() {
        return List.of("../../brand-packs", "../brand-packs", "brand-packs").stream()
                .map(Path::of).filter(Files::isDirectory).findFirst().orElseThrow();
    }

    @Test public void deepalV4MapsTrunkSentryAndFlashOnlyFindWhileKeepingV2AndV3Compatible() throws Exception {
        BrandPack v2 = BrandPackStore.verified(Files.readAllBytes(brandPacks().resolve("deepal-v2.brandpack")));
        BrandPack v3 = BrandPackStore.verified(Files.readAllBytes(brandPacks().resolve("deepal-v3.brandpack")));
        BrandPack v4 = BrandPackStore.verified(Files.readAllBytes(brandPacks().resolve("deepal-v4.brandpack")));

        assertEquals(2, v2.version());
        assertEquals(3, v3.version());
        assertEquals(4, v4.version());
        assertEquals("deepal.com.cn.app", v4.packageName());
        assertEquals("1.10.7", v4.officialVersionName());
        assertEquals(1919L, v4.officialVersion());
        assertEquals(182, v4.minPhoneVersionCode());

        Map<String, WidgetIcons.Match> icons = v4.ownerButtons().icons();
        for (String name : List.of("icon_widget_car_trunk", "night_icon_widget_car_trunk", "follow_system_icon_widget_car_trunk")) {
            assertEquals(new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.OPEN), icons.get(name));
        }
        for (String name : List.of("icon_widget_car_trunk_open", "night_icon_widget_car_trunk_open", "follow_system_icon_widget_car_trunk_open")) {
            assertEquals(new WidgetIcons.Match(CarAction.TRUNK, "", ControlDirection.CLOSE), icons.get(name));
        }
        for (String name : List.of("icon_widget_car_light_honking", "icon_widget_car_light",
                "icon_widget_car_light_open", "night_icon_widget_car_light_open", "follow_system_icon_widget_car_light_open")) {
            assertEquals(new WidgetIcons.Match(CarAction.FIND, ""), icons.get(name));
        }
        assertEquals(new WidgetIcons.Match(CarAction.SENTRY, "", ControlDirection.OPEN),
                icons.get("icon_widget_car_sentry_mode"));
        assertEquals(new WidgetIcons.Match(CarAction.SENTRY, "", ControlDirection.CLOSE),
                icons.get("icon_widget_car_sentry_mode_open"));

        assertNull(icons.get("icon_widget_sky_window_close"));
        assertNull(icons.get("icon_widget_car_no_key_drive"));
        assertNull(icons.get("icon_widget_car_shortcut"));

        assertEquals(List.of("车况", "车锁", "空调", "寻车", "切换车窗", "语音", "快捷磁贴"),
                BrandResourceCenter.deriveFeatures(v3));
        assertEquals(List.of("车况", "车锁", "空调", "后备箱", "寻车", "切换车窗", "哨兵模式", "语音", "快捷磁贴"),
                BrandResourceCenter.deriveFeatures(v4));
    }

    @Test public void ownerButtonsRejectUnpairedOptionalStatesAndUnknownKeys() throws Exception {
        String raw = new String(Files.readAllBytes(brandPacks().resolve("deepal.json")), StandardCharsets.UTF_8);

        JSONObject unpairedTrunk = new JSONObject(raw);
        unpairedTrunk.getJSONObject("ownerButtons").getJSONObject("icons").remove("trunkOn");
        assertThrows(JSONException.class, () -> BrandPack.parse(unpairedTrunk));

        JSONObject unpairedSentry = new JSONObject(raw);
        unpairedSentry.getJSONObject("ownerButtons").getJSONObject("icons").remove("sentryOff");
        assertThrows(JSONException.class, () -> BrandPack.parse(unpairedSentry));

        JSONObject unknownKey = new JSONObject(raw);
        unknownKey.getJSONObject("ownerButtons").getJSONObject("icons")
                .put("skyWindowOff", new org.json.JSONArray().put("icon_widget_sky_window_close"));
        assertThrows(JSONException.class, () -> BrandPack.parse(unknownKey));
    }

    @Test public void deepalVoiceSupportsTrunkAndSentryAlongsideExistingCommands() throws Exception {
        BrandConfig deepal = new BrandConfig(BrandPackStore.verified(
                Files.readAllBytes(brandPacks().resolve("deepal-v4.brandpack"))));
        assertEquals(9, MiHomeVoice.commands(deepal.namespace).length);

        MiHomeVoice voice = new MiHomeVoice();
        var trunk = voice.parse(deepal, new VoiceAdapter.Notice(
                MiHomeVoice.PACKAGE, "t1", 10_000L, "DEEPAL_EXTERNAL:TRUNK", null, null));
        assertNotNull(trunk);
        assertEquals(CarAction.TRUNK, trunk.action());
        assertNull(trunk.direction());
        assertEquals(ActionRouter.VoiceRoute.LEGACY_MI_HOME_CONTROL, ActionRouter.classifyVoice(trunk, deepal));

        var sentry = voice.parse(deepal, new VoiceAdapter.Notice(
                MiHomeVoice.PACKAGE, "s1", 10_000L, "DEEPAL_EXTERNAL:SENTRY", null, null));
        assertNotNull(sentry);
        assertEquals(CarAction.SENTRY, sentry.action());
        assertNull(sentry.direction());
        assertEquals(ActionRouter.VoiceRoute.LEGACY_MI_HOME_CONTROL, ActionRouter.classifyVoice(sentry, deepal));

        assertTrue(deepal.externalControl());
    }
}
