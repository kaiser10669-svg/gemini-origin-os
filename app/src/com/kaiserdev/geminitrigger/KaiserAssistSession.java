package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.voice.VoiceInteractionSession;

/**
 * System VoiceInteractionSession invoked when "Gemini by kaiser" is chosen as
 * the device's default digital assistant app and the user long-presses the
 * bottom gesture pill or Home button.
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
        // Close our transparent session window immediately so screenshot / CTS captures the real app underneath
        hide();
        finish();
        if (!GeminiPowerService.isMasterEnabled(appCtx)) {
            return;
        }
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                GeminiPowerService.triggerCircleToSearchUnified(appCtx, "voice_interaction_service");
            }
        }, 60L);
    }
}
