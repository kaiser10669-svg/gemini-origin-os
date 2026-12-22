package com.kaiserdev.geminitrigger;

import android.graphics.*;
import java.util.Random;

/** Resolution-independent drawings. A seed produces the same scene in previews and on disk. */
final class StudioArt {
    private final StudioStyle style;
    private final Random random;
    private final Canvas canvas;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final int night, shade, main, rim, shine;
    private static final Shader.TileMode CLAMP = Shader.TileMode.CLAMP;

    static void draw(Canvas canvas, StudioStyle style, float width, float height) {
        if (width <= 0 || height <= 0) return;
        int saved = canvas.save();
        canvas.clipRect(0,0,width,height);
        canvas.translate(width/2f,height/2f);
        float zoom = Math.max(width/1000f,height/2400f);
        canvas.scale(zoom,zoom);
        new StudioArt(canvas,style).paint();
        canvas.restoreToCount(saved);
    }

    private StudioArt(Canvas canvas, StudioStyle style) {
        this.style = style;
        this.canvas = canvas;
        random = new Random(style.seed * 9187L + 7949L);
        night = style.color(0);
        shade = style.color(1);
        main = style.color(2);
        rim = style.color(3);
        shine = style.color(4);
    }

    private int alpha(int c, int a) { return Color.argb(a,Color.red(c),Color.green(c),Color.blue(c)); }
    private float vary(float span) { return (random.nextFloat() - .5f) * span; }

    private Paint fill(Shader shader) {
        brush.setShader(shader);
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(Color.WHITE);
        return brush;
    }

    private Paint color(int c) {
        fill(null);
        brush.setColor(c);
        return brush;
    }

    private Paint line(float width) {
        brush.setStrokeWidth(width);
        brush.setStyle(Paint.Style.STROKE);
        return brush;
    }

    private LinearGradient fade(float x, float y, float u, float v, int... colors) {
        return new LinearGradient(x,y,u,v,colors,null,CLAMP);
    }

    private void glow(float x, float y, float radius, int light) {
        canvas.drawCircle(x,y,radius,fill(new RadialGradient(x,y,radius,
                new int[]{light,alpha(light,Color.alpha(light)/3),alpha(light,0)},
                new float[]{0,.47f,1},CLAMP)));
    }

    private void paint() {
        canvas.drawRect(-510,-1210,510,1210,fill(fade(-200,-1020,140,1100,night,shade,night)));
        canvas.save();
        switch (style.scene) {
            case 1: silk(); break;
            case 2: mountains(); break;
            case 3: orbits(); break;
            default: eclipse();
        }
        canvas.restore();
        canvas.drawRect(-510,-1210,510,1210,fill(fade(0,410,0,1130,alpha(night,0),alpha(night,185))));
    }

    private void stars(int count) {
        for (int i=0;i<count;i++) {
            float x = vary(1000), y = vary(2400);
            float size = .5f + random.nextFloat()*1.45f;
            canvas.drawCircle(x,y,size,color(alpha(shine,38+random.nextInt(140))));
            if (i%43 == 0) glow(x,y,13,alpha(rim,90));
        }
    }

    private void eclipse() {
        float x = vary(230), y = vary(260) + 35, radius = 390 + vary(123);
        float a = -145 + vary(95);
        stars(450);
        canvas.translate(x,y);
        canvas.rotate(a);
        float r = radius;
        canvas.drawCircle(0,0,r*2.2f,fill(new RadialGradient(0,0,r*2.2f,
                new int[]{shade,shine,rim,main,alpha(main,67),alpha(main,0)},
                new float[]{0,.455f,.466f,.495f,.62f,1},CLAMP)));
        glow(r,0,r*1.72f,alpha(rim,172));
        for (int i=0;i<24;i++) {
            float dist = r + 10 + i*i*1.23f;
            fill(fade(-r,-r,r,r,alpha(rim,0),alpha(shine,56-i*2),alpha(rim,0)));
            canvas.drawCircle(0,0,dist,line(i%5==0 ? 1.15f : .45f));
        }
        canvas.drawCircle(0,0,r,fill(new RadialGradient(-r*.21f,0,r*1.22f,
                new int[]{night,night,shade,main,rim},new float[]{0,.69f,.915f,.985f,1},CLAMP)));
        canvas.drawCircle(0,0,r*.998f,fill(fade(-r,0,r,0,night,alpha(night,200),alpha(night,0))));
        fill(fade(-r,0,r,0,alpha(main,15),main,shine));
        canvas.drawCircle(0,0,r,line(3));
        glow(r,0,125,alpha(shine,185));
        glow(r,0,30,shine);
        float satellite = r*.125f;
        canvas.drawCircle(-r*.67f,r*.96f,satellite,fill(new RadialGradient(-r*.71f,r*.99f,
                satellite*1.39f, new int[]{night,shade,main,shine},new float[]{0,.75f,.91f,1},CLAMP)));
    }

    private void silk() {
        canvas.rotate(-29+vary(44));
        glow(300,0,1000,alpha(main,170));
        for (int layer=0;layer<5;layer++) {
            float y = (layer-2)*244 + vary(168);
            float rise = 500 + vary(520);
            float bow = 200 + vary(460);
            Path path = new Path();
            path.moveTo(-1450,y+rise);
            path.cubicTo(-420,y-900,120,y+rise,540,y-bow);
            path.cubicTo(800,y-bow-310,1130,y+390,1480,y-330);
            path.lineTo(1480,1800);
            path.lineTo(-1450,1800);
            path.close();
            canvas.drawPath(path,fill(new LinearGradient(-545,y-200,530,y+260,
                    new int[]{night,shade,main,rim,shine,main,shade,night},
                    new float[]{0,.22f,.39f,.48f,.5f,.62f,.76f,1},CLAMP)));
            canvas.drawPath(path,fill(fade(0,y-150,0,y+360,alpha(night,0),alpha(night,100),night)));
            fill(fade(-600,y,600,y,alpha(rim,0),shine,alpha(rim,0)));
            canvas.drawPath(path,line(3.2f));
            canvas.save();
            for (int j=0;j<20;j++) {
                canvas.translate(0,1.8f+j*.52f);
                color(alpha(shine,56-2*j));
                canvas.drawPath(path,line(.95f));
            }
            canvas.restore();
        }
    }

    private void mountains() {
        float sunX = vary(530), sunY = -240 + vary(190);
        glow(sunX,sunY,1050,alpha(main,192));
        stars(170);
        glow(sunX,sunY,520,alpha(rim,200));
        canvas.drawCircle(sunX,sunY,156,fill(fade(0,sunY-156,0,sunY+156,shine,rim)));
        for(int layer=0;layer<9;layer++) {
            float land = -135 + layer*116;
            float drift = vary(7), tilt = vary(305);
            Path path = new Path();
            path.moveTo(-510,1300);
            float noise = 0;
            for (int x=-510;x<=510;x+=3) {
                noise = noise*.92f + vary(8);
                float y = land + tilt*x/1000f + (float)(91*Math.sin(x*.006+drift)
                        + 31*Math.cos(x*.015+drift) + 9*Math.sin(x*.047+drift)) + noise;
                path.lineTo(x,y);
            }
            path.lineTo(510,1300);
            path.close();
            canvas.drawPath(path,fill(fade(0,land-175,0,land+275,layer<3?main:shade,layer<4?rim:main)));
            canvas.drawPath(path,color(alpha(night,32+layer*26)));
            color(alpha(shine,85-10*layer));
            canvas.drawPath(path,line(1));
        }
    }

    private void orbits() {
        canvas.translate(vary(200),vary(250));
        canvas.rotate(-36+vary(50));
        glow(0,0,870,alpha(main,145));
        stars(290);
        for (int i=0;i<5;i++) {
            canvas.rotate(20+vary(20));
            float a = 315+i*86, b = 115+i*46;
            Paint band = fill(new SweepGradient(0,0,
                    new int[]{alpha(main,0),alpha(main,90),rim,shine,main,alpha(main,0)},
                    new float[]{0,.27f,.43f,.48f,.55f,1}));
            for (int j=0;j<40;j++) {
                float offset = j*1.38f;
                line(1.05f);
                band.setAlpha(220-j*5);
                canvas.drawOval(-a-offset,-b-offset,a+offset,b+offset,band);
            }
            float x = a*.82f, y = b*.57236f;
            float r = 16+i*7;
            glow(x,y,r*3.5f,alpha(rim,135));
            canvas.drawCircle(x,y,r,fill(new RadialGradient(x-r*.42f,y-r*.25f,
                    r*1.5f,new int[]{shine,rim,main,night},null,CLAMP)));
        }
        glow(0,0,130,rim);
        canvas.drawCircle(0,0,64,fill(new RadialGradient(-19,-24,105,
                new int[]{shine,rim,main,night},null,CLAMP)));
    }
}
