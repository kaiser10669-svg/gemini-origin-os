package com.kaiserdev.geminitrigger;

/**
 * Immutable on-device icon styling recipe shared between Style Studio preview,
 * GlassHome widgets (4x6, 5x9, docks), and custom pinned shortcuts.
 */
final class IconRecipe {
    static final int MAT_GLASS = 0;
    static final int MAT_CRYSTAL = 1;
    static final int MAT_NEON = 2;
    static final int MAT_AURORA = 3;
    static final int MAT_GRAPHITE = 4;
    static final int MAT_TINTED = 5;
    static final int MAT_CERAMIC = 6;
    static final int MAT_ULTRA = 7;
    static final int MAT_ANIME = 8;
    static final int MAT_SAKURA = 9;

    static final int SHAPE_SQUIRCLE = 0;
    static final int SHAPE_CIRCLE = 1;
    static final int SHAPE_LEAF = 2;
    static final int SHAPE_SQUARE = 3;
    static final int SHAPE_ULTRA = 4;

    static final int LOGO_COLOR = 0;
    static final int LOGO_TINT = 1;
    static final int LOGO_SILVER = 2;

    static final int SCALE_COMPACT = 0;
    static final int SCALE_BALANCED = 1;
    static final int SCALE_BOLD = 2;

    static final int GLOW_LOW = 0;
    static final int GLOW_MED = 1;
    static final int GLOW_HIGH = 2;

    static final int SCOPE_SMART = 0;
    static final int SCOPE_ALL = 1;
    static final int SCOPE_STOCK = 2;

    static final String[] MATERIAL_NAMES = {
            "Стекло", "Кристалл", "Неон", "Аврора", "Графит", "В тон", "Керамика",
            "Ультра S", "Аниме", "Сакура"
    };
    static final String[] SHAPE_NAMES = {"Мягкий", "Ультра", "Круг", "Капля", "Квадрат"};
    static final String[] LOGO_NAMES = {"Цветной", "Монохром", "Серебро"};
    static final String[] SCALE_NAMES = {"Компакт", "Баланс", "Крупно"};
    static final String[] GLOW_NAMES = {"Тихий", "Средний", "Яркий"};
    static final String[] SCOPE_NAMES = {"Умный", "Все значки", "Как есть"};

    static final String[] PRESET_NAMES = {
            "Liquid Glass", "Кристалл", "Неон",
            "Монохром", "Аврора 3D", "Керамика",
            "Ультра S", "Аниме", "Сакура"
    };
    static final IconRecipe[] PRESETS = {
            new IconRecipe(MAT_GLASS, SHAPE_SQUIRCLE, LOGO_COLOR, SCALE_BALANCED, GLOW_MED, SCOPE_SMART),
            new IconRecipe(MAT_CRYSTAL, SHAPE_SQUIRCLE, LOGO_SILVER, SCALE_BALANCED, GLOW_HIGH, SCOPE_ALL),
            new IconRecipe(MAT_NEON, SHAPE_SQUIRCLE, LOGO_COLOR, SCALE_BALANCED, GLOW_HIGH, SCOPE_ALL),
            new IconRecipe(MAT_GRAPHITE, SHAPE_SQUIRCLE, LOGO_TINT, SCALE_BALANCED, GLOW_MED, SCOPE_ALL),
            new IconRecipe(MAT_AURORA, SHAPE_SQUIRCLE, LOGO_COLOR, SCALE_BALANCED, GLOW_MED, SCOPE_ALL),
            new IconRecipe(MAT_CERAMIC, SHAPE_SQUIRCLE, LOGO_COLOR, SCALE_BALANCED, GLOW_MED, SCOPE_ALL),
            new IconRecipe(MAT_ULTRA, SHAPE_ULTRA, LOGO_COLOR, SCALE_BALANCED, GLOW_MED, SCOPE_ALL),
            new IconRecipe(MAT_ANIME, SHAPE_CIRCLE, LOGO_COLOR, SCALE_BALANCED, GLOW_HIGH, SCOPE_ALL),
            new IconRecipe(MAT_SAKURA, SHAPE_CIRCLE, LOGO_COLOR, SCALE_BALANCED, GLOW_MED, SCOPE_ALL),
    };

    static final IconRecipe DEFAULT = PRESETS[0];

    final int material;
    final int shape;
    final int logoMode;
    final int scale;
    final int glow;
    final int scope;

    IconRecipe(int material, int shape, int logoMode, int scale, int glow, int scope) {
        this.material = clamp(material, 0, MATERIAL_NAMES.length - 1);
        this.shape = clamp(shape, 0, 4);
        this.logoMode = clamp(logoMode, 0, LOGO_NAMES.length - 1);
        this.scale = clamp(scale, 0, SCALE_NAMES.length - 1);
        this.glow = clamp(glow, 0, GLOW_NAMES.length - 1);
        this.scope = clamp(scope, 0, SCOPE_NAMES.length - 1);
    }

    IconRecipe withMaterial(int v) { return new IconRecipe(v, shape, logoMode, scale, glow, scope); }
    IconRecipe withShape(int v) { return new IconRecipe(material, v, logoMode, scale, glow, scope); }
    IconRecipe withLogoMode(int v) { return new IconRecipe(material, shape, v, scale, glow, scope); }
    IconRecipe withScale(int v) { return new IconRecipe(material, shape, logoMode, v, glow, scope); }
    IconRecipe withGlow(int v) { return new IconRecipe(material, shape, logoMode, scale, v, scope); }
    IconRecipe withScope(int v) { return new IconRecipe(material, shape, logoMode, scale, glow, v); }

    /** Maps UI shape button index (0..4) to SHAPE_* constant and vice versa. */
    static int shapeFromUiIndex(int uiIdx) {
        switch (uiIdx) {
            case 1: return SHAPE_ULTRA;
            case 2: return SHAPE_CIRCLE;
            case 3: return SHAPE_LEAF;
            case 4: return SHAPE_SQUARE;
            default: return SHAPE_SQUIRCLE;
        }
    }

    int shapeToUiIndex() {
        switch (shape) {
            case SHAPE_ULTRA: return 1;
            case SHAPE_CIRCLE: return 2;
            case SHAPE_LEAF: return 3;
            case SHAPE_SQUARE: return 4;
            default: return 0;
        }
    }

    float emblemFraction() {
        return scale == SCALE_COMPACT ? 0.50f : (scale == SCALE_BOLD ? 0.66f : 0.58f);
    }

    float glowFactor() {
        return glow == GLOW_LOW ? 0.45f : (glow == GLOW_HIGH ? 1.45f : 1.0f);
    }

    int panelDrawable() {
        if (material == MAT_CRYSTAL) return R.drawable.lumi_panel_crystal;
        if (material == MAT_NEON) return R.drawable.lumi_panel_neon;
        if (material == MAT_GRAPHITE) return R.drawable.lumi_panel_graphite;
        if (material == MAT_CERAMIC) return R.drawable.lumi_panel_ceramic;
        if (material == MAT_ULTRA) return R.drawable.lumi_panel_ultra;
        if (material == MAT_ANIME) return R.drawable.lumi_panel_anime;
        if (material == MAT_SAKURA) return R.drawable.lumi_panel_sakura;
        return R.drawable.lumi_glass_panel;
    }

    boolean isLightSurface() {
        return material == MAT_CERAMIC || material == MAT_SAKURA;
    }

    boolean isAnimeChibi() {
        return (material == MAT_ANIME || material == MAT_SAKURA)
                && logoMode == LOGO_COLOR && scope != SCOPE_STOCK;
    }

    int matchingPreset() {
        for (int i = 0; i < PRESETS.length; i++) {
            IconRecipe p = PRESETS[i];
            if (p.material == material && p.logoMode == logoMode && p.scope == scope && p.glow == glow) {
                return i;
            }
        }
        return -1;
    }

    String key() {
        return material + "-" + shape + "-" + logoMode + "-" + scale + "-" + glow + "-" + scope;
    }

    static IconRecipe parse(String raw, IconRecipe fallback) {
        if (raw == null || raw.isEmpty()) return fallback != null ? fallback : DEFAULT;
        String[] parts = raw.split("-");
        if (parts.length < 6) return fallback != null ? fallback : DEFAULT;
        try {
            return new IconRecipe(
                    Integer.parseInt(parts[0]),
                    Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]),
                    Integer.parseInt(parts[3]),
                    Integer.parseInt(parts[4]),
                    Integer.parseInt(parts[5])
            );
        } catch (NumberFormatException ignored) {
            return fallback != null ? fallback : DEFAULT;
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
