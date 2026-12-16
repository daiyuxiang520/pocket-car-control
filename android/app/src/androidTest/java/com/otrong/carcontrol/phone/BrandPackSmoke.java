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
        views.setTextViewText(node.applyAsInt(pack.time()), LocalDateTime.now().minusMinutes(3)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)));
        card.view.updateAppWidget(views);
        var reading = host.read();
        if (!Integer.valueOf(123).equals(reading.electricKm()) || !Integer.valueOf(456).equals(reading.fuelKm())
                || !Integer.valueOf(71).equals(reading.electricPercent()) || !host.resolve().isEmpty()) {
            throw new AssertionError("Unexpected phone status " + reading);
        }
        var withState = GarageApp.class.getDeclaredMethod("withState", JSONObject.class, Boolean.class);
        withState.setAccessible(true);
        var reply = (JSONObject) withState.invoke(app, BandMessage.reply("fixture", "ready", ""), null);
        if (!pack.id().equals(reply.getString("brand")) || !pack.name().equals(reply.getString("brandName"))
                || reply.getJSONArray("mapped").length() != 0 || reply.getJSONArray("available").length() != 0
                || reply.getJSONObject("vehicle").getInt("electricPercent") != 71) throw new AssertionError(reply);

        views.setViewVisibility(node.applyAsInt(pack.login()), View.VISIBLE);
        views.setTextViewText(node.applyAsInt(pack.vehicleName()), "");
        card.view.updateAppWidget(views);
        if (!VehicleStatus.EMPTY.equals(host.read())) throw new AssertionError("Guest retained previous reading");
        return "PASS signature, official layout, phone status, read-only wire, guest invalidation\nWIRE="
                + Base64.getEncoder().encodeToString(reply.toString().getBytes(StandardCharsets.UTF_8));
    }
}
