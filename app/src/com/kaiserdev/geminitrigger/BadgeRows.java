package com.kaiserdev.geminitrigger;

import java.util.ArrayList;
import java.util.Locale;

/** One OriginOS grid scan. Keep only coordinates, never app or folder names. */
final class BadgeRows {
    private static final class Cell {
        final int page, x, top, height;
        Cell(int page, int x, int top, int height) {
            this.page = page;
            this.x = x;
            this.top = top;
            this.height = height;
        }
    }

    private final ArrayList<Cell> cells = new ArrayList<>();
    private final float dp;

    BadgeRows(float density) { dp = density; }

    static boolean folder(String id, CharSequence cls, CharSequence text, CharSequence desc) {
        if (id != null && (id.contains("folder_icon") || id.contains("folder_preview"))) return true;
        if (cls != null && cls.toString().toLowerCase(Locale.ROOT).contains("foldericon")) return true;
        return folderLabel(text) || folderLabel(desc);
    }

    private static boolean folderLabel(CharSequence label) {
        if (label == null || label.length() < 3) return false;
        String s = label.toString().trim().toLowerCase(Locale.ROOT);
        for (String word : FOLDERS) {
            if (s.startsWith(word) && (s.length() == word.length()
                    || " ,:，：".indexOf(s.charAt(word.length())) >= 0)) return true;
        }
        return false;
    }

    private static final String[] FOLDERS = {"папка", "folder", "文件夹", "資料夾"};

    void add(int page, int x, int top, int width, int height) {
        // Only full, labelled app cells. Exclude thumbnails, labels and widgets.
        if (cells.size() < 320 && width >= 44 * dp && width <= 106 * dp
                && height >= 60 * dp && height <= 120 * dp && height >= width * .85f) {
            cells.add(new Cell(page, x, top, height));
        }
    }

    int alignedTop(int page, int x, int top, int width, int height, boolean folder) {
        if (width < 38 * dp || height < 38 * dp || width > 106 * dp || height > 120 * dp) return top;
        // A closed folder can report the preview square instead of the padded cell.
        // Match other columns on this page even if their apps have no notifications.
        int line = top, firstX = 0;
        boolean found = false, confirmed = false, shorter = false;
        for (Cell c : cells) {
            if (page != c.page || Math.abs(c.x - x) < 36 * dp) continue;
            int delta = top - c.top;
            if (Math.abs(delta) <= 2 * dp) return top;
            if (delta < 4 * dp || delta > 14 * dp) continue;
            if (!found) {
                line = c.top;
                firstX = c.x;
                found = true;
            }
            if (Math.abs(c.top - line) > 2 * dp) continue;
            if (Math.abs(c.x - firstX) >= 36 * dp) confirmed = true;
            if (height + 5 * dp <= c.height) shorter = true;
        }
        if (found && (folder || shorter || confirmed)) return line;
        // No other icon in the row. Only a known compact preview has no cell padding.
        if (folder && height <= 59 * dp && Math.abs(width - height) <= 6 * dp) {
            return top - Math.round(9 * dp);
        }
        return top;
    }
}
