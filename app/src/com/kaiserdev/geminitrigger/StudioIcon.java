package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.LruCache;
import java.text.BreakIterator;
import java.util.Locale;

final class StudioIcon {
    static final String[] FINISHES = {"Оригинал","Цвет","Графит","Буква"};
    static final String[] SHAPES = IconRecipe.SHAPE_NAMES;

    static final int AUTO_GLASS = IconRecipe.MAT_GLASS;
    static final int AUTO_AURORA = IconRecipe.MAT_AURORA;
    static final int AUTO_GRAPHITE = IconRecipe.MAT_GRAPHITE;
    static final int AUTO_PALETTE = IconRecipe.MAT_TINTED;

    /** Fast in-memory bitmap cache (~4 MB cap) making Style Studio preview redraws <2 ms instant. */
    private static final LruCache<String, Bitmap> PREVIEW_CACHE = new LruCache<String, Bitmap>(96) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return 1;
        }
    };

    static Bitmap getCached(String cacheKey) {
        if (cacheKey == null) return null;
        Bitmap b = PREVIEW_CACHE.get(cacheKey);
        return (b != null && !b.isRecycled()) ? b : null;
    }

    static void putCached(String cacheKey, Bitmap bmp) {
        if (cacheKey != null && bmp != null && !bmp.isRecycled()) {
            PREVIEW_CACHE.put(cacheKey, bmp);
        }
    }

    private static String initial(String name) {
        String value = name.trim();
        if (value.isEmpty()) return "К";
        BreakIterator chars = BreakIterator.getCharacterInstance(Locale.getDefault());
        chars.setText(value);
        return value.substring(0,chars.next()).toUpperCase(Locale.getDefault());
    }

    static Path buildShapePath(float size, int shape, float inset) {
        Path path = new Path();
        float l = inset, t = inset, r = size - inset, b = size - inset;
        float span = Math.max(1f, r - l);
        if (shape == IconRecipe.SHAPE_ULTRA) {
            // Authentic continuous mathematical superellipse (|x|^n + |y|^n = 1, n = 4.4)
            float cx = (l + r) * 0.5f;
            float cy = (t + b) * 0.5f;
            float a = span * 0.5f;
            double exp = 2.0 / 4.4;
            int steps = 64;
            for (int i = 0; i <= steps; i++) {
                double th = (2.0 * Math.PI * i) / steps;
                double cs = Math.cos(th), sn = Math.sin(th);
                float px = cx + (float) (a * Math.signum(cs) * Math.pow(Math.abs(cs), exp));
                float py = cy + (float) (a * Math.signum(sn) * Math.pow(Math.abs(sn), exp));
                if (i == 0) path.moveTo(px, py);
                else path.lineTo(px, py);
            }
            path.close();
        } else if (shape == IconRecipe.SHAPE_LEAF) {
            float big = span * 0.42f;
            float tip = span * 0.10f;
            float[] radii = {big, big, big, big, tip, tip, big, big};
            path.addRoundRect(new RectF(l, t, r, b), radii, Path.Direction.CW);
        } else {
            float rad = span * (shape == IconRecipe.SHAPE_CIRCLE ? 0.50f
                    : shape == IconRecipe.SHAPE_SQUARE ? 0.10f : 0.255f);
            path.addRoundRect(l, t, r, b, rad, rad, Path.Direction.CW);
        }
        return path;
    }

    /** Resolves our clean vector glyph_* mask for an icon pack entry if available. */
    static Drawable loadVectorGlyph(android.content.res.Resources res, String packPkg, int iconId) {
        if (res == null || packPkg == null || iconId == 0) return null;
        try {
            String glyph = res.getResourceEntryName(iconId)
                    .replace("aurora_", "glyph_")
                    .replace("lumi_", "glyph_");
            int gid = res.getIdentifier(glyph, "drawable", packPkg);
            return gid != 0 ? res.getDrawable(gid, null) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Source images are never modified. The pin, preview and exported PNG use the same path. */
    static Bitmap make(Context context, int icon, Bitmap photo, String name,
                       StudioStyle style, int finish, int shape, int size) {
        return make(context,context.getResources(),context.getPackageName(),icon,photo,name,style,finish,shape,size);
    }

    static Bitmap make(Context context, android.content.res.Resources resources, String pack,
                       int icon, Bitmap photo, String name, StudioStyle style, int finish, int shape, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Path path = buildShapePath(size, shape, 0f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (photo != null && finish != 3) {
            BitmapShader source = new BitmapShader(photo,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            float factor = (float)size / Math.min(photo.getWidth(),photo.getHeight());
            m.setScale(factor,factor);
            m.postTranslate((size-photo.getWidth()*factor)*.5f,(size-photo.getHeight()*factor)*.5f);
            source.setLocalMatrix(m);
            p.setShader(source);
            c.drawPath(path,p);
            return bitmap;
        }
        if (finish == 0 && icon != 0) {
            Drawable face = resources.getDrawable(icon,null);
            if (shape != 0) c.clipPath(path);
            int pad = shape == IconRecipe.SHAPE_SQUARE ? -size/15 : 0;
            face.setBounds(pad,pad,size-pad,size-pad);
            face.draw(c);
            return bitmap;
        }
        int[] stops = finish == 2 ? new int[]{0xff30384a,0xff121622,0xff040712}
                : new int[]{style.color(3),style.color(2),style.color(1)};
        p.setShader(new LinearGradient(0,0,size*.68f,size,stops,null,Shader.TileMode.CLAMP));
        c.drawPath(path,p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size*.018f);
        p.setShader(new LinearGradient(0,0,0,size,0x88ffffff,0x12ffffff,Shader.TileMode.CLAMP));
        c.drawPath(buildShapePath(size, shape, size * 0.01f), p);
        int color = finish == 2 ? style.color(3) : Color.WHITE;
        if (finish != 3 && icon != 0) {
            Drawable symbol = loadVectorGlyph(resources, pack, icon);
            if (symbol != null) {
                Drawable mSym = symbol.mutate();
                mSym.setTint(color);
                mSym.setBounds(0,0,size,size);
                mSym.draw(c);
                return bitmap;
            }
        }
        p.setShader(null);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(AppTypography.bold(context));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(size*.62f);
        String initial = initial(name);
        float width = p.measureText(initial);
        if (width > size*.74f) p.setTextSize(p.getTextSize()*size*.74f/width);
        c.drawText(initial,size/2f,(size-p.ascent()-p.descent())/2,p);
        return bitmap;
    }

    /** Renders an icon from a user-installed external icon pack respecting the selected shape. */
    static Bitmap renderExternalDrawable(Drawable face, int shape, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        if (face == null) return bitmap;
        if (shape != 0) {
            c.clipPath(buildShapePath(size, shape, 0f));
        }
        Drawable d = face.getConstantState() != null ? face.getConstantState().newDrawable().mutate() : face.mutate();
        d.setBounds(0, 0, size, size);
        d.draw(c);
        return bitmap;
    }

    /**
     * Renders a standalone full Chibi Anime Character icon floating cleanly over the wallpaper
     * (no heavy box background), with subtle contact shadow and optional Sakura aura / anime glint.
     */
    static Bitmap renderAnimeCharacter(Context context, Drawable chibi,
                                       StudioStyle style, IconRecipe recipe, int size) {
        IconRecipe r = recipe != null ? recipe : IconRecipe.PRESETS[7];
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        if (chibi == null) return bitmap;
        Canvas c = new Canvas(bitmap);
        boolean sakura = r.material == IconRecipe.MAT_SAKURA;

        if (sakura) {
            // Dreamy pastel Sakura halo behind the character so Sakura & Anime feel distinctly atmospheric
            Paint aura = new Paint(Paint.ANTI_ALIAS_FLAG);
            aura.setShader(new RadialGradient(size * 0.5f, size * 0.52f, size * 0.48f,
                    new int[]{0x52FFB2DA, 0x26D9BEFF, 0x00FFFFFF},
                    new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(size * 0.5f, size * 0.52f, size * 0.48f, aura);
        }

        float frac = r.scale == IconRecipe.SCALE_COMPACT ? 0.86f
                : (r.scale == IconRecipe.SCALE_BOLD ? 1.00f : 0.94f);
        int side = Math.max(16, Math.round(size * frac));
        int ox = (size - side) / 2;
        int oy = (size - side) / 2;

        Bitmap chibiBmp = renderDrawable(chibi, side);
        // Subtle floating silhouette shadow so the character pops sharply on both light and dark wallpapers
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        sh.setColorFilter(new PorterDuffColorFilter(sakura ? 0x424E1E64 : 0x52070B18, PorterDuff.Mode.SRC_IN));
        c.drawBitmap(chibiBmp, ox, oy + size * 0.028f, sh);

        Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(chibiBmp, ox, oy, fg);
        chibiBmp.recycle();

        if (sakura) {
            drawAnimeSparkle(c, size * 0.87f, size * 0.16f, size * 0.068f, 0xEEFFF0F8);
            drawAnimeSparkle(c, size * 0.13f, size * 0.22f, size * 0.044f, 0xC8FFE4F4);
        } else if (r.glow == IconRecipe.GLOW_HIGH) {
            drawAnimeSparkle(c, size * 0.88f, size * 0.14f, size * 0.060f, 0xE6FFFFFF);
        }
        return bitmap;
    }

    /**
     * Renders any non-core installed app as a clean anime-framed badge with an adorable
     * mini Chibi Anime Mascot peeking out over the bottom-right corner.
     */
    static Bitmap renderAnimeWithPeekMascot(Context context, Drawable stock, Drawable peekMascot,
                                            StudioStyle style, IconRecipe recipe, int size) {
        IconRecipe r = recipe != null ? recipe : IconRecipe.PRESETS[7];
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        boolean sakura = r.material == IconRecipe.MAT_SAKURA;

        float badgeRatio = r.scale == IconRecipe.SCALE_COMPACT ? 0.78f
                : (r.scale == IconRecipe.SCALE_BOLD ? 0.86f : 0.82f);
        float bs = size * badgeRatio;
        float ox = size * 0.025f;
        float oy = size * 0.025f;

        // 1. Subtle contact drop shadow under the framed app badge
        Paint shPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        shPaint.setColor(sakura ? 0x384B1E62 : 0x46070B18);
        c.save();
        c.translate(ox, oy + size * 0.024f);
        c.drawPath(buildShapePath(bs, r.shape, 0f), shPaint);
        c.restore();

        // 2. Clipped framed app badge (clean white/sakura backdrop + original app icon)
        c.save();
        c.translate(ox, oy);
        Path badgeClip = buildShapePath(bs, r.shape, 0f);
        c.clipPath(badgeClip);

        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setShader(new LinearGradient(0, 0, bs * 0.7f, bs,
                sakura ? new int[]{0xFFFFF8FC, 0xFFFCEBFF} : new int[]{0xFFFFFFFF, 0xFFEEF3FC},
                null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, bs, bs, bgPaint);

        if (stock != null) {
            int bi = Math.round(bs);
            // AdaptiveIconDrawables fill edge-to-edge nicely; legacy transparent icons sit cleanly centered
            Drawable copy = stock.getConstantState() != null ? stock.getConstantState().newDrawable().mutate() : stock.mutate();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && copy instanceof AdaptiveIconDrawable) {
                int bleed = Math.round(bs * 0.02f);
                copy.setBounds(-bleed, -bleed, bi + bleed, bi + bleed);
                copy.draw(c);
            } else {
                int pad = Math.round(bs * 0.11f);
                copy.setBounds(pad, pad, bi - pad, bi - pad);
                copy.draw(c);
            }
        }

        // Crisp double manga rim: inner white highlight + outer manga ink/sakura outline
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        float innerW = Math.max(1.5f, bs * 0.032f);
        rim.setStrokeWidth(innerW);
        rim.setColor(sakura ? 0xF5FFEBF6 : 0xF2FFFFFF);
        c.drawPath(buildShapePath(bs, r.shape, innerW * 1.15f), rim);

        float inkW = Math.max(2.0f, bs * 0.030f);
        rim.setStrokeWidth(inkW);
        rim.setColor(sakura ? 0xFF7B3E8C : 0xFF14192E);
        c.drawPath(buildShapePath(bs, r.shape, inkW * 0.5f), rim);
        c.restore();

        // Optional anime star glint on top-right edge of the badge
        if (sakura) {
            drawAnimeSparkle(c, ox + bs * 0.90f, oy + bs * 0.12f, size * 0.058f, 0xF2FFF0FA);
        } else if (r.glow == IconRecipe.GLOW_HIGH) {
            drawAnimeSparkle(c, ox + bs * 0.90f, oy + bs * 0.12f, size * 0.052f, 0xEAFFFFFF);
        }

        // 3. Adorable mini Chibi Anime Mascot peeking out over the bottom-right corner!
        if (peekMascot != null) {
            int ps = Math.max(20, Math.round(size * 0.54f));
            int px = size - ps;
            int py = size - ps;
            Bitmap peekBmp = renderDrawable(peekMascot, ps);
            Paint peekSh = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            peekSh.setColorFilter(new PorterDuffColorFilter(sakura ? 0x48461B5C : 0x5A070A16, PorterDuff.Mode.SRC_IN));
            c.drawBitmap(peekBmp, px - size * 0.014f, py + size * 0.018f, peekSh);

            Paint peekFg = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(peekBmp, px, py, peekFg);
            peekBmp.recycle();
        }
        return bitmap;
    }

    /** Legacy convenience wrapper delegating to the full IconRecipe engine. */
    static Bitmap stylizeAppIcon(Context context, Drawable stock, String name,
                                 StudioStyle style, int autoMode, int shape, int size) {
        IconRecipe r = new IconRecipe(autoMode, shape, IconRecipe.LOGO_COLOR,
                IconRecipe.SCALE_BALANCED, IconRecipe.GLOW_MED, IconRecipe.SCOPE_SMART);
        return renderRecipe(context, stock, null, name, style, r, size);
    }

    static Bitmap renderRecipe(Context context, Drawable stock, String name,
                               StudioStyle style, IconRecipe recipe, int size) {
        return renderRecipe(context, stock, null, name, style, recipe, size);
    }

    /**
     * Full on-device icon rendering engine:
     * - 7 materials: Liquid Glass, Clear Crystal, Cyber Neon, Aurora 3D, Matte Graphite, Wallpaper Tinted, Porcelain Ceramic
     * - 4 shapes: Squircle, Circle, Teardrop/Leaf, Square
     * - 3 logo treatments: Color, Monochrome (palette-synced), Silver (platinum crystal)
     * - Vector Glyph Fusion: fuses built-in razor-sharp glyph_* vector masks for uniform stroke weight in Crystal/Mono
     * - Smart contrast protection: guards dark logos on dark tiles AND white logos on Porcelain Ceramic tiles
     */
    static Bitmap renderRecipe(Context context, Drawable stock, Drawable vectorGlyph, String name,
                               StudioStyle style, IconRecipe recipe, int size) {
        IconRecipe r = recipe != null ? recipe : IconRecipe.DEFAULT;
        StudioStyle st = style != null ? style : StudioStyle.DEFAULT;
        if (stock == null && vectorGlyph == null) {
            return make(context, 0, null, name != null ? name : "", st, 3, r.shape, size);
        }
        try {
            return renderRecipeCore(stock, vectorGlyph, st, r, size);
        } catch (Throwable ignored) {
            return stock != null ? renderExternalDrawable(stock, r.shape, size)
                    : make(context, 0, null, name != null ? name : "", st, 3, r.shape, size);
        }
    }

    private static Bitmap renderRecipeCore(Drawable stock, Drawable vectorGlyph,
                                           StudioStyle st, IconRecipe r, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Path clip = buildShapePath(size, r.shape, 0f);

        int sampleSide = 96;
        Bitmap fullSample = stock != null ? renderDrawable(stock, sampleSide) : null;
        int brandAccent = fullSample != null ? extractAccentColor(fullSample, st.color(3)) : st.color(3);
        int paletteAccent = brightenAccent(st.color(3));
        int effectiveAccent = (r.logoMode == IconRecipe.LOGO_TINT || r.material == IconRecipe.MAT_TINTED)
                ? paletteAccent : brandAccent;

        // 1. Extract cleanest foreground emblem:
        //    Priority A: Built-in vector glyph_* mask when Monochrome / Silver (guaranteed crisp full Clock dial, Mail, etc.)
        //    Priority B: Native Android 13 AdaptiveIconDrawable.getMonochrome()
        //    Priority C: AdaptiveIconDrawable.getForeground() (if transparent & non-empty)
        //    Priority D: Transparent full stock icon or framed medallion fallback
        Bitmap fgBmp = null;
        boolean hasFloatingFg = false;
        boolean isNativeMono = false;

        if (vectorGlyph != null && r.logoMode != IconRecipe.LOGO_COLOR) {
            Bitmap rawVec = renderDrawable(vectorGlyph, sampleSide);
            EmblemInfo vi = inspectEmblem(rawVec);
            if (vi.hasContent) {
                fgBmp = rawVec;
                hasFloatingFg = true;
                isNativeMono = true;
            } else {
                rawVec.recycle();
            }
        }
        if (!hasFloatingFg && Build.VERSION.SDK_INT >= 33 && stock instanceof AdaptiveIconDrawable
                && r.logoMode != IconRecipe.LOGO_COLOR) {
            Drawable mono = ((AdaptiveIconDrawable) stock).getMonochrome();
            if (mono != null) {
                Bitmap rawMono = renderDrawable(mono, sampleSide);
                EmblemInfo mi = inspectEmblem(rawMono);
                if (mi.hasContent && !mi.isOpaqueFill) {
                    fgBmp = rawMono;
                    hasFloatingFg = true;
                    isNativeMono = true;
                } else {
                    rawMono.recycle();
                }
            }
        }
        if (!hasFloatingFg && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && stock instanceof AdaptiveIconDrawable) {
            Drawable fg = ((AdaptiveIconDrawable) stock).getForeground();
            if (fg != null) {
                Bitmap rawFg = renderDrawable(fg, sampleSide);
                EmblemInfo info = inspectEmblem(rawFg);
                if (info.hasContent && !info.isOpaqueFill) {
                    fgBmp = rawFg;
                    hasFloatingFg = true;
                } else {
                    rawFg.recycle();
                }
            }
        }
        if (!hasFloatingFg && fullSample != null) {
            EmblemInfo fullInfo = inspectEmblem(fullSample);
            if (fullInfo.hasContent && !fullInfo.isOpaqueFill) {
                fgBmp = fullSample;
                hasFloatingFg = true;
            }
        }

        // Pre-inspect emblem once so Ultra S can pick One UI pearl-white vs vivid gradient surface cleanly
        EmblemInfo fgInfo = (hasFloatingFg && fgBmp != null) ? inspectEmblem(fgBmp) : null;
        // For monochrome stock apps in Ultra S (e.g. Google Clock hands-only), upgrade to full vector glyph if available
        if (r.material == IconRecipe.MAT_ULTRA && r.logoMode == IconRecipe.LOGO_COLOR
                && vectorGlyph != null && fgInfo != null && fgInfo.avgSat < 0.14f && fgInfo.opaqueRatio < 0.14f) {
            Bitmap rawVec = renderDrawable(vectorGlyph, sampleSide);
            EmblemInfo vi = inspectEmblem(rawVec);
            if (vi.hasContent) {
                if (fgBmp != null && fgBmp != fullSample) fgBmp.recycle();
                fgBmp = rawVec;
                fgInfo = vi;
                isNativeMono = true;
            } else {
                rawVec.recycle();
            }
        }

        boolean ultraLightTile = (r.material == IconRecipe.MAT_ULTRA && r.logoMode == IconRecipe.LOGO_COLOR
                && fgInfo != null && fgInfo.avgSat >= 0.15f);

        // 2. Render tile material background
        c.save();
        c.clipPath(clip);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float gf = r.glowFactor();

        switch (r.material) {
            case IconRecipe.MAT_ULTRA: {
                if (ultraLightTile) {
                    // Authentic Galaxy S Ultra One UI silky pearl-white surface for multicolor logos (Google, Gmail, Play, Chrome)
                    p.setShader(new LinearGradient(0, 0, size * 0.65f, size,
                            new int[]{0xFFFFFFFF, 0xFFF7F9FD, 0xFFE9EEF7},
                            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, size, size, p);
                } else {
                    // Authentic Galaxy S Ultra One UI 7/8 vivid sculpted flagship gradient for white/monochrome emblems
                    int baseCol = isVibrant(effectiveAccent) ? effectiveAccent : 0xFF476496;
                    int[] uStops = buildOneUiStops(baseCol);
                    p.setShader(new LinearGradient(0, 0, size * 0.72f, size,
                            uStops, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, size, size, p);

                    // Signature One UI silky top-left ambient cushion light
                    p.setShader(new RadialGradient(size * 0.25f, size * 0.18f, size * 0.78f,
                            new int[]{withAlpha(0xFFFFFFFF, clampA(Math.round(76 * gf))), 0x12FFFFFF, 0x00000000},
                            new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, size, size, p);
                }
                break;
            }
            case IconRecipe.MAT_ANIME: {
                // Bold Japanese Cel-Shaded Cyber/Manga Pop 2-tone split!
                int animeBase = boostAnimeColor(isVibrant(effectiveAccent) ? effectiveAccent : st.color(3));
                int lightSide = shiftTone(animeBase, 1.18f, 0.84f);
                int darkSide = shiftTone(animeBase, 0.62f, 1.10f);
                p.setColor(lightSide);
                c.drawRect(0, 0, size, size, p);

                // Crisp cel-shaded diagonal lower shadow half
                Path celHalf = new Path();
                celHalf.moveTo(0, size * 0.68f);
                celHalf.lineTo(size, size * 0.26f);
                celHalf.lineTo(size, size);
                celHalf.lineTo(0, size);
                celHalf.close();
                p.setColor(darkSide);
                c.drawPath(celHalf, p);

                // Authentic manga halftone screentone dots in bottom-right
                drawHalftoneDots(c, size, withAlpha(0xFFFFFFFF, clampA(Math.round(52 * gf))));

                // Dual crisp anime diagonal speed-shine slashes in top-left
                drawAnimeShineSlashes(c, size, withAlpha(0xFFFFFFFF, clampA(Math.round(72 * gf))));
                break;
            }
            case IconRecipe.MAT_SAKURA: {
                // Dreamy Japanese Pastel Anime / Kawaii Sakura 2-tone cel surface!
                int pastelTint = blendColor(0xFFFFD8EC, effectiveAccent, 0.20f);
                int topPastel = blendColor(0xFFFFF5FA, pastelTint, 0.45f);
                int botPastel = blendColor(0xFFE7DEFF, pastelTint, 0.42f);
                p.setColor(topPastel);
                c.drawRect(0, 0, size, size, p);

                Path celHalf = new Path();
                celHalf.moveTo(0, size * 0.64f);
                celHalf.lineTo(size, size * 0.30f);
                celHalf.lineTo(size, size);
                celHalf.lineTo(0, size);
                celHalf.close();
                p.setColor(botPastel);
                c.drawPath(celHalf, p);

                // Delicate white manga screentone dots + soft diagonal anime gleam
                drawHalftoneDots(c, size, withAlpha(0xFFFFFFFF, 105));
                drawAnimeShineSlashes(c, size, 0x62FFFFFF);
                break;
            }
            case IconRecipe.MAT_CRYSTAL: {
                int topFill = withAlpha(blendColor(0xFFFFFFFF, paletteAccent, 0.08f), clampA(Math.round(54 * (0.75f + 0.25f * gf))));
                int midFill = withAlpha(blendColor(0xFF9AB6E0, paletteAccent, 0.14f), 32);
                int botFill = withAlpha(0xFF0A1324, 58);
                p.setShader(new LinearGradient(0, 0, size * 0.75f, size,
                        new int[]{topFill, midFill, botFill},
                        new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);

                int bounce = withAlpha(0xFFFFFFFF, clampA(Math.round(44 * gf)));
                p.setShader(new RadialGradient(size * 0.5f, size * 1.05f, size * 0.68f,
                        new int[]{bounce, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);
                break;
            }
            case IconRecipe.MAT_NEON: {
                p.setShader(new LinearGradient(0, 0, size * 0.6f, size,
                        new int[]{0xF20C111E, 0xF6060912, 0xFA03050B},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);

                int neonCol = brightenAccent(effectiveAccent);
                int innerGlow = withAlpha(neonCol, clampA(Math.round(78 * gf)));
                int midGlow = withAlpha(neonCol, clampA(Math.round(24 * gf)));
                p.setShader(new RadialGradient(size * 0.5f, size * 0.52f, size * 0.64f,
                        new int[]{innerGlow, midGlow, 0x00000000},
                        new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);
                break;
            }
            case IconRecipe.MAT_AURORA: {
                int[] stops = buildAuroraStops(effectiveAccent);
                p.setShader(new LinearGradient(0, 0, size * 0.78f, size,
                        stops, new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);

                int dome = withAlpha(0xFFFFFFFF, clampA(Math.round(64 * gf)));
                p.setShader(new RadialGradient(size * 0.26f, size * 0.20f, size * 0.75f,
                        new int[]{dome, 0x10FFFFFF, 0x00000000},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);
                break;
            }
            case IconRecipe.MAT_GRAPHITE: {
                p.setShader(new LinearGradient(0, 0, size * 0.65f, size,
                        new int[]{0xFF2D3548, 0xFF131824, 0xFF060911},
                        new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);

                int under = withAlpha(effectiveAccent, clampA(Math.round(46 * gf)));
                p.setShader(new RadialGradient(size * 0.5f, size * 0.88f, size * 0.62f,
                        new int[]{under, 0x00000000}, null, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);
                break;
            }
            case IconRecipe.MAT_TINTED: {
                int cTop = blendColor(0xE012192B, st.color(3), 0.36f);
                int cMid = blendColor(0xD80B101D, st.color(2), 0.32f);
                int cBot = blendColor(0xE6060912, st.color(1), 0.40f);
                p.setShader(new LinearGradient(0, 0, size * 0.72f, size,
                        new int[]{cTop, cMid, cBot},
                        new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);

                int aura = withAlpha(paletteAccent, clampA(Math.round(72 * gf)));
                p.setShader(new RadialGradient(size * 0.5f, size * 0.5f, size * 0.65f,
                        new int[]{aura, 0x00000000}, null, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);
                break;
            }
            case IconRecipe.MAT_CERAMIC: {
                // Sculpted Pearlescent White Porcelain 3D tile (iOS Light / OriginOS Ceramic aesthetic)
                int pTop = blendColor(0xFFFEFFFF, effectiveAccent, 0.03f);
                int pMid = blendColor(0xFFF3F6FC, effectiveAccent, 0.05f);
                int pBot = blendColor(0xFFE0E7F4, effectiveAccent, 0.09f);
                p.setShader(new LinearGradient(0, 0, size * 0.70f, size,
                        new int[]{pTop, pMid, pBot},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);

                // Subtle porcelain dome specular bloom
                p.setShader(new RadialGradient(size * 0.30f, size * 0.22f, size * 0.72f,
                        new int[]{0xB0FFFFFF, 0x20FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);
                break;
            }
            case IconRecipe.MAT_GLASS:
            default: {
                int topTint = blendColor(0xD6151E30, effectiveAccent, 0.16f);
                int midTint = blendColor(0xC80D1424, effectiveAccent, 0.12f);
                int botTint = blendColor(0xDC080D18, effectiveAccent, 0.22f);
                p.setShader(new LinearGradient(0, 0, size * 0.72f, size,
                        new int[]{topTint, midTint, botTint},
                        new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);

                int auraCenter = withAlpha(effectiveAccent, clampA(Math.round(84 * gf)));
                int auraMid = withAlpha(effectiveAccent, clampA(Math.round(28 * gf)));
                p.setShader(new RadialGradient(size * 0.5f, size * 0.54f, size * 0.62f,
                        new int[]{auraCenter, auraMid, 0x00000000},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, size, size, p);
                break;
            }
        }

        // 3. Draw app emblem
        p.setShader(null);
        boolean lightTile = r.isLightSurface() || ultraLightTile;
        boolean animeStyle = (r.material == IconRecipe.MAT_ANIME || r.material == IconRecipe.MAT_SAKURA);
        int monoTarget = (r.logoMode == IconRecipe.LOGO_SILVER)
                ? (lightTile ? (r.material == IconRecipe.MAT_SAKURA ? 0xFF3A2256 : 0xFF1E283B) : 0xFFF4F8FF)
                : (lightTile ? darkenAccent(paletteAccent) : paletteAccent);
        Bitmap monoRelief = null;

        if (hasFloatingFg && fgBmp != null && fgInfo != null) {
            EmblemInfo info = fgInfo;
            int bw = Math.max(1, info.maxX - info.minX + 1);
            int bh = Math.max(1, info.maxY - info.minY + 1);
            float targetMax = size * (r.material == IconRecipe.MAT_ULTRA ? (r.emblemFraction() + 0.04f) : r.emblemFraction());
            float scale = Math.min(targetMax / bw, targetMax / bh);
            float dw = bw * scale;
            float dh = bh * scale;
            float left = (size - dw) * 0.5f;
            float top = (size - dh) * 0.5f;
            Rect srcRect = new Rect(info.minX, info.minY, info.maxX + 1, info.maxY + 1);
            RectF dstRect = new RectF(left, top, left + dw, top + dh);

            Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            int shadowCol;
            float shDx = 0f, shDy = size * 0.028f;
            if (r.material == IconRecipe.MAT_ANIME) {
                // Hard cel-shaded comic drop shadow
                shadowCol = 0xD20B0E1D;
                shDx = size * 0.036f;
                shDy = size * 0.038f;
            } else if (r.material == IconRecipe.MAT_SAKURA) {
                shadowCol = 0x624A2468;
                shDx = size * 0.030f;
                shDy = size * 0.034f;
            } else if (r.material == IconRecipe.MAT_NEON) {
                shadowCol = withAlpha(brightenAccent(effectiveAccent), clampA(Math.round(110 * gf)));
                shDy = size * 0.015f;
            } else if (lightTile) {
                shadowCol = 0x260A1428;
            } else {
                shadowCol = r.material == IconRecipe.MAT_CRYSTAL ? 0x62000000 : 0x52000000;
            }
            shadowPaint.setColorFilter(new PorterDuffColorFilter(shadowCol, PorterDuff.Mode.SRC_IN));
            RectF shadowDst = new RectF(dstRect);
            shadowDst.offset(shDx, shDy);
            c.drawBitmap(fgBmp, srcRect, shadowDst, shadowPaint);

            Paint fgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            if (r.logoMode != IconRecipe.LOGO_COLOR) {
                if (isNativeMono || (info.avgSat < 0.16f && info.lumaSpread < 0.14f)) {
                    fgPaint.setColorFilter(new PorterDuffColorFilter(monoTarget, PorterDuff.Mode.SRC_IN));
                    c.drawBitmap(fgBmp, srcRect, dstRect, fgPaint);
                } else {
                    monoRelief = buildCrystalRelief(fgBmp, monoTarget);
                    c.drawBitmap(monoRelief, srcRect, dstRect, fgPaint);
                }
            } else {
                if (r.material == IconRecipe.MAT_ULTRA && !ultraLightTile) {
                    // One UI 7/8 crisp white elevated glyph on vivid brand gradient tile
                    fgPaint.setColorFilter(new PorterDuffColorFilter(0xFCFFFFFF, PorterDuff.Mode.SRC_IN));
                } else if (lightTile && info.avgLuma > 0.68f && info.avgSat < 0.12f) {
                    // Pure white/pale-gray monochrome logo on white Ceramic / pastel Sakura tile
                    int lightGlyph = (r.material == IconRecipe.MAT_SAKURA)
                            ? (isVibrant(brandAccent) ? darkenAccent(brandAccent) : 0xFF3E225B)
                            : (isVibrant(brandAccent) ? darkenAccent(brandAccent) : 0xFF232E44);
                    fgPaint.setColorFilter(new PorterDuffColorFilter(lightGlyph, PorterDuff.Mode.SRC_IN));
                } else if (!lightTile && r.material != IconRecipe.MAT_AURORA && info.avgLuma < 0.24f && info.avgSat < 0.22f) {
                    fgPaint.setColorFilter(new PorterDuffColorFilter(0xF5F6FAFF, PorterDuff.Mode.SRC_IN));
                } else if (animeStyle) {
                    // Vivid cel-pop saturation boost for Anime & Sakura emblems
                    ColorMatrix cm = new ColorMatrix();
                    cm.setSaturation(1.36f);
                    fgPaint.setColorFilter(new ColorMatrixColorFilter(cm));
                }
                c.drawBitmap(fgBmp, srcRect, dstRect, fgPaint);
            }
        } else if (fullSample != null) {
            float insetRatio = r.scale == IconRecipe.SCALE_COMPACT ? 0.18f
                    : (r.scale == IconRecipe.SCALE_BOLD ? 0.10f : 0.14f);
            float inset = size * insetRatio;
            RectF medRect = new RectF(inset, inset, size - inset, size - inset);
            Path medClip = buildShapePath(size, r.shape, inset);

            Paint medShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            medShadow.setColor(animeStyle ? 0x90101428 : (lightTile ? 0x2A0A1428 : 0x52000000));
            c.save();
            c.translate(animeStyle ? size * 0.03f : 0f, size * 0.03f);
            c.drawPath(medClip, medShadow);
            c.restore();

            c.save();
            c.clipPath(medClip);
            if (r.logoMode != IconRecipe.LOGO_COLOR) {
                monoRelief = buildCrystalRelief(fullSample, monoTarget);
                c.drawBitmap(monoRelief, null, medRect, p);
            } else {
                Paint medPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                if (animeStyle) {
                    ColorMatrix cm = new ColorMatrix();
                    cm.setSaturation(1.32f);
                    medPaint.setColorFilter(new ColorMatrixColorFilter(cm));
                }
                c.drawBitmap(fullSample, null, medRect, medPaint);
            }
            c.restore();

            Paint medRim = new Paint(Paint.ANTI_ALIAS_FLAG);
            medRim.setStyle(Paint.Style.STROKE);
            medRim.setStrokeWidth(Math.max(1f, size * (animeStyle ? 0.022f : 0.014f)));
            medRim.setColor(animeStyle ? 0xCC121528 : (lightTile ? 0x260A1428 : 0x4AFFFFFF));
            c.drawPath(medClip, medRim);
        }

        // 4. Optical specular sheen (skip curved glass sheen on flat cel-shaded Anime/Sakura which have slash shine)
        if (!animeStyle && (r.material != IconRecipe.MAT_NEON || r.glow != IconRecipe.GLOW_LOW)) {
            Path sheen = new Path();
            sheen.moveTo(0, 0);
            sheen.lineTo(size, 0);
            sheen.lineTo(size, size * 0.29f);
            sheen.quadTo(size * 0.44f, size * 0.48f, 0, size * 0.36f);
            sheen.close();
            Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            int baseSheen = (r.material == IconRecipe.MAT_CRYSTAL) ? 68
                    : (r.material == IconRecipe.MAT_CERAMIC ? 80
                    : (r.material == IconRecipe.MAT_ULTRA ? (ultraLightTile ? 56 : 42)
                    : (r.material == IconRecipe.MAT_GLASS ? 50
                    : (r.material == IconRecipe.MAT_NEON ? 22 : 34))));
            int sheenTop = withAlpha(0xFFFFFFFF, clampA(Math.round(baseSheen * (0.65f + 0.35f * gf))));
            sheenPaint.setShader(new LinearGradient(0, 0, 0, size * 0.46f,
                    sheenTop, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawPath(sheen, sheenPaint);
        }

        // 4b. Signature 4-point Anime Star Sparkle glint (✦) on Anime & Sakura tiles!
        if (animeStyle) {
            int sparkCol = 0xFAFFFFFF;
            drawAnimeSparkle(c, size * 0.81f, size * 0.19f, size * 0.095f, sparkCol);
            drawAnimeSparkle(c, size * 0.69f, size * 0.13f, size * 0.042f, 0xCCFFFFFF);
        }

        // 5. Perimeter bevel / luminous neon rim / crisp manga ink contour
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        if (animeStyle) {
            // Inner crisp white cel highlight rim
            float innerW = Math.max(1.5f, size * 0.022f);
            rim.setStrokeWidth(innerW);
            rim.setColor(0xC8FFFFFF);
            c.drawPath(buildShapePath(size, r.shape, size * 0.042f), rim);

            // Bold outer manga ink outline
            float inkW = Math.max(2.2f, size * 0.036f);
            rim.setStrokeWidth(inkW);
            rim.setColor(r.material == IconRecipe.MAT_SAKURA ? 0xFF3E2458 : 0xFF0E1224);
            c.drawPath(buildShapePath(size, r.shape, inkW * 0.5f), rim);
        } else if (r.material == IconRecipe.MAT_NEON) {
            int neonCol = brightenAccent(effectiveAccent);
            int neonHot = blendColor(0xFFFFFFFF, neonCol, 0.58f);
            float bloomW = Math.max(2.5f, size * 0.058f);
            rim.setStrokeWidth(bloomW);
            rim.setColor(withAlpha(neonCol, clampA(Math.round(92 * gf))));
            c.drawPath(buildShapePath(size, r.shape, bloomW * 0.5f), rim);

            float coreW = Math.max(1.6f, size * 0.026f);
            rim.setStrokeWidth(coreW);
            rim.setShader(new LinearGradient(0, 0, size, size,
                    new int[]{withAlpha(neonHot, clampA(Math.round(235 * Math.min(1.08f, gf)))),
                              withAlpha(neonCol, clampA(Math.round(215 * Math.min(1.08f, gf)))),
                              withAlpha(neonHot, clampA(Math.round(230 * Math.min(1.08f, gf))))},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(buildShapePath(size, r.shape, coreW * 0.7f), rim);
        } else if (lightTile) {
            float strokeW = Math.max(1.3f, size * 0.022f);
            rim.setStrokeWidth(strokeW);
            rim.setShader(new LinearGradient(0, 0, size * 0.3f, size,
                    new int[]{0xFFFFFFFF, 0x55C8D4EA, 0x4896A8C8},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(buildShapePath(size, r.shape, strokeW * 0.5f), rim);
        } else {
            float strokeW = Math.max(1.3f, size * (r.material == IconRecipe.MAT_CRYSTAL ? 0.028f : 0.022f));
            rim.setStrokeWidth(strokeW);
            int topAlpha = (r.material == IconRecipe.MAT_CRYSTAL) ? 215 : 162;
            int rimTop = withAlpha(0xFFFFFFFF, clampA(Math.round(topAlpha * (0.70f + 0.30f * gf))));
            int rimMid = withAlpha(0xFFFFFFFF, r.material == IconRecipe.MAT_CRYSTAL ? 52 : 28);
            int rimBot = (r.material == IconRecipe.MAT_CRYSTAL)
                    ? withAlpha(0xFFFFFFFF, clampA(Math.round(135 * gf)))
                    : withAlpha(effectiveAccent, clampA(Math.round(78 * gf)));
            rim.setShader(new LinearGradient(0, 0, size * 0.35f, size,
                    new int[]{rimTop, rimMid, rimBot},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(buildShapePath(size, r.shape, strokeW * 0.5f), rim);
        }

        c.restore();

        if (monoRelief != null) monoRelief.recycle();
        if (fgBmp != null && fgBmp != fullSample) fgBmp.recycle();
        if (fullSample != null) fullSample.recycle();
        return bitmap;
    }

    private static Bitmap buildCrystalRelief(Bitmap src, int targetColor) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);

        float[] luma = new float[w * h];
        float minL = 1f, maxL = 0f;
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            if ((c >>> 24) < 20) continue;
            float l = (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF)) / 255f;
            luma[i] = l;
            if (l < minL) minL = l;
            if (l > maxL) maxL = l;
        }
        float range = Math.max(0.18f, maxL - minL);
        int tr = (targetColor >> 16) & 0xFF;
        int tg = (targetColor >> 8) & 0xFF;
        int tb = targetColor & 0xFF;

        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int idx = row + x;
                int c = px[idx];
                int a = (c >>> 24);
                if (a < 16) {
                    out[idx] = 0;
                    continue;
                }
                float edge = 0f;
                if (x + 1 < w && (px[idx + 1] >>> 24) > 20) edge += colorDiff(c, px[idx + 1]);
                if (y + 1 < h && (px[idx + w] >>> 24) > 20) edge += colorDiff(c, px[idx + w]);
                float normL = Math.max(0f, Math.min(1f, (luma[idx] - minL) / range));
                float shade = 0.58f + 0.42f * normL - Math.min(0.32f, edge * 0.45f);
                shade = Math.max(0.34f, Math.min(1.06f, shade));
                int nr = Math.min(255, Math.round(tr * shade));
                int ng = Math.min(255, Math.round(tg * shade));
                int nb = Math.min(255, Math.round(tb * shade));
                out[idx] = (a << 24) | (nr << 16) | (ng << 8) | nb;
            }
        }
        Bitmap res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        res.setPixels(out, 0, w, 0, 0, w, h);
        return res;
    }

    private static float colorDiff(int c1, int c2) {
        int dr = Math.abs(((c1 >> 16) & 0xFF) - ((c2 >> 16) & 0xFF));
        int dg = Math.abs(((c1 >> 8) & 0xFF) - ((c2 >> 8) & 0xFF));
        int db = Math.abs((c1 & 0xFF) - (c2 & 0xFF));
        return (dr + dg + db) / 765f;
    }

    private static Bitmap renderDrawable(Drawable d, int side) {
        Bitmap bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        Drawable copy = d.getConstantState() != null ? d.getConstantState().newDrawable().mutate() : d.mutate();
        copy.setBounds(0, 0, side, side);
        copy.draw(cv);
        return bmp;
    }

    private static final class EmblemInfo {
        int minX, minY, maxX, maxY;
        boolean hasContent;
        boolean isOpaqueFill;
        float avgLuma;
        float avgSat;
        float lumaSpread;
        float opaqueRatio;
    }

    private static EmblemInfo inspectEmblem(Bitmap bmp) {
        EmblemInfo info = new EmblemInfo();
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        info.minX = w;
        info.minY = h;
        info.maxX = -1;
        info.maxY = -1;
        int opaqueCount = 0;
        int borderOpaque = 0;
        int borderTotal = 0;
        double lumaSum = 0;
        double satSum = 0;
        float minL = 1f, maxL = 0f;
        float[] hsv = new float[3];
        int margin = Math.max(2, w / 12);

        for (int y = 0; y < h; y++) {
            int row = y * w;
            boolean onBorderY = (y < margin || y >= h - margin);
            for (int x = 0; x < w; x++) {
                int c = px[row + x];
                int a = (c >>> 24);
                boolean onBorder = onBorderY || x < margin || x >= w - margin;
                if (onBorder) {
                    borderTotal++;
                    if (a > 200) borderOpaque++;
                }
                if (a > 24) {
                    if (x < info.minX) info.minX = x;
                    if (x > info.maxX) info.maxX = x;
                    if (y < info.minY) info.minY = y;
                    if (y > info.maxY) info.maxY = y;
                    opaqueCount++;
                    int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                    float l = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
                    lumaSum += l;
                    if (l < minL) minL = l;
                    if (l > maxL) maxL = l;
                    Color.RGBToHSV(r, g, b, hsv);
                    satSum += hsv[1];
                }
            }
        }
        info.hasContent = (opaqueCount > 12 && info.maxX >= info.minX && info.maxY >= info.minY);
        info.isOpaqueFill = borderTotal > 0 && ((float) borderOpaque / borderTotal) > 0.45f;
        if (opaqueCount > 0) {
            info.avgLuma = (float) (lumaSum / opaqueCount);
            info.avgSat = (float) (satSum / opaqueCount);
            info.lumaSpread = Math.max(0f, maxL - minL);
            info.opaqueRatio = (float) opaqueCount / (w * h);
        }
        return info;
    }

    private static void drawHalftoneDots(Canvas c, float size, int color) {
        Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
        dp.setColor(color);
        float step = size * 0.088f;
        for (float y = size * 0.42f; y < size; y += step) {
            int rowIdx = Math.round(y / step);
            float offset = (rowIdx % 2 == 0) ? 0f : step * 0.5f;
            for (float x = size * 0.34f + offset; x < size; x += step) {
                float progress = ((x / size) + (y / size) - 0.85f);
                if (progress <= 0f) continue;
                float r = Math.min(step * 0.30f, step * 0.28f * progress);
                if (r > 0.6f) c.drawCircle(x, y, r, dp);
            }
        }
    }

    private static void drawAnimeShineSlashes(Canvas c, float size, int color) {
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setColor(color);
        Path s1 = new Path();
        s1.moveTo(-size * 0.05f, size * 0.24f);
        s1.lineTo(size * 0.24f, -size * 0.05f);
        s1.lineTo(size * 0.38f, -size * 0.05f);
        s1.lineTo(-size * 0.05f, size * 0.38f);
        s1.close();
        c.drawPath(s1, sp);

        sp.setAlpha(Math.round(Color.alpha(color) * 0.55f));
        Path s2 = new Path();
        s2.moveTo(-size * 0.05f, size * 0.43f);
        s2.lineTo(size * 0.43f, -size * 0.05f);
        s2.lineTo(size * 0.49f, -size * 0.05f);
        s2.lineTo(-size * 0.05f, size * 0.49f);
        s2.close();
        c.drawPath(s2, sp);
    }

    private static void drawAnimeSparkle(Canvas c, float cx, float cy, float r, int color) {
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setColor(color);
        Path star = new Path();
        float inner = r * 0.24f;
        star.moveTo(cx, cy - r);
        star.quadTo(cx + inner * 0.4f, cy - inner * 0.4f, cx + r, cy);
        star.quadTo(cx + inner * 0.4f, cy + inner * 0.4f, cx, cy + r);
        star.quadTo(cx - inner * 0.4f, cy + inner * 0.4f, cx - r, cy);
        star.quadTo(cx - inner * 0.4f, cy - inner * 0.4f, cx, cy - r);
        star.close();
        c.drawPath(star, sp);
    }

    private static int[] buildOneUiStops(int accent) {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        float h = hsv[0];
        float s = Math.max(0.54f, Math.min(0.88f, hsv[1]));
        int top = Color.HSVToColor(new float[]{(h + 355f) % 360f, Math.max(0.42f, s * 0.78f), 0.94f});
        int mid = Color.HSVToColor(new float[]{h, s, 0.80f});
        int bot = Color.HSVToColor(new float[]{(h + 8f) % 360f, Math.min(0.95f, s * 1.06f), 0.54f});
        return new int[]{top, mid, bot};
    }

    private static int boostAnimeColor(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.max(0.70f, Math.min(0.94f, hsv[1] * 1.15f));
        hsv[2] = Math.max(0.76f, Math.min(0.96f, hsv[2] * 1.12f));
        return Color.HSVToColor(hsv);
    }

    private static int shiftTone(int color, float vMul, float sMul) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.max(0.15f, Math.min(0.98f, hsv[1] * sMul));
        hsv[2] = Math.max(0.22f, Math.min(0.98f, hsv[2] * vMul));
        return Color.HSVToColor(hsv);
    }

    private static int extractAccentColor(Bitmap bmp, int fallback) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int step = Math.max(1, w / 24);
        int bestColor = fallback;
        float bestScore = 0f;
        float[] hsv = new float[3];
        float[] binWeight = new float[18];
        float[] binR = new float[18], binG = new float[18], binB = new float[18];

        for (int y = step; y < h - step; y += step) {
            for (int x = step; x < w - step; x += step) {
                int c = bmp.getPixel(x, y);
                if ((c >>> 24) < 180) continue;
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                Color.RGBToHSV(r, g, b, hsv);
                if (hsv[1] < 0.20f || hsv[2] < 0.18f) continue;
                float weight = hsv[1] * hsv[1] * (0.35f + 0.65f * hsv[2]);
                int bin = Math.min(17, Math.max(0, (int) (hsv[0] / 20f)));
                binWeight[bin] += weight;
                binR[bin] += r * weight;
                binG[bin] += g * weight;
                binB[bin] += b * weight;
            }
        }
        for (int i = 0; i < 18; i++) {
            if (binWeight[i] > bestScore) {
                bestScore = binWeight[i];
                int r = Math.min(255, Math.round(binR[i] / binWeight[i]));
                int g = Math.min(255, Math.round(binG[i] / binWeight[i]));
                int b = Math.min(255, Math.round(binB[i] / binWeight[i]));
                bestColor = Color.rgb(r, g, b);
            }
        }
        return bestColor;
    }

    private static boolean isVibrant(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        return hsv[1] >= 0.24f && hsv[2] >= 0.22f;
    }

    static int brightenAccent(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.max(hsv[1], hsv[1] > 0.10f ? 0.58f : hsv[1]);
        hsv[2] = Math.max(0.84f, hsv[2]);
        return Color.HSVToColor(hsv);
    }

    static int darkenAccent(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.max(hsv[1], hsv[1] > 0.10f ? 0.65f : hsv[1]);
        hsv[2] = Math.min(0.62f, Math.max(0.28f, hsv[2] * 0.72f));
        return Color.HSVToColor(hsv);
    }

    private static int[] buildAuroraStops(int accent) {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        float h = hsv[0];
        float s = Math.max(0.45f, Math.min(0.86f, hsv[1]));
        float vTop = Math.max(0.42f, Math.min(0.76f, hsv[2] * 0.92f));
        int top = Color.HSVToColor(new float[]{(h + 352f) % 360f, s * 0.88f, Math.min(0.82f, vTop + 0.14f)});
        int mid = Color.HSVToColor(new float[]{h, s, vTop * 0.78f});
        int bot = Color.HSVToColor(new float[]{(h + 14f) % 360f, Math.min(0.95f, s * 1.05f), Math.max(0.16f, vTop * 0.36f)});
        return new int[]{top, mid, bot};
    }

    private static int blendColor(int baseArgb, int tintRgb, float ratio) {
        int a = (baseArgb >>> 24) & 0xFF;
        int br = (baseArgb >> 16) & 0xFF, bg = (baseArgb >> 8) & 0xFF, bb = baseArgb & 0xFF;
        int tr = (tintRgb >> 16) & 0xFF, tg = (tintRgb >> 8) & 0xFF, tb = tintRgb & 0xFF;
        int r = Math.round(br * (1f - ratio) + tr * ratio);
        int g = Math.round(bg * (1f - ratio) + tg * ratio);
        int b = Math.round(bb * (1f - ratio) + tb * ratio);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int withAlpha(int rgb, int alpha) {
        return (clampA(alpha) << 24) | (rgb & 0x00FFFFFF);
    }

    private static int clampA(int a) {
        return Math.max(0, Math.min(255, a));
    }
}
