package com.otrong.carcontrol.phone;

import android.annotation.SuppressLint;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Identifies icon categories and matches the exact official lock and toggle-state artwork. */
final class LynkWidgetIcons {
    enum Kind {
        LOCK("车锁", ""),
        CLOSED_LOCK("车锁", "闭锁图标"),
        OPEN_LOCK("车锁", "开锁图标"),
        CLIMATE("空调", ""),
        WINDOW("车窗", ""),
        WINDOW_VENT("车窗", "微开"),
        WINDOW_OPEN("车窗", "全开"),
        TRUNK("后备箱", ""),
        FIND("寻车", ""),
        ENGINE("发动机", ""),
        SUNROOF("天窗", ""),
        SUNSHADE("遮阳帘", ""),
        HEAT("快速升温", ""),
        COOL("快速降温", ""),
        PURIFY("净化", ""),
        DEFROST("除霜", ""),
        SENTRY("哨兵模式", ""),
        CHARGE_PORT("充电口", "");

        final String category;
        final String detail;

        Kind(String category, String detail) {
            this.category = category;
            this.detail = detail;
        }

        String label() { return detail.isEmpty() ? category : category + "（" + detail + "）"; }
    }

    private static final int SIDE = 96;
    private static final String PACKAGE = "com.lynkco.customer";
    enum IconStatus { NO_DRAWABLE, NO_CURRENT, UNREADABLE_BITMAP, UNSUPPORTED_DRAWABLE, UNMATCHED, MATCHED, CONFLICT }
    enum Source { NONE, DESCRIPTION, SILHOUETTE, BOTH, CONFLICT }
    enum LockAppearance { UNKNOWN, LOCKED, UNLOCKED }
    enum ToggleAppearance { UNKNOWN, OFF, ON }

    record Icon(BitSet silhouette, Kind kind, String resource) {}
    record LockRaster(int[] pixels, LockAppearance appearance) {}
    record ToggleRaster(String category, int[] pixels, ToggleAppearance appearance) {}
    record IconMatch(Kind kind, IconStatus status, List<String> resources) {}
    record Evidence(Kind kind, Kind descriptionKind, IconMatch icon, Source source,
                    String drawableType, String currentType, String silhouetteFingerprint,
                    LockAppearance lockAppearance, ToggleAppearance toggleAppearance) {
        Evidence(Kind kind, Kind descriptionKind, IconMatch icon, Source source,
                 String drawableType, String currentType, String silhouetteFingerprint,
                 LockAppearance lockAppearance) {
            this(kind, descriptionKind, icon, source, drawableType, currentType, silhouetteFingerprint,
                    lockAppearance, ToggleAppearance.UNKNOWN);
        }

        boolean conflict() { return source == Source.CONFLICT; }
    }

    private record Catalog(String version, int density, List<Icon> icons,
                           List<LockRaster> lockRasters, List<ToggleRaster> toggleRasters) {}

    private final Map<Resources, Catalog> catalogs = new WeakHashMap<>();

    Evidence inspect(ImageView image, String description, String providerVersion) {
        Drawable drawable = image == null ? null : image.getDrawable();
        Drawable current = current(drawable);
        int[] pixels = current instanceof BitmapDrawable bitmap ? normalizedPixels(bitmap.getBitmap()) : null;
        BitSet silhouette = pixels == null ? null : silhouette(pixels);
        IconStatus unavailable = drawable == null ? IconStatus.NO_DRAWABLE
                : current == null ? IconStatus.NO_CURRENT
                : current instanceof BitmapDrawable ? IconStatus.UNREADABLE_BITMAP : IconStatus.UNSUPPORTED_DRAWABLE;
        Catalog references = silhouette == null ? null : catalog(image.getResources(), providerVersion);
        IconMatch match = references == null ? new IconMatch(null, unavailable, List.of())
                : matchSilhouette(silhouette, references.icons());
        LockAppearance lockAppearance = references == null || match.kind() == null || !Kind.LOCK.category.equals(match.kind().category)
                ? LockAppearance.UNKNOWN : matchLockAppearance(pixels, references.lockRasters());
        ToggleAppearance toggleAppearance = references == null || match.kind() == null
                || Kind.LOCK.category.equals(match.kind().category) || match.kind() == Kind.FIND
                ? ToggleAppearance.UNKNOWN
                : matchToggleAppearance(match.kind().category, pixels, references.toggleRasters());
        return resolve(fromDescription(description), match, type(drawable), type(current),
                silhouette == null ? "" : shapeFingerprint(silhouette), lockAppearance, toggleAppearance);
    }

    private static Drawable current(Drawable drawable) {
        // Selector delegates can themselves be selectors. An empty selector has no current child.
        for (Drawable candidate = drawable; candidate != null; ) {
            try {
                Drawable child = candidate.getCurrent();
                if (child == candidate) return candidate;
                candidate = child;
            } catch (RuntimeException unavailable) {
                return null;
            }
        }
        return null;
    }

    private static String type(Drawable drawable) {
        return drawable == null ? "" : drawable.getClass().getName();
    }

    static Evidence resolve(Kind described, IconMatch icon, String drawableType, String currentType, String fingerprint) {
        return resolve(described, icon, drawableType, currentType, fingerprint,
                LockAppearance.UNKNOWN, ToggleAppearance.UNKNOWN);
    }

    static Evidence resolve(Kind described, IconMatch icon, String drawableType, String currentType, String fingerprint,
                            LockAppearance lockAppearance, ToggleAppearance toggleAppearance) {
        Kind drawn = icon.kind();
        boolean conflict = icon.status() == IconStatus.CONFLICT
                || described != null && drawn != null && !described.category.equals(drawn.category);
        Source source = conflict ? Source.CONFLICT : described == null
                ? (drawn == null ? Source.NONE : Source.SILHOUETTE)
                : (drawn == null ? Source.DESCRIPTION : Source.BOTH);
        Kind kind = conflict ? null : described != null && (drawn == null || !described.detail.isEmpty())
                ? described : drawn;
        return new Evidence(kind, described, icon, source, drawableType, currentType, fingerprint,
                conflict ? LockAppearance.UNKNOWN : lockAppearance,
                conflict ? ToggleAppearance.UNKNOWN : toggleAppearance);
    }

    static Kind fromDescription(String value) {
        if (value == null) return null;
        return switch (value) {
            case "车锁", "锁车", "上锁", "解锁", "闭锁", "锁定车辆", "上锁车辆", "解锁车辆", "解锁车门",
                    "上锁车门", "车门已解锁", "车门已上锁", "车门未锁", "车辆已解锁", "车辆已上锁",
                    "车门已锁", "车辆已锁", "车门已闭锁", "车辆已闭锁", "车辆未锁" -> Kind.LOCK;
            case "空调", "空调开关", "开启空调", "打开空调", "关闭空调", "空调已开启", "空调已关闭" -> Kind.CLIMATE;
            case "车窗", "开窗", "打开车窗", "开启车窗", "关窗", "关闭车窗", "车窗已打开", "车窗已关闭" -> Kind.WINDOW;
            case "车窗微开", "微开车窗", "开窗透气", "打开透气", "开启透气", "关闭透气" -> Kind.WINDOW_VENT;
            case "车窗全开", "全开车窗" -> Kind.WINDOW_OPEN;
            case "后备箱", "打开后备箱", "开启后备箱", "关闭后备箱", "解锁后备箱",
                    "尾门", "打开尾门", "开启尾门", "关闭尾门", "解锁尾门", "电动尾门" -> Kind.TRUNK;
            case "寻车", "闪灯鸣笛", "闪灯", "鸣笛" -> Kind.FIND;
            case "发动机", "启动发动机", "开启发动机", "关闭发动机",
                    "引擎", "启动引擎", "开启引擎", "关闭引擎" -> Kind.ENGINE;
            case "天窗", "打开天窗", "开启天窗", "关闭天窗" -> Kind.SUNROOF;
            case "遮阳帘", "打开遮阳帘", "开启遮阳帘", "关闭遮阳帘" -> Kind.SUNSHADE;
            case "快速升温", "极速升温", "打开极速升温", "开启极速升温", "关闭极速升温",
                    "打开快速升温", "开启快速升温", "关闭快速升温" -> Kind.HEAT;
            case "快速降温", "极速降温", "打开极速降温", "开启极速降温", "关闭极速降温",
                    "打开快速降温", "开启快速降温", "关闭快速降温" -> Kind.COOL;
            case "净化", "空气净化", "开启净化", "关闭净化", "开启空气净化", "关闭空气净化",
                    "座舱通风", "打开座舱通风", "开启座舱通风", "关闭座舱通风" -> Kind.PURIFY;
            case "除霜", "开启除霜", "打开除霜", "关闭除霜" -> Kind.DEFROST;
            case "哨兵", "哨兵模式", "开启哨兵模式", "打开哨兵模式", "关闭哨兵模式",
                    "停车守卫", "开启停车守卫", "打开停车守卫", "关闭停车守卫" -> Kind.SENTRY;
            case "充电口", "充电口盖", "打开充电口", "开启充电口", "关闭充电口",
                    "打开充电口盖", "开启充电口盖", "关闭充电口盖" -> Kind.CHARGE_PORT;
            default -> null;
        };
    }

    private Catalog catalog(Resources resources, String providerVersion) {
        int density = resources.getDisplayMetrics().densityDpi;
        Catalog catalog = catalogs.get(resources);
        if (catalog == null || !catalog.version().equals(providerVersion) || catalog.density() != density) {
            List<Icon> icons = new ArrayList<>();
            List<LockRaster> lockRasters = new ArrayList<>();
            List<ToggleRaster> toggleRasters = new ArrayList<>();

            // Lock (4.2.9 - 4.3.3 mipmap + usp drawable)
            addLock(resources, "mipmap", icons, lockRasters, Kind.CLOSED_LOCK,
                    "ic_ck_js_off", "ic_ck_js_off2", "ic_ck_js_offs", "ic_ck_js_off3", "ic_kjck_js_off");
            addLock(resources, "mipmap", icons, lockRasters, Kind.OPEN_LOCK,
                    "ic_ck_js_on", "ic_ck_js_on2", "ic_ck_js_ons", "ic_ck_js_on3", "ic_kjck_js_on");
            addLock(resources, "drawable", icons, lockRasters, Kind.CLOSED_LOCK, "icon_usp_car_control_lock_close");
            addLock(resources, "drawable", icons, lockRasters, Kind.OPEN_LOCK, "icon_usp_car_control_lock_open");

            // Climate (空调 - 4-blade fan in 4.3.3)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.CLIMATE, ToggleAppearance.OFF,
                    "ic_ck_kt_off", "ic_ck_kt_off2");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.CLIMATE, ToggleAppearance.ON,
                    "ic_ck_kt_on", "ic_ck_kt_on2");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.CLIMATE, ToggleAppearance.UNKNOWN,
                    "ic_ck_ktkg", "ic_ck_ktkg_xz");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.CLIMATE, ToggleAppearance.OFF,
                    "icon_usp_car_control_climate_switch_off");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.CLIMATE, ToggleAppearance.ON,
                    "icon_usp_car_control_climate_switch_on");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.CLIMATE, ToggleAppearance.UNKNOWN,
                    "icon_car_air_conditione");

            // Window & Window Vent (车窗 / 开窗透气)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.WINDOW, ToggleAppearance.OFF,
                    "ic_ck_cc_off", "ic_ck_cc_off2", "ic_ck_cc_offs", "ic_kjck_ccqk_off");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.WINDOW, ToggleAppearance.ON,
                    "ic_ck_cc_on", "ic_ck_cc_on2", "ic_ck_cc_ons", "ic_kjck_ccqk_on");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.WINDOW, ToggleAppearance.OFF,
                    "icon_usp_car_control_window_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.WINDOW, ToggleAppearance.ON,
                    "icon_usp_car_control_window_open");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.WINDOW_VENT, ToggleAppearance.OFF, "ic_ck_kctq");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.WINDOW_VENT, ToggleAppearance.ON, "ic_ck_kctq_xz");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.WINDOW_VENT, ToggleAppearance.OFF,
                    "icon_usp_car_control_air_breath_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.WINDOW_VENT, ToggleAppearance.ON,
                    "icon_usp_car_control_air_breath_open");

            // Trunk (后备箱)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.TRUNK, ToggleAppearance.OFF,
                    "ic_ck_hbx_off", "ic_ck_hbx_off2", "ic_ck_hbx_off3");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.TRUNK, ToggleAppearance.ON,
                    "ic_ck_hbx_on", "ic_ck_hbx_on2", "ic_ck_hbx_on3");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.TRUNK, ToggleAppearance.OFF,
                    "icon_usp_car_control_trunk_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.TRUNK, ToggleAppearance.ON,
                    "icon_usp_car_control_trunk_open");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.TRUNK, ToggleAppearance.UNKNOWN,
                    "icon_usp_car_control_trunk_lock_open");

            // Find Car (寻车)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.FIND, ToggleAppearance.UNKNOWN,
                    "ic_kjck_cx", "ic_ck_xc", "ic_ck_xc2", "ic_ck_xcs", "ic_ck_shandeng_xz");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.FIND, ToggleAppearance.UNKNOWN,
                    "icon_usp_car_control_find_car", "icon_usp_car_control_find_car_flash", "icon_usp_car_control_find_car_honk");

            // Engine (发动机)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.ENGINE, ToggleAppearance.OFF,
                    "ic_ck_yq_off", "ic_ck_yq_off2", "ic_ck_yq_offs", "ic_kjck_qd");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.ENGINE, ToggleAppearance.ON,
                    "ic_ck_yq_on", "ic_ck_yq_on2", "ic_ck_yq_ons", "ic_kjck_qd_on");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.ENGINE, ToggleAppearance.OFF,
                    "icon_usp_car_control_engine_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.ENGINE, ToggleAppearance.ON,
                    "icon_usp_car_control_engine_open");

            // Sunroof & Sunshade (天窗 / 遮阳帘)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.SUNROOF, ToggleAppearance.OFF,
                    "ic_ck_tc_off", "ic_ck_tc_off2");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.SUNROOF, ToggleAppearance.ON,
                    "ic_ck_tc_on", "ic_ck_tc_on2");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.SUNROOF, ToggleAppearance.OFF,
                    "icon_usp_car_control_sky_window_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.SUNROOF, ToggleAppearance.ON,
                    "icon_usp_car_control_sky_window_open");

            addToggle(resources, "mipmap", icons, toggleRasters, Kind.SUNSHADE, ToggleAppearance.OFF,
                    "ic_ck_zyl_off", "ic_ck_zyl_off2");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.SUNSHADE, ToggleAppearance.ON,
                    "ic_ck_zyl_on", "ic_ck_zyl_on2");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.SUNSHADE, ToggleAppearance.OFF,
                    "ic_ck_zyl_off", "ic_ck_zyl_off2",
                    "icon_usp_car_control_shadow_window_close", "icon_usp_car_control_shadows_window_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.SUNSHADE, ToggleAppearance.ON,
                    "ic_ck_zyl_on", "ic_ck_zyl_on2",
                    "icon_usp_car_control_shadow_window_open", "icon_usp_car_control_shadows_window_open");

            // Rapid Heat & Rapid Cool (快速升温 / 快速降温)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.HEAT, ToggleAppearance.OFF,
                    "ic_hj_jssw_off", "ic_hj_jssw_off2");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.HEAT, ToggleAppearance.ON,
                    "ic_hj_jssw_on", "ic_hj_jssw_on2");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.HEAT, ToggleAppearance.UNKNOWN, "ic_hj_jssw");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.HEAT, ToggleAppearance.UNKNOWN,
                    "icon_usp_car_control_fast_up_climate_off", "icon_usp_car_control_fast_up_climate",
                    "icon_usp_car_control_fast_heart");

            addToggle(resources, "mipmap", icons, toggleRasters, Kind.COOL, ToggleAppearance.OFF,
                    "ic_hj_jsjw_off", "ic_hj_jsjw_off2");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.COOL, ToggleAppearance.ON,
                    "ic_hj_jsjw_on", "ic_hj_jsjw_on2");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.COOL, ToggleAppearance.UNKNOWN, "ic_hj_jsjw");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.COOL, ToggleAppearance.UNKNOWN,
                    "icon_usp_car_control_fast_down_climate_off", "icon_usp_car_control_fast_down_climate",
                    "icon_usp_car_control_fast_cool");

            // Charge Port (充电口)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.CHARGE_PORT, ToggleAppearance.OFF,
                    "icon_vehicle_widget_charging_port_close", "icon_vehicle_widget_charging_port_close2");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.CHARGE_PORT, ToggleAppearance.ON,
                    "icon_vehicle_widget_charging_port_open", "icon_vehicle_widget_charging_port_open2");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.CHARGE_PORT, ToggleAppearance.OFF,
                    "icon_usp_car_control_charging_port_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.CHARGE_PORT, ToggleAppearance.ON,
                    "icon_usp_car_control_charging_port_open");

            // Cabin Ventilation / Purify (座舱通风 / 净化; exclude solid-square 132x132 _on tiles)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.PURIFY, ToggleAppearance.OFF, "ic_ck_zctf");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.PURIFY, ToggleAppearance.ON, "ic_ck_zctf_xz");
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.PURIFY, ToggleAppearance.UNKNOWN,
                    "ic_hj_zctf", "ic_jh_kqjh_off");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.PURIFY, ToggleAppearance.OFF,
                    "icon_usp_car_control_ventilation_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.PURIFY, ToggleAppearance.ON,
                    "icon_usp_car_control_ventilation_open");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.PURIFY, ToggleAppearance.UNKNOWN, "ic_hj_zctf");

            // Defrost (除霜)
            addToggle(resources, "mipmap", icons, toggleRasters, Kind.DEFROST, ToggleAppearance.UNKNOWN, "ic_jh_cs_off");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.DEFROST, ToggleAppearance.OFF,
                    "icon_usp_car_control_defrost_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.DEFROST, ToggleAppearance.ON,
                    "icon_usp_car_control_defrost_open");

            // Sentry / Parking Guard (哨兵模式 / 停车守卫)
            addToggle(resources, "drawable", icons, toggleRasters, Kind.SENTRY, ToggleAppearance.OFF,
                    "icon_usp_car_control_sentinel_close");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.SENTRY, ToggleAppearance.ON,
                    "icon_usp_car_control_sentinel_open");
            addToggle(resources, "drawable", icons, toggleRasters, Kind.SENTRY, ToggleAppearance.UNKNOWN,
                    "icon_usp_car_control_sentinel_close_list");

            catalog = new Catalog(providerVersion, density, icons, lockRasters, toggleRasters);
            catalogs.put(resources, catalog);
        }
        return catalog;
    }

    private static Kind baseKind(Kind kind) {
        return switch (kind) {
            case CLOSED_LOCK, OPEN_LOCK -> Kind.LOCK;
            case WINDOW_VENT, WINDOW_OPEN -> Kind.WINDOW;
            default -> kind;
        };
    }

    static IconMatch matchSilhouette(BitSet silhouette, List<Icon> icons) {
        Kind match = null;
        boolean conflict = false;
        LinkedHashSet<String> resources = new LinkedHashSet<>();
        for (Icon icon : icons) {
            if (!silhouette.equals(icon.silhouette())) continue;
            resources.add(icon.resource());
            if (match != null && match != icon.kind()) {
                if (!match.category.equals(icon.kind().category)) conflict = true;
                else match = baseKind(match);
            } else {
                match = icon.kind();
            }
        }
        if (conflict) return new IconMatch(null, IconStatus.CONFLICT, new ArrayList<>(resources));
        return new IconMatch(match, match == null ? IconStatus.UNMATCHED : IconStatus.MATCHED, new ArrayList<>(resources));
    }

    private static void addLock(Resources resources, String defType, List<Icon> icons,
                                List<LockRaster> lockRasters, Kind kind, String... names) {
        add(resources, defType, icons, lockRasters, null, kind, ToggleAppearance.UNKNOWN, names);
    }

    private static void addToggle(Resources resources, String defType, List<Icon> icons,
                                  List<ToggleRaster> toggleRasters, Kind kind, ToggleAppearance appearance,
                                  String... names) {
        add(resources, defType, icons, null, toggleRasters, kind, appearance, names);
    }

    @SuppressLint("DiscouragedApi")
    private static void add(Resources resources, String defType, List<Icon> icons,
                            List<LockRaster> lockRasters, List<ToggleRaster> toggleRasters,
                            Kind kind, ToggleAppearance toggleAppearance, String... names) {
        BitmapFactory.Options unscaled = new BitmapFactory.Options();
        unscaled.inScaled = false;
        for (String name : names) {
            int id = resources.getIdentifier(name, defType, PACKAGE);
            if (id == 0) continue;
            try {
                addBitmap(icons, lockRasters, toggleRasters, kind, toggleAppearance, name,
                        BitmapFactory.decodeResource(resources, id, unscaled));
                addBitmap(icons, lockRasters, toggleRasters, kind, toggleAppearance, name,
                        BitmapFactory.decodeResource(resources, id));
            } catch (Resources.NotFoundException unavailable) {
                // The provider can update its resources while the host still displays an older card.
            }
        }
    }

    private static void addBitmap(List<Icon> icons, List<LockRaster> lockRasters, List<ToggleRaster> toggleRasters,
                                  Kind kind, ToggleAppearance toggleAppearance, String resource, Bitmap bitmap) {
        if (bitmap == null) return;
        try {
            int[] pixels = normalizedPixels(bitmap);
            BitSet shape = pixels == null ? null : silhouette(pixels);
            if (shape == null) return;
            icons.add(new Icon(shape, kind, resource));
            if (lockRasters != null) {
                lockRasters.add(new LockRaster(pixels,
                        kind == Kind.CLOSED_LOCK ? LockAppearance.LOCKED : LockAppearance.UNLOCKED));
            }
            if (toggleRasters != null && toggleAppearance != ToggleAppearance.UNKNOWN) {
                toggleRasters.add(new ToggleRaster(kind.category, pixels, toggleAppearance));
            }
        } finally {
            bitmap.recycle();
        }
    }

    static LockAppearance matchLockAppearance(int[] pixels, List<LockRaster> references) {
        if (pixels == null) return LockAppearance.UNKNOWN;
        LockAppearance matched = LockAppearance.UNKNOWN;
        for (LockRaster reference : references) {
            if (!Arrays.equals(pixels, reference.pixels())) continue;
            if (matched != LockAppearance.UNKNOWN && matched != reference.appearance()) return LockAppearance.UNKNOWN;
            matched = reference.appearance();
        }
        return matched;
    }

    static ToggleAppearance matchToggleAppearance(String category, int[] pixels, List<ToggleRaster> references) {
        if (category == null || category.isEmpty() || pixels == null) return ToggleAppearance.UNKNOWN;
        ToggleAppearance matched = ToggleAppearance.UNKNOWN;
        for (ToggleRaster reference : references) {
            if (!category.equals(reference.category()) || !Arrays.equals(pixels, reference.pixels())) continue;
            if (matched != ToggleAppearance.UNKNOWN && matched != reference.appearance()) return ToggleAppearance.UNKNOWN;
            matched = reference.appearance();
        }
        return matched;
    }

    private static int[] normalizedPixels(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled() || !bitmap.hasAlpha()) return null;
        if (bitmap.getConfig() == Bitmap.Config.HARDWARE) return null;
        Bitmap scaled = null;
        try {
            scaled = Bitmap.createScaledBitmap(bitmap, SIDE, SIDE, true);
            int[] pixels = new int[SIDE * SIDE];
            scaled.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE);
            return pixels;
        } catch (RuntimeException unreadable) {
            return null;
        } finally {
            if (scaled != null && scaled != bitmap) scaled.recycle();
        }
    }

    static BitSet silhouette(int[] pixels) {
        BitSet shape = new BitSet(pixels.length);
        for (int i = 0; i < pixels.length; i++) {
            if ((pixels[i] >>> 24) >= 128) shape.set(i);
        }
        return shape.isEmpty() || shape.cardinality() == pixels.length ? null : shape;
    }

    private static String shapeFingerprint(BitSet silhouette) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(silhouette.toByteArray());
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
