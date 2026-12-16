package com.otrong.carcontrol.phone;

import android.content.pm.PackageManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

record BrandPack(String id, String name, int version, String packageName, String provider,
                 long officialVersion, String certificate, String layout, String vehicleName,
                 String login, String electric, String battery, String fuel, String charge,
                 String motion, String time, LiAuto.Profile controls) {
    private static final Pattern CLOCK = Pattern.compile("([0-9]{1,2}):([0-5][0-9])(?::([0-5][0-9]))?");
    private static final Pattern DATED_SECONDS = Pattern.compile("(.* [0-9]{1,2}:[0-5][0-9]):([0-5][0-9])");
    private static final Pattern UNAVAILABLE = Pattern.compile("未登录|登录已?失效|未选择车辆|无可用车辆|暂无车辆|无车辆|未绑定|离线|升级中|OTA|不可用");

    static BrandPack parse(JSONObject value) throws JSONException {
        if (value.getInt("schema") != 1 || value.getInt("version") < 1 || value.getLong("officialVersion") < 1)
            throw new JSONException("不支持的适配包版本");
        String id = field(value, "id", "[A-Z][A-Z0-9_]{1,23}");
        if (id.equals("EXTERNAL") || BrandConfig.options().stream().anyMatch(config -> config.id.equals(id)))
            throw new JSONException("品牌标识已占用");
        String packageName = field(value, "packageName", "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
        JSONObject fields = value.getJSONObject("fields");
        return new BrandPack(id, field(value, "name", "[^\\p{C}]{1,24}"), value.getInt("version"), packageName,
                field(value, "provider", Pattern.quote(packageName) + "\\.[A-Za-z0-9_.$]+"),
                value.getLong("officialVersion"), field(value, "certificate", "[a-f0-9]{64}"), resource(value, "layout"),
                resource(fields, "vehicleName"), resource(fields, "login"), resource(fields, "electric"),
                resource(fields, "battery"), resource(fields, "fuel"), resource(fields, "charge"),
                resource(fields, "motion"), resource(fields, "time"),
                value.has("controls") ? LiAuto.Profile.parse(value.getJSONObject("controls"), value.getInt("version")) : null);
    }

    static String resource(JSONObject value, String key) throws JSONException {
        return field(value, key, "[a-zA-Z_][a-zA-Z0-9_]{0,79}");
    }

    static String field(JSONObject value, String key, String pattern) throws JSONException {
        String text = value.getString(key);
        if (!text.matches(pattern) || !text.equals(text.trim())) throw new JSONException("无效字段 " + key);
        return text;
    }

    int hostId() { return 0x40000000 | (id.hashCode() & 0x3fffffff); }

    boolean matchesInstalled(PackageManager packages) {
        try {
            return packages.getPackageInfo(packageName, 0).getLongVersionCode() == officialVersion
                    && packages.hasSigningCertificate(packageName, decodeHex(certificate), PackageManager.CERT_INPUT_SHA256);
        } catch (PackageManager.NameNotFoundException missing) {
            return false;
        }
    }

    private static byte[] decodeHex(String hex) {
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        return bytes;
    }

    VehicleStatus read(Function<String, String> text, Predicate<String> visible, long now, ZoneId zone, boolean clock24) {
        String vehicle = text.apply(vehicleName);
        String status = text.apply(motion);
        if (visible.test(login) || vehicle.isEmpty() || vehicle.matches("--|—|无车辆|选择我的车辆")
                || UNAVAILABLE.matcher(status).find()) return VehicleStatus.EMPTY;
        String distance = text.apply(electric);
        String percent = text.apply(battery);
        if (percent.isEmpty() && units(distance, "").percent() != null) {
            percent = distance;
            distance = "";
        }
        String label = text.apply(time);
        String stamp = label.replaceFirst("^(更新于|更新时间[:：]?|更新[:：]|今天) *", "").replaceFirst(" *更新$", "");
        var clock = CLOCK.matcher(stamp);
        int seconds = 0;
        if (clock.matches()) {
            var local = Instant.ofEpochMilli(now).atZone(zone);
            int hour = Integer.parseInt(clock.group(1));
            if (!clock24) {
                if (hour < 1 || hour > 12) return VehicleStatus.EMPTY;
                hour = hour % 12 + local.getHour() / 12 * 12;
                if (hour > local.getHour()) hour -= 12;
                if (hour < 0) return VehicleStatus.EMPTY;
            }
            stamp = local.toLocalDate() + " " + hour + ":" + clock.group(2);
            if (clock.group(3) != null) seconds = Integer.parseInt(clock.group(3));
        }
        var datedSeconds = DATED_SECONDS.matcher(stamp);
        if (datedSeconds.matches()) {
            stamp = datedSeconds.group(1);
            seconds = Integer.parseInt(datedSeconds.group(2));
        }
        String charging = text.apply(charge);
        String detail = status.isEmpty() ? charging : status + (charging.isEmpty() ? "" : " · " + charging);
        if (detail.length() > 80) detail = detail.substring(0, 80);
        var reading = WidgetReadings.parse(units("", ""),
                new WidgetReadings.Energy(units(distance, "km"), units(percent, "%").percent()),
                new WidgetReadings.Energy(units(text.apply(fuel), "km"), null), detail, stamp, now, zone);
        long updated = reading.updatedAt() + seconds * 1000L;
        if (reading.updatedAt() == 0 || updated > now) return VehicleStatus.EMPTY;
        return new VehicleStatus(null, reading.electricKm(), reading.fuelKm(), reading.electricPercent(),
                null, reading.motion(), updated, label);
    }

    private static WidgetReadings.Distance units(String text, String unit) {
        return new WidgetReadings.Distance(text, text.matches("[0-9]+") ? unit : "");
    }
}
