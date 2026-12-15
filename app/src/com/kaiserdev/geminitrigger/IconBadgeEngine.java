package com.kaiserdev.geminitrigger;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Zero-battery Icon Notification Badge Engine for OriginOS & ColorOS:
 *  - Accurately computes unread counts from active StatusBarNotifications (handles Telegram/WhatsApp
 *    MessagingStyle arrays, InboxStyle lines, and group-summary deduplication).
 *  - Pushes native Vivo launcher badge updates (launcher.action.CHANGE_APPLICATION_NOTIFICATION_NUM)
 *    directly and via privileged Shizuku shell when available.
 *  - Drives the precision HomeBadgeOverlayController on stock com.bbk.launcher2 for any chosen apps.
 *  - Cleanly disables annoying stock badges on SMS (com.android.mms / Google Messages) or globally via
 *    Android's secure notification_badging setting (0% background drain).
 */
public final class IconBadgeEngine {

    private static final String TAG = "IconBadgeEngine";
    private static final String PREFS = "kai_icon_badges_v1";
    private static final String KEY_ENABLED = "badges_enabled";
    private static final String KEY_STYLE = "badges_style"; // 0 = numbers (1, 5, 99+), 1 = dot
    private static final String KEY_ENABLED_PKGS = "enabled_pkgs";
    private static final String KEY_MUTED_PKGS = "muted_pkgs";
    private static final String KEY_INIT_DONE = "defaults_seeded";
    private static final String KEY_V2_MESSENGERS_SEEDED = "defaults_v2_messengers_seeded";

    public static final int STYLE_NUMBER = 0;
    public static final int STYLE_DOT = 1;

    private static final String VIVO_LAUNCHER_PKG = "com.bbk.launcher2";
    private static final String VIVO_BADGE_ACTION = "launcher.action.CHANGE_APPLICATION_NOTIFICATION_NUM";
    private static final String VIVO_ABE_BADGE_ACTION = "abe.action.CHANGE_APPLICATION_NOTIFICATION_NUM";
    private static final int FLAG_RECEIVER_INCLUDE_BACKGROUND = 0x01000000;

    public static final List<String> SMS_PACKAGES = Collections.unmodifiableList(Arrays.asList(
            "com.android.mms",
            "com.google.android.apps.messaging",
            "com.vivo.message",
            "com.android.messaging"
    ));

    public static final List<String> DEFAULT_MESSENGER_PKGS = Collections.unmodifiableList(Arrays.asList(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram",
            "tw.nekomimi.nekogram",
            "xyz.nextalone.nagram",
            "uz.unnarsx.cherrygram",
            "com.radolyn.ayugram",
            "com.exteragram.messenger",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.vkontakte.android",
            "com.vk.im",
            "ua.itaysonlab.vkx",
            "com.viber.voip",
            "com.discord",
            "com.instagram.android",
            "com.google.android.gm",
            "ru.yandex.mail",
            "ru.mail.mailapp",
            "com.maxmessenger",
            "ru.oneme.app"
    ));

    private static final String[] V2_EXTRA_MESSENGERS = {
            "com.maxmessenger",
            "ua.itaysonlab.vkx",
            "tw.nekomimi.nekogram",
            "xyz.nextalone.nagram"
    };

    /** Pure-JVM notification record for unit-testing exact unread counting & group deduplication. */
    public static final class NotifRecord {
        public final String pkg;
        public final String key;
        public final String groupKey;
        public final boolean isGroupSummary;
        public final boolean isOngoingOrService;
        public final int explicitNumber;
        public final int messagingStyleCount;
        public final int inboxLinesCount;

        public NotifRecord(String pkg, String groupKey, boolean isGroupSummary,
                           boolean isOngoingOrService, int explicitNumber,
                           int messagingStyleCount, int inboxLinesCount) {
            this(pkg, groupKey, isGroupSummary, isOngoingOrService, explicitNumber,
                    messagingStyleCount, inboxLinesCount, 0);
        }

        public NotifRecord(String pkg, String groupKey, boolean isGroupSummary,
                           boolean isOngoingOrService, int explicitNumber,
                           int messagingStyleCount, int inboxLinesCount, int profile) {
            this.pkg = pkg != null ? pkg : "";
            this.key = profile > 0 ? this.pkg + "@" + profile : this.pkg;
            this.groupKey = groupKey != null ? groupKey : "";
            this.isGroupSummary = isGroupSummary;
            this.isOngoingOrService = isOngoingOrService;
            this.explicitNumber = explicitNumber;
            this.messagingStyleCount = messagingStyleCount;
            this.inboxLinesCount = inboxLinesCount;
        }
    }

    private static final ExecutorService SHELL_EXEC = Executors.newSingleThreadExecutor();
    private static final ConcurrentHashMap<String, Integer> LIVE_COUNTS = new ConcurrentHashMap<String, Integer>();
    private static final ConcurrentHashMap<String, Integer> PREVIEW_COUNTS = new ConcurrentHashMap<String, Integer>();
    private static volatile long previewUntilMs = 0L;

    public interface CountChangeListener {
        void onBadgeCountsChanged();
    }

    private static volatile CountChangeListener uiListener;

    private IconBadgeEngine() {
    }

    public static void setUiListener(CountChangeListener l) {
        uiListener = l;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void ensureDefaultsSeeded(Context ctx) {
        if (ctx == null) return;
        SharedPreferences sp = prefs(ctx);
        if (sp.getBoolean(KEY_INIT_DONE, false)) {
            if (!sp.getBoolean(KEY_V2_MESSENGERS_SEEDED, false)) {
                Set<String> existing = sp.getStringSet(KEY_ENABLED_PKGS, null);
                Set<String> next = existing != null ? new LinkedHashSet<String>(existing) : new LinkedHashSet<String>();
                Set<String> muted = sp.getStringSet(KEY_MUTED_PKGS, null);
                PackageManager pm = ctx.getPackageManager();
                for (String pkg : V2_EXTRA_MESSENGERS) {
                    if (muted != null && muted.contains(pkg)) continue;
                    try {
                        pm.getApplicationInfo(pkg, 0);
                        next.add(pkg);
                    } catch (Throwable ignored) {
                    }
                }
                sp.edit()
                        .putStringSet(KEY_ENABLED_PKGS, next)
                        .putBoolean(KEY_V2_MESSENGERS_SEEDED, true)
                        .apply();
            }
            return;
        }
        Set<String> defaults = new LinkedHashSet<String>();
        PackageManager pm = ctx.getPackageManager();
        for (String pkg : DEFAULT_MESSENGER_PKGS) {
            try {
                pm.getApplicationInfo(pkg, 0);
                defaults.add(pkg);
            } catch (Throwable ignored) {
            }
        }
        if (defaults.isEmpty()) {
            defaults.add("org.telegram.messenger");
            defaults.add("com.whatsapp");
        }
        sp.edit()
                .putStringSet(KEY_ENABLED_PKGS, defaults)
                .putBoolean(KEY_INIT_DONE, true)
                .putBoolean(KEY_V2_MESSENGERS_SEEDED, true)
                .apply();
    }

    public static boolean isEnabled(Context ctx) {
        if (ctx == null) return false;
        return prefs(ctx).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        ensureDefaultsSeeded(ctx);
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
        notifyChanged(ctx);
    }

    public static int getBadgeStyle(Context ctx) {
        if (ctx == null) return STYLE_NUMBER;
        return prefs(ctx).getInt(KEY_STYLE, STYLE_NUMBER);
    }

    public static void setBadgeStyle(Context ctx, int style) {
        if (ctx == null) return;
        prefs(ctx).edit().putInt(KEY_STYLE, style == STYLE_DOT ? STYLE_DOT : STYLE_NUMBER).apply();
        notifyChanged(ctx);
    }

    public static Set<String> getEnabledPackages(Context ctx) {
        if (ctx == null) return Collections.emptySet();
        ensureDefaultsSeeded(ctx);
        Set<String> saved = prefs(ctx).getStringSet(KEY_ENABLED_PKGS, null);
        return saved != null ? new LinkedHashSet<String>(saved) : new LinkedHashSet<String>();
    }

    public static void setPackageEnabled(Context ctx, String pkg, boolean enabled) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return;
        Set<String> cur = getEnabledPackages(ctx);
        if (enabled) {
            cur.add(pkg);
            // Enabling counter automatically removes from muted list
            setPackageMutedInternal(ctx, pkg, false);
        } else {
            cur.remove(pkg);
        }
        prefs(ctx).edit().putStringSet(KEY_ENABLED_PKGS, cur).apply();
        if (!enabled) {
            pushNativeVivoBadge(ctx, pkg, 0);
        } else {
            int cnt = getLiveCount(pkg);
            if (cnt > 0) pushNativeVivoBadge(ctx, pkg, cnt);
        }
        notifyChanged(ctx);
    }

    public static Set<String> getMutedPackages(Context ctx) {
        if (ctx == null) return Collections.emptySet();
        Set<String> saved = prefs(ctx).getStringSet(KEY_MUTED_PKGS, null);
        return saved != null ? new LinkedHashSet<String>(saved) : new LinkedHashSet<String>();
    }

    private static void setPackageMutedInternal(Context ctx, String pkg, boolean muted) {
        Set<String> cur = getMutedPackages(ctx);
        if (muted) cur.add(pkg); else cur.remove(pkg);
        prefs(ctx).edit().putStringSet(KEY_MUTED_PKGS, cur).apply();
    }

    public static void setPackageMuted(Context ctx, String pkg, boolean muted) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return;
        setPackageMutedInternal(ctx, pkg, muted);
        if (muted) {
            Set<String> en = getEnabledPackages(ctx);
            if (en.remove(pkg)) {
                prefs(ctx).edit().putStringSet(KEY_ENABLED_PKGS, en).apply();
            }
            pushNativeVivoBadge(ctx, pkg, 0);
        }
        notifyChanged(ctx);
    }

    public static boolean isSmsBadgeMuted(Context ctx) {
        Set<String> muted = getMutedPackages(ctx);
        for (String p : SMS_PACKAGES) {
            if (muted.contains(p)) return true;
        }
        return false;
    }

    public static void setSmsBadgeMuted(Context ctx, boolean muted) {
        if (ctx == null) return;
        for (String p : SMS_PACKAGES) {
            setPackageMutedInternal(ctx, p, muted);
            if (muted) {
                pushNativeVivoBadge(ctx, p, 0);
            }
        }
        if (muted) {
            Set<String> en = getEnabledPackages(ctx);
            boolean changed = false;
            for (String p : SMS_PACKAGES) {
                if (en.remove(p)) changed = true;
            }
            if (changed) {
                prefs(ctx).edit().putStringSet(KEY_ENABLED_PKGS, en).apply();
            }
        }
        notifyChanged(ctx);
    }

    /** Reads Android's global notification_badging AND OriginOS's show_badge_visible settings (1=ON, 0=OFF). */
    public static boolean isSystemNotificationBadgingEnabled(Context ctx) {
        if (ctx == null) return true;
        try {
            boolean secOn = Settings.Secure.getInt(ctx.getContentResolver(), "notification_badging", 1) != 0;
            boolean vivoOn = Settings.Global.getInt(ctx.getContentResolver(), "show_badge_visible", 1) != 0;
            return secOn && vivoOn;
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * Toggles Android's global notification_badging AND OriginOS's show_badge_visible settings
     * (0 = hides ALL stock Vivo counters including SMS while KaiAssist's own badges still render
     * cleanly ONLY for your selected apps!).
     */
    public static boolean setSystemNotificationBadging(final Context ctx, final boolean enabled) {
        if (ctx == null) return false;
        final int val = enabled ? 1 : 0;
        try {
            if (ctx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == PackageManager.PERMISSION_GRANTED) {
                Settings.Secure.putInt(ctx.getContentResolver(), "notification_badging", val);
                try {
                    Settings.Global.putInt(ctx.getContentResolver(), "show_badge_visible", val);
                } catch (Throwable ignored) {
                }
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            final Context app = ctx.getApplicationContext();
            SHELL_EXEC.execute(new Runnable() {
                @Override
                public void run() {
                    ShizukuHelper.exec(app,
                            "settings put secure notification_badging " + val
                                    + "; settings put global show_badge_visible " + val);
                }
            });
            return true;
        }
        return false;
    }

    /** Checks whether KaiNotificationListenerService is enabled in Android's enabled_notification_listeners. */
    public static boolean isNotificationListenerGranted(Context ctx) {
        if (ctx == null) return false;
        try {
            String flat = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
            if (flat == null || flat.isEmpty()) return false;
            String needle = ctx.getPackageName() + "/" + KaiNotificationListenerService.class.getName();
            String shortNeedle = ctx.getPackageName() + "/.KaiNotificationListenerService";
            return flat.contains(needle) || flat.contains(shortNeedle);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Zero-click auto-grant of NotificationListener via Shizuku (falls back to system settings otherwise). */
    public static boolean grantNotificationListenerViaShizuku(final Context ctx) {
        if (ctx == null || !ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) return false;
        final String comp = ctx.getPackageName() + "/" + KaiNotificationListenerService.class.getName();
        final Context app = ctx.getApplicationContext();
        SHELL_EXEC.execute(new Runnable() {
            @Override
            public void run() {
                ShizukuHelper.exec(app, "cmd notification allow_listener " + comp);
            }
        });
        return true;
    }

    /** Opens the exact system per-app notification badge settings screen (e.g. for SMS com.android.mms). */
    public static void openAppNotificationSettings(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return;
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + pkg));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            } catch (Throwable ignored2) {
            }
        }
    }

    /** Finds the active installed SMS package on this device (Vivo com.android.mms or Google Messages). */
    public static String findInstalledSmsPackage(Context ctx) {
        if (ctx == null) return "com.android.mms";
        PackageManager pm = ctx.getPackageManager();
        for (String p : SMS_PACKAGES) {
            try {
                pm.getApplicationInfo(p, 0);
                return p;
            } catch (Throwable ignored) {
            }
        }
        return "com.android.mms";
    }

    /**
     * Pure-JVM accurate unread message counter:
     *  - Skips ongoing/foreground/service notifications (media players, VPNs, KaiAssist)
     *  - Deduplicates group summary notifications when real child notifications exist in the same group
     *  - Extracts true message count from MessagingStyle arrays, InboxStyle lines, or Notification.number
     */
    public static Map<String, Integer> computeUnreadCounts(List<NotifRecord> records) {
        Map<String, Integer> result = new LinkedHashMap<String, Integer>();
        if (records == null || records.isEmpty()) return result;

        // First pass: detect which (pkg + groupKey) pairs already have non-summary child notifications
        Set<String> groupsWithChildren = new HashSet<String>();
        for (int i = 0; i < records.size(); i++) {
            NotifRecord r = records.get(i);
            if (r == null || r.pkg.isEmpty() || r.isOngoingOrService) continue;
            if (!r.isGroupSummary && !r.groupKey.isEmpty()) {
                groupsWithChildren.add(r.key + "|" + r.groupKey);
            }
        }

        // Second pass: sum real unread counts per package
        for (int i = 0; i < records.size(); i++) {
            NotifRecord r = records.get(i);
            if (r == null || r.pkg.isEmpty() || r.isOngoingOrService) continue;
            if (r.isGroupSummary && !r.groupKey.isEmpty()
                    && groupsWithChildren.contains(r.key + "|" + r.groupKey)) {
                continue;
            }
            int itemCount = 1;
            if (r.messagingStyleCount > itemCount) itemCount = r.messagingStyleCount;
            if (r.inboxLinesCount > itemCount) itemCount = r.inboxLinesCount;
            if (r.explicitNumber > itemCount && r.explicitNumber < 10000) itemCount = r.explicitNumber;

            Integer prev = result.get(r.key);
            int next = (prev != null ? prev.intValue() : 0) + itemCount;
            result.put(r.key, Math.min(999, next));
        }
        return result;
    }

    /** Formats badge text cleanly like iOS/OriginOS ("1".."99", "99+", or "" for dot/zero). */
    public static String formatBadgeText(int count, int style) {
        if (count <= 0) return "";
        if (style == STYLE_DOT) return "";
        return count > 99 ? "99+" : String.valueOf(count);
    }

    /** Pure-JVM icon label matcher normalizing whitespace, invisible characters & casing. */
    public static String normalizeIconLabel(CharSequence raw) {
        if (raw == null) return "";
        String s = raw.toString().replace('\u00A0', ' ').replace("\u200B", "").trim();
        if (s.isEmpty()) return "";
        return s.toLowerCase(Locale.ROOT);
    }

    static boolean isStoreDownload(String pkg, Notification n) {
        if (!"ru.vk.store".equals(pkg) || n == null) return false;
        return Notification.CATEGORY_PROGRESS.equals(n.category)
                || (n.extras != null && (n.extras.getInt(Notification.EXTRA_PROGRESS_MAX,0) > 0
                || n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE,false)));
    }

    /** Recomputes live unread counts from Android's active StatusBarNotifications (event-driven, 0% idle). */
    public static void syncFromActiveNotifications(Context ctx, StatusBarNotification[] active) {
        if (ctx == null) return;
        List<NotifRecord> recs = new ArrayList<NotifRecord>();
        if (active != null) {
            for (int i = 0; i < active.length; i++) {
                StatusBarNotification sbn = active[i];
                if (sbn == null) continue;
                String pkg = sbn.getPackageName();
                if (pkg == null || pkg.isEmpty() || pkg.equals(ctx.getPackageName())) continue;
                Notification n = sbn.getNotification();
                if (n == null) continue;
                int flags = n.flags;
                boolean ongoing = sbn.isOngoing()
                        || (flags & Notification.FLAG_ONGOING_EVENT) != 0
                        || (flags & Notification.FLAG_FOREGROUND_SERVICE) != 0
                        || Notification.CATEGORY_SERVICE.equals(n.category)
                        || Notification.CATEGORY_TRANSPORT.equals(n.category)
                        || Notification.CATEGORY_PROGRESS.equals(n.category)
                        || isStoreDownload(pkg,n);
                boolean isSummary = (flags & Notification.FLAG_GROUP_SUMMARY) != 0;
                String grp = sbn.getGroupKey() != null ? sbn.getGroupKey() : "";

                int msgCount = 0;
                int inboxCount = 0;
                Bundle ex = n.extras;
                if (ex != null) {
                    try {
                        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
                        if (msgs != null && msgs.length > 0) msgCount = msgs.length;
                    } catch (Throwable ignored) {
                    }
                    try {
                        CharSequence[] lines = ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
                        if (lines != null && lines.length > 0) inboxCount = lines.length;
                    } catch (Throwable ignored) {
                    }
                }
                // Keep the previous bare package key for our own user. Android groups
                // clone notifications under the same package as the owner.
                android.os.UserHandle user = sbn.getUser();
                int profile = user == null || user.equals(android.os.Process.myUserHandle())
                        ? 0 : user.hashCode(); // UserHandle.hashCode() is the Android user id.
                recs.add(new NotifRecord(pkg, grp, isSummary, ongoing, n.number, msgCount, inboxCount, profile));
            }
        }

        Map<String, Integer> nextCounts = computeUnreadCounts(recs);
        Set<String> enabledPkgs = getEnabledPackages(ctx);
        Set<String> mutedPkgs = getMutedPackages(ctx);
        boolean masterOn = isEnabled(ctx);

        // Compute delta vs previous snapshot to avoid redundant launcher broadcasts
        Set<String> allTouched = new HashSet<String>(LIVE_COUNTS.keySet());
        allTouched.addAll(nextCounts.keySet());

        Map<String, Integer> previous = new HashMap<>(LIVE_COUNTS);
        LIVE_COUNTS.clear();
        LIVE_COUNTS.putAll(nextCounts);

        if (masterOn) {
            for (String pkg : allTouched) {
                // Vivo's legacy broadcast cannot address a second profile. Never
                // write a clone count to the owner's native icon.
                if (pkg.indexOf('@') >= 0) continue;
                if (java.util.Objects.equals(previous.get(pkg), nextCounts.get(pkg)) && !mutedPkgs.contains(pkg)) continue;
                if (mutedPkgs.contains(pkg)) {
                    pushNativeVivoBadge(ctx, pkg, 0);
                } else if (enabledPkgs.contains(pkg)) {
                    int cnt = nextCounts.containsKey(pkg) ? nextCounts.get(pkg) : 0;
                    pushNativeVivoBadge(ctx, pkg, cnt);
                }
            }
        } else {
            // Even if badge overlay is off, honor explicit SMS/app mute zeroing!
            for (String pkg : mutedPkgs) {
                if (nextCounts.containsKey(pkg)) {
                    pushNativeVivoBadge(ctx, pkg, 0);
                }
            }
        }

        notifyChanged(ctx);
    }

    public static int getLiveCount(String pkg) {
        if (pkg == null) return 0;
        Integer v = LIVE_COUNTS.get(pkg);
        return v != null ? v.intValue() : 0;
    }

    /** Returns a snapshot of all raw non-ongoing notification counts currently seen by the listener. */
    public static Map<String, Integer> getRawLiveCountsSnapshot() {
        return new LinkedHashMap<String, Integer>(LIVE_COUNTS);
    }

    /** Activates a 12-second preview badge ("3") on enabled apps so user can immediately see it on Home! */
    public static void triggerPreviewBadges(final Context ctx) {
        if (ctx == null) return;
        PREVIEW_COUNTS.clear();
        final Set<String> enabled = getEnabledPackages(ctx);
        for (String pkg : enabled) {
            PREVIEW_COUNTS.put(pkg, 3);
            pushNativeVivoBadge(ctx, pkg, 3);
        }
        previewUntilMs = android.os.SystemClock.elapsedRealtime() + 12_000L;
        notifyChanged(ctx);
        final Context app = ctx.getApplicationContext();
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                if (android.os.SystemClock.elapsedRealtime() >= previewUntilMs) {
                    PREVIEW_COUNTS.clear();
                    for (String pkg : enabled) {
                        pushNativeVivoBadge(app, pkg, getLiveCount(pkg));
                    }
                    notifyChanged(app);
                }
            }
        }, 12_200L);
    }

    /** Returns the effective badge counts to display on Home Screen icons (filtered by enabled & not muted). */
    public static Map<String, Integer> getActiveDisplayCounts(Context ctx) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        if (ctx == null || !isEnabled(ctx)) return out;
        Set<String> enabled = getEnabledPackages(ctx);
        Set<String> muted = getMutedPackages(ctx);
        boolean previewActive = previewUntilMs > 0L
                && android.os.SystemClock.elapsedRealtime() < previewUntilMs;

        for (String pkg : enabled) {
            if (muted.contains(pkg)) continue;
            int clone = getLiveCount(pkg + "@999");
            if (clone > 0) out.put(pkg + "@999", clone);
            int cnt = getLiveCount(pkg);
            if (cnt <= 0 && previewActive) {
                Integer pv = PREVIEW_COUNTS.get(pkg);
                if (pv != null) cnt = pv.intValue();
            }
            if (cnt > 0) {
                out.put(pkg, cnt);
            }
        }
        return out;
    }

    static String cloneLabel(Context context, String pkg) {
        return prefs(context).getString("clone_label_" + pkg, "");
    }

    static void setCloneLabel(Context context, String pkg, String label) {
        prefs(context).edit().putString("clone_label_" + pkg, normalizeIconLabel(label)).apply();
        notifyChanged(context);
    }

    public static boolean hasAnyActiveDisplayBadges(Context ctx) {
        return !getActiveDisplayCounts(ctx).isEmpty();
    }

    /** Resolves main launcher activity class name for a package (needed by Vivo badge broadcast). */
    public static String resolveLauncherClassName(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return "";
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch != null && launch.getComponent() != null) {
                return launch.getComponent().getClassName();
            }
            Intent q = new Intent(Intent.ACTION_MAIN);
            q.addCategory(Intent.CATEGORY_LAUNCHER);
            q.setPackage(pkg);
            List<ResolveInfo> ris = pm.queryIntentActivities(q, 0);
            if (ris != null && !ris.isEmpty() && ris.get(0).activityInfo != null) {
                return ris.get(0).activityInfo.name;
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /**
     * Pushes native Vivo launcher badge count (0 clears badge, N sets numeric counter).
     * Sends explicit broadcast to com.bbk.launcher2 directly AND via Shizuku shell when available.
     */
    public static void pushNativeVivoBadge(Context ctx, final String pkg, final int count) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return;
        final String cls = resolveLauncherClassName(ctx, pkg);
        if (cls.isEmpty()) return;
        final int safeCount = Math.max(0, Math.min(999, count));

        for (String act : new String[]{VIVO_BADGE_ACTION, VIVO_ABE_BADGE_ACTION}) {
            try {
                Intent intent = new Intent(act);
                intent.setPackage(VIVO_LAUNCHER_PKG);
                intent.putExtra("packageName", pkg);
                intent.putExtra("className", cls);
                intent.putExtra("notificationNum", safeCount);
                intent.addFlags(FLAG_RECEIVER_INCLUDE_BACKGROUND);
                ctx.sendBroadcast(intent);
            } catch (Throwable ignored) {
            }
        }

        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            final Context app = ctx.getApplicationContext();
            SHELL_EXEC.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        String safePkg = pkg.replaceAll("[^a-zA-Z0-9._-]", "");
                        String safeCls = cls.replaceAll("[^a-zA-Z0-9._$-]", "");
                        String cmd = "am broadcast -a " + VIVO_BADGE_ACTION
                                + " -p " + VIVO_LAUNCHER_PKG
                                + " -f 16777216"
                                + " --es packageName " + safePkg
                                + " --es className " + safeCls
                                + " --ei notificationNum " + safeCount;
                        ShizukuHelper.exec(app, cmd);
                    } catch (Throwable t) {
                        Log.w(TAG, "Shizuku badge broadcast skipped: " + t.getMessage());
                    }
                }
            });
        }
    }

    private static void notifyChanged(Context ctx) {
        CountChangeListener l = uiListener;
        if (l != null) {
            try {
                l.onBadgeCountsChanged();
            } catch (Throwable ignored) {
            }
        }
        GeminiPowerService.refreshHomeBadgesNow();
    }
}
