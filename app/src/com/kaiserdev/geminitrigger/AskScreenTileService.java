package com.kaiserdev.geminitrigger;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.TileService;

/**
 * 5th Quick Settings Tile: collapses shade, captures a clean screenshot, and sends it straight to Gemini chat.
 */
public class AskScreenTileService extends TileService {

    @Override
    public void onClick() {
        super.onClick();
        Intent intent = new Intent(this, ScreenSearchActivity.class);
        intent.putExtra("from_qs_tile", true);
        intent.putExtra(ScreenSearchActivity.EXTRA_ASK_GEMINI_SCREEN, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (Build.VERSION.SDK_INT >= 34) {
            PendingIntent pi = PendingIntent.getActivity(
                    this,
                    2,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            startActivityAndCollapse(pi);
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
