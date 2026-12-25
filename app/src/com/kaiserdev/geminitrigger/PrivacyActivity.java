package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import rikka.shizuku.Shizuku;
import static com.kaiserdev.geminitrigger.L10n.pick;

/** Read-only on entry, including when returning from Android or Shizuku. */
public final class PrivacyActivity extends Activity {
    private static final int BG = 0xff080c14, CARD = 0xff121a28, LINE = 0xff253044,
            TEXT = 0xfff1f5ff, SUB = 0xffb0bfd5, ON = 0xff65e3b1, ACCENT = 0xffa6c5ff, WARN = 0xffffc57b;
    private static final int REQUEST = 8894;
    private boolean setup, busy;
    private int selected, y;
    private LinearLayout list, footer;
    private ScrollView scroll;
    private TextView primary, summary;
    private String progress;
    private final Shizuku.OnRequestPermissionResultListener listener = (code, grant) -> {
        if (code == REQUEST) runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            updateActions();
            toast(grant == PackageManager.PERMISSION_GRANTED
                    ? pick("Shizuku подключён. Проверьте выбор.", "Shizuku connected. Review your selection.")
                    : pick("Доступ не выдан. Изменений нет.", "Permission denied. No changes made."));
        });
    };
    public static void open(Activity a, boolean setup) {
        a.startActivity(new Intent(a, PrivacyActivity.class).putExtra("setup",setup).putExtra("from_dashboard",a instanceof PrivacyActivity));
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private LinearLayout box(boolean row) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (row) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private void add(LinearLayout parent, View v, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(gap);
        parent.addView(v, lp);
    }
    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }
    private TextView label(String t, int sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setLineSpacing(dp(2), 1f);
        return v;
    }
    private TextView action(String t, boolean filled, Runnable run) {
        TextView v = label(t, 15, filled ? BG : ACCENT, true);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(48));
        v.setPadding(dp(12), dp(10), dp(12), dp(10));
        v.setBackground(shape(filled ? ACCENT : 0xff15243b, 16, filled ? 0 : 0xff284368));
        v.setOnClickListener(x -> run.run());
        return v;
    }
    private void section(String title) { add(list, label(title, 14, ACCENT, true), 22); }
    private LinearLayout card() {
        LinearLayout l = box(false);
        l.setPadding(dp(16),dp(15),dp(16),dp(15));
        l.setBackground(shape(CARD,20,LINE));
        add(list,l,9);
        return l;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setup = getIntent().getBooleanExtra("setup",false);
        if (state != null) {
            selected = state.getInt("checked");
            y = state.getInt("offset");
        }
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().setDecorFitsSystemWindows(false);
        LinearLayout root=box(false);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,insets) -> {
            android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(a.left,a.top,a.right,a.bottom);
            return insets;
        });
        LinearLayout bar=box(true);
        bar.setPadding(dp(14),dp(8),dp(14),dp(6));
        TextView back=action("‹",false,this::finish);
        back.setTextSize(28);
        back.setPadding(0,0,0,dp(3));
        back.setContentDescription(pick("Назад","Back"));
        bar.addView(back,dp(48),dp(48));
        TextView title=label(setup ? pick("Настройка Shizuku","Shizuku setup")
                : pick("Приватность и разрешения","Privacy and permissions"),19,TEXT,true);
        title.setPadding(dp(14),0,0,0);
        bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        add(root,bar,0);
        scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        list=box(false);
        list.setPadding(dp(16),dp(6),dp(16),dp(22));
        scroll.addView(list,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        footer=box(false);
        footer.setPadding(dp(16),dp(8),dp(16),dp(12));
        if (setup) {
            summary=label("",13,SUB,false);
            primary=action("",true,this::review);
            add(footer,summary,0);
            add(footer,primary,7);
            add(root,footer,0);
            try { Shizuku.addRequestPermissionResultListener(listener); } catch (Throwable ignored) {}
        }
        setContentView(root);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("checked",selected);
        out.putInt("offset",scroll.getScrollY());
    }
    @Override protected void onDestroy() {
        if (setup) try { Shizuku.removeRequestPermissionResultListener(listener); } catch (Throwable ignored) {}
        super.onDestroy();
    }
    @Override protected void onResume() {
        super.onResume();
        rebuild();
    }
    private void rebuild() {
        int at = list.getChildCount()==0 ? y : scroll.getScrollY();
        list.removeAllViews();
        if (setup) buildSetup(); else buildDashboard();
        scroll.post(() -> scroll.scrollTo(0,at));
    }

    private void toast(String msg) { Toast.makeText(this,msg,Toast.LENGTH_LONG).show(); }
    private boolean granted(String key) { return checkSelfPermission("android.permission."+key)==PackageManager.PERMISSION_GRANTED; }
    private Uri appUri() { return Uri.fromParts("package",getPackageName(),null); }
    private void appDetails() { go(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,appUri())); }
    private void go(Intent intent) {
        try { startActivity(intent); }
        catch (RuntimeException e) {
            toast(pick("Раздел недоступен. Проверьте настройки Android вручную.","Open your device settings manually."));
        }
    }
    private void launchManager() {
        Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
        if (i == null) i=ShizukuHelper.isShizukuInstalled(this)
                ? new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:moe.shizuku.privileged.api"))
                : new Intent(Intent.ACTION_VIEW,Uri.parse("https://shizuku.rikka.app/"));
        go(i);
    }
    private void access(String name, boolean allowed, String reason, Runnable route) {
        row(name,allowed ? pick("Разрешено","Allowed") : pick("Нет доступа","Off"),allowed?ON:SUB,reason,route);
    }
    private void row(String name,String status,int color,String reason,Runnable route) {
        LinearLayout l=card();
        LinearLayout line=box(true);
        line.addView(label(name,16,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView chip=label(status,12,color,true);
        chip.setMaxWidth(dp(124));
        chip.setPadding(dp(9),dp(4),dp(9),dp(4));
        chip.setBackground(shape((color & 0x00ffffff) | 0x17000000,12,0));
        chip.setGravity(Gravity.CENTER);
        line.addView(chip);
        add(l,line,0);
        add(l,label(reason,14,SUB,false),8);
        TextView more=label(pick("Управление  ›","Manage  ›"),14,ACCENT,true);
        add(l,more,9);
        l.setOnClickListener(v -> route.run());
    }

    private void buildDashboard() {
        add(list,label(pick("Здесь видны текущие разрешения KaiAssist. Нажмите на карточку, чтобы изменить доступ. Для отзыва используйте настройки Android или Shizuku.",
                "Tap a card to review or revoke access in Android or Shizuku. This screen only reads your current settings."),14,SUB,false),4);
        add(list,action(pick("Выбрать действия Shizuku","Choose Shizuku actions"),false,()->open(this,true)),13);
        section(pick("Жесты и счётчики","Gestures and badges"));
        GestureSetupCheck.State g=GestureSetupCheck.read(this);
        row(pick("Служба жестов","Gesture service"),g.ready()?pick("Активна","Active"):
                !g.readable ? pick("Неизвестно","Unknown") : g.listed?pick("Нет связи","Disconnected"):pick("Выключена","Off"),
                g.ready()?ON:g.listed?WARN:SUB,
                pick("Спецвозможности дают доступ к содержимому окон и снимкам экрана. Без службы не работают перехват кнопки питания, боковая кнопка и метки на иконках. «Спросить про экран» передаёт снимок выбранному помощнику.",
                        "Accessibility can read window content and capture the screen. Power interception, the side button and badges need it. Ask about screen shares a screenshot with the selected assistant."),
                ()->go(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        access(pick("Чтение уведомлений","Read notifications"),IconBadgeEngine.isNotificationListenerGranted(this),
                pick("Доступно содержимое уведомлений. По активным уведомлениям KaiAssist считает метки. Без доступа числа не обновляются.",
                        "Grants access to notification contents. Active notifications are used to count badges. Without access, counts stop updating."),
                ()->go(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        access(pick("Плавающие окна","Display over apps"),OverlayPermission.granted(this),
                pick("Позволяет открыть окно поверх приложения. На некоторых прошивках без него помощник не появляется при блокировке.",
                        "Allows windows on top of apps. Some devices require this to show the assistant while locked."),()->OverlayPermission.openSettings(this));
        section(pick("Микрофон и местоположение","Microphone and location"));
        access(pick("Микрофон","Microphone"),granted("RECORD_AUDIO"),
                BuildFlavor.IS_LITE ? pick("Нужен для проверки микрофона. Доступ голосового помощника настраивается отдельно.",
                        "Used for the microphone test. The assistant has its own permission.")
                        : pick("Без него недоступны своя голосовая фраза, диктофон и проверка микрофона. Разрешение Google настраивается отдельно.",
                        "Required for custom wake words, voice notes and microphone tests. Google has a separate microphone permission."),this::appDetails);
        boolean fine=granted("ACCESS_FINE_LOCATION"), coarse=granted("ACCESS_COARSE_LOCATION");
        row(pick("Геолокация","Location"),fine?pick("Точная","Precise"):coarse?pick("Приблизительно","Approximate"):pick("Нет доступа","Off"),
                fine?ON:coarse?WARN:SUB,pick("Точная геопозиция нужна для проверки GPS и работы инструментов A-GPS. Для жестов её можно не давать.",
                        "GPS diagnostics and A-GPS tools require precise location. Gestures do not."),this::appDetails);
        section(pick("Приложение и обновления","App and updates"));
        access(pick("Показывать уведомления","Post notifications"),getSystemService(NotificationManager.class).areNotificationsEnabled(),
                pick("Без них можно пропустить сообщения KaiGuard и уведомления об обновлении. Это разрешение не открывает чужие уведомления.",
                        "Disabling alerts may hide KaiGuard messages and updates. This permission cannot read other apps’ notifications."),
                ()->go(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName())));
        access(pick("Установка APK","Install APKs"),getPackageManager().canRequestPackageInstalls(),
                pick("Нужно для передачи обновления и других APK системному установщику. Проверять версии можно без него.",
                        "Allows sending updates and APKs to the system installer. Checking for updates works without this permission."),
                ()->go(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,appUri())));
        boolean exempt=getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        row(pick("Энергосбережение","Battery optimisation"),exempt?pick("Исключение","Exempt"):pick("По умолчанию","Default"),exempt?ON:SUB,
                pick("Если Android ограничит работу в фоне, после сна жесты могут срабатывать с задержкой. Исключение может увеличить расход заряда.",
                        "Android may delay gestures after sleep. Exemption may increase battery use."),
                ()->go(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        section(pick("Системные настройки","System settings"));
        access(pick("Изменение настроек","Modify settings"),Settings.System.canWrite(this),
                pick("Нужно для некоторых настроек экрана и кнопки питания. При отказе их придётся менять вручную.",
                        "Some display and power settings require this. You can also adjust them manually."),()->go(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,appUri())));
        access(pick("Расширенные настройки","Secure settings"),granted("WRITE_SECURE_SETTINGS"),
                pick("WRITE_SECURE_SETTINGS позволяет менять защищённые параметры Android. Без него восстановление ряда настроек кнопки и помощника ограничено.",
                        "WRITE_SECURE_SETTINGS allows changes to protected settings. Without it, automatic restoration of some power and assistant settings is limited."),this::secureInfo);
        ShizukuHelper.State state=ShizukuHelper.getState(this);
        row("Shizuku",stateText(state),state==ShizukuHelper.State.READY?ON:SUB,
                pick("Даёт расширенный доступ для выполнения системных команд. Без него недоступна настройка через Shizuku. Отозвать доступ можно в списке разрешённых приложений Shizuku. Ранее выданные права остаются.",
                        "Allows privileged commands. Revoke in Shizuku’s authorised apps. Shizuku setup then stops working. Earlier grants are retained."),this::launchManager);
        section(pick("Сетевые подключения","Network connections"));
        boolean allowed = UpdateConsent.allowed(this);
        row(pick("Обновления и профили","Updates and profiles"),
                allowed ? pick("Разрешены","Allowed") : pick("Выкл","Off"),allowed?ON:SUB,
                allowed ? pick("Нажмите, чтобы отозвать согласие на OTA, новости и профили совместимости.",
                        "Tap to withdraw permission for OTA, news and compatibility profiles.")
                        : pick("Без согласия KaiAssist не запрашивает OTA, новости и профили. Нажмите, чтобы разрешить.",
                        "OTA, news and compatibility profile requests are off. Tap to allow them."),
                () -> UpdateConsent.ask(this,this::rebuild));
        add(list,label(pick("При разрешении запросов к kaistudio.ru сайту и хостингу видны IP-адрес, время, путь запроса и служебные заголовки. Автопроверка настраивается в «Система → Язык и о приложении». Выбор хранится только на телефоне. Отдельно по вашему запросу сеть могут использовать модели, оформление, диагностика и внешние помощники.",
                "When online updates are allowed, kaistudio.ru and its host can see the IP address, time, request path and technical headers. Manage automatic checks under System → Language and about. Your choice is saved only on this device. Models, themes, diagnostics and external assistants may use the network separately on request."),14,SUB,false),7);
        add(list,action(pick("Политика конфиденциальности ↗","Privacy policy ↗"),false,
                ()->go(new Intent(Intent.ACTION_VIEW,Uri.parse("https://kaistudio.ru/legal/gemini/privacy")))),13);
    }
    private void secureInfo() {
        String cmd="adb shell pm revoke "+getPackageName()+" android.permission.WRITE_SECURE_SETTINGS";
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("WRITE_SECURE_SETTINGS")
                .setMessage(pick("У этого права нет обычного переключателя Android. Отозвать его можно с доверенного ПК через ADB. KaiAssist может перезапуститься. Команда не выполняется автоматически.",
                        "Android has no regular switch for this grant. Revoke it from a trusted PC via ADB. KaiAssist may restart. This command is not run automatically.")+"\n\n"+cmd)
                .setNegativeButton(pick("Закрыть","Close"),null);
        if(granted("WRITE_SECURE_SETTINGS")) b.setPositiveButton(pick("Скопировать","Copy"),(dialog,which)->
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("ADB",cmd)));
        b.show();
    }
    private String stateText(ShizukuHelper.State s) {
        switch (s) {
            case NOT_INSTALLED:return pick("Не установлен","Not installed");
            case NOT_RUNNING:return pick("Остановлен","Stopped");
            case NO_PERMISSION:return pick("Нет доступа","No access");
            default:return pick("Подключён","Connected");
        }
    }

    private void buildSetup() {
        add(list,label(pick("Отметьте только нужные действия. Подключение Shizuku не запускает настройку. Чтобы отозвать доступ, используйте настройки Android.",
                "Select just the actions you need. Connecting Shizuku does not apply changes. Unchecked items do not revoke earlier grants."),14,SUB,false),4);
        for (SetupPlan.Step step : SetupPlan.Step.values()) {
            if (step==SetupPlan.Step.SECURE) section(pick("Доступ KaiAssist","KaiAssist access"));
            if (step==SetupPlan.Step.POWER) section(pick("Действия системы","System actions"));
            LinearLayout l=card();
            LinearLayout line=box(true);
            line.addView(label(pick(step.ru,step.en),16,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
            CheckBox tick=new CheckBox(this);
            tick.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            tick.setChecked((selected & step.bit)!=0);
            tick.setClickable(false);
            tick.setFocusable(false);
            tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            line.addView(tick);
            add(l,line,0);
            add(l,label(pick(step.details,step.description),14,SUB,false),5);
            Runnable refresh=() -> {
                boolean checked=(selected & step.bit)!=0;
                tick.setChecked(checked);
                l.setBackground(shape(checked?0xff15243b:CARD,20,checked?ACCENT:LINE));
                l.setContentDescription(pick(step.ru,step.en)+". "+pick(step.details,step.description));
                l.setStateDescription(checked?pick("Выбрано","Selected"):pick("Не выбрано","Not selected"));
            };
            l.setOnClickListener(v -> {
                if (busy) return;
                selected ^= step.bit;
                refresh.run();
                updateActions();
            });
            refresh.run();
        }
        add(list,label(pick("Микрофон, геолокация, чтение уведомлений и установка APK настраиваются отдельно в Android.",
                "Microphone, location, notification reading and APK installs are managed separately in Android."),14,SUB,false),18);
        updateActions();
    }
    private void updateActions() {
        if (!setup || primary==null) return;
        SetupPlan plan=new SetupPlan(selected);
        ShizukuHelper.State state=ShizukuHelper.getState(this);
        boolean need=plan.needsSecure(granted("WRITE_SECURE_SETTINGS"));
        String n=pick("Выбрано ","Selected ")+plan.size()+" / "+SetupPlan.Step.values().length;
        summary.setText(busy ? progress : need ? pick("Для службы нужны расширенные настройки или ручное включение в Android.",
                "The service needs secure settings or manual activation in Android.") : stateText(state)+"   ·   "+n);
        summary.setTextColor(need?WARN:SUB);
        primary.setEnabled(!busy && !need && plan.size()>0);
        primary.setAlpha(primary.isEnabled()?1f:0.52f);
        primary.setText(busy?pick("Применяем…","Applying…"):plan.size()==0?pick("Выберите действия","Select actions"):
                state==ShizukuHelper.State.READY?pick("Проверить выбор","Review selection"):
                state==ShizukuHelper.State.NOT_INSTALLED?pick("Сайт Shizuku ↗","Shizuku website ↗"):
                state==ShizukuHelper.State.NOT_RUNNING?pick("Открыть Shizuku","Open Shizuku"):pick("Запросить доступ Shizuku","Request Shizuku access"));
    }
    private void review() {
        if (busy || selected==0) return;
        ShizukuHelper.State state=ShizukuHelper.getState(this);
        if (state==ShizukuHelper.State.NO_PERMISSION) {
            ShizukuHelper.requestPermission(REQUEST);
            return;
        }
        if (state!=ShizukuHelper.State.READY) { launchManager(); return; }
        SetupPlan plan=new SetupPlan(selected);
        if (plan.needsSecure(granted("WRITE_SECURE_SETTINGS"))) { updateActions();return; }
        StringBuilder text=new StringBuilder();
        plan.run(step -> text.append("• ").append(pick(step.ru,step.en)).append('\n'));
        if (plan.has(SetupPlan.Step.POWER)||plan.has(SetupPlan.Step.GOOGLE)||plan.has(SetupPlan.Step.SECURE))
            text.append(pick("\nВ дальнейшем KaiAssist будет восстанавливать только отмеченные здесь настройки кнопки и помощника. Остальные системные значения останутся как есть.",
                    "\nFuture automatic repairs will cover only the selected power and assistant settings. Other system values will be left alone."));
        if (plan.has(SetupPlan.Step.GESTURES)) text.append(pick("\n\nСлужба получает доступ к содержимому окон и снимкам экрана.",
                "\n\nAccessibility grants access to window content and screenshots."));
        new AlertDialog.Builder(this).setTitle(pick("Применить выбранные действия?","Apply selected actions?"))
                .setMessage(text.toString().trim()).setNegativeButton(pick("Назад","Back"),null)
                .setPositiveButton(pick("Применить","Apply"),(dialog,which)->apply(plan)).show();
    }
    private void apply(SetupPlan plan) {
        if (busy || plan.mask!=selected || ShizukuHelper.configuring()) return;
        busy=true;
        progress=pick("Подключение…","Connecting…");
        updateActions();
        ShizukuHelper.runAutoConfigure(this,plan,new ShizukuHelper.AutoConfigCallback(){
            @Override public void onProgress(String msg) {
                if (isFinishing() || isDestroyed()) return;
                progress=msg;
                updateActions();
            }
            @Override public void onComplete(boolean ok,String msg) {
                if (isFinishing() || isDestroyed()) return;
                busy=false;
                updateActions();
                AlertDialog.Builder b=new AlertDialog.Builder(PrivacyActivity.this)
                        .setTitle(ok?pick("Настройка завершена","Setup complete"):pick("Требуется проверка","Check results"))
                        .setMessage(msg).setNegativeButton(pick("Закрыть","Close"),null);
                if (plan.has(SetupPlan.Step.GESTURES) && !GestureSetupCheck.read(PrivacyActivity.this).ready())
                    b.setPositiveButton(pick("Спецвозможности","Accessibility"),(dialog,which)->go(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
                else b.setPositiveButton(pick("Проверить доступ","Review access"),(dialog,which)->{
                    if (!getIntent().getBooleanExtra("from_dashboard",false)) open(PrivacyActivity.this,false);
                    finish();
                });
                b.show();
            }
        });
    }
}
