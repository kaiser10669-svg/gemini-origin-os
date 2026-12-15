package com.kaiserdev.geminitrigger;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/**
 * Unified Voice Activation Center for KaiAssist:
 *  1) Custom Offline Wake Word ("Привет Кай" or any phrase) powered by Silero VAD v5 +
 *     openWakeWord Mel + Google 96-dim Speech Embeddings on ONNX Runtime (4.4 MB total, 0 VPN).
 *  2) Vivo DSP "Hi Jovi" / "Xiao V" voice-wakeup interception (0% battery, works screen-off,
 *     never triggers Shutdown Power Menu, 90s-pause safe shortcut into Vivo VoiceWakeup settings).
 */
public final class WakeWordActivity extends Activity {

    private static final String TAG = "WakeWordActivity";
    private static final int REQ_RECORD_AUDIO = 4412;

    private static final int COL_BG = 0xFF070A12;
    private static final int COL_CARD = 0xFF111726;
    private static final int COL_CARD_ACTIVE = 0xFF182540;
    private static final int COL_WELL = 0xFF0C111E;
    private static final int COL_BORDER = 0x22FFFFFF;
    private static final int COL_BORDER_ON = 0x995B95FF;
    private static final int COL_INK = 0xFFF4F7FF;
    private static final int COL_SUB = 0xFFB0BDD6;
    private static final int COL_MUTED = 0xFF7F8FA9;
    private static final int COL_ACCENT = 0xFF5B95FF;
    private static final int COL_GREEN = 0xFF32D583;
    private static final int COL_AMBER = 0xFFF5A524;
    private static final int COL_CORAL = 0xFFFF6B7B;

    private static final String[] PRESET_PHRASES = new String[]{
            "Привет Кай", "Окей Джимини", "Джарвис", "Эй Кай"
    };

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int pendingActionAfterMicPerm = 0; // 1=enable, 2=enroll

    // Live UI refs
    private TextView statusBadge;
    private TextView liveTelemetryText;
    private View liveVadBarFill;
    private View liveMatchBarFill;
    private TextView falsePositiveBtn;
    private TextView modelsStatusText;
    private TextView modelsActionBtn;
    private ProgressBar modelsProgressBar;
    private TextView enrollStatusText;
    private TextView enrollBtn;
    private TextView phraseLabelView;
    private Switch customWakeSwitch;
    private Switch ecoModeSwitch;
    private Switch joviInterceptSwitch;
    private TextView joviDspStatusText;
    private LinearLayout phraseChipsRow;
    private LinearLayout modeChipsRow;
    private LinearLayout sensChipsRow;
    private LinearLayout actionChipsRow;
    private boolean suppressSwitchCallbacks = false;

    private final WakeWordService.LiveListener liveListener = new WakeWordService.LiveListener() {
        private long lastUiMs = 0L;

        @Override
        public void onTelemetry(final CustomWakeWordEngine.StreamTelemetry t, final String statusText) {
            long now = SystemClock.elapsedRealtime();
            if (!t.triggered && (now - lastUiMs) < 75L) return;
            lastUiMs = now;
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    updateLiveMeters(t, statusText);
                }
            });
        }
    };

    private final AiModelManager.DownloadCallback kwsDownloadCb = new AiModelManager.DownloadCallback() {
        @Override
        public void onProgress(final long done, final long total, final int speedKb, final String stage) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (modelsProgressBar != null) {
                        modelsProgressBar.setVisibility(View.VISIBLE);
                        int pct = total > 0 ? (int) Math.min(100L, (done * 100L) / total) : 0;
                        modelsProgressBar.setProgress(pct);
                    }
                    if (modelsStatusText != null) {
                        modelsStatusText.setText(stage + (speedKb > 0 ? " · " + speedKb + " КБ/с" : ""));
                    }
                }
            });
        }

        @Override
        public void onComplete(final boolean ok, final String message) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (modelsProgressBar != null) {
                        modelsProgressBar.setVisibility(View.GONE);
                    }
                    Toast.makeText(WakeWordActivity.this, message, Toast.LENGTH_SHORT).show();
                    refreshUiState();
                    if (ok && pendingActionAfterMicPerm == 2) {
                        pendingActionAfterMicPerm = 0;
                        startEnrollmentFlow();
                    }
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        try {
            Window w = getWindow();
            w.setStatusBarColor(COL_BG);
            w.setNavigationBarColor(COL_BG);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                w.setDecorFitsSystemWindows(true);
            }
        } catch (Throwable ignored) {
        }

        buildUi();
        refreshUiState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!BuildFlavor.IS_LITE) {
            WakeWordService.setLiveListener(liveListener);
            AiModelManager.addDownloadListener(kwsDownloadCb);
        }
        refreshUiState();
    }

    @Override
    protected void onPause() {
        if (!BuildFlavor.IS_LITE) {
            WakeWordService.setLiveListener(null);
            AiModelManager.removeDownloadListener(kwsDownloadCb);
        }
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            boolean granted = grantResults != null && grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            int action = pendingActionAfterMicPerm;
            pendingActionAfterMicPerm = 0;
            if (!granted) {
                Toast.makeText(this, "Для «Привет Кай» нужен доступ к микрофону", Toast.LENGTH_LONG).show();
                refreshUiState();
                return;
            }
            if (action == 2) {
                startEnrollmentFlow();
            } else if (action == 1) {
                toggleCustomWakeWord(true);
            }
            refreshUiState();
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundedBox(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COL_BG);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                    v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
                    return insets;
                }
            });
        }

        // Top bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(10));

        TextView backBtn = new TextView(this);
        backBtn.setText("‹");
        backBtn.setTextSize(24f);
        backBtn.setTextColor(COL_INK);
        backBtn.setGravity(Gravity.CENTER);
        backBtn.setBackground(roundedBox(COL_CARD, COL_BORDER, 20));
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        backBtn.setLayoutParams(backLp);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        header.addView(backBtn);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
        titleLp.leftMargin = dp(12);
        titleBox.setLayoutParams(titleLp);

        TextView title = new TextView(this);
        title.setText("Голосовая активация");
        title.setTextColor(COL_INK);
        title.setTextSize(20f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Умный гибрид: «Привет Кай» + DSP Hi Jovi");
        sub.setTextColor(COL_SUB);
        sub.setTextSize(12.5f);
        titleBox.addView(sub);
        header.addView(titleBox);

        statusBadge = new TextView(this);
        statusBadge.setText("Выключен");
        statusBadge.setTextSize(11.5f);
        statusBadge.setTypeface(Typeface.DEFAULT_BOLD);
        statusBadge.setTextColor(COL_SUB);
        statusBadge.setPadding(dp(10), dp(5), dp(10), dp(5));
        statusBadge.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
        header.addView(statusBadge);

        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(6), dp(16), dp(28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f));

        // ==================== CARD 1: CUSTOM OFFLINE WAKE WORD ("ПРИВЕТ КАЙ") ====================
        LinearLayout cardCustom = makeCard();
        content.addView(cardCustom);

        TextView c1Title = makeSectionTitle("⚡ Умный гибрид · «Привет Кай» (офлайн ONNX)");
        cardCustom.addView(c1Title);

        if (BuildFlavor.IS_LITE) {
            TextView liteNote = makeBodyText(
                    "Офлайн-детектор «Привет Кай» (Умный гибрид) использует встроенный ONNX Runtime и доступен в полной версии KaiAssist Full. В Lite работает аппаратный перехват Hi Jovi / Xiao V ниже (0% батареи).");
            cardCustom.addView(liteNote);
        } else {
            TextView c1Desc = makeBodyText(
                    "Рекомендуемая связка: при включённом экране, на зарядке и в авто (Bluetooth) работает офлайн-фраза «Привет Кай» (4,4 МБ, без VPN, ~76 мс), а при выключенном экране микрофон спит на 0% — телефон страхует аппаратный DSP Hi Jovi.");
            cardCustom.addView(c1Desc);

            // Switch row
            LinearLayout swRow = new LinearLayout(this);
            swRow.setOrientation(LinearLayout.HORIZONTAL);
            swRow.setGravity(Gravity.CENTER_VERTICAL);
            swRow.setPadding(dp(12), dp(10), dp(12), dp(10));
            swRow.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
            LinearLayout.LayoutParams swRowLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            swRowLp.topMargin = dp(12);
            swRow.setLayoutParams(swRowLp);

            LinearLayout swTexts = new LinearLayout(this);
            swTexts.setOrientation(LinearLayout.VERTICAL);
            swTexts.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
            TextView swT = new TextView(this);
            swT.setText("Включить «Привет Кай» / Умный гибрид");
            swT.setTextColor(COL_INK);
            swT.setTextSize(15f);
            swT.setTypeface(Typeface.DEFAULT_BOLD);
            swTexts.addView(swT);
            TextView swS = new TextView(this);
            swS.setText("Автопауза при звонках, Telegram и камере");
            swS.setTextColor(COL_MUTED);
            swS.setTextSize(12f);
            swTexts.addView(swS);
            swRow.addView(swTexts);

            customWakeSwitch = new Switch(this);
            customWakeSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                    if (suppressSwitchCallbacks) return;
                    toggleCustomWakeWord(isChecked);
                }
            });
            swRow.addView(customWakeSwitch);
            cardCustom.addView(swRow);

            // Eco Power-Saving Switch row
            LinearLayout ecoRow = new LinearLayout(this);
            ecoRow.setOrientation(LinearLayout.HORIZONTAL);
            ecoRow.setGravity(Gravity.CENTER_VERTICAL);
            ecoRow.setPadding(dp(12), dp(10), dp(12), dp(10));
            ecoRow.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
            LinearLayout.LayoutParams ecoRowLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            ecoRowLp.topMargin = dp(8);
            ecoRow.setLayoutParams(ecoRowLp);

            LinearLayout ecoTexts = new LinearLayout(this);
            ecoTexts.setOrientation(LinearLayout.VERTICAL);
            ecoTexts.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
            TextView ecoT = new TextView(this);
            ecoT.setText("🌿 Умное энергосбережение (Эко)");
            ecoT.setTextColor(COL_INK);
            ecoT.setTextSize(14f);
            ecoT.setTypeface(Typeface.DEFAULT_BOLD);
            ecoTexts.addView(ecoT);
            TextView ecoS = new TextView(this);
            ecoS.setText("8 кГц голосовой фильтр · 0 ONNX в тишине · батч 512 мс · 0% пауза на видео с динамика · автовыгрузка ONNX");
            ecoS.setTextColor(COL_MUTED);
            ecoS.setTextSize(11.5f);
            ecoTexts.addView(ecoS);
            ecoRow.addView(ecoTexts);

            ecoModeSwitch = new Switch(this);
            ecoModeSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                    if (suppressSwitchCallbacks) return;
                    GeminiPowerService.setPrefEnabled(WakeWordActivity.this,
                            GeminiPowerService.PREF_WAKE_WORD_ECO, isChecked);
                    WakeWordService.syncState(WakeWordActivity.this);
                    Toast.makeText(WakeWordActivity.this,
                            isChecked ? "Эко-режим включён (0 ONNX в тишине + датчики сна)"
                                    : "Эко-режим отключён (постоянный 32 мс поток)",
                            Toast.LENGTH_SHORT).show();
                    refreshUiState();
                }
            });
            ecoRow.addView(ecoModeSwitch);
            cardCustom.addView(ecoRow);

            // Live VAD + Match meter box
            LinearLayout meterBox = new LinearLayout(this);
            meterBox.setOrientation(LinearLayout.VERTICAL);
            meterBox.setPadding(dp(12), dp(10), dp(12), dp(10));
            meterBox.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            mLp.topMargin = dp(10);
            meterBox.setLayoutParams(mLp);

            liveTelemetryText = new TextView(this);
            liveTelemetryText.setText("Ожидание речи · скажите «Привет Кай» для проверки");
            liveTelemetryText.setTextColor(COL_SUB);
            liveTelemetryText.setTextSize(12f);
            meterBox.addView(liveTelemetryText);

            meterBox.addView(makeBarLabel("Голос (Silero VAD)"));
            FrameLayout vadTrack = makeMeterTrack();
            liveVadBarFill = makeMeterFill(COL_ACCENT);
            vadTrack.addView(liveVadBarFill);
            meterBox.addView(vadTrack);

            meterBox.addView(makeBarLabel("Совпадение с вашей фразой"));
            FrameLayout matchTrack = makeMeterTrack();
            liveMatchBarFill = makeMeterFill(COL_GREEN);
            matchTrack.addView(liveMatchBarFill);
            meterBox.addView(matchTrack);

            falsePositiveBtn = makeActionButton("🚫 Это было ложное — больше не реагировать", COL_CORAL);
            falsePositiveBtn.setVisibility(View.GONE);
            falsePositiveBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean saved = WakeWordService.markLastTriggerAsFalsePositive(WakeWordActivity.this);
                    Toast.makeText(WakeWordActivity.this,
                            saved ? "Запомнил ложное срабатывание — больше на это не отреагирует"
                                    : "Нет недавнего срабатывания для блокировки",
                            Toast.LENGTH_LONG).show();
                    refreshUiState();
                }
            });
            meterBox.addView(falsePositiveBtn);
            cardCustom.addView(meterBox);

            // Phrase picker (Free = "Привет Кай", Custom phrases = KaiAssist PRO)
            phraseLabelView = makeSmallLabel("Ключевая фраза («Привет Кай» — бесплатно · своя фраза — PRO):");
            cardCustom.addView(phraseLabelView);
            phraseChipsRow = makeChipFlowRow();
            cardCustom.addView(phraseChipsRow);

            // Step 1: ONNX Models (4.4 MB)
            LinearLayout modBox = new LinearLayout(this);
            modBox.setOrientation(LinearLayout.VERTICAL);
            modBox.setPadding(dp(12), dp(10), dp(12), dp(10));
            modBox.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
            LinearLayout.LayoutParams modLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            modLp.topMargin = dp(12);
            modBox.setLayoutParams(modLp);

            modelsStatusText = new TextView(this);
            modelsStatusText.setTextColor(COL_SUB);
            modelsStatusText.setTextSize(12.5f);
            modBox.addView(modelsStatusText);

            modelsProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            modelsProgressBar.setMax(100);
            modelsProgressBar.setVisibility(View.GONE);
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(MATCH_PARENT, dp(6));
            pbLp.topMargin = dp(8);
            modBox.addView(modelsProgressBar, pbLp);

            modelsActionBtn = makeActionButton("Скачать нейромодели (4,4 МБ)", COL_ACCENT);
            modelsActionBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (AiModelManager.isDownloading()) {
                        AiModelManager.cancelDownload();
                    } else {
                        AiModelManager.downloadKwsAsync(WakeWordActivity.this, kwsDownloadCb);
                    }
                }
            });
            modBox.addView(modelsActionBtn);
            cardCustom.addView(modBox);

            // Step 2: 3-Sample Voice Enrollment
            LinearLayout enrBox = new LinearLayout(this);
            enrBox.setOrientation(LinearLayout.VERTICAL);
            enrBox.setPadding(dp(12), dp(10), dp(12), dp(10));
            enrBox.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
            LinearLayout.LayoutParams enrLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            enrLp.topMargin = dp(10);
            enrBox.setLayoutParams(enrLp);

            enrollStatusText = new TextView(this);
            enrollStatusText.setTextColor(COL_SUB);
            enrollStatusText.setTextSize(12.5f);
            enrBox.addView(enrollStatusText);

            enrollBtn = makeActionButton("Записать голос «Привет Кай» (3 раза)", COL_GREEN);
            enrollBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    requestMicAndStartEnrollment();
                }
            });
            enrBox.addView(enrollBtn);
            cardCustom.addView(enrBox);

            // Power Mode chips
            cardCustom.addView(makeSmallLabel("Режим работы и батарея:"));
            modeChipsRow = makeChipFlowRow();
            cardCustom.addView(modeChipsRow);

            // Sensitivity chips
            cardCustom.addView(makeSmallLabel("Чувствительность:"));
            sensChipsRow = makeChipFlowRow();
            cardCustom.addView(sensChipsRow);

            // Trigger Action chips
            cardCustom.addView(makeSmallLabel("Что запускать при срабатывании (для обоих вариантов):"));
            actionChipsRow = makeChipFlowRow();
            cardCustom.addView(actionChipsRow);
        }

        // ==================== CARD 2: VIVO DSP "HI JOVI / XIAO V" INTERCEPTION ====================
        LinearLayout cardJovi = makeCard();
        LinearLayout.LayoutParams c2Lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        c2Lp.topMargin = dp(14);
        cardJovi.setLayoutParams(c2Lp);
        content.addView(cardJovi);

        cardJovi.addView(makeSectionTitle("⚡ Вариант 2 · Перехват Hi Jovi / Xiao V (DSP Vivo)"));
        cardJovi.addView(makeBodyText(
                "Аппаратный DSP-чип Qualcomm слушает «Hi, Jovi» или «Xiao V» с 0% расхода батареи и без зелёной точки микрофона (даже при выключенном экране). KaiAssist перехватывает BlueLM Copilot и сразу запускает Gemini / ChatGPT (без ложного меню выключения)."));

        joviDspStatusText = new TextView(this);
        joviDspStatusText.setTextColor(COL_ACCENT);
        joviDspStatusText.setTextSize(12.5f);
        joviDspStatusText.setPadding(dp(12), dp(8), dp(12), dp(8));
        joviDspStatusText.setBackground(roundedBox(COL_WELL, COL_BORDER, 12));
        LinearLayout.LayoutParams jstLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        jstLp.topMargin = dp(10);
        joviDspStatusText.setLayoutParams(jstLp);
        cardJovi.addView(joviDspStatusText);

        LinearLayout jSwRow = new LinearLayout(this);
        jSwRow.setOrientation(LinearLayout.HORIZONTAL);
        jSwRow.setGravity(Gravity.CENTER_VERTICAL);
        jSwRow.setPadding(dp(12), dp(10), dp(12), dp(10));
        jSwRow.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
        LinearLayout.LayoutParams jSwLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        jSwLp.topMargin = dp(10);
        jSwRow.setLayoutParams(jSwLp);

        LinearLayout jTexts = new LinearLayout(this);
        jTexts.setOrientation(LinearLayout.VERTICAL);
        jTexts.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        TextView jT = new TextView(this);
        jT.setText("Перехватывать Hi Jovi / Xiao V");
        jT.setTextColor(COL_INK);
        jT.setTextSize(15f);
        jT.setTypeface(Typeface.DEFAULT_BOLD);
        jTexts.addView(jT);
        TextView jS = new TextView(this);
        jS.setText("Запускать Gemini / ChatGPT вместо BlueLM");
        jS.setTextColor(COL_MUTED);
        jS.setTextSize(12f);
        jTexts.addView(jS);
        jSwRow.addView(jTexts);

        joviInterceptSwitch = new Switch(this);
        joviInterceptSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (suppressSwitchCallbacks) return;
                GeminiPowerService.setPrefEnabled(WakeWordActivity.this,
                        GeminiPowerService.PREF_JOVI_VOICE_INTERCEPT, isChecked);
                Toast.makeText(WakeWordActivity.this,
                        isChecked ? "Перехват Hi Jovi включён" : "Перехват Hi Jovi отключён",
                        Toast.LENGTH_SHORT).show();
            }
        });
        jSwRow.addView(joviInterceptSwitch);
        cardJovi.addView(jSwRow);

        TextView openVivoWakeBtn = makeActionButton("Настройки Hi Jovi / Xiao V (пауза перехвата 90 с)", COL_CARD_ACTIVE);
        openVivoWakeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openVivoVoiceWakeupSafe("vivo.intent.action.wakeup.WAKEUP_SETTINGS",
                        "com.vivo.voicewakeup.activities.WakeupSettingsActivity");
            }
        });
        cardJovi.addView(openVivoWakeBtn);

        TextView openVivoTrainBtn = makeActionButton("Выбрать фразу / переобучить голос Hi Jovi", COL_CARD_ACTIVE);
        openVivoTrainBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openVivoVoiceWakeupSafe("vivo.intent.action.wakeup.WAKEUP_WORD_CHOOSE",
                        "com.vivo.voicewakeup.activities.WakeupWordSelectActivity");
            }
        });
        cardJovi.addView(openVivoTrainBtn);

        L10n.attach(root);
        setContentView(root);
    }

    private LinearLayout makeCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        c.setBackground(roundedBox(COL_CARD, COL_BORDER, 18));
        return c;
    }

    private TextView makeSectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COL_INK);
        tv.setTextSize(16.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private TextView makeBodyText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COL_SUB);
        tv.setTextSize(12.5f);
        tv.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView makeSmallLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COL_MUTED);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView makeBarLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COL_MUTED);
        tv.setTextSize(11f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(6);
        lp.bottomMargin = dp(3);
        tv.setLayoutParams(lp);
        return tv;
    }

    private FrameLayout makeMeterTrack() {
        FrameLayout fl = new FrameLayout(this);
        fl.setBackground(roundedBox(0xFF1A2236, 0, 5));
        fl.setLayoutParams(new LinearLayout.LayoutParams(MATCH_PARENT, dp(8)));
        return fl;
    }

    private View makeMeterFill(int color) {
        View v = new View(this);
        v.setBackground(roundedBox(color, 0, 5));
        v.setLayoutParams(new FrameLayout.LayoutParams(dp(4), MATCH_PARENT));
        return v;
    }

    private LinearLayout makeChipFlowRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        return row;
    }

    private TextView makeActionButton(String text, int bgColor) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextColor(bgColor == COL_GREEN ? 0xFF06130C : COL_INK);
        btn.setTextSize(13.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(14), dp(11), dp(14), dp(11));
        btn.setBackground(roundedBox(bgColor, bgColor == COL_CARD_ACTIVE ? COL_BORDER_ON : 0, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(10);
        btn.setLayoutParams(lp);
        return btn;
    }

    private void populateWrappedChips(LinearLayout container, String[] labels, int selectedIdx,
            final ChipSelectListener listener) {
        container.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
                if (i > 0) rlp.topMargin = dp(6);
                container.addView(row, rlp);
            }
            final int idx = i;
            boolean sel = (i == selectedIdx);
            TextView chip = new TextView(this);
            chip.setText(labels[i]);
            chip.setTextSize(12.5f);
            chip.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            chip.setTextColor(sel ? COL_INK : COL_SUB);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(10), dp(9), dp(10), dp(9));
            chip.setBackground(roundedBox(sel ? COL_CARD_ACTIVE : COL_WELL,
                    sel ? COL_ACCENT : COL_BORDER, 11));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
            if (i % 2 == 1) clp.leftMargin = dp(6);
            chip.setLayoutParams(clp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    listener.onSelect(idx);
                }
            });
            row.addView(chip);
        }
    }

    private interface ChipSelectListener {
        void onSelect(int idx);
    }

    private void refreshUiState() {
        suppressSwitchCallbacks = true;
        try {
            // Card 2: Vivo DSP live status
            boolean joviInt = GeminiPowerService.isPrefEnabled(this,
                    GeminiPowerService.PREF_JOVI_VOICE_INTERCEPT, true);
            if (joviInterceptSwitch != null) joviInterceptSwitch.setChecked(joviInt);

            if (joviDspStatusText != null) {
                int vwOn = 0;
                String vwWord = "Hi, Jovi";
                int trained = 0;
                try {
                    vwOn = Settings.System.getInt(getContentResolver(), "voicewakeup_switch", 0);
                    String w = Settings.System.getString(getContentResolver(), "display_wakeup_word");
                    if (w != null && !w.trim().isEmpty()) vwWord = w.trim();
                    trained = Settings.System.getInt(getContentResolver(),
                            "com_vivo_agent_wakeup_voiceprint_trained", 0);
                } catch (Throwable ignored) {
                }
                String dspTxt = (vwOn == 1 ? "● Аппаратный DSP Vivo: ВКЛ" : "○ Аппаратный DSP Vivo: выкл")
                        + " · Фраза: «" + vwWord + "»"
                        + (trained == 1 ? " · голос обучен" : "");
                joviDspStatusText.setText(dspTxt);
                joviDspStatusText.setTextColor(vwOn == 1 ? COL_GREEN : COL_AMBER);
            }

            if (BuildFlavor.IS_LITE) {
                if (statusBadge != null) {
                    statusBadge.setText(joviInt ? "DSP · Hi Jovi" : "Выключен");
                    statusBadge.setTextColor(joviInt ? COL_GREEN : COL_SUB);
                }
                return;
            }

            // Card 1: Custom offline wake word (Free = "Привет Кай", Custom = PRO)
            final boolean isPro = ProLicenseManager.isProActive(this);
            String savedPhrase = GeminiPowerService.getPrefString(this,
                    GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE);
            String phrase = WakeWordMatcher.resolveEffectivePhrase(savedPhrase, isPro);
            boolean kwsModelsReady = AiModelManager.isKwsReady(this);
            WakeWordMatcher.TemplateBundle bundle = CustomWakeWordEngine.loadSavedTemplates(this);
            boolean hasTemplates = bundle != null && !bundle.templates.isEmpty();
            boolean bundleAllowed = WakeWordMatcher.isBundleAllowed(bundle, isPro);
            boolean enabled = GeminiPowerService.isPrefEnabled(this,
                    GeminiPowerService.PREF_WAKE_WORD_ENABLED, false);
            boolean runningNow = WakeWordService.isRunning();

            if (customWakeSwitch != null) {
                customWakeSwitch.setChecked(enabled && kwsModelsReady && bundleAllowed);
            }
            if (ecoModeSwitch != null) {
                ecoModeSwitch.setChecked(GeminiPowerService.isPrefEnabled(this,
                        GeminiPowerService.PREF_WAKE_WORD_ECO, true));
            }
            if (phraseLabelView != null) {
                phraseLabelView.setText(isPro
                        ? "Ключевая фраза (PRO активен · доступна любая своя фраза):"
                        : "Ключевая фраза («Привет Кай» — бесплатно · своя фраза — PRO):");
            }

            if (statusBadge != null) {
                if (runningNow) {
                    statusBadge.setText("● Активен");
                    statusBadge.setTextColor(COL_GREEN);
                } else if (enabled) {
                    statusBadge.setText("Готов");
                    statusBadge.setTextColor(COL_AMBER);
                } else {
                    statusBadge.setText("Выключен");
                    statusBadge.setTextColor(COL_SUB);
                }
            }

            if (modelsStatusText != null && modelsActionBtn != null) {
                if (kwsModelsReady) {
                    modelsStatusText.setText("✓ Шаг 1 · Нейромодели готовы (4,4 МБ · Silero VAD + Google 96d)");
                    modelsStatusText.setTextColor(COL_GREEN);
                    modelsActionBtn.setVisibility(View.GONE);
                } else {
                    long missMb = Math.max(1L, AiModelManager.getMissingKwsBytes(this) / (1024L * 1024L));
                    modelsStatusText.setText("Шаг 1 · Нужны 3 лёгкие нейромодели (~" + missMb + " МБ, один раз, офлайн)");
                    modelsStatusText.setTextColor(COL_AMBER);
                    modelsActionBtn.setVisibility(View.VISIBLE);
                    modelsActionBtn.setText(AiModelManager.isDownloading()
                            ? "Отменить загрузку"
                            : "Скачать нейромодели (4,4 МБ)");
                }
            }

            if (enrollStatusText != null && enrollBtn != null) {
                if (hasTemplates && bundleAllowed) {
                    int pct = Math.round(bundle.consistency * 100f);
                    int negCount = bundle.hardNegatives != null ? bundle.hardNegatives.size() : 0;
                    String negTag = negCount > 0 ? (" · анти-ложных: " + negCount) : "";
                    enrollStatusText.setText(String.format(Locale.US,
                            "✓ Шаг 2 · Голос записан для «%s» (%d образца · точность %d%%%s)",
                            bundle.phrase, bundle.templates.size(), pct, negTag));
                    enrollStatusText.setTextColor(COL_GREEN);
                    enrollBtn.setText("Перезаписать голос для «" + phrase + "» (3 раза)");
                } else if (hasTemplates && !bundleAllowed) {
                    enrollStatusText.setText("🔒 Записана своя фраза «" + bundle.phrase
                            + "» (требуется PRO) · либо перезапишите бесплатную «Привет Кай»");
                    enrollStatusText.setTextColor(COL_AMBER);
                    enrollBtn.setText("Записать бесплатную «Привет Кай» (3 раза)");
                } else {
                    enrollStatusText.setText("Шаг 2 · Запишите ваш голос (3 раза скажите «" + phrase + "»)");
                    enrollStatusText.setTextColor(COL_SUB);
                    enrollBtn.setText("Записать «" + phrase + "» (3 раза · ~6 сек)");
                }
            }

            // Phrase chips: "Привет Кай" is 100% Free; custom phrases unlock with KaiAssist PRO
            String[] pLabels = isPro
                    ? new String[]{PRESET_PHRASES[0], PRESET_PHRASES[1], PRESET_PHRASES[2], "✎ Своя фраза…"}
                    : new String[]{"✓ Привет Кай", "🔒 Окей Джимини · PRO", "🔒 Джарвис · PRO", "🔒 Своя фраза… · PRO"};
            int selPhrase = 0;
            if (isPro) {
                selPhrase = 3;
                for (int i = 0; i < 3; i++) {
                    if (PRESET_PHRASES[i].equalsIgnoreCase(phrase)) {
                        selPhrase = i;
                        break;
                    }
                }
                if (selPhrase == 3) {
                    pLabels[3] = "✎ " + phrase;
                }
            }
            populateWrappedChips(phraseChipsRow, pLabels, selPhrase, new ChipSelectListener() {
                @Override
                public void onSelect(int idx) {
                    if (idx == 0) {
                        GeminiPowerService.setPrefString(WakeWordActivity.this,
                                GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE);
                        WakeWordService.syncState(WakeWordActivity.this);
                        refreshUiState();
                        return;
                    }
                    if (!ProLicenseManager.isProActive(WakeWordActivity.this)) {
                        Toast.makeText(WakeWordActivity.this,
                                "Своя фраза доступна в PRO — фирменная «Привет Кай» бесплатна для всех!",
                                Toast.LENGTH_LONG).show();
                        ProLicenseDialogs.showProLicenseDialog(WakeWordActivity.this, new Runnable() {
                            @Override
                            public void run() {
                                WakeWordService.syncState(WakeWordActivity.this);
                                refreshUiState();
                            }
                        });
                        return;
                    }
                    if (idx < 3) {
                        GeminiPowerService.setPrefString(WakeWordActivity.this,
                                GeminiPowerService.PREF_WAKE_WORD_PHRASE, PRESET_PHRASES[idx]);
                        refreshUiState();
                    } else {
                        showCustomPhraseDialog();
                    }
                }
            });

            int mode = GeminiPowerService.getPrefInt(this,
                    GeminiPowerService.PREF_WAKE_WORD_MODE, WakeWordService.MODE_HYBRID_SMART);
            populateWrappedChips(modeChipsRow, new String[]{
                    "⚡ Умный гибрид (0% в сне)",
                    "Только экран (строго 0%)",
                    "24/7 + Эко-сон на столе",
                    "Тест сейчас"
            }, mode, new ChipSelectListener() {
                @Override
                public void onSelect(int idx) {
                    if (idx == 3) {
                        String curPhrase = WakeWordMatcher.resolveEffectivePhrase(
                                GeminiPowerService.getPrefString(WakeWordActivity.this,
                                        GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE),
                                ProLicenseManager.isProActive(WakeWordActivity.this));
                        Toast.makeText(WakeWordActivity.this,
                                "Просто скажите «" + curPhrase + "» — смотрите шкалу выше!",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    GeminiPowerService.setPrefInt(WakeWordActivity.this,
                            GeminiPowerService.PREF_WAKE_WORD_MODE, idx);
                    if (idx == WakeWordService.MODE_HYBRID_SMART) {
                        // Smart Hybrid pairs custom phrase (screen-on/charging/BT) with Hi Jovi DSP (screen-off)
                        GeminiPowerService.setPrefEnabled(WakeWordActivity.this,
                                GeminiPowerService.PREF_JOVI_VOICE_INTERCEPT, true);
                    }
                    WakeWordService.syncState(WakeWordActivity.this);
                    refreshUiState();
                }
            });

            int sens = GeminiPowerService.getPrefInt(this,
                    GeminiPowerService.PREF_WAKE_WORD_SENSITIVITY, WakeWordMatcher.SENSITIVITY_BALANCED);
            populateWrappedChips(sensChipsRow, new String[]{
                    "Строгая (мин. ложных)",
                    "Сбалансированная",
                    "Чувствительная",
                    "Сбросить образцы"
            }, sens, new ChipSelectListener() {
                @Override
                public void onSelect(int idx) {
                    if (idx == 3) {
                        CustomWakeWordEngine.getTemplatesFile(WakeWordActivity.this).delete();
                        GeminiPowerService.setPrefEnabled(WakeWordActivity.this,
                                GeminiPowerService.PREF_WAKE_WORD_ENABLED, false);
                        WakeWordService.stopServiceSafe(WakeWordActivity.this);
                        Toast.makeText(WakeWordActivity.this, "Образцы голоса удалены", Toast.LENGTH_SHORT).show();
                        refreshUiState();
                        return;
                    }
                    GeminiPowerService.setPrefInt(WakeWordActivity.this,
                            GeminiPowerService.PREF_WAKE_WORD_SENSITIVITY, idx);
                    WakeWordService.syncState(WakeWordActivity.this);
                    refreshUiState();
                }
            });

            int act = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_WAKE_WORD_ACTION, 0);
            int selAct = act == GeminiPowerService.ACTION_GEMINI ? 1
                    : (act == GeminiPowerService.ACTION_CHATGPT ? 2
                    : (act == GeminiPowerService.ACTION_ALICE ? 3 : 0));
            populateWrappedChips(actionChipsRow, new String[]{
                    "Как кнопка питания",
                    "Голосовой Gemini",
                    "Голосовой ChatGPT",
                    "Яндекс Алиса"
            }, selAct, new ChipSelectListener() {
                @Override
                public void onSelect(int idx) {
                    int val = idx == 1 ? GeminiPowerService.ACTION_GEMINI
                            : (idx == 2 ? GeminiPowerService.ACTION_CHATGPT
                            : (idx == 3 ? GeminiPowerService.ACTION_ALICE : 0));
                    GeminiPowerService.setPrefInt(WakeWordActivity.this,
                            GeminiPowerService.PREF_WAKE_WORD_ACTION, val);
                    refreshUiState();
                }
            });

            if (falsePositiveBtn != null) {
                falsePositiveBtn.setVisibility(WakeWordService.hasPendingFalsePositiveSample()
                        ? View.VISIBLE : View.GONE);
            }
            if (liveTelemetryText != null && !runningNow) {
                liveTelemetryText.setText(WakeWordService.getLastStatusText()
                        + (WakeWordService.getTriggerCount() > 0
                        ? " · срабатываний: " + WakeWordService.getTriggerCount() : ""));
            }
        } finally {
            suppressSwitchCallbacks = false;
        }
    }

    private void updateLiveMeters(CustomWakeWordEngine.StreamTelemetry t, String statusText) {
        if (statusBadge != null && WakeWordService.isRunning()) {
            statusBadge.setText(t.ecoSkippedOnnx ? "🌿 Эко · 0 ONNX/с" : "● Активен");
            statusBadge.setTextColor(COL_GREEN);
        }
        if (liveVadBarFill != null && liveVadBarFill.getParent() instanceof View) {
            int maxW = ((View) liveVadBarFill.getParent()).getWidth();
            if (maxW > 0) {
                ViewGroup.LayoutParams lp = liveVadBarFill.getLayoutParams();
                lp.width = Math.max(dp(4), Math.round(maxW * Math.max(0f, Math.min(1f, t.vadProb))));
                liveVadBarFill.setLayoutParams(lp);
            }
        }
        if (liveMatchBarFill != null && liveMatchBarFill.getParent() instanceof View) {
            int maxW = ((View) liveMatchBarFill.getParent()).getWidth();
            if (maxW > 0) {
                ViewGroup.LayoutParams lp = liveMatchBarFill.getLayoutParams();
                lp.width = Math.max(dp(4), Math.round(maxW * Math.max(0f, Math.min(1f, t.matchScore))));
                liveMatchBarFill.setLayoutParams(lp);
                liveMatchBarFill.setBackground(roundedBox(
                        t.matchScore >= t.threshold ? COL_GREEN
                                : (t.matchScore >= t.threshold - 0.10f ? COL_AMBER : COL_ACCENT),
                        0, 5));
            }
        }
        if (falsePositiveBtn != null) {
            falsePositiveBtn.setVisibility(WakeWordService.hasPendingFalsePositiveSample()
                    ? View.VISIBLE : View.GONE);
        }
        if (liveTelemetryText != null) {
            if (t.ecoSkippedOnnx) {
                String curPhrase = WakeWordMatcher.resolveEffectivePhrase(
                        GeminiPowerService.getPrefString(this,
                                GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE),
                        ProLicenseManager.isProActive(this));
                int batchMs = t.activeBatchMs > 0 ? t.activeBatchMs : 128;
                liveTelemetryText.setText(String.format(Locale.US,
                        "🌿 Эко-тишина · ONNX спит (%d вызов/с · %d мс батч) · скажите «%s»",
                        t.onnxCallsPerSec, batchMs, curPhrase));
            } else {
                String mediaTag = t.speakerMediaBoosted ? " · дин." : "";
                liveTelemetryText.setText(String.format(Locale.US,
                        "%s · речь %d%% · совпадение %d%% (порог %d%% · %d ONNX/с%s)",
                        t.triggered ? "✓ СРАБОТАЛО!" : (t.speechActive ? "🎙 Речь…" : statusText),
                        Math.round(t.vadProb * 100f),
                        Math.round(t.matchScore * 100f),
                        Math.round(t.threshold * 100f),
                        t.onnxCallsPerSec,
                        mediaTag));
            }
        }
    }

    private void toggleCustomWakeWord(boolean enable) {
        if (!enable) {
            GeminiPowerService.setPrefEnabled(this, GeminiPowerService.PREF_WAKE_WORD_ENABLED, false);
            WakeWordService.stopServiceSafe(this);
            refreshUiState();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingActionAfterMicPerm = 1;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
            return;
        }
        if (!AiModelManager.isKwsReady(this)) {
            Toast.makeText(this, "Сначала скачайте нейромодели (4,4 МБ)", Toast.LENGTH_SHORT).show();
            AiModelManager.downloadKwsAsync(this, kwsDownloadCb);
            refreshUiState();
            return;
        }
        WakeWordMatcher.TemplateBundle bundle = CustomWakeWordEngine.loadSavedTemplates(this);
        boolean isPro = ProLicenseManager.isProActive(this);
        if (!WakeWordMatcher.isBundleAllowed(bundle, isPro)) {
            if (bundle != null && !bundle.templates.isEmpty() && !isPro) {
                Toast.makeText(this,
                        "Своя фраза «" + bundle.phrase + "» требует PRO — запишите бесплатную «Привет Кай» или активируйте PRO",
                        Toast.LENGTH_LONG).show();
                ProLicenseDialogs.showProLicenseDialog(this, new Runnable() {
                    @Override
                    public void run() {
                        WakeWordService.syncState(WakeWordActivity.this);
                        refreshUiState();
                    }
                });
            } else {
                Toast.makeText(this, "Сначала запишите 3 образца фразы «Привет Кай»", Toast.LENGTH_SHORT).show();
                startEnrollmentFlow();
            }
            refreshUiState();
            return;
        }
        GeminiPowerService.setPrefEnabled(this, GeminiPowerService.PREF_WAKE_WORD_ENABLED, true);
        WakeWordService.syncState(this);
        refreshUiState();
    }

    private void requestMicAndStartEnrollment() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingActionAfterMicPerm = 2;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
            return;
        }
        if (!AiModelManager.isKwsReady(this)) {
            pendingActionAfterMicPerm = 2;
            Toast.makeText(this, "Загружаем 4,4 МБ нейромоделей перед записью…", Toast.LENGTH_SHORT).show();
            AiModelManager.downloadKwsAsync(this, kwsDownloadCb);
            return;
        }
        startEnrollmentFlow();
    }

    private void showCustomPhraseDialog() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        LinearLayout box = makeCard();
        box.setPadding(dp(18), dp(18), dp(18), dp(16));
        TextView t = makeSectionTitle("Своя фраза пробуждения");
        box.addView(t);
        box.addView(makeBodyText("Любая короткая фраза на русском или английском (2–4 слога, например «Привет Кай», «Окей Кай», «Эй Джарвис»):"));

        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setText(GeminiPowerService.getPrefString(this, GeminiPowerService.PREF_WAKE_WORD_PHRASE, "Привет Кай"));
        et.setTextColor(COL_INK);
        et.setHintTextColor(COL_MUTED);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        et.setBackground(roundedBox(COL_WELL, COL_BORDER_ON, 12));
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        etLp.topMargin = dp(12);
        box.addView(et, etLp);

        TextView save = makeActionButton("Сохранить фразу", COL_ACCENT);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String p = et.getText() != null ? et.getText().toString().trim() : "";
                if (p.length() < 2) {
                    Toast.makeText(WakeWordActivity.this, "Введите фразу", Toast.LENGTH_SHORT).show();
                    return;
                }
                GeminiPowerService.setPrefString(WakeWordActivity.this,
                        GeminiPowerService.PREF_WAKE_WORD_PHRASE, p);
                d.dismiss();
                refreshUiState();
            }
        });
        box.addView(save);

        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.90f), WRAP_CONTENT);
        }
        L10n.show(d);
    }

    /**
     * Interactive 3-sample voice enrollment with Silero VAD auto-endpointing,
     * neural 96-dim embedding extraction, and pairwise consistency validation.
     */
    private void startEnrollmentFlow() {
        final String phrase = WakeWordMatcher.resolveEffectivePhrase(
                GeminiPowerService.getPrefString(this,
                        GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE),
                ProLicenseManager.isProActive(this));
        WakeWordService.setEnrollmentPaused(this, true);

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(false);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        LinearLayout box = makeCard();
        box.setPadding(dp(20), dp(20), dp(20), dp(18));

        final TextView titleTv = makeSectionTitle("Запись фразы «" + phrase + "»");
        box.addView(titleTv);

        final TextView stepTv = new TextView(this);
        stepTv.setText("Попытка 1 из 3 · Подготовка нейросети…");
        stepTv.setTextColor(COL_ACCENT);
        stepTv.setTextSize(15f);
        stepTv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        slp.topMargin = dp(10);
        box.addView(stepTv, slp);

        final TextView hintTv = makeBodyText("Говорите обычным голосом в спокойной обстановке.");
        box.addView(hintTv);

        FrameLayout levelTrack = makeMeterTrack();
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH_PARENT, dp(10));
        tlp.topMargin = dp(14);
        levelTrack.setLayoutParams(tlp);
        final View levelFill = makeMeterFill(COL_GREEN);
        levelTrack.addView(levelFill);
        box.addView(levelTrack);

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        TextView cancelBtn = makeActionButton("Отмена", COL_CARD_ACTIVE);
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelled.set(true);
                dlg.dismiss();
                WakeWordService.setEnrollmentPaused(WakeWordActivity.this, false);
            }
        });
        box.addView(cancelBtn);

        dlg.setContentView(box);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.90f), WRAP_CONTENT);
        }
        L10n.show(dlg);

        new Thread(new Runnable() {
            @Override
            public void run() {
                CustomWakeWordEngine enrollEngine = new CustomWakeWordEngine();
                if (!enrollEngine.initialize(WakeWordActivity.this)) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            dlg.dismiss();
                            WakeWordService.setEnrollmentPaused(WakeWordActivity.this, false);
                            Toast.makeText(WakeWordActivity.this, "Ошибка загрузки ONNX моделей", Toast.LENGTH_LONG).show();
                        }
                    });
                    return;
                }

                List<float[][]> collected = new ArrayList<float[][]>(3);
                try {
                    int attempt = 0;
                    while (collected.size() < 3 && !cancelled.get() && attempt < 9) {
                        attempt++;
                        final int idx = collected.size() + 1;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                stepTv.setText("Попытка " + idx + " из 3 · Скажите «" + phrase + "»");
                                stepTv.setTextColor(COL_GREEN);
                                hintTv.setText("Слушаю микрофон — запись завершится сама, когда вы договорите.");
                            }
                        });

                        short[] clip = recordSingleUtterance(enrollEngine, cancelled, new LevelCallback() {
                            @Override
                            public void onLevel(final float vadProb, final boolean speaking) {
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (levelFill.getParent() instanceof View) {
                                            int w = ((View) levelFill.getParent()).getWidth();
                                            if (w > 0) {
                                                ViewGroup.LayoutParams lp = levelFill.getLayoutParams();
                                                lp.width = Math.max(dp(6), Math.round(w * Math.max(0.05f, Math.min(1f, vadProb))));
                                                levelFill.setLayoutParams(lp);
                                                levelFill.setBackground(roundedBox(speaking ? COL_GREEN : COL_ACCENT, 0, 5));
                                            }
                                        }
                                    }
                                });
                            }
                        });
                        if (cancelled.get()) break;

                        if (clip == null) {
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    stepTv.setText("Не расслышал — повторите попытку " + idx + " из 3");
                                    stepTv.setTextColor(COL_AMBER);
                                }
                            });
                            SystemClock.sleep(700L);
                            continue;
                        }

                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                stepTv.setText("Обработка образца " + idx + "/3…");
                                stepTv.setTextColor(COL_ACCENT);
                            }
                        });
                        float[][] emb = enrollEngine.extractEnrollmentTemplate(clip);
                        if (emb == null || emb.length < 2) {
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    stepTv.setText("Слишком коротко — скажите чётче «" + phrase + "»");
                                    stepTv.setTextColor(COL_AMBER);
                                }
                            });
                            SystemClock.sleep(750L);
                            continue;
                        }

                        // If already have sample(s), ensure new recording sounds like the same phrase
                        if (!collected.isEmpty()) {
                            float sim = WakeWordMatcher.scoreAlignedSlice(emb, 0, emb.length, collected.get(0)).fullScore;
                            if (sim < 0.50f) {
                                final int simPct = Math.round(sim * 100f);
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        stepTv.setText("Образец отличается (" + simPct + "%) — повторите " + idx + "/3");
                                        stepTv.setTextColor(COL_CORAL);
                                    }
                                });
                                SystemClock.sleep(900L);
                                continue;
                            }
                        }

                        collected.add(emb);
                        GeminiPowerService.performHaptic(WakeWordActivity.this);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                stepTv.setText("✓ Образец " + idx + " из 3 принят!");
                                stepTv.setTextColor(COL_GREEN);
                            }
                        });
                        SystemClock.sleep(550L);
                    }

                    if (!cancelled.get() && collected.size() == 3) {
                        final float consistency = WakeWordMatcher.computePairwiseConsistency(collected);
                        WakeWordMatcher.TemplateBundle bundle = new WakeWordMatcher.TemplateBundle(
                                phrase, collected, consistency, System.currentTimeMillis());
                        WakeWordMatcher.saveBundle(CustomWakeWordEngine.getTemplatesFile(WakeWordActivity.this), bundle);
                        GeminiPowerService.setPrefEnabled(WakeWordActivity.this,
                                GeminiPowerService.PREF_WAKE_WORD_ENABLED, true);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                dlg.dismiss();
                                WakeWordService.setEnrollmentPaused(WakeWordActivity.this, false);
                                WakeWordService.syncState(WakeWordActivity.this);
                                refreshUiState();
                                Toast.makeText(WakeWordActivity.this,
                                        "Готово! «" + phrase + "» активен (точность " + Math.round(consistency * 100f) + "%)",
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    } else if (!cancelled.get()) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                dlg.dismiss();
                                WakeWordService.setEnrollmentPaused(WakeWordActivity.this, false);
                                Toast.makeText(WakeWordActivity.this,
                                        "Не удалось записать 3 чётких образца — попробуйте в тихом месте",
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "Enrollment error", t);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            dlg.dismiss();
                            WakeWordService.setEnrollmentPaused(WakeWordActivity.this, false);
                            Toast.makeText(WakeWordActivity.this, "Ошибка записи: " + t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                } finally {
                    enrollEngine.release();
                }
            }
        }, "KaiWakeWordEnroll").start();
    }

    private interface LevelCallback {
        void onLevel(float vadProb, boolean speaking);
    }

    /** Records a single utterance up to 3.5s, auto-stopping ~380ms after speech ends via Silero VAD. */
    private short[] recordSingleUtterance(CustomWakeWordEngine engine, AtomicBoolean cancelled, LevelCallback cb) {
        engine.resetStream();
        int minBuf = AudioRecord.getMinBufferSize(
                CustomWakeWordEngine.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufSize = Math.max(minBuf * 2, CustomWakeWordEngine.VAD_CHUNK_SAMPLES * 8 * 2);
        AudioRecord rec = new AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                CustomWakeWordEngine.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize);
        if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
            rec.release();
            return null;
        }

        // Max 4.5 seconds wait (up to 140 chunks of 32 ms)
        int maxChunks = 140;
        short[] all = new short[maxChunks * CustomWakeWordEngine.VAD_CHUNK_SAMPLES];
        int totalSamples = 0;
        boolean speechStarted = false;
        int speechChunks = 0;
        int trailingSilenceChunks = 0;
        int speechStartOffset = 0;

        try {
            rec.startRecording();
            short[] chunk = new short[CustomWakeWordEngine.VAD_CHUNK_SAMPLES];
            for (int c = 0; c < maxChunks && !cancelled.get(); c++) {
                int filled = 0;
                while (filled < chunk.length && !cancelled.get()) {
                    int n = rec.read(chunk, filled, chunk.length - filled);
                    if (n <= 0) break;
                    filled += n;
                }
                if (cancelled.get() || filled < chunk.length) break;

                System.arraycopy(chunk, 0, all, totalSamples, chunk.length);
                float prob = engine.runVadChunk(chunk);
                boolean speaking = prob >= 0.35f;
                if (cb != null) cb.onLevel(prob, speaking);

                if (speaking) {
                    if (!speechStarted) {
                        speechStarted = true;
                        speechStartOffset = Math.max(0, totalSamples - 2560); // 160ms pre-roll
                    }
                    speechChunks++;
                    trailingSilenceChunks = 0;
                } else if (speechStarted) {
                    trailingSilenceChunks++;
                    if (trailingSilenceChunks >= 12 && speechChunks >= 7) {
                        totalSamples += chunk.length;
                        break;
                    }
                }
                totalSamples += chunk.length;
                if (speechStarted && (totalSamples - speechStartOffset) >= 40000) {
                    break; // max 2.5s utterance
                }
            }
        } finally {
            try { rec.stop(); } catch (Throwable ignored) {}
            try { rec.release(); } catch (Throwable ignored) {}
        }

        if (cancelled.get() || !speechStarted || speechChunks < 7) {
            return null;
        }
        int len = totalSamples - speechStartOffset;
        if (len < 4096) return null;
        short[] out = new short[len];
        System.arraycopy(all, speechStartOffset, out, 0, len);
        return out;
    }

    private void openVivoVoiceWakeupSafe(String action, String fallbackClass) {
        GeminiPowerService.pauseCopilotInterceptTemporarily(90_000L);
        Toast.makeText(this, "Перехват на паузе 90 с · открываем настройки Vivo", Toast.LENGTH_SHORT).show();
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) {
        }
        try {
            Intent i = new Intent();
            i.setClassName("com.vivo.voicewakeup", fallbackClass);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) {
        }
        RomProfile.openVoiceWakeupSettings(this);
    }
}
