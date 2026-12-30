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
 * Clean-room Simultaneous Audio (Multi-Audio) engine built on standard Android AOSP AppOps
 * (TAKE_AUDIO_FOCUS ignore/default). Supports both primary user 0 and OEM app-clone profiles
 * (e.g. user 999 on OriginOS / ColorOS) via Shizuku or copyable ADB commands, with zero root.
 */
public final class MultiAudioEngine {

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
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "tv.twitch.android.app"
    ));

    /** System packages that users frequently want in Multi-Audio (browsers, video, maps). */
    private static final Set<String> SYSTEM_AUDIO_PKGS = new HashSet<>(Arrays.asList(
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

        public String key() {
            return userId + ":" + pkg;
        }
    }

    public interface ScanCallback {
        void onScanned(List<AppEntry> apps, boolean shizukuReady, int activeCount, int cloneUsersFound);
    }

    public interface ToggleCallback {
        void onComplete(boolean ok, boolean newAllowedState, String message);
    }

    private MultiAudioEngine() {}

    /** Pure-JVM: strict package identifier validator to prevent any shell injection. */
    public static boolean isValidPackage(String pkg) {
        return pkg != null && pkg.length() >= 3 && pkg.length() <= 192
                && PKG_VALID.matcher(pkg).matches() && pkg.indexOf('.') > 0;
    }

    /** Pure-JVM: strict Android userId bounds check (0 = primary, 1..9999 = work/clone). */
    public static boolean isValidUserId(int userId) {
        return userId >= 0 && userId <= 9999;
    }

    /** Pure-JVM: whether a package is a common media/messenger/navigator/browser candidate. */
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
            // Some Android versions print "pkg" alone; others may include "pkg: ignore" or "pkg (uid)".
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

            Set<String> ignoredPrimary = new HashSet<>();
            Map<Integer, Set<String>> ignoredByCloneUser = new HashMap<>();
            Map<Integer, Set<String>> clonePackagesByUser = new HashMap<>();
            List<Integer> cloneUsers = new ArrayList<>();

            if (shizukuReady) {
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

            // Include any non-launcher package that already has TAKE_AUDIO_FOCUS ignore so user can reset it
            for (String pkg : ignoredPrimary) {
                if (seenPrimary.contains(pkg) || pkg.equals(selfPkg)) continue;
                String label = loadLabelByPkg(pm, pkg);
                labelByPkg.put(pkg, label);
                result.add(new AppEntry(pkg, 0, label, isSuggestedAudioApp(pkg), true));
            }

            // Include cloned user apps (e.g. OriginOS / ColorOS profile 999)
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
            final int finalActive = activeCount;
            final int cloneUsersCount = cloneUsers.size();
            mainHandler().post(() -> {
                if (cb != null) cb.onScanned(result, shizukuReady, finalActive, cloneUsersCount);
            });
        });
    }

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
            boolean ok = res != null && res.isSuccess();
            String msg = ok
                    ? (allowTogether ? L10n.tr("Одновременный звук включён") : L10n.tr("Возвращён стандартный фокус"))
                    : L10n.tr("Не удалось применить через Shizuku");
            mainHandler().post(() -> {
                if (cb != null) cb.onComplete(ok, ok ? allowTogether : !allowTogether, msg);
            });
        });
    }

    static void resetAllAsync(final Context context, final List<Target> targets, final ToggleCallback cb) {
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(() -> {
            String script = buildBatchSetScript(targets, false);
            if (script.isEmpty()) {
                mainHandler().post(() -> {
                    if (cb != null) cb.onComplete(true, false, L10n.tr("Нет активных правил"));
                });
                return;
            }
            ShizukuHelper.ExecResult res = ShizukuHelper.exec(appCtx, script);
            boolean ok = res != null && res.isSuccess();
            String msg = ok ? L10n.tr("Все приложения возвращены в стандартный режим")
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
