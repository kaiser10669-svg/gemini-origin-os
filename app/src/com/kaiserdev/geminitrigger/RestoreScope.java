package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;

/** Separate local policy, deliberately excluded from settings export/import. */
public final class RestoreScope {
    private static final String KEY = "scope";
    private static final int LEGACY = SetupPlan.Step.POWER.bit | SetupPlan.Step.GOOGLE.bit;
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("kai_privacy_scope", Context.MODE_PRIVATE);
    }
    private static int read(Context c) {
        try {
            SharedPreferences p = prefs(c);
            if (p.contains(KEY)) return p.getInt(KEY, 0);
            // Existing PC and legacy setups retain their previous repair behaviour.
            return LEGACY;
        } catch (RuntimeException locked) { return 0; }
    }
    public static boolean google(Context c) { return (read(c) & SetupPlan.Step.GOOGLE.bit) != 0; }
    public static boolean power(Context c) { return (read(c) & SetupPlan.Step.POWER.bit) != 0; }

    // A one-time setup (including legacy PC setup) never opts a phone into
    // rewriting the OriginOS power button on update, service reconnect or wake.
    private static final String VIVO_AUTO = "vivo_auto_power_v1";

    public static boolean vivoAuto(Context c) {
        try {
            return power(c) && prefs(c).getBoolean(VIVO_AUTO, false);
        } catch (RuntimeException locked) { return false; }
    }

    static synchronized void setVivoAuto(Context c, boolean on) {
        SharedPreferences.Editor edit = prefs(c).edit().putBoolean(VIVO_AUTO, on);
        if (on) edit.putInt(KEY, read(c) | SetupPlan.Step.POWER.bit);
        edit.apply();
    }

    static synchronized boolean save(Context c, SetupPlan plan) {
        int before = read(c);
        int next = plan.restoreMask(before);
        if (next == before) return true;
        SharedPreferences.Editor edit = prefs(c).edit().putInt(KEY, next);
        if ((next & SetupPlan.Step.POWER.bit) == 0) edit.remove(VIVO_AUTO);
        return edit.commit();
    }
    private RestoreScope() {}
}
