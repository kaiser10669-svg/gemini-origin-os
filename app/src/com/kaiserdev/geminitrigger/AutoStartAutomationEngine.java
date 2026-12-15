package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * User-initiated 1-click ROM Autostart batch enabler powered by KaiAssist's active AccessibilityService.
 *
 * Strictly executes ONLY when explicitly triggered by the user inside PushPermissionsActivity,
 * touches ONLY the "Autostart" switch inside the OEM's official PermissionManager/Settings screen
 * for each user-selected package, verifies the toggled switch state, and returns cleanly to
 * PushPermissionsActivity (with per-app timeout and immediate abort if the user navigates away).
 */
public final class AutoStartAutomationEngine {

    private static final String TAG = "AutoStartAuto";
    private static final long PER_APP_TIMEOUT_MS = 5000L;
    private static final long MIN_WINDOW_SETTLE_MS = 520L;
    private static final long SAME_LABEL_SETTLE_MS = 950L;
    private static final long A11Y_PROFILE_SETTLE_MS = 200L;
    private static final long VERIFY_DELAY_MS = 420L;
    private static final long POLL_INTERVAL_MS = 220L;
    private static final int MAX_SCROLLS = 2;

    interface BatchCallback {
        void onProgress(int index, int total, String appLabel);
        void onComplete(int toggled, int alreadyOn, int skipped, boolean cancelled);
    }

    static final class Target {
        final String pkg;
        final String label;

        Target(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    private static Handler mainHandler;

    private static Handler mainHandler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }
    private static volatile boolean active = false;

    private static Context appCtx;
    private static List<Target> queue;
    private static BatchCallback callback;
    private static int currentIdx = 0;
    private static int toggledCount = 0;
    private static int alreadyOnCount = 0;
    private static int skippedCount = 0;
    private static long currentStartElapsedMs = 0L;
    private static boolean clickedCurrent = false;
    private static long clickedAtElapsedMs = 0L;
    private static boolean autostartVerifiedForCurrent = false;
    private static boolean clickedAssociatedCurrent = false;
    private static long clickedAssociatedAtElapsedMs = 0L;
    private static boolean transitionPending = false;
    private static int scrollCount = 0;
    private static int assocScrollCount = 0;
    private static boolean isColorOs = false;
    private static boolean targetEnabledState = true;
    private static String lastProcessedLabel = null;
    private static String lastProcessedPkg = null;
    private static Rect lastSeenToggleBounds = null;
    private static long lastSeenToggleTimeMs = 0L;

    private static final Runnable POLL_RUNNABLE = new Runnable() {
        @Override
        public void run() {
            if (!active || transitionPending) return;
            GeminiPowerService svc = GeminiPowerService.instance;
            if (svc == null) {
                finishBatch(true);
                return;
            }
            long elapsed = SystemClock.elapsedRealtime() - currentStartElapsedMs;
            if (elapsed > PER_APP_TIMEOUT_MS) {
                Log.w(TAG, "Timeout for " + currentPkgSafe()
                        + " (autostartOk=" + autostartVerifiedForCurrent
                        + ", clicked=" + clickedCurrent + ")");
                if (autostartVerifiedForCurrent) {
                    if (clickedCurrent) toggledCount++;
                    else alreadyOnCount++;
                } else {
                    skippedCount++;
                }
                advanceToNext();
                return;
            }
            inspectWindow(svc);
            if (active && !transitionPending) {
                mainHandler().postDelayed(this, POLL_INTERVAL_MS);
            }
        }
    };

    private AutoStartAutomationEngine() {}

    static boolean isActive() {
        return active;
    }

    static boolean canRun(Context context) {
        return context != null && GeminiPowerService.instance != null;
    }

    static void cancel() {
        if (active) {
            finishBatch(true);
        }
    }

    static void startBatch(Context context, List<Target> targets, BatchCallback cb) {
        startBatch(context, targets, true, cb);
    }

    static void startBatch(Context context, List<Target> targets, final boolean enableAutostart, BatchCallback cb) {
        if (context == null || targets == null || targets.isEmpty() || GeminiPowerService.instance == null) {
            if (cb != null) mainHandler().post(() -> cb.onComplete(0, 0, targets != null ? targets.size() : 0, false));
            return;
        }
        mainHandler().post(() -> {
            mainHandler().removeCallbacks(POLL_RUNNABLE);
            appCtx = context.getApplicationContext();
            queue = new ArrayList<>(targets);
            callback = cb;
            targetEnabledState = enableAutostart;
            currentIdx = 0;
            toggledCount = 0;
            alreadyOnCount = 0;
            skippedCount = 0;
            lastProcessedLabel = null;
            lastProcessedPkg = null;
            transitionPending = true;
            autostartVerifiedForCurrent = false;
            clickedAssociatedCurrent = false;
            clickedAssociatedAtElapsedMs = 0L;
            assocScrollCount = 0;
            String drvId = OemDriverRegistry.getActiveDriver(appCtx).getDriverId();
            isColorOs = OemInterceptionDriver.DRIVER_COLOROS_OPLUS.equals(drvId);
            active = true;
            // Synchronously elevate A11y service to BOOST_ACTIVE (FLAG_INCLUDE_NOT_IMPORTANT_VIEWS + REPORT_VIEW_IDS)
            // and give AccessibilityManagerService 200ms to apply it BEFORE opening the first permission screen.
            GeminiPowerService.refreshAccessibilityProfileNow();
            mainHandler().postDelayed(AutoStartAutomationEngine::launchCurrentTarget, A11Y_PROFILE_SETTLE_MS);
        });
    }

    static void onAccessibilityEvent(AccessibilityService service, AccessibilityEvent event, String pkg) {
        if (!active || transitionPending || service == null) return;
        if (pkg != null && !pkg.isEmpty() && !isAllowedPackage(pkg)) {
            // If user explicitly navigated to launcher or another app after launch grace, abort safely
            long sinceStart = SystemClock.elapsedRealtime() - currentStartElapsedMs;
            if (sinceStart > 1600L && !pkg.contains("systemui")) {
                Log.i(TAG, "User navigated to " + pkg + ", cancelling autostart batch");
                mainHandler().post(() -> finishBatch(true));
                return;
            }
            return;
        }
        mainHandler().post(() -> {
            if (active && !transitionPending && GeminiPowerService.instance != null) {
                inspectWindow(GeminiPowerService.instance);
            }
        });
    }

    private static boolean isAllowedPackage(String pkg) {
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.equals("com.vivo.permissionmanager")
                || p.equals("com.iqoo.secure")
                || p.equals("com.android.settings")
                || p.equals("com.oplus.battery")
                || p.equals("com.oplus.safecenter")
                || p.equals("com.coloros.safecenter")
                || p.equals("com.kaiserdev.geminitrigger");
    }

    private static String currentPkgSafe() {
        if (queue == null || currentIdx < 0 || currentIdx >= queue.size()) return "";
        return queue.get(currentIdx).pkg;
    }

    private static void launchCurrentTarget() {
        if (!active || queue == null || currentIdx >= queue.size()) {
            finishBatch(false);
            return;
        }
        Target t = queue.get(currentIdx);
        clickedCurrent = false;
        clickedAtElapsedMs = 0L;
        autostartVerifiedForCurrent = false;
        clickedAssociatedCurrent = false;
        clickedAssociatedAtElapsedMs = 0L;
        scrollCount = 0;
        assocScrollCount = 0;
        lastSeenToggleBounds = null;
        lastSeenToggleTimeMs = 0L;
        currentStartElapsedMs = SystemClock.elapsedRealtime();
        transitionPending = false;

        if (callback != null) {
            callback.onProgress(currentIdx + 1, queue.size(), t.label);
        }

        Log.i(TAG, "Trying target[" + currentIdx + "]=" + t.pkg + " (" + t.label + ")");
        boolean launched = launchOemAppPermissionScreen(appCtx, t.pkg, isColorOs);
        if (!launched) {
            skippedCount++;
            advanceToNext();
            return;
        }
        mainHandler().removeCallbacks(POLL_RUNNABLE);
        mainHandler().postDelayed(POLL_RUNNABLE, 520L);
    }

    private static boolean launchOemAppPermissionScreen(Context ctx, String pkg, boolean colorOs) {
        if (!colorOs) {
            // Primary OriginOS / FuntouchOS 4-7 direct per-app permission detail screen
            try {
                Intent i = new Intent("permission.intent.action.softPermissionDetail");
                i.setComponent(new ComponentName(
                        "com.vivo.permissionmanager",
                        "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity"
                ));
                i.putExtra("packagename", pkg);
                i.putExtra("package", pkg);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ctx.startActivity(i);
                return true;
            } catch (Throwable ignored) {}

            try {
                Intent i = new Intent("permission.intent.action.softPermissionDetail");
                i.putExtra("packagename", pkg);
                i.putExtra("package", pkg);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ctx.startActivity(i);
                return true;
            } catch (Throwable ignored) {}
        }

        // ColorOS / fallback: direct App Info screen
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Throwable ignored) {}
        return false;
    }

    private static void inspectWindow(AccessibilityService service) {
        if (!active || transitionPending || queue == null || currentIdx >= queue.size()) return;
        AccessibilityNodeInfo root = null;
        try {
            root = service.getRootInActiveWindow();
            if (root == null) return;
            CharSequence rootPkgCs = root.getPackageName();
            String rootPkg = rootPkgCs != null ? rootPkgCs.toString() : "";
            if (rootPkg.equals("com.kaiserdev.geminitrigger") || rootPkg.isEmpty()) {
                return; // Waiting for OEM permission window to appear
            }
            if (!isAllowedPackage(rootPkg)) {
                return;
            }

            // Guard against stale previous-app window still animating out during multi-app transition
            Target curTarget = queue.get(currentIdx);
            long now = SystemClock.elapsedRealtime();
            long sinceLaunch = now - currentStartElapsedMs;
            boolean hasPrevLabel = lastProcessedLabel != null && windowContainsText(root, lastProcessedLabel);
            boolean hasCurLabel = curTarget.label != null && windowContainsText(root, curTarget.label);
            if (!clickedCurrent && !autostartVerifiedForCurrent
                    && shouldDeferForStaleWindow(lastProcessedPkg, curTarget.pkg,
                            lastProcessedLabel, curTarget.label,
                            hasPrevLabel, hasCurLabel, sinceLaunch)) {
                return;
            }

            // 1. If a confirmation dialog popped up after clicking, confirm it safely
            if (clickedCurrent || clickedAssociatedCurrent) {
                AccessibilityNodeInfo confirmBtn = findConfirmButton(root);
                if (confirmBtn != null) {
                    confirmBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    confirmBtn.recycle();
                    if (clickedAssociatedCurrent) {
                        clickedAssociatedAtElapsedMs = SystemClock.elapsedRealtime();
                    } else {
                        clickedAtElapsedMs = SystemClock.elapsedRealtime();
                    }
                    return;
                }
            }

            int screenW = service.getResources().getDisplayMetrics().widthPixels;

            // 2. If Autostart is already verified ON on OriginOS, also safely enable "Связанный запуск"
            //    (Associated Startup) when present so Google FCM can wake up the app in background!
            if (autostartVerifiedForCurrent && targetEnabledState && !isColorOs) {
                inspectAssociatedStartup(service, root, screenW);
                return;
            }

            // 3. Locate the "Autostart" ("Автозапуск") text node
            AccessibilityNodeInfo labelNode = findAutostartLabelNode(root);
            if (labelNode == null) {
                // Not visible yet — try scrolling down if we haven't clicked yet
                if (!clickedCurrent && scrollCount < MAX_SCROLLS && sinceLaunch > 680L) {
                    AccessibilityNodeInfo scrollable = findScrollable(root);
                    if (scrollable != null) {
                        scrollCount++;
                        scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                        scrollable.recycle();
                    }
                }
                return;
            }

            AccessibilityNodeInfo toggle = findVerifiedToggleForRow(labelNode, screenW);
            if (toggle == null) {
                // FAIL-SAFE: Never fall back to Vivo's broken outer id/content wrapper (checked=false always!)
                // or blind-tap an unreadable switch, which could flip an already-ON Autostart OFF!
                if (sinceLaunch > 1800L) {
                    Log.w(TAG, "Skipping " + curTarget.pkg + ": no verified leaf Autostart switch (fail-safe)");
                    skippedCount++;
                    recycleSafe(labelNode);
                    advanceToNext();
                } else {
                    recycleSafe(labelNode);
                }
                return;
            }

            boolean isChecked = toggle.isChecked();
            if (isChecked == targetEnabledState) {
                recycleSafe(toggle);
                recycleSafe(labelNode);
                if (targetEnabledState && !isColorOs) {
                    // Mark Autostart verified and check Associated Startup ("Связанный запуск") on the same screen
                    autostartVerifiedForCurrent = true;
                    lastSeenToggleBounds = null;
                    lastSeenToggleTimeMs = 0L;
                    inspectAssociatedStartup(service, root, screenW);
                    return;
                }
                if (clickedCurrent) {
                    toggledCount++;
                } else {
                    alreadyOnCount++;
                }
                advanceToNext();
                return;
            }

            if (!clickedCurrent) {
                Rect tb = new Rect();
                toggle.getBoundsInScreen(tb);
                // Wait for the window slide-in transition to finish and the verified leaf Switch
                // coordinates to settle completely inside the display viewport before tapping.
                if (sinceLaunch < MIN_WINDOW_SETTLE_MS || !isInsideDisplayBounds(service, tb)) {
                    recycleSafe(toggle);
                    recycleSafe(labelNode);
                    return;
                }
                if (lastSeenToggleBounds == null || !lastSeenToggleBounds.equals(tb)) {
                    lastSeenToggleBounds = new Rect(tb);
                    lastSeenToggleTimeMs = now;
                    recycleSafe(toggle);
                    recycleSafe(labelNode);
                    return;
                }
                if ((now - lastSeenToggleTimeMs) < 120L) {
                    recycleSafe(toggle);
                    recycleSafe(labelNode);
                    return;
                }

                boolean didClick = false;
                if (toggle.isClickable()) {
                    didClick = toggle.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
                // OriginOS 7 SoftPermissionDetailActivity marks the leaf Switch non-clickable and ignores row ACTION_CLICK,
                // so dispatch a direct gesture tap strictly on the settled leaf Switch bounds.
                if (!didClick) {
                    didClick = tapNodeByGesture(service, toggle);
                }
                if (didClick) {
                    clickedCurrent = true;
                    clickedAtElapsedMs = SystemClock.elapsedRealtime();
                }
            }

            recycleSafe(toggle);
            recycleSafe(labelNode);
        } catch (Throwable t) {
            Log.w(TAG, "inspectWindow error", t);
        } finally {
            recycleSafe(root);
        }
    }

    public static final int ASSOC_ACTION_WAIT = 0;
    public static final int ASSOC_ACTION_SCROLL = 1;
    public static final int ASSOC_ACTION_PROCEED = 2;
    public static final int ASSOC_ACTION_FINISH = 3;

    /**
     * Pure-JVM guard for OriginOS Associated Startup ("Связанный запуск") inspection:
     * - Never aborts prematurely while SoftPermissionDetailActivity is still sliding in
     *   (sinceLaunchMs < MIN_WINDOW_SETTLE_MS or toggle outside display bounds).
     * - Waits for RecyclerView layout before assuming the app has no Associated Startup row,
     *   and triggers one gentle scroll if the row is below the fold.
     */
    public static int decideAssociatedStartupAction(long sinceLaunchMs, boolean labelFound,
                                                    boolean toggleFound, boolean insideBounds,
                                                    int assocScrolls) {
        if (!labelFound) {
            if (sinceLaunchMs < 950L) return ASSOC_ACTION_WAIT;
            if (assocScrolls < 1) return ASSOC_ACTION_SCROLL;
            if (sinceLaunchMs < 1550L) return ASSOC_ACTION_WAIT;
            return ASSOC_ACTION_FINISH;
        }
        if (!toggleFound) {
            return sinceLaunchMs < 1500L ? ASSOC_ACTION_WAIT : ASSOC_ACTION_FINISH;
        }
        if (sinceLaunchMs < MIN_WINDOW_SETTLE_MS || !insideBounds) {
            if (!insideBounds && sinceLaunchMs >= 1500L) {
                if (assocScrolls < MAX_SCROLLS) return ASSOC_ACTION_SCROLL;
                if (sinceLaunchMs >= 2200L) return ASSOC_ACTION_FINISH;
            }
            return ASSOC_ACTION_WAIT;
        }
        return ASSOC_ACTION_PROCEED;
    }

    /**
     * Safely enables OriginOS "Связанный запуск" / "Associated startup" on the same
     * SoftPermissionDetailActivity screen (required for Google FCM to wake sleeping apps).
     * Strictly uses verified leaf Switch detection so an already-ON toggle is NEVER flipped OFF.
     */
    private static void inspectAssociatedStartup(AccessibilityService service,
                                                 AccessibilityNodeInfo root, int screenW) {
        long now = SystemClock.elapsedRealtime();
        long sinceLaunch = now - currentStartElapsedMs;

        AccessibilityNodeInfo assocLabel = findAssociatedStartupLabelNode(root);
        AccessibilityNodeInfo assocToggle = (assocLabel != null)
                ? findVerifiedToggleForRow(assocLabel, screenW)
                : null;

        if (assocToggle != null && assocToggle.isChecked()) {
            recycleSafe(assocToggle);
            recycleSafe(assocLabel);
            finishCurrentTargetSuccess();
            return;
        }

        Rect tb = new Rect();
        boolean insideBounds = false;
        if (assocToggle != null) {
            assocToggle.getBoundsInScreen(tb);
            insideBounds = isInsideDisplayBounds(service, tb);
        }

        int action = decideAssociatedStartupAction(
                sinceLaunch, assocLabel != null, assocToggle != null, insideBounds, assocScrollCount);
        if (action == ASSOC_ACTION_WAIT) {
            recycleSafe(assocToggle);
            recycleSafe(assocLabel);
            return;
        }
        if (action == ASSOC_ACTION_SCROLL) {
            recycleSafe(assocToggle);
            recycleSafe(assocLabel);
            AccessibilityNodeInfo scrollable = findScrollable(root);
            if (scrollable != null) {
                assocScrollCount++;
                scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                scrollable.recycle();
            } else {
                assocScrollCount = MAX_SCROLLS;
            }
            return;
        }
        if (action == ASSOC_ACTION_FINISH) {
            recycleSafe(assocToggle);
            recycleSafe(assocLabel);
            finishCurrentTargetSuccess();
            return;
        }

        if (!clickedAssociatedCurrent) {
            if (lastSeenToggleBounds == null || !lastSeenToggleBounds.equals(tb)) {
                lastSeenToggleBounds = new Rect(tb);
                lastSeenToggleTimeMs = now;
                recycleSafe(assocToggle);
                recycleSafe(assocLabel);
                return;
            }
            if ((now - lastSeenToggleTimeMs) < 100L) {
                recycleSafe(assocToggle);
                recycleSafe(assocLabel);
                return;
            }
            boolean didClick = assocToggle.isClickable()
                    ? assocToggle.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    : tapNodeByGesture(service, assocToggle);
            if (didClick) {
                clickedAssociatedCurrent = true;
                clickedAssociatedAtElapsedMs = now;
            } else {
                recycleSafe(assocToggle);
                recycleSafe(assocLabel);
                finishCurrentTargetSuccess();
                return;
            }
        } else if ((now - clickedAssociatedAtElapsedMs) >= 1200L) {
            // Don't block queue if ROM keeps Associated Startup locked
            recycleSafe(assocToggle);
            recycleSafe(assocLabel);
            finishCurrentTargetSuccess();
            return;
        }
        recycleSafe(assocToggle);
        recycleSafe(assocLabel);
    }

    private static void finishCurrentTargetSuccess() {
        if (clickedCurrent || clickedAssociatedCurrent) {
            toggledCount++;
        } else {
            alreadyOnCount++;
        }
        advanceToNext();
    }

    private static void advanceToNext() {
        transitionPending = true;
        clickedCurrent = false;
        autostartVerifiedForCurrent = false;
        clickedAssociatedCurrent = false;
        assocScrollCount = 0;
        mainHandler().removeCallbacks(POLL_RUNNABLE);
        if (queue != null && currentIdx >= 0 && currentIdx < queue.size()) {
            lastProcessedLabel = queue.get(currentIdx).label;
            lastProcessedPkg = queue.get(currentIdx).pkg;
        }
        currentIdx++;
        if (queue == null || currentIdx >= queue.size()) {
            finishBatch(false);
            return;
        }
        mainHandler().postDelayed(AutoStartAutomationEngine::launchCurrentTarget, 240L);
    }

    private static void finishBatch(boolean cancelled) {
        if (!active) return;
        active = false;
        transitionPending = false;
        GeminiPowerService.refreshAccessibilityProfileNow();
        mainHandler().removeCallbacks(POLL_RUNNABLE);
        final int t = toggledCount;
        final int a = alreadyOnCount;
        final int s = skippedCount;
        final BatchCallback cb = callback;
        final Context ctx = appCtx;
        callback = null;
        queue = null;

        // Return cleanly to PushPermissionsActivity unless user manually left
        if (!cancelled && ctx != null) {
            try {
                Intent back = new Intent(ctx, PushPermissionsActivity.class);
                back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                ctx.startActivity(back);
            } catch (Throwable ignored) {}
        }
        if (cb != null) {
            mainHandler().postDelayed(() -> cb.onComplete(t, a, s, cancelled), 260L);
        }
    }

    private static AccessibilityNodeInfo findAutostartLabelNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        CharSequence txtCs = node.getText();
        CharSequence descCs = node.getContentDescription();
        if (matchesAutostartLabel(txtCs) || matchesAutostartLabel(descCs)) {
            return AccessibilityNodeInfo.obtain(node);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findAutostartLabelNode(child);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    public static boolean matchesAutostartLabel(CharSequence cs) {
        if (cs == null) return false;
        String s = cs.toString().trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty() || s.length() > 42) return false;
        // Reject negative / secondary labels
        if (s.contains("запрет") || s.contains("forbid") || s.contains("отключ")
                || s.contains("связан") || s.contains("associated") || s.contains("关联")
                || s.contains("google play") || s.contains("разрешите")) {
            return false;
        }
        return s.equals("автозапуск")
                || s.equals("autostart")
                || s.equals("auto-start")
                || s.equals("auto start")
                || s.equals("auto-launch")
                || s.equals("allow auto-launch")
                || s.equals("разрешить автозапуск")
                || s.equals("самозапуск")
                || s.equals("自启动")
                || s.equals("允许自启动")
                || s.startsWith("автозапуск");
    }

    public static boolean matchesAssociatedStartupLabel(CharSequence cs) {
        if (cs == null) return false;
        String s = cs.toString().trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty() || s.length() > 42) return false;
        if (s.contains("запрет") || s.contains("forbid") || s.contains("отключ")) {
            return false;
        }
        return s.equals("связанный запуск")
                || s.equals("связанный автозапуск")
                || s.equals("associated startup")
                || s.equals("associated start")
                || s.equals("associated launch")
                || s.equals("allow associated startup")
                || s.equals("关联启动")
                || s.equals("允许关联启动");
    }

    private static AccessibilityNodeInfo findAssociatedStartupLabelNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        CharSequence txtCs = node.getText();
        CharSequence descCs = node.getContentDescription();
        if (matchesAssociatedStartupLabel(txtCs) || matchesAssociatedStartupLabel(descCs)) {
            return AccessibilityNodeInfo.obtain(node);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findAssociatedStartupLabelNode(child);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    /**
     * Pure-JVM guard against Vivo OriginOS's broken outer row wrapper (com.vivo.permissionmanager:id/content),
     * which reports class=android.widget.Switch, checkable=true, checked=false ALWAYS even when the
     * real inner leaf Switch is checked=true!
     * Only a true leaf switch (childCount == 0, checkable, width <= 45% of screen, not :id/content)
     * is trusted for reading state or tapping.
     */
    public static boolean isReliableLeafToggle(boolean checkable, String className, String viewId,
                                               int childCount, int widthPx, int screenWidthPx) {
        if (childCount != 0) return false;
        String id = viewId != null ? viewId.toLowerCase(Locale.ROOT) : "";
        if (id.endsWith(":id/content") || id.endsWith(":id/rootview") || id.endsWith(":id/authorize_list")) {
            return false;
        }
        String cls = className != null ? className : "";
        boolean isSwitchLike = checkable || cls.contains("Switch") || cls.contains("CheckBox") || cls.contains("ToggleButton");
        if (!isSwitchLike) return false;
        if (screenWidthPx > 0 && widthPx > (screenWidthPx * 45) / 100) {
            return false;
        }
        return true;
    }

    /**
     * Pure-JVM stale-window guard during multi-app transitions (including identical-label apps
     * such as org.telegram.messenger & org.telegram.messenger.web).
     */
    public static boolean shouldDeferForStaleWindow(String prevPkg, String curPkg,
                                                    String prevLabel, String curLabel,
                                                    boolean windowHasPrevLabel, boolean windowHasCurLabel,
                                                    long sinceLaunchMs) {
        if (prevPkg == null || prevPkg.isEmpty() || prevPkg.equals(curPkg)) {
            return false;
        }
        boolean sameLabel = prevLabel != null && curLabel != null && prevLabel.equalsIgnoreCase(curLabel);
        if (sameLabel) {
            return sinceLaunchMs < SAME_LABEL_SETTLE_MS;
        }
        if (sinceLaunchMs < 1500L && windowHasPrevLabel && !windowHasCurLabel) {
            return true;
        }
        return false;
    }

    private static boolean isListOrContainerClass(CharSequence cls) {
        if (cls == null) return false;
        String s = cls.toString();
        return s.contains("RecyclerView") || s.contains("ListView")
                || s.contains("ScrollView") || s.contains("GridView");
    }

    private static AccessibilityNodeInfo findVerifiedToggleForRow(AccessibilityNodeInfo labelNode, int screenW) {
        AccessibilityNodeInfo parent = labelNode.getParent();
        for (int depth = 0; depth < 2 && parent != null; depth++) {
            if (isListOrContainerClass(parent.getClassName())) {
                parent.recycle();
                return null;
            }
            AccessibilityNodeInfo sw = findVerifiedLeafCheckableDescendant(parent, screenW);
            if (sw != null) {
                parent.recycle();
                return sw;
            }
            AccessibilityNodeInfo next = parent.getParent();
            parent.recycle();
            parent = next;
        }
        recycleSafe(parent);
        return null;
    }

    private static AccessibilityNodeInfo findVerifiedLeafCheckableDescendant(AccessibilityNodeInfo node, int screenW) {
        if (node == null) return null;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findVerifiedLeafCheckableDescendant(child, screenW);
            child.recycle();
            if (found != null) return found;
        }
        CharSequence cls = node.getClassName();
        String clsStr = cls != null ? cls.toString() : "";
        String viewId = null;
        try {
            viewId = node.getViewIdResourceName();
        } catch (Throwable ignored) {}
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        if (isReliableLeafToggle(node.isCheckable(), clsStr, viewId, count, r.width(), screenW)) {
            return AccessibilityNodeInfo.obtain(node);
        }
        return null;
    }

    private static boolean windowContainsText(AccessibilityNodeInfo node, String needle) {
        if (node == null || needle == null || needle.isEmpty()) return false;
        String lowerNeedle = needle.trim().toLowerCase(Locale.ROOT);
        if (lowerNeedle.isEmpty()) return false;
        return windowContainsTextRec(node, lowerNeedle, 0);
    }

    private static boolean windowContainsTextRec(AccessibilityNodeInfo node, String lowerNeedle, int depth) {
        if (node == null || depth > 8) return false;
        CharSequence t = node.getText();
        if (t != null && t.toString().toLowerCase(Locale.ROOT).contains(lowerNeedle)) return true;
        CharSequence d = node.getContentDescription();
        if (d != null && d.toString().toLowerCase(Locale.ROOT).contains(lowerNeedle)) return true;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean hit = windowContainsTextRec(child, lowerNeedle, depth + 1);
            child.recycle();
            if (hit) return true;
        }
        return false;
    }

    private static AccessibilityNodeInfo findClickableAncestor(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo cur = node.getParent();
        for (int depth = 0; depth < 4 && cur != null; depth++) {
            if (cur.isClickable()) {
                return cur;
            }
            AccessibilityNodeInfo next = cur.getParent();
            cur.recycle();
            cur = next;
        }
        recycleSafe(cur);
        return null;
    }

    private static AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isScrollable()) {
            return AccessibilityNodeInfo.obtain(node);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findScrollable(child);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo findConfirmButton(AccessibilityNodeInfo node) {
        if (node == null) return null;
        CharSequence cls = node.getClassName();
        boolean isBtn = (cls != null && cls.toString().contains("Button")) || node.isClickable();
        if (isBtn && node.getText() != null) {
            String t = node.getText().toString().trim().toLowerCase(Locale.ROOT);
            if (targetEnabledState) {
                if (t.equals("разрешить") || t.equals("allow") || t.equals("ок")
                        || t.equals("ok") || t.equals("подтвердить") || t.equals("允许") || t.equals("确定")) {
                    return AccessibilityNodeInfo.obtain(node);
                }
            } else {
                if (t.equals("запретить") || t.equals("выключить") || t.equals("отключить")
                        || t.equals("disable") || t.equals("forbid") || t.equals("turn off")
                        || t.equals("deny") || t.equals("ок") || t.equals("ok")
                        || t.equals("подтвердить") || t.equals("禁止") || t.equals("关闭") || t.equals("确定")) {
                    return AccessibilityNodeInfo.obtain(node);
                }
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findConfirmButton(child);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    private static boolean isInsideDisplayBounds(AccessibilityService service, Rect bounds) {
        if (service == null || bounds == null || bounds.isEmpty()
                || bounds.width() <= 0 || bounds.height() <= 0) {
            return false;
        }
        int screenW = service.getResources().getDisplayMetrics().widthPixels;
        int screenH = service.getResources().getDisplayMetrics().heightPixels;
        if (screenW <= 0 || screenH <= 0) return false;
        return bounds.left >= 0 && bounds.top >= 0
                && bounds.right <= screenW && bounds.bottom <= screenH;
    }

    private static boolean tapNodeByGesture(AccessibilityService service, AccessibilityNodeInfo node) {
        if (service == null || node == null) return false;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (!isInsideDisplayBounds(service, bounds)) return false;
        int cx = bounds.centerX();
        int cy = bounds.centerY();
        if (cx <= 0 || cy <= 0) return false;
        try {
            Path path = new Path();
            path.moveTo(cx, cy);
            GestureDescription.StrokeDescription stroke =
                    new GestureDescription.StrokeDescription(path, 0L, 45L);
            GestureDescription gesture = new GestureDescription.Builder()
                    .addStroke(stroke)
                    .build();
            return service.dispatchGesture(gesture, null, null);
        } catch (Throwable t) {
            Log.w(TAG, "dispatchGesture failed", t);
            return false;
        }
    }

    private static void recycleSafe(AccessibilityNodeInfo node) {
        if (node != null) {
            try { node.recycle(); } catch (Throwable ignored) {}
        }
    }
}
