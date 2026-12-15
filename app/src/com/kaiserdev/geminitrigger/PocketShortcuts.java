package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.database.ContentObserver;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.util.List;

/** Only attach a shortcut while the stock SuperCard carousel is visible. */
final class PocketShortcuts implements SharedPreferences.OnSharedPreferenceChangeListener {
    static final String MIR = "ru.nspk.mirpay";
    static final String[] KEYS = {"pocket_pay", "pocket_memory", "pocket_id"};
    static final String[] NAMES = {"Pay", "Память", "Удостоверение / карты"};
    private static final String STATE = "super_card_expand_state";
    private static final String ID = "com.vivo.card:id/";
    private final GeminiPowerService service;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final WindowManager wm;
    private final Runnable scan = this::refresh;
    private final ContentObserver observer = new ContentObserver(main) {
        @Override public void onChange(boolean self) {
            try {
                if (Settings.Global.getInt(service.getContentResolver(), STATE, 0) == 1) schedule();
                else hide();
            } catch (RuntimeException e) { schedule(); }
        }
    };
    private View button;
    private boolean listening, configured;
    private int shown = -1;
    private String lastScan = "none";

    String summary() {
        return "configured=" + configured + " listening=" + listening
                + " visibleSlot=" + shown + " scan=" + lastScan;
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(GeminiPowerService.PREFS_NAME, Context.MODE_PRIVATE);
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
        configured = false;
        hide();
    }

    void hide() {
        main.removeCallbacksAndMessages(null);
        service.setPocketVisible(false);
        removeButton();
    }

    private void removeButton() {
        if (button != null) {
            try { wm.removeViewImmediate(button); } catch (RuntimeException ignored) {}
            button = null;
        }
        shown = -1;
    }

    void event(String pkg, int type) {
        if (!configured) return;
        if ("com.vivo.card".equals(pkg) || "com.vivo.upslide".equals(pkg)
                || pkg.startsWith("com.vivo.cardplugin.")) {
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    || type == AccessibilityEvent.TYPE_VIEW_SCROLLED
                    || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) schedule();
        } else if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && !service.getPackageName().equals(pkg)) hide();
    }

    private void schedule() {
        if (!service.pocketAvailable()) { lastScan = "inactive"; return; }
        service.setPocketVisible(true);
        main.removeCallbacks(scan);
        main.postDelayed(scan, 140);
        main.postDelayed(scan, 470);
        main.postDelayed(scan, 900);
    }

    private int slot(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 7) return -1;
        String id = node.getViewIdResourceName();
        if ((ID+"pay_click").equals(id) || (ID+"rcv_funs").equals(id)) return 0;
        if ("com.vivo.cardplugin.coupon".contentEquals(String.valueOf(node.getPackageName()))) return 2;
        if (id != null && (id.endsWith(":id/img_memory") || id.endsWith(":id/record_wave_layout")
                || id.endsWith(":id/card_mian_layout"))) return 1;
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
        lastScan = "outside";
        AccessibilityNodeInfo root = service.getRootInActiveWindowSafe();
        try {
            if (root != null && "com.vivo.card".contentEquals(String.valueOf(root.getPackageName()))) {
                List<AccessibilityNodeInfo> pages = root.findAccessibilityNodeInfosByViewId(ID + "cardPageContainer");
                try {
                    lastScan = "pages=" + pages.size();
                    Rect screen = wm.getCurrentWindowMetrics().getBounds();
                    for (AccessibilityNodeInfo page : pages) {
                        Rect r = new Rect();
                        page.getBoundsInScreen(r);
                        if (!page.isVisibleToUser() || Math.abs(r.centerX() - screen.centerX()) > dp(5)
                                || r.width() < screen.width() / 2) continue;
                        int index = slot(page, 0);
                        lastScan = "slot=" + index;
                        if (index >= 0 && !prefs.getString(KEYS[index], "").isEmpty()) {
                            attach(index, root, r);
                        } else removeButton();
                        return;
                    }
                } finally { for (AccessibilityNodeInfo page : pages) page.recycle(); }
            }
        } catch (RuntimeException ignored) {
            lastScan = ignored.getClass().getSimpleName();
        } finally { if (root != null) root.recycle(); }
        removeButton();
        if (!main.hasCallbacks(scan)) service.setPocketVisible(false);
    }

    private int dp(int value) { return Math.round(service.getResources().getDisplayMetrics().density * value); }

    private void attach(int index, AccessibilityNodeInfo root, Rect r) {
        int width = r.width() - dp(44), height = dp(64), bottom = r.bottom - r.left - dp(24);
        if (index == 0) {
            // The first pass can see the carousel before the payment grid has
            // finished binding. Match the stock grid again after the transition.
            height = dp(162);
            bottom = r.bottom - r.left - dp(16);
            List<AccessibilityNodeInfo> controls = root.findAccessibilityNodeInfosByViewId(ID+"rcv_funs");
            for (AccessibilityNodeInfo control : controls) {
                Rect buttons = new Rect();
                control.getBoundsInScreen(buttons);
                if (buttons.width() > dp(100) && buttons.height() >= dp(46) && r.contains(buttons)) {
                    width = buttons.width();
                    height = buttons.height();
                    bottom = buttons.bottom;
                }
                control.recycle();
            }
        }
        if (shown == index && button != null) {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) button.getLayoutParams();
            if (lp.width != width || lp.height != height || lp.y != bottom - height) {
                lp.width = width;
                lp.height = height;
                lp.y = bottom - height;
                wm.updateViewLayout(button,lp);
            }
            return;
        }
        removeButton();
        String pkg = prefs.getString(KEYS[index], "");
        Intent launch = service.getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) { lastScan = "no launcher"; return; }
        android.content.pm.ActivityInfo app = launch.resolveActivityInfo(service.getPackageManager(), 0);
        CharSequence name = app.loadLabel(service.getPackageManager());
        TextView view = new TextView(service);
        view.setText(name);
        if (index == 0 && height >= dp(105)) {
            android.graphics.drawable.Drawable icon = app.loadIcon(service.getPackageManager());
            icon.setBounds(0,0,dp(48),dp(48));
            view.setCompoundDrawables(null,icon,null,null);
            view.setCompoundDrawablePadding(dp(9));
            view.setPadding(dp(8),dp(34),dp(8),dp(34));
        }
        view.setMaxLines(2);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(20);
        view.setTextColor(Color.WHITE);
        view.setTypeface(AppTypography.bold(service));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff124844,0xff0d2438});
        bg.setCornerRadius(dp(20));
        view.setBackground(bg);
        view.setOnClickListener(v -> {
            if (!service.pocketAvailable()) { hide(); return; }
            refresh();
            if (shown != index || button != v) return;
            hide();
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            try {
                service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException err) {
                Toast.makeText(service, "Приложение недоступно", Toast.LENGTH_SHORT).show();
            }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.setFitInsetsTypes(0);
        lp.y = bottom - height;
        lp.setTitle("KaiAssist Pocket " + index);
        wm.addView(view, lp);
        shown = index;
        button = view;
    }
}
