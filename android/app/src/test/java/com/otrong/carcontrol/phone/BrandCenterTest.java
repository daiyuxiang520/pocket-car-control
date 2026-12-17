package com.otrong.carcontrol.phone;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class BrandCenterTest {
    private static Path brandPacks() {
        return List.of("../../brand-packs", "../brand-packs", "brand-packs").stream()
                .map(Path::of).filter(Files::isDirectory).findFirst().orElseThrow();
    }

    private static JSONObject rules(String slug) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(brandPacks().resolve(slug + ".json")), StandardCharsets.UTF_8));
    }

    @Test public void schema2PacksExposeResourcesAndKeepLegacyPacksReadable() throws Exception {
        List<String> slugs = List.of("lixiang", "deepal", "changan");
        int[] versions = {3, 3, 2};
        for (int i = 0; i < slugs.size(); i++) {
            String slug = slugs.get(i);
            JSONObject rules = rules(slug);
            assertEquals(2, rules.getInt("schema"));
            assertEquals(versions[i], rules.getInt("version"));
            assertTrue(rules.getInt("minPhoneVersionCode") >= BuildConfig.VERSION_CODE);
            BrandPack pack = BrandPack.parse(rules);
            assertNotNull(pack.icon());
            assertEquals(slug + "/v" + versions[i] + "/icon.webp", pack.icon().path());
            assertFalse(pack.officialVersionName().isBlank());
            assertNull(pack.darkIcon());
            assertFalse(pack.changeNotes().isBlank());
            Path signed = brandPacks().resolve(slug + "-v" + versions[i] + ".brandpack");
            assertEquals(pack, BrandPackStore.verified(Files.readAllBytes(signed)));
            byte[] iconBytes = Files.readAllBytes(brandPacks().resolve("assets/" + pack.icon().path()));
            assertTrue(iconBytes.length > 0 && iconBytes.length <= BrandIcons.MAX_BYTES);
            assertEquals(pack.icon().sha256(), BrandIcons.sha256(iconBytes));
            BrandIcons.ImageInfo info = BrandIcons.header(iconBytes);
            assertEquals("image/webp", info.mimeType());
            assertEquals(256, info.width());
            assertEquals(256, info.height());
        }
        for (String legacy : List.of("lixiang", "deepal-v2", "changan")) {
            BrandPack pack = BrandPackStore.verified(Files.readAllBytes(brandPacks().resolve(legacy + ".brandpack")));
            assertEquals(0, pack.minPhoneVersionCode());
            assertNull(pack.icon());
        }
    }

    @Test public void schema2RejectsFuturePhoneVersionsAndSchema1Extensions() throws Exception {
        JSONObject future = new JSONObject(rules("lixiang").toString());
        future.put("minPhoneVersionCode", BuildConfig.VERSION_CODE + 1);
        JSONException futureError = assertThrows(JSONException.class, () -> BrandPack.parse(future));
        assertEquals("请先升级口袋车控", futureError.getMessage());

        byte[] envelope = Files.readAllBytes(brandPacks().resolve("lixiang.brandpack"));
        byte[] payload = java.util.Base64.getDecoder().decode(new JSONObject(new String(envelope, StandardCharsets.UTF_8)).getString("payload"));
        JSONObject legacy = new JSONObject(new String(payload, StandardCharsets.UTF_8));
        legacy.put("icon", rules("lixiang").getJSONObject("icon"));
        assertThrows(JSONException.class, () -> BrandPack.parse(legacy));

        JSONObject traversal = new JSONObject(rules("lixiang").toString());
        traversal.put("version", 99);
        JSONObject icon = new JSONObject(traversal.getJSONObject("icon").toString());
        icon.put("path", "lixiang/v99/../evil.webp");
        traversal.put("icon", icon);
        assertThrows(JSONException.class, () -> BrandPack.parse(traversal));
    }

    @Test public void catalogParsingAndSignedMetadataChecksAreStrict() throws Exception {
        JSONObject root = syntheticCatalog();
        List<BrandCatalog.Entry> entries = BrandCatalog.parse(root.toString().getBytes(StandardCharsets.UTF_8));
        assertEquals(3, entries.size());
        for (int i = 0; i < entries.size(); i++) {
            BrandCatalog.Entry entry = entries.get(i);
            BrandPack pack = BrandPack.parse(rules(entry.id()));
            BrandResourceCenter.verifyCatalogMatch(entry, pack);
        }
        BrandCatalog.Entry lixiang = entries.get(0);
        BrandPack lixiangPack = BrandPack.parse(rules("lixiang"));
        BrandCatalog.Entry wrongVersion = new BrandCatalog.Entry(lixiang.id(), lixiang.name(), 99,
                lixiang.minPhoneVersionCode(), lixiang.officialVersionName(), lixiang.officialVersion(),
                "lixiang/v99/lixiang.brandpack", "lixiang/v99/icon.webp", lixiang.features(), lixiang.status(),
                lixiang.androidPackage());
        IOException mismatch = assertThrows(IOException.class,
                () -> BrandResourceCenter.verifyCatalogMatch(wrongVersion, lixiangPack));
        assertTrue(mismatch.getMessage().contains("不一致"));

        JSONObject unknown = syntheticCatalog();
        unknown.put("unexpected", true);
        assertThrows(IOException.class,
                () -> BrandCatalog.parse(unknown.toString().getBytes(StandardCharsets.UTF_8)));

        JSONObject traversal = syntheticCatalog();
        traversal.getJSONArray("brands").getJSONObject(0).put("package", "lixiang/v3/../evil.brandpack");
        assertThrows(IOException.class,
                () -> BrandCatalog.parse(traversal.toString().getBytes(StandardCharsets.UTF_8)));

        JSONObject duplicate = syntheticCatalog();
        JSONObject first = duplicate.getJSONArray("brands").getJSONObject(0);
        duplicate.getJSONArray("brands").put(new JSONObject(first.toString()));
        assertThrows(IOException.class,
                () -> BrandCatalog.parse(duplicate.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private static JSONObject syntheticCatalog() throws Exception {
        JSONObject root = new JSONObject();
        root.put("schema", 1);
        JSONArray brands = new JSONArray();
        for (String slug : List.of("lixiang", "deepal", "changan")) {
            JSONObject rules = rules(slug);
            JSONObject entry = new JSONObject();
            int version = rules.getInt("version");
            entry.put("id", slug);
            entry.put("name", rules.getString("name"));
            entry.put("version", version);
            entry.put("minPhoneVersionCode", rules.getInt("minPhoneVersionCode"));
            entry.put("officialVersionName", rules.getString("officialVersionName"));
            entry.put("officialVersion", rules.getLong("officialVersion"));
            entry.put("package", slug + "/v" + version + "/" + slug + ".brandpack");
            entry.put("icon", rules.getJSONObject("icon").getString("path"));
            entry.put("features", new JSONArray().put("车况").put("语音"));
            entry.put("status", "试用");
            entry.put("androidPackage", rules.getString("packageName"));
            brands.put(entry);
        }
        root.put("brands", brands);
        return root;
    }

    @Test public void iconValidationRejectsAnimationsScriptsAndOversizedHeaders() throws Exception {
        byte[] webp = Files.readAllBytes(brandPacks().resolve("assets/lixiang/v3/icon.webp"));
        assertEquals("image/webp", BrandIcons.header(webp).mimeType());
        assertThrows(IOException.class, () -> BrandIcons.header("<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IOException.class, () -> BrandIcons.header(new byte[BrandIcons.MAX_BYTES + 1]));

        ByteArrayOutputStream animated = new ByteArrayOutputStream();
        animated.write("RIFF".getBytes(StandardCharsets.US_ASCII));
        animated.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(30).array());
        animated.write("WEBP".getBytes(StandardCharsets.US_ASCII));
        animated.write("VP8X".getBytes(StandardCharsets.US_ASCII));
        animated.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(10).array());
        animated.write(new byte[]{0x02, 0, 0, 0, (byte) 255, 0, 0, (byte) 255, 0, 0});
        IOException animatedError = assertThrows(IOException.class, () -> BrandIcons.header(animated.toByteArray()));
        assertTrue(animatedError.getMessage().contains("动画"));

        ByteArrayOutputStream oversized = new ByteArrayOutputStream();
        oversized.write("RIFF".getBytes(StandardCharsets.US_ASCII));
        oversized.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(22).array());
        oversized.write("WEBP".getBytes(StandardCharsets.US_ASCII));
        oversized.write("VP8X".getBytes(StandardCharsets.US_ASCII));
        oversized.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(10).array());
        oversized.write(new byte[]{0, 0, 0, 0, (byte) 0x04, 0x02, 0, (byte) 0x04, 0x02, 0});
        assertTrue(assertThrows(IOException.class, () -> BrandIcons.header(oversized.toByteArray()))
                .getMessage().contains("尺寸"));
    }

    @Test public void importLinksOnlyAcceptStrictOtrongBrandUrls() {
        String view = "android.intent.action.VIEW";
        assertEquals("lixiang", BrandCenterUi.importBrandIdFromUrl(view, "https://otrong.com/import/brand/lixiang"));
        assertEquals("deepal", BrandCenterUi.importBrandIdFromUrl(view, "https://otrong.com:443/import/brand/deepal"));
        assertNull(BrandCenterUi.importBrandIdFromUrl(view, "http://otrong.com/import/brand/lixiang"));
        assertNull(BrandCenterUi.importBrandIdFromUrl(view, "https://evil.example/import/brand/lixiang"));
        assertNull(BrandCenterUi.importBrandIdFromUrl(view, "https://otrong.com/import/brand/LIXIANG"));
        assertNull(BrandCenterUi.importBrandIdFromUrl(view, "https://otrong.com/import/brand/lixiang?x=1"));
        assertNull(BrandCenterUi.importBrandIdFromUrl(view, "https://otrong.com/import/brand/lixiang/extra"));
        assertNull(BrandCenterUi.importBrandIdFromUrl(view, "https://otrong.com/import/brand/%6c%69xiang"));
        assertNull(BrandCenterUi.importBrandIdFromUrl("android.intent.action.SEND", "https://otrong.com/import/brand/lixiang"));
    }

    @Test public void deepalAndChanganExposeBrandSpecificVoiceCommands() throws Exception {
        BrandConfig deepal = new BrandConfig(BrandPack.parse(rules("deepal")));
        BrandConfig changan = new BrandConfig(BrandPack.parse(rules("changan")));
        assertEquals(BrandConfig.DEEPAL_NAMESPACE, deepal.namespace);
        assertEquals(BrandConfig.CHANGAN_NAMESPACE, changan.namespace);
        assertTrue(BrandConfig.knownVoiceNamespace(deepal.namespace));
        assertTrue(BrandConfig.knownVoiceNamespace(changan.namespace));
        assertTrue(MiHomeVoice.supported(deepal.namespace));
        assertTrue(MiHomeVoice.supported(changan.namespace));
        assertEquals(7, MiHomeVoice.commands(deepal.namespace).length);
        assertEquals(5, MiHomeVoice.commands(changan.namespace).length);

        VoiceAdapter.Proposal deepalUnlock = proposal(deepal, "DEEPAL_EXTERNAL:UNLOCK");
        assertNotNull(deepalUnlock);
        assertEquals(CarAction.LOCK, deepalUnlock.action());
        assertEquals(ControlDirection.UNLOCK, deepalUnlock.direction());
        VoiceAdapter.Proposal deepalWindow = proposal(deepal, "DEEPAL_EXTERNAL:WINDOW_TOGGLE");
        assertNotNull(deepalWindow);
        assertEquals(CarAction.WINDOW_OPEN, deepalWindow.action());
        assertNull(deepalWindow.direction());
        assertEquals(ActionRouter.VoiceRoute.LEGACY_MI_HOME_CONTROL,
                ActionRouter.classifyVoice(deepalWindow, deepal));

        VoiceAdapter.Proposal changanLock = proposal(changan, "CHANGAN_EXTERNAL:LOCK");
        assertEquals(CarAction.LOCK, changanLock.action());
        assertEquals(ControlDirection.LOCK, changanLock.direction());
        VoiceAdapter.Proposal changanUnlock = proposal(changan, "CHANGAN_EXTERNAL:UNLOCK");
        assertNotNull(changanUnlock);
        assertEquals(CarAction.UNLOCK, changanUnlock.action());
        assertNull(changanUnlock.direction());
        VoiceAdapter.Proposal changanClimate = proposal(changan, "CHANGAN_EXTERNAL:CLIMATE_TOGGLE");
        assertNotNull(changanClimate);
        assertEquals(CarAction.CLIMATE_TOGGLE, changanClimate.action());
        assertNull(changanClimate.direction());
        assertEquals(ActionRouter.VoiceRoute.LEGACY_MI_HOME_CONTROL,
                ActionRouter.classifyVoice(changanUnlock, changan));
        assertNull(proposal(changan, "CHANGAN_EXTERNAL:CLIMATE"));
        assertNull(proposal(changan, "DEEPAL_EXTERNAL:TEST"));
        assertNull(MiHomeVoice.match("CHANGAN_EXTERNAL", "DEEPAL_EXTERNAL:TEST", null, null));
    }

    private static VoiceAdapter.Proposal proposal(BrandConfig brand, String code) {
        return new MiHomeVoice().parse(brand,
                new VoiceAdapter.Notice(MiHomeVoice.PACKAGE, code, 60_000, code, null, null));
    }
}