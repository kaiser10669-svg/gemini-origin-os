package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import static android.view.ViewGroup.LayoutParams.*;

/** Clock and dock are separate views so they never get baked into an exported wallpaper. */
final class StudioPreview extends View {
    private final StudioStyle style;

    StudioPreview(Context context, StudioStyle style, int radius) {
        super(context);
        this.style = style;
        // These are static drawings. Rasterize the layer once with the same Canvas
        // backend as the PNG, including on devices with limited gradient support.
        setLayerType(LAYER_TYPE_SOFTWARE,null);
        GradientDrawable clip = new GradientDrawable();
        clip.setColor(style.color(0));
        clip.setCornerRadius(radius);
        setBackground(clip);
        setClipToOutline(true);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        StudioArt.draw(canvas,style,getWidth(),getHeight());
    }

    static void fullscreen(Activity activity, StudioStyle style, int finish, int shape, IconPack.Catalog catalog) {
        fullscreen(activity, style, finish, shape, catalog, null);
    }

    static void fullscreen(Activity activity, StudioStyle style, int finish, int shape,
                           IconPack.Catalog catalog, IconRecipe recipe) {
        Dialog dialog = new Dialog(activity,android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen);
        FrameLayout root = new FrameLayout(activity);
        float density = activity.getResources().getDisplayMetrics().density;
        int pad = Math.round(density * 22);
        root.addView(new StudioPreview(activity,style,0), MATCH_PARENT,MATCH_PARENT);
        LinearLayout overlay = new LinearLayout(activity);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER_HORIZONTAL);
        overlay.setPadding(pad,pad*3,pad,pad*3);
        TextClock time = new TextClock(activity);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        time.setTextColor(Color.WHITE);
        time.setShadowLayer(14,0,1,0x64000000);
        time.setTextSize(68);
        time.setTypeface(AppTypography.medium());
        time.setLetterSpacing(-.05f);
        overlay.addView(time);
        TextClock date = new TextClock(activity);
        date.setFormat12Hour("EEEE, d MMMM");
        date.setFormat24Hour("EEEE, d MMMM");
        date.setTextColor(0xfff3f6ff);
        date.setTextSize(16);
        date.setTypeface(AppTypography.medium());
        overlay.addView(date);
        overlay.addView(new View(activity),new LinearLayout.LayoutParams(0,0,1));
        LinearLayout dock = new LinearLayout(activity);
        dock.setGravity(Gravity.CENTER);
        if (recipe != null) {
            dock.setBackgroundResource(recipe.panelDrawable());
        } else {
            GradientDrawable glass = new GradientDrawable();
            glass.setCornerRadius(pad*1.35f);
            glass.setColor(0x33b2c4dc);
            glass.setStroke(1,0x55ffffff);
            dock.setBackground(glass);
        }
        String[] names = {"Телефон","Браузер","Сообщения","Музыка"};
        int[] icons = {catalog.ids.get(0),catalog.ids.get(3),catalog.ids.get(6),catalog.ids.get(4)};
        int[] animeDock = {R.drawable.anime_phone,R.drawable.anime_browser,R.drawable.anime_messages,R.drawable.anime_music};
        int side = Math.min(Math.round(54*density),
                (activity.getResources().getDisplayMetrics().widthPixels - pad*2)/5);
        for (int i=0;i<icons.length;i++) {
            ImageView image = new ImageView(activity);
            Bitmap bmp;
            if (recipe != null && recipe.isAnimeChibi()) {
                bmp = StudioIcon.renderAnimeCharacter(activity, activity.getDrawable(animeDock[i]), style, recipe, 192);
            } else if (recipe != null && recipe.scope == IconRecipe.SCOPE_ALL) {
                android.graphics.drawable.Drawable face = catalog.res.getDrawable(icons[i], null);
                android.graphics.drawable.Drawable vec = StudioIcon.loadVectorGlyph(catalog.res, catalog.pkg, icons[i]);
                bmp = StudioIcon.renderRecipe(activity, face, vec, names[i], style, recipe, 192);
            } else {
                int sh = recipe != null ? recipe.shape : shape;
                bmp = StudioIcon.make(activity,catalog.res,catalog.pkg,icons[i],null,names[i],style,finish,sh,192);
            }
            image.setImageBitmap(bmp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side,side);
            lp.setMargins(side/8,side/5,side/8,side/5);
            dock.addView(image,lp);
        }
        overlay.addView(dock);
        root.addView(overlay,MATCH_PARENT,MATCH_PARENT);
        TextView close = new TextView(activity);
        close.setText("Готово");
        close.setTextSize(15);
        close.setTypeface(AppTypography.semiBold());
        close.setTextColor(Color.WHITE);
        close.setGravity(Gravity.CENTER);
        close.setPadding(pad,0,pad,0);
        close.setBackground(new ColorDrawable(0x66050710));
        close.setOnClickListener(v -> dialog.dismiss());
        root.addView(close,new FrameLayout.LayoutParams(WRAP_CONTENT,Math.round(52*density),Gravity.TOP|Gravity.END));
        root.setContentDescription("Показать или скрыть пример часов и значков");
        root.setOnClickListener(v -> overlay.setVisibility(overlay.getVisibility() == VISIBLE ? GONE : VISIBLE));
        dialog.setContentView(root);
        L10n.show(dialog);
    }
}
