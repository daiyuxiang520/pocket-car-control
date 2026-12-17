package com.otrong.carcontrol.phone;

import android.content.Context;
import android.content.pm.PackageManager;

import org.json.JSONException;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.Locale;

/** Downloads, verifies, caches and commits remote brand resources. */
final class BrandResourceCenter {
    record OnlinePrepared(BrandCatalog.Entry entry, BrandPackStore.Prepared prepared, byte[] iconBytes) {}

    private BrandResourceCenter() {}

    static BrandPackStore.Prepared prepareLocal(BrandPackStore store, byte[] bytes) throws IOException {
        return store.prepare(new ByteArrayInputStream(bytes));
    }

    static OnlinePrepared download(Context context, URL catalogUrl, BrandCatalog.Entry entry,
                                   BrandPackStore store) throws IOException, JSONException {
        URL packUrl = entry.packageUrl(catalogUrl);
        byte[] envelope = BrandCatalog.fetch(packUrl, BrandPackStore.MAX_BYTES, catalogUrl);
        BrandPackStore.Prepared prepared = store.prepare(new ByteArrayInputStream(envelope));
        BrandPack pack = prepared.pack();
        verifyCatalogMatch(entry, pack);
        if (pack.icon() == null) throw new IOException("适配包缺少图标摘要");
        if (!entry.iconPath().equals(pack.icon().path())) throw new IOException("目录图标路径与签名包不一致");
        URL iconUrl = BrandCatalog.resolve(catalogUrl, pack.icon().path());
        byte[] iconBytes = BrandCatalog.fetch(iconUrl, BrandIcons.MAX_BYTES, catalogUrl);
        if (!BrandIcons.sha256(iconBytes).equals(pack.icon().sha256())) throw new IOException("图标摘要不匹配");
        BrandIcons.ImageInfo info = BrandIcons.inspect(iconBytes);
        if (!BrandIcons.extension(pack.icon().path()).equals(BrandIcons.extension(info.mimeType()))) {
            throw new IOException("图标真实格式与路径不一致");
        }
        return new OnlinePrepared(entry, prepared, iconBytes);
    }

    static void verifyCatalogMatch(BrandCatalog.Entry entry, BrandPack pack) throws IOException {
        String expectedId = pack.id().toLowerCase(Locale.ROOT);
        if (!entry.id().equals(expectedId) || entry.version() != pack.version()
                || entry.officialVersion() != pack.officialVersion()
                || entry.minPhoneVersionCode() != pack.minPhoneVersionCode()
                || !entry.officialVersionName().equals(pack.officialVersionName())) {
            throw new IOException("目录记录与验签后的品牌信息不一致");
        }
        if (entry.androidPackage() != null && !entry.androidPackage().equals(pack.packageName())) {
            throw new IOException("目录记录的官方应用包名不一致");
        }
    }

    static BrandPack commit(Context context, BrandPackStore store, BrandPackStore.Prepared prepared,
                            byte[] iconBytes) throws IOException {
        File iconFile = null;
        boolean created = false;
        if (iconBytes != null) {
            File previous = BrandIcons.cached(context, prepared.pack());
            boolean existed = previous != null && previous.isFile();
            iconFile = BrandIcons.store(context, prepared.pack(), iconBytes);
            created = !existed;
        }
        try {
            BrandPack installed = store.commit(prepared);
            BrandIcons.cleanup(context, store.installed());
            return installed;
        } catch (IOException failure) {
            if (created && iconFile != null) iconFile.delete();
            throw failure;
        }
    }

    static BrandPack.OfficialState catalogOfficialState(Context context, BrandCatalog.Entry entry) {
        if (entry.androidPackage() == null) {
            return new BrandPack.OfficialState(BrandPack.OfficialStatus.UNRECOGNIZED, 0, "");
        }
        try {
            var info = context.getPackageManager().getPackageInfo(entry.androidPackage(), 0);
            long installed = info.getLongVersionCode();
            String name = info.versionName == null ? "" : info.versionName;
            if (installed != entry.officialVersion()) {
                return new BrandPack.OfficialState(BrandPack.OfficialStatus.VERSION_MISMATCH, installed, name);
            }
            return new BrandPack.OfficialState(BrandPack.OfficialStatus.MATCHED, installed, name);
        } catch (PackageManager.NameNotFoundException missing) {
            return new BrandPack.OfficialState(BrandPack.OfficialStatus.NOT_INSTALLED, 0, "");
        }
    }

    static String officialMessage(BrandPack pack, BrandPack.OfficialState state) {
        return switch (state.status()) {
            case MATCHED -> "已安装匹配的官方 App " + pack.officialVersionName()
                    + "（" + pack.officialVersion() + "）";
            case NOT_INSTALLED -> "未安装官方 App（需要 " + pack.packageName() + " "
                    + pack.officialVersionName() + " / " + pack.officialVersion() + "）";
            case VERSION_MISMATCH -> "官方 App 版本不匹配：已安装 " + (state.installedVersionName().isBlank()
                    ? String.valueOf(state.installedVersion()) : state.installedVersionName())
                    + "（" + state.installedVersion() + "），需要 " + pack.officialVersionName()
                    + "（" + pack.officialVersion() + "）";
            case UNRECOGNIZED -> "无法识别官方 App：包名 " + pack.packageName()
                    + " 的签名或版本不符合此适配包";
        };
    }
}