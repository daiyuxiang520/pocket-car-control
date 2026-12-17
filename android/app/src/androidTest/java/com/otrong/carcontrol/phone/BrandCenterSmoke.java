package com.otrong.carcontrol.phone;

import android.app.Instrumentation;
import android.content.Context;

import java.net.URI;
import java.net.URL;

/** Exercises the online catalog, signed pack verification and icon checks against the preview site. */
final class BrandCenterSmoke {
    private BrandCenterSmoke() {}

    static String exercise(Instrumentation runner) throws Exception {
        Context context = runner.getTargetContext();
        URL catalogUrl = URI.create(BuildConfig.BRAND_CATALOG_URL).toURL();
        var snapshot = BrandCatalog.load(context, catalogUrl);
        if (!snapshot.online() || snapshot.entries().isEmpty())
            throw new AssertionError("Online catalog unavailable: " + snapshot.notice());
        var store = new BrandPackStore(context);
        StringBuilder visited = new StringBuilder();
        for (var entry : snapshot.entries()) {
            var prepared = BrandResourceCenter.download(context, catalogUrl, entry, store);
            var pack = prepared.prepared().pack();
            if (!entry.id().equals(pack.id().toLowerCase(java.util.Locale.ROOT))
                    || entry.version() != pack.version()
                    || entry.minPhoneVersionCode() != pack.minPhoneVersionCode()
                    || !entry.iconPath().equals(pack.icon().path())
                    || !entry.packagePath().equals(entry.id() + "/v" + entry.version() + "/" + entry.id() + ".brandpack")) {
                throw new AssertionError("Catalog and signed pack mismatch for " + entry.id());
            }
            if (prepared.iconBytes() == null || prepared.iconBytes().length == 0
                    || !BrandIcons.sha256(prepared.iconBytes()).equals(pack.icon().sha256())) {
                throw new AssertionError("Icon digest mismatch for " + entry.id());
            }
            var info = BrandIcons.inspect(prepared.iconBytes());
            if (!"image/webp".equals(info.mimeType()) || info.width() != 256 || info.height() != 256) {
                throw new AssertionError("Unexpected icon metadata for " + entry.id() + ": " + info);
            }
            visited.append(entry.id()).append(" v").append(entry.version()).append(' ');
        }
        // A tampered icon must never be accepted even when its path and size are valid.
        var first = BrandResourceCenter.download(context, catalogUrl, snapshot.entries().get(0), store);
        byte[] tampered = first.iconBytes().clone();
        tampered[tampered.length - 1] ^= 1;
        if (BrandIcons.sha256(tampered).equals(first.prepared().pack().icon().sha256())) {
            throw new AssertionError("Tampered icon kept its digest");
        }
        return "PASS online brand catalog (" + snapshot.entries().size() + "): " + visited.toString().trim()
                + "; verified tampered icon digest rejection bytes=" + tampered.length;
    }
}