package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.voice.VoiceInteractionSession;

/**
 * System VoiceInteractionSession invoked when KaiAssist is chosen as the device's
 * default digital assistant app and the user long-presses the bottom gesture pill
 * or Home button. Respects the configured PREF_BOTTOM_PILL_ACTION.
 */
public class KaiserAssistSession extends VoiceInteractionSession {

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public KaiserAssistSession(Context context) {
        super(context);
    }

    @Override
    public void onShow(Bundle args, int showFlags) {
        super.onShow(args, showFlags);
        final Context appCtx = getContext().getApplicationContext();
        // Close our transparent session window immediately so CTS / screenshot captures the real app underneath
        hide();
        finish();
        if (!GeminiPowerService.isMasterEnabled(appCtx)) {
            return;
        }
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                int act = GeminiPowerService.getPrefInt(
                        appCtx, GeminiPowerService.PREF_BOTTOM_PILL_ACTION, GeminiPowerService.ACTION_CTS);
                if (act == GeminiPowerService.ACTION_CTS) {
                    GeminiPowerService.triggerCircleToSearchUnified(appCtx, "voice_interaction_service");
                } else {
                    GeminiPowerService.executeConfiguredTriggerAction(appCtx, act, "voice_interaction_service");
                }
            }
        }, 60L);
    }
}
