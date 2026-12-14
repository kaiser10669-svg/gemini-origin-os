package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Vivo OriginOS-inspired On-Device AI Photo Eraser Pro Studio (v5.3.0):
 * - Mode 0 ("Умный выбор"): Tap or circle any object -> SlimSAM-77 snaps to exact silhouette -> LaMa FFC Pro erases cleanly
 * - Mode 1 ("Прохожие"): 1-tap YOLOX-s + SlimSAM people scan -> protects main subject, highlights all passers-by
 * - Mode 2 ("Кисть"): Precision manual brush + Mask Eraser ("Ластик")
 * - Instant Vivo-style Auto-Erase toggle ("Авто"), iridescent shimmer & smooth dissolve reveal
 * - 100% local on-device Apache 2.0 / MIT AI stack (zero VPN, zero cloud upload)
 */
public class AiEraserActivity extends Activity {

    public static final String EXTRA_INITIAL_TOOL = "extra_initial_tool";
    public static final String TOOL_SMART = "smart";
    public static final String TOOL_PEOPLE = "people";
    public static final String TOOL_PRIVACY = "privacy";
    public static final String TOOL_SCENE = "scene";
    public static final String TOOL_REPLACE = "replace";
    public static final String TOOL_STYLE = "style";

    private static final int REQ_PICK_IMAGE = 7201;
    private static final int MAX_DECODE_SIDE = 3840;
    private static final int MAX_HISTORY = 10;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicLong bitmapKeyGen = new AtomicLong(1L);

    private float dp;

    // UI References
    private AiEraserCanvasView canvasView;
    private LinearLayout emptyStateCard;
    private TextView emptyTitle;
    private TextView emptyHint;
    private boolean suiteReady;
    private TextView usePrivacy;
    private TextView openModels;
    private TextView tvFloatingHint;
    private LinearLayout modelDownloadPanel;
    private LinearLayout editorControlsPanel;
    private LinearLayout brushSubBar;
    private LinearLayout eraserModeBar;
    private LinearLayout studioModeBar;
    private LinearLayout studioGenPanel;
    private LinearLayout studioSubToolsRow;
    private HorizontalScrollView studioPresetsScroll;
    private LinearLayout studioPresetsRow;
    private LinearLayout ctaRow;

    private TextView tvProPill;
    private TextView tvStatusTelemetry;
    private TextView btnUndo;
    private TextView btnRedo;
    private TextView btnCompare;
    private TextView btnUltraToggle;
    private TextView btnAutoToggle;
    private TextView btnShare;
    private TextView btnSave;
    private AiModelManager.DownloadCallback suiteDownloadListener;
    private TextView btnErase;
    private TextView btnClearMask;
    private TextView btnBrushAdd;
    private TextView btnBrushTrim;
    private TextView tvBrushValue;
    private SeekBar brushSlider;

    // 4-Mode AI Studio Pro Switcher ("Ластик" | "Фон" | "Замена" | "Образ")
    private TextView studioTabEraser;
    private TextView studioTabScene;
    private TextView studioTabReplace;
    private TextView studioTabStyle;
    private int studioMode = AiPromptPresets.STUDIO_ERASER;

    // Studio Generative Controls (Scene Swap / Replace / Style Makeover)
    private TextView btnAutoSubject;
    private TextView btnStudioSmart;
    private TextView btnStudioBrush;
    private TextView btnFaceLockToggle;
    private TextView tvStrengthLabel;
    private SeekBar strengthSlider;
    private TextView tvStrengthVal;
    private EditText etPrompt;
    private TextView btnClearPrompt;
    private final int[] selectedPresetIdx = new int[]{0, 0, 0, 0};
    private final String[] savedPromptByMode = new String[]{"", "", "", ""};
    private float styleStrength = 0.72f;
    private boolean preserveFace = true;
    private RectF cachedFaceBoxImg = null;
    private long cachedFaceBitmapKey = -1L;

    // Eraser Sub-Mode tabs (Умный | Прохожие | Кисть | Блюр)
    private TextView tabSmart;
    private TextView tabPeople;
    private TextView tabBrush;
    private TextView tabPrivacy;
    private TextView btnPrivacyStyle;
    private int activeMode = AiEraserCanvasView.MODE_SMART;
    private boolean privacyModeActive = false;
    private boolean privacyMosaicStyle = false;
    private boolean autoEraseEnabled = true;
    private boolean useUltraDiffusion = false;

    // Model Suite Download UI
    private TextView tvModelTitle;
    private TextView tvModelStatus;
    private View modelProgressFill;
    private TextView btnDownloadModel;

    // Image & History State
    private Bitmap originalBitmap;
    private final List<Bitmap> history = new ArrayList<Bitmap>();
    private int historyIndex = -1;
    private long currentBitmapKey = 0L;
    private boolean isBusy = false;
    private boolean embeddingReady = false;
    private Runnable pendingAutoEraseRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        dp = getResources().getDisplayMetrics().density;
        AppTypography.warmUp(this);

        buildLayout();
        configureWindow();
        applyInitialToolFromIntent(getIntent());
        refreshLicenseBadge();
        refreshModelPanel();
        ProLicenseManager.syncIfDueAsync(this, 10_000L, new ProLicenseManager.ActivateCallback() {
            @Override
            public void onResult(boolean ok, String message, ProLicenseManager.LicenseStatus status) {
                if (!isFinishing() && !isDestroyed()) {
                    refreshLicenseBadge();
                    if (status != null && status.isPro) {
                        ProCelebrationDialog.showIfNeeded(AiEraserActivity.this);
                    }
                }
            }
        });

        Uri incomingUri = extractImageUri(getIntent());
        if (incomingUri != null) {
            loadImageFromUri(incomingUri);
        }
    }

    private void applyInitialToolFromIntent(Intent intent) {
        if (intent == null) return;
        selectInitialTool(intent.getStringExtra(EXTRA_INITIAL_TOOL));
    }

    private void selectInitialTool(String tool) {
        if (tool == null || tool.isEmpty()) return;
        if (TOOL_PRIVACY.equals(tool)) {
            emptyTitle.setText("Размытие");
            emptyHint.setText("Выберите снимок и закрасьте то, что хотите скрыть.");
            applyStudioMode(AiPromptPresets.STUDIO_ERASER, false);
            applyPrivacyModeUi();
        } else if (TOOL_PEOPLE.equals(tool)) {
            emptyTitle.setText("Убрать прохожих");
            emptyHint.setText("Выберите снимок, затем отметьте людей для удаления.");
            applyStudioMode(AiPromptPresets.STUDIO_ERASER, false);
            applyModeUi(AiEraserCanvasView.MODE_PEOPLE, false);
        } else if (TOOL_SCENE.equals(tool)) {
            emptyTitle.setText("Заменить фон");
            emptyHint.setText("Выберите снимок, выделите главный объект и задайте новый фон.");
            applyStudioMode(AiPromptPresets.STUDIO_SCENE, false);
        } else if (TOOL_REPLACE.equals(tool)) {
            emptyTitle.setText("Заменить объект");
            emptyHint.setText("Выберите снимок и отметьте область, которую хотите изменить.");
            applyStudioMode(AiPromptPresets.STUDIO_REPLACE, false);
        } else if (TOOL_STYLE.equals(tool)) {
            emptyTitle.setText("Изменить образ");
            emptyHint.setText("Выберите портрет и попробуйте один из готовых стилей.");
            applyStudioMode(AiPromptPresets.STUDIO_STYLE, false);
        } else if (TOOL_SMART.equals(tool)) {
            emptyTitle.setText("Умный ластик");
            emptyHint.setText("Выберите снимок и коснитесь объекта для удаления.");
            applyStudioMode(AiPromptPresets.STUDIO_ERASER, false);
            applyModeUi(AiEraserCanvasView.MODE_SMART, false);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyInitialToolFromIntent(intent);
        Uri uri = extractImageUri(intent);
        if (uri != null) {
            loadImageFromUri(uri);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelPendingAutoErase();
        if (suiteDownloadListener != null) {
            AiModelManager.removeDownloadListener(suiteDownloadListener);
            suiteDownloadListener = null;
        }
        // Note: do NOT cancel active ModelDownloadService downloads onDestroy so Ultra AI (1.23 GB)
        // keeps downloading cleanly in the background with notification progress!
        if (canvasView != null) {
            canvasView.release();
        }
        clearAllBitmaps();
        worker.shutdownNow();
        new Thread(new Runnable() {
            @Override
            public void run() {
                AiEraserEngine.releaseSession();
                AiSmartSegmenter.releaseAll();
                AiDiffusionUltraEngine.releaseAll();
            }
        }, "kai-ai-release").start();
    }

    private void configureWindow() {
        try {
            Window w = getWindow();
            if (w != null) {
                w.setStatusBarColor(Color.TRANSPARENT);
                w.setNavigationBarColor(Color.TRANSPARENT);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    w.setDecorFitsSystemWindows(false);
                    View decor = w.getDecorView();
                    WindowInsetsController c = decor != null ? decor.getWindowInsetsController() : null;
                    if (c != null) {
                        c.setSystemBarsAppearance(0,
                                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void buildLayout() {
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(EliteUiComponents.COL_BG);

        // 1. Top Studio Header Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dpInt(12), dpInt(10), dpInt(12), dpInt(10));
        topBar.setBackgroundColor(0xF00A0D15);

        TextView btnBack = createCircleIconBtn("‹");
        btnBack.setContentDescription("Назад");
        btnBack.setTextSize(22f);
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                finish();
            }
        });
        topBar.addView(btnBack);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.setMargins(dpInt(10), 0, dpInt(8), 0);
        titleCol.setLayoutParams(tcLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Фотостудия");
        tvTitle.setTextSize(15.5f);
        tvTitle.setTypeface(AppTypography.bold(this));
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        titleCol.addView(tvTitle);

        tvStatusTelemetry = new TextView(this);
        tvStatusTelemetry.setVisibility(View.GONE);
        tvStatusTelemetry.setTextSize(10.5f);
        tvStatusTelemetry.setTypeface(AppTypography.monoMedium(this));
        tvStatusTelemetry.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvStatusTelemetry.setSingleLine(true);
        tvStatusTelemetry.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleCol.addView(tvStatusTelemetry);
        topBar.addView(titleCol);

        // Pro / Trial Badge Pill
        tvProPill = new TextView(this);
        tvProPill.setText("ПРОБНЫХ: 5");
        tvProPill.setTextSize(10.8f);
        tvProPill.setTypeface(AppTypography.monoSemiBold(this));
        tvProPill.setPadding(dpInt(10), dpInt(6), dpInt(10), dpInt(6));
        tvProPill.setClickable(true);
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ppLp.setMargins(0, 0, dpInt(8), 0);
        tvProPill.setLayoutParams(ppLp);
        EliteUiComponents.attachPressPhysics(tvProPill, 0.95f);
        tvProPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                ProLicenseDialogs.showProLicenseDialog(AiEraserActivity.this, new Runnable() {
                    @Override
                    public void run() {
                        refreshLicenseBadge();
                    }
                });
            }
        });
        topBar.addView(tvProPill);

        // Quick Share Button (instant send to Telegram / WhatsApp / etc.)
        btnShare = createCircleIconBtn("↗");
        btnShare.setTextSize(15.5f);
        btnShare.setContentDescription("Поделиться снимком");
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(dpInt(34), dpInt(34));
        shLp.setMargins(0, 0, dpInt(6), 0);
        btnShare.setLayoutParams(shLp);
        btnShare.setAlpha(0.35f);
        btnShare.setEnabled(false);
        btnShare.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                shareCurrentPhoto();
            }
        });
        topBar.addView(btnShare);

        // Save Button
        btnSave = new TextView(this);
        btnSave.setText("Сохранить");
        btnSave.setTextSize(12.5f);
        btnSave.setTypeface(AppTypography.bold(this));
        btnSave.setTextColor(EliteUiComponents.COL_CTA_INK);
        btnSave.setPadding(dpInt(13), dpInt(7), dpInt(13), dpInt(7));
        GradientDrawable saveBg = new GradientDrawable();
        saveBg.setCornerRadius(dpInt(99));
        saveBg.setColor(EliteUiComponents.COL_CTA_BG);
        btnSave.setBackground(saveBg);
        btnSave.setClickable(true);
        btnSave.setAlpha(0.35f);
        btnSave.setEnabled(false);
        EliteUiComponents.attachPressPhysics(btnSave, 0.95f);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                saveCurrentToGallery();
            }
        });
        topBar.addView(btnSave);
        root.addView(topBar);

        // 2. Central Viewport Stage (Canvas + Floating Mode Hint + Empty State Card)
        FrameLayout stage = new FrameLayout(this);
        stage.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        stage.setBackgroundColor(0xFF05070B);

        canvasView = new AiEraserCanvasView(this);
        canvasView.setInteractionListener(new AiEraserCanvasView.InteractionListener() {
            @Override
            public void onMaskChanged(boolean hasMask) {
                updateActionButtons();
            }

            @Override
            public void onSmartStrokeCompleted(List<float[]> strokePointsImg) {
                hideKeyboard();
                handleSmartSelectionStroke(strokePointsImg);
            }

            @Override
            public void onBrushStrokeCompleted(boolean hasMask) {
                hideKeyboard();
                if (studioMode == AiPromptPresets.STUDIO_ERASER
                        && !privacyModeActive
                        && hasMask && autoEraseEnabled && !isBusy
                        && AiModelManager.isLamaReady(AiEraserActivity.this)) {
                    scheduleAutoErase(240L);
                }
            }

            @Override
            public void onPersonToggled(int selectedCount) {
                updateFloatingHint();
                updateActionButtons();
            }
        });
        stage.addView(canvasView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Floating subtle Vivo-style instruction pill at top of canvas
        tvFloatingHint = new TextView(this);
        tvFloatingHint.setText("Нажмите на объект или обведите его кругом");
        tvFloatingHint.setTextSize(11.8f);
        tvFloatingHint.setTypeface(AppTypography.medium(this));
        tvFloatingHint.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvFloatingHint.setPadding(dpInt(14), dpInt(7), dpInt(14), dpInt(7));
        GradientDrawable fhBg = new GradientDrawable();
        fhBg.setCornerRadius(dpInt(99));
        fhBg.setColor(0xCC0D121E);
        fhBg.setStroke(dpInt(1), 0x3067E8F9);
        tvFloatingHint.setBackground(fhBg);
        FrameLayout.LayoutParams fhLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        fhLp.setMargins(dpInt(14), dpInt(10), dpInt(14), 0);
        tvFloatingHint.setLayoutParams(fhLp);
        tvFloatingHint.setVisibility(View.GONE);
        stage.addView(tvFloatingHint);

        // Empty State Card when launched without a photo
        emptyStateCard = new LinearLayout(this);
        emptyStateCard.setOrientation(LinearLayout.VERTICAL);
        emptyStateCard.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyStateCard.setPadding(dpInt(24), dpInt(26), dpInt(24), dpInt(24));
        emptyStateCard.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 24f, EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x3667E8F9, 0x1EFFFFFF, 0x14FFFFFF
        ));
        FrameLayout.LayoutParams esLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        esLp.setMargins(dpInt(22), 0, dpInt(22), 0);
        emptyStateCard.setLayoutParams(esLp);

        emptyStateCard.addView(new EliteUiComponents.ChromaticSquircleIconView(
                this, EliteUiComponents.ICON_VIEWFINDER, 56, EliteUiComponents.PAL_SAPPHIRE));
        emptyTitle = new TextView(this);
        emptyTitle.setText("Открыть снимок");
        emptyTitle.setGravity(Gravity.CENTER);
        emptyTitle.setTextSize(22f);
        emptyTitle.setTypeface(AppTypography.bold(this));
        emptyTitle.setTextColor(EliteUiComponents.COL_INK);
        emptyTitle.setPadding(0, dpInt(12), 0, dpInt(8));
        emptyStateCard.addView(emptyTitle);

        emptyHint = new TextView(this);
        emptyHint.setText("Удаляйте объекты, меняйте фон и скрывайте детали прямо на телефоне.");
        emptyHint.setGravity(Gravity.CENTER);
        AppTypography.applyBody(emptyHint);
        emptyHint.setTextSize(14f);
        emptyHint.setLineSpacing(dpInt(2), 1f);
        emptyHint.setPadding(0, 0, 0, dpInt(21));
        emptyStateCard.addView(emptyHint);

        TextView btnPickBig = createPillBtn("Выбрать фото", true);
        btnPickBig.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(46)));
        btnPickBig.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                openImagePicker();
            }
        });
        emptyStateCard.addView(btnPickBig);
        stage.addView(emptyStateCard);

        root.addView(stage);

        // 3. Bottom Optical Control Dock (Vivo OriginOS ergonomics)
        LinearLayout bottomDock = new LinearLayout(this);
        bottomDock.setOrientation(LinearLayout.VERTICAL);
        bottomDock.setPadding(dpInt(14), dpInt(10), dpInt(14), dpInt(12));
        bottomDock.setBackgroundColor(0xF5090C14);

        // 3a. Multi-Model AI Pro Suite Download Panel
        modelDownloadPanel = new LinearLayout(this);
        modelDownloadPanel.setOrientation(LinearLayout.VERTICAL);
        modelDownloadPanel.setPadding(dpInt(14), dpInt(13), dpInt(14), dpInt(13));
        modelDownloadPanel.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 18f, 0xCC121726, 0xCC0D111C, 0x4467E8F9, 0x16FFFFFF, 0x10FFFFFF
        ));

        tvModelTitle = new TextView(this);
        tvModelTitle.setText("Модели для обработки фото");
        tvModelTitle.setTextSize(14f);
        tvModelTitle.setTypeface(AppTypography.bold(this));
        tvModelTitle.setTextColor(EliteUiComponents.COL_INK);
        modelDownloadPanel.addView(tvModelTitle);

        tvModelStatus = new TextView(this);
        tvModelStatus.setText("Для ластика, выделения объектов и поиска людей.");
        AppTypography.applyBody(tvModelStatus);
        tvModelStatus.setPadding(0, dpInt(3), 0, dpInt(10));
        modelDownloadPanel.addView(tvModelStatus);

        FrameLayout track = new FrameLayout(this);
        GradientDrawable trBg = new GradientDrawable();
        trBg.setCornerRadius(dpInt(99));
        trBg.setColor(0x24FFFFFF);
        track.setBackground(trBg);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(6));
        trLp.setMargins(0, 0, 0, dpInt(10));
        track.setLayoutParams(trLp);

        modelProgressFill = new View(this);
        GradientDrawable flBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{EliteUiComponents.COL_SAPPHIRE, EliteUiComponents.COL_CYAN_ICE}
        );
        flBg.setCornerRadius(dpInt(99));
        modelProgressFill.setBackground(flBg);
        modelProgressFill.setLayoutParams(new FrameLayout.LayoutParams(dpInt(6), FrameLayout.LayoutParams.MATCH_PARENT));
        track.addView(modelProgressFill);
        modelDownloadPanel.addView(track);

        btnDownloadModel = createPillBtn("Скачать AI-пакет Pro (110.1 МБ)", true);
        btnDownloadModel.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(44)));
        btnDownloadModel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                startSuiteDownload();
            }
        });
        modelDownloadPanel.addView(btnDownloadModel);
        usePrivacy = createPillBtn("Размытие без загрузки", false);
        LinearLayout.LayoutParams privacyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(44));
        privacyLp.topMargin = dpInt(8);
        usePrivacy.setOnClickListener(v -> {
            if (isBusy) return;
            selectInitialTool(TOOL_PRIVACY);
        });
        modelDownloadPanel.addView(usePrivacy, privacyLp);
        bottomDock.addView(modelDownloadPanel);

        // 3b. Editor Controls Panel (shown when AI Suite is installed)
        editorControlsPanel = new LinearLayout(this);
        editorControlsPanel.setOrientation(LinearLayout.VERTICAL);

        // Row 1: Undo / Redo / Compare / Auto-Erase Toggle / Photo Picker
        LinearLayout toolRow = new LinearLayout(this);
        toolRow.setOrientation(LinearLayout.HORIZONTAL);
        toolRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams toolLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        toolLp.setMargins(0, 0, 0, dpInt(9));
        toolRow.setLayoutParams(toolLp);

        btnUndo = createMiniChip("↶");
        btnUndo.setContentDescription("Отменить");
        btnUndo.setPadding(dpInt(12), dpInt(6), dpInt(12), dpInt(6));
        btnUndo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                performUndo();
            }
        });
        toolRow.addView(btnUndo);

        btnRedo = createMiniChip("↷");
        btnRedo.setContentDescription("Повторить");
        btnRedo.setPadding(dpInt(12), dpInt(6), dpInt(12), dpInt(6));
        btnRedo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                performRedo();
            }
        });
        toolRow.addView(btnRedo);

        btnCompare = createMiniChip("До/После");
        btnCompare.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!v.isEnabled()) return;
                HapticEngine.playClick(AiEraserActivity.this, v);
                boolean next = !canvasView.isSplitCompareMode();
                canvasView.setSplitCompareMode(next);
                refreshCompareChip();
                updateFloatingHint();
            }
        });
        toolRow.addView(btnCompare);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        toolRow.addView(spacer);

        openModels = createMiniChip("Модели");
        openModels.setOnClickListener(v -> {
            if (isBusy) return;
            selectInitialTool(TOOL_SMART);
        });
        toolRow.addView(openModels);
        if (RomProfile.isOriginOs(this)) {
            TextView btnVivoNpu = createMiniChip("Vivo NPU · PRO");
            btnVivoNpu.setTextColor(0xFF7DD3FC);
            btnVivoNpu.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isBusy) return;
                    HapticEngine.playClick(AiEraserActivity.this, v);
                    VivoNativeAiHelper.launchVivoNativeEraser(AiEraserActivity.this, getCurrentBitmap());
                }
            });
            btnVivoNpu.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    HapticEngine.playClick(AiEraserActivity.this, v);
                    VivoNativeAiHelper.openVivoOfflineModelsScreen(AiEraserActivity.this);
                    return true;
                }
            });
            toolRow.addView(btnVivoNpu);
        }
        btnUltraToggle = createMiniChip("Ultra ✦");
        btnUltraToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                if (!AiModelManager.isUltraReady(AiEraserActivity.this)) {
                    showUltraEngineDialog();
                } else {
                    useUltraDiffusion = !useUltraDiffusion;
                    refreshUltraToggleChip();
                    L10n.makeToast(AiEraserActivity.this,
                            useUltraDiffusion
                                    ? "Ultra AI ✦ ВКЛ: генеративная диффузия Realistic Vision 5.1"
                                    : "LaMa FFC Pro: быстрое удаление (~0.7 с)",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        btnUltraToggle.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                showUltraEngineDialog();
                return true;
            }
        });
        toolRow.addView(btnUltraToggle);

        btnAutoToggle = createMiniChip("Авто");
        btnAutoToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                autoEraseEnabled = !autoEraseEnabled;
                refreshAutoToggleChip();
                L10n.makeToast(AiEraserActivity.this,
                        autoEraseEnabled
                                ? "Авто-удаление ВКЛ: выделили объект → стирается сразу"
                                : "Ручной режим: выделите несколько объектов и нажмите «Стереть»",
                        Toast.LENGTH_SHORT).show();
            }
        });
        toolRow.addView(btnAutoToggle);

        TextView btnOtherPhoto = createMiniChip("Фото");
        LinearLayout.LayoutParams opLp = (LinearLayout.LayoutParams) btnOtherPhoto.getLayoutParams();
        opLp.setMargins(0, 0, 0, 0);
        btnOtherPhoto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                openImagePicker();
            }
        });
        toolRow.addView(btnOtherPhoto);
        editorControlsPanel.addView(toolRow);

        // Row 1b: Flagship 4-Mode AI Studio Switcher ("Ластик" | "Фон" | "Замена" | "Образ")
        studioModeBar = new LinearLayout(this);
        studioModeBar.setOrientation(LinearLayout.HORIZONTAL);
        studioModeBar.setPadding(dpInt(3), dpInt(3), dpInt(3), dpInt(3));
        GradientDrawable smBg = new GradientDrawable();
        smBg.setCornerRadius(dpInt(999));
        smBg.setColor(0xFF0E1320);
        smBg.setStroke(dpInt(1), 0x28FFFFFF);
        studioModeBar.setBackground(smBg);
        LinearLayout.LayoutParams smLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(38));
        smLp.setMargins(0, 0, 0, dpInt(9));
        studioModeBar.setLayoutParams(smLp);

        studioTabEraser = createStudioModeTab("Ластик", AiPromptPresets.STUDIO_ERASER);
        studioTabScene = createStudioModeTab("Фон ✦", AiPromptPresets.STUDIO_SCENE);
        studioTabReplace = createStudioModeTab("Замена", AiPromptPresets.STUDIO_REPLACE);
        studioTabStyle = createStudioModeTab("Образ", AiPromptPresets.STUDIO_STYLE);
        studioModeBar.addView(studioTabEraser);
        studioModeBar.addView(studioTabScene);
        studioModeBar.addView(studioTabReplace);
        studioModeBar.addView(studioTabStyle);
        editorControlsPanel.addView(studioModeBar);

        // Row 2: Brush-Specific Controls (visible in MODE_BRUSH across Eraser / Scene / Replace)
        brushSubBar = new LinearLayout(this);
        brushSubBar.setOrientation(LinearLayout.HORIZONTAL);
        brushSubBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bsbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bsbLp.setMargins(0, 0, 0, dpInt(9));
        brushSubBar.setLayoutParams(bsbLp);
        brushSubBar.setVisibility(View.GONE);

        btnBrushAdd = createMiniChip("Кисть");
        btnBrushAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                canvasView.setBrushEraseMask(false);
                refreshBrushModeChips();
            }
        });
        brushSubBar.addView(btnBrushAdd);

        btnBrushTrim = createMiniChip("Ластик");
        btnBrushTrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                canvasView.setBrushEraseMask(true);
                refreshBrushModeChips();
            }
        });
        brushSubBar.addView(btnBrushTrim);

        btnPrivacyStyle = createMiniChip("Блюр");
        btnPrivacyStyle.setVisibility(View.GONE);
        btnPrivacyStyle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                privacyMosaicStyle = !privacyMosaicStyle;
                refreshPrivacyStyleChip();
                updateFloatingHint();
                updateActionButtons();
            }
        });
        brushSubBar.addView(btnPrivacyStyle);

        brushSlider = new SeekBar(this);
        brushSlider.setMax(64); // 8..72 dp
        brushSlider.setProgress(20); // 28 dp
        brushSlider.setSplitTrack(false);
        styleOpticalSeekBar(brushSlider);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, dpInt(28), 1f);
        sbLp.setMargins(dpInt(4), 0, dpInt(6), 0);
        brushSlider.setLayoutParams(sbLp);
        brushSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int sz = 8 + progress;
                canvasView.setBrushDp(sz);
                tvBrushValue.setText(sz + "dp");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                canvasView.setShowCenterBrushPreview(true);
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                canvasView.setShowCenterBrushPreview(false);
            }
        });
        brushSubBar.addView(brushSlider);

        tvBrushValue = new TextView(this);
        tvBrushValue.setText("28dp");
        tvBrushValue.setTextSize(11f);
        tvBrushValue.setTypeface(AppTypography.monoSemiBold(this));
        tvBrushValue.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        brushSubBar.addView(tvBrushValue);
        editorControlsPanel.addView(brushSubBar);

        // Row 3a: Eraser Sub-Mode Selector ("Умный выбор" | "Прохожие" | "Кисть")
        eraserModeBar = new LinearLayout(this);
        eraserModeBar.setOrientation(LinearLayout.HORIZONTAL);
        eraserModeBar.setPadding(dpInt(4), dpInt(4), dpInt(4), dpInt(4));
        GradientDrawable mbBg = new GradientDrawable();
        mbBg.setCornerRadius(dpInt(999));
        mbBg.setColor(0xFF121724);
        mbBg.setStroke(dpInt(1), 0x24FFFFFF);
        eraserModeBar.setBackground(mbBg);
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(38));
        mbLp.setMargins(0, 0, 0, dpInt(9));
        eraserModeBar.setLayoutParams(mbLp);

        tabSmart = createModeTab("Умный", AiEraserCanvasView.MODE_SMART);
        tabPeople = createModeTab("Прохожие", AiEraserCanvasView.MODE_PEOPLE);
        tabBrush = createModeTab("Кисть", AiEraserCanvasView.MODE_BRUSH);
        tabPrivacy = new TextView(this);
        tabPrivacy.setText("Блюр");
        tabPrivacy.setGravity(Gravity.CENTER);
        tabPrivacy.setSingleLine(true);
        tabPrivacy.setTextSize(12.5f);
        tabPrivacy.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        tabPrivacy.setClickable(true);
        tabPrivacy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                applyPrivacyModeUi();
            }
        });
        eraserModeBar.addView(tabSmart);
        eraserModeBar.addView(tabPeople);
        eraserModeBar.addView(tabBrush);
        eraserModeBar.addView(tabPrivacy);
        editorControlsPanel.addView(eraserModeBar);

        // Row 3b: Generative AI Studio Panel (Scene Swap / Replace / Style Makeover)
        studioGenPanel = new LinearLayout(this);
        studioGenPanel.setOrientation(LinearLayout.VERTICAL);
        studioGenPanel.setVisibility(View.GONE);

        // Sub-tools row: Scene ("Авто-человек" | "Умный" | "Кисть"), Replace ("Умный" | "Кисть"), Style ("Лицо: Сохр." + Strength slider)
        studioSubToolsRow = new LinearLayout(this);
        studioSubToolsRow.setOrientation(LinearLayout.HORIZONTAL);
        studioSubToolsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sstLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sstLp.setMargins(0, 0, 0, dpInt(8));
        studioSubToolsRow.setLayoutParams(sstLp);

        btnAutoSubject = createMiniChip("Авто-человек");
        btnAutoSubject.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                hideKeyboard();
                runAutoSubjectDetect(true);
            }
        });
        studioSubToolsRow.addView(btnAutoSubject);

        btnStudioSmart = createMiniChip("Умный");
        btnStudioSmart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                hideKeyboard();
                setStudioSelectionTool(AiEraserCanvasView.MODE_SMART);
            }
        });
        studioSubToolsRow.addView(btnStudioSmart);

        btnStudioBrush = createMiniChip("Кисть");
        btnStudioBrush.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                hideKeyboard();
                setStudioSelectionTool(AiEraserCanvasView.MODE_BRUSH);
            }
        });
        studioSubToolsRow.addView(btnStudioBrush);

        btnFaceLockToggle = createMiniChip("Лицо: Сохр.");
        btnFaceLockToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                preserveFace = !preserveFace;
                refreshFaceLockUi();
                if (preserveFace && getCurrentBitmap() != null
                        && (cachedFaceBoxImg == null || cachedFaceBitmapKey != currentBitmapKey)) {
                    runBackgroundFaceDetect();
                } else {
                    canvasView.setFaceLockOverlayRect(preserveFace ? cachedFaceBoxImg : null);
                }
                L10n.makeToast(AiEraserActivity.this,
                        preserveFace
                                ? "Сохранение лица ВКЛ: меняется одежда и мир, лицо остаётся вашим"
                                : "Полная трансформация кадра (подходит для Аниме и худ. стилей)",
                        Toast.LENGTH_SHORT).show();
            }
        });
        studioSubToolsRow.addView(btnFaceLockToggle);

        tvStrengthLabel = new TextView(this);
        tvStrengthLabel.setText("Сила");
        tvStrengthLabel.setTextSize(11f);
        tvStrengthLabel.setTypeface(AppTypography.semiBold(this));
        tvStrengthLabel.setTextColor(EliteUiComponents.COL_SECONDARY);
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slLp.setMargins(dpInt(4), 0, dpInt(2), 0);
        tvStrengthLabel.setLayoutParams(slLp);
        studioSubToolsRow.addView(tvStrengthLabel);

        strengthSlider = new SeekBar(this);
        strengthSlider.setMax(50); // 36% .. 86%
        strengthSlider.setProgress(36); // 72%
        strengthSlider.setSplitTrack(false);
        styleOpticalSeekBar(strengthSlider);
        LinearLayout.LayoutParams stSbLp = new LinearLayout.LayoutParams(0, dpInt(26), 1f);
        stSbLp.setMargins(0, 0, dpInt(4), 0);
        strengthSlider.setLayoutParams(stSbLp);
        strengthSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int pct = 36 + progress;
                styleStrength = pct / 100f;
                if (tvStrengthVal != null) {
                    tvStrengthVal.setText(pct + "%");
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        studioSubToolsRow.addView(strengthSlider);

        tvStrengthVal = new TextView(this);
        tvStrengthVal.setText("72%");
        tvStrengthVal.setTextSize(11f);
        tvStrengthVal.setTypeface(AppTypography.monoSemiBold(this));
        tvStrengthVal.setTextColor(0xFFC4B5FD);
        studioSubToolsRow.addView(tvStrengthVal);
        studioGenPanel.addView(studioSubToolsRow);

        // Horizontal Presets Strip
        studioPresetsScroll = new HorizontalScrollView(this);
        studioPresetsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        psLp.setMargins(0, 0, 0, dpInt(8));
        studioPresetsScroll.setLayoutParams(psLp);

        studioPresetsRow = new LinearLayout(this);
        studioPresetsRow.setOrientation(LinearLayout.HORIZONTAL);
        studioPresetsRow.setGravity(Gravity.CENTER_VERTICAL);
        studioPresetsScroll.addView(studioPresetsRow);
        studioGenPanel.addView(studioPresetsScroll);

        // Custom RU/EN Prompt Input Box
        LinearLayout promptBox = new LinearLayout(this);
        promptBox.setOrientation(LinearLayout.HORIZONTAL);
        promptBox.setGravity(Gravity.CENTER_VERTICAL);
        promptBox.setPadding(dpInt(12), dpInt(2), dpInt(6), dpInt(2));
        GradientDrawable pbBg = new GradientDrawable();
        pbBg.setCornerRadius(dpInt(14));
        pbBg.setColor(0xFF111624);
        pbBg.setStroke(dpInt(1), 0x388B5CF6);
        promptBox.setBackground(pbBg);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(40));
        pbLp.setMargins(0, 0, 0, dpInt(9));
        promptBox.setLayoutParams(pbLp);

        etPrompt = new EditText(this);
        etPrompt.setBackground(null);
        etPrompt.setSingleLine(true);
        etPrompt.setTextSize(13f);
        etPrompt.setTypeface(AppTypography.medium(this));
        etPrompt.setTextColor(EliteUiComponents.COL_INK);
        etPrompt.setHintTextColor(0x8894A3B8);
        etPrompt.setHint("Опишите сцену или образ (RU / EN)...");
        etPrompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etPrompt.setImeOptions(EditorInfo.IME_ACTION_DONE);
        etPrompt.setPadding(0, dpInt(4), dpInt(6), dpInt(4));
        etPrompt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        etPrompt.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                    hideKeyboard();
                    return true;
                }
                return false;
            }
        });
        promptBox.addView(etPrompt);

        btnClearPrompt = new TextView(this);
        btnClearPrompt.setText("✕");
        btnClearPrompt.setGravity(Gravity.CENTER);
        btnClearPrompt.setTextSize(12f);
        btnClearPrompt.setTypeface(AppTypography.bold(this));
        btnClearPrompt.setTextColor(EliteUiComponents.COL_SECONDARY);
        btnClearPrompt.setLayoutParams(new LinearLayout.LayoutParams(dpInt(30), dpInt(30)));
        btnClearPrompt.setClickable(true);
        btnClearPrompt.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                etPrompt.setText("");
                savedPromptByMode[studioMode] = "";
                etPrompt.requestFocus();
            }
        });
        promptBox.addView(btnClearPrompt);
        studioGenPanel.addView(promptBox);

        editorControlsPanel.addView(studioGenPanel);

        // Row 4: Clear Mask + Primary CTA (Erase / Generate Scene / Replace / Style)
        ctaRow = new LinearLayout(this);
        ctaRow.setOrientation(LinearLayout.HORIZONTAL);

        btnClearMask = createPillBtn("Сбросить", false);
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(0, dpInt(44), 0.32f);
        clLp.setMargins(0, 0, dpInt(8), 0);
        btnClearMask.setLayoutParams(clLp);
        btnClearMask.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                hideKeyboard();
                cancelPendingAutoErase();
                canvasView.clearMask();
                updateFloatingHint();
                updateActionButtons();
            }
        });
        ctaRow.addView(btnClearMask);

        btnErase = createPillBtn("Стереть объект", true);
        btnErase.setLayoutParams(new LinearLayout.LayoutParams(0, dpInt(44), 0.68f));
        btnErase.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                hideKeyboard();
                cancelPendingAutoErase();
                onPrimaryCtaClicked();
            }
        });
        ctaRow.addView(btnErase);
        editorControlsPanel.addView(ctaRow);

        bottomDock.addView(editorControlsPanel);
        root.addView(bottomDock);

        // Edge-to-edge WindowInsets padding for notch, gesture bar, AND IME keyboard!
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            final LinearLayout tbRef = topBar;
            final LinearLayout bdRef = bottomDock;
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                    android.graphics.Insets bot = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                    tbRef.setPadding(dpInt(12), sys.top + dpInt(8), dpInt(12), dpInt(9));
                    bdRef.setPadding(dpInt(14), dpInt(10), dpInt(14), Math.max(dpInt(22), bot.bottom + dpInt(22)));
                    return insets;
                }
            });
        }

        setContentView(root);
        useUltraDiffusion = AiModelManager.isUltraReady(this);
        refreshAutoToggleChip();
        refreshUltraToggleChip();
        refreshBrushModeChips();
        refreshFaceLockUi();
        applyStudioMode(AiPromptPresets.STUDIO_ERASER, false);
        updateActionButtons();
    }

    private TextView createStudioModeTab(String label, final int targetStudioMode) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setTextSize(12.2f);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        tv.setClickable(true);
        tv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isBusy) return;
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                hideKeyboard();
                applyStudioMode(targetStudioMode, true);
            }
        });
        return tv;
    }

    private void applyStudioMode(int targetMode, boolean userTriggered) {
        if (etPrompt != null && studioMode != AiPromptPresets.STUDIO_ERASER) {
            savedPromptByMode[studioMode] = etPrompt.getText().toString();
        }
        cancelPendingAutoErase();
        this.studioMode = targetMode;

        styleStudioModeTab(studioTabEraser, targetMode == AiPromptPresets.STUDIO_ERASER, false);
        styleStudioModeTab(studioTabScene, targetMode == AiPromptPresets.STUDIO_SCENE, true);
        styleStudioModeTab(studioTabReplace, targetMode == AiPromptPresets.STUDIO_REPLACE, true);
        styleStudioModeTab(studioTabStyle, targetMode == AiPromptPresets.STUDIO_STYLE, true);

        boolean isEraser = (targetMode == AiPromptPresets.STUDIO_ERASER);
        eraserModeBar.setVisibility(isEraser ? View.VISIBLE : View.GONE);
        studioGenPanel.setVisibility(isEraser ? View.GONE : View.VISIBLE);
        btnUltraToggle.setVisibility(isEraser ? View.VISIBLE : View.GONE);

        if (isEraser) {
            canvasView.setMaskTintMode(AiEraserCanvasView.MASK_TINT_ERASE);
            canvasView.setFaceLockOverlayRect(null);
            btnClearMask.setVisibility(View.VISIBLE);
            if (privacyModeActive) {
                applyPrivacyModeUi();
            } else {
                applyModeUi(activeMode == AiEraserCanvasView.MODE_VIEW_ONLY ? AiEraserCanvasView.MODE_SMART : activeMode, false);
            }
        } else {
            privacyModeActive = false;
            if (btnPrivacyStyle != null) {
                btnPrivacyStyle.setVisibility(View.GONE);
            }
            btnAutoToggle.setVisibility(View.GONE);
            canvasView.clearDetectedPeople();

            if (targetMode == AiPromptPresets.STUDIO_SCENE) {
                canvasView.setMaskTintMode(AiEraserCanvasView.MASK_TINT_KEEP);
                canvasView.setFaceLockOverlayRect(null);
                btnClearMask.setVisibility(View.VISIBLE);
                btnAutoSubject.setVisibility(View.VISIBLE);
                btnStudioSmart.setVisibility(View.VISIBLE);
                btnStudioBrush.setVisibility(View.VISIBLE);
                btnFaceLockToggle.setVisibility(View.GONE);
                tvStrengthLabel.setVisibility(View.GONE);
                strengthSlider.setVisibility(View.GONE);
                tvStrengthVal.setVisibility(View.GONE);
                etPrompt.setHint("Новый фон: космос, пляж, ночной город...");
                setStudioSelectionTool(AiEraserCanvasView.MODE_SMART);
            } else if (targetMode == AiPromptPresets.STUDIO_REPLACE) {
                canvasView.setMaskTintMode(AiEraserCanvasView.MASK_TINT_REPLACE);
                canvasView.setFaceLockOverlayRect(null);
                btnClearMask.setVisibility(View.VISIBLE);
                btnAutoSubject.setVisibility(View.GONE);
                btnStudioSmart.setVisibility(View.VISIBLE);
                btnStudioBrush.setVisibility(View.VISIBLE);
                btnFaceLockToggle.setVisibility(View.GONE);
                tvStrengthLabel.setVisibility(View.GONE);
                strengthSlider.setVisibility(View.GONE);
                tvStrengthVal.setVisibility(View.GONE);
                etPrompt.setHint("На что заменить выделенное? (RU / EN)");
                setStudioSelectionTool(AiEraserCanvasView.MODE_SMART);
            } else {
                // STUDIO_STYLE
                canvasView.setMaskTintMode(AiEraserCanvasView.MASK_TINT_REPLACE);
                canvasView.clearMask();
                btnClearMask.setVisibility(View.GONE);
                brushSubBar.setVisibility(View.GONE);
                btnAutoSubject.setVisibility(View.GONE);
                btnStudioSmart.setVisibility(View.GONE);
                btnStudioBrush.setVisibility(View.GONE);
                btnFaceLockToggle.setVisibility(View.VISIBLE);
                tvStrengthLabel.setVisibility(View.VISIBLE);
                strengthSlider.setVisibility(View.VISIBLE);
                tvStrengthVal.setVisibility(View.VISIBLE);
                etPrompt.setHint("Новый образ и мир (напр.: я в космосе)...");
                activeMode = AiEraserCanvasView.MODE_VIEW_ONLY;
                canvasView.setMode(AiEraserCanvasView.MODE_VIEW_ONLY);
                refreshFaceLockUi();
            }

            rebuildStudioPresetsRow();
            if (studioPresetsScroll != null) {
                studioPresetsScroll.scrollTo(0, 0);
            }

            String prevPrompt = savedPromptByMode[targetMode];
            AiPromptPresets.Preset[] presets = AiPromptPresets.getPresetsForMode(targetMode);
            int pIdx = Math.max(0, Math.min(presets.length - 1, selectedPresetIdx[targetMode]));
            if (prevPrompt != null && !prevPrompt.trim().isEmpty()) {
                etPrompt.setText(prevPrompt);
            } else {
                etPrompt.setText(presets[pIdx].ruHint);
            }
            if (targetMode == AiPromptPresets.STUDIO_STYLE) {
                int strPct = Math.max(36, Math.min(86, Math.round(styleStrength * 100f)));
                strengthSlider.setProgress(strPct - 36);
                tvStrengthVal.setText(strPct + "%");
            }

            if (userTriggered && getCurrentBitmap() != null && AiModelManager.isSuiteReady(this) && !isBusy) {
                if (targetMode == AiPromptPresets.STUDIO_SCENE && !canvasView.hasMask()) {
                    runAutoSubjectDetect(false);
                } else if (targetMode == AiPromptPresets.STUDIO_STYLE && preserveFace) {
                    if (cachedFaceBoxImg != null && cachedFaceBitmapKey == currentBitmapKey) {
                        canvasView.setFaceLockOverlayRect(cachedFaceBoxImg);
                    } else {
                        runBackgroundFaceDetect();
                    }
                }
            }
        }

        stylePrimaryCta();
        updateFloatingHint();
        updateActionButtons();
    }

    private void styleStudioModeTab(TextView tv, boolean active, boolean cosmicAccent) {
        if (tv == null) return;
        tv.setTypeface(active ? AppTypography.bold(this) : AppTypography.medium(this));
        tv.setTextColor(active ? EliteUiComponents.COL_INK : EliteUiComponents.COL_SECONDARY);
        if (active) {
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    cosmicAccent
                            ? new int[]{0x588B5CF6, 0x4838BDF8}
                            : new int[]{0x443B82F6, 0x3A67E8F9}
            );
            bg.setCornerRadius(dpInt(999));
            bg.setStroke(dpInt(1), cosmicAccent ? 0x88C084FC : 0x6667E8F9);
            tv.setBackground(bg);
        } else {
            tv.setBackground(null);
        }
    }

    private void setStudioSelectionTool(int canvasMode) {
        this.activeMode = canvasMode;
        canvasView.setMode(canvasMode);
        brushSubBar.setVisibility(canvasMode == AiEraserCanvasView.MODE_BRUSH ? View.VISIBLE : View.GONE);
        styleSmallToggleChip(btnStudioSmart, canvasMode == AiEraserCanvasView.MODE_SMART, EliteUiComponents.COL_CYAN_ICE);
        styleSmallToggleChip(btnStudioBrush, canvasMode == AiEraserCanvasView.MODE_BRUSH, 0xFFC084FC);
        styleSmallToggleChip(btnAutoSubject, false, EliteUiComponents.COL_LED_GREEN);
        updateFloatingHint();
    }

    private void refreshFaceLockUi() {
        if (btnFaceLockToggle == null) return;
        btnFaceLockToggle.setText(preserveFace ? "Лицо: Сохр." : "Всё фото");
        styleSmallToggleChip(btnFaceLockToggle, preserveFace, EliteUiComponents.COL_LED_GREEN);
    }

    private void rebuildStudioPresetsRow() {
        if (studioPresetsRow == null) return;
        studioPresetsRow.removeAllViews();
        final AiPromptPresets.Preset[] presets = AiPromptPresets.getPresetsForMode(studioMode);
        final int curSel = Math.max(0, Math.min(presets.length - 1, selectedPresetIdx[studioMode]));
        for (int i = 0; i < presets.length; i++) {
            final int idx = i;
            final AiPromptPresets.Preset p = presets[i];
            TextView chip = new TextView(this);
            chip.setText(p.chipLabel);
            chip.setSingleLine(true);
            chip.setTextSize(11.8f);
            chip.setPadding(dpInt(12), dpInt(6), dpInt(12), dpInt(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, dpInt(6), 0);
            chip.setLayoutParams(lp);
            chip.setClickable(true);
            EliteUiComponents.attachPressPhysics(chip, 0.94f);
            stylePresetChip(chip, idx == curSel);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    HapticEngine.playDockTick(AiEraserActivity.this, v);
                    hideKeyboard();
                    selectedPresetIdx[studioMode] = idx;
                    etPrompt.setText(p.ruHint);
                    savedPromptByMode[studioMode] = p.ruHint;
                    if (studioMode == AiPromptPresets.STUDIO_STYLE) {
                        styleStrength = p.defaultStrength;
                        int pct = Math.max(36, Math.min(86, Math.round(styleStrength * 100f)));
                        strengthSlider.setProgress(pct - 36);
                        tvStrengthVal.setText(pct + "%");
                        boolean isArt = p.chipLabel.toLowerCase(Locale.ROOT).contains("аниме");
                        preserveFace = !isArt;
                        refreshFaceLockUi();
                        canvasView.setFaceLockOverlayRect(preserveFace ? cachedFaceBoxImg : null);
                    }
                    for (int k = 0; k < studioPresetsRow.getChildCount(); k++) {
                        View child = studioPresetsRow.getChildAt(k);
                        if (child instanceof TextView) {
                            stylePresetChip((TextView) child, k == idx);
                        }
                    }
                }
            });
            studioPresetsRow.addView(chip);
        }
    }

    private void stylePresetChip(TextView tv, boolean active) {
        tv.setTypeface(active ? AppTypography.bold(this) : AppTypography.medium(this));
        tv.setTextColor(active ? EliteUiComponents.COL_INK : EliteUiComponents.COL_PLATINUM);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpInt(99));
        if (active) {
            bg.setColors(new int[]{0x558B5CF6, 0x4538BDF8});
            bg.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            bg.setStroke(dpInt(1), 0xAA67E8F9);
        } else {
            bg.setColor(0x18FFFFFF);
            bg.setStroke(dpInt(1), 0x24FFFFFF);
        }
        tv.setBackground(bg);
    }

    private void stylePrimaryCta() {
        if (btnErase == null) return;
        boolean generative = (studioMode != AiPromptPresets.STUDIO_ERASER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpInt(999));
        if (generative) {
            bg.setColors(new int[]{0xFF7C3AED, 0xFF2563EB, 0xFF06B6D4});
            bg.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            btnErase.setTextColor(0xFFFFFFFF);
        } else {
            bg.setColor(EliteUiComponents.COL_CTA_BG);
            btnErase.setTextColor(EliteUiComponents.COL_CTA_INK);
        }
        btnErase.setBackground(bg);
    }

    private void hideKeyboard() {
        try {
            if (etPrompt != null) {
                etPrompt.clearFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.hideSoftInputFromWindow(etPrompt.getWindowToken(), 0);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private TextView createModeTab(String label, final int mode) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setTextSize(12.5f);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        tv.setClickable(true);
        tv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(AiEraserActivity.this, v);
                applyModeUi(mode, true);
            }
        });
        return tv;
    }

    private void applyModeUi(int mode, boolean triggerScan) {
        cancelPendingAutoErase();
        this.privacyModeActive = false;
        this.activeMode = mode;
        canvasView.setMode(mode);

        styleModeTab(tabSmart, mode == AiEraserCanvasView.MODE_SMART);
        styleModeTab(tabPeople, mode == AiEraserCanvasView.MODE_PEOPLE);
        styleModeTab(tabBrush, mode == AiEraserCanvasView.MODE_BRUSH);
        styleModeTab(tabPrivacy, false);

        brushSubBar.setVisibility(mode == AiEraserCanvasView.MODE_BRUSH ? View.VISIBLE : View.GONE);
        if (btnPrivacyStyle != null) {
            btnPrivacyStyle.setVisibility(View.GONE);
        }
        btnAutoToggle.setVisibility(mode == AiEraserCanvasView.MODE_PEOPLE ? View.GONE : View.VISIBLE);

        if (mode != AiEraserCanvasView.MODE_PEOPLE) {
            canvasView.clearDetectedPeople();
        } else if (triggerScan && getCurrentBitmap() != null && AiModelManager.isSuiteReady(this) && !isBusy) {
            runPassersByScan();
        }
        updateFloatingHint();
        updateActionButtons();
    }

    private void applyPrivacyModeUi() {
        cancelPendingAutoErase();
        this.privacyModeActive = true;
        this.activeMode = AiEraserCanvasView.MODE_BRUSH;
        canvasView.clearDetectedPeople();
        canvasView.setMode(AiEraserCanvasView.MODE_BRUSH);
        canvasView.setBrushEraseMask(false);
        refreshBrushModeChips();

        styleModeTab(tabSmart, false);
        styleModeTab(tabPeople, false);
        styleModeTab(tabBrush, false);
        styleModeTab(tabPrivacy, true);

        brushSubBar.setVisibility(View.VISIBLE);
        if (btnPrivacyStyle != null) {
            btnPrivacyStyle.setVisibility(View.VISIBLE);
            refreshPrivacyStyleChip();
        }
        btnAutoToggle.setVisibility(View.GONE);
        updateFloatingHint();
        updateActionButtons();
    }

    private void refreshPrivacyStyleChip() {
        if (btnPrivacyStyle == null) return;
        btnPrivacyStyle.setText(privacyMosaicStyle ? "Мозаика" : "Блюр");
        styleSmallToggleChip(btnPrivacyStyle, true, privacyMosaicStyle ? 0xFFC084FC : EliteUiComponents.COL_CYAN_ICE);
    }

    private void styleModeTab(TextView tv, boolean active) {
        if (tv == null) return;
        tv.setTypeface(active ? AppTypography.bold(this) : AppTypography.medium(this));
        tv.setTextColor(active ? EliteUiComponents.COL_INK : EliteUiComponents.COL_SECONDARY);
        if (active) {
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0x403B82F6, 0x3667E8F9}
            );
            bg.setCornerRadius(dpInt(999));
            bg.setStroke(dpInt(1), 0x6667E8F9);
            tv.setBackground(bg);
        } else {
            tv.setBackground(null);
        }
    }

    private void refreshAutoToggleChip() {
        if (btnAutoToggle == null) return;
        btnAutoToggle.setText(autoEraseEnabled ? "Авто" : "Ручн.");
        btnAutoToggle.setTextColor(autoEraseEnabled ? EliteUiComponents.COL_CYAN_ICE : EliteUiComponents.COL_SECONDARY);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpInt(99));
        bg.setColor(autoEraseEnabled ? 0x2438BDF8 : 0x16FFFFFF);
        bg.setStroke(dpInt(1), autoEraseEnabled ? 0x5567E8F9 : 0x24FFFFFF);
        btnAutoToggle.setBackground(bg);
    }

    private void refreshUltraToggleChip() {
        if (btnUltraToggle == null) return;
        boolean ready = AiModelManager.isUltraReady(this);
        if (!ready) {
            useUltraDiffusion = false;
            btnUltraToggle.setText("Ultra ✦");
            btnUltraToggle.setTextColor(0xFFC4B5FD);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dpInt(99));
            bg.setColor(0x228B5CF6);
            bg.setStroke(dpInt(1), 0x44A78BFA);
            btnUltraToggle.setBackground(bg);
        } else if (useUltraDiffusion) {
            btnUltraToggle.setText("Ultra ✦");
            btnUltraToggle.setTextColor(Color.WHITE);
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF3B82F6, 0xFF8B5CF6}
            );
            bg.setCornerRadius(dpInt(99));
            bg.setStroke(dpInt(1), 0xAA67E8F9);
            btnUltraToggle.setBackground(bg);
        } else {
            btnUltraToggle.setText("LaMa");
            btnUltraToggle.setTextColor(EliteUiComponents.COL_CYAN_ICE);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dpInt(99));
            bg.setColor(0x1EFFFFFF);
            bg.setStroke(dpInt(1), 0x38FFFFFF);
            btnUltraToggle.setBackground(bg);
        }
    }

    /**
     * Optical Obsidian Modal for Downloading / Managing the 1.23 GB Generative Diffusion Ultra Pack
     * (Realistic Vision 5.1 Inpainting INT8, resumable HTTP Range download).
     */
    private void showUltraEngineDialog() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.78f);
        }

        boolean ready = AiModelManager.isUltraReady(this);
        long missing = AiModelManager.getMissingUltraBytes(this);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(18), dpInt(18), dpInt(18), dpInt(16));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 24f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x52A78BFA, 0x22FFFFFF, 0x16FFFFFF
        ));

        TextView tvBadge = new TextView(this);
        tvBadge.setText(ready ? "ULTRA DIFFUSION УСТАНОВЛЕН" : "ФЛАГМАНСКИЙ ДВИЖОК · 1.23 ГБ");
        tvBadge.setTextSize(10.5f);
        tvBadge.setTypeface(AppTypography.monoSemiBold(this));
        tvBadge.setTextColor(ready ? EliteUiComponents.COL_LED_GREEN : 0xFFC4B5FD);
        tvBadge.setPadding(dpInt(10), dpInt(4), dpInt(10), dpInt(4));
        GradientDrawable bBg = new GradientDrawable();
        bBg.setCornerRadius(dpInt(99));
        bBg.setColor(ready ? 0x2632D583 : 0x288B5CF6);
        tvBadge.setBackground(bBg);
        tvBadge.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(tvBadge);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Модель Ultra");
        AppTypography.applyModalTitle(tvTitle);
        tvTitle.setPadding(0, dpInt(10), 0, dpInt(6));
        card.addView(tvTitle);

        TextView tvDesc = new TextView(this);
        tvDesc.setText("Для замены фона, объектов, образов и точного удаления. Realistic Vision 5.1 занимает около 1,23 ГБ и работает на телефоне.");
        AppTypography.applyBody(tvDesc);
        tvDesc.setPadding(0, 0, 0, dpInt(12));
        card.addView(tvDesc);

        final TextView tvProg = new TextView(this);
        tvProg.setText(ready
                ? "Модель загружена. Переключайте LaMa и Ultra в редакторе."
                : "Загрузку можно приостановить и продолжить позже.");
        tvProg.setTextSize(12f);
        tvProg.setTypeface(AppTypography.medium(this));
        tvProg.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvProg.setPadding(0, 0, 0, dpInt(8));
        card.addView(tvProg);

        FrameLayout track = new FrameLayout(this);
        GradientDrawable trBg = new GradientDrawable();
        trBg.setCornerRadius(dpInt(99));
        trBg.setColor(0x24FFFFFF);
        track.setBackground(trBg);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(6));
        trLp.setMargins(0, 0, 0, dpInt(12));
        track.setLayoutParams(trLp);
        track.setVisibility(ready ? View.GONE : View.VISIBLE);

        final View fill = new View(this);
        GradientDrawable flBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF3B82F6, 0xFFA855F7}
        );
        flBg.setCornerRadius(dpInt(99));
        fill.setBackground(flBg);
        fill.setLayoutParams(new FrameLayout.LayoutParams(dpInt(6), FrameLayout.LayoutParams.MATCH_PARENT));
        track.addView(fill);
        card.addView(track);

        if (!ready) {
            final boolean alreadyDl = AiModelManager.isDownloadingUltra();
            final TextView btnDl = createPillBtn(
                    alreadyDl ? "Пауза (идёт в фоне · шторка)" : ("Скачать Ultra AI (" + AiModelManager.formatSizeMb(missing) + ")"),
                    true
            );
            LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dpInt(46));
            dlLp.setMargins(0, 0, 0, dpInt(8));
            btnDl.setLayoutParams(dlLp);

            final AiModelManager.DownloadCallback ultraListener = new AiModelManager.DownloadCallback() {
                @Override
                public void onProgress(long downloadedBytes, long totalBytes, int speedKbSec, String stageText) {
                    if (isFinishing() || isDestroyed() || !dialog.isShowing()) return;
                    btnDl.setText("Пауза (идёт в фоне · шторка)");
                    float ratio = totalBytes > 0 ? Math.min(1f, (float) downloadedBytes / (float) totalBytes) : 0f;
                    int pct = Math.round(ratio * 100f);
                    String spd = speedKbSec > 0 ? (" · " + (speedKbSec >= 1024
                            ? String.format(Locale.US, "%.1f МБ/с", speedKbSec / 1024.0)
                            : (speedKbSec + " КБ/с"))) : "";
                    tvProg.setText(stageText + " · " + pct + "% ("
                            + AiModelManager.formatSizeMb(downloadedBytes) + " / "
                            + AiModelManager.formatSizeMb(totalBytes) + ")" + spd);
                    if (fill.getParent() instanceof View) {
                        int maxW = Math.max(1, ((View) fill.getParent()).getWidth());
                        ViewGroup.LayoutParams lp = fill.getLayoutParams();
                        lp.width = Math.max(dpInt(6), Math.round(maxW * ratio));
                        fill.setLayoutParams(lp);
                    }
                }

                @Override
                public void onComplete(boolean ok, String message) {
                    if (isFinishing() || isDestroyed()) return;
                    if (ok && AiModelManager.isUltraReady(AiEraserActivity.this)) {
                        useUltraDiffusion = true;
                        refreshUltraToggleChip();
                        updateActionButtons();
                        L10n.makeToast(AiEraserActivity.this, message, Toast.LENGTH_LONG).show();
                        if (dialog.isShowing()) dialog.dismiss();
                    } else if (dialog.isShowing()) {
                        long rem = AiModelManager.getMissingUltraBytes(AiEraserActivity.this);
                        btnDl.setText("Продолжить (" + AiModelManager.formatSizeMb(rem) + ")");
                        tvProg.setText(message);
                    }
                }
            };
            AiModelManager.addDownloadListener(ultraListener);
            dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(android.content.DialogInterface d) {
                    AiModelManager.removeDownloadListener(ultraListener);
                }
            });

            btnDl.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    HapticEngine.playClick(AiEraserActivity.this, v);
                    if (AiModelManager.isDownloading()) {
                        ModelDownloadService.pauseDownload(AiEraserActivity.this);
                        btnDl.setText("Остановка...");
                        return;
                    }
                    btnDl.setText("Пауза (идёт в фоне · шторка)");
                    tvProg.setText("Запуск фоновой службы загрузки (можно сворачивать экран)...");
                    ModelDownloadService.startUltraDownload(AiEraserActivity.this);
                }
            });
            card.addView(btnDl);
        } else {
            TextView btnToggleNow = createPillBtn(
                    useUltraDiffusion ? "Переключить на быстрый LaMa" : "Включить Ultra AI ✦", true);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dpInt(44));
            tLp.setMargins(0, 0, 0, dpInt(8));
            btnToggleNow.setLayoutParams(tLp);
            btnToggleNow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    HapticEngine.playClick(AiEraserActivity.this, v);
                    useUltraDiffusion = !useUltraDiffusion;
                    refreshUltraToggleChip();
                    dialog.dismiss();
                }
            });
            card.addView(btnToggleNow);

            TextView btnDel = createPillBtn("Удалить Ultra (освободить 1.23 ГБ)", false);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dpInt(42));
            dLp.setMargins(0, 0, 0, dpInt(8));
            btnDel.setLayoutParams(dLp);
            btnDel.setTextColor(EliteUiComponents.COL_LED_RED);
            btnDel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    HapticEngine.playClick(AiEraserActivity.this, v);
                    AiModelManager.deleteUltraModels(AiEraserActivity.this);
                    useUltraDiffusion = false;
                    refreshUltraToggleChip();
                    L10n.makeToast(AiEraserActivity.this, "Пакет Ultra (1.23 ГБ) удалён", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                }
            });
            card.addView(btnDel);
        }

        TextView btnClose = createPillBtn("Закрыть", false);
        btnClose.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(42)));
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(AiEraserActivity.this, v);
                dialog.dismiss();
            }
        });
        card.addView(btnClose);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(14), dpInt(14), dpInt(14), dpInt(14));
        outer.addView(card);
        sv.addView(outer);

        dialog.setContentView(sv);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        L10n.show(dialog);
    }

    private void refreshBrushModeChips() {
        boolean trim = canvasView != null && canvasView.isBrushEraseMask();
        styleSmallToggleChip(btnBrushAdd, !trim, EliteUiComponents.COL_CYAN_ICE);
        styleSmallToggleChip(btnBrushTrim, trim, EliteUiComponents.COL_LED_AMBER);
    }

    private void styleSmallToggleChip(TextView tv, boolean active, int accentColor) {
        if (tv == null) return;
        tv.setTextColor(active ? accentColor : EliteUiComponents.COL_SECONDARY);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpInt(99));
        bg.setColor(active ? (accentColor & 0x00FFFFFF) | 0x26000000 : 0x14FFFFFF);
        bg.setStroke(dpInt(1), active ? ((accentColor & 0x00FFFFFF) | 0x66000000) : 0x22FFFFFF);
        tv.setBackground(bg);
    }

    private void updateFloatingHint() {
        if (tvFloatingHint == null) return;
        Bitmap cur = getCurrentBitmap();
        if (cur == null || (!privacyModeActive && !suiteReady)) {
            tvFloatingHint.setVisibility(View.GONE);
            return;
        }
        tvFloatingHint.setVisibility(View.VISIBLE);
        if (isBusy) {
            return;
        }
        if (canvasView != null && canvasView.isSplitCompareMode()) {
            tvFloatingHint.setText("Двигайте разделитель для сравнения");
            return;
        }
        if (studioMode == AiPromptPresets.STUDIO_SCENE) {
            if (canvasView.hasMask()) {
                tvFloatingHint.setText("Выберите фон. Объект в зелёном контуре сохранится.");
            } else {
                tvFloatingHint.setText("Выделите объект, который хотите оставить");
            }
            return;
        } else if (studioMode == AiPromptPresets.STUDIO_REPLACE) {
            if (canvasView.hasMask()) {
                tvFloatingHint.setText("Выберите вариант замены или опишите свой");
            } else {
                tvFloatingHint.setText("Выделите область для замены");
            }
            return;
        } else if (studioMode == AiPromptPresets.STUDIO_STYLE) {
            if (preserveFace) {
                tvFloatingHint.setText("Выберите образ. Лицо сохранится.");
            } else {
                tvFloatingHint.setText("Выберите стиль или опишите его");
            }
            return;
        }

        if (privacyModeActive) {
            if (canvasView.hasMask()) {
                tvFloatingHint.setText("Нажмите «Скрыть», чтобы применить эффект");
            } else {
                tvFloatingHint.setText("Закрасьте то, что нужно скрыть");
            }
            return;
        }
        if (activeMode == AiEraserCanvasView.MODE_SMART) {
            if (canvasView.hasMask()) {
                tvFloatingHint.setText("Добавьте ещё объект или нажмите «Стереть»");
            } else {
                tvFloatingHint.setText("Нажмите на объект или обведите его кругом");
            }
        } else if (activeMode == AiEraserCanvasView.MODE_PEOPLE) {
            int total = canvasView.getTotalPeopleCount();
            int sel = canvasView.getSelectedPeopleCount();
            if (total == 0) {
                tvFloatingHint.setText("Люди не найдены. Попробуйте умный выбор.");
            } else {
                tvFloatingHint.setText("Найдено людей: " + total + " · К удалению: " + sel + " (тап — переключить)");
            }
        } else {
            tvFloatingHint.setText(canvasView.isBrushEraseMask()
                    ? "Ластик маски: сотрите лишнее с выделения"
                    : "Закрасьте лишний объект · 2 пальца для зума");
        }
    }

    private void refreshLicenseBadge() {
        ProLicenseManager.LicenseStatus st = ProLicenseManager.getStatus(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpInt(99));
        if (st.isPro) {
            tvProPill.setText("PRO");
            tvProPill.setTextColor(EliteUiComponents.COL_LED_GREEN);
            bg.setColor(0x2432D583);
            bg.setStroke(dpInt(1), 0x5532D583);
        } else if (st.trialRemaining > 0) {
            tvProPill.setText("ПРОБНЫХ: " + st.trialRemaining);
            tvProPill.setTextColor(EliteUiComponents.COL_CYAN_ICE);
            bg.setColor(0x2238BDF8);
            bg.setStroke(dpInt(1), 0x4467E8F9);
        } else {
            tvProPill.setText("КУПИТЬ PRO");
            tvProPill.setTextColor(EliteUiComponents.COL_LED_AMBER);
            bg.setColor(0x28F5A524);
            bg.setStroke(dpInt(1), 0x66F5A524);
        }
        tvProPill.setBackground(bg);
    }

    private void refreshModelPanel() {
        boolean ready = AiModelManager.isSuiteReady(this);
        suiteReady = ready;
        if (!ready) {
            long missing = AiModelManager.getMissingBytes(this);
            btnDownloadModel.setText("Скачать · " + AiModelManager.formatSizeMb(missing));
        } else {
            prewarmForCurrentImage();
        }
        updateFloatingHint();
        updateActionButtons();
    }

    private void startSuiteDownload() {
        if (AiModelManager.isDownloading()) {
            ModelDownloadService.pauseDownload(this);
            return;
        }
        btnDownloadModel.setText("Пауза (идёт в фоне · шторка)");
        if (suiteDownloadListener != null) {
            AiModelManager.removeDownloadListener(suiteDownloadListener);
        }
        suiteDownloadListener = new AiModelManager.DownloadCallback() {
            @Override
            public void onProgress(long downloadedBytes, long totalBytes, int speedKbSec, String stageText) {
                if (isFinishing() || isDestroyed()) return;
                float ratio = totalBytes > 0 ? Math.min(1f, (float) downloadedBytes / (float) totalBytes) : 0f;
                int pct = Math.round(ratio * 100f);
                String spd = speedKbSec > 0 ? (" · " + (speedKbSec >= 1024
                        ? String.format(Locale.US, "%.1f МБ/с", speedKbSec / 1024.0)
                        : (speedKbSec + " КБ/с"))) : "";
                tvModelStatus.setText(stageText + " · " + pct + "% ("
                        + AiModelManager.formatSizeMb(downloadedBytes) + " / "
                        + AiModelManager.formatSizeMb(totalBytes) + ")" + spd);
                if (modelProgressFill.getParent() instanceof View) {
                    int maxW = Math.max(1, ((View) modelProgressFill.getParent()).getWidth());
                    ViewGroup.LayoutParams lp = modelProgressFill.getLayoutParams();
                    lp.width = Math.max(dpInt(6), Math.round(maxW * ratio));
                    modelProgressFill.setLayoutParams(lp);
                }
            }

            @Override
            public void onComplete(boolean ok, String message) {
                if (isFinishing() || isDestroyed()) return;
                if (ok && AiModelManager.isSuiteReady(AiEraserActivity.this)) {
                    L10n.makeToast(AiEraserActivity.this, message, Toast.LENGTH_LONG).show();
                    refreshModelPanel();
                } else {
                    long missing = AiModelManager.getMissingBytes(AiEraserActivity.this);
                    btnDownloadModel.setText("Повторить загрузку (" + AiModelManager.formatSizeMb(missing) + ")");
                    tvModelStatus.setText(message);
                }
            }
        };
        AiModelManager.addDownloadListener(suiteDownloadListener);
        ModelDownloadService.startSuiteDownload(this);
    }

    /**
     * Quietly embeds the current photo into SlimSAM-77 & warms LaMa so Smart Tap responds in ~20ms!
     */
    private void prewarmForCurrentImage() {
        final Bitmap cur = getCurrentBitmap();
        final long key = currentBitmapKey;
        if (cur == null || !AiModelManager.isSuiteReady(this)) return;
        embeddingReady = false;
        tvStatusTelemetry.setText(cur.getWidth() + "×" + cur.getHeight() + " · АНАЛИЗ СЦЕНЫ...");
        worker.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    AiSmartSegmenter.ensureImageEmbedded(AiEraserActivity.this, cur, key);
                    AiEraserEngine.warmUp(AiEraserActivity.this);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed() || currentBitmapKey != key) return;
                            embeddingReady = true;
                            tvStatusTelemetry.setText(cur.getWidth() + "×" + cur.getHeight() + " · УМНЫЙ ВЫБОР ГОТОВ");
                        }
                    });
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /**
     * Handles Vivo-style Tap OR Circle/Lasso/Slash in Smart Select mode.
     */
    private void handleSmartSelectionStroke(final List<float[]> strokePointsImg) {
        final Bitmap cur = getCurrentBitmap();
        final long key = currentBitmapKey;
        if (cur == null || isBusy || !AiModelManager.isSamReady(this)) return;

        cancelPendingAutoErase();
        isBusy = true;
        tvStatusTelemetry.setText("УМНОЕ ВЫДЕЛЕНИЕ ОБЪЕКТА...");
        tvFloatingHint.setText("Распознаю контур объекта...");
        updateActionButtons();

        worker.execute(new Runnable() {
            @Override
            public void run() {
                final AiSmartSegmenter.SegmentResult seg =
                        AiSmartSegmenter.segmentStroke(AiEraserActivity.this, cur, key, strokePointsImg);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        isBusy = false;
                        if (isFinishing() || isDestroyed() || currentBitmapKey != key) {
                            if (seg.maskBitmap != null) seg.maskBitmap.recycle();
                            return;
                        }
                        if (!seg.ok || seg.maskBitmap == null) {
                            tvStatusTelemetry.setText(cur.getWidth() + "×" + cur.getHeight() + " · ОБЪЕКТ НЕ НАЙДЕН");
                            L10n.makeToast(AiEraserActivity.this,
                                    seg.error != null ? seg.error : "Попробуйте обвести объект точнее",
                                    Toast.LENGTH_SHORT).show();
                            updateFloatingHint();
                            updateActionButtons();
                            return;
                        }
                        HapticEngine.playClick(AiEraserActivity.this);
                        canvasView.addSmartMask(seg.maskBitmap);
                        seg.maskBitmap.recycle();

                        tvStatusTelemetry.setText(String.format(Locale.US,
                                "%d×%d · КОНТУР ЗА %d мс (IoU %.0f%%)",
                                cur.getWidth(), cur.getHeight(), seg.elapsedMs, Math.min(99f, seg.iouScore * 100f)));
                        updateFloatingHint();
                        updateActionButtons();

                        if (studioMode == AiPromptPresets.STUDIO_ERASER && autoEraseEnabled) {
                            scheduleAutoErase(280L);
                        }
                    }
                });
            }
        });
    }

    /**
     * 1-tap auto-detection of main person/subject for Scene Swap ("Фон ✦") via YOLOX + SlimSAM.
     */
    private void runAutoSubjectDetect(final boolean showEmptyToast) {
        final Bitmap cur = getCurrentBitmap();
        final long key = currentBitmapKey;
        if (cur == null || isBusy || !AiModelManager.isPeopleReady(this)) return;

        isBusy = true;
        tvStatusTelemetry.setText("ПОИСК ГЛАВНОГО ОБЪЕКТА...");
        tvFloatingHint.setText("Выделяю человека на фото (YOLOX + SlimSAM)...");
        tvFloatingHint.setVisibility(View.VISIBLE);
        updateActionButtons();

        worker.execute(new Runnable() {
            @Override
            public void run() {
                final AiSmartSegmenter.SubjectResult sub =
                        AiSmartSegmenter.detectMainSubject(AiEraserActivity.this, cur, key);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        isBusy = false;
                        if (isFinishing() || isDestroyed() || currentBitmapKey != key) {
                            if (sub.subjectMask != null && !sub.subjectMask.isRecycled()) {
                                sub.subjectMask.recycle();
                            }
                            return;
                        }
                        if (!sub.ok) {
                            tvStatusTelemetry.setText("ОШИБКА ВЫДЕЛЕНИЯ");
                            if (showEmptyToast) {
                                L10n.makeToast(AiEraserActivity.this,
                                        "Ошибка поиска: " + sub.error, Toast.LENGTH_SHORT).show();
                            }
                            updateFloatingHint();
                            updateActionButtons();
                            return;
                        }
                        if (sub.subjectMask == null) {
                            tvStatusTelemetry.setText(cur.getWidth() + "×" + cur.getHeight() + " · ВЫДЕЛИТЕ ВРУЧНУЮ");
                            if (showEmptyToast) {
                                L10n.makeToast(AiEraserActivity.this,
                                        "Человек не найден — тапните на нужный объект или обведите его",
                                        Toast.LENGTH_SHORT).show();
                            }
                            updateFloatingHint();
                            updateActionButtons();
                            return;
                        }
                        cachedFaceBoxImg = sub.faceBoxImg != null ? new RectF(sub.faceBoxImg) : null;
                        cachedFaceBitmapKey = key;
                        canvasView.setSmartMask(sub.subjectMask);
                        sub.subjectMask.recycle();
                        HapticEngine.playClick(AiEraserActivity.this);
                        tvStatusTelemetry.setText(String.format(Locale.US,
                                "%d×%d · ЧЕЛОВЕК ВЫДЕЛЕН (%d мс)", cur.getWidth(), cur.getHeight(), sub.elapsedMs));
                        updateFloatingHint();
                        updateActionButtons();
                    }
                });
            }
        });
    }

    /**
     * Quietly locates the person's face region in STUDIO_STYLE mode for Face-Lock protection.
     */
    private void runBackgroundFaceDetect() {
        final Bitmap cur = getCurrentBitmap();
        final long key = currentBitmapKey;
        if (cur == null || !AiModelManager.isPeopleReady(this)) return;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final AiSmartSegmenter.SubjectResult sub =
                            AiSmartSegmenter.detectMainSubject(AiEraserActivity.this, cur, key);
                    if (sub.subjectMask != null && !sub.subjectMask.isRecycled()) {
                        sub.subjectMask.recycle();
                    }
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed() || currentBitmapKey != key) return;
                            cachedFaceBoxImg = sub.faceBoxImg != null ? new RectF(sub.faceBoxImg) : null;
                            cachedFaceBitmapKey = key;
                            if (studioMode == AiPromptPresets.STUDIO_STYLE && preserveFace) {
                                canvasView.setFaceLockOverlayRect(cachedFaceBoxImg);
                            }
                        }
                    });
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /**
     * Vivo-style 1-tap "Прохожие" scan using YOLOX-s INT8 + SlimSAM Decoder.
     */
    private void runPassersByScan() {
        final Bitmap cur = getCurrentBitmap();
        final long key = currentBitmapKey;
        if (cur == null || isBusy || !AiModelManager.isPeopleReady(this)) return;

        isBusy = true;
        tvStatusTelemetry.setText("ПОИСК ПРОХОЖИХ В КАДРЕ...");
        tvFloatingHint.setText("Ищу всех людей на фото (YOLOX + SlimSAM)...");
        tvFloatingHint.setVisibility(View.VISIBLE);
        updateActionButtons();

        worker.execute(new Runnable() {
            @Override
            public void run() {
                final AiSmartSegmenter.PeopleScanResult scan =
                        AiSmartSegmenter.detectPassersBy(AiEraserActivity.this, cur, key);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        isBusy = false;
                        if (isFinishing() || isDestroyed() || currentBitmapKey != key) {
                            for (AiSmartSegmenter.DetectedPerson p : scan.people) {
                                if (p.maskBitmap != null) p.maskBitmap.recycle();
                            }
                            return;
                        }
                        if (!scan.ok) {
                            L10n.makeToast(AiEraserActivity.this,
                                    "Ошибка поиска людей: " + scan.error, Toast.LENGTH_LONG).show();
                            updateFloatingHint();
                            updateActionButtons();
                            return;
                        }
                        canvasView.setDetectedPeople(scan.people);
                        int total = scan.people.size();
                        int sel = canvasView.getSelectedPeopleCount();
                        tvStatusTelemetry.setText(String.format(Locale.US,
                                "ЛЮДЕЙ: %d · ПРОХОЖИХ: %d (%d мс)", total, sel, scan.elapsedMs));
                        HapticEngine.playClick(AiEraserActivity.this);
                        updateFloatingHint();
                        updateActionButtons();
                    }
                });
            }
        });
    }

    private void scheduleAutoErase(long delayMs) {
        cancelPendingAutoErase();
        pendingAutoEraseRunnable = new Runnable() {
            @Override
            public void run() {
                pendingAutoEraseRunnable = null;
                if (!isFinishing() && !isDestroyed() && !isBusy && canvasView.hasMask()) {
                    onEraseClicked();
                }
            }
        };
        main.postDelayed(pendingAutoEraseRunnable, delayMs);
    }

    private void cancelPendingAutoErase() {
        if (pendingAutoEraseRunnable != null) {
            main.removeCallbacks(pendingAutoEraseRunnable);
            pendingAutoEraseRunnable = null;
        }
    }

    private void openImagePicker() {
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.setType("image/*");
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(pick, "Выберите фото"), REQ_PICK_IMAGE);
        } catch (Throwable t) {
            L10n.makeToast(this, "Не удалось открыть выбор фото", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            loadImageFromUri(data.getData());
        }
    }

    private Uri extractImageUri(Intent intent) {
        if (intent == null) return null;
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) return stream;
            if (intent.getClipData() != null && intent.getClipData().getItemCount() > 0) {
                return intent.getClipData().getItemAt(0).getUri();
            }
        } else if (Intent.ACTION_EDIT.equals(action) || Intent.ACTION_VIEW.equals(action)) {
            return intent.getData();
        }
        return intent.getData();
    }

    private void loadImageFromUri(final Uri uri) {
        if (uri == null) return;
        cancelPendingAutoErase();
        isBusy = true;
        tvStatusTelemetry.setText("ЗАГРУЗКА ФОТО...");
        emptyStateCard.setVisibility(View.GONE);
        updateActionButtons();

        worker.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final Bitmap decoded = decodeOrientedBitmap(uri);
                    if (decoded == null) {
                        throw new IllegalStateException("Не удалось прочитать изображение");
                    }
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            isBusy = false;
                            if (isFinishing() || isDestroyed()) {
                                decoded.recycle();
                                return;
                            }
                            clearAllBitmaps();
                            cachedFaceBoxImg = null;
                            cachedFaceBitmapKey = -1L;
                            AiSmartSegmenter.invalidateEmbeddingCache();
                            originalBitmap = decoded.copy(Bitmap.Config.ARGB_8888, false);
                            history.add(decoded);
                            historyIndex = 0;
                            currentBitmapKey = bitmapKeyGen.incrementAndGet();
                            canvasView.clearDetectedPeople();
                            canvasView.setFaceLockOverlayRect(null);
                            canvasView.setBitmaps(decoded, originalBitmap, true, false);
                            emptyStateCard.setVisibility(View.GONE);
                            tvStatusTelemetry.setText(decoded.getWidth() + " × " + decoded.getHeight());
                            updateFloatingHint();
                            updateActionButtons();
                            if (AiModelManager.isSuiteReady(AiEraserActivity.this)) {
                                if (studioMode == AiPromptPresets.STUDIO_SCENE) {
                                    runAutoSubjectDetect(false);
                                } else if (studioMode == AiPromptPresets.STUDIO_STYLE && preserveFace) {
                                    runBackgroundFaceDetect();
                                } else if (studioMode == AiPromptPresets.STUDIO_ERASER
                                        && activeMode == AiEraserCanvasView.MODE_PEOPLE) {
                                    runPassersByScan();
                                } else {
                                    prewarmForCurrentImage();
                                }
                            }
                        }
                    });
                } catch (final Throwable t) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            isBusy = false;
                            tvStatusTelemetry.setText("ОШИБКА ФОТО");
                            if (history.isEmpty()) emptyStateCard.setVisibility(View.VISIBLE);
                            L10n.makeToast(AiEraserActivity.this,
                                    "Ошибка чтения фото: " + (t.getMessage() != null ? t.getMessage() : "недоступно"),
                                    Toast.LENGTH_LONG).show();
                            updateActionButtons();
                        }
                    });
                }
            }
        });
    }

    private Bitmap decodeOrientedBitmap(Uri uri) throws Exception {
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        InputStream exifStream = null;
        try {
            exifStream = getContentResolver().openInputStream(uri);
            if (exifStream != null) {
                ExifInterface exif = new ExifInterface(exifStream);
                orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Throwable ignored) {
        } finally {
            if (exifStream != null) try { exifStream.close(); } catch (Throwable ignored) {}
        }

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream s1 = getContentResolver().openInputStream(uri);
        if (s1 == null) return null;
        try {
            BitmapFactory.decodeStream(s1, null, bounds);
        } finally {
            s1.close();
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        int sample = 1;
        int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
        while (maxSide / sample > MAX_DECODE_SIDE) {
            sample *= 2;
        }

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        InputStream s2 = getContentResolver().openInputStream(uri);
        if (s2 == null) return null;
        Bitmap raw;
        try {
            raw = BitmapFactory.decodeStream(s2, null, opts);
        } finally {
            s2.close();
        }
        if (raw == null) return null;

        Bitmap rotated = applyExifRotation(raw, orientation);
        if (rotated != raw) raw.recycle();
        if (rotated.getConfig() != Bitmap.Config.ARGB_8888) {
            Bitmap conv = rotated.copy(Bitmap.Config.ARGB_8888, false);
            rotated.recycle();
            return conv;
        }
        return rotated;
    }

    private Bitmap applyExifRotation(Bitmap src, int orientation) {
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90: m.postRotate(90f); break;
            case ExifInterface.ORIENTATION_ROTATE_180: m.postRotate(180f); break;
            case ExifInterface.ORIENTATION_ROTATE_270: m.postRotate(270f); break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: m.postScale(-1f, 1f); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: m.postScale(1f, -1f); break;
            default: return src;
        }
        return Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
    }

    private void onPrimaryCtaClicked() {
        if (studioMode == AiPromptPresets.STUDIO_ERASER) {
            if (privacyModeActive) {
                onPrivacyBlurClicked();
            } else {
                onEraseClicked();
            }
        } else {
            onStudioGenerateClicked();
        }
    }

    /**
     * Instant local CPU Privacy Blur / Pixel Mosaic over painted mask region (~15-35 ms,
     * requires zero AI model download and consumes zero Pro credits). Supports full Undo/Redo,
     * Before/After curtain, Save to Gallery, and instant Share.
     */
    private void onPrivacyBlurClicked() {
        if (isBusy) return;
        final Bitmap current = getCurrentBitmap();
        if (current == null) {
            openImagePicker();
            return;
        }
        if (!canvasView.hasMask()) {
            L10n.makeToast(this, "Закрасьте область, которую нужно скрыть", Toast.LENGTH_SHORT).show();
            return;
        }
        final Bitmap maskCopy = canvasView.copyMaskBitmap();
        if (maskCopy == null) return;
        final boolean useMosaic = privacyMosaicStyle;

        isBusy = true;
        canvasView.setProcessing(true);
        btnErase.setText(useMosaic ? "Мозаика..." : "Размытие...");
        tvStatusTelemetry.setText(useMosaic ? "Мозаика…" : "Размытие…");
        updateActionButtons();

        worker.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap outBmp = null;
                String err = null;
                try {
                    outBmp = applyPrivacyFilterToMask(current, maskCopy, useMosaic);
                } catch (Throwable t) {
                    err = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                } finally {
                    maskCopy.recycle();
                }
                final Bitmap finalBmp = outBmp;
                final String finalErr = err;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        isBusy = false;
                        canvasView.setProcessing(false);
                        if (isFinishing() || isDestroyed()) {
                            if (finalBmp != null && !finalBmp.isRecycled()) finalBmp.recycle();
                            return;
                        }
                        if (finalBmp == null) {
                            tvStatusTelemetry.setText("ОШИБКА ОБРАБОТКИ");
                            L10n.makeToast(AiEraserActivity.this,
                                    "Ошибка блюра: " + (finalErr != null ? finalErr : "неизвестно"),
                                    Toast.LENGTH_SHORT).show();
                            updateFloatingHint();
                            updateActionButtons();
                            return;
                        }
                        HapticEngine.playReactorIgnite(AiEraserActivity.this, true);
                        pushHistoryBitmap(finalBmp);
                        currentBitmapKey = bitmapKeyGen.incrementAndGet();
                        AiSmartSegmenter.invalidateEmbeddingCache();
                        canvasView.clearDetectedPeople();
                        canvasView.setBitmaps(finalBmp, originalBitmap, false, true);
                        tvStatusTelemetry.setText(useMosaic ? "Мозаика готова" : "Размытие готово");
                        updateFloatingHint();
                        updateActionButtons();
                    }
                });
            }
        });
    }

    private static Bitmap applyPrivacyFilterToMask(Bitmap src, Bitmap mask, boolean mosaic) {
        int w = src.getWidth();
        int h = src.getHeight();
        Bitmap result = src.copy(Bitmap.Config.ARGB_8888, true);

        // Compute tight mask bounding box so we only process the painted area
        int[] maskPx = new int[w * h];
        mask.getPixels(maskPx, 0, w, 0, 0, w, h);
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            int rowOff = y * w;
            for (int x = 0; x < w; x++) {
                if (((maskPx[rowOff + x] >>> 24) & 0xFF) > 12) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return result;
        }

        int pad = Math.max(18, Math.min(w, h) / 36);
        int x0 = Math.max(0, minX - pad);
        int y0 = Math.max(0, minY - pad);
        int x1 = Math.min(w - 1, maxX + pad);
        int y1 = Math.min(h - 1, maxY + pad);
        int rw = x1 - x0 + 1;
        int rh = y1 - y0 + 1;

        int[] srcRegion = new int[rw * rh];
        src.getPixels(srcRegion, 0, rw, x0, y0, rw, rh);
        int[] fxRegion = new int[rw * rh];

        if (mosaic) {
            int block = Math.max(12, Math.min(w, h) / 44);
            for (int by = 0; by < rh; by += block) {
                int byEnd = Math.min(rh, by + block);
                for (int bx = 0; bx < rw; bx += block) {
                    int bxEnd = Math.min(rw, bx + block);
                    long sr = 0, sg = 0, sb = 0;
                    int cnt = 0;
                    for (int yy = by; yy < byEnd; yy++) {
                        int off = yy * rw;
                        for (int xx = bx; xx < bxEnd; xx++) {
                            int c = srcRegion[off + xx];
                            sr += (c >> 16) & 0xFF;
                            sg += (c >> 8) & 0xFF;
                            sb += c & 0xFF;
                            cnt++;
                        }
                    }
                    int avg = cnt > 0
                            ? (0xFF000000 | ((int) (sr / cnt) << 16) | ((int) (sg / cnt) << 8) | (int) (sb / cnt))
                            : 0xFF000000;
                    for (int yy = by; yy < byEnd; yy++) {
                        int off = yy * rw;
                        for (int xx = bx; xx < bxEnd; xx++) {
                            fxRegion[off + xx] = avg;
                        }
                    }
                }
            }
        } else {
            // Fast silky privacy blur: 10x bilinear downscale + upscale + 2-pass box smoothing
            int scaleDiv = Math.max(8, Math.min(18, Math.min(w, h) / 72));
            int sw = Math.max(2, rw / scaleDiv);
            int sh = Math.max(2, rh / scaleDiv);
            Bitmap crop = Bitmap.createBitmap(srcRegion, rw, rh, Bitmap.Config.ARGB_8888);
            Bitmap tiny = Bitmap.createScaledBitmap(crop, sw, sh, true);
            Bitmap smooth = Bitmap.createScaledBitmap(tiny, rw, rh, true);
            smooth.getPixels(fxRegion, 0, rw, 0, 0, rw, rh);
            crop.recycle();
            tiny.recycle();
            smooth.recycle();
        }

        // Composite blurred/mosaic pixels strictly through the soft painted mask alpha
        int[] outRegion = new int[rw * rh];
        result.getPixels(outRegion, 0, rw, x0, y0, rw, rh);
        for (int yy = 0; yy < rh; yy++) {
            int mRow = (y0 + yy) * w + x0;
            int rRow = yy * rw;
            for (int xx = 0; xx < rw; xx++) {
                int ma = (maskPx[mRow + xx] >>> 24) & 0xFF;
                if (ma <= 8) continue;
                int fx = fxRegion[rRow + xx];
                if (ma >= 245) {
                    outRegion[rRow + xx] = fx;
                } else {
                    int orig = outRegion[rRow + xx];
                    int inv = 255 - ma;
                    int r = (((fx >> 16) & 0xFF) * ma + ((orig >> 16) & 0xFF) * inv) / 255;
                    int g = (((fx >> 8) & 0xFF) * ma + ((orig >> 8) & 0xFF) * inv) / 255;
                    int b = ((fx & 0xFF) * ma + (orig & 0xFF) * inv) / 255;
                    outRegion[rRow + xx] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
        }
        result.setPixels(outRegion, 0, rw, x0, y0, rw, rh);
        return result;
    }

    private void onStudioGenerateClicked() {
        if (isBusy) return;
        final Bitmap current = getCurrentBitmap();
        if (current == null) {
            openImagePicker();
            return;
        }
        if (!AiModelManager.isUltraReady(this)) {
            showUltraEngineDialog();
            return;
        }
        if (studioMode == AiPromptPresets.STUDIO_SCENE && !canvasView.hasMask()) {
            L10n.makeToast(this, "Нажмите «Авто-человек» или выделите объект, который оставить", Toast.LENGTH_SHORT).show();
            return;
        }
        if (studioMode == AiPromptPresets.STUDIO_REPLACE && !canvasView.hasMask()) {
            L10n.makeToast(this, "Тапните или закрасьте область на фото для замены", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ProLicenseManager.canRunAiEraser(this)) {
            ProLicenseDialogs.showProLicenseDialog(this, new Runnable() {
                @Override
                public void run() {
                    refreshLicenseBadge();
                }
            });
            return;
        }

        final int modeSnapshot = studioMode;
        final Bitmap maskCopy = (modeSnapshot == AiPromptPresets.STUDIO_STYLE) ? null : canvasView.copyMaskBitmap();
        if (modeSnapshot != AiPromptPresets.STUDIO_STYLE && maskCopy == null) return;

        AiPromptPresets.Preset[] presets = AiPromptPresets.getPresetsForMode(modeSnapshot);
        int pIdx = Math.max(0, Math.min(presets.length - 1, selectedPresetIdx[modeSnapshot]));
        AiPromptPresets.Preset preset = presets[pIdx];
        String userText = etPrompt != null ? etPrompt.getText().toString().trim() : "";
        savedPromptByMode[modeSnapshot] = userText;
        final String enPos = AiPromptPresets.buildClipPrompt(userText, modeSnapshot, preset);
        final String enNeg = AiPromptPresets.buildNegativePrompt(enPos, preset);
        final float strengthSnap = styleStrength;
        final boolean faceLockSnap = (modeSnapshot == AiPromptPresets.STUDIO_STYLE) && preserveFace;
        final long keySnap = currentBitmapKey;
        final RectF cachedFaceSnap = (cachedFaceBitmapKey == keySnap && cachedFaceBoxImg != null)
                ? new RectF(cachedFaceBoxImg) : null;

        isBusy = true;
        canvasView.setProcessing(true);
        btnErase.setText("Генерация Ultra ✦...");
        tvStatusTelemetry.setText("STUDIO · ПОДГОТОВКА СЦЕНЫ...");
        tvFloatingHint.setText("Запускаю генеративную AI-Студию...");
        tvFloatingHint.setVisibility(View.VISIBLE);
        updateActionButtons();

        worker.execute(new Runnable() {
            @Override
            public void run() {
                RectF faceBoxToUse = cachedFaceSnap;
                if (faceLockSnap && faceBoxToUse == null && AiModelManager.isPeopleReady(AiEraserActivity.this)) {
                    AiSmartSegmenter.SubjectResult sub =
                            AiSmartSegmenter.detectMainSubject(AiEraserActivity.this, current, keySnap);
                    if (sub.subjectMask != null && !sub.subjectMask.isRecycled()) {
                        sub.subjectMask.recycle();
                    }
                    if (sub.ok && sub.faceBoxImg != null) {
                        faceBoxToUse = new RectF(sub.faceBoxImg);
                    }
                }
                final RectF finalFaceFound = faceBoxToUse;
                final AiEraserEngine.EraseResult res = AiDiffusionUltraEngine.generateStudio(
                        AiEraserActivity.this,
                        current,
                        maskCopy,
                        modeSnapshot,
                        enPos,
                        enNeg,
                        strengthSnap,
                        faceLockSnap,
                        faceBoxToUse,
                        new AiDiffusionUltraEngine.ProgressListener() {
                            @Override
                            public void onStage(final String telemetryText, final String hintText) {
                                main.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (isFinishing() || isDestroyed()) return;
                                        tvStatusTelemetry.setText(telemetryText);
                                        tvFloatingHint.setText(hintText);
                                    }
                                });
                            }
                        }
                );
                if (maskCopy != null && !maskCopy.isRecycled()) {
                    maskCopy.recycle();
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        isBusy = false;
                        canvasView.setProcessing(false);
                        if (isFinishing() || isDestroyed()) {
                            if (res.resultBitmap != null) res.resultBitmap.recycle();
                            return;
                        }
                        if (!res.ok || res.resultBitmap == null) {
                            tvStatusTelemetry.setText("ОШИБКА AI-СТУДИИ");
                            L10n.makeToast(AiEraserActivity.this,
                                    "Ошибка генерации: " + (res.errorMessage != null ? res.errorMessage : "неизвестно"),
                                    Toast.LENGTH_LONG).show();
                            updateFloatingHint();
                            updateActionButtons();
                            return;
                        }

                        ProLicenseManager.recordCompletedErase(AiEraserActivity.this);
                        refreshLicenseBadge();
                        HapticEngine.playReactorIgnite(AiEraserActivity.this, true);

                        pushHistoryBitmap(res.resultBitmap);
                        currentBitmapKey = bitmapKeyGen.incrementAndGet();
                        cachedFaceBoxImg = finalFaceFound;
                        cachedFaceBitmapKey = (finalFaceFound != null) ? currentBitmapKey : -1L;
                        AiSmartSegmenter.invalidateEmbeddingCache();
                        canvasView.clearDetectedPeople();
                        // Hide the dashed Face-Lock guide once the finished generated photo is displayed!
                        canvasView.setFaceLockOverlayRect(null);
                        canvasView.setBitmaps(res.resultBitmap, originalBitmap, false, true);

                        String modeTag = modeSnapshot == AiPromptPresets.STUDIO_SCENE ? "ФОН"
                                : (modeSnapshot == AiPromptPresets.STUDIO_REPLACE ? "ЗАМЕНА" : "ОБРАЗ");
                        tvStatusTelemetry.setText(String.format(Locale.US,
                                "%d×%d · %s ЗА %.1f с · ULTRA ✦",
                                res.resultBitmap.getWidth(), res.resultBitmap.getHeight(),
                                modeTag, res.elapsedMs / 1000.0));
                        updateFloatingHint();
                        updateActionButtons();
                        prewarmForCurrentImage();
                    }
                });
            }
        });
    }

    private void onEraseClicked() {
        if (isBusy) return;
        Bitmap current = getCurrentBitmap();
        if (current == null) {
            openImagePicker();
            return;
        }
        if (!AiModelManager.isLamaReady(this)) {
            refreshModelPanel();
            L10n.makeToast(this, "Сначала загрузите AI-пакет Pro", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!canvasView.hasMask()) {
            L10n.makeToast(this, "Нажмите на объект или обведите его", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!ProLicenseManager.canRunAiEraser(this)) {
            ProLicenseDialogs.showProLicenseDialog(this, new Runnable() {
                @Override
                public void run() {
                    refreshLicenseBadge();
                }
            });
            return;
        }

        final Bitmap maskCopy = canvasView.copyMaskBitmap();
        if (maskCopy == null) return;
        final Bitmap srcRef = current;
        final boolean runUltra = useUltraDiffusion && AiModelManager.isUltraReady(this);

        isBusy = true;
        canvasView.setProcessing(true);
        btnErase.setText(runUltra ? "Ultra генерация..." : "LaMa удаляет...");
        tvStatusTelemetry.setText(runUltra ? "ULTRA AI · ДИФФУЗИЯ 1.23 ГБ..." : "НЕЙРОСЕТЬ LaMa FFC PRO...");
        tvFloatingHint.setText(runUltra ? "Запускаю генеративную диффузию..." : "Восстанавливаю фон...");
        updateActionButtons();

        worker.execute(new Runnable() {
            @Override
            public void run() {
                final AiEraserEngine.EraseResult res;
                if (runUltra) {
                    res = AiDiffusionUltraEngine.eraseUltra(
                            AiEraserActivity.this,
                            srcRef,
                            maskCopy,
                            new AiDiffusionUltraEngine.ProgressListener() {
                                @Override
                                public void onStage(final String telemetryText, final String hintText) {
                                    main.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (isFinishing() || isDestroyed()) return;
                                            tvStatusTelemetry.setText(telemetryText);
                                            tvFloatingHint.setText(hintText);
                                        }
                                    });
                                }
                            }
                    );
                } else {
                    res = AiEraserEngine.erase(AiEraserActivity.this, srcRef, maskCopy, 0);
                }
                maskCopy.recycle();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        isBusy = false;
                        canvasView.setProcessing(false);
                        if (isFinishing() || isDestroyed()) {
                            if (res.resultBitmap != null) res.resultBitmap.recycle();
                            return;
                        }
                        if (!res.ok || res.resultBitmap == null) {
                            tvStatusTelemetry.setText("ОШИБКА ОБРАБОТКИ");
                            L10n.makeToast(AiEraserActivity.this,
                                    (runUltra ? "Ошибка Ultra AI: " : "Ошибка LaMa: ")
                                            + (res.errorMessage != null ? res.errorMessage : "неизвестно"),
                                    Toast.LENGTH_LONG).show();
                            updateFloatingHint();
                            updateActionButtons();
                            return;
                        }

                        ProLicenseManager.recordCompletedErase(AiEraserActivity.this);
                        refreshLicenseBadge();
                        HapticEngine.playReactorIgnite(AiEraserActivity.this, true);

                        pushHistoryBitmap(res.resultBitmap);
                        currentBitmapKey = bitmapKeyGen.incrementAndGet();
                        AiSmartSegmenter.invalidateEmbeddingCache();
                        canvasView.clearDetectedPeople();
                        canvasView.setBitmaps(res.resultBitmap, originalBitmap, false, true);

                        String engineTag = runUltra ? " · ULTRA ✦" : (res.clusterCount > 1 ? (" · " + res.clusterCount + " зон") : " · LaMa");
                        tvStatusTelemetry.setText(String.format(Locale.US,
                                "%d×%d · ГОТОВО ЗА %.2f с%s",
                                res.resultBitmap.getWidth(), res.resultBitmap.getHeight(),
                                res.elapsedMs / 1000.0, engineTag));
                        updateFloatingHint();
                        updateActionButtons();

                        // Immediately re-embed updated photo in background for next instant smart tap!
                        prewarmForCurrentImage();
                    }
                });
            }
        });
    }

    private void pushHistoryBitmap(Bitmap bmp) {
        while (history.size() - 1 > historyIndex) {
            Bitmap removed = history.remove(history.size() - 1);
            if (removed != null && removed != originalBitmap && !removed.isRecycled()) {
                removed.recycle();
            }
        }
        history.add(bmp);
        historyIndex = history.size() - 1;
        while (history.size() > MAX_HISTORY) {
            Bitmap oldest = history.remove(0);
            if (oldest != null && oldest != originalBitmap && !oldest.isRecycled()) {
                oldest.recycle();
            }
            historyIndex--;
        }
    }

    private void performUndo() {
        if (isBusy) return;
        if (canvasView != null && canvasView.isSplitCompareMode()) {
            canvasView.setSplitCompareMode(false);
        }
        if (canvasView != null && canvasView.canUndoMask()) {
            cancelPendingAutoErase();
            canvasView.undoMask();
            updateFloatingHint();
            updateActionButtons();
            return;
        }
        if (historyIndex <= 0) return;
        cancelPendingAutoErase();
        historyIndex--;
        Bitmap cur = getCurrentBitmap();
        currentBitmapKey = bitmapKeyGen.incrementAndGet();
        cachedFaceBoxImg = null;
        cachedFaceBitmapKey = -1L;
        AiSmartSegmenter.invalidateEmbeddingCache();
        canvasView.clearDetectedPeople();
        canvasView.setFaceLockOverlayRect(null);
        canvasView.setBitmaps(cur, originalBitmap, false, false);
        updateFloatingHint();
        updateActionButtons();
        if (studioMode == AiPromptPresets.STUDIO_STYLE && preserveFace) {
            runBackgroundFaceDetect();
        } else {
            prewarmForCurrentImage();
        }
    }

    private void performRedo() {
        if (isBusy) return;
        if (canvasView != null && canvasView.isSplitCompareMode()) {
            canvasView.setSplitCompareMode(false);
        }
        if (canvasView != null && canvasView.canRedoMask()) {
            cancelPendingAutoErase();
            canvasView.redoMask();
            updateFloatingHint();
            updateActionButtons();
            return;
        }
        if (historyIndex < 0 || historyIndex >= history.size() - 1) return;
        cancelPendingAutoErase();
        historyIndex++;
        Bitmap cur = getCurrentBitmap();
        currentBitmapKey = bitmapKeyGen.incrementAndGet();
        cachedFaceBoxImg = null;
        cachedFaceBitmapKey = -1L;
        AiSmartSegmenter.invalidateEmbeddingCache();
        canvasView.clearDetectedPeople();
        canvasView.setFaceLockOverlayRect(null);
        canvasView.setBitmaps(cur, originalBitmap, false, false);
        updateFloatingHint();
        updateActionButtons();
        if (studioMode == AiPromptPresets.STUDIO_STYLE && preserveFace) {
            runBackgroundFaceDetect();
        } else {
            prewarmForCurrentImage();
        }
    }

    private Bitmap getCurrentBitmap() {
        if (historyIndex >= 0 && historyIndex < history.size()) {
            return history.get(historyIndex);
        }
        return null;
    }

    private void clearAllBitmaps() {
        for (Bitmap b : history) {
            if (b != null && !b.isRecycled()) b.recycle();
        }
        history.clear();
        historyIndex = -1;
        if (originalBitmap != null && !originalBitmap.isRecycled()) {
            originalBitmap.recycle();
        }
        originalBitmap = null;
    }

    private void saveCurrentToGallery() {
        final Bitmap cur = getCurrentBitmap();
        if (cur == null || isBusy) return;
        isBusy = true;
        btnSave.setText("...");
        updateActionButtons();

        worker.execute(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String err = null;
                String savedName = "KaiserAI_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".jpg";
                try {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Images.Media.DISPLAY_NAME, savedName);
                    cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                    cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/KaiserAI");
                    cv.put(MediaStore.Images.Media.IS_PENDING, 1);

                    Uri itemUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                    if (itemUri == null) throw new IllegalStateException("MediaStore не выдал URI");
                    OutputStream os = getContentResolver().openOutputStream(itemUri);
                    if (os == null) throw new IllegalStateException("Не удалось открыть поток записи");
                    try {
                        cur.compress(Bitmap.CompressFormat.JPEG, 96, os);
                        os.flush();
                    } finally {
                        os.close();
                    }
                    cv.clear();
                    cv.put(MediaStore.Images.Media.IS_PENDING, 0);
                    getContentResolver().update(itemUri, cv, null, null);
                    ok = true;
                } catch (Throwable t) {
                    err = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                }

                final boolean finalOk = ok;
                final String finalErr = err;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        isBusy = false;
                        btnSave.setText("Сохранить");
                        updateActionButtons();
                        if (finalOk) {
                            HapticEngine.playReactorIgnite(AiEraserActivity.this, true);
                            L10n.makeToast(AiEraserActivity.this,
                                    "Сохранено в Галерею (Pictures/KaiserAI)", Toast.LENGTH_LONG).show();
                        } else {
                            L10n.makeToast(AiEraserActivity.this,
                                    "Ошибка сохранения: " + finalErr, Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });
    }

    private void shareCurrentPhoto() {
        final Bitmap cur = getCurrentBitmap();
        if (cur == null || isBusy) return;
        isBusy = true;
        updateActionButtons();

        worker.execute(new Runnable() {
            @Override
            public void run() {
                String err = null;
                try {
                    File outFile = ScreenshotProvider.getStudioShareFile(AiEraserActivity.this);
                    FileOutputStream fos = new FileOutputStream(outFile);
                    try {
                        cur.compress(Bitmap.CompressFormat.JPEG, 95, fos);
                        fos.flush();
                    } finally {
                        fos.close();
                    }
                } catch (Throwable t) {
                    err = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                }

                final String finalErr = err;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        isBusy = false;
                        updateActionButtons();
                        if (finalErr != null) {
                            L10n.makeToast(AiEraserActivity.this, "Ошибка экспорта: " + finalErr, Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            Uri uri = ScreenshotProvider.getStudioShareUri();
                            Intent share = new Intent(Intent.ACTION_SEND);
                            share.setType("image/jpeg");
                            share.putExtra(Intent.EXTRA_STREAM, uri);
                            share.setClipData(ClipData.newRawUri("KaiStudio_Result.jpg", uri));
                            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(Intent.createChooser(share, "Поделиться фото"));
                        } catch (Throwable t) {
                            L10n.makeToast(AiEraserActivity.this, "Нет приложения для отправки фото", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    private void refreshCompareChip() {
        if (btnCompare == null) return;
        boolean active = canvasView != null && canvasView.isSplitCompareMode();
        styleSmallToggleChip(btnCompare, active, EliteUiComponents.COL_CYAN_ICE);
        btnCompare.setText(active ? "Шторка ✓" : "До/После");
    }

    private void updateActionButtons() {
        boolean hasImg = getCurrentBitmap() != null;
        // Blur and mosaic run on the CPU, even before the optional model download.
        boolean localPrivacy = privacyModeActive && studioMode == AiPromptPresets.STUDIO_ERASER;
        modelDownloadPanel.setVisibility(suiteReady || localPrivacy ? View.GONE : View.VISIBLE);
        editorControlsPanel.setVisibility(hasImg && (suiteReady || localPrivacy) ? View.VISIBLE : View.GONE);
        studioModeBar.setVisibility(suiteReady ? View.VISIBLE : View.GONE);
        eraserModeBar.setVisibility(suiteReady && studioMode == AiPromptPresets.STUDIO_ERASER
                ? View.VISIBLE : View.GONE);
        openModels.setVisibility(!suiteReady && localPrivacy ? View.VISIBLE : View.GONE);
        usePrivacy.setEnabled(!isBusy);
        tvStatusTelemetry.setVisibility(hasImg || isBusy ? View.VISIBLE : View.GONE);
        btnShare.setVisibility(hasImg ? View.VISIBLE : View.GONE);
        btnSave.setVisibility(historyIndex > 0 ? View.VISIBLE : View.GONE);
        btnCompare.setVisibility(historyIndex > 0 ? View.VISIBLE : View.GONE);
        boolean hasMask = canvasView != null && canvasView.hasMask();
        boolean ultraReady = AiModelManager.isUltraReady(this);
        boolean canUndo = !isBusy && (historyIndex > 0 || (canvasView != null && canvasView.canUndoMask()));
        boolean canRedo = !isBusy && ((historyIndex >= 0 && historyIndex < history.size() - 1)
                || (canvasView != null && canvasView.canRedoMask()));
        boolean canCompare = !isBusy && hasImg && historyIndex > 0;
        boolean canSave = !isBusy && hasImg && historyIndex > 0;
        boolean canShare = !isBusy && hasImg;

        boolean canRunPrimary;
        if (studioMode == AiPromptPresets.STUDIO_ERASER) {
            canRunPrimary = privacyModeActive
                    ? (!isBusy && hasImg && hasMask)
                    : (!isBusy && hasImg && hasMask && AiModelManager.isLamaReady(this));
        } else if (!ultraReady) {
            // Allow tapping CTA to open Ultra AI download dialog directly!
            canRunPrimary = !isBusy && hasImg;
        } else if (studioMode == AiPromptPresets.STUDIO_STYLE) {
            canRunPrimary = !isBusy && hasImg;
        } else {
            canRunPrimary = !isBusy && hasImg && hasMask;
        }

        if (btnUndo != null) {
            btnUndo.setText(historyIndex > 0 ? ("↶ " + historyIndex) : "↶");
        }
        setEnabledAlpha(btnUndo, canUndo);
        setEnabledAlpha(btnRedo, canRedo);
        setEnabledAlpha(btnCompare, canCompare);
        if (!canCompare && canvasView != null && canvasView.isSplitCompareMode()) {
            canvasView.setSplitCompareMode(false);
        }
        refreshCompareChip();
        setEnabledAlpha(btnShare, canShare);
        setEnabledAlpha(btnSave, canSave);
        btnUltraToggle.setVisibility(studioMode == AiPromptPresets.STUDIO_ERASER && !privacyModeActive ? View.VISIBLE : View.GONE);
        setEnabledAlpha(btnClearMask, !isBusy && hasMask);
        setEnabledAlpha(btnAutoSubject, !isBusy && hasImg && AiModelManager.isPeopleReady(this));
        setEnabledAlpha(btnErase, canRunPrimary);

        if (!isBusy) {
            if (studioMode == AiPromptPresets.STUDIO_ERASER) {
                if (privacyModeActive) {
                    btnErase.setText(privacyMosaicStyle ? "Скрыть (Мозаика)" : "Скрыть (Блюр)");
                } else if (activeMode == AiEraserCanvasView.MODE_PEOPLE) {
                    int sel = canvasView.getSelectedPeopleCount();
                    btnErase.setText(sel > 0 ? ("Стереть прохожих (" + sel + ")") : "Выберите человека");
                } else {
                    btnErase.setText("Стереть объект");
                }
            } else if (!ultraReady) {
                btnErase.setText("Скачать Ultra AI (1.23 ГБ) ✦");
            } else if (studioMode == AiPromptPresets.STUDIO_SCENE) {
                btnErase.setText(hasMask ? "Создать сцену ✦" : "Выделите человека / объект");
            } else if (studioMode == AiPromptPresets.STUDIO_REPLACE) {
                btnErase.setText(hasMask ? "Заменить область ✦" : "Выделите область замены");
            } else {
                btnErase.setText("Переделать фото ✦");
            }
        }
    }

    private void setEnabledAlpha(View v, boolean enabled) {
        if (v == null) return;
        v.setEnabled(enabled);
        v.setAlpha(enabled ? 1f : 0.34f);
    }

    private TextView createCircleIconBtn(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(EliteUiComponents.COL_INK);
        tv.setTypeface(AppTypography.bold(this));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x20FFFFFF);
        bg.setStroke(dpInt(1), 0x26FFFFFF);
        tv.setBackground(bg);
        tv.setLayoutParams(new LinearLayout.LayoutParams(dpInt(36), dpInt(36)));
        tv.setClickable(true);
        EliteUiComponents.attachPressPhysics(tv, 0.92f);
        return tv;
    }

    private TextView createMiniChip(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(11.8f);
        tv.setTypeface(AppTypography.semiBold(this));
        tv.setTextColor(EliteUiComponents.COL_PLATINUM);
        tv.setPadding(dpInt(10), dpInt(6), dpInt(10), dpInt(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpInt(99));
        bg.setColor(0x1AFFFFFF);
        bg.setStroke(dpInt(1), 0x24FFFFFF);
        tv.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dpInt(6), 0);
        tv.setLayoutParams(lp);
        tv.setClickable(true);
        EliteUiComponents.attachPressPhysics(tv, 0.95f);
        return tv;
    }

    private TextView createPillBtn(String text, boolean primary) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setTextSize(13.5f);
        tv.setTypeface(primary ? AppTypography.bold(this) : AppTypography.semiBold(this));
        tv.setTextColor(primary ? EliteUiComponents.COL_CTA_INK : EliteUiComponents.COL_INK);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpInt(999));
        if (primary) {
            bg.setColor(EliteUiComponents.COL_CTA_BG);
        } else {
            bg.setColor(0x20FFFFFF);
            bg.setStroke(dpInt(1), 0x2CFFFFFF);
        }
        tv.setBackground(bg);
        tv.setClickable(true);
        EliteUiComponents.attachPressPhysics(tv, 0.96f);
        return tv;
    }

    private void styleOpticalSeekBar(SeekBar sb) {
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setShape(GradientDrawable.RECTANGLE);
        trackBg.setCornerRadius(dpInt(99));
        trackBg.setColor(0x28FFFFFF);
        trackBg.setSize(0, dpInt(4));

        GradientDrawable progFill = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{EliteUiComponents.COL_SAPPHIRE, EliteUiComponents.COL_CYAN_ICE}
        );
        progFill.setShape(GradientDrawable.RECTANGLE);
        progFill.setCornerRadius(dpInt(99));
        progFill.setSize(0, dpInt(4));

        ClipDrawable clipProg = new ClipDrawable(progFill, Gravity.START, ClipDrawable.HORIZONTAL);
        LayerDrawable layers = new LayerDrawable(new Drawable[]{trackBg, clipProg});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        layers.setLayerGravity(0, Gravity.CENTER_VERTICAL);
        layers.setLayerGravity(1, Gravity.CENTER_VERTICAL);
        layers.setLayerHeight(0, dpInt(4));
        layers.setLayerHeight(1, dpInt(4));
        sb.setProgressDrawable(layers);

        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setSize(dpInt(18), dpInt(18));
        thumb.setColor(0xFFF6F8FC);
        thumb.setStroke(dpInt(2), EliteUiComponents.COL_CYAN_ICE);
        sb.setThumb(thumb);
        sb.setPadding(dpInt(10), 0, dpInt(10), 0);
    }

    private int dpInt(float v) {
        return (int) (v * dp + 0.5f);
    }
}
