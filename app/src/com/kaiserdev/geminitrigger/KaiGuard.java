package com.kaiserdev.geminitrigger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Local, opt-in observation of the KaiAssist switch. Only the user changes
 * accessibility settings in Android. No alarms, background jobs or shell calls.
 */
final class KaiGuard {
    private static final String STORE = "kai_guard_local_v1";
    private static final String CHANNEL = "kai_guard_notice_v1";
    private static final int NOTICE = 33621;
    private static final int VOICE_NOTICE = 33622;
    static final long GRACE = 2000L;
    static final long VERIFY_MS = 10_000L;
    static final String CENTER = "com.vivo.safecenter";
    private static KaiGuard current;
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Watch watch = new Watch();
    private boolean checkedNotice;
    private boolean recheckedUnreadable;
    private int samples;
    private final Stability stability = new Stability();
    private GeminiRecovery voice = new GeminiRecovery();

    static GeminiRecovery voiceMonitor() {
        return current == null ? null : current.voice;
    }

    static GeminiRecovery.Result voiceResult() {
        GeminiRecovery monitor = voiceMonitor();
        return monitor == null ? GeminiRecovery.Result.NONE : monitor.result(SystemClock.elapsedRealtime());
    }

    static String voiceSummary() {
        GeminiRecovery monitor = voiceMonitor();
        return "KaiGuard Gemini=" + (monitor == null ? "off" : voiceResult() + " retry=" + monitor.repeated());
    }

    static void voiceCompleted(GeminiRecovery monitor, boolean panel, boolean audio, boolean retried) {
        if (monitor == null || monitor != voiceMonitor()) return;
        boolean prompt = monitor.complete(panel, audio, retried, SystemClock.elapsedRealtime());
        if (prompt) current.suggestGoogleSettings();
        else if (panel || audio) cancel(current.app, VOICE_NOTICE);
    }

    private static void forgetVoice(Context c) {
        if (current != null) current.voice = new GeminiRecovery();
        cancel(c, VOICE_NOTICE);
    }

    // In-memory counters only, available via the service's local diagnostic dump.
    static String localStats() {
        KaiGuard guard = current;
        return guard == null ? "off" : "on samples=" + guard.samples + " connection=" + guard.stability.status()
                + " gemini=" + voiceResult() + " retry=" + guard.voice.repeated();
    }

    static boolean canCheck(GestureSetupCheck.State state, boolean master) {
        return master && state.global == 1 && state.ready();
    }

    // The enabled list can arrive before Android actually binds us. Start at the
    // first confirmed bind, invalidate on any gap, then re-read once at the deadline.
    static final class Stability {
        private long since = -1;
        private boolean verified;

        void reset() { since = -1; verified = false; }

        boolean update(boolean connected, long now) {
            if (!connected) {
                reset();
            } else if (since < 0 || now < since) {
                since = now;
                verified = false;
                return true;
            } else if (!verified && now - since >= VERIFY_MS) {
                verified = true;
                return true;
            }
            return false;
        }

        long dueIn(long now) {
            return since < 0 || verified ? -1 : Math.max(1L, VERIFY_MS - (now - since));
        }

        String status() { return verified ? "stable" : since >= 0 ? "checking" : "pending"; }
    }

    static long remainingMs() {
        KaiGuard guard = current;
        if (guard == null || guard.stability.since < 0) return -1;
        return guard.stability.verified ? 0 : guard.stability.dueIn(SystemClock.elapsedRealtime());
    }

    // Bind/unbind is independent of changes to the secure settings keys.
    static void bindingChanged() {
        KaiGuard guard = current;
        if (guard == null) return;
        guard.stability.reset();
        guard.sample();
    }
    private final Runnable confirm = this::sample;
    private final ContentObserver observer = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) {
            if (current == KaiGuard.this) sample();
        }
    };

    private KaiGuard(Context app) {
        this.app = app;
        watch.restore(prefs(app).getInt("last", 0));
    }

    static final class Watch {
        private boolean armed, otherAtLastOn;
        private long missingSince = -1;
        private long enabledAt = -1;
        private boolean observedOff;
        private boolean earlyLoss;
        private int pending;
        static final int NONE = 0, OFF = 1, EMPTY = 2, RESTORED = 3;
        private boolean notified;

        // Only a coarse switch state survives process death. Never persist the list,
        // service names, or an elapsedRealtime deadline across a restart.
        private static final int ENABLED = 1, WITH_OTHER = 2, REPORTED = 3;
        int checkpoint() {
            if (armed) return otherAtLastOn ? WITH_OTHER : ENABLED;
            return notified ? REPORTED : 0;
        }

        void restore(int last) {
            enabledAt = -1;
            observedOff = earlyLoss = false;
            armed = last == ENABLED || last == WITH_OTHER;
            otherAtLastOn = last == WITH_OTHER;
            notified = last == REPORTED;
            pending = NONE;
            missingSince = -1;
        }

        int update(GestureSetupCheck.State s, long now, boolean master) {
            if (!master) {
                enabledAt = -1;
                observedOff = earlyLoss = false;
                armed = otherAtLastOn = notified = false;
                pending = NONE;
                missingSince = -1;
                return NONE;
            }
            if (!s.readable || s.global < 0) {
                // Android updates the list and master flag separately. Between
                // those writes an empty list with global=1 is inconclusive.
                // Cancel a pending alert but keep the last *known* switch edges.
                missingSince = -1;
                pending = NONE;
                return NONE;
            }
            if (s.listed && s.global == 1) {
                if (observedOff) enabledAt = now;
                observedOff = false;
                armed = true;
                otherAtLastOn = s.other;
                pending = NONE;
                missingSince = -1;
                if (notified) {
                    notified = false;
                    return RESTORED;
                }
                return NONE;
            }
            // A bound-service restart or a temporary disabled master flag alone
            // must not be reported as removal of the KaiAssist switch.
            if (!s.listed) observedOff = true;
            if (!armed || s.listed) {
                missingSince = -1;
                pending = NONE;
                return NONE;
            }
            int next = otherAtLastOn && !s.other && s.global == 0 ? EMPTY : OFF;
            if (missingSince < 0 || pending != next || now < missingSince) {
                missingSince = now;
                pending = next;
            }
            if (now - missingSince < GRACE) return NONE;
            earlyLoss = enabledAt >= 0 && missingSince >= enabledAt && missingSince - enabledAt < VERIFY_MS;
            enabledAt = -1;
            armed = false;
            notified = true;
            missingSince = -1;
            pending = NONE;
            return next;
        }

        long dueIn(long now) {
            return missingSince < 0 ? -1 : Math.max(1L, GRACE - (now - missingSince));
        }

        boolean earlyLoss() { return earlyLoss; }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    static boolean wanted(Context c) { return prefs(c).getBoolean("watch", false); }
    static boolean observing() { return current != null; }

    static void resume(Context c) {
        if (!BootReceiver.isUserStorageUnlocked(c)) return;
        try {
            if (!wanted(c)) return;
            if (current != null) {
                current.sample();
                return;
            }
            KaiGuard guard = new KaiGuard(c.getApplicationContext());
            ContentResolver cr = guard.app.getContentResolver();
            try {
                cr.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                        false, guard.observer);
                cr.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED),
                        false, guard.observer);
                current = guard;
                guard.sample();
            } catch (RuntimeException denied) {
                guard.close();
            }
        } catch (RuntimeException unavailable) {
            // OEM policy or locked storage. Optional monitoring must never block startup.
        }
    }

    private void close() {
        main.removeCallbacks(confirm);
        if (current == this) current = null;
        try { app.getContentResolver().unregisterContentObserver(observer); }
        catch (RuntimeException ignored) {}
    }

    static void enable(Context c, boolean on) {
        if (!BootReceiver.isUserStorageUnlocked(c)) return;
        SharedPreferences.Editor edit = prefs(c).edit().putBoolean("watch", on);
        if (!on) edit.remove("last");
        edit.apply();
        if (on) {
            resume(c);
            if (!observing()) prefs(c).edit().putBoolean("watch", false).apply();
        } else {
            if (current != null) current.close();
            cancelNotice(c);
            forgetVoice(c);
        }
    }

    static void masterChanged(Context c) {
        if (current != null && BootReceiver.isUserStorageUnlocked(c)) {
            if (!GeminiPowerService.isMasterEnabled(c)) forgetVoice(c);
            current.sample();
        }
    }

    private void sample() {
        if (current != this) return;
        main.removeCallbacks(confirm);
        long now = SystemClock.elapsedRealtime();
        boolean master = GeminiPowerService.isMasterEnabled(app);
        GestureSetupCheck.State state = GestureSetupCheck.read(app);
        samples++;
        if (stability.update(canCheck(state, master), now)) {
            GeminiPowerService service = GeminiPowerService.instance;
            if (service != null) service.requestKaiGuardCheck();
        }
        int before = watch.checkpoint();
        int event = watch.update(state, now, master);
        int after = watch.checkpoint();
        long delay = watch.dueIn(now);
        if (delay < 0) delay = stability.dueIn(now);
        if (master && (!state.readable || state.global < 0)) {
            if (!recheckedUnreadable) delay = 450L;
            recheckedUnreadable = true;
        } else {
            recheckedUnreadable = false;
        }
        if (delay > 0) main.postDelayed(confirm, delay);
        if (!master || event == Watch.RESTORED || (!checkedNotice && state.readable && state.listed)) {
            cancelNotice(app);
            checkedNotice = true;
        }
        if (before == after && event == Watch.NONE) return;
        try {
            SharedPreferences p = prefs(app);
            SharedPreferences.Editor edit = p.edit().putInt("last", after);
            boolean lost = event == Watch.OFF || event == Watch.EMPTY;
            if (event == Watch.RESTORED && p.contains("lost")) {
                edit.putLong("restored", System.currentTimeMillis());
            } else if (lost) {
                edit.putLong("lost", System.currentTimeMillis()).putInt("kind", event)
                        .putBoolean("early", watch.earlyLoss()).remove("restored");
            }
            edit.apply();
            if (lost) {
                forgetVoice(app);
                notifyOnce();
            }
        } catch (RuntimeException ignored) {}
    }

    static void clearHistory(Context c) {
        forgetVoice(c);
        prefs(c).edit().remove("lost").remove("kind").remove("restored").remove("early")
                .remove("version").remove("previous").apply();
    }

    private static void cancelNotice(Context c) {
        cancel(c, NOTICE);
    }

    private static void cancel(Context c, int id) {
        try {
            NotificationManager m = c.getSystemService(NotificationManager.class);
            if (m != null) m.cancel(id);
        } catch (RuntimeException ignored) {}
    }

    static boolean canNotify(Context c) {
        try {
            NotificationManager m = c.getSystemService(NotificationManager.class);
            if (m == null || !m.areNotificationsEnabled()) return false;
            NotificationChannel channel = m.getNotificationChannel(CHANNEL);
            return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
        } catch (RuntimeException ignored) { return false; }
    }

    // Some firmware exposes a service page. Android may reserve it for system
    // callers even if it resolves. Never request that permission.
    static Intent accessSettings(Context c, boolean allowDetails) {
        String key = new ComponentName(c, GeminiPowerService.class).flattenToString();
        if (allowDetails) {
            try {
                Intent details = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                        .putExtra(Intent.EXTRA_COMPONENT_NAME, key);
                ResolveInfo target = c.getPackageManager().resolveActivity(details,
                        PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
                if (target != null && target.activityInfo != null && target.activityInfo.exported
                        && (target.activityInfo.permission == null
                        || c.checkSelfPermission(target.activityInfo.permission) == PackageManager.PERMISSION_GRANTED)) {
                    return details.setClassName(target.activityInfo.packageName, target.activityInfo.name);
                }
            } catch (RuntimeException unavailable) { /* Use the public list below. */ }
        }
        return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(":settings:fragment_args_key", key);
    }

    static Intent assistantSettings(Context c) {
        Intent settings = new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS);
        if (settings.resolveActivity(c.getPackageManager()) != null) return settings;
        return new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS);
    }

    private void suggestGoogleSettings() {
        if (!canNotify(app)) return;
        try {
            Intent open = assistantSettings(app);
            if (open.resolveActivity(app.getPackageManager()) == null) return;
            NotificationManager m = app.getSystemService(NotificationManager.class);
            if (m == null) return;
            ensureChannel(m);
            PendingIntent tap = PendingIntent.getActivity(app, VOICE_NOTICE, open,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            String text = L10n.tr("Два вызова без ответа. Откройте настройки ассистента и выберите Google повторно.");
            m.notify(VOICE_NOTICE, new Notification.Builder(app, CHANNEL)
                    .setSmallIcon(R.drawable.ic_qs_gemini)
                    .setContentTitle(L10n.tr("Переподключить Google?"))
                    .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                    .setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setAutoCancel(true).setOnlyAlertOnce(true).setContentIntent(tap)
                    .setTimeoutAfter(GeminiRecovery.WINDOW_MS).build());
        } catch (RuntimeException unavailable) { /* The same help is available in KaiGuard. */ }
    }

    private static void ensureChannel(NotificationManager m) {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "KaiGuard", NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        m.createNotificationChannel(channel);
    }

    private void notifyOnce() {
        if (!canNotify(app)) return;
        NotificationManager m = app.getSystemService(NotificationManager.class);
        if (m == null) return;
        ensureChannel(m);
        Intent open = accessSettings(app, true);
        if (open.resolveActivity(app.getPackageManager()) == null) open = new Intent(app, InfoActivity.class);
        PendingIntent tap = PendingIntent.getActivity(app, NOTICE, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        m.notify(NOTICE, new Notification.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_qs_gemini)
                .setContentTitle(L10n.tr("Жесты отключены"))
                .setContentText(L10n.tr("Проверить доступ KaiAssist"))
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setAutoCancel(true).setOnlyAlertOnce(true).setContentIntent(tap)
                .setTimeoutAfter(900_000L).build());
    }

    // Package version is checked only when opening the panel. Do not query
    // other apps or infer the cause of the last switch change from a version.
    static PackageInfo center(Context c) {
        try { return c.getPackageManager().getPackageInfo(CENTER, 0); }
        catch (Exception unavailable) { return null; }
    }

    static boolean plausibleCenterDate(long lastUpdate, long now) {
        // Factory packages on some OriginOS builds have a placeholder date in 1970.
        return lastUpdate >= 1199145600000L && lastUpdate <= now; // 2008-01-01 UTC
    }

    static String rememberVersion(Context c, String version) {
        if (version == null || version.isEmpty()) return "";
        SharedPreferences p = prefs(c);
        String old = p.getString("version", "");
        if (!version.equals(old)) {
            p.edit().putString("version", version).putString("previous", old).apply();
            return old;
        }
        return p.getString("previous", "");
    }
}
