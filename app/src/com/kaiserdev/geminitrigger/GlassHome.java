package com.kaiserdev.geminitrigger;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.RemoteViews;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A user-placed widget. Uses launcher activities, never reads or writes the host layout. */
public class GlassHome extends AppWidgetProvider {
    public static final class Dock extends GlassHome {}
    public static final class Wide extends GlassHome {}
    public static final class WideDock extends GlassHome {}
    private static final ExecutorService UPDATES=Executors.newSingleThreadExecutor();
    static final int[] SLOTS={
        R.id.lumi_slot_0,R.id.lumi_slot_1,R.id.lumi_slot_2,R.id.lumi_slot_3,
        R.id.lumi_slot_4,R.id.lumi_slot_5,R.id.lumi_slot_6,R.id.lumi_slot_7,
        R.id.lumi_slot_8,R.id.lumi_slot_9,R.id.lumi_slot_10,R.id.lumi_slot_11,
        R.id.lumi_slot_12,R.id.lumi_slot_13,R.id.lumi_slot_14,R.id.lumi_slot_15,
        R.id.lumi_slot_16,R.id.lumi_slot_17,R.id.lumi_slot_18,R.id.lumi_slot_19,
        R.id.lumi_slot_20,R.id.lumi_slot_21,R.id.lumi_slot_22,R.id.lumi_slot_23,
        R.id.lumi_slot_24,R.id.lumi_slot_25,R.id.lumi_slot_26,R.id.lumi_slot_27,R.id.lumi_slot_28,
        R.id.lumi_slot_29,R.id.lumi_slot_30,R.id.lumi_slot_31,R.id.lumi_slot_32,R.id.lumi_slot_33,
        R.id.lumi_slot_34,R.id.lumi_slot_35,R.id.lumi_slot_36,R.id.lumi_slot_37,R.id.lumi_slot_38,
        R.id.lumi_slot_39,R.id.lumi_slot_40,R.id.lumi_slot_41,R.id.lumi_slot_42,R.id.lumi_slot_43,
        R.id.lumi_slot_44
    };
    private static final String[] DEFAULTS={
        "com.android.bbksoundrecorder com.google.android.apps.recorder",
        "com.android.contacts com.google.android.contacts",
        "com.android.bbkmusic com.google.android.apps.youtube.music",
        "com.bbk.theme",
        "com.google.android.gm com.vivo.email",
        "com.google.android.youtube",
        "com.google.android.apps.maps",
        "com.android.bbkcalculator com.google.android.calculator",
        "com.vivo.weather com.google.android.apps.weather",
        "com.bbk.calendar com.google.android.calendar",
        "com.vivo.gallery com.google.android.apps.photos",
        "com.android.camera com.android.camera2 com.google.android.GoogleCamera",
        "com.android.filemanager com.google.android.apps.nbu.files com.google.android.documentsui",
        "com.openai.chatgpt com.google.android.gm",
        "com.android.vending com.bbk.appstore",
        "com.android.settings",
        "com.android.BBKClock com.google.android.deskclock",
        "com.google.android.youtube com.android.bbkcalculator com.google.android.calculator",
        "com.google.android.apps.maps com.vivo.email",
        "com.kaiserdev.geminitrigger",
        "com.android.contacts com.google.android.dialer",
        "com.android.chrome com.vivo.browser",
        "com.android.mms com.google.android.apps.messaging",
        "com.android.bbkmusic com.google.android.apps.youtube.music org.telegram.messenger"
    };

    private static final String[] WIDE_DEFAULTS={
        // Two additional rows when the clock and calendar are hidden.
        "com.google.android.apps.docs.editors.docs cn.wps.moffice_eng",
        "com.google.android.apps.meetings com.google.android.apps.tachyon",
        "com.vivo.easyshare", "com.google.android.apps.chromecast.app",
        "com.google.android.play.games", "com.google.android.apps.books",
        "com.google.android.apps.fitness com.vivo.health",
        "com.google.android.apps.translate", "com.vivo.compass", "com.google.ar.lens",
        DEFAULTS[8],DEFAULTS[9],DEFAULTS[10],DEFAULTS[16],DEFAULTS[12],
        DEFAULTS[4],DEFAULTS[13],"com.google.android.googlequicksearchbox",DEFAULTS[14],DEFAULTS[15],
        "org.telegram.messenger org.telegram.messenger.web", "com.whatsapp", "com.vkontakte.android",
        "com.google.android.youtube", "com.google.android.apps.maps ru.yandex.yandexmaps",
        DEFAULTS[7],DEFAULTS[0],"com.android.notes com.google.android.keep",DEFAULTS[3],DEFAULTS[19],
        "com.google.android.apps.docs ru.yandex.disk","com.google.android.apps.bard",
        "com.google.android.contacts com.android.contacts", "com.google.android.apps.photos",
        "com.google.android.apps.nbu.files",
        "ru.yandex.taxi com.ubercab","ru.ozon.app.android com.wildberries.ru",
        "ru.yandex.music com.spotify.music","com.google.android.apps.translate","ru.dublgis.dgismobile",
        DEFAULTS[20],DEFAULTS[21],DEFAULTS[22],DEFAULTS[23],DEFAULTS[11]
    };
    private static final String EXTRA_APPS="com.android.bbkcalculator com.google.android.calculator com.google.android.gm "
            +"com.google.android.apps.maps com.bbk.theme com.google.android.youtube com.android.bbksoundrecorder "
            +"com.google.android.googlequicksearchbox org.telegram.messenger com.whatsapp com.android.chrome "
            +"com.google.android.contacts com.android.camera2 com.google.android.deskclock";
    private static final String WIDE_EXTRA=EXTRA_APPS+" com.google.android.keep com.vivo.compass com.vivo.easyshare "
            +"com.google.android.apps.translate com.google.android.apps.docs com.google.ar.lens com.google.android.apps.photos "
            +"com.google.android.apps.nbu.files com.google.android.apps.tachyon ru.yandex.searchplugin com.yandex.browser "
            +"com.google.android.apps.youtube.music com.vivo.health com.android.notes com.vivo.browser "
            +"ru.yandex.disk com.spotify.music ru.yandex.yandexmaps com.android.bbkmusic ru.vk.store "
            +"com.google.android.apps.chromecast.app com.google.android.play.games com.google.android.apps.books "
            +"com.avito.android com.wildberries.ru com.yandex.market com.google.android.apps.docs.editors.sheets";
    static final class Apps {
        final Map<ComponentName,ActivityInfo> allowed=new HashMap<>();
        final Map<String,ComponentName> byPkg=new HashMap<>();
        final ComponentName[] slots;
        final HomeGrid grid;
        final boolean cards;
        Apps(Context c,SharedPreferences prefs,HomeGrid grid) {
            this.grid=grid;
            slots=new ComponentName[grid.count];
            String[] defaults=grid==HomeGrid.WIDE ? WIDE_DEFAULTS : DEFAULTS;
            cards=prefs.getBoolean("cards",true);
            PackageManager pm=c.getPackageManager();
            for(ResolveInfo info : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER),0)) {
                ActivityInfo a=info.activityInfo;
                if(a==null || !a.exported || !a.enabled || !a.applicationInfo.enabled || a.permission!=null) continue;
                ComponentName item=new ComponentName(a.packageName,a.name);
                allowed.put(item,a);
                byPkg.putIfAbsent(a.packageName,item);
            }
            // Prefer the actual dialler when the Contacts package exposes several activities.
            ResolveInfo dial=pm.resolveActivity(new Intent(Intent.ACTION_DIAL,android.net.Uri.parse("tel:")),0);
            if(dial!=null && dial.activityInfo!=null) {
                ComponentName number=new ComponentName(dial.activityInfo.packageName,dial.activityInfo.name);
                if(allowed.containsKey(number)) byPkg.put(number.getPackageName(),number);
            }
            int start=grid.firstSlot(cards,false);
            HashSet<ComponentName> taken=new HashSet<>();
            for(int i=start;i<slots.length;i++){
                String custom=prefs.getString("slot"+i,null);
                if(custom!=null){
                    ComponentName saved=ComponentName.unflattenFromString(custom);
                    if(allowed.containsKey(saved)) { slots[i]=saved; taken.add(saved); }
                }
            }
            // Reserve the bottom row before resolving the optional extra rows.
            for(int i=slots.length-1;i>=start;i--){
                if(prefs.contains("slot"+i)) continue;
                ComponentName chosen=first(defaults[i],taken);
                if(chosen!=null) { slots[i]=chosen; taken.add(chosen); }
            }
            for(int i=start;i<slots.length;i++){
                if(slots[i]!=null || prefs.contains("slot"+i)) continue;
                ComponentName extra=first(grid==HomeGrid.WIDE?WIDE_EXTRA:EXTRA_APPS,taken);
                if(extra!=null) { slots[i]=extra; taken.add(extra); }
            }
            grid.alignDefaults(slots,cards,i->prefs.contains("slot"+i));
        }
        ComponentName first(String alternatives,HashSet<ComponentName> skip) {
            for(String pkg:alternatives.split(" ")) {
                ComponentName cmp=byPkg.get(pkg);
                if(cmp!=null && !skip.contains(cmp)) return cmp;
            }
            return null;
        }
    }

    private static Bitmap icon(Context c,IconPack.Catalog catalog,ExternalIconPack.Catalog extCatalog,
                               ComponentName target,ActivityInfo info,IconRecipe recipe,StudioStyle style,
                               boolean useCache,int iconPx) {
        IconRecipe r=recipe!=null ? recipe : IconRecipe.DEFAULT;
        StudioStyle st=style!=null ? style : StudioStyle.DEFAULT;
        String cacheKey=null;
        if(useCache && target!=null) {
            cacheKey=target.flattenToShortString()+"|"+(extCatalog!=null?extCatalog.pkg:(catalog!=null?catalog.pkg:""))
                    +"|"+r.key()+"|"+st.palette+"|"+iconPx;
            Bitmap hit=StudioIcon.getCached(cacheKey);
            if(hit!=null) return hit;
        }
        Bitmap result=renderIcon(c,catalog,extCatalog,target,info,r,st,iconPx);
        if(cacheKey!=null && result!=null) StudioIcon.putCached(cacheKey,result);
        return result;
    }

    private static Bitmap renderIcon(Context c,IconPack.Catalog catalog,ExternalIconPack.Catalog extCatalog,
                                     ComponentName target,ActivityInfo info,IconRecipe r,StudioStyle st,int sz) {
        if(extCatalog!=null) {
            int extId=extCatalog.match(target);
            if(extId!=0) {
                Drawable d=extCatalog.loadDrawable(extId);
                if(d!=null) {
                    if(r.scope==IconRecipe.SCOPE_ALL) {
                        return StudioIcon.renderRecipe(c,d,null,"",st,r,sz);
                    }
                    return StudioIcon.renderExternalDrawable(d,r.shape,sz);
                }
            }
        } else if(r.isAnimeChibi()) {
            int chibiId=r.scope==IconRecipe.SCOPE_SMART ? 0 : AnimeChibiPack.match(target);
            if(chibiId!=0) {
                Drawable chibi=c.getDrawable(chibiId);
                if(chibi!=null) return StudioIcon.renderAnimeCharacter(c,chibi,st,r,sz);
            }
            Drawable stock=info.loadIcon(c.getPackageManager());
            int peekId=AnimeChibiPack.peekDrawableId(target!=null ? target.getPackageName() : "", r.material==IconRecipe.MAT_SAKURA);
            Drawable peek=c.getDrawable(peekId);
            return StudioIcon.renderAnimeWithPeekMascot(c,stock,peek,st,r,sz);
        } else if(catalog!=null && r.scope!=IconRecipe.SCOPE_ALL) {
            int id=catalog.match(target);
            if(id!=0) return StudioIcon.make(c,catalog.res,catalog.pkg,id,null,"",st,0,r.shape,sz);
        }
        Drawable stock=info.loadIcon(c.getPackageManager());
        if(r.scope!=IconRecipe.SCOPE_STOCK && stock!=null) {
            Drawable vecGlyph=null;
            if(extCatalog==null && catalog!=null && (r.logoMode!=IconRecipe.LOGO_COLOR || r.material==IconRecipe.MAT_ULTRA)) {
                int id=catalog.match(target);
                if(id!=0) vecGlyph=StudioIcon.loadVectorGlyph(catalog.res,catalog.pkg,id);
            }
            return StudioIcon.renderRecipe(c,stock,vecGlyph,"",st,r,sz);
        }
        Bitmap bitmap=Bitmap.createBitmap(sz,sz,Bitmap.Config.ARGB_8888);
        if(stock!=null) {
            Drawable d=stock.mutate();
            d.setBounds(0,0,sz,sz);
            d.draw(new Canvas(bitmap));
        }
        return bitmap;
    }

    static RemoteViews views(Context c,IconPack.Catalog catalog,Apps apps,boolean dock,boolean preview) {
        int mat=(catalog!=null && IconPack.AURORA.packageId.equals(catalog.pkg))
                ? IconRecipe.MAT_AURORA : IconRecipe.MAT_GLASS;
        return views(c,catalog,null,apps,dock,preview,IconRecipe.DEFAULT.withMaterial(mat),StudioStyle.DEFAULT);
    }

    static RemoteViews views(Context c,IconPack.Catalog catalog,ExternalIconPack.Catalog extCatalog,
                             Apps apps,boolean dock,boolean preview,IconRecipe recipe,StudioStyle style) {
        IconRecipe r=recipe!=null ? recipe : IconRecipe.DEFAULT;
        StudioStyle st=style!=null ? style : StudioStyle.DEFAULT;
        HomeGrid grid=apps.grid;
        int layout=grid==HomeGrid.WIDE ? (dock?R.layout.lumi_dock_5x9:R.layout.lumi_page_5x9)
                : (dock?R.layout.lumi_dock:R.layout.lumi_page);
        RemoteViews v=new RemoteViews(c.getPackageName(),layout);
        int panelBg=r.panelDrawable();
        v.setInt(grid==HomeGrid.WIDE ? R.id.lumi_row_8 : R.id.lumi_row_5,"setBackgroundResource",panelBg);
        if(!dock) {
            v.setViewVisibility(R.id.lumi_cards,apps.cards?View.VISIBLE:View.GONE);
            v.setViewVisibility(R.id.lumi_row_0,apps.cards?View.GONE:View.VISIBLE);
            v.setViewVisibility(R.id.lumi_row_1,apps.cards?View.GONE:View.VISIBLE);
            v.setInt(R.id.lumi_time,"setBackgroundResource",panelBg);
            v.setInt(R.id.lumi_date,"setBackgroundResource",panelBg);
            boolean light=r.isLightSurface();
            boolean sakura=r.material==IconRecipe.MAT_SAKURA;
            int primaryInk=sakura ? 0xFF28163E : (light ? 0xFF141B2B : 0xFFFFFFFF);
            int secondaryInk=sakura ? 0xFF5D3E7C : (light ? 0xFF475570 : 0xFFDEEDFF);
            boolean tintMonth=light || r.material==IconRecipe.MAT_GRAPHITE || r.material==IconRecipe.MAT_TINTED
                    || r.material==IconRecipe.MAT_NEON || r.logoMode==IconRecipe.LOGO_TINT;
            int accentInk=sakura ? 0xFFD9357B
                    : (r.material==IconRecipe.MAT_ANIME ? 0xFF7CE0FF
                    : (light ? StudioIcon.darkenAccent(st.color(3))
                    : (tintMonth ? StudioIcon.brightenAccent(st.color(3)) : 0xFFB8F3FF)));
            v.setTextColor(R.id.lumi_clock_hm,primaryInk);
            v.setTextColor(R.id.lumi_clock_day,primaryInk);
            v.setTextColor(R.id.lumi_clock_dow,secondaryInk);
            v.setTextColor(R.id.lumi_clock_month,accentInk);
            if(!preview && apps.cards) {
                link(c,v,R.id.lumi_time,apps.first(DEFAULTS[16],new HashSet<>()));
                link(c,v,R.id.lumi_date,apps.first(DEFAULTS[9],new HashSet<>()));
            }
        }
        // Keep RemoteViews Binder payload safely under Android's 1 MB IPC limit on real widgets (45 slots x 68px = ~830 KB)
        int iconPx = preview ? 128 : (grid == HomeGrid.WIDE ? 68 : 96);
        for(int i=grid.firstSlot(apps.cards,dock); i<grid.count;i++){
            int id=SLOTS[i];
            ComponentName cmp=apps.slots[i];
            ActivityInfo info=apps.allowed.get(cmp);
            v.setViewVisibility(id,info==null && !preview && grid==HomeGrid.WIDE ? View.INVISIBLE : View.VISIBLE);
            if(info==null) {
                v.setImageViewResource(id,grid==HomeGrid.WIDE ? R.drawable.lumi_add_wide : R.drawable.lumi_add);
                v.setContentDescription(id,L10n.tr("Выбрать приложение"));
            } else {
                v.setImageViewBitmap(id,icon(c,catalog,extCatalog,cmp,info,r,st,preview,iconPx));
                v.setContentDescription(id,info.loadLabel(c.getPackageManager()));
            }
            if(!preview) link(c,v,id,cmp);
        }
        return v;
    }

    private static void link(Context c,RemoteViews view,int id,ComponentName cmp) {
        Intent launch=cmp==null ? new Intent(c,PersonalizationActivity.class).setAction("kai.layout")
                : Intent.makeMainActivity(cmp);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        view.setOnClickPendingIntent(id,PendingIntent.getActivity(c,id,launch,
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
    }

    static ComponentName provider(Context c,HomeGrid grid,boolean dock) {
        Class<?> type=grid==HomeGrid.WIDE ? (dock?WideDock.class:Wide.class) : (dock?Dock.class:GlassHome.class);
        return new ComponentName(c,type);
    }

    static SharedPreferences configuration(Context c,HomeGrid grid,boolean dock) {
        return c.getSharedPreferences(grid.config(dock),Context.MODE_PRIVATE);
    }

    private static void update(Context c,HomeGrid grid,boolean dock,int[] ids) {
        if(ids.length==0) return;
        SharedPreferences prefs=configuration(c,grid,dock);
        IconPack pack=IconPack.byPackage(prefs.getString("pack",IconPack.LUMI.packageId));
        String extPkg=prefs.getString("ext_pack","");
        boolean legacyAuto=prefs.getBoolean("auto_style",true);
        IconRecipe fallback=IconRecipe.DEFAULT
                .withMaterial(pack==IconPack.AURORA ? IconRecipe.MAT_AURORA : IconRecipe.MAT_GLASS)
                .withScope(legacyAuto ? IconRecipe.SCOPE_SMART : IconRecipe.SCOPE_STOCK);
        IconRecipe recipe=IconRecipe.parse(prefs.getString("recipe",null),fallback);
        StudioStyle st=StudioStyle.read(prefs.getString("style_key",null));
        if(st==null) st=StudioStyle.DEFAULT;
        ExternalIconPack.Catalog ext=(extPkg!=null && !extPkg.isEmpty()) ? ExternalIconPack.load(c,extPkg) : null;
        RemoteViews widget=views(c,pack.openForWidget(c),ext,new Apps(c,prefs,grid),dock,false,recipe,st);
        AppWidgetManager.getInstance(c).updateAppWidget(ids,widget);
    }

    static void refresh(Context context,HomeGrid grid,boolean dock,int[] ids,java.util.function.Consumer<Boolean> done) {
        Context c=context.getApplicationContext();
        UPDATES.execute(()->{
            boolean ok=false;
            try { update(c,grid,dock,ids); ok=true; }
            catch(RuntimeException failure) { android.util.Log.w("GlassHome","Widget refresh failed",failure); }
            finally { done.accept(ok); }
        });
    }

    @Override public void onUpdate(Context c,AppWidgetManager manager,int[] ids) {
        if(ids==null || ids.length==0) return;
        PendingResult result=goAsync();
        HomeGrid grid=(this instanceof Wide || this instanceof WideDock) ? HomeGrid.WIDE : HomeGrid.STANDARD;
        refresh(c,grid,this instanceof Dock || this instanceof WideDock,ids,ok->{ if(result!=null) result.finish(); });
    }
}
