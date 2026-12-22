import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

// Run from the repository root with: java tools/Aurora.java
// The same component map feeds launchers and the on-device shortcut editor.
public final class Aurora {
    static final int SKY=0, MINT=1, ROSE=2, LILAC=3, SUN=4, LAKE=5;
    static final int[][] PALETTES = {
        {0x70edff,0x3371ef,0x10237e}, {0x84f7d8,0x11ac91,0x00536a},
        {0xffb3bc,0xee4480,0x8c1f60}, {0xd4b2ff,0x8355ed,0x391984},
        {0xffdd85,0xf57c3b,0xb72d46}, {0x9ccaf4,0x436285,0x10213b}};
    static final StringBuilder FILTER = new StringBuilder("<resources>\n");
    static final StringBuilder DRAWABLES = new StringBuilder("<resources>\n    <category title=\"Aurora\" />\n");
    static final boolean LUMI = Boolean.getBoolean("kai.lumi");
    static final Path FULL = Path.of(LUMI ? "build/lumi160" : "build/aurora160");
    static final Path RES = FULL.resolve("res");
    static final Path BASE = Path.of("app/res");
    static final Path META = Path.of("tools/aurora160");
    static final String[] BASE_NAMES = ("Телефон|Камера|Галерея|Браузер|Музыка|Погода|Сообщения|Часы|Файлы|Настройки|Календарь|Калькулятор|Контакты|Диктофон|Магазин|Темы|ChatGPT|Почта|Видео|Карты|KaiAssist|Поиск|Telegram|WhatsApp|VK|Заметки|Диск|Кошелёк|Компас|Игры|Передача файлов|Защита|Книги|Наушники|Чат|Клипы|Покупки|Ассистент|Переводчик|Здоровье|Сканер|Банк|Такси|Облако").split("[|]");
    static final StringBuilder INDEX = new StringBuilder();
    static final java.util.Set<String> used = new java.util.HashSet<>();
    static int count;
    static java.io.OutputStream masks;
    static String label;
    static String aliases = "";

    static Area disc(double x,double y,double r) {
        return new Area(new Ellipse2D.Double(x-r,y-r,2*r,2*r));
    }

    static Area box(double x,double y,double w,double h,double r) {
        return new Area(new RoundRectangle2D.Double(x,y,w,h,r*2,r*2));
    }

    static Area stroke(Shape shape,float width) {
        return new Area(new BasicStroke(width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND).createStrokedShape(shape));
    }

    static Shape relief(String key, Shape line) {
        Area shape;
        switch(key) {
            case "phone": case "search": case "video": case "maps":
                shape=stroke(line,5.7f);
                if(key.equals("phone")) shape.add(new Area(line));
                return shape;
            case "gallery":
                shape=new Area();
                for(int n=0;n<8;n++) {
                    Area petal=box(44.2,15,11.6,22,6);
                    petal.transform(AffineTransform.getRotateInstance(n*Math.PI/4,50,50));
                    shape.add(petal);
                }
                return shape;
            case "camera":
                shape=box(16,30,68,46,10);
                shape.add(box(34,22,32,18,8));
                shape.subtract(disc(50,53,16));
                shape.add(disc(50,53,10));
                shape.subtract(disc(73,40,3));
                return shape;
            case "messages":
                shape=new Area(new Ellipse2D.Float(16,20,68,54));
                shape.add(new Area(new Polygon(new int[]{31,23,50},new int[]{60,81,69},3)));
                return shape;
            case "browser":
                shape=stroke(disc(50,50,31),4.3f);
                shape.add(new Area(new Polygon(new int[]{68,55,32,45},new int[]{31,55,69,45},4)));
                shape.subtract(disc(50,50,3));
                return shape;
            case "music":
                shape=disc(32,69,10);
                shape.add(disc(66,62,10));
                shape.add(box(36,28,6,42,3));
                shape.add(box(70,21,6,42,3));
                shape.add(new Area(new Polygon(new int[]{36,76,76,36},new int[]{26,18,32,40},4)));
                return shape;
            case "weather":
                shape=disc(60,36,17);
                Area cloud=disc(30,60,13);
                cloud.add(disc(46,51,19));
                cloud.add(disc(65,60,13));
                cloud.add(box(30,54,35,19,1));
                shape.subtract(stroke(cloud,8));
                shape.add(cloud);
                return shape;
            case "clock":
                shape=disc(50,50,32);
                Path2D.Float hands=new Path2D.Float();
                hands.moveTo(50,28); hands.lineTo(50,50); hands.lineTo(66,59);
                shape.subtract(stroke(hands,5)); shape.subtract(disc(50,50,4));
                return shape;
            case "files":
                shape=box(17,25,30,28,6);
                shape.add(box(17,32,66,43,7));
                shape.subtract(box(16,39,68,4,0));
                return shape;
            case "contacts":
                shape=disc(50,35,14);
                shape.add(box(23,54,54,24,12));
                return shape;
            case "mail":
                shape=box(16,25,68,50,9);
                Path2D.Float flap=new Path2D.Float();
                flap.moveTo(16,31); flap.lineTo(50,55); flap.lineTo(84,31);
                shape.subtract(stroke(flap,4));
                return shape;
            case "settings":
                shape=disc(50,50,27);
                for(int k=0;k<8;k++) {
                    Area spoke=box(44,17,12,16,3);
                    spoke.transform(AffineTransform.getRotateInstance(k*Math.PI/4,50,50));
                    shape.add(spoke);
                }
                shape.subtract(disc(50,50,17)); shape.add(disc(50,50,11)); return shape;
            default: return stroke(line,5.9f);
        }
    }

    static void tile(String key, int palette, String path, String... components) throws Exception {
        String name = "aurora_" + key;
        if (count < BASE_NAMES.length) label = BASE_NAMES[count];
        count++;
        StringBuilder search = new StringBuilder(aliases);
        BufferedImage icon = new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = icon.createGraphics();
        g.scale(2.56, 2.56);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int[] p = PALETTES[palette];
        Shape face = new RoundRectangle2D.Float(1,1,98,98,50,50);
        g.setPaint(new LinearGradientPaint(22,0,72,105,new float[]{0,.58f,1},
                new Color[]{new Color(p[0]),new Color(p[1]),new Color(p[2])}));
        g.fill(face);
        g.setClip(face);
        g.setPaint(new GradientPaint(0,15,new Color(0x04ffffff,true),20,85,new Color(0x49ffffff,true)));
        g.fill(new Ellipse2D.Float(-96,-80,208,139));
        g.setPaint(new GradientPaint(53,50,new Color(0x00ffffff,true),60,107,new Color(p[0])));
        g.fill(new Ellipse2D.Float(-9,69,178,80));
        g.setClip(null);
        g.setStroke(new BasicStroke(1f));
        g.setPaint(new GradientPaint(50,1,new Color(0x96ffffff,true),50,97,new Color(0x1cffffff,true)));
        g.draw(face);
        Path2D.Float glyph = new Path2D.Float();
        try (java.util.Scanner s = new java.util.Scanner(path)) {
            s.useLocale(java.util.Locale.ROOT);
            while (s.hasNext()) switch (s.next()) {
                case "M" -> glyph.moveTo(s.nextFloat(),s.nextFloat());
                case "L" -> glyph.lineTo(s.nextFloat(),s.nextFloat());
                case "Q" -> glyph.quadTo(s.nextFloat(),s.nextFloat(),s.nextFloat(),s.nextFloat());
                case "C" -> glyph.curveTo(s.nextFloat(),s.nextFloat(),s.nextFloat(),s.nextFloat(),s.nextFloat(),s.nextFloat());
                case "Z" -> glyph.closePath();
                case "O" -> { int x=s.nextInt(), y=s.nextInt(), r=s.nextInt();
                    glyph.append(new Ellipse2D.Float(x-r,y-r,2*r,2*r),false); }
                default -> throw new IllegalArgumentException(key);
            }
        }
        g.setStroke(new BasicStroke(5.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.translate(0,1.6);
        g.setColor(new Color(0x34122454,true));
        g.draw(glyph);
        g.translate(0,-1.6);
        g.setColor(Color.WHITE);
        g.draw(glyph);
        g.dispose();
        ImageIO.write(icon, "png", RES.resolve("drawable-nodpi/"+name+".png").toFile());
        // A transparent glyph lets the shortcut editor recolour the face cleanly.
        BufferedImage glyphImage = new BufferedImage(512,512,BufferedImage.TYPE_INT_ARGB);
        Graphics2D mask = glyphImage.createGraphics();
        mask.scale(5.12, 5.12);
        mask.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        mask.setStroke(new BasicStroke(5.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        mask.setColor(Color.WHITE);
        if (LUMI) mask.fill(relief(key,glyph));
        else mask.draw(glyph);
        mask.dispose();
        byte[] texels = new byte[4+512*512];
        texels[0] = (byte)palette;
        int offset=4;
        for(int y=0;y<512;y+=2) for(int x=0;x<512;x+=2) {
            for(int dy=0;dy<2;dy++) for(int dx=0;dx<2;dx++)
                texels[offset++]=(byte)(glyphImage.getRGB(x+dx,y+dy)>>>24);
        }
        masks.write(texels);
        ImageIO.write(glyphImage, "png", RES.resolve("drawable-nodpi/glyph_"+key+".png").toFile());
        DRAWABLES.append("    <item drawable=\"").append(name).append("\" />\n");
        for (String c: components) {
            String[] parts = c.split("/");
            String component = parts[0]+"/"+(parts[1].startsWith(".") ? parts[0] : "")+parts[1];
            if (!used.add(component)) continue;
            if (search.indexOf(parts[0]) < 0) search.append(" ").append(parts[0]);
            FILTER.append("    <item component=\"ComponentInfo{").append(component)
                    .append("}\" drawable=\"").append(name).append("\" />\n");
        }
        INDEX.append(name).append('|').append(label).append('|').append(search.toString().trim()).append('\n');
        if (!LUMI && count <= 22) {
            for (String id : new String[]{name,"glyph_"+key}) {
                Path png = Path.of("drawable-nodpi",id+".png");
                Files.copy(RES.resolve(png),BASE.resolve(png),StandardCopyOption.REPLACE_EXISTING);
            }
            if (count == 22) metadata(BASE);
        }
    }

    static void metadata(Path dest) throws Exception {
        String filter = FILTER + "</resources>\n";
        Files.writeString(dest.resolve("xml/appfilter.xml"),filter);
        Files.writeString(dest.resolveSibling("assets/appfilter.xml"),filter);
        Files.writeString(dest.resolveSibling("assets/aurora_index.txt"),INDEX);
        Files.writeString(dest.resolve("xml/drawable.xml"),DRAWABLES + "</resources>\n");
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectories(RES.resolve("drawable-nodpi"));
        Files.createDirectories(RES.resolve("xml"));
        Files.createDirectories(FULL.resolve("assets"));
        masks=Files.newOutputStream(FULL.resolve("shapes.raw"));
        tile("phone",MINT,"M 30 23 Q 20 24 24 40 Q 32 67 60 76 Q 77 80 77 65 L 62 56 L 54 62 Q 42 57 37 45 L 43 37 L 34 23 Z",
                "com.android.contacts/com.android.dialer.TwelveKeyDialer","com.google.android.dialer/.extensions.GoogleDialtactsActivity");
        tile("camera",LAKE,"M 24 34 L 33 34 L 40 25 L 60 25 L 67 34 L 73 34 Q 79 34 79 42 L 79 65 Q 79 73 71 73 L 29 73 Q 21 73 21 65 L 21 41 Q 21 34 24 34 Z O 50 52 13 M 69 43 L 70 43",
                "com.android.camera/.CameraActivity","com.android.camera2/com.android.camera.CameraLauncher","com.google.android.GoogleCamera/com.android.camera.CameraLauncher");
        tile("gallery",ROSE,"O 39 39 11 O 61 39 11 O 39 61 11 O 61 61 11",
                "com.vivo.gallery/com.android.gallery3d.vivo.GalleryTabActivity","com.google.android.apps.photos/.home.HomeActivity");
        tile("browser",SKY,"O 50 50 28 M 36 64 L 44 44 L 64 36 L 56 56 Z",
                "com.vivo.browser/.BrowserActivity","com.android.chrome/com.google.android.apps.chrome.Main");
        tile("music",LILAC,"O 33 65 9 O 62 59 9 M 42 65 L 42 33 L 71 26 L 71 59 M 42 44 L 71 37",
                "com.android.bbkmusic/.WidgetToTrackActivity","com.google.android.apps.youtube.music/.activities.MusicActivity");
        tile("weather",SUN,"M 34 72 Q 12 70 23 51 Q 28 44 36 45 Q 39 30 55 31 Q 74 31 73 51 Q 89 65 69 72 Z M 23 36 L 20 34 M 32 28 L 31 23 M 41 25 L 44 20",
                "com.vivo.weather/.WeatherMain");
        tile("messages",SKY,"M 31 27 L 69 27 Q 78 27 78 39 L 78 57 Q 78 68 67 68 L 48 68 L 32 78 L 32 68 Q 22 68 22 58 L 22 39 Q 22 27 31 27 Z M 37 47 L 38 47 M 49 47 L 50 47 M 61 47 L 62 47",
                "com.android.mms/.ui.ConversationList","com.google.android.apps.messaging/.ui.ConversationListActivity");
        tile("clock",LILAC,"O 50 50 27 M 50 33 L 50 51 L 62 57",
                "com.android.BBKClock/.Timer","com.google.android.deskclock/com.android.deskclock.DeskClock");
        tile("files",SUN,"M 22 32 Q 22 27 28 27 L 42 27 L 51 35 L 72 35 Q 78 35 78 42 L 78 66 Q 78 73 71 73 L 29 73 Q 22 73 22 66 Z M 23 45 L 76 45",
                "com.android.filemanager/.FileManagerActivity","com.google.android.documentsui/com.android.documentsui.LauncherActivity","com.google.android.apps.nbu.files/.home.HomeActivity");
        tile("settings",LAKE,"M 22 34 L 32 34 O 40 34 8 M 48 34 L 78 34 M 22 65 L 52 65 O 60 65 8 M 68 65 L 78 65",
                "com.android.settings/.Settings");
        tile("calendar",ROSE,"M 23 37 Q 23 29 31 29 L 69 29 Q 77 29 77 37 L 77 67 Q 77 75 69 75 L 31 75 Q 23 75 23 67 Z M 36 23 L 36 35 M 64 23 L 64 35 M 24 44 L 76 44 M 41 58 L 48 64 L 60 53",
                "com.bbk.calendar/.MainActivity","com.google.android.calendar/com.android.calendar.AllInOneActivity");
        tile("calculator",MINT,"M 25 35 L 43 35 M 34 26 L 34 44 M 57 35 L 75 35 M 27 58 L 41 72 M 27 72 L 41 58 M 57 60 L 75 60 M 57 70 L 75 70",
                "com.android.bbkcalculator/.Calculator","com.google.android.calculator/com.android.calculator2.Calculator");
        tile("contacts",SKY,"O 50 37 13 M 25 73 Q 26 56 50 56 Q 74 56 75 73 Z",
                "com.android.contacts/.DialtactsContactsEntryActivity","com.google.android.contacts/com.android.contacts.activities.PeopleActivity");
        tile("voice",ROSE,"M 23 45 L 23 55 M 34 34 L 34 66 M 45 21 L 45 79 M 56 39 L 56 61 M 67 30 L 67 70 M 78 45 L 78 55",
                "com.android.bbksoundrecorder/com.android.activity.ReclistActivity");
        tile("store",LILAC,"M 27 38 L 73 38 L 77 68 Q 77 76 68 76 L 32 76 Q 23 76 23 68 Z M 39 45 L 39 35 Q 39 23 50 23 Q 61 23 61 35 L 61 45",
                "com.bbk.appstore/.ui.AppStore","com.android.vending/.AssetBrowserActivity");
        tile("theme",SUN,"M 50 22 L 79 38 L 50 54 L 21 38 Z M 23 51 L 50 66 L 77 51 M 23 63 L 50 78 L 77 63",
                "com.bbk.theme/.Theme");
        tile("chat",MINT,"M 50 21 Q 54 46 77 49 Q 55 53 50 79 Q 45 53 23 49 Q 46 46 50 21 Z M 71 23 L 71 33 M 66 28 L 76 28",
                "com.openai.chatgpt/.MainActivity");
        tile("mail",SKY,"M 22 36 Q 22 29 29 29 L 71 29 Q 78 29 78 36 L 78 65 Q 78 72 71 72 L 29 72 Q 22 72 22 65 Z M 24 35 L 50 54 L 76 35",
                "com.vivo.email/.activity.Welcome","com.google.android.gm/.ConversationListActivityGmail");
        tile("video",ROSE,"O 50 50 28 M 43 36 L 63 50 L 43 64 Z",
                "com.google.android.youtube/.app.honeycomb.Shell$HomeActivity");
        tile("maps",MINT,"O 50 42 8 M 50 79 Q 28 56 28 42 Q 28 21 50 21 Q 72 21 72 42 Q 72 56 50 79 Z",
                "com.google.android.apps.maps/com.google.android.maps.MapsActivity");
        tile("kai",LILAC,"M 29 28 L 29 72 M 67 26 L 40 50 L 67 74 M 57 50 L 74 64",
                "com.kaiserdev.geminitrigger/.InfoActivity");
        tile("search",LAKE,"O 45 45 22 M 61 61 L 77 77",
                "com.kaiserdev.geminitrigger/.ScreenSearchActivity","com.google.android.googlequicksearchbox/.SearchActivity");
        tile("telegram",SKY,"M 19 46 L 80 23 L 67 77 L 46 61 L 35 71 L 35 53 Z M 35 53 L 64 36 L 46 61",
                "org.telegram.messenger/.DefaultIcon","org.telegram.messenger.web/org.telegram.messenger.PremiumIcon","org.telegram.messenger/org.telegram.ui.LaunchActivity","org.telegram.messenger.web/org.telegram.ui.LaunchActivity",
                "org.thunderdog.challegram/.MainActivity","tw.nekomimi.nekogram/org.telegram.ui.LaunchActivity");
        tile("call",MINT,"M 37 74 L 22 78 L 26 62 Q 14 29 46 23 Q 77 19 78 49 Q 76 81 37 74 Z M 39 40 Q 44 56 60 59",
                "com.whatsapp/.Main","com.whatsapp.w4b/com.whatsapp.Main","com.viber.voip/.WelcomeActivity");
        tile("social",SKY,"O 37 39 10 O 65 39 8 M 19 69 Q 20 53 37 53 Q 55 53 55 69 M 57 54 Q 79 51 80 68",
                "com.vkontakte.android/com.vk.android.launcher.icons.IconAlias.DefaultIcon","com.vkontakte.android/.MainActivity","ru.ok.android/.ui.activity.MainActivity");
        tile("notes",SUN,"M 26 30 Q 26 23 34 23 L 65 23 Q 73 23 73 31 L 73 60 L 56 77 L 34 77 Q 26 77 26 69 Z M 73 60 L 56 60 L 56 77 M 38 37 L 61 37 M 38 48 L 53 48",
                "com.android.notes/.Notes","com.google.android.keep/.activities.BrowseActivity","com.miui.notes/.ui.NotesListActivity");
        tile("drive",MINT,"M 23 31 Q 23 25 30 25 L 70 25 Q 77 25 77 31 L 77 69 Q 77 75 70 75 L 30 75 Q 23 75 23 69 Z M 23 54 L 38 54 L 42 61 L 58 61 L 62 54 L 77 54 M 50 34 L 50 49 M 41 41 L 50 50 L 59 41",
                "com.google.android.apps.docs/.app.NewMainProxyActivity","ru.yandex.disk/.DefaultIcon","ru.yandex.disk/.MainActivity");
        tile("wallet",LAKE,"M 74 40 L 74 34 L 31 34 Q 22 34 22 43 L 22 65 Q 22 74 31 74 L 74 74 L 74 66 M 24 39 L 24 32 L 62 23 L 64 33 M 78 46 L 61 46 Q 51 46 51 55 Q 51 64 61 64 L 78 64 Z M 63 55 L 65 55",
                "com.google.android.apps.walletnfcrel/com.google.android.apps.wallet.GooglePayActivity","com.vivo.wallet/.StartPageActivity","com.google.android.apps.walletnfcrel/com.google.commerce.tapandpay.android.cardlist.CardListActivity");
        tile("compass",ROSE,"O 50 50 28 M 50 32 L 64 66 L 50 57 L 36 66 Z",
                "com.vivo.compass/.CalibrationActivity","ru.yandex.yandexnavi/.ui.NavigatorActivity");
        tile("games",LILAC,"M 21 59 Q 23 30 36 30 L 64 30 Q 77 30 79 59 Q 80 80 66 66 L 59 59 L 41 59 L 34 66 Q 20 80 21 59 Z M 31 45 L 43 45 M 37 39 L 37 51 M 60 48 L 61 48 M 67 41 L 68 41",
                "com.vivo.game/.ui.LogoActivity","com.google.android.play.games/.ui.destination.main.MainActivity");
        tile("transfer",SKY,"M 24 39 L 75 39 L 62 25 M 76 61 L 25 61 L 38 75",
                "com.vivo.easyshare/.activity.SplashScreenActivity","com.xiaomi.midrop/.MainActivity");
        tile("shield",MINT,"M 50 21 Q 64 30 75 30 Q 76 66 50 79 Q 24 66 25 30 Q 36 30 50 21 Z M 38 49 L 46 57 L 62 41",
                "com.google.android.apps.safetyhub/.LauncherActivity","com.miui.securitycenter/.Main","com.iqoo.secure/.MainActivity");
        tile("books",SUN,"M 50 34 Q 40 25 22 28 L 22 66 Q 40 64 50 73 Q 60 64 78 66 L 78 28 Q 60 25 50 34 Z M 50 34 L 50 73",
                "com.google.android.apps.books/.app.BooksActivity");
        tile("tunes",MINT,"M 23 57 L 23 48 Q 23 22 50 22 Q 77 22 77 48 L 77 57 M 23 51 L 36 51 L 36 73 Q 23 73 23 63 Z M 77 51 L 64 51 L 64 73 Q 77 73 77 63 Z",
                "com.spotify.music/.MainActivity","ru.yandex.music/.main.MainScreenActivity","ru.yandex.music/.main.MainActivity");
        tile("chatroom",LILAC,"M 43 58 L 36 58 L 25 67 L 25 57 Q 18 55 18 48 L 18 34 Q 18 26 26 26 L 52 26 Q 60 26 60 34 L 60 42 M 46 50 Q 46 44 52 44 L 75 44 Q 81 44 81 50 L 81 63 Q 81 68 75 68 L 75 76 L 64 68 L 52 68 Q 46 68 46 62 Z",
                "com.tencent.mm/.ui.LauncherUI","com.discord/.main.MainActivity","ru.oneme.app/.MainActivity");
        tile("shorts",LAKE,"M 30 32 Q 30 22 40 22 L 60 22 Q 70 22 70 32 L 70 68 Q 70 78 60 78 L 40 78 Q 30 78 30 68 Z M 45 39 L 59 48 L 45 57 Z M 46 68 L 54 68",
                "com.zhiliaoapp.musically/com.ss.android.ugc.aweme.splash.SplashActivity","com.ss.android.ugc.aweme/.splash.SplashActivity");
        tile("shop",ROSE,"M 20 26 L 28 26 L 36 59 L 69 59 L 77 36 L 31 36 M 45 45 L 63 45 O 41 72 3 O 65 72 3",
                "ru.ozon.app.android/.MainActivity","com.wildberries.ru/.MainActivity","com.taobao.taobao/com.taobao.tao.welcome.Welcome");
        tile("assistant",LILAC,"M 32 41 L 32 34 Q 32 18 50 18 Q 68 18 68 34 L 68 41 M 24 48 Q 24 39 33 39 L 67 39 Q 76 39 76 48 L 76 64 Q 76 73 67 73 L 33 73 Q 24 73 24 64 Z M 40 53 L 40 59 M 60 53 L 60 59",
                "com.google.android.apps.bard/.shellapp.BardEntryPointActivity","com.deepseek.chat/.MainActivity","com.anthropic.claude/.mainactivity.MainActivity");
        tile("translate",SKY,"M 21 33 L 53 33 M 37 23 L 37 33 M 48 34 Q 43 51 24 62 M 29 42 Q 33 51 45 57 M 47 76 L 62 39 L 78 76 M 53 64 L 72 64",
                "com.google.android.apps.translate/.TranslateActivity");
        tile("health",ROSE,"M 50 77 Q 20 56 21 40 Q 23 15 50 33 Q 77 15 79 40 Q 80 56 50 77 Z M 31 50 L 41 50 L 46 41 L 53 58 L 58 50 L 68 50",
                "com.vivo.health/.main.activity.GuideActivity","com.google.android.apps.fitness/.MainActivity","com.xiaomi.wearable/.MainActivity");
        tile("lens",SKY,"M 22 39 L 22 30 Q 22 22 30 22 L 39 22 M 61 22 L 70 22 Q 78 22 78 30 L 78 39 M 78 61 L 78 70 Q 78 78 70 78 L 61 78 M 39 78 L 30 78 Q 22 78 22 70 L 22 61 O 50 50 13",
                "com.google.ar.lens/com.google.vr.apps.ornament.app.MainActivity");
        tile("bank",LAKE,"M 20 40 L 50 22 L 80 40 Z M 31 50 L 31 66 M 50 50 L 50 66 M 69 50 L 69 66 M 23 76 L 77 76",
                "ru.sberbankmobile/.MainActivity","com.idamob.tinkoff.android/.activities.MainActivity");
        tile("taxi",SUN,"M 28 46 L 36 29 L 64 29 L 72 46 M 22 55 Q 22 46 31 46 L 69 46 Q 78 46 78 55 L 78 67 L 22 67 Z M 31 67 L 31 74 M 69 67 L 69 74 M 33 56 L 38 56 M 62 56 L 67 56",
                "ru.yandex.taxi/com.yandex.go.activity.alias.PromotionMainActivityAlias","ru.yandex.taxi/.ui.start.StartActivity","com.ubercab/.presidio.app.core.root.RootActivity");
        tile("cloud",SKY,"M 34 67 Q 14 65 22 48 Q 25 42 35 42 Q 42 18 62 30 Q 70 35 70 45 Q 88 47 78 63 Q 75 67 67 67 M 50 77 L 50 45 M 39 56 L 50 45 L 61 56",
                "com.bbk.cloud/.MainActivity","com.dropbox.android/.activity.LoginOrNewAcctActivity");
        var lines = Files.readAllLines(META.resolve("catalog.txt"));
        var paths = Files.readAllLines(META.resolve("paths.txt"));
        if (lines.size()!=116 || paths.size()!=116) throw new IllegalStateException("Invalid extension");
        for (int i=0;i<lines.size();i++) {
            String[] d=lines.get(i).split("[|]",-1);
            label=d[2];
            aliases=d[3];
            tile("x_"+d[0].replace('-','_'),Integer.parseInt(d[1]),paths.get(i),d[4].split(" "));
        }
        if (count != 160) throw new IllegalStateException("Invalid total");
        masks.close();
        metadata(RES);
        Files.copy(META.resolve("Lucide-LICENSE.txt"),FULL.resolve("assets/Lucide-LICENSE.txt"),StandardCopyOption.REPLACE_EXISTING);
        System.out.println((LUMI?"Lumi":"Aurora")+" "+count+" icons / "+used.size()+" activity mappings");
    }
}
