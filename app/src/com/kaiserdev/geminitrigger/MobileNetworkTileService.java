package com.kaiserdev.geminitrigger;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings Tile: 1-tap jump straight into Android's MobileNetworkActivity
 * (3G / 4G / 5G network mode switcher), with Shizuku fallback if direct launch is restricted.
 */
public class MobileNetworkTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setLabel(L10n.tr("Сеть 3G / 4G"));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.setSubtitle(L10n.tr("Режим сети"));
            }
            try {
                tile.updateTile();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        GeminiPowerService.performHaptic(this);
        Intent intent = OriginOsTweaksEngine.buildMobileNetworkIntent();
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pi = PendingIntent.getActivity(
                        this,
                        7,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                );
                startActivityAndCollapse(pi);
            } else {
                startActivityAndCollapse(intent);
            }
        } catch (Throwable ignored) {
            OriginOsTweaksEngine.launchHiddenMenu(this, OriginOsTweaksEngine.MENU_MOBILE_NETWORK_3G_4G);
        }
    }
}
