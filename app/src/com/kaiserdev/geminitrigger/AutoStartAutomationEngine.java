package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Path;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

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
    private static final int PHASE_ORIGIN_AUTOSTART = 0;
    private static final int PHASE_ORIGIN_ASSOC = 1;
    // OriginUI VSearchView (x5.u0.Z0) plays a 500ms ValueAnimator before onAnimationEnd sets c0=1,
    // which gates a6.c.afterTextChanged -> p8.q.g0(query) -> Filter.filter(query).
    private static final long ORIGIN_SEARCH_ENTER_SETTLE_MS = 640L;
    private static final long ORIGIN_SEARCH_SETTLE_MS = 380L;
    private static final long ORIGIN_SEARCH_RETRIGGER_MS = 720L;
    private static final long ORIGIN_NO_MATCH_TIMEOUT_MS = 2200L;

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
    private static String cachedSysStateOn = null;
    private static String cachedSysStateOff = null;
    private static boolean sysStateStringsLoaded = false;

    // OriginOS 2-phase search-list state (BgStartUpManagerActivity -> StartupManagerActivityRom30):
    // Keeps AccessibilityService 100% bound on OriginOS 7 / Android 17 (unlike SoftPermissionDetailActivity!)
    private static boolean originListMode = false;
    private static int originPhase = PHASE_ORIGIN_AUTOSTART;
    private static long phaseLaunchElapsedMs = 0L;
    private static boolean searchModeEnteredForPhase = false;
    private static long searchActivatedAtMs = 0L;
    private static int searchActivateRetries = 0;
    private static int searchTypedForIdx = -1;
    private static long searchTypedAtMs = 0L;
    private static int searchRetriggeredForIdx = -1;
    private static long lastDialogConfirmMs = 0L;
    private static int lastClickedRowBucket = -1;
    private static boolean[] appAnyToggled = null;
    private static boolean[] appAnyVerified = null;
    private static final Set<String> handledLabelsInPhase = new HashSet<>();

    private static final class RowToggleTarget {
        final AccessibilityNodeInfo leafToggle;
        final AccessibilityNodeInfo rowContentNode;

        RowToggleTarget(AccessibilityNodeInfo leafToggle, AccessibilityNodeInfo rowContentNode) {
            this.leafToggle = leafToggle;
            this.rowContentNode = rowContentNode;
        }

        AccessibilityNodeInfo primaryBoundsNode() {
            return leafToggle != null ? leafToggle : rowContentNode;
        }

        void recycle() {
            recycleSafe(leafToggle);
            recycleSafe(rowContentNode);
        }
    }

    private static void ensureSystemSwitchStateStrings() {
        if (sysStateStringsLoaded) return;
        sysStateStringsLoaded = true;
        try {
            Resources sys = Resources.getSystem();
            if (sys != null) {
                int onId = sys.getIdentifier("accessibility_shortcut_menu_item_status_on", "string", "android");
                if (onId != 0) cachedSysStateOn = sys.getString(onId);
                int offId = sys.getIdentifier("accessibility_shortcut_menu_item_status_off", "string", "android");
                if (offId != 0) cachedSysStateOff = sys.getString(offId);
            }
        } catch (Throwable ignored) {}
    }

    private static CharSequence getStateDescriptionSafe(AccessibilityNodeInfo node) {
        if (node == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null;
        try {
            return node.getStateDescription();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final Runnable POLL_RUNNABLE = new Runnable() {
        @Override
        public void run() {
            if (!active || transitionPending) return;
            GeminiPowerService svc = GeminiPowerService.instance;
            if (svc == null) {
                Log.w(TAG, "AccessibilityService disconnected during batch, aborting (originList=" + originListMode
                        + ", phase=" + originPhase + ", pkg=" + currentPkgSafe() + ")");
                finishBatch(true);
                return;
            }
            long elapsed = SystemClock.elapsedRealtime() - currentStartElapsedMs;
            if (elapsed > PER_APP_TIMEOUT_MS) {
                Log.w(TAG, "Timeout for " + currentPkgSafe()
                        + " (originList=" + originListMode
                        + ", phase=" + originPhase
                        + ", target=" + targetEnabledState
                        + ", autostartOk=" + autostartVerifiedForCurrent
                        + ", attempts=" + clickAttemptsCurrent
                        + ", assocAttempts=" + assocClickAttemptsCurrent + ")");
                if (originListMode) {
                    advanceOriginListTarget();
                    return;
                }
                if (autostartVerifiedForCurrent) {
                    if (clickedCurrent || clickedAssociatedCurrent) toggledCount++;
                    else alreadyOnCount++;
                } else {
                    skippedCount++;
                }
                advanceToNext();
                return;
            }
            if (originListMode) {
                inspectOriginListWindow(svc);
            } else {
                inspectWindow(svc);
            }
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
            originListMode = !isColorOs;
            originPhase = PHASE_ORIGIN_AUTOSTART;
            phaseLaunchElapsedMs = 0L;
            searchModeEnteredForPhase = false;
            searchActivatedAtMs = 0L;
            searchActivateRetries = 0;
            searchTypedForIdx = -1;
            searchTypedAtMs = 0L;
            searchRetriggeredForIdx = -1;
            lastDialogConfirmMs = 0L;
            lastClickedRowBucket = -1;
            appAnyToggled = new boolean[queue.size()];
            appAnyVerified = new boolean[queue.size()];
            handledLabelsInPhase.clear();
            active = true;
            // Synchronously elevate A11y service to BOOST_ACTIVE (FLAG_INCLUDE_NOT_IMPORTANT_VIEWS + REPORT_VIEW_IDS)
            // and give AccessibilityManagerService settle time BEFORE opening the first permission screen.
            GeminiPowerService.refreshAccessibilityProfileNow();
            mainHandler().postDelayed(
                    originListMode ? AutoStartAutomationEngine::launchOriginPhaseScreen : AutoStartAutomationEngine::launchCurrentTarget,
                    A11Y_PROFILE_SETTLE_MS
            );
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
                if (originListMode) {
                    inspectOriginListWindow(GeminiPowerService.instance);
                } else {
                    inspectWindow(GeminiPowerService.instance);
                }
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
                || p.contains("keyboard")
                || p.contains(".ime")
                || p.endsWith("ime")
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

    // ---- OriginOS 2-Phase Search-List Automation (BgStartUpManagerActivity -> StartupManagerActivityRom30) ----

    private static void launchOriginPhaseScreen() {
        if (!active || queue == null || queue.isEmpty()) {
            finishBatch(false);
            return;
        }
        currentIdx = 0;
        handledLabelsInPhase.clear();
        clickedCurrent = false;
        clickAttemptsCurrent = 0;
        clickedAtElapsedMs = 0L;
        searchModeEnteredForPhase = false;
        searchActivatedAtMs = 0L;
        searchActivateRetries = 0;
        searchTypedForIdx = -1;
        searchTypedAtMs = 0L;
        searchRetriggeredForIdx = -1;
        lastDialogConfirmMs = 0L;
        lastClickedRowBucket = -1;
        lastSeenToggleBounds = null;
        lastSeenToggleTimeMs = 0L;
        long now = SystemClock.elapsedRealtime();
        phaseLaunchElapsedMs = now;
        currentStartElapsedMs = now;
        transitionPending = false;

        Target first = queue.get(0);
        if (callback != null) {
            String phasePrefix = (originPhase == PHASE_ORIGIN_AUTOSTART) ? "Автозапуск · " : "Связанный · ";
            callback.onProgress(1, queue.size(), phasePrefix + first.label);
        }

        Context launchCtx = (GeminiPowerService.instance != null) ? GeminiPowerService.instance : appCtx;
        boolean launched = launchOriginListActivity(launchCtx, originPhase);
        Log.i(TAG, "OriginList launch phase=" + originPhase + " targets=" + queue.size()
                + " enable=" + targetEnabledState + " launched=" + launched);
        if (!launched) {
            if (originPhase == PHASE_ORIGIN_AUTOSTART) {
                // Fallback for older / non-Vivo ROMs lacking BgStartUpManagerActivity
                originListMode = false;
                launchCurrentTarget();
                return;
            }
            // Associated Startup screen absent on this ROM -> finish cleanly with Autostart results
            tallyOriginListResultsAndFinish();
            return;
        }
        mainHandler().removeCallbacks(POLL_RUNNABLE);
        mainHandler().postDelayed(POLL_RUNNABLE, 520L);
    }

    private static boolean launchOriginListActivity(Context ctx, int phase) {
        if (ctx == null) return false;
        if (phase == PHASE_ORIGIN_AUTOSTART) {
            try {
                Intent i = new Intent("com.iqoo.secure.BGSTARTUPMANAGER");
                i.setComponent(new ComponentName(
                        "com.vivo.permissionmanager",
                        "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                ));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ctx.startActivity(i);
                return true;
            } catch (Throwable ignored) {}
            try {
                Intent i = new Intent("com.iqoo.secure.BGSTARTUPMANAGER");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ctx.startActivity(i);
                return true;
            } catch (Throwable ignored) {}
            return false;
        } else {
            try {
                Intent i = new Intent("com.vivo.appfilter.activity.StartupManagerActivityRom30");
                i.setComponent(new ComponentName(
                        "com.vivo.appfilter",
                        "com.vivo.appfilter.activity.StartupManagerActivityRom30"
                ));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ctx.startActivity(i);
                return true;
            } catch (Throwable ignored) {}
            try {
                Intent i = new Intent("com.vivo.permission.ACTION_MANAGE_PERMISSION_APPS");
                i.setComponent(new ComponentName(
                        "com.vivo.permissionmanager",
                        "com.vivo.permissionmanager.activity.PurviewActivity"
                ));
                i.putExtra("vpTypeID", 10003);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ctx.startActivity(i);
                return true;
            } catch (Throwable ignored) {}
            return false;
        }
    }

    private static final class MatchedAppRow {
        final AccessibilityNodeInfo labelNode;
        final RowToggleTarget target;
        final boolean checkedState;
        final int rowBucket;

        MatchedAppRow(AccessibilityNodeInfo labelNode, RowToggleTarget target, boolean checkedState, int rowBucket) {
            this.labelNode = labelNode;
            this.target = target;
            this.checkedState = checkedState;
            this.rowBucket = rowBucket;
        }

        void recycle() {
            recycleSafe(labelNode);
            if (target != null) target.recycle();
        }
    }

    private static void inspectOriginListWindow(AccessibilityService service) {
        if (!active || transitionPending || queue == null || currentIdx >= queue.size()) return;
        AccessibilityNodeInfo root = null;
        try {
            // 1. Confirm any Vivo dialog (e.g. Associated Startup VDialog "Разрешить" or disable "ОК") first
            if (clickedCurrent) {
                long nowDlg = SystemClock.elapsedRealtime();
                if ((nowDlg - lastDialogConfirmMs) < 350L) {
                    return;
                }
                AccessibilityNodeInfo dlgConfirm = findConfirmButtonAcrossWindows(service);
                if (dlgConfirm != null) {
                    boolean ok = dlgConfirm.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if (!ok) ok = tapNodeByGesture(service, dlgConfirm, 65L);
                    dlgConfirm.recycle();
                    lastDialogConfirmMs = nowDlg;
                    clickedAtElapsedMs = nowDlg;
                    Log.i(TAG, "OriginList phase=" + originPhase + " confirmed dialog for " + currentPkgSafe() + " ok=" + ok);
                    return;
                }
            }

            root = service.getRootInActiveWindow();
            if (root == null) return;
            CharSequence rootPkgCs = root.getPackageName();
            String rootPkg = rootPkgCs != null ? rootPkgCs.toString() : "";
            if (rootPkg.equals("com.kaiserdev.geminitrigger") || rootPkg.isEmpty()) {
                return;
            }
            if (!isAllowedPackage(rootPkg)) {
                return;
            }

            if (clickedCurrent && !isPermissionListWindow(root)) {
                long nowDlg = SystemClock.elapsedRealtime();
                if ((nowDlg - lastDialogConfirmMs) < 350L) {
                    return;
                }
                AccessibilityNodeInfo confirmBtn = findConfirmButton(root, false);
                if (confirmBtn != null) {
                    boolean ok = confirmBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if (!ok) ok = tapNodeByGesture(service, confirmBtn, 65L);
                    confirmBtn.recycle();
                    lastDialogConfirmMs = nowDlg;
                    clickedAtElapsedMs = nowDlg;
                    Log.i(TAG, "OriginList phase=" + originPhase + " confirmed active dialog for " + currentPkgSafe() + " ok=" + ok);
                    return;
                }
            }

            long now = SystemClock.elapsedRealtime();
            if ((now - phaseLaunchElapsedMs) < 460L) {
                return;
            }

            Target curTarget = queue.get(currentIdx);
            String normTarget = normalizeAppRowLabel(curTarget.label);
            if (normTarget.isEmpty()) {
                advanceOriginListTarget();
                return;
            }
            if (handledLabelsInPhase.contains(normTarget)) {
                if (appAnyVerified != null && currentIdx < appAnyVerified.length) {
                    appAnyVerified[currentIdx] = true;
                }
                advanceOriginListTarget();
                return;
            }

            // 2. Activate OriginUI VSearchView and type target app label via ACTION_SET_TEXT
            AccessibilityNodeInfo editNode = findSearchEditText(root);
            if (!searchModeEnteredForPhase) {
                AccessibilityNodeInfo trigger = (editNode != null)
                        ? AccessibilityNodeInfo.obtain(editNode)
                        : findSearchTriggerNode(root);
                if (trigger != null) {
                    boolean ok = trigger.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if (!ok) ok = tapNodeByGesture(service, trigger, 65L);
                    trigger.recycle();
                    searchModeEnteredForPhase = true;
                    searchActivatedAtMs = now;
                    searchActivateRetries = 1;
                    Log.i(TAG, "OriginList phase=" + originPhase + " activated search bar ok=" + ok);
                    recycleSafe(editNode);
                    return;
                }
                recycleSafe(editNode);
                return;
            }

            if ((now - searchActivatedAtMs) < ORIGIN_SEARCH_ENTER_SETTLE_MS) {
                recycleSafe(editNode);
                return;
            }

            if (editNode == null) {
                if (searchActivateRetries < 3 && (now - searchActivatedAtMs) >= 850L) {
                    AccessibilityNodeInfo trigger = findSearchTriggerNode(root);
                    if (trigger != null) {
                        boolean ok = trigger.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        if (!ok) tapNodeByGesture(service, trigger, 65L);
                        trigger.recycle();
                    }
                    searchActivatedAtMs = now;
                    searchActivateRetries++;
                }
                return;
            }

            String query = normalizeSearchQuery(curTarget.label);
            if (searchTypedForIdx == currentIdx && (now - searchTypedAtMs) < ORIGIN_SEARCH_SETTLE_MS) {
                recycleSafe(editNode);
                return;
            }
            String curQuery = readSearchEditText(editNode);
            if (searchTypedForIdx != currentIdx || !query.equalsIgnoreCase(curQuery)) {
                editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                Bundle args = new Bundle();
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query);
                boolean setOk = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                if (!setOk) {
                    editNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    setOk = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                }
                recycleSafe(editNode);
                searchTypedForIdx = currentIdx;
                searchTypedAtMs = now;
                clickAttemptsCurrent = 0;
                clickedCurrent = false;
                clickedAtElapsedMs = 0L;
                lastClickedRowBucket = -1;
                Log.i(TAG, "OriginList phase=" + originPhase + " set search='" + query
                        + "' (was='" + curQuery + "') pkg=" + curTarget.pkg + " ok=" + setOk);
                return;
            }

            // 3. Collect exact-matching app rows in the filtered list
            long sinceTyped = now - searchTypedAtMs;

            Rect dispBounds = getRealDisplayBounds(service);
            int screenW = dispBounds.width();
            int screenH = dispBounds.height();

            List<AccessibilityNodeInfo> labelNodes = new ArrayList<>();
            collectMatchingAppLabelNodes(root, normTarget, labelNodes);
            int rawLabelsFound = labelNodes.size();
            List<MatchedAppRow> matchedRows = new ArrayList<>();
            Set<Integer> seenBuckets = new HashSet<>();
            for (AccessibilityNodeInfo lbl : labelNodes) {
                RowToggleTarget rt = findRowToggleTarget(lbl, screenW, screenH);
                Boolean state = (rt != null) ? readVerifiedRowCheckedState(rt) : null;
                if (rt != null && state != null) {
                    Rect rb = new Rect();
                    AccessibilityNodeInfo bn = rt.primaryBoundsNode();
                    if (bn != null) bn.getBoundsInScreen(rb);
                    boolean validBounds = rb.width() > 0 && rb.height() > 0
                            && (screenH <= 0 || (rb.bottom > 0 && rb.top < screenH));
                    int bucket = rb.top / 40;
                    if (validBounds && seenBuckets.add(bucket)) {
                        matchedRows.add(new MatchedAppRow(lbl, rt, state.booleanValue(), bucket));
                    } else {
                        rt.recycle();
                        recycleSafe(lbl);
                    }
                } else {
                    if (rt != null) rt.recycle();
                    recycleSafe(lbl);
                }
            }

            if (matchedRows.isEmpty()) {
                boolean explicitEmpty = hasNoSearchResultView(root);
                // Self-healing re-trigger if device animation scale delayed VSearchView's onAnimationEnd (c0=1)
                if (!explicitEmpty && sinceTyped >= ORIGIN_SEARCH_RETRIGGER_MS
                        && searchRetriggeredForIdx != currentIdx) {
                    Bundle clearArgs = new Bundle();
                    clearArgs.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "");
                    editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs);
                    Bundle reArgs = new Bundle();
                    reArgs.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query);
                    boolean reOk = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, reArgs);
                    recycleSafe(editNode);
                    searchRetriggeredForIdx = currentIdx;
                    searchTypedAtMs = now;
                    Log.w(TAG, "OriginList phase=" + originPhase + " re-triggered search='" + query
                            + "' pkg=" + curTarget.pkg + " rawLabels=" + rawLabelsFound + " ok=" + reOk);
                    return;
                }
                recycleSafe(editNode);
                if ((explicitEmpty && sinceTyped >= 700L) || sinceTyped >= ORIGIN_NO_MATCH_TIMEOUT_MS) {
                    Log.w(TAG, "OriginList phase=" + originPhase + " app not in list: "
                            + curTarget.pkg + " ('" + curTarget.label + "', rawLabels=" + rawLabelsFound
                            + ", emptyView=" + explicitEmpty + ")");
                    handledLabelsInPhase.add(normTarget);
                    advanceOriginListTarget();
                }
                return;
            }
            recycleSafe(editNode);

            // 4. Find first matching row whose state differs from targetEnabledState
            MatchedAppRow needToggle = null;
            for (MatchedAppRow r : matchedRows) {
                if (r.checkedState != targetEnabledState) {
                    needToggle = r;
                    break;
                }
            }

            if (needToggle == null) {
                // Every matching row for this app label is verified in targetEnabledState!
                Log.i(TAG, "OriginList phase=" + originPhase + " VERIFIED " + curTarget.pkg
                        + " ('" + curTarget.label + "') -> " + targetEnabledState
                        + " (rows=" + matchedRows.size() + ", clicked=" + clickedCurrent + ")");
                if (appAnyVerified != null && currentIdx < appAnyVerified.length) {
                    appAnyVerified[currentIdx] = true;
                }
                if (clickedCurrent && appAnyToggled != null && currentIdx < appAnyToggled.length) {
                    appAnyToggled[currentIdx] = true;
                }
                handledLabelsInPhase.add(normTarget);
                for (MatchedAppRow r : matchedRows) r.recycle();
                advanceOriginListTarget();
                return;
            }

            if (needToggle.rowBucket != lastClickedRowBucket) {
                clickAttemptsCurrent = 0;
                clickedAtElapsedMs = 0L;
                lastClickedRowBucket = needToggle.rowBucket;
            }

            boolean canAttemptClick = (clickAttemptsCurrent == 0)
                    || (clickAttemptsCurrent < MAX_CLICK_ATTEMPTS
                        && (now - clickedAtElapsedMs) >= CLICK_RETRY_INTERVAL_MS);

            if (canAttemptClick) {
                boolean didClick = performToggleClickAttempt(
                        service, needToggle.target, needToggle.labelNode,
                        clickAttemptsCurrent, false, targetEnabledState);
                Log.i(TAG, "OriginList phase=" + originPhase + " click attempt=" + clickAttemptsCurrent
                        + " pkg=" + curTarget.pkg + " rowBucket=" + needToggle.rowBucket
                        + " cur=" + needToggle.checkedState + " target=" + targetEnabledState
                        + " hasRow=" + (needToggle.target.rowContentNode != null)
                        + " hasLeaf=" + (needToggle.target.leafToggle != null) + " ok=" + didClick);
                clickAttemptsCurrent++;
                clickedAtElapsedMs = now;
                if (didClick) {
                    clickedCurrent = true;
                }
            } else if (clickAttemptsCurrent >= MAX_CLICK_ATTEMPTS
                    && (now - clickedAtElapsedMs) >= 900L) {
                Log.w(TAG, "OriginList phase=" + originPhase + " switch stayed unchanged for "
                        + curTarget.pkg + " after " + clickAttemptsCurrent + " attempts");
                handledLabelsInPhase.add(normTarget);
                for (MatchedAppRow r : matchedRows) r.recycle();
                advanceOriginListTarget();
                return;
            }

            for (MatchedAppRow r : matchedRows) r.recycle();
        } catch (Throwable t) {
            Log.w(TAG, "inspectOriginListWindow error", t);
        } finally {
            recycleSafe(root);
        }
    }

    private static void advanceOriginListTarget() {
        boolean hadClick = clickedCurrent;
        clickedCurrent = false;
        clickAttemptsCurrent = 0;
        clickedAtElapsedMs = 0L;
        searchTypedForIdx = -1;
        searchTypedAtMs = 0L;
        searchRetriggeredForIdx = -1;
        lastDialogConfirmMs = 0L;
        lastClickedRowBucket = -1;
        currentIdx++;
        if (queue != null && currentIdx < queue.size()) {
            currentStartElapsedMs = SystemClock.elapsedRealtime();
            Target next = queue.get(currentIdx);
            if (callback != null) {
                String phasePrefix = (originPhase == PHASE_ORIGIN_AUTOSTART) ? "Автозапуск · " : "Связанный · ";
                callback.onProgress(currentIdx + 1, queue.size(), phasePrefix + next.label);
            }
            return;
        }
        // Finished all targets in current phase
        transitionPending = true;
        mainHandler().removeCallbacks(POLL_RUNNABLE);
        if (originPhase == PHASE_ORIGIN_AUTOSTART) {
            originPhase = PHASE_ORIGIN_ASSOC;
            mainHandler().postDelayed(AutoStartAutomationEngine::launchOriginPhaseScreen, hadClick ? 340L : 220L);
            return;
        }
        if (hadClick) {
            mainHandler().postDelayed(AutoStartAutomationEngine::tallyOriginListResultsAndFinish, 280L);
        } else {
            tallyOriginListResultsAndFinish();
        }
    }

    private static void tallyOriginListResultsAndFinish() {
        int n = queue != null ? queue.size() : 0;
        toggledCount = 0;
        alreadyOnCount = 0;
        skippedCount = 0;
        for (int i = 0; i < n; i++) {
            boolean tog = appAnyToggled != null && i < appAnyToggled.length && appAnyToggled[i];
            boolean ver = appAnyVerified != null && i < appAnyVerified.length && appAnyVerified[i];
            if (tog) toggledCount++;
            else if (ver) alreadyOnCount++;
            else skippedCount++;
        }
        finishBatch(false);
    }

    /** Pure-JVM search query cleaner for OriginOS BgStartUpManagerActivity / PurviewActivity VSearchView. */
    public static String normalizeSearchQuery(String appLabel) {
        if (appLabel == null) return "";
        return appLabel.replace('\u00A0', ' ').replace("\u200B", "").replaceAll("\\s+", " ").trim();
    }

    /** Pure-JVM normalized app row label helper (strips TalkBack status suffix & NBSP/ZWSP). */
    public static String normalizeAppRowLabel(CharSequence raw) {
        if (raw == null) return "";
        String s = raw.toString().replace('\u00A0', ' ').replace("\u200B", "").replaceAll("\\s+", " ").trim();
        s = stripTalkBackStateSuffix(s.toLowerCase(Locale.ROOT));
        return s.trim();
    }

    /** Pure-JVM exact app row label matcher for OriginOS Autostart & Associated Startup lists. */
    public static boolean matchesAppRowLabel(CharSequence nodeText, String targetLabel) {
        String normTarget = normalizeAppRowLabel(targetLabel);
        if (normTarget.isEmpty()) return false;
        String normNode = normalizeAppRowLabel(nodeText);
        if (normNode.isEmpty() || normNode.length() > 80) return false;
        return normNode.equals(normTarget);
    }

    /** Only identifies the actual search EditText / toolbar title leaf — NEVER a container wrapping results! */
    private static boolean isSearchEditOrTitleLeaf(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isEditable()) return true;
        CharSequence cls = node.getClassName();
        if (cls != null && cls.toString().contains("EditText")) return true;
        String vid = null;
        try { vid = node.getViewIdResourceName(); } catch (Throwable ignored) {}
        if (vid != null) {
            String low = vid.toLowerCase(Locale.ROOT);
            if (low.endsWith(":id/vigour_search_edit") || low.endsWith(":id/search_src_text")
                    || low.endsWith(":id/edit_query") || low.endsWith(":id/action_bar_title")
                    || low.endsWith(":id/vigour_search_text_switcher")) {
                return true;
            }
        }
        return false;
    }

    private static AccessibilityNodeInfo findSearchEditText(AccessibilityNodeInfo node) {
        if (node == null) return null;
        String vid = null;
        try { vid = node.getViewIdResourceName(); } catch (Throwable ignored) {}
        CharSequence cls = node.getClassName();
        String clsStr = cls != null ? cls.toString() : "";
        boolean isEditId = vid != null && (vid.endsWith(":id/vigour_search_edit")
                || vid.endsWith(":id/search_src_text") || vid.endsWith(":id/edit_query"));
        if (isEditId || node.isEditable() || clsStr.contains("EditText")) {
            return AccessibilityNodeInfo.obtain(node);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findSearchEditText(child);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo findSearchTriggerNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        String vid = null;
        try { vid = node.getViewIdResourceName(); } catch (Throwable ignored) {}
        if (vid != null) {
            String low = vid.toLowerCase(Locale.ROOT);
            if (low.endsWith(":id/vigour_search_content")
                    || low.endsWith(":id/vigour_search_edit")
                    || low.endsWith(":id/search_view")
                    || low.endsWith(":id/search_bar")
                    || low.endsWith(":id/ll_container_search")) {
                return AccessibilityNodeInfo.obtain(node);
            }
        }
        CharSequence txt = node.getText();
        CharSequence desc = node.getContentDescription();
        if (matchesSearchHintText(txt) || matchesSearchHintText(desc)) {
            return AccessibilityNodeInfo.obtain(node);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findSearchTriggerNode(child);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    private static boolean matchesSearchHintText(CharSequence cs) {
        if (cs == null) return false;
        String s = cs.toString().trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty() || s.length() > 90) return false;
        return s.contains("поиск") || s.contains("search") || s.contains("搜索");
    }

    private static String readSearchEditText(AccessibilityNodeInfo editNode) {
        if (editNode == null) return "";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && editNode.isShowingHintText()) {
            return "";
        }
        CharSequence t = editNode.getText();
        if (t == null) return "";
        String s = t.toString().trim();
        // Guard against ROMs that put hint text in getText() without setting isShowingHintText
        if (matchesSearchHintText(s) && s.length() > 14) {
            return "";
        }
        return s;
    }

    private static void collectMatchingAppLabelNodes(AccessibilityNodeInfo node, String normTarget,
                                                     List<AccessibilityNodeInfo> out) {
        if (node == null) return;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            collectMatchingAppLabelNodes(child, normTarget, out);
            child.recycle();
        }
        if (isSearchEditOrTitleLeaf(node)) {
            return;
        }
        CharSequence txt = node.getText();
        if (txt != null && normalizeAppRowLabel(txt).equals(normTarget)) {
            out.add(AccessibilityNodeInfo.obtain(node));
            return;
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null && normalizeAppRowLabel(desc).equals(normTarget)) {
            out.add(AccessibilityNodeInfo.obtain(node));
        }
    }

    private static boolean hasNoSearchResultView(AccessibilityNodeInfo node) {
        if (node == null) return false;
        String vid = null;
        try { vid = node.getViewIdResourceName(); } catch (Throwable ignored) {}
        if (vid != null && vid.endsWith(":id/defaultNoSearchView") && node.isVisibleToUser()) {
            return true;
        }
        CharSequence txt = node.getText();
        if (txt != null && node.isVisibleToUser()) {
            String low = txt.toString().trim().toLowerCase(Locale.ROOT);
            if (low.contains("ничего не найдено") || low.contains("нет результатов")
                    || low.contains("no results") || low.contains("无搜索结果") || low.contains("未找到")) {
                return true;
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean hit = hasNoSearchResultView(child);
            child.recycle();
            if (hit) return true;
        }
        return false;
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

            RowToggleTarget rowTarget = findRowToggleTarget(labelNode, screenW, screenH);
            Boolean isChecked = (rowTarget != null) ? readVerifiedRowCheckedState(rowTarget) : null;
            if (rowTarget == null || isChecked == null) {
                // FAIL-SAFE: Never trust Vivo's broken outer :id/content isChecked()==false without verified stateDescription or leaf Switch!
                if (sinceLaunch > 2500L) {
                    Log.w(TAG, "Skipping " + curTarget.pkg + ": no verified Autostart switch state (hasTarget="
                            + (rowTarget != null) + ", hasLeaf=" + (rowTarget != null && rowTarget.leafToggle != null)
                            + ", hasRow=" + (rowTarget != null && rowTarget.rowContentNode != null) + ")");
                    skippedCount++;
                    if (rowTarget != null) rowTarget.recycle();
                    recycleSafe(labelNode);
                    advanceToNext();
                } else {
                    if (rowTarget != null) rowTarget.recycle();
                    recycleSafe(labelNode);
                }
                return;
            }

            if (isChecked.booleanValue() == targetEnabledState) {
                Log.i(TAG, "Autostart verified for " + curTarget.pkg + " -> " + isChecked
                        + " (clicked=" + clickedCurrent + ", attempts=" + clickAttemptsCurrent + ")");
                rowTarget.recycle();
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
                AccessibilityNodeInfo boundsNode = rowTarget.primaryBoundsNode();
                if (boundsNode != null) boundsNode.getBoundsInScreen(tb);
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
                    rowTarget.recycle();
                    recycleSafe(labelNode);
                    return;
                }
                if (clickAttemptsCurrent == 0) {
                    if (lastSeenToggleBounds == null || !lastSeenToggleBounds.equals(tb)) {
                        lastSeenToggleBounds = new Rect(tb);
                        lastSeenToggleTimeMs = now;
                        rowTarget.recycle();
                        recycleSafe(labelNode);
                        return;
                    }
                    if ((now - lastSeenToggleTimeMs) < 120L) {
                        rowTarget.recycle();
                        recycleSafe(labelNode);
                        return;
                    }
                }

                boolean didClick = performToggleClickAttempt(service, rowTarget, labelNode, clickAttemptsCurrent, isColorOs, targetEnabledState);
                Log.i(TAG, "Autostart click attempt=" + clickAttemptsCurrent + " pkg=" + curTarget.pkg
                        + " cur=" + isChecked + " target=" + targetEnabledState
                        + " hasRow=" + (rowTarget.rowContentNode != null)
                        + " hasLeaf=" + (rowTarget.leafToggle != null) + " ok=" + didClick);
                clickAttemptsCurrent++;
                clickedAtElapsedMs = now;
                if (didClick) {
                    clickedCurrent = true;
                }
            }

            rowTarget.recycle();
            recycleSafe(labelNode);
        } catch (Throwable t) {
            Log.w(TAG, "inspectWindow error", t);
        } finally {
            recycleSafe(root);
        }
    }

    /**
     * Escalating 4-step toggle activation strategy:
     * - On OriginOS 6/7 (SoftPermissionDetailActivity -> VListContent :id/content + VLoadingMoveBoolButton):
     *   0) Direct Accessibility ACTION_CLICK on VListContent (:id/content), which invokes Vivo's official
     *      c4.g() accessibility delegate -> VLoadingMoveBoolButton.performClick() + e4.J() state update
     *      with ZERO gesture coordinate drift and WITHOUT requiring TalkBack!
     *   1) Direct gesture tap on verified leaf Switch center (or right-side switch track inside rowContent)
     *   2) Direct ACTION_CLICK on leaf Switch (c5.m.performClick()) or clickable ancestor
     *   3) Short smooth swipe across Switch track (left->right to enable, right->left to disable)
     * - On ColorOS: ACTION_CLICK on leaf Switch first, escalating to gesture tap, clickable ancestor, and swipe.
     */
    private static boolean performToggleClickAttempt(AccessibilityService service,
                                                     RowToggleTarget target,
                                                     AccessibilityNodeInfo labelNode,
                                                     int attemptIdx,
                                                     boolean colorOs,
                                                     boolean enableTarget) {
        if (target == null) return false;
        AccessibilityNodeInfo leaf = target.leafToggle;
        AccessibilityNodeInfo row = target.rowContentNode;
        if (!colorOs) {
            if (attemptIdx == 0) {
                // OriginOS official VListContent c4.g() path -> directly invokes VLoadingMoveBoolButton.performClick()
                if (row != null && row.isClickable() && row.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true;
                }
                if (leaf != null && tapNodeByGesture(service, leaf, 75L)) return true;
                return clickToggleOrAncestor(leaf, labelNode);
            } else if (attemptIdx == 1) {
                if (leaf != null && tapNodeByGesture(service, leaf, 80L)) return true;
                if (row != null && tapRowSwitchRegionByGesture(service, row, 80L)) return true;
                return clickToggleOrAncestor(leaf, labelNode);
            } else if (attemptIdx == 2) {
                if (leaf != null && leaf.isClickable() && leaf.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true;
                }
                if (row != null && row.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true;
                }
                return leaf != null ? tapNodeByGesture(service, leaf, 90L)
                        : tapRowSwitchRegionByGesture(service, row, 90L);
            } else {
                if (leaf != null && swipeToggleByGesture(service, leaf, enableTarget)) return true;
                if (leaf != null && tapNodeByGesture(service, leaf, 100L)) return true;
                return row != null && tapRowSwitchRegionByGesture(service, row, 100L);
            }
        } else {
            if (attemptIdx == 0) {
                if (leaf != null && leaf.isClickable() && leaf.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                if (row != null && row.isClickable() && row.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                return tapNodeByGesture(service, target.primaryBoundsNode(), 75L);
            } else if (attemptIdx == 1) {
                if (leaf != null && tapNodeByGesture(service, leaf, 85L)) return true;
                return clickToggleOrAncestor(leaf, labelNode);
            } else if (attemptIdx == 2) {
                if (clickToggleOrAncestor(leaf, labelNode)) return true;
                return tapNodeByGesture(service, labelNode, 80L);
            } else {
                return (leaf != null && swipeToggleByGesture(service, leaf, enableTarget))
                        || tapNodeByGesture(service, target.primaryBoundsNode(), 100L);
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
        RowToggleTarget assocTarget = (assocLabel != null)
                ? findRowToggleTarget(assocLabel, screenW, screenH)
                : null;
        Boolean assocChecked = (assocTarget != null) ? readVerifiedRowCheckedState(assocTarget) : null;

        if (assocTarget != null && assocChecked != null && assocChecked.booleanValue() == targetEnabledState) {
            Log.i(TAG, "Associated startup verified for " + currentPkgSafe() + " -> " + assocChecked
                    + " (clicked=" + clickedAssociatedCurrent + ", attempts=" + assocClickAttemptsCurrent + ")");
            assocTarget.recycle();
            recycleSafe(assocLabel);
            finishCurrentTargetSuccess();
            return;
        }

        Rect tb = new Rect();
        boolean insideBounds = false;
        if (assocTarget != null && assocChecked != null) {
            AccessibilityNodeInfo bn = assocTarget.primaryBoundsNode();
            if (bn != null) {
                bn.getBoundsInScreen(tb);
                insideBounds = isInsideDisplayBounds(service, tb);
            }
        }

        // Wait for window slide-in AND any recent Associated Startup scroll animation to settle before deciding
        if (sinceLaunch < MIN_WINDOW_SETTLE_MS
                || (lastAssocScrollElapsedMs > 0L && (now - lastAssocScrollElapsedMs) < SCROLL_SETTLE_MS
                    && (assocLabel == null || !insideBounds))) {
            if (assocTarget != null) assocTarget.recycle();
            recycleSafe(assocLabel);
            return;
        }

        long elapsedForAssoc = (assocPhaseStartElapsedMs > 0L && clickedCurrent)
                ? (now - assocPhaseStartElapsedMs)
                : sinceLaunch;

        int action = decideAssociatedStartupAction(
                elapsedForAssoc, assocLabel != null, assocTarget != null && assocChecked != null, insideBounds, assocScrollCount);
        if (action == ASSOC_ACTION_WAIT) {
            if (assocTarget != null) assocTarget.recycle();
            recycleSafe(assocLabel);
            return;
        }
        if (action == ASSOC_ACTION_SCROLL) {
            if (assocTarget != null) assocTarget.recycle();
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
            if (assocTarget != null) assocTarget.recycle();
            recycleSafe(assocLabel);
            finishCurrentTargetSuccess();
            return;
        }

        if (assocClickAttemptsCurrent == 0) {
            if (lastSeenToggleBounds == null || !lastSeenToggleBounds.equals(tb)) {
                lastSeenToggleBounds = new Rect(tb);
                lastSeenToggleTimeMs = now;
                if (assocTarget != null) assocTarget.recycle();
                recycleSafe(assocLabel);
                return;
            }
            if ((now - lastSeenToggleTimeMs) < 100L) {
                if (assocTarget != null) assocTarget.recycle();
                recycleSafe(assocLabel);
                return;
            }
            boolean didClick = performToggleClickAttempt(service, assocTarget, assocLabel, 0, isColorOs, targetEnabledState);
            Log.i(TAG, "Associated click attempt=0 pkg=" + currentPkgSafe()
                    + " cur=" + assocChecked + " target=" + targetEnabledState + " ok=" + didClick);
            assocClickAttemptsCurrent = 1;
            clickedAssociatedAtElapsedMs = now;
            if (didClick) {
                clickedAssociatedCurrent = true;
            }
        } else if (assocClickAttemptsCurrent < MAX_CLICK_ATTEMPTS
                && (now - clickedAssociatedAtElapsedMs) >= CLICK_RETRY_INTERVAL_MS) {
            boolean didClick = performToggleClickAttempt(service, assocTarget, assocLabel,
                    assocClickAttemptsCurrent, isColorOs, targetEnabledState);
            Log.i(TAG, "Associated click attempt=" + assocClickAttemptsCurrent + " pkg=" + currentPkgSafe()
                    + " cur=" + assocChecked + " target=" + targetEnabledState + " ok=" + didClick);
            assocClickAttemptsCurrent++;
            clickedAssociatedAtElapsedMs = now;
            if (didClick) {
                clickedAssociatedCurrent = true;
            }
        } else if (assocClickAttemptsCurrent >= MAX_CLICK_ATTEMPTS
                && (now - clickedAssociatedAtElapsedMs) >= 950L) {
            // Don't block queue if ROM keeps Associated Startup locked for this app
            Log.w(TAG, "Associated startup stayed unchanged for " + currentPkgSafe() + " after " + assocClickAttemptsCurrent + " attempts");
            if (assocTarget != null) assocTarget.recycle();
            recycleSafe(assocLabel);
            finishCurrentTargetSuccess();
            return;
        }
        if (assocTarget != null) assocTarget.recycle();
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

    /**
     * Pure-JVM parser for OriginOS VListContent (:id/content) AccessibilityNodeInfo.getStateDescription().
     * In Vivo OriginOS 6/7 PermissionManager (e4.Q / e4.J / c4), VListContent NEVER calls info.setChecked()
     * (so isChecked() is ALWAYS false!), and instead publishes the EXACT live switch state via
     * setStateDescription(android.R.string.accessibility_shortcut_menu_item_status_on / _off).
     * Returns Boolean.TRUE, Boolean.FALSE, or null if unknown/unparseable (fail-safe).
     */
    public static Boolean parseSwitchStateDescription(CharSequence stateDesc, String sysOnText, String sysOffText) {
        if (stateDesc == null) return null;
        String s = stateDesc.toString().trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty() || s.length() > 36) return null;
        if (sysOnText != null && !sysOnText.trim().isEmpty() && s.equals(sysOnText.trim().toLowerCase(Locale.ROOT))) {
            return Boolean.TRUE;
        }
        if (sysOffText != null && !sysOffText.trim().isEmpty() && s.equals(sysOffText.trim().toLowerCase(Locale.ROOT))) {
            return Boolean.FALSE;
        }
        // Strip trailing punctuation (e.g. "Вкл." -> "вкл", "Выкл." -> "выкл")
        String clean = s.endsWith(".") ? s.substring(0, s.length() - 1).trim() : s;
        if (clean.equals("вкл") || clean.equals("включено") || clean.equals("включен") || clean.equals("включён")
                || clean.equals("разрешено") || clean.equals("увімк") || clean.equals("увімкнено")
                || clean.equals("on") || clean.equals("enabled") || clean.equals("checked") || clean.equals("active")
                || clean.equals("开启") || clean.equals("已开启") || clean.equals("打开") || clean.equals("已打开")
                || clean.equals("开") || clean.equals("ein") || clean.equals("activé") || clean.equals("activado")) {
            return Boolean.TRUE;
        }
        if (clean.equals("выкл") || clean.equals("выключено") || clean.equals("выключен")
                || clean.equals("отключено") || clean.equals("отключен") || clean.equals("отключён")
                || clean.equals("запрещено") || clean.equals("вимк") || clean.equals("вимкнено")
                || clean.equals("off") || clean.equals("disabled") || clean.equals("not checked")
                || clean.equals("unchecked") || clean.equals("inactive")
                || clean.equals("关闭") || clean.equals("已关闭") || clean.equals("关")
                || clean.equals("aus") || clean.equals("désactivé") || clean.equals("desactivado")) {
            return Boolean.FALSE;
        }
        return null;
    }

    /**
     * Pure-JVM verified checked-state resolver combining inner leaf Switch (c5.m) and outer
     * OriginOS VListContent (:id/content) stateDescription. Never trusts :id/content's broken isChecked()==false!
     */
    public static Boolean resolveVerifiedRowCheckedState(boolean hasLeaf, boolean leafChecked,
                                                         CharSequence leafStateDesc,
                                                         CharSequence rowStateDesc,
                                                         String sysOnText, String sysOffText) {
        if (hasLeaf) {
            Boolean leafState = parseSwitchStateDescription(leafStateDesc, sysOnText, sysOffText);
            return leafState != null ? leafState : Boolean.valueOf(leafChecked);
        }
        return parseSwitchStateDescription(rowStateDesc, sysOnText, sysOffText);
    }

    /**
     * Pure-JVM classifier identifying OriginOS VListContent (:id/content) single-row switch wrappers
     * (which carry the c4 AccessibilityDelegate with live stateDescription & ACTION_CLICK -> performClick()).
     */
    public static boolean isOriginOsSwitchRowNode(String viewId, String className, boolean checkable,
                                                  boolean hasParsedStateDesc, int rowHeightPx, int screenHeightPx) {
        int maxRowH = screenHeightPx > 0 ? Math.max(600, (screenHeightPx * 35) / 100) : 700;
        if (rowHeightPx <= 0 || rowHeightPx > maxRowH) return false;
        String id = viewId != null ? viewId.toLowerCase(Locale.ROOT) : "";
        String cls = className != null ? className : "";
        if (id.endsWith(":id/content") || id.endsWith(":id/item_content") || id.endsWith(":id/list_content")) {
            return hasParsedStateDesc || checkable || cls.contains("Switch");
        }
        return hasParsedStateDesc && (checkable || cls.contains("Switch"));
    }

    private static Boolean readVerifiedRowCheckedState(RowToggleTarget target) {
        if (target == null) return null;
        ensureSystemSwitchStateStrings();
        boolean hasLeaf = target.leafToggle != null;
        boolean leafChecked = hasLeaf && target.leafToggle.isChecked();
        CharSequence leafState = hasLeaf ? getStateDescriptionSafe(target.leafToggle) : null;
        CharSequence rowState = target.rowContentNode != null ? getStateDescriptionSafe(target.rowContentNode) : null;
        return resolveVerifiedRowCheckedState(hasLeaf, leafChecked, leafState, rowState,
                cachedSysStateOn, cachedSysStateOff);
    }

    private static RowToggleTarget findRowToggleTarget(AccessibilityNodeInfo labelNode, int screenW, int screenH) {
        if (labelNode == null) return null;
        AccessibilityNodeInfo leaf = findVerifiedToggleForRow(labelNode, screenW, screenH);
        AccessibilityNodeInfo rowContent = findOriginOsRowContentForLabel(labelNode, screenH);
        if (leaf == null && rowContent == null) return null;
        return new RowToggleTarget(leaf, rowContent);
    }

    private static AccessibilityNodeInfo findOriginOsRowContentForLabel(AccessibilityNodeInfo labelNode, int screenH) {
        if (labelNode == null) return null;
        ensureSystemSwitchStateStrings();
        AccessibilityNodeInfo cur = AccessibilityNodeInfo.obtain(labelNode);
        for (int depth = 0; depth < 6 && cur != null; depth++) {
            if (isListOrContainerClass(cur.getClassName())) {
                cur.recycle();
                return null;
            }
            String vid = null;
            try { vid = cur.getViewIdResourceName(); } catch (Throwable ignored) {}
            String cls = cur.getClassName() != null ? cur.getClassName().toString() : "";
            CharSequence sd = getStateDescriptionSafe(cur);
            boolean parsedState = parseSwitchStateDescription(sd, cachedSysStateOn, cachedSysStateOff) != null;
            Rect r = new Rect();
            cur.getBoundsInScreen(r);
            if (isOriginOsSwitchRowNode(vid, cls, cur.isCheckable(), parsedState, r.height(), screenH)) {
                return cur;
            }
            AccessibilityNodeInfo next = cur.getParent();
            cur.recycle();
            cur = next;
        }
        recycleSafe(cur);
        return null;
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
        for (int depth = 0; depth < 6 && scope != null; depth++) {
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

    private static boolean hasCheckableDescendant(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 8) return false;
        if (node.isCheckable()) return true;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean hit = hasCheckableDescendant(child, depth + 1);
            child.recycle();
            if (hit) return true;
        }
        return false;
    }

    private static boolean isPermissionListWindow(AccessibilityNodeInfo root) {
        if (root == null) return false;
        // OriginOS BgStartUpManagerActivity / PurviewActivity list windows always have the VSearchView bar
        AccessibilityNodeInfo se = findSearchEditText(root);
        if (se != null) {
            se.recycle();
            return true;
        }
        // Confirmation alert dialogs never contain a scrollable permission list or Switch widget.
        AccessibilityNodeInfo scr = findScrollable(root);
        boolean hasListOrSwitch = (scr != null);
        recycleSafe(scr);
        if (!hasListOrSwitch) {
            hasListOrSwitch = hasCheckableDescendant(root, 0);
        }
        if (!hasListOrSwitch) return false;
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
        CharSequence cls = node.getClassName();
        String clsStr = cls != null ? cls.toString() : "";
        if (clsStr.contains("RecyclerView") || clsStr.contains("ListView") || clsStr.contains("GridView")) {
            insideList = true;
        }
        boolean textMatched = matchesConfirmButtonText(node.getText(), targetEnabledState)
                || matchesConfirmButtonText(node.getContentDescription(), targetEnabledState);
        if (textMatched) {
            boolean isExplicitBtn = clsStr.contains("Button");
            if (isExplicitBtn || (!insideList && node.isClickable())) {
                return AccessibilityNodeInfo.obtain(node);
            }
            // OriginUI VDialog uses VButton (LinearLayout, clickable=true) wrapping an inner TextView (clickable=false)
            if (!insideList) {
                AccessibilityNodeInfo clickableAncestor = findClickableAncestor(node);
                if (clickableAncestor != null) {
                    return clickableAncestor;
                }
                return AccessibilityNodeInfo.obtain(node);
            }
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
        return bounds.left >= -8 && bounds.top >= 0
                && bounds.right <= (screenW + 8) && bounds.bottom <= screenH;
    }

    /** Fallback physical tap on the right-side Switch track inside an OriginOS VListContent row when leaf Switch is hidden. */
    private static boolean tapRowSwitchRegionByGesture(AccessibilityService service, AccessibilityNodeInfo rowNode, long durationMs) {
        if (service == null || rowNode == null) return false;
        Rect bounds = new Rect();
        rowNode.getBoundsInScreen(bounds);
        if (!isInsideDisplayBounds(service, bounds) || bounds.width() < 120) return false;
        float density = service.getResources().getDisplayMetrics().density;
        int insetPx = Math.max(48, Math.round(44f * (density > 0f ? density : 3f)));
        int tx = Math.max(bounds.left + 20, bounds.right - insetPx);
        int ty = bounds.centerY();
        if (tx <= 0 || ty <= 0) return false;
        try {
            Path path = new Path();
            path.moveTo(tx, ty);
            GestureDescription.StrokeDescription stroke =
                    new GestureDescription.StrokeDescription(path, 0L, Math.max(45L, durationMs));
            GestureDescription gesture = new GestureDescription.Builder()
                    .addStroke(stroke)
                    .build();
            return GestureCapability.available(service) && service.dispatchGesture(gesture, null, null);
        } catch (Throwable t) {
            Log.w(TAG, "tapRowSwitchRegionByGesture failed", t);
            return false;
        }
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
            return GestureCapability.available(service) && service.dispatchGesture(gesture, null, null);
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
            return GestureCapability.available(service) && service.dispatchGesture(gesture, null, null);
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
