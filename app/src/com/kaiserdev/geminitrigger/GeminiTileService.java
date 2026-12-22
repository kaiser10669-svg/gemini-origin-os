package com.kaiserdev.geminitrigger;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.TileService;

public class GeminiTileService extends TileService {

    @Override
    public void onClick() {
        super.onClick();
        if (GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_POWER_HOLD_ACTION,
                GeminiPowerService.ACTION_GEMINI) == GeminiPowerService.ACTION_CHATGPT
                && ChatGptLockedVoice.lockedOrScreenOff(this)) {
            GeminiPowerService.launchVoiceShortcut(this, "tile_voice");
            return;
        }
        Intent intent = new Intent(this, TriggerActivity.class);
        intent.putExtra("from_voice_tile", true);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (Build.VERSION.SDK_INT >= 34) {
            PendingIntent pi = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            startActivityAndCollapse(pi);
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
