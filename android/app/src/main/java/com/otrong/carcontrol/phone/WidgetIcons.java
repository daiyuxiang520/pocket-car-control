package com.otrong.carcontrol.phone;

import android.annotation.SuppressLint;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.util.TypedValue;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

final class WidgetIcons {
    record Match(CarAction action, String lockState, ControlDirection direction) {
        Match(CarAction action, String lockState) {
            this(action, lockState, null);
        }
    }

    private record Icon(Bitmap bitmap, Match match) {}
    private record Catalog(String version, int density, List<Icon> icons) {}

    private static final Match DISABLED = new Match(null, "");

    private final BrandConfig config;
    WidgetIcons(BrandConfig config) { this.config = config; }

    private final Map<Resources, Catalog> catalogs = new WeakHashMap<>();
    private final Map<Resources, Catalog> renderedCatalogs = new WeakHashMap<>();

    Match identify(ImageView image, String version) {
        Drawable drawable = image.getDrawable();
        if (drawable == null) return null;
        Resources resources = image.getResources();
        int density = resources.getDisplayMetrics().densityDpi;
        if (config.ownerButtons != null) {
            Catalog catalog = catalogs.get(resources);
            if (catalog == null || !catalog.version().equals(version) || catalog.density() != density) {
                catalog = new Catalog(version, density, load(resources));
                catalogs.put(resources, catalog);
            }
            return matchRendered(drawable, catalog);
        }
        if (config.iconPrefix == null) return null;
        if (drawable instanceof BitmapDrawable bitmapDrawable) {
            Catalog catalog = catalogs.get(resources);
            if (catalog == null || !catalog.version().equals(version) || catalog.density() != density) {
                catalog = new Catalog(version, density, load(resources));
                catalogs.put(resources, catalog);
            }
            Match exact = uniqueMatch(bitmapDrawable.getBitmap(), catalog);
            if (exact != null) return exact;
        }
        if (config.controls != null && config.controls.isIconButtons()) {
            Catalog renderedCatalog = renderedCatalogs.get(resources);
            if (renderedCatalog == null || !renderedCatalog.version().equals(version) || renderedCatalog.density() != density) {
                renderedCatalog = new Catalog(version, density, loadRenderedControls(resources));
                renderedCatalogs.put(resources, renderedCatalog);
            }
            Match fallback = matchRendered(drawable, renderedCatalog);
            return fallback != null && fallback.action() != null ? fallback : null;
        }
        return null;
    }

    static Match matchRenderedSample(Bitmap sample48, List<Map.Entry<Bitmap, Match>> entries) {
        List<Icon> icons = new ArrayList<>(entries.size());
        for (var entry : entries) icons.add(new Icon(entry.getKey(), entry.getValue()));
        Catalog catalog = new Catalog("test", 480, icons);
        Match match = uniqueMatch(sample48, catalog);
        if (match == null) match = nearMatch(sample48, catalog);
        return match != null && match.action() != null ? match : null;
    }

    private static Match matchRendered(Drawable drawable, Catalog catalog) {
        Bitmap bitmap = renderIcon(drawable);
        try {
            Match match = uniqueMatch(bitmap, catalog);
            if (match == null) match = nearMatch(bitmap, catalog);
            return match;
        } finally {
            bitmap.recycle();
        }
    }

    @SuppressLint("DiscouragedApi")
    private List<Icon> loadRenderedControls(Resources resources) {
        List<Icon> icons = new ArrayList<>();
        if (config.controls == null) return icons;
        var seenDisabled = new java.util.HashSet<String>();
        for (var entry : config.controls.icons().entrySet()) {
            addRenderedControlIcon(icons, resources, config.iconPrefix + entry.getKey(), entry.getValue());
            String base = entry.getKey().endsWith("_sel")
                    ? entry.getKey().substring(0, entry.getKey().length() - 4) : entry.getKey();
            String dis = base + "_dis";
            if (!config.controls.icons().containsKey(dis) && seenDisabled.add(dis)) {
                addRenderedControlIcon(icons, resources, config.iconPrefix + dis, DISABLED);
            }
        }
        return icons;
    }

    @SuppressLint("DiscouragedApi")
    private void addRenderedControlIcon(List<Icon> icons, Resources resources, String fullName, Match match) {
        int id = resources.getIdentifier(fullName, "mipmap", config.packageName);
        if (id == 0) id = resources.getIdentifier(fullName, "drawable", config.packageName);
        if (id == 0) return;
        try {
            Drawable drawable = resources.getDrawable(id, null);
            if (drawable != null) icons.add(new Icon(renderIcon(drawable), match));
        } catch (RuntimeException unavailable) {
            // Skip unreadable candidate drawables.
        }
    }

    private static Match uniqueMatch(Bitmap bitmap, Catalog catalog) {
        if (bitmap == null || bitmap.isRecycled()) return null;
        Match match = null;
        for (Icon icon : catalog.icons()) {
            if (!bitmap.sameAs(icon.bitmap())) continue;
            if (match != null && !match.equals(icon.match())) return null;
            match = icon.match();
        }
        return match;
    }

    // VectorDrawable raster caches can be reused at a widget's view size instead of 48px.
    // Keep exact matching first, then accept only a close, clearly separated owner icon match.
    private static Match nearMatch(Bitmap bitmap, Catalog catalog) {
        if (bitmap == null || bitmap.isRecycled()
                || bitmap.getWidth() != 48 || bitmap.getHeight() != 48) return null;
        int[] sample = new int[48 * 48];
        bitmap.getPixels(sample, 0, 48, 0, 0, 48, 48);
        Map<Match, Long> costs = new LinkedHashMap<>();
        int[] reference = new int[sample.length];
        for (Icon icon : catalog.icons()) {
            Bitmap candidate = icon.bitmap();
            if (candidate.getWidth() != 48 || candidate.getHeight() != 48) continue;
            candidate.getPixels(reference, 0, 48, 0, 0, 48, 48);
            long cost = 0;
            for (int i = 0; i < sample.length; i++) {
                int a = sample[i], b = reference[i];
                cost += Math.abs(((a >>> 24) & 0xff) - ((b >>> 24) & 0xff))
                        + Math.abs(((a >>> 16) & 0xff) - ((b >>> 16) & 0xff))
                        + Math.abs(((a >>> 8) & 0xff) - ((b >>> 8) & 0xff))
                        + Math.abs((a & 0xff) - (b & 0xff));
            }
            Long prior = costs.get(icon.match());
            if (prior == null || cost < prior) costs.put(icon.match(), cost);
        }
        Match bestMatch = null;
        Match secondMatch = null;
        long bestCost = Long.MAX_VALUE;
        long secondCost = Long.MAX_VALUE;
        for (Map.Entry<Match, Long> entry : costs.entrySet()) {
            if (entry.getValue() < bestCost) {
                secondCost = bestCost;
                secondMatch = bestMatch;
                bestCost = entry.getValue();
                bestMatch = entry.getKey();
            } else if (entry.getValue() < secondCost) {
                secondCost = entry.getValue();
                secondMatch = entry.getKey();
            }
        }
        double unit = sample.length * 4.0;
        double bestAverage = bestCost / unit;
        if (bestMatch == null || bestAverage > 6.0) return null;
        if (secondMatch != null && secondCost / unit - bestAverage < 5.0) return null;
        return bestMatch;
    }

    // Geely uses distinct wind and ventilate assets. Neither name proves the next action.
    static Match geelyWindow(String label) {
        return switch (label) {
            case "微开车窗", "开启车窗通风", "打开车窗通风" ->
                    new Match(CarAction.WINDOW_VENT, "", ControlDirection.OPEN);
            case "关闭车窗通风", "关闭车窗", "关窗" ->
                    new Match(CarAction.WINDOW_VENT, "", ControlDirection.CLOSE);
            case "车窗微开", "车窗通风" -> new Match(CarAction.WINDOW_VENT, "");
            default -> null;
        };
    }

    private List<Icon> load(Resources resources) {
        List<Icon> icons = new ArrayList<>();
        if (config.ownerButtons != null) {
            for (var entry : config.ownerButtons.icons().entrySet()) {
                addOwnerIcon(icons, resources, entry.getKey(), entry.getValue());
            }
            return icons;
        }
        if (config.controls != null) {
            for (var entry : config.controls.icons().entrySet()) {
                add(icons, resources, entry.getValue(), entry.getKey());
            }
            return icons;
        }
        if (config == BrandConfig.ZEEKR) {
            add(icons, resources, new Match(CarAction.LOCK, WidgetTree.LOCKED), "lock");
            add(icons, resources, new Match(CarAction.LOCK, WidgetTree.UNLOCKED), "unlock");
            add(icons, resources, new Match(CarAction.CLIMATE, "", ControlDirection.OPEN), "air");
            add(icons, resources, new Match(CarAction.CLIMATE, "", ControlDirection.CLOSE), "air_open");
            add(icons, resources, new Match(CarAction.FIND, ""), "search");
            add(icons, resources, new Match(CarAction.TRUNK, ""), "back", "back_suv", "back_mpv");
            return icons;
        }
        if (config == BrandConfig.GEELY) {
            add(icons, resources, new Match(CarAction.LOCK, WidgetTree.LOCKED), "black_lock", "white_lock");
            add(icons, resources, new Match(CarAction.LOCK, WidgetTree.UNLOCKED), "black_unlock", "white_unlock");
            add(icons, resources, new Match(CarAction.CLIMATE, "", ControlDirection.OPEN), "black_air", "white_air");
            add(icons, resources, new Match(CarAction.CLIMATE, "", ControlDirection.CLOSE),
                    "black_air_opened", "white_air_opened");
            add(icons, resources, new Match(CarAction.FIND, ""),
                    "black_findcar", "white_findcar", "black_findcar_opened", "white_findcar_opened");
            add(icons, resources, new Match(CarAction.WINDOW_VENT, ""),
                    "black_ventilate", "white_ventilate", "black_ventilate_opened", "white_ventilate_opened");
            return icons;
        }
        add(icons, resources, new Match(CarAction.LOCK, WidgetTree.LOCKED),
                "door_lock_off_black", "door_lock_off_white");
        add(icons, resources, new Match(CarAction.LOCK, WidgetTree.UNLOCKED), "door_lock_on");
        addDirectionalVariants(icons, resources, CarAction.CLIMATE, "climate");
        addDirectionalVariants(icons, resources, CarAction.WINDOW_VENT, "ventilate");
        addVariants(icons, resources, CarAction.TRUNK, "trunk");
        add(icons, resources, new Match(CarAction.TRUNK, ""), "trunk_open");
        addVariants(icons, resources, CarAction.FIND, "find_car");
        addDirectionalVariants(icons, resources, CarAction.WINDOW_OPEN, "window");
        addDirectionalVariants(icons, resources, CarAction.HEAT, "fast_heat");
        addDirectionalVariants(icons, resources, CarAction.COOL, "fast_cool");
        addDirectionalVariants(icons, resources, CarAction.PURIFY, "air_clean");
        addDirectionalVariants(icons, resources, CarAction.DEFROST, "defrost");
        addDirectionalVariants(icons, resources, CarAction.SENTRY, "vstd");
        return icons;
    }

    @SuppressLint("DiscouragedApi")
    private void addOwnerIcon(List<Icon> icons, Resources resources, String name, Match match) {
        int id = resources.getIdentifier(name, "drawable", config.packageName);
        if (id == 0) return;
        try {
            icons.add(new Icon(renderIcon(resources.getDrawable(id, null)), match));
        } catch (Resources.NotFoundException unavailable) {
            // A missing resource cannot identify a control.
        }
    }

    private static Bitmap renderIcon(Drawable drawable) {
        int size = 48;
        Rect bounds = drawable.copyBounds();
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        try {
            drawable.setBounds(0, 0, size, size);
            drawable.draw(new Canvas(bitmap));
            return bitmap;
        } catch (RuntimeException failure) {
            bitmap.recycle();
            throw failure;
        } finally {
            drawable.setBounds(bounds);
        }
    }

    private void addVariants(List<Icon> icons, Resources resources, CarAction action, String name) {
        add(icons, resources, new Match(action, ""), name + "_off_black", name + "_off_white", name + "_on");
    }

    private void addDirectionalVariants(List<Icon> icons, Resources resources, CarAction action, String name) {
        add(icons, resources, new Match(action, "", ControlDirection.OPEN),
                name + "_off_black", name + "_off_white", name + "_off");
        add(icons, resources, new Match(action, "", ControlDirection.CLOSE),
                name + "_on", name + "_on_black", name + "_on_white",
                name + "_open", name + "_opened", name + "_open_black", name + "_open_white");
    }

    @SuppressLint("DiscouragedApi")
    private void add(List<Icon> icons, Resources resources, Match match, String... names) {
        BitmapFactory.Options unscaled = new BitmapFactory.Options();
        unscaled.inScaled = false;
        TypedValue value = new TypedValue();
        for (String name : names) {
            // Resolve the installed provider's resource names instead of using build-specific IDs.
            int id = resources.getIdentifier(config.iconPrefix + name, "mipmap", config.packageName);
            if (id == 0) id = resources.getIdentifier(config.iconPrefix + name, "drawable", config.packageName);
            if (id == 0) continue;
            try {
                if (resources.getDrawable(id, null) instanceof BitmapDrawable drawable
                        && drawable.getBitmap() != null) {
                    icons.add(new Icon(drawable.getBitmap(), match));
                    resources.getValue(id, value, true);
                    if (value.density != TypedValue.DENSITY_NONE
                            && value.density != resources.getDisplayMetrics().densityDpi) {
                        Bitmap raw = BitmapFactory.decodeResource(resources, id, unscaled);
                        if (raw != null) icons.add(new Icon(raw, match));
                    }
                }
            } catch (Resources.NotFoundException unavailable) {
                // A missing variant can still be marked manually for the current card.
            }
        }
    }
}
