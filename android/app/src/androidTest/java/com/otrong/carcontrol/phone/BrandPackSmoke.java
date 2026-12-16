package com.otrong.carcontrol.phone;

import android.annotation.SuppressLint;
import android.app.Instrumentation;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;

/** Requires the signed trial pack and a system-authorized official widget on a test install. */
@SuppressLint("DiscouragedApi")
final class BrandPackSmoke {
    static String exercise(Instrumentation runner) throws Exception {
        var app = (GarageApp) runner.getTargetContext().getApplicationContext();
        var pack = app.brand.pack;
        var host = app.widgets;
        host.setListening(true);
        var card = host.primary();
        if (pack == null || card == null || !host.probe()) throw new AssertionError("Bind the official widget first");

        var file = new java.io.File(app.getFilesDir(), "brand-packs/" + pack.id() + ".json");
        byte[] envelope = Files.readAllBytes(file.toPath());
        if (app.importBrandPack(new ByteArrayInputStream(envelope)) != app.brand)
            throw new AssertionError("Signed pack did not survive reload");
        var tampered = new JSONObject(new String(envelope, StandardCharsets.UTF_8)).put("payload", "e30=");
        try {
            app.importBrandPack(new ByteArrayInputStream(tampered.toString().getBytes(StandardCharsets.UTF_8)));
            throw new AssertionError("Accepted unsigned payload");
        } catch (IOException expected) {
            if (!new BrandPackStore(app).installed().contains(pack)) throw new AssertionError("Pack replaced");
        }

        if (pack.owner() != null) return exerciseOwner(app, pack, card);
        if (pack.controls() == null) {
            var updateFile = new java.io.File(app.getFilesDir(), "lixiang-v2.brandpack");
            try (var update = Files.newInputStream(updateFile.toPath())) {
                app.selectBrand(app.importBrandPack(update));
            }
            var upgraded = app.widgets.primary();
            if (upgraded == null || upgraded.id != card.id || app.isArmed() || app.brand.readOnly())
                throw new AssertionError("Upgrade lost binding or auto-authorized controls");
            return "PASS v1 to v2 upgrade preserved system widget ID " + upgraded.id + "\n" + exercise(runner);
        }

        var res = app.getPackageManager().getResourcesForApplication(pack.packageName());
        var views = new RemoteViews(pack.packageName(), res.getIdentifier(pack.layout(), "layout", pack.packageName()));
        java.util.function.ToIntFunction<String> node = name -> {
            int id = res.getIdentifier(name, "id", pack.packageName());
            if (id == 0) throw new AssertionError("Unknown widget field " + name);
            return id;
        };
        views.setViewVisibility(node.applyAsInt(pack.login()), View.GONE);
        views.setViewVisibility(node.applyAsInt("ll_widget_car"), View.VISIBLE);
        views.setTextViewText(node.applyAsInt(pack.vehicleName()), "试验车辆");
        views.setTextViewText(node.applyAsInt(pack.electric()), "123 km");
        views.setTextViewText(node.applyAsInt(pack.fuel()), "456 km");
        views.setViewVisibility(node.applyAsInt(pack.battery()), View.VISIBLE);
        views.setTextViewText(node.applyAsInt(pack.battery()), "71%");
        views.setTextViewText(node.applyAsInt(pack.motion()), "驻车");
        var formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        var slot = pack.controls().slots().get(0);
        views.setViewVisibility(node.applyAsInt(slot.container()), View.VISIBLE);
        views.setViewVisibility(node.applyAsInt(slot.icon()), View.VISIBLE);
        String label = pack.controls().slotLabels().get(slot.container());
        views.setTextViewText(node.applyAsInt(label), "授权驾驶");
        int image = res.getIdentifier("ic_widget_control_remote_off", "mipmap", pack.packageName());
        if (image == 0) image = res.getIdentifier("ic_widget_control_remote_off", "drawable", pack.packageName());
        if (image == 0) throw new AssertionError("Missing official icon");
        views.setImageViewResource(node.applyAsInt(slot.icon()), image);
        views.setViewVisibility(node.applyAsInt(pack.controls().refresh()), View.VISIBLE);
        views.setTextViewText(node.applyAsInt(pack.motion()), "授权驾驶已关闭");
        views.setTextViewText(node.applyAsInt(pack.time()), LocalDateTime.now().minusSeconds(30).format(formatter));
        card.view.updateAppWidget(views);
        var reading = host.read();
        var clicks = new int[1];
        var refreshes = new int[1];
        var prompt = new String[]{pack.controls().prompt()};
        var bindClicks = new Runnable() {
            @Override public void run() {
                card.view.findViewById(node.applyAsInt(slot.container())).setOnClickListener(view -> {
                    clicks[0]++;
                    views.setTextViewText(node.applyAsInt(label), clicks[0] % 2 == 1 ? prompt[0] : "授权驾驶");
                    card.view.updateAppWidget(views);
                    run();
                });
                card.view.findViewById(node.applyAsInt(pack.controls().refresh())).setOnClickListener(view -> {
                    refreshes[0]++;
                });
            }
        };
        bindClicks.run();
        Runnable publishRefresh = () -> {
            bindClicks.run();
            views.setTextViewText(node.applyAsInt(pack.time()), LocalDateTime.now()
                    .minusSeconds(29 - refreshes[0]).format(formatter));
            card.view.updateAppWidget(views);
            bindClicks.run();
        };
        var control = host.resolve().get(CarAction.LI_REMOTE);
        if (!Integer.valueOf(123).equals(reading.electricKm()) || !Integer.valueOf(456).equals(reading.fuelKm())
                || !Integer.valueOf(71).equals(reading.electricPercent()) || control == null || !control.ready() || control.target().direction() != ControlDirection.OPEN) {
            throw new AssertionError("Unexpected phone status " + reading);
        }
        app.arm();
        var visible = GarageApp.class.getDeclaredField("screenVisible");
        visible.setAccessible(true);
        visible.setBoolean(app, true);
        var result = new String[1];
        app.actions.confirmLiOnPhone(app.brand, CarAction.LI_REMOTE, control, () -> true, (state, note) -> result[0] = state);
        if (refreshes[0] != 1) throw new AssertionError("Phone did not refresh: " + result[0]);
        publishRefresh.run();
        if (clicks[0] != 1 || result[0] != null) throw new AssertionError("Phone did not wait for official prompt: " + result[0]);
        app.actions.onWidgetChange(card.id);
        app.actions.onWidgetChange(card.id);
        if (clicks[0] != 2 || !"dispatched".equals(result[0])) throw new AssertionError("Phone did not complete exactly once");

        var session = new WearTransport.Session(ModuleRegistry.Wear.SPP, "fixture", 8293);
        var service = GarageApp.class.getDeclaredField("serviceRunning");
        service.setAccessible(true);
        service.setBoolean(app, true);
        var devicesField = WearLink.class.getDeclaredField("sessions");
        devicesField.setAccessible(true);
        @SuppressWarnings("unchecked")
        var devices = (java.util.Map<Object, WearTransport.Session>) devicesField.get(app.link);
        var deviceConstructor = Class.forName(WearLink.class.getName() + "$Device")
                .getDeclaredConstructor(ModuleRegistry.Wear.class, String.class);
        deviceConstructor.setAccessible(true);
        Object device = deviceConstructor.newInstance(session.transport(), session.node());
        devices.put(device, session);
        try {
            var prepare = new BandMessage("fixture-prepare", "prepare", CarAction.LI_REMOTE, "", ControlDirection.OPEN,
                    "", -1, pack.id());
            var wrong = new BandMessage("fixture-wrong", "prepare", CarAction.LI_REMOTE, "", ControlDirection.CLOSE,
                    "", -1, pack.id());
            app.actions.prepare(session, wrong);
            publishRefresh.run();
            var coordinator = app.actions.confirmations;
            var tokens = ConfirmationCoordinator.class.getDeclaredField("wearable");
            tokens.setAccessible(true);
            if (currentToken(tokens.get(coordinator), session) != null)
                throw new AssertionError("Issued confirmation for the wrong direction");
            app.actions.prepare(session, prepare);
            publishRefresh.run();
            String token = currentToken(tokens.get(coordinator), session);
            if (token == null) throw new AssertionError("Wear prepare did not issue confirmation");
            var execute = new BandMessage("fixture-execute", "execute", CarAction.LI_REMOTE, token, null);
            app.actions.execute(session, execute);
            app.actions.execute(session, execute);
            if (clicks[0] != 3) throw new AssertionError("Wear execute did not wait for official prompt");
            app.actions.onWidgetChange(card.id);
            app.actions.execute(session, execute);
            if (clicks[0] != 4) throw new AssertionError("Wear execute repeated or failed to confirm");
        } finally {
            devices.remove(device);
        }
        app.setVoiceEnabled(true);
        app.setVoiceListenerConnected(true);
        long now = System.currentTimeMillis();
        String code = app.brand.namespace + ":LI_REMOTE";
        var notice = new VoiceAdapter.Notice(MiHomeVoice.PACKAGE, "fixture-cancel", now, code, null, null);
        if (!app.onVoiceNotification(notice)) throw new AssertionError("Mi Home notification rejected");
        var pending = app.actions.confirmations.pendingMiHome();
        if (pending == null || clicks[0] != 4) throw new AssertionError("Mi Home must wait for confirmation");
        app.actions.respondToVoiceConfirmation(pending, false, () -> true);
        app.actions.respondToVoiceConfirmation(pending, true, () -> true);
        if (clicks[0] != 4 || app.actions.confirmations.pendingMiHome() != null)
            throw new AssertionError("Cancelled Mi Home request remained executable");
        var proposal = new MiHomeVoice().parse(app.brand, notice);
        app.actions.onVoiceProposal(new VoiceIngress.Accepted("fixture-accept", proposal));
        pending = app.actions.confirmations.pendingMiHome();
        if (pending == null || !pending.title().contains("授权驾驶")) throw new AssertionError("Mi Home confirmation absent");
        app.actions.respondToVoiceConfirmation(pending, true, () -> true);
        publishRefresh.run();
        if (clicks[0] != 5) throw new AssertionError("Mi Home failed to wait for the official prompt");
        app.actions.onWidgetChange(card.id);
        if (clicks[0] != 6) throw new AssertionError("Mi Home did not perform the second click");

        app.setOppoEnabled(true);
        var oppo = new OppoVoiceAdapter().parse(app.brand, new VoiceAdapter.Notice(OppoVoiceAdapter.PACKAGE,
                "fixture-oppo", System.currentTimeMillis(), app.brand.namespace + ":OPEN_CONFIRMATION", null, null));
        if (!app.actions.onVoiceProposal(new VoiceIngress.Accepted("fixture-oppo", oppo))
                || app.actions.confirmations.pendingOppoPage() == null || clicks[0] != 6)
            throw new AssertionError("OPPO should request a page without dispatching a control");
        app.actions.confirmations.acknowledgeOppoPage(app.actions.confirmations.pendingOppoPage());
        if (app.actions.confirmations.pendingOppoPage() != null) throw new AssertionError("OPPO page was replayable");

        int lockIcon = res.getIdentifier("ic_widget_lock", "mipmap", pack.packageName());
        if (lockIcon == 0) lockIcon = res.getIdentifier("ic_widget_lock", "drawable", pack.packageName());
        if (lockIcon == 0) throw new AssertionError("Missing official lock icon");
        views.setImageViewResource(node.applyAsInt(slot.icon()), lockIcon);
        views.setTextViewText(node.applyAsInt(label), "车锁");
        views.setTextViewText(node.applyAsInt(pack.motion()), "已锁车");
        card.view.updateAppWidget(views);
        bindClicks.run();
        if (QuickTiles.componentFor(app, CarAction.LOCK) == null) throw new AssertionError("Missing system tile");
        app.setQuickTilesEnabled(true);
        var tile = new QuickSettingsTilePolicy.Request(CarAction.LOCK, host.resolve().get(CarAction.LOCK).target(),
                android.os.SystemClock.elapsedRealtime());
        var direct = app.actions.executeQuickTileControl(CarAction.LOCK, tile);
        if (!"blocked".equals(direct.state()) || clicks[0] != 6) throw new AssertionError("Tile bypassed confirmation");
        result[0] = null;
        app.actions.confirmLiTile(app.brand, CarAction.LOCK, tile, (state, note) -> result[0] = state);
        publishRefresh.run();
        if (clicks[0] != 7 || result[0] != null) throw new AssertionError("Tile did not wait for the official prompt: " + result[0]);
        app.actions.onWidgetChange(card.id);
        if (clicks[0] != 8 || !"dispatched".equals(result[0])) throw new AssertionError("Tile did not complete exactly once");
        app.actions.confirmLiTile(app.brand, CarAction.LOCK, tile, (state, note) -> result[0] = state);
        if (clicks[0] != 8 || !"blocked".equals(result[0])) throw new AssertionError("Tile request was replayable");
        app.setQuickTilesEnabled(false);
        views.setImageViewResource(node.applyAsInt(slot.icon()), image);
        views.setTextViewText(node.applyAsInt(pack.motion()), "授权驾驶已关闭");
        views.setTextViewText(node.applyAsInt(label), "授权驾驶");
        card.view.updateAppWidget(views);
        app.setOppoEnabled(false);
        app.setVoiceEnabled(false);

        var withState = GarageApp.class.getDeclaredMethod("withState", JSONObject.class, Boolean.class);
        withState.setAccessible(true);
        var reply = (JSONObject) withState.invoke(app, BandMessage.reply("fixture", "ready", ""), null);
        if (!pack.id().equals(reply.getString("brand")) || !pack.name().equals(reply.getString("brandName"))
                || !reply.getBoolean("brandControls") || !"li_remote".equals(reply.getJSONArray("mapped").getString(0))
                || !"li_remote".equals(reply.getJSONArray("available").getString(0))
                || reply.getJSONObject("vehicle").getInt("electricPercent") != 71) throw new AssertionError(reply);

        views.setViewVisibility(node.applyAsInt(pack.login()), View.VISIBLE);
        views.setTextViewText(node.applyAsInt(pack.vehicleName()), "");
        card.view.updateAppWidget(views);
        if (!VehicleStatus.EMPTY.equals(host.read())) throw new AssertionError("Guest retained previous reading");
        service.setBoolean(app, false);
        visible.setBoolean(app, false);
        app.disarm();
        return "PASS signature, official layout, phone and wear two-click controls, direction and replay protection, guest invalidation\nPASS Mi Home confirmation and cancel, OPPO page-only proposal, tile confirmation and replay protection\nWIRE="
                + Base64.getEncoder().encodeToString(reply.toString().getBytes(StandardCharsets.UTF_8));
    }
    private static String exerciseOwner(GarageApp app, BrandPack pack, GalaxyWidgets.Card card) throws Exception {
        var res = app.getPackageManager().getResourcesForApplication(pack.packageName());
        var time = java.time.LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT));
        for (String prefix : java.util.List.of("", "night_", "follow_system_")) {
            var views = new RemoteViews(pack.packageName(), res.getIdentifier(prefix + pack.layout(), "layout", pack.packageName()));
            java.util.function.ToIntFunction<String> id = name -> res.getIdentifier(name, "id", pack.packageName());
            views.setViewVisibility(id.applyAsInt(pack.login()), View.GONE);
            views.setViewVisibility(id.applyAsInt(pack.owner().panel()), View.VISIBLE);
            views.setViewVisibility(id.applyAsInt(pack.owner().loading()), View.GONE);
            views.setTextViewText(id.applyAsInt(pack.time()), time);
            views.setTextViewText(id.applyAsInt(pack.electric()), "119");
            views.setTextViewText(id.applyAsInt(pack.owner().electricUnit()), "km");
            views.setTextViewText(id.applyAsInt(pack.fuel()), "129");
            views.setTextViewText(id.applyAsInt(pack.owner().fuelUnit()), "km");
            views.setViewVisibility(id.applyAsInt("pbWidgetBattery"), View.VISIBLE);
            views.setViewVisibility(id.applyAsInt("pbWidgetBatteryLow"), View.GONE);
            views.setViewVisibility(id.applyAsInt("pbWidgetBatteryV2G"), View.GONE);
            views.setProgressBar(id.applyAsInt("pbWidgetBattery"), 100, 64, false);
            card.view.updateAppWidget(views);
            var reading = app.widgets.read();
            if (!Integer.valueOf(119).equals(reading.electricKm()) || !Integer.valueOf(129).equals(reading.fuelKm())
                    || !Integer.valueOf(64).equals(reading.electricPercent()))
                throw new AssertionError(prefix + " cannot read " + reading);
            app.arm();
            if (app.isArmed() || !app.widgets.resolve().isEmpty()) throw new AssertionError("Read-only controls were enabled");
            var withState = GarageApp.class.getDeclaredMethod("withState", JSONObject.class, Boolean.class);
            withState.setAccessible(true);
            var reply = (JSONObject) withState.invoke(app, BandMessage.reply("fixture", "ready", ""), null);
            if (!pack.id().equals(reply.getString("brand")) || reply.getBoolean("brandControls")
                    || reply.getJSONArray("available").length() != 0 || reply.getJSONArray("mapped").length() != 0
                    || reply.getJSONObject("vehicle").getInt("electricPercent") != 64) throw new AssertionError(reply);
            views.setViewVisibility(id.applyAsInt(pack.login()), View.VISIBLE);
            views.setViewVisibility(id.applyAsInt(pack.owner().panel()), View.GONE);
            card.view.updateAppWidget(views);
            if (!VehicleStatus.EMPTY.equals(app.widgets.read())) throw new AssertionError("Guest retained status");
        }
        return "PASS " + pack.id() + " signed pack, three official layouts, range, battery, guest reset and read-only wearable reply";
    }

    private static String currentToken(Object tracker, WearTransport.Session session) throws Exception {
        var lookup = tracker.getClass().getDeclaredField("pending");
        lookup.setAccessible(true);
        var pending = ((java.util.Map<?, ?>) lookup.get(tracker)).get(session.confirmationKey());
        if (pending == null) return null;
        var token = pending.getClass().getDeclaredMethod("token");
        token.setAccessible(true);
        return (String) token.invoke(pending);
    }
}
