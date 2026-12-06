package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

public class ScreenSearchActivity extends Activity {

    public static final String EXTRA_ASK_GEMINI_SCREEN = "ask_gemini_screen";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TriggerActivity.ensureSystemSettingsIfPermitted(this);
        final boolean fromQsTile = getIntent() != null && getIntent().getBooleanExtra("from_qs_tile", false);
        final boolean askGeminiScreen = getIntent() != null && getIntent().getBooleanExtra(EXTRA_ASK_GEMINI_SCREEN, false);
        long delayMs = fromQsTile ? 360L : 80L;

        finish();
        overridePendingTransition(0, 0);

        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                TelemetryHelper.recordTriggerAsync(getApplicationContext());
                if (askGeminiScreen) {
                    GeminiPowerService.performHaptic(getApplicationContext());
                    GeminiPowerService.triggerGeminiScreenAsk(getApplicationContext());
                } else {
                    GeminiPowerService.triggerCircleToSearchUnified(
                            getApplicationContext(),
                            fromQsTile ? "qs_tile" : "shortcut"
                    );
                }
            }
        }, delayMs);
    }
}
