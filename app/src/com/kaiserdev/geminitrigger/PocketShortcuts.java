package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.*;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.*;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.util.List;
import java.util.Locale;

/** Only attach a shortcut while the stock SuperCard carousel is visible. */
public final class PocketShortcuts implements SharedPreferences.OnSharedPreferenceChangeListener {
    static final String MIR = "ru.nspk.mirpay";
    static final String[] KEYS = {"pocket_pay", "pocket_memory", "pocket_id"};
    static final String[] NAMES = {"Pay", "Память", "Удостоверение / карты"};
    private static final String STATE = "super_card_expand_state";
    private static final String ID = "com.vivo.card:id/";

    private final GeminiPowerService service;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler launchHandler = new Handler(Looper.getMainLooper());
    private final WindowManager wm;
    private final Runnable scan = this::refresh;
    private final Runnable watchdog = this::checkStillVisible;
    private final ContentObserver observer = new ContentObserver(main) {
        @Override public void onChange(boolean self) {
            int state = readExpandState();
            if (state == 1) {
                if (SystemClock.uptimeMillis() >= launchCooldownUntilMs) schedule(true);
            } else if (state == 0) {
                hide();
            } else if (SystemClock.uptimeMillis() >= launchCooldownUntilMs) {
                schedule(false);
            }
        }
    };

    private View button;
    private boolean listening, configured;
    private int shown = -1;
    private String shownPkg = "";
    private String lastScan = "none";
    private long launchCooldownUntilMs = 0L;
    private int missingWindowTicks = 0;

    String summary() {
        return "configured=" + configured + " listening=" + listening
                + " visibleSlot=" + shown + " pkg=" + shownPkg + " scan=" + lastScan;
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(GeminiPowerService.PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Pure-JVM check for Vivo SuperCard / SuperPocket packages. */
    public static boolean isPocketPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return "com.vivo.card".equals(pkg)
                || "com.vivo.upslide".equals(pkg)
                || pkg.startsWith("com.vivo.cardplugin.");
    }

    /** Pure-JVM check for transient system overlays that must NOT kill SuperPocket while open. */
    public static boolean isTransientOverlayPackage(String pkg, String ownPkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (ownPkg != null && ownPkg.equals(pkg)) return true;
        return "com.android.systemui".equals(pkg)
                || "android".equals(pkg)
                || "com.vivo.fingerprintui".equals(pkg)
                || "com.vivo.nightpearl".equals(pkg)
                || "com.vivo.daemonService".equals(pkg)
                || "com.vivo.doubleinstance".equals(pkg)
                || "com.vivo.floatingball".equals(pkg)
                || "com.vivo.smartmultiwindow".equals(pkg)
                || "com.google.android.inputmethod.latin".equals(pkg)
                || "com.baidu.input_vivo".equals(pkg)
                || "com.vivo.ai.ime.nex".equals(pkg);
    }

    /** Pure-JVM slot classifier from node viewId and packageName (-1 for unknown / camera cards). */
    public static int matchSlotFromMeta(String viewId, String pkgName) {
        String id = viewId != null ? viewId : "";
        String pkg = pkgName != null ? pkgName : "";
        if ((ID + "pay_click").equals(id) || (ID + "rcv_funs").equals(id)
                || id.endsWith(":id/pay_layout") || id.endsWith(":id/pay_container")
                || id.endsWith(":id/nfc_pay")) {
            return 0;
        }
        if ("com.vivo.cardplugin.coupon".equals(pkg)
                || "com.vivo.cardplugin.card".equals(pkg)
                || "com.vivo.cardplugin.certificate".equals(pkg)
                || id.endsWith(":id/card_coupon")
                || id.contains(":id/coupon_")
                || id.contains(":id/certificate_")) {
            return 2;
        }
        if (id.endsWith(":id/img_memory")
                || id.endsWith(":id/record_wave_layout")
                || id.endsWith(":id/card_mian_layout")
                || id.endsWith(":id/card_main_layout")
                || id.endsWith(":id/memory_card")
                || id.endsWith(":id/card_memory")) {
            return 1;
        }
        if ("com.vivo.wallet".equals(pkg) || "com.vivo.pay".equals(pkg) || "com.vivo.quickpay".equals(pkg)) {
            return 0;
        }
        return -1;
    }

    /** Pure-JVM centered carousel page selector (picks closest centered visible card within relaxed tolerance). */
    public static int selectCenteredCardIndex(int[] lefts, int[] rights, boolean[] visible, int screenW, float density) {
        if (lefts == null || rights == null || visible == null || screenW <= 0) return -1;
        int n = Math.min(lefts.length, Math.min(rights.length, visible.length));
        int screenCenterX = screenW / 2;
        int maxDist = Math.max(Math.round(56f * density), screenW / 4);
        int bestIdx = -1;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            if (!visible[i]) continue;
            int w = rights[i] - lefts[i];
            if (w < screenW / 2) continue;
            int cx = (lefts[i] + rights[i]) / 2;
            int dist = Math.abs(cx - screenCenterX);
            if (dist <= maxDist && dist < bestDist) {
                bestDist = dist;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    /**
     * Pure-JVM overlay geometry calculator.
     * Covers the lower portion of the active SuperCard cleanly without ever subtracting X from Y,
     * leaving the top swipe area free for smooth horizontal carousel navigation and guaranteeing
     * generous room for app icon + bold title + subtitle on ALL 3 slots.
     * Returns int[]{left, top, width, height}.
     */
    public static int[] computeOverlayRect(int cardLeft, int cardTop, int cardRight, int cardBottom,
                                           int screenW, int screenH, int slotIndex,
                                           int funsLeft, int funsTop, int funsRight, int funsBottom,
                                           float density) {
        int dp8 = Math.round(8f * density);
        int dp16 = Math.round(16f * density);
        int dp18 = Math.round(18f * density);
        int dp24 = Math.round(24f * density);
        int dp46 = Math.round(46f * density);
        int dp52 = Math.round(52f * density);
        int dp68 = Math.round(68f * density);
        int dp84 = Math.round(84f * density);
        int dp96 = Math.round(96f * density);
        int dp120 = Math.round(120f * density);
        int dp136 = Math.round(136f * density);
        int dp156 = Math.round(156f * density);
        int dp180 = Math.round(180f * density);

        int cardW = Math.max(dp180, cardRight - cardLeft);
        int cardH = Math.max(dp120, cardBottom - cardTop);

        int width = Math.max(dp180, cardW - dp18 * 2);
        int maxW = Math.max(dp180, screenW - dp24);
        width = Math.min(width, maxW);

        boolean hasFuns = funsRight > funsLeft && funsBottom > funsTop
                && (funsRight - funsLeft) > dp120 && (funsBottom - funsTop) >= dp46
                && funsLeft >= cardLeft - dp8 && funsRight <= cardRight + dp8
                && funsTop >= cardTop && funsBottom <= cardBottom + dp8;
        if (hasFuns) {
            int funsW = Math.min(funsRight - funsLeft, cardW - dp16);
            width = Math.max(width, Math.min(funsW, maxW));
        }

        int centerX = (cardLeft + cardRight) / 2;
        int left = Math.max(dp8, Math.min(screenW - width - dp8, centerX - width / 2));

        int desiredH = (slotIndex == 0)
                ? Math.max(dp156, Math.round(cardH * 0.58f))
                : Math.max(dp136, Math.round(cardH * 0.54f));
        if (hasFuns) {
            desiredH = Math.max(desiredH, funsBottom - funsTop);
        }
        int maxAllowedH = Math.max(dp96, cardH - dp68);
        int height = Math.min(desiredH, maxAllowedH);

        int bottom = cardBottom - dp18;
        if (hasFuns && funsBottom <= cardBottom && funsBottom > bottom) {
            bottom = funsBottom;
        }
        bottom = Math.min(screenH - dp16, bottom);
        int top = Math.max(cardTop + dp52, bottom - height);
        height = Math.max(dp84, bottom - top);
        if (top + height > screenH - dp8) {
            top = Math.max(dp8, screenH - dp8 - height);
        }
        return new int[]{left, top, width, height};
    }

    PocketShortcuts(GeminiPowerService service) {
        this.service = service;
        wm = service.getSystemService(WindowManager.class);
        prefs = prefs(service);
        prefs.registerOnSharedPreferenceChangeListener(this);
        configure();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (key == null || key.startsWith("pocket_")) configure();
    }

    private void configure() {
        hide();
        configured = false;
        for (String key : KEYS) configured |= !prefs.getString(key, "").isEmpty();
        if (configured && !listening) {
            try {
                service.getContentResolver().registerContentObserver(Settings.Global.getUriFor(STATE), false, observer);
                listening = true;
            } catch (RuntimeException ignored) { /* Fall back to the carousel window event. */ }
        } else if (!configured && listening) {
            service.getContentResolver().unregisterContentObserver(observer);
            listening = false;
        }
    }

    void close() {
        if (listening) service.getContentResolver().unregisterContentObserver(observer);
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        launchHandler.removeCallbacksAndMessages(null);
        configured = false;
        hide();
    }

    void hide() {
        main.removeCallbacksAndMessages(null);
        missingWindowTicks = 0;
        service.setPocketVisible(false);
        removeButton();
    }

    private void removeButton() {
        if (button != null) {
            try { wm.removeViewImmediate(button); } catch (RuntimeException ignored) {}
            button = null;
        }
        shown = -1;
        shownPkg = "";
    }

    private int readExpandState() {
        try {
            return Settings.Global.getInt(service.getContentResolver(), STATE, -1);
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    void event(String pkg, int type) {
        if (!configured) return;
        if (SystemClock.uptimeMillis() < launchCooldownUntilMs) return;

        if (isPocketPackage(pkg)) {
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    || type == AccessibilityEvent.TYPE_VIEW_SCROLLED
                    || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    || (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && (button != null || readExpandState() == 1))) {
                schedule(type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
            }
            return;
        }

        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (isTransientOverlayPackage(pkg, service.getPackageName())) {
                return;
            }
            int state = readExpandState();
            if (state == 0) {
                hide();
            } else if (button != null) {
                // Verify whether com.vivo.card window actually closed instead of blindly killing on background activity events
                main.removeCallbacks(scan);
                main.postDelayed(scan, 120);
            }
        }
    }

    private void schedule(boolean fullBurst) {
        if (!service.pocketAvailable()) { lastScan = "inactive"; return; }
        service.setPocketVisible(true);
        main.removeCallbacks(scan);
        main.postDelayed(scan, fullBurst ? 90 : 70);
        main.postDelayed(scan, 280);
        if (fullBurst) {
            main.postDelayed(scan, 620);
            main.postDelayed(scan, 1050);
        }
    }

    private void checkStillVisible() {
        if (button == null) return;
        if (!configured || !service.pocketAvailable() || readExpandState() == 0) {
            hide();
            return;
        }
        refresh();
        if (button != null) {
            main.removeCallbacks(watchdog);
            main.postDelayed(watchdog, 450);
        }
    }

    /**
     * Scans all interactive accessibility windows first so SuperCard (which often sits in a
     * type=2009 system window while getRootInActiveWindow() points to launcher or upslide)
     * is ALWAYS located reliably and never reverts to Chinese cards.
     */
    private AccessibilityNodeInfo findPocketRoot() {
        AccessibilityNodeInfo fallbackUpslide = null;
        try {
            List<AccessibilityWindowInfo> windows = service.getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null) continue;
                    AccessibilityNodeInfo root = null;
                    try {
                        root = w.getRoot();
                    } catch (Throwable ignored) {}
                    if (root == null) continue;
                    String pkg = root.getPackageName() != null ? root.getPackageName().toString() : "";
                    if ("com.vivo.card".equals(pkg) || pkg.startsWith("com.vivo.cardplugin.")) {
                        if (fallbackUpslide != null) fallbackUpslide.recycle();
                        return root;
                    }
                    if ("com.vivo.upslide".equals(pkg) && fallbackUpslide == null) {
                        fallbackUpslide = root;
                    } else {
                        root.recycle();
                    }
                }
            }
        } catch (Throwable ignored) {}

        AccessibilityNodeInfo activeRoot = service.getRootInActiveWindowSafe();
        if (activeRoot != null) {
            String pkg = activeRoot.getPackageName() != null ? activeRoot.getPackageName().toString() : "";
            if ("com.vivo.card".equals(pkg) || pkg.startsWith("com.vivo.cardplugin.")) {
                if (fallbackUpslide != null) fallbackUpslide.recycle();
                return activeRoot;
            }
            if ("com.vivo.upslide".equals(pkg) && fallbackUpslide == null) {
                return activeRoot;
            }
            activeRoot.recycle();
        }
        return fallbackUpslide;
    }

    private int slot(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 12) return -1;
        String id = node.getViewIdResourceName();
        String pkg = node.getPackageName() != null ? node.getPackageName().toString() : "";
        int direct = matchSlotFromMeta(id, pkg);
        if (direct >= 0) return direct;

        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                int value = slot(child, depth + 1);
                if (value >= 0) return value;
            } finally { child.recycle(); }
        }
        return -1; // Unknown cards, including the Compose camera, always pass through.
    }

    private void refresh() {
        if (!configured || !service.pocketAvailable()) { hide(); return; }
        int expandState = readExpandState();
        if (expandState == 0) {
            lastScan = "collapsed";
            hide();
            return;
        }

        lastScan = "outside";
        AccessibilityNodeInfo root = findPocketRoot();
        try {
            if (root != null) {
                missingWindowTicks = 0;
                List<AccessibilityNodeInfo> pages = root.findAccessibilityNodeInfosByViewId(ID + "cardPageContainer");
                try {
                    lastScan = "pages=" + pages.size();
                    Rect screen = wm.getCurrentWindowMetrics().getBounds();
                    float density = service.getResources().getDisplayMetrics().density;
                    if (!pages.isEmpty()) {
                        int n = pages.size();
                        int[] lefts = new int[n];
                        int[] rights = new int[n];
                        boolean[] visible = new boolean[n];
                        Rect[] rects = new Rect[n];
                        for (int i = 0; i < n; i++) {
                            AccessibilityNodeInfo page = pages.get(i);
                            Rect r = new Rect();
                            page.getBoundsInScreen(r);
                            rects[i] = r;
                            lefts[i] = r.left;
                            rights[i] = r.right;
                            visible[i] = page.isVisibleToUser();
                        }
                        int chosen = selectCenteredCardIndex(lefts, rights, visible, screen.width(), density);
                        if (chosen >= 0) {
                            AccessibilityNodeInfo page = pages.get(chosen);
                            int index = slot(page, 0);
                            lastScan = "slot=" + index;
                            if (index >= 0 && !prefs.getString(KEYS[index], "").isEmpty()) {
                                attach(index, root, rects[chosen], screen);
                            } else {
                                removeButton();
                            }
                            return;
                        }
                    } else if (expandState == 1) {
                        // View IDs may still be populating right after FLAG_REPORT_VIEW_IDS turns on; retry once
                        if (!main.hasCallbacks(scan)) main.postDelayed(scan, 160);
                        return;
                    }
                } finally {
                    for (AccessibilityNodeInfo page : pages) {
                        try { page.recycle(); } catch (Throwable ignored) {}
                    }
                }
            } else {
                missingWindowTicks++;
            }
        } catch (RuntimeException ignored) {
            lastScan = ignored.getClass().getSimpleName();
        } finally {
            if (root != null) {
                try { root.recycle(); } catch (Throwable ignored) {}
            }
        }

        if (expandState == 1 && missingWindowTicks < 2) {
            // SuperCard is still expanded (transient focus flicker) — keep FLAG_REPORT_VIEW_IDS alive!
            if (!main.hasCallbacks(scan)) main.postDelayed(scan, 180);
            return;
        }
        removeButton();
        if (expandState != 1 && !main.hasCallbacks(scan)) {
            service.setPocketVisible(false);
        }
    }

    private int dp(int value) {
        return Math.round(service.getResources().getDisplayMetrics().density * value);
    }

    static Intent resolveLaunchIntent(PackageManager pm, String pkg) {
        if (pm == null || pkg == null || pkg.isEmpty()) return null;
        Intent intent = pm.getLaunchIntentForPackage(pkg);
        if (intent != null) return intent;
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg);
        List<ResolveInfo> list = pm.queryIntentActivities(query, 0);
        if (list != null) {
            for (ResolveInfo ri : list) {
                if (ri != null && ri.activityInfo != null && ri.activityInfo.exported) {
                    Intent explicit = new Intent(Intent.ACTION_MAIN);
                    explicit.addCategory(Intent.CATEGORY_LAUNCHER);
                    explicit.setComponent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name));
                    return explicit;
                }
            }
        }
        return null;
    }

    private void attach(int index, AccessibilityNodeInfo root, Rect r, Rect screen) {
        float density = service.getResources().getDisplayMetrics().density;
        int funsL = 0, funsT = 0, funsR = 0, funsB = 0;
        if (index == 0) {
            List<AccessibilityNodeInfo> controls = root.findAccessibilityNodeInfosByViewId(ID + "rcv_funs");
            for (AccessibilityNodeInfo control : controls) {
                Rect buttons = new Rect();
                control.getBoundsInScreen(buttons);
                if (buttons.width() > dp(100) && buttons.height() >= dp(46) && r.contains(buttons)) {
                    funsL = buttons.left;
                    funsT = buttons.top;
                    funsR = buttons.right;
                    funsB = buttons.bottom;
                }
                control.recycle();
            }
        }

        int[] box = computeOverlayRect(
                r.left, r.top, r.right, r.bottom,
                screen.width(), screen.height(),
                index, funsL, funsT, funsR, funsB, density
        );
        int left = box[0];
        int top = box[1];
        int width = box[2];
        int height = box[3];

        String pkg = prefs.getString(KEYS[index], "");
        if (shown == index && pkg.equals(shownPkg) && button != null) {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) button.getLayoutParams();
            if (lp.x != left || lp.y != top || lp.width != width || lp.height != height) {
                lp.x = left;
                lp.y = top;
                lp.width = width;
                lp.height = height;
                try { wm.updateViewLayout(button, lp); } catch (RuntimeException ignored) {}
            }
            main.removeCallbacks(watchdog);
            main.postDelayed(watchdog, 450);
            return;
        }

        removeButton();
        PackageManager pm = service.getPackageManager();
        Intent launch = resolveLaunchIntent(pm, pkg);
        if (launch == null) { lastScan = "no launcher"; return; }
        ActivityInfo app = launch.resolveActivityInfo(pm, 0);
        CharSequence name = (app != null) ? app.loadLabel(pm) : pkg;
        Drawable icon = (app != null) ? app.loadIcon(pm) : null;

        LinearLayout card = new LinearLayout(service);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        int padV = height >= dp(140) ? dp(18) : dp(10);
        card.setPadding(dp(16), padV, dp(16), padV);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff13474a, 0xff0c1f33});
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), 0x558ad9ff);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x448ad9ff), bg, null));

        if (icon != null) {
            ImageView iv = new ImageView(service);
            iv.setImageDrawable(icon);
            int iconSize = height >= dp(130) ? dp(52) : dp(38);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iconSize, iconSize);
            ilp.bottomMargin = dp(8);
            card.addView(iv, ilp);
        }

        TextView titleView = new TextView(service);
        titleView.setText(name);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setGravity(Gravity.CENTER);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, height >= dp(130) ? 19 : 16);
        titleView.setTextColor(Color.WHITE);
        titleView.setTypeface(AppTypography.bold(service));
        card.addView(titleView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (height >= dp(128)) {
            TextView sub = new TextView(service);
            sub.setText("Нажмите, чтобы открыть");
            sub.setMaxLines(1);
            sub.setGravity(Gravity.CENTER);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            sub.setTextColor(0xffb5dcf2);
            sub.setTypeface(AppTypography.medium(service));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(4);
            card.addView(sub, slp);
        }

        final String targetPkg = pkg;
        card.setOnClickListener(v -> {
            if (!service.pocketAvailable()) { hide(); return; }
            launchCooldownUntilMs = SystemClock.uptimeMillis() + 1400L;
            hide();
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            launchHandler.removeCallbacksAndMessages(null);
            launchHandler.postDelayed(() -> performAppLaunch(targetPkg, 0), 180L);
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setFitInsetsTypes(0);
        lp.x = left;
        lp.y = top;
        lp.setTitle("KaiAssist Pocket " + index);
        try {
            wm.addView(card, lp);
            shown = index;
            shownPkg = pkg;
            button = card;
            main.removeCallbacks(watchdog);
            main.postDelayed(watchdog, 450);
        } catch (RuntimeException err) {
            lastScan = "addView:" + err.getClass().getSimpleName();
        }
    }

    private void performAppLaunch(String targetPkg, int retry) {
        if (retry == 0 && readExpandState() == 1) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            launchHandler.postDelayed(() -> performAppLaunch(targetPkg, 1), 160L);
            return;
        }
        PackageManager pm = service.getPackageManager();
        Intent fresh = resolveLaunchIntent(pm, targetPkg);
        if (fresh == null) {
            Toast.makeText(service, "Приложение недоступно", Toast.LENGTH_SHORT).show();
            return;
        }
        fresh.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        if (tryStartActivityDirect(fresh)) {
            return;
        }
        if (tryStartViaPendingIntent(fresh, targetPkg.hashCode())) {
            return;
        }
        // Final fallback via Shizuku if ROM blocks background launch for specific third-party apps
        final ComponentName comp = fresh.getComponent();
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()
                && targetPkg != null && targetPkg.matches("[a-zA-Z0-9._]+")) {
            final String compStr = (comp != null && comp.flattenToShortString().matches("[a-zA-Z0-9._/$]+"))
                    ? comp.flattenToShortString() : null;
            new Thread(() -> {
                String cmd = (compStr != null)
                        ? ("am start -n '" + compStr + "'")
                        : ("monkey -p '" + targetPkg + "' -c android.intent.category.LAUNCHER 1");
                ShizukuHelper.ExecResult r = ShizukuHelper.exec(service.getApplicationContext(), cmd);
                if (r == null || !r.isSuccess()) {
                    launchHandler.post(() ->
                            Toast.makeText(service, "Не удалось открыть приложение", Toast.LENGTH_SHORT).show());
                }
            }, "PocketLaunch").start();
            return;
        }
        Toast.makeText(service, "Не удалось открыть приложение", Toast.LENGTH_SHORT).show();
    }

    private boolean tryStartActivityDirect(Intent intent) {
        try {
            service.startActivity(intent);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private boolean tryStartViaPendingIntent(Intent intent, int reqCode) {
        try {
            PendingIntent pi = PendingIntent.getActivity(
                    service, reqCode, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions opts = ActivityOptions.makeBasic();
                opts.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(service, 0, null, null, null, null, opts.toBundle());
            } else {
                pi.send();
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
