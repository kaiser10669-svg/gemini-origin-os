package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

public class ShareActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean shouldLaunchGemini = false;
        try {
            Intent intent = getIntent();
            String action = intent != null ? intent.getAction() : null;
            String type = intent != null ? intent.getType() : null;

            if (Intent.ACTION_SEND.equals(action) && type != null) {
                if (type.startsWith("image/")) {
                    Uri imageUri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                    if (imageUri != null) {
                        GeminiPowerService.performHaptic(this);
                        String mime = ("image/*".equals(type)) ? "image/jpeg" : type;

                        // 1. Primary: Send image directly to Gemini app (BardEntryPointActivity)
                        Intent bardIntent = new Intent(Intent.ACTION_SEND);
                        bardIntent.setType(mime);
                        bardIntent.putExtra(Intent.EXTRA_STREAM, imageUri);
                        bardIntent.setClipData(ClipData.newRawUri("image", imageUri));
                        bardIntent.setComponent(new ComponentName(
                                "com.google.android.apps.bard",
                                "com.google.android.apps.bard.shellapp.BardEntryPointActivity"
                        ));
                        bardIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                        try {
                            startActivity(bardIntent);
                        } catch (Throwable t) {
                            // 2. Fallback: Google Lens share entry point in Google App
                            Intent lensIntent = new Intent(Intent.ACTION_SEND);
                            lensIntent.setType(mime);
                            lensIntent.putExtra(Intent.EXTRA_STREAM, imageUri);
                            lensIntent.setClipData(ClipData.newRawUri("image", imageUri));
                            lensIntent.setComponent(new ComponentName(
                                    "com.google.android.googlequicksearchbox",
                                    "com.google.android.apps.search.lens.LensShareEntryPointActivity"
                            ));
                            lensIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                            try {
                                startActivity(lensIntent);
                            } catch (Throwable t2) {
                                Toast.makeText(this, "Установите приложение Google или Gemini для анализа фото", Toast.LENGTH_LONG).show();
                            }
                        }
                    }
                } else if (type.startsWith("text/")) {
                    String sharedText = intent.getStringExtra(Intent.EXTRA_TEXT);
                    if (sharedText != null && !sharedText.isEmpty()) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("Gemini Query", sharedText));
                        }
                        Toast.makeText(this, "Текст скопирован для Gemini", Toast.LENGTH_SHORT).show();
                        GeminiPowerService.performHaptic(this);
                        shouldLaunchGemini = true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        finish();
        overridePendingTransition(0, 0);
        if (shouldLaunchGemini) {
            final Context appCtx = getApplicationContext();
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    TriggerActivity.launchGeminiOverlay(appCtx);
                }
            }, 60L);
        }
    }
}
