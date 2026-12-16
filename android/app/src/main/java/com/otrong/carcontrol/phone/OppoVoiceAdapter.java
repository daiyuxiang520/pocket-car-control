package com.otrong.carcontrol.phone;

final class OppoVoiceAdapter implements VoiceAdapter {
    static final String PACKAGE = "com.coloros.shortcuts";
    static final String TEST = "TEST";
    static final String OPEN_CONFIRMATION = "OPEN_CONFIRMATION";

    @Override public Proposal parse(BrandConfig brand, Notice notice) {
        if (brand.readOnly() || !PACKAGE.equals(notice.sourcePackage())) return null;
        CharSequence[] fields = {notice.text(), notice.bigText(), notice.title()};
        String[] labels = {"正文", "展开正文", "标题"};
        Kind kind = null;
        String matchedField = "";
        for (int i = 0; i < fields.length; i++) {
            if (fields[i] == null) continue;
            String text = fields[i].toString();
            int separator = text.indexOf(':');
            if (separator < 0) continue;
            String namespace = BrandConfig.canonicalVoiceNamespace(text.substring(0, separator));
            if (!brand.namespace.equals(namespace)) {
                if (BrandConfig.knownVoiceNamespace(namespace)) return null;
                continue;
            }
            Kind candidate = switch (text.substring(separator + 1)) {
                case TEST -> Kind.TEST;
                case OPEN_CONFIRMATION -> Kind.OPEN_CONFIRMATION;
                default -> null;
            };
            if (candidate == null) return null;
            if (kind != null && kind != candidate) return null;
            if (kind == null) matchedField = labels[i];
            kind = candidate;
        }
        if (kind == null) return null;
        return new Proposal(ModuleRegistry.Voice.OPPO, brand.namespace, kind, null, null, null,
                kind == Kind.TEST ? "测试" : "打开手机确认页", matchedField, notice.postedAt());
    }
}
