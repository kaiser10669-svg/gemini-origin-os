package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.pm.LauncherApps;
import android.os.Build;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Classify only the profiles represented in this notification snapshot. */
final class BadgeProfiles {
    private static final String CLONE_TYPE = "android.os.usertype.profile.CLONE";
    static final int LEGACY_CLONE = 999;
    private final Map<UserHandle, Boolean> checked = new HashMap<>();
    final Set<Integer> cloneIds = new HashSet<>();

    static boolean isClone(int id, String type) {
        // On older OEM builds the standard profile API is absent.
        if (type == null || type.isEmpty()) return id == LEGACY_CLONE;
        return id > 0 && CLONE_TYPE.equals(type);
    }

    private static String userType(Context ctx, UserHandle user) {
        if (Build.VERSION.SDK_INT < 35) return null;
        try {
            // Both methods are public from API 35. This app still builds with android-34.
            LauncherApps apps = ctx.getSystemService(LauncherApps.class);
            if (apps == null) return null;
            Object info = LauncherApps.class.getMethod("getLauncherUserInfo", UserHandle.class)
                    .invoke(apps, user);
            return info == null ? null : (String) info.getClass().getMethod("getUserType").invoke(info);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return null;
        }
    }

    private boolean check(Context ctx, UserHandle user) {
        Boolean known = checked.get(user);
        if (known != null) return known;
        boolean clone = isClone(user.hashCode(), userType(ctx, user));
        checked.put(user, clone);
        if (clone) cloneIds.add(user.hashCode());
        return clone;
    }

    int resolve(Context ctx, StatusBarNotification sbn) {
        UserHandle owner = android.os.Process.myUserHandle();
        UserHandle posted = sbn.getUser();
        if (posted != null && !posted.equals(owner)) {
            check(ctx, posted);
            return posted.hashCode();
        }
        // A mirrored notification can target the owner but retain the clone's UID.
        if (sbn.getUid() > 0) {
            UserHandle source = UserHandle.getUserHandleForUid(sbn.getUid());
            if (!source.equals(owner) && check(ctx, source)) return source.hashCode();
        }
        return 0;
    }
}
