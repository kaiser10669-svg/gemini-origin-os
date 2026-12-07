package com.kaiserdev.geminitrigger;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Curated Vivo-flagship AI Studio presets + 100% offline Russian-to-English
 * photographic prompt translator for Realistic Vision 5.1 CLIP Text Encoder.
 */
public final class AiPromptPresets {

    public static final int STUDIO_ERASER = 0;
    public static final int STUDIO_SCENE = 1;
    public static final int STUDIO_REPLACE = 2;
    public static final int STUDIO_STYLE = 3;

    public static final String NEGATIVE_DEFAULT =
            "blurry, deformed, distorted face, bad anatomy, extra limbs, duplicate, ugly, "
                    + "watermark, text, logo, oversaturated, low quality, plastic skin, artifacts";

    public static final String NEGATIVE_ANIME =
            "blurry, deformed, bad anatomy, extra limbs, watermark, text, low quality, messy lines";

    public static final class Preset {
        public final String chipLabel;
        public final String ruHint;
        public final String enPrompt;
        public final String enNegative;
        public final float defaultStrength;

        Preset(String chipLabel, String ruHint, String enPrompt, String enNegative, float defaultStrength) {
            this.chipLabel = chipLabel;
            this.ruHint = ruHint;
            this.enPrompt = enPrompt;
            this.enNegative = enNegative;
            this.defaultStrength = defaultStrength;
        }
    }

    public static final Preset[] SCENE_PRESETS = new Preset[]{
            new Preset(
                    "Космос",
                    "В космосе среди звёзд, туманности и планеты Земля",
                    "vibrant colorful outer space galaxy background, luminous cyan blue and magenta violet cosmic nebula clouds, thousands of bright twinkling stars, glowing blue planet Earth horizon curvature below, dramatic sci-fi ambient lighting, sharp 8k raw photography",
                    NEGATIVE_DEFAULT + ", solid black, empty void, pitch dark", 1.0f
            ),
            new Preset(
                    "Киберпанк",
                    "Ночной киберпанк Токио с неоном и отражениями",
                    "futuristic cyberpunk Tokyo street at night background, glowing cyan and magenta neon signs, rain wet reflections, cinematic shallow depth of field bokeh, 8k photorealistic photo",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Пляж закат",
                    "Тропический пляж на золотом закате с океаном",
                    "tropical paradise ocean beach at golden hour sunset, warm sunlight glow, gentle turquoise waves, palm trees silhouette, dreamy clouds, natural DSLR travel photography",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Альпы",
                    "Заснеженные горы Альпы и ясное зимнее небо",
                    "majestic snow-capped Swiss Alps mountain peaks background, crisp bright winter sunlight, dramatic alpine sky, natural cold daylight, epic 8k landscape photography",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Осень",
                    "Золотой осенний парк с падающими листьями",
                    "golden autumn park alley background, vibrant orange and gold maple leaves falling, warm golden hour sunlight, creamy telephoto bokeh, photorealistic photography",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Студия",
                    "Премиальная тёмная фотостудия с контровым светом",
                    "luxury dark editorial portrait photography studio backdrop, soft dramatic rim lighting, subtle charcoal obsidian gradient background, Leica 85mm f1.4 sharp photo",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Дубай",
                    "Вечерний Дубай, небоскрёбы и огни марины",
                    "Dubai marina luxury skyline at twilight dusk, glowing modern glass skyscrapers, yacht harbor water reflections, warm evening city lights, ultra sharp photo",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Сияние",
                    "Северное сияние в арктическом звёздном небе",
                    "vivid emerald green and purple aurora borealis northern lights in starry arctic night sky, snowy fjords, magical cold atmospheric glow, 8k night photography",
                    NEGATIVE_DEFAULT, 1.0f
            )
    };

    public static final Preset[] REPLACE_PRESETS = new Preset[]{
            new Preset(
                    "Скафандр",
                    "Реалистичный космический скафандр",
                    "detailed photorealistic white NASA astronaut spacesuit with patches, metallic collar rings, natural folds and reflections, matching scene lighting, sharp raw photo",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Костюм",
                    "Строгий деловой костюм с белой рубашкой",
                    "tailored luxury dark charcoal bespoke business suit with crisp white dress shirt and silk tie, natural wool fabric folds, realistic lighting, sharp photography",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Кожанка",
                    "Чёрная кожаная куртка-косуха",
                    "stylish black genuine leather biker jacket with metallic zippers, realistic leather grain and natural creases, matching ambient lighting, raw photo",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Очки",
                    "Стильные солнцезащитные очки-авиаторы",
                    "sleek dark aviator sunglasses with subtle realistic reflections on glass lenses, natural shadows on skin, ultra sharp photorealistic detail",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Корона",
                    "Золотая королевская корона",
                    "ornate royal golden crown with realistic metallic specular highlights and natural shadows, sharp photorealistic detail",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Закат неба",
                    "Яркое закатное небо с золотыми облаками",
                    "dramatic vivid golden orange and magenta sunset sky with glowing clouds, natural atmospheric horizon light, raw landscape photo",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Спорткар",
                    "Чёрный глянцевый суперкар",
                    "sleek glossy black modern exotic supercar parked naturally with realistic reflections and ground contact shadows, raw automotive photography",
                    NEGATIVE_DEFAULT, 1.0f
            ),
            new Preset(
                    "Букет",
                    "Пышный свежий букет роз",
                    "lush fresh bouquet of vibrant red and cream roses with green leaves, realistic petals and soft natural lighting, sharp photography",
                    NEGATIVE_DEFAULT, 1.0f
            )
    };

    public static final Preset[] STYLE_PRESETS = new Preset[]{
            new Preset(
                    "Я в космосе",
                    "Астронавт в скафандре в открытом космосе",
                    "photorealistic astronaut wearing detailed white NASA spacesuit floating in deep indigo outer space, glowing blue planet Earth and vivid blue violet cosmic nebula with bright stars behind, dramatic cool cyan rim light, cinematic sci-fi movie still, 8k raw photo",
                    NEGATIVE_DEFAULT + ", green tint, green fog, trees, park, forest, foliage", 0.72f
            ),
            new Preset(
                    "Кибер-герой",
                    "Киберпанк-образ в неоновом ночном Токио",
                    "photorealistic cyberpunk hero wearing futuristic high-tech neon tactical jacket on rainy neon Tokyo night street, cyan and magenta lighting reflections, cinematic movie still, 8k raw photo",
                    NEGATIVE_DEFAULT, 0.62f
            ),
            new Preset(
                    "Рыцарь",
                    "Средневековый рыцарь в стальных доспехах у замка",
                    "cinematic medieval knight wearing ornate engraved steel plate armor standing before misty stone castle, dramatic moody sunlight, epic film still, ultra detailed raw photo",
                    NEGATIVE_DEFAULT, 0.64f
            ),
            new Preset(
                    "Зима",
                    "Зимняя сказка: тёплое пальто, снег, ели",
                    "winter wonderland portrait wearing cozy warm wool winter coat, gentle falling snowflakes, snowy pine forest backdrop, crisp bright winter daylight, natural skin tones, 8k DSLR",
                    NEGATIVE_DEFAULT, 0.56f
            ),
            new Preset(
                    "Кино 35мм",
                    "Драматичный кинокадр на плёнку 35мм",
                    "cinematic 35mm movie still, dramatic golden hour chiaroscuro lighting, rich film color grading, anamorphic bokeh, Leica editorial portrait photography, ultra sharp",
                    NEGATIVE_DEFAULT, 0.48f
            ),
            new Preset(
                    "Аниме",
                    "Яркий стиль японского аниме-фильма",
                    "masterpiece modern Japanese anime film illustration, Makoto Shinkai luminous sky lighting, vibrant expressive shading, crisp clean lineart, detailed scenic background",
                    NEGATIVE_ANIME, 0.68f
            ),
            new Preset(
                    "Гонщик F1",
                    "Пилот Формулы-1 на гоночном треке",
                    "Formula 1 racing driver wearing authentic modern motorsport racing suit standing on sunny Grand Prix pit lane, race car bokeh background, crisp sports photography",
                    NEGATIVE_DEFAULT, 0.62f
            ),
            new Preset(
                    "На яхте",
                    "Отпуск на белоснежной яхте в бирюзовом море",
                    "luxury Mediterranean summer vacation portrait wearing stylish white linen resort outfit on yacht deck, sparkling turquoise ocean, warm golden sunlight, travel photography",
                    NEGATIVE_DEFAULT, 0.58f
            )
    };

    // Ordered phrase & root dictionary (multi-word phrases first, then Russian stems!)
    private static final Map<String, String> RU_TO_EN = buildDictionary();

    private AiPromptPresets() {
    }

    public static Preset[] getPresetsForMode(int studioMode) {
        if (studioMode == STUDIO_SCENE) return SCENE_PRESETS;
        if (studioMode == STUDIO_REPLACE) return REPLACE_PRESETS;
        if (studioMode == STUDIO_STYLE) return STYLE_PRESETS;
        return SCENE_PRESETS;
    }

    /**
     * Converts any user prompt (Russian, English, or mixed) into an optimal English CLIP prompt.
     */
    public static String buildClipPrompt(String userText, int studioMode, Preset selectedPreset) {
        String raw = userText == null ? "" : userText.trim();
        if (raw.isEmpty()) {
            if (selectedPreset != null) {
                return selectedPreset.enPrompt;
            }
            return SCENE_PRESETS[0].enPrompt;
        }
        // If user selected a preset AND didn't edit its Russian hint, use the rich curated English prompt!
        if (selectedPreset != null && raw.equalsIgnoreCase(selectedPreset.ruHint)) {
            return selectedPreset.enPrompt;
        }

        boolean hasCyrillic = containsCyrillic(raw);
        String coreEn = hasCyrillic ? translateRuToEn(raw) : raw;

        // If a preset is active and user added extra details, combine nicely if translation was short
        if (coreEn.trim().length() < 4 && selectedPreset != null) {
            coreEn = selectedPreset.enPrompt;
        }

        String lower = coreEn.toLowerCase(Locale.US);
        boolean isAnime = lower.contains("anime") || lower.contains("cartoon") || lower.contains("comic")
                || lower.contains("watercolor") || lower.contains("painting");

        StringBuilder sb = new StringBuilder();
        if (studioMode == STUDIO_SCENE) {
            sb.append(coreEn);
            if (!lower.contains("background") && !lower.contains("scene")) {
                sb.append(" background scenery");
            }
            sb.append(isAnime
                    ? ", vibrant anime background art, cinematic lighting, highly detailed"
                    : ", photorealistic natural lighting, seamless depth of field, sharp 8k raw photo");
        } else if (studioMode == STUDIO_REPLACE) {
            sb.append(coreEn);
            sb.append(isAnime
                    ? ", detailed illustration, matching lighting"
                    : ", photorealistic texture, matching ambient lighting and shadows, sharp 8k raw photo");
        } else {
            sb.append(coreEn);
            sb.append(isAnime
                    ? ", masterpiece anime movie still, luminous lighting, ultra detailed"
                    : ", cinematic photorealistic portrait, natural lighting, sharp focus, 8k raw photography");
        }
        return sb.toString();
    }

    public static String buildNegativePrompt(String enPrompt, Preset selectedPreset) {
        if (selectedPreset != null && selectedPreset.enNegative != null) {
            return selectedPreset.enNegative;
        }
        String low = enPrompt == null ? "" : enPrompt.toLowerCase(Locale.US);
        if (low.contains("anime") || low.contains("cartoon") || low.contains("comic")) {
            return NEGATIVE_ANIME;
        }
        return NEGATIVE_DEFAULT;
    }

    private static boolean containsCyrillic(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0400' && c <= '\u04FF') {
                return true;
            }
        }
        return false;
    }

    private static String translateRuToEn(String ru) {
        String text = ru.toLowerCase(Locale.ROOT).replace('ё', 'е');
        StringBuilder out = new StringBuilder();

        // First match multi-word idioms
        for (Map.Entry<String, String> e : RU_TO_EN.entrySet()) {
            String key = e.getKey();
            if (key.indexOf(' ') >= 0 && text.contains(key)) {
                appendPart(out, e.getValue());
                text = text.replace(key, " ");
            }
        }

        // Tokenize remaining words (keep English words verbatim, stem-match Russian roots!)
        String[] tokens = text.split("[^a-zA-Z0-9\\u0400-\\u04FF-]+");
        for (String tok : tokens) {
            if (tok.isEmpty()) continue;
            if (!containsCyrillic(tok)) {
                appendPart(out, tok);
                continue;
            }
            // Ignore Russian filler pronouns/prepositions
            if (tok.equals("я") || tok.equals("в") || tok.equals("на") || tok.equals("и")
                    || tok.equals("с") || tok.equals("со") || tok.equals("по") || tok.equals("как")
                    || tok.equals("что") || tok.equals("чтобы") || tok.equals("меня") || tok.equals("мое")
                    || tok.equals("мой") || tok.equals("моя") || tok.equals("фото") || tok.equals("сделай")
                    || tok.equals("переделай") || tok.equals("поменяй") || tok.equals("замени")
                    || tok.equals("фон") || tok.equals("где") || tok.equals("же") || tok.equals("типа")
                    || tok.equals("того") || tok.equals("очень") || tok.equals("красиво") || tok.equals("круто")
                    || tok.equals("рядом") || tok.equals("вокруг") || tok.equals("посреди") || tok.equals("внутри")) {
                continue;
            }
            // Exact or longest prefix root match
            String hit = RU_TO_EN.get(tok);
            if (hit == null) {
                int bestLen = 0;
                for (Map.Entry<String, String> e : RU_TO_EN.entrySet()) {
                    String k = e.getKey();
                    if (k.indexOf(' ') >= 0 || k.length() < 3) continue;
                    if (tok.startsWith(k) && k.length() > bestLen) {
                        bestLen = k.length();
                        hit = e.getValue();
                    }
                }
            }
            if (hit != null) {
                appendPart(out, hit);
            }
        }
        return out.toString().trim();
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (part == null || part.isEmpty()) return;
        if (sb.length() > 0) sb.append(", ");
        sb.append(part);
    }

    private static Map<String, String> buildDictionary() {
        Map<String, String> m = new LinkedHashMap<String, String>(260);
        // Multi-word Russian phrases first
        m.put("открытый космос", "deep outer space floating among stars and nebula");
        m.put("в космосе", "deep outer space, glowing nebula, stars, planet Earth horizon");
        m.put("северное сияние", "emerald green and purple aurora borealis northern lights sky");
        m.put("деловой костюм", "tailored luxury dark business suit with white shirt and tie");
        m.put("кожаная куртка", "stylish black leather biker jacket");
        m.put("солнцезащитные очки", "sleek dark aviator sunglasses");
        m.put("ночной город", "glowing metropolitan city skyline at night with bokeh lights");
        m.put("красная дорожка", "Hollywood red carpet premiere with camera flashes");
        m.put("белый песок", "pristine white sand tropical beach");
        m.put("эверест", "Mount Everest snowy Himalayan summit");
        m.put("эйфелева башня", "Eiffel Tower in Paris romantic golden hour");
        m.put("красная площадь", "Moscow Red Square evening city lights");
        m.put("черно бел", "classic dramatic black and white monochrome photography");
        m.put("золотой час", "warm golden hour sunset cinematic lighting");
        m.put("звездное небо", "clear starry night sky with Milky Way galaxy");
        m.put("под водой", "underwater coral reef with sunbeams and tropical fish");
        m.put("в огне", "dramatic glowing fire flames and glowing embers");

        // Space & Sci-Fi
        m.put("космос", "deep outer space galaxy, glowing nebula, bright stars, planet Earth");
        m.put("космонавт", "photorealistic NASA astronaut wearing detailed white spacesuit");
        m.put("астронавт", "photorealistic astronaut wearing detailed white spacesuit");
        m.put("скафандр", "detailed white astronaut spacesuit with reflections and patches");
        m.put("планет", "giant glowing planet horizon in outer space");
        m.put("земл", "blue planet Earth seen from orbit");
        m.put("лун", "lunar moon surface craters with starry black space sky");
        m.put("марс", "red rocky Mars planet landscape with dramatic dusty sky");
        m.put("звезд", "sparkling starry galaxy sky");
        m.put("галактик", "luminous spiral galaxy and colorful cosmic nebula");
        m.put("туманност", "glowing blue and violet cosmic nebula");
        m.put("корабл", "futuristic sci-fi spaceship");
        m.put("ракет", "space rocket launch with dramatic clouds");
        m.put("робот", "futuristic sleek sci-fi robot");
        m.put("киберпанк", "neon cyberpunk futuristic night city, cyan and magenta glow");
        m.put("неон", "glowing neon lights and wet reflections");
        m.put("будущ", "futuristic sci-fi architecture");

        // Places, Cities, Travel
        m.put("пляж", "tropical paradise ocean beach with turquoise water");
        m.put("мор", "sparkling turquoise sea waves");
        m.put("океан", "vast scenic ocean horizon");
        m.put("пальм", "swaying tropical palm trees");
        m.put("остров", "exotic tropical island paradise");
        m.put("гор", "majestic dramatic snow-capped mountains");
        m.put("альп", "majestic Swiss Alps snowy peaks");
        m.put("лес", "lush atmospheric forest with sunbeams");
        m.put("джунгл", "dense tropical emerald jungle");
        m.put("пустын", "golden Sahara sand dunes at sunset");
        m.put("водопад", "scenic cascading waterfall in lush nature");
        m.put("озер", "crystal mirror mountain lake");
        m.put("парк", "scenic green city park with soft bokeh");
        m.put("город", "modern metropolitan city skyline");
        m.put("улиц", "atmospheric city street with cinematic depth");
        m.put("токио", "neon-lit Tokyo night street, Japanese signs, cinematic bokeh");
        m.put("париж", "Paris street with Eiffel Tower in warm sunlight");
        m.put("дуба", "Dubai luxury futuristic skyline and marina lights");
        m.put("нью-йорк", "New York Manhattan skyline and glowing streets");
        m.put("москв", "Moscow modern skyline with evening lights");
        m.put("лондон", "London atmospheric street with Big Ben");
        m.put("итал", "scenic Italian coastal town in golden sunlight");
        m.put("венец", "Venice romantic canals at sunset");
        m.put("замок", "epic medieval stone castle in misty mountains");
        m.put("дворец", "ornate luxury royal palace interior with golden chandeliers");
        m.put("офис", "modern luxury executive glass office with city view");
        m.put("студи", "professional dark photography studio backdrop with rim light");
        m.put("кафе", "cozy stylish European cafe with warm bokeh lights");
        m.put("ресторан", "luxury fine dining restaurant warm candlelight");
        m.put("библиотек", "grand classic wooden library with warm lamps");
        m.put("стадион", "packed bright sports stadium floodlights");
        m.put("сцен", "concert stage with dramatic spotlights and haze");

        // Weather, Seasons, Time of Day
        m.put("закат", "vivid golden hour sunset warm orange and pink glow");
        m.put("рассвет", "soft pastel sunrise morning mist light");
        m.put("ноч", "cinematic moody night lighting");
        m.put("вечер", "twilight evening city glow");
        m.put("утр", "fresh bright morning sunlight");
        m.put("зим", "snowy winter wonderland, falling snowflakes, crisp cold light");
        m.put("снег", "fresh white snow and gentle falling snowflakes");
        m.put("осен", "golden autumn colorful maple leaves warm sunlight");
        m.put("весн", "blooming pink cherry blossom spring trees");
        m.put("сакур", "blooming pink Japanese sakura cherry blossoms");
        m.put("лет", "bright sunny summer golden light");
        m.put("дожд", "rainy atmospheric wet reflections and raindrops");
        m.put("гроз", "dramatic storm sky with lightning");
        m.put("молн", "bright electric lightning bolts in dramatic sky");
        m.put("туман", "mysterious cinematic atmospheric mist and fog");
        m.put("облак", "dramatic fluffy illuminated clouds");
        m.put("неб", "scenic sky");
        m.put("солнц", "warm radiant sunlight rays");

        // Clothes, Fashion, Appearance, Objects
        m.put("костюм", "tailored luxury bespoke suit");
        m.put("смокинг", "sharp black luxury tuxedo with bow tie");
        m.put("пиджак", "tailored modern blazer jacket");
        m.put("куртк", "stylish designer jacket");
        m.put("пальт", "elegant wool overcoat");
        m.put("шуб", "luxury plush winter fur coat");
        m.put("худи", "modern stylish streetwear hoodie");
        m.put("свитер", "cozy knit wool sweater");
        m.put("рубашк", "crisp tailored dress shirt");
        m.put("футболк", "clean stylish casual t-shirt");
        m.put("плать", "elegant flowing evening dress");
        m.put("форм", "authentic uniform");
        m.put("брон", "ornate engraved medieval steel armor");
        m.put("доспех", "ornate engraved steel knight plate armor");
        m.put("рыцар", "medieval knight in ornate steel armor");
        m.put("самура", "feudal Japanese samurai warrior wearing traditional armor");
        m.put("пират", "cinematic pirate captain outfit on sailing ship");
        m.put("ковбо", "western cowboy leather hat and suede jacket");
        m.put("очк", "stylish sunglasses with realistic reflections");
        m.put("шляп", "stylish fedora hat");
        m.put("кепк", "modern baseball cap");
        m.put("корон", "ornate royal golden crown");
        m.put("шлем", "sleek futuristic helmet");
        m.put("крыль", "majestic realistic feathered angel wings");
        m.put("бород", "well-groomed natural beard");
        m.put("волос", "natural styled hair");
        m.put("блондин", "natural golden blonde hair");
        m.put("брюнет", "dark brunette hair");
        m.put("рыж", "vibrant natural ginger red hair");
        m.put("прическ", "stylish modern haircut");
        m.put("тату", "detailed realistic tattoo art");
        m.put("час", "luxury mechanical wristwatch");
        m.put("цепочк", "subtle gold chain necklace");

        // Vehicles, Animals, Props
        m.put("яхт", "luxury white superyacht deck on turquoise sea");
        m.put("машин", "sleek luxury modern car");
        m.put("тачк", "sleek exotic sports supercar");
        m.put("спорткар", "sleek exotic sports supercar");
        m.put("ламборгини", "glossy Lamborghini exotic supercar");
        m.put("феррари", "glossy red Ferrari sports supercar");
        m.put("порш", "sleek Porsche 911 sports car");
        m.put("мерседес", "luxury black Mercedes sedan");
        m.put("бмв", "modern BMW M sports coupe");
        m.put("мотоцикл", "sleek modern sport motorcycle");
        m.put("самолет", "luxury private jet on runway");
        m.put("вертолет", "sleek black helicopter");
        m.put("гонщик", "Formula 1 racing driver in racing suit on racetrack");
        m.put("собак", "cute realistic friendly dog");
        m.put("кот", "cute realistic fluffy cat");
        m.put("кошк", "cute realistic fluffy cat");
        m.put("волк", "majestic realistic wild wolf");
        m.put("лев", "majestic realistic lion");
        m.put("тигр", "majestic realistic tiger");
        m.put("лошад", "majestic realistic horse");
        m.put("дракон", "epic fantasy dragon in dramatic sky");
        m.put("цвет", "lush vibrant blooming flowers");
        m.put("роз", "fresh vibrant red roses");
        m.put("букет", "lush fresh bouquet of flowers");
        m.put("огон", "dramatic glowing fire flames and warm sparks");
        m.put("плам", "bright dramatic flames");
        m.put("дым", "cinematic atmospheric smoke");
        m.put("золот", "rich metallic gold highlights");
        m.put("черн", "sleek black");
        m.put("бел", "clean white");
        m.put("красн", "vivid crimson red");
        m.put("син", "deep sapphire blue");
        m.put("зелен", "rich emerald green");
        m.put("фиолет", "glowing violet purple");
        m.put("розов", "soft luminous pink");

        // Artistic & Camera Styles
        m.put("аниме", "modern Japanese anime movie illustration, Makoto Shinkai lighting");
        m.put("комикс", "bold graphic novel comic book art style");
        m.put("мульт", "Pixar 3D animated movie style lighting");
        m.put("акварел", "delicate artistic watercolor painting");
        m.put("масл", "rich classic oil painting brushstrokes");
        m.put("кино", "cinematic 35mm movie still, dramatic lighting, anamorphic bokeh");
        m.put("ретро", "vintage 1980s analog film photography grain");
        m.put("нуар", "dramatic dark film noir black and white shadows");
        m.put("фэнтез", "epic high fantasy cinematic atmosphere, magical lighting");
        m.put("постапокалипсис", "cinematic post-apocalyptic overgrown ruined city");
        m.put("стимпанк", "ornate Victorian steampunk brass gears and steam");
        m.put("боке", "creamy shallow depth of field bokeh lights");
        return m;
    }
}
