package com.kaiserdev.geminitrigger;

import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * 1-Click Master Switch Quick Settings Tile synchronized with InfoActivity & GeminiPowerService.
 * Lets users instantly pause/resume all interceptions, overlays, sensors & background workers
 * from any screen without revoking Accessibility permissions.
 */
public class MasterToggleTileService extends TileService {

    public static void requestSync(Context context) {
        if (context == null) {
            return;
        }
        try {
            TileService.requestListeningState(
                    context.getApplicationContext(),
                    new ComponentName(context.getApplicationContext(), MasterToggleTileService.class)
            );
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        if (GeminiPowerService.isMasterEnabled(this) && GeminiPowerService.instance == null) {
            TriggerActivity.healAccessibilityIfDeadAsync(this, false);
            KeepAliveShieldService.syncState(this);
        }
        syncTileUi();
    }

    @Override
    public void onClick() {
        super.onClick();
        boolean current = GeminiPowerService.isMasterEnabled(this);
        boolean next = !current;
        GeminiPowerService.setMasterEnabled(this, next);
        if (next) {
            GeminiPowerService.performHaptic(this);
        }
        syncTileUi();
    }

    private void syncTileUi() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        boolean active = GeminiPowerService.isMasterEnabled(this);
        tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(L10n.tr(active ? "KaiAssist: Вкл" : "KaiAssist: Пауза"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(L10n.tr(active ? "Активно" : "Всё остановлено"));
        }
        try {
            tile.updateTile();
        } catch (Throwable ignored) {
        }
    }
}
