package com.otrong.carcontrol.watch;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.ImageView;

import com.otrong.carcontrol.appearance.OnlineTheme.Asset;
import com.otrong.carcontrol.appearance.ThemeArtwork;
import com.otrong.carcontrol.appearance.ThemeConfig;
import com.otrong.carcontrol.appearance.ThemeFiles;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.FutureTask;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Replays the installed phone's real reply frames through the installed Watch client. */
public final class WatchThemeInstrumentation extends Instrumentation {
    private String brandPackWire;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        brandPackWire = arguments == null ? null : arguments.getString("brandPackWire");
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            if (brandPackWire != null) {
                result.putString("stream", "\n" + replayBrandPack() + "\n");
                finish(Activity.RESULT_OK, result);
                return;
            }
            var context = getTargetContext();
            var input = new File(context.getFilesDir(), "theme-qa-wire.json");
            var fixture = new JSONObject(new String(Files.readAllBytes(input.toPath()), StandardCharsets.UTF_8));
            var selected = ThemeConfig.fromJson(fixture.getJSONObject("theme"));
            var transfer = new WatchThemeTransfer(context);
            if (selected == null || selected.online() == null) throw new AssertionError("No online theme");
            if (transfer.ready(selected.online())) throw new AssertionError("Expected this theme to be new");
            String selection = "00000000-0000-0000-0000-000000000001";
            String retry = "00000000-0000-0000-0000-000000000002";
            transfer.offer(selected, selection);
            ThemeConfig applied = null;
            for (Asset role : new Asset[]{Asset.WATCH_DAY, Asset.WATCH_NIGHT}) {
                var frames = fixture.getJSONObject("assets").getJSONArray(role.key());
                for (int index = 0; index < frames.length(); index++) {
                    if (role == Asset.WATCH_DAY && index == 1) {
                        if (!transfer.retryChunk()) throw new AssertionError("Transient failure exhausted retries");
                        transfer.offer(selected, selection);
                    }
                    if (role == Asset.WATCH_NIGHT && index == 0) {
                        if (!transfer.retryChunk() || !transfer.retryChunk() || transfer.retryChunk()) {
                            throw new AssertionError("Unexpected chunk retry budget");
                        }
                        transfer.offer(selected, selection);
                        if (transfer.pending() || !transfer.failedFor(selected.online(), selection)) {
                            throw new AssertionError("Same selection restarted after terminal failure");
                        }
                        transfer.offer(selected, retry);
                    }
                    JSONObject request = transfer.request("qa_test");
                    if (!request.getString("role").equals(role.key()) || request.getInt("index") != index) {
                        throw new AssertionError("Watch requested the wrong asset");
                    }
                    applied = transfer.accept(frames.getJSONObject(index));
                    if (role == Asset.WATCH_DAY && applied != null) {
                        throw new AssertionError("Watch applied a partial theme");
                    }
                }
            }
            if (!selected.equals(applied) || !new WatchThemeTransfer(context).ready(selected.online())) {
                throw new AssertionError("Watch did not persist both images");
            }
            var render = new FutureTask<Boolean>(() -> {
                var background = new ImageView(context);
                return ThemeArtwork.show(background, ThemeFiles.asset(context, selected.online(), Asset.WATCH_DAY), Color.TRANSPARENT, 2)
                        && ThemeArtwork.show(background, ThemeFiles.asset(context, selected.online(), Asset.WATCH_NIGHT), Color.TRANSPARENT, 2);
            });
            runOnMainSync(render);
            if (!render.get()) throw new AssertionError("Watch did not render the cached day/night images");
            result.putString("stream", "\nPASS Watch resume, bounded retries, persistent cache and day/night rendering for "
                    + selected.online().id() + "\n");
            finish(Activity.RESULT_OK, result);
        } catch (Exception | AssertionError failure) {
            result.putString("stream", "\nFAIL " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private String replayBrandPack() throws Exception {
        var reply = new JSONObject(new String(Base64.getDecoder().decode(brandPackWire), StandardCharsets.UTF_8));
        var activity = startActivitySync(new Intent(getTargetContext(), WatchActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        var check = new FutureTask<String>(() -> {
            try {
                Class<?> type = WatchActivity.class;
                Class<?> requestType = Class.forName(type.getName() + "$PendingRequest");
                var constructor = requestType.getDeclaredConstructor(String.class, String.class, String.class, String.class, String.class);
                constructor.setAccessible(true);
                var request = constructor.newInstance(reply.getString("id"), "status", null, null, null);
                var handler = type.getDeclaredMethod("handleReply", requestType, JSONObject.class);
                handler.setAccessible(true);
                handler.invoke(activity, request, reply);
                var snapshot = new JSONObject((String) readField(activity, "storedSnapshot"));
String brand = reply.optString("brand");
                if (!snapshot.getString("brand").equals(brand) || !snapshot.getString("brandName").equals(reply.optString("brandName"))
                        || snapshot.getInt("electricKm") != reply.getJSONObject("vehicle").optInt("electricKm")
                        || snapshot.getInt("fuelKm") != reply.getJSONObject("vehicle").optInt("fuelKm")
                        || snapshot.getInt("electricPercent") != reply.getJSONObject("vehicle").optInt("electricPercent")) {
                    throw new AssertionError(snapshot);
                }
                List<String> mapped = WatchProtocol.knownActions(reply.optJSONArray("mapped"));
                List<String> available = WatchProtocol.knownActions(reply.optJSONArray("available"));
                available.removeIf(action -> !mapped.contains(action));
                List<String> reportedMapped = stringList(readField(activity, "mapped"));
                List<String> reportedAvailable = stringList(readField(activity, "available"));
                if (!reportedMapped.equals(mapped) || !reportedAvailable.equals(available)) {
                    throw new AssertionError("brand=" + brand + " mapped=" + reportedMapped
                            + " available=" + reportedAvailable + " replyMapped=" + mapped + " replyAvailable=" + available);
                }
                if ("LIXIANG".equals(brand)) {
                    if (!mapped.contains("li_remote")) throw new AssertionError("LIXIANG reply lacks li_remote: " + reply);
                } else if ("DEEPAL".equals(brand)) {
                    List<String> expected = List.of("lock", "climate", "find", "window_toggle");
                    if (!mapped.containsAll(expected) || !available.containsAll(expected)) {
                        throw new AssertionError("DEEPAL reply lacks four controls: " + reply);
                    }
                } else if ("CHANGAN".equals(brand)) {
                    List<String> expected = List.of("lock", "unlock", "climate_toggle", "find");
                    if (!mapped.containsAll(expected) || !available.containsAll(expected)) {
                        throw new AssertionError("CHANGAN reply lacks four controls: " + reply);
                    }
                } else {
                    throw new AssertionError("Unexpected brand " + brand);
                }
                return "PASS installed Watch Activity received " + brand + " vehicle status and its mapped controls from the phone reply";
            } finally {
                activity.finish();
            }
        });
        runOnMainSync(check);
        return check.get();
    }

    private static Object readField(Activity activity, String name) throws ReflectiveOperationException {
        var field = WatchActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(activity);
    }

    private static List<String> stringList(Object value) {
        return ((List<?>) value).stream().map(String::valueOf).collect(java.util.stream.Collectors.toList());
    }
}
