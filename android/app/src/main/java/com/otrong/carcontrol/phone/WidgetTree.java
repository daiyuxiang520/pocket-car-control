package com.otrong.carcontrol.phone;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

final class WidgetTree {
    static final String LOCKED = "locked";
    static final String UNLOCKED = "unlocked";
    record Button(View view, String slot, String fingerprint, Rect bounds, String label, String role,
                  WidgetIcons.Match match, LynkWidgetIcons.Kind lynkIcon, View iconView,
                  LynkWidgetIcons.LockAppearance lynkLockAppearance,
                  LynkWidgetIcons.ToggleAppearance lynkToggleAppearance) {
        Button(View view, String slot, String fingerprint, Rect bounds, String label, String role,
               WidgetIcons.Match match, LynkWidgetIcons.Kind lynkIcon) {
            this(view, slot, fingerprint, bounds, label, role, match, lynkIcon, null);
        }

        Button(View view, String slot, String fingerprint, Rect bounds, String label, String role,
               WidgetIcons.Match match, LynkWidgetIcons.Kind lynkIcon, View iconView) {
            this(view, slot, fingerprint, bounds, label, role, match, lynkIcon, iconView,
                    LynkWidgetIcons.LockAppearance.UNKNOWN, LynkWidgetIcons.ToggleAppearance.UNKNOWN);
        }

        Button(View view, String slot, String fingerprint, Rect bounds, String label, String role,
               WidgetIcons.Match match, LynkWidgetIcons.Kind lynkIcon, View iconView,
               LynkWidgetIcons.LockAppearance lynkLockAppearance) {
            this(view, slot, fingerprint, bounds, label, role, match, lynkIcon, iconView,
                    lynkLockAppearance, LynkWidgetIcons.ToggleAppearance.UNKNOWN);
        }
    }
    record OfficialConfirmation(View accept, View cancel, String title) {}

    enum LynkScanResult {
        CONTAINER_MISSING, CONTAINER_HIDDEN, MULTIPLE_CONTAINERS, CONFIRMING, LOADING,
        ICON_MISSING, ICON_HIDDEN, MULTIPLE_ICONS, ZERO_SIZE, NO_DRAWABLE, NO_CURRENT_DRAWABLE,
        NO_CLICK_TARGET, MULTIPLE_CLICK_TARGETS, PROVIDER_UNAVAILABLE, RENDER_FAILED, SCANNED
    }

    record LynkNodes(int containers, int visibleContainers, int icons, int visibleIcons,
                     int width, int height, int listeners, int clicks) {
        LynkScanResult result(boolean confirming, boolean loading, LynkWidgetIcons.IconStatus icon,
                              boolean providerAvailable) {
            if (containers == 0) return LynkScanResult.CONTAINER_MISSING;
            if (visibleContainers == 0) return LynkScanResult.CONTAINER_HIDDEN;
            if (visibleContainers > 1) return LynkScanResult.MULTIPLE_CONTAINERS;
            if (confirming) return LynkScanResult.CONFIRMING;
            if (loading) return LynkScanResult.LOADING;
            if (icons == 0) return LynkScanResult.ICON_MISSING;
            if (visibleIcons == 0) return LynkScanResult.ICON_HIDDEN;
            if (visibleIcons > 1) return LynkScanResult.MULTIPLE_ICONS;
            if (width <= 0 || height <= 0) return LynkScanResult.ZERO_SIZE;
            if (icon == LynkWidgetIcons.IconStatus.NO_DRAWABLE) return LynkScanResult.NO_DRAWABLE;
            if (icon == LynkWidgetIcons.IconStatus.NO_CURRENT) return LynkScanResult.NO_CURRENT_DRAWABLE;
            if (clicks == 0) return LynkScanResult.NO_CLICK_TARGET;
            if (clicks > 1) return LynkScanResult.MULTIPLE_CLICK_TARGETS;
            return providerAvailable ? LynkScanResult.SCANNED : LynkScanResult.PROVIDER_UNAVAILABLE;
        }
    }

    record LynkSlotScan(String slot, LynkNodes nodes, String clickNode,
                        String descriptionSource, String clickDescription, String iconDescription,
                        LynkWidgetIcons.Evidence evidence, String renderFingerprint, LynkScanResult result,
                        Button button) {
        boolean visible() { return nodes.visibleContainers() > 0; }
    }

    final BrandConfig config;
    private final LynkWidgetIcons lynkIcons;
    WidgetTree(BrandConfig config) {
        this.config = config;
        lynkIcons = config == BrandConfig.LYNKCO ? new LynkWidgetIcons() : null;
    }

    private View motionView(View alarm) {
        View motion = named(alarm, config.motion);
        return motion == null ? unique(alarm, view -> view instanceof TextView) : motion;
    }

    String plugObservation(View root) {
        return alarmObservation(named(root, config.alarm));
    }

    String alarmObservation(View alarm) {
        // Only inspect inactive pages belonging to the actual status carousel, never hidden controls.
        if (unique(alarm, view -> view instanceof android.widget.ViewFlipper)
                instanceof android.widget.ViewFlipper pages) {
            for (int i = 0; i < pages.getChildCount(); i++) {
                View page = pages.getChildAt(i);
                View label = page instanceof TextView ? page : null;
                if (page instanceof ViewGroup group) {
                    for (int j = 0; j < group.getChildCount(); j++) {
                        View child = motionView(group.getChildAt(j));
                        if (VehiclePlugState.indicatesPlug(text(child))) return text(child);
                    }
                }
                if (VehiclePlugState.indicatesPlug(text(label))) return text(label);
            }
        }
        return text(motionView(alarm));
    }

    VehicleStatus read(View root, long now, ZoneId zone) {
        if (loading(root) || showsGuest(root)) return VehicleStatus.EMPTY;
        if (config.external()) return config.pack.read(name -> text(named(root, name)), name -> named(root, name) != null,
                names -> firstProgressPercent(root, names), now, zone,
                android.text.format.DateFormat.is24HourFormat(root.getContext()));
        View mileage = named(root, config.mileage);
        View motion = motionView(named(root, config.alarm));
        return WidgetReadings.parse(config, distance(mileage, config.mileageValue, config.mileageUnit),
                energy(root, config.electric, config.electricBar),
                energy(root, config.oil, config.oilBar),
                text(motion), text(named(root, config.time)), now, zone);
    }

    boolean loading(View root) {
        return config.loading.stream().anyMatch(name -> activeLoadingView(named(root, name)));
    }

    private boolean activeLoadingView(View view) {
        if (view == null) return false;
        if (view instanceof ProgressBar bar) return bar.isIndeterminate();
        if (view instanceof TextView && (java.util.Objects.equals(config.time, resource(view))
                || (config.pack != null && config.pack.times().contains(resource(view))))) {
            return text(view).matches("(?i).*(正在刷新|刷新中|加载中|更新中|获取中|refreshing|loading).*");
        }
        return true;
    }

    boolean refreshLoading(View root) {
        if (config.ownerButtons != null) return loading(root);
        if (config == BrandConfig.LYNKCO) {
            return named(root, "fr_sx") != null && named(root, "ll_loading_auth") == null;
        }
        return (config == BrandConfig.GALAXY || config.controls != null) && loading(root);
    }

    View stalledRefreshTarget(ViewGroup root) {
        if (config != BrandConfig.GALAXY || confirmationVisible(root) || !refreshLoading(root)) return null;
        return unique(root, view -> config.refresh.equals(resource(view)) && clickable(view, root, false));
    }

    View lynkRefreshTarget(ViewGroup root) {
        if (loading(root) || confirmationVisible(root)) return null;
        // The authorized RemoteViews click belongs to this icon even before layout gives it bounds.
        return unique(root, view -> config.refresh.equals(resource(view)) && clickable(view, root, false));
    }

    /** Locates an already-bound lock slot click view even when only the card header spinner is refreshing. */
    View slotClickTarget(ViewGroup root, String slotName) {
        if (root == null || slotName == null || slotName.isEmpty() || confirmationVisible(root)) return null;
        View slot = named(root, slotName);
        if (slot == null || slotLoading(slot)) return null;
        return unique(slot, view -> clickable(view, root, false));
    }

    boolean slotLoading(View root, String slotName) {
        return slotLoading(named(root, slotName));
    }

    boolean slotVisible(View root, String slotName) {
        return named(root, slotName) != null;
    }

    private boolean slotLoading(View slot) {
        BrandConfig.Slot model = slot == null ? null : config.slot(resource(slot));
        if (model == null || model.progress() == null || model.progress().isEmpty()) return false;
        if (named(slot, model.progress()) != null) return true;
        return !(slot instanceof ViewGroup) && slot.getParent() instanceof ViewGroup parent
                && parent.getId() == View.NO_ID && named(parent, model.progress()) != null;
    }

    private WidgetReadings.Energy energy(View root, String containerName, String barName) {
        // RemoteViews can replace the included progress bar inside the energy container.
        View container = named(root, containerName);
        if (container == null) container = named(root, barName);
        Map<Integer, WidgetReadings.Distance> distances = new LinkedHashMap<>();
        Map<Integer, Integer> percents = new LinkedHashMap<>();
        collectEnergyReadings(container, distances, percents);
        WidgetReadings.Distance distance = distances.size() == 1 ? distances.values().iterator().next()
                : new WidgetReadings.Distance("", "");
        View visibleBar = unique(container, view -> view instanceof ProgressBar && config.energyBars.contains(resource(view)));
        Integer barPercent = progressPercent(visibleBar);
        Integer textPercent = percents.size() == 1 ? percents.values().iterator().next() : null;
        Integer percent = config == BrandConfig.GEELY && textPercent != null ? textPercent
                : barPercent != null ? barPercent : textPercent;
        return new WidgetReadings.Energy(distance, percent);
    }

    private Integer firstProgressPercent(View root, List<String> names) {
        for (String name : names) {
            Integer percent = progressPercent(named(root, name));
            if (percent != null) return percent;
        }
        return null;
    }

    private Integer progressPercent(View view) {
        if (!(view instanceof ProgressBar bar) || bar.isIndeterminate()) return null;
        int minimum = bar.getMin();
        int maximum = bar.getMax();
        int progress = bar.getProgress();
        if (maximum <= minimum || progress < minimum || progress > maximum) return null;
        return (int) Math.round(100.0 * (progress - (long) minimum) / (maximum - (long) minimum));
    }

    private void collectEnergyReadings(
            View view,
            Map<Integer, WidgetReadings.Distance> distances,
            Map<Integer, Integer> percents) {
        if (view == null || view.getVisibility() != View.VISIBLE
                || (distances.size() > 1 && percents.size() > 1)) return;
        if (view instanceof TextView) {
            String unit = "";
            if (java.util.Objects.equals(config.energyValue, resource(view)) && view.getParent() instanceof ViewGroup row) {
                unit = text(unique(row, other -> other.getParent() == row && java.util.Objects.equals(config.energyUnit, resource(other))));
            }
            WidgetReadings.Distance candidate = new WidgetReadings.Distance(text(view), unit);
            Integer km = candidate.kilometers();
            if (km != null) distances.putIfAbsent(km, candidate);
            Integer pct = candidate.percent();
            if (pct != null) percents.putIfAbsent(pct, pct);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                collectEnergyReadings(group.getChildAt(i), distances, percents);
            }
        }
    }

    private WidgetReadings.Distance distance(View container, String number, String unit) {
        return new WidgetReadings.Distance(text(named(container, number)), text(named(container, unit)));
    }

    View settingsButton(ViewGroup root) {
        if (root == null || confirmationVisible(root)) return null;
        for (String settingName : config.settingsViews) {
            View candidate = unique(root, view -> settingName.equals(resource(view)) && clickable(view, root));
            if (candidate != null) return candidate;
        }
        return null;
    }

    List<Button> buttons(ViewGroup root, String providerVersion, boolean controlsReady, WidgetIcons icons) {
        List<Button> buttons = new ArrayList<>();
        if (confirmationVisible(root) || showsGuest(root)) return buttons;

        View settings = null;
        for (String settingName : config.settingsViews) {
            View candidate = unique(root, view -> settingName.equals(resource(view)) && clickable(view, root));
            if (candidate != null) {
                settings = candidate;
                break;
            }
        }
        if (settings != null) {
            buttons.add(new Button(settings, config.settings, "", bounds(root, settings), "配置", config.settings,
                    null, null));
        }
        View refresh = null;
        if (!loading(root)) {
            for (String refreshName : config.refreshViews) {
                View candidate = unique(root, view -> refreshName.equals(resource(view)) && clickable(view, root));
                if (candidate != null) {
                    refresh = candidate;
                    break;
                }
            }
            if (refresh == null && config.controls != null && config.controls.isIconButtons()) {
                List<String> timeCandidates = config.pack != null ? config.pack.times()
                        : (config.time != null ? List.of(config.time) : List.of());
                for (String timeName : timeCandidates) {
                    View candidate = unique(root, view -> timeName.equals(resource(view)) && clickable(view, root));
                    if (candidate != null) {
                        refresh = candidate;
                        break;
                    }
                }
            }
        }
        if (refresh != null) {
            buttons.add(new Button(refresh, config.refresh, "", bounds(root, refresh), "刷新车况", config.refresh,
                    null, null));
        }

        if (lynkIcons != null) {
            for (LynkSlotScan scan : lynkSlots(root, providerVersion)) {
                if (scan.button() != null) buttons.add(scan.button());
            }
            return buttons;
        }
        if (!controlsReady && config.slotMode == BrandConfig.SlotMode.DYNAMIC) return buttons;
        int lockIcons = 0;
        for (BrandConfig.Slot model : config.slotModels) {
            String slotName = model.container();
            View slot = named(root, slotName);
            if (slot == null || slotLoading(slot)) continue;
            View activeIcon = model.activeIcon().isEmpty() ? null : named(slot, model.activeIcon());
            View inactiveIcon = named(slot, model.icon());
            if (activeIcon != null && inactiveIcon != null) continue;
            boolean activeSlotView = activeIcon != null;
            View icon = activeSlotView ? activeIcon : inactiveIcon;
            if (!(icon instanceof ImageView image) || image.getDrawable() == null
                    || icon.getWidth() <= 0 || icon.getHeight() <= 0) continue;
            try {
                WidgetIcons.Match match = icons.identify(image, providerVersion, activeSlotView);
                if (config.controls != null) {
                    if (config.controls.isIconButtons()) {
                        if (match == null) continue;
                        View click = clickable(slot, root) ? slot : unique(slot, view -> clickable(view, root));
                        if (click == null && clickable(icon, root)) click = icon;
                        if (click == null) continue;
                        if (match.action() == CarAction.LOCK) lockIcons++;
                        String label = config.controls.actionLabels().getOrDefault(match.action(), match.action().label);
                        String identity = iconIdentity(root, providerVersion, slotName, match, activeSlotView);
                        String signature = image.getDrawable() instanceof BitmapDrawable
                                ? fingerprint(icon, identity) : textFingerprint(identity);
                        buttons.add(new Button(click, slotName, signature, bounds(root, click),
                                label, "", match, null, icon));
                        continue;
                    }
                    if (!clickable(slot, root)) continue;
                    String label = liLabel(slot, slotName);
                    match = LiAuto.match(config.controls.labels().get(label), label, match, text(named(root, config.motion)));
                    String identity = liIdentity(root, providerVersion, slotName);
                    buttons.add(new Button(slot, slotName, fingerprint(icon, identity), bounds(root, slot),
                            label, "", match, null, icon));
                    continue;
                }
                if (match != null && match.action() == CarAction.LOCK) lockIcons++;
                View click = unique(slot, view -> clickable(view, root));
                if (click == null) continue;
                String label = description(click);
                if (label.isEmpty()) label = description(icon);
                if (config == BrandConfig.GEELY && (match == null || match.action() == CarAction.WINDOW_VENT)) {
                    WidgetIcons.Match window = WidgetIcons.geelyWindow(label);
                    if (window != null) match = window;
                }
                String identity = providerVersion + "|" + slotName + "|" + resource(click) + "|" + label;
                String signature = config.ownerButtons != null && match != null
                        ? textFingerprint(identity + "|" + match.action().id + "|" + match.lockState()
                                + "|" + match.direction())
                        : fingerprint(icon, identity);
                buttons.add(new Button(click, slotName, signature, bounds(root, click), label, "",
                        match, null, icon));
            } catch (RuntimeException unsupportedDrawable) {
                // A failed icon render leaves this slot unavailable until its identity can be checked.
            }
        }
        // The unconfigured template uses the closed-lock image in every slot.
        if (lockIcons > 1) {
            buttons.removeIf(this::recognizedLock);
        }
        return buttons;
    }

    List<LynkSlotScan> lynkSlots(ViewGroup root, String version) {
        List<LynkSlotScan> scans = new ArrayList<>();
        boolean confirming = confirmationVisible(root);
        boolean loading = loading(root);
        for (BrandConfig.Slot model : config.slotModels) {
            scans.add(scanLynkSlot(root, model, version, confirming, loading));
        }
        return scans;
    }

    private LynkSlotScan scanLynkSlot(ViewGroup root, BrandConfig.Slot model, String version,
                                     boolean confirming, boolean loading) {
        String name = model.container();
        List<View> containers = all(root, view -> name.equals(resource(view)));
        List<View> visibleContainers = visible(containers, root);
        boolean isVisible = !visibleContainers.isEmpty();
        View slot = only(isVisible ? visibleContainers : containers);
        List<View> images = all(slot, view -> model.icon().equals(resource(view)) && view instanceof ImageView);
        List<View> visibleImages = visible(images, root);
        ImageView image = (ImageView) only(visibleImages.isEmpty() ? images : visibleImages);
        int width = image == null ? 0 : image.getWidth();
        int height = image == null ? 0 : image.getHeight();
        List<View> listeners = all(slot, view -> view.isClickable() && view.hasOnClickListeners());
        List<View> clicks = new ArrayList<>();
        for (View listener : listeners) if (clickable(listener, root)) clicks.add(listener);
        View click = only(clicks);
        String clickText = rawDescription(click);
        String imageText = rawDescription(image);
        String label = clickText.trim();
        String source = "click";
        if (label.isEmpty()) {
            label = imageText.trim();
            source = label.isEmpty() ? "none" : "image";
        }
        LynkWidgetIcons.Evidence evidence = lynkIcons.inspect(image, label, version == null ? "" : version);
        LynkNodes nodes = new LynkNodes(containers.size(), visibleContainers.size(), images.size(), visibleImages.size(),
                width, height, listeners.size(), clicks.size());
        LynkScanResult result = nodes.result(confirming, loading || slotLoading(slot), evidence.icon().status(), version != null);

        Button button = null;
        String render = "";
        String clickNode = click == null ? "" : resource(click);
        if (visibleImages.size() == 1 && width > 0 && height > 0 && image.getDrawable() != null) {
            try {
                byte[] pixels = renderPixels(image);
                render = fingerprint(pixels, "");
                if (result == LynkScanResult.SCANNED) {
                    String identity = version + "|" + name + "|" + clickNode + "|" + label;
                    button = new Button(click, name, fingerprint(pixels, identity), bounds(root, click), label, "",
                            null, evidence.kind(), image, evidence.lockAppearance(), evidence.toggleAppearance());
                }
            } catch (RuntimeException unsupportedDrawable) {
                if (result == LynkScanResult.SCANNED) result = LynkScanResult.RENDER_FAILED;
            }
        }
        return new LynkSlotScan(name, nodes, clickNode, source, clickText, imageText, evidence, render, result, button);
    }

    private static View only(List<View> views) {
        return views.size() == 1 ? views.get(0) : null;
    }

    private List<View> all(View root, Predicate<View> matches) {
        List<View> views = new ArrayList<>();
        collectAll(root, matches, views);
        return views;
    }

    private void collectAll(View view, Predicate<View> matches, List<View> views) {
        if (view == null) return;
        if (matches.test(view)) views.add(view);
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collectAll(group.getChildAt(i), matches, views);
        }
    }

    private static List<View> visible(List<View> views, View root) {
        List<View> visible = new ArrayList<>();
        for (View view : views) {
            for (View node = view; node != null && node.getVisibility() == View.VISIBLE; ) {
                if (node == root) {
                    visible.add(view);
                    break;
                }
                node = node.getParent() instanceof View parent ? parent : null;
            }
        }
        return visible;
    }

    Map<String, String> lynkReadingTexts(View root) {
        Map<String, String> result = new LinkedHashMap<>();
        List<View> fields = new ArrayList<>();
        for (String name : List.of(config.time, config.motion, config.mileage)) {
            fields.addAll(all(named(root, name), view -> view instanceof TextView));
        }
        for (String name : List.of(config.electric, config.oil)) {
            fields.addAll(all(named(root, name), view -> view instanceof TextView || view instanceof ProgressBar));
        }
        for (View view : visible(fields, root)) {
            if (view instanceof TextView text && text.getText() != null) {
                result.put(resource(view), text.getText().toString());
            } else if (view instanceof ProgressBar bar) {
                result.put(resource(view), bar.isIndeterminate() ? "indeterminate"
                        : bar.getProgress() + " [" + bar.getMin() + ", " + bar.getMax() + "]");
            }
        }
        return result;
    }

    private boolean recognizedLock(Button button) {
        return button.match() != null && button.match().action() == CarAction.LOCK;
    }

    String liVehicle(View root) {
        return text(named(root, config.mileageValue));
    }

    private String liLabel(View slot, String name) {
        return text(named(slot, config.controls.slotLabels().get(name)));
    }

    private String liIdentity(View root, String version, String slot) {
        StringBuilder others = new StringBuilder();
        for (String name : config.slots) {
            if (!name.equals(slot)) others.append('|').append(liLabel(named(root, name), name));
        }
        return version + "|" + slot + others + "|" + text(named(root, config.mileageValue))
                + "|" + text(named(root, config.time)) + "|" + text(named(root, config.motion));
    }

    private String iconIdentity(View root, String version, String slot, WidgetIcons.Match match, boolean activeSlotView) {
        String extra = config.pack == null ? ""
                : "|" + text(named(root, config.pack.total()))
                + "|" + text(named(root, config.pack.electric()))
                + "|" + text(named(root, config.pack.battery()))
                + "|" + text(named(root, config.pack.fuel()))
                + "|" + text(named(root, config.pack.fuelPercentField()))
                + "|" + firstVisibleText(root, config.pack.charges())
                + "|" + firstVisibleText(root, config.pack.times());
        return version + "|" + slot + (activeSlotView ? "|on|" : "|") + match.action().id + "|" + match.lockState() + "|"
                + (match.direction() == null ? "" : match.direction().id)
                + "|" + text(named(root, config.mileageValue)) + "|" + text(named(root, config.time))
                + "|" + text(named(root, config.motion)) + extra;
    }

    boolean liPrompt(View root, String slot) {
        return config.controls.prompt().equals(liLabel(named(root, slot), slot));
    }

    boolean confirmLi(ViewGroup root, BrandAdapter.Target target, String version) {
        if (config.controls == null || !config.controls.isLiAuto()) return false;
        View slot = named(root, target.slot());
        View icon = named(slot, config.slot(target.slot()).icon());
        return !showsGuest(root) && liPrompt(root, target.slot())
                && config.slots.stream().filter(s -> liPrompt(root, s)).count() == 1
                && icon != null && icon.getWidth() > 0 && icon.getHeight() > 0
                && target.fingerprint().equals(fingerprint(icon, liIdentity(root, version, target.slot())))
                && clickable(slot, root) && slot.performClick();
    }

    boolean confirmationVisible(View root) {
        if (config.controls != null) {
            if (!config.controls.isLiAuto()) return false;
            return config.slots.stream().anyMatch(s -> liPrompt(root, s));
        }
        return named(root, config.confirm) != null;
    }

    boolean showsGuest(View root) {
        if (config.ownerButtons != null)
            return named(root, config.pack.login()) != null || named(root, config.pack.owner().panel()) == null;
        if (config.controls != null) {
            boolean loginVisible = named(root, config.pack.login()) != null
                    || config.pack.noCars().stream().anyMatch(name -> named(root, name) != null)
                    || ("widget_trad_car_4x2".equals(config.pack.layout()) && named(root, "layout_no_car") != null);
            if (!loginVisible && loading(root) && named(root, config.mileage) == null) return false;
            String vehicle = config.mileageValue.isEmpty() ? "owner" : text(named(root, config.mileageValue));
            return !LiAuto.available(loginVisible, named(root, config.mileage) != null,
                    vehicle, text(named(root, config.motion)));
        }
        return config == BrandConfig.ZEEKR
                && (named(root, "fl_visitor") != null || named(root, config.mileage) == null);
    }


    ImageView vehicleImage(ViewGroup root) {
        if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0) return null;
        if (config == BrandConfig.ZEEKR) {
            View car = named(root, "iv_vehicle_image");
            return car instanceof ImageView image && image.getDrawable() != null ? image : null;
        }
        if (config == BrandConfig.LYNKCO) {
            View car = named(root, "car_img");
            return car instanceof ImageView image && image.getDrawable() != null ? image : null;
        }
        List<ImageView> candidates = new ArrayList<>();
        collectVehicleImages(root, candidates);
        ImageView best = null;
        int bestScore = -1;
        for (ImageView candidate : candidates) {
            int w = candidate.getWidth();
            int h = candidate.getHeight();
            if (w < 48 || h < 24) continue;
            if (w >= root.getWidth() * 0.92f && h >= root.getHeight() * 0.85f) continue;
            if (w <= h * 1.15f && w < root.getWidth() * 0.25f) continue;
            String name = resource(candidate).toLowerCase(java.util.Locale.ROOT);
            if (name.contains("placeholder") || "img_reload".equals(name) || name.endsWith("bg") || name.startsWith("bg_")) continue;
            if ("ivwidgetbigcar".equals(name) && named(root, "tvWidgetBigFail") != null) continue;
            int bonus = (name.contains("car") || name.contains("vehicle") || name.contains("model")) ? 100_000 : 0;
            int score = bonus + w * h;
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    private void collectVehicleImages(View view, List<ImageView> out) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        String entry = resource(view);
        if (config.slots.contains(entry) || java.util.Arrays.asList(config.electric, config.oil, config.alarm,
                config.external() ? null : config.mileage, config.confirm, config.settings, config.refresh).contains(entry)) return;
        if (view instanceof ImageView image) {
            if (image.getDrawable() != null && image.getWidth() > 0 && image.getHeight() > 0) {
                out.add(image);
            }
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collectVehicleImages(group.getChildAt(i), out);
        }
    }

    OfficialConfirmation confirmation(ViewGroup root) {
        View panel = named(root, config.confirm);
        View accept = named(panel, config.accept);
        View cancel = named(panel, config.cancel);
        String title = text(named(panel, config.confirmTitle));
        if (title.isEmpty() || !clickable(accept, root) || !clickable(cancel, root)) return null;
        return new OfficialConfirmation(accept, cancel, title);
    }

    private boolean clickable(View view, View root) {
        return clickable(view, root, true);
    }

    private boolean clickable(View view, View root, boolean requireBounds) {
        if (view == null || !view.isClickable() || !view.hasOnClickListeners()) return false;
        for (View current = view; current != null; ) {
            if (!current.isEnabled() || current.getVisibility() != View.VISIBLE
                    || requireBounds && (current.getWidth() <= 0 || current.getHeight() <= 0)) return false;
            if (current == root) return true;
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    private String description(View view) {
        return rawDescription(view).trim();
    }

    private String rawDescription(View view) {
        if (view == null) return "";
        CharSequence label = view.getContentDescription();
        return label == null ? "" : label.toString();
    }

    private String firstVisibleText(View root, List<String> names) {
        for (String name : names) {
            String value = text(named(root, name));
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private String text(View view) {
        return view instanceof TextView text ? text.getText().toString().trim() : "";
    }

    private View named(View root, String name) {
        return name == null ? null : unique(root, view -> name.equals(resource(view)));
    }

    private View unique(View root, Predicate<View> matches) {
        List<View> found = new ArrayList<>(2);
        collect(root, matches, found);
        return found.size() == 1 ? found.get(0) : null;
    }

    private void collect(View view, Predicate<View> matches, List<View> found) {
        if (view == null || view.getVisibility() != View.VISIBLE || found.size() >= 2) return;
        if (matches.test(view)) found.add(view);
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), matches, found);
        }
    }

    private Rect bounds(ViewGroup root, View view) {
        Rect rect = new Rect(0, 0, view.getWidth(), view.getHeight());
        root.offsetDescendantRectToMyCoords(view, rect);
        return rect;
    }

    private String resource(View view) {
        if (view.getId() == View.NO_ID) return "";
        try {
            return view.getResources().getResourceEntryName(view.getId());
        } catch (Resources.NotFoundException invalid) {
            return "";
        }
    }

    private String fingerprint(View view, String descriptor) {
        return fingerprint(renderPixels(view), descriptor);
    }

    // Owner buttons are vector drawables whose raster cache can change between resolves.
    // Use their verified semantic identity so an unchanged card keeps the same target.
    private String textFingerprint(String identity) {
        return fingerprint(identity.getBytes(StandardCharsets.UTF_8), "");
    }

    private byte[] renderPixels(View view) {
        Bitmap image = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(image);
            canvas.scale(48f / view.getWidth(), 48f / view.getHeight());
            view.draw(canvas);
            ByteBuffer pixels = ByteBuffer.allocate(image.getByteCount());
            image.copyPixelsToBuffer(pixels);
            return pixels.array();
        } finally {
            image.recycle();
        }
    }

    private String fingerprint(byte[] pixels, String descriptor) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(descriptor.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest(pixels));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
