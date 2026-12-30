package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clean-room Simultaneous Audio (Multi-Audio) engine for Android 11-17 (OriginOS, ColorOS, AOSP).
 *
 * Primary mechanism (works on Android 11-17 including OriginOS 7 / Android 17):
 *   Native Android AudioService Multi-Audio Focus (IAudioService.setMultiAudioFocusEnabled +
 *   Settings.System multi_audio_focus_enabled) executed instantaneously through ShizukuUserService
 *   (UID 2000 with MODIFY_AUDIO_ROUTING) — lets music, camera video recording, Telegram voice notes,
 *   games, and navigation play simultaneously without pausing each other.
 *
 * Secondary per-app mechanism (Android 11-14 where AppOps honors TAKE_AUDIO_FOCUS):
 *   Per-package / clone-profile AppOps TAKE_AUDIO_FOCUS ignore/default, strictly read-back verified
 *   after setting so Android 15-17 devices never display a false ON badge.
 */
public final class MultiAudioEngine {

    public static final int SYS_UNKNOWN = -1;
    public static final int SYS_OFF = 0;
    public static final int SYS_ON = 1;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static volatile Handler mainHandler;

    private static Handler mainHandler() {
        Handler h = mainHandler;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            mainHandler = h;
        }
        return h;
    }

    private static final Pattern PKG_VALID = Pattern.compile("^[a-zA-Z0-9._]+$");
    private static final Pattern USER_INFO = Pattern.compile("UserInfo\\{(\\d+):");
    private static final Pattern DUMP_TRUE = Pattern.compile("(?is)multi\\s+audio\\s+focus\\s+enabled\\s*:\\s*true\\b");
    private static final Pattern DUMP_FALSE = Pattern.compile("(?is)multi\\s+audio\\s+focus\\s+enabled\\s*:\\s*false\\b");

    /** Common audio-competing apps surfaced near the top for faster discovery. */
    private static final Set<String> SUGGESTED_PKGS = new HashSet<>(Arrays.asList(
            "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram",
            "tw.nekomimi.nekogram", "xyz.nextalone.nagram", "com.exteragram.messenger",
            "com.radolyn.ayugram", "com.whatsapp", "com.vkontakte.android", "com.vk.im",
            "com.discord", "com.google.android.youtube", "app.revanced.android.youtube",
            "com.vanced.android.youtube", "ru.vk.vkvideo", "ru.rutube.app", "ru.kinopoisk",
            "ru.yandex.music", "com.spotify.music", "com.apple.android.music", "ru.mts.music.android",
            "com.zvuk.app", "com.soundcloud.android", "com.maxmpz.audioplayer",
            "ru.yandex.yandexnavi", "ru.yandex.yandexmaps", "ru.dublgis.dgismobile",
            "com.google.android.apps.maps", "com.android.chrome", "com.yandex.browser",
            "org.mozilla.firefox", "com.opera.browser", "com.instagram.android",
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "tv.twitch.android.app",
            "com.android.camera", "com.oplus.camera", "com.oppo.camera", "com.oneplus.camera"
    ));

    /** System packages that users frequently want in Multi-Audio (cameras, browsers, video, maps). */
    private static final Set<String> SYSTEM_AUDIO_PKGS = new HashSet<>(Arrays.asList(
            "com.android.camera", "com.vivo.alphacamera", "com.oplus.camera",
            "com.oppo.camera", "com.oneplus.camera",
            "com.google.android.youtube", "com.android.chrome", "com.google.android.apps.maps",
            "com.vivo.browser", "com.heytap.browser", "com.android.bbkmusic", "com.heytap.music"
    ));

    public static final class Target {
        public final String pkg;
        public final int userId;

        public Target(String pkg, int userId) {
            this.pkg = pkg;
            this.userId = userId;
        }
    }

    public static final class AppEntry {
        public final String pkg;
        public final int userId;
        public final String label;
        public final boolean suggested;
        public final boolean cloneProfile;
        public boolean allowTogether;
        public boolean adbSelected;

        public AppEntry(String pkg, int userId, String label, boolean suggested, boolean allowTogether) {
            this.pkg = pkg;
            this.userId = userId;
            this.label = label;
            this.suggested = suggested;
            this.cloneProfile = userId != 0;
            this.allowTogether = allowTogether;
            this.adbSelected = false;
        }
    }

    public interface ScanCallback {
        void onScanned(List<AppEntry> apps, boolean shizukuReady, int systemMultiAudio, int activeApps, int cloneUsersFound);
    }

    public interface ToggleCallback {
        void onComplete(boolean ok, boolean newAllowedState, String message);
    }

    private MultiAudioEngine() {}

    /** Pure-JVM: parses `dumpsys audio` Multi Audio Focus line into SYS_ON / SYS_OFF / SYS_UNKNOWN. */
    public static int parseMultiAudioFocusDump(String stdout) {
        if (stdout == null || stdout.isEmpty()) return SYS_UNKNOWN;
        if (DUMP_TRUE.matcher(stdout).find()) return SYS_ON;
        if (DUMP_FALSE.matcher(stdout).find()) return SYS_OFF;
        return SYS_UNKNOWN;
    }

    /** Pure-JVM: builds the AOSP Settings.System persistence command for system-wide Multi-Audio Focus. */
    public static String buildSystemMultiAudioAdbCommand(boolean enable) {
        return "adb shell content insert --uri content://settings/system "
                + "--bind name:s:multi_audio_focus_enabled --bind value:i:" + (enable ? "1" : "0");
    }

    /** Pure-JVM: strict package identifier validator to prevent any shell injection. */
    public static boolean isValidPackage(String pkg) {
        return pkg != null && pkg.length() >= 3 && pkg.length() <= 192
                && PKG_VALID.matcher(pkg).matches() && pkg.indexOf('.') > 0;
    }

    /** Pure-JVM: strict Android userId bounds check (0 = primary, 1..9999 = work/clone). */
    public static boolean isValidUserId(int userId) {
        return userId >= 0 && userId <= 9999;
    }

    /** Pure-JVM: whether a package is a common media/messenger/navigator/browser/camera candidate. */
    public static boolean isSuggestedAudioApp(String pkg) {
        return pkg != null && SUGGESTED_PKGS.contains(pkg);
    }

    /** Pure-JVM: builds a single safe AOSP cmd appops command for TAKE_AUDIO_FOCUS. */
    public static String buildSetCommand(String pkg, int userId, boolean allowTogether) {
        if (!isValidPackage(pkg) || !isValidUserId(userId)) return "";
        String mode = allowTogether ? "ignore" : "default";
        return "cmd appops set --user " + userId + " " + pkg + " TAKE_AUDIO_FOCUS " + mode;
    }

    /** Pure-JVM: builds a batched shell script applying TAKE_AUDIO_FOCUS for all valid targets. */
    public static String buildBatchSetScript(List<Target> targets, boolean allowTogether) {
        if (targets == null || targets.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        Set<String> dedup = new LinkedHashSet<>();
        for (Target t : targets) {
            if (t == null) continue;
            String cmd = buildSetCommand(t.pkg, t.userId, allowTogether);
            if (!cmd.isEmpty() && dedup.add(cmd)) {
                sb.append(cmd).append(" && ");
            }
        }
        if (sb.length() == 0) return "";
        sb.append("echo OK");
        return sb.toString();
    }

    /** Pure-JVM: builds clean copy-pasteable `adb shell` commands for users without Shizuku. */
    public static String buildAdbCommandsText(List<Target> targets, boolean allowTogether) {
        if (targets == null || targets.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        Set<String> dedup = new LinkedHashSet<>();
        for (Target t : targets) {
            if (t == null) continue;
            String cmd = buildSetCommand(t.pkg, t.userId, allowTogether);
            if (!cmd.isEmpty() && dedup.add(cmd)) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("adb shell ").append(cmd);
            }
        }
        return sb.toString();
    }

    /** Pure-JVM: parses `cmd appops query-op ... TAKE_AUDIO_FOCUS ignore` stdout into package names. */
    public static Set<String> parseQueryOpOutput(String stdout) {
        Set<String> out = new LinkedHashSet<>();
        if (stdout == null || stdout.isEmpty()) return out;
        for (String raw : stdout.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("No operations") || line.startsWith("Uid ")
                    || line.startsWith("Error") || line.startsWith("Exception")) {
                continue;
            }
            String first = line.split("[\\s:(]+", 2)[0].trim();
            if (isValidPackage(first)) {
                out.add(first);
            }
        }
        return out;
    }

    /** Pure-JVM: extracts secondary Android clone/multi-app user IDs (e.g. 999 on OriginOS/ColorOS). */
    public static List<Integer> parseCloneUserIds(String pmListUsersOutput) {
        List<Integer> ids = new ArrayList<>();
        if (pmListUsersOutput == null || pmListUsersOutput.isEmpty()) return ids;
        Set<Integer> seen = new LinkedHashSet<>();
        Matcher m = USER_INFO.matcher(pmListUsersOutput);
        while (m.find()) {
            try {
                int id = Integer.parseInt(m.group(1));
                if (id > 0 && isValidUserId(id) && seen.add(id)) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {}
        }
        return ids;
    }

    /** Pure-JVM: parses `pm list packages --user <id> -3` output into package names. */
    public static Set<String> parsePmPackages(String stdout) {
        Set<String> out = new LinkedHashSet<>();
        if (stdout == null || stdout.isEmpty()) return out;
        for (String raw : stdout.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.startsWith("package:")) {
                String pkg = line.substring("package:".length()).trim();
                if (isValidPackage(pkg)) out.add(pkg);
            }
        }
        return out;
    }

    static void scanAsync(final Context context, final ScanCallback cb) {
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(() -> {
            ShizukuHelper.tryRequestBinderSync(appCtx);
            boolean shizukuReady = ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission();

            int systemState = SYS_UNKNOWN;
            Set<String> ignoredPrimary = new HashSet<>();
            Map<Integer, Set<String>> ignoredByCloneUser = new HashMap<>();
            Map<Integer, Set<String>> clonePackagesByUser = new HashMap<>();
            List<Integer> cloneUsers = new ArrayList<>();

            if (shizukuReady) {
                systemState = ShizukuHelper.getSystemMultiAudioFocus(appCtx);

                ShizukuHelper.ExecResult r0 = ShizukuHelper.exec(appCtx,
                        "cmd appops query-op --user 0 TAKE_AUDIO_FOCUS ignore 2>/dev/null");
                if (r0 != null) ignoredPrimary.addAll(parseQueryOpOutput(r0.stdout));

                ShizukuHelper.ExecResult ru = ShizukuHelper.exec(appCtx, "pm list users 2>/dev/null");
                if (ru != null) cloneUsers.addAll(parseCloneUserIds(ru.stdout));

                for (int uid : cloneUsers) {
                    ShizukuHelper.ExecResult rc = ShizukuHelper.exec(appCtx,
                            "cmd appops query-op --user " + uid + " TAKE_AUDIO_FOCUS ignore 2>/dev/null");
                    Set<String> ign = rc != null ? parseQueryOpOutput(rc.stdout) : new HashSet<>();
                    ignoredByCloneUser.put(uid, ign);

                    ShizukuHelper.ExecResult rp = ShizukuHelper.exec(appCtx,
                            "pm list packages --user " + uid + " -3 2>/dev/null");
                    Set<String> pkgs = rp != null ? parsePmPackages(rp.stdout) : new HashSet<>();
                    clonePackagesByUser.put(uid, pkgs);
                }
            }

            PackageManager pm = appCtx.getPackageManager();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(launcher, 0);

            Map<String, String> labelByPkg = new HashMap<>();
            Set<String> seenPrimary = new HashSet<>();
            List<AppEntry> result = new ArrayList<>();
            String selfPkg = appCtx.getPackageName();

            for (ResolveInfo ri : resolved) {
                if (ri == null || ri.activityInfo == null || ri.activityInfo.applicationInfo == null) continue;
                ApplicationInfo ai = ri.activityInfo.applicationInfo;
                String pkg = ai.packageName;
                if (!isValidPackage(pkg) || pkg.equals(selfPkg) || !seenPrimary.add(pkg) || !ai.enabled) continue;

                boolean isSys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
                boolean isSuggested = isSuggestedAudioApp(pkg);
                boolean isActive = ignoredPrimary.contains(pkg);
                if (isSys && !isSuggested && !SYSTEM_AUDIO_PKGS.contains(pkg) && !isActive) continue;

                String label = loadLabel(pm, ai, pkg);
                labelByPkg.put(pkg, label);
                result.add(new AppEntry(pkg, 0, label, isSuggested, isActive));
            }

            for (String pkg : ignoredPrimary) {
                if (seenPrimary.contains(pkg) || pkg.equals(selfPkg)) continue;
                String label = loadLabelByPkg(pm, pkg);
                labelByPkg.put(pkg, label);
                result.add(new AppEntry(pkg, 0, label, isSuggestedAudioApp(pkg), true));
            }

            for (int uid : cloneUsers) {
                Set<String> pkgs = clonePackagesByUser.get(uid);
                Set<String> ign = ignoredByCloneUser.get(uid);
                Set<String> merged = new LinkedHashSet<>();
                if (pkgs != null) merged.addAll(pkgs);
                if (ign != null) merged.addAll(ign);
                for (String pkg : merged) {
                    if (pkg.equals(selfPkg)) continue;
                    String label = labelByPkg.containsKey(pkg) ? labelByPkg.get(pkg) : loadLabelByPkg(pm, pkg);
                    boolean active = ign != null && ign.contains(pkg);
                    result.add(new AppEntry(pkg, uid, label, isSuggestedAudioApp(pkg), active));
                }
            }

            final Collator collator = Collator.getInstance(Locale.getDefault());
            Collections.sort(result, (a, b) -> {
                if (a.allowTogether != b.allowTogether) return a.allowTogether ? -1 : 1;
                if (a.suggested != b.suggested) return a.suggested ? -1 : 1;
                int cmp = collator.compare(a.label, b.label);
                if (cmp != 0) return cmp;
                return Integer.compare(a.userId, b.userId);
            });

            int activeCount = 0;
            for (AppEntry e : result) {
                if (e.allowTogether) activeCount++;
            }
            final int finalSys = systemState;
            final int finalActive = activeCount;
            final int cloneUsersCount = cloneUsers.size();
            mainHandler().post(() -> {
                if (cb != null) cb.onScanned(result, shizukuReady, finalSys, finalActive, cloneUsersCount);
            });
        });
    }

    /** Instant system-wide Multi-Audio Focus toggle via Android IAudioService (works on Android 11-17). */
    static void setSystemMultiAudioAsync(final Context context, final boolean enable, final ToggleCallback cb) {
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(() -> {
            int state = ShizukuHelper.setSystemMultiAudioFocus(appCtx, enable);
            boolean ok = (enable && state == SYS_ON) || (!enable && state == SYS_OFF);
            boolean actual = (state == SYS_ON);
            String msg;
            if (ok) {
                msg = enable
                        ? L10n.tr("Системный мультизвук включён — музыка не будет ставиться на паузу")
                        : L10n.tr("Системный мультизвук выключен");
            } else {
                msg = L10n.tr("Прошивка не подтвердила переключение Multi Audio Focus");
            }
            mainHandler().post(() -> {
                if (cb != null) cb.onComplete(ok, actual, msg);
            });
        });
    }

    /** Per-app AppOps toggle with mandatory read-back verification (never fakes ON on Android 15-17). */
    static void setAppModeAsync(final Context context, final String pkg, final int userId,
                                final boolean allowTogether, final ToggleCallback cb) {
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(() -> {
            String cmd = buildSetCommand(pkg, userId, allowTogether);
            if (cmd.isEmpty()) {
                mainHandler().post(() -> {
                    if (cb != null) cb.onComplete(false, !allowTogether, L10n.tr("Некорректный пакет"));
                });
                return;
            }
            ShizukuHelper.ExecResult res = ShizukuHelper.exec(appCtx, cmd);
            boolean cmdOk = res != null && res.isSuccess();

            // Mandatory read-back verification: Android 15-17 silently ignores TAKE_AUDIO_FOCUS AppOp.
            boolean verifiedState = !allowTogether;
            if (cmdOk) {
                ShizukuHelper.ExecResult chk = ShizukuHelper.exec(appCtx,
                        "cmd appops query-op --user " + userId + " TAKE_AUDIO_FOCUS ignore 2>/dev/null");
                Set<String> ignored = chk != null ? parseQueryOpOutput(chk.stdout) : Collections.emptySet();
                verifiedState = ignored.contains(pkg);
            }
            boolean applied = cmdOk && (verifiedState == allowTogether);
            String msg;
            if (applied) {
                msg = allowTogether ? L10n.tr("Одновременный звук включён") : L10n.tr("Возвращён стандартный фокус");
            } else if (cmdOk && allowTogether) {
                msg = L10n.tr("Android 15+ игнорирует точечный AppOps — включите «Системный мультизвук» выше");
            } else {
                msg = L10n.tr("Не удалось применить через Shizuku");
            }
            final boolean finalState = verifiedState;
            mainHandler().post(() -> {
                if (cb != null) cb.onComplete(applied, finalState, msg);
            });
        });
    }

    static void resetAllAsync(final Context context, final List<Target> targets,
                              final boolean resetSystem, final ToggleCallback cb) {
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(() -> {
            boolean sysOk = true;
            if (resetSystem) {
                sysOk = ShizukuHelper.setSystemMultiAudioFocus(appCtx, false) == SYS_OFF;
            }
            boolean appOk = true;
            String script = buildBatchSetScript(targets, false);
            if (!script.isEmpty()) {
                ShizukuHelper.ExecResult res = ShizukuHelper.exec(appCtx, script);
                appOk = res != null && res.isSuccess();
            }
            boolean ok = sysOk && appOk;
            String msg = ok ? L10n.tr("Стандартный аудиофокус восстановлен")
                    : L10n.tr("Ошибка сброса через Shizuku");
            mainHandler().post(() -> {
                if (cb != null) cb.onComplete(ok, false, msg);
            });
        });
    }

    private static String loadLabel(PackageManager pm, ApplicationInfo ai, String pkg) {
        try {
            CharSequence cs = pm.getApplicationLabel(ai);
            if (cs != null) {
                String s = cs.toString().replace('\n', ' ').trim();
                if (!s.isEmpty()) return s;
            }
        } catch (Throwable ignored) {}
        return pkg;
    }

    private static String loadLabelByPkg(PackageManager pm, String pkg) {
        try {
            return loadLabel(pm, pm.getApplicationInfo(pkg, 0), pkg);
        } catch (Throwable ignored) {
            return pkg;
        }
    }
}
