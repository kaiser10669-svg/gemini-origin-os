package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;

/**
 * Studio Typography System for Gemini by kaiser (Manrope + JetBrains Mono).
 *
 * Custom UI fonts replace the default Manrope family only:
 *  - Manrope (Regular 400 / Medium 500 / SemiBold 600 / Bold 700) for all UI text & Cyrillic clarity.
 *  - JetBrains Mono (Medium 500 / SemiBold 600) strictly for live telemetry & numeric data (W, V, A, ms, %, °C).
 */
public final class AppTypography {

    private static volatile Typeface sRegular;
    private static volatile Typeface sMedium;
    private static volatile Typeface sSemiBold;
    private static volatile Typeface sBold;
    private static volatile Typeface sMonoMedium;
    private static volatile Typeface sMonoSemiBold;

    private AppTypography() {
    }

    private static volatile boolean checkedFont;
    static final int FILE = 4, KAI = 5;
    static final String[] STYLES = {"Manrope","Книжный","Узкий","Моно","Свой файл","Kai 01"};
    private static volatile int family;

    private static android.content.SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("desktop_studio",Context.MODE_PRIVATE);
    }

    static int activeFamily() { return family; }
    static boolean hasFile(Context context) { return activeFile(context).isFile(); }

    static Typeface preview(Context context,int id) {
        switch (id) {
            case 0: return context.getResources().getFont(R.font.manrope_regular);
            case 1: return Typeface.SERIF;
            case 2: return Typeface.create("sans-serif-condensed",Typeface.NORMAL);
            case 3: return monoMedium(context);
            case KAI: return context.getResources().getFont(R.font.kai_01);
            case FILE:
                File active = activeFile(context);
                return active.isFile() && active.length() <= FontFile.LIMIT
                        ? new Typeface.Builder(active).build() : null;
            default: return null;
        }
    }

    private static File activeFile(Context context) {
        return new File(context.getFilesDir(), "custom-ui.font");
    }

    private static synchronized void loadFont(Context context) {
        if (checkedFont || !BootReceiver.isUserStorageUnlocked(context)) return;
        try {
            // Older versions indicated an active imported face solely by the file.
            int selected = prefs(context).getInt("font",hasFile(context) ? FILE : 0);
            Typeface loaded = selected == 0 ? null : preview(context,selected);
            if (loaded != null) {
                setFamily(loaded);
                family = selected;
            }
        } catch (RuntimeException ignored) {
            // A missing or unreadable local font must never block startup.
        }
        checkedFont = true;
    }

    private static void setFamily(Typeface base) {
        sRegular = base != null ? Typeface.create(base, 400, false) : null;
        sMedium = base != null ? Typeface.create(base, 500, false) : null;
        sSemiBold = base != null ? Typeface.create(base, 600, false) : null;
        sBold = base != null ? Typeface.create(base, 700, false) : null;
    }

    // Preview files live in the app cache on the same volume. Rename keeps the old
    // file intact on failure and avoids overwriting a live memory-mapped typeface.
    static synchronized void useFont(Context context, int choice, File staged, Typeface preview) throws IOException {
        if (choice < 0 || choice >= STYLES.length || (choice != 0 && preview == null)) {
            throw new IOException("Missing preview");
        }
        if (staged != null && (choice != FILE || !staged.renameTo(activeFile(context)))) {
            throw new IOException("Cannot install font");
        }
        prefs(context).edit().putInt("font",choice).apply();
        setFamily(choice == 0 ? null : preview);
        family = choice;
        checkedFont = true;
        warmUp(context);
    }

    static synchronized void deleteImport(Context context) throws IOException {
        File file = activeFile(context);
        if (file.exists() && !file.delete()) throw new IOException("Cannot delete font");
        if (family == FILE) useFont(context,0,null,null);
    }

    public static void warmUp(Context context) {
        if (context == null) return;
        regular(context);
        medium(context);
        semiBold(context);
        bold(context);
        monoMedium(context);
        monoSemiBold(context);
    }

    public static Typeface regular(Context context) {
        if (!checkedFont && context != null) loadFont(context);
        if (sRegular == null && context != null) {
            try {
                sRegular = context.getResources().getFont(R.font.manrope_regular);
            } catch (Throwable ignored) {
                sRegular = Typeface.create("sans-serif", Typeface.NORMAL);
            }
        }
        return sRegular != null ? sRegular : Typeface.SANS_SERIF;
    }

    public static Typeface medium(Context context) {
        if (!checkedFont && context != null) loadFont(context);
        if (sMedium == null && context != null) {
            try {
                sMedium = context.getResources().getFont(R.font.manrope_medium);
            } catch (Throwable ignored) {
                sMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            }
        }
        return sMedium != null ? sMedium : Typeface.SANS_SERIF;
    }

    public static Typeface semiBold(Context context) {
        if (!checkedFont && context != null) loadFont(context);
        if (sSemiBold == null && context != null) {
            try {
                sSemiBold = context.getResources().getFont(R.font.manrope_semibold);
            } catch (Throwable ignored) {
                sSemiBold = Typeface.create("sans-serif-medium", Typeface.BOLD);
            }
        }
        return sSemiBold != null ? sSemiBold : Typeface.DEFAULT_BOLD;
    }

    public static Typeface bold(Context context) {
        if (!checkedFont && context != null) loadFont(context);
        if (sBold == null && context != null) {
            try {
                sBold = context.getResources().getFont(R.font.manrope_bold);
            } catch (Throwable ignored) {
                sBold = Typeface.create("sans-serif", Typeface.BOLD);
            }
        }
        return sBold != null ? sBold : Typeface.DEFAULT_BOLD;
    }

    public static Typeface monoMedium(Context context) {
        if (sMonoMedium == null && context != null) {
            try {
                sMonoMedium = context.getResources().getFont(R.font.jetbrains_mono_medium);
            } catch (Throwable ignored) {
                sMonoMedium = Typeface.MONOSPACE;
            }
        }
        return sMonoMedium != null ? sMonoMedium : Typeface.MONOSPACE;
    }

    public static Typeface monoSemiBold(Context context) {
        if (sMonoSemiBold == null && context != null) {
            try {
                sMonoSemiBold = context.getResources().getFont(R.font.jetbrains_mono_semibold);
            } catch (Throwable ignored) {
                sMonoSemiBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
            }
        }
        return sMonoSemiBold != null ? sMonoSemiBold : Typeface.MONOSPACE;
    }

    public static Typeface regular() {
        return sRegular != null ? sRegular : Typeface.SANS_SERIF;
    }

    public static Typeface medium() {
        return sMedium != null ? sMedium : Typeface.SANS_SERIF;
    }

    public static Typeface semiBold() {
        return sSemiBold != null ? sSemiBold : Typeface.DEFAULT_BOLD;
    }

    public static Typeface bold() {
        return sBold != null ? sBold : Typeface.DEFAULT_BOLD;
    }

    public static Typeface monoMedium() {
        return sMonoMedium != null ? sMonoMedium : Typeface.MONOSPACE;
    }

    public static Typeface monoSemiBold() {
        return sMonoSemiBold != null ? sMonoSemiBold : Typeface.MONOSPACE;
    }

    // ==================== SEMANTIC TYPE ROLES ====================

    public static void applyDisplayTitle(TextView tv) {
        tv.setTypeface(bold(tv.getContext()));
        tv.setTextSize(23f);
        tv.setLetterSpacing(-0.025f);
        tv.setTextColor(EliteUiComponents.COL_INK);
    }

    public static void applyModalTitle(TextView tv) {
        tv.setTypeface(semiBold(tv.getContext()));
        tv.setTextSize(18f);
        tv.setLetterSpacing(-0.02f);
        tv.setTextColor(EliteUiComponents.COL_INK);
    }

    public static void applySectionLabel(TextView tv) {
        tv.setTypeface(semiBold(tv.getContext()));
        tv.setTextSize(11.8f);
        tv.setLetterSpacing(0.05f);
        tv.setTextColor(0xFFE0E7F5);
    }

    public static void applyRowTitle(TextView tv) {
        tv.setTypeface(medium(tv.getContext()));
        tv.setTextSize(14.5f);
        tv.setLetterSpacing(-0.01f);
        tv.setTextColor(EliteUiComponents.COL_INK);
    }

    public static void applyCardTitle(TextView tv) {
        tv.setTypeface(semiBold(tv.getContext()));
        tv.setTextSize(15f);
        tv.setLetterSpacing(-0.015f);
        tv.setTextColor(EliteUiComponents.COL_INK);
    }

    public static void applyBody(TextView tv) {
        tv.setTypeface(regular(tv.getContext()));
        tv.setTextSize(12.5f);
        tv.setTextColor(EliteUiComponents.COL_SECONDARY);
    }

    public static void applyCaption(TextView tv) {
        tv.setTypeface(medium(tv.getContext()));
        tv.setTextSize(11f);
        tv.setTextColor(EliteUiComponents.COL_TERTIARY);
    }

    public static void applyMonoData(TextView tv, float sizeSp, boolean bold) {
        tv.setTypeface(bold ? monoSemiBold(tv.getContext()) : monoMedium(tv.getContext()));
        tv.setTextSize(sizeSp);
        tv.setFontFeatureSettings("tnum");
    }

    public static void applyButtonLabel(TextView tv, float sizeSp) {
        tv.setTypeface(semiBold(tv.getContext()));
        tv.setTextSize(sizeSp);
        tv.setLetterSpacing(-0.01f);
    }
}
