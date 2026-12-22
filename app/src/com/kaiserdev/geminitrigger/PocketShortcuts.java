package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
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
    static final String LOCK_CARDS = "pocket_lock_cards";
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
    private boolean listening, configured, lockedCard, lockCards;
    private long scanUntilMs;
    private int shown = -1;
    private String shownPkg = "";
    private String lastScan = "none";
    private long launchCooldownUntilMs = 0L;
    private int missingWindowTicks = 0;

    String summary() {
        return "configured=" + configured + " listening=" + listening
                + " visibleSlot=" + shown + " pkg=" + shownPkg + " scan=" + lastScan
                + " lockAllowed=" + lockCards + " lockedCard=" + lockedCard;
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
     * Pure-JVM full-bleed overlay geometry calculator.
     * Completely covers the entire active native SuperCard edge-to-edge (with a small outward bleed so
     * zero white native rim or Chinese header leaks out on any side).
     * When the OEM exposes a full-screen ViewPager page container (cardH > 78% screenH), automatically
     * falls back to the calibrated lower SuperCard band while preserving full card width.
     * Returns int[]{left, top, width, height}.
     */
    public static int[] computeOverlayRect(int cardLeft, int cardTop, int cardRight, int cardBottom,
                                           int screenW, int screenH, int slotIndex,
                                           int funsLeft, int funsTop, int funsRight, int funsBottom,
                                           float density) {
        int dp3 = Math.max(2, Math.round(3f * density));
        int dp8 = Math.round(8f * density);
        int dp12 = Math.round(12f * density);
        int dp46 = Math.round(46f * density);
        int dp120 = Math.round(120f * density);
        int dp160 = Math.round(160f * density);

        int rawW = Math.max(dp160, cardRight - cardLeft);
        int rawH = Math.max(dp120, cardBottom - cardTop);

        boolean hasFuns = funsRight > funsLeft && funsBottom > funsTop
                && (funsRight - funsLeft) > dp120 && (funsBottom - funsTop) >= dp46
                && funsLeft >= cardLeft - dp12 && funsRight <= cardRight + dp12
                && funsTop >= cardTop - dp12 && funsBottom <= cardBottom + dp12;

        int left = cardLeft - dp3;
        int right = cardRight + dp3;
        if (hasFuns) {
            left = Math.min(left, funsLeft - dp3);
            right = Math.max(right, funsRight + dp3);
        }
        left = Math.max(0, Math.min(screenW - dp160, left));
        right = Math.max(left + dp160, Math.min(screenW, right));

        int top;
        int bottom;
        boolean isFullScreenWrapper = screenH > 0 && rawH > Math.round(screenH * 0.78f);
        if (!isFullScreenWrapper) {
            // Exact visual card bounds -> 100% full-bleed cover with +3dp edge bleed on all sides
            top = cardTop - dp3;
            bottom = cardBottom + dp3;
            if (hasFuns) {
                top = Math.min(top, funsTop - dp3);
                bottom = Math.max(bottom, funsBottom + dp3);
            }
        } else {
            // Fallback if ROM only exposes full-screen ViewPager page without an inner card container:
            // calibrated to Vivo OriginOS 6/7 SuperCard vertical footprint (36.5% .. 97% of screenH).
            top = Math.round(screenH * 0.365f);
            bottom = Math.round(screenH * 0.97f);
            if (hasFuns) {
                top = Math.min(top, funsTop - Math.round(28f * density));
                bottom = Math.max(bottom, funsBottom + dp12);
            }
        }

        top = Math.max(0, top);
        bottom = Math.min(screenH, bottom);
        if (bottom - top < dp120) {
            top = Math.max(0, bottom - dp120);
        }
        int width = Math.max(dp160, Math.min(screenW - left, right - left));
        int height = Math.max(dp120, Math.min(screenH - top, bottom - top));
        if (width < rawW && (left + rawW) <= screenW) {
            width = rawW;
        }
        if (top + height > screenH) {
            top = Math.max(0, screenH - height);
        }
        if (left + width > screenW) {
            left = Math.max(0, screenW - width);
        }
        if (width <= 0) width = Math.min(screenW, Math.max(dp160, screenW - dp8 * 2));
        return new int[]{left, top, width, height};
    }

    /**
     * Pure-JVM classifier deciding if a child node inside a full-height cardPageContainer
     * is the actual visual rounded SuperCard container (matches card width, bounded height).
     */
    public static boolean isVisualCardCandidate(int childLeft, int childTop, int childRight, int childBottom,
                                                int pageLeft, int pageRight, int screenH, float density) {
        if (screenH <= 0 || pageRight <= pageLeft) return false;
        int pageW = pageRight - pageLeft;
        int cw = childRight - childLeft;
        int ch = childBottom - childTop;
        int dp8 = Math.round(8f * density);
        return cw >= Math.round(pageW * 0.85f)
                && cw <= pageW + dp8 * 2
                && ch >= Math.round(screenH * 0.40f)
                && ch <= Math.round(screenH * 0.78f)
                && childTop >= Math.round(screenH * 0.14f)
                && childBottom <= screenH + dp8;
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
        launchHandler.removeCallbacksAndMessages(null);
        lockCards = prefs.getBoolean(LOCK_CARDS, false);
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

    boolean showWhenLocked() { return configured && lockCards; }

    void resumeIfExpanded() {
        if (configured && readExpandState() == 1 && SystemClock.uptimeMillis() >= launchCooldownUntilMs) {
            schedule(true);
        }
    }

    void screenOff() {
        launchHandler.removeCallbacksAndMessages(null);
        hide();
    }

    void close() {
        if (listening) service.getContentResolver().unregisterContentObserver(observer);
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        launchHandler.removeCallbacksAndMessages(null);
        configured = false;
        hide();
    }

    void hide() {
        hide(false);
    }

    private void hide(boolean deferDetach) {
        main.removeCallbacks(scan);
        main.removeCallbacks(watchdog);
        missingWindowTicks = 0;
        service.setPocketVisible(false);
        removeButton(deferDetach);
    }

    private void removeButton() {
        removeButton(false);
    }

    private void removeButton(boolean deferDetach) {
        final View toRemove = button;
        button = null;
        lockedCard = false;
        shown = -1;
        shownPkg = "";
        if (toRemove != null) {
            toRemove.setVisibility(View.GONE);
            if (deferDetach) {
                // Defer WindowManager detach out of InputEventReceiver.onTouch() to prevent DEAD_OBJECT(-32)
                main.post(() -> {
                    try { wm.removeView(toRemove); } catch (RuntimeException ignored) {}
                });
            } else {
                try { wm.removeViewImmediate(toRemove); } catch (RuntimeException ignored) {}
            }
        }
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
        if (lockedCard && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && !isPocketPackage(pkg) && !service.getPackageName().equals(pkg)) {
            removeButton();
            if (readExpandState() == 1) schedule(true);
            else hide();
            return;
        }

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
        if (service.isKeyguardLockedNow() && readExpandState() != 1) return;
        scanUntilMs = SystemClock.uptimeMillis() + 1800L;
        service.setPocketVisible(true);
        main.removeCallbacks(scan);
        main.postDelayed(scan, fullBurst ? 90 : 70);
        main.postDelayed(scan, 280);
        if (fullBurst) {
            main.postDelayed(scan, 620);
            main.postDelayed(scan, 1050);
        }
    }

    private AccessibilityNodeInfo activePocketRoot() {
        AccessibilityNodeInfo root = service.getRootInActiveWindowSafe();
        if (root == null) return null;
        if (root.isVisibleToUser() && isPocketPackage(String.valueOf(root.getPackageName()))) return root;
        root.recycle();
        return null;
    }

    private boolean stillActive() {
        if (!service.pocketAvailable() || !service.isScreenInteractiveNow() || readExpandState() != 1)
            return false;
        AccessibilityNodeInfo root = activePocketRoot();
        if (root == null) return false;
        root.recycle();
        return true;
    }

    private void waitForCard() {
        if (main.hasCallbacks(scan)) return;
        if (SystemClock.uptimeMillis() < scanUntilMs) main.postDelayed(scan, 160);
        else hide();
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
        final boolean locked = !PowerUnlockActivity.ready(service);
        if (!PocketPolicy.mayShow(service.isScreenInteractiveNow(), !locked, lockCards, expandState)) {
            lastScan = "collapsed";
            hide();
            return;
        }

        lastScan = "outside";
        AccessibilityNodeInfo root = locked ? activePocketRoot() : findPocketRoot();
        try {
            if (root != null) {
                missingWindowTicks = 0;
                List<AccessibilityNodeInfo> pages = root.findAccessibilityNodeInfosByViewId(ID + "cardPageContainer");
                try {
                    lastScan = "pages=" + pages.size();
                    Rect screen = wm.getMaximumWindowMetrics().getBounds();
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
                                Rect visualRect = resolveVisualCardRect(page, rects[chosen], screen, density);
                                attach(index, root, visualRect, screen, locked);
                            } else {
                                removeButton();
                            }
                            return;
                        }
                    } else if (expandState == 1) {
                        // View IDs may still be populating right after FLAG_REPORT_VIEW_IDS turns on; retry once
                        if (locked) removeButton();
                        waitForCard();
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

        if (locked) removeButton();
        if (expandState == 1 && (locked || missingWindowTicks < 2)) {
            // SuperCard is still expanded (transient focus flicker) — keep FLAG_REPORT_VIEW_IDS alive!
            waitForCard();
            return;
        }
        removeButton();
        if (expandState != 1 && !main.hasCallbacks(scan)) {
            service.setPocketVisible(false);
        }
    }

    private Rect resolveVisualCardRect(AccessibilityNodeInfo page, Rect pageRect, Rect screen, float density) {
        if (page == null || pageRect == null || screen == null) return pageRect;
        int screenH = screen.height();
        if (screenH <= 0 || pageRect.height() <= Math.round(screenH * 0.78f)) {
            return pageRect;
        }
        Rect best = new Rect();
        findLargestVisualCardDescendant(page, pageRect, screenH, density, 0, best);
        if (!best.isEmpty()) {
            return best;
        }
        return pageRect;
    }

    private void findLargestVisualCardDescendant(AccessibilityNodeInfo node, Rect pageRect,
                                                 int screenH, float density, int depth, Rect bestOut) {
        if (node == null || depth > 6) return;
        if (depth > 0) {
            Rect r = new Rect();
            node.getBoundsInScreen(r);
            if (isVisualCardCandidate(r.left, r.top, r.right, r.bottom,
                    pageRect.left, pageRect.right, screenH, density)) {
                long area = (long) r.width() * (long) r.height();
                long bestArea = bestOut.isEmpty() ? 0L : (long) bestOut.width() * (long) bestOut.height();
                if (area > bestArea) {
                    bestOut.set(r);
                }
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                findLargestVisualCardDescendant(child, pageRect, screenH, density, depth + 1, bestOut);
            } finally {
                child.recycle();
            }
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

    private void attach(int index, AccessibilityNodeInfo root, Rect r, Rect screen, boolean locked) {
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
        if (shown == index && pkg.equals(shownPkg) && button != null && lockedCard == locked) {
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
        int padV = height >= dp(260) ? dp(24) : (height >= dp(140) ? dp(18) : dp(10));
        card.setPadding(dp(20), padV, dp(20), padV);
        int cornerPx = Math.min(dp(28), Math.max(dp(18), Math.min(width, height) / 6));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF144248, 0xFF0A1B2E});
        bg.setCornerRadius(cornerPx);
        bg.setStroke(dp(1), 0x3D9AD8FF);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x448AD9FF), bg, null));

        if (icon != null) {
            int iconSize = height >= dp(280) ? dp(70) : (height >= dp(150) ? dp(54) : dp(38));
            FrameLayout iconBox = new FrameLayout(service);
            GradientDrawable iconHalo = new GradientDrawable();
            iconHalo.setColor(0x18FFFFFF);
            iconHalo.setCornerRadius(dp(22));
            iconHalo.setStroke(dp(1), 0x26FFFFFF);
            iconBox.setBackground(iconHalo);
            int haloPad = height >= dp(260) ? dp(14) : dp(8);
            iconBox.setPadding(haloPad, haloPad, haloPad, haloPad);

            ImageView iv = new ImageView(service);
            iv.setImageDrawable(icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconBox.addView(iv, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));

            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            ilp.bottomMargin = height >= dp(260) ? dp(16) : dp(8);
            card.addView(iconBox, ilp);
        }

        TextView titleView = new TextView(service);
        titleView.setText(name);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setGravity(Gravity.CENTER);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, height >= dp(260) ? 22 : (height >= dp(130) ? 19 : 16));
        titleView.setTextColor(Color.WHITE);
        titleView.setTypeface(AppTypography.bold(service));
        card.addView(titleView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (height >= dp(128)) {
            TextView sub = new TextView(service);
            sub.setText(L10n.tr(locked ? "Разблокируйте для запуска" : "Нажмите, чтобы открыть"));
            sub.setMaxLines(1);
            sub.setGravity(Gravity.CENTER);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, height >= dp(260) ? 13 : 12);
            sub.setTextColor(0xFFB5DCF2);
            sub.setTypeface(AppTypography.medium(service));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(6);
            card.addView(sub, slp);
        }

        if (height >= dp(320)) {
            TextView swipeHint = new TextView(service);
            swipeHint.setText("‹  свайп для смены карты  ›");
            swipeHint.setMaxLines(1);
            swipeHint.setGravity(Gravity.CENTER);
            swipeHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            swipeHint.setTextColor(0x66DCEEFF);
            swipeHint.setTypeface(AppTypography.regular(service));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = dp(24);
            card.addView(swipeHint, hlp);
        }

        final String targetPkg = pkg;
        final int dispW = screen.width();
        final int dispH = screen.height();
        final int tapSlop = dp(18);
        final int swipeHorizThresh = dp(34);
        final int swipeVertThresh = dp(56);
        card.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getRawX();
                        downY = ev.getRawY();
                        v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(80).start();
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = ev.getRawX() - downX;
                        float dy = ev.getRawY() - downY;
                        if (Math.abs(dx) > tapSlop && Math.abs(dx) > Math.abs(dy)) {
                            v.setTranslationX(Math.max(-dp(48), Math.min(dp(48), dx * 0.32f)));
                            v.setTranslationY(0f);
                        } else if (Math.abs(dy) > tapSlop && Math.abs(dy) > Math.abs(dx)) {
                            v.setTranslationY(Math.max(-dp(40), Math.min(dp(48), dy * 0.28f)));
                            v.setTranslationX(0f);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        if (v != button || !service.pocketAvailable() || !service.isScreenInteractiveNow()
                                || (!PowerUnlockActivity.ready(service) && !locked)
                                || (locked && !stillActive())) {
                            hide(true);
                            return true;
                        }
                        float dx = ev.getRawX() - downX;
                        float dy = ev.getRawY() - downY;
                        v.setTranslationX(0f);
                        v.setTranslationY(0f);
                        v.animate().scaleX(1f).scaleY(1f).setDuration(80).start();
                        if (Math.abs(dx) <= tapSlop && Math.abs(dy) <= tapSlop) {
                            if (!PocketPolicy.sameSelection(index, targetPkg, prefs.getString(KEYS[index], ""))) {
                                hide(true);
                                return true;
                            }
                            GeminiPowerService.performHaptic(service);
                            launchCooldownUntilMs = SystemClock.uptimeMillis() + 1400L;
                            hide(true);
                            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                            launchHandler.removeCallbacksAndMessages(null);
                            if (locked) {
                                launchHandler.postDelayed(() -> PowerUnlockActivity.openPocket(service, index, targetPkg), 180L);
                            } else {
                                launchHandler.postDelayed(() -> performAppLaunch(targetPkg, 0), 180L);
                            }
                        } else if (Math.abs(dx) >= swipeHorizThresh && Math.abs(dx) > Math.abs(dy) * 1.1f) {
                            // Wait for finger lift (ACTION_UP) before dispatching synthetic swipe so InputDispatcher never cancels it
                            relayCarouselSwipe(dx > 0f, downY, dispW, dispH);
                        } else if (Math.abs(dy) >= swipeVertThresh && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                            hide(true);
                            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(90).start();
                        return true;
                    default:
                        return false;
                }
            }
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setFitInsetsTypes(0);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.x = left;
        lp.y = top;
        lp.setTitle("KaiAssist Pocket " + index);
        try {
            wm.addView(card, lp);
            lockedCard = locked;
            shown = index;
            shownPkg = pkg;
            button = card;
            main.removeCallbacks(watchdog);
            main.postDelayed(watchdog, 450);
        } catch (RuntimeException err) {
            lastScan = "addView:" + err.getClass().getSimpleName();
        }
    }

    // Keep gestures inside the live carousel. This also works without Android's gesture injection capability.
    private boolean scrollNative(boolean right) {
        AccessibilityNodeInfo root = activePocketRoot();
        if (root == null) return false;
        try {
            List<AccessibilityNodeInfo> views = root.findAccessibilityNodeInfosByViewId(ID + "carouselRecyclerView");
            try {
                for (AccessibilityNodeInfo v : views) {
                    if (!v.isVisibleToUser() || !v.isScrollable()) continue;
                    int action = right ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                            : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
                    if (v.performAction(action)) return true;
                }
            } finally {
                for (AccessibilityNodeInfo v : views) v.recycle();
            }
        } catch (RuntimeException ignored) {
            // Some versions expose a read-only carousel.
        } finally { root.recycle(); }
        return false;
    }

    private void relayCarouselSwipe(boolean swipeRight, float rawY, int screenW, int screenH) {
        boolean nativeOnly = lockedCard || !GestureCapability.available(service);
        if (nativeOnly) {
            if (stillActive() && scrollNative(swipeRight)) {
                removeButton(true);
                schedule(true);
            } else {
                refreshAfterTouch();
            }
            return;
        }
        removeButton(true);
        if (screenW <= 0 || screenH <= 0) {
            schedule(false);
            return;
        }
        float y = Math.max(screenH * 0.35f, Math.min(screenH * 0.85f, rawY));
        float x1 = swipeRight ? (screenW * 0.22f) : (screenW * 0.78f);
        float x2 = swipeRight ? (screenW * 0.80f) : (screenW * 0.20f);
        main.removeCallbacks(scan);
        main.postDelayed(() -> {
            if (!PowerUnlockActivity.ready(service) || !service.pocketAvailable() || readExpandState() == 0) return;
            try {
                Path p = new Path();
                p.moveTo(x1, y);
                p.lineTo(x2, y);
                GestureDescription g = new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(p, 0L, 160L))
                        .build();
                service.dispatchGesture(g, null, null);
            } catch (Throwable ignored) {}
        }, 25L);
        main.postDelayed(scan, 280);
        main.postDelayed(scan, 560);
    }

    private void refreshAfterTouch() {
        if (button != null) button.animate().translationX(0).translationY(0).setDuration(90L).start();
        schedule(false);
    }

    private void performAppLaunch(String targetPkg, int retry) {
        if (!service.pocketAvailable() || !PowerUnlockActivity.ready(service)) return;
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
                if (!PowerUnlockActivity.ready(service)) return;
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
