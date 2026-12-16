package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * User-initiated 1-click ROM Autostart & Associated Startup batch toggle powered by KaiAssist's
 * active AccessibilityService.
 *
 * Strictly executes ONLY when explicitly triggered by the user inside PushPermissionsActivity,
 * touches ONLY the verified "Autostart" and "Associated startup" switches inside the OEM's
 * official PermissionManager/Settings screen for each user-selected package, verifies the toggled
 * switch state (with escalating retry across gesture tap & ACTION_CLICK), and returns cleanly to
 * PushPermissionsActivity (with per-app timeout and immediate abort if the user navigates away).
 */
public final class AutoStartAutomationEngine {

    private static final String TAG = "AutoStartAuto";
    private static final long PER_APP_TIMEOUT_MS = 9500L;
    private static final long MIN_WINDOW_SETTLE_MS = 520L;
    private static final long SAME_LABEL_SETTLE_MS = 950L;
    private static final long A11Y_PROFILE_SETTLE_MS = 260L;
    private static final long CLICK_RETRY_INTERVAL_MS = 650L;
    private static final long SCROLL_SETTLE_MS = 550L;
    private static final long POLL_INTERVAL_MS = 220L;
    private static final int MAX_SCROLLS = 2;
    private static final int MAX_CLICK_ATTEMPTS = 4;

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
    private static int clickAttemptsCurrent = 0;
    private static long clickedAtElapsedMs = 0L;
    private static boolean autostartVerifiedForCurrent = false;
    private static long assocPhaseStartElapsedMs = 0L;
    private static boolean clickedAssociatedCurrent = false;
    private static int assocClickAttemptsCurrent = 0;
    private static long clickedAssociatedAtElapsedMs = 0L;
    private static boolean transitionPending = false;
    private static int scrollCount = 0;
    private static long lastScrollElapsedMs = 0L;
    private static int assocScrollCount = 0;
    private static long lastAssocScrollElapsedMs = 0L;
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
                        + " (target=" + targetEnabledState
                        + ", autostartOk=" + autostartVerifiedForCurrent
                        + ", attempts=" + clickAttemptsCurrent
                        + ", assocAttempts=" + assocClickAttemptsCurrent + ")");
                if (autostartVerifiedForCurrent) {
                    if (clickedCurrent || clickedAssociatedCurrent) toggledCount++;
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
            assocPhaseStartElapsedMs = 0L;
            clickedCurrent = false;
            clickAttemptsCurrent = 0;
            clickedAssociatedCurrent = false;
            assocClickAttemptsCurrent = 0;
            clickedAssociatedAtElapsedMs = 0L;
            scrollCount = 0;
            lastScrollElapsedMs = 0L;
            assocScrollCount = 0;
            lastAssocScrollElapsedMs = 0L;
            String drvId = OemDriverRegistry.getActiveDriver(appCtx).getDriverId();
            isColorOs = OemInterceptionDriver.DRIVER_COLOROS_OPLUS.equals(drvId);
            active = true;
            // Synchronously elevate A11y service to BOOST_ACTIVE (FLAG_INCLUDE_NOT_IMPORTANT_VIEWS + REPORT_VIEW_IDS)
            // and give AccessibilityManagerService settle time BEFORE opening the first permission screen.
            GeminiPowerService.refreshAccessibilityProfileNow();
            mainHandler().postDelayed(AutoStartAutomationEngine::launchCurrentTarget, A11Y_PROFILE_SETTLE_MS);
        });
    }

    static void onAccessibilityEvent(AccessibilityService service, AccessibilityEvent event, String pkg) {
        if (!active || transitionPending || service == null) return;
        if (pkg != null && !pkg.isEmpty() && !isAllowedPackage(pkg)) {
            if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                return;
            }
            if (isTransientOverlayPackage(pkg)) {
                return;
            }
            // Only abort if the user genuinely left the permission screen (confirmed by active window root)
            long sinceStart = SystemClock.elapsedRealtime() - currentStartElapsedMs;
            if (sinceStart > 1800L) {
                AccessibilityNodeInfo activeRoot = null;
                String activePkg = "";
                try {
                    activeRoot = service.getRootInActiveWindow();
                    if (activeRoot != null && activeRoot.getPackageName() != null) {
                        activePkg = activeRoot.getPackageName().toString();
                    }
                } catch (Throwable ignored) {
                } finally {
                    recycleSafe(activeRoot);
                }
                if (!activePkg.isEmpty() && !isAllowedPackage(activePkg) && !isTransientOverlayPackage(activePkg)) {
                    Log.i(TAG, "User navigated to " + activePkg + ", cancelling autostart batch");
                    mainHandler().post(() -> finishBatch(true));
                }
            }
            return;
        }
        mainHandler().post(() -> {
            if (active && !transitionPending && GeminiPowerService.instance != null) {
                inspectWindow(GeminiPowerService.instance);
            }
        });
    }

    public static boolean isTransientOverlayPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.contains("systemui")
                || p.equals("com.vivo.frameworkui")
                || p.equals("com.vivo.upslide")
                || p.equals("com.vivo.globalanimation")
                || p.equals("com.vivo.island")
                || p.equals("com.vivo.floatingball")
                || p.equals("com.vivo.fingerprintui")
                || p.equals("com.vivo.udfp")
                || p.equals("com.vivo.nightpearl")
                || p.equals("com.vivo.smartshot")
                || p.contains("inputmethod")
                || p.contains("gboard")
                || p.contains("swiftkey");
    }

    public static boolean isAllowedPackage(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.equals("com.vivo.permissionmanager")
                || p.equals("com.iqoo.secure")
                || p.equals("com.iqoo.powersaving")
                || p.equals("com.vivo.safecenter")
                || p.equals("com.vivo.security")
                || p.equals("com.vivo.appfilter")
                || p.equals("com.vivo.pem")
                || p.equals("com.vivo.abe")
                || p.equals("com.android.settings")
                || p.equals("com.android.permissioncontroller")
                || p.equals("com.google.android.permissioncontroller")
                || p.equals("android")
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
        clickAttemptsCurrent = 0;
        clickedAtElapsedMs = 0L;
        autostartVerifiedForCurrent = false;
        assocPhaseStartElapsedMs = 0L;
        clickedAssociatedCurrent = false;
        assocClickAttemptsCurrent = 0;
        clickedAssociatedAtElapsedMs = 0L;
        scrollCount = 0;
        lastScrollElapsedMs = 0L;
        assocScrollCount = 0;
        lastAssocScrollElapsedMs = 0L;
        lastSeenToggleBounds = null;
        lastSeenToggleTimeMs = 0L;
        currentStartElapsedMs = SystemClock.elapsedRealtime();
        transitionPending = false;

        if (callback != null) {
            callback.onProgress(currentIdx + 1, queue.size(), t.label);
        }

        Log.i(TAG, "Trying target[" + currentIdx + "]=" + t.pkg + " (" + t.label + ") enable=" + targetEnabledState);
        Context launchCtx = (GeminiPowerService.instance != null) ? GeminiPowerService.instance : appCtx;
        boolean launched = launchOemAppPermissionScreen(launchCtx, t.pkg, isColorOs);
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
                i.setPackage("com.vivo.permissionmanager");
                i.putExtra("packagename", pkg);
                i.putExtra("package", pkg);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ctx.startActivity(i);
                return true;
            } catch (Throwable ignored) {}

            try {
                Intent i = new Intent("com.vivo.permissionmanager.action.SOFT_PERMISSION_DETAIL");
                i.setPackage("com.vivo.permissionmanager");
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
            // 1. Check all interactive windows for confirmation dialogs first when we already clicked a switch
            if (clickedCurrent || clickedAssociatedCurrent) {
                AccessibilityNodeInfo dlgConfirm = findConfirmButtonAcrossWindows(service);
                if (dlgConfirm != null) {
                    boolean ok = dlgConfirm.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if (!ok) tapNodeByGesture(service, dlgConfirm, 65L);
                    dlgConfirm.recycle();
                    long nowConfirm = SystemClock.elapsedRealtime();
                    if (clickedAssociatedCurrent) {
                        clickedAssociatedAtElapsedMs = nowConfirm;
                    } else {
                        clickedAtElapsedMs = nowConfirm;
                    }
                    return;
                }
            }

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

            // Also check active root for confirmation button ONLY if active window is a dialog (not the permission list itself!)
            if ((clickedCurrent || clickedAssociatedCurrent) && !isPermissionListWindow(root)) {
                AccessibilityNodeInfo confirmBtn = findConfirmButton(root, false);
                if (confirmBtn != null) {
                    boolean ok = confirmBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if (!ok) tapNodeByGesture(service, confirmBtn, 65L);
                    confirmBtn.recycle();
                    if (clickedAssociatedCurrent) {
                        clickedAssociatedAtElapsedMs = SystemClock.elapsedRealtime();
                    } else {
                        clickedAtElapsedMs = SystemClock.elapsedRealtime();
                    }
                    return;
                }
            }

            Rect dispBounds = getRealDisplayBounds(service);
            int screenW = dispBounds.width();
            int screenH = dispBounds.height();

            // 2. Once Autostart matches targetEnabledState on OriginOS, ALSO verify/toggle
            //    "Связанный запуск" (Associated Startup) to the SAME targetEnabledState (both ON and OFF!).
            if (autostartVerifiedForCurrent && !isColorOs) {
                inspectAssociatedStartup(service, root, screenW, screenH);
                return;
            }

            // 3. Locate the "Autostart" ("Автозапуск") text node
            AccessibilityNodeInfo labelNode = findAutostartLabelNode(root);
            if (labelNode == null) {
                if (!clickedCurrent && scrollCount < MAX_SCROLLS && sinceLaunch > 680L
                        && (lastScrollElapsedMs == 0L || (now - lastScrollElapsedMs) >= SCROLL_SETTLE_MS)) {
                    AccessibilityNodeInfo scrollable = findScrollable(root);
                    if (scrollable != null) {
                        scrollCount++;
                        lastScrollElapsedMs = now;
                        scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                        scrollable.recycle();
                    }
                }
                return;
            }

            AccessibilityNodeInfo toggle = findVerifiedToggleForRow(labelNode, screenW, screenH);
            if (toggle == null) {
                // FAIL-SAFE: Never fall back to Vivo's broken outer id/content wrapper (checked=false always!)
                if (sinceLaunch > 2500L) {
                    Log.w(TAG, "Skipping " + curTarget.pkg + ": no verified leaf Autostart switch (fail-safe)");
                    OnlineLogManager.recordWarn(service, "as_skip", "no_leaf:" + curTarget.pkg);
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
                if (!isColorOs) {
                    // Autostart now matches targetEnabledState -> proceed to Associated Startup ("Связанный запуск")
                    autostartVerifiedForCurrent = true;
                    assocPhaseStartElapsedMs = now;
                    lastSeenToggleBounds = null;
                    lastSeenToggleTimeMs = 0L;
                    inspectAssociatedStartup(service, root, screenW, screenH);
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

            boolean canAttemptClick = (clickAttemptsCurrent == 0)
                    || (clickAttemptsCurrent < MAX_CLICK_ATTEMPTS
                        && (now - clickedAtElapsedMs) >= CLICK_RETRY_INTERVAL_MS);

            if (canAttemptClick) {
                Rect tb = new Rect();
                toggle.getBoundsInScreen(tb);
                boolean inside = isInsideDisplayBounds(service, tb);
                if (sinceLaunch < MIN_WINDOW_SETTLE_MS || !inside) {
                    if (!inside && sinceLaunch >= 1200L && scrollCount < MAX_SCROLLS
                            && (lastScrollElapsedMs == 0L || (now - lastScrollElapsedMs) >= SCROLL_SETTLE_MS)) {
                        AccessibilityNodeInfo scrollable = findScrollable(root);
                        if (scrollable != null) {
                            scrollCount++;
                            lastScrollElapsedMs = now;
                            scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                            scrollable.recycle();
                        }
                    }
                    recycleSafe(toggle);
                    recycleSafe(labelNode);
                    return;
                }
                if (clickAttemptsCurrent == 0) {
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
                }

                boolean didClick = performToggleClickAttempt(service, toggle, labelNode, clickAttemptsCurrent, isColorOs, targetEnabledState);
                clickAttemptsCurrent++;
                clickedAtElapsedMs = now;
                if (didClick) {
                    clickedCurrent = true;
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

    /**
     * Escalating 4-step toggle activation strategy:
     * - On OriginOS 6/7:
     *   0) Direct gesture tap on settled leaf Switch center (70ms)
     *   1) Synthetic ACTION_CLICK on clickable Switch or row ancestor
     *   2) Direct gesture tap on row/label center (triggers Vivo Preference OnClickListener via physical touch)
     *   3) Short smooth swipe across Switch track (left->right to enable, right->left to disable)
     * - On ColorOS: ACTION_CLICK first, escalating to gesture tap, clickable ancestor, and row tap.
     */
    private static boolean performToggleClickAttempt(AccessibilityService service,
                                                     AccessibilityNodeInfo toggle,
                                                     AccessibilityNodeInfo labelNode,
                                                     int attemptIdx,
                                                     boolean colorOs,
                                                     boolean enableTarget) {
        if (!colorOs) {
            if (attemptIdx == 0) {
                if (tapNodeByGesture(service, toggle, 70L)) return true;
                return clickToggleOrAncestor(toggle, labelNode);
            } else if (attemptIdx == 1) {
                if (clickToggleOrAncestor(toggle, labelNode)) return true;
                return tapNodeByGesture(service, toggle, 80L);
            } else if (attemptIdx == 2) {
                if (tapNodeByGesture(service, labelNode, 75L)) return true;
                return tapNodeByGesture(service, toggle, 90L);
            } else {
                if (swipeToggleByGesture(service, toggle, enableTarget)) return true;
                return tapNodeByGesture(service, toggle, 100L);
            }
        } else {
            if (attemptIdx == 0) {
                if (toggle.isClickable() && toggle.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                return tapNodeByGesture(service, toggle, 75L);
            } else if (attemptIdx == 1) {
                if (tapNodeByGesture(service, toggle, 85L)) return true;
                return clickToggleOrAncestor(toggle, labelNode);
            } else if (attemptIdx == 2) {
                if (clickToggleOrAncestor(toggle, labelNode)) return true;
                return tapNodeByGesture(service, labelNode, 80L);
            } else {
                return swipeToggleByGesture(service, toggle, enableTarget) || tapNodeByGesture(service, toggle, 100L);
            }
        }
    }

    private static boolean clickToggleOrAncestor(AccessibilityNodeInfo toggle, AccessibilityNodeInfo labelNode) {
        if (toggle != null && toggle.isClickable() && toggle.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true;
        }
        AccessibilityNodeInfo anc = (toggle != null) ? findClickableAncestor(toggle) : null;
        if (anc == null && labelNode != null) {
            anc = findClickableAncestor(labelNode);
        }
        if (anc != null) {
            boolean ok = anc.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            anc.recycle();
            return ok;
        }
        return false;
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
     * Safely enables OR disables OriginOS "Связанный запуск" / "Associated startup" on the same
     * SoftPermissionDetailActivity screen according to targetEnabledState.
     * Strictly uses verified leaf Switch detection so a switch already in targetEnabledState is NEVER flipped.
     */
    private static void inspectAssociatedStartup(AccessibilityService service,
                                                 AccessibilityNodeInfo root, int screenW, int screenH) {
        long now = SystemClock.elapsedRealtime();
        long sinceLaunch = now - currentStartElapsedMs;

        AccessibilityNodeInfo assocLabel = findAssociatedStartupLabelNode(root);
        AccessibilityNodeInfo assocToggle = (assocLabel != null)
                ? findVerifiedToggleForRow(assocLabel, screenW, screenH)
                : null;

        if (assocToggle != null && assocToggle.isChecked() == targetEnabledState) {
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

        // Wait for window slide-in AND any recent Associated Startup scroll animation to settle before deciding
        if (sinceLaunch < MIN_WINDOW_SETTLE_MS
                || (lastAssocScrollElapsedMs > 0L && (now - lastAssocScrollElapsedMs) < SCROLL_SETTLE_MS
                    && (assocLabel == null || !insideBounds))) {
            recycleSafe(assocToggle);
            recycleSafe(assocLabel);
            return;
        }

        long elapsedForAssoc = (assocPhaseStartElapsedMs > 0L && clickedCurrent)
                ? (now - assocPhaseStartElapsedMs)
                : sinceLaunch;

        int action = decideAssociatedStartupAction(
                elapsedForAssoc, assocLabel != null, assocToggle != null, insideBounds, assocScrollCount);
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
                lastAssocScrollElapsedMs = now;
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

        if (assocClickAttemptsCurrent == 0) {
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
            boolean didClick = performToggleClickAttempt(service, assocToggle, assocLabel, 0, isColorOs, targetEnabledState);
            assocClickAttemptsCurrent = 1;
            clickedAssociatedAtElapsedMs = now;
            if (didClick) {
                clickedAssociatedCurrent = true;
            }
        } else if (assocClickAttemptsCurrent < MAX_CLICK_ATTEMPTS
                && (now - clickedAssociatedAtElapsedMs) >= CLICK_RETRY_INTERVAL_MS) {
            boolean didClick = performToggleClickAttempt(service, assocToggle, assocLabel,
                    assocClickAttemptsCurrent, isColorOs, targetEnabledState);
            assocClickAttemptsCurrent++;
            clickedAssociatedAtElapsedMs = now;
            if (didClick) {
                clickedAssociatedCurrent = true;
            }
        } else if (assocClickAttemptsCurrent >= MAX_CLICK_ATTEMPTS
                && (now - clickedAssociatedAtElapsedMs) >= 950L) {
            // Don't block queue if ROM keeps Associated Startup locked for this app
            Log.w(TAG, "Associated startup stayed unchanged for " + currentPkgSafe() + " after " + assocClickAttemptsCurrent + " attempts");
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
        boolean hadClick = clickedCurrent || clickedAssociatedCurrent;
        transitionPending = true;
        clickedCurrent = false;
        clickAttemptsCurrent = 0;
        autostartVerifiedForCurrent = false;
        assocPhaseStartElapsedMs = 0L;
        clickedAssociatedCurrent = false;
        assocClickAttemptsCurrent = 0;
        scrollCount = 0;
        lastScrollElapsedMs = 0L;
        assocScrollCount = 0;
        lastAssocScrollElapsedMs = 0L;
        mainHandler().removeCallbacks(POLL_RUNNABLE);
        if (queue != null && currentIdx >= 0 && currentIdx < queue.size()) {
            lastProcessedLabel = queue.get(currentIdx).label;
            lastProcessedPkg = queue.get(currentIdx).pkg;
        }
        currentIdx++;
        if (queue == null || currentIdx >= queue.size()) {
            if (hadClick) {
                // Give OEM PermissionManager brief commit time before bringing PushPermissionsActivity back
                mainHandler().postDelayed(() -> finishBatch(false), 260L);
            } else {
                finishBatch(false);
            }
            return;
        }
        mainHandler().postDelayed(AutoStartAutomationEngine::launchCurrentTarget, hadClick ? 300L : 220L);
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

        // Return cleanly to PushPermissionsActivity unless user manually left (use AccessibilityService ctx for Android 14-17 BAL)
        if (!cancelled && ctx != null) {
            Context launchCtx = (GeminiPowerService.instance != null) ? GeminiPowerService.instance : ctx;
            try {
                Intent back = new Intent(launchCtx, PushPermissionsActivity.class);
                back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                launchCtx.startActivity(back);
            } catch (Throwable ignored) {}
        }
        if (cb != null) {
            mainHandler().postDelayed(() -> cb.onComplete(t, a, s, cancelled), 260L);
        }
    }

    /** Post-order (leaf-first) search so inner TextView is ALWAYS preferred over outer :id/content container contentDescription. */
    private static AccessibilityNodeInfo findAutostartLabelNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findAutostartLabelNode(child);
            child.recycle();
            if (found != null) return found;
        }
        CharSequence txtCs = node.getText();
        CharSequence descCs = node.getContentDescription();
        if (matchesAutostartLabel(txtCs) || matchesAutostartLabel(descCs)) {
            return AccessibilityNodeInfo.obtain(node);
        }
        return null;
    }

    private static String stripTalkBackStateSuffix(String s) {
        if (s == null) return "";
        int comma = s.indexOf(',');
        if (comma > 0) {
            String tail = s.substring(comma + 1).trim();
            if (tail.equals("вкл.") || tail.equals("выкл.") || tail.equals("включено") || tail.equals("выключено")
                    || tail.equals("отключено") || tail.equals("on") || tail.equals("off")
                    || tail.equals("enabled") || tail.equals("disabled") || tail.equals("已开启") || tail.equals("已关闭")) {
                return s.substring(0, comma).trim();
            }
        }
        return s;
    }

    public static boolean matchesAutostartLabel(CharSequence cs) {
        if (cs == null) return false;
        String s = stripTalkBackStateSuffix(cs.toString().trim().toLowerCase(Locale.ROOT));
        if (s.isEmpty() || s.length() > 54) return false;
        // Reject negative / secondary labels
        if (s.contains("запрет") || s.contains("forbid")
                || s.startsWith("отключ") || s.contains("отключить") || s.contains("выключить")
                || s.contains("связан") || s.contains("associated") || s.contains("关联")
                || s.contains("google play") || s.contains("разрешите")) {
            return false;
        }
        return s.equals("автозапуск")
                || s.equals("авто-запуск")
                || s.equals("автоматический запуск")
                || s.equals("autostart")
                || s.equals("auto-start")
                || s.equals("auto start")
                || s.equals("auto-launch")
                || s.equals("auto launch")
                || s.equals("allow auto-launch")
                || s.equals("allow autostart")
                || s.equals("разрешить автозапуск")
                || s.equals("самозапуск")
                || s.equals("自启动")
                || s.equals("允许自启动")
                || s.equals("后台自启动")
                || s.startsWith("автозапуск");
    }

    public static boolean matchesAssociatedStartupLabel(CharSequence cs) {
        if (cs == null) return false;
        String s = stripTalkBackStateSuffix(cs.toString().trim().toLowerCase(Locale.ROOT));
        if (s.isEmpty() || s.length() > 60) return false;
        if (s.contains("запрет") || s.contains("forbid")
                || s.startsWith("отключ") || s.contains("отключить") || s.contains("выключить")
                || s.contains("разрешите")) {
            return false;
        }
        return s.equals("связанный запуск")
                || s.equals("связанный автозапуск")
                || s.equals("связанный старт")
                || s.equals("связанные запуски")
                || s.equals("косвенный запуск")
                || s.equals("совместный запуск")
                || s.equals("разрешить связанный запуск")
                || s.equals("запуск другими приложениями")
                || s.equals("разрешить запуск другими приложениями")
                || s.startsWith("связанный запуск")
                || s.startsWith("связанный автозапуск")
                || (s.contains("связанн") && (s.contains("запуск") || s.contains("старт")))
                || s.equals("associated startup")
                || s.equals("associated start")
                || s.equals("associated launch")
                || s.equals("allow associated startup")
                || s.equals("secondary launch")
                || s.startsWith("associated start")
                || s.startsWith("associated launch")
                || s.equals("关联启动")
                || s.equals("允许关联启动")
                || s.contains("关联启动");
    }

    /** Post-order (leaf-first) search so inner TextView is ALWAYS preferred over outer row container contentDescription. */
    private static AccessibilityNodeInfo findAssociatedStartupLabelNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findAssociatedStartupLabelNode(child);
            child.recycle();
            if (found != null) return found;
        }
        CharSequence txtCs = node.getText();
        CharSequence descCs = node.getContentDescription();
        if (matchesAssociatedStartupLabel(txtCs) || matchesAssociatedStartupLabel(descCs)) {
            return AccessibilityNodeInfo.obtain(node);
        }
        return null;
    }

    /**
     * Pure-JVM guard against Vivo OriginOS's broken outer row wrapper (com.vivo.permissionmanager:id/content),
     * which reports class=android.widget.Switch, checkable=true, checked=false ALWAYS even when the
     * real inner leaf Switch is checked=true!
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

    /** Pure-JVM vertical row-alignment guard so climbing deeper ancestors NEVER grabs an adjacent row's Switch. */
    public static boolean isSameHorizontalRow(int labelTop, int labelBottom, int toggleTop, int toggleBottom) {
        if (labelBottom <= labelTop || toggleBottom <= toggleTop) return true;
        int labelH = labelBottom - labelTop;
        int toggleH = toggleBottom - toggleTop;
        int labelCy = (labelTop + labelBottom) / 2;
        int toggleCy = (toggleTop + toggleBottom) / 2;
        int dy = toggleCy - labelCy;
        // Title sits at top of a Preference row while Switch is vertically centered below it;
        // allow modest downward slack for multi-line Russian subtitles while rejecting adjacent rows.
        int maxUp = Math.max(120, Math.max(labelH, toggleH) * 2);
        int maxDown = Math.max(185, Math.max(labelH, toggleH) * 2);
        return dy >= -maxUp && dy <= maxDown;
    }

    /**
     * Pure-JVM guard for a single-item row container holding EXACTLY ONE verified leaf Switch
     * (handles tall 3-4 line Russian descriptions on high-DPI Vivo OriginOS 6/7 screens without
     * risking cross-row mismatches).
     */
    public static boolean isToggleInSingleRowContainer(int parentTop, int parentBottom,
                                                       int labelTop, int labelBottom,
                                                       int toggleTop, int toggleBottom,
                                                       int screenHeightPx) {
        if (parentBottom <= parentTop || toggleBottom <= toggleTop) return false;
        int parentH = parentBottom - parentTop;
        int maxRowH = screenHeightPx > 0 ? Math.max(600, (screenHeightPx * 35) / 100) : 700;
        if (parentH > maxRowH) return false;
        boolean insideParent = toggleTop >= (parentTop - 24) && toggleBottom <= (parentBottom + 24);
        if (!insideParent) return false;
        if (labelBottom > labelTop && toggleBottom < (labelTop - 80)) {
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

    private static AccessibilityNodeInfo findVerifiedToggleForRow(AccessibilityNodeInfo labelNode,
                                                                  int screenW, int screenH) {
        Rect labelRect = new Rect();
        labelNode.getBoundsInScreen(labelRect);
        int labelCy = labelRect.centerY();

        // If labelNode itself is a row container matched via contentDescription, inspect its own subtree first!
        AccessibilityNodeInfo scope = (labelNode.getChildCount() > 0)
                ? AccessibilityNodeInfo.obtain(labelNode)
                : labelNode.getParent();
        for (int depth = 0; depth < 5 && scope != null; depth++) {
            if (isListOrContainerClass(scope.getClassName())) {
                scope.recycle();
                return null;
            }
            List<AccessibilityNodeInfo> candidates = new ArrayList<>();
            collectVerifiedLeafCheckables(scope, screenW, candidates);
            if (candidates.size() == 1) {
                AccessibilityNodeInfo only = candidates.get(0);
                Rect sr = new Rect();
                Rect tr = new Rect();
                scope.getBoundsInScreen(sr);
                only.getBoundsInScreen(tr);
                if (isSameHorizontalRow(labelRect.top, labelRect.bottom, tr.top, tr.bottom)
                        || isToggleInSingleRowContainer(sr.top, sr.bottom,
                                labelRect.top, labelRect.bottom, tr.top, tr.bottom, screenH)) {
                    scope.recycle();
                    return only;
                }
                only.recycle();
            } else if (candidates.size() > 1) {
                AccessibilityNodeInfo best = null;
                int bestDist = Integer.MAX_VALUE;
                for (AccessibilityNodeInfo sw : candidates) {
                    Rect r = new Rect();
                    sw.getBoundsInScreen(r);
                    if (isSameHorizontalRow(labelRect.top, labelRect.bottom, r.top, r.bottom)) {
                        int dist = Math.abs(r.centerY() - labelCy);
                        if (dist < bestDist) {
                            if (best != null) best.recycle();
                            best = sw;
                            bestDist = dist;
                        } else {
                            sw.recycle();
                        }
                    } else {
                        sw.recycle();
                    }
                }
                if (best != null) {
                    scope.recycle();
                    return best;
                }
            }
            AccessibilityNodeInfo next = scope.getParent();
            scope.recycle();
            scope = next;
        }
        recycleSafe(scope);
        return null;
    }

    private static void collectVerifiedLeafCheckables(AccessibilityNodeInfo node, int screenW,
                                                      List<AccessibilityNodeInfo> out) {
        if (node == null) return;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            collectVerifiedLeafCheckables(child, screenW, out);
            child.recycle();
        }
        CharSequence cls = node.getClassName();
        String clsStr = cls != null ? cls.toString() : "";
        String viewId = null;
        try {
            viewId = node.getViewIdResourceName();
        } catch (Throwable ignored) {}
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        // CRITICAL: Do NOT require node.isVisibleToUser() here! On OriginOS 6/7 SoftPermissionDetailActivity,
        // the real inner leaf Switch is marked importantForAccessibility="no" inside Vivo's outer :id/content
        // wrapper, so Android 14-17 often reports isVisibleToUser()==false even while its screen bounds are
        // visible and interactive! Non-empty bounds + isReliableLeafToggle + isInsideDisplayBounds is exact.
        if (r.width() > 0 && r.height() > 0
                && isReliableLeafToggle(node.isCheckable(), clsStr, viewId, count, r.width(), screenW)) {
            out.add(AccessibilityNodeInfo.obtain(node));
        }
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
            if (isListOrContainerClass(cur.getClassName())) {
                cur.recycle();
                return null;
            }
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

    private static boolean isPermissionListWindow(AccessibilityNodeInfo root) {
        if (root == null) return false;
        AccessibilityNodeInfo a = findAutostartLabelNode(root);
        if (a != null) {
            a.recycle();
            return true;
        }
        AccessibilityNodeInfo b = findAssociatedStartupLabelNode(root);
        if (b != null) {
            b.recycle();
            return true;
        }
        return false;
    }

    private static AccessibilityNodeInfo findConfirmButtonAcrossWindows(AccessibilityService service) {
        try {
            List<AccessibilityWindowInfo> windows = service.getWindows();
            if (windows == null) return null;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null) continue;
                AccessibilityNodeInfo r = null;
                try { r = w.getRoot(); } catch (Throwable ignored) {}
                if (r == null) continue;
                String pkg = r.getPackageName() != null ? r.getPackageName().toString() : "";
                if (isAllowedPackage(pkg) && !"com.kaiserdev.geminitrigger".equals(pkg)
                        && !isPermissionListWindow(r)) {
                    AccessibilityNodeInfo btn = findConfirmButton(r, false);
                    r.recycle();
                    if (btn != null) return btn;
                } else {
                    r.recycle();
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** Pure-JVM matcher for OEM confirmation dialog positive button texts (enable & disable). */
    public static boolean matchesConfirmButtonText(CharSequence cs, boolean enableTarget) {
        if (cs == null) return false;
        String t = cs.toString().trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty() || t.length() > 36) return false;
        if (enableTarget) {
            return t.equals("разрешить") || t.equals("allow") || t.equals("ок")
                    || t.equals("ok") || t.equals("подтвердить") || t.equals("включить")
                    || t.equals("да") || t.equals("yes") || t.equals("продолжить") || t.equals("continue")
                    || t.equals("все равно разрешить") || t.equals("всё равно разрешить")
                    || t.equals("все равно включить") || t.equals("всё равно включить")
                    || t.equals("允许") || t.equals("确定") || t.equals("确认") || t.equals("仍然允许");
        } else {
            return t.equals("запретить") || t.equals("выключить") || t.equals("отключить")
                    || t.equals("disable") || t.equals("forbid") || t.equals("turn off")
                    || t.equals("deny") || t.equals("ок") || t.equals("ok")
                    || t.equals("подтвердить") || t.equals("да") || t.equals("yes")
                    || t.equals("все равно выключить") || t.equals("всё равно выключить")
                    || t.equals("все равно отключить") || t.equals("всё равно отключить")
                    || t.equals("все равно запретить") || t.equals("всё равно запретить")
                    || t.equals("禁止") || t.equals("关闭") || t.equals("确定") || t.equals("确认") || t.equals("仍要关闭");
        }
    }

    private static AccessibilityNodeInfo findConfirmButton(AccessibilityNodeInfo node, boolean insideList) {
        if (node == null) return null;
        if (isListOrContainerClass(node.getClassName())) {
            insideList = true;
        }
        CharSequence cls = node.getClassName();
        boolean isExplicitBtn = cls != null && cls.toString().contains("Button");
        boolean isBtn = isExplicitBtn || (!insideList && node.isClickable() && node.getChildCount() == 0);
        if (isBtn && matchesConfirmButtonText(node.getText(), targetEnabledState)) {
            return AccessibilityNodeInfo.obtain(node);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findConfirmButton(child, insideList);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    private static Rect getRealDisplayBounds(AccessibilityService service) {
        if (service != null && Build.VERSION.SDK_INT >= 30) {
            try {
                WindowManager wm = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) {
                    Rect r = wm.getMaximumWindowMetrics().getBounds();
                    if (r != null && r.width() > 0 && r.height() > 0) {
                        return new Rect(r);
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (service != null) {
            int w = service.getResources().getDisplayMetrics().widthPixels;
            int h = service.getResources().getDisplayMetrics().heightPixels;
            return new Rect(0, 0, w, h);
        }
        return new Rect(0, 0, 0, 0);
    }

    private static boolean isInsideDisplayBounds(AccessibilityService service, Rect bounds) {
        if (service == null || bounds == null || bounds.isEmpty()
                || bounds.width() <= 0 || bounds.height() <= 0) {
            return false;
        }
        Rect disp = getRealDisplayBounds(service);
        int screenW = disp.width();
        int screenH = disp.height();
        if (screenW <= 0 || screenH <= 0) return false;
        return bounds.left >= 0 && bounds.top >= 0
                && bounds.right <= screenW && bounds.bottom <= screenH;
    }

    private static boolean tapNodeByGesture(AccessibilityService service, AccessibilityNodeInfo node, long durationMs) {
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
                    new GestureDescription.StrokeDescription(path, 0L, Math.max(45L, durationMs));
            GestureDescription gesture = new GestureDescription.Builder()
                    .addStroke(stroke)
                    .build();
            return service.dispatchGesture(gesture, null, null);
        } catch (Throwable t) {
            Log.w(TAG, "dispatchGesture failed", t);
            return false;
        }
    }

    /** Short horizontal swipe across the verified leaf Switch track (left->right for ON, right->left for OFF). */
    private static boolean swipeToggleByGesture(AccessibilityService service, AccessibilityNodeInfo node, boolean enableTarget) {
        if (service == null || node == null) return false;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (!isInsideDisplayBounds(service, bounds) || bounds.width() < 24) return false;
        int pad = Math.max(6, bounds.width() / 5);
        int x1 = enableTarget ? (bounds.left + pad) : (bounds.right - pad);
        int x2 = enableTarget ? (bounds.right - pad) : (bounds.left + pad);
        int cy = bounds.centerY();
        if (x1 <= 0 || x2 <= 0 || cy <= 0 || x1 == x2) return false;
        try {
            Path path = new Path();
            path.moveTo(x1, cy);
            path.lineTo(x2, cy);
            GestureDescription.StrokeDescription stroke =
                    new GestureDescription.StrokeDescription(path, 0L, 110L);
            GestureDescription gesture = new GestureDescription.Builder()
                    .addStroke(stroke)
                    .build();
            return service.dispatchGesture(gesture, null, null);
        } catch (Throwable t) {
            Log.w(TAG, "swipeToggleByGesture failed", t);
            return false;
        }
    }

    private static void recycleSafe(AccessibilityNodeInfo node) {
        if (node != null) {
            try { node.recycle(); } catch (Throwable ignored) {}
        }
    }
}
