package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import java.util.UUID;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** A launcher can open the pack preview. External intents never select files or pin shortcuts. */
public final class PersonalizationActivity extends Activity {
    private static final int FONT = 1, IMAGE = 2, KBD_IMAGE = 3;
    private static final int INK = 0xfff3f6ff, MUTED = 0xffb5c3de, ACCENT = 0xffa7dfff;
    private static final String VIVO_THEME = "com.bbk.theme", VIVO_HOME = "com.bbk.launcher2";
    private final ArrayList<Integer> icons = new ArrayList<>();
    private IconPack pack;
    private IconPack.Catalog catalog;
    private java.util.List<ExternalIconPack.Info> extPacks = new ArrayList<>();
    private String extPackPkg = "";
    private ExternalIconPack.Catalog extCatalog;
    private boolean animePack;
    private int animeCategory;
    private IconRecipe recipe = IconRecipe.DEFAULT;
    private boolean shortcutMonogram;
    private boolean tuningOpen;
    private boolean shortcutOpen;
    private boolean launcherOpen;
    private boolean kbdTuningOpen;
    private TextView transfer;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    static final String EXTRA_PAGE = "studio_page";
    static final String EXTRA_ANIME_PACK = "studio_anime";
    static final int WALLPAPER = 0, ICONS = 1, LAYOUT = 2, KEYBOARD = 3, FONTS = 4;
    private static final String[] TAB_NAMES = {"Обои","Значки","Экран","Клава","Шрифты"};
    private final TextView[] tabs = new TextView[TAB_NAMES.length];
    private android.content.SharedPreferences prefs;
    private StudioStyle style, exportedStyle;
    private java.util.List<StudioStyle> favorites;
    private Uri savedImage;
    private boolean saving;
    private int finishMode, shape, pendingFont = -1;
    private LinearLayout body;
    private ScrollView scroll;
    private int page, selectedIcon;
    private ComponentName target;
    private String title = "";
    private EditText titleEditor;
    private Bitmap photo;
    private File draft;
    private Typeface sample;
    private boolean loading, changed;
    private boolean pendingIconCacheRefresh;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        AppTypography.warmUp(this);
        prefs = getSharedPreferences("desktop_studio",MODE_PRIVATE);
        style = StudioStyle.read(prefs.getString("last",null));
        if (style == null) style = StudioStyle.DEFAULT;
        favorites = StudioStyle.favorites(prefs.getString("favorites",""));
        finishMode = prefs.getInt("iconFinish",0);
        boolean legacyAuto = prefs.getBoolean("auto_style_icons", true);
        IconRecipe defaultRecipe = IconRecipe.DEFAULT.withScope(legacyAuto ? IconRecipe.SCOPE_SMART : IconRecipe.SCOPE_STOCK);
        recipe = IconRecipe.parse(prefs.getString("icon_recipe", null), defaultRecipe);
        shortcutMonogram = prefs.getBoolean("shortcut_monogram", false);
        shape = prefs.getInt("iconShape",0);
        page = getIntent().getAction() == null ? WALLPAPER : ICONS;
        String requested=getIntent().getStringExtra("studio_pack");
        pack=IconPack.byPackage(state!=null ? state.getString("pack") :
                requested!=null ? requested : prefs.getString("last_pack",IconPack.LUMI.packageId));
        extPackPkg = state != null ? state.getString("extPack", "") : prefs.getString("last_ext_pack", "");
        animePack = state != null ? state.getBoolean("animePack", false) : prefs.getBoolean("last_anime_pack", false);
        if (state == null && (AnimeChibiPack.PKG_CHIBI.equals(requested) || AnimeChibiPack.PKG_HEROES.equals(requested))) {
            animePack = true;
            extPackPkg = "";
            page = ICONS;
        }
        if ("kai.layout".equals(getIntent().getAction())) page=LAYOUT;
        if (state == null) {
            int reqPage = getIntent().getIntExtra(EXTRA_PAGE, -1);
            if (reqPage >= WALLPAPER && reqPage <= FONTS) page = reqPage;
            if (getIntent().getBooleanExtra(EXTRA_ANIME_PACK, false)) {
                animePack = true;
                extPackPkg = "";
                prefs.edit().putBoolean("last_anime_pack", true).putString("last_ext_pack", "").apply();
                if (page == LAYOUT && !recipe.isAnimeChibi()) {
                    recipe = IconRecipe.PRESETS[7].withScale(recipe.scale);
                    prefs.edit().putString("icon_recipe", recipe.key()).apply();
                }
            }
        }
        if (state != null) {
            page = state.getInt("page");
            target = state.getParcelable("target");
            title = state.getString("title", "");
            finishMode = state.getInt("finish");
            recipe = IconRecipe.parse(state.getString("recipe"), recipe);
            shortcutMonogram = state.getBoolean("monogram", shortcutMonogram);
            tuningOpen = state.getBoolean("tuningOpen", false);
            shortcutOpen = state.getBoolean("shortcutOpen", false);
            launcherOpen = state.getBoolean("launcherOpen", false);
            kbdTuningOpen = state.getBoolean("kbdTuningOpen", false);
            shape = state.getInt("shape");
            if (state.getBoolean("changed")) markChanged();
        }
        Draft kept = (Draft) getLastNonConfigurationInstance();
        if (kept != null) {
            photo = kept.photo;
            draft = kept.file;
            sample = kept.preview;
            pendingFont = kept.pendingFont;
        }
        String savedIcon = state != null ? state.getString("iconName") : null;
        extPacks = ExternalIconPack.discover(this);
        updateCatalog();
        if (savedIcon != null && extCatalog == null) {
            if (animePack) {
                for (int id : icons) if (savedIcon.equals(getResources().getResourceEntryName(id))) selectedIcon = id;
            } else {
                for (int id : icons) if (savedIcon.replace("lumi_","aurora_").equals(catalog.res.getResourceEntryName(id).replace("lumi_","aurora_"))) selectedIcon = id;
            }
        }
        draw();
    }

    private static final class Draft {
        Bitmap photo;
        File file;
        Typeface preview;
        int pendingFont;
    }

    @Override public Object onRetainNonConfigurationInstance() {
        Draft kept = new Draft();
        kept.photo = photo;
        kept.file = draft;
        kept.preview = sample;
        kept.pendingFont = pendingFont;
        draft = null;
        return kept;
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        rememberTitle();
        out.putInt("page", page);
        out.putString("pack",pack.packageId);
        out.putString("extPack",extPackPkg != null ? extPackPkg : "");
        out.putBoolean("animePack",animePack);
        out.putParcelable("target", target);
        out.putString("title", title);
        if (selectedIcon != 0 && extCatalog == null) {
            android.content.res.Resources rSave = animePack ? getResources() : catalog.res;
            out.putString("iconName", rSave.getResourceEntryName(selectedIcon));
        }
        out.putInt("finish",finishMode);
        out.putString("recipe",recipe.key());
        out.putBoolean("monogram",shortcutMonogram);
        out.putBoolean("tuningOpen",tuningOpen);
        out.putBoolean("shortcutOpen",shortcutOpen);
        out.putBoolean("launcherOpen",launcherOpen);
        out.putBoolean("kbdTuningOpen",kbdTuningOpen);
        out.putInt("shape",shape);
        out.putBoolean("changed", changed);
    }

    private void markChanged() {
        changed = true;
        setResult(RESULT_OK);
    }

    @Override protected void onDestroy() {
        discardDraft();
        super.onDestroy();
    }

    private void draw() {
        getWindow().setStatusBarColor(0xff151d35);
        getWindow().setNavigationBarColor(0xff080c16);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout root = stack();
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff151d35, 0xff080c16}));
        root.setPadding(dp(18), dp(6), dp(18), 0);
        LinearLayout header = row();
        TextView back = label("‹", 34, ACCENT, true);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Назад");
        back.setOnClickListener(v -> finish());
        header.addView(back, dp(44), dp(56));
        header.addView(label("Студия стиля", 21, INK, true), weight());
        root.addView(header);
        LinearLayout strip = row();
        strip.setBackground(surface(0xff0a1021,18));
        strip.setPadding(dp(4),dp(4),dp(4),dp(4));
        for (int i=0; i<tabs.length; i++) {
            final int index = i;
            TextView t = label(TAB_NAMES[i], 12, INK, true);
            t.setSingleLine(true);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(dp(44));
            t.setOnClickListener(v -> {
                if (page == index || loading) return;
                rememberTitle();
                page = index;
                render();
            });
            strip.addView(t, weight());
            tabs[i] = t;
        }
        root.addView(strip);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        body = stack();
        body.setPadding(0,0,0,dp(28));
        scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        setContentView(root);
        render();
    }

    private void rememberTitle() {
        if (titleEditor != null) title = titleEditor.getText().toString();
        titleEditor = null;
    }

    private void render() {
        rememberTitle();
        for (int i=0; i<tabs.length; i++) {
            tabs[i].setSelected(i == page);
            tabs[i].setBackground(i == page ? surface(0xff2a3d60,15) : null);
            tabs[i].setTextColor(i == page ? INK : MUTED);
        }
        body.removeAllViews();
        if (page == WALLPAPER) showWallpaper();
        else if (page == ICONS) showIcons();
        else if (page == LAYOUT) showLayout();
        else if (page == KEYBOARD) showKeyboard();
        else showFonts();
        scroll.scrollTo(0,0);
    }

    private void updateStyle(StudioStyle next) {
        style = next;
        prefs.edit().putString("last",style.key()).apply();
        refreshControls();
    }

    private void refreshControls() {
        int position = scroll.getScrollY();
        render();
        scroll.post(() -> scroll.scrollTo(0,position));
    }

    private void toggleFavorite() {
        if (!favorites.remove(style)) {
            if (favorites.size() >= StudioStyle.MAX_FAVORITES) {
                tell("Сохранено 8 вариантов. Выберите один и уберите из избранного.");
                return;
            }
            favorites.add(0,style);
        }
        java.util.List<String> values = new ArrayList<>();
        for (StudioStyle entry : favorites) values.add(entry.key());
        prefs.edit().putString("favorites",String.join(",",values)).apply();
        refreshControls();
    }

    private void showWallpaper() {
        LinearLayout paper = card();
        LinearLayout head = row();
        head.addView(label(style.title(),18,INK,true),weight());
        TextView star = label(favorites.contains(style) ? "★" : "☆",26,ACCENT,true);
        star.setTypeface(Typeface.DEFAULT);
        star.setContentDescription(favorites.contains(style) ? "Убрать из избранного" : "В избранное");
        star.setGravity(Gravity.CENTER);
        star.setOnClickListener(v -> toggleFavorite());
        head.addView(star,dp(46),dp(46));
        paper.addView(head);
        FrameLayout hero = new FrameLayout(this);
        hero.addView(new StudioPreview(this,style,dp(18)),MATCH_PARENT,MATCH_PARENT);
        TextView full = label("На весь экран  ↗",12,INK,true);
        full.setBackground(surface(0xa3091120,12));
        full.setPadding(dp(13),dp(9),dp(13),dp(9));
        FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT,Gravity.BOTTOM|Gravity.END);
        badge.setMargins(0,0,dp(10),dp(10));
        hero.addView(full,badge);
        hero.setContentDescription("Пример рабочего стола. Нажмите на обои, чтобы скрыть часы и значки.");
        hero.setOnClickListener(v -> StudioPreview.fullscreen(this,style,finishMode,shape,catalog,recipe));
        paper.addView(hero,MATCH_PARENT,dp(214));

        LinearLayout scenes = row();
        for (int i=0;i<StudioStyle.SCENES.length;i++) {
            StudioStyle next = style.scene(i);
            LinearLayout option = stack();
            option.setPadding(dp(3),dp(3),dp(3),dp(5));
            option.setBackground(surface(style.scene == i ? 0xff314461 : 0x00000000,13));
            option.addView(new StudioPreview(this,next,dp(10)),MATCH_PARENT,dp(48));
            TextView title = label(StudioStyle.SCENES[i],11,style.scene == i ? INK : MUTED,true);
            title.setGravity(Gravity.CENTER);
            add(option,title,4);
            option.setSelected(style.scene == i);
            option.setOnClickListener(v -> updateStyle(next));
            if (i != 0) scenes.addView(new View(this),dp(5),1);
            scenes.addView(option,weight());
        }
        add(paper,scenes,12);
        add(paper,palettes(),10);
        LinearLayout pair = row();
        pair.addView(action("Ещё вариант",false,() -> updateStyle(style.reshuffle())),weight());
        pair.addView(new View(this),dp(8),1);
        pair.addView(action("Сохранить PNG",false,() -> export(null,false)),weight());
        add(paper,pair,8);
        button(paper,"Установить обои   ↗",true,() -> export(null,true));
        note(paper,"Рисунок сохранится в галерее без часов и значков. Установку подтвердите в системе.");

        if (!favorites.isEmpty()) {
            LinearLayout saved = card();
            saved.addView(label("Избранное",17,INK,true));
            HorizontalScrollView rail = new HorizontalScrollView(this);
            rail.setHorizontalScrollBarEnabled(false);
            LinearLayout line = row();
            for (StudioStyle item : favorites) {
                StudioPreview tile = new StudioPreview(this,item,dp(14));
                tile.setContentDescription(item.title() + ", вариант " + item.seed);
                tile.setOnClickListener(v -> {
                    updateStyle(item);
                    scroll.post(() -> scroll.smoothScrollTo(0,0));
                });
                line.addView(tile,dp(76),dp(130));
                line.addView(new View(this),dp(9),1);
            }
            rail.addView(line);
            add(saved,rail,12);
        }
    }

    private LinearLayout palettes() {
        LinearLayout colors = row();
        for (int i=0;i<StudioStyle.NAMES.length;i++) {
            StudioStyle next = style.palette(i);
            FrameLayout box = new FrameLayout(this);
            View swatch = new View(this);
            GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{next.color(3),next.color(2),next.color(1)});
            fill.setShape(GradientDrawable.OVAL);
            if (style.palette == i) fill.setStroke(dp(2),INK);
            swatch.setBackground(fill);
            box.addView(swatch,new FrameLayout.LayoutParams(dp(35),dp(35),Gravity.CENTER));
            box.setContentDescription(StudioStyle.NAMES[i]);
            box.setSelected(style.palette == i);
            box.setOnClickListener(v -> updateStyle(next));
            colors.addView(box,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        return colors;
    }

    private void export(Bitmap icon, boolean apply) {
        if (saving) { tell("Сохраняю изображение…"); return; }
        if (apply && style.equals(exportedStyle) && savedImage != null) {
            try (android.os.ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(savedImage,"r")) {
                if (fd != null) {
                    StudioMedia.previewWallpaper(this,savedImage);
                    return;
                }
            } catch (Exception ignored) { /* Deleted since last export. */ }
        }
        StudioStyle requested = style;
        saving = true;
        StudioMedia.export(this,requested,icon,uri -> {
            saving = false;
            if (uri == null) { tell("Не удалось сохранить PNG. Проверьте свободное место."); return; }
            if (icon == null) {
                exportedStyle = requested;
                savedImage = uri;
            }
            if (apply && hasWindowFocus() && page == WALLPAPER && requested.equals(style)) {
                StudioMedia.previewWallpaper(this,uri);
            } else tell("PNG сохранён в Pictures/KaiAssist");
        });
    }

    private void selectIcon(int id) {
        selectedIcon = id;
        photo = null;
        shortcutOpen = true;
        if (finishMode == 3) {
            finishMode = 0;
            prefs.edit().putInt("iconFinish",0).apply();
        }
        if (target == null) chooseApp();
        else {
            render();
            scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void allIcons(boolean canPin) {
        final boolean dispAnime = animePack;
        final ExternalIconPack.Catalog extDisp = dispAnime ? null : extCatalog;
        final IconPack.Catalog displayed = catalog;
        final android.content.res.Resources dispRes = dispAnime ? getResources() : (extDisp != null ? extDisp.res : displayed.res);
        final java.util.List<Integer> dispIds = dispAnime ? AnimeChibiPack.idList() : (extDisp != null ? extDisp.ids : displayed.ids);
        final java.util.Map<Integer, String> dispLabels = dispAnime ? AnimeChibiPack.labelMap() : (extDisp != null ? extDisp.labels : displayed.labels);
        final java.util.Map<Integer, String> dispTerms = dispAnime ? AnimeChibiPack.termMap() : (extDisp != null ? extDisp.terms : displayed.terms);
        final String dispName = activePackName();
        android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.getWindow().setBackgroundDrawable(surface(0xff141e30,23));
        LinearLayout sheet = stack();
        sheet.setPadding(dp(13),dp(13),dp(13),dp(13));
        LinearLayout header = row();
        header.addView(label(dispName+" · " + icons.size(),18,INK,true),weight());
        TextView close = action("Готово",false,dialog::dismiss);
        header.addView(close);
        sheet.addView(header);
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Значок или приложение");
        search.setHintTextColor(MUTED);
        search.setTextColor(INK);
        search.setTextSize(15);
        sheet.addView(search);
        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(64));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        ArrayList<Integer> visible = new ArrayList<>(icons);
        BaseAdapter adapter = new BaseAdapter() {
            public int getCount() { return visible.size(); }
            public Integer getItem(int position) { return visible.get(position); }
            public long getItemId(int position) { return getItem(position); }
            public View getView(int i,View recycled,ViewGroup parent) {
                ImageView image = recycled == null ? new ImageView(PersonalizationActivity.this) : (ImageView)recycled;
                int id = getItem(i);
                image.setLayoutParams(new AbsListView.LayoutParams(MATCH_PARENT,dp(71)));
                image.setPadding(dp(6),dp(6),dp(6),dp(6));
                try { image.setImageDrawable(dispRes.getDrawable(id,null)); } catch (Throwable ignored) {}
                image.setContentDescription(dispName+" · " + dispLabels.get(id));
                return image;
            }
        };
        grid.setAdapter(adapter);
        TextView empty = label("Ничего не найдено",14,MUTED,false);
        sheet.addView(empty);
        grid.setEmptyView(empty);
        grid.setOnItemClickListener((parent,view,position,id) -> {
            if (canPin) {
                int icon = visible.get(position);
                dialog.dismiss();
                if (dispAnime) {
                    selectIcon(icon);
                } else {
                    int slot = dispIds.indexOf(icon);
                    if (slot >= 0 && slot < icons.size()) selectIcon(icons.get(slot));
                    else tell("Откройте набор снова");
                }
            } else tell(iconName(visible.get(position)));
        });
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c) {}
            public void afterTextChanged(android.text.Editable s) {}
            public void onTextChanged(CharSequence s,int a,int b,int c) {
                String q = s.toString().trim().toLowerCase(java.util.Locale.ROOT);
                visible.clear();
                for (int id : dispIds) {
                    String term = dispTerms.get(id);
                    if (term != null && term.contains(q)) visible.add(id);
                }
                adapter.notifyDataSetChanged();
                grid.setSelection(0);
            }
        });
        sheet.addView(grid,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        int width = Math.min(getResources().getDisplayMetrics().widthPixels-dp(24),dp(480));
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.setContentView(sheet);
        L10n.show(dialog);
        dialog.getWindow().setLayout(width,Math.round(getResources().getDisplayMetrics().heightPixels*.8f));
    }

    private String activePackName() {
        if (animePack) return AnimeChibiPack.PACK_NAME;
        return extCatalog != null ? extCatalog.label : pack.name;
    }

    private String iconName(int id) {
        if (animePack) return AnimeChibiPack.PACK_NAME + " · " + AnimeChibiPack.labelOf(id);
        String lbl = extCatalog != null ? extCatalog.labels.get(id) : catalog.labels.get(id);
        return activePackName() + " · " + (lbl != null ? lbl : "");
    }

    private Drawable loadTargetDrawable() {
        if (target == null) return null;
        try {
            return getPackageManager().getActivityIcon(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void updateRecipe(IconRecipe next) {
        if (next == null) return;
        recipe = next;
        prefs.edit().putString("icon_recipe", recipe.key()).apply();
        refreshControls();
    }

    private Bitmap currentTile(int size) {
        String labelText = titleEditor != null ? titleEditor.getText().toString() : title;
        if (animePack && photo == null && selectedIcon != 0) {
            Drawable chibiDr = getDrawable(selectedIcon);
            if (finishMode == 0 && chibiDr != null) {
                IconRecipe ar = recipe.isAnimeChibi() ? recipe.withShape(shape) : IconRecipe.PRESETS[7].withShape(shape);
                return StudioIcon.renderAnimeCharacter(this, chibiDr, style, ar, size);
            }
            if (finishMode == 1 && chibiDr != null) {
                return StudioIcon.renderAnimeCharacter(this, chibiDr, style, IconRecipe.PRESETS[8].withShape(shape), size);
            }
            if (finishMode == 2 && chibiDr != null) {
                return StudioIcon.renderRecipe(this, chibiDr, labelText, style,
                        recipe.withMaterial(IconRecipe.MAT_GRAPHITE).withShape(shape), size);
            }
            return StudioIcon.make(this, catalog.res, catalog.pkg, 0, null, labelText, style, 3, shape, size);
        }
        if (extCatalog != null && photo == null && selectedIcon != 0) {
            Drawable extDr = extCatalog.loadDrawable(selectedIcon);
            if (finishMode == 0 && extDr != null) {
                return StudioIcon.renderExternalDrawable(extDr, shape, size);
            }
            if (finishMode == 1 && extDr != null) {
                return StudioIcon.renderRecipe(this, extDr, labelText, style, recipe.withShape(shape), size);
            }
            if (finishMode == 2 && extDr != null) {
                return StudioIcon.renderRecipe(this, extDr, labelText, style,
                        recipe.withMaterial(IconRecipe.MAT_GRAPHITE).withShape(shape), size);
            }
            return StudioIcon.make(this, catalog.res, catalog.pkg, 0, null, labelText, style, 3, shape, size);
        }
        if (photo == null && selectedIcon == 0 && target != null) {
            if (shortcutMonogram) {
                return StudioIcon.make(this, catalog.res, catalog.pkg, 0, null, labelText, style, 3, shape, size);
            }
            IconRecipe shapedRecipe = recipe.withShape(shape);
            if (shapedRecipe.isAnimeChibi()) {
                int chibiId = shapedRecipe.scope == IconRecipe.SCOPE_SMART ? 0 : AnimeChibiPack.match(target);
                if (chibiId != 0) {
                    Drawable chibiDr = getDrawable(chibiId);
                    if (chibiDr != null) return StudioIcon.renderAnimeCharacter(this, chibiDr, style, shapedRecipe, size);
                }
                Drawable stock = loadTargetDrawable();
                int peekId = AnimeChibiPack.peekDrawableId(target.getPackageName(), shapedRecipe.material == IconRecipe.MAT_SAKURA);
                Drawable peekDr = getDrawable(peekId);
                return StudioIcon.renderAnimeWithPeekMascot(this, stock, peekDr, style, shapedRecipe, size);
            }
            Drawable stock = loadTargetDrawable();
            if (stock != null) {
                return StudioIcon.renderRecipe(this, stock, labelText, style, shapedRecipe, size);
            }
        }
        return StudioIcon.make(this,catalog.res,catalog.pkg,selectedIcon,photo,labelText,
                style,finishMode,shape,size);
    }

    private LinearLayout options(String[] items,int selected,java.util.function.IntConsumer listener) {
        LinearLayout strip = row();
        for (int i=0;i<items.length;i++) {
            int value = i;
            TextView t = action(items[i],selected == i,() -> listener.accept(value));
            t.setPadding(dp(3),dp(6),dp(3),dp(6));
            t.setTextSize(12);
            t.setSelected(selected == i);
            if (i>0) strip.addView(new View(this),dp(5),1);
            strip.addView(t,weight());
        }
        return strip;
    }

    private void shortcutOptions(LinearLayout editor,ImageView preview) {
        preview.setImageBitmap(currentTile(256));
        EditText field = titleEditor;
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (field == titleEditor && (finishMode == 3 || (photo == null && selectedIcon == 0 && shortcutMonogram))) {
                    preview.setImageBitmap(currentTile(192));
                }
            }
        });
        if (photo == null && selectedIcon != 0) {
            add(editor,options(StudioIcon.FINISHES,finishMode,value -> {
                finishMode = value;
                prefs.edit().putInt("iconFinish",value).apply();
                refreshControls();
            }),12);
        } else if (photo == null && target != null) {
            int row1Sel = (!shortcutMonogram && recipe.material < 3) ? recipe.material : -1;
            add(editor,options(new String[]{"Стекло","Кристалл","Неон"},row1Sel,value -> {
                shortcutMonogram = false;
                prefs.edit().putBoolean("shortcut_monogram",false).apply();
                updateRecipe(recipe.withMaterial(value));
            }),12);
            int row2Sel = shortcutMonogram ? 3
                    : (recipe.material == IconRecipe.MAT_AURORA ? 0
                    : (recipe.material == IconRecipe.MAT_GRAPHITE || recipe.material == IconRecipe.MAT_TINTED ? 1
                    : (recipe.material == IconRecipe.MAT_CERAMIC ? 2 : -1)));
            add(editor,options(new String[]{"Аврора","Графит","Керамика","Буква"},row2Sel,value -> {
                if (value == 3) {
                    shortcutMonogram = true;
                    prefs.edit().putBoolean("shortcut_monogram",true).apply();
                    refreshControls();
                } else {
                    shortcutMonogram = false;
                    prefs.edit().putBoolean("shortcut_monogram",false).apply();
                    int mat = value == 0 ? IconRecipe.MAT_AURORA
                            : (value == 1 ? IconRecipe.MAT_GRAPHITE : IconRecipe.MAT_CERAMIC);
                    updateRecipe(recipe.withMaterial(mat));
                }
            }),6);
            int row3Sel = (!shortcutMonogram && recipe.material >= IconRecipe.MAT_ULTRA)
                    ? (recipe.material - IconRecipe.MAT_ULTRA) : -1;
            add(editor,options(new String[]{"Ультра S","Аниме","Сакура"},row3Sel,value -> {
                shortcutMonogram = false;
                prefs.edit().putBoolean("shortcut_monogram",false).apply();
                int mat = IconRecipe.MAT_ULTRA + value;
                if (mat == IconRecipe.MAT_ULTRA) {
                    shape = IconRecipe.SHAPE_ULTRA;
                    prefs.edit().putInt("iconShape", shape).apply();
                } else if (mat == IconRecipe.MAT_ANIME || mat == IconRecipe.MAT_SAKURA) {
                    shape = IconRecipe.SHAPE_CIRCLE;
                    prefs.edit().putInt("iconShape", shape).apply();
                }
                updateRecipe(recipe.withMaterial(mat));
            }),6);
            if (!shortcutMonogram) {
                add(editor,options(IconRecipe.LOGO_NAMES,recipe.logoMode,value ->
                        updateRecipe(recipe.withLogoMode(value))),6);
            }
        }
        int curShapeUi = new IconRecipe(0, shape, 0, 1, 1, 0).shapeToUiIndex();
        add(editor,options(IconRecipe.SHAPE_NAMES, curShapeUi, value -> {
            shape = IconRecipe.shapeFromUiIndex(value);
            prefs.edit().putInt("iconShape", shape).apply();
            refreshControls();
        }),8);
        if (photo == null && ((selectedIcon != 0 && finishMode != 0)
                || (selectedIcon == 0 && (shortcutMonogram || recipe.logoMode == IconRecipe.LOGO_TINT || recipe.material == IconRecipe.MAT_TINTED)))) {
            add(editor,palettes(),6);
        }
        if (photo != null) {
            button(editor,"Вернуть значок или букву",false,() -> {
                photo = null;
                selectedIcon = match(target);
                refreshControls();
            });
        }
        button(editor,"Добавить на рабочий стол",true,this::pin);
        button(editor,"Сохранить значок в PNG",false,() -> export(currentTile(512),false));
        note(editor,"Новый ярлык появится рядом с исходным. Палитра общая с обоями. Набор в системе останется прежним.");
    }

    private void updateCatalog() {
        int position = selectedIcon == 0 ? -1 : icons.indexOf(selectedIcon);
        catalog = pack.open(this);
        if (animePack) {
            extCatalog = null;
            icons.clear();
            icons.addAll(AnimeChibiPack.filterIds(animeCategory));
            selectedIcon = position >= 0 && position < icons.size() ? icons.get(position) : 0;
            return;
        }
        extCatalog = (extPackPkg != null && !extPackPkg.isEmpty())
                ? ExternalIconPack.load(this, extPackPkg) : null;
        if (extCatalog == null && extPackPkg != null && !extPackPkg.isEmpty()) {
            extPackPkg = "";
            prefs.edit().putString("last_ext_pack", "").apply();
        }
        icons.clear();
        icons.addAll(extCatalog != null ? extCatalog.ids : catalog.ids);
        selectedIcon = position >= 0 && position < icons.size() ? icons.get(position) : 0;
    }

    private final Runnable packState = new Runnable() {
        @Override public void run() {
            if (isFinishing() || isDestroyed()) return;
            int value = pack.progress();
            if (value >= 0) {
                if (transfer != null) transfer.setText(pack.name+"  ·  " + value + " %");
                handler.postDelayed(this,180);
                return;
            }
            updateCatalog();
            if ((page == ICONS || page == LAYOUT || page == KEYBOARD) && !loading) refreshControls();
        }
    };

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(packState);
        extPacks = ExternalIconPack.discover(this);
        pack.start(this,false);
        if (pendingIconCacheRefresh) {
            pendingIconCacheRefresh = false;
            refreshOriginOsIconPackCache(false);
        }
        if (pack.progress() >= 0 || page == ICONS || page == LAYOUT || page == KEYBOARD || pack.ready(this) || pack.installed(this)) {
            packState.run();
        }
    }

    private boolean lastKbdEnabled, lastKbdSelected;

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && page == KEYBOARD && !loading) {
            boolean en = KaiKeyboardPrefs.isEnabled(this);
            boolean sel = KaiKeyboardPrefs.isSelected(this);
            if (en != lastKbdEnabled || sel != lastKbdSelected) {
                lastKbdEnabled = en;
                lastKbdSelected = sel;
                refreshControls();
            }
        }
    }

    @Override protected void onPause() {
        handler.removeCallbacks(packState);
        super.onPause();
    }

    private void packPanel(LinearLayout card, boolean vivo) {
        boolean installed = pack.installed(this);
        boolean ready = pack.ready(this);
        transfer = null;
        if (pack.progress() >= 0) {
            transfer = label("Загрузка "+pack.name+"…",14,ACCENT,true);
            transfer.setGravity(Gravity.CENTER);
            transfer.setMinHeight(dp(48));
            add(card,transfer,10);
            return;
        }
        if (!installed && !ready) {
            String error = pack.error();
            note(card,error == null ? (pack==IconPack.LUMI ? "8 стеклянных значков доступны сразу. В полном наборе 160." : "22 значка доступны офлайн. В полном наборе 160.") : error);
            button(card,(error == null ? "Скачать "+pack.name : "Повторить") + "  ·  "+pack.sizeLabel,true,() -> {
                pack.start(this,true);
                render();
                handler.removeCallbacks(packState);
                packState.run();
            });
        }
        if (ready && !installed) {
            note(card,catalog.full() ? "Все значки доступны для ярлыков. Чтобы выбрать весь набор в лаунчере, установите его отдельно."
                    : "Набор скачан. Для просмотра на этой прошивке установите его через Android.");
            button(card,"Установить "+pack.name,true,this::installPack);
        }
        if (installed) {
            note(card,vivo ? "В настройках значков откройте «Стиль» и выберите "+pack.name+"."
                    : pack.name+" установлен. Выберите его в настройках лаунчера.");
        }
        if (catalog.full()) {
            TextView credits = label("О наборе и лицензиях",12,ACCENT,true);
            credits.setGravity(Gravity.CENTER);
            credits.setMinHeight(dp(42));
            credits.setOnClickListener(v -> {
                StringBuilder info = new StringBuilder(pack.name+" · KaiStudio\nРендеринг поверхностей — Vulkan. Для 116 знаков использованы контуры Lucide.\n\n");
                try (BufferedReader in = new BufferedReader(new InputStreamReader(
                        catalog.res.getAssets().open("Lucide-LICENSE.txt"), java.nio.charset.StandardCharsets.UTF_8))) {
                    for (String line; (line=in.readLine())!=null;) info.append(line).append('\n');
                } catch (IOException ignored) { info.append("https://lucide.dev/license"); }
                L10n.attachDialog(new android.app.AlertDialog.Builder(this).setTitle(pack.name).setMessage(info)
                        .setPositiveButton("Закрыть",null).show());
            });
            add(card,credits,2);
        }
        if (vivo) button(card,"Значки OriginOS   ↗",installed,() -> open(
                new Intent("com.bbk.launcher2.action.ICON_SETTINGS_ACTIVITY").setPackage(VIVO_HOME)));
        if (ready || (installed && pack.local(this).isFile())) {
            TextView clear = label(installed ? "Удалить копию установщика" : "Удалить скачанный набор",13,MUTED,true);
            clear.setGravity(Gravity.CENTER);
            clear.setMinHeight(dp(44));
            clear.setOnClickListener(v -> L10n.attachDialog(new android.app.AlertDialog.Builder(this)
                    .setTitle(installed ? "Освободить "+pack.sizeLabel+"?" : "Удалить "+pack.name+" из KaiAssist?")
                    .setMessage(installed ? "Установленный набор останется на телефоне." :
                            "Останутся только встроенные значки. Набор можно скачать снова.")
                    .setNegativeButton("Отмена",null)
                    .setPositiveButton("Удалить",(dialog,which) -> {
                        if (!pack.forget(this)) tell("Не удалось удалить копию");
                        updateCatalog();
                        render();
                    }).show()));
            add(card,clear,2);
        }
    }

    private void installPack() {
        if (!pack.ready(this)) return;
        if (!getPackageManager().canRequestPackageInstalls()) {
            L10n.attachDialog(new android.app.AlertDialog.Builder(this)
                    .setTitle("Установка через Android")
                    .setMessage("Разрешите установку из KaiAssist, вернитесь и нажмите «Установить "+pack.name+"». Для отдельных ярлыков установка не нужна.")
                    .setPositiveButton("Настройки",(dialog,which) -> open(new Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName()))))
                    .setNegativeButton("Отмена",null).show());
            return;
        }
        open(new Intent(Intent.ACTION_VIEW).setDataAndType(pack.uri(),"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private void chooseExternalPack() {
        if (extPacks.isEmpty()) {
            tell("Сторонние наборы значков на телефоне не найдены");
            return;
        }
        String[] labels = new String[extPacks.size()];
        for (int i = 0; i < extPacks.size(); i++) labels[i] = extPacks.get(i).label;
        L10n.attachDialog(new android.app.AlertDialog.Builder(this)
                .setTitle("Установленные наборы")
                .setItems(labels, (d, which) -> {
                    ExternalIconPack.Info picked = extPacks.get(which);
                    animePack = false;
                    extPackPkg = picked.pkg;
                    prefs.edit().putBoolean("last_anime_pack", false).putString("last_ext_pack", extPackPkg).apply();
                    selectedIcon = 0;
                    updateCatalog();
                    if (target != null && photo == null) selectedIcon = match(target);
                    render();
                })
                .setNegativeButton("Отмена", null)
                .show());
    }

    private void packSelector(LinearLayout card) {
        boolean hasExt = !extPacks.isEmpty();
        String[] choices = hasExt
                ? new String[]{"Lumi Glass", "Aurora 160", "Аниме", "Сторонний"}
                : new String[]{"Lumi Glass", "Aurora 160", "Аниме"};
        int sel = animePack ? 2 : (extCatalog != null ? 3 : (pack == IconPack.LUMI ? 0 : 1));
        card.addView(options(choices, sel, index -> {
            if (index == 2) {
                if (animePack && (page != LAYOUT || recipe.isAnimeChibi())) return;
                handler.removeCallbacks(packState);
                animePack = true;
                extPackPkg = "";
                prefs.edit().putBoolean("last_anime_pack", true).putString("last_ext_pack", "").apply();
                if (page == LAYOUT && !recipe.isAnimeChibi()) {
                    recipe = IconRecipe.PRESETS[7].withScale(recipe.scale);
                    prefs.edit().putString("icon_recipe", recipe.key()).apply();
                }
                selectedIcon = 0;
                updateCatalog();
                if (target != null && photo == null) selectedIcon = match(target);
                render();
                return;
            }
            if (index == 3) {
                if (extPacks.size() == 1 && extCatalog == null) {
                    animePack = false;
                    extPackPkg = extPacks.get(0).pkg;
                    prefs.edit().putBoolean("last_anime_pack", false).putString("last_ext_pack", extPackPkg).apply();
                    selectedIcon = 0;
                    updateCatalog();
                    if (target != null && photo == null) selectedIcon = match(target);
                    render();
                } else {
                    chooseExternalPack();
                }
                return;
            }
            IconPack next = index == 0 ? IconPack.LUMI : IconPack.AURORA;
            if (next == pack && !animePack && extCatalog == null) return;
            handler.removeCallbacks(packState);
            boolean wasAnime = animePack;
            animePack = false;
            extPackPkg = "";
            prefs.edit().putBoolean("last_anime_pack", false).putString("last_ext_pack", "").apply();
            pack = next;
            prefs.edit().putString("last_pack", pack.packageId).apply();
            if (page == LAYOUT && (wasAnime || recipe.isAnimeChibi())) {
                recipe = (next == IconPack.AURORA ? IconRecipe.PRESETS[4] : IconRecipe.PRESETS[0]).withScale(recipe.scale);
                prefs.edit().putString("icon_recipe", recipe.key()).apply();
            }
            pack.start(this, false);
            selectedIcon = 0;
            updateCatalog();
            if (target != null && photo == null) selectedIcon = match(target);
            render();
            if (pack.progress() >= 0) handler.post(packState);
        }));
        if (!animePack && extCatalog != null && extPacks.size() > 1) {
            button(card, "Набор: " + extCatalog.label + "   ▾", false, this::chooseExternalPack);
        }
    }

    private void showIcons() {
        boolean vivo = RomProfile.isOriginOs(this);
        ShortcutManager manager = getSystemService(ShortcutManager.class);
        boolean supported = false;
        try { supported = manager != null && manager.isRequestPinShortcutSupported(); }
        catch (RuntimeException ignored) {}
        LinearLayout set = card();
        packSelector(set);
        LinearLayout top = row();
        top.addView(label(animePack ? "Аниме-герои" : (extCatalog != null ? extCatalog.label : (pack==IconPack.LUMI ? "Прозрачные" : "Цветные")), 17, INK, true),weight());
        boolean canPin = supported;
        TextView all = label("Все " + icons.size() + "   ›",14,ACCENT,true);
        all.setGravity(Gravity.CENTER);
        all.setOnClickListener(v -> allIcons(canPin));
        top.addView(all,dp(82),dp(46));
        set.addView(top);
        if (animePack) {
            add(set, options(AnimeChibiPack.CAT_NAMES, animeCategory, cat -> {
                animeCategory = cat;
                updateCatalog();
                refreshControls();
            }), 4);
        }
        HorizontalScrollView rail = new HorizontalScrollView(this);
        rail.setHorizontalScrollBarEnabled(false);
        LinearLayout grid = row();
        android.content.res.Resources previewRes = animePack ? getResources() : (extCatalog != null ? extCatalog.res : catalog.res);
        int cell = Math.min(dp(72), (getResources().getDisplayMetrics().widthPixels - dp(72))/(icons.size()==8?4:5));
        int railCap = animePack ? Math.min(36, icons.size()) : Math.min(16, icons.size());
        for (int i=0; i<railCap; i+=2) {
            LinearLayout col = stack();
            for (int j=i; j<Math.min(i+2,icons.size()); j++) {
                int id = icons.get(j);
                ImageView tile = new ImageView(this);
                try { tile.setImageDrawable(previewRes.getDrawable(id,null)); } catch (Throwable ignored) {}
                tile.setPadding(dp(5),dp(5),dp(5),dp(5));
                tile.setContentDescription(iconName(id));
                tile.setBackground(selectedIcon == id && photo == null ? surface(0x607edbff,16) : null);
                if (supported) tile.setOnClickListener(v -> selectIcon(id));
                col.addView(tile,cell,cell);
            }
            grid.addView(col);
        }
        rail.addView(grid);
        add(set,rail,3);
        if (animePack) {
            boolean chibiReady = AnimeChibiPack.isNativePackInstalled(this, AnimeChibiPack.PKG_CHIBI);
            boolean heroesReady = AnimeChibiPack.isNativePackInstalled(this, AnimeChibiPack.PKG_HEROES);
            boolean anyReady = chibiReady || heroesReady;
            if (vivo) {
                note(set, anyReady
                        ? "Набор установлен! Нажмите «Значки OriginOS» → «Стиль» и выберите «Аниме Чиби» или «Аниме Меха и Пираты» — поменяются все иконки рабочего стола."
                        : "Чтобы применить аниме-значки ко всему рабочему столу OriginOS, установите встроенный офлайн-набор ниже (1 МБ), затем выберите его в «Значках OriginOS → Стиль».");
                button(set, "Значки OriginOS   ↗", anyReady, () -> open(
                        new Intent("com.bbk.launcher2.action.ICON_SETTINGS_ACTIVITY").setPackage(VIVO_HOME)));
                if (anyReady) {
                    button(set, "Сбросить кэш иконок (если белые круги)", false,
                            () -> refreshOriginOsIconPackCache(true));
                }
            } else {
                note(set, "Установите встроенный офлайн-набор ниже и выберите его в настройках значков вашего лаунчера.");
            }
            LinearLayout installPair = row();
            installPair.addView(action(chibiReady ? "✓ Аниме Чиби" : "Установить Чиби", !chibiReady,
                    () -> installNativeAnimePack(false)), weight());
            installPair.addView(new View(this), dp(8), 1);
            installPair.addView(action(heroesReady ? "✓ Меха и Пираты" : "Меха и Пираты", !heroesReady && chibiReady,
                    () -> installNativeAnimePack(true)), weight());
            add(set, installPair, 8);
            button(set, "Виджет экрана с аниме-значками   ›", false, () -> {
                recipe = IconRecipe.PRESETS[7].withScale(recipe.scale);
                prefs.edit().putString("icon_recipe", recipe.key()).apply();
                page = LAYOUT;
                render();
            });
        } else if (extCatalog == null) {
            packPanel(set,vivo);
        } else {
            note(set, "Локальный набор значков на телефоне. Недостающие значки оформляются автоматически.");
        }
        LinearLayout editor = card();
        boolean showEditorBody = shortcutOpen || target != null;
        LinearLayout editorHead = row();
        editorHead.setGravity(Gravity.CENTER_VERTICAL);
        editorHead.addView(label("Свой ярлык",17,INK,true),weight());
        TextView edToggle = label(showEditorBody ? "Свернуть ▴" : "Открыть ▾",13,ACCENT,true);
        editorHead.addView(edToggle);
        editorHead.setOnClickListener(v -> {
            shortcutOpen = !showEditorBody;
            if (!shortcutOpen && target != null) {
                target = null;
            }
            refreshControls();
        });
        editor.addView(editorHead);
        if (!showEditorBody) {
            return;
        }
        if (!supported) {
            note(editor,"Этот рабочий стол не принимает отдельные ярлыки от приложений.");
            return;
        }
        if (target == null) {
            note(editor,"Возьмите значок из набора, свою картинку или первую букву названия. Выберите цвет и форму.");
            button(editor,"Выбрать приложение",false,this::chooseApp);
            return;
        }
        LinearLayout nameRow = row();
        FrameLayout previewStage = new FrameLayout(this);
        previewStage.addView(new StudioPreview(this, style, dp(16)), MATCH_PARENT, MATCH_PARENT);
        ImageView preview = new ImageView(this);
        FrameLayout.LayoutParams pvLp = new FrameLayout.LayoutParams(dp(50), dp(50), Gravity.CENTER);
        previewStage.addView(preview, pvLp);
        nameRow.addView(previewStage, dp(64), dp(64));
        titleEditor = new EditText(this);
        titleEditor.setSingleLine();
        titleEditor.setTextColor(INK);
        titleEditor.setHintTextColor(MUTED);
        titleEditor.setHint("Название ярлыка");
        titleEditor.setTextSize(15);
        titleEditor.setTypeface(AppTypography.medium());
        titleEditor.setFilters(new InputFilter[]{new InputFilter.LengthFilter(36)});
        titleEditor.setText(title);
        titleEditor.setPaddingRelative(dp(12),dp(8),dp(5),dp(10));
        nameRow.addView(titleEditor,weight());
        add(editor,nameRow,14);
        note(editor, target.getPackageName());
        LinearLayout actions = row();
        actions.addView(action("Сменить",false,this::chooseApp),weight());
        actions.addView(new View(this),dp(8),1);
        actions.addView(action("Из галереи",false,() -> pick(IMAGE)),weight());
        add(editor,actions,12);
        shortcutOptions(editor,preview);
    }

    private void chooseApp() {
        FirmwareGuide.pickLauncherActivity(this, component -> {
            try {
                ActivityInfo info = getPackageManager().getActivityInfo(component,0);
                rememberTitle();
                title = info.loadLabel(getPackageManager()).toString();
                if (photo == null && (selectedIcon == 0 || (target != null && selectedIcon == match(target)))) {
                    selectedIcon = match(component);
                }
                target = component;
                render();
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            } catch (Exception ex) { tell("Приложение недоступно"); }
        });
    }

    private int match(ComponentName component) {
        if (animePack) return AnimeChibiPack.match(component);
        return extCatalog != null ? extCatalog.match(component) : catalog.match(component);
    }

    private void pin() {
        String name = titleEditor.getText().toString().trim();
        if (name.isEmpty()) { titleEditor.setError("Введите название"); return; }
        try {
            ActivityInfo info = getPackageManager().getActivityInfo(target,0);
            if (!info.exported || !info.enabled) { tell("Приложение недоступно"); return; }
            Icon icon = Icon.createWithBitmap(currentTile(256));
            ShortcutInfo item = new ShortcutInfo.Builder(this,"aurora-" + UUID.randomUUID())
                    .setShortLabel(name).setIcon(icon)
                    .setIntent(Intent.makeMainActivity(target)).build();
            if (!getSystemService(ShortcutManager.class).requestPinShortcut(item,null)) {
                tell("Рабочий стол отклонил запрос");
            }
        } catch (Exception ex) { tell("Не удалось запросить ярлык. Проверьте разрешение на создание ярлыков."); }
    }

    private HomeGrid selectedGrid() {
        String layout=null;
        boolean origin=RomProfile.isOriginOs(this);
        if(origin) {
            try { layout=Settings.System.getString(getContentResolver(),"current_desktop_layout"); }
            catch (RuntimeException unavailable) { /* Launcher settings can be private. */ }
        }
        return HomeGrid.preferred(prefs.getString("lumi_grid",null),origin,
                android.os.Build.DEVICE,android.os.Build.MODEL,layout);
    }

    private android.content.SharedPreferences layoutDraft(HomeGrid grid) {
        return getSharedPreferences(grid.draft(),MODE_PRIVATE);
    }

    private void showLayout() {
        LinearLayout pageCard=card();
        packSelector(pageCard);
        HomeGrid grid=selectedGrid();
        add(pageCard,options(new String[]{HomeGrid.STANDARD.size(false),HomeGrid.WIDE.size(false)},
                grid==HomeGrid.WIDE ? 1:0,index->{
                    HomeGrid next=index==1?HomeGrid.WIDE:HomeGrid.STANDARD;
                    if(next==grid) return;
                    prefs.edit().putString("lumi_grid",next.name()).apply();
                    render();
                }),8);
        android.content.SharedPreferences draft=layoutDraft(grid);
        GlassHome.Apps apps=new GlassHome.Apps(this,draft,grid);
        FrameLayout screen=new FrameLayout(this);
        screen.addView(new StudioPreview(this,style,dp(22)),MATCH_PARENT,MATCH_PARENT);
        View layout=GlassHome.views(this,catalog,extCatalog,apps,false,true,recipe,style).apply(this,screen);
        for(int i=0;i<grid.count;i++) {
            int slot=i;
            layout.findViewById(GlassHome.SLOTS[i]).setOnClickListener(v ->
                    FirmwareGuide.pickLauncherActivity(this,component->{
                        draft.edit().putString("slot"+slot,component.flattenToString()).apply();
                        refreshControls();
                    }));
        }
        FrameLayout.LayoutParams inner=new FrameLayout.LayoutParams(MATCH_PARENT,MATCH_PARENT);
        inner.setMargins(dp(10),dp(10),dp(10),dp(10));
        screen.addView(layout,inner);
        int width=Math.min(dp(344),getResources().getDisplayMetrics().widthPixels-dp(72));
        LinearLayout.LayoutParams frame=new LinearLayout.LayoutParams(width,Math.round(width*(grid==HomeGrid.WIDE?1.8f:1.53f)));
        frame.gravity=Gravity.CENTER_HORIZONTAL;
        frame.topMargin=dp(12);
        pageCard.addView(screen,frame);

        // 9 flagship 1-tap presets in a clean 3x3 grid (zero hidden scrolling)
        int activePreset = recipe.matchingPreset();
        java.util.function.IntConsumer pickPreset = idx -> {
            IconRecipe p = IconRecipe.PRESETS[idx];
            boolean wantAnime = (idx == 7 || idx == 8);
            if (wantAnime) {
                animePack = true;
                extPackPkg = "";
                prefs.edit().putBoolean("last_anime_pack", true).putString("last_ext_pack", "").apply();
                updateCatalog();
            } else if (animePack) {
                animePack = false;
                prefs.edit().putBoolean("last_anime_pack", false).apply();
                updateCatalog();
            }
            int nextShape = (idx == 6) ? IconRecipe.SHAPE_ULTRA
                    : (wantAnime ? IconRecipe.SHAPE_CIRCLE
                    : ((recipe.shape == IconRecipe.SHAPE_ULTRA || recipe.isAnimeChibi()) ? IconRecipe.SHAPE_SQUIRCLE : recipe.shape));
            updateRecipe(p.withShape(nextShape).withScale(recipe.scale));
        };
        add(pageCard, options(new String[]{
                IconRecipe.PRESET_NAMES[0], IconRecipe.PRESET_NAMES[1], IconRecipe.PRESET_NAMES[2]
        }, activePreset >= 0 && activePreset < 3 ? activePreset : -1, idx -> pickPreset.accept(idx)), 12);
        add(pageCard, options(new String[]{
                IconRecipe.PRESET_NAMES[3], IconRecipe.PRESET_NAMES[4], IconRecipe.PRESET_NAMES[5]
        }, activePreset >= 3 && activePreset < 6 ? activePreset - 3 : -1, idx -> pickPreset.accept(idx + 3)), 6);
        add(pageCard, options(new String[]{
                IconRecipe.PRESET_NAMES[6], IconRecipe.PRESET_NAMES[7], IconRecipe.PRESET_NAMES[8]
        }, activePreset >= 6 ? activePreset - 6 : -1, idx -> pickPreset.accept(idx + 6)), 6);

        // Synced palette dots (re-tint wallpaper preview + clock/date cards + monochrome/tinted/neon icons live)
        add(pageCard, palettes(), 6);

        add(pageCard,options(new String[]{"Часы и дата","Только значки"},apps.cards?0:1,index->{
            draft.edit().putBoolean("cards",index==0).apply();
            refreshControls();
        }),6);

        TextView tuneBtn = action(tuningOpen ? "Тонкая настройка  ▴" : "Тонкая настройка  ▾", false, () -> {
            tuningOpen = !tuningOpen;
            refreshControls();
        });
        tuneBtn.setTextSize(13);
        add(pageCard, tuneBtn, 8);

        if (tuningOpen) {
            LinearLayout tune = stack();
            tune.setPadding(dp(10), dp(10), dp(10), dp(10));
            tune.setBackground(surface(0x660b1120, 16));

            tune.addView(label("Материал", 12, MUTED, true));
            add(tune, options(new String[]{"Стекло","Кристалл","Неон"}, recipe.material < 3 ? recipe.material : -1,
                    v -> updateRecipe(recipe.withMaterial(v))), 6);
            add(tune, options(new String[]{"Аврора","Графит","В тон","Керамика"},
                    recipe.material >= 3 && recipe.material <= 6 ? recipe.material - 3 : -1,
                    v -> updateRecipe(recipe.withMaterial(v + 3))), 6);
            add(tune, options(new String[]{"Ультра S","Аниме","Сакура"},
                    recipe.material >= IconRecipe.MAT_ULTRA ? recipe.material - IconRecipe.MAT_ULTRA : -1,
                    v -> updateRecipe(recipe.withMaterial(IconRecipe.MAT_ULTRA + v))), 6);

            add(tune, label("Форма", 12, MUTED, true), 10);
            add(tune, options(IconRecipe.SHAPE_NAMES, recipe.shapeToUiIndex(),
                    v -> updateRecipe(recipe.withShape(IconRecipe.shapeFromUiIndex(v)))), 6);

            add(tune, label("Значок", 12, MUTED, true), 10);
            add(tune, options(IconRecipe.LOGO_NAMES, recipe.logoMode,
                    v -> updateRecipe(recipe.withLogoMode(v))), 6);

            add(tune, label("Размер", 12, MUTED, true), 10);
            add(tune, options(IconRecipe.SCALE_NAMES, recipe.scale,
                    v -> updateRecipe(recipe.withScale(v))), 6);

            add(tune, label("Сияние", 12, MUTED, true), 10);
            add(tune, options(IconRecipe.GLOW_NAMES, recipe.glow,
                    v -> updateRecipe(recipe.withGlow(v))), 6);

            add(tune, label("Охват", 12, MUTED, true), 10);
            add(tune, options(IconRecipe.SCOPE_NAMES, recipe.scope,
                    v -> updateRecipe(recipe.withScope(v))), 6);

            if (!recipe.key().equals(IconRecipe.DEFAULT.key())) {
                TextView resetStyle = label("Сбросить стиль", 12, ACCENT, true);
                resetStyle.setGravity(Gravity.CENTER);
                resetStyle.setMinHeight(dp(40));
                resetStyle.setOnClickListener(v -> updateRecipe(IconRecipe.DEFAULT));
                add(tune, resetStyle, 4);
            }

            add(pageCard, tune, 8);
        }

        note(pageCard,"Коснитесь значка или «+», чтобы выбрать приложение. Выбирайте пресеты выше или настройте материал, форму и сияние.");
        if (animePack) {
            button(pageCard, "Поставить на OriginOS · все 73 значка   ›", true, () -> { page = ICONS; render(); });
        } else if (extCatalog == null && !catalog.full()) {
            button(pageCard, "Открыть набор · 160 значков", false, () -> { page = ICONS; render(); });
        }
        LinearLayout widgets=card();
        widgets.addView(label("На рабочий стол",18,INK,true));
        note(widgets,"Для целого экрана нужна свободная страница. Нижняя панель уже входит в него, но её можно добавить отдельно.");
        for(boolean dock:new boolean[]{false,true}) {
            int[] ids=android.appwidget.AppWidgetManager.getInstance(this)
                    .getAppWidgetIds(GlassHome.provider(this,grid,dock));
            String name=(dock?"панель ":"экран ")+grid.size(dock);
            button(widgets,(ids.length>0?"Обновить ":"Добавить ")+name,!dock,()->placeWidget(grid,dock));
        }
        TextView reset=label("Сбросить примерку",13,ACCENT,true);
        reset.setGravity(Gravity.CENTER);
        reset.setMinHeight(dp(44));
        reset.setOnClickListener(v -> {
            java.util.Map<String,?> last=draft.getAll();
            draft.edit().clear().apply();
            refreshControls();
            L10n.attachDialog(new android.app.AlertDialog.Builder(this).setTitle("Примерка сброшена")
                    .setMessage("Виджеты на рабочем столе не изменились.")
                    .setPositiveButton("Готово",null)
                    .setNegativeButton("Отменить",(dialog,which)->{
                        android.content.SharedPreferences.Editor restore=draft.edit();
                        for(java.util.Map.Entry<String,?> item:last.entrySet()){
                            if(item.getValue() instanceof String) restore.putString(item.getKey(),(String)item.getValue());
                            if(item.getValue() instanceof Boolean) restore.putBoolean(item.getKey(),(Boolean)item.getValue());
                        }
                        restore.apply();
                        refreshControls();
                    }).show());
        });
        add(widgets,reset,4);
        if(RomProfile.isOriginOs(this)){
            LinearLayout vivo=card();
            LinearLayout vivoHead=row();
            vivoHead.setGravity(Gravity.CENTER_VERTICAL);
            vivoHead.addView(label("Рабочий стол OriginOS",17,INK,true),weight());
            vivoHead.addView(label(launcherOpen ? "Свернуть ▴" : "Открыть ▾",13,ACCENT,true));
            vivoHead.setOnClickListener(v -> {
                launcherOpen = !launcherOpen;
                refreshControls();
            });
            vivo.addView(vivoHead);
            if (launcherOpen) {
                button(vivo,"Сетка и рабочий стол   ↗",false,()->launcherSettings("LAUNCHER_SETTINGS_ACTIVITY"));
                button(vivo,"Нижняя панель   ↗",false,()->launcherSettings("LAUNCHER_HOTSEAT_SETTINGS_ACTIVITY"));
                button(vivo,"Системные значки   ↗",false,()->launcherSettings("ICON_SETTINGS_ACTIVITY"));
            }
        }
    }

    private void launcherSettings(String action) {
        open(new Intent("com.bbk.launcher2.action."+action).setPackage(VIVO_HOME));
    }

    private void placeWidget(HomeGrid grid,boolean dock) {
        android.appwidget.AppWidgetManager manager=android.appwidget.AppWidgetManager.getInstance(this);
        ComponentName provider=GlassHome.provider(this,grid,dock);
        int[] ids=manager.getAppWidgetIds(provider);
        android.content.SharedPreferences draft=layoutDraft(grid);
        android.content.SharedPreferences.Editor config=GlassHome.configuration(this,grid,dock).edit().clear()
                .putBoolean("cards",draft.getBoolean("cards",true))
                .putBoolean("auto_style",recipe.scope!=IconRecipe.SCOPE_STOCK)
                .putString("recipe",recipe.key())
                .putString("style_key",style.key())
                .putString("pack",pack.packageId)
                .putString("ext_pack",extCatalog!=null ? extCatalog.pkg : "");
        GlassHome.Apps selected=new GlassHome.Apps(this,draft,grid);
        for(int i=grid.firstSlot(selected.cards,dock);i<grid.count;i++){
            ComponentName cmp=selected.slots[i];
            config.putString("slot"+i,cmp==null?"":cmp.flattenToString());
        }
        config.apply();
        if(ids.length>0){
            if (!dock) {
                int[] dockIds = manager.getAppWidgetIds(GlassHome.provider(this, grid, true));
                if (dockIds != null && dockIds.length > 0) {
                    GlassHome.configuration(this, grid, true).edit()
                            .putBoolean("auto_style", recipe.scope != IconRecipe.SCOPE_STOCK)
                            .putString("recipe", recipe.key())
                            .putString("style_key", style.key())
                            .putString("pack", pack.packageId)
                            .putString("ext_pack", extCatalog != null ? extCatalog.pkg : "")
                            .apply();
                    GlassHome.refresh(this, grid, true, dockIds, ok -> {});
                }
            }
            GlassHome.refresh(this,grid,dock,ids,ok->runOnUiThread(()->{
                if(!isFinishing() && !isDestroyed()) tell(ok?"Виджет обновлён":"Не удалось обновить виджет");
            }));
            return;
        }
        try {
            if(manager.isRequestPinAppWidgetSupported()) {
                Bundle extras=new Bundle();
                extras.putParcelable(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PREVIEW,
                        GlassHome.views(this,catalog,extCatalog,selected,dock,true,recipe,style));
                if(manager.requestPinAppWidget(provider,extras,null)) return;
            }
        } catch(RuntimeException ignored) {}
        L10n.attachDialog(new android.app.AlertDialog.Builder(this).setTitle("Добавьте виджет вручную")
                .setMessage("Зажмите свободное место на рабочем столе и откройте «Виджеты». В KaiAssist выберите «Lumi · "
                        +(dock?"Панель ":"Экран ")+grid.size(dock)+"». Выбранная раскладка сохранена.")
                .setPositiveButton("Понятно",null).show());
    }

    private void installNativeAnimePack(boolean heroes) {
        String packLabel = heroes ? "Аниме Меха и Пираты" : "Аниме Чиби";
        if (!getPackageManager().canRequestPackageInstalls()) {
            L10n.attachDialog(new android.app.AlertDialog.Builder(this)
                    .setTitle("Установка набора «" + packLabel + "»")
                    .setMessage("Разрешите установку из KaiAssist, вернитесь и нажмите кнопку ещё раз — после этого набор появится в «Значках OriginOS → Стиль».")
                    .setPositiveButton("Настройки", (dialog, which) -> open(new Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("Отмена", null).show());
            return;
        }
        Uri uri = AnimeChibiPack.prepareInstallApk(this, heroes);
        if (uri == null) {
            tell("Не удалось подготовить установщик набора");
            return;
        }
        pendingIconCacheRefresh = true;
        open(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    /**
     * Workaround for OriginOS 7 ThirdPartyIconPackHelper.refreshIfNeeded():
     * Vivo skips reloading appfilter/iconmask when an already-active icon pack is updated
     * in place with the same package name, leaving stale white circles in GlobalSearch & Settings.
     * Bouncing Settings.Secure "third_icon_pack_package" ("empty" -> activePack) forces cache invalidation.
     */
    private void refreshOriginOsIconPackCache(final boolean showFeedback) {
        final String activePack;
        try {
            String cur = Settings.Secure.getString(getContentResolver(), "third_icon_pack_package");
            activePack = (cur != null) ? cur.trim() : "";
        } catch (Throwable t) {
            if (showFeedback) tell("Не удалось прочитать активный набор иконок");
            return;
        }
        if (activePack.isEmpty() || "empty".equals(activePack)) {
            if (showFeedback) tell("Сначала выберите набор в «Значки OriginOS → Стиль»");
            return;
        }
        final android.content.Context appCtx = getApplicationContext();
        boolean hasSecure = checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (hasSecure) {
            try {
                Settings.Secure.putString(getContentResolver(), "third_icon_pack_package", "empty");
                handler.postDelayed(() -> {
                    try {
                        Settings.Secure.putString(appCtx.getContentResolver(), "third_icon_pack_package", activePack);
                    } catch (Throwable ignored) {
                    }
                    if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
                        new Thread(() -> ShizukuHelper.exec(appCtx, "am force-stop com.vivo.globalsearch")).start();
                    }
                    if (showFeedback && !isFinishing()) {
                        tell("Кэш иконок OriginOS обновлён — белые круги сброшены!");
                    }
                }, 380L);
                return;
            } catch (Throwable ignored) {
            }
        }
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            new Thread(() -> {
                ShizukuHelper.exec(appCtx,
                        "settings put secure third_icon_pack_package empty; sleep 0.4; "
                                + "settings put secure third_icon_pack_package " + activePack + "; "
                                + "am force-stop com.vivo.globalsearch");
                if (showFeedback) {
                    handler.post(() -> {
                        if (!isFinishing()) tell("Кэш иконок OriginOS обновлён — белые круги сброшены!");
                    });
                }
            }).start();
            return;
        }
        if (showFeedback) {
            tell("В «Значки OriginOS → Стиль» выберите другой набор на 1 сек, затем верните этот (или выдайте системные права).");
        }
    }

    private void showKeyboard() {
        boolean enabled = KaiKeyboardPrefs.isEnabled(this);
        boolean selected = KaiKeyboardPrefs.isSelected(this);
        lastKbdEnabled = enabled;
        lastKbdSelected = selected;
        int curTheme = KaiKeyboardPrefs.theme(this);
        int curHeight = KaiKeyboardPrefs.heightMode(this);
        int curMascot = KaiKeyboardPrefs.mascotMode(this);
        boolean numRow = KaiKeyboardPrefs.numberRow(this);
        boolean haptic = KaiKeyboardPrefs.haptic(this);

        // Card 1: Activation + Test Playground
        LinearLayout setup = card();
        setup.addView(label("KaiКлавиатура", 18, INK, true));
        String statusText = selected
                ? "✓ Активна и выбрана по умолчанию — можно печатать везде!"
                : (enabled
                ? "Включена в системе. Нажмите «2. Выбрать клавиатуру» ниже."
                : "Русский ЙЦУКЕН + English QWERTY, эмодзи, каомодзи, курсор по пробелу и аниме-темы.");
        TextView statusView = label(statusText, 13, selected ? 0xff7ef2b6 : MUTED, selected);
        add(setup, statusView, 6);

        LinearLayout stepRow = row();
        stepRow.addView(action(enabled ? "✓ 1. Включена" : "1. Включить   ↗", !enabled,
                () -> open(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))), weight());
        stepRow.addView(new View(this), dp(8), 1);
        stepRow.addView(action(selected ? "✓ 2. Выбрана" : "2. Выбрать", enabled && !selected, () -> {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        }), weight());
        add(setup, stepRow, 12);

        EditText sandbox = new EditText(this);
        sandbox.setHint("Нажмите сюда, чтобы проверить KaiКлавиатуру…");
        sandbox.setHintTextColor(MUTED);
        sandbox.setTextColor(INK);
        sandbox.setTextSize(14);
        sandbox.setPadding(dp(12), dp(10), dp(12), dp(10));
        sandbox.setBackground(surface(0x660b1120, 14));
        sandbox.setSingleLine(false);
        sandbox.setMaxLines(2);
        add(setup, sandbox, 10);

        // Live Interactive Keyboard Preview!
        LinearLayout kbdCard = card();
        kbdCard.addView(label("Оформление клавиатуры", 18, INK, true));
        FrameLayout previewWrap = new FrameLayout(this);
        previewWrap.setBackground(surface(0xff090e1a, 16));
        previewWrap.setClipToOutline(true);
        previewWrap.setPadding(dp(2), dp(2), dp(2), dp(2));
        KaiKeyboardView livePreview = new KaiKeyboardView(this, true);
        livePreview.setListener(new KaiKeyboardView.Listener() {
            @Override public void onText(String text) {
                sandbox.append(text);
            }
            @Override public void onBackspace() {
                int len = sandbox.getText().length();
                if (len > 0) sandbox.getText().delete(len - 1, len);
            }
            @Override public void onEnter() { sandbox.append("\n"); }
            @Override public void onMoveCursor(int delta) {}
            @Override public void onPaste() {}
            @Override public void onOpenSettings() {}
            @Override public void onShowImePicker() {}
            @Override public void onHide() {}
        });
        previewWrap.addView(livePreview, MATCH_PARENT, WRAP_CONTENT);
        add(kbdCard, previewWrap, 12);

        // 6 Themes (2 rows of 3)
        add(kbdCard, label("Тема", 12, MUTED, true), 12);
        add(kbdCard, options(new String[]{"Liquid Glass", "Аниме", "Сакура"}, curTheme < 3 ? curTheme : -1, idx -> {
            KaiKeyboardPrefs.setTheme(this, idx);
            refreshControls();
        }), 6);
        add(kbdCard, options(new String[]{"Меха", "Шиноби", "Своё фото"}, curTheme >= 3 ? curTheme - 3 : -1, idx -> {
            int next = idx + 3;
            KaiKeyboardPrefs.setTheme(this, next);
            if (next == KaiKeyboardPrefs.THEME_PHOTO && !KaiKeyboardPrefs.hasCustomPhoto(this)) {
                pick(KBD_IMAGE);
            } else {
                refreshControls();
            }
        }), 6);

        if (curTheme == KaiKeyboardPrefs.THEME_PHOTO || KaiKeyboardPrefs.hasCustomPhoto(this)) {
            button(kbdCard, KaiKeyboardPrefs.hasCustomPhoto(this) ? "Сменить фото фона из галереи" : "Поставить своё фото на фон",
                    curTheme == KaiKeyboardPrefs.THEME_PHOTO, () -> pick(KBD_IMAGE));
        }

        TextView kbdTuneBtn = action(kbdTuningOpen ? "Герой, высота и параметры  ▴" : "Герой, высота и параметры  ▾", false, () -> {
            kbdTuningOpen = !kbdTuningOpen;
            refreshControls();
        });
        kbdTuneBtn.setTextSize(13);
        add(kbdCard, kbdTuneBtn, 10);

        if (kbdTuningOpen) {
            LinearLayout kbdTune = stack();
            kbdTune.setPadding(dp(10), dp(10), dp(10), dp(10));
            kbdTune.setBackground(surface(0x660b1120, 16));

            // 10 Hero / Mascot Watermarks (2 rows of 5)
            kbdTune.addView(label("Герой на фоне клавиатуры", 12, MUTED, true));
            add(kbdTune, options(new String[]{"Авто", "Кошечка", "Кицунэ", "Зайка", "Ведьма"},
                    curMascot < 5 ? curMascot : -1, idx -> {
                        KaiKeyboardPrefs.setMascotMode(this, idx);
                        refreshControls();
                    }), 6);
            add(kbdTune, options(new String[]{"Меха", "Пират", "Шиноби", "Самурай", "Нет"},
                    curMascot >= 5 ? curMascot - 5 : -1, idx -> {
                        KaiKeyboardPrefs.setMascotMode(this, idx + 5);
                        refreshControls();
                    }), 6);

            // Height, Number Row, Haptic
            add(kbdTune, label("Высота клавиш", 12, MUTED, true), 12);
            add(kbdTune, options(KaiKeyboardPrefs.HEIGHT_NAMES, curHeight, idx -> {
                KaiKeyboardPrefs.setHeightMode(this, idx);
                refreshControls();
            }), 6);

            add(kbdTune, options(new String[]{"Цифровой ряд: вкл", "Без цифр"}, numRow ? 0 : 1, idx -> {
                KaiKeyboardPrefs.setNumberRow(this, idx == 0);
                refreshControls();
            }), 8);

            add(kbdTune, options(new String[]{"Вибрация: вкл", "Без вибрации"}, haptic ? 0 : 1, idx -> {
                KaiKeyboardPrefs.setHaptic(this, idx == 0);
                refreshControls();
            }), 6);

            note(kbdTune, "Фишки: свайп по пробелу двигает курсор · удержание «е» = «ё», «ь» = «ъ» · удержание 🌐 открывает выбор клавиатуры · кнопка 🎨 меняет тему прямо во время печати.");
            add(kbdCard, kbdTune, 8);
        }
    }

    private void showFonts() {
        LinearLayout app = card();
        app.addView(label("Шрифт KaiAssist",18,INK,true));
        TextView example = label("Аа  Бб  123",31,INK,true);
        example.setTypeface(sample != null ? sample : AppTypography.regular());
        TextView line = label("Съешь ещё этих мягких французских булок",15,0xffd5e5fc,false);
        line.setTypeface(example.getTypeface());
        LinearLayout preview = stack();
        preview.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff303766,0xff173957}));
        ((GradientDrawable) preview.getBackground()).setCornerRadius(dp(18));
        preview.setPadding(dp(18),dp(15),dp(18),dp(17));
        preview.addView(example);
        add(preview,line,5);
        add(app,preview,14);
        int shown = sample == null ? AppTypography.activeFamily() : pendingFont;
        note(app,(sample == null ? "Выбран " : "Примерка · ") + AppTypography.STYLES[shown]);
        if (draft == null) {
            TextView kai = action("Kai 01    Аа Бб Ёё   123",shown == AppTypography.KAI,() -> tryFont(AppTypography.KAI));
            kai.setTypeface(AppTypography.preview(this,AppTypography.KAI));
            kai.setTextSize(17);
            add(app,kai,10);
            for (int i=0;i<4;i+=2) {
                LinearLayout pair = row();
                for (int j=i;j<i+2;j++) {
                    int choice = j;
                    TextView option = action(AppTypography.STYLES[j],shown == j,() -> tryFont(choice));
                    option.setTypeface(AppTypography.preview(this,j));
                    if (j != i) pair.addView(new View(this),dp(8),1);
                    pair.addView(option,weight());
                }
                add(app,pair,8);
            }
            if (AppTypography.hasFile(this)) {
                LinearLayout file = row();
                file.addView(action("Свой файл",shown == AppTypography.FILE,() -> tryFont(AppTypography.FILE)),weight());
                file.addView(new View(this),dp(8),1);
                file.addView(action("Удалить",false,this::deleteFont),weight());
                add(app,file,8);
            }
        }
        if (sample != null) {
            button(app,"Применить в KaiAssist",true,() -> applyFont(false));
            button(app,"Отмена",false,() -> { discardDraft(); render(); });
        } else {
            button(app,AppTypography.hasFile(this) ? "Заменить файл шрифта" : "Выбрать файл шрифта",true,() -> pick(FONT));
            note(app,"TTF или OTF до 16 МБ. Файл останется на телефоне.");
            if (AppTypography.activeFamily() != 0) button(app,"Вернуть Manrope",false,() -> applyFont(true));
        }

        LinearLayout system = card();
        system.addView(label("Шрифт телефона",18,INK,true));
        if (RomProfile.isOriginOs(this)) {
            note(system,"Для меню телефона и других приложений выберите стиль в настройках vivo.");
            button(system,"Шрифты OriginOS   ↗",false,() -> open(
                    new Intent("vivo.intent.action.theme.FONT_FROM_SETTINGS").setPackage(VIVO_THEME)));
            for (String pkg : new String[]{"rk.android.app.themedicons.vivo","rk.android.app.themedicons.vivo.beta"}) {
                Intent studio = getPackageManager().getLaunchIntentForPackage(pkg);
                if (studio != null) {
                    button(system,"Открыть OriginOS Studio   ↗",false,() -> open(studio));
                    break;
                }
            }
        } else {
            note(system,"Доступные стили зависят от прошивки.");
            button(system,"Настройки экрана   ↗",false,() -> open(new Intent(Settings.ACTION_DISPLAY_SETTINGS)));
        }
    }

    private void open(Intent intent) {
        try { startActivity(intent); }
        catch (RuntimeException ex) { tell("Этот раздел недоступен на вашей прошивке"); }
    }

    private void pick(int kind) {
        if (loading) return;
        // Some providers report fonts as binary data. Validate the file itself instead.
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(kind == FONT ? "*/*" : "image/*");
        try { startActivityForResult(intent,kind); }
        catch (RuntimeException ex) { tell("Системный выбор файла недоступен"); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if ((request != FONT && request != IMAGE && request != KBD_IMAGE) || result != RESULT_OK || data == null || loading) return;
        Uri uri = data.getData();
        if (uri == null || !"content".equals(uri.getScheme())) { tell("Не удалось открыть файл"); return; }
        if (request == KBD_IMAGE) {
            loading = true;
            new Thread(() -> {
                boolean ok = KaiKeyboardPrefs.saveCustomPhoto(this, uri);
                runOnUiThread(() -> {
                    loading = false;
                    if (isDestroyed() || isFinishing()) return;
                    if (ok) {
                        KaiKeyboardPrefs.setTheme(this, KaiKeyboardPrefs.THEME_PHOTO);
                        render();
                        tell("Фото установлено на фон клавиатуры");
                    } else {
                        tell("Выберите другую картинку");
                    }
                });
            }, "KaiKbdPhoto").start();
            return;
        }
        loading = true;
        body.setVisibility(View.GONE);
        ProgressBar spinner = new ProgressBar(this);
        ((LinearLayout) scroll.getParent()).addView(spinner,2,new LinearLayout.LayoutParams(MATCH_PARENT,dp(72)));
        new Thread(() -> {
            Draft next = new Draft();
            try {
                if (request == IMAGE) {
                    next.photo = decodePicture(uri);
                } else {
                    next.file = File.createTempFile("preview-", ".font", getCacheDir());
                    try (InputStream input = getContentResolver().openInputStream(uri)) {
                        FontFile.copy(input, next.file);
                    }
                    next.preview = new Typeface.Builder(next.file).build();
                }
            } catch (Exception | OutOfMemoryError ignored) {
                // A failed import must not replace the previous selection.
            }
            runOnUiThread(() -> {
                boolean stopped = isDestroyed() || isFinishing();
                if (next.file != null && (stopped || next.preview == null)) next.file.delete();
                if (stopped) return;
                loading = false;
                ((LinearLayout) scroll.getParent()).removeView(spinner);
                body.setVisibility(View.VISIBLE);
                if (next.photo != null) {
                    photo = next.photo;
                    finishMode = 0;
                    selectedIcon = 0;
                    render();
                    scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                } else if (next.preview != null) {
                    discardDraft();
                    draft = next.file;
                    sample = next.preview;
                    pendingFont = AppTypography.FILE;
                    render();
                } else tell(request == IMAGE ? "Выберите другую картинку"
                        : "Не удалось открыть шрифт. Нужен TTF или OTF до 16 МБ.");
            });
        },"KaiStyleImport").start();
    }

    private Bitmap decodePicture(Uri uri) throws IOException {
        ImageDecoder.Source source = ImageDecoder.createSource(getContentResolver(),uri);
        Bitmap scaled = ImageDecoder.decodeBitmap(source,(decoder,meta,src) -> {
            int w = meta.getSize().getWidth(), h = meta.getSize().getHeight();
            if ((long) w*h > 64000000 || Math.max(w,h) > 16L*Math.min(w,h)) {
                throw new IllegalArgumentException("Invalid dimensions");
            }
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            float ratio = Math.min(1f, 960f / Math.max(w,h));
            decoder.setTargetSize(Math.max(1,Math.round(w*ratio)),Math.max(1,Math.round(h*ratio)));
        });
        return scaled;
    }

    private void tryFont(int id) {
        discardDraft();
        if (id != AppTypography.activeFamily()) {
            try { sample = AppTypography.preview(this,id); }
            catch (RuntimeException ignored) {}
            if (sample == null) tell("Шрифт недоступен");
            else pendingFont = id;
        }
        render();
    }

    private void deleteFont() {
        L10n.attachDialog(new android.app.AlertDialog.Builder(this)
                .setTitle("Удалить шрифт из KaiAssist?")
                .setMessage("Исходный файл останется на телефоне. Если шрифт активен, вернётся Manrope.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Удалить",(dialog,which) -> {
                    try {
                        boolean active = AppTypography.activeFamily() == AppTypography.FILE;
                        AppTypography.deleteImport(this);
                        discardDraft();
                        if (active) markChanged();
                        draw();
                    } catch (IOException failed) { tell("Не удалось удалить шрифт"); }
                }).show());
    }

    private void discardDraft() {
        if (draft != null) draft.delete();
        draft = null;
        sample = null;
        pendingFont = -1;
    }

    private void applyFont(boolean reset) {
        try {
            AppTypography.useFont(this, reset ? 0 : pendingFont, reset ? null : draft, reset ? null : sample);
            discardDraft();
            markChanged();
            draw();
            tell(reset ? "Возвращён Manrope" : "Шрифт KaiAssist изменён");
        } catch (Exception ex) { tell("Не удалось изменить шрифт"); }
    }

    private LinearLayout card() {
        LinearLayout c = stack();
        c.setPadding(dp(18),dp(17),dp(18),dp(17));
        GradientDrawable bg = surface(0xff172236,23);
        bg.setStroke(1,0x446886ad);
        c.setBackground(bg);
        add(body,c,14);
        return c;
    }

    private void note(LinearLayout parent, String text) {
        TextView t = label(text,13,MUTED,false);
        t.setLineSpacing(dp(2),1);
        add(parent,t,10);
    }

    private TextView action(String text, boolean main, Runnable onClick) {
        TextView t = label(text,14,main ? 0xff0f233e : INK,true);
        t.setMinHeight(dp(48));
        t.setPadding(dp(8),dp(7),dp(8),dp(7));
        t.setGravity(Gravity.CENTER);
        t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x447cb6f4),
                surface(main ? 0xffc7e4ff : 0xff263853,16),null));
        t.setOnClickListener(v -> { HapticEngine.playClick(this,v); onClick.run(); });
        return t;
    }

    private void button(LinearLayout parent, String text, boolean main, Runnable onClick) {
        add(parent,action(text,main,onClick),12);
    }

    private TextView label(String value, int sp, int color, boolean strong) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(strong ? AppTypography.semiBold() : AppTypography.regular());
        return t;
    }

    private GradientDrawable surface(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }
    private LinearLayout stack() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }
    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }
    private void add(LinearLayout parent, View v, int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
        lp.topMargin = dp(margin);
        parent.addView(v,lp);
    }
    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0,WRAP_CONTENT,1); }
    private void tell(String message) { L10n.makeToast(this,message,Toast.LENGTH_LONG).show(); }
    private int dp(int d) { return Math.round(d * getResources().getDisplayMetrics().density); }
}
