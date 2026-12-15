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
final class AutoStartAutomationEngine {

    private static final String TAG = "AutoStartAuto";
    private static final long PER_APP_TIMEOUT_MS = 4500L;
    private static final long MIN_WINDOW_SETTLE_MS = 460L;
    private static final long VERIFY_DELAY_MS = 380L;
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

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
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
    private static int scrollCount = 0;
    private static boolean isColorOs = false;
    private static boolean targetEnabledState = true;
    private static String lastProcessedLabel = null;
    private static Rect lastSeenToggleBounds = null;
    private static long lastSeenToggleTimeMs = 0L;

    private static final Runnable POLL_RUNNABLE = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            GeminiPowerService svc = GeminiPowerService.instance;
            if (svc == null) {
                finishBatch(true);
                return;
            }
            long elapsed = SystemClock.elapsedRealtime() - currentStartElapsedMs;
            if (elapsed > PER_APP_TIMEOUT_MS) {
                Log.w(TAG, "Timeout for " + currentPkgSafe() + " (clicked=" + clickedCurrent + ")");
                skippedCount++;
                advanceToNext();
                return;
            }
            inspectWindow(svc);
            if (active) {
                MAIN.postDelayed(this, POLL_INTERVAL_MS);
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
            if (cb != null) MAIN.post(() -> cb.onComplete(0, 0, targets != null ? targets.size() : 0, false));
            return;
        }
        MAIN.post(() -> {
            MAIN.removeCallbacks(POLL_RUNNABLE);
            appCtx = context.getApplicationContext();
            queue = new ArrayList<>(targets);
            callback = cb;
            targetEnabledState = enableAutostart;
            currentIdx = 0;
            toggledCount = 0;
            alreadyOnCount = 0;
            skippedCount = 0;
            lastProcessedLabel = null;
            String drvId = OemDriverRegistry.getActiveDriver(appCtx).getDriverId();
            isColorOs = OemInterceptionDriver.DRIVER_COLOROS_OPLUS.equals(drvId);
            active = true;
            GeminiPowerService.refreshAccessibilityProfileNow();
            launchCurrentTarget();
        });
    }

    static void onAccessibilityEvent(AccessibilityService service, AccessibilityEvent event, String pkg) {
        if (!active || service == null) return;
        if (pkg != null && !pkg.isEmpty() && !isAllowedPackage(pkg)) {
            // If user explicitly navigated to launcher or another app after launch grace, abort safely
            long sinceStart = SystemClock.elapsedRealtime() - currentStartElapsedMs;
            if (sinceStart > 1400L && !pkg.contains("systemui")) {
                Log.i(TAG, "User navigated to " + pkg + ", cancelling autostart batch");
                MAIN.post(() -> finishBatch(true));
                return;
            }
            return;
        }
        MAIN.post(() -> {
            if (active && GeminiPowerService.instance != null) {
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
        scrollCount = 0;
        lastSeenToggleBounds = null;
        lastSeenToggleTimeMs = 0L;
        currentStartElapsedMs = SystemClock.elapsedRealtime();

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
        MAIN.removeCallbacks(POLL_RUNNABLE);
        MAIN.postDelayed(POLL_RUNNABLE, 480L);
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
        if (!active || queue == null || currentIdx >= queue.size()) return;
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
            if (!clickedCurrent && lastProcessedLabel != null
                    && !lastProcessedLabel.equalsIgnoreCase(curTarget.label)
                    && (SystemClock.elapsedRealtime() - currentStartElapsedMs) < 1400L) {
                if (windowContainsText(root, lastProcessedLabel) && !windowContainsText(root, curTarget.label)) {
                    return;
                }
            }

            // 1. If a confirmation dialog popped up after clicking, confirm it safely
            if (clickedCurrent) {
                AccessibilityNodeInfo confirmBtn = findConfirmButton(root);
                if (confirmBtn != null) {
                    confirmBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    confirmBtn.recycle();
                    clickedAtElapsedMs = SystemClock.elapsedRealtime();
                    return;
                }
            }

            // 2. Locate the "Autostart" ("Автозапуск") text node
            AccessibilityNodeInfo labelNode = findAutostartLabelNode(root);
            if (labelNode == null) {
                // Not visible yet — try scrolling down if we haven't clicked yet
                long elapsed = SystemClock.elapsedRealtime() - currentStartElapsedMs;
                if (!clickedCurrent && scrollCount < MAX_SCROLLS && elapsed > 650L) {
                    AccessibilityNodeInfo scrollable = findScrollable(root);
                    if (scrollable != null) {
                        scrollCount++;
                        scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                        scrollable.recycle();
                    }
                }
                return;
            }

            AccessibilityNodeInfo toggle = findToggleForRow(labelNode);
            AccessibilityNodeInfo clickableRow = findClickableAncestor(labelNode);

            boolean isChecked = false;
            boolean hasState = false;
            if (toggle != null) {
                isChecked = toggle.isChecked();
                hasState = true;
            } else if (clickableRow != null && clickableRow.isCheckable()) {
                isChecked = clickableRow.isChecked();
                hasState = true;
            }

            if (hasState && (isChecked == targetEnabledState)) {
                if (clickedCurrent) {
                    toggledCount++;
                } else {
                    alreadyOnCount++;
                }
                recycleSafe(toggle);
                recycleSafe(clickableRow);
                recycleSafe(labelNode);
                advanceToNext();
                return;
            }

            if (!clickedCurrent) {
                long now = SystemClock.elapsedRealtime();
                long sinceLaunch = now - currentStartElapsedMs;
                AccessibilityNodeInfo boundsTarget = toggle != null ? toggle : labelNode;
                Rect tb = new Rect();
                boundsTarget.getBoundsInScreen(tb);
                // Wait for the window slide-in transition to finish and the toggle coordinates to settle
                // completely inside the display viewport before reading or tapping.
                if (sinceLaunch < MIN_WINDOW_SETTLE_MS || !isInsideDisplayBounds(service, tb)) {
                    recycleSafe(toggle);
                    recycleSafe(clickableRow);
                    recycleSafe(labelNode);
                    return;
                }
                if (lastSeenToggleBounds == null || !lastSeenToggleBounds.equals(tb)) {
                    lastSeenToggleBounds = new Rect(tb);
                    lastSeenToggleTimeMs = now;
                    recycleSafe(toggle);
                    recycleSafe(clickableRow);
                    recycleSafe(labelNode);
                    return;
                }
                if ((now - lastSeenToggleTimeMs) < 80L) {
                    recycleSafe(toggle);
                    recycleSafe(clickableRow);
                    recycleSafe(labelNode);
                    return;
                }

                boolean didClick = false;
                if (toggle != null) {
                    if (toggle.isClickable()) {
                        didClick = toggle.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    }
                    // OriginOS 7 SoftPermissionDetailActivity marks the Switch non-clickable and ignores row ACTION_CLICK,
                    // so dispatch a direct gesture tap on the settled leaf Switch bounds when accessibility click cannot trigger it.
                    if (!didClick) {
                        didClick = tapNodeByGesture(service, toggle);
                    }
                }
                if (!didClick && clickableRow != null) {
                    didClick = clickableRow.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
                if (!didClick) {
                    didClick = labelNode.isClickable()
                            ? labelNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            : tapNodeByGesture(service, labelNode);
                }
                if (didClick) {
                    clickedCurrent = true;
                    clickedAtElapsedMs = SystemClock.elapsedRealtime();
                }
            } else {
                // Already clicked — give OEM 380ms to flip state or finish
                if ((SystemClock.elapsedRealtime() - clickedAtElapsedMs) >= VERIFY_DELAY_MS && !hasState) {
                    toggledCount++;
                    recycleSafe(toggle);
                    recycleSafe(clickableRow);
                    recycleSafe(labelNode);
                    advanceToNext();
                    return;
                }
            }

            recycleSafe(toggle);
            recycleSafe(clickableRow);
            recycleSafe(labelNode);
        } catch (Throwable t) {
            Log.w(TAG, "inspectWindow error", t);
        } finally {
            recycleSafe(root);
        }
    }

    private static void advanceToNext() {
        MAIN.removeCallbacks(POLL_RUNNABLE);
        if (queue != null && currentIdx >= 0 && currentIdx < queue.size()) {
            lastProcessedLabel = queue.get(currentIdx).label;
        }
        currentIdx++;
        if (queue == null || currentIdx >= queue.size()) {
            finishBatch(false);
            return;
        }
        MAIN.postDelayed(AutoStartAutomationEngine::launchCurrentTarget, 220L);
    }

    private static void finishBatch(boolean cancelled) {
        if (!active) return;
        active = false;
        GeminiPowerService.refreshAccessibilityProfileNow();
        MAIN.removeCallbacks(POLL_RUNNABLE);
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
            MAIN.postDelayed(() -> cb.onComplete(t, a, s, cancelled), 260L);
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

    private static boolean matchesAutostartLabel(CharSequence cs) {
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

    private static AccessibilityNodeInfo findToggleForRow(AccessibilityNodeInfo labelNode) {
        AccessibilityNodeInfo parent = labelNode.getParent();
        for (int depth = 0; depth < 3 && parent != null; depth++) {
            AccessibilityNodeInfo sw = findCheckableDescendant(parent);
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

    private static AccessibilityNodeInfo findCheckableDescendant(AccessibilityNodeInfo node) {
        if (node == null) return null;
        // Leaf-first search: on OriginOS 7, VListContent wrapper reports Switch/checkable=true
        // with checked=false even when the real inner leaf Switch is checked=true!
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findCheckableDescendant(child);
            child.recycle();
            if (found != null) return found;
        }
        CharSequence cls = node.getClassName();
        String clsStr = cls != null ? cls.toString() : "";
        if (node.isCheckable() || clsStr.contains("Switch") || clsStr.contains("CheckBox")) {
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
