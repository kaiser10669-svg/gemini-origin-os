package com.kaiserdev.geminitrigger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Persist a reproducible drawing recipe, never a full-resolution preview. */
final class StudioStyle {
    static final String[] SCENES = {"Затмение", "Шёлк", "Хребты", "Орбиты"};
    static final String[] NAMES = {"Лёд", "Мята", "Лаванда", "Коралл", "Мёд", "Серебро"};
    // Night, shadow, main, rim, highlight.
    private static final int[][] PALETTES = {
        {0xff030712,0xff0d2151,0xff2559dc,0xff67ccff,0xffe6fcff},
        {0xff021313,0xff083935,0xff008c82,0xff59efbd,0xffd9ffef},
        {0xff0c061b,0xff28195e,0xff7345e1,0xffdd9bff,0xfff8efff},
        {0xff140615,0xff4b1236,0xffc23361,0xffff8c84,0xffffe8d6},
        {0xff140c08,0xff492010,0xffc55e22,0xffffba52,0xfffff1cf},
        {0xff05070a,0xff1a2530,0xff677587,0xffc5d6e5,0xfffafcff}
    };
    static final int MAX_FAVORITES = 8;
    static final StudioStyle DEFAULT = new StudioStyle(0,0,17);
    final int scene, palette, seed;

    StudioStyle(int scene, int palette, int seed) {
        this.scene = Math.floorMod(scene, SCENES.length);
        this.palette = Math.floorMod(palette, PALETTES.length);
        this.seed = Math.floorMod(seed, 100000);
    }

    int color(int i) { return PALETTES[palette][i]; }
    StudioStyle scene(int s) { return new StudioStyle(s,palette,seed); }
    StudioStyle palette(int p) { return new StudioStyle(scene,p,seed); }
    StudioStyle reshuffle() { return new StudioStyle(scene,palette,seed * 61 + 1619); }
    String title() { return SCENES[scene] + " · " + NAMES[palette]; }
    String key() { return scene + "-" + palette + "-" + seed; }

    static StudioStyle read(String value) {
        if (value == null || value.length() > 14) return null;
        String[] parts = value.split("-", -1);
        if (parts.length != 3) return null;
        try {
            StudioStyle s = new StudioStyle(Integer.parseInt(parts[0]),Integer.parseInt(parts[1]),Integer.parseInt(parts[2]));
            return s.key().equals(value) ? s : null;
        } catch (NumberFormatException ignored) { return null; }
    }

    static List<StudioStyle> favorites(String value) {
        List<StudioStyle> list = new ArrayList<>();
        if (value != null) for (String token : value.split(",")) {
            StudioStyle s = read(token);
            if (s != null && !list.contains(s)) list.add(s);
            if (list.size() == MAX_FAVORITES) break;
        }
        return list;
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof StudioStyle)) return false;
        StudioStyle s = (StudioStyle) other;
        return s.palette == palette && s.scene == scene && s.seed == seed;
    }

    @Override public int hashCode() { return Objects.hash(scene,palette,seed); }
}
