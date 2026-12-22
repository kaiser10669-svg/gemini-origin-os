package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

/** Recheck the system grant, including after a cancelled or unsuccessful OEM settings visit. */
final class OverlayPermission {
    static final String TITLE = "Плавающие окна";
    static final String GRANT = "Выдать разрешение";

    private OverlayPermission() {}

    static boolean granted(Context context) {
        try {
            return Settings.canDrawOverlays(context);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    static String guidance(boolean originOs) {
        return originOs
                ? "Без этого разрешения после «Hi Jovi» на экране блокировки может остаться помощник vivo. В списке «Плавающие окна» (悬浮窗) включите KaiAssist."
                : "Без этого разрешения ассистент может не открыться на экране блокировки. Разрешите KaiAssist показ поверх других приложений.";
    }

    static void openSettings(Activity activity) {
        Uri app = Uri.fromParts("package", activity.getPackageName(), null);
        // Android may open the list instead of the app page, even with a package URI.
        if (open(activity, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app))) return;
        if (RomProfile.isOriginOs(activity) && open(activity,
                new Intent("com.iqoo.secure.FLOATWINDOWMANAGER").setPackage("com.vivo.permissionmanager"))) return;
        if (open(activity, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))) return;
        open(activity, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app));
        L10n.makeToast(activity, "В настройках найдите «Плавающие окна» или «Поверх других приложений» и выберите KaiAssist.",
                Toast.LENGTH_LONG).show();
    }

    private static boolean open(Activity activity, Intent intent) {
        try {
            activity.startActivity(intent);
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
