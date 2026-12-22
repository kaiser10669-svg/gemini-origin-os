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
 * 1-Tap Private DNS Quick Settings Tile (Auto <-> Last Selected System DoT / Yandex DNS).
 * Controls standard Android Settings.Global Private DNS without any built-in proxy or VPN.
 */
public class DnsToggleTileService extends TileService {

    public static void requestSync(Context context) {
        if (context == null) {
            return;
        }
        try {
            TileService.requestListeningState(
                    context.getApplicationContext(),
                    new ComponentName(context.getApplicationContext(), DnsToggleTileService.class)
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
        int target = OriginOsTweaksEngine.toggleSmartPrivateDns(this);
        if (target < 0) {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    L10n.makeToast(getApplicationContext(),
                            "Для смены DNS нужен Shizuku или WRITE_SECURE_SETTINGS",
                            Toast.LENGTH_SHORT).show();
                }
            });
            return;
        }
        GeminiPowerService.performHaptic(this);
        syncTileUiWithTarget(target);
    }

    private void syncTileUi() {
        syncTileUiWithTarget(OriginOsTweaksEngine.getCurrentPrivateDnsPreset(this));
    }

    private void syncTileUiWithTarget(int preset) {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        boolean isCustomOrPreset = (preset != OriginOsTweaksEngine.DNS_AUTO && preset != OriginOsTweaksEngine.DNS_OFF);
        tile.setState(isCustomOrPreset ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(L10n.tr("Частный DNS"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            String sub = (preset == OriginOsTweaksEngine.DNS_CUSTOM)
                    ? OriginOsTweaksEngine.getCurrentPrivateDnsLabel(this)
                    : OriginOsTweaksEngine.getPrivateDnsLabelForPreset(preset);
            tile.setSubtitle(L10n.tr(sub));
        }
        try {
            tile.updateTile();
        } catch (Throwable ignored) {
        }
    }
}
