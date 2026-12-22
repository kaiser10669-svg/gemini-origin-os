package com.kaiserdev.geminitrigger;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import java.util.ArrayList;
import java.util.List;

/** A short-lived view of Android's own history. No raw descriptions, traces, IDs or files. */
final class LocalExitHistory {
    static final long DAY = 86_400_000L;
    static final int LIMIT = 12;

    static final class Entry {
        final long time;
        final int reason;

        Entry(long time, int reason) {
            this.time = time;
            this.reason = reason;
        }
    }

    private LocalExitHistory() {}

    // Called off the main thread. Null means the OS denied access, distinct from an empty list.
    static List<Entry> read(Context context) {
        try {
            ActivityManager am = context.getSystemService(ActivityManager.class);
            if (am == null) return null;
            String pkg = context.getPackageName();
            long now = System.currentTimeMillis();
            List<Entry> result = new ArrayList<>();
            for (ApplicationExitInfo exit : am.getHistoricalProcessExitReasons(pkg, 0, LIMIT)) {
                if (exit == null || !pkg.equals(exit.getProcessName())) continue;
                long time = exit.getTimestamp();
                if (time > now - DAY && time <= now) result.add(new Entry(time, exit.getReason()));
            }
            return result;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    // Android orders results newest first. Respect the user's most recent stop.
    static boolean repeatedEvictions(List<Entry> entries, long now) {
        if (entries == null) return false;
        long first = -1;
        for (Entry entry : entries) {
            if (entry.time <= now - DAY || entry.time > now) continue;
            if (entry.reason == ApplicationExitInfo.REASON_USER_REQUESTED
                    || entry.reason == ApplicationExitInfo.REASON_USER_STOPPED) break;
            if (entry.reason != ApplicationExitInfo.REASON_LOW_MEMORY) continue;
            if (first >= 0 && first != entry.time) return true;
            first = entry.time;
        }
        return false;
    }

    static String label(int reason) {
        switch (reason) {
            case ApplicationExitInfo.REASON_LOW_MEMORY: return "Система освободила память";
            case ApplicationExitInfo.REASON_ANR: return "Приложение не отвечало";
            case ApplicationExitInfo.REASON_CRASH:
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return "Сбой приложения";
            case ApplicationExitInfo.REASON_USER_REQUESTED: return "Остановка по запросу пользователя";
            case ApplicationExitInfo.REASON_USER_STOPPED: return "Профиль пользователя остановлен";
            case ApplicationExitInfo.REASON_PACKAGE_UPDATED: return "Обновление приложения";
            case ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE: return "Изменилось состояние приложения";
            case ApplicationExitInfo.REASON_PERMISSION_CHANGE: return "Изменились разрешения";
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "Превышен расход ресурсов";
            default: return "Другая причина";
        }
    }
}
