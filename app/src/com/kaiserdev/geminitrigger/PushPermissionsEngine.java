package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ultimate Push & Permissions Unlocker engine for Chinese Android ROMs (OriginOS, ColorOS, HyperOS).
 * Scans all user-launchable apps, audits live Doze / Notification / NetPolicy health, and applies
 * batched sanctioned Android shell policies (via Shizuku) or exports an exact ADB script for PC.
 */
public final class PushPermissionsEngine {
    public static final int FLAG_NOTIFS = 1;
    public static final int FLAG_BACKGROUND = 1 << 1;
    public static final int FLAG_NETWORK = 1 << 2;
    public static final int FLAG_OVERLAY = 1 << 3;
    public static final int FLAG_FIX_FCM = 1 << 4;
    public static final int FLAG_AUTOSTART = 1 << 5;

    public static final int REVERT_NONE = 0;
    /** Safe rollback: removes KaiAssist Doze/NetPolicy/background overrides WITHOUT revoking notifications or Autostart. */
    public static final int REVERT_SAFE_ONLY = 1;
    /** Explicit destructive mute: removes Doze/NetPolicy AND revokes POST_NOTIFICATIONS + sets POST_NOTIFICATION ignore. */
    public static final int REVERT_FULL_MUTE = 2;

    public static final int DEFAULT_FLAGS = FLAG_NOTIFS | FLAG_BACKGROUND | FLAG_NETWORK | FLAG_FIX_FCM | FLAG_AUTOSTART;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static Handler mainHandler;

    private static Handler mainHandler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }
    private static final Pattern PKG_VALID = Pattern.compile("^[a-zA-Z0-9._]+$");

    /** Curated high-priority push apps (messengers, mail, banks, smart home, watches, delivery, VPN, AI). */
    private static final Set<String> PRIORITY_PKGS = new HashSet<>(Arrays.asList(
            "com.kaiserdev.geminitrigger",
            // Messengers & Calls
            "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram",
            "tw.nekomimi.nekogram", "xyz.nextalone.nagram", "com.exteragram.messenger",
            "com.radolyn.ayugram", "com.whatsapp", "com.whatsapp.w4b", "com.viber.voip",
            "com.vkontakte.android", "com.vk.im", "ua.itaysonlab.vkx", "ru.ok.android",
            "com.discord", "com.maxmessenger", "com.beint.zangi", "com.imo.android.imoim",
            "io.element.android.x", "com.instagram.android", "com.bitrix24.android",
            "com.google.android.apps.messaging", "com.google.android.apps.tachyon",
            // Mail & Calendar
            "com.google.android.gm", "ru.mail.mailapp", "ru.yandex.mail",
            "com.microsoft.office.outlook", "com.fsck.k9", "com.google.android.calendar",
            // Banks & Finance
            "ru.sberbankmobile", "com.idamob.tinkoff.android", "ru.alfabank.mobile.android",
            "ru.vtb24.mobilebanking.android", "ru.gazprombank.android.mobilebank.app",
            "ru.ozon.fintech.finance", "com.yandex.bank", "ru.yoo.money", "ru.raiffeisennews",
            "ru.sovcomcard.halva.v1", "ru.tinkoff.investing",
            // Delivery, Marketplaces & Taxi
            "ru.ozon.app.android", "com.wildberries.ru", "com.avito.android",
            "com.logistic.sdek", "com.octopod.russianpost.client.android",
            "ru.yandex.taxi", "ru.foodfox.client", "com.deliveryclub", "ru.beru.android",
            // Smart Home & Wearables
            "com.xiaomi.smarthome", "com.yandex.iot", "com.tuya.smartlife", "com.dreame.smartlife",
            "io.homeassistant.companion.android", "com.samsung.android.oneconnect",
            "com.samsung.android.app.watchmanager", "com.google.android.wearable.app",
            "com.xiaomi.wearable", "com.huawei.health", "com.keenetic.kn",
            // VPN, 2FA, AI & Utilities
            "org.amnezia.vpn", "org.amnezia.awg", "com.kaiser.vedavpn", "app.hiddify.com",
            "com.v2ray.ang", "com.v2raytun.android", "com.happproxy", "su.happ.proxyutility",
            "com.wireguard.android", "com.adguard.android", "com.arlosoft.macrodroid",
            "com.google.android.apps.authenticator2", "authenticator.two.factor.authentication.otp",
            "com.openai.chatgpt", "com.google.android.apps.bard", "ai.perplexity.app.android",
            "app.source.getcontact", "com.turbo.alarm"
    ));

    public static final class AppEntry {
        public final String pkg;
        public final String label;
        public final int uid;
        public final boolean priority;
        public final boolean systemApp;
        public boolean dozeExempt;
        public boolean notifGranted;
        public boolean netWhitelisted;
        public boolean shizukuAudited;
        public boolean autostartAudited;
        public boolean autostartAllowed;
        public boolean selected;

        public AppEntry(String pkg, String label, int uid, boolean priority, boolean systemApp,
                        boolean dozeExempt, boolean notifGranted, boolean netWhitelisted, boolean shizukuAudited,
                        boolean autostartAudited, boolean autostartAllowed) {
            this.pkg = pkg;
            this.label = label;
            this.uid = uid;
            this.priority = priority;
            this.systemApp = systemApp;
            this.dozeExempt = dozeExempt;
            this.notifGranted = notifGranted;
            this.netWhitelisted = netWhitelisted;
            this.shizukuAudited = shizukuAudited;
            this.autostartAudited = autostartAudited;
            this.autostartAllowed = autostartAllowed;
            // Never blindly auto-select 50 apps on screen open (prevents accidental mass-modification of already-working apps).
            this.selected = false;
        }

        boolean isFullyUnlocked() {
            return dozeExempt
                    && notifGranted
                    && (!shizukuAudited || netWhitelisted || uid < 10000)
                    && (!autostartAudited || autostartAllowed);
        }

        boolean isPartiallyUnlocked() {
            return !isFullyUnlocked() && (dozeExempt || netWhitelisted || (autostartAudited && autostartAllowed));
        }
    }

    interface ScanCallback {
        void onScanned(List<AppEntry> apps, boolean shizukuReady, boolean fcmExempt);
    }

    interface ActionCallback {
        void onProgress(String status);
        void onComplete(boolean ok, int processedCount, String summary);
    }

    static void scanAllAppsAsync(final Context context, final ScanCallback cb) {
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(() -> {
            ShizukuHelper.tryRequestBinderSync(appCtx);
            boolean shizukuReady = ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission();
            Set<Integer> netWhiteUids = new HashSet<>();
            Set<String> dozePkgs = new HashSet<>();
            Set<String> autostartTracked = new HashSet<>();
            Set<String> autostartAllowed = new HashSet<>();
            Set<String> notifIgnoredPkgs = new HashSet<>();
            if (shizukuReady) {
                readShizukuWhitelists(appCtx, dozePkgs, netWhiteUids, autostartTracked, autostartAllowed, notifIgnoredPkgs);
            }

            PowerManager pmgr = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
            PackageManager pm = appCtx.getPackageManager();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(launcher, 0);

            Set<String> seen = new HashSet<>();
            List<AppEntry> result = new ArrayList<>();
            for (ResolveInfo ri : resolved) {
                if (ri == null || ri.activityInfo == null || ri.activityInfo.applicationInfo == null) continue;
                ApplicationInfo ai = ri.activityInfo.applicationInfo;
                String pkg = ai.packageName;
                if (pkg == null || !seen.add(pkg) || !ai.enabled) continue;
                boolean isSys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
                boolean isPrio = PRIORITY_PKGS.contains(pkg);
                // Keep all user-installed apps + priority system apps (Gmail, Maps, Calendar, Messages, etc.)
                if (isSys && !isPrio) continue;

                String label = "";
                try {
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (cs != null) label = cs.toString().replace('\n', ' ').trim();
                } catch (Throwable ignored) {}
                if (label.isEmpty()) label = pkg;

                boolean doze = dozePkgs.contains(pkg)
                        || (pmgr != null && safeIsIgnoringBattery(pmgr, pkg));
                boolean notif = true;
                if (Build.VERSION.SDK_INT >= 33) {
                    try {
                        notif = pm.checkPermission("android.permission.POST_NOTIFICATIONS", pkg)
                                == PackageManager.PERMISSION_GRANTED;
                    } catch (Throwable ignored) {}
                }
                if (notif && notifIgnoredPkgs.contains(pkg)) {
                    notif = false;
                }
                boolean net = netWhiteUids.contains(ai.uid);
                boolean asAudited = autostartTracked.contains(pkg);
                boolean asAllowed = autostartAllowed.contains(pkg);
                result.add(new AppEntry(pkg, label, ai.uid, isPrio, isSys, doze, notif, net, shizukuReady, asAudited, asAllowed));
            }

            // Sort: Priority first -> Restricted before Unlocked -> Alphabetical
            final Collator collator = Collator.getInstance(Locale.getDefault());
            Collections.sort(result, (a, b) -> {
                if (a.priority != b.priority) return a.priority ? -1 : 1;
                if (a.isFullyUnlocked() != b.isFullyUnlocked()) return a.isFullyUnlocked() ? 1 : -1;
                return collator.compare(a.label, b.label);
            });

            boolean fcmOk = dozePkgs.contains("com.google.android.gms")
                    || (pmgr != null && safeIsIgnoringBattery(pmgr, "com.google.android.gms"));

            mainHandler().post(() -> {
                if (cb != null) cb.onScanned(result, shizukuReady, fcmOk);
            });
        });
    }

    private static boolean safeIsIgnoringBattery(PowerManager pmgr, String pkg) {
        try {
            return pmgr.isIgnoringBatteryOptimizations(pkg);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void readShizukuWhitelists(Context appCtx, Set<String> dozePkgs, Set<Integer> netWhiteUids,
                                              Set<String> autostartTracked, Set<String> autostartAllowed,
                                              Set<String> notifIgnoredPkgs) {
        try {
            ShizukuHelper.ExecResult r1 = ShizukuHelper.exec(appCtx, "cmd deviceidle whitelist");
            if (r1 != null && r1.stdout != null) {
                for (String line : r1.stdout.split("\n")) {
                    String[] parts = line.trim().split(",");
                    if (parts.length >= 2) dozePkgs.add(parts[1].trim());
                }
            }
            ShizukuHelper.ExecResult r2 = ShizukuHelper.exec(appCtx, "cmd netpolicy list restrict-background-whitelist");
            if (r2 != null && r2.stdout != null) {
                Matcher m = Pattern.compile("\\b(\\d{4,9})\\b").matcher(r2.stdout);
                while (m.find()) {
                    try { netWhiteUids.add(Integer.parseInt(m.group(1))); } catch (NumberFormatException ignored) {}
                }
            }
            if (notifIgnoredPkgs != null) {
                ShizukuHelper.ExecResult rNotif = ShizukuHelper.exec(appCtx,
                        "cmd appops query-op --user 0 POST_NOTIFICATION ignore 2>/dev/null");
                if (rNotif != null && rNotif.stdout != null) {
                    for (String line : rNotif.stdout.split("\n")) {
                        String pkg = line.trim();
                        if (!pkg.isEmpty() && PKG_VALID.matcher(pkg).matches()) {
                            notifIgnoredPkgs.add(pkg);
                        }
                    }
                }
            }
            if (autostartTracked != null && autostartAllowed != null) {
                readVivoAutostartState(appCtx, autostartTracked, autostartAllowed);
            }
        } catch (Throwable ignored) {}
    }

    private static void readVivoAutostartState(Context appCtx, Set<String> tracked, Set<String> allowed) {
        try {
            ShizukuHelper.ExecResult r3 = ShizukuHelper.exec(appCtx,
                    "content query --uri content://com.vivo.permissionmanager.provider.permission/bg_start_up_apps 2>/dev/null");
            if (r3 == null || r3.stdout == null || r3.stdout.isEmpty()) return;
            Pattern pPkg = Pattern.compile("pkgname=([^\\s,]+)");
            Pattern pState = Pattern.compile("currentstate=(\\d+)");
            for (String line : r3.stdout.split("\n")) {
                Matcher mp = pPkg.matcher(line);
                Matcher ms = pState.matcher(line);
                if (mp.find() && ms.find()) {
                    String pkg = mp.group(1).trim();
                    tracked.add(pkg);
                    if ("0".equals(ms.group(1).trim())) {
                        allowed.add(pkg);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    /** Pure-JVM detector for China-ROM OriginOS where PEM ignores AOSP deviceidle whitelist for QuickFreezer. */
    public static boolean isChinaOriginOs(boolean isOriginOs, String overseasProp) {
        if (!isOriginOs || overseasProp == null) return false;
        String v = overseasProp.trim();
        return "no".equalsIgnoreCase(v) || "false".equalsIgnoreCase(v) || "0".equals(v);
    }

    static boolean isChinaOriginOs(Context context) {
        if (context == null || !RomProfile.isOriginOs(context)) return false;
        return isChinaOriginOs(true, RomProfile.getSystemProperty("ro.vivo.product.overseas"));
    }

    /**
     * Resolves which selected apps must pass through AutoStartAutomationEngine.
     * On OriginOS, Associated Startup ("Связанный запуск", bring_up_other_apps) is stored in a
     * signature-protected provider unreadable from shell/Shizuku, so enabling must ALWAYS visit
     * every selected target even when bg_start_up_apps (Autostart) is already allowed — ensuring
     * both Autostart AND Associated Startup are verified/enabled for Google FCM wakeups.
     */
    public static List<AppEntry> resolveAutostartTargets(List<AppEntry> targets,
                                                         boolean isOriginOs,
                                                         boolean enableAutostart) {
        List<AppEntry> out = new ArrayList<>();
        if (targets == null || targets.isEmpty()) return out;
        for (AppEntry t : targets) {
            if (t == null) continue;
            if (enableAutostart) {
                if (isOriginOs || !t.autostartAudited || !t.autostartAllowed) {
                    out.add(t);
                }
            } else {
                if (!t.autostartAudited || t.autostartAllowed) {
                    out.add(t);
                }
            }
        }
        return out;
    }

    static String buildShellCommandsForApp(AppEntry app, int flags, boolean revert) {
        return buildShellCommandsForApp(app, flags, revert ? REVERT_SAFE_ONLY : REVERT_NONE);
    }

    static String buildShellCommandsForApp(AppEntry app, int flags, int revertMode) {
        if (app == null) return "";
        return buildShellCommandsForPackage(app.pkg, app.uid, flags, revertMode);
    }

    /** Pure-JVM shell command builder for PushPermissionsEngine (unit-tested for safety & ordering). */
    public static String buildShellCommandsForPackage(String pkg, int uid, int flags, int revertMode) {
        if (pkg == null || !PKG_VALID.matcher(pkg).matches()) return "";
        String p = pkg;
        StringBuilder sb = new StringBuilder();
        if (revertMode != REVERT_NONE) {
            sb.append("cmd deviceidle whitelist -").append(p).append(" >/dev/null 2>&1; ");
            if (revertMode == REVERT_FULL_MUTE) {
                sb.append("am set-standby-bucket ").append(p).append(" working_set >/dev/null 2>&1; ");
                sb.append("pm revoke ").append(p).append(" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1; ");
                sb.append("cmd appops set ").append(p).append(" POST_NOTIFICATION ignore >/dev/null 2>&1; ");
            } else {
                // Safe rollback must NEVER lock REASON_MAIN_FORCED_BY_USER working_set (20);
                // setting active (10) also heals any app previously stuck in working_set by older rollbacks.
                sb.append("am set-standby-bucket ").append(p).append(" active >/dev/null 2>&1; ");
            }
            sb.append("cmd appops set ").append(p).append(" USE_FULL_SCREEN_INTENT default >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" TURN_SCREEN_ON default >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" SCHEDULE_EXACT_ALARM default >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" RUN_IN_BACKGROUND default >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" RUN_ANY_IN_BACKGROUND default >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" AUTO_REVOKE_PERMISSIONS_IF_UNUSED default >/dev/null 2>&1; ");
            if (uid >= 10000) {
                sb.append("cmd netpolicy remove restrict-background-whitelist ").append(uid).append(" >/dev/null 2>&1; ");
                sb.append("cmd netpolicy remove app-idle-whitelist ").append(uid).append(" >/dev/null 2>&1; ");
            }
            return sb.toString();
        }
        if ((flags & FLAG_NOTIFS) != 0) {
            // Clear any prior UID-mode POST_NOTIFICATION ignore (e.g. from earlier destructive revert) BEFORE granting!
            if (uid >= 0) {
                sb.append("cmd appops set --uid ").append(uid).append(" POST_NOTIFICATION default >/dev/null 2>&1; ");
            } else {
                sb.append("cmd appops set ").append(p).append(" POST_NOTIFICATION default >/dev/null 2>&1; ");
            }
            sb.append("pm grant ").append(p).append(" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" POST_NOTIFICATION allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" USE_FULL_SCREEN_INTENT allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" TURN_SCREEN_ON allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" VIBRATE allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1; ");
        }
        if ((flags & FLAG_BACKGROUND) != 0) {
            // Set active bucket BEFORE adding to Doze whitelist so EXEMPTED (5) always takes final precedence!
            sb.append("am set-standby-bucket ").append(p).append(" active >/dev/null 2>&1; ");
            sb.append("cmd deviceidle whitelist +").append(p).append(" >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" RUN_IN_BACKGROUND allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" START_FOREGROUND allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" WAKE_LOCK allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore >/dev/null 2>&1; ");
            sb.append("cmd app_hibernation set-state ").append(p).append(" false >/dev/null 2>&1; ");
        }
        if ((flags & FLAG_NETWORK) != 0 && uid >= 10000) {
            sb.append("cmd netpolicy add restrict-background-whitelist ").append(uid).append(" >/dev/null 2>&1; ");
            sb.append("cmd netpolicy add app-idle-whitelist ").append(uid).append(" >/dev/null 2>&1; ");
        }
        if ((flags & FLAG_OVERLAY) != 0) {
            sb.append("cmd appops set ").append(p).append(" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" PICTURE_IN_PICTURE allow >/dev/null 2>&1; ");
            sb.append("cmd appops set ").append(p).append(" ACCESS_RESTRICTED_SETTINGS allow >/dev/null 2>&1; ");
        }
        return sb.toString();
    }

    /** Pure-JVM FCM channel command builder: keeps GMS/GSF in EXEMPTED (5) and never downgrades them to active (10). */
    public static String buildFcmFixCommandsForPackage(String pkg, int uid) {
        if (pkg == null || !PKG_VALID.matcher(pkg).matches()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("cmd deviceidle whitelist +").append(pkg).append(" >/dev/null 2>&1; ");
        sb.append("cmd appops set ").append(pkg).append(" RUN_IN_BACKGROUND allow >/dev/null 2>&1; ");
        sb.append("cmd appops set ").append(pkg).append(" RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; ");
        sb.append("cmd appops set ").append(pkg).append(" WAKE_LOCK allow >/dev/null 2>&1; ");
        sb.append("cmd app_hibernation set-state ").append(pkg).append(" false >/dev/null 2>&1; ");
        if (uid >= 10000) {
            sb.append("cmd netpolicy add restrict-background-whitelist ").append(uid).append(" >/dev/null 2>&1; ");
            sb.append("cmd netpolicy add app-idle-whitelist ").append(uid).append(" >/dev/null 2>&1; ");
        }
        return sb.toString();
    }

    private static String buildFcmFixCommands(Context c) {
        StringBuilder sb = new StringBuilder();
        PackageManager pm = c.getPackageManager();
        for (String pkg : new String[]{"com.google.android.gms", "com.google.android.gsf"}) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                if (ai == null || !ai.enabled) continue;
                sb.append(buildFcmFixCommandsForPackage(pkg, ai.uid));
            } catch (Throwable ignored) {}
        }
        return sb.toString();
    }

    /** Executes all selected unlocks in clean Shizuku shell batches (fast, zero process spam). */
    static void applyAsync(final Context context, final List<AppEntry> targets, final int flags,
                           final int revertMode, final ActionCallback cb) {
        final boolean revert = (revertMode != REVERT_NONE);
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(() -> {
            ShizukuHelper.tryRequestBinderSync(appCtx);
            if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                postComplete(cb, false, 0,
                        "Shizuku не активен. Запустите Shizuku или нажмите «ADB» для копирования скрипта на ПК.");
                return;
            }
            if (targets == null || targets.isEmpty()) {
                postComplete(cb, false, 0, "Отметьте хотя бы одно приложение в списке.");
                return;
            }
            int done = 0;
            int failedBatches = 0;
            String lastErr = "";
            // 2 apps per batch (~1.5s) stays safely below ShizukuUserService's 12s command timeout
            int batchSize = 2;
            for (int start = 0; start < targets.size(); start += batchSize) {
                int end = Math.min(targets.size(), start + batchSize);
                String firstName = targets.get(start).label;
                postProgress(cb, (revert ? "Сброс (" : "Разблокировка (") + end + "/" + targets.size() + "): " + firstName + "…");
                StringBuilder batch = new StringBuilder();
                for (int i = start; i < end; i++) {
                    batch.append(buildShellCommandsForApp(targets.get(i), flags, revertMode));
                }
                if (batch.length() == 0) continue;
                batch.append("true");
                ShizukuHelper.ExecResult res = ShizukuHelper.exec(appCtx, batch.toString());
                if (res != null && res.exitCode >= 0) {
                    done += (end - start);
                } else {
                    failedBatches++;
                    lastErr = (res != null && res.stderr != null && !res.stderr.isEmpty())
                            ? res.stderr : "Сбой связи Shizuku";
                    if (!ShizukuHelper.isBinderAlive()) break;
                }
            }
            boolean fcmApplied = false;
            if (!revert && (flags & FLAG_FIX_FCM) != 0 && ShizukuHelper.isBinderAlive()) {
                postProgress(cb, "Ускорение канала Google FCM (GMS / GSF)…");
                String fcmCmd = buildFcmFixCommands(appCtx);
                if (!fcmCmd.isEmpty()) {
                    ShizukuHelper.ExecResult fcmRes = ShizukuHelper.exec(appCtx, fcmCmd + "true");
                    fcmApplied = (fcmRes != null && fcmRes.exitCode >= 0);
                }
            }

            if (done == 0 && failedBatches > 0) {
                postComplete(cb, false, 0, "Не удалось выполнить команды через Shizuku: " + lastErr);
                return;
            }

            // Live post-apply system readback verification
            postProgress(cb, "Проверка подтверждённых системных политик…");
            Set<String> postDoze = new HashSet<>();
            Set<Integer> postNet = new HashSet<>();
            readShizukuWhitelists(appCtx, postDoze, postNet, null, null, null);
            int verifiedDoze = 0;
            int verifiedNet = 0;
            int netEligible = 0;
            for (AppEntry t : targets) {
                if (postDoze.contains(t.pkg)) verifiedDoze++;
                if (t.uid >= 10000) {
                    netEligible++;
                    if (postNet.contains(t.uid)) verifiedNet++;
                }
            }

            String summary;
            if (revert) {
                int removedDoze = targets.size() - verifiedDoze;
                if (revertMode == REVERT_FULL_MUTE) {
                    summary = "Сброс выполнен (" + done + "/" + targets.size()
                            + "). Снято с Doze: " + removedDoze + "/" + targets.size() + " · Уведомления отключены.";
                } else {
                    summary = "Стандарт восстановлен (" + done + "/" + targets.size()
                            + "). Снято с Doze: " + removedDoze + "/" + targets.size() + " · Уведомления сохранены.";
                    if (isChinaOriginOs(appCtx)) {
                        summary += " · Если в Vivo было «Высокое энергопотребление», переключите его Выкл→Вкл.";
                    }
                }
            } else {
                StringBuilder s = new StringBuilder();
                s.append("Подтверждено системой: ");
                if ((flags & FLAG_BACKGROUND) != 0) {
                    s.append("Doze ").append(verifiedDoze).append("/").append(targets.size());
                }
                if ((flags & FLAG_NETWORK) != 0 && netEligible > 0) {
                    if ((flags & FLAG_BACKGROUND) != 0) s.append(" · ");
                    s.append("Сеть 24/7 ").append(verifiedNet).append("/").append(netEligible);
                }
                if ((flags & FLAG_BACKGROUND) == 0 && (flags & FLAG_NETWORK) == 0) {
                    s.append("обработано ").append(done).append("/").append(targets.size());
                }
                if (fcmApplied) s.append(" · Google FCM OK");
                if (failedBatches > 0) s.append(" (сбоев: ").append(failedBatches).append(")");
                summary = s.toString();
            }
            postComplete(cb, failedBatches == 0, done, summary);
        });
    }

    /** Generates a ready-to-run ADB shell script for users who prefer running it from a PC without Shizuku. */
    static String buildPcAdbScript(Context c, List<AppEntry> targets, int flags) {
        StringBuilder sb = new StringBuilder();
        sb.append("# KaiAssist · Скрипт разблокировки пушей и прав (ADB)\n");
        sb.append("# Запустите в PowerShell или командной строке ПК при подключённом телефоне:\n\n");
        for (AppEntry app : targets) {
            if (app == null || app.pkg == null || !PKG_VALID.matcher(app.pkg).matches()) continue;
            sb.append("# ").append(app.label).append(" (").append(app.pkg).append(")\n");
            String cmd = buildShellCommandsForApp(app, flags, false).trim();
            if (!cmd.isEmpty()) {
                sb.append("adb shell \"").append(cmd).append("\"\n");
            }
        }
        if ((flags & FLAG_FIX_FCM) != 0) {
            String fcm = buildFcmFixCommands(c).trim();
            if (!fcm.isEmpty()) {
                sb.append("\n# Канал Google FCM (GMS / GSF)\n");
                sb.append("adb shell \"").append(fcm).append("\"\n");
            }
        }
        return sb.toString();
    }

    private static void postProgress(ActionCallback cb, String msg) {
        if (cb != null) mainHandler().post(() -> cb.onProgress(msg));
    }

    private static void postComplete(ActionCallback cb, boolean ok, int count, String msg) {
        if (cb != null) mainHandler().post(() -> cb.onComplete(ok, count, msg));
    }
}
