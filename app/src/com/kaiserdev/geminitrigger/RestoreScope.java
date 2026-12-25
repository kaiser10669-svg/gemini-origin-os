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

    static boolean save(Context c, SetupPlan plan) {
        int before = read(c);
        int next = plan.restoreMask(before);
        return next == before || prefs(c).edit().putInt(KEY, next).commit();
    }
    private RestoreScope() {}
}
