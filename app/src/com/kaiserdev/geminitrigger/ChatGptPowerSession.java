package com.kaiserdev.geminitrigger;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.voice.VoiceInteractionService;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;

/** Owns the temporary voice service selection only while ChatGPT's power-key panel is open. */
final class ChatGptPowerSession {
    private static final String TAG = "ChatGptPower";
    static final String PACKAGE = "com.openai.chatgpt";
    private static final String VIS = "voice_interaction_service";
    private static final long LAUNCH_TIMEOUT_MS = 2400L;
    private final GeminiPowerService host;
    private final Handler handler;
    private ComponentName target;
    private String previous;
    private long started;
    private int panelId = -1;
    private boolean missedWindow;

    ChatGptPowerSession(GeminiPowerService host, Handler handler) {
        this.host = host;
        this.handler = handler;
    }

    static void openApp(Context context) {
        ScreenCaptureShareHelper.launchExternalAssistantApp(context, new String[]{PACKAGE},
                Uri.parse("https://chatgpt.com/voice"), null, "ChatGPT не установлен");
    }

    boolean isActive() {
        return target != null;
    }

    static ComponentName resolveService(Context context) {
        Intent query = new Intent(VoiceInteractionService.SERVICE_INTERFACE).setPackage(PACKAGE);
        ResolveInfo result = context.getPackageManager().resolveService(query, 0);
        ServiceInfo service = result == null ? null : result.serviceInfo;
        if (service == null || !service.exported || !PACKAGE.equals(service.packageName)
                || !"android.permission.BIND_VOICE_INTERACTION".equals(service.permission)) {
            return null;
        }
        return new ComponentName(PACKAGE, service.name);
    }

    boolean tryShow() {
        if (host.isKeyguardLockedNow() || !host.isScreenInteractiveNow()) return false;
        if (isActive()) return true;
        try {
            ComponentName name = resolveService(host);
            if (name == null) return false;
            String current = Settings.Secure.getString(host.getContentResolver(), VIS);
            boolean change = !name.equals(current == null ? null : ComponentName.unflattenFromString(current));
            if (change && (!VoiceAssistInvoker.canTemporarilyReplaceGoogleService(current)
                    || host.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    != PackageManager.PERMISSION_GRANTED)) return false;

            target = name;
            previous = change ? current : null;
            if (change && !Settings.Secure.putString(host.getContentResolver(), VIS, name.flattenToString())) {
                finish();
                return false;
            }
            started = SystemClock.elapsedRealtime();
            handler.postDelayed(show, change ? 130L : 0L);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot select voice service", e);
            finish();
            return false;
        }
    }

    static boolean isChatGptService(Context context) {
        if (context == null) return false;
        String current = Settings.Secure.getString(context.getContentResolver(), VIS);
        return VoiceAssistInvoker.isChatGptVoiceInteractionValue(current);
    }

    private boolean stillRequested() {
        return host.isScreenInteractiveNow() && !host.isKeyguardLockedNow()
                && host.getPowerHoldAction() == GeminiPowerService.ACTION_CHATGPT
                && !GeminiPowerService.chatGptVoiceInApp(host);
    }

    private final Runnable show = new Runnable() {
        @Override public void run() {
            if (!isActive()) return;
            if (!stillRequested()) {
                finish();
                return;
            }
            if (!VoiceAssistInvoker.invokeChatGptVoice(host, target, false)) {
                finish();
                openApp(host);
                return;
            }
            handler.postDelayed(checkWindow, 300L);
        }
    };

    private final AttachmentWindow attachment = new AttachmentWindow();

    private void panelOpened(int id) {
        if (id < 0) return;
        panelId = id;
        missedWindow = false;
        attachment.clear();
    }

    void onWindowEvent(AccessibilityEvent event, String pkg) {
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (PACKAGE.equals(pkg) && event.getClassName() != null
                    && event.getClassName().toString().endsWith(".AssistantActivity")) {
                panelOpened(event.getWindowId());
            } else if (panelId >= 0) {
                attachment.keepSession(pkg, SystemClock.elapsedRealtime());
            }
        } else if (panelId >= 0 && event.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                && event.getWindowId() == panelId
                && (event.getWindowChanges() & AccessibilityEvent.WINDOWS_CHANGE_REMOVED) != 0) {
            // A picker can remove the overlay entirely, then give it a different window ID.
            handler.removeCallbacks(checkWindow);
            missedWindow = false;
            handler.postDelayed(checkWindow, 350L);
        }
    }

    // Permission prompts and the attachment picker may temporarily take focus.
    private boolean panelStillPresent() {
        List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
        if (windows == null) return false;
        boolean found = false;
        for (AccessibilityWindowInfo window : windows) {
            if (window == null) continue;
            if (window.getId() == panelId) found = true;
            window.recycle();
        }
        return found;
    }

    // Restoring Google's VIS while an Android picker is in front destroys AssistantActivity.
    // Only inspect the active package and window ID if the known overlay is absent.
    private final Runnable checkWindow = new Runnable() {
        @Override public void run() {
            if (!isActive()) return;
            if (panelId >= 0 && panelStillPresent()) {
                missedWindow = false;
                handler.postDelayed(this, 900L);
                return;
            }
            long now = SystemClock.elapsedRealtime();
            AccessibilityNodeInfo root = host.getRootInActiveWindowSafe();
            String pkg = null;
            int id = -1;
            if (root != null) {
                try {
                    pkg = String.valueOf(root.getPackageName());
                    id = root.getWindowId();
                } finally {
                    root.recycle();
                }
            }
            if (PACKAGE.equals(pkg) && id >= 0 && (panelId < 0 || attachment.awaitingReturn())) {
                panelOpened(id);
                handler.postDelayed(this, 900L);
            } else if (panelId >= 0 && attachment.keepSession(pkg, now)) {
                missedWindow = false;
                handler.postDelayed(this, 750L);
            } else if (panelId >= 0) {
                if (missedWindow) {
                    finish();
                    return;
                }
                missedWindow = true;
                handler.postDelayed(this, 260L);
            } else if (now - started > LAUNCH_TIMEOUT_MS) {
                finish();
                if (stillRequested()) openApp(host);
            } else {
                handler.postDelayed(this, 180L);
            }
        }
    };

    boolean finish() {
        if (!isActive()) return false;
        handler.removeCallbacks(show);
        handler.removeCallbacks(checkWindow);
        try {
            // Never undo a manual change made while this panel was open.
            if (previous != null && target.flattenToString().equals(
                    Settings.Secure.getString(host.getContentResolver(), VIS))) {
                return Settings.Secure.putString(host.getContentResolver(), VIS, previous);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot restore voice service", e);
        } finally {
            target = null;
            previous = null;
            panelId = -1;
            missedWindow = false;
            attachment.clear();
        }
        return false;
    }
}
