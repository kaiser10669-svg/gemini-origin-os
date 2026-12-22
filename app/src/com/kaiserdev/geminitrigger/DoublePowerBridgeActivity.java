package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.os.Bundle;

/**
 * Zero-Flash Direct Double-Power Bridge for Vivo OriginOS.
 *
 * OriginOS VivoInputPolicy.startVivoPay() dispatches an implicit Intent with action
 * "vivo.intent.action.NFC_BUS_SWINGSPLASH" (or "vivo.intent.action.NFC_BASEAPP_SWIPE_ACTIVITY").
 * When the user selects "Gemini · Circle to Search -> Всегда" once in Android's chooser,
 * double-pressing the Power button routes directly here with Theme.NoDisplay and isolated
 * taskAffinity — com.vivo.wallet NEVER starts (0 frames, 0 ms flash, 0 BACK events!).
 */
public final class DoublePowerBridgeActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Must finish immediately under Theme.NoDisplay so zero window draws or disturbs user's app!
        // Start a required system unlock while this shortcut is still in the foreground.
        try {
            GeminiPowerService.handleDirectDoublePowerBridge(this);
        } finally {
            finish();
        }
        try {
            overridePendingTransition(0, 0);
        } catch (Throwable ignored) {
        }
    }
}
