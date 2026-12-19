package com.otrong.carcontrol.phone;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;

import static org.junit.Assert.*;

public final class VolvoBrandPackTest {
    private static Path brandPacksDir() {
        return List.of("../../brand-packs", "../brand-packs", "brand-packs").stream()
                .map(Path::of).filter(Files::isDirectory).findFirst().orElseThrow();
    }

    private static String sha256Hex(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    @Test public void verifiesSignedVolvoPackMetadataSlotsVoiceAndSixActions() throws Exception {
        byte[] signed = Files.readAllBytes(brandPacksDir().resolve("volvo-v1.brandpack"));
        BrandPack pack = BrandPackStore.verified(signed);
        assertTrue(pack.hasVerifiedPayload());
        assertEquals("VOLVO", pack.id());
        assertEquals("沃尔沃", pack.name());
        assertEquals(1, pack.version());
        assertEquals(186, pack.minPhoneVersionCode());
        assertEquals("5.71.0", pack.officialVersionName());
        assertEquals("cn.volvo.vcc", pack.packageName());
        assertEquals("cn.volvo.vcc.volvo_widgets.provider.CarAppWidgetMediumSizeProvider", pack.provider());
        assertEquals(2609224L, pack.officialVersion());
        assertEquals("79dac1c5424a1d74212b687f427997f49729000cdab636c1ea41b4b9ac2df73b", pack.certificate());
        assertEquals("car_app_widget_card_size42", pack.layout());
        assertTrue(pack.matchesLayout("car_app_widget_card_size42"));
        assertFalse(pack.matchesLayout("car_app_widget_card_size22"));
        assertFalse(pack.matchesLayout("charge_home_pile_card"));

        assertEquals("carNameTv", pack.vehicleName());
        assertEquals("abnormalStateLayout", pack.login());
        assertEquals("batteryDistanceTv", pack.electric());
        assertEquals("batteryPercentTv", pack.battery());
        assertEquals("fuelDistanceTv", pack.fuel());
        assertEquals("fuelPercentTv", pack.fuelPercentField());
        assertEquals("addressTv", pack.motion());
        assertEquals(List.of("updateTsTv"), pack.times());

        assertNotNull(pack.controls());
        assertTrue(pack.controls().isIconButtons());
        assertEquals("carInfoLayout", pack.controls().vehicleContainer());
        assertEquals(List.of("updateTsTv"), pack.controls().refreshViews());
        assertEquals("ic_", pack.controls().iconPrefix());
        assertEquals(6, pack.controls().slots().size());
        assertEquals(6, pack.controls().actionLabels().size());

        assertTrue(BrandConfig.knownVoiceNamespace(BrandConfig.VOLVO_NAMESPACE));
        assertTrue(MiHomeVoice.supported(BrandConfig.VOLVO_NAMESPACE));
        assertEquals(CarAction.LOCK, MiHomeVoice.action(BrandConfig.VOLVO_NAMESPACE, MiHomeVoice.Command.LOCK));
        assertEquals(CarAction.UNLOCK, MiHomeVoice.action(BrandConfig.VOLVO_NAMESPACE, MiHomeVoice.Command.UNLOCK));
        assertEquals(CarAction.ENGINE, MiHomeVoice.action(BrandConfig.VOLVO_NAMESPACE, MiHomeVoice.Command.ENGINE));
        assertEquals(CarAction.CLIMATE, MiHomeVoice.action(BrandConfig.VOLVO_NAMESPACE, MiHomeVoice.Command.CLIMATE));
        assertEquals(CarAction.PURIFY, MiHomeVoice.action(BrandConfig.VOLVO_NAMESPACE, MiHomeVoice.Command.PURIFY));
        assertEquals(CarAction.FIND, MiHomeVoice.action(BrandConfig.VOLVO_NAMESPACE, MiHomeVoice.Command.FIND));
        assertFalse(MiHomeVoice.enabled(BrandConfig.VOLVO_NAMESPACE, MiHomeVoice.Command.TRUNK));

        byte[] iconBytes = Files.readAllBytes(brandPacksDir().resolve("assets/volvo/v1/icon.webp"));
        assertEquals("volvo/v1/icon.webp", pack.icon().path());
        assertEquals(sha256Hex(iconBytes), pack.icon().sha256());
        BrandIcons.ImageInfo iconInfo = BrandIcons.header(iconBytes);
        assertEquals("image/webp", iconInfo.mimeType());
        assertEquals(256, iconInfo.width());
        assertEquals(256, iconInfo.height());

        byte[] previewBytes = Files.readAllBytes(brandPacksDir().resolve("assets/volvo/v1/preview.webp"));
        assertTrue(previewBytes.length > 0 && previewBytes.length <= 128 * 1024);
    }
}
