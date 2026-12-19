package com.otrong.carcontrol.phone;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class WidgetSnapshotDumperTest {

    @Test
    public void serializesDualFrameDiffDeduplicatesIconsAndNeverLeaksRawTextOrEphemeralHashes() throws Exception {
        WidgetSnapshotDumper.EnvMeta env = new WidgetSnapshotDumper.EnvMeta(
                "0.6.15", 183, 35, false, 480, 360, 160);
        String certHex = WidgetSnapshotDumper.sha256Hex("mock-oem-signing-cert".getBytes(StandardCharsets.UTF_8));
        assertEquals(64, certHex.length());

        WidgetSnapshotDumper.TargetMeta target = new WidgetSnapshotDumper.TargetMeta(
                "PROBE_SANDBOX", "UNLISTED", "com.oem.carapp",
                581L, "9.18.1", certHex,
                "com.oem.carapp.widget.MediumProvider",
                "com.oem.carapp.widget.ConfigureActivity",
                250, 110, "layout_widget_4x2");

        WidgetSnapshotDumper.Session session = new WidgetSnapshotDumper.Session(env, target);
        byte[] salt = session.sessionSalt();

        WidgetSnapshotDumper.IconSample lockIcon = new WidgetSnapshotDumper.IconSample(
                "00ff00ff00ff00ff00ff00ff00ff00ff00ff00ff00ff00ff00ff00ff00ff00ff:1122334455667788",
                "bG9ja19wbmc=");
        WidgetSnapshotDumper.IconSample airOffIcon = new WidgetSnapshotDumper.IconSample(
                "aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000:0102030405060708",
                "YWlyX29mZl9wbmc=");
        WidgetSnapshotDumper.IconSample airOnIcon = new WidgetSnapshotDumper.IconSample(
                "aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000:f1f2f3f4f5f6f7f8",
                "YWlyX29uX3BuZw==");

        String rawName = "张三的粤BD12345";
        String rawClockA = "更新于：14:31";
        String rawClockB = "更新于：14:32";

        WidgetSnapshotDumper.FrameSnapshot frameA = new WidgetSnapshotDumper.FrameSnapshot(
                "frame_a", "2026-12-18T23:00:00Z", "layout_widget_4x2", 1L, false, 1080, 480,
                List.of(
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/0", "TextView", "tv_car_name", "V", false, true,
                                new int[]{40, 50, 300, 110},
                                SnapshotRedactor.redactText(rawName), "",
                                SnapshotRedactor.ephemeralValueDigest(rawName, salt),
                                null, null, "", List.of()),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/1", "TextView", "tv_refresh_time", "V", true, true,
                                new int[]{620, 50, 320, 100},
                                SnapshotRedactor.redactText(rawClockA), "",
                                SnapshotRedactor.ephemeralValueDigest(rawClockA, salt),
                                null, null, "", List.of("refresh_timestamp", "refresh_trigger")),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/2", "ImageView", "iv_vehicle_image", "V", false, true,
                                new int[]{40, 220, 480, 520},
                                "", "", "", null, null,
                                SnapshotRedactor.SKIP_LARGE_HERO_IMAGE, List.of()),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/3/0/0", "ImageView", "item_image1", "V", true, true,
                                new int[]{60, 760, 120, 180},
                                "", "", "", null, lockIcon, "", List.of("control_icon", "clickable_target")),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/3/1/0", "ImageView", "item_image2", "V", true, true,
                                new int[]{300, 760, 120, 180},
                                "", "", "", null, airOffIcon, "", List.of("control_icon", "clickable_target")),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/3/1/1", "ProgressBar", "item_pb2", "G", false, true,
                                null, "", "", "",
                                new WidgetSnapshotDumper.ProgressReading(0, 100, 0, true),
                                null, "", List.of("loading_or_energy_bar"))
                ),
                false);

        WidgetSnapshotDumper.FrameSnapshot frameB = new WidgetSnapshotDumper.FrameSnapshot(
                "frame_b", "2026-12-18T23:00:15Z", "layout_widget_4x2", 2L, false, 1080, 480,
                List.of(
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/0", "TextView", "tv_car_name", "V", false, true,
                                new int[]{40, 50, 300, 110},
                                SnapshotRedactor.redactText(rawName), "",
                                SnapshotRedactor.ephemeralValueDigest(rawName, salt),
                                null, null, "", List.of()),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/1", "TextView", "tv_refresh_time", "V", true, true,
                                new int[]{620, 50, 320, 100},
                                SnapshotRedactor.redactText(rawClockB), "",
                                SnapshotRedactor.ephemeralValueDigest(rawClockB, salt),
                                null, null, "", List.of("refresh_timestamp", "refresh_trigger")),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/2", "ImageView", "iv_vehicle_image", "V", false, true,
                                new int[]{40, 220, 480, 520},
                                "", "", "", null, null,
                                SnapshotRedactor.SKIP_LARGE_HERO_IMAGE, List.of()),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/3/0/0", "ImageView", "item_image1", "V", true, true,
                                new int[]{60, 760, 120, 180},
                                "", "", "", null, lockIcon, "", List.of("control_icon", "clickable_target")),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/3/1/0", "ImageView", "item_image2", "V", true, true,
                                new int[]{300, 760, 120, 180},
                                "", "", "", null, airOnIcon, "", List.of("control_icon", "clickable_target")),
                        new WidgetSnapshotDumper.NodeSnapshot(
                                "0/3/1/1", "ProgressBar", "item_pb2", "V", false, true,
                                new int[]{300, 760, 120, 180}, "", "", "",
                                new WidgetSnapshotDumper.ProgressReading(0, 100, 0, true),
                                null, "", List.of("loading_or_energy_bar"))
                ),
                false);

        session.setFrameA(frameA);
        session.setFrameB(frameB);

        String serialized = session.toJsonString(2);
        // Strictly zero PII or ephemeral hashes in exported JSON text.
        assertFalse(serialized.contains("张三"));
        assertFalse(serialized.contains("12345"));
        assertFalse(serialized.contains("14:31"));
        assertFalse(serialized.contains("14:32"));
        assertFalse(serialized.contains("ephemeral"));

        JSONObject root = new JSONObject(serialized);
        assertEquals(WidgetSnapshotDumper.SCHEMA, root.getString("schema"));
        assertEquals(certHex, root.getJSONObject("target").getString("certificateSha256"));
        assertEquals(2, root.getJSONArray("frames").length());

        // lockIcon is shared across Frame A and Frame B, so top-level icons dictionary has 3 entries, not 4.
        JSONObject icons = root.getJSONObject("icons");
        assertEquals(3, icons.length());

        JSONObject diff = root.getJSONObject("diff");
        assertNotNull(diff);
        assertFalse(diff.getBoolean("layoutChanged"));

        // Even though "14:31" and "14:32" both redact to "更新于：<HH:MM>", salted in-memory diff detects it!
        JSONArray valChanged = diff.getJSONArray("valueChanged");
        assertEquals(1, valChanged.length());
        assertEquals("0/1(tv_refresh_time)", valChanged.getString(0));

        JSONArray visChanged = diff.getJSONArray("visibilityChanged");
        assertEquals(1, visChanged.length());
        assertEquals("0/3/1/1(item_pb2): G -> V", visChanged.getString(0));

        JSONArray iconChanged = diff.getJSONArray("iconChanged");
        assertEquals(1, iconChanged.length());
        assertEquals("0/3/1/0(item_image2)", iconChanged.getString(0));

        assertTrue(session.summaryLine().contains("3 处差分变化"));
    }
}
