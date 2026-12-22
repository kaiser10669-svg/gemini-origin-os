package com.kaiserdev.geminitrigger;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Built-in original 73 Anime artwork pack (48 Chibi everyday characters + 17 Mecha, Sky-Pirates & Heroes
 * + 8 corner-peeking mini chibi mascots) PLUS two offline-bundled native OriginOS/Android Icon Pack APKs:
 *   - ru.kaistudio.anime ("Аниме Чиби")
 *   - ru.kaistudio.animeheroes ("Аниме Меха и Пираты")
 */
final class AnimeChibiPack {
    static final String PACK_NAME = "Аниме · 73";
    static final String PKG_CHIBI = "ru.kaistudio.anime";
    static final String PKG_HEROES = "ru.kaistudio.animeheroes";
    static final int NATIVE_PACK_VERSION = 3;
    private static final String FILE_CHIBI = "anime_chibi.apk";
    private static final String FILE_HEROES = "anime_heroes.apk";

    static final int CAT_ALL = 0;
    static final int CAT_CHIBI = 1;
    static final int CAT_MECHA = 2;
    static final int CAT_PIRATES = 3;
    static final int CAT_MASCOTS = 4;
    static final String[] CAT_NAMES = {"Все 73", "Чиби", "Меха", "Пираты", "Маскоты"};

    /** All 73 browsable original artworks: 48 everyday chibi + 6 sky-pirates + 9 mecha/pilots + 2 shinobi/spirit + 8 mascots. */
    static final int[] IDS = {
            // Wave 1: 24 core system & daily apps (indices 0..23)
            R.drawable.anime_phone,
            R.drawable.anime_camera,
            R.drawable.anime_gallery,
            R.drawable.anime_browser,
            R.drawable.anime_music,
            R.drawable.anime_messages,
            R.drawable.anime_settings,
            R.drawable.anime_calendar,
            R.drawable.anime_clock,
            R.drawable.anime_files,
            R.drawable.anime_mail,
            R.drawable.anime_store,
            R.drawable.anime_maps,
            R.drawable.anime_video,
            R.drawable.anime_contacts,
            R.drawable.anime_calculator,
            R.drawable.anime_notes,
            R.drawable.anime_weather,
            R.drawable.anime_telegram,
            R.drawable.anime_ai,
            R.drawable.anime_shield,
            R.drawable.anime_game,
            R.drawable.anime_bank,
            R.drawable.anime_search,
            // Wave 2: 24 extended everyday & power-user categories (indices 24..47)
            R.drawable.anime_whatsapp,
            R.drawable.anime_social,
            R.drawable.anime_vpn,
            R.drawable.anime_translate,
            R.drawable.anime_smarthome,
            R.drawable.anime_delivery,
            R.drawable.anime_grocery,
            R.drawable.anime_parcel,
            R.drawable.anime_taxi,
            R.drawable.anime_wifi,
            R.drawable.anime_tv,
            R.drawable.anime_terminal,
            R.drawable.anime_battery,
            R.drawable.anime_watch,
            R.drawable.anime_books,
            R.drawable.anime_cloud,
            R.drawable.anime_qr,
            R.drawable.anime_invest,
            R.drawable.anime_health,
            R.drawable.anime_mobile,
            R.drawable.anime_stars,
            R.drawable.anime_mic,
            R.drawable.anime_videoedit,
            R.drawable.anime_2fa,
            // Wave 3a: 6 Sky-Pirates & Adventure Heroes (indices 48..53)
            R.drawable.anime_pirate_captain,
            R.drawable.anime_pirate_fencer,
            R.drawable.anime_pirate_sailor,
            R.drawable.anime_pirate_engineer,
            R.drawable.anime_pirate_mage,
            R.drawable.anime_pirate_otter,
            // Wave 3b: 9 SD Mecha & Space Pilots (indices 54..62)
            R.drawable.anime_mecha_cobalt,
            R.drawable.anime_mecha_emerald,
            R.drawable.anime_mecha_crimson_wing,
            R.drawable.anime_mecha_angel,
            R.drawable.anime_mecha_cyber,
            R.drawable.anime_mecha_pilot,
            R.drawable.anime_mecha_crimson,
            R.drawable.anime_mecha_pilotboy,
            R.drawable.anime_mecha_commander,
            // Wave 3c: 2 Shinobi & Guardian Spirit (indices 63..64)
            R.drawable.anime_shinobi_toad,
            R.drawable.anime_samurai_spiritdog,
            // 8 standalone chibi mascot portraits (indices 65..72)
            R.drawable.anime_peek_neko,
            R.drawable.anime_peek_fox,
            R.drawable.anime_peek_cyber,
            R.drawable.anime_peek_sakura,
            R.drawable.anime_peek_bunny,
            R.drawable.anime_peek_dragon,
            R.drawable.anime_peek_wolf,
            R.drawable.anime_peek_witch
    };

    static final String[] LABELS = {
            // Wave 1 (24)
            "Телефон", "Камера", "Галерея", "Браузер", "Музыка", "Сообщения",
            "Настройки", "Календарь", "Часы", "Файлы", "Почта", "Магазин",
            "Карты", "Видео", "Контакты", "Калькулятор", "Заметки", "Погода",
            "Telegram", "ИИ-ассистент", "Защита", "Игры", "Банк", "Поиск",
            // Wave 2 (24)
            "WhatsApp и чат", "Соцсети", "VPN и прокси", "Переводчик", "Умный дом", "Доставка еды",
            "Продукты", "Посылки и маркет", "Такси и поездки", "Wi-Fi и роутер", "ТВ и кино", "Терминал и код",
            "Батарея", "Умные часы", "Книги и PDF", "Облако", "QR-сканер", "Инвестиции",
            "Здоровье", "Связь и оператор", "Космос и темы", "Голос и микрофон", "Видеоредактор", "2FA и ключи",
            // Wave 3a: Sky-Pirates (6)
            "Пират · Капитан", "Пират · Корсар", "Пират · Матрос", "Пират · Инженер", "Пират · Маг моря", "Пират · Выдра",
            // Wave 3b: SD Mecha & Pilots (9)
            "Меха · Самурай", "Меха · Разведчик", "Меха · Алый крылатый", "Меха · Звёздный ангел",
            "Меха · Кибер-щит", "Меха · Пилот", "Меха · Красный ас", "Меха · Космопилот", "Меха · Командир",
            // Wave 3c: Shinobi & Spirit (2)
            "Шиноби · Свиток", "Дух · Белый пёс",
            // 8 Mascots
            "Маскот · Кошечка", "Маскот · Кицунэ", "Маскот · Кибер", "Маскот · Сакура",
            "Маскот · Зайка", "Маскот · Дракошка", "Маскот · Волк", "Маскот · Ведьмочка"
    };

    private static final String[] KEYWORDS = {
            // Wave 1
            "телефон звонки вызов phone dialer call neko",
            "камера фото camera photo gcam",
            "галерея фото снимки gallery photos album",
            "браузер интернет chrome browser yandex firefox opera brave",
            "музыка аудио плеер music audio spotify sound",
            "сообщения смс чат messages sms chat",
            "настройки система параметры settings gear",
            "календарь расписание дата calendar date schedule",
            "часы будильник таймер clock alarm timer",
            "файлы проводник папки files manager explorer",
            "почта письма email mail gmail outlook",
            "магазин маркет play store appstore rustore",
            "карты навигатор маршрут maps navigation 2gis",
            "видео youtube видеоплеер video youtube",
            "контакты люди книга contacts people address",
            "калькулятор расчёт calculator math",
            "заметки блокнот текст notes keep memo",
            "погода прогноз солнце weather forecast",
            "telegram телеграм телега мессенджер messenger",
            "ии ассистент нейросеть ai kaiassist gemini chatgpt gpt claude grok",
            "защита безопасность shield security imanager antivirus",
            "игры геймпад game games steam play",
            "банк финансы кошелёк bank wallet sber tinkoff tbank alfa vtb",
            "поиск гугл яндекс search google yandex detective",
            // Wave 2
            "whatsapp ватсап viber чат звонки chat messenger discord",
            "соцсети вк вконтакте инстаграм social vk instagram photo hearts",
            "впн прокси vpn proxy amnezia hiddify v2ray wireguard ninja",
            "переводчик перевод языки translate translator language",
            "умный дом розетки лампы smart home iot mihome tuya alice",
            "доставка еды еда кафе ресторан food delivery bento burger kfc sushi",
            "продукты супермаркет магазин корзина grocery market magnit lenta pyaterochka",
            "посылки маркетплейс озон вб авито сдэк parcel ozon wildberries avito aliexpress delivery",
            "такси поездки поезд ржд taxi ride uber yandex go train",
            "вайфай роутер сеть интернет скорость wifi router keenetic tplink speedtest",
            "тв кино кинопоиск пульт iptv tv cinema remote anixart movie",
            "терминал код хакер shizuku termux terminal code adb macrodroid",
            "батарея заряд аккумулятор мониторинг battery power aida64 accubattery",
            "умные часы браслет wearables watch smartwatch galaxy wear",
            "книги читалка пдф манга books pdf reader office wps",
            "облако диск бэкап cloud drive disk immich sync",
            "сканер куар нфс qr barcode scanner nfc checkscan",
            "инвестиции акции крипта биржа invest stocks crypto trading kucoin",
            "здоровье медицина пульс спорт фитнес health heart fitness medical",
            "связь оператор мегафон теле2 мтс сим mobile carrier megafon tele2",
            "космос звёзды луна темы обои stars astronomy stellarium theme",
            "голос микрофон диктофон музыка ии mic voice recorder suno alice",
            "видеоредактор фоторедактор тикток монтаж video editor tiktok reels brush",
            "пароли ключи 2fa аутентификатор otp authenticator key vault password",
            // Wave 3a: Sky-Pirates
            "пират капитан море компас подзорная труба pirate captain adventure",
            "пират корсар мечник сабля pirate corsair fencer sword",
            "пират матрос попугай pirate sailor parrot",
            "пират инженер стимпанк ключ pirate engineer steampunk wrench",
            "пират маг моря принцесса трезубец pirate ocean mage trident",
            "пират выдра сундук сокровища pirate otter treasure gold",
            // Wave 3b: SD Mecha
            "меха робот самурай катана гандам mecha robot samurai katana cobalt",
            "меха робот разведчик зелёный mecha robot emerald scout jetpack",
            "меха робот красный крылья mecha robot crimson wing ace",
            "меха робот ангел крылья копьё mecha robot angel starlight wings",
            "меха робот кибер щит фиолетовый mecha robot cyber dark shield",
            "меха пилот космос шлем mecha pilot girl space helmet",
            "меха красный ас космос mecha robot crimson red space",
            "меха космопилот парень шлем mecha pilot boy space suit",
            "меха командир флота карта mecha commander space fleet",
            // Wave 3c: Shinobi & Spirit
            "шиноби ниндзя жаба свиток shinobi ninja toad scroll",
            "дух белый пёс самурай собака spirit dog guardian samurai fluffy",
            // 8 Mascots
            "маскот кошечка неко neko cat girl mascot peek",
            "маскот лисичка кицунэ fox kitsune mascot peek",
            "маскот кибер наушники cyber headphones mascot peek",
            "маскот сакура цветок sakura pink girl mascot peek",
            "маскот зайка кролик ушки bunny rabbit girl mascot peek",
            "маскот дракошка дракон рожки dragon girl mascot peek",
            "маскот волк волчонок wolf boy mascot peek",
            "маскот ведьмочка шляпа магия witch hat girl mascot peek"
    };

    static final int[] PEEK_IDS = {
            R.drawable.anime_peek_neko,
            R.drawable.anime_peek_fox,
            R.drawable.anime_peek_cyber,
            R.drawable.anime_peek_sakura,
            R.drawable.anime_peek_bunny,
            R.drawable.anime_peek_dragon,
            R.drawable.anime_peek_wolf,
            R.drawable.anime_peek_witch,
            R.drawable.anime_peek_otter,
            R.drawable.anime_peek_dog,
            R.drawable.anime_peek_captain,
            R.drawable.anime_peek_mage,
            R.drawable.anime_peek_mecha,
            R.drawable.anime_peek_angel,
            R.drawable.anime_peek_darkmecha,
            R.drawable.anime_peek_pilot,
            R.drawable.anime_peek_starmage,
            R.drawable.anime_peek_fairy,
            R.drawable.anime_peek_detective,
            R.drawable.anime_peek_pink,
            R.drawable.anime_peek_mint,
            R.drawable.anime_peek_music,
            R.drawable.anime_peek_catcal,
            R.drawable.anime_peek_knight
    };

    private static final Map<String, Integer> EXACT_PKG = new HashMap<>();

    static {
        // Strict 1-to-1 zero-duplicate assignment: each of our 65 unique anime characters maps
        // to ONE flagship app (or strictly mutually-exclusive OEM system counterparts).
        // All remaining apps automatically keep their unmistakable real brand icon inside an
        // anime circle + 1 of 24 unique corner-peeking chibi mascots!
        reg(R.drawable.anime_phone,
                "com.android.dialer", "com.google.android.dialer", "com.vivo.dialer",
                "com.samsung.android.dialer", "com.oplus.dialer", "com.coloros.dialer");
        reg(R.drawable.anime_camera,
                "com.android.camera", "com.android.camera2", "com.vivo.camera",
                "com.oplus.camera", "com.coloros.camera", "com.sec.android.app.camera");
        reg(R.drawable.anime_gallery,
                "com.vivo.gallery", "com.coloros.gallery3d", "com.android.gallery3d", "com.sec.android.gallery3d");
        reg(R.drawable.anime_music,
                "com.android.bbkmusic", "com.heytap.music", "com.sec.android.app.music");
        reg(R.drawable.anime_messages,
                "com.android.mms", "com.samsung.android.messaging");
        reg(R.drawable.anime_settings, "com.android.settings");
        reg(R.drawable.anime_calendar,
                "com.bbk.calendar", "com.coloros.calendar", "com.samsung.android.calendar", "com.google.android.calendar");
        reg(R.drawable.anime_clock,
                "com.android.BBKClock", "com.android.deskclock", "com.google.android.deskclock",
                "com.coloros.alarmclock", "com.sec.android.app.clockpackage");
        reg(R.drawable.anime_files,
                "com.android.filemanager", "com.coloros.filemanager", "com.sec.android.app.myfiles",
                "com.google.android.documentsui");
        reg(R.drawable.anime_calculator,
                "com.android.bbkcalculator", "com.google.android.calculator",
                "com.coloros.calculator", "com.sec.android.app.popupcalculator");
        reg(R.drawable.anime_notes,
                "com.android.notes", "com.vivo.notes", "com.coloros.note", "com.samsung.android.app.notes");
        reg(R.drawable.anime_weather,
                "com.vivo.weather", "com.coloros.weather2", "com.sec.android.daemonapp");
        reg(R.drawable.anime_shield,
                "com.iqoo.secure", "com.vivo.imanager", "com.coloros.phonemanager", "com.miui.securitycenter");
        reg(R.drawable.anime_mic, "com.android.bbksoundrecorder", "com.google.android.apps.recorder");
        reg(R.drawable.anime_health, "com.vivo.health");
        reg(R.drawable.anime_stars, "com.bbk.theme");
        reg(R.drawable.anime_game, "com.vivo.game", "com.oplus.games", "com.google.android.play.games");

        // Strictly 1-to-1 flagship third-party & Google apps (zero repeats!)
        reg(R.drawable.anime_browser, "com.android.chrome");
        reg(R.drawable.anime_pirate_captain, "com.yandex.browser");
        reg(R.drawable.anime_mail, "com.google.android.gm");
        reg(R.drawable.anime_store, "com.android.vending");
        reg(R.drawable.anime_samurai_spiritdog, "ru.vk.store");
        reg(R.drawable.anime_maps, "ru.yandex.yandexmaps");
        reg(R.drawable.anime_pirate_fencer, "com.google.android.apps.maps");
        reg(R.drawable.anime_video, "com.google.android.youtube");
        reg(R.drawable.anime_tv, "ru.kinopoisk");
        reg(R.drawable.anime_mecha_crimson, "com.vk.vkvideo");
        reg(R.drawable.anime_telegram, "org.telegram.messenger");
        reg(R.drawable.anime_whatsapp, "com.whatsapp");
        reg(R.drawable.anime_social, "com.vkontakte.android");
        reg(R.drawable.anime_ai, "com.kaiserdev.geminitrigger");
        reg(R.drawable.anime_mecha_angel, "com.openai.chatgpt");
        reg(R.drawable.anime_mecha_cobalt, "com.google.android.apps.bard");
        reg(R.drawable.anime_mecha_commander, "ai.perplexity.app.android");
        reg(R.drawable.anime_mecha_crimson_wing, "ai.x.grok");
        reg(R.drawable.anime_search, "com.google.android.googlequicksearchbox");
        reg(R.drawable.anime_mecha_pilot, "com.google.android.apps.photos");
        reg(R.drawable.anime_mecha_pilotboy, "com.google.android.apps.docs");
        reg(R.drawable.anime_cloud, "ru.yandex.disk");
        reg(R.drawable.anime_pirate_mage, "ru.yandex.music");
        reg(R.drawable.anime_translate, "com.google.android.apps.translate");
        reg(R.drawable.anime_shinobi_toad, "com.niven.translator");
        reg(R.drawable.anime_bank, "ru.sberbankmobile");
        reg(R.drawable.anime_invest, "com.idamob.tinkoff.android");
        reg(R.drawable.anime_vpn, "org.amnezia.vpn");
        reg(R.drawable.anime_mecha_cyber, "app.hiddify.com");
        reg(R.drawable.anime_mecha_emerald, "com.kaiser.vedavpn");
        reg(R.drawable.anime_smarthome, "com.xiaomi.smarthome");
        reg(R.drawable.anime_delivery, "ru.foodfox.client");
        reg(R.drawable.anime_grocery, "ru.pyaterochka.app.browser");
        reg(R.drawable.anime_parcel, "ru.ozon.app.android");
        reg(R.drawable.anime_pirate_otter, "com.wildberries.ru");
        reg(R.drawable.anime_pirate_sailor, "com.avito.android");
        reg(R.drawable.anime_taxi, "ru.yandex.taxi");
        reg(R.drawable.anime_wifi, "com.keenetic.kn");
        reg(R.drawable.anime_terminal, "com.termux");
        reg(R.drawable.anime_pirate_engineer, "moe.shizuku.privileged.api");
        reg(R.drawable.anime_battery, "com.digibites.accubattery");
        reg(R.drawable.anime_watch, "com.samsung.android.app.watchmanager");
        reg(R.drawable.anime_books, "com.chaozh.iReader");
        reg(R.drawable.anime_qr, "qrcodescanner.barcodescanner.qrscanner.qrcodereader");
        reg(R.drawable.anime_mobile, "ru.megafon.mlk");
        reg(R.drawable.anime_videoedit, "com.ss.android.ugc.aweme");
        reg(R.drawable.anime_2fa, "com.google.android.apps.authenticator2");
    }

    private static void reg(int resId, String... pkgs) {
        for (String p : pkgs) EXACT_PKG.put(p, resId);
    }

    static int match(ComponentName cmp) {
        if (cmp == null) return 0;
        String pkg = cmp.getPackageName();
        String cls = cmp.getClassName() != null ? cmp.getClassName().toLowerCase(Locale.ROOT) : "";
        if ("com.android.contacts".equals(pkg)) {
            if (cls.contains("contactsentry") || cls.contains("people")) {
                return R.drawable.anime_contacts;
            }
            if (cls.contains("twelvekey") || cls.contains("dialer") || cls.contains("phone") || cls.contains("call")) {
                return R.drawable.anime_phone;
            }
            return R.drawable.anime_contacts;
        }
        if ("com.kaiserdev.geminitrigger".equals(pkg) && cls.contains("screensearch")) {
            return 0;
        }
        Integer exact = EXACT_PKG.get(pkg);
        return exact != null ? exact : 0;
    }

    static int peekDrawableId(String pkg, boolean sakuraMode) {
        int hash = pkg != null ? (pkg.hashCode() & 0x7fffffff) : 0;
        int idx = (hash + (sakuraMode ? 3 : 0)) % PEEK_IDS.length;
        return PEEK_IDS[idx];
    }

    static List<Integer> idList() {
        return filterIds(CAT_ALL);
    }

    static List<Integer> filterIds(int category) {
        List<Integer> out = new ArrayList<>();
        int start = 0, end = IDS.length;
        if (category == CAT_CHIBI) { start = 0; end = 48; }
        else if (category == CAT_PIRATES) { start = 48; end = 54; }
        else if (category == CAT_MECHA) { start = 54; end = 65; }
        else if (category == CAT_MASCOTS) { start = 65; end = IDS.length; }
        for (int i = start; i < end && i < IDS.length; i++) out.add(IDS[i]);
        return out;
    }

    static Map<Integer, String> labelMap() {
        Map<Integer, String> map = new HashMap<>(IDS.length);
        for (int i = 0; i < IDS.length; i++) map.put(IDS[i], LABELS[i]);
        return map;
    }

    static Map<Integer, String> termMap() {
        Map<Integer, String> map = new HashMap<>(IDS.length);
        for (int i = 0; i < IDS.length; i++) map.put(IDS[i], KEYWORDS[i]);
        return map;
    }

    static String labelOf(int resId) {
        for (int i = 0; i < IDS.length; i++) {
            if (IDS[i] == resId) return LABELS[i];
        }
        return "";
    }

    /** Checks whether the latest version of our companion native OriginOS/Android Icon Pack APK is installed. */
    static boolean isNativePackInstalled(Context c, String pkg) {
        try {
            return c.getPackageManager().getPackageInfo(pkg, 0).getLongVersionCode() >= NATIVE_PACK_VERSION;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }

    static Uri installUri(boolean heroes) {
        return new Uri.Builder()
                .scheme("content")
                .authority(UpdateFileProvider.AUTHORITY)
                .appendPath(heroes ? FILE_HEROES : FILE_CHIBI)
                .build();
    }

    static File resolveInstallUri(Context c, Uri uri) {
        if (uri == null) return null;
        if (installUri(false).equals(uri)) return new File(c.getFilesDir(), FILE_CHIBI);
        if (installUri(true).equals(uri)) return new File(c.getFilesDir(), FILE_HEROES);
        return null;
    }

    /** Extracts the bundled native Icon Pack APK from assets/packs/ to filesDir for 1-tap Android install. */
    static Uri prepareInstallApk(Context c, boolean heroes) {
        String name = heroes ? FILE_HEROES : FILE_CHIBI;
        File out = new File(c.getFilesDir(), name);
        File tmp = new File(c.getFilesDir(), name + ".tmp");
        try (InputStream in = c.getAssets().open("packs/" + name);
             FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] buf = new byte[32768];
            for (int n; (n = in.read(buf)) != -1; ) fos.write(buf, 0, n);
            fos.getFD().sync();
            if (out.exists()) out.delete();
            if (!tmp.renameTo(out)) return null;
            return installUri(heroes);
        } catch (Throwable ignored) {
            tmp.delete();
            return null;
        }
    }
}
