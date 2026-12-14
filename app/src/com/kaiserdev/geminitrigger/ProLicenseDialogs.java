package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Optical Obsidian Pro License & Support-ID Access modal sheet.
 * Automatically syncs Premium access bound to the user's Support ID (KAI-XXXX-XXXX)
 * against https://kaistudio.ru/api/pro-sync.php (ECDSA P-256 signed 48h lease).
 */
public final class ProLicenseDialogs {

    private ProLicenseDialogs() {
    }

    private static int dp(Activity a, float v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static float density(Activity a) {
        return a.getResources().getDisplayMetrics().density;
    }

    private static String formatDate(long epochSec) {
        if (epochSec <= 0L) return "бессрочно";
        try {
            return new SimpleDateFormat("dd.MM.yyyy", Locale.US).format(new Date(epochSec * 1000L));
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static void showProLicenseDialog(final Activity a, final Runnable onStatusChanged) {
        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.78f);
        }

        final float d = density(a);
        final ProLicenseManager.LicenseStatus initSt = ProLicenseManager.getStatus(a);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 16));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                d, 24f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x4467E8F9, 0x1EFFFFFF, 0x18FFFFFF
        ));
        EliteUiComponents.TiltLightController.registerView(card);

        // Header row with title + status badge
        LinearLayout headRow = new LinearLayout(a);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(a);
        tvTitle.setText("KaiAssist PRO · Доступ");
        AppTypography.applyModalTitle(tvTitle);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        headRow.addView(tvTitle);

        final TextView badge = new TextView(a);
        badge.setTextSize(11f);
        badge.setTypeface(AppTypography.monoSemiBold(a));
        badge.setPadding(dp(a, 9), dp(a, 4), dp(a, 9), dp(a, 4));
        badge.setClickable(true);
        badge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ProLicenseManager.isProActive(a)) {
                    HapticEngine.playClick(a, v);
                    dialog.dismiss();
                    ProCelebrationDialog.show(a, true);
                }
            }
        });
        headRow.addView(badge);
        card.addView(headRow);

        final TextView tvSub = new TextView(a);
        AppTypography.applyBody(tvSub);
        tvSub.setPadding(0, dp(a, 6), 0, dp(a, 12));
        card.addView(tvSub);

        // Info well: Unified Support ID (KAI-XXXX-XXXX) + Stats
        LinearLayout infoBox = new LinearLayout(a);
        infoBox.setOrientation(LinearLayout.VERTICAL);
        infoBox.setPadding(dp(a, 13), dp(a, 11), dp(a, 13), dp(a, 11));
        infoBox.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                d, 16f, 0xCC121724, 0xCC0D111B, 0x28FFFFFF, 0x12FFFFFF, 0x0AFFFFFF
        ));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ibLp.setMargins(0, 0, 0, dp(a, 12));
        infoBox.setLayoutParams(ibLp);

        final String supportId = ProLicenseManager.getSupportCode(a);
        LinearLayout devRow = new LinearLayout(a);
        devRow.setOrientation(LinearLayout.HORIZONTAL);
        devRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvDevLbl = new TextView(a);
        tvDevLbl.setText("Ваш ID: ");
        AppTypography.applyBody(tvDevLbl);
        devRow.addView(tvDevLbl);

        TextView tvDevVal = new TextView(a);
        tvDevVal.setText(supportId);
        tvDevVal.setTextSize(13.5f);
        tvDevVal.setTypeface(AppTypography.monoSemiBold(a));
        tvDevVal.setTextColor(EliteUiComponents.COL_LED_GREEN);
        tvDevVal.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        devRow.addView(tvDevVal);

        TextView btnCopyCode = new TextView(a);
        btnCopyCode.setText("Копировать");
        btnCopyCode.setTextSize(12f);
        btnCopyCode.setTypeface(AppTypography.semiBold(a));
        btnCopyCode.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        btnCopyCode.setPadding(dp(a, 8), dp(a, 4), dp(a, 4), dp(a, 4));
        btnCopyCode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(a, v);
                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Support ID", supportId));
                    L10n.makeToast(a, "ID скопирован: " + supportId, Toast.LENGTH_SHORT).show();
                }
            }
        });
        devRow.addView(btnCopyCode);
        infoBox.addView(devRow);

        final TextView tvStats = new TextView(a);
        tvStats.setTextSize(11.5f);
        tvStats.setTypeface(AppTypography.regular(a));
        tvStats.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvStats.setPadding(0, dp(a, 6), 0, 0);
        infoBox.addView(tvStats);
        card.addView(infoBox);

        final TextView tvFeedback = new TextView(a);
        tvFeedback.setTextSize(12f);
        tvFeedback.setTypeface(AppTypography.medium(a));
        tvFeedback.setPadding(dp(a, 2), 0, dp(a, 2), dp(a, 10));
        tvFeedback.setVisibility(View.GONE);
        card.addView(tvFeedback);

        final Runnable applyStatusUi = new Runnable() {
            @Override
            public void run() {
                ProLicenseManager.LicenseStatus st = ProLicenseManager.getStatus(a);
                boolean modelReady = !BuildFlavor.IS_LITE && AiModelManager.isSuiteReady(a);
                GradientDrawable badgeBg = new GradientDrawable();
                badgeBg.setCornerRadius(dp(a, 99));
                if (st.isPro) {
                    badge.setText("PRO АКТИВЕН");
                    badge.setTextColor(EliteUiComponents.COL_LED_GREEN);
                    badgeBg.setColor(0x2432D583);
                    tvSub.setText("Безлимитный офлайн AI-Ластик и своя фраза пробуждения (вместо «Привет Кай») разблокированы по вашему ID ("
                            + (st.expiresAtSec > 0L ? "до " + formatDate(st.expiresAtSec) : "бессрочно")
                            + "). Автоматическая криптозащита ECDSA P-256.");
                } else if (st.needsOnlineRenew) {
                    badge.setText("НУЖЕН СИНК");
                    badge.setTextColor(EliteUiComponents.COL_LED_AMBER);
                    badgeBg.setColor(0x24F5A524);
                    tvSub.setText("Офлайн-запас лицензии (48 ч) истёк. Нажмите «Проверить доступ по ID» при подключённом интернете.");
                } else {
                    badge.setText("ПРОБНЫХ: " + st.trialRemaining + "/" + ProLicenseManager.FREE_TRIAL_LIMIT);
                    badge.setTextColor(st.trialRemaining > 0 ? EliteUiComponents.COL_CYAN_ICE : EliteUiComponents.COL_LED_AMBER);
                    badgeBg.setColor(st.trialRemaining > 0 ? 0x2438BDF8 : 0x24F5A524);
                    tvSub.setText("PRO открывает безлимитный AI-Ластик и любую свою фразу пробуждения (фирменная «Привет Кай» всегда бесплатна). Отправьте ваш ID разработчику или введите ключ ниже.");
                }
                badge.setBackground(badgeBg);

                String expInfo = st.isPro
                        ? ("Доступ: " + (st.expiresAtSec > 0L ? "до " + formatDate(st.expiresAtSec) : "навсегда") + " · ")
                        : "";
                if (BuildFlavor.IS_LITE) {
                    tvStats.setText(expInfo
                            + "Редакция: KaiAssist Lite · Разбан ластика Vivo (без VPN) и своя фраза");
                } else {
                    tvStats.setText(expInfo
                            + "Обработано фото: " + st.totalErases
                            + " · AI-пакет: " + (modelReady ? "установлен (LaMa + SAM + YOLOX)" : "не загружен"));
                }
            }
        };
        applyStatusUi.run();

        // Primary 1-tap Support-ID Sync button
        final TextView btnSyncId = createPillButton(a, "Проверить доступ по ID", true);
        LinearLayout.LayoutParams syncLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 44));
        syncLp.setMargins(0, 0, 0, dp(a, 10));
        btnSyncId.setLayoutParams(syncLp);
        btnSyncId.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(a, v);
                btnSyncId.setEnabled(false);
                btnSyncId.setText("Синхронизация с kaistudio.ru...");
                tvFeedback.setVisibility(View.VISIBLE);
                tvFeedback.setTextColor(EliteUiComponents.COL_SECONDARY);
                tvFeedback.setText("Проверяю статус ID " + supportId + "...");
                ProLicenseManager.syncWithServerAsync(a, new ProLicenseManager.ActivateCallback() {
                    @Override
                    public void onResult(boolean ok, String message, ProLicenseManager.LicenseStatus status) {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        btnSyncId.setEnabled(true);
                        btnSyncId.setText("Проверить доступ по ID");
                        applyStatusUi.run();
                        tvFeedback.setVisibility(View.VISIBLE);
                        tvFeedback.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                        tvFeedback.setText(message);
                        if (onStatusChanged != null) onStatusChanged.run();
                        if (status != null && status.isPro && ProLicenseManager.shouldShowProCelebration(a)) {
                            dialog.dismiss();
                            ProCelebrationDialog.showIfNeeded(a);
                        }
                    }
                });
            }
        });
        card.addView(btnSyncId);

        // Optional Key activation input + Paste/Activate row
        final EditText etKey = new EditText(a);
        etKey.setHint("Есть ключ? KAI-XXXX-XXXX-XXXX (необязательно)");
        etKey.setHintTextColor(0x8896A0B5);
        etKey.setTextColor(EliteUiComponents.COL_INK);
        etKey.setTextSize(13f);
        etKey.setTypeface(AppTypography.monoMedium(a));
        etKey.setSingleLine(true);
        etKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etKey.setPadding(dp(a, 14), dp(a, 11), dp(a, 14), dp(a, 11));
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setCornerRadius(dp(a, 14));
        inputBg.setColor(0xFF0A0D14);
        inputBg.setStroke(dp(a, 1), 0x36FFFFFF);
        etKey.setBackground(inputBg);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        etLp.setMargins(0, 0, 0, dp(a, 8));
        etKey.setLayoutParams(etLp);
        card.addView(etKey);

        LinearLayout actRow = new LinearLayout(a);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        arLp.setMargins(0, 0, 0, dp(a, 10));
        actRow.setLayoutParams(arLp);

        TextView btnPaste = createPillButton(a, "Вставить", false);
        LinearLayout.LayoutParams bpLp = new LinearLayout.LayoutParams(0, dp(a, 42), 0.40f);
        bpLp.setMargins(0, 0, dp(a, 8), 0);
        btnPaste.setLayoutParams(bpLp);
        btnPaste.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(a, v);
                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                    CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(a);
                    if (cs != null) {
                        etKey.setText(cs.toString().trim());
                        etKey.setSelection(etKey.getText().length());
                    }
                } else {
                    L10n.makeToast(a, "Буфер обмена пуст", Toast.LENGTH_SHORT).show();
                }
            }
        });
        actRow.addView(btnPaste);

        final TextView btnActivate = createPillButton(a, "Активировать ключ", false);
        btnActivate.setLayoutParams(new LinearLayout.LayoutParams(0, dp(a, 42), 0.60f));
        btnActivate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(a, v);
                String raw = etKey.getText() != null ? etKey.getText().toString().trim() : "";
                btnActivate.setEnabled(false);
                btnActivate.setText("Проверка...");
                tvFeedback.setVisibility(View.VISIBLE);
                tvFeedback.setTextColor(EliteUiComponents.COL_SECONDARY);
                tvFeedback.setText("Привязываю ключ к ID " + supportId + "...");

                ProLicenseManager.activateAsync(a, raw, new ProLicenseManager.ActivateCallback() {
                    @Override
                    public void onResult(boolean ok, String message, ProLicenseManager.LicenseStatus status) {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        btnActivate.setEnabled(true);
                        btnActivate.setText("Активировать ключ");
                        applyStatusUi.run();
                        tvFeedback.setVisibility(View.VISIBLE);
                        tvFeedback.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_RED);
                        tvFeedback.setText(message);
                        if (ok) {
                            if (onStatusChanged != null) {
                                onStatusChanged.run();
                            }
                            dialog.dismiss();
                            if (ProLicenseManager.shouldShowProCelebration(a)) {
                                ProCelebrationDialog.showIfNeeded(a);
                            } else {
                                L10n.makeToast(a, message, Toast.LENGTH_LONG).show();
                            }
                        }
                    }
                });
            }
        });
        actRow.addView(btnActivate);
        card.addView(actRow);

        // Bottom actions: Purchase / Close
        LinearLayout footRow = new LinearLayout(a);
        footRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView btnBuy = createPillButton(a, "Подробнее · kaistudio.ru", false);
        LinearLayout.LayoutParams buyLp = new LinearLayout.LayoutParams(0, dp(a, 42), 1f);
        buyLp.setMargins(0, 0, dp(a, 8), 0);
        btnBuy.setLayoutParams(buyLp);
        btnBuy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(a, v);
                try {
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(ProLicenseManager.PURCHASE_URL)));
                } catch (Throwable t) {
                    L10n.makeToast(a, ProLicenseManager.PURCHASE_URL, Toast.LENGTH_LONG).show();
                }
            }
        });
        footRow.addView(btnBuy);

        TextView btnClose = createPillButton(a, "Закрыть", false);
        btnClose.setLayoutParams(new LinearLayout.LayoutParams(dp(a, 96), dp(a, 42)));
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(a, v);
                dialog.dismiss();
            }
        });
        footRow.addView(btnClose);
        card.addView(footRow);

        // 152-FZ / License verification notice footer
        TextView tvLegal = new TextView(a);
        tvLegal.setText("Для проверки лицензии (п. 5 ч. 1 ст. 6 152-ФЗ) на российский сервер kaistudio.ru передаётся Support ID и SHA-256 хэш устройства (ECDSA P-256, офлайн-запас 48 ч с автопродлением в сети). Обработка фото работает 100% локально на устройстве.");
        tvLegal.setTextSize(10.5f);
        tvLegal.setTypeface(AppTypography.regular(a));
        tvLegal.setTextColor(EliteUiComponents.COL_TERTIARY);
        tvLegal.setPadding(dp(a, 2), dp(a, 10), dp(a, 2), 0);
        card.addView(tvLegal);

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(a, 14), dp(a, 14), dp(a, 14), dp(a, 14));
        outer.addView(card);
        sv.addView(outer);

        dialog.setContentView(sv);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        L10n.show(dialog);

        // Auto-sync live status silently only if user already opted in / has Pro / granted telemetry consent
        if (ProLicenseManager.shouldAllowAutoSync(a)) {
            ProLicenseManager.syncWithServerAsync(a, new ProLicenseManager.ActivateCallback() {
                @Override
                public void onResult(boolean ok, String message, ProLicenseManager.LicenseStatus status) {
                    if (a.isFinishing() || a.isDestroyed() || !dialog.isShowing()) return;
                    boolean changed = (initSt.isPro != status.isPro);
                    applyStatusUi.run();
                    if (changed) {
                        tvFeedback.setVisibility(View.VISIBLE);
                        tvFeedback.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                        tvFeedback.setText(message);
                        if (onStatusChanged != null) onStatusChanged.run();
                        if (status != null && status.isPro && ProLicenseManager.shouldShowProCelebration(a)) {
                            dialog.dismiss();
                            ProCelebrationDialog.showIfNeeded(a);
                        }
                    }
                }
            });
        }
    }

    private static TextView createPillButton(Activity a, String text, boolean primary) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setTextSize(13f);
        tv.setTypeface(primary ? AppTypography.bold(a) : AppTypography.semiBold(a));
        tv.setTextColor(primary ? EliteUiComponents.COL_CTA_INK : EliteUiComponents.COL_INK);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(a, 999));
        if (primary) {
            bg.setColor(EliteUiComponents.COL_CTA_BG);
        } else {
            bg.setColor(0x22FFFFFF);
            bg.setStroke(dp(a, 1), 0x2EFFFFFF);
        }
        tv.setBackground(bg);
        tv.setClickable(true);
        EliteUiComponents.attachPressPhysics(tv, 0.96f);
        return tv;
    }
}
