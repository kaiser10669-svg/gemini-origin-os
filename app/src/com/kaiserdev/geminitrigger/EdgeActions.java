package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.accessibilityservice.AccessibilityService;
import static com.kaiserdev.geminitrigger.GeminiPowerService.*;
import static com.kaiserdev.geminitrigger.EdgeVolumeGesture.*;

/** Separate preferences for each gesture. Old volume modes supply the defaults only. */
final class EdgeActions {
    static final int OFF = -1, HOME = 100, BACK = 101, RECENTS = 102, SETTINGS = 103;
    static final int[] GESTURES = {TAP, HOLD, UP, DOWN};
    static final int[] OPTIONS = {OFF, ACTION_VOLUME_PANEL, ACTION_VOLUME_UP, ACTION_VOLUME_DOWN,
            ACTION_OPEN_APP, HOME, BACK, RECENTS, ACTION_NOTIFICATIONS, SETTINGS,
            ACTION_CTS, ACTION_SCREEN_TRANSLATE, ACTION_GEMINI, ACTION_CHATGPT, ACTION_PERPLEXITY,
            ACTION_ALICE, ACTION_ASK_GEMINI_SCREEN, ACTION_FLASHLIGHT, ACTION_OPEN_CAMERA,
            ACTION_SCREENSHOT, ACTION_TOGGLE_RINGER, ACTION_SPLIT_SCREEN, ACTION_LOCK_SCREEN,
            ACTION_CLEAR_CLIPBOARD};

    static String key(int kind) { return "pref_edge_action_" + kind; }
    static String target(int kind) { return "pref_edge_app_" + kind; }

    static int defaultAction(int mode, int kind) {
        return (legacyMask(mode) & (1 << kind)) != 0 ? ACTION_VOLUME_PANEL : OFF;
    }

    static int action(Context c, int kind) {
        int mode = getPrefInt(c, EdgeVolumeOverlay.MODE, BOTH);
        int action = getPrefInt(c, key(kind), defaultAction(mode, kind));
        for (int id : OPTIONS) if (action == id) return id;
        return OFF;
    }

    static int mask(Context c) {
        int mask = 0;
        for (int kind : GESTURES) if (action(c, kind) != OFF) mask |= 1 << kind;
        return mask;
    }

    static String title(int kind) {
        switch (kind) {
            case TAP: return L10n.tr("Касание");
            case HOLD: return L10n.tr("Удержание");
            case UP: return L10n.tr("Свайп вверх");
            default: return L10n.tr("Свайп вниз");
        }
    }

    static String name(int action) {
        switch (action) {
            case OFF: return L10n.tr("Не назначено");
            case HOME: return L10n.tr("Домой");
            case BACK: return L10n.tr("Назад");
            case RECENTS: return L10n.tr("Недавние приложения");
            case SETTINGS: return L10n.tr("Быстрые настройки");
            default: return L10n.tr(InfoModalsHelper.shortActionName(action));
        }
    }

    static void run(GeminiPowerService s, int kind, int action) {
        switch (action) {
            case OFF: return;
            case HOME: s.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME); return;
            case BACK: s.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); return;
            case RECENTS: s.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS); return;
            case SETTINGS: s.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); return;
            case ACTION_OPEN_APP: PowerAppPicker.launchEdge(s, target(kind)); return;
            default: s.executeEdgeAction(action);
        }
    }
}
