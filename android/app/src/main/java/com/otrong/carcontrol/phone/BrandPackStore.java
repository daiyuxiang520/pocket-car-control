package com.otrong.carcontrol.phone;

import android.content.Context;
import android.util.AtomicFile;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;

final class BrandPackStore {
    static final int MAX_BYTES = 16 * 1024;
    // Trial signing key. Its private half is kept outside the source tree.
    private static final String PUBLIC_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAErz+SnU80ZbpiBH/zlQK2QFXhkGtGBeTzH/RTRcBOhgOuSuiYXx8rb1+SaFgOK/0rhyApJP8iAFd4thBND/gDbQ==";
    private final File directory;

    record Prepared(BrandPack pack, byte[] envelope, boolean alreadyInstalled) {}

    BrandPackStore(Context context) {
        directory = new File(context.getFilesDir(), "brand-packs");
    }

    List<BrandPack> installed() {
        File[] files = directory.listFiles((dir, name) -> name.matches("[A-Z][A-Z0-9_]{1,23}\\.json"));
        if (files == null) return List.of();
        List<BrandPack> valid = new ArrayList<>();
        for (File file : files) {
            try (var input = new AtomicFile(file).openRead()) {
                BrandPack pack = verified(readBounded(input));
                if (file.getName().equals(pack.id() + ".json")) valid.add(pack);
            } catch (IOException invalid) {
                android.util.Log.w("BrandPackStore", "Ignoring invalid installed brand pack");
            }
        }
        valid.sort(Comparator.comparing(BrandPack::id));
        return valid;
    }

    synchronized Prepared prepare(InputStream input) throws IOException {
        byte[] envelope = readBounded(input);
        BrandPack pack = verified(envelope);
        for (BrandPack previous : installed()) {
            if (pack.id().equals(previous.id())) {
                if (pack.version() < previous.version()) throw new IOException("已安装更新版本，不能降级");
                if (pack.equals(previous)) return new Prepared(previous, envelope, true);
                if (pack.version() == previous.version() || !pack.packageName().equals(previous.packageName())
                        || !pack.provider().equals(previous.provider()) || !pack.certificate().equals(previous.certificate())) {
                    throw new IOException("适配包版本或官方组件身份冲突");
                }
            } else if (pack.hostId() == previous.hostId()) {
                throw new IOException("适配包宿主标识冲突");
            }
        }
        return new Prepared(pack, envelope, false);
    }

    synchronized BrandPack commit(Prepared prepared) throws IOException {
        BrandPack pack = prepared.pack();
        for (BrandPack previous : installed()) {
            if (pack.id().equals(previous.id())) {
                if (pack.version() < previous.version()) throw new IOException("已安装更新版本，不能降级");
                if (pack.equals(previous)) return previous;
                if (pack.version() == previous.version() || !pack.packageName().equals(previous.packageName())
                        || !pack.provider().equals(previous.provider()) || !pack.certificate().equals(previous.certificate())) {
                    throw new IOException("适配包版本或官方组件身份冲突");
                }
            } else if (pack.hostId() == previous.hostId()) {
                throw new IOException("适配包宿主标识冲突");
            }
        }
        AtomicFile target = new AtomicFile(new File(directory, pack.id() + ".json"));
        var output = target.startWrite();
        try {
            output.write(prepared.envelope());
            target.finishWrite(output);
        } catch (IOException failed) {
            target.failWrite(output);
            throw failed;
        }
        return pack;
    }

    synchronized BrandPack install(InputStream input) throws IOException {
        return commit(prepare(input));
    }

    static BrandPack verified(byte[] bytes) throws IOException {
        try {
            var envelope = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            var decoder = Base64.getDecoder();
            byte[] payload = decoder.decode(envelope.getString("payload"));
            var key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(decoder.decode(PUBLIC_KEY)));
            var signature = Signature.getInstance("SHA256withECDSA");
            signature.initVerify(key);
            signature.update(payload);
            if (!signature.verify(decoder.decode(envelope.getString("signature")))) throw new IOException("适配包签名无效");
            try {
                return BrandPack.parse(new JSONObject(new String(payload, StandardCharsets.UTF_8)));
            } catch (JSONException invalid) {
                String detail = invalid.getMessage();
                throw new IOException(detail == null || detail.isBlank() ? "适配包格式无效" : detail, invalid);
            }
        } catch (JSONException invalid) {
            throw new IOException("适配包格式或签名无效", invalid);
        } catch (GeneralSecurityException | IllegalArgumentException invalid) {
            throw new IOException("适配包格式或签名无效", invalid);
        }
    }

    private static byte[] readBounded(InputStream input) throws IOException {
        if (input == null) throw new IOException("无法打开适配包");
        var content = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int size;
        while ((size = input.read(buffer)) != -1) {
            if (content.size() + size > MAX_BYTES) throw new IOException("适配包超过大小限制");
            content.write(buffer, 0, size);
        }
        return content.toByteArray();
    }
}
