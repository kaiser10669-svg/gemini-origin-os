package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.Locale;

/**
 * 1-Click BlueLM Copilot Power-Button Wake-up Enabler for Vivo smartphones with a physical
 * left action key (Vivo X300 Pro, X500 Pro Max, etc.) that do not expose the classic Power
 * Button menu in Settings.
 *
 * Automatically pauses KaiAssist's Copilot interception for 90 seconds so the app NEVER kicks
 * the user out of BlueAI / BlueLM Copilot, navigates:
 *   Settings -> BlueAI -> BlueLM Copilot -> Power button wake-up -> Using the power button
 * turns ON the toggle, verifies its checked state, and returns to KaiAssist.
 */
public final class BlueLmPowerWakeupEngine {

    private static final String TAG = "BlueLmWakeupAuto";
    private static final long TOTAL_TIMEOUT_MS = 18_000L;
    private static final long POLL_MS = 280L;
    private static final long CLICK_COOLDOWN_MS = 620L;
    private static final long PAUSE_COPILOT_DURATION_MS = 90_000L;

    public interface Callback {
        void onComplete(boolean enabled, String message);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean active = false;

    private static Context appCtx;
    private static Callback callback;
    private static long startElapsedMs = 0L;
    private static long lastActionMs = 0L;
    private static int scrollCount = 0;
    private static boolean clickedTargetToggle = false;
    private static int stepStage = 0; // 0=settings/blueai, 1=copilot, 2=power_wakeup, 3=using_power_btn

    private static final Runnable POLL = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            GeminiPowerService svc = GeminiPowerService.instance;
            if (svc == null) {
                finish(false, "Служба жестов не активна. Перехват на паузе 90 с — включите флажок вручную.");
                return;
            }
            if ((SystemClock.elapsedRealtime() - startElapsedMs) > TOTAL_TIMEOUT_MS) {
                finish(false, "Перехват BlueLM поставлен на паузу на 90 с — включите «Использовать кнопку питания» вручную.");
                return;
            }
            inspect(svc);
            if (active) {
                MAIN.postDelayed(this, POLL_MS);
            }
        }
    };

    private BlueLmPowerWakeupEngine() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void cancel() {
        if (active) {
            finish(false, "Автонастройка BlueLM отменена.");
        }
    }

    /**
     * Pauses Copilot interception for 90s and launches automatic navigation to
     * BlueAI -> BlueLM Copilot -> Power button wake-up -> Using the power button.
     */
    public static void startAutoEnable(Context context, Callback cb) {
        if (context == null) return;
        final Context ctx = context.getApplicationContext();
        GeminiPowerService.pauseCopilotInterceptTemporarily(PAUSE_COPILOT_DURATION_MS);
        boolean directFlagsSet = applySystemPowerWakeupFlags(ctx);

        if (GeminiPowerService.instance == null) {
            openBlueAiEntryScreen(ctx);
            String msg = directFlagsSet
                    ? "Системные флаги BlueLM включены! Проверьте флажок в BlueAI → BlueLM Copilot."
                    : "Перехват на паузе 90 с. Откройте BlueAI → BlueLM Copilot → Пробуждение кнопкой питания.";
            L10n.makeToast(ctx, msg, Toast.LENGTH_LONG).show();
            if (cb != null) MAIN.post(() -> cb.onComplete(directFlagsSet, msg));
            return;
        }

        MAIN.post(() -> {
            MAIN.removeCallbacks(POLL);
            appCtx = ctx;
            callback = cb;
            startElapsedMs = SystemClock.elapsedRealtime();
            lastActionMs = 0L;
            scrollCount = 0;
            clickedTargetToggle = false;
            stepStage = 0;
            active = true;
            GeminiPowerService.refreshAccessibilityProfileNow();

            L10n.makeToast(ctx, "Открываем BlueAI → BlueLM Copilot (перехват на паузе)...", Toast.LENGTH_SHORT).show();
            openBlueAiEntryScreen(ctx);
            MAIN.postDelayed(POLL, 520L);
        });
    }

    /**
     * Writes verified OriginOS 6/7 Secure & Global flags for power-button BlueLM Copilot wakeup
     * when WRITE_SECURE_SETTINGS or Shizuku is granted (instant zero-click fallback for X300 Pro / X500 Pro Max).
     */
    private static boolean applySystemPowerWakeupFlags(Context ctx) {
        boolean applied = false;
        try {
            if (ctx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Settings.Secure.putInt(ctx.getContentResolver(), "vivo_jovi_power_wakeup_switch", 1);
                Settings.Secure.putInt(ctx.getContentResolver(), "vivo.assistant.jovi.switch", 1);
                try {
                    Settings.Global.putInt(ctx.getContentResolver(), "power_button_long_press", 5);
                } catch (Throwable ignored) {
                }
                applied = true;
            }
        } catch (Throwable ignored) {
        }
        if (!applied && ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            final Context c = ctx.getApplicationContext();
            new Thread(() -> {
                ShizukuHelper.exec(c,
                        "settings put secure vivo_jovi_power_wakeup_switch 1; "
                                + "settings put secure vivo.assistant.jovi.switch 1; "
                                + "settings put global power_button_long_press 5");
            }).start();
            applied = true;
        }
        return applied;
    }

    private static void openBlueAiEntryScreen(Context ctx) {
        // 1) Verified OriginOS 7 direct BlueAI hub (first item is "BlueLM Copilot")
        String[][] directScreens = new String[][]{
                {"com.android.settings", "com.android.settings.Settings$JoviSettingsActivity"},
                {"com.vivo.ai.copilot", "com.vivo.ai.copilot.business.settings.activity.JoviSettingsActivity"},
                {"com.vivo.ai.copilot", "com.vivo.ai.copilot.business.settings.activity.SettingsActivity"},
                {"com.vivo.aiengine", "com.vivo.aiengine.settings.AiSettingsActivity"}
        };
        for (String[] pair : directScreens) {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName(pair[0], pair[1]));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                ctx.startActivity(i);
                return;
            } catch (Throwable ignored) {
            }
        }
        try {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    static void onAccessibilityEvent(AccessibilityService svc, AccessibilityEvent event, String pkg) {
        if (!active || svc == null) return;
        if (pkg != null && !pkg.isEmpty() && !isAllowedSettingsPkg(pkg)) {
            long sinceStart = SystemClock.elapsedRealtime() - startElapsedMs;
            if (sinceStart > 2000L && !pkg.contains("systemui")) {
                MAIN.post(() -> finish(false, "Перехват на паузе 90 с — можно завершить настройку BlueLM вручную."));
            }
            return;
        }
        MAIN.post(() -> {
            if (active && GeminiPowerService.instance != null) {
                inspect(GeminiPowerService.instance);
            }
        });
    }

    private static boolean isAllowedSettingsPkg(String pkg) {
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.equals("com.android.settings")
                || p.equals("com.vivo.ai.copilot")
                || p.equals("com.vivo.ai.base.copilot")
                || p.equals("com.vivo.agent")
                || p.equals("com.vivo.aiengine")
                || p.equals("com.vivo.bluelm")
                || p.equals("com.vivo.voicewakeup")
                || p.equals("com.kaiserdev.geminitrigger");
    }

    private static void inspect(AccessibilityService svc) {
        if (!active) return;
        long now = SystemClock.elapsedRealtime();
        if (lastActionMs != 0L && (now - lastActionMs) < CLICK_COOLDOWN_MS) {
            return;
        }
        AccessibilityNodeInfo root = null;
        try {
            root = svc.getRootInActiveWindow();
            if (root == null) return;
            CharSequence pCs = root.getPackageName();
            String pkg = pCs != null ? pCs.toString() : "";
            if (pkg.isEmpty() || pkg.equals("com.kaiserdev.geminitrigger") || !isAllowedSettingsPkg(pkg)) {
                return;
            }

            // Step 4 (Final target): "Using the Power button to wake up" / "Использовать кнопку питания" / "使用电源键"
            AccessibilityNodeInfo usingPowerNode = findNodeMatching(root, new String[]{
                    "using the power button to wake up",
                    "using the power button",
                    "use the power button",
                    "use power button",
                    "использовать кнопку питания",
                    "с помощью кнопки питания",
                    "нажатием кнопки питания",
                    "удержанием кнопки питания",
                    "使用电源键",
                    "长按电源键"
            }, new String[]{"default keyboard", "клавиатур", "выключ", "power off", "restart", "перезагруз"});

            if (usingPowerNode != null) {
                AccessibilityNodeInfo toggle = findToggleForRow(usingPowerNode);
                if (toggle != null) {
                    boolean checked = toggle.isChecked();
                    if (checked) {
                        recycleSafe(toggle);
                        recycleSafe(usingPowerNode);
                        finish(true, clickedTargetToggle
                                ? "Флажок «Using the Power button to wake up» в BlueLM Copilot включён!"
                                : "Флажок «Using the Power button to wake up» в BlueLM Copilot уже активен!");
                        return;
                    }
                    boolean clicked = clickRowOrToggle(svc, usingPowerNode, toggle);
                    recycleSafe(toggle);
                    recycleSafe(usingPowerNode);
                    if (clicked) {
                        clickedTargetToggle = true;
                        lastActionMs = now;
                        stepStage = 3;
                    }
                    return;
                }
                recycleSafe(usingPowerNode);
            }

            // Step 3: "Power button wake-up" / "Пробуждение кнопкой питания" / "电源键唤醒"
            AccessibilityNodeInfo powerWakeNode = findNodeMatching(root, new String[]{
                    "power button wake-up",
                    "power button wake up",
                    "power key wake",
                    "button wake-up",
                    "пробуждение кнопкой питания",
                    "активация кнопкой питания",
                    "пробуждение клавишей",
                    "пробуждение кнопкой",
                    "电源键唤醒",
                    "按键唤醒"
            }, null);
            if (powerWakeNode != null) {
                AccessibilityNodeInfo toggle = findToggleForRow(powerWakeNode);
                if (toggle != null) {
                    if (toggle.isChecked()) {
                        // Already ON, try entering row if it's a subpage, otherwise done
                        boolean opened = clickRowOrToggle(svc, powerWakeNode, null);
                        recycleSafe(toggle);
                        recycleSafe(powerWakeNode);
                        if (opened) {
                            lastActionMs = now;
                            stepStage = 2;
                        } else {
                            finish(true, "Пробуждение кнопкой питания в BlueLM уже включено!");
                        }
                        return;
                    }
                    boolean clicked = clickRowOrToggle(svc, powerWakeNode, toggle);
                    recycleSafe(toggle);
                    recycleSafe(powerWakeNode);
                    if (clicked) {
                        clickedTargetToggle = true;
                        lastActionMs = now;
                        stepStage = 2;
                    }
                    return;
                }
                boolean clicked = clickRowOrToggle(svc, powerWakeNode, null);
                recycleSafe(powerWakeNode);
                if (clicked) {
                    lastActionMs = now;
                    scrollCount = 0;
                    stepStage = 2;
                }
                return;
            }

            // Step 2: "BlueLM Copilot" / "Jovi" / "蓝心小V"
            AccessibilityNodeInfo copilotNode = findNodeMatching(root, new String[]{
                    "bluelm copilot",
                    "blue lm copilot",
                    "jovi voice",
                    "голос jovi",
                    "蓝心小v",
                    "小v"
            }, new String[]{"большие модели", "large model", "offline", "офлайн"});
            if (copilotNode != null && stepStage < 2) {
                boolean clicked = clickRowOrToggle(svc, copilotNode, null);
                recycleSafe(copilotNode);
                if (clicked) {
                    lastActionMs = now;
                    scrollCount = 0;
                    stepStage = 1;
                }
                return;
            }

            // Step 1: "BlueAI" / "BlueLM" / "Jovi" inside Android Settings
            AccessibilityNodeInfo blueAiNode = findNodeMatching(root, new String[]{
                    "blueai",
                    "blue ai",
                    "bluelm",
                    "blue lm",
                    "jovi",
                    "蓝心智能",
                    "蓝心"
            }, new String[]{"bluetooth", "blue light"});
            if (blueAiNode != null && stepStage == 0) {
                boolean clicked = clickRowOrToggle(svc, blueAiNode, null);
                recycleSafe(blueAiNode);
                if (clicked) {
                    lastActionMs = now;
                    scrollCount = 0;
                }
                return;
            }

            // Scroll forward up to 4 times to locate BlueAI / Power button wake-up
            if (scrollCount < 4) {
                AccessibilityNodeInfo scrollable = findScrollable(root);
                if (scrollable != null) {
                    scrollCount++;
                    lastActionMs = now;
                    scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                    scrollable.recycle();
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "inspect error", t);
        } finally {
            recycleSafe(root);
        }
    }

    private static void finish(final boolean ok, final String msg) {
        if (!active) return;
        active = false;
        GeminiPowerService.refreshAccessibilityProfileNow();
        MAIN.removeCallbacks(POLL);
        final Context ctx = appCtx;
        final Callback cb = callback;
        callback = null;

        if (ok) {
            // Re-arm normal Copilot interception after a short settle once the toggle is ON
            GeminiPowerService.pauseCopilotInterceptTemporarily(1800L);
            if (ctx != null) {
                try {
                    Intent back = new Intent(ctx, InfoActivity.class);
                    back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    ctx.startActivity(back);
                } catch (Throwable ignored) {
                }
            }
        }
        MAIN.postDelayed(() -> {
            if (ctx != null && msg != null && !msg.isEmpty()) {
                L10n.makeToast(ctx, msg, Toast.LENGTH_LONG).show();
            }
            if (cb != null) {
                cb.onComplete(ok, msg);
            }
        }, 250L);
    }

    private static boolean clickRowOrToggle(AccessibilityService svc, AccessibilityNodeInfo label, AccessibilityNodeInfo toggle) {
        if (toggle != null) {
            if (toggle.isClickable() && toggle.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true;
            }
            if (tapByGesture(svc, toggle)) {
                return true;
            }
        }
        AccessibilityNodeInfo row = findClickableAncestor(label);
        if (row != null) {
            boolean ok = row.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            row.recycle();
            if (ok) return true;
        }
        if (label.isClickable() && label.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true;
        }
        return tapByGesture(svc, label);
    }

    private static AccessibilityNodeInfo findNodeMatching(AccessibilityNodeInfo node, String[] needles, String[] excludes) {
        if (node == null) return null;
        if (matchesAny(node.getText(), needles, excludes) || matchesAny(node.getContentDescription(), needles, excludes)) {
            return AccessibilityNodeInfo.obtain(node);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findNodeMatching(child, needles, excludes);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    private static boolean matchesAny(CharSequence cs, String[] needles, String[] excludes) {
        if (cs == null) return false;
        String s = cs.toString().trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty() || s.length() > 72) return false;
        if (excludes != null) {
            for (String ex : excludes) {
                if (s.contains(ex)) return false;
            }
        }
        for (String n : needles) {
            if (s.contains(n)) return true;
        }
        return false;
    }

    private static AccessibilityNodeInfo findToggleForRow(AccessibilityNodeInfo label) {
        AccessibilityNodeInfo parent = label.getParent();
        for (int d = 0; d < 3 && parent != null; d++) {
            AccessibilityNodeInfo sw = findCheckableLeaf(parent);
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

    private static AccessibilityNodeInfo findCheckableLeaf(AccessibilityNodeInfo node) {
        if (node == null) return null;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findCheckableLeaf(child);
            child.recycle();
            if (found != null) return found;
        }
        CharSequence cls = node.getClassName();
        String clsStr = cls != null ? cls.toString() : "";
        if (node.isCheckable() || clsStr.contains("Switch") || clsStr.contains("CheckBox") || clsStr.contains("RadioButton")) {
            return AccessibilityNodeInfo.obtain(node);
        }
        return null;
    }

    private static AccessibilityNodeInfo findClickableAncestor(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo cur = node.getParent();
        for (int d = 0; d < 4 && cur != null; d++) {
            if (cur.isClickable()) return cur;
            AccessibilityNodeInfo next = cur.getParent();
            cur.recycle();
            cur = next;
        }
        recycleSafe(cur);
        return null;
    }

    private static AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isScrollable()) return AccessibilityNodeInfo.obtain(node);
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

    private static boolean tapByGesture(AccessibilityService svc, AccessibilityNodeInfo node) {
        if (node == null || !GestureCapability.available(svc)) return false;
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        if (r.isEmpty() || r.width() <= 0 || r.height() <= 0) return false;
        int cx = r.centerX();
        int cy = r.centerY();
        if (cx <= 0 || cy <= 0) return false;
        try {
            Path p = new Path();
            p.moveTo(cx, cy);
            GestureDescription g = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(p, 0L, 45L))
                    .build();
            return svc.dispatchGesture(g, null, null);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void recycleSafe(AccessibilityNodeInfo n) {
        if (n != null) {
            try { n.recycle(); } catch (Throwable ignored) {}
        }
    }
}
