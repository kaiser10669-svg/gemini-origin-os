package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** A folded, iridescent ribbon. Draw once at layout size, independent of voice or mic state. */
final class AssistantHaloView extends View {
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private Bitmap art;

    AssistantHaloView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        bounds.set(0, 0, w, h);
        if (w <= 0 || h <= 0) return;
        // Bound memory on large and foldable displays.
        float scale = Math.min(1f, 1152f / Math.max(w, h));
        art = Bitmap.createBitmap(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)),
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        float unit = Math.min(art.getWidth() / 284f, art.getHeight() / 154f);
        canvas.translate(art.getWidth() * .5f, art.getHeight() * .5f);
        canvas.scale(unit, unit);
        paintRibbon(canvas, EliteUiComponents.isColorOsSkinActive());
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return;
        // A single short entrance. No animation loop, sensor sampling or redraws while idle.
        setAlpha(.45f);
        setRotation(-7f);
        animate().alpha(1f).rotation(0f).setDuration(620)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.7f)).start();
    }

    @Override protected void onDetachedFromWindow() {
        animate().cancel();
        setAlpha(1f);
        setRotation(0f);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (art != null) canvas.drawBitmap(art, null, bounds, imagePaint);
    }

    private static void glow(Canvas c, Paint p, float x, float y, float radius, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, radius, color, color & 0x00ffffff, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, radius, p);
        p.setShader(null);
    }

    private static void paintRibbon(Canvas c, boolean jade) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int blue = jade ? 0xFF1FCEBC : 0xFF4493FF;
        int violet = jade ? 0xFF507EFF : 0xFFAB7BFF;
        int ice = jade ? 0xFFA0FFCF : 0xFF73F5FF;
        glow(c, p, -36, 0, 77, (violet & 0xffffff) | 0x4C000000);
        glow(c, p, 35, 0, 77, (blue & 0xffffff) | 0x55000000);
        glow(c, p, 0, 2, 67, 0xDD060F24);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(.48f);
        p.setShader(new LinearGradient(-148, 0, 148, 0,
                new int[]{0x006AAEFF, 0x589993FF, 0x21599AFF, 0x585ACFE7, 0x006AAEFF},
                null, Shader.TileMode.CLAMP));
        c.save();
        c.rotate(-10);
        c.drawOval(-147, -30, 147, 30, p);
        c.drawOval(-120, -40, 120, 40, p);
        c.restore();
        p.setShader(null);
        for (int side : new int[]{-1, 1}) {
            for (int j = 0; j < 11; j++) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.argb(108 - j * 9, 167, 193, 244));
                c.drawCircle((90 + j * 6) * side, 0, j % 3 == 0 ? .9f : .45f, p);
            }
        }
        // One closed contour per strand. Two phase offsets form a translucent front and back.
        Path path = new Path();
        for (int face = 0; face < 2; face++) {
            int[] colors = face == 0
                    ? new int[]{ice, blue, 0xFF596FF6, violet, 0xFFF9C2FF}
                    : new int[]{0xFFF6D6FF, violet, 0xFF8FBBFF, blue, ice};
            p.setShader(new LinearGradient(-61, -22, 63, 24, colors, null, Shader.TileMode.CLAMP));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            for (int i = 0; i <= 66; i++) {
                float f = i / 33f - 1f;
                path.rewind();
                for (int a = 0; a < 192; a++) {
                    double t = a * Math.PI / 96.0;
                    double u = t * 1.5 + .64 + face * 1.54;
                    double r = 51 + 4.7 * Math.cos(3 * t + .85)
                            + 13.5 * f * Math.cos(u * 2) + 4.5 * f * f;
                    double x = (1.13 * r) * Math.cos(t) + 7 * f * Math.sin(u * 2);
                    double y = (.87 * r) * Math.sin(t) + 9 * f * Math.cos(t - .4 + face * 1.8);
                    float px = (float) (.945 * x + .326 * y);
                    float py = (float) (-.326 * x + .945 * y);
                    if (a == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                path.close();
                boolean edge = i == 0 || i == 66;
                double glint = Math.pow(Math.abs(f), 4);
                p.setAlpha(edge ? 220 : (int) (18 + 34 * glint + (i % 5 == 0 ? 50 : 0)));
                p.setStrokeWidth(edge ? 1f : .48f);
                c.drawPath(path, p);
            }
        }
        p.setShader(null);
        glow(c, p, -45, -24, 21, 0x5FF2BCFF);
        glow(c, p, 43, 26, 19, 0x5F63F4FF);
        glow(c, p, 0, 0, 30, 0x644D8CFF);
        p.setColor(0xFFF0F9FF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3.3f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float[] heights = {2, 7, 11, 6, 2};
        for (int i = -2; i <= 2; i++) {
            float height = heights[i + 2];
            c.drawLine(i * 5.9f, -height, i * 5.9f, height, p);
        }
    }
}
