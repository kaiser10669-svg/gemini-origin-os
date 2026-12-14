package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Built-in OriginOS Anti-Brick Debloat Engine powered by Shizuku.
 * Mirrors the hardened Debloat_OriginOS.ps1 rules:
 * - 75 core/Gemini/camera packages permanently protected
 * - Runtime sharedUserId & FLAG_PERSISTENT inspection before touching any package
 * - Zero-prompt pm disable-user --user 0 (no AccountVerifyActivity lock) + standby freeze fallback
 * - Alternative browser/IME/store checks before replacing built-in apps
 */
public final class OriginOsDebloatEngine {

    private static final String PREFS_NAME = "originos_debloat_prefs";
    private static final String KEY_DISABLED_HISTORY = "disabled_history";
    private static final String KEY_MUTED_HISTORY = "muted_history";
    private static final String KEY_LAST_RUN_TIME = "last_run_time";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static final Set<String> PROTECTED_PACKAGES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.incallui",
            "com.android.server.telecom",
            "com.android.contacts",
            "com.android.mms",
            "com.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.android.vending",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.webview",
            "com.google.android.googlequicksearchbox",
            "com.google.android.apps.bard",
            "com.kaiserdev.geminitrigger",
            "com.parallelc.micts",
            "moe.shizuku.privileged.api",
            // Gemini by kaiser trigger loop
            "com.vivo.ai.copilot",
            "com.vivo.ai.base.copilot",
            "com.vivo.ai.copilot.shortcut.component",
            "com.vivo.agent",
            "com.vivo.SmartKey",
            "com.vivo.vtouch",
            "com.vivo.wallet",
            "com.vivo.quickpay",
            "com.vivo.pay",
            "com.vivo.aiengine",
            "com.vivo.bluelm",
            "com.vivo.aigc",
            "com.vivo.voicewakeup",
            "com.vivo.voicerecognition",
            "com.vivo.ai.gptagent",
            // OriginOS core, Zeiss camera, pushes, launcher, biometrics & sharedUser/PERSISTENT modules
            "com.vivo.permissionmanager",
            "com.vivo.safecenter",
            "com.iqoo.secure",
            "com.vivo.daemonService",
            "com.vivo.upslide",
            "com.bbk.launcher2",
            "com.vivo.recents",
            "com.vivo.frameworkui",
            "com.vivo.systemuiplugin",
            "com.vivo.alphacamera",
            "com.android.camera",
            "com.android.cameraextensions",
            "com.vivo.gallery",
            "com.vivo.smartshot",
            "com.vivo.pem",
            "com.vivo.abe",
            "com.vivo.sps",
            "com.vivo.dr",
            "com.vivo.epm",
            "com.vivo.vms",
            "com.vivo.musicwidgetmix",
            "com.vivo.healthwidget",
            "com.vivo.pushservice",
            "com.vivo.secime.service",
            "com.vivo.easyshare",
            "com.bbk.account",
            "com.bbk.updater",
            "com.vivo.findphone",
            "com.vivo.globalsearch",
            "com.vivo.fingerprint",
            "com.vivo.fingerprintui",
            "com.vivo.fingerprintvit",
            "com.vivo.faceunlock",
            "com.vivo.faceui",
            "com.bbk.facewake",
            "com.vivo.networkstate",
            "com.vivo.telephonyapp",
            "com.vivo.smartanswer",
            "com.android.bbklog",
            "com.vivo.vivokaraoke",
            "com.vivo.gamewatch",
            "com.bbk.iqoo.logsystem",
            "com.vivo.car.networking",
            "com.vivo.doubletimezoneclock",
            "com.vivo.sdkplugin",
            "com.vivo.familycare.local",
            "com.vivo.Tips",
            "com.vivo.space",
            "com.vivo.magazine",
            // ColorOS / OPPO / OnePlus / Realme core, Breeno bridge, camera, battery & safety modules
            "com.heytap.speechassist",
            "com.coloros.speechassist",
            "com.oplus.speechassist",
            "com.coloros.voiceassist",
            "com.heytap.speechassist.shortcut",
            "com.oplus.aiassistant",
            "com.heytap.tas",
            "com.oplus.tas",
            "com.coloros.tas",
            "com.nearme.wallet",
            "com.finshell.wallet",
            "com.coloros.wallet",
            "com.oplus.wallet",
            "com.heytap.wallet",
            "com.oppo.wallet",
            "com.coloros.directui",
            "com.oplus.directui",
            "com.heytap.directui",
            "com.oplus.camera",
            "com.oppo.camera",
            "com.oneplus.camera",
            "com.oplus.safecenter",
            "com.coloros.safecenter",
            "com.oplus.battery",
            "com.oplus.athena",
            "com.oplus.systemui",
            "com.oplus.launcher",
            "com.coloros.lockscreen",
            "com.oplus.gesture",
            "com.heytap.usercenter"
    )));

    public static final List<String> LEVEL1_ISOLATED_BLOAT = Collections.unmodifiableList(Arrays.asList(
            "com.vivo.are",
            "com.vivo.nps",
            "com.vivo.hybrid",
            "com.vivo.hiboard",
            "com.vivo.puresearch",
            "com.vivo.cardstore",
            "com.vivo.walkietalkie",
            "com.vivo.remoteassistant",
            "com.vivo.smartoffice",
            "com.vivo.smartLife",
            "com.vivo.lifeservice",
            "com.vivo.vhome",
            "com.vivo.vhomeguide",
            "com.vivo.widget.vhome",
            "com.vivo.widget.iot",
            "com.vivo.desktopstickers",
            "com.vivo.pcsuite",
            "com.vivo.email",
            "com.vivo.browser.novel.widget",
            "com.vivo.healthcode",
            "com.xtc.originwidget",
            "com.vivo.sosappwidget",
            "com.vivo.familycare.widget",
            "com.vivo.wallet.appwidget",
            "com.vivo.ese.widget",
            "com.vivo.video.widget",
            "com.unionpay.tsmservice",
            "com.rongcard.eid",
            "com.vivo.game",
            "com.vivo.gametrain",
            "com.vivo.countdownwidget",
            "com.vivo.card",
            "com.vivo.ai.widget.component",
            "com.vivo.ai.widget.generate"
    ));

    public static final List<String> BACKGROUND_MUTE_PACKAGES = Collections.unmodifiableList(Arrays.asList(
            "com.vivo.magazine",
            "com.vivo.sdkplugin",
            "com.vivo.familycare.local",
            "com.vivo.Tips",
            "com.vivo.space"
    ));

    public static final List<String> LEVEL3_CHINESE_MEDIA = Collections.unmodifiableList(Arrays.asList(
            "com.sohu.sohuvideo",
            "com.tencent.qqlive",
            "com.ss.android.ugc.aweme",
            "com.ss.android.ugc.livelite",
            "com.ss.android.yumme.video",
            "com.kaixinkan.ugc.video.atom",
            "com.kuaishou.nebula",
            "com.smile.gifmaker",
            "com.kwai.hisense",
            "com.kwai.theater",
            "com.kwai.videoeditor",
            "com.chaozh.iReader",
            "com.dragon.read",
            "com.kylin.read",
            "com.phoenix.read",
            "com.xs.fm",
            "com.xs.fm.lite",
            "com.luna.music",
            "com.sankuai.meituan",
            "com.baidu.homework",
            "com.kuaiduizuoye.scan",
            "com.aitutor.hippo"
    ));

    public static final List<String> LEVEL1_COLOROS_BLOAT = Collections.unmodifiableList(Arrays.asList(
            "com.heytap.themestore",
            "com.nearme.themestore",
            "com.coloros.gamespace",
            "com.oplus.games",
            "com.coloros.childrenspace",
            "com.coloros.healthcheck",
            "com.heytap.health",
            "com.coloros.smartdrive",
            "com.oplus.smartdrive",
            "com.heytap.cloud",
            "com.coloros.cloud",
            "com.heytap.quicksearchbox",
            "com.coloros.oshare",
            "com.coloros.floatassistant",
            "com.oplus.metis",
            "com.coloros.karaoke",
            "com.coloros.feedback",
            "com.oplus.crashbox",
            "com.nearme.statistics.rom",
            "com.coloros.card",
            "com.oplus.card"
    ));

    public static final List<String> BACKGROUND_MUTE_COLOROS = Collections.unmodifiableList(Arrays.asList(
            "com.heytap.pictorial",
            "com.coloros.pictorial",
            "com.coloros.assistantscreen",
            "com.oplus.cosa"
    ));

    public static final List<String> LEVEL3_COLOROS_MEDIA = Collections.unmodifiableList(Arrays.asList(
            "com.heytap.yoli",
            "com.heytap.music",
            "com.heytap.reader",
            "com.oppo.book",
            "com.nearme.gamecenter",
            "com.heytap.gamecenter"
    ));

    private static final List<String> CHINESE_IME_CANDIDATES = Collections.unmodifiableList(Arrays.asList(
            "com.baidu.input_vivo",
            "com.vivo.ai.ime.nex",
            "com.baidu.input_oppo",
            "com.sohu.inputmethod.sogou.oem",
            "com.iflytek.inputmethod.oppo"
    ));

    private static final Map<String, String> ALT_BROWSERS = new LinkedHashMap<>();
    private static final Map<String, String> ALT_STORES = new LinkedHashMap<>();
    static {
        ALT_BROWSERS.put("com.android.chrome", "Chrome");
        ALT_BROWSERS.put("com.yandex.browser", "Яндекс Браузер");
        ALT_BROWSERS.put("org.mozilla.firefox", "Firefox");
        ALT_BROWSERS.put("com.microsoft.emmx", "Edge");
        ALT_BROWSERS.put("com.brave.browser", "Brave");
        ALT_BROWSERS.put("com.opera.browser", "Opera");
        ALT_BROWSERS.put("com.aloha.browser", "Aloha");
        ALT_BROWSERS.put("com.vivaldi.browser", "Vivaldi");

        ALT_STORES.put("com.android.vending", "Google Play");
        ALT_STORES.put("ru.vk.store", "RuStore");
    }

    public static class AuditReport {
        public final List<String> level1Active = new ArrayList<>();
        public final List<String> bgMuteActive = new ArrayList<>();
        public boolean browserActive;
        public String altBrowserLabel;
        public final List<String> chineseImesActive = new ArrayList<>();
        public String altImeId;
        public String altImeLabel;
        public boolean appStoreActive;
        public String altStoreLabel;
        public final List<String> level3Active = new ArrayList<>();
        public int protectedSkipped;
        public int alreadyDisabledCount;
        public final List<String> allDisabledKnown = new ArrayList<>();
        public int storedUndoCount;
        public boolean hasHistory;
        public boolean colorOsDetected;
        public String oemShortTitle = "OriginOS";
        public String activeBrowserPkg = "com.vivo.browser";
        public String activeStorePkg = "com.bbk.appstore";

        public int getLevel1TotalCount() {
            return level1Active.size() + bgMuteActive.size();
        }

        public int getLevel2EligibleCount() {
            int count = 0;
            if (browserActive && altBrowserLabel != null) {
                count++;
            }
            if (!chineseImesActive.isEmpty() && altImeId != null) {
                count += chineseImesActive.size();
            }
            if (appStoreActive && altStoreLabel != null) {
                count++;
            }
            return count;
        }

        public int getLevel3Count() {
            return level3Active.size();
        }

        public int getTotalUndoAvailable() {
            return storedUndoCount;
        }
    }

    public interface DebloatCallback {
        void onProgress(String statusText);
        void onComplete(boolean success, String summaryMessage);
    }

    public static final class DebloatPackageItem {
        public final String pkg;
        public final String label;
        public final int level;
        public final boolean bgMuteOnly;
        public final boolean installed;
        public final boolean enabled;
        public final boolean mutedInPrefs;

        public DebloatPackageItem(String pkg, String label, int level, boolean bgMuteOnly,
                                  boolean installed, boolean enabled, boolean mutedInPrefs) {
            this.pkg = pkg;
            this.label = label;
            this.level = level;
            this.bgMuteOnly = bgMuteOnly;
            this.installed = installed;
            this.enabled = enabled;
            this.mutedInPrefs = mutedInPrefs;
        }
    }

    private static final Map<String, String> PACKAGE_LABELS = new LinkedHashMap<>();
    static {
        PACKAGE_LABELS.put("com.vivo.are", "Vivo AR-сервис");
        PACKAGE_LABELS.put("com.vivo.nps", "Опросник Vivo NPS");
        PACKAGE_LABELS.put("com.vivo.hybrid", "Быстрые приложения (Quick Apps)");
        PACKAGE_LABELS.put("com.vivo.hiboard", "Лента HiBoard / Origin лента");
        PACKAGE_LABELS.put("com.vivo.puresearch", "Китайский поиск PureSearch");
        PACKAGE_LABELS.put("com.vivo.cardstore", "Магазин карточек и виджетов");
        PACKAGE_LABELS.put("com.vivo.walkietalkie", "Рация Vivo");
        PACKAGE_LABELS.put("com.vivo.remoteassistant", "Удалённый помощник Vivo");
        PACKAGE_LABELS.put("com.vivo.smartoffice", "Vivo Smart Office");
        PACKAGE_LABELS.put("com.vivo.smartLife", "Умный дом Vivo (CN)");
        PACKAGE_LABELS.put("com.vivo.lifeservice", "Сервисы жизни Vivo");
        PACKAGE_LABELS.put("com.vivo.vhome", "Умный дом VHome");
        PACKAGE_LABELS.put("com.vivo.vhomeguide", "Гид VHome");
        PACKAGE_LABELS.put("com.vivo.widget.vhome", "Виджет VHome");
        PACKAGE_LABELS.put("com.vivo.widget.iot", "IoT-виджет OriginOS");
        PACKAGE_LABELS.put("com.vivo.desktopstickers", "Наклейки рабочего стола");
        PACKAGE_LABELS.put("com.vivo.pcsuite", "ПК-сьют Vivo");
        PACKAGE_LABELS.put("com.vivo.email", "Встроенная почта Vivo");
        PACKAGE_LABELS.put("com.vivo.musicwidgetmix", "Музыкальный микс-виджет");
        PACKAGE_LABELS.put("com.vivo.browser.novel.widget", "Виджет новелл браузера");
        PACKAGE_LABELS.put("com.vivo.healthcode", "Код здоровья (CN)");
        PACKAGE_LABELS.put("com.xtc.originwidget", "Виджет XTC Origin");
        PACKAGE_LABELS.put("com.vivo.sosappwidget", "Виджет SOS (CN)");
        PACKAGE_LABELS.put("com.vivo.familycare.widget", "Виджет «Забота о семье»");
        PACKAGE_LABELS.put("com.vivo.wallet.appwidget", "Виджет Vivo Wallet");
        PACKAGE_LABELS.put("com.vivo.ese.widget", "Виджет карт eSE");
        PACKAGE_LABELS.put("com.vivo.video.widget", "Видео-виджет Vivo");
        PACKAGE_LABELS.put("com.vivo.pay", "Vivo Pay (CN)");
        PACKAGE_LABELS.put("com.vivo.quickpay", "Быстрая оплата (CN)");
        PACKAGE_LABELS.put("com.unionpay.tsmservice", "UnionPay TSM");
        PACKAGE_LABELS.put("com.rongcard.eid", "RongCard eID (CN)");
        PACKAGE_LABELS.put("com.vivo.game", "Игровой центр Vivo (CN)");
        PACKAGE_LABELS.put("com.vivo.gametrain", "Игровой тренинг Vivo");
        PACKAGE_LABELS.put("com.vivo.countdownwidget", "Виджет обратного отсчёта");
        PACKAGE_LABELS.put("com.vivo.card", "Системные карточки Vivo");
        PACKAGE_LABELS.put("com.vivo.ai.widget.component", "AI-виджет компонентов");
        PACKAGE_LABELS.put("com.vivo.ai.widget.generate", "AI-генератор виджетов");

        PACKAGE_LABELS.put("com.vivo.magazine", "Журнал экрана блокировки");
        PACKAGE_LABELS.put("com.vivo.sdkplugin", "Фоновый SDK-плагин");
        PACKAGE_LABELS.put("com.vivo.familycare.local", "Локальный сервис FamilyCare");
        PACKAGE_LABELS.put("com.vivo.Tips", "Советы OriginOS");
        PACKAGE_LABELS.put("com.vivo.space", "Пространство Vivo Space");

        PACKAGE_LABELS.put("com.vivo.browser", "Браузер Vivo (китайский)");
        PACKAGE_LABELS.put("com.baidu.input_vivo", "Клавиатура Baidu Vivo");
        PACKAGE_LABELS.put("com.vivo.ai.ime.nex", "Клавиатура Vivo AI IME");
        PACKAGE_LABELS.put("com.bbk.appstore", "Магазин Vivo App Store");

        PACKAGE_LABELS.put("com.sohu.sohuvideo", "Sohu Video");
        PACKAGE_LABELS.put("com.tencent.qqlive", "Tencent Video");
        PACKAGE_LABELS.put("com.ss.android.ugc.aweme", "Douyin (TikTok CN)");
        PACKAGE_LABELS.put("com.ss.android.ugc.livelite", "Douyin Lite");
        PACKAGE_LABELS.put("com.ss.android.yumme.video", "Yumme Video");
        PACKAGE_LABELS.put("com.kaixinkan.ugc.video.atom", "Kaixinkan Video");
        PACKAGE_LABELS.put("com.kuaishou.nebula", "Kuaishou Nebula");
        PACKAGE_LABELS.put("com.smile.gifmaker", "Kuaishou");
        PACKAGE_LABELS.put("com.kwai.hisense", "Kwai Hisense");
        PACKAGE_LABELS.put("com.kwai.theater", "Kwai Theater");
        PACKAGE_LABELS.put("com.kwai.videoeditor", "Kwai Editor");
        PACKAGE_LABELS.put("com.chaozh.iReader", "iReader (CN)");
        PACKAGE_LABELS.put("com.dragon.read", "Dragon Read (CN)");
        PACKAGE_LABELS.put("com.kylin.read", "Kylin Read (CN)");
        PACKAGE_LABELS.put("com.phoenix.read", "Phoenix Read (CN)");
        PACKAGE_LABELS.put("com.xs.fm", "Fanqie FM");
        PACKAGE_LABELS.put("com.xs.fm.lite", "Fanqie FM Lite");
        PACKAGE_LABELS.put("com.luna.music", "Qishui Music");
        PACKAGE_LABELS.put("com.sankuai.meituan", "Meituan");
        PACKAGE_LABELS.put("com.baidu.homework", "Zuoyebang");
        PACKAGE_LABELS.put("com.kuaiduizuoye.scan", "Kuaidui Scan");
        PACKAGE_LABELS.put("com.aitutor.hippo", "Hippo AI Tutor");

        PACKAGE_LABELS.put("com.heytap.themestore", "Магазин тем OPPO / ColorOS");
        PACKAGE_LABELS.put("com.nearme.themestore", "Магазин тем NearMe");
        PACKAGE_LABELS.put("com.coloros.gamespace", "Game Space (CN)");
        PACKAGE_LABELS.put("com.oplus.games", "Oplus Игры (CN)");
        PACKAGE_LABELS.put("com.coloros.childrenspace", "Детский режим ColorOS");
        PACKAGE_LABELS.put("com.coloros.healthcheck", "Диагностика здоровья (CN)");
        PACKAGE_LABELS.put("com.heytap.health", "HeyTap Здоровье");
        PACKAGE_LABELS.put("com.coloros.smartdrive", "Умный водитель OPPO");
        PACKAGE_LABELS.put("com.oplus.smartdrive", "Oplus Авто-режим");
        PACKAGE_LABELS.put("com.heytap.cloud", "Облако HeyTap (CN)");
        PACKAGE_LABELS.put("com.coloros.cloud", "Облако ColorOS (CN)");
        PACKAGE_LABELS.put("com.heytap.quicksearchbox", "Глобальный поиск OPPO (CN)");
        PACKAGE_LABELS.put("com.coloros.oshare", "OPPO Share / Обмен");
        PACKAGE_LABELS.put("com.coloros.floatassistant", "Плавающий шар ColorOS");
        PACKAGE_LABELS.put("com.oplus.metis", "Служба рекомендаций Metis");
        PACKAGE_LABELS.put("com.coloros.karaoke", "Караоке ColorOS");
        PACKAGE_LABELS.put("com.heytap.usercenter", "Центр аккаунта HeyTap");
        PACKAGE_LABELS.put("com.coloros.feedback", "Отзывы и телеметрия OPPO");
        PACKAGE_LABELS.put("com.oplus.crashbox", "Логгер сбоев Oplus");
        PACKAGE_LABELS.put("com.nearme.statistics.rom", "Аналитика NearMe ROM");
        PACKAGE_LABELS.put("com.coloros.card", "Системные карточки OPPO");
        PACKAGE_LABELS.put("com.oplus.card", "Виджет-карточки Oplus");
        PACKAGE_LABELS.put("com.heytap.pictorial", "Журнал экрана блокировки OPPO");
        PACKAGE_LABELS.put("com.coloros.pictorial", "Журнал блокировки ColorOS");
        PACKAGE_LABELS.put("com.coloros.assistantscreen", "Умная лента -1 (Breeno Feed)");
        PACKAGE_LABELS.put("com.oplus.cosa", "Фоновый менеджер Oplus Cosa");
        PACKAGE_LABELS.put("com.heytap.browser", "Браузер HeyTap / OPPO (CN)");
        PACKAGE_LABELS.put("com.coloros.browser", "Браузер ColorOS (CN)");
        PACKAGE_LABELS.put("com.baidu.input_oppo", "Клавиатура Baidu OPPO");
        PACKAGE_LABELS.put("com.sohu.inputmethod.sogou.oem", "Клавиатура Sogou (CN)");
        PACKAGE_LABELS.put("com.iflytek.inputmethod.oppo", "Клавиатура iFlytek OPPO");
        PACKAGE_LABELS.put("com.heytap.market", "Магазин OPPO App Market (CN)");
        PACKAGE_LABELS.put("com.oppo.market", "Магазин OPPO Store (CN)");
        PACKAGE_LABELS.put("com.heytap.yoli", "OPPO Видео (Yoli CN)");
        PACKAGE_LABELS.put("com.heytap.music", "OPPO Музыка (CN)");
        PACKAGE_LABELS.put("com.heytap.reader", "OPPO Читалка (CN)");
        PACKAGE_LABELS.put("com.oppo.book", "OPPO Книги (CN)");
        PACKAGE_LABELS.put("com.nearme.gamecenter", "Игровой центр NearMe");
        PACKAGE_LABELS.put("com.heytap.gamecenter", "HeyTap Игры");
    }

    public static String getPackageLabel(PackageManager pm, String pkg) {
        String preset = PACKAGE_LABELS.get(pkg);
        if (preset != null) {
            return preset;
        }
        try {
            PackageInfo pi = getPkgInfo(pm, pkg);
            if (pi != null && pi.applicationInfo != null) {
                CharSequence lbl = pi.applicationInfo.loadLabel(pm);
                if (!TextUtils.isEmpty(lbl)) {
                    return lbl.toString();
                }
            }
        } catch (Throwable ignored) {
        }
        return pkg;
    }

    /** Returns detailed per-package states for selective management (installed candidates only). */
    public static List<DebloatPackageItem> scanDetailedPackages(Context context) {
        List<DebloatPackageItem> items = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> mutedHist = sp.getStringSet(KEY_MUTED_HISTORY, Collections.<String>emptySet());
        Set<String> seen = new HashSet<>();
        boolean isColorOs = RomProfile.isColorOs(context);

        List<String> lvl1 = isColorOs ? LEVEL1_COLOROS_BLOAT : LEVEL1_ISOLATED_BLOAT;
        List<String> bgList = isColorOs ? BACKGROUND_MUTE_COLOROS : BACKGROUND_MUTE_PACKAGES;
        List<String> lvl2 = isColorOs
                ? Arrays.asList("com.heytap.browser", "com.coloros.browser", "com.baidu.input_oppo", "com.sohu.inputmethod.sogou.oem", "com.iflytek.inputmethod.oppo", "com.heytap.market", "com.oppo.market")
                : Arrays.asList("com.vivo.browser", "com.baidu.input_vivo", "com.vivo.ai.ime.nex", "com.bbk.appstore");

        for (String pkg : lvl1) {
            addDetailedItem(pm, pkg, 1, false, mutedHist, seen, items);
        }
        for (String pkg : bgList) {
            addDetailedItem(pm, pkg, 1, true, mutedHist, seen, items);
        }
        for (String pkg : lvl2) {
            addDetailedItem(pm, pkg, 2, false, mutedHist, seen, items);
        }
        if (isColorOs) {
            for (String pkg : LEVEL3_COLOROS_MEDIA) {
                addDetailedItem(pm, pkg, 3, false, mutedHist, seen, items);
            }
        }
        for (String pkg : LEVEL3_CHINESE_MEDIA) {
            addDetailedItem(pm, pkg, 3, false, mutedHist, seen, items);
        }
        return items;
    }

    private static void addDetailedItem(PackageManager pm, String pkg, int level, boolean forceBgMuteOnly,
                                        Set<String> mutedHist, Set<String> seen, List<DebloatPackageItem> out) {
        if (!seen.add(pkg)) {
            return;
        }
        if (!forceBgMuteOnly && PROTECTED_PACKAGES.contains(pkg)) {
            return;
        }
        PackageInfo pi = getPkgInfo(pm, pkg);
        if (pi == null || pi.applicationInfo == null) {
            return;
        }
        boolean bgOnly = forceBgMuteOnly || isSystemBound(pi);
        boolean enabled = pi.applicationInfo.enabled;
        boolean muted = mutedHist.contains(pkg);
        out.add(new DebloatPackageItem(pkg, getPackageLabel(pm, pkg), level, bgOnly, true, enabled, muted));
    }

    private OriginOsDebloatEngine() {
    }

    public static AuditReport scanSystem(Context context) {
        AuditReport report = new AuditReport();
        PackageManager pm = context.getPackageManager();
        report.colorOsDetected = RomProfile.isColorOs(context);
        report.oemShortTitle = RomProfile.getOsShortLabel(context);

        // Check alternative browsers
        for (Map.Entry<String, String> e : ALT_BROWSERS.entrySet()) {
            if (isPackageEnabled(pm, e.getKey())) {
                report.altBrowserLabel = e.getValue();
                break;
            }
        }

        // Check alternative stores
        for (Map.Entry<String, String> e : ALT_STORES.entrySet()) {
            if (isPackageEnabled(pm, e.getKey())) {
                report.altStoreLabel = e.getValue();
                break;
            }
        }

        // Check alternative non-Chinese IME
        try {
            InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                List<InputMethodInfo> imes = imm.getEnabledInputMethodList();
                if (imes == null || imes.isEmpty()) {
                    imes = imm.getInputMethodList();
                }
                if (imes != null) {
                    for (InputMethodInfo info : imes) {
                        String pkg = info.getPackageName();
                        if (!CHINESE_IME_CANDIDATES.contains(pkg)) {
                            report.altImeId = info.getId();
                            CharSequence lbl = info.loadLabel(pm);
                            report.altImeLabel = lbl != null ? lbl.toString() : pkg;
                            break;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // Scan Level 1 & 1B for active ROM
        for (String pkg : (report.colorOsDetected ? LEVEL1_COLOROS_BLOAT : LEVEL1_ISOLATED_BLOAT)) {
            inspectCandidate(pm, pkg, report.level1Active, report);
        }
        for (String pkg : (report.colorOsDetected ? BACKGROUND_MUTE_COLOROS : BACKGROUND_MUTE_PACKAGES)) {
            PackageInfo pi = getPkgInfo(pm, pkg);
            if (pi != null && pi.applicationInfo != null && pi.applicationInfo.enabled) {
                report.bgMuteActive.add(pkg);
            }
        }

        // Scan Level 2 Replaceable (Browser, Chinese IMEs, Store)
        String[] browserCandidates = report.colorOsDetected
                ? new String[]{"com.heytap.browser", "com.coloros.browser"}
                : new String[]{"com.vivo.browser"};
        for (String bPkg : browserCandidates) {
            if (isSafePackageEnabled(pm, bPkg, report)) {
                report.browserActive = true;
                report.activeBrowserPkg = bPkg;
                break;
            } else if (isPackageDisabledKnown(pm, bPkg)) {
                report.alreadyDisabledCount++;
                report.allDisabledKnown.add(bPkg);
            }
        }

        for (String imePkg : CHINESE_IME_CANDIDATES) {
            inspectCandidate(pm, imePkg, report.chineseImesActive, report);
        }

        String[] storeCandidates = report.colorOsDetected
                ? new String[]{"com.heytap.market", "com.oppo.market"}
                : new String[]{"com.bbk.appstore"};
        for (String sPkg : storeCandidates) {
            if (isSafePackageEnabled(pm, sPkg, report)) {
                report.appStoreActive = true;
                report.activeStorePkg = sPkg;
                break;
            } else if (isPackageDisabledKnown(pm, sPkg)) {
                report.alreadyDisabledCount++;
                report.allDisabledKnown.add(sPkg);
            }
        }

        // Scan Level 3 Media/Promo
        if (report.colorOsDetected) {
            for (String pkg : LEVEL3_COLOROS_MEDIA) {
                inspectCandidate(pm, pkg, report.level3Active, report);
            }
        }
        for (String pkg : LEVEL3_CHINESE_MEDIA) {
            inspectCandidate(pm, pkg, report.level3Active, report);
        }

        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> disHist = sp.getStringSet(KEY_DISABLED_HISTORY, Collections.<String>emptySet());
        Set<String> muteHist = sp.getStringSet(KEY_MUTED_HISTORY, Collections.<String>emptySet());
        Set<String> combined = new HashSet<>(disHist);
        combined.addAll(muteHist);
        report.storedUndoCount = combined.size();
        report.hasHistory = !combined.isEmpty();

        return report;
    }

    private static void inspectCandidate(PackageManager pm, String pkg, List<String> activeOut, AuditReport report) {
        if (PROTECTED_PACKAGES.contains(pkg)) {
            report.protectedSkipped++;
            return;
        }
        PackageInfo pi = getPkgInfo(pm, pkg);
        if (pi == null || pi.applicationInfo == null) {
            return;
        }
        if (!pi.applicationInfo.enabled) {
            report.alreadyDisabledCount++;
            report.allDisabledKnown.add(pkg);
            return;
        }
        if (isSystemBound(pi)) {
            report.protectedSkipped++;
            return;
        }
        activeOut.add(pkg);
    }

    private static boolean isSafePackageEnabled(PackageManager pm, String pkg, AuditReport report) {
        if (PROTECTED_PACKAGES.contains(pkg)) {
            report.protectedSkipped++;
            return false;
        }
        PackageInfo pi = getPkgInfo(pm, pkg);
        if (pi == null || pi.applicationInfo == null || !pi.applicationInfo.enabled) {
            return false;
        }
        if (isSystemBound(pi)) {
            report.protectedSkipped++;
            return false;
        }
        return true;
    }

    private static boolean isPackageDisabledKnown(PackageManager pm, String pkg) {
        PackageInfo pi = getPkgInfo(pm, pkg);
        return pi != null && pi.applicationInfo != null && !pi.applicationInfo.enabled;
    }

    private static boolean isPackageEnabled(PackageManager pm, String pkg) {
        PackageInfo pi = getPkgInfo(pm, pkg);
        return pi != null && pi.applicationInfo != null && pi.applicationInfo.enabled;
    }

    private static boolean isSystemBound(PackageInfo pi) {
        if (!TextUtils.isEmpty(pi.sharedUserId)) {
            return true;
        }
        return pi.applicationInfo != null && (pi.applicationInfo.flags & ApplicationInfo.FLAG_PERSISTENT) != 0;
    }

    private static PackageInfo getPkgInfo(PackageManager pm, String pkg) {
        try {
            return pm.getPackageInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    public static void runDebloat(final Context context, final boolean cleanLevel1,
                                  final boolean cleanLevel2, final boolean cleanLevel3,
                                  final DebloatCallback callback) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                    postComplete(callback, false, "Сначала запустите Shizuku и выдайте разрешение приложению.");
                    return;
                }

                try {
                    postProgress(callback, "Сканирование пакетов и проверка защиты...");
                    AuditReport report = scanSystem(context);
                    PackageManager pm = context.getPackageManager();

                    List<String> toDisable = new ArrayList<>();
                    if (cleanLevel1) {
                        toDisable.addAll(report.level1Active);
                    }
                    if (cleanLevel2) {
                        if (report.browserActive && report.altBrowserLabel != null) {
                            toDisable.add(report.activeBrowserPkg);
                        }
                        if (!report.chineseImesActive.isEmpty() && report.altImeId != null) {
                            postProgress(callback, "Переключение клавиатуры на " + report.altImeLabel + "...");
                            String safeIme = report.altImeId.replace("'", "");
                            ShizukuHelper.ExecResult imeRes = ShizukuHelper.exec(
                                    "ime enable '" + safeIme + "'; ime set '" + safeIme + "'"
                            );
                            if (imeRes.stdout.contains("selected")) {
                                toDisable.addAll(report.chineseImesActive);
                            }
                        }
                        if (report.appStoreActive && report.altStoreLabel != null) {
                            toDisable.add(report.activeStorePkg);
                        }
                    }
                    if (cleanLevel3) {
                        toDisable.addAll(report.level3Active);
                    }

                    // Double-check runtime safety before invoking shell
                    List<String> verifiedTargets = new ArrayList<>();
                    for (String pkg : toDisable) {
                        if (PROTECTED_PACKAGES.contains(pkg)) {
                            continue;
                        }
                        PackageInfo pi = getPkgInfo(pm, pkg);
                        if (pi != null && !isSystemBound(pi)) {
                            verifiedTargets.add(pkg);
                        }
                    }

                    Set<String> newlyDisabled = new LinkedHashSet<>();
                    Set<String> newlyMuted = new LinkedHashSet<>();

                    if (!verifiedTargets.isEmpty()) {
                        int total = verifiedTargets.size();
                        int batchSize = 8;
                        for (int start = 0; start < total; start += batchSize) {
                            int end = Math.min(start + batchSize, total);
                            postProgress(callback, "Отключение китайских служб (" + end + "/" + total + ")...");
                            StringBuilder cmd = new StringBuilder();
                            for (int i = start; i < end; i++) {
                                cmd.append(buildDisableOrMuteSnippet(verifiedTargets.get(i)));
                            }
                            ShizukuHelper.ExecResult res = ShizukuHelper.exec(cmd.toString());
                            parseBatchOutput(res.stdout, newlyDisabled, newlyMuted);
                        }
                    }

                    // Background mute for 1B system-bound apps (never disabled to keep LockScreen/Settings intact)
                    if (cleanLevel1 && !report.bgMuteActive.isEmpty()) {
                        postProgress(callback, "Фоновое ограничение системных лент (0% риска)...");
                        StringBuilder muteCmd = new StringBuilder();
                        for (String pkg : report.bgMuteActive) {
                            muteCmd.append(buildMuteSnippet(pkg));
                        }
                        ShizukuHelper.ExecResult mRes = ShizukuHelper.exec(muteCmd.toString());
                        parseBatchOutput(mRes.stdout, newlyDisabled, newlyMuted);
                    }

                    saveHistory(context, newlyDisabled, newlyMuted);

                    String summary;
                    if (newlyDisabled.isEmpty() && newlyMuted.isEmpty()) {
                        summary = "Система уже очищена или выбранные категории не содержат активного балласта.";
                    } else {
                        summary = "Готово! Отключено приложений: " + newlyDisabled.size()
                                + ", заморожено в фоне: " + newlyMuted.size()
                                + ".\n\nЯдро OriginOS, камера, Gboard и перехват Gemini не затронуты. При необходимости все изменения можно вернуть в 1 клик.";
                    }
                    postComplete(callback, true, summary);
                } catch (Throwable t) {
                    postComplete(callback, false, "Ошибка очистки: " + t.getMessage());
                }
            }
        });
    }

    public static void runRestore(final Context context, final DebloatCallback callback) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                    postComplete(callback, false, "Сначала запустите Shizuku и выдайте разрешение приложению.");
                    return;
                }
                try {
                    postProgress(callback, "Подготовка списка восстановления...");
                    SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    Set<String> disabledSet = new LinkedHashSet<>(sp.getStringSet(KEY_DISABLED_HISTORY, Collections.<String>emptySet()));
                    Set<String> mutedSet = new LinkedHashSet<>(sp.getStringSet(KEY_MUTED_HISTORY, Collections.<String>emptySet()));

                    // Only roll back actions actually recorded by KaiAssist. A user or the
                    // firmware may have intentionally disabled other listed packages.
                    Set<String> pendingDisabled = new LinkedHashSet<>(disabledSet);
                    Set<String> pendingMuted = new LinkedHashSet<>(mutedSet);

                    if (disabledSet.isEmpty() && mutedSet.isEmpty()) {
                        postComplete(callback, true, "Нет отключённых или замороженных пакетов для возврата.");
                        return;
                    }

                    int restoredCount = 0;
                    if (!disabledSet.isEmpty()) {
                        List<String> list = new ArrayList<>(disabledSet);
                        for (int start = 0; start < list.size(); start += 10) {
                            int end = Math.min(start + 10, list.size());
                            postProgress(callback, "Восстановление пакетов (" + end + "/" + list.size() + ")...");
                            StringBuilder cmd = new StringBuilder();
                            for (int i = start; i < end; i++) {
                                cmd.append(buildEnableSnippet(list.get(i)));
                            }
                            ShizukuHelper.ExecResult res = ShizukuHelper.exec(cmd.toString());
                            if (res.stdout != null) {
                                for (String line : res.stdout.split("\n")) {
                                    if (line.trim().startsWith("EN:") && pendingDisabled.remove(line.trim().substring(3))) {
                                        restoredCount++;
                                    }
                                }
                            }
                        }
                    }

                    int unmutedCount = 0;
                    if (!mutedSet.isEmpty()) {
                        postProgress(callback, "Сброс фоновых ограничений...");
                        StringBuilder cmd = new StringBuilder();
                        for (String pkg : mutedSet) {
                            cmd.append(buildUnmuteSnippet(pkg));
                        }
                        ShizukuHelper.ExecResult result = ShizukuHelper.exec(cmd.toString());
                        if (result.stdout != null) for (String line : result.stdout.split("\n")) {
                            if (line.trim().startsWith("UNMUTE:") && pendingMuted.remove(line.trim().substring(7))) unmutedCount++;
                        }
                    }

                    sp.edit()
                            .putStringSet(KEY_DISABLED_HISTORY, pendingDisabled)
                            .putStringSet(KEY_MUTED_HISTORY, pendingMuted)
                            .apply();

                    boolean complete = pendingDisabled.isEmpty() && pendingMuted.isEmpty();
                    postComplete(callback, complete,
                            (complete ? "Восстановлено " : "Часть изменений осталась. Восстановлено ") + restoredCount
                                    + " пакетов, сняты фоновые ограничения с " + unmutedCount + " служб.");
                } catch (Throwable t) {
                    postComplete(callback, false, "Ошибка отката: " + t.getMessage());
                }
            }
        });
    }

    /** Toggles a single known package (disable/mute vs restore) with full anti-brick guards. */
    /** Strict single-package action. A denied disable must not silently change other settings. */
    static void switchReviewedPackage(Context context,String pkg,boolean disable,DebloatCallback callback) {
        EXECUTOR.execute(() -> {
            try {
                if (!GlobalReviewActivity.canSwitch(pkg) || PROTECTED_PACKAGES.contains(pkg)
                        || !ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                    postComplete(callback,false,"Изменение недоступно");
                    return;
                }
                PackageInfo info=getPkgInfo(context.getPackageManager(),pkg);
                if (info==null || info.applicationInfo==null || isSystemBound(info)
                        || info.applicationInfo.enabled!=disable) {
                    postComplete(callback,false,"Состояние изменилось или компонент связан с системой");
                    return;
                }
                String operation=disable ? "disable-user" : "enable";
                String expected=disable ? "-d" : "-e";
                ShizukuHelper.ExecResult result=ShizukuHelper.exec("timeout 6 pm "+operation+" --user 0 "+pkg
                        +" >/dev/null 2>&1; pm list packages "+expected+" --user 0 "+pkg);
                boolean done=false;
                if(result.stdout!=null) for(String line:result.stdout.split("\n")) {
                    if(("package:"+pkg).equals(line.trim())) done=true;
                }
                if(done) {
                    if(disable) saveHistory(context,Collections.singleton(pkg),Collections.emptySet());
                    else removeFromHistory(context,pkg);
                }
                postComplete(callback,done,done ? (disable ? "Отключено" : "Включено") : "Система не подтвердила изменение");
            } catch (Exception ex) { postComplete(callback,false,"Не удалось изменить состояние"); }
        });
    }

    public static void toggleSinglePackage(final Context context, final String pkg, final boolean restoreEnable,
                                           final DebloatCallback callback) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                    postComplete(callback, false, "Сначала запустите Shizuku и выдайте разрешение приложению.");
                    return;
                }
                boolean isBgMuteOnly = BACKGROUND_MUTE_PACKAGES.contains(pkg) || BACKGROUND_MUTE_COLOROS.contains(pkg);
                if (!isBgMuteOnly && PROTECTED_PACKAGES.contains(pkg)) {
                    postComplete(callback, false, "Пакет защищён от изменения: " + pkg);
                    return;
                }
                try {
                    PackageManager pm = context.getPackageManager();
                    PackageInfo pi = getPkgInfo(pm, pkg);
                    if (pi == null) {
                        postComplete(callback, false, "Пакет не найден на устройстве.");
                        return;
                    }
                    String label = getPackageLabel(pm, pkg);
                    if (restoreEnable) {
                        postProgress(callback, "Включение «" + label + "»...");
                        boolean enable = !pi.applicationInfo.enabled && !isBgMuteOnly && !isSystemBound(pi);
                        boolean unmute = context.getSharedPreferences(PREFS_NAME,Context.MODE_PRIVATE)
                                .getStringSet(KEY_MUTED_HISTORY,Collections.emptySet()).contains(pkg);
                        if (!enable && !unmute) {
                            postComplete(callback,false,"Нет доступного действия для этого пакета.");
                            return;
                        }
                        String cmd = (enable ? buildEnableSnippet(pkg) : "") + (unmute ? buildUnmuteSnippet(pkg) : "");
                        ShizukuHelper.ExecResult result = ShizukuHelper.exec(cmd);
                        List<String> lines = Arrays.asList((result.stdout == null ? "" : result.stdout).split("\n"));
                        if ((enable && !lines.contains("EN:" + pkg)) || (unmute && !lines.contains("UNMUTE:" + pkg))) {
                            postComplete(callback,false,"Система не подтвердила восстановление.");
                            return;
                        }
                        removeFromHistory(context, pkg);
                        postComplete(callback, true, "Восстановлено: " + label);
                        return;
                    }

                    // Safety guards for Level 2 replaceable core UX apps
                    if (CHINESE_IME_CANDIDATES.contains(pkg)) {
                        AuditReport audit = scanSystem(context);
                        if (audit.altImeId == null) {
                            postComplete(callback, false, "Сначала включите запасную клавиатуру (например, Gboard), чтобы не остаться без ввода текста.");
                            return;
                        }
                        String safeIme = audit.altImeId.replace("'", "");
                        ShizukuHelper.exec("ime enable '" + safeIme + "'; ime set '" + safeIme + "'");
                    } else if ("com.vivo.browser".equals(pkg) || "com.heytap.browser".equals(pkg) || "com.coloros.browser".equals(pkg)) {
                        AuditReport audit = scanSystem(context);
                        if (audit.altBrowserLabel == null) {
                            postComplete(callback, false, "Сначала установите запасной браузер (Chrome, Firefox и т.д.).");
                            return;
                        }
                    } else if ("com.bbk.appstore".equals(pkg) || "com.heytap.market".equals(pkg) || "com.oppo.market".equals(pkg)) {
                        AuditReport audit = scanSystem(context);
                        if (audit.altStoreLabel == null) {
                            postComplete(callback, false, "Сначала установите Google Play или RuStore.");
                            return;
                        }
                    }

                    boolean muteOnly = isBgMuteOnly || isSystemBound(pi);
                    postProgress(callback, (muteOnly ? "Заморозка «" : "Отключение «") + label + "»...");
                    String snippet = muteOnly ? buildMuteSnippet(pkg) : buildDisableOrMuteSnippet(pkg);
                    ShizukuHelper.ExecResult res = ShizukuHelper.exec(snippet);
                    Set<String> dis = new LinkedHashSet<>();
                    Set<String> mute = new LinkedHashSet<>();
                    parseBatchOutput(res.stdout, dis, mute);
                    saveHistory(context, dis, mute);
                    if (!dis.isEmpty()) {
                        postComplete(callback, true, "Отключено: " + label);
                    } else if (!mute.isEmpty()) {
                        postComplete(callback, true, "Заморожено в фоне: " + label);
                    } else {
                        postComplete(callback, false, "Система запретила менять состояние: " + label);
                    }
                } catch (Throwable t) {
                    postComplete(callback, false, "Ошибка операции: " + t.getMessage());
                }
            }
        });
    }

    private static String buildDisableOrMuteSnippet(String pkg) {
        return "OUT=$(timeout 5 pm disable-user --user 0 " + pkg + " 2>&1); "
                + "case \"$OUT\" in "
                + "*disabled-user*|*'new state'*) echo \"DIS:" + pkg + "\" ;; "
                + "*'no root'*|*'Cannot disable'*|*SecurityException*|*'only root'*) "
                + buildMuteSnippet(pkg)
                + ";; "
                + "*) echo \"SKIP:" + pkg + "\" ;; "
                + "esac; ";
    }

    private static String buildMuteSnippet(String pkg) {
        return "cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND ignore >/dev/null 2>&1; "
                + "cmd appops set " + pkg + " RUN_IN_BACKGROUND ignore >/dev/null 2>&1; "
                + "cmd appops set " + pkg + " POST_NOTIFICATION ignore >/dev/null 2>&1; "
                + "am set-standby-bucket " + pkg + " restricted >/dev/null 2>&1; "
                + "am force-stop " + pkg + " >/dev/null 2>&1; "
                + "echo \"MUTE:" + pkg + "\"; ";
    }

    private static String buildEnableSnippet(String pkg) {
        return "timeout 5 pm enable --user 0 " + pkg + " >/dev/null 2>&1; "
                + "pm list packages -e --user 0 " + pkg + " | grep -Fxq 'package:" + pkg + "' && echo EN:" + pkg + "; ";
    }

    private static String buildUnmuteSnippet(String pkg) {
        return "cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 && "
                + "cmd appops set " + pkg + " RUN_IN_BACKGROUND allow >/dev/null 2>&1 && "
                + "cmd appops set " + pkg + " POST_NOTIFICATION allow >/dev/null 2>&1 && "
                + "am set-standby-bucket " + pkg + " active >/dev/null 2>&1 && "
                + "echo UNMUTE:" + pkg + "; ";
    }

    private static void removeFromHistory(Context context, String pkg) {
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> prevDis = new HashSet<>(sp.getStringSet(KEY_DISABLED_HISTORY, Collections.<String>emptySet()));
        Set<String> prevMute = new HashSet<>(sp.getStringSet(KEY_MUTED_HISTORY, Collections.<String>emptySet()));
        boolean changed = prevDis.remove(pkg) | prevMute.remove(pkg);
        if (changed) {
            sp.edit()
                    .putStringSet(KEY_DISABLED_HISTORY, prevDis)
                    .putStringSet(KEY_MUTED_HISTORY, prevMute)
                    .apply();
        }
    }

    private static void parseBatchOutput(String stdout, Set<String> disabledOut, Set<String> mutedOut) {
        if (TextUtils.isEmpty(stdout)) {
            return;
        }
        String[] lines = stdout.split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("DIS:")) {
                disabledOut.add(line.substring(4).trim());
            } else if (line.startsWith("MUTE:")) {
                mutedOut.add(line.substring(5).trim());
            }
        }
    }

    private static void saveHistory(Context context, Set<String> newlyDisabled, Set<String> newlyMuted) {
        if (newlyDisabled.isEmpty() && newlyMuted.isEmpty()) {
            return;
        }
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> prevDis = new HashSet<>(sp.getStringSet(KEY_DISABLED_HISTORY, Collections.<String>emptySet()));
        Set<String> prevMute = new HashSet<>(sp.getStringSet(KEY_MUTED_HISTORY, Collections.<String>emptySet()));
        prevDis.addAll(newlyDisabled);
        prevMute.addAll(newlyMuted);
        sp.edit()
                .putStringSet(KEY_DISABLED_HISTORY, prevDis)
                .putStringSet(KEY_MUTED_HISTORY, prevMute)
                .putLong(KEY_LAST_RUN_TIME, System.currentTimeMillis())
                .apply();
    }

    private static void postProgress(final DebloatCallback cb, final String msg) {
        if (cb == null) {
            return;
        }
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                cb.onProgress(msg);
            }
        });
    }

    private static void postComplete(final DebloatCallback cb, final boolean ok, final String msg) {
        if (cb == null) {
            return;
        }
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                cb.onComplete(ok, msg);
            }
        });
    }
}
