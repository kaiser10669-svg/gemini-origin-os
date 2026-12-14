package com.kaiserdev.geminitrigger;

import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/**
 * 6th Quick Settings Tile ("Кофеин"): 1-tap toggle keeping the screen awake for 30 minutes
 * and cleanly restoring the user's previous screen-off timeout when switched off.
 */
public class CaffeineTileService extends TileService {

    public static void requestSync(Context context) {
        if (context == null) {
            return;
        }
        try {
            TileService.requestListeningState(
                    context.getApplicationContext(),
                    new ComponentName(context.getApplicationContext(), CaffeineTileService.class)
            );
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        syncTileUi();
    }

    @Override
    public void onClick() {
        super.onClick();
        boolean ok = OriginOsTweaksEngine.toggleCaffeineMode(this);
        if (!ok) {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    L10n.makeToast(getApplicationContext(),
                            "Выдайте разрешение «Изменение системных настроек» или подключите Shizuku",
                            Toast.LENGTH_SHORT).show();
                }
            });
            return;
        }
        GeminiPowerService.performHaptic(this);
        syncTileUi();
    }

    private void syncTileUi() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        boolean active = OriginOsTweaksEngine.isCaffeineActive(this);
        tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(L10n.tr("Кофеин"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(L10n.tr(active ? "30 мин (вкл)" : "Экран штатно"));
        }
        try {
            tile.updateTile();
        } catch (Throwable ignored) {
        }
    }
}
