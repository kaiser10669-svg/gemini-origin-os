package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

public class ScreenSearchActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TriggerActivity.ensureSystemSettingsIfPermitted(this);
        boolean fromQsTile = getIntent() != null && getIntent().getBooleanExtra("from_qs_tile", false);
        long delayMs = fromQsTile ? 340L : 80L;

        finish();
        overridePendingTransition(0, 0);

        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                GeminiPowerService.triggerCircleToSearchUnified(
                        getApplicationContext(),
                        fromQsTile ? "qs_tile" : "shortcut"
                );
            }
        }, delayMs);
    }
}
