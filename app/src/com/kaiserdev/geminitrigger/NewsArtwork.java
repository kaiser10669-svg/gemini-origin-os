package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.widget.FrameLayout;

import java.util.Random;

/** Static, density-independent artwork. No bitmap download or running animation. */
final class NewsArtwork extends FrameLayout {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ray = new Path();
    private final RectF orbit = new RectF(-84, -19, 84, 19);
    private final boolean miniature;
    private static final int ICE = 0xffc7ecff;

    NewsArtwork(Context context, boolean miniature) {
        super(context);
        setWillNotDraw(false);
        this.miniature = miniature;
        if (miniature) setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ray.moveTo(0, -1.15f);
        ray.cubicTo(.12f, -.34f, .22f, -.12f, 1, 0);
        ray.cubicTo(.22f, .12f, .12f, .34f, 0, 1.15f);
        ray.cubicTo(-.12f, .34f, -.22f, .12f, -1, 0);
        ray.cubicTo(-.22f, -.12f, -.12f, -.34f, 0, -1.15f);
    }

    private void star(Canvas canvas, float x, float y, float radius, int color) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(radius, radius);
        p.setColor(color);
        canvas.drawPath(ray, p);
        canvas.restore();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (miniature) {
            c.scale(w / 20, h / 20);
            star(c, 8, 11, 7.5f, isActivated() ? 0xffffce89 : 0xff9ec2ff);
            star(c, 15.6f, 4.7f, 3.8f, ICE);
            return;
        }

        p.setShader(new LinearGradient(0, h, w, 0, new int[]{
                0xff101c36, 0xff1a2e61, 0xff41388a, 0xff211d4d}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float unit = Math.min(w / 310, h / 126);
        c.save();
        c.translate(.804f * w, .532f * h);
        c.scale(unit, unit);
        p.setShader(new RadialGradient(7, 5, 107, new int[]{
                0xffde8ff9, 0x997d7dfb, 0x007232b6}, null, Shader.TileMode.CLAMP));
        c.drawCircle(7, 5, 107, p);
        p.setShader(null);
        Random random = new Random(73);
        for (int i = 0; i < 114; i++) {
            float x = random.nextFloat() * 290 - 220, y = random.nextFloat() * 146 - 76;
            p.setColor(0x00ffffff | (random.nextInt(164) + 32) << 24);
            c.drawCircle(x, y, random.nextFloat() * .76f + .2f, p);
        }
        star(c, -63, -32, 4, ICE);
        star(c, 35, 44, 3, 0xffffd6a5);
        star(c, -88, 23, 2, ICE);
        c.rotate(-26);
        p.setShader(new RadialGradient(-23, -35, 84,
                new int[]{0xfffff4d0, 0xffffae97, 0xff9975f6, 0xff3d42a7, 0xff131c56, 0xff090e2b},
                new float[]{0f, .14f, .36f, .58f, .82f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, 42, p);
        p.setShader(new RadialGradient(0, 0, 42,
                new int[]{0x00788fff, 0x4470aaff, 0xffbfdcff},
                new float[]{.88f, .97f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, 42, p);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 13; i++) {
            float r = 63 + i * 1.6f;
            float depth = r * .225f;
            orbit.set(-r, -depth, r, depth);
            p.setStrokeWidth(i == 2 ? 2f : i == 6 ? 1.1f : .65f);
            int alpha = i == 2 || i == 6 ? 255 : (i % 3 == 0 ? 125 : 64);
            p.setShader(new LinearGradient(-r, 0, r, 0, new int[]{
                    0xff82bfff, 0xfff4ffff, 0xffffe7b6, 0xfffea0d2}, null, Shader.TileMode.CLAMP));
            p.setAlpha(alpha);
            float sweep = (float) Math.toDegrees(Math.acos(Math.sqrt(
                    (42 * 42 - depth * depth) / (r * r - depth * depth))));
            c.drawArc(orbit, -sweep, 180f + 2 * sweep, false, p);
        }
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        star(c, -51, 10, 4.3f, 0xffffffff);
        c.restore();
        p.setShader(new LinearGradient(0, 0, w * .73f, 0,
                new int[]{0x90101a35, 0x66101a35, 0x00101a35}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }
}
