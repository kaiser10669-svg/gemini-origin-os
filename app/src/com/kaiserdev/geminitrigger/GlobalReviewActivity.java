package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import static android.view.ViewGroup.LayoutParams.*;

/** Explicit, local review only. Entries here do not expand any bulk cleanup switch. */
public final class GlobalReviewActivity extends Activity {
    private static final String[] APPS = {
        "com.ss.android.ugc.live|Douyin Huoshan|Короткие видео и трансляции",
        "com.ss.android.yumme.video|Douyin Select|Подборки видео",
        "com.baidu.homework|作业帮|Домашние задания и обучение",
        "com.dragon.read|番茄小说|Читалка Tomato Reader",
        "com.ss.android.ugc.aweme|Douyin|Короткие видео",
        "com.ss.android.ugc.livelite|Douyin Lite|Видео и трансляции",
        "com.chaozh.iReader|iReader|Библиотека и книги",
        "com.smile.gifmaker|Kuaishou|Короткие видео",
        "com.kuaishou.nebula|Kuaishou Lite|Короткие видео",
        "com.tencent.qqlive|Tencent Video|Китайский видеосервис",
        "com.sankuai.meituan|Meituan|Доставка и местные сервисы",
        "com.sohu.sohuvideo|Sohu Video|Видеосервис",
        "com.youku.phone|Youku|Онлайн-кинотеатр",
        "com.qiyi.video|iQIYI|Онлайн-кинотеатр",
        "tv.danmaku.bili|Bilibili|Видео и подписки",
        "com.sina.weibo|Weibo|Социальная сеть",
        "com.xingin.xhs|Xiaohongshu|Лента и покупки",
        "com.baidu.searchbox|Baidu|Поиск и лента",
        "com.alibaba.wireless|1688|Оптовые покупки Alibaba",
        "com.taobao.taobao|Taobao|Маркетплейс",
        "com.jingdong.app.mall|JD|Маркетплейс",
        "com.xunmeng.pinduoduo|Pinduoduo|Маркетплейс",
        "com.dianping.v1|Dianping|Заведения и отзывы",
        "com.zhihu.android|Zhihu|Вопросы и ответы",
        "com.ximalaya.ting.android|Ximalaya|Аудиокниги и подкасты",
        "com.netease.cloudmusic|NetEase Music|Музыка и плейлисты",
        "com.tencent.qqmusic|QQ Music|Музыка и плейлисты",
        "com.kugou.android|Kugou Music|Музыка и плейлисты",
        "com.UCMobile|UC Browser|Браузер и закладки",
        "com.vivo.vhome|Умный дом vivo|Управление привязанной техникой",
        "com.vivo.walkietalkie|Рация vivo|Голосовые каналы",
        "com.vivo.game|Игровой центр vivo|Каталог и рекомендации игр",
        "com.vivo.musicwidgetmix|Музыкальный виджет vivo|Карточка проигрывателя на рабочем столе",
        "com.vivo.musicmixcard|Музыкальная карточка vivo|Подборки музыки на рабочем столе",
        "com.vivo.healthwidget|Виджет здоровья vivo|Показатели на рабочем столе",
        "com.vivo.browser.novel.widget|Книги vivo|Виджет чтения",
        "com.vivo.video.widget|Виджет видео vivo|Подборки видео",
        "com.vivo.cardstore|Каталог карточек vivo|Поиск и добавление виджетов",
        "com.vivo.hiboard|Лента слева|Новости и карточки на соседнем экране",
        "com.vivo.puresearch|Поиск vivo|Может влиять на поиск в лаунчере",
        "com.vivo.hybrid|Быстрые приложения|Запуск мини-приложений без установки",
        "com.vivo.favorite|Избранное vivo|Сохранённые материалы",
        "com.vivo.livewallpaper.behaviorcity|Город|Живые обои. Сначала смените фон",
        "com.vivo.livewallpaper.behaviormountain|Горы|Живые обои. Сначала смените фон",
        "com.vivo.livewallpaper.behaviorskylight|Небо|Живые обои. Сначала смените фон"
    };
    private static final int INK=0xfff1f5ff, SUB=0xffb7c5df, LIGHT=0xffabdcff;
    private LinearLayout list;
    private TextView summary;
    private final TextView[] tabs=new TextView[3];
    private int tab;
    private boolean running;
    private final List<Entry> all = new ArrayList<>();
    private static final class Entry {
        final String pkg, name, description;
        final boolean installedByUser, enabled, protectedService;
        Entry(String[] row,PackageInfo info) {
            pkg=row[0]; name=row[1]; description=row[2];
            ApplicationInfo app=info.applicationInfo;
            enabled=app.enabled;
            installedByUser=(app.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))==0;
            protectedService=info.sharedUserId!=null || (app.flags&ApplicationInfo.FLAG_PERSISTENT)!=0
                    || OriginOsDebloatEngine.PROTECTED_PACKAGES.contains(pkg)
                    || onlyDetails(pkg);
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state!=null) tab=state.getInt("tab");
        AppTypography.warmUp(this);
        getWindow().setStatusBarColor(0xff101728);
        LinearLayout outer=column();
        outer.setBackgroundColor(0xff0a1020);
        outer.setPadding(dp(16),dp(10),dp(16),0);
        LinearLayout header=row();
        TextView back=label("‹",32,LIGHT);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Назад");
        back.setOnClickListener(v -> finish());
        header.addView(back,dp(46),dp(54));
        header.addView(label("Региональные приложения",19,INK),weight());
        outer.addView(header);
        summary=label("",13,SUB);
        summary.setPadding(dp(5),dp(8),dp(5),dp(16));
        outer.addView(summary);
        LinearLayout strip=row();
        for(int i=0;i<tabs.length;i++){
            int index=i;
            tabs[i]=button("",() -> {tab=index; render();});
            if(i!=0) strip.addView(new View(this),dp(6),1);
            strip.addView(tabs[i],weight());
        }
        outer.addView(strip);
        ScrollView scroll=new ScrollView(this);
        list=column();
        list.setPadding(0,0,0,dp(32));
        scroll.addView(list);
        outer.addView(scroll,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        setContentView(outer);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("tab",tab);
        super.onSaveInstanceState(out);
    }

    @Override protected void onResume() { super.onResume(); scan(); }

    private Entry query(String[] row) {
        try {
            PackageInfo info=getPackageManager().getPackageInfo(row[0],PackageManager.MATCH_DISABLED_COMPONENTS);
            if(info.applicationInfo!=null && (info.applicationInfo.flags&ApplicationInfo.FLAG_INSTALLED)!=0)
                return new Entry(row,info);
        } catch (PackageManager.NameNotFoundException | SecurityException absent) { }
        return null;
    }

    private void scan() {
        all.clear();
        for(String row:APPS) {
            Entry item=query(row.split("[|]"));
            if(item!=null) all.add(item);
        }
        render();
    }

    private void render() {
        int[] counts = new int[3];
        list.removeAllViews();
        for(Entry item:all) {
            int group=!item.enabled ? 2 : item.installedByUser ? 0 : 1;
            counts[group]++;
            if(group!=tab) continue;
            LinearLayout box=column();
            box.setBackground(surface(0xff182339));
            box.setPadding(dp(15),dp(13),dp(15),dp(10));
            box.addView(label(item.name,16,INK));
            box.addView(label(item.description + (item.protectedService ? " · Только просмотр" : ""),13,SUB));
            TextView path=label(item.pkg,11,0xff93adce);
            path.setPadding(0,dp(5),0,dp(7));
            box.addView(path);
            LinearLayout line=row();
            line.addView(button("Сведения",() -> details(item)),weight());
            if (!item.protectedService) {
                if (item.installedByUser && item.enabled) {
                    line.addView(new View(this),dp(6),1);
                    line.addView(button("Удалить",() -> uninstall(item)),weight());
                }
                line.addView(new View(this),dp(6),1);
                line.addView(button(item.enabled ? "Отключить" : "Включить",() -> toggle(item)),weight());
            }
            box.addView(line);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
            lp.topMargin=dp(12);
            list.addView(box,lp);
        }
        summary.setText("Сверено с каталогом из "+ APPS.length +" пакетов. Оставьте нужные приложения. Для отключения в KaiAssist требуется Shizuku.");
        String[] names={"Приложения","Система","Отключены"};
        for(int i=0;i<3;i++) {
            tabs[i].setText(names[i]+" "+counts[i]);
            tabs[i].setBackground(surface(tab==i ? 0xffc5e3ff : 0xff243551));
            tabs[i].setTextColor(tab==i ? 0xff0d1b32 : INK);
            tabs[i].setSelected(i==tab);
        }
        if (counts[tab]==0) {
            TextView empty=label("В этой группе нет приложений из каталога",14,SUB);
            empty.setPadding(dp(5),dp(30),dp(5),dp(30));
            list.addView(empty);
        }
        ((ScrollView)list.getParent()).scrollTo(0,0);
    }

    private void details(Entry item) {
        try {startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+item.pkg)));}
        catch (RuntimeException unavailable) { tell("Сведения недоступны на этой прошивке"); }
    }

    private void uninstall(Entry item) {
        if (running || item.protectedService || !item.installedByUser) return;
        L10n.attachDialog(new AlertDialog.Builder(this).setTitle("Удалить «"+item.name+"»?")
                .setMessage("Android попросит подтверждение. Локальные данные могут быть удалены. Для сохранения данных можно отключить приложение.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Продолжить",(dialog,which)->{
                    try { startActivity(new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+item.pkg))); }
                    catch (RuntimeException unavailable) { details(item); }
                }).show());
    }

    private void toggle(Entry item) {
        if (running || item.protectedService) return;
        if(!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
            L10n.attachDialog(new AlertDialog.Builder(this).setTitle("Нет доступа к Shizuku")
                    .setMessage("Можно проверить доступность кнопки в системных настройках приложения.")
                    .setPositiveButton("Сведения",(d,w)->details(item)).setNegativeButton("Отмена",null).show());
            return;
        }
        L10n.attachDialog(new AlertDialog.Builder(this).setTitle((item.enabled?"Отключить":"Включить")+" «"+item.name+"»?")
                .setMessage(item.enabled ? item.description+". Функции приложения и его уведомления станут недоступны. Вернуть его можно в разделе «Отключены»." : "Приложение снова сможет работать.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Подтвердить",(dialog,which)->{
                    if(running) return;
                    running=true;
                    OriginOsDebloatEngine.switchReviewedPackage(this,item.pkg,item.enabled,new OriginOsDebloatEngine.DebloatCallback() {
                        public void onProgress(String text) {}
                        public void onComplete(boolean ok,String message) {
                            running=false;
                            if(isFinishing() || isDestroyed()) return;
                            tell(message);
                            scan();
                        }
                    });
                }).show());
    }

    private static boolean onlyDetails(String pkg) {
        return pkg.startsWith("com.vivo.livewallpaper.") || pkg.equals("com.vivo.musicwidgetmix")
                || pkg.equals("com.vivo.healthwidget");
    }

    static boolean canSwitch(String pkg) {
        if(pkg==null || onlyDetails(pkg)) return false;
        for(String row:APPS) if(row.substring(0,row.indexOf('|')).equals(pkg)) return true;
        return false;
    }

    private void tell(String text){L10n.makeToast(this,text,Toast.LENGTH_LONG).show();}
    private LinearLayout column(){LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);return box;}
    private LinearLayout row(){LinearLayout box=new LinearLayout(this);box.setGravity(Gravity.CENTER_VERTICAL);return box;}
    private TextView label(String name,int size,int color){
        TextView t=new TextView(this);t.setText(name);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(size>14?AppTypography.semiBold():AppTypography.regular());return t;
    }
    private TextView button(String title,Runnable run){
        TextView t=label(title,12,INK);t.setMinHeight(dp(48));t.setGravity(Gravity.CENTER);
        t.setBackground(surface(0xff263a57));t.setOnClickListener(v->run.run());return t;
    }
    private GradientDrawable surface(int color){
        GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(16));return bg;
    }
    private LinearLayout.LayoutParams weight(){return new LinearLayout.LayoutParams(0,WRAP_CONTENT,1);}
    private int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
}
