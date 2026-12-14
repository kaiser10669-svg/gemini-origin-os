package com.kaiserdev.geminitrigger;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.RemoteViews;

/**
 * Native Quiet Luxury Obsidian Glass 4x1 Desktop Widget for OriginOS & ColorOS.
 * Provides instant 1-tap Voice AI, Screen Search (CTS), AI Studio, and Master Switch toggle.
 */
public class KaiAssistWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_TOGGLE_MASTER = "com.kaiserdev.geminitrigger.WIDGET_TOGGLE_MASTER";
    public static final String ACTION_LAUNCH_VOICE = "com.kaiserdev.geminitrigger.WIDGET_LAUNCH_VOICE";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (context == null || appWidgetManager == null || appWidgetIds == null) {
            return;
        }
        for (int id : appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, id);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (context == null || intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (ACTION_TOGGLE_MASTER.equals(action)) {
            boolean next = !GeminiPowerService.isMasterEnabled(context);
            GeminiPowerService.setMasterEnabled(context, next);
            GeminiPowerService.performHaptic(context);
            MasterToggleTileService.requestSync(context);
            requestUpdate(context);
        } else if (ACTION_LAUNCH_VOICE.equals(action)) {
            GeminiPowerService.launchVoiceShortcut(context, "widget");
        }
    }

    public static void requestUpdate(Context context) {
        if (context == null) {
            return;
        }
        try {
            Context appCtx = context.getApplicationContext();
            AppWidgetManager mgr = AppWidgetManager.getInstance(appCtx);
            if (mgr == null) return;
            ComponentName cn = new ComponentName(appCtx, KaiAssistWidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids != null && ids.length > 0) {
                for (int id : ids) {
                    updateSingleWidget(appCtx, mgr, id);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void updateSingleWidget(Context ctx, AppWidgetManager mgr, int widgetId) {
        try {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_kaiassist_bar);
            boolean masterOn = GeminiPowerService.isMasterEnabled(ctx);
            boolean alive = GeminiPowerService.instance != null;
            boolean active = masterOn && alive;

            rv.setImageViewResource(R.id.w_status_dot,
                    active ? R.drawable.dot_widget_active : R.drawable.dot_widget_paused);
            rv.setTextViewText(R.id.w_status_text,
                    L10n.tr(!masterOn ? "Пауза" : (alive ? "Активен" : "Ожидание")));
            rv.setTextViewText(R.id.w_master_label, L10n.tr(masterOn ? "Пауза" : "Включить"));

            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                piFlags |= PendingIntent.FLAG_IMMUTABLE;
            }

            // Header tap -> open InfoActivity
            Intent openApp = new Intent(ctx, InfoActivity.class);
            openApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            rv.setOnClickPendingIntent(R.id.w_header_bar,
                    PendingIntent.getActivity(ctx, 41001, openApp, piFlags));

            // 1. Voice AI
            Intent voiceBr = new Intent(ctx, KaiAssistWidgetProvider.class);
            voiceBr.setAction(ACTION_LAUNCH_VOICE);
            rv.setOnClickPendingIntent(R.id.w_btn_voice,
                    PendingIntent.getBroadcast(ctx, 41002, voiceBr, piFlags));

            // 2. Screen Search (CTS)
            Intent ctsIn = new Intent(ctx, ScreenSearchActivity.class);
            ctsIn.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            rv.setOnClickPendingIntent(R.id.w_btn_search,
                    PendingIntent.getActivity(ctx, 41003, ctsIn, piFlags));

            // 3. AI Studio (in Lite -> Push & Permissions)
            Intent studioIn = BuildFlavor.IS_LITE
                    ? new Intent(ctx, PushPermissionsActivity.class)
                    : new Intent(ctx, AiEraserActivity.class);
            studioIn.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            rv.setOnClickPendingIntent(R.id.w_btn_studio,
                    PendingIntent.getActivity(ctx, 41004, studioIn, piFlags));

            // 4. Master Toggle
            Intent masterBr = new Intent(ctx, KaiAssistWidgetProvider.class);
            masterBr.setAction(ACTION_TOGGLE_MASTER);
            rv.setOnClickPendingIntent(R.id.w_btn_master,
                    PendingIntent.getBroadcast(ctx, 41005, masterBr, piFlags));

            mgr.updateAppWidget(widgetId, rv);
        } catch (Throwable ignored) {
        }
    }
}
