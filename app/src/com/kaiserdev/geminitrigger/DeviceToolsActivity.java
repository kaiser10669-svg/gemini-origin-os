package com.kaiserdev.geminitrigger;

import android.Manifest;
import android.app.Dialog;
import android.content.*;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.NoiseSuppressor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import rikka.shizuku.Shizuku;

public final class DeviceToolsActivity extends ToolPage {
    public static final String PREF_MIC_GAIN_DB = "pref_mic_gain_db";
    public static final String PREF_MIC_NOISE_SUPPRESS = "pref_mic_noise_suppressor";
    private static final String STORE = "ru.vk.store";
    private static final int REQ_MIC_TEST = 41;

    private final TextView[] slots = new TextView[3];
    private TextView btnRuStoreOpen, btnRuStorePerm, tvRuStoreStatus;
    private boolean storeBusy;
    private boolean pendingRuStoreAfterPerm;

    private volatile boolean micTesting;
    private Thread micTestThread;
    private Dialog activeMicDialog;
    private TextView micTestBtn, micMeterLabel;
    private ProgressBar micMeterBar;

    private final Shizuku.OnRequestPermissionResultListener shizukuPermCb = (requestCode, grantResult) -> {
        runOnUiThread(() -> {
            if (!alive()) return;
            if (grantResult == PackageManager.PERMISSION_GRANTED && pendingRuStoreAfterPerm) {
                pendingRuStoreAfterPerm = false;
                store();
            } else {
                pendingRuStoreAfterPerm = false;
            }
        });
    };

    /** Pure-JVM OriginOS / Android RuStore download + install unlock command builder. */
    public static String buildRuStoreUnlockCommands(int uid) {
        StringBuilder sb = new StringBuilder();
        sb.append("am set-standby-bucket ru.vk.store active >/dev/null 2>&1; ");
        sb.append("cmd deviceidle whitelist +ru.vk.store >/dev/null 2>&1; ");
        sb.append("cmd appops set ru.vk.store RUN_IN_BACKGROUND allow >/dev/null 2>&1; ");
        sb.append("cmd appops set ru.vk.store RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; ");
        sb.append("cmd appops set ru.vk.store START_FOREGROUND allow >/dev/null 2>&1; ");
        sb.append("cmd appops set ru.vk.store WAKE_LOCK allow >/dev/null 2>&1; ");
        sb.append("cmd appops set ru.vk.store REQUEST_INSTALL_PACKAGES allow >/dev/null 2>&1; ");
        sb.append("cmd app_hibernation set-state ru.vk.store false >/dev/null 2>&1; ");
        if (uid >= 10000) {
            sb.append("cmd netpolicy add restrict-background-whitelist ").append(uid).append(" >/dev/null 2>&1; ");
            sb.append("cmd netpolicy add app-idle-whitelist ").append(uid).append(" >/dev/null 2>&1; ");
        }
        sb.append("echo OK");
        return sb.toString();
    }

    static SharedPreferences micPrefs(Context ctx) {
        return ctx.getSharedPreferences(GeminiPowerService.PREFS_NAME, Context.MODE_PRIVATE);
    }

    static String formatGainDb(int gainDb) {
        return (gainDb > 0 ? "+" : "") + gainDb + " дБ";
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page("Инструменты");
        ShizukuHelper.requestBinderAsync(this);
        try { Shizuku.addRequestPermissionResultListener(shizukuPermCb); } catch (Throwable ignored) {}

        action("KaiInstaller  ·  APK, XAPK, APKS", () -> startActivity(new Intent(this, ApkInstallActivity.class)));
        note("Откройте файл здесь или выберите «Поделиться → KaiInstaller» в Telegram или «Файлах».");

        section("Суперкарман Vivo");
        note(L10n.tr("Выберите приложения для карточек Vivo. Камера и карточки без назначения останутся штатными."));
        for (int i = 0; i < slots.length; i++) {
            int index = i;
            slots[i] = action("", () -> choose(index));
        }
        Switch lockCards = new Switch(this);
        lockCards.setText(L10n.tr("Карточки на экране блокировки"));
        lockCards.setTextColor(Color.WHITE);
        lockCards.setTextSize(16);
        lockCards.setTypeface(AppTypography.medium(this));
        lockCards.setMinHeight(dp(54));
        lockCards.setSwitchPadding(dp(12));
        lockCards.setChecked(PocketShortcuts.prefs(this).getBoolean(PocketShortcuts.LOCK_CARDS, false));
        lockCards.setOnCheckedChangeListener((v, on) ->
                PocketShortcuts.prefs(this).edit().putBoolean(PocketShortcuts.LOCK_CARDS, on).apply());
        body.addView(lockCards, new LinearLayout.LayoutParams(-1, -2));
        note(L10n.tr("При открытии Суперкармана будут видны названия и значки приложений. Для запуска разблокируйте телефон. Жест на экране блокировки включается в настройках Vivo."));
        action("Настройки Суперкармана", () -> {
            if (!open(new Intent("com.vivo.card.action.OPEN_CARD_SETTINGS").setPackage("com.vivo.card")))
                toast("Настройки Суперкармана на этой прошивке не найдены");
        });

        section("Микрофон и запись");
        action("Мультизвук приложений", () -> startActivity(new Intent(this, MultiAudioActivity.class)));
        note("Одновременный звук из нескольких приложений (музыка + игра, Telegram или навигатор без паузы) через Shizuku или ADB.");
        action("Меню микрофона и звука", this::showMicMenu);
        note("Проверка микрофона в реальном времени, усиление (-12…+18 дБ), шумоподавление и быстрый переход в настройки звука и диктофон.");
        if (!BuildFlavor.IS_LITE) {
            action("Записать голос или расшифровать аудио", () -> full("AudioNotesActivity"));
            note("Офлайн-расшифровка голосовых и записей вызовов на русском языке прямо на устройстве.");
        }

        section("Фото без VPN");
        if (!BuildFlavor.IS_LITE) {
            action("Улучшить детализацию · ×3", () -> full("PhotoDetailActivity"));
            action("Офлайн-ластик KaiAssist", () -> full("AiEraserActivity"));
            note("Локальная обработка в KaiAssist. Для ластика потребуется загрузка модели. Фото остаются на устройстве.");
        }
        action("Офлайн-модели галереи Vivo", () -> VivoNativeAiHelper.openVivoOfflineModelsScreen(this));
        note("Функции облака Vivo зависят от доступности серверов и региона.");

        section("Обновления RuStore");
        btnRuStoreOpen = action("Открыть RuStore с защитой загрузки", this::store);
        tvRuStoreStatus = note("Через Shizuku снимает ограничения Doze, фона, сети и выдаёт RuStore разрешение на установку приложений, чтобы загрузки не обрывались.");
        btnRuStorePerm = action("Разрешение на установку из RuStore", this::grantRuStoreInstallPerm);
    }

    private void full(String name) {
        if (!open(new Intent().setClassName(this, getPackageName() + "." + name))) toast("Функция недоступна");
    }

    private void showMicMenu() {
        stopMicTest();
        SharedPreferences sp = micPrefs(this);
        int curGain = sp.getInt(PREF_MIC_GAIN_DB, 0);
        boolean nsAvail = NoiseSuppressor.isAvailable();
        boolean curNs = nsAvail && sp.getBoolean(PREF_MIC_NOISE_SUPPRESS, true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        // 1. Live Microphone Test card
        LinearLayout meterCard = cardIn(content);
        TextView meterTitle = makeLabel("Проверка микрофона (в реальном времени)", 14, Color.WHITE);
        meterTitle.setTypeface(AppTypography.bold(this));
        meterTitle.setPadding(0, 0, 0, dp(4));
        meterCard.addView(meterTitle, new LinearLayout.LayoutParams(-1, -2));

        micMeterBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        micMeterBar.setMax(100);
        micMeterBar.setProgress(0);
        micMeterBar.setProgressTintList(ColorStateList.valueOf(COL_ACCENT));
        micMeterBar.setProgressBackgroundTintList(ColorStateList.valueOf(0xff23364f));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, dp(10));
        barLp.topMargin = dp(4);
        barLp.bottomMargin = dp(6);
        meterCard.addView(micMeterBar, barLp);

        micMeterLabel = makeLabel("Нажмите кнопку ниже и скажите пару слов", 13, COL_MUTED);
        micMeterLabel.setPadding(0, 0, 0, dp(6));
        meterCard.addView(micMeterLabel, new LinearLayout.LayoutParams(-1, -2));

        micTestBtn = actionIn(meterCard, "Проверить микрофон", this::toggleMicTest);
        micTestBtn.setGravity(Gravity.CENTER);

        // 2. KaiAssist Gain & Noise Suppression controls
        LinearLayout tuneCard = cardIn(content);
        TextView gainLabel = makeLabel("Усиление микрофона KaiAssist: " + formatGainDb(curGain), 14, Color.WHITE);
        gainLabel.setTypeface(AppTypography.bold(this));
        gainLabel.setPadding(0, 0, 0, dp(2));
        tuneCard.addView(gainLabel, new LinearLayout.LayoutParams(-1, -2));

        SeekBar slider = new SeekBar(this);
        slider.setMax(30);
        slider.setProgress(Math.max(0, Math.min(30, curGain + 12)));
        slider.setThumbTintList(ColorStateList.valueOf(COL_ACCENT));
        slider.setProgressTintList(ColorStateList.valueOf(COL_ACCENT));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf(0xff2a415f));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
            public void onProgressChanged(SeekBar s, int progress, boolean touch) {
                int db = progress - 12;
                gainLabel.setText("Усиление микрофона KaiAssist: " + formatGainDb(db));
                sp.edit().putInt(PREF_MIC_GAIN_DB, db).apply();
            }
        });
        tuneCard.addView(slider, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout nsRow = new LinearLayout(this);
        nsRow.setOrientation(LinearLayout.HORIZONTAL);
        nsRow.setGravity(Gravity.CENTER_VERTICAL);
        nsRow.setPadding(0, dp(8), 0, 0);
        TextView nsTxt = makeLabel(nsAvail ? "Подавление шума (NoiseSuppressor)" : "Шумоподавление не поддерживается", 14,
                nsAvail ? Color.WHITE : COL_MUTED);
        nsTxt.setPadding(0, 0, dp(8), 0);
        nsRow.addView(nsTxt, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch nsSwitch = new Switch(this);
        nsSwitch.setEnabled(nsAvail);
        nsSwitch.setChecked(curNs);
        nsSwitch.setThumbTintList(ColorStateList.valueOf(curNs ? COL_ACCENT : 0xff7b8fa8));
        nsSwitch.setTrackTintList(ColorStateList.valueOf(curNs ? 0x668ad9ff : 0xff263a54));
        nsSwitch.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean(PREF_MIC_NOISE_SUPPRESS, on).apply();
            nsSwitch.setThumbTintList(ColorStateList.valueOf(on ? COL_ACCENT : 0xff7b8fa8));
            nsSwitch.setTrackTintList(ColorStateList.valueOf(on ? 0x668ad9ff : 0xff263a54));
        });
        nsRow.addView(nsSwitch, new LinearLayout.LayoutParams(-2, -2));
        tuneCard.addView(nsRow, new LinearLayout.LayoutParams(-1, -2));

        // 3. System / OEM quick launchers
        LinearLayout linksCard = cardIn(content);
        TextView linksTitle = makeLabel("Системные настройки микрофона и звука", 14, COL_ACCENT);
        linksTitle.setTypeface(AppTypography.bold(this));
        linksTitle.setPadding(0, 0, 0, dp(4));
        linksCard.addView(linksTitle, new LinearLayout.LayoutParams(-1, -2));

        actionIn(linksCard, "Изоляция голоса / AudioFX Vivo", this::openVivoMicOrAudioFx);
        actionIn(linksCard, "Настройки звука Android", () -> open(new Intent(Settings.ACTION_SOUND_SETTINGS)));
        actionIn(linksCard, "Открыть диктофон", this::openSystemRecorder);
        if (!BuildFlavor.IS_LITE) {
            actionIn(linksCard, "Запись и расшифровка речи", () -> {
                if (activeMicDialog != null) activeMicDialog.dismiss();
                full("AudioNotesActivity");
            });
        }

        activeMicDialog = createDarkDialog("Микрофон и звук",
                "Настройки усиления и шумоподавления применяются к тесту микрофона и записям KaiAssist. Режим «Изоляция голоса» во время звонков управляется системной панелью Vivo.",
                content, null, null, "Закрыть");
        activeMicDialog.setOnDismissListener(d -> stopMicTest());
        activeMicDialog.show();
    }

    private void openVivoMicOrAudioFx() {
        if (open(new Intent("bbk.media.action.DISPLAY_MIC_MODE_CONTROL_PANEL").setPackage("com.vivo.audiofx"))) return;
        Intent audioFxLaunch = getPackageManager().getLaunchIntentForPackage("com.vivo.audiofx");
        if (audioFxLaunch != null && open(audioFxLaunch)) return;
        Intent effectPanel = new Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL);
        effectPanel.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, getPackageName());
        effectPanel.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_VOICE);
        if (open(effectPanel)) return;
        if (open(new Intent(Settings.ACTION_SOUND_SETTINGS))) {
            toast("Откройте «Звук и вибрация» → «Изоляция голоса» (или переключите режим в шторке во время звонка)");
        }
    }

    private void openSystemRecorder() {
        for (String pkg : new String[]{"com.android.bbksoundrecorder", "com.vivo.soundrecorder", "com.coloros.soundrecorder"}) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null && open(launch)) return;
        }
        if (!open(new Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION))) {
            toast("Системный диктофон не найден");
        }
    }

    private void toggleMicTest() {
        if (micTesting) {
            stopMicTest();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC_TEST);
            return;
        }
        AudioManager am = getSystemService(AudioManager.class);
        if (am != null && am.getMode() != AudioManager.MODE_NORMAL) {
            toast("Тест недоступен во время активного разговора");
            return;
        }
        micTesting = true;
        if (micTestBtn != null) micTestBtn.setText("Остановить тест");
        if (micMeterLabel != null) {
            micMeterLabel.setTextColor(COL_ACCENT);
            micMeterLabel.setText("Слушаю микрофон…");
        }
        pauseWakeWordIfPresent(true);
        micTestThread = new Thread(this::runMicTestLoop, "KaiMicTest");
        micTestThread.start();
    }

    private void stopMicTest() {
        micTesting = false;
        Thread t = micTestThread;
        micTestThread = null;
        if (t != null) t.interrupt();
        runOnUiThread(() -> {
            if (micTestBtn != null) micTestBtn.setText("Проверить микрофон");
            if (micMeterBar != null) micMeterBar.setProgress(0);
            if (micMeterLabel != null) {
                micMeterLabel.setTextColor(COL_MUTED);
                micMeterLabel.setText("Тест остановлен");
            }
        });
    }

    private void runMicTestLoop() {
        AudioRecord rec = null;
        NoiseSuppressor nsEffect = null;
        try {
            waitWakeWordStoppedIfPresent();
            if (!micTesting) return;
            int rate = 16000;
            int minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf * 2, 4096));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IllegalStateException("Микрофон занят другим приложением");
            }
            boolean wantNs = NoiseSuppressor.isAvailable()
                    && micPrefs(this).getBoolean(PREF_MIC_NOISE_SUPPRESS, true);
            if (NoiseSuppressor.isAvailable()) {
                nsEffect = NoiseSuppressor.create(rec.getAudioSessionId());
                if (nsEffect != null) nsEffect.setEnabled(wantNs);
            }
            short[] buf = new short[1600];
            rec.startRecording();
            while (micTesting && !Thread.currentThread().isInterrupted()) {
                int n = rec.read(buf, 0, buf.length);
                if (n <= 0) break;
                int gainDb = micPrefs(this).getInt(PREF_MIC_GAIN_DB, 0);
                double factor = Math.pow(10.0, gainDb / 20.0);
                int peak = 0;
                for (int i = 0; i < n; i++) {
                    int scaled = (int) Math.round(Math.abs(buf[i]) * factor);
                    if (scaled > peak) peak = scaled;
                }
                final int pct = Math.min(100, (peak * 100) / 32768);
                final boolean clip = peak >= 32760;
                final String state = clip ? "Перегрузка (уменьшите усиление)"
                        : (pct < 4 ? "Тишина" : (pct < 65 ? "Нормальный уровень" : "Громко"));
                final int color = clip ? COL_CORAL : (pct < 4 ? COL_MUTED : COL_GREEN);
                runOnUiThread(() -> {
                    if (!micTesting || !alive()) return;
                    if (micMeterBar != null) {
                        micMeterBar.setProgress(pct);
                        micMeterBar.setProgressTintList(ColorStateList.valueOf(clip ? COL_CORAL : COL_ACCENT));
                    }
                    if (micMeterLabel != null) {
                        micMeterLabel.setTextColor(color);
                        micMeterLabel.setText("Уровень: " + pct + "%  ·  " + state);
                    }
                });
            }
        } catch (Throwable e) {
            final String msg = e.getMessage() != null ? e.getMessage() : "Микрофон недоступен";
            runOnUiThread(() -> {
                if (micMeterLabel != null) {
                    micMeterLabel.setTextColor(COL_CORAL);
                    micMeterLabel.setText("Ошибка: " + msg);
                }
            });
        } finally {
            if (nsEffect != null) try { nsEffect.release(); } catch (Throwable ignored) {}
            if (rec != null) try { rec.stop(); } catch (Throwable ignored) {}
            if (rec != null) try { rec.release(); } catch (Throwable ignored) {}
            pauseWakeWordIfPresent(false);
            micTesting = false;
            runOnUiThread(() -> {
                if (micTestBtn != null) micTestBtn.setText("Проверить микрофон");
            });
        }
    }

    /** Reflection bridge so Lite builds cleanly without WakeWordService on classpath. */
    private void pauseWakeWordIfPresent(boolean paused) {
        if (BuildFlavor.IS_LITE) return;
        try {
            Class<?> cls = Class.forName(getPackageName() + ".WakeWordService");
            cls.getMethod("setEnrollmentPaused", Context.class, boolean.class)
                    .invoke(null, getApplicationContext(), paused);
        } catch (Throwable ignored) {}
    }

    private void waitWakeWordStoppedIfPresent() {
        if (BuildFlavor.IS_LITE) return;
        try {
            Class<?> cls = Class.forName(getPackageName() + ".WakeWordService");
            cls.getMethod("waitForCaptureStopped", long.class).invoke(null, 600L);
        } catch (Throwable ignored) {}
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC_TEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                toggleMicTest();
            } else {
                toast("Для проверки нужен доступ к микрофону");
            }
        }
    }

    private void store() {
        if (storeBusy) return;
        Intent launch = getPackageManager().getLaunchIntentForPackage(STORE);
        if (launch == null) {
            toast("RuStore не установлен на устройстве");
            return;
        }
        storeBusy = true;
        btnRuStoreOpen.setEnabled(false);
        btnRuStoreOpen.setText("Применяю защиту RuStore…");
        new Thread(() -> {
            if (!ShizukuHelper.isBinderAlive()) {
                ShizukuHelper.waitForBinderSync(getApplicationContext(), 1600L);
            }
            ShizukuHelper.State st = ShizukuHelper.getState(getApplicationContext());
            if (st == ShizukuHelper.State.NO_PERMISSION) {
                runOnUiThread(() -> {
                    storeBusy = false;
                    if (!alive()) return;
                    btnRuStoreOpen.setEnabled(true);
                    btnRuStoreOpen.setText("Открыть RuStore с защитой загрузки");
                    pendingRuStoreAfterPerm = true;
                    tvRuStoreStatus.setTextColor(COL_AMBER);
                    tvRuStoreStatus.setText("Подтвердите доступ KaiAssist в окне Shizuku — защита RuStore применится автоматически.");
                    ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
                });
                return;
            }
            if (st != ShizukuHelper.State.READY) {
                runOnUiThread(() -> {
                    storeBusy = false;
                    if (!alive()) return;
                    btnRuStoreOpen.setEnabled(true);
                    btnRuStoreOpen.setText("Открыть RuStore с защитой загрузки");
                    tvRuStoreStatus.setTextColor(COL_AMBER);
                    tvRuStoreStatus.setText("Shizuku не запущен — открываю RuStore в обычном режиме.");
                    toast("Shizuku не запущен — открываю RuStore без обхода Doze");
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    open(launch);
                });
                return;
            }

            int uid = -1;
            try {
                uid = getPackageManager().getApplicationInfo(STORE, 0).uid;
            } catch (Throwable ignored) {}
            ShizukuHelper.ExecResult result = ShizukuHelper.exec(getApplicationContext(), buildRuStoreUnlockCommands(uid));
            boolean ok = result != null && result.isSuccess()
                    && result.stdout != null && result.stdout.contains("OK");
            runOnUiThread(() -> {
                storeBusy = false;
                if (!alive()) return;
                btnRuStoreOpen.setEnabled(true);
                btnRuStoreOpen.setText("Открыть RuStore с защитой загрузки");
                if (ok) {
                    tvRuStoreStatus.setTextColor(COL_GREEN);
                    tvRuStoreStatus.setText("✓ Защита фона, Doze, сети и разрешение на установку для RuStore применены.");
                    toast("Защита загрузки и установки для RuStore включена");
                } else {
                    tvRuStoreStatus.setTextColor(COL_AMBER);
                    tvRuStoreStatus.setText("Не удалось применить политики через Shizuku — открываю RuStore напрямую.");
                    toast("Открываю RuStore");
                }
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                open(launch);
            });
        }, "RuStoreDownload").start();
    }

    private void grantRuStoreInstallPerm() {
        if (storeBusy) return;
        try {
            getPackageManager().getApplicationInfo(STORE, 0);
        } catch (PackageManager.NameNotFoundException e) {
            toast("RuStore не установлен на устройстве");
            return;
        }
        storeBusy = true;
        btnRuStorePerm.setEnabled(false);
        new Thread(() -> {
            if (!ShizukuHelper.isBinderAlive()) {
                ShizukuHelper.waitForBinderSync(getApplicationContext(), 1200L);
            }
            boolean grantedByShizuku = false;
            if (ShizukuHelper.getState(getApplicationContext()) == ShizukuHelper.State.READY) {
                ShizukuHelper.ExecResult r = ShizukuHelper.exec(getApplicationContext(),
                        "cmd appops set ru.vk.store REQUEST_INSTALL_PACKAGES allow && echo OK");
                grantedByShizuku = r != null && r.isSuccess() && r.stdout != null && r.stdout.contains("OK");
            }
            final boolean granted = grantedByShizuku;
            runOnUiThread(() -> {
                storeBusy = false;
                if (!alive()) return;
                btnRuStorePerm.setEnabled(true);
                if (granted) {
                    tvRuStoreStatus.setTextColor(COL_GREEN);
                    tvRuStoreStatus.setText("✓ Разрешение на установку приложений из RuStore выдано через Shizuku.");
                    toast("Установка из RuStore разрешена");
                } else {
                    // Android 11-17 blocks cross-package ACTION_MANAGE_UNKNOWN_APP_SOURCES -> open App Info reliably
                    if (open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + STORE)))) {
                        toast("Откройте «Установка неизвестных приложений» → Разрешить");
                    } else {
                        open(new Intent(Settings.ACTION_SECURITY_SETTINGS));
                    }
                }
            });
        }, "RuStorePerm").start();
    }

    @Override protected void onResume() {
        super.onResume();
        updateSlots();
    }

    @Override protected void onPause() {
        stopMicTest();
        super.onPause();
    }

    @Override protected void onDestroy() {
        stopMicTest();
        try { Shizuku.removeRequestPermissionResultListener(shizukuPermCb); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private void updateSlots() {
        for (int i = 0; i < slots.length; i++) {
            String pkg = PocketShortcuts.prefs(this).getString(PocketShortcuts.KEYS[i], "");
            String name = "Штатная";
            if (!pkg.isEmpty()) {
                try {
                    name = getPackageManager().getApplicationLabel(
                            getPackageManager().getApplicationInfo(pkg, 0)).toString();
                } catch (Exception e) {
                    name = "Нет приложения";
                }
            }
            slots[i].setText(PocketShortcuts.NAMES[i] + "   ·   " + name);
        }
    }

    private void choose(int index) {
        TextView view = slots[index];
        view.setEnabled(false);
        view.setText("Загружаю приложения…");
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<String> packages = new ArrayList<>(), labels = new ArrayList<>();
            packages.add("");
            labels.add("Оставить штатную карточку");
            if (index == 0) {
                packages.add(PocketShortcuts.MIR);
                labels.add(pm.getLaunchIntentForPackage(PocketShortcuts.MIR) == null
                        ? "Mir Pay · открыть в RuStore" : "Mir Pay");
            }
            List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER), 0);
            apps.sort(new ResolveInfo.DisplayNameComparator(pm));
            for (ResolveInfo app : apps) {
                String pkg = app.activityInfo.packageName;
                if (packages.contains(pkg) || !app.activityInfo.exported) continue;
                packages.add(pkg);
                labels.add(app.loadLabel(pm).toString());
            }
            runOnUiThread(() -> {
                if (!alive()) return;
                view.setEnabled(true);
                updateSlots();
                showDarkPicker(PocketShortcuts.NAMES[index], labels, i -> {
                    String pkg = packages.get(i);
                    if (PocketShortcuts.MIR.equals(pkg) && pm.getLaunchIntentForPackage(pkg) == null) {
                        if (!open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.rustore.ru/catalog/app/" + pkg))))
                            toast("Откройте Mir Pay в RuStore");
                        return;
                    }
                    PocketShortcuts.prefs(this).edit().putString(PocketShortcuts.KEYS[index], pkg).apply();
                    updateSlots();
                });
            });
        }, "PocketApps").start();
    }
}
