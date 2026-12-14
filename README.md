<div align="center">

![KaiAssist Banner](docs/images/banner.png)

# KaiAssist v6.4.7 (OriginOS & ColorOS China)

**Системный мост ИИ-ассистентов, разблокировщик уведомлений и фона, оффлайн AI-Фотостудия, Студия стиля, собственная клавиатура и инженерный комбайн для китайских Vivo / iQOO (OriginOS) и OPPO / OnePlus / Realme (ColorOS) — БЕЗ ROOT**

[![Android](https://img.shields.io/badge/Android-11%20--%2017-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://android.com)
[![OriginOS](https://img.shields.io/badge/OriginOS-4%20%7C%205%20%7C%206%20%7C%207-0052FF?style=for-the-badge)](https://vivo.com)
[![ColorOS](https://img.shields.io/badge/ColorOS-China-00B87C?style=for-the-badge)](#)
[![Root](https://img.shields.io/badge/Root-NOT%20REQUIRED-brightgreen?style=for-the-badge)](#)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg?style=for-the-badge)](LICENSE)

[📖 Полное руководство от А до Я (Онлайн)](https://kaistudio.ru/guide/kaiassist/) · [📥 Скачать APK v6.4.7](https://kaistudio.ru/dl/Gemini_by_kaiser_v6.4.7.apk) · [🛠️ ПК-мастер Setup_Gemini_OriginOS.bat](https://kaistudio.ru/dl/Setup_Gemini_OriginOS.bat) · [🔔 ПК-скрипт Fix_Push_Notifications.bat](https://kaistudio.ru/dl/Fix_Push_Notifications.bat) · [💬 Telegram KAI Studio](https://t.me/kaiStudi)

**Версия:** `6.4.7-by-kaiser` (`versionCode 80`) · **Языки:** `Русский` (по умолчанию) / `English`

---

</div>

## 🆕 Главное в релизе v6.4.7

- ⚡ **Мгновенный холодный старт + «Пульс сообщества LIVE»:** тяжёлые системные и Shizuku-проверки перенесены с главного потока в фон (первый запуск после перезагрузки или выгрузки больше не подвисает), а на Главной появился живой счётчик онлайн-пользователей.

- 🚀 **Автозапуск прошивки в 1 клик («Пуши и права → Автозапуск OriginOS / ColorOS (1 клик)»):** авто-тумблер на базе активной службы жестов сам открывает экран разрешений выбранных приложений, дожидается анимации и включает фирменный тумблер **«Автозапуск»** (работает даже без Shizuku; добавлена полная английская локализация и аудит автозапуска в [`Fix_Push_Notifications.bat`](installer/Fix_Push_Notifications.bat)).

- 🎨 **Аниме-значки OriginOS v3 без белых кругов и повторов:** оба встроенных пака (`Аниме Чиби` и `Аниме Меха и Пираты`) пересобраны под нативную маску `DST_OUT` сквиркла OriginOS 7 (`320×320`), с тёмной стеклянной подложкой и уникальной раскладкой 65 персонажей без дубликатов.

- 📖 **Встроенный офлайн «Полный гайд и README» + обновлённое приветствие с быстрым стартом:** полная инструкция с нуля и справочник всех функций теперь вшиты прямо внутрь приложения (с живым поиском по разделам и 1-тап переходами), а экран приветствия сразу показывает 3 шага настройки и открывает мастер или полный гайд.

- 🔔 **Модуль «Пуши и права (Анти-сон)» + автономный ПК-скрипт [`Fix_Push_Notifications.bat`](installer/Fix_Push_Notifications.bat):**
  - Живой аудит всех установленных приложений (`Doze`, `POST_NOTIFICATIONS`, белый список фоновой сети `NetPolicy`) с фильтрами `Важные / В сне / Все` и поиском по названию/пакету.
  - Свободный выбор любых приложений и **4 модулей разблокировки + Google FCM (`GMS / GSF`)**: уведомления и полноэкранные звонки, анти-сон (`deviceidle whitelist`, `RUN_IN_BACKGROUND`, `RUN_ANY_IN_BACKGROUND`, запрет автоотзыва прав, снятие гибернации, перевод в `Standby Bucket = ACTIVE`), фоновая сеть 24/7 (`cmd netpolicy`), спецправа (`Поверх окон / PiP`).
  - Применение на телефоне через **Shizuku** с живым обратным чтением подтверждённых политик из системы, экспорт готового **ADB-скрипта для ПК**, чистый откат `↺ Сбросить выбранные` и прямой переход в системный экран **«Автозапуск»** прошивки.
- 🧘 **Разгруженный интерфейс без прокрутки (Progressive Disclosure UX):**
  - Все основные вкладки (`Главная`, `Жесты`, `Ещё`, `Система`, `Пуши и права`, `Студия стиля`) помещаются на один экран без визуального шума — второстепенные настройки аккуратно свёрнуты в раскрывающиеся секции (`+` / `▾`).
- 🎨 **Обновлённая «Студия стиля» + Нативные аниме-паки OriginOS:**
  - **9 пресетов живой стилизации значков** (`Liquid Glass`, `Кристалл`, `Неон`, `Монохром`, `Аврора 3D`, `Керамика`, `Ультра S`, `Аниме`, `Сакура`), сетки виджетов **`Lumi 4 × 6`** и **`Lumi 5 × 9`** (до 45 слотов) и поддержка сторонних икон-паков.
  - Встроенный офлайн-каталог **`Аниме · 73`** (строгий маппинг персонажей 1-к-1 без повторов + 24 угловых мини-маскота) и **2 встроенных офлайн APK-пака** (`Аниме Чиби` и `Аниме Меха и Пираты`) для 1-клик применения ко всему рабочему столу в `Значки OriginOS → Стиль`.
- ⌨️ **Собственная системная `KaiКлавиатура`:**
  - 100% локальная клавиатура без доступа в сеть: Русский `ЙЦУКЕН` + English `QWERTY`, цифровой ряд, эмодзи и аниме-каомодзи, буфер обмена, перемещение курсора свайпом по пробелу, **6 тем** (включая своё фото из галереи) и **10 фоновых маскотов**.
- 🌐 **Двуязычный интерфейс (`Русский / English`):**
  - Полный перевод более 2270 строк интерфейса, модальных окон и уведомлений во вкладке `Система → Язык и о приложении → Language / Язык` (русский остаётся языком по умолчанию).

---

## 🚀 Установка с нуля за 2 минуты (краткая схема)

> Подробная пошаговая инструкция со всеми нюансами OriginOS и ColorOS: **[docs/GUIDE_RU.md](docs/GUIDE_RU.md)**.

### Шаг 0. Подготовка
Установите приложения **Google** (`com.google.android.googlequicksearchbox`) и **Google Gemini** (`com.google.android.apps.bard`), войдите в аккаунт Google и выберите Gemini цифровым помощником в настройках приложения Google.

### Шаг 1. Выберите один из 3 способов запуска

| Способ | Что сделать | Что даёт |
|---|---|---|
| **А. Через ПК Windows (15 сек, рекомендуется)** | Включите `Отладку по USB` (на ColorOS также `Отключение мониторинга разрешений`), подключите разблокированный телефон кабелем и запустите [`installer/Setup_Gemini_OriginOS.bat`](installer/Setup_Gemini_OriginOS.bat) → пункт **`[1]`**. | Сам скачивает `adb.exe` и свежий APK с проверкой `SHA-256`, выдаёт все права (`WRITE_SECURE_SETTINGS` и др.), привязывает кнопку питания и включает службу. |
| **Б. Без ПК через Shizuku (1 мин)** | Установите APK KaiAssist, запустите **Shizuku** через Беспроводную отладку, откройте `KaiAssist → Система` → разрешите Shizuku → нажмите **«Автонастройка через Shizuku»**. | Выдаёт все системные права прямо на смартфоне без компьютера. |
| **В. Вручную без ПК и Shizuku** | Установите APK → `Настройки → Приложения → KaiAssist → ⋮ → Разрешить ограниченные настройки` → включите `Специальные возможности → Скачанные приложения → KaiAssist`. | Включает жесты, AI-Фотостудию, Студию стиля и KaiКлавиатуру (без `WRITE_SECURE_SETTINGS`). |

### Шаг 2. Настройка фона и кнопки питания в прошивке
1. Для **KaiAssist** и **Google** включите: `Автозапуск`, `Всплывающие окна из фона`, `Отображение на экране блокировки` и режим батареи `Высокое фоновое энергопотребление / Не ограничивать`.
2. В настройках кнопки питания смартфона:
   - На **удержание (0,5 с)** оставьте штатного ассистента прошивки (**`Jovi / BlueLM`** на Vivo/iQOO или **`Breeno`** на OPPO/OnePlus) — KaiAssist мгновенно перехватывает его старт и открывает ваш ИИ, а **повторное удержание** открывает меню выключения.
   - На **двойное нажатие** выберите **`Vivo Wallet`** (или **`FinShell / OPPO Wallet`**) — KaiAssist перехватит его для чистого запуска Circle to Search.

---

## ⚡ Все возможности KaiAssist от А до Я

| Раздел | Что входит |
|---|---|
| **🎙 ИИ-мост и 15 действий жестов** | Вызов по **удержанию питания 0,5 с** (~420 мс с разморозкой `cgroup.freeze` Google без Root), **двойному клику питания**, **двойному тапу по крышке** (с калибровкой датчика удара) и **удержанию нижней планки** (с автоскрытием в играх/видео/клавиатуре и собственным блэклистом). Назначаются **15 действий**: `Google Gemini`, `Поиск по экрану (Circle to Search)`, `Спросить экран`, `ChatGPT` (панель / голосовой чат), `Perplexity`, `Яндекс Алиса`, `Перевод экрана (Lens)`, `Фонарик`, `Снимок экрана`, `Блокировка экрана`, `Звук / Вибро`, `Камера`, `Очистить буфер`, `Два окна`, `Шторка уведомлений`. |
| **📲 Системная интеграция** | **6 плиток Quick Settings** (`Голосовой ИИ`, `Поиск экрана`, `Спросить экран`, `Частный DNS`, `Кофеин 30 мин`, `Пауза / Вкл`), пункт **«Спросить у Gemini»** при выделении любого текста, **«Отправить в Gemini»** и **«AI-Ластик»** в меню «Поделиться», перехват голосового `Hi, Jovi` и `VTouch / Breeno Touch` (с защитой QR-сканера камеры), виджеты рабочего стола. |
| **🔔 Пуши и права (Анти-сон)** | Полноэкранный аудитор и разблокировщик для **любых выбранных приложений**: `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`, `SCHEDULE_EXACT_ALARM`, `cmd deviceidle whitelist` (Doze), `RUN_IN_BACKGROUND`, `RUN_ANY_IN_BACKGROUND`, запрет автоотзыва прав, отключение гибернации, `Standby Bucket = ACTIVE`, `cmd netpolicy` (фоновая сеть 24/7), опционально `Поверх окон / PiP`, плюс ускорение канала `Google FCM (GMS / GSF)`. Работает через Shizuku (с честной пост-проверкой в ОС) или экспортом ADB-скрипта + автономный скрипт [`installer/Fix_Push_Notifications.bat`](installer/Fix_Push_Notifications.bat). |
| **🪄 Оффлайн AI-Фотостудия** | 100% локальное удаление объектов на устройстве (ONNX Runtime, фото никуда не отправляются): `Умный выбор` (`SlimSAM-77` + `LaMa FFC`), 1-тап поиск и удаление `Прохожих` (`YOLOX-s`), `Блюр приватности`, ручная кисть, шторка `До / После`, `Undo / Redo (10 шагов)` и опциональная фоновая докачка модели `Ultra AI (1,23 ГБ)`. |
| **🎨 Студия стиля и KaiКлавиатура** | **Обои** (генератор сцен и палитр, экспорт PNG), **Значки** (`Аниме · 73` с 2 офлайн APK-паками для родного лаунчера OriginOS, `Lumi Glass 160`, `Aurora 160`, сторонние икон-паки, редактор ярлыков), **Экран** (виджеты `Lumi 4×6` и `5×9`, 9 пресетов стилизации), **KaiКлавиатура** (ЙЦУКЕН + QWERTY, свайп-курсор по пробелу, эмодзи/каомодзи, 6 тем, своё фото, 10 маскотов), **Шрифты** (`Manrope`, `Kai 01`, импорт `.ttf`/`.otf`). |
| **🧪 Инженерная панель Pro Lab** | Штатный системный **Частный DNS (DoT)** (`Авто / Выкл / Яндекс DNS / Свой DoT` — без VPN и прокси), диагностика DNS/TLS/HTTPS и портов `443 / 853`, живой монитор спутников **A-GPS / XTRA** без Shizuku, **USB-C ваттметр** с графиком мощности/температуры сессии, тюнер **120 Гц / анимаций / DPI**, **AMOLED-тестер**, **Турбо-кэш и ART** (+ перезапуск Google/CTS), тест **X-Axis вибрации**, скрытые инженерные меню **5G (`NR/LTE Only`, `CIT`)**. |
| **🧹 Безопасная очистка и Система** | Экран поштучного обзора **45 региональных китайских приложений** (`GlobalReviewActivity`), пакетная **Anti-Brick очистка** (защита 75 системных пакетов + 1-клик откат + [`installer/Debloat_OriginOS.bat`](installer/Debloat_OriginOS.bat)), чёрный список для игр и локальных LLM, **Доктор Gemini** с журналом триггеров, JSON-бэкап профиля, отчёт для 4PDA, OTA-обновления с проверкой `SHA-256`, переключение языка **RU / EN**. |

---

## 🛠️ Комплект скриптов для ПК Windows (`installer/`)

| Скрипт | Назначение |
|---|---|
| [`installer/Setup_Gemini_OriginOS.bat`](installer/Setup_Gemini_OriginOS.bat) | Установка/обновление APK с проверкой SHA-256, выдача всех системных прав, ремонт после OTA прошивки, диагностика, запуск Shizuku по USB, откат. |
| [`installer/Fix_Push_Notifications.bat`](installer/Fix_Push_Notifications.bat) | Автономная разблокировка уведомлений, фона, `Active Bucket`, Doze и фоновой сети 24/7 (авто-список важных, ручной выбор любых приложений или откат) без Shizuku. |
| [`installer/Debloat_OriginOS.bat`](installer/Debloat_OriginOS.bat) | Anti-Brick аудит, 3 уровня безопасного отключения китайского балласта OriginOS и восстановление из снимков `installer/backups/`. |

---

## 📱 Поддерживаемые устройства

- **Vivo / iQOO (`OriginOS 4, 5, 6, 7` · Android 11 – 17):** Vivo X300 / X200 / X100 / X90 (включая Pro, Mini, Ultra), X Fold / X Flip, V / S-серии, iQOO 13 / 12 / 11 / Neo / Z-серии, планшеты Vivo Pad и iQOO Pad.
- **OPPO / OnePlus / Realme (`ColorOS China` · Android 11 – 17):** Find X8 / X7 / X6, Find N, OnePlus 13 / 12 / 11 / Ace, Realme GT-серия.

---

## 🇬🇧 English Summary

**KaiAssist v6.4.7** (full **English & Russian UI** built-in — switch anytime in `System → Language & about → Language / Язык`) brings a complete rootless toolkit to Chinese **OriginOS (Vivo / iQOO)** and **ColorOS (OPPO / OnePlus / Realme)** devices:
- **0.5s Power Hold & Multi-Gesture AI Bridge:** replaces locked Chinese assistants (Jovi / Breeno) with **15 assignable actions** (`Google Gemini` with ~420ms cgroup-unfreeze voice launch, `Circle to Search`, `Ask Screen`, `ChatGPT`, `Perplexity`, `Yandex Alice`, `Lens Translate`, `Flashlight`, `Split Screen`, etc.) across Power Hold, Double-Press Power, Double Back Tap, Bottom Edge Pill, 6 Quick Settings tiles, Text Selection, and Share Sheet.
- **Push, Permissions & 1-Click Autostart (`Anti-Sleep`):** audits all installed apps and unlocks `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`, `SCHEDULE_EXACT_ALARM`, Doze whitelist, background execution, hibernation/auto-revoke protection, `ACTIVE` Standby Bucket, `netpolicy` 24/7 background data whitelist, Google FCM (`GMS/GSF`), plus 1-click ROM **Autostart** batch toggling via AccessibilityService (even without Shizuku) or the companion Windows script `installer/Fix_Push_Notifications.bat`.
- **100% On-Device AI Photo Studio:** offline `SlimSAM-77` + `LaMa FFC` smart object eraser, `YOLOX-s` passer-by removal, privacy blur, Before/After slider, 10-step Undo/Redo, and optional `Ultra AI` model pack.
- **Style Studio & Custom `KaiKeyboard`:** procedural wallpapers, 9 live icon styling presets, `Lumi 4×6` & `5×9` home widgets, 73 original anime icons + 2 bundled native OriginOS icon pack APKs, custom TTF/OTF app fonts, and a standalone offline `KaiKeyboard` IME (QWERTY + Cyrillic, spacebar cursor swipe, emoji/kaomoji, 6 themes + custom photo).

---

## ⚖️ Правовая информация, приватность и отказ от ответственности (`AS IS`)

1. **Без VPN и обхода блокировок:** приложение не содержит VPN, прокси или средств обхода блокировок. Раздел «Частный DNS» переключает исключительно штатную системную настройку Android `Private DNS (DoT)`.
2. **Приватность и 152-ФЗ:** обработка фотографий в AI-Фотостудии и ввод текста в `KaiКлавиатуре` происходят строго локально на смартфоне. Техническая телеметрия на российский сервер `kaistudio.ru` полностью необязательна, запрашивается отдельным чекбоксом и отключается в любой момент во вкладке `Система → Язык и о приложении`.
3. **Отказ от ответственности (`AS IS`):** ПО и скрипты предоставляются «как есть» под лицензией [MIT](LICENSE) без каких-либо гарантий. Все операции с системными правами (`ADB`, `Shizuku`, `AccessibilityService`, `WRITE_SECURE_SETTINGS`), энергосбережением и пакетами выполняются пользователем на собственный риск. Независимая разработка **KAI Studio** — проект не связан с Google LLC, Vivo или OPPO.
   - [Пользовательское соглашение](https://kaistudio.ru/legal/gemini/terms) · [Политика конфиденциальности](https://kaistudio.ru/legal/gemini/privacy) · [Согласие на телеметрию](https://kaistudio.ru/legal/gemini/consent)

Автор: **Kaiser / KAI Studio** ([@kaiser10669-svg](https://github.com/kaiser10669-svg) · [Telegram @kaiStudi](https://t.me/kaiStudi) · [YouTube](https://youtube.com/@KaiserReichDragon))
