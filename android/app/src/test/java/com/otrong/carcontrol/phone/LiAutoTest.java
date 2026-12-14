package com.otrong.carcontrol.phone;

import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.Test;
import static org.junit.Assert.*;

public class LiAutoTest {
    @Test public void providerAndDynamicSlots() {
        var config = BrandConfig.fromId("LIXIANG");
        assertEquals("com.chehejia.oc.m01.card.view.SimpleWidgetProvider", config.provider);
        for (var other : BrandConfig.options()) if (other != config) {
            assertNotEquals(other.hostId, config.hostId);
            assertNotEquals(other.cardsKey, config.cardsKey);
        }
        String[] labels = {"车锁","空调","尾门","车窗","寻车","极速制冷","极速制热","除雪除冰"};
        CarAction[] actions = {CarAction.LOCK, CarAction.CLIMATE, CarAction.TRUNK, CarAction.WINDOW_OPEN,
                CarAction.FIND, CarAction.COOL, CarAction.HEAT, CarAction.DEFROST};
        for (int i = 0; i < labels.length; i++) assertEquals(actions[i], LiAuto.action(labels[i]));
        assertEquals(CarAction.LI_FRUNK, LiAuto.action("前备厢"));
        assertEquals(CarAction.LI_LEFT, LiAuto.action("左侧滑门"));
        assertEquals(CarAction.LI_RIGHT, LiAuto.action("右侧滑门"));
        assertEquals(CarAction.LI_WHEEL, LiAuto.action("方向盘加热"));
        assertEquals(CarAction.LI_REMOTE, LiAuto.action("授权驾驶"));
        assertTrue(LiAuto.twice(CarAction.LI_REMOTE));
        assertNull(LiAuto.match("寻车", null, ""));
        for (String label : new String[]{"滑门","直线召唤","扫一扫","未知","再次点击"})
            assertNull(LiAuto.match(label, new WidgetIcons.Match(CarAction.FIND, ""), ""));
    }

    @Test public void requireBothSignalsAfterReconfiguration() {
        var locked = new WidgetIcons.Match(CarAction.LOCK, WidgetTree.LOCKED);
        assertEquals(locked, LiAuto.match("车锁", locked, "已锁车"));
        assertEquals("", LiAuto.match("车锁", locked, "已解锁").lockState());
        assertEquals("", LiAuto.match("车锁", locked, "已锁车 已解锁").lockState());
        assertEquals("", LiAuto.match("车锁", null, "已锁车").lockState());
        var ac = new WidgetIcons.Match(CarAction.CLIMATE, "", ControlDirection.OPEN);
        assertEquals(ac, LiAuto.match("空调", ac, "已锁车，空调已关闭"));
        assertNull(LiAuto.match("空调", ac, "空调已开启").direction());
        assertEquals(ac, LiAuto.match("空调", ac, ""));
        assertNull(LiAuto.match("空调", ac, "未知").direction());
        assertEquals(locked, LiAuto.match("车锁", locked, ""));
        assertEquals("", LiAuto.match("车锁", null, "").lockState());
        assertNull(LiAuto.match("空调", locked, "空调已关闭").direction());
    }

    @Test public void oneSecondClickOnly() {
        var attempt = new LiAuto.Confirmation(100);
        assertFalse(attempt.consume(200, false));
        assertTrue(attempt.consume(3099, true));
        assertFalse(attempt.consume(3099, true));
        assertFalse(new LiAuto.Confirmation(100).consume(3100, true));
        var cancelled = new LiAuto.Confirmation(100);
        cancelled.cancel();
        assertFalse(cancelled.consume(200, true));
    }

    @Test public void readingsAndAvailability() {
        long now = Instant.parse("2026-12-14T12:30:45Z").toEpochMilli();
        var car = LiAuto.read("120km","72%","500","充电中","已锁车","12:30:44",now,ZoneOffset.UTC);
        assertEquals(now - 1000, car.updatedAt());
        assertEquals("已锁车 · 充电中", car.motion());
        assertEquals(Integer.valueOf(120), car.electricKm());
        assertEquals(Integer.valueOf(72), car.electricPercent());
        assertEquals(Integer.valueOf(500), car.fuelKm());
        var ev = LiAuto.read("200","80","","","","12-14 12:30",now,ZoneOffset.UTC);
        assertNull(ev.fuelKm());
        var charging = LiAuto.read("62%","","","充电中","","12:30更新",now,ZoneOffset.UTC);
        assertEquals(ev.updatedAt(), charging.updatedAt());
        assertEquals(Integer.valueOf(62), charging.electricPercent());
        assertNull(charging.electricKm());
        assertEquals("充电中", charging.motion());
        assertEquals(ev.updatedAt(), LiAuto.read("200","80","","","","12:30更新",
                now, ZoneOffset.UTC, false).updatedAt());
        assertTrue(ev.updatedAt() > 0);
        assertFalse(LiAuto.available(true,true,"L9","已锁车"));
        assertFalse(LiAuto.available(false,false,"L9",""));
        assertFalse(LiAuto.available(false,true,"L9","OTA升级中"));
    }
}
