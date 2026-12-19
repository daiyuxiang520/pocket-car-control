package com.otrong.carcontrol.phone;

import android.graphics.Bitmap;
import android.view.View;

final class ControlIcons {
    static final int MAX_SIDE = 64;
    static final int MAX_CHUNKS = 8;
    static final int NIGHT_INK_RGB = 0xEEF7F5;
    static final int DAY_INK_RGB = 0x152C3C;

    private ControlIcons() {}

    static CarImage.Packaged extract(View view, Boolean themeDay) {
        if (view == null || view.getWidth() <= 0 || view.getHeight() <= 0) return null;
        Bitmap source = CarImage.captureSource(view);
        if (source == null) return null;
        try {
            Bitmap cropped = CarImage.trimTransparent(source, 8, 8);
            Bitmap subject = cropped != null ? cropped : source;
            Bitmap scaled = CarImage.scaleDown(subject, MAX_SIDE, MAX_SIDE);
            if (scaled == null) return null;
            try {
                Bitmap adapted = adaptContrast(scaled, themeDay);
                try {
                    byte[] png = CarImage.toPng(adapted);
                    return CarImage.packagePng(png, MAX_CHUNKS);
                } finally {
                    if (adapted != scaled) adapted.recycle();
                }
            } finally {
                if (scaled != subject) scaled.recycle();
                if (cropped != null) cropped.recycle();
            }
        } finally {
            source.recycle();
        }
    }

    static Integer targetInkRgb(int[] pixels, Boolean themeDay) {
        if (themeDay == null || pixels == null || pixels.length == 0) return null;
        long alphaSum = 0;
        long lumSum = 0;
        long chromaSum = 0;
        long darkAlphaSum = 0;
        long lightAlphaSum = 0;
        int visible = 0;
        for (int pixel : pixels) {
            int a = (pixel >>> 24) & 0xFF;
            if (a <= 24) continue;
            int r = (pixel >>> 16) & 0xFF;
            int g = (pixel >>> 8) & 0xFF;
            int b = pixel & 0xFF;
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            int lum = (r * 30 + g * 59 + b * 11) / 100;
            alphaSum += a;
            lumSum += (long) lum * a;
            chromaSum += (long) (max - min) * a;
            if (lum <= 90) darkAlphaSum += a;
            else if (lum >= 170) lightAlphaSum += a;
            visible++;
        }
        if (visible == 0 || alphaSum == 0) return null;
        // Self-contained two-tone badges (e.g. dark glyph on light rounded badge) already carry internal contrast.
        if (darkAlphaSum * 20 >= alphaSum && lightAlphaSum * 20 >= alphaSum) return null;
        int avgLum = (int) (lumSum / alphaSum);
        int avgChroma = (int) (chromaSum / alphaSum);
        if (avgChroma > 24) return null;
        if (!themeDay && avgLum < 115) return NIGHT_INK_RGB;
        if (themeDay && avgLum > 165) return DAY_INK_RGB;
        return null;
    }

    static Bitmap adaptContrast(Bitmap source, Boolean themeDay) {
        if (themeDay == null) return source;
        int w = source.getWidth();
        int h = source.getHeight();
        int[] pixels = new int[w * h];
        source.getPixels(pixels, 0, w, 0, 0, w, h);
        Integer targetRgb = targetInkRgb(pixels, themeDay);
        if (targetRgb == null) return source;
        int rgb = targetRgb & 0xFFFFFF;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < pixels.length; i++) {
            int a = (pixels[i] >>> 24) & 0xFF;
            pixels[i] = a == 0 ? 0 : (a << 24) | rgb;
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h);
        return out;
    }
}
