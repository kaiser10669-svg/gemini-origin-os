package com.kaiserdev.geminitrigger;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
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
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/**
 * Minimalist, consumer-ready Voice Launch center for KaiAssist:
 * zero engineering jargon — flip the switch ON and say "Привет Кай" (or Hi Jovi screen-off).
 * First-time activation seamlessly downloads the 4.4 MB voice pack and guides a 5-second voice check.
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

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int pendingActionAfterMicPerm = 0; // 1=enable flow, 2=re-enroll flow
    private boolean autoEnrollAfterDownload = false;
    private boolean advancedExpanded = false;
    private volatile boolean enrollmentInFlight = false;
    private volatile AudioRecord activeEnrollRecord;
    private Dialog activeEnrollDialog;
    private AtomicBoolean activeEnrollCancel;

    private final Runnable statusRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isFinishing() && !isDestroyed()) {
                refreshUiState();
            }
        }
    };

    // Minimalist UI refs
    private TextView headerSub;
    private TextView statusBadge;
    private Switch customWakeSwitch;
    private TextView mainStatusLine;
    private ProgressBar prepProgressBar;
    private TextView phrasePillBtn;
    private TextView reRecordBtn;
    private TextView micGainLabel;
    private SeekBar micGainSeek;
    private View micLiveFill;
    private TextView micLiveHint;
    private TextView falsePositiveBtn;
    private Switch joviInterceptSwitch;

    // Collapsible secondary settings (closed by default)
    private TextView advancedHeaderBtn;
    private LinearLayout advancedPanel;
    private LinearLayout actionChipsRow;
    private LinearLayout modeChipsRow;
    private LinearLayout sensChipsRow;
    private LinearLayout sourceChipsRow;
    private TextView resetVoiceBtn;
    private boolean suppressSwitchCallbacks = false;

    private final WakeWordService.LiveListener liveListener = new WakeWordService.LiveListener() {
        private long lastUiMs = 0L;

        @Override
        public void onTelemetry(final CustomWakeWordEngine.StreamTelemetry t, final String statusText) {
            long now = SystemClock.elapsedRealtime();
            if (!t.triggered && (now - lastUiMs) < 90L) return;
            lastUiMs = now;
            final int micPct = WakeWordService.getLastMicLevelPct();
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (micLiveFill != null && micLiveFill.getParent() instanceof View) {
                        int w = ((View) micLiveFill.getParent()).getWidth();
                        if (w > 0) {
                            ViewGroup.LayoutParams lp = micLiveFill.getLayoutParams();
                            float frac = Math.max(0.03f, Math.min(1f, micPct / 100f));
                            lp.width = Math.max(dp(4), Math.round(w * frac));
                            micLiveFill.setLayoutParams(lp);
                            int fillCol = t.speechActive ? COL_GREEN
                                    : (micPct >= 18 ? COL_ACCENT : 0xFF3E5270);
                            micLiveFill.setBackground(roundedBox(fillCol, 0, 5));
                        }
                    }
                    if (micLiveHint != null) {
                        if (t.speechActive) {
                            micLiveHint.setText("Слышу речь · уровень " + micPct + "%");
                            micLiveHint.setTextColor(COL_GREEN);
                        } else if (micPct >= 10) {
                            micLiveHint.setText("Уровень микрофона: " + micPct + "%");
                            micLiveHint.setTextColor(COL_SUB);
                        } else {
                            micLiveHint.setText("Тишина · скажите фразу с обычной дистанции");
                            micLiveHint.setTextColor(COL_MUTED);
                        }
                    }
                    if (falsePositiveBtn != null) {
                        falsePositiveBtn.setVisibility(WakeWordService.hasPendingFalsePositiveSample()
                                ? View.VISIBLE : View.GONE);
                    }
                    if (t.triggered) {
                        refreshUiState();
                    }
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
                    int pct = total > 0 ? (int) Math.min(100L, (done * 100L) / total) : 0;
                    if (prepProgressBar != null) {
                        prepProgressBar.setVisibility(View.VISIBLE);
                        prepProgressBar.setProgress(pct);
                    }
                    if (mainStatusLine != null) {
                        mainStatusLine.setText("Подготовка голоса… " + pct + "%");
                        mainStatusLine.setTextColor(COL_ACCENT);
                    }
                }
            });
        }

        @Override
        public void onComplete(final boolean ok, final String message) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (prepProgressBar != null) {
                        prepProgressBar.setVisibility(View.GONE);
                    }
                    boolean shouldEnroll = autoEnrollAfterDownload;
                    autoEnrollAfterDownload = false;
                    if (!ok) {
                        Toast.makeText(WakeWordActivity.this, "Не удалось загрузить голосовой пакет", Toast.LENGTH_SHORT).show();
                        refreshUiState();
                        return;
                    }
                    refreshUiState();
                    if (shouldEnroll) {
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

        // Always keep invisible Eco battery protection ON
        GeminiPowerService.setPrefEnabled(this, GeminiPowerService.PREF_WAKE_WORD_ECO, true);
        buildUi();
        refreshUiState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!BuildFlavor.IS_LITE) {
            WakeWordService.setLiveListener(liveListener);
            WakeWordService.setStatusListener(statusRefreshRunnable);
            AiModelManager.addDownloadListener(kwsDownloadCb);
            if (!enrollmentInFlight && WakeWordService.shouldServiceRun(this) && !WakeWordService.isRunning()) {
                // Restart service from foreground Activity to satisfy Android 14+ microphone FGS eligibility after updates
                WakeWordService.syncState(this);
            }
            WakeWordService.onVoiceUiOpened();
        }
        refreshUiState();
    }

    @Override
    protected void onPause() {
        if (!BuildFlavor.IS_LITE) {
            WakeWordService.setLiveListener(null);
            WakeWordService.setStatusListener(null);
            AiModelManager.removeDownloadListener(kwsDownloadCb);
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (activeEnrollCancel != null) {
            activeEnrollCancel.set(true);
        }
        abortActiveEnrollRecord();
        safeDismissDialog(activeEnrollDialog);
        activeEnrollDialog = null;
        if (enrollmentInFlight) {
            enrollmentInFlight = false;
            WakeWordService.onEnrollmentFinished(getApplicationContext(), false);
        }
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void safeDismissDialog(Dialog d) {
        if (d == null) return;
        try {
            if (d.isShowing()) {
                d.dismiss();
            }
        } catch (Throwable ignored) {
        }
    }

    private void abortActiveEnrollRecord() {
        AudioRecord r = activeEnrollRecord;
        activeEnrollRecord = null;
        WakeWordService.setEnrollmentAudioSessionId(-1);
        if (r != null) {
            try { r.stop(); } catch (Throwable ignored) {}
        }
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
                Toast.makeText(this, "Для голосового запуска нужен доступ к микрофону", Toast.LENGTH_LONG).show();
                refreshUiState();
                return;
            }
            if (action == 2) {
                requestMicAndStartEnrollment();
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

        // Minimalist Header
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
        backBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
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
        title.setText("Голос");
        title.setTextColor(COL_INK);
        title.setTextSize(20f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        headerSub = new TextView(this);
        headerSub.setText(BuildFlavor.IS_LITE ? "Запуск ассистента голосом" : "Скажите «Привет Кай»");
        headerSub.setTextColor(COL_SUB);
        headerSub.setTextSize(12.5f);
        titleBox.addView(headerSub);
        header.addView(titleBox);

        statusBadge = new TextView(this);
        statusBadge.setText("Выкл");
        statusBadge.setTextSize(11.5f);
        statusBadge.setTypeface(Typeface.DEFAULT_BOLD);
        statusBadge.setTextColor(COL_MUTED);
        statusBadge.setPadding(dp(11), dp(5), dp(11), dp(5));
        statusBadge.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
        header.addView(statusBadge);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f));

        // ==================== HERO CARD: ONE-TAP VOICE LAUNCH ====================
        if (!BuildFlavor.IS_LITE) {
            LinearLayout heroCard = makeCard();
            content.addView(heroCard);

            LinearLayout swRow = new LinearLayout(this);
            swRow.setOrientation(LinearLayout.HORIZONTAL);
            swRow.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout swTexts = new LinearLayout(this);
            swTexts.setOrientation(LinearLayout.VERTICAL);
            swTexts.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

            TextView swTitle = new TextView(this);
            swTitle.setText("Голосовой запуск");
            swTitle.setTextColor(COL_INK);
            swTitle.setTextSize(17f);
            swTitle.setTypeface(Typeface.DEFAULT_BOLD);
            swTexts.addView(swTitle);

            mainStatusLine = new TextView(this);
            mainStatusLine.setText("Включите и скажите «Привет Кай»");
            mainStatusLine.setTextColor(COL_SUB);
            mainStatusLine.setTextSize(13f);
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            stLp.topMargin = dp(3);
            mainStatusLine.setLayoutParams(stLp);
            swTexts.addView(mainStatusLine);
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
            heroCard.addView(swRow);

            prepProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            prepProgressBar.setMax(100);
            prepProgressBar.setVisibility(View.GONE);
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(MATCH_PARENT, dp(6));
            pbLp.topMargin = dp(12);
            prepProgressBar.setLayoutParams(pbLp);
            heroCard.addView(prepProgressBar);

            // Compact 2-action row: phrase pill + re-record voice
            LinearLayout quickRow = new LinearLayout(this);
            quickRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            qrLp.topMargin = dp(14);
            quickRow.setLayoutParams(qrLp);

            phrasePillBtn = makeCompactButton("«Привет Кай»", COL_WELL, COL_BORDER);
            LinearLayout.LayoutParams p1Lp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
            p1Lp.rightMargin = dp(8);
            phrasePillBtn.setLayoutParams(p1Lp);
            phrasePillBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onPhraseButtonClicked();
                }
            });
            quickRow.addView(phrasePillBtn);

            reRecordBtn = makeCompactButton("Записать голос", COL_CARD_ACTIVE, COL_BORDER_ON);
            reRecordBtn.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
            reRecordBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    requestMicAndStartEnrollment();
                }
            });
            quickRow.addView(reRecordBtn);
            heroCard.addView(quickRow);

            // Microphone sensitivity slider (software preamp + soft limiter 0..+24 dB) + live signal bar
            LinearLayout micBox = new LinearLayout(this);
            micBox.setOrientation(LinearLayout.VERTICAL);
            micBox.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
            micBox.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            mbLp.topMargin = dp(12);
            micBox.setLayoutParams(mbLp);

            micGainLabel = new TextView(this);
            micGainLabel.setTextColor(COL_INK);
            micGainLabel.setTextSize(13f);
            micGainLabel.setTypeface(Typeface.DEFAULT_BOLD);
            micBox.addView(micGainLabel);

            micGainSeek = new SeekBar(this);
            micGainSeek.setMax(24);
            micGainSeek.setThumbTintList(ColorStateList.valueOf(COL_ACCENT));
            micGainSeek.setProgressTintList(ColorStateList.valueOf(COL_ACCENT));
            micGainSeek.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF23324D));
            LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            skLp.topMargin = dp(4);
            micGainSeek.setLayoutParams(skLp);
            micGainSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar s) {}
                @Override public void onStopTrackingTouch(SeekBar s) {
                    if (suppressSwitchCallbacks) return;
                    WakeWordService.syncState(WakeWordActivity.this);
                    WakeWordService.onVoiceUiOpened();
                }
                @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                    if (micGainLabel != null) {
                        micGainLabel.setText("Чувствительность микрофона: " + WakeWordMatcher.formatMicGainLabel(progress));
                    }
                    if (fromUser && !suppressSwitchCallbacks) {
                        GeminiPowerService.setPrefInt(WakeWordActivity.this,
                                GeminiPowerService.PREF_WAKE_WORD_MIC_GAIN, progress);
                    }
                }
            });
            micBox.addView(micGainSeek);

            FrameLayout micTrack = makeMeterTrack();
            LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(MATCH_PARENT, dp(6));
            mtLp.topMargin = dp(6);
            micTrack.setLayoutParams(mtLp);
            micLiveFill = makeMeterFill(COL_ACCENT);
            micTrack.addView(micLiveFill);
            micBox.addView(micTrack);

            micLiveHint = new TextView(this);
            micLiveHint.setText("Если срабатывает только вблизи — поднимите ползунок до +12…+18 дБ");
            micLiveHint.setTextColor(COL_MUTED);
            micLiveHint.setTextSize(11.5f);
            LinearLayout.LayoutParams mhLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            mhLp.topMargin = dp(5);
            micLiveHint.setLayoutParams(mhLp);
            micBox.addView(micLiveHint);

            heroCard.addView(micBox);

            // Contextual 1-tap false-trigger button (hidden unless a trigger just occurred)
            falsePositiveBtn = makeActionButton("Было ложное срабатывание", COL_CORAL);
            falsePositiveBtn.setVisibility(View.GONE);
            falsePositiveBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean saved = WakeWordService.markLastTriggerAsFalsePositive(WakeWordActivity.this);
                    Toast.makeText(WakeWordActivity.this,
                            saved ? "Запомнил — больше на это не отреагирует"
                                    : "Нет недавнего срабатывания",
                            Toast.LENGTH_SHORT).show();
                    refreshUiState();
                }
            });
            heroCard.addView(falsePositiveBtn);
        }

        // ==================== CARD 2: SCREEN-OFF VOICE (HI JOVI) ====================
        LinearLayout cardJovi = makeCard();
        LinearLayout.LayoutParams c2Lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        if (!BuildFlavor.IS_LITE) c2Lp.topMargin = dp(12);
        cardJovi.setLayoutParams(c2Lp);
        content.addView(cardJovi);

        LinearLayout jSwRow = new LinearLayout(this);
        jSwRow.setOrientation(LinearLayout.HORIZONTAL);
        jSwRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout jTexts = new LinearLayout(this);
        jTexts.setOrientation(LinearLayout.VERTICAL);
        jTexts.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        TextView jT = new TextView(this);
        jT.setText("На выключенном экране");
        jT.setTextColor(COL_INK);
        jT.setTextSize(16f);
        jT.setTypeface(Typeface.DEFAULT_BOLD);
        jTexts.addView(jT);

        TextView jS = new TextView(this);
        jS.setText("Запуск вашего ассистента по фразе Hi Jovi");
        jS.setTextColor(COL_MUTED);
        jS.setTextSize(12.5f);
        LinearLayout.LayoutParams jSLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        jSLp.topMargin = dp(2);
        jS.setLayoutParams(jSLp);
        jTexts.addView(jS);
        jSwRow.addView(jTexts);

        joviInterceptSwitch = new Switch(this);
        joviInterceptSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (suppressSwitchCallbacks) return;
                GeminiPowerService.setPrefEnabled(WakeWordActivity.this,
                        GeminiPowerService.PREF_JOVI_VOICE_INTERCEPT, isChecked);
                refreshUiState();
            }
        });
        jSwRow.addView(joviInterceptSwitch);
        cardJovi.addView(jSwRow);

        TextView openVivoBtn = makeCompactButton("Настроить Hi Jovi в системе", COL_WELL, COL_BORDER);
        LinearLayout.LayoutParams ovLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        ovLp.topMargin = dp(12);
        openVivoBtn.setLayoutParams(ovLp);
        openVivoBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openVivoVoiceWakeupSafe("vivo.intent.action.wakeup.WAKEUP_SETTINGS",
                        "com.vivo.voicewakeup.activities.WakeupSettingsActivity");
            }
        });
        cardJovi.addView(openVivoBtn);

        if (BuildFlavor.IS_LITE) {
            TextView liteNote = makeBodyText("Фраза «Привет Кай» доступна в полной версии KaiAssist.");
            cardJovi.addView(liteNote);
        } else {
            // ==================== COLLAPSED ADVANCED SETTINGS (HIDDEN BY DEFAULT) ====================
            LinearLayout advCard = makeCard();
            LinearLayout.LayoutParams advLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            advLp.topMargin = dp(12);
            advCard.setLayoutParams(advLp);
            content.addView(advCard);

            advancedHeaderBtn = new TextView(this);
            advancedHeaderBtn.setText("Дополнительные параметры  ▾");
            advancedHeaderBtn.setTextColor(COL_SUB);
            advancedHeaderBtn.setTextSize(14f);
            advancedHeaderBtn.setTypeface(Typeface.DEFAULT_BOLD);
            advancedHeaderBtn.setPadding(0, dp(2), 0, dp(2));
            advancedHeaderBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    advancedExpanded = !advancedExpanded;
                    if (advancedPanel != null) {
                        advancedPanel.setVisibility(advancedExpanded ? View.VISIBLE : View.GONE);
                    }
                    advancedHeaderBtn.setText(advancedExpanded
                            ? "Дополнительные параметры  ▴"
                            : "Дополнительные параметры  ▾");
                }
            });
            advCard.addView(advancedHeaderBtn);

            advancedPanel = new LinearLayout(this);
            advancedPanel.setOrientation(LinearLayout.VERTICAL);
            advancedPanel.setVisibility(View.GONE);
            advCard.addView(advancedPanel);

            advancedPanel.addView(makeSmallLabel("Что открывать"));
            actionChipsRow = makeChipFlowRow();
            advancedPanel.addView(actionChipsRow);

            advancedPanel.addView(makeSmallLabel("Когда слушать"));
            modeChipsRow = makeChipFlowRow();
            advancedPanel.addView(modeChipsRow);

            advancedPanel.addView(makeSmallLabel("Защита от ложных срабатываний"));
            sensChipsRow = makeChipFlowRow();
            advancedPanel.addView(sensChipsRow);

            advancedPanel.addView(makeSmallLabel("Канал микрофона (если слышит только вблизи — выберите MIC)"));
            sourceChipsRow = makeChipFlowRow();
            advancedPanel.addView(sourceChipsRow);

            resetVoiceBtn = makeCompactButton("Удалить запись голоса", COL_WELL, 0x44FF6B7B);
            resetVoiceBtn.setTextColor(COL_CORAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            rLp.topMargin = dp(14);
            resetVoiceBtn.setLayoutParams(rLp);
            resetVoiceBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    CustomWakeWordEngine.getTemplatesFile(WakeWordActivity.this).delete();
                    GeminiPowerService.setPrefEnabled(WakeWordActivity.this,
                            GeminiPowerService.PREF_WAKE_WORD_ENABLED, false);
                    WakeWordService.stopServiceSafe(WakeWordActivity.this);
                    Toast.makeText(WakeWordActivity.this, "Запись голоса удалена", Toast.LENGTH_SHORT).show();
                    refreshUiState();
                }
            });
            advancedPanel.addView(resetVoiceBtn);
        }

        L10n.attach(root);
        setContentView(root);
    }

    private LinearLayout makeCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(15), dp(16), dp(15));
        c.setBackground(roundedBox(COL_CARD, COL_BORDER, 18));
        return c;
    }

    private TextView makeBodyText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COL_MUTED);
        tv.setTextSize(12.5f);
        tv.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(10);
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
        lp.topMargin = dp(14);
        lp.bottomMargin = dp(6);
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

    private TextView makeCompactButton(String text, int bgColor, int strokeColor) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextColor(COL_INK);
        btn.setTextSize(13f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(12), dp(10), dp(12), dp(10));
        btn.setBackground(roundedBox(bgColor, strokeColor, 12));
        return btn;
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
        if (container == null) return;
        container.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
                if (i > 0) rlp.topMargin = dp(6);
                row.setLayoutParams(rlp);
                container.addView(row);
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
            chip.setBackground(roundedBox(sel ? COL_CARD_ACTIVE : COL_WELL, sel ? COL_BORDER_ON : COL_BORDER, 11));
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
        void onSelect(int index);
    }

    private void onPhraseButtonClicked() {
        boolean isPro = ProLicenseManager.isProActive(this);
        if (!isPro) {
            Toast.makeText(this, "Фраза «Привет Кай» бесплатна · своя фраза доступна в PRO", Toast.LENGTH_SHORT).show();
            ProLicenseDialogs.showProLicenseDialog(this, new Runnable() {
                @Override
                public void run() {
                    WakeWordService.syncState(WakeWordActivity.this);
                    WakeWordService.onVoiceUiOpened();
                    refreshUiState();
                }
            });
            return;
        }
        showCustomPhraseDialog();
    }

    private void refreshUiState() {
        suppressSwitchCallbacks = true;
        try {
            boolean joviInt = GeminiPowerService.isPrefEnabled(this,
                    GeminiPowerService.PREF_JOVI_VOICE_INTERCEPT, true);
            if (joviInterceptSwitch != null) joviInterceptSwitch.setChecked(joviInt);

            if (BuildFlavor.IS_LITE) {
                if (statusBadge != null) {
                    statusBadge.setText(joviInt ? "Вкл" : "Выкл");
                    statusBadge.setTextColor(joviInt ? COL_GREEN : COL_MUTED);
                }
                return;
            }

            final boolean isPro = ProLicenseManager.isProActive(this);
            String savedPhrase = GeminiPowerService.getPrefString(this,
                    GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE);
            String phrase = WakeWordMatcher.resolveEffectivePhrase(savedPhrase, isPro);
            boolean kwsReady = AiModelManager.isKwsReady(this);
            WakeWordMatcher.TemplateBundle bundle = CustomWakeWordEngine.loadSavedTemplates(this);
            boolean hasTemplates = bundle != null && !bundle.templates.isEmpty();
            boolean bundleAllowed = WakeWordMatcher.isBundleAllowed(bundle, isPro);
            boolean enabled = GeminiPowerService.isPrefEnabled(this,
                    GeminiPowerService.PREF_WAKE_WORD_ENABLED, false);
            boolean masterOn = GeminiPowerService.isMasterEnabled(this);
            boolean active = enabled && kwsReady && bundleAllowed;

            if (headerSub != null) {
                headerSub.setText("Скажите «" + phrase + "»");
            }
            if (customWakeSwitch != null) {
                customWakeSwitch.setChecked(active);
            }
            String svcStatus = WakeWordService.getLastStatusText();
            boolean svcRunning = WakeWordService.isRunning();
            boolean svcListening = WakeWordService.isActivelyListening();
            if (statusBadge != null) {
                if (active && !masterOn) {
                    statusBadge.setText("Пауза");
                    statusBadge.setTextColor(COL_AMBER);
                } else if (active && svcListening) {
                    statusBadge.setText("● Вкл");
                    statusBadge.setTextColor(COL_GREEN);
                } else if (active && svcRunning) {
                    statusBadge.setText("Ожидание");
                    statusBadge.setTextColor(COL_AMBER);
                } else if (active) {
                    statusBadge.setText("Готов");
                    statusBadge.setTextColor(COL_AMBER);
                } else {
                    statusBadge.setText("Выкл");
                    statusBadge.setTextColor(COL_MUTED);
                }
            }
            if (mainStatusLine != null && !AiModelManager.isDownloading()) {
                if (active && !masterOn) {
                    mainStatusLine.setText("Включите главный переключатель KaiAssist");
                    mainStatusLine.setTextColor(COL_AMBER);
                } else if (active && svcListening) {
                    mainStatusLine.setText("Активен · скажите «" + phrase + "»");
                    mainStatusLine.setTextColor(COL_GREEN);
                } else if (active && svcRunning) {
                    boolean isError = svcStatus != null && (svcStatus.contains("недоступ")
                            || svcStatus.contains("Нет доступа") || svcStatus.contains("Ошибка"));
                    mainStatusLine.setText((svcStatus != null && !svcStatus.isEmpty())
                            ? svcStatus : ("Готов · скажите «" + phrase + "»"));
                    mainStatusLine.setTextColor(isError ? COL_CORAL : COL_AMBER);
                } else if (active) {
                    boolean isError = svcStatus != null && (svcStatus.contains("Нет доступа")
                            || svcStatus.contains("недоступ") || svcStatus.contains("Ошибка"));
                    mainStatusLine.setText(isError ? svcStatus : ("Запускаю микрофон · «" + phrase + "»"));
                    mainStatusLine.setTextColor(isError ? COL_CORAL : COL_AMBER);
                } else if (hasTemplates && bundleAllowed) {
                    mainStatusLine.setText("Голос записан · включите для запуска");
                    mainStatusLine.setTextColor(COL_SUB);
                } else {
                    mainStatusLine.setText("Нажмите переключатель — быстрая настройка за 5 сек");
                    mainStatusLine.setTextColor(COL_SUB);
                }
            }
            if (phrasePillBtn != null) {
                phrasePillBtn.setText(isPro ? ("«" + phrase + "» ✎") : ("«" + phrase + "» · PRO"));
            }
            if (reRecordBtn != null) {
                reRecordBtn.setText(hasTemplates && bundleAllowed ? "Перезаписать голос" : "Записать голос");
            }
            if (falsePositiveBtn != null) {
                falsePositiveBtn.setVisibility(WakeWordService.hasPendingFalsePositiveSample()
                        ? View.VISIBLE : View.GONE);
            }
            if (resetVoiceBtn != null) {
                resetVoiceBtn.setVisibility(hasTemplates ? View.VISIBLE : View.GONE);
            }

            // Populate collapsed secondary options
            int act = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_WAKE_WORD_ACTION, 0);
            int selAct = act == GeminiPowerService.ACTION_GEMINI ? 1
                    : (act == GeminiPowerService.ACTION_CHATGPT ? 2
                    : (act == GeminiPowerService.ACTION_ALICE ? 3 : 0));
            populateWrappedChips(actionChipsRow, new String[]{
                    "Как кнопка питания", "Gemini", "ChatGPT", "Алиса"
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

            int mode = GeminiPowerService.getPrefInt(this,
                    GeminiPowerService.PREF_WAKE_WORD_MODE, WakeWordService.MODE_ZERO_DRAIN_WINDOW);
            populateWrappedChips(modeChipsRow, new String[]{
                    "Умное окно (0% батареи)", "Пока экран включён", "Всегда"
            }, Math.max(0, Math.min(2, mode)), new ChipSelectListener() {
                @Override
                public void onSelect(int idx) {
                    GeminiPowerService.setPrefInt(WakeWordActivity.this,
                            GeminiPowerService.PREF_WAKE_WORD_MODE, idx);
                    if (idx == WakeWordService.MODE_HYBRID_SMART) {
                        GeminiPowerService.setPrefEnabled(WakeWordActivity.this,
                                GeminiPowerService.PREF_JOVI_VOICE_INTERCEPT, true);
                    }
                    WakeWordService.syncState(WakeWordActivity.this);
                    WakeWordService.onVoiceUiOpened();
                    refreshUiState();
                }
            });

            int gainDb = Math.max(0, Math.min(24, GeminiPowerService.getPrefInt(this,
                    GeminiPowerService.PREF_WAKE_WORD_MIC_GAIN, GeminiPowerService.DEFAULT_WAKE_WORD_MIC_GAIN_DB)));
            if (micGainLabel != null) {
                micGainLabel.setText("Чувствительность микрофона: " + WakeWordMatcher.formatMicGainLabel(gainDb));
            }
            if (micGainSeek != null) {
                micGainSeek.setProgress(gainDb);
            }
            if (micLiveHint != null && (!active || !svcListening)) {
                if (!active) {
                    micLiveHint.setText("Если срабатывает только вблизи — поднимите ползунок до +12…+18 дБ");
                    micLiveHint.setTextColor(COL_MUTED);
                } else if (svcStatus != null && !svcStatus.isEmpty()) {
                    micLiveHint.setText("Микрофон на паузе: " + svcStatus);
                    micLiveHint.setTextColor(COL_AMBER);
                }
                if (micLiveFill != null) {
                    ViewGroup.LayoutParams lp = micLiveFill.getLayoutParams();
                    if (lp != null && lp.width != dp(4)) {
                        lp.width = dp(4);
                        micLiveFill.setLayoutParams(lp);
                    }
                }
            }

            int sens = GeminiPowerService.getPrefInt(this,
                    GeminiPowerService.PREF_WAKE_WORD_SENSITIVITY, WakeWordMatcher.SENSITIVITY_STRICT);
            int selSens = (sens == WakeWordMatcher.SENSITIVITY_STRICT) ? 0
                    : (sens == WakeWordMatcher.SENSITIVITY_SENSITIVE ? 2 : 1);
            populateWrappedChips(sensChipsRow, new String[]{
                    "Максимальная", "Обычная", "Слабая (дальше слышит)"
            }, selSens, new ChipSelectListener() {
                @Override
                public void onSelect(int idx) {
                    int val = idx == 0 ? WakeWordMatcher.SENSITIVITY_STRICT
                            : (idx == 2 ? WakeWordMatcher.SENSITIVITY_SENSITIVE
                            : WakeWordMatcher.SENSITIVITY_BALANCED);
                    GeminiPowerService.setPrefInt(WakeWordActivity.this,
                            GeminiPowerService.PREF_WAKE_WORD_SENSITIVITY, val);
                    WakeWordService.syncState(WakeWordActivity.this);
                    WakeWordService.onVoiceUiOpened();
                    refreshUiState();
                }
            });

            int srcMode = GeminiPowerService.getPrefInt(this,
                    GeminiPowerService.PREF_WAKE_WORD_AUDIO_SOURCE, 0);
            populateWrappedChips(sourceChipsRow, new String[]{
                    "Голосовой (стандарт)", "Обычный MIC (дальнее поле)"
            }, srcMode == 1 ? 1 : 0, new ChipSelectListener() {
                @Override
                public void onSelect(int idx) {
                    GeminiPowerService.setPrefInt(WakeWordActivity.this,
                            GeminiPowerService.PREF_WAKE_WORD_AUDIO_SOURCE, idx == 1 ? 1 : 0);
                    WakeWordService.syncState(WakeWordActivity.this);
                    WakeWordService.onVoiceUiOpened();
                    refreshUiState();
                }
            });
        } finally {
            suppressSwitchCallbacks = false;
        }
    }

    private void toggleCustomWakeWord(boolean enable) {
        if (!enable) {
            autoEnrollAfterDownload = false;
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
            autoEnrollAfterDownload = true;
            if (prepProgressBar != null) prepProgressBar.setVisibility(View.VISIBLE);
            if (mainStatusLine != null) {
                mainStatusLine.setText("Подготовка голоса…");
                mainStatusLine.setTextColor(COL_ACCENT);
            }
            AiModelManager.downloadKwsAsync(this, kwsDownloadCb);
            return;
        }
        WakeWordMatcher.TemplateBundle bundle = CustomWakeWordEngine.loadSavedTemplates(this);
        boolean isPro = ProLicenseManager.isProActive(this);
        if (!WakeWordMatcher.isBundleAllowed(bundle, isPro)) {
            if (bundle != null && !bundle.templates.isEmpty() && !isPro) {
                GeminiPowerService.setPrefString(this,
                        GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE);
            }
            startEnrollmentFlow();
            refreshUiState();
            return;
        }
        GeminiPowerService.setPrefEnabled(this, GeminiPowerService.PREF_WAKE_WORD_ECO, true);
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
            autoEnrollAfterDownload = true;
            if (prepProgressBar != null) prepProgressBar.setVisibility(View.VISIBLE);
            if (mainStatusLine != null) {
                mainStatusLine.setText("Подготовка голоса…");
                mainStatusLine.setTextColor(COL_ACCENT);
            }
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
        TextView t = new TextView(this);
        t.setText("Своя фраза");
        t.setTextColor(COL_INK);
        t.setTextSize(17f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(t);
        box.addView(makeBodyText("Короткая фраза из 2 слов, например «Привет Кай» или «Окей Кай»:"));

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

        TextView save = makeActionButton("Сохранить и записать голос", COL_ACCENT);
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
                requestMicAndStartEnrollment();
            }
        });
        box.addView(save);

        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.90f), WRAP_CONTENT);
        }
        L10n.show(d);
    }

    /** Clean 3-take voice setup saving KWV3 (96d neural embeddings + 16x10 CMVN-MFCC spectral contours). */
    private void startEnrollmentFlow() {
        if (enrollmentInFlight) return;
        enrollmentInFlight = true;
        final String phrase = WakeWordMatcher.resolveEffectivePhrase(
                GeminiPowerService.getPrefString(this,
                        GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE),
                ProLicenseManager.isProActive(this));
        WakeWordService.setEnrollmentPaused(this, true);

        final Dialog dlg = new Dialog(this);
        activeEnrollDialog = dlg;
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(false);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        LinearLayout box = makeCard();
        box.setPadding(dp(20), dp(20), dp(20), dp(18));

        final TextView titleTv = new TextView(this);
        titleTv.setText("Настройка голоса");
        titleTv.setTextColor(COL_INK);
        titleTv.setTextSize(18f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(titleTv);

        final TextView stepTv = new TextView(this);
        stepTv.setText("Подготовка…");
        stepTv.setTextColor(COL_ACCENT);
        stepTv.setTextSize(15.5f);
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
        activeEnrollCancel = cancelled;
        TextView cancelBtn = makeActionButton("Отмена", COL_CARD_ACTIVE);
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelled.set(true);
                abortActiveEnrollRecord();
                safeDismissDialog(dlg);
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
                final Context appCtx = getApplicationContext();
                boolean enrollmentSucceeded = false;
                String toastMessage = null;
                int toastDuration = Toast.LENGTH_LONG;

                // Ensure WakeWordService completely released its AudioRecord before opening enrollment mic
                WakeWordService.waitForCaptureStopped(1200L);
                SystemClock.sleep(100L);

                CustomWakeWordEngine enrollEngine = new CustomWakeWordEngine();
                try {
                    if (cancelled.get()) return;
                    if (!enrollEngine.initialize(appCtx)) {
                        toastMessage = "Не удалось подготовить микрофон";
                        return;
                    }

                    List<float[][]> collected = new ArrayList<float[][]>(3);
                    List<float[][]> collectedSpectral = new ArrayList<float[][]>(3);
                    int attempt = 0;
                    while (collected.size() < 3 && !cancelled.get() && attempt < 9) {
                        attempt++;
                        final int idx = collected.size() + 1;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                stepTv.setText("Скажите «" + phrase + "» (" + idx + " из 3)");
                                stepTv.setTextColor(COL_GREEN);
                                hintTv.setText("Слушаю — просто произнесите фразу.");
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
                                    stepTv.setText("Не расслышал — повторите (" + idx + " из 3)");
                                    stepTv.setTextColor(COL_AMBER);
                                    hintTv.setText("Проверьте, что микрофон не закрыт, и скажите чуть громче.");
                                }
                            });
                            SystemClock.sleep(650L);
                            continue;
                        }

                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                stepTv.setText("Проверяю…");
                                stepTv.setTextColor(COL_ACCENT);
                                hintTv.setText("Обрабатываю запись голоса…");
                            }
                        });
                        CustomWakeWordEngine.EnrollmentSample sample = enrollEngine.extractEnrollmentSample(clip);
                        if (sample == null || sample.embeddings == null || sample.embeddings.length < 2) {
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    stepTv.setText("Слишком тихо или коротко — повторите «" + phrase + "»");
                                    stepTv.setTextColor(COL_AMBER);
                                    hintTv.setText("Произнесите фразу целиком обычным голосом.");
                                }
                            });
                            SystemClock.sleep(700L);
                            continue;
                        }

                        if (!collected.isEmpty()) {
                            float sim = WakeWordMatcher.scoreAlignedSlice(
                                    sample.embeddings, 0, sample.embeddings.length, collected.get(0)).fullScore;
                            if (sim < 0.54f) {
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        stepTv.setText("Произнесите так же, как в первый раз (" + idx + " из 3)");
                                        stepTv.setTextColor(COL_CORAL);
                                        hintTv.setText("Постарайтесь сохранить тот же темп и интонацию.");
                                    }
                                });
                                SystemClock.sleep(850L);
                                continue;
                            }
                        }

                        collected.add(sample.embeddings);
                        if (sample.spectralContour != null) {
                            collectedSpectral.add(sample.spectralContour);
                        }
                        GeminiPowerService.performHaptic(appCtx);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                stepTv.setText("✓ Принято (" + idx + " из 3)");
                                stepTv.setTextColor(COL_GREEN);
                                hintTv.setText(idx < 3
                                        ? "Отлично! Готовлю следующий повтор…"
                                        : "Сохраняю голосовой профиль…");
                            }
                        });
                        SystemClock.sleep(480L);
                    }

                    if (!cancelled.get() && collected.size() == 3) {
                        final float consistency = WakeWordMatcher.computePairwiseConsistency(collected);
                        WakeWordMatcher.TemplateBundle bundle = new WakeWordMatcher.TemplateBundle(
                                phrase, collected, null, null, collectedSpectral,
                                consistency, System.currentTimeMillis());
                        WakeWordMatcher.saveBundle(CustomWakeWordEngine.getTemplatesFile(appCtx), bundle);
                        GeminiPowerService.setPrefEnabled(appCtx,
                                GeminiPowerService.PREF_WAKE_WORD_ECO, true);
                        GeminiPowerService.setPrefEnabled(appCtx,
                                GeminiPowerService.PREF_WAKE_WORD_ENABLED, true);
                        enrollmentSucceeded = true;
                        toastMessage = "Готово! Можно говорить «" + phrase + "»";
                        toastDuration = Toast.LENGTH_SHORT;
                    } else if (!cancelled.get()) {
                        toastMessage = "Попробуйте записать ещё раз в тихом месте";
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "Enrollment error", t);
                    if (!cancelled.get()) {
                        toastMessage = "Ошибка записи голоса";
                    }
                } finally {
                    // Release enrollment ONNX sessions BEFORE resuming WakeWordService so memory/mic never overlap!
                    enrollEngine.release();
                    WakeWordService.setEnrollmentAudioSessionId(-1);
                    enrollmentInFlight = false;
                    activeEnrollCancel = null;
                    final boolean finalOk = enrollmentSucceeded;
                    final String finalToast = toastMessage;
                    final int finalToastDur = toastDuration;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            safeDismissDialog(dlg);
                            if (activeEnrollDialog == dlg) activeEnrollDialog = null;
                            WakeWordService.onEnrollmentFinished(appCtx, finalOk);
                            if (!isFinishing() && !isDestroyed()) {
                                refreshUiState();
                                mainHandler.postDelayed(statusRefreshRunnable, 600L);
                                if (finalToast != null) {
                                    Toast.makeText(WakeWordActivity.this, finalToast, finalToastDur).show();
                                }
                            }
                        }
                    });
                }
            }
        }, "KaiWakeWordEnroll").start();
    }

    private interface LevelCallback {
        void onLevel(float vadProb, boolean speaking);
    }

    private AudioRecord openEnrollmentAudioRecord(int source, int bufSize) {
        AudioRecord rec = null;
        try {
            rec = new AudioRecord(
                    source,
                    CustomWakeWordEngine.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                try { rec.release(); } catch (Throwable ignored) {}
                return null;
            }
            WakeWordService.setEnrollmentAudioSessionId(rec.getAudioSessionId());
            activeEnrollRecord = rec;
            rec.startRecording();
            if (rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                if (activeEnrollRecord == rec) activeEnrollRecord = null;
                WakeWordService.setEnrollmentAudioSessionId(-1);
                try { rec.stop(); } catch (Throwable ignored) {}
                try { rec.release(); } catch (Throwable ignored) {}
                return null;
            }
            return rec;
        } catch (Throwable t) {
            Log.w(TAG, "Enrollment AudioRecord open failed (src=" + source + "): " + t.getMessage());
            if (activeEnrollRecord == rec) activeEnrollRecord = null;
            WakeWordService.setEnrollmentAudioSessionId(-1);
            if (rec != null) {
                try { rec.stop(); } catch (Throwable ignored) {}
                try { rec.release(); } catch (Throwable ignored) {}
            }
            return null;
        }
    }

    private void closeEnrollmentAudioRecord(AudioRecord rec) {
        if (activeEnrollRecord == rec) {
            activeEnrollRecord = null;
        }
        WakeWordService.setEnrollmentAudioSessionId(-1);
        if (rec != null) {
            try { rec.stop(); } catch (Throwable ignored) {}
            try { rec.release(); } catch (Throwable ignored) {}
        }
    }

    /**
     * Records a single utterance up to 3.5s, auto-stopping ~380ms after speech ends.
     * Includes automatic VOICE_RECOGNITION -> MIC fallback on init failure, read error,
     * or silenced 100%-zero PCM stream so enrollment never stalls on OEM audio HAL quirks.
     */
    private short[] recordSingleUtterance(CustomWakeWordEngine engine, AtomicBoolean cancelled, LevelCallback cb) {
        int minBuf = AudioRecord.getMinBufferSize(
                CustomWakeWordEngine.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufSize = Math.max(minBuf * 2, CustomWakeWordEngine.VAD_CHUNK_SAMPLES * 8 * 2);

        int srcPref = GeminiPowerService.getPrefInt(this,
                GeminiPowerService.PREF_WAKE_WORD_AUDIO_SOURCE, 0);
        final int enrollGainDb = Math.max(0, Math.min(24, GeminiPowerService.getPrefInt(this,
                GeminiPowerService.PREF_WAKE_WORD_MIC_GAIN, GeminiPowerService.DEFAULT_WAKE_WORD_MIC_GAIN_DB)));
        int[] sources = (srcPref == 1)
                ? new int[]{MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION}
                : new int[]{MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC};

        for (int sIdx = 0; sIdx < sources.length && !cancelled.get(); sIdx++) {
            engine.resetStream();
            AudioRecord rec = openEnrollmentAudioRecord(sources[sIdx], bufSize);
            if (rec == null) {
                SystemClock.sleep(100L);
                continue;
            }

            int maxChunks = 140;
            short[] all = new short[maxChunks * CustomWakeWordEngine.VAD_CHUNK_SAMPLES];
            int totalSamples = 0;
            boolean speechStarted = false;
            int speechChunks = 0;
            int trailingSilenceChunks = 0;
            int speechStartOffset = 0;
            int consecutiveDigitalZeros = 0;
            boolean needSourceFallback = false;

            try {
                short[] chunk = new short[CustomWakeWordEngine.VAD_CHUNK_SAMPLES];
                for (int c = 0; c < maxChunks && !cancelled.get(); c++) {
                    int filled = 0;
                    boolean readFailed = false;
                    while (filled < chunk.length && !cancelled.get()) {
                        int n = rec.read(chunk, filled, chunk.length - filled);
                        if (n <= 0) {
                            readFailed = true;
                            break;
                        }
                        filled += n;
                    }
                    if (cancelled.get()) break;
                    if (readFailed || filled < chunk.length) {
                        if (!speechStarted && sIdx + 1 < sources.length) {
                            needSourceFallback = true;
                        }
                        break;
                    }

                    if (!speechStarted && WakeWordService.isDigitalSilence(chunk, chunk.length)) {
                        consecutiveDigitalZeros++;
                        if (consecutiveDigitalZeros >= 16 && sIdx + 1 < sources.length) {
                            Log.w(TAG, "Enrollment AudioRecord src=" + sources[sIdx]
                                    + " delivered 512ms digital silence -> switching to MIC fallback");
                            needSourceFallback = true;
                            break;
                        }
                    } else {
                        consecutiveDigitalZeros = 0;
                    }

                    if (enrollGainDb > 0) {
                        WakeWordMatcher.applyMicGainInPlace(chunk, 0, chunk.length, enrollGainDb);
                    }
                    System.arraycopy(chunk, 0, all, totalSamples, chunk.length);
                    float prob = engine.runVadChunk(chunk);
                    boolean speaking = prob >= 0.35f;
                    if (cb != null) cb.onLevel(prob, speaking);

                    if (speaking) {
                        if (!speechStarted) {
                            speechStarted = true;
                            speechStartOffset = Math.max(0, totalSamples - 2560);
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
                        break;
                    }
                }
            } finally {
                closeEnrollmentAudioRecord(rec);
            }

            if (needSourceFallback) {
                SystemClock.sleep(120L);
                continue;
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
        return null;
    }

    private void openVivoVoiceWakeupSafe(String action, String fallbackClass) {
        GeminiPowerService.pauseCopilotInterceptTemporarily(45_000L);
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
