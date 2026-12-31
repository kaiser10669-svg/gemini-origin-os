package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.Toast;

/** One gesture, one system unlock prompt. No listener for a later unrelated unlock. */
public final class PowerUnlockActivity extends Activity {
    private static final long TIMEOUT_MS = 15_000L;
    private static final String POCKET = "pocket_card";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable prompt = this::requestUnlock;
    private boolean requested;
    private boolean done;

    static boolean fromPower(String source) {
        return "power_wallet".equals(source) || "power_direct_zero_flash".equals(source);
    }

    static boolean isWakeSource(String source) {
        return "hi_jovi_dsp".equals(source) || "custom_wakeword".equals(source);
    }

    static boolean isHoldOrWakeSource(String source) {
        return "power_hold".equals(source) || isWakeSource(source);
    }

    static boolean allowed(int action, String source) {
        if (action == GeminiPowerService.ACTION_GEMINI_LIVE) return GeminiLive.allowed(source);
        if ("power_hold".equals(source)) {
            return action == GeminiPowerService.ACTION_GOOGLE_VOICE || action == GeminiPowerService.ACTION_OPEN_APP
                    || action == GeminiPowerService.ACTION_GEMINI_MIC || action == GeminiPowerService.ACTION_GOOGLE_PANEL;
        }
        if (isWakeSource(source)) {
            return action == GeminiPowerService.ACTION_OPEN_APP;
        }
        return fromPower(source) && (action == GeminiPowerService.ACTION_CTS
                || action == GeminiPowerService.ACTION_OPEN_APP);
    }

    static boolean ready(Context c) {
        KeyguardManager km = c.getSystemService(KeyguardManager.class);
        PowerManager pm = c.getSystemService(PowerManager.class);
        return km != null && !km.isKeyguardLocked() && !km.isDeviceLocked()
                && pm != null && pm.isInteractive();
    }

    public static boolean deferIfLocked(Context c, int action, String source) {
        if (!allowed(action, source) || ready(c)) return false;
        boolean hold = isHoldOrWakeSource(source);
        Intent request = new Intent(c, PowerUnlockActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra("issued", SystemClock.elapsedRealtime())
                .putExtra("action", action).putExtra("source", source)
                .putExtra("target", GeminiPowerService.getPrefString(c, PowerAppPicker.targetKey(hold), ""));
        try {
            c.startActivity(request);
        } catch (RuntimeException blocked) {
            Toast.makeText(c, L10n.tr(action == GeminiPowerService.ACTION_GEMINI_LIVE
                    ? "Разблокируйте телефон и вызовите Gemini Live ещё раз"
                    : hold ? "Разблокируйте телефон и повторите удержание питания"
                    : "Разблокируйте телефон и повторите двойное нажатие"), Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    static void openPocket(Context c, int slot, String target) {
        Intent request = new Intent(c, PowerUnlockActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra("issued", SystemClock.elapsedRealtime())
                .putExtra("source", POCKET).putExtra("slot", slot).putExtra("target", target);
        if (!valid(c, request)) return;
        try {
            c.startActivity(request);
        } catch (RuntimeException blocked) {
            Toast.makeText(c, L10n.tr("Разблокируйте телефон и откройте Суперкарман снова"), Toast.LENGTH_SHORT).show();
        }
    }

    private static boolean valid(Context c, Intent i) {
        long age = SystemClock.elapsedRealtime() - i.getLongExtra("issued", -TIMEOUT_MS);
        int action = i.getIntExtra("action", -1);
        String source = i.getStringExtra("source");
        if (POCKET.equals(source)) {
            int slot = i.getIntExtra("slot", -1);
            if (slot < 0 || slot >= PocketShortcuts.KEYS.length) return false;
            android.content.SharedPreferences prefs = PocketShortcuts.prefs(c);
            PowerManager power = c.getSystemService(PowerManager.class);
            return PocketPolicy.validUnlock(age, TIMEOUT_MS,
                    GeminiPowerService.instance != null && GeminiPowerService.isMasterEnabled(c)
                            && !GeminiPowerService.isCurrentAppExcluded(),
                    prefs.getBoolean(PocketShortcuts.LOCK_CARDS, false), power != null && power.isInteractive(),
                    slot, i.getStringExtra("target"), prefs.getString(PocketShortcuts.KEYS[slot], ""));
        }
        if (action == GeminiPowerService.ACTION_GEMINI_LIVE) {
            return age >= 0L && age < TIMEOUT_MS && GeminiPowerService.instance != null
                    && GeminiPowerService.isMasterEnabled(c) && GeminiLive.selected(c, source)
                    && !GeminiPowerService.isCurrentAppExcluded();
        }
        boolean hold = isHoldOrWakeSource(source);
        String key = hold ? GeminiPowerService.PREF_POWER_HOLD_ACTION : GeminiPowerService.PREF_WALLET_ACTION;
        return age >= 0L && age < TIMEOUT_MS && allowed(action, source)
                && GeminiPowerService.isMasterEnabled(c)
                && (hold || GeminiPowerService.isPrefEnabled(c, GeminiPowerService.PREF_WALLET_CTS, true))
                && GeminiPowerService.getPrefInt(c, key, hold ? GeminiPowerService.ACTION_GEMINI
                        : GeminiPowerService.ACTION_CTS) == action
                && (action != GeminiPowerService.ACTION_OPEN_APP && action != GeminiPowerService.ACTION_GEMINI_MIC
                        || GeminiPowerService.getPrefString(c, PowerAppPicker.targetKey(hold), "")
                                .equals(i.getStringExtra("target")));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved != null || !valid(this, getIntent())) { close(); return; }
        TextView message = new TextView(this);
        message.setGravity(Gravity.CENTER);
        message.setTextSize(17);
        message.setTextColor(0xFFE5EDFF);
        message.setBackgroundColor(0xFF0B1018);
        message.setPadding(48, 0, 48, 0);
        int selected = getIntent().getIntExtra("action", -1);
        message.setText(L10n.tr(selected == GeminiPowerService.ACTION_GEMINI_LIVE
                ? "Разблокируйте телефон для запуска Gemini Live"
                : selected == GeminiPowerService.ACTION_CTS
                ? "Разблокируйте телефон для поиска по экрану" : "Разблокируйте телефон для запуска приложения"));
        setContentView(message);
        main.postDelayed(this::close, TIMEOUT_MS);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        main.removeCallbacks(prompt);
        // On wake the keyguard can cancel an immediate request as this window
        // becomes visible. Let that transition finish before showing the PIN UI.
        if (focused && !requested && !done) main.postDelayed(prompt, 300L);
    }

    private void requestUnlock() {
        if (requested || done || isFinishing() || !hasWindowFocus()) return;
        if (!valid(this, getIntent())) { close(); return; }
        requested = true;
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km == null) { close(); return; }
        if (!km.isKeyguardLocked() && !km.isDeviceLocked()) { afterUnlock(); return; }
        try {
            km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override public void onDismissSucceeded() { afterUnlock(); }
                @Override public void onDismissCancelled() { close(); }
                @Override public void onDismissError() { close(); }
            });
        } catch (RuntimeException e) { close(); }
    }

    private void afterUnlock() {
        if (done || isFinishing() || isDestroyed()) return;
        Intent i = getIntent();
        if (!valid(this, i)) { close(); return; }
        // Some ROMs update isDeviceLocked after their success callback.
        if (!ready(this)) { main.postDelayed(this::afterUnlock, 60L); return; }
        String source = i.getStringExtra("source");
        if (POCKET.equals(source)) {
            String pkg = i.getStringExtra("target");
            try {
                Intent launch = PocketShortcuts.resolveLaunchIntent(getPackageManager(), pkg);
                if (launch != null && launch.getComponent() != null
                        && pkg.equals(launch.getComponent().getPackageName()) && ready(this) && valid(this, i)) {
                    startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } else {
                    Toast.makeText(this, L10n.tr("Приложение недоступно"), Toast.LENGTH_SHORT).show();
                }
            } catch (RuntimeException unavailable) {
                Toast.makeText(this, L10n.tr("Не удалось открыть приложение"), Toast.LENGTH_SHORT).show();
            }
            close();
            return;
        }
        int action = i.getIntExtra("action", -1);
        if (action != GeminiPowerService.ACTION_CTS) {
            GeminiPowerService.executeConfiguredTriggerAction(this, action, source);
            close();
            return;
        }
        Context app = getApplicationContext();
        close();
        // Let the previous app regain focus before Google requests its screen context.
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (ready(app) && valid(app, i) && !GeminiPowerService.isCurrentAppExcluded()) {
                GeminiPowerService.triggerCircleToSearchUnified(app, source);
            }
        }, 280L);
    }

    @Override protected void onStop() {
        super.onStop();
        if (!done && (POCKET.equals(getIntent().getStringExtra("source"))
                || getIntent().getIntExtra("action", -1) == GeminiPowerService.ACTION_GEMINI_LIVE)) close();
    }

    private void close() {
        if (done) return;
        done = true;
        main.removeCallbacksAndMessages(null);
        finish();
        overridePendingTransition(0, 0);
    }

    @Override protected void onDestroy() {
        done = true;
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
