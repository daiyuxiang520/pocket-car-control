package com.otrong.carcontrol.phone;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.otrong.carcontrol.phone.LynkWidgetIcons.IconStatus.*;
import static com.otrong.carcontrol.phone.LynkWidgetIcons.Kind.*;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

public final class LynkWidgetIconsTest {
    @Test public void lockStateMatchesExactColorAndRejectsSharedRasters() {
        int[] locked = {0, 0xff293334, 0xff293334};
        int[] unlocked = {0, 0xff347ecc, 0xff347ecc};
        var lockedRef = new LynkWidgetIcons.LockRaster(locked, LynkWidgetIcons.LockAppearance.LOCKED);
        var unlockedRef = new LynkWidgetIcons.LockRaster(unlocked, LynkWidgetIcons.LockAppearance.UNLOCKED);
        var catalog = List.of(lockedRef, unlockedRef);
        assertEquals(LynkWidgetIcons.silhouette(locked), LynkWidgetIcons.silhouette(unlocked));
        assertEquals(LynkWidgetIcons.LockAppearance.LOCKED, LynkWidgetIcons.matchLockAppearance(locked.clone(), catalog));
        assertEquals(LynkWidgetIcons.LockAppearance.UNLOCKED, LynkWidgetIcons.matchLockAppearance(unlocked.clone(), catalog));
        assertEquals(LynkWidgetIcons.LockAppearance.UNKNOWN,
                LynkWidgetIcons.matchLockAppearance(new int[]{0, 0xff293335, 0xff293334}, catalog));
        assertEquals(LynkWidgetIcons.LockAppearance.UNKNOWN, LynkWidgetIcons.matchLockAppearance(locked, List.of(
                lockedRef, new LynkWidgetIcons.LockRaster(locked, LynkWidgetIcons.LockAppearance.UNLOCKED))));
    }

    @Test public void toggleStateMatchesExactColorPerCategoryAndDerivesNextDirection() {
        int[] fanOff = {0, 0xff293334, 0xff293334};
        int[] fanOn = {0, 0xff1eb6c1, 0xff1eb6c1};
        var offRef = new LynkWidgetIcons.ToggleRaster("空调", fanOff, LynkWidgetIcons.ToggleAppearance.OFF);
        var onRef = new LynkWidgetIcons.ToggleRaster("空调", fanOn, LynkWidgetIcons.ToggleAppearance.ON);
        var otherCat = new LynkWidgetIcons.ToggleRaster("发动机", fanOff, LynkWidgetIcons.ToggleAppearance.ON);
        var catalog = List.of(offRef, onRef, otherCat);

        assertEquals(LynkWidgetIcons.ToggleAppearance.OFF,
                LynkWidgetIcons.matchToggleAppearance("空调", fanOff.clone(), catalog));
        assertEquals(LynkWidgetIcons.ToggleAppearance.ON,
                LynkWidgetIcons.matchToggleAppearance("空调", fanOn.clone(), catalog));
        assertEquals(LynkWidgetIcons.ToggleAppearance.UNKNOWN,
                LynkWidgetIcons.matchToggleAppearance("天窗", fanOff.clone(), catalog));
        assertEquals(LynkWidgetIcons.ToggleAppearance.UNKNOWN,
                LynkWidgetIcons.matchToggleAppearance("空调", fanOff, List.of(
                        offRef, new LynkWidgetIcons.ToggleRaster("空调", fanOff, LynkWidgetIcons.ToggleAppearance.ON))));

        assertEquals(ControlDirection.OPEN,
                LynkWidgets.automaticToggleDirection(null, "", LynkWidgetIcons.ToggleAppearance.OFF));
        assertEquals(ControlDirection.CLOSE,
                LynkWidgets.automaticToggleDirection(null, "空调", LynkWidgetIcons.ToggleAppearance.ON));
        assertEquals(ControlDirection.OPEN,
                LynkWidgets.automaticToggleDirection(null, "开启空调", LynkWidgetIcons.ToggleAppearance.UNKNOWN));
        assertNull(LynkWidgets.automaticToggleDirection(null, "关闭空调", LynkWidgetIcons.ToggleAppearance.OFF));
        assertNull(LynkWidgets.automaticToggleDirection(ControlDirection.CLOSE, "", LynkWidgetIcons.ToggleAppearance.OFF));
    }

    @Test public void recognizedDescriptionSurvivesAnUnavailableDrawable() {
        for (var status : List.of(NO_DRAWABLE, NO_CURRENT, UNREADABLE_BITMAP, UNSUPPORTED_DRAWABLE, UNMATCHED)) {
            var icon = new LynkWidgetIcons.IconMatch(null, status, List.of());
            var evidence = LynkWidgetIcons.resolve(LynkWidgetIcons.fromDescription("关闭车窗"), icon, "", "", "");
            assertEquals(WINDOW, evidence.kind());
            assertEquals(LynkWidgetIcons.Source.DESCRIPTION, evidence.source());
            assertEquals(status, evidence.icon().status());
        }
        assertEquals(CLIMATE, LynkWidgetIcons.fromDescription("空调"));
        assertEquals(CLIMATE, LynkWidgetIcons.fromDescription("开启空调"));
        assertEquals(WINDOW_VENT, LynkWidgetIcons.fromDescription("开窗透气"));
        assertEquals(ENGINE, LynkWidgetIcons.fromDescription("启动引擎"));
        assertEquals(SUNSHADE, LynkWidgetIcons.fromDescription("遮阳帘"));
        assertEquals(PURIFY, LynkWidgetIcons.fromDescription("座舱通风"));
        assertEquals(DEFROST, LynkWidgetIcons.fromDescription("除霜"));
        assertEquals(SENTRY, LynkWidgetIcons.fromDescription("哨兵模式"));
        assertEquals(SENTRY, LynkWidgetIcons.fromDescription("停车守卫"));
        assertNull(LynkWidgetIcons.fromDescription("功能2"));
        assertNull(LynkWidgetIcons.fromDescription("可能是车锁"));
    }

    @Test public void everyLynkShortLabelFitsThreeCharacterWearableProtocolLimit() {
        for (LynkWidgetIcons.Kind kind : LynkWidgetIcons.Kind.values()) {
            String category = BrandAdapter.Target.lynkCategory(kind);
            for (ControlDirection dir : new ControlDirection[]{null, ControlDirection.OPEN, ControlDirection.CLOSE,
                    ControlDirection.LOCK, ControlDirection.UNLOCK}) {
                String shortLabel = BrandAdapter.Target.lynkShortLabel(category, dir);
                assertFalse(kind + " produced empty short label", shortLabel.isEmpty());
                assertTrue(kind + " -> " + shortLabel + " exceeds 3 code points",
                        shortLabel.codePointCount(0, shortLabel.length()) <= 3);
            }
        }
        for (String marked : LynkMark.CATEGORIES) {
            String shortLabel = BrandAdapter.Target.lynkShortLabel(marked, null);
            assertFalse(marked + " produced empty short label", shortLabel.isEmpty());
            assertTrue(marked + " -> " + shortLabel + " exceeds 3 code points",
                    shortLabel.codePointCount(0, shortLabel.length()) <= 3);
        }
    }

    @Test public void keepsSilhouetteAndDescriptionConflictsUnverified() {
        BitSet shape = LynkWidgetIcons.silhouette(new int[]{0xFF000000, 0x7F000000, 0x80000000, 0});
        assertEquals(2, shape.cardinality());
        var lock = new LynkWidgetIcons.Icon(shape, CLOSED_LOCK, "ic_ck_js_off");
        var window = new LynkWidgetIcons.Icon(shape, WINDOW, "ic_ck_cc_on");
        var match = LynkWidgetIcons.matchSilhouette(shape, List.of(lock));
        assertEquals(LynkWidgetIcons.Source.SILHOUETTE, LynkWidgetIcons.resolve(null, match, "", "", "").source());
        assertEquals(LynkWidgetIcons.Source.BOTH, LynkWidgetIcons.resolve(LOCK, match, "", "", "").source());
        assertTrue(LynkWidgetIcons.resolve(WINDOW, match, "", "", "").conflict());
        var collision = LynkWidgetIcons.matchSilhouette(shape, List.of(lock, window));
        assertEquals(CONFLICT, collision.status());
        assertEquals(List.of("ic_ck_js_off", "ic_ck_cc_on"), collision.resources());
        assertNull(LynkWidgetIcons.resolve(LOCK, collision, "", "", "").kind());
        var bothLocks = LynkWidgetIcons.matchSilhouette(shape,
                List.of(lock, new LynkWidgetIcons.Icon(shape, OPEN_LOCK, "ic_ck_js_on")));
        assertEquals(LOCK, bothLocks.kind());
        var bothWindows = LynkWidgetIcons.matchSilhouette(shape,
                List.of(window, new LynkWidgetIcons.Icon(shape, WINDOW_VENT, "ic_ck_kctq")));
        assertEquals(WINDOW, bothWindows.kind());
    }

    @Test public void matchesExtractedOfficialSelectorShapes() throws Exception {
        // Local fixtures use aapt2 resource names and thresholded alpha from the verified APKs.
        String fixtureDirectory = System.getenv("LYNK_SHAPE_FIXTURES");
        assumeTrue(fixtureDirectory != null && !fixtureDirectory.isEmpty());
        Path fixtures = Path.of(fixtureDirectory);
        Map<String, List<LynkWidgetIcons.Icon>> catalog = new LinkedHashMap<>();
        for (String row : Files.readAllLines(fixtures.resolve("lynk-catalog-shapes.tsv"))) {
            String[] columns = row.split("\t", -1);
            catalog.computeIfAbsent(columns[0], unused -> new ArrayList<>()).add(
                    new LynkWidgetIcons.Icon(shape(columns[3]), LynkWidgetIcons.Kind.valueOf(columns[2]), columns[1]));
        }
        Map<String, Integer> sampled = new LinkedHashMap<>();
        for (String row : Files.readAllLines(fixtures.resolve("lynk-expected-shapes.tsv"))) {
            String[] columns = row.split("\t", -1);
            var icon = LynkWidgetIcons.matchSilhouette(shape(columns[3]), catalog.get(columns[0]));
            var result = LynkWidgetIcons.resolve(null, icon, "", "", "");
            assertEquals(columns[1], MATCHED, icon.status());
            assertEquals(columns[1], columns[2], result.kind().category);
            assertEquals(LynkWidgetIcons.Source.SILHOUETTE, result.source());
            assertTrue(columns[1], icon.resources().contains(columns[1]));
            sampled.merge(columns[0], 1, Integer::sum);
        }
        assertEquals(Map.of("4.2.9", 17, "4.3.1", 17), sampled);
    }

    private static BitSet shape(String sample) {
        byte[] alphaMask = HexFormat.of().parseHex(sample);
        assertEquals(96 * 96, alphaMask.length);
        int[] pixels = new int[alphaMask.length];
        for (int i = 0; i < pixels.length; i++) pixels[i] = alphaMask[i] == 0 ? 0 : 0xFF000000;
        return LynkWidgetIcons.silhouette(pixels);
    }
}
