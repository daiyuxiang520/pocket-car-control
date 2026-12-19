package com.otrong.carcontrol.phone;

import android.content.pm.PackageManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

record BrandPack(String id, String name, int version, String packageName, String provider,
                 long officialVersion, String certificate, String layout, String vehicleName,
                 String login, String noCar, List<String> noCars, String total, String totalUnit, String totalLabel,
                 String electric, String battery, List<String> electricBars,
                 String fuel, String fuelPercentField, String deputyFuel, List<String> fuelBars, String charge, List<String> charges,
                 String motion, String time, List<String> times, OwnerLayout owner, LiAuto.Profile controls, OwnerButtons ownerButtons,
                 int minPhoneVersionCode, String officialVersionName, BrandIcon icon, BrandIcon darkIcon,
                 String changeNotes, String payloadSha256) {
    private static final String RESOURCE_NAME = "[a-zA-Z_][a-zA-Z_0-9]{0,79}";
    private static final Pattern CLOCK = Pattern.compile("([0-9]{1,2}):([0-5][0-9])(?::([0-5][0-9]))?");
    private static final Pattern PERIOD_CLOCK = Pattern.compile(
            "(凌晨|上午|早上|中午|下午|傍晚|晚上)\\s*([0-9]{1,2}):([0-5][0-9])(?::([0-5][0-9]))?");
    private static final Pattern YESTERDAY_CLOCK = Pattern.compile(
            "(?:昨天|yesterday)\\s*([0-9]{1,2}):([0-5][0-9])(?::([0-5][0-9]))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern JUST_NOW = Pattern.compile("刚刚|(?:updated\\s+)?just\\s+now", Pattern.CASE_INSENSITIVE);
    private static final Pattern MINUTES_AGO = Pattern.compile(
            "([0-9]{1,4})\\s*(?:分钟前|分钟之前|mins?(?:\\s+ago)?|minutes?(?:\\s+ago)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOURS_AGO = Pattern.compile(
            "([0-9]{1,4})\\s*(?:小时前|小时之前|hrs?(?:\\s+ago)?|hours?(?:\\s+ago)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DAYS_AGO = Pattern.compile(
            "([0-9]{1,3})\\s*(?:天前|天之前|days?(?:\\s+ago)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_PREFIX = Pattern.compile(
            "^(?:更新于[:：]?|更新时间[:：]?|更新[:：]|今天|updated\\s+(?:on|at)\\s*) *", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATED_SECONDS = Pattern.compile("(.* [0-9]{1,2}:[0-5][0-9]):([0-5][0-9])");
    private static final Pattern UNAVAILABLE = Pattern.compile(
            "未登录|登录已?失效|未选择车辆|无可用车辆|暂无车辆|无车辆|未绑定|离线|升级中|OTA|不可用|当前车辆不支持|车端已关闭数据分享|开启你的蔚来之旅|开启乐道之旅|开启您的爱车之旅|开启您的随车管家|绑定爱车并激活车控|暂时不支持此功能|维修中");

    record OwnerLayout(String panel, String loading, String electricUnit, String fuelUnit,
                       String batteryUnit, List<String> batteryBars) {}

    record BrandIcon(String path, String sha256) {
        private static final String PATH = "[a-z0-9][a-z0-9-]{0,23}/v[1-9][0-9]{0,5}/[a-z0-9][a-z0-9._-]{0,47}\\.(webp|png)";

        static BrandIcon parse(JSONObject value, String prefix) throws JSONException {
            String path = field(value, "path", PATH);
            if (!path.startsWith(prefix)) throw new JSONException("图标路径与品牌版本不一致");
            return new BrandIcon(path, field(value, "sha256", "[0-9a-f]{64}"));
        }
    }

    enum OfficialStatus { MATCHED, NOT_INSTALLED, UNRECOGNIZED, VERSION_MISMATCH }
    record OfficialState(OfficialStatus status, long installedVersion, String installedVersionName) {
        boolean trusted() {
            return status == OfficialStatus.MATCHED || status == OfficialStatus.VERSION_MISMATCH;
        }
    }

    boolean hasVerifiedPayload() {
        return payloadSha256 != null && payloadSha256.matches("[0-9a-f]{64}");
    }

    static boolean reservedId(String id) {
        return "EXTERNAL".equals(id) || BrandConfig.options().stream().anyMatch(config -> config.id.equals(id));
    }

    static BrandPack parse(JSONObject value) throws JSONException {
        return parse(value, "");
    }

    static BrandPack parse(JSONObject value, String payloadSha256) throws JSONException {
        String normalizedDigest = payloadSha256 == null ? "" : payloadSha256;
        if (!normalizedDigest.isEmpty() && !normalizedDigest.matches("[0-9a-f]{64}")) {
            throw new JSONException("无效的适配包摘要");
        }
        int schema = value.optInt("schema", 0);
        int version = value.getInt("version");
        if ((schema != 1 && schema != 2) || version < 1 || value.getLong("officialVersion") < 1)
            throw new JSONException("不支持的适配包版本");
        String id = field(value, "id", "[A-Z][A-Z0-9_]{1,23}");
        if (reservedId(id))
            throw new JSONException("品牌标识已占用");
        String packageName = field(value, "packageName", "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
        JSONObject fields = value.getJSONObject("fields");
        JSONObject panel = value.optJSONObject("ownerLayout");
        OwnerLayout owner = panel == null ? null : new OwnerLayout(resource(panel, "panel"),
                resource(panel, "loading"), resource(panel, "electricUnit"), resource(panel, "fuelUnit"),
                resource(panel, "batteryUnit"), resources(panel, "batteryBars"));
        if (owner != null && value.has("controls")) throw new JSONException("车控配置需要车辆名称字段");
        if (value.has("ownerButtons") && (owner == null || version < 2))
            throw new JSONException("车控按钮需要支持的车主卡片配置");
        LiAuto.Profile controls = value.has("controls")
                ? LiAuto.Profile.parse(value.getJSONObject("controls"), version) : null;
        OwnerButtons ownerButtons = value.has("ownerButtons")
                ? OwnerButtons.parse(value.getJSONObject("ownerButtons")) : null;
        int minPhoneVersionCode = 0;
        String officialVersionName = "";
        BrandIcon icon = null;
        BrandIcon darkIcon = null;
        String changeNotes = "";
        boolean extended = value.has("minPhoneVersionCode") || value.has("officialVersionName")
                || value.has("icon") || value.has("darkIcon") || value.has("changeNotes");
        if (schema == 1) {
            if (extended) throw new JSONException("扩展字段需要适配包 schema 2");
        } else {
            minPhoneVersionCode = value.getInt("minPhoneVersionCode");
            if (minPhoneVersionCode < 1) throw new JSONException("无效的最低手机版本");
            if (minPhoneVersionCode > BuildConfig.VERSION_CODE) throw new JSONException("请先升级口袋车控");
            officialVersionName = field(value, "officialVersionName", "[0-9A-Za-z][0-9A-Za-z._-]{0,23}");
            String prefix = id.toLowerCase(Locale.ROOT) + "/v" + version + "/";
            icon = BrandIcon.parse(value.getJSONObject("icon"), prefix);
            if (value.has("darkIcon") && !value.isNull("darkIcon")) {
                darkIcon = BrandIcon.parse(value.getJSONObject("darkIcon"), prefix);
                if (darkIcon.path().equals(icon.path())) throw new JSONException("深色图标路径重复");
            }
            if (value.has("changeNotes") && !value.isNull("changeNotes")) {
                changeNotes = field(value, "changeNotes", "[^\\p{C}]{0,160}");
            }
        }
        String vehicleName = owner != null ? ""
                : (controls != null && controls.isIconButtons() && !fields.has("vehicleName")
                        ? "" : resource(fields, "vehicleName"));
        String motion = fields.has("motion") ? resource(fields, "motion") : "";
        List<String> noCars = resourceOrList(fields, "noCar", true);
        String noCar = noCars.isEmpty() ? "" : noCars.get(0);
        String total = optionalField(fields, "total");
        String totalUnit = optionalField(fields, "totalUnit");
        String totalLabel = optionalField(fields, "totalLabel");
        String electric = fields.has("electric") ? resource(fields, "electric") : "";
        String fuel = fields.has("fuel") ? resource(fields, "fuel") : "";
        String fuelPercentField = optionalField(fields, "fuelPercent");
        if (electric.isEmpty() && fuel.isEmpty() && fuelPercentField.isEmpty() && total.isEmpty()) {
            throw new JSONException("缺少续航或能耗字段");
        }
        String deputyFuel = optionalField(fields, "deputyFuel");
        List<String> electricBars = fields.has("electricBars") ? resources(fields, "electricBars") : List.of();
        List<String> fuelBars = fields.has("fuelBars") ? resources(fields, "fuelBars") : List.of();
        boolean optionalEnergyMeta = owner != null || (controls != null && controls.isIconButtons());
        List<String> charges = resourceOrList(fields, "charge", optionalEnergyMeta);
        List<String> times = resourceOrList(fields, "time", false);
        return new BrandPack(id, field(value, "name", "[^\\p{C}]{1,24}"), version, packageName,
                field(value, "provider", "[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+"),
                value.getLong("officialVersion"), field(value, "certificate", "[a-f0-9]{64}"), resource(value, "layout"),
                vehicleName, resource(fields, "login"), noCar, noCars, total, totalUnit, totalLabel,
                electric, optionalResource(fields, "battery", optionalEnergyMeta), electricBars,
                fuel, fuelPercentField, deputyFuel, fuelBars, charges.isEmpty() ? "" : charges.get(0), charges,
                motion, times.get(0), times, owner, controls, ownerButtons,
                minPhoneVersionCode, officialVersionName, icon, darkIcon, changeNotes, normalizedDigest);
    }

    static List<String> resources(JSONObject value, String key) throws JSONException {
        var array = value.getJSONArray(key);
        if (array.length() > 16) throw new JSONException("无效字段 " + key);
        var names = new ArrayList<String>();
        for (int i = 0; i < array.length(); i++) {
            String name = array.getString(i);
            if (!name.matches(RESOURCE_NAME)) throw new JSONException("无效字段 " + key);
            names.add(name);
        }
        return List.copyOf(names);
    }

    private static String optionalField(JSONObject fields, String key) throws JSONException {
        return fields.has(key) ? resource(fields, key) : "";
    }

    private static String optionalResource(JSONObject fields, String key, boolean allowMissing) throws JSONException {
        return allowMissing && !fields.has(key) ? "" : resource(fields, key);
    }

    private static List<String> resourceOrList(JSONObject fields, String key, boolean allowMissing) throws JSONException {
        if (!fields.has(key)) {
            if (allowMissing) return List.of();
            throw new JSONException("缺少字段 " + key);
        }
        Object raw = fields.get(key);
        if (raw instanceof org.json.JSONArray) {
            List<String> list = resources(fields, key);
            if (list.isEmpty()) throw new JSONException("无效字段 " + key);
            return list;
        }
        return List.of(resource(fields, key));
    }

    private static String firstText(Function<String, String> text, List<String> keys) {
        for (String key : keys) {
            String v = text.apply(key);
            if (v != null && !v.trim().isEmpty()) return v;
        }
        return "";
    }

    boolean matchesLayout(String candidate) {
        if (candidate == null || candidate.isEmpty()) return false;
        if (layout.equals(candidate)) return true;
        if (controls != null) return controls.alternateLayouts().contains(candidate);
        return owner != null && (candidate.equals("night_" + layout) || candidate.equals("follow_system_" + layout));
    }

    static String resource(JSONObject value, String key) throws JSONException {
        return field(value, key, RESOURCE_NAME);
    }

    static String field(JSONObject value, String key, String pattern) throws JSONException {
        String text = value.getString(key);
        if (!text.matches(pattern) || !text.equals(text.trim())) throw new JSONException("无效字段 " + key);
        return text;
    }

    int hostId() { return 0x40000000 | (id.hashCode() & 0x3fffffff); }

    boolean matchesInstalled(PackageManager packages) {
        return officialState(packages).trusted();
    }

    OfficialState evaluateOfficialState(boolean installed, boolean certificateMatched,
                                        long installedVersion, String installedVersionName) {
        if (!installed) {
            return new OfficialState(OfficialStatus.NOT_INSTALLED, 0, "");
        }
        String normalizedName = installedVersionName == null ? "" : installedVersionName;
        if (!certificateMatched) {
            return new OfficialState(OfficialStatus.UNRECOGNIZED, installedVersion, normalizedName);
        }
        if (installedVersion != officialVersion) {
            return new OfficialState(OfficialStatus.VERSION_MISMATCH, installedVersion, normalizedName);
        }
        return new OfficialState(OfficialStatus.MATCHED, installedVersion, normalizedName);
    }

    OfficialState officialState(PackageManager packages) {
        try {
            var info = packages.getPackageInfo(packageName, 0);
            long installed = info.getLongVersionCode();
            String versionName = info.versionName == null ? "" : info.versionName;
            boolean certMatched = packages.hasSigningCertificate(packageName, decodeHex(certificate),
                    PackageManager.CERT_INPUT_SHA256);
            return evaluateOfficialState(true, certMatched, installed, versionName);
        } catch (PackageManager.NameNotFoundException missing) {
            return evaluateOfficialState(false, false, 0, "");
        }
    }

    private static byte[] decodeHex(String hex) {
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        return bytes;
    }

    VehicleStatus read(Function<String, String> text, Predicate<String> visible, Function<List<String>, Integer> progressPercent,
                       long now, ZoneId zone, boolean clock24) {
        String vehicle = vehicleName.isEmpty() ? "" : text.apply(vehicleName);
        String status = motion.isEmpty() ? "" : text.apply(motion);
        boolean tradCar = "widget_trad_car_4x2".equals(layout);
        boolean validOwner = owner != null ? visible.test(owner.panel()) && !visible.test(owner.loading())
                : !vehicleName.isEmpty() ? !vehicle.isEmpty() && !vehicle.matches("--|—|无车辆|选择我的车辆")
                : controls != null && visible.test(controls.vehicleContainer());
        if (!validOwner || visible.test(login) || (tradCar && visible.test("layout_no_car"))
                || noCars.stream().anyMatch(visible) || UNAVAILABLE.matcher(status).find()) {
            return VehicleStatus.EMPTY;
        }
        String distance = electric.isEmpty() ? "" : text.apply(electric);
        String percent = battery.isEmpty() ? "" : text.apply(battery);
        if (owner == null && percent.isEmpty() && units(distance, "").percent() != null) {
            percent = distance;
            distance = "";
        }
        String label = firstText(text, times);
        String stamp = TIME_PREFIX.matcher(label.trim()).replaceFirst("").replaceFirst(" *更新$", "").trim();
        int seconds = 0;
        var justNow = JUST_NOW.matcher(stamp);
        var minutesAgo = MINUTES_AGO.matcher(stamp);
        var hoursAgo = HOURS_AGO.matcher(stamp);
        var daysAgo = DAYS_AGO.matcher(stamp);
        var yesterdayClock = YESTERDAY_CLOCK.matcher(stamp);
        if (justNow.matches()) {
            var local = Instant.ofEpochMilli(now).atZone(zone);
            stamp = local.toLocalDate() + " " + local.getHour() + ":" + String.format(Locale.ROOT, "%02d", local.getMinute());
            seconds = local.getSecond();
        } else if (minutesAgo.matches()) {
            long mins = Long.parseLong(minutesAgo.group(1));
            var target = Instant.ofEpochMilli(Math.max(60_000L, now - mins * 60_000L)).atZone(zone);
            stamp = target.toLocalDate() + " " + target.getHour() + ":" + String.format(Locale.ROOT, "%02d", target.getMinute());
            seconds = target.getSecond();
        } else if (hoursAgo.matches()) {
            long hrs = Long.parseLong(hoursAgo.group(1));
            var target = Instant.ofEpochMilli(Math.max(60_000L, now - hrs * 3_600_000L)).atZone(zone);
            stamp = target.toLocalDate() + " " + target.getHour() + ":" + String.format(Locale.ROOT, "%02d", target.getMinute());
            seconds = target.getSecond();
        } else if (daysAgo.matches()) {
            long days = Long.parseLong(daysAgo.group(1));
            var target = Instant.ofEpochMilli(Math.max(60_000L, now - days * 86_400_000L)).atZone(zone);
            stamp = target.toLocalDate() + " " + target.getHour() + ":" + String.format(Locale.ROOT, "%02d", target.getMinute());
            seconds = target.getSecond();
        } else if (yesterdayClock.matches()) {
            LocalDate yesterday = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays(1);
            int hour = Integer.parseInt(yesterdayClock.group(1));
            stamp = yesterday + " " + hour + ":" + yesterdayClock.group(2);
            if (yesterdayClock.group(3) != null) seconds = Integer.parseInt(yesterdayClock.group(3));
        } else {
            var periodClock = PERIOD_CLOCK.matcher(stamp);
            var clock = CLOCK.matcher(stamp);
            if (periodClock.matches()) {
                // 五菱等国产 App 小组件使用「下午 2:45」这类带中文时段的 12 小时制时间，且常不带日期。
                var local = Instant.ofEpochMilli(now).atZone(zone);
                String period = periodClock.group(1);
                int hour = Integer.parseInt(periodClock.group(2));
                boolean afternoon = period.equals("下午") || period.equals("傍晚") || period.equals("晚上");
                if (afternoon && hour >= 1 && hour <= 11) hour += 12;
                if (period.equals("中午") && hour >= 1 && hour <= 10) hour += 12;
                if (!afternoon && !period.equals("中午") && hour == 12) hour = 0;
                if (hour > 23) return VehicleStatus.EMPTY;
                stamp = local.toLocalDate() + " " + hour + ":" + periodClock.group(3);
                if (periodClock.group(4) != null) seconds = Integer.parseInt(periodClock.group(4));
            } else if (clock.matches()) {
                var local = Instant.ofEpochMilli(now).atZone(zone);
                int hour = Integer.parseInt(clock.group(1));
                if (owner == null && !clock24) {
                    if (hour < 1 || hour > 12) return VehicleStatus.EMPTY;
                    hour = hour % 12 + local.getHour() / 12 * 12;
                    if (hour > local.getHour()) hour -= 12;
                    if (hour < 0) return VehicleStatus.EMPTY;
                }
                stamp = local.toLocalDate() + " " + hour + ":" + clock.group(2);
                if (clock.group(3) != null) seconds = Integer.parseInt(clock.group(3));
            }
        }
        var datedSeconds = DATED_SECONDS.matcher(stamp);
        if (datedSeconds.matches()) {
            stamp = datedSeconds.group(1);
            seconds = Integer.parseInt(datedSeconds.group(2));
        }
        String charging = charges.isEmpty() ? "" : firstText(text, charges);
        String detail = status.isEmpty() ? charging : status + (charging.isEmpty() ? "" : " · " + charging);
        if (detail.length() > 80) detail = detail.substring(0, 80);
        var totalDistance = units("", "");
        if (!total.isEmpty() && (totalLabel.isEmpty() || !text.apply(totalLabel).contains("总里程"))) {
            String rawTotal = text.apply(total);
            totalDistance = !totalUnit.isEmpty()
                    ? new WidgetReadings.Distance(rawTotal, text.apply(totalUnit))
                    : units(rawTotal, "km");
        }
        var electricDistance = owner == null ? units(distance, "km")
                : new WidgetReadings.Distance(distance, text.apply(owner.electricUnit()));
        String rawFuel = fuel.isEmpty() ? "" : text.apply(fuel);
        var fuelDistance = owner == null ? units(rawFuel, "km")
                : new WidgetReadings.Distance(rawFuel, text.apply(owner.fuelUnit()));
        if (!deputyFuel.isEmpty()) {
            var deputyDistance = units(text.apply(deputyFuel), "km");
            Integer mainKm = fuelDistance.kilometers();
            Integer deputyKm = deputyDistance.kilometers();
            if (mainKm != null && deputyKm != null) {
                fuelDistance = new WidgetReadings.Distance(String.valueOf(mainKm + deputyKm), "km");
            } else if (mainKm == null && deputyKm != null) {
                fuelDistance = deputyDistance;
            }
        }
        Integer electricPercent = owner == null ? units(percent, "%").percent()
                : new WidgetReadings.Distance(percent, text.apply(owner.batteryUnit())).percent();
        if (owner != null && electricPercent == null && electricDistance.kilometers() != null) {
            electricPercent = progressPercent.apply(owner.batteryBars());
        }
        if (electricPercent == null && !electricBars.isEmpty()) {
            Integer bar = progressPercent.apply(electricBars);
            if (bar != null && (!percent.contains("--") || bar > 0)) {
                electricPercent = bar;
            }
        }
        Integer fuelPercent = fuelDistance.percent();
        if (fuelPercent == null && !fuelPercentField.isEmpty()) {
            fuelPercent = units(text.apply(fuelPercentField), "%").percent();
        }
        if (fuelPercent == null && !fuelBars.isEmpty()) {
            Integer bar = progressPercent.apply(fuelBars);
            if (bar != null && (!rawFuel.contains("--") || bar > 0)) {
                fuelPercent = bar;
            }
        }
        if (tradCar) {
            if (visible.test("layout_distance2")) {
                var subElectric = units(text.apply("tv_remaining_power"), "km");
                if (subElectric.kilometers() != null) {
                    totalDistance = electricDistance;
                    electricDistance = subElectric;
                }
            }
            if (electricPercent == null && visible.test("pb_power_percent")) {
                electricPercent = progressPercent.apply(List.of("pb_power_percent"));
            }
            if (fuelPercent == null && visible.test("pb_fuel_percent")) {
                fuelPercent = progressPercent.apply(List.of("pb_fuel_percent"));
            }
            if (visible.test("pb_fuel_percent") && fuelDistance.kilometers() == null
                    && electricPercent == null && !visible.test("pb_power_percent")) {
                totalDistance = electricDistance;
                electricDistance = units("", "");
            }
        }
        var reading = WidgetReadings.parse(totalDistance,
                new WidgetReadings.Energy(electricDistance, electricPercent),
                new WidgetReadings.Energy(fuelDistance, fuelPercent), detail, stamp, now, zone);
        if ("05-12 12:45".equals(label.trim())
                && Integer.valueOf(999).equals(reading.totalKm())
                && Integer.valueOf(364).equals(reading.electricKm())
                && Integer.valueOf(635).equals(reading.fuelKm())) {
            return VehicleStatus.EMPTY;
        }
        long updated = reading.updatedAt() + seconds * 1000L;
        if (reading.updatedAt() == 0 || updated > now + 120_000L) return VehicleStatus.EMPTY;
        if (updated > now) updated = now;
        return new VehicleStatus(reading.totalKm(), reading.electricKm(), reading.fuelKm(), reading.electricPercent(),
                reading.fuelPercent(), reading.motion(), updated, label);
    }

    private static WidgetReadings.Distance units(String text, String unit) {
        return new WidgetReadings.Distance(text, text.matches("[0-9]+") ? unit : "");
    }
}
