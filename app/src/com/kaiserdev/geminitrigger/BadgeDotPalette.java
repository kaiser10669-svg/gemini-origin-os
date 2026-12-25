package com.kaiserdev.geminitrigger;

/** Pure pixel math shared by launcher dots and their settings preview. */
final class BadgeDotPalette {
    private BadgeDotPalette() {}

    static final int NEUTRAL = 0xffb7c1d1;
    static final float RADIUS = .14f;
    static final float INSET = .056f;

    // Pastel stops sampled from the reference, with intermediate hues for other icons.
    private static final int[] HUES = {0, 10, 32, 52, 86, 122, 147, 168, 186, 202, 211, 222, 239, 265, 300, 333, 360};
    private static final int[] TINTS = {
        0xffff9691, 0xffffaa84, 0xffffc888, 0xffffef86, 0xffc7e88b, 0xff96d799,
        0xff93cfad, 0xff87cbbc, 0xff87d8df, 0xff9ad0f4, 0xff81bcff, 0xff8dadf3,
        0xff9fa9ff, 0xffb997f4, 0xffe6a2ee, 0xffffa4cb, 0xffff9691
    };

    static int fromPixels(int[] pixels) {
        // Vote for a hue family. A white tile, transparent padding or black text
        // should not wash out the mark inside it. Hue wraps around at red.
        float[] weights = new float[36], offsets = new float[36];
        float total = 0f, violet = 0f, blue = 0f;
        for (int color : pixels) {
            int alpha = color >>> 24;
            if (alpha < 96) continue;
            int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
            int max = Math.max(r, Math.max(g, b));
            int chroma = max - Math.min(r, Math.min(g, b));
            if (max < 55 || chroma < 28) continue;
            float hue = max == r ? (g - b) * 60f / chroma
                    : max == g ? 120f + (b - r) * 60f / chroma : 240f + (r - g) * 60f / chroma;
            if (hue < 0f) hue += 360f;
            int sector = Math.round(hue / 10f);
            float weight = chroma * (alpha / 255f);
            weights[sector % 36] += weight;
            offsets[sector % 36] += weight * (hue - sector * 10);
            total += weight;
            if (hue >= 250 && hue < 293) violet += weight;
            if (hue >= 207 && hue < 250) blue += weight;
        }
        if (total < pixels.length * .8f || total == 0) return NEUTRAL;
        // A blue-to-violet gradient has a violet accent even if blue covers more area.
        if (violet >= total * .12f && blue >= total * .22f && blue + violet > total * .82f)
            return pastel(265f);
        int peak = 0;
        float best = 0;
        for (int i = 0; i < 36; i++) {
            float score = weights[i] + .75f * (weights[(i+35)%36] + weights[(i+1)%36]);
            if (score > best) { best = score; peak = i; }
        }
        // For bright cyan/blue gradients use the saturated blue stop, not the
        // average with the cyan highlight. Solid sky-blue glyphs stay sky-blue.
        if ((peak == 20 || peak == 21) && weights[21] > total * .33f && weights[19] > total * .1f)
            return pastel(211f);
        float sum = 0f, offset = 0f;
        for (int i = -2; i <= 2; i++) {
            int bin = (peak + i + 36) % 36;
            offset += offsets[bin] + i * 10f * weights[bin];
            sum += weights[bin];
        }
        return pastel((peak * 10f + offset / sum + 360f) % 360f);
    }

    private static int pastel(float hue) {
        int i = 1;
        while (i < HUES.length - 1 && hue > HUES[i]) i++;
        float t = (hue - HUES[i-1]) / (HUES[i] - HUES[i-1]);
        int color = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = (TINTS[i-1] >> shift) & 255, b = (TINTS[i] >> shift) & 255;
            color |= Math.round(a + (b-a)*t) << shift;
        }
        return color;
    }
}
