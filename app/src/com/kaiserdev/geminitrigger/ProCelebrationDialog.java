package com.kaiserdev.geminitrigger;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Full-screen Cinematic PRO Welcome & Celebration Overlay (Spatial Titanium & Champagne Obsidian).
 *
 * Choreography:
 *  - 0 ms: Obsidian velvet stage fade-in + double-pulse tactile ignition haptic.
 *  - 60 ms: Refractive sapphire-champagne shockwave + 54 luminous optical sparks & bokeh particles.
 *  - 120 ms: Watchmaker-grade animated diamond PRO emblem springs in with rotating celestial rings.
 *  - 180-560 ms: Staggered typography, personal Support ID status, 3 machined glass unlock cards,
 *    and sweeping metallic light sheen across the dialog card.
 *
 * Shown automatically ONCE per PRO grant (including existing PRO users upgrading to v5.7.0,
 * newly activated keys, 1-click panel grants, and Widevine TEE reinstall auto-recoveries).
 */
public final class ProCelebrationDialog {

    private static final AtomicBoolean SHOWING = new AtomicBoolean(false);

    private ProCelebrationDialog() {
    }

    public static void showIfNeeded(final Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (!ProLicenseManager.shouldShowProCelebration(activity)) {
            return;
        }
        show(activity, false);
    }

    public static void show(final Activity activity, final boolean isReplay) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        final ProLicenseManager.LicenseStatus st = ProLicenseManager.getStatus(activity);
        if (!st.isPro && !isReplay) {
            return;
        }
        if (!SHOWING.compareAndSet(false, true)) {
            return;
        }
        if (!isReplay) {
            ProLicenseManager.markProCelebrationShown(activity);
        }

        final float dp = activity.getResources().getDisplayMetrics().density;
        final Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setDimAmount(0.0f);
            win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            win.setStatusBarColor(Color.TRANSPARENT);
            win.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                WindowManager.LayoutParams lp = win.getAttributes();
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                win.setAttributes(lp);
            }
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    win.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                    win.getAttributes().setBlurBehindRadius(dpInt(dp, 26));
                } catch (Throwable ignored) {
                }
            }
        }

        final FrameLayout root = new FrameLayout(activity);
        root.setAlpha(0f);

        // Layer 0: Full-screen cinematic obsidian stage with volumetric rays, shockwave & optical sparks
        final CinematicStageView stageView = new CinematicStageView(activity, dp);
        root.addView(stageView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Layer 1: Centered scrollable luxury obsidian card
        ScrollView sv = new ScrollView(activity);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(true);

        LinearLayout centerWrap = new LinearLayout(activity);
        centerWrap.setOrientation(LinearLayout.VERTICAL);
        centerWrap.setGravity(Gravity.CENTER);
        centerWrap.setPadding(dpInt(dp, 18), dpInt(dp, 36), dpInt(dp, 18), dpInt(dp, 32));

        // Card container with animated diagonal champagne/platinum shimmer overlay
        final FrameLayout cardFrame = new FrameLayout(activity);
        cardFrame.setScaleX(0.90f);
        cardFrame.setScaleY(0.90f);
        cardFrame.setAlpha(0f);
        cardFrame.setTranslationY(dpInt(dp, 26));
        cardFrame.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 28f,
                0xEE0F1420, 0xEE090C14,
                0x78F5D08A, 0x4467E8F9, 0x1EFFFFFF
        ));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            cardFrame.setClipToOutline(true);
            cardFrame.setElevation(dpInt(dp, 24));
        }

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dpInt(dp, 22), dpInt(dp, 26), dpInt(dp, 22), dpInt(dp, 22));

        // 1. Animated Diamond Watchmaker Crest (92x92 dp)
        final ProDiamondCrestView crest = new ProDiamondCrestView(activity, dp);
        crest.setScaleX(0.42f);
        crest.setScaleY(0.42f);
        crest.setAlpha(0f);
        LinearLayout.LayoutParams crestLp = new LinearLayout.LayoutParams(dpInt(dp, 92), dpInt(dp, 92));
        crestLp.setMargins(0, 0, 0, dpInt(dp, 14));
        card.addView(crest, crestLp);

        // 2. Champagne-Gold & Sapphire Pill Badge
        TextView tvBadge = new TextView(activity);
        tvBadge.setText("✦  KAIASSIST PRO · АКТИВИРОВАН  ✦");
        tvBadge.setTextSize(10.5f);
        tvBadge.setTypeface(AppTypography.monoSemiBold(activity));
        tvBadge.setTextColor(0xFFF5D89A);
        tvBadge.setLetterSpacing(0.11f);
        tvBadge.setPadding(dpInt(dp, 14), dpInt(dp, 5), dpInt(dp, 14), dpInt(dp, 5));
        GradientDrawable badgeBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x2CF5D08A, 0x265B95FF}
        );
        badgeBg.setCornerRadius(dpInt(dp, 999));
        badgeBg.setStroke(dpInt(dp, 1), 0x66F5D08A);
        tvBadge.setBackground(badgeBg);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        badgeLp.setMargins(0, 0, 0, dpInt(dp, 14));
        prepareStagger(tvBadge, dp, 14);
        card.addView(tvBadge, badgeLp);

        // 3. Cinema Display Headline
        TextView tvTitle = new TextView(activity);
        tvTitle.setText("Поздравляем с PRO!");
        tvTitle.setTextSize(25f);
        tvTitle.setTypeface(AppTypography.bold(activity));
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setLetterSpacing(-0.02f);
        prepareStagger(tvTitle, dp, 16);
        card.addView(tvTitle);

        // 4. Personal ID + Expiry Subtitle
        String expiryText = (st.expiresAtSec > 0L)
                ? ("до " + formatDate(st.expiresAtSec))
                : "бессрочный доступ";
        String codeText = (st.supportCode != null && !st.supportCode.isEmpty())
                ? st.supportCode
                : ProLicenseManager.getSupportCode(activity);
        TextView tvSub = new TextView(activity);
        tvSub.setText("Привязано к вашему ID " + codeText + " · " + expiryText);
        tvSub.setTextSize(12.5f);
        tvSub.setTypeface(AppTypography.medium(activity));
        tvSub.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        tvSub.setGravity(Gravity.CENTER);
        tvSub.setPadding(dpInt(dp, 6), dpInt(dp, 6), dpInt(dp, 6), dpInt(dp, 18));
        prepareStagger(tvSub, dp, 16);
        card.addView(tvSub);

        // 5. Three Unlocked Luxury Feature Tiles
        boolean isLite = BuildFlavor.IS_LITE;
        LinearLayout row1 = createPerkRow(
                activity, dp,
                "✦", 0xFFF5D89A,
                isLite ? "Разбан ИИ-ластика Vivo (без VPN)" : "Безлимитная AI-Студия + Ластик Vivo",
                isLite ? "Доступ к офлайн-моделям OriginOS и родному NPU-ластику без VPN"
                        : "Удаление объектов, прохожие, смена фона и разбан ИИ-ластика Vivo без VPN"
        );
        LinearLayout row2 = createPerkRow(
                activity, dp,
                "◈", EliteUiComponents.COL_CYAN_ICE,
                isLite ? "Своя фраза голосовой активации" : "Своя фраза и Офлайн Ultra AI",
                isLite ? "Любая удобная фраза вместо стандартной «Привет Кай» для офлайн-отклика"
                        : "Любая фраза вместо «Привет Кай» плюс генеративная диффузия на смартфоне"
        );
        LinearLayout row3 = createPerkRow(
                activity, dp,
                "❖", EliteUiComponents.COL_LED_GREEN,
                "Аппаратная защита Widevine TEE",
                "PRO закреплён за вашим устройством и восстановится даже после переустановки"
        );
        prepareStagger(row1, dp, 18);
        prepareStagger(row2, dp, 18);
        prepareStagger(row3, dp, 18);
        card.addView(row1);
        card.addView(row2);
        card.addView(row3);

        // 6. Primary Champagne-Platinum CTA Button
        TextView btnPrimary = new TextView(activity);
        btnPrimary.setText("Начать работу ✦");
        btnPrimary.setGravity(Gravity.CENTER);
        btnPrimary.setTextSize(14.5f);
        btnPrimary.setTypeface(AppTypography.bold(activity));
        btnPrimary.setTextColor(0xFF0A0D14);
        GradientDrawable ctaBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFFAF6EE, 0xFFF5D89A, 0xFFEAF2FF}
        );
        ctaBg.setCornerRadius(dpInt(dp, 999));
        btnPrimary.setBackground(ctaBg);
        btnPrimary.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnPrimary, 0.96f);
        LinearLayout.LayoutParams ctaLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 48));
        ctaLp.setMargins(0, dpInt(dp, 14), 0, 0);
        prepareStagger(btnPrimary, dp, 18);
        btnPrimary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                dialog.dismiss();
            }
        });
        card.addView(btnPrimary, ctaLp);

        // 7. Secondary Shortcut: Open AI Studio directly (when shown from InfoActivity)
        TextView btnOpenStudio = null;
        if (!BuildFlavor.IS_LITE && !(activity instanceof AiEraserActivity)) {
            btnOpenStudio = new TextView(activity);
            btnOpenStudio.setText("Открыть AI-Студию Pro →");
            btnOpenStudio.setGravity(Gravity.CENTER);
            btnOpenStudio.setTextSize(12.5f);
            btnOpenStudio.setTypeface(AppTypography.semiBold(activity));
            btnOpenStudio.setTextColor(EliteUiComponents.COL_PLATINUM);
            btnOpenStudio.setPadding(dpInt(dp, 12), dpInt(dp, 12), dpInt(dp, 12), dpInt(dp, 4));
            btnOpenStudio.setClickable(true);
            prepareStagger(btnOpenStudio, dp, 14);
            btnOpenStudio.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    HapticEngine.playClick(activity, v);
                    dialog.dismiss();
                    try {
                        Intent intent = new Intent(activity, AiEraserActivity.class);
                        activity.startActivity(intent);
                    } catch (Throwable ignored) {
                    }
                }
            });
            card.addView(btnOpenStudio);
        }

        cardFrame.addView(card, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        // Subtle sweeping diagonal specular sheen over card
        final CardSheenOverlayView sheenView = new CardSheenOverlayView(activity);
        cardFrame.addView(sheenView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        centerWrap.addView(cardFrame, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        sv.addView(centerWrap);
        root.addView(sv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        dialog.setContentView(root);
        if (win != null) {
            win.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);

        final Handler mainH = new Handler(Looper.getMainLooper());
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                mainH.removeCallbacksAndMessages(null);
                stageView.stopAnimation();
                crest.stopAnimation();
                sheenView.stopAnimation();
                SHOWING.set(false);
            }
        });

        try {
            L10n.show(dialog);
        } catch (Throwable ignored) {
            SHOWING.set(false);
            return;
        }

        // Launch synchronized cinema choreography & dual tactile haptic
        HapticEngine.playReactorIgnite(activity, true);
        mainH.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (dialog.isShowing() && !activity.isFinishing()) {
                    HapticEngine.playClick(activity);
                }
            }
        }, 170L);

        stageView.startAnimation();
        crest.startAnimation();
        sheenView.startAnimation();

        root.animate().alpha(1f).setDuration(260L).setInterpolator(new DecelerateInterpolator(1.6f)).start();
        cardFrame.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(70L)
                .setDuration(420L)
                .setInterpolator(new DecelerateInterpolator(2.1f))
                .start();
        crest.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(130L)
                .setDuration(520L)
                .setInterpolator(new OvershootInterpolator(1.35f))
                .start();

        revealStagger(tvBadge, 210L);
        revealStagger(tvTitle, 270L);
        revealStagger(tvSub, 330L);
        revealStagger(row1, 390L);
        revealStagger(row2, 450L);
        revealStagger(row3, 510L);
        revealStagger(btnPrimary, 580L);
        if (btnOpenStudio != null) {
            revealStagger(btnOpenStudio, 640L);
        }
    }

    private static void prepareStagger(View v, float dp, float offsetDp) {
        v.setAlpha(0f);
        v.setTranslationY(offsetDp * dp);
    }

    private static void revealStagger(View v, long delayMs) {
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(360L)
                .setInterpolator(new DecelerateInterpolator(1.8f))
                .start();
    }

    private static LinearLayout createPerkRow(Activity a, float dp, String glyph, int glyphColor, String title, String desc) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(dp, 13), dpInt(dp, 11), dpInt(dp, 13), dpInt(dp, 11));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpInt(dp, 16));
        bg.setColor(0xA8131A29);
        bg.setStroke(dpInt(dp, 1), 0x22FFFFFF);
        row.setBackground(bg);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rLp.setMargins(0, 0, 0, dpInt(dp, 8));
        row.setLayoutParams(rLp);

        TextView icon = new TextView(a);
        icon.setText(glyph);
        icon.setGravity(Gravity.CENTER);
        icon.setTextSize(15f);
        icon.setTextColor(glyphColor);
        GradientDrawable icBg = new GradientDrawable();
        icBg.setShape(GradientDrawable.OVAL);
        icBg.setColor((0x24 << 24) | (glyphColor & 0x00FFFFFF));
        icBg.setStroke(dpInt(dp, 1), (0x55 << 24) | (glyphColor & 0x00FFFFFF));
        icon.setBackground(icBg);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dpInt(dp, 34), dpInt(dp, 34));
        iLp.setMargins(0, 0, dpInt(dp, 12), 0);
        row.addView(icon, iLp);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(a);
        tvT.setText(title);
        tvT.setTextSize(13.2f);
        tvT.setTypeface(AppTypography.semiBold(a));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvD = new TextView(a);
        tvD.setText(desc);
        tvD.setTextSize(11.3f);
        tvD.setTypeface(AppTypography.regular(a));
        tvD.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvD.setPadding(0, dpInt(dp, 2), 0, 0);
        col.addView(tvD);

        row.addView(col);
        return row;
    }

    private static String formatDate(long epochSec) {
        try {
            return new SimpleDateFormat("dd.MM.yyyy", Locale.US).format(new Date(epochSec * 1000L));
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static int dpInt(float dp, float v) {
        return (int) (v * dp + 0.5f);
    }

    /**
     * Full-screen atmospheric obsidian velvet curtain + rotating champagne/sapphire aura +
     * expanding shockwave ring + 54 physics-driven diamond & champagne-gold optical sparks.
     */
    private static final class CinematicStageView extends View {
        private static final int SPARK_COUNT = 54;
        private static final int[] PALETTE = new int[]{
                0xFFF5D89A, // Champagne Gold
                0xFFFFF4DC, // Warm Platinum
                0xFF67E8F9, // Ice Cyan
                0xFF7CAEFF, // Sapphire Light
                0xFFE2ECFF  // Silver Titanium
        };

        private final float dp;
        private final Paint auraGoldPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint auraSapphirePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final float[] angle = new float[SPARK_COUNT];
        private final float[] speed = new float[SPARK_COUNT];
        private final float[] size = new float[SPARK_COUNT];
        private final float[] phase = new float[SPARK_COUNT];
        private final float[] driftY = new float[SPARK_COUNT];
        private final int[] color = new int[SPARK_COUNT];

        private ValueAnimator anim;
        private float elapsedSec = 0f;

        CinematicStageView(Context context, float dp) {
            super(context);
            this.dp = dp;
            ringPaint.setStyle(Paint.Style.STROKE);
            sparkPaint.setStyle(Paint.Style.FILL);
            glowPaint.setStyle(Paint.Style.FILL);

            int seed = 0x7A31E9;
            for (int i = 0; i < SPARK_COUNT; i++) {
                seed = seed * 1664525 + 1013904223;
                float r1 = ((seed >>> 16) & 0xFFFF) / 65535f;
                seed = seed * 1664525 + 1013904223;
                float r2 = ((seed >>> 16) & 0xFFFF) / 65535f;
                seed = seed * 1664525 + 1013904223;
                float r3 = ((seed >>> 16) & 0xFFFF) / 65535f;

                angle[i] = r1 * (float) (Math.PI * 2.0);
                speed[i] = (70f + r2 * 210f) * dp;
                size[i] = (1.3f + r3 * 2.8f) * dp;
                phase[i] = r1 * 6.283f;
                driftY[i] = (14f + r2 * 34f) * dp;
                color[i] = PALETTE[i % PALETTE.length];
            }
        }

        void startAnimation() {
            stopAnimation();
            final long startMs = android.os.SystemClock.uptimeMillis();
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(1000L);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    elapsedSec = (android.os.SystemClock.uptimeMillis() - startMs) * 0.001f;
                    invalidate();
                }
            });
            anim.start();
        }

        void stopAnimation() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            float maxD = Math.max(w, h);
            auraGoldPaint.setShader(new RadialGradient(
                    w * 0.5f, h * 0.34f, maxD * 0.48f,
                    new int[]{0x42F5D08A, 0x165B95FF, 0x0005070D},
                    new float[]{0f, 0.50f, 1f},
                    Shader.TileMode.CLAMP
            ));
            auraSapphirePaint.setShader(new RadialGradient(
                    w * 0.5f, h * 0.66f, maxD * 0.52f,
                    new int[]{0x383B82F6, 0x1267E8F9, 0x0005070D},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            // Deep obsidian velvet curtain
            canvas.drawColor(0xE005070D);

            // Breathing dual luxury aura bloom behind the dialog
            float pulse = 0.85f + 0.15f * (float) Math.sin(elapsedSec * 1.6f);
            auraGoldPaint.setAlpha(Math.round(230f * pulse));
            canvas.drawRect(0f, 0f, w, h, auraGoldPaint);
            canvas.drawRect(0f, 0f, w, h, auraSapphirePaint);

            float cx = w * 0.5f;
            float cy = h * 0.34f;

            // Dual refractive expanding shockwave rings at launch (0.0 -> 1.15s)
            if (elapsedSec < 1.15f) {
                float p1 = Math.min(1f, elapsedSec / 0.88f);
                float ease1 = 1f - (1f - p1) * (1f - p1) * (1f - p1);
                float r1 = (24f * dp) + Math.max(w, h) * 0.56f * ease1;
                float a1 = (1f - p1) * (1f - p1);
                ringPaint.setStrokeWidth(2.4f * dp * (1f - 0.5f * p1));
                ringPaint.setColor((Math.round(a1 * 185f) << 24) | 0x00F5D89A);
                canvas.drawCircle(cx, cy, r1, ringPaint);

                if (elapsedSec > 0.10f) {
                    float p2 = Math.min(1f, (elapsedSec - 0.10f) / 0.95f);
                    float ease2 = 1f - (1f - p2) * (1f - p2);
                    float r2 = (18f * dp) + Math.max(w, h) * 0.46f * ease2;
                    float a2 = (1f - p2) * (1f - p2);
                    ringPaint.setStrokeWidth(1.5f * dp);
                    ringPaint.setColor((Math.round(a2 * 145f) << 24) | 0x0067E8F9);
                    canvas.drawCircle(cx, cy, r2, ringPaint);
                }
            }

            // Luminous champagne-gold & platinum optical burst sparks + slow ambient stardust
            float t = Math.max(0f, elapsedSec - 0.06f);
            for (int i = 0; i < SPARK_COUNT; i++) {
                float travel = (float) (1.0 - Math.exp(-t * 1.45));
                float dist = speed[i] * travel * 1.35f + (t * 8f * dp);
                float px = cx + (float) Math.cos(angle[i]) * dist;
                float py = cy + (float) Math.sin(angle[i]) * dist - driftY[i] * Math.min(t, 6f) * 0.35f;
                // Gentle wrap once far off screen for ongoing ambient atmosphere
                if (px < -30 || px > w + 30 || py < -30 || py > h + 30) {
                    continue;
                }
                float lifeFade = (t < 0.2f)
                        ? (t / 0.2f)
                        : (float) Math.max(0.20, Math.exp(-(t - 0.2f) * 0.42));
                float twinkle = 0.55f + 0.45f * (float) Math.sin(elapsedSec * 3.8f + phase[i]);
                int alpha = Math.max(0, Math.min(255, Math.round(lifeFade * twinkle * 235f)));
                int rgb = color[i] & 0x00FFFFFF;

                // Soft bokeh halo
                glowPaint.setColor((Math.round(alpha * 0.26f) << 24) | rgb);
                canvas.drawCircle(px, py, size[i] * 2.6f, glowPaint);

                // Crisp diamond core
                sparkPaint.setColor((alpha << 24) | rgb);
                canvas.drawCircle(px, py, size[i], sparkPaint);
            }
        }
    }

    /**
     * Precision watchmaker-grade animated PRO Crest (rotating champagne-gold & sapphire arcs,
     * calibrated 24-tick bezel, and luminous 4-point platinum diamond emblem).
     */
    private static final class ProDiamondCrestView extends View {
        private final float dp;
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path starPath = new Path();
        private final RectF arcRect = new RectF();

        private ValueAnimator anim;
        private float angleDeg = 0f;

        ProDiamondCrestView(Context context, float dp) {
            super(context);
            this.dp = dp;
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeCap(Paint.Cap.ROUND);
            tickPaint.setStyle(Paint.Style.STROKE);
            tickPaint.setStrokeCap(Paint.Cap.ROUND);
            starPaint.setStyle(Paint.Style.FILL);
        }

        void startAnimation() {
            stopAnimation();
            anim = ValueAnimator.ofFloat(0f, 360f);
            anim.setDuration(9000L);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    angleDeg = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        void stopAnimation() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float rad = Math.min(w, h) * 0.5f;
            haloPaint.setShader(new RadialGradient(
                    cx, cy, rad,
                    new int[]{0x55F5D89A, 0x265B95FF, 0x00080A0F},
                    new float[]{0f, 0.58f, 1f},
                    Shader.TileMode.CLAMP
            ));
            corePaint.setShader(new RadialGradient(
                    cx, cy - rad * 0.14f, rad * 0.62f,
                    new int[]{0xFF1F283D, 0xFF0E1422, 0xFF080B12},
                    new float[]{0f, 0.68f, 1f},
                    Shader.TileMode.CLAMP
            ));
            ringPaint.setShader(new SweepGradient(
                    cx, cy,
                    new int[]{0xFFF5D89A, 0xFF67E8F9, 0xFF5B95FF, 0x00FFFFFF, 0xFFF5D89A},
                    new float[]{0f, 0.26f, 0.52f, 0.78f, 1f}
            ));
            starPaint.setShader(new LinearGradient(
                    cx - rad * 0.35f, cy - rad * 0.35f, cx + rad * 0.35f, cy + rad * 0.35f,
                    new int[]{0xFFFFF8E7, 0xFFF5D89A, 0xFF93E5FF},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float r = Math.min(w, h) * 0.5f;

            // Soft champagne-sapphire halo
            canvas.drawCircle(cx, cy, r, haloPaint);

            // Calibrated 24-tick outer watchmaker dial
            tickPaint.setStrokeWidth(1.1f * dp);
            for (int i = 0; i < 24; i++) {
                double a = Math.toRadians(i * 15.0);
                boolean major = (i % 6 == 0);
                float rIn = r * (major ? 0.76f : 0.82f);
                float rOut = r * 0.90f;
                tickPaint.setColor(major ? 0xCCF5D89A : 0x48DCEBFF);
                canvas.drawLine(
                        cx + (float) Math.cos(a) * rIn,
                        cy + (float) Math.sin(a) * rIn,
                        cx + (float) Math.cos(a) * rOut,
                        cy + (float) Math.sin(a) * rOut,
                        tickPaint
                );
            }

            // Rotating luminous champagne-sapphire sweep ring
            canvas.save();
            canvas.rotate(angleDeg, cx, cy);
            float ringR = r * 0.70f;
            arcRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR);
            ringPaint.setStrokeWidth(2.4f * dp);
            canvas.drawOval(arcRect, ringPaint);
            canvas.restore();

            // Inner obsidian medallion core
            canvas.drawCircle(cx, cy, r * 0.58f, corePaint);

            // Luminous 4-point faceted KaiAssist Pro star crest
            float s = r * 0.34f;
            float inner = s * 0.28f;
            starPath.reset();
            starPath.moveTo(cx, cy - s);
            starPath.quadTo(cx + inner * 0.3f, cy - inner * 0.3f, cx + s, cy);
            starPath.quadTo(cx + inner * 0.3f, cy + inner * 0.3f, cx, cy + s);
            starPath.quadTo(cx - inner * 0.3f, cy + inner * 0.3f, cx - s, cy);
            starPath.quadTo(cx - inner * 0.3f, cy - inner * 0.3f, cx, cy - s);
            starPath.close();
            canvas.drawPath(starPath, starPaint);
        }
    }

    /**
     * Sweeping diagonal metallic specular reflection across the celebration card every ~3.4s.
     */
    private static final class CardSheenOverlayView extends View {
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ValueAnimator anim;
        private float pos = -0.5f;

        CardSheenOverlayView(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(widthMeasureSpec) : 0;
            int h = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(heightMeasureSpec) : 0;
            setMeasuredDimension(w, h);
        }

        void startAnimation() {
            stopAnimation();
            anim = ValueAnimator.ofFloat(-0.6f, 2.2f);
            anim.setDuration(3400L);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    pos = (Float) animation.getAnimatedValue();
                    if (pos <= 1.45f) {
                        invalidate();
                    }
                }
            });
            anim.start();
        }

        void stopAnimation() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0 || pos > 1.45f) return;
            float x0 = w * pos;
            float band = w * 0.32f;
            sheenPaint.setShader(new LinearGradient(
                    x0 - band, 0f, x0 + band, h * 0.42f,
                    new int[]{0x00FFFFFF, 0x1AF5D89A, 0x16FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.45f, 0.58f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRect(0f, 0f, w, h, sheenPaint);
        }
    }
}
