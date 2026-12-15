package com.kaiserdev.geminitrigger;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.media.audiofx.NoiseSuppressor;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.util.concurrent.*;

public final class AudioNotesActivity extends ToolPage {
    private static final int RATE = 16000;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private TextView status, result, record, recognize, share, download, select;
    private CheckBox noise;
    private Uri source;
    private volatile int gain;
    private volatile boolean recording;
    private boolean busy;
    private Future<?> job;
    private volatile boolean stopping;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page("Голос и записи");
        Intent i = getIntent();
        source = Intent.ACTION_SEND.equals(i.getAction()) ? i.getParcelableExtra(Intent.EXTRA_STREAM) : i.getData();
        if (source != null && !"content".equals(source.getScheme())) source = null;
        note("Для готовой записи выберите файл или отправьте его из диктофона или журнала вызовов через «Поделиться». Звук и текст обрабатываются на телефоне.");
        select = action("Выбрать аудиофайл", () -> {
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 1); }
            catch (RuntimeException e) { toast("Нет приложения для выбора файлов"); }
        });
        status = note(source == null ? "Файл не выбран" : "Аудио получено");
        download = action("Скачать русский язык · 215 МБ", this::download);
        recognize = action("Расшифровать", this::transcribe);
        result = label("",16,0xffe6f4ff);
        result.setTextIsSelectable(true);
        action("Копировать текст", () -> {
            if (result.length() > 0) getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("Расшифровка",result.getText()));
            else toast("Нет текста для копирования");
        });

        section("Новая запись");
        note("Эти настройки действуют на микрофон KaiAssist. При выходе с экрана запись остановится и сохранится в «Музыка / KaiAssist».");
        SharedPreferences sp = getPreferences(MODE_PRIVATE);
        TextView gainText = note("");
        SeekBar slider = new SeekBar(this);
        slider.setMax(30);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) { sp.edit().putInt("gain",gain).apply(); }
            public void onProgressChanged(SeekBar s, int progress, boolean touch) {
                gain = progress - 12;
                gainText.setText("Усиление   " + (gain > 0 ? "+" : "") + gain + " дБ");
            }
        });
        slider.setProgress(sp.getInt("gain",0)+12);
        gain = slider.getProgress()-12;
        gainText.setText("Усиление   " + gain + " дБ");
        body.addView(slider);
        noise = new CheckBox(this);
        boolean supported = NoiseSuppressor.isAvailable();
        noise.setText(supported ? "Подавление шума" : "Шумоподавление недоступно");
        noise.setEnabled(supported);
        noise.setChecked(supported && sp.getBoolean("ns",true));
        noise.setOnCheckedChangeListener((v,on) -> sp.edit().putBoolean("ns",on).apply());
        body.addView(noise);
        record = action("Записать голос",this::toggle);
        share = action("Поделиться записью", () -> {
            Intent send = new Intent(Intent.ACTION_SEND).setType("audio/wav")
                    .putExtra(Intent.EXTRA_STREAM,source).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("Запись",source));
            open(Intent.createChooser(send,"Поделиться записью"));
        });
        share.setVisibility(View.GONE);
        update();
    }

    private void update() {
        boolean ready = AiModelManager.isSpecReady(this,AiModelManager.SPEECH_RU);
        download.setVisibility(ready ? View.GONE : View.VISIBLE);
        download.setEnabled(!busy);
        recognize.setEnabled(ready && source != null && (!busy || job != null));
        recognize.setAlpha(recognize.isEnabled() ? 1f : .45f);
        recognize.setText(job == null ? "Расшифровать" : "Остановить расшифровку");
        select.setEnabled(!busy);
        record.setEnabled(!busy || recording);
        record.setText(recording ? "Остановить и сохранить" : "Записать голос");
        noise.setEnabled(!busy && NoiseSuppressor.isAvailable());
    }

    @Override protected void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request,code,data);
        if (request == 1 && code == RESULT_OK && data != null && data.getData() != null) {
            source = data.getData();
            share.setVisibility(View.GONE);
            status.setText("Аудиофайл выбран");
            result.setText("");
            update();
        }
    }

    private void download() {
        busy = true;
        update();
        status.setText("Получаю GigaAM v3 с Hugging Face…");
        AiModelManager.downloadSpeech(this,new AiModelManager.DownloadCallback() {
            public void onProgress(long done,long total,int speed,String stage) {
                if (alive()) status.setText(stage + "   " + (done*100/total) + "%");
            }
            public void onComplete(boolean ok,String message) {
                if (!alive()) return;
                busy = false;
                status.setText(message);
                update();
            }
        });
    }

    private void transcribe() {
        if (job != null) {
            stopping = true;
            status.setText("Останавливаю…");
            recognize.setEnabled(false);
            return;
        }
        final Uri input = source;
        result.setText("");
        status.setText("Запускаю GigaAM…");
        busy = true;
        stopping = false;
        job = worker.submit(() -> {
            int[] seconds = {0};
            String message;
            try (RussianSpeech speech = new RussianSpeech(AiModelManager.getModelFile(this,AiModelManager.SPEECH_RU),
                    getAssets().open("gigaam_tokens.txt"))) {
                AudioDecoder.run(this,input,(pcm,n) -> {
                    if (stopping) throw new InterruptedException();
                    String text = speech.recognize(pcm,n);
                    if (stopping) throw new InterruptedException();
                    seconds[0] += n;
                    int done = seconds[0]/RATE;
                    runOnUiThread(() -> {
                        if (!alive()) return;
                        status.setText("Обработано " + done + " с");
                        if (!text.isEmpty()) result.append((result.length() > 0 ? " " : "") + text);
                    });
                });
                message = "Готово";
            } catch (InterruptedException stopped) { message = "Остановлено"; }
            catch (Exception | OutOfMemoryError | LinkageError e) { message = "Ошибка расшифровки. " + e.getMessage(); }
            String end = message;
            runOnUiThread(() -> {
                if (!alive()) return;
                status.setText("Готово".equals(end) && result.length()==0 ? "Речь не найдена" : end);
                job = null;
                busy = false;
                update();
            });
        });
        update();
    }

    private void toggle() {
        if (recording) {
            recording = false;
            record.setEnabled(false);
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},2);
            return;
        }
        if (getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL) {
            toast("Запись во время разговора недоступна");
            return;
        }
        boolean ns = noise.isChecked();
        busy = recording = true;
        share.setVisibility(View.GONE);
        update();
        WakeWordService.setEnrollmentPaused(this,true);
        worker.execute(() -> capture(ns));
    }

    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(code,permissions,grants);
        if (code == 2 && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) toggle();
        else toast("Для записи нужен доступ к микрофону");
    }

    private void capture(boolean suppress) {
        AudioRecord mic = null;
        NoiseSuppressor effect = null;
        File tmp = null;
        try {
            WakeWordService.waitForCaptureStopped(700);
            if (!recording) throw new IOException("Запись отменена");
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(MediaRecorder.AudioSource.MIC,RATE,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,8192));
            if (NoiseSuppressor.isAvailable()) effect = NoiseSuppressor.create(mic.getAudioSessionId());
            if (effect != null) effect.setEnabled(suppress);
            if (suppress && (effect == null || !effect.getEnabled()))
                runOnUiThread(() -> toast("Устройство не включило подавление шума"));
            tmp = File.createTempFile("voice-", ".wav",getCacheDir());
            try (RandomAccessFile wav = new RandomAccessFile(tmp,"rw")) {
                wav.seek(44);
                short[] samples = new short[1600];
                ByteBuffer data = ByteBuffer.allocate(samples.length*2).order(ByteOrder.LITTLE_ENDIAN);
                int bytes = 0;
                mic.startRecording();
                while (recording && bytes < RATE*2*3600) {
                    int n = mic.read(samples,0,samples.length);
                    if (n <= 0) throw new IOException("Микрофон недоступен");
                    double factor = Math.pow(10,gain/20.0);
                    data.clear();
                    int peak = 0;
                    for (int k = 0; k < n; k++) {
                        int value = (int)Math.round(samples[k]*factor);
                        peak = Math.max(peak,Math.abs(value));
                        data.putShort((short)Math.max(-32768,Math.min(32767,value)));
                    }
                    wav.write(data.array(),0,n*2);
                    bytes += n*2;
                    String info = "Запись · " + bytes/(2*RATE) + " с   ·   "
                            + (peak >= 32767 ? "Перегрузка" : "Пик " + peak*100/32768 + "%");
                    runOnUiThread(() -> record.setText(info + "\nОстановить и сохранить"));
                }
                mic.stop();
                if (bytes == 0) throw new IOException("Нет звука");
                wav.seek(0);
                wav.write(ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                        .putInt(0x46464952).putInt(bytes+36).putInt(0x45564157).putInt(0x20746d66)
                        .putInt(16).putShort((short)1).putShort((short)1).putInt(RATE).putInt(RATE*2)
                        .putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(bytes).array());
            }
            Uri saved = save(tmp);
            runOnUiThread(() -> {
                source = saved;
                status.setText("Запись сохранена · можно расшифровать");
                result.setText("");
                share.setVisibility(View.VISIBLE);
            });
        } catch (Exception e) {
            runOnUiThread(() -> toast("Не удалось записать. " + e.getMessage()));
        } finally {
            if (effect != null) effect.release();
            if (mic != null) mic.release();
            if (tmp != null) tmp.delete();
            WakeWordService.setEnrollmentPaused(getApplicationContext(),false);
            runOnUiThread(() -> { recording = busy = false; if (alive()) update(); });
        }
    }

    private Uri save(File tmp) throws IOException {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Audio.Media.DISPLAY_NAME,"KaiAssist-"+System.currentTimeMillis()+".wav");
        v.put(MediaStore.Audio.Media.MIME_TYPE,"audio/wav");
        v.put(MediaStore.Audio.Media.RELATIVE_PATH,"Music/KaiAssist");
        v.put(MediaStore.Audio.Media.IS_PENDING,1);
        ContentResolver cr = getContentResolver();
        Uri uri = cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,v);
        if (uri == null) throw new IOException("Нет доступа к хранилищу");
        try {
            try (InputStream in = new FileInputStream(tmp); OutputStream out = cr.openOutputStream(uri)) {
                byte[] buf = new byte[65536];
                for (int n; (n=in.read(buf))!=-1;) out.write(buf,0,n);
            }
            v.clear();
            v.put(MediaStore.Audio.Media.IS_PENDING,0);
            cr.update(uri,v,null,null);
            return uri;
        } catch (Exception e) {
            cr.delete(uri,null,null);
            throw e;
        }
    }

    @Override protected void onStop() {
        if (recording) { recording = false; record.setEnabled(false); }
        super.onStop();
    }
    @Override protected void onDestroy() {
        recording = false;
        if (job != null) job.cancel(true);
        worker.shutdown();
        super.onDestroy();
    }
}
