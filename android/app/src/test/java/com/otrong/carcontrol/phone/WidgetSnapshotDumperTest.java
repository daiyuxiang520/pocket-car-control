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

    @Test
    public void compiledSchema2DraftFromNodeCliParsesDirectlyInJavaBrandPackEngine() throws Exception {
        JSONObject compiled = new JSONObject("{\"schema\":2,\"id\":\"ROXTEST\",\"name\":\"\u6781\u77f3\u8bd5\u88c5\",\"version\":1,\"minPhoneVersionCode\":183,\"officialVersionName\":\"2.1.0\",\"packageName\":\"com.roxmotor.carapp\",\"provider\":\"com.roxmotor.carapp.widget.CarControl4x2Provider\",\"officialVersion\":210,\"certificate\":\"a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90\",\"layout\":\"widget_car_4x2\",\"icon\":{\"path\":\"roxtest/v1/icon.webp\",\"sha256\":\"0000000000000000000000000000000000000000000000000000000000000000\"},\"changeNotes\":\"\u65b0\u589e\u6781\u77f3\u8bd5\u88c5 4x2 \u8f66\u63a7\u5c0f\u7ec4\u4ef6\u8bd5\u88c5\u9002\u914d\u8349\u6848\uff08\u7531\u7aef\u4fa7\u8131\u654f\u5feb\u7167\u81ea\u52a8\u7f16\u8bd1\u751f\u6210\uff0c\u5f85\u6838\u5bf9\u8f66\u63a7\u52a8\u4f5c\u56fe\u6807\u8bed\u4e49\uff09\u3002\",\"fields\":{\"vehicleName\":\"tv_car_name\",\"login\":\"ll_no_login\",\"noCar\":\"ll_no_car\",\"electric\":\"tv_ev_range\",\"battery\":\"tv_soc_pct\",\"electricBars\":[\"pb_ev_soc\"],\"motion\":\"tv_car_status\",\"time\":\"tv_refresh_time\"},\"controls\":{\"profile\":\"icon_buttons\",\"vehicleContainer\":\"ll_owner_content\",\"refresh\":\"tv_refresh_time\",\"iconPrefix\":\"ic_widget_\",\"timePrecision\":\"minute\",\"slots\":[{\"container\":\"slot_btn_0\",\"icon\":\"iv_cmd_0\"}],\"actions\":[{\"id\":\"lock\",\"label\":\"\u8f66\u9501\",\"unlock\":[\"todo_lock_closed\"],\"lock\":[\"todo_lock_opened\"]}]}}");
        BrandPack pack = BrandPack.parse(compiled);
        assertEquals("ROXTEST", pack.id());
        assertEquals("com.roxmotor.carapp", pack.packageName());
        assertEquals("com.roxmotor.carapp.widget.CarControl4x2Provider", pack.provider());
        assertEquals("widget_car_4x2", pack.layout());
        assertNotNull(pack.controls());
        assertTrue(pack.controls().isIconButtons());

        long now = java.time.LocalDateTime.of(2026, 12, 18, 10, 0, 0)
                .atZone(java.time.ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();
        java.util.Map<String, String> texts = new java.util.HashMap<>();
        java.util.Set<String> visible = new java.util.HashSet<>(List.of("ll_owner_content"));
        texts.put("tv_car_name", "极石01");
        texts.put("tv_ev_range", "235 km");
        texts.put("tv_soc_pct", "82%");
        texts.put("tv_car_status", "已锁车");
        texts.put("tv_refresh_time", "更新于：09:40");

        VehicleStatus status = pack.read(
                k -> texts.getOrDefault(k, ""),
                visible::contains,
                names -> 82,
                now, java.time.ZoneId.of("Asia/Shanghai"), true);
        assertEquals(Integer.valueOf(235), status.electricKm());
        assertEquals(Integer.valueOf(82), status.electricPercent());

        visible.add("ll_no_login");
        assertEquals(VehicleStatus.EMPTY, pack.read(
                k -> texts.getOrDefault(k, ""),
                visible::contains,
                names -> null,
                now, java.time.ZoneId.of("Asia/Shanghai"), true));
    }
}
