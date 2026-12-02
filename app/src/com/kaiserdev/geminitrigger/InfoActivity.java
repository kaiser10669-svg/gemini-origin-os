package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.function.Consumer;
import rikka.shizuku.Shizuku;

public class InfoActivity extends Activity {

    // KAI STUDIO Spatial Dark Palette
    private static final int COL_VOID = 0xFF05070B;
    private static final int COL_CARD = 0xFF0C111D;
    private static final int COL_CARD_ELEVATED = 0xFF111829;
    private static final int COL_BORDER = 0xFF1E2B45;
    private static final int COL_BORDER_HIGHLIGHT = 0xFF2B3F66;
    private static final int COL_INK = 0xFFF5F7FA;
    private static final int COL_MUTED = 0xFF94A3B8;
    private static final int COL_DIM = 0xFF64748B;
    private static final int COL_AMBER = 0xFFF5A642;
    private static final int COL_CYAN = 0xFF38BDF8;
    private static final int COL_BLUE = 0xFF3B82F6;
    private static final int COL_VIOLET = 0xFFA855F7;
    private static final int COL_EMERALD = 0xFF10B981;
    private static final int COL_TEAL = 0xFF14B8A6;
    private static final int COL_ROSE = 0xFFEF4444;

    private LinearLayout root;
    private float dp;

    // Live UI Elements
    private EliteUiComponents.CosmicHeroOrbView heroOrbView;
    private LinearLayout heroStatusPill;
    private View heroStatusDot;
    private TextView heroStatusText;

    private LinearLayout bentoA11yCard;
    private TextView tvBentoA11yVal;
    private TextView tvBentoA11ySub;

    private TextView tvBentoCtsVal;
    private TextView tvBentoCtsSub;

    private TextView tvBentoVoiceVal;
    private TextView tvBentoVoiceSub;

    private TextView tvBentoShizukuVal;
    private TextView tvBentoShizukuSub;
    private LinearLayout shizukuActionsContainer;

    private final Shizuku.OnBinderReceivedListener binderReceivedListener = new Shizuku.OnBinderReceivedListener() {
        @Override
        public void onBinderReceived() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    updateStatusIndicators();
                }
            });
        }
    };

    private final Shizuku.OnBinderDeadListener binderDeadListener = new Shizuku.OnBinderDeadListener() {
        @Override
        public void onBinderDead() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    updateStatusIndicators();
                }
            });
        }
    };

    private final Shizuku.OnRequestPermissionResultListener requestPermissionResultListener = new Shizuku.OnRequestPermissionResultListener() {
        @Override
        public void onRequestPermissionResult(int requestCode, final int grantResult) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    updateStatusIndicators();
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        Toast.makeText(InfoActivity.this, "Доступ Shizuku успешно получен", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(InfoActivity.this, "В доступе Shizuku отказано", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureEdgeToEdgeWindow();
        TriggerActivity.ensureSystemSettingsIfPermitted(this);

        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
            Shizuku.addRequestPermissionResultListener(requestPermissionResultListener);
        } catch (Throwable ignored) {
        }

        dp = getResources().getDisplayMetrics().density;

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(COL_VOID);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(COL_VOID);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        final View topScrim = new View(this);
        GradientDrawable scrimBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF505070B, 0xC405070B, 0x0005070B}
        );
        topScrim.setBackground(scrimBg);
        topScrim.setClickable(false);
        topScrim.setFocusable(false);
        final FrameLayout.LayoutParams scrimLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dpInt(54),
                Gravity.TOP
        );

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        final int padH = dpInt(18);
        final int baseTop = dpInt(16);
        final int baseBottom = dpInt(28);
        root.setPadding(padH, baseTop + dpInt(28), padH, baseBottom + dpInt(20));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            frame.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    int topInset = insets.getInsets(WindowInsets.Type.statusBars()).top;
                    int bottomInset = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                    root.setPadding(padH, topInset + baseTop, padH, bottomInset + baseBottom);
                    scrimLp.height = topInset + dpInt(22);
                    topScrim.setLayoutParams(scrimLp);
                    return insets;
                }
            });
        }

        // 1. Spatial Cosmic Hero + Animated Gemini Medallion
        createHeroSection();

        // 2. 2x2 Bento Live Telemetry Grid + Shizuku Control Bar
        createBentoDashboard();

        // 3. Command Deck (Primary Aurora CTA + Circle to Search / Lens + Hardware Shortcuts)
        createCommandDeck();

        // 4. Interactive Behavior Switches with Custom OriginOS-7 Pill Toggles
        createSettingsCard();

        // 5. Quick Settings Tiles (Android 13+ One-Tap Adder)
        createTilesCard();

        // 6. OriginOS 7 System Gestures & Lock Screen Shield
        createOriginIntegrationCard();

        // 7. KAI STUDIO Signature Footer
        createStudioFooter();

        scroll.addView(root);
        frame.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));
        frame.addView(topScrim, scrimLp);
        setContentView(frame);

        // Subtle entrance fade-up
        root.setAlpha(0f);
        root.setTranslationY(dpInt(14));
        root.animate().alpha(1f).translationY(0f).setDuration(320L).start();
    }

    private void configureEdgeToEdgeWindow() {
        try {
            Window w = getWindow();
            if (w == null) {
                return;
            }
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                w.setDecorFitsSystemWindows(false);
                WindowInsetsController ic = w.getInsetsController();
                if (ic != null) {
                    ic.setSystemBarsAppearance(
                            0,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    );
                }
            } else {
                w.getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                );
            }
        } catch (Throwable ignored) {
        }
    }

    private final Runnable serviceStateCallback = new Runnable() {
        @Override
        public void run() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        updateStatusIndicators();
                    }
                }
            });
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        GeminiPowerService.statusListener = serviceStateCallback;
        TriggerActivity.ensureSystemSettingsIfPermitted(this);
        updateStatusIndicators();
        if (root != null) {
            root.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        updateStatusIndicators();
                    }
                }
            }, 350L);
        }
    }

    @Override
    protected void onDestroy() {
        if (GeminiPowerService.statusListener == serviceStateCallback) {
            GeminiPowerService.statusListener = null;
        }
        super.onDestroy();
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener);
            Shizuku.removeBinderDeadListener(binderDeadListener);
            Shizuku.removeRequestPermissionResultListener(requestPermissionResultListener);
        } catch (Throwable ignored) {
        }
    }

    private void createHeroSection() {
        LinearLayout heroBox = new LinearLayout(this);
        heroBox.setOrientation(LinearLayout.VERTICAL);
        heroBox.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        heroLp.setMargins(0, 0, 0, dpInt(18));
        heroBox.setLayoutParams(heroLp);

        // KAI STUDIO Eyebrow Pill (compact centered capsule)
        TextView eyebrow = new TextView(this);
        eyebrow.setText("✦  KAI STUDIO  ·  ORIGINOS SYSTEM BRIDGE");
        eyebrow.setTextSize(10.5f);
        eyebrow.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        eyebrow.setLetterSpacing(0.11f);
        eyebrow.setTextColor(COL_AMBER);
        eyebrow.setGravity(Gravity.CENTER);
        eyebrow.setPadding(dpInt(15), dpInt(6), dpInt(15), dpInt(6));
        eyebrow.setBackground(EliteUiComponents.glassSurface(dp, 0x1AF5A642, 0x44F5A642, 999f));
        eyebrow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        heroBox.addView(eyebrow);

        // Animated Cosmic Orb & App Medallion
        Drawable iconDr = null;
        try {
            iconDr = getDrawable(R.drawable.ic_launcher);
        } catch (Throwable ignored) {
        }
        heroOrbView = new EliteUiComponents.CosmicHeroOrbView(this, iconDr);
        LinearLayout.LayoutParams orbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpInt(172)
        );
        orbLp.setMargins(0, dpInt(2), 0, 0);
        heroOrbView.setLayoutParams(orbLp);
        heroBox.addView(heroOrbView);

        // Gradient Wordmark
        final TextView title = new TextView(this);
        title.setText("GEMINI BY KAISER");
        title.setTextSize(25f);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        title.setLetterSpacing(0.05f);
        title.setTextColor(COL_INK);
        title.setGravity(Gravity.CENTER);
        title.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                int w = right - left;
                if (w > 0) {
                    title.getPaint().setShader(new LinearGradient(
                            0f, 0f, w, 0f,
                            new int[]{0xFFFFFFFF, 0xFF93C5FD, 0xFFC4B5FD, 0xFFFDE68A},
                            new float[]{0f, 0.42f, 0.76f, 1f},
                            Shader.TileMode.CLAMP
                    ));
                    title.invalidate();
                }
            }
        });
        heroBox.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Нативный голосовой оверлей Gemini и Circle to Search\nдля Vivo & iQOO без Root  ·  v3.3.0 Ultimate");
        subtitle.setTextSize(12.5f);
        subtitle.setTextColor(COL_MUTED);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setLineSpacing(0f, 1.22f);
        subtitle.setPadding(dpInt(12), dpInt(5), dpInt(12), dpInt(12));
        heroBox.addView(subtitle);

        // Live Hero Status Pill (compact centered capsule)
        heroStatusPill = new LinearLayout(this);
        heroStatusPill.setOrientation(LinearLayout.HORIZONTAL);
        heroStatusPill.setGravity(Gravity.CENTER_VERTICAL);
        heroStatusPill.setPadding(dpInt(15), dpInt(8), dpInt(16), dpInt(8));
        heroStatusPill.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        heroStatusDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dpInt(8), dpInt(8));
        dotLp.setMargins(0, 0, dpInt(9), 0);
        heroStatusDot.setLayoutParams(dotLp);
        heroStatusPill.addView(heroStatusDot);

        heroStatusText = new TextView(this);
        heroStatusText.setTextSize(12.5f);
        heroStatusText.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        heroStatusPill.addView(heroStatusText);

        EliteUiComponents.attachPressPhysics(heroStatusPill, 0.96f);
        heroStatusPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (GeminiPowerService.instance == null) {
                    openAccessibilitySettings();
                } else {
                    TriggerActivity.launchGeminiOverlay(InfoActivity.this);
                }
            }
        });
        heroBox.addView(heroStatusPill);

        root.addView(heroBox);
    }

    private void createBentoDashboard() {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        secLp.setMargins(0, 0, 0, dpInt(16));
        section.setLayoutParams(secLp);

        section.addView(createEyebrowHeader("01  ·  ДИАГНОСТИКА КОНТУРА", "Состояние системных модулей в реальном времени"));

        int gap = dpInt(10);

        // Row 1: Accessibility Bridge | Native Circle to Search
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        r1Lp.setMargins(0, 0, 0, gap);
        row1.setLayoutParams(r1Lp);

        tvBentoA11yVal = new TextView(this);
        tvBentoA11ySub = new TextView(this);
        bentoA11yCard = createBentoTile(
                EliteUiComponents.ICON_POWER,
                COL_EMERALD,
                "Служба питания",
                tvBentoA11yVal,
                tvBentoA11ySub,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openAccessibilitySettings();
                    }
                }
        );
        LinearLayout.LayoutParams leftLp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        leftLp1.setMargins(0, 0, gap / 2, 0);
        bentoA11yCard.setLayoutParams(leftLp1);
        row1.addView(bentoA11yCard);

        tvBentoCtsVal = new TextView(this);
        tvBentoCtsSub = new TextView(this);
        LinearLayout bentoCts = createBentoTile(
                EliteUiComponents.ICON_SEARCH_LENS,
                COL_CYAN,
                "Circle to Search",
                tvBentoCtsVal,
                tvBentoCtsSub,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        finish();
                        overridePendingTransition(0, 0);
                        startActivity(new Intent(InfoActivity.this, ScreenSearchActivity.class));
                    }
                }
        );
        LinearLayout.LayoutParams rightLp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        rightLp1.setMargins(gap / 2, 0, 0, 0);
        bentoCts.setLayoutParams(rightLp1);
        row1.addView(bentoCts);
        section.addView(row1);

        // Row 2: Native VoiceInteraction | Shizuku Privilege Engine
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        tvBentoVoiceVal = new TextView(this);
        tvBentoVoiceSub = new TextView(this);
        LinearLayout bentoVoice = createBentoTile(
                EliteUiComponents.ICON_MIC_WAVE,
                COL_VIOLET,
                "Голосовое ядро",
                tvBentoVoiceVal,
                tvBentoVoiceSub,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        TriggerActivity.launchGeminiOverlay(InfoActivity.this);
                    }
                }
        );
        LinearLayout.LayoutParams leftLp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        leftLp2.setMargins(0, 0, gap / 2, 0);
        bentoVoice.setLayoutParams(leftLp2);
        row2.addView(bentoVoice);

        tvBentoShizukuVal = new TextView(this);
        tvBentoShizukuSub = new TextView(this);
        LinearLayout bentoShizuku = createBentoTile(
                EliteUiComponents.ICON_SHIZUKU_BOLT,
                COL_AMBER,
                "Контур Shizuku",
                tvBentoShizukuVal,
                tvBentoShizukuSub,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOrDownloadShizuku();
                    }
                }
        );
        LinearLayout.LayoutParams rightLp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        rightLp2.setMargins(gap / 2, 0, 0, 0);
        bentoShizuku.setLayoutParams(rightLp2);
        row2.addView(bentoShizuku);
        section.addView(row2);

        // Contextual Shizuku Action Bar
        shizukuActionsContainer = new LinearLayout(this);
        shizukuActionsContainer.setOrientation(LinearLayout.VERTICAL);
        shizukuActionsContainer.setPadding(0, dpInt(10), 0, 0);
        section.addView(shizukuActionsContainer);

        root.addView(section);
        updateStatusIndicators();
    }

    private LinearLayout createBentoTile(int iconType, int accent, String label,
                                         TextView tvValue, TextView tvSub, View.OnClickListener onClick) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        int p = dpInt(14);
        tile.setPadding(p, p, p, p);
        tile.setBackground(EliteUiComponents.glassSurface(dp, COL_CARD, COL_BORDER, 18f));
        tile.setClickable(true);
        EliteUiComponents.attachPressPhysics(tile, 0.97f);
        tile.setOnClickListener(onClick);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        EliteUiComponents.VectorBadgeView badge = new EliteUiComponents.VectorBadgeView(this, iconType, accent, 32);
        topRow.addView(badge);

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextSize(12f);
        tvLabel.setTextColor(COL_MUTED);
        tvLabel.setPadding(dpInt(9), 0, 0, 0);
        tvLabel.setSingleLine(true);
        tvLabel.setEllipsize(TextUtils.TruncateAt.END);
        topRow.addView(tvLabel);

        tile.addView(topRow);

        tvValue.setTextSize(14.5f);
        tvValue.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvValue.setTextColor(COL_INK);
        tvValue.setPadding(0, dpInt(10), 0, dpInt(2));
        tvValue.setSingleLine(true);
        tvValue.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(tvValue);

        tvSub.setTextSize(11.5f);
        tvSub.setTextColor(COL_DIM);
        tvSub.setSingleLine(true);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(tvSub);

        return tile;
    }

    private void createCommandDeck() {
        LinearLayout card = createCardContainer();
        card.addView(createEyebrowHeader("02  ·  КОМАНДНЫЙ ПУЛЬТ", "Мгновенная проверка функций и системных вызовов"));

        // Primary Hero CTA: Launch Gemini Voice Overlay
        LinearLayout primaryCta = new LinearLayout(this);
        primaryCta.setOrientation(LinearLayout.HORIZONTAL);
        primaryCta.setGravity(Gravity.CENTER_VERTICAL);
        primaryCta.setPadding(dpInt(16), dpInt(15), dpInt(16), dpInt(15));
        primaryCta.setBackground(EliteUiComponents.gradientSurface(
                dp,
                new int[]{0xFF1D4ED8, 0xFF5B21B6, 0xFF6D28D9},
                0x6693C5FD,
                16f
        ));
        LinearLayout.LayoutParams ctaLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        ctaLp.setMargins(0, 0, 0, dpInt(10));
        primaryCta.setLayoutParams(ctaLp);
        primaryCta.setClickable(true);
        EliteUiComponents.attachPressPhysics(primaryCta, 0.97f);
        primaryCta.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TriggerActivity.launchGeminiOverlay(InfoActivity.this);
            }
        });

        EliteUiComponents.VectorBadgeView ctaBadge = new EliteUiComponents.VectorBadgeView(
                this, EliteUiComponents.ICON_SPARKLE, 0xFFFFFFFF, 40
        );
        primaryCta.addView(ctaBadge);

        LinearLayout ctaTextCol = new LinearLayout(this);
        ctaTextCol.setOrientation(LinearLayout.VERTICAL);
        ctaTextCol.setPadding(dpInt(13), 0, dpInt(8), 0);
        ctaTextCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView ctaTitle = new TextView(this);
        ctaTitle.setText("Запустить голосовой оверлей Gemini");
        ctaTitle.setTextSize(14.5f);
        ctaTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        ctaTitle.setTextColor(Color.WHITE);
        ctaTextCol.addView(ctaTitle);

        TextView ctaSub = new TextView(this);
        ctaSub.setText("Нативный FloatyActivity · Авто-микрофон · 0 мс лаг");
        ctaSub.setTextSize(11.5f);
        ctaSub.setTextColor(0xFFDbeafe);
        ctaSub.setPadding(0, dpInt(2), 0, 0);
        ctaTextCol.addView(ctaSub);
        primaryCta.addView(ctaTextCol);

        TextView ctaArrow = new TextView(this);
        ctaArrow.setText("›");
        ctaArrow.setTextSize(22f);
        ctaArrow.setTextColor(0xCCFFFFFF);
        primaryCta.addView(ctaArrow);

        card.addView(primaryCta);

        // 2-Column Visual Search Actions: Circle to Search & Google Lens
        int gap = dpInt(10);
        LinearLayout dualRow = new LinearLayout(this);
        dualRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dualLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        dualLp.setMargins(0, 0, 0, dpInt(10));
        dualRow.setLayoutParams(dualLp);

        LinearLayout btnCts = createActionMiniCard(
                EliteUiComponents.ICON_SEARCH_LENS,
                COL_CYAN,
                "Circle to Search",
                "Обвести и найти",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        finish();
                        overridePendingTransition(0, 0);
                        startActivity(new Intent(InfoActivity.this, ScreenSearchActivity.class));
                    }
                }
        );
        LinearLayout.LayoutParams dLeft = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        dLeft.setMargins(0, 0, gap / 2, 0);
        btnCts.setLayoutParams(dLeft);
        dualRow.addView(btnCts);

        LinearLayout btnLens = createActionMiniCard(
                EliteUiComponents.ICON_CAMERA_LENS,
                COL_TEAL,
                "Google Объектив",
                "Поиск по скриншоту",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (GeminiPowerService.instance == null) {
                            Toast.makeText(InfoActivity.this, "Сначала включите службу Gemini Power в Спец. возможностях", Toast.LENGTH_LONG).show();
                            return;
                        }
                        GeminiPowerService.triggerLensScreenSearch(InfoActivity.this);
                    }
                }
        );
        LinearLayout.LayoutParams dRight = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        dRight.setMargins(gap / 2, 0, 0, 0);
        btnLens.setLayoutParams(dRight);
        dualRow.addView(btnLens);
        card.addView(dualRow);

        // 3-Column Utility Strip: Hi Jovi | Double Press Vivo | Power Off Menu
        LinearLayout triRow = new LinearLayout(this);
        triRow.setOrientation(LinearLayout.HORIZONTAL);
        triRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        View pillJovi = createCompactUtilityPill("Голос Jovi", COL_CYAN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent();
                    i.setComponent(new ComponentName("com.vivo.voicewakeup", "com.vivo.voicewakeup.activities.WakeupSettingsActivity"));
                    startActivity(i);
                } catch (Throwable t) {
                    Toast.makeText(InfoActivity.this, "Модуль голосового пробуждения не найден", Toast.LENGTH_SHORT).show();
                }
            }
        });
        LinearLayout.LayoutParams t1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        t1.setMargins(0, 0, dpInt(6), 0);
        pillJovi.setLayoutParams(t1);
        triRow.addView(pillJovi);

        View pillWallet = createCompactUtilityPill("Двойной клик", COL_BLUE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent();
                    i.setComponent(new ComponentName("com.vivo.wallet", "com.vivo.pay.swing.activity.ShortCutSettingActivity"));
                    startActivity(i);
                } catch (Throwable t) {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
            }
        });
        LinearLayout.LayoutParams t2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        t2.setMargins(dpInt(3), 0, dpInt(3), 0);
        pillWallet.setLayoutParams(t2);
        triRow.addView(pillWallet);

        View pillShutdown = createCompactUtilityPill("Выключение", COL_ROSE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!GeminiPowerService.showSystemPowerDialog()) {
                    Toast.makeText(InfoActivity.this, "Сначала включите службу в Спец. возможностях", Toast.LENGTH_LONG).show();
                }
            }
        });
        LinearLayout.LayoutParams t3 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        t3.setMargins(dpInt(6), 0, 0, 0);
        pillShutdown.setLayoutParams(t3);
        triRow.addView(pillShutdown);

        card.addView(triRow);
        root.addView(card);
    }

    private LinearLayout createActionMiniCard(int iconType, int accent, String title, String sub, View.OnClickListener onClick) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dpInt(13);
        box.setPadding(p, p, p, p);
        box.setBackground(EliteUiComponents.glassSurface(dp, COL_CARD_ELEVATED, COL_BORDER_HIGHLIGHT, 15f));
        box.setClickable(true);
        EliteUiComponents.attachPressPhysics(box, 0.96f);
        box.setOnClickListener(onClick);

        box.addView(new EliteUiComponents.VectorBadgeView(this, iconType, accent, 34));

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(13.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(COL_INK);
        tvT.setPadding(0, dpInt(9), 0, dpInt(2));
        tvT.setSingleLine(true);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(sub);
        tvS.setTextSize(11.5f);
        tvS.setTextColor(COL_MUTED);
        tvS.setSingleLine(true);
        tvS.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(tvS);

        return box;
    }

    private TextView createCompactUtilityPill(String label, int accentColor, View.OnClickListener onClick) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(accentColor);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(dpInt(8), dpInt(11), dpInt(8), dpInt(11));
        tv.setBackground(EliteUiComponents.glassSurface(
                dp,
                (accentColor & 0x00FFFFFF) | 0x16000000,
                (accentColor & 0x00FFFFFF) | 0x42000000,
                12f
        ));
        tv.setClickable(true);
        EliteUiComponents.attachPressPhysics(tv, 0.95f);
        tv.setOnClickListener(onClick);
        return tv;
    }

    private void createSettingsCard() {
        LinearLayout card = createCardContainer();
        card.addView(createEyebrowHeader("03  ·  ИНТЕЛЛЕКТУАЛЬНЫЕ ЖЕСТЫ", "Тонкая настройка перехвата клавиш и голосового ответа"));

        card.addView(createSwitchRow(
                EliteUiComponents.ICON_HAPTIC,
                COL_AMBER,
                "Тактильный виброотклик",
                "Короткий щелчок линейного вибромотора при срабатывании жестов",
                GeminiPowerService.PREF_HAPTIC,
                true,
                true
        ));

        card.addView(createSwitchRow(
                EliteUiComponents.ICON_WALLET_CTS,
                COL_CYAN,
                "Двойной клик питания → Circle to Search",
                "Мгновенный перехват китайского Vivo Wallet на поиск по экрану",
                GeminiPowerService.PREF_WALLET_CTS,
                true,
                true
        ));

        card.addView(createSwitchRow(
                EliteUiComponents.ICON_SPEAKER_TTS,
                COL_VIOLET,
                "Авто-озвучка ответов (Auto-TTS)",
                "Автоматическое чтение ответа Gemini вслух после вашей фразы",
                GeminiPowerService.PREF_AUTO_TTS,
                true,
                true
        ));

        card.addView(createSwitchRow(
                EliteUiComponents.ICON_POWER,
                COL_ROSE,
                "Двойное удержание → Выключение",
                "Повторное удержание открывает штатное меню питания и перезагрузки",
                GeminiPowerService.PREF_DOUBLE_POWER_MENU,
                true,
                true
        ));

        card.addView(createSwitchRow(
                EliteUiComponents.ICON_SCAN_VTOUCH,
                COL_EMERALD,
                "Перехват VTouch → Circle to Search",
                "Замена китайского распознавания экрана VTouch на глобальный поиск",
                GeminiPowerService.PREF_VTOUCH_CTS,
                true,
                false
        ));

        root.addView(card);
    }

    private void createTilesCard() {
        LinearLayout card = createCardContainer();
        card.addView(createEyebrowHeader("04  ·  ШТОРКА БЫСТРЫХ НАСТРОЕК", "Добавление системных плиток OriginOS в одно касание"));

        int gap = dpInt(10);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout tileGemini = createActionMiniCard(
                EliteUiComponents.ICON_TILE_PLUS,
                COL_BLUE,
                "+ Gemini Оверлей",
                "Добавить в шторку",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(GeminiTileService.class, "Gemini Оверлей");
                    }
                }
        );
        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        lpL.setMargins(0, 0, gap / 2, 0);
        tileGemini.setLayoutParams(lpL);
        row.addView(tileGemini);

        LinearLayout tileCts = createActionMiniCard(
                EliteUiComponents.ICON_TILE_PLUS,
                COL_VIOLET,
                "+ Circle to Search",
                "Добавить в шторку",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(CircleTileService.class, "Circle to Search");
                    }
                }
        );
        LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        lpR.setMargins(gap / 2, 0, 0, 0);
        tileCts.setLayoutParams(lpR);
        row.addView(tileCts);

        card.addView(row);
        root.addView(card);
    }

    private void createOriginIntegrationCard() {
        LinearLayout card = createCardContainer();
        card.addView(createEyebrowHeader("05  ·  ИНТЕГРАЦИЯ С ORIGINOS 7", "Системные жесты Vivo и работа на экране блокировки"));

        // Frosted step-by-step guide inset
        LinearLayout guideBox = new LinearLayout(this);
        guideBox.setOrientation(LinearLayout.VERTICAL);
        int gp = dpInt(13);
        guideBox.setPadding(gp, gp, gp, gp);
        guideBox.setBackground(EliteUiComponents.glassSurface(dp, 0xFF080D18, 0xFF1A2742, 14f));
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        gLp.setMargins(0, 0, 0, dpInt(12));
        guideBox.setLayoutParams(gLp);

        guideBox.addView(createStepGuideRow(
                "01",
                "Удержание питания 0.5 сек → Gemini",
                "Настройки → Ярлыки и спец. возможности → Кнопка питания → выберите «Jovi» (перехватывается мгновенно)."
        ));

        View sep = new View(this);
        sep.setBackgroundColor(0xFF162136);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1
        );
        sepLp.setMargins(0, dpInt(9), 0, dpInt(9));
        sep.setLayoutParams(sepLp);
        guideBox.addView(sep);

        guideBox.addView(createStepGuideRow(
                "02",
                "Двойной тап по крышке (Back Tap)",
                "Настройки → Ярлыки и спец. возможности → Быстрое действие / Тап по крышке → выберите «Gemini by kaiser»."
        ));

        card.addView(guideBox);

        card.addView(createSleekActionRow(
                EliteUiComponents.ICON_SHIELD_LOCK,
                COL_CYAN,
                "Google на экране блокировки",
                "Разрешить показ оверлея поверх блокировки",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOriginPermissions("com.google.android.googlequicksearchbox");
                    }
                }
        ));

        card.addView(createSleekActionRow(
                EliteUiComponents.ICON_SHIELD_LOCK,
                COL_VIOLET,
                "Разрешения Gemini by kaiser в OriginOS",
                "Автозапуск, окна из фона и экран блокировки",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOriginPermissions(getPackageName());
                    }
                }
        ));

        card.addView(createSleekActionRow(
                EliteUiComponents.ICON_SLIDERS,
                COL_EMERALD,
                "Специальные возможности Android",
                "Управление службой Gemini & Circle to Search",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openAccessibilitySettings();
                    }
                }
        ));

        card.addView(createSleekActionRow(
                EliteUiComponents.ICON_SHIZUKU_BOLT,
                COL_AMBER,
                "Снять ограничение тумблера (О приложении → ⋮)",
                "Если переключатель спецвозможностей неактивен после APK-установки",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            Toast.makeText(
                                    InfoActivity.this,
                                    "Нажмите ⋮ в правом верхнем углу → «Разрешить ограниченные настройки»",
                                    Toast.LENGTH_LONG
                            ).show();
                            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            i.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        } catch (Throwable ignored) {
                        }
                    }
                }
        ));

        root.addView(card);
    }

    private LinearLayout createStepGuideRow(String num, String title, String desc) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);

        TextView tvNum = new TextView(this);
        tvNum.setText(num);
        tvNum.setTextSize(11f);
        tvNum.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvNum.setTextColor(COL_AMBER);
        tvNum.setGravity(Gravity.CENTER);
        tvNum.setPadding(dpInt(8), dpInt(4), dpInt(8), dpInt(4));
        tvNum.setBackground(EliteUiComponents.glassSurface(dp, 0x1AF5A642, 0x40F5A642, 8f));
        row.addView(tvNum);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dpInt(10), 0, 0, 0);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(13f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(COL_INK);
        col.addView(tvT);

        TextView tvD = new TextView(this);
        tvD.setText(desc);
        tvD.setTextSize(11.5f);
        tvD.setTextColor(COL_MUTED);
        tvD.setLineSpacing(0f, 1.2f);
        tvD.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvD);

        row.addView(col);
        return row;
    }

    private LinearLayout createSleekActionRow(int iconType, int accent, String title, String sub, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(12), dpInt(11), dpInt(14), dpInt(11));
        row.setBackground(EliteUiComponents.glassSurface(dp, COL_CARD_ELEVATED, COL_BORDER, 14f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, dpInt(4), 0, dpInt(4));
        row.setLayoutParams(lp);
        row.setClickable(true);
        EliteUiComponents.attachPressPhysics(row, 0.97f);
        row.setOnClickListener(onClick);

        row.addView(new EliteUiComponents.VectorBadgeView(this, iconType, accent, 36));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dpInt(12), 0, dpInt(8), 0);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(13.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(sub);
        tvS.setTextSize(11.5f);
        tvS.setTextColor(COL_MUTED);
        tvS.setPadding(0, dpInt(1), 0, 0);
        col.addView(tvS);

        row.addView(col);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20f);
        chevron.setTextColor(COL_DIM);
        row.addView(chevron);

        return row;
    }

    private void createStudioFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER_HORIZONTAL);
        footer.setPadding(dpInt(8), dpInt(10), dpInt(8), dpInt(8));

        TextView sig = new TextView(this);
        sig.setText("KAI STUDIO  ·  ENGINEERED BY KAISER");
        sig.setTextSize(11f);
        sig.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        sig.setLetterSpacing(0.12f);
        sig.setTextColor(COL_DIM);
        sig.setGravity(Gravity.CENTER);
        footer.addView(sig);

        LinearLayout linksRow = new LinearLayout(this);
        linksRow.setOrientation(LinearLayout.HORIZONTAL);
        linksRow.setGravity(Gravity.CENTER);
        linksRow.setPadding(0, dpInt(10), 0, dpInt(6));

        linksRow.addView(createFooterChip("kaistudio.ru", COL_AMBER, "https://kaistudio.ru/projects#gemini-originos"));
        linksRow.addView(createFooterSpacer());
        linksRow.addView(createFooterChip("GitHub · MIT", COL_CYAN, "https://github.com/kaiser10669-svg/gemini-origin-os"));
        linksRow.addView(createFooterSpacer());
        linksRow.addView(createFooterChip("YouTube", COL_VIOLET, "https://youtube.com/@KaiserReichDragon"));

        footer.addView(linksRow);
        root.addView(footer);
    }

    private View createFooterSpacer() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(dpInt(8), 1));
        return v;
    }

    private TextView createFooterChip(String label, int color, final String url) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(11.5f);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        chip.setTextColor(color);
        chip.setPadding(dpInt(12), dpInt(6), dpInt(12), dpInt(6));
        chip.setBackground(EliteUiComponents.glassSurface(
                dp,
                (color & 0x00FFFFFF) | 0x14000000,
                (color & 0x00FFFFFF) | 0x38000000,
                999f
        ));
        chip.setClickable(true);
        EliteUiComponents.attachPressPhysics(chip, 0.95f);
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Throwable ignored) {
                }
            }
        });
        return chip;
    }

    private void updateStatusIndicators() {
        if (tvBentoA11yVal == null) {
            return;
        }
        boolean a11yActive = GeminiPowerService.instance != null;
        boolean mictsInstalled = GeminiPowerService.isMictsInstalled(this);
        boolean shizukuInstalled = ShizukuHelper.isShizukuInstalled(this);
        boolean shizukuRunning = GeminiPowerService.isShizukuRunning(this);
        boolean shizukuPerm = ShizukuHelper.hasPermission();
        int triggers = GeminiPowerService.getTriggerCount();

        if (heroOrbView != null) {
            heroOrbView.setServiceActive(a11yActive);
        }

        if (heroStatusPill != null && heroStatusDot != null && heroStatusText != null) {
            int pillColor = a11yActive ? COL_EMERALD : COL_AMBER;
            heroStatusPill.setBackground(EliteUiComponents.glassSurface(
                    dp,
                    (pillColor & 0x00FFFFFF) | 0x1A000000,
                    (pillColor & 0x00FFFFFF) | 0x50000000,
                    999f
            ));
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(pillColor);
            heroStatusDot.setBackground(dotBg);
            heroStatusText.setTextColor(pillColor);
            heroStatusText.setText(a11yActive
                    ? "СИСТЕМНЫЙ МОСТ АКТИВЕН  ·  0 МС"
                    : "НАЖМИТЕ ДЛЯ ВКЛЮЧЕНИЯ СЛУЖБЫ");
        }

        // Tile 1: Accessibility
        tvBentoA11yVal.setText(a11yActive ? "АКТИВНА" : "ВЫКЛЮЧЕНА");
        tvBentoA11yVal.setTextColor(a11yActive ? COL_EMERALD : COL_ROSE);
        tvBentoA11ySub.setText(a11yActive ? "Кнопка питания · 0.5 с" : "Нажмите, чтобы включить");
        if (bentoA11yCard != null) {
            bentoA11yCard.setBackground(EliteUiComponents.glassSurface(
                    dp,
                    COL_CARD,
                    a11yActive ? 0x5510B981 : 0x66EF4444,
                    18f
            ));
        }

        // Tile 2: Circle to Search
        tvBentoCtsVal.setText("НАТИВНЫЙ");
        tvBentoCtsVal.setTextColor(COL_CYAN);
        tvBentoCtsSub.setText(mictsInstalled ? "Ядро v3.3 + MiCTS" : "Встроен в ядро v3.3");

        // Tile 3: Voice Engine
        tvBentoVoiceVal.setText("ГОТОВ");
        tvBentoVoiceVal.setTextColor(0xFFC4B5FD);
        tvBentoVoiceSub.setText(triggers > 0 ? ("Вызовов за сеанс: " + triggers) : "Google 17.80+ · Прямой IPC");

        // Tile 4: Shizuku
        if (!shizukuInstalled) {
            tvBentoShizukuVal.setText("ОПЦИОНАЛЬНО");
            tvBentoShizukuVal.setTextColor(COL_MUTED);
            tvBentoShizukuSub.setText(a11yActive ? "Не требуется (всё ок)" : "Авто-настройка без ПК");
        } else if (shizukuRunning) {
            tvBentoShizukuVal.setText(shizukuPerm ? "АКТИВЕН" : "ЖДЁТ ДОСТУП");
            tvBentoShizukuVal.setTextColor(shizukuPerm ? COL_EMERALD : COL_AMBER);
            tvBentoShizukuSub.setText(shizukuPerm ? "Готов к авто-настройке" : "Выдайте право в 1 клик");
        } else {
            tvBentoShizukuVal.setText("ОСТАНОВЛЕН");
            tvBentoShizukuVal.setTextColor(COL_MUTED);
            tvBentoShizukuSub.setText(a11yActive ? "Не влияет на Gemini" : "Откройте Shizuku");
        }

        updateShizukuControls(shizukuInstalled, shizukuRunning, shizukuPerm, a11yActive);
    }

    private void updateShizukuControls(boolean installed, boolean running, boolean permitted, boolean a11yActive) {
        if (shizukuActionsContainer == null) {
            return;
        }
        shizukuActionsContainer.removeAllViews();

        if (running && permitted) {
            shizukuActionsContainer.addView(createSleekActionRow(
                    EliteUiComponents.ICON_SHIZUKU_BOLT,
                    COL_EMERALD,
                    "Авто-настройка в 1 клик через Shizuku",
                    "Выдать WRITE_SECURE_SETTINGS, Doze Whitelist и активировать кнопку питания",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            handleShizukuAutoConfig();
                        }
                    }
            ));
        } else if (running) {
            shizukuActionsContainer.addView(createSleekActionRow(
                    EliteUiComponents.ICON_SHIZUKU_BOLT,
                    COL_AMBER,
                    "Выдать разрешение Shizuku",
                    "Разрешить настройку системных параметров без ПК",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
                        }
                    }
            ));
        } else if (!a11yActive) {
            shizukuActionsContainer.addView(createSleekActionRow(
                    EliteUiComponents.ICON_SHIZUKU_BOLT,
                    COL_MUTED,
                    installed ? "Открыть Shizuku для запуска сервера" : "Скачать Shizuku (настройка без ПК)",
                    installed ? "Запустите сервер по Беспроводной отладке" : "Официальный сайт shizuku.rikka.app",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            openOrDownloadShizuku();
                        }
                    }
            ));
        }
    }

    private void openOrDownloadShizuku() {
        try {
            if (ShizukuHelper.isShizukuInstalled(this)) {
                Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                if (i != null) {
                    startActivity(i);
                    return;
                }
            }
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app")));
        } catch (Throwable ignored) {
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Throwable ignored) {
        }
    }

    private void handleShizukuAutoConfig() {
        final ProgressDialog pd = new ProgressDialog(this);
        pd.setTitle("Авто-настройка Shizuku");
        pd.setMessage("Применение системных разрешений и служб...");
        pd.setCancelable(false);
        pd.show();

        ShizukuHelper.runAutoConfigure(this, new ShizukuHelper.AutoConfigCallback() {
            @Override
            public void onProgress(final String message) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        try {
                            if (pd.isShowing()) {
                                pd.setMessage(message);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }

            @Override
            public void onComplete(final boolean success, final String message) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        try {
                            if (pd.isShowing()) {
                                pd.dismiss();
                            }
                        } catch (Throwable ignored) {
                        }
                        updateStatusIndicators();

                        AlertDialog.Builder builder = new AlertDialog.Builder(InfoActivity.this);
                        if (success) {
                            builder.setTitle("Настройка завершена");
                            builder.setMessage(
                                    "Все системные параметры применены через Shizuku:\n\n" +
                                    "• WRITE_SECURE_SETTINGS выдано\n" +
                                    "• Окна поверх других приложений включены\n" +
                                    "• Энергосбережение отключено для Google и Gemini\n" +
                                    "• Служба Gemini Power активирована\n" +
                                    "• Удержание питания перенаправлено на Gemini\n\n" +
                                    "Всё готово к автономной работе без ПК."
                            );
                            builder.setPositiveButton("Отлично", null);
                        } else {
                            builder.setTitle("Ошибка авто-настройки");
                            builder.setMessage(message);
                            builder.setPositiveButton("Понятно", null);
                        }
                        builder.show();
                    }
                });
            }
        });
    }

    private void requestAddTile(Class<?> tileServiceClass, final String tileLabel) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                StatusBarManager sbm = (StatusBarManager) getSystemService(Context.STATUS_BAR_SERVICE);
                if (sbm != null) {
                    ComponentName comp = new ComponentName(this, tileServiceClass);
                    sbm.requestAddTileService(
                            comp,
                            tileLabel,
                            Icon.createWithResource(this, R.drawable.ic_launcher),
                            getMainExecutor(),
                            new Consumer<Integer>() {
                                @Override
                                public void accept(Integer result) {
                                    if (result != null && result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                                        Toast.makeText(InfoActivity.this, "Плитка «" + tileLabel + "» добавлена в шторку", Toast.LENGTH_SHORT).show();
                                    }
                                }
                            }
                    );
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        Toast.makeText(this, "Откройте шторку → Редактировать → перетащите плитку «" + tileLabel + "»", Toast.LENGTH_LONG).show();
    }

    private void openOriginPermissions(String packageName) {
        try {
            Intent intent = new Intent("permission.intent.action.softPermissionDetail");
            intent.setPackage("com.vivo.permissionmanager");
            intent.putExtra("packagename", packageName);
            intent.putExtra("packageName", packageName);
            startActivity(intent);
            String message = getPackageName().equals(packageName)
                    ? "Включите Показ на экране блокировки, Окна из фона и Автозапуск"
                    : "Включите «Показ на экране блокировки» (Display on lock screen)";
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + packageName));
            startActivity(intent);
        }
    }

    private LinearLayout createCardContainer() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(EliteUiComponents.glassSurface(dp, COL_CARD, COL_BORDER, 20f));
        int p = dpInt(16);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardLp.setMargins(0, 0, 0, dpInt(16));
        card.setLayoutParams(cardLp);
        return card;
    }

    private LinearLayout createEyebrowHeader(String eyebrow, String sub) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpInt(2), 0, dpInt(2), dpInt(12));

        TextView tvEye = new TextView(this);
        tvEye.setText(eyebrow);
        tvEye.setTextSize(11f);
        tvEye.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvEye.setLetterSpacing(0.10f);
        tvEye.setTextColor(COL_AMBER);
        box.addView(tvEye);

        TextView tvSub = new TextView(this);
        tvSub.setText(sub);
        tvSub.setTextSize(12.5f);
        tvSub.setTextColor(COL_MUTED);
        tvSub.setPadding(0, dpInt(2), 0, 0);
        box.addView(tvSub);

        return box;
    }

    private LinearLayout createSwitchRow(int iconType, int accent, String title, String subtitle,
                                         final String prefKey, boolean defaultValue, boolean showDivider) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(2), dpInt(11), dpInt(2), dpInt(11));

        row.addView(new EliteUiComponents.VectorBadgeView(this, iconType, accent, 36));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        textLp.setMargins(dpInt(12), 0, dpInt(10), 0);
        textCol.setLayoutParams(textLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(13.8f);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvTitle.setTextColor(COL_INK);
        textCol.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(subtitle);
        tvSub.setTextSize(11.5f);
        tvSub.setTextColor(COL_MUTED);
        tvSub.setLineSpacing(0f, 1.15f);
        tvSub.setPadding(0, dpInt(2), 0, 0);
        textCol.addView(tvSub);

        row.addView(textCol);

        boolean currentVal = GeminiPowerService.isPrefEnabled(this, prefKey, defaultValue);
        final EliteUiComponents.EliteToggleView toggle = new EliteUiComponents.EliteToggleView(this, currentVal);
        toggle.setOnToggleListener(new EliteUiComponents.EliteToggleView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                GeminiPowerService.setPrefEnabled(InfoActivity.this, prefKey, checked);
                GeminiPowerService.performHaptic(InfoActivity.this);
            }
        });
        row.addView(toggle);

        // Allow tapping the whole row to toggle cleanly
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !toggle.isChecked();
                toggle.setChecked(next, true);
                GeminiPowerService.setPrefEnabled(InfoActivity.this, prefKey, next);
                GeminiPowerService.performHaptic(InfoActivity.this);
            }
        });

        wrapper.addView(row);

        if (showDivider) {
            View div = new View(this);
            div.setBackgroundColor(0xFF162136);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1
            );
            dLp.setMargins(dpInt(48), 0, 0, 0);
            div.setLayoutParams(dLp);
            wrapper.addView(div);
        }

        return wrapper;
    }

    private int dpInt(int v) {
        return (int) (v * dp + 0.5f);
    }
}
