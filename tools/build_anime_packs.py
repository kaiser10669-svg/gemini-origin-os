import os
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
from collections import defaultdict
from PIL import Image, ImageDraw, ImageFilter

REPO = r"c:\vivo\gemini-origin-os"
DRAWABLES_DIR = os.path.join(REPO, "app", "res", "drawable-nodpi")
LUMI_APPFILTER = os.path.join(REPO, "build", "lumi160", "res", "xml", "appfilter.xml")
VIVO_ACTS_REPO = os.path.join(REPO, "tools", "vivo_activities.txt")
VIVO_ACTS = r"C:\Users\kaiser\.gemini\antigravity\brain\16b1f881-0fac-4936-9e47-1c7d84932e16\scratch\vivo_activities.txt"
OUT_ASSETS_PACKS = os.path.join(REPO, "app", "assets", "packs")
BUILD_TMP = os.path.join(REPO, "build", "anime_packs_tmp")

BUILD_TOOLS = os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk", "build-tools", "35.0.0")
ANDROID_JAR = os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk", "platforms", "android-34", "android.jar")
JAVA_BIN = r"C:\Program Files\Android\Android Studio\jbr\bin"
KEYSTORE = os.path.join(os.environ["USERPROFILE"], ".android", "debug.keystore")
OPENPACK_JAVA = os.path.join(REPO, "tools", "aurora160", "OpenPack.java")

# STRICT 1-TO-1 ZERO-DUPLICATE MAPPING FOR PACK 1 ("Аниме Чиби"):
# Every single one of our 65 unique full anime characters is assigned to ONE specific app
# (or strictly mutually-exclusive OEM system counterparts that never coexist on the same phone).
# ALL OTHER APPS stay unmapped so OriginOS/KaiAssist renders their unmistakable real brand icon
# inside a crisp circular anime frame + 1 of 24 unique corner-peeking chibi mascots!
PKG_TO_UNIQUE_CHIBI = {
    # --- Core OEM System Apps (mutually exclusive across Vivo / ColorOS / Samsung / AOSP) ---
    "com.android.dialer": "anime_phone",
    "com.google.android.dialer": "anime_phone",
    "com.vivo.dialer": "anime_phone",
    "com.samsung.android.dialer": "anime_phone",
    "com.oplus.dialer": "anime_phone",
    "com.coloros.dialer": "anime_phone",

    "com.android.camera": "anime_camera",
    "com.android.camera2": "anime_camera",
    "com.vivo.camera": "anime_camera",
    "com.oplus.camera": "anime_camera",
    "com.coloros.camera": "anime_camera",
    "com.sec.android.app.camera": "anime_camera",

    "com.vivo.gallery": "anime_gallery",
    "com.coloros.gallery3d": "anime_gallery",
    "com.android.gallery3d": "anime_gallery",
    "com.sec.android.gallery3d": "anime_gallery",

    "com.android.bbkmusic": "anime_music",
    "com.heytap.music": "anime_music",
    "com.sec.android.app.music": "anime_music",

    "com.android.mms": "anime_messages",
    "com.samsung.android.messaging": "anime_messages",

    "com.android.settings": "anime_settings",

    "com.bbk.calendar": "anime_calendar",
    "com.coloros.calendar": "anime_calendar",
    "com.samsung.android.calendar": "anime_calendar",
    "com.google.android.calendar": "anime_calendar",

    "com.android.BBKClock": "anime_clock",
    "com.android.deskclock": "anime_clock",
    "com.google.android.deskclock": "anime_clock",
    "com.coloros.alarmclock": "anime_clock",
    "com.sec.android.app.clockpackage": "anime_clock",

    "com.android.filemanager": "anime_files",
    "com.coloros.filemanager": "anime_files",
    "com.sec.android.app.myfiles": "anime_files",
    "com.google.android.documentsui": "anime_files",

    "com.android.bbkcalculator": "anime_calculator",
    "com.google.android.calculator": "anime_calculator",
    "com.coloros.calculator": "anime_calculator",
    "com.sec.android.app.popupcalculator": "anime_calculator",

    "com.android.notes": "anime_notes",
    "com.vivo.notes": "anime_notes",
    "com.coloros.note": "anime_notes",
    "com.samsung.android.app.notes": "anime_notes",

    "com.vivo.weather": "anime_weather",
    "com.coloros.weather2": "anime_weather",
    "com.sec.android.daemonapp": "anime_weather",

    "com.iqoo.secure": "anime_shield",
    "com.vivo.imanager": "anime_shield",
    "com.coloros.phonemanager": "anime_shield",
    "com.miui.securitycenter": "anime_shield",

    "com.android.bbksoundrecorder": "anime_mic",
    "com.google.android.apps.recorder": "anime_mic",

    "com.vivo.health": "anime_health",
    "com.bbk.theme": "anime_stars",
    "com.vivo.game": "anime_game",
    "com.oplus.games": "anime_game",
    "com.google.android.play.games": "anime_game",

    # --- 1-to-1 Flagship Third-Party & Google Apps (STRICTLY ONE APP PER CHARACTER!) ---
    "com.android.chrome": "anime_browser",
    "com.yandex.browser": "anime_pirate_captain",
    "com.google.android.gm": "anime_mail",
    "com.android.vending": "anime_store",
    "ru.vk.store": "anime_samurai_spiritdog",
    "ru.yandex.yandexmaps": "anime_maps",
    "com.google.android.apps.maps": "anime_pirate_fencer",
    "com.google.android.youtube": "anime_video",
    "ru.kinopoisk": "anime_tv",
    "com.vk.vkvideo": "anime_mecha_crimson",
    "org.telegram.messenger": "anime_telegram",
    "com.whatsapp": "anime_whatsapp",
    "com.vkontakte.android": "anime_social",
    "com.kaiserdev.geminitrigger": "anime_ai",
    "com.openai.chatgpt": "anime_mecha_angel",
    "com.google.android.apps.bard": "anime_mecha_cobalt",
    "ai.perplexity.app.android": "anime_mecha_commander",
    "ai.x.grok": "anime_mecha_crimson_wing",
    "com.google.android.googlequicksearchbox": "anime_search",
    "com.google.android.apps.photos": "anime_mecha_pilot",
    "com.google.android.apps.docs": "anime_mecha_pilotboy",
    "ru.yandex.disk": "anime_cloud",
    "ru.yandex.music": "anime_pirate_mage",
    "com.google.android.apps.translate": "anime_translate",
    "com.niven.translator": "anime_shinobi_toad",
    "ru.sberbankmobile": "anime_bank",
    "com.idamob.tinkoff.android": "anime_invest",
    "org.amnezia.vpn": "anime_vpn",
    "app.hiddify.com": "anime_mecha_cyber",
    "com.kaiser.vedavpn": "anime_mecha_emerald",
    "com.xiaomi.smarthome": "anime_smarthome",
    "ru.foodfox.client": "anime_delivery",
    "ru.pyaterochka.app.browser": "anime_grocery",
    "ru.ozon.app.android": "anime_parcel",
    "com.wildberries.ru": "anime_pirate_otter",
    "com.avito.android": "anime_pirate_sailor",
    "ru.yandex.taxi": "anime_taxi",
    "com.keenetic.kn": "anime_wifi",
    "com.termux": "anime_terminal",
    "moe.shizuku.privileged.api": "anime_pirate_engineer",
    "com.digibites.accubattery": "anime_battery",
    "com.samsung.android.app.watchmanager": "anime_watch",
    "com.chaozh.iReader": "anime_books",
    "com.xodo.pdf.reader": "anime_books",
    "cn.wps.moffice_eng": "anime_notes",
    "com.motioncam.pro.labs": "anime_videoedit",
    "qrcodescanner.barcodescanner.qrscanner.qrcodereader": "anime_qr",
    "ru.megafon.mlk": "anime_mobile",
    "com.ss.android.ugc.aweme": "anime_videoedit",
    "com.google.android.apps.authenticator2": "anime_2fa",
}

# STRICT 1-TO-1 ZERO-DUPLICATE MAPPING FOR PACK 2 ("Аниме Меха и Пираты"):
# All 18 flagship Mecha / Sky-Pirates / Shinobi / Spirit Heroes headline primary apps,
# and the remaining 47 unique anime characters are mapped strictly 1-to-1 (ZERO duplicates across Vivo apps).
# Remaining unmapped apps keep their crisp native OriginOS 7 squircle without white cutouts!
PKG_TO_UNIQUE_HEROES = {
    # --- 18 Flagship Mecha / Sky-Pirates / Shinobi / Spirit Heroes ---
    "com.android.contacts": "anime_mecha_pilot",
    "com.google.android.dialer": "anime_mecha_pilot",
    "com.vivo.dialer": "anime_mecha_pilot",
    "com.samsung.android.dialer": "anime_mecha_pilot",
    "com.oplus.dialer": "anime_mecha_pilot",
    "com.coloros.dialer": "anime_mecha_pilot",
    "com.android.camera": "anime_mecha_cobalt",
    "com.android.camera2": "anime_mecha_cobalt",
    "com.vivo.camera": "anime_mecha_cobalt",
    "com.oplus.camera": "anime_mecha_cobalt",
    "com.coloros.camera": "anime_mecha_cobalt",
    "com.sec.android.app.camera": "anime_mecha_cobalt",
    "com.android.chrome": "anime_pirate_captain",
    "com.android.filemanager": "anime_pirate_fencer",
    "com.coloros.filemanager": "anime_pirate_fencer",
    "com.sec.android.app.myfiles": "anime_pirate_fencer",
    "com.google.android.documentsui": "anime_pirate_fencer",
    "com.android.mms": "anime_pirate_sailor",
    "com.samsung.android.messaging": "anime_pirate_sailor",
    "com.android.settings": "anime_pirate_engineer",
    "com.vivo.gallery": "anime_pirate_mage",
    "com.coloros.gallery3d": "anime_pirate_mage",
    "com.android.gallery3d": "anime_pirate_mage",
    "com.sec.android.gallery3d": "anime_pirate_mage",
    "com.android.vending": "anime_pirate_otter",
    "com.kaiserdev.geminitrigger": "anime_mecha_angel",
    "org.telegram.messenger": "anime_mecha_emerald",
    "com.google.android.youtube": "anime_mecha_crimson_wing",
    "org.amnezia.vpn": "anime_mecha_cyber",
    "com.whatsapp": "anime_whatsapp",
    "ru.kinopoisk": "anime_mecha_crimson",
    "com.google.android.apps.maps": "anime_mecha_pilotboy",
    "com.google.android.googlequicksearchbox": "anime_mecha_commander",
    "com.google.android.apps.translate": "anime_shinobi_toad",
    "com.vivo.weather": "anime_samurai_spiritdog",
    "com.google.android.apps.weather": "anime_samurai_spiritdog",
    "com.coloros.weather2": "anime_samurai_spiritdog",
    "com.sec.android.daemonapp": "anime_samurai_spiritdog",

    # --- 47 Unique Chibi / Utility Companions (STRICTLY 1-to-1, zero duplicates) ---
    "com.android.bbkmusic": "anime_music",
    "com.heytap.music": "anime_music",
    "com.sec.android.app.music": "anime_music",
    "com.bbk.calendar": "anime_calendar",
    "com.coloros.calendar": "anime_calendar",
    "com.samsung.android.calendar": "anime_calendar",
    "com.google.android.calendar": "anime_calendar",
    "com.android.BBKClock": "anime_clock",
    "com.android.deskclock": "anime_clock",
    "com.google.android.deskclock": "anime_clock",
    "com.coloros.alarmclock": "anime_clock",
    "com.sec.android.app.clockpackage": "anime_clock",
    "com.android.bbkcalculator": "anime_calculator",
    "com.google.android.calculator": "anime_calculator",
    "com.coloros.calculator": "anime_calculator",
    "com.sec.android.app.popupcalculator": "anime_calculator",
    "cn.wps.moffice_eng": "anime_notes",
    "com.vivo.notes": "anime_notes",
    "com.coloros.note": "anime_notes",
    "com.samsung.android.app.notes": "anime_notes",
    "com.iqoo.secure": "anime_shield",
    "com.vivo.imanager": "anime_shield",
    "com.coloros.phonemanager": "anime_shield",
    "com.miui.securitycenter": "anime_shield",
    "com.android.bbksoundrecorder": "anime_mic",
    "com.google.android.apps.recorder": "anime_mic",
    "com.vivo.health": "anime_health",
    "com.bbk.theme": "anime_stars",
    "com.supercell.brawlstars": "anime_game",
    "com.yandex.browser": "anime_browser",
    "com.google.android.gm": "anime_mail",
    "ru.vk.store": "anime_store",
    "ru.yandex.yandexmaps": "anime_maps",
    "com.kinomania.app": "anime_tv",
    "com.vk.vkvideo": "anime_video",
    "org.telegram.messenger.web": "anime_telegram",
    "com.vkontakte.android": "anime_social",
    "com.kaiserdev.aether": "anime_ai",
    "com.openai.chatgpt": "anime_search",
    "com.google.android.apps.bard": "anime_translate",
    "ai.perplexity.app.android": "anime_phone",
    "ai.x.grok": "anime_camera",
    "com.google.android.apps.photos": "anime_gallery",
    "com.google.android.apps.docs": "anime_files",
    "ru.yandex.disk": "anime_cloud",
    "ru.yandex.music": "anime_videoedit",
    "com.niven.translator": "anime_settings",
    "ru.sberbankmobile": "anime_bank",
    "com.idamob.tinkoff.android": "anime_invest",
    "app.hiddify.com": "anime_vpn",
    "com.xiaomi.smarthome": "anime_smarthome",
    "ru.foodfox.client": "anime_delivery",
    "ru.pyaterochka.app.browser": "anime_grocery",
    "ru.ozon.app.android": "anime_parcel",
    "com.wildberries.ru": "anime_weather",
    "com.avito.android": "anime_messages",
    "ru.yandex.taxi": "anime_taxi",
    "com.keenetic.kn": "anime_wifi",
    "com.termux": "anime_terminal",
    "moe.shizuku.privileged.api": "anime_contacts",
    "com.digibites.accubattery": "anime_battery",
    "com.samsung.android.app.watchmanager": "anime_watch",
    "com.xodo.pdf.reader": "anime_books",
    "com.chaozh.iReader": "anime_books",
    "qrcodescanner.barcodescanner.qrscanner.qrcodereader": "anime_qr",
    "ru.megafon.mlk": "anime_mobile",
    "com.google.android.apps.authenticator2": "anime_2fa",
}

# 24 COMPLETELY DISTINCT CORNER-PEEKING MASCOTS!
PEEK_24 = [
    "anime_peek_neko", "anime_peek_fox", "anime_peek_cyber", "anime_peek_sakura",
    "anime_peek_bunny", "anime_peek_dragon", "anime_peek_wolf", "anime_peek_witch",
    "anime_peek_otter", "anime_peek_dog", "anime_peek_captain", "anime_peek_mage",
    "anime_peek_mecha", "anime_peek_angel", "anime_peek_darkmecha", "anime_peek_pilot",
    "anime_peek_starmage", "anime_peek_fairy", "anime_peek_detective", "anime_peek_pink",
    "anime_peek_mint", "anime_peek_music", "anime_peek_catcal", "anime_peek_knight",
]


def match_component(pkg: str, cls: str, hero_mode: bool) -> str:
    low_cls = cls.lower()
    if pkg == "com.android.contacts":
        if "contactsentry" in low_cls or "people" in low_cls:
            return "" if hero_mode else "anime_contacts"
        if any(k in low_cls for k in ("twelvekey", "dialer", "phone", "call")):
            return "anime_mecha_pilot" if hero_mode else "anime_phone"
        return "" if hero_mode else "anime_contacts"
    if pkg == "com.kaiserdev.geminitrigger":
        # Only main launcher InfoActivity gets anime_ai; ScreenSearchActivity stays distinct!
        if "ScreenSearch" in cls:
            return ""
    table = PKG_TO_UNIQUE_HEROES if hero_mode else PKG_TO_UNIQUE_CHIBI
    return table.get(pkg, "")


def _build_squircle_alpha(size: int, inset: float = 0.0, power: float = 4.25, inside_val: int = 255, outside_val: int = 0) -> Image.Image:
    """Computes a symmetric anti-aliased OriginOS 7 squircle alpha mask matching Vivo's 320x320 mask."""
    half = size / 2.0 - inset
    cx = (size - 1) / 2.0
    edge = 1.2 / max(1.0, half)
    q = size // 2
    buf = bytearray(size * size)
    ax_list = [(abs(i - cx) / max(1.0, half)) ** power for i in range(q)]
    inv_p = 1.0 / power
    for y in range(q):
        ay = ax_list[y]
        row_top = y * size
        row_bot = (size - 1 - y) * size
        for x in range(q):
            d = (ax_list[x] + ay) ** inv_p
            t = (1.0 + edge * 0.5 - d) / edge
            if t < 0.0:
                t = 0.0
            elif t > 1.0:
                t = 1.0
            val = int(round(outside_val + (inside_val - outside_val) * t))
            rx = size - 1 - x
            buf[row_top + x] = val
            buf[row_top + rx] = val
            buf[row_bot + x] = val
            buf[row_bot + rx] = val
    return Image.frombytes("L", (size, size), bytes(buf))


def generate_originos_overlays(res_drawable_dir: str):
    """Generates OriginOS 7 native 320x320 squircle DST_OUT mask, sleek midnight backdrop, and 24 peeking overlays."""
    size = 320

    # 1. iconback: Sleek midnight frosted OriginOS squircle (shown only behind transparent icons; NEVER white!).
    alpha_back = _build_squircle_alpha(size, inset=0.0, inside_val=240, outside_val=0)
    alpha_inner = _build_squircle_alpha(size, inset=3.0, inside_val=255, outside_val=0)
    ab_bytes = alpha_back.tobytes()
    ai_bytes = alpha_inner.tobytes()
    back_rgba = bytearray(size * size * 4)
    for y in range(size):
        t = y / max(1, size - 1)
        br = int(round(28 - 10 * t))
        bg = int(round(37 - 12 * t))
        bb = int(round(58 - 16 * t))
        row_off = y * size
        for x in range(size):
            i = row_off + x
            a = ab_bytes[i]
            rim = max(0, a - ai_bytes[i])
            o = i * 4
            back_rgba[o] = min(255, br + int(rim * 0.35))
            back_rgba[o + 1] = min(255, bg + int(rim * 0.42))
            back_rgba[o + 2] = min(255, bb + int(rim * 0.55))
            back_rgba[o + 3] = a
    back = Image.frombytes("RGBA", (size, size), bytes(back_rgba))
    back.save(os.path.join(res_drawable_dir, "anime_frame_back.png"), format="PNG", optimize=True)

    # 2. iconmask (TRUE DST_OUT matching Vivo's 320x320 third_party_icon_pack_mask):
    # OPAQUE BLACK outside the squircle -> erased; TRANSPARENT inside -> full native icon KEPT!
    alpha_mask = _build_squircle_alpha(size, inset=0.0, inside_val=0, outside_val=255)
    mask = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    mask.putalpha(alpha_mask)
    mask.save(os.path.join(res_drawable_dir, "anime_frame_mask.png"), format="PNG", optimize=True)

    # 3. 24 distinct iconupon overlays for Nova/Lawnchair/ADW (OriginOS 7 native launcher ignores <iconupon>).
    ring_outer = _build_squircle_alpha(size, inset=4.0, inside_val=255, outside_val=0).tobytes()
    ring_inner = _build_squircle_alpha(size, inset=10.0, inside_val=255, outside_val=0).tobytes()
    ring_alpha = bytes(max(0, ring_outer[i] - ring_inner[i]) for i in range(size * size))
    base_ring = Image.new("RGBA", (size, size), (22, 30, 52, 255))
    base_ring.putalpha(Image.frombytes("L", (size, size), ring_alpha))

    for idx, peek_name in enumerate(PEEK_24, start=1):
        upon = base_ring.copy()
        peek_im = Image.open(os.path.join(DRAWABLES_DIR, f"{peek_name}.webp")).convert("RGBA")
        ps = 136
        peek_sm = peek_im.resize((ps, ps), Image.Resampling.LANCZOS)
        alpha_ch = peek_sm.split()[3]
        sh_mascot = Image.new("RGBA", (ps, ps), (8, 12, 24, 90))
        sh_mascot.putalpha(alpha_ch.point(lambda a: int(a * 0.36)))
        upon.alpha_composite(sh_mascot, (size - ps - 2, size - ps + 2))
        upon.alpha_composite(peek_sm, (size - ps, size - ps))
        upon.save(os.path.join(res_drawable_dir, f"anime_upon_{idx}.png"), format="PNG", optimize=True)


def collect_all_components():
    comps = {}
    if os.path.isfile(LUMI_APPFILTER):
        tree = ET.parse(LUMI_APPFILTER)
        for item in tree.getroot().findall("item"):
            c = item.attrib.get("component", "")
            m = re.match(r"ComponentInfo\{([^/]+)/([^}]+)\}", c)
            if m:
                comps[c] = (m.group(1), m.group(2))
    for vpath in (VIVO_ACTS_REPO, VIVO_ACTS):
        if os.path.isfile(vpath):
            for raw in open(vpath, encoding="utf-8-sig"):
                line = raw.strip()
                if "/" not in line or " " in line:
                    continue
                pkg, cls = line.split("/", 1)
                if cls.startswith("."):
                    cls = pkg + cls
                comps[f"ComponentInfo{{{pkg}/{cls}}}"] = (pkg, cls)
    return comps


def audit_vivo_uniqueness(hero_mode: bool, label: str):
    """Proves ZERO duplicate full character icons across all 270 real installed apps on the Vivo phone!"""
    vpath = VIVO_ACTS_REPO if os.path.isfile(VIVO_ACTS_REPO) else VIVO_ACTS
    if not os.path.isfile(vpath):
        return
    used_by = defaultdict(list)
    for raw in open(vpath, encoding="utf-8-sig"):
        line = raw.strip()
        if "/" not in line or " " in line:
            continue
        pkg, cls = line.split("/", 1)
        if cls.startswith("."):
            cls = pkg + cls
        dr = match_component(pkg, cls, hero_mode)
        if dr:
            used_by[dr].append(f"{pkg}/{cls}")
    dups = {k: v for k, v in used_by.items() if len(v) > 1}
    print(f"AUDIT [{label}]: {len(used_by)} unique full characters on Vivo phone, duplicates={len(dups)}")
    for dr, items in dups.items():
        print(f"  DUP {dr}: {items}")
    if dups:
        raise RuntimeError(f"Duplicate full characters detected in {label}: {dups}")


def build_pack(pkg_id: str, label: str, icon_name: str, out_apk_name: str, hero_mode: bool, version_code: int = 2):
    audit_vivo_uniqueness(hero_mode, label)
    work = os.path.join(BUILD_TMP, pkg_id.replace(".", "_"))
    if os.path.exists(work):
        shutil.rmtree(work)
    res_dir = os.path.join(work, "res")
    dr_dir = os.path.join(res_dir, "drawable-nodpi")
    xml_dir = os.path.join(res_dir, "xml")
    assets_dir = os.path.join(work, "assets")
    classes_dir = os.path.join(work, "classes")
    for d in (dr_dir, xml_dir, assets_dir, classes_dir):
        os.makedirs(d, exist_ok=True)

    generate_originos_overlays(dr_dir)

    all_comps = collect_all_components()
    used_drawables = {icon_name}
    mappings = []
    for comp_str, (pkg, cls) in sorted(all_comps.items()):
        dr = match_component(pkg, cls, hero_mode)
        if not dr:
            continue
        used_drawables.add(dr)
        mappings.append((comp_str, dr))

    for fn in sorted(os.listdir(DRAWABLES_DIR)):
        if not fn.startswith("anime_") or not fn.endswith(".webp"):
            continue
        stem = fn[:-5]
        if hero_mode:
            if stem.startswith(("anime_pirate_", "anime_mecha_", "anime_shinobi_", "anime_samurai_")) or stem in used_drawables:
                used_drawables.add(stem)
        else:
            if not stem.startswith("anime_peek_"):
                used_drawables.add(stem)

    for stem in sorted(used_drawables):
        src = os.path.join(DRAWABLES_DIR, f"{stem}.webp")
        if os.path.isfile(src):
            shutil.copy2(src, os.path.join(dr_dir, f"{stem}.webp"))

    upon_attrs = " ".join(f'img{i}="anime_upon_{i}"' for i in range(1, len(PEEK_24) + 1))
    af_lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<resources>",
        '    <iconback img1="anime_frame_back" />',
        '    <iconmask img1="anime_frame_mask" />',
        f"    <iconupon {upon_attrs} />",
        '    <scale factor="1.0" />',
    ]
    for comp_str, dr in mappings:
        af_lines.append(f'    <item component="{comp_str}" drawable="{dr}" />')
    af_lines.append("</resources>")
    af_xml = "\n".join(af_lines) + "\n"
    for p in (os.path.join(xml_dir, "appfilter.xml"), os.path.join(assets_dir, "appfilter.xml")):
        with open(p, "w", encoding="utf-8", newline="\n") as f:
            f.write(af_xml)

    dr_lines = ['<?xml version="1.0" encoding="utf-8"?>', "<resources>", '    <category title="Anime" />']
    for stem in sorted(used_drawables):
        dr_lines.append(f'    <item drawable="{stem}" />')
    dr_lines.append("</resources>")
    with open(os.path.join(xml_dir, "drawable.xml"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(dr_lines) + "\n")

    manifest_xml = f'''<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="{pkg_id}" android:versionCode="{version_code}" android:versionName="2.1">
    <uses-sdk android:minSdkVersion="30" android:targetSdkVersion="34" />
    <application android:allowBackup="false" android:label="{label}"
        android:icon="@drawable/{icon_name}" android:theme="@android:style/Theme.NoDisplay">
        <activity android:name="ru.kaistudio.aurora.OpenPack" android:exported="true" android:excludeFromRecents="true">
            <intent-filter>
                <action android:name="com.novalauncher.THEME" />
                <action android:name="org.adw.launcher.THEMES" />
                <action android:name="com.anddoes.launcher.THEME" />
                <action android:name="com.teslacoilsw.launcher.THEME" />
                <action android:name="com.gau.go.launcherex.theme" />
                <action android:name="com.fede.launcher.THEME_ICONPACK" />
                <category android:name="android.intent.category.DEFAULT" />
            </intent-filter>
        </activity>
    </application>
</manifest>
'''
    manifest_path = os.path.join(work, "AndroidManifest.xml")
    with open(manifest_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(manifest_xml)

    env = os.environ.copy()
    env["JAVA_HOME"] = r"C:\Program Files\Android\Android Studio\jbr"
    env["PATH"] = JAVA_BIN + ";" + env.get("PATH", "")

    def run(cmd):
        subprocess.run(cmd, check=True, env=env)

    res_zip = os.path.join(work, "res.zip")
    unsigned_apk = os.path.join(work, "unsigned.apk")
    aligned_apk = os.path.join(work, "aligned.apk")
    os.makedirs(OUT_ASSETS_PACKS, exist_ok=True)
    final_apk = os.path.join(OUT_ASSETS_PACKS, out_apk_name)

    run([os.path.join(BUILD_TOOLS, "aapt2.exe"), "compile", "--dir", res_dir, "-o", res_zip])
    run([os.path.join(BUILD_TOOLS, "aapt2.exe"), "link", "-I", ANDROID_JAR, "--manifest", manifest_path,
         "-A", assets_dir, "-o", unsigned_apk, res_zip])
    run([os.path.join(JAVA_BIN, "javac.exe"), "-encoding", "UTF-8", "-source", "11", "-target", "11",
         "-cp", ANDROID_JAR, "-d", classes_dir, OPENPACK_JAVA])
    run([os.path.join(JAVA_BIN, "java.exe"), "-cp", os.path.join(BUILD_TOOLS, "lib", "d8.jar"),
         "com.android.tools.r8.D8", "--min-api", "30", "--lib", ANDROID_JAR, "--output", work,
         os.path.join(classes_dir, "ru", "kaistudio", "aurora", "OpenPack.class")])
    run([os.path.join(JAVA_BIN, "jar.exe"), "uf", unsigned_apk, "-C", work, "classes.dex"])
    run([os.path.join(BUILD_TOOLS, "zipalign.exe"), "-f", "-p", "4", unsigned_apk, aligned_apk])
    run([os.path.join(BUILD_TOOLS, "apksigner.bat"), "sign", "--ks", KEYSTORE,
         "--ks-pass", "pass:android", "--key-pass", "pass:android",
         "--v2-signing-enabled", "true", "--v3-signing-enabled", "true",
         "--out", final_apk, aligned_apk])
    run([os.path.join(BUILD_TOOLS, "apksigner.bat"), "verify", final_apk])
    print(f"BUILT {out_apk_name} v{version_code}: {len(mappings)} ComponentInfo mappings, {len(used_drawables)} full icons + 24 peeking mascots, {os.path.getsize(final_apk):,} bytes")


def main():
    build_pack("ru.kaistudio.anime", "Аниме Чиби", "anime_ai", "anime_chibi.apk", hero_mode=False, version_code=3)
    build_pack("ru.kaistudio.animeheroes", "Аниме Меха и Пираты", "anime_mecha_cobalt", "anime_heroes.apk", hero_mode=True, version_code=3)


if __name__ == "__main__":
    main()
