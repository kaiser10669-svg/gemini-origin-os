package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

/**
 * Persistent settings, theme palettes, custom background photo storage, and IME status helpers
 * for KaiКлавиатура (KaiKeyboardService).
 */
final class KaiKeyboardPrefs {
    static final String PREFS = "kai_keyboard";
    static final int THEME_GLASS = 0;
    static final int THEME_ANIME = 1;
    static final int THEME_SAKURA = 2;
    static final int THEME_MECHA = 3;
    static final int THEME_SHINOBI = 4;
    static final int THEME_PHOTO = 5;

    static final String[] THEME_NAMES = {
            "Liquid Glass", "Аниме", "Сакура", "Меха", "Шиноби", "Своё фото"
    };

    static final String[] HEIGHT_NAMES = {"Компакт", "Стандарт", "Высокая"};

    static final String[] MASCOT_NAMES = {
            "Авто", "Кошечка", "Кицунэ", "Зайка", "Ведьмочка",
            "Меха", "Пират", "Шиноби", "Самурай", "Без героя"
    };

    static final class ThemeSpec {
        final int bgTop, bgBot;
        final int keyFill, keyPressed, keyStroke;
        final int fnFill, accentFill, accentPressed;
        final int textInk, subInk, accentInk, toolbarBg;
        final int defaultMascotRes;

        ThemeSpec(int bgTop, int bgBot, int keyFill, int keyPressed, int keyStroke,
                  int fnFill, int accentFill, int accentPressed,
                  int textInk, int subInk, int accentInk, int toolbarBg, int defaultMascotRes) {
            this.bgTop = bgTop;
            this.bgBot = bgBot;
            this.keyFill = keyFill;
            this.keyPressed = keyPressed;
            this.keyStroke = keyStroke;
            this.fnFill = fnFill;
            this.accentFill = accentFill;
            this.accentPressed = accentPressed;
            this.textInk = textInk;
            this.subInk = subInk;
            this.accentInk = accentInk;
            this.toolbarBg = toolbarBg;
            this.defaultMascotRes = defaultMascotRes;
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static int theme(Context c) {
        return Math.max(0, Math.min(THEME_NAMES.length - 1, prefs(c).getInt("theme", THEME_ANIME)));
    }

    static void setTheme(Context c, int value) {
        prefs(c).edit().putInt("theme", Math.max(0, Math.min(THEME_NAMES.length - 1, value))).apply();
    }

    static int heightMode(Context c) {
        return Math.max(0, Math.min(2, prefs(c).getInt("height", 1)));
    }

    static void setHeightMode(Context c, int value) {
        prefs(c).edit().putInt("height", Math.max(0, Math.min(2, value))).apply();
    }

    static boolean numberRow(Context c) {
        return prefs(c).getBoolean("num_row", true);
    }

    static void setNumberRow(Context c, boolean enabled) {
        prefs(c).edit().putBoolean("num_row", enabled).apply();
    }

    static boolean haptic(Context c) {
        return prefs(c).getBoolean("haptic", true);
    }

    static void setHaptic(Context c, boolean enabled) {
        prefs(c).edit().putBoolean("haptic", enabled).apply();
    }

    static int mascotMode(Context c) {
        return Math.max(0, Math.min(MASCOT_NAMES.length - 1, prefs(c).getInt("mascot", 0)));
    }

    static void setMascotMode(Context c, int mode) {
        prefs(c).edit().putInt("mascot", Math.max(0, Math.min(MASCOT_NAMES.length - 1, mode))).apply();
    }

    static boolean isRussian(Context c) {
        return !"en".equals(prefs(c).getString("lang", "ru"));
    }

    static void setRussian(Context c, boolean ru) {
        prefs(c).edit().putString("lang", ru ? "ru" : "en").apply();
    }

    static ThemeSpec spec(int theme) {
        switch (theme) {
            case THEME_GLASS:
                return new ThemeSpec(
                        0xFF0E1525, 0xFF070B14,
                        0x2CFFFFFF, 0x528FD8FF, 0x38FFFFFF,
                        0x1C98B8E0, 0xFF78CEFF, 0xFFA4E0FF,
                        0xFFF5F8FF, 0xFFA9BBD8, 0xFF07111F, 0x22050812,
                        0);
            case THEME_SAKURA:
                return new ThemeSpec(
                        0xFFFCEAF5, 0xFFEBDCF8,
                        0xC4FFFFFF, 0xE8FFCFE6, 0x90E2A8D2,
                        0xB8F4D8EE, 0xFFE65B9C, 0xFFFF7CB8,
                        0xFF2E1844, 0xFF6B4886, 0xFFFFFFFF, 0x44F2C6E4,
                        R.drawable.anime_peek_sakura);
            case THEME_MECHA:
                return new ThemeSpec(
                        0xFF0B1324, 0xFF050912,
                        0xBC16233C, 0xE61F3B66, 0x6A4AD8FF,
                        0xB4101A2F, 0xFF29C2FF, 0xFF66D9FF,
                        0xFFEBF6FF, 0xFF79B4D8, 0xFF041320, 0x55081428,
                        R.drawable.anime_mecha_cobalt);
            case THEME_SHINOBI:
                return new ThemeSpec(
                        0xFF141118, 0xFF0A080E,
                        0xBC231D2A, 0xE6473026, 0x62FF8C3B,
                        0xB41A1522, 0xFFFF7A26, 0xFFFF9E54,
                        0xFFFFF4EA, 0xFFC7A894, 0xFF180A02, 0x50120B16,
                        R.drawable.anime_shinobi_toad);
            case THEME_PHOTO:
                return new ThemeSpec(
                        0xFF101522, 0xFF070A12,
                        0x78101624, 0xB8325484, 0x58FFFFFF,
                        0x880B101C, 0xD876CFFF, 0xF0A0E0FF,
                        0xFFFFFFFF, 0xFFD4E2FA, 0xFF07101C, 0x70060912,
                        0);
            case THEME_ANIME:
            default:
                return new ThemeSpec(
                        0xFF141932, 0xFF0B0E20,
                        0xBA21294C, 0xE636457A, 0x728CD8FF,
                        0xB219203E, 0xFF6DD4FF, 0xFF9EE4FF,
                        0xFFF4F7FF, 0xFFA2B5DE, 0xFF091224, 0x4C0A0D1C,
                        R.drawable.anime_peek_neko);
        }
    }

    static int mascotDrawable(Context c, int theme) {
        int mode = mascotMode(c);
        switch (mode) {
            case 1: return R.drawable.anime_peek_neko;
            case 2: return R.drawable.anime_peek_fox;
            case 3: return R.drawable.anime_peek_bunny;
            case 4: return R.drawable.anime_peek_witch;
            case 5: return R.drawable.anime_mecha_cobalt;
            case 6: return R.drawable.anime_pirate_captain;
            case 7: return R.drawable.anime_shinobi_toad;
            case 8: return R.drawable.anime_samurai_spiritdog;
            case 9: return 0;
            default: return spec(theme).defaultMascotRes;
        }
    }

    static File photoFile(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "kai_kbd_bg.jpg");
    }

    static boolean hasCustomPhoto(Context c) {
        File f = photoFile(c);
        return f.isFile() && f.length() > 100;
    }

    static Bitmap loadCustomPhoto(Context c) {
        File f = photoFile(c);
        if (!f.isFile()) return null;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean saveCustomPhoto(Context c, Uri uri) {
        if (uri == null) return false;
        try (InputStream boundsIn = c.getContentResolver().openInputStream(uri)) {
            if (boundsIn == null) return false;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(boundsIn, null, o);
            int sample = 1;
            while (o.outWidth / sample > 1400 || o.outHeight / sample > 1400) sample *= 2;
            Bitmap raw;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in == null) return false;
                BitmapFactory.Options dec = new BitmapFactory.Options();
                dec.inSampleSize = sample;
                raw = BitmapFactory.decodeStream(in, null, dec);
            }
            if (raw == null) return false;
            int targetW = 960, targetH = 560;
            float scale = Math.max((float) targetW / raw.getWidth(), (float) targetH / raw.getHeight());
            int sw = Math.max(1, Math.round(raw.getWidth() * scale));
            int sh = Math.max(1, Math.round(raw.getHeight() * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(raw, sw, sh, true);
            if (scaled != raw) raw.recycle();
            int x0 = Math.max(0, (sw - targetW) / 2);
            int y0 = Math.max(0, (sh - targetH) / 2);
            Bitmap cropped = Bitmap.createBitmap(scaled, x0, y0,
                    Math.min(targetW, sw - x0), Math.min(targetH, sh - y0));
            if (cropped != scaled) scaled.recycle();
            try (FileOutputStream out = new FileOutputStream(photoFile(c))) {
                cropped.compress(Bitmap.CompressFormat.JPEG, 88, out);
            }
            cropped.recycle();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isEnabled(Context c) {
        try {
            InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm == null) return false;
            List<InputMethodInfo> list = imm.getEnabledInputMethodList();
            if (list == null) return false;
            String pkg = c.getPackageName();
            for (InputMethodInfo info : list) {
                if (pkg.equals(info.getPackageName())) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    static boolean isSelected(Context c) {
        try {
            String cur = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            return cur != null && cur.contains(c.getPackageName());
        } catch (Throwable ignored) {
            return false;
        }
    }
}
