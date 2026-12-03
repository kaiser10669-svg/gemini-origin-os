<div align="center">

![Gemini by kaiser Banner](docs/images/banner.png)

# 🌟 Gemini by kaiser (OriginOS China)

**Полноценный Google Gemini и Circle to Search на смартфонах Vivo и iQOO с китайской прошивкой OriginOS — БЕЗ ROOT!**

[![Android](https://img.shields.io/badge/Android-11%20--%2017-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://android.com)
[![OriginOS](https://img.shields.io/badge/OriginOS-4%20%7C%205%20%7C%206%20%7C%207-0052FF?style=for-the-badge)](https://vivo.com)
[![Root](https://img.shields.io/badge/Root-NOT%20REQUIRED-brightgreen?style=for-the-badge)](#)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg?style=for-the-badge)](LICENSE)

[🇷🇺 Инструкция на русском](#-о-проекте) | [🇬🇧 English Documentation](#-about-the-project) | [📥 Скачать APK v3.3.2 (Releases)](releases/Gemini_by_kaiser_v3.3.2.apk) | [📺 YouTube Видео-гайд](https://youtube.com/@KaiserReichDragon)

---

</div>

### 🆕 Что нового в v3.3.2:
- **🎯 Фикс Circle to Search по двойному нажатию питания (Vivo Wallet / VTouch)**: Устранён баг, из-за которого Google Circle to Search делал снимок поверх китайского кошелька вместо экрана приложения (`40 мс` не хватало на закрытие окна Wallet). Внедрён детерминированный контроль `ctsDismissWatcherRunnable`: служба ждёт реального фокуса кошелька (`isMatchingOverlayVisible`, чтобы `BACK` никогда не закрыл приложение пользователя), закрывает `com.vivo.wallet` / `com.vivo.quickpay` с автоповтором `BACK`, дожидается полного исчезновения окна из всех слоёв + `280 мс` на завершение анимации `SurfaceFlinger`, и только после этого запускает Circle to Search. Также увеличена задержка сворачивания шторки для плитки `CircleTileService` (`340 мс`).

### Что было в v3.3.1:
- **🧹 Встроенная Anti-Brick очистка китайщины OriginOS (прямо в приложении через Shizuku!)**: На вкладку `Система` добавлен инструмент **«Очистка китайского балласта»** в стилистике Obsidian & Brushed Gold — работает прямо со смартфона без ПК и Root:
  - Автоматический аудит мусора OriginOS на устройстве (виджеты, реклама, Quick Apps, HiBoard, браузер/клавы/V-Appstore, промо-приложения из preload);
  - **75 пакетов ядра в белом списке** (камера Zeiss, звонилка, пуши, перехват Gemini `copilot`/`wallet`/`SmartKey`/`vtouch`) + живая проверка `sharedUserId` и `FLAG_PERSISTENT` перед каждым действием;
  - Использование обратимого `pm disable-user --user 0` (без вызова окна пароля Vivo Account) + автоматическая заморозка в фоне для системно-связанных сервисов и кнопка **«Откат»** в 1 клик.

### Что было в v3.3.0 (KAI Studio Flagship Edition):
- **💎 Премиальная архитектура Obsidian & Brushed Gold**: Полный редизайн оболочки без визуального шума — матовый обсидиановый фон `#07080A`, панели из дымчатого анодированного стекла с направленным верхним бликом, монохромная прецизионная векторная графика, плавающий 3-сегментный док (`Пульт` | `Жесты` | `Система`), 72-зубчатый часовой циферблат телеметрии, аппаратные тумблеры и режим Edge-to-Edge без внешних UI-библиотек (вес APK v3.3.1 — `~300 КБ`).
- **⚡ Мгновенный запуск без задержки (`0 мс` буфер + кэш Binder IPC)**: Полностью устранён буфер ожидания при перехвате кнопки питания и кэшированы системные дескрипторы `IVoiceInteractionManagerService`.
- **🎙️ Безотказный авто-старт микрофона (`VOICE_RECOGNITION` + `!isClientSilenced()`)**: Исключено ложное подтверждение микрофона от фонового захвата `MIC` со стороны Vivo Copilot и устранён преждевременный клик по `assistant_robin_mic_button`, который выключал уже стартовавший микрофон в Google App `17.80+`. Резервный дожим микрофона теперь отсчитывает время строго от фактического появления окна `FloatyActivity` на экране.
- **🧠 Умная логика меню выключения и Auto-TTS**: Повторное удержание открывает меню питания в окне `1.15–3.2 сек` (или до `5 сек`, пока оверлей Gemini открыт на экране), не мешая повторному вызову ассистента после закрытия окна; защита Auto-TTS обновлена под верстку Google App `17.80+`.
- **🛡️ Фоновая стабильность и чистота ресурсов**: Автоматический контроль `assist_structure_enabled=1` и `assist_screenshot_enabled=1`, фоновая запись настроек только при реальном изменении (без лишних переподключений служб), устранение утечки `HardwareBuffer` в поиске по скриншоту и `deviceidle whitelist` для Google и Gemini в `Install_Gemini.bat` и Shizuku.

### Что было в v3.2.8:
- **🔥 Фикс Google App 17.80+ (Нативный запуск оверлея Gemini)**: После блокировки `HandsFreeActivity` со стороны Google, вызов переведён на системный `IVoiceInteractionManagerService.showSessionFromSession` (`HiddenApiBypass 6.1`) — нативный оверлей `FloatyActivity` с мгновенным микрофоном, подсветкой краёв и контекстом экрана без root и Shizuku.
- **🔍 Встроенный нативный Circle to Search**: Больше не требует стороннего MiCTS (MiCTS и Google Объектив остались как резервные варианты).
- **🛡️ Исправлены 8 найденных при аудите багов**: убраны слепые тапы по экрану других приложений, исправлен пропуск запусков через плитку/ярлык `TriggerActivity` (5/5), починена отправка фото в Gemini и Google Объектив (`ACTION_SEND` + `ClipData`), закрыт `ScreenshotProvider` (`exported="false"`), исправлен чек статуса Shizuku, расширена авто-настройка Shizuku и `Install_Gemini.bat` (больше не перезатирает другие службы спецвозможностей), убран дубль кнопки выключения и снижена нагрузка в `onAccessibilityEvent`.

### Что было в v3.2.6:
- **⚡ Авто-настройка в 1 клик через Shizuku**: Автоматическая выдача WRITE_SECURE_SETTINGS, активация службы спец. возможностей, отключение энергосбережения и перенаправление кнопки питания прямо из приложения — **без ПК**!
- **🔑 Полная интеграция API Shizuku**: Отображение статуса сервера и разрешения в реальном времени, встроенный запрос доступа прямо из приложения.
- **🎙️ Физический авто-клик микрофона Gemini**: Мгновенный переход Gemini в режим прослушивания голоса с аппаратным виброщелчком.
- **💡 Подсказка системных жестов OriginOS 7**: Удалены неработающие пункты меню, добавлена подробная подсказка по настройке удержания питания и тапа по спинке (Back Tap) со ссылкой в Настройки.

---

## 🇷🇺 О проекте

На смартфонах **Vivo** и **iQOO** для китайского рынка (на прошивке **OriginOS**) по умолчанию кнопка питания намертво привязана к китайскому голосовому ассистенту **Jovi** (BlueLM Copilot), а глобальный вызов Google Ассистента или Gemini заблокирован на уровне системы.

**Gemini by kaiser** — это легковесное, безопасное системное решение, которое:
1. Заменяет вызов Jovi на полноценный **голосовой оверлей Google Gemini** поверх любых запущенных приложений и игр.
2. Автоматически активирует **микрофон** и воспроизводит ответы **голосом вслух** (Auto-TTS).
3. Добавляет вызов **Circle to Search (MiCTS)** на **Двойное нажатие кнопки питания** (вместо китайского кошелька Vivo Wallet) и на двойной тап по спинке (Back Tap).
4. Оснащено благородным **тактильным виброоткликом (Haptic click)** при срабатывании всех жестов.
5. Интегрирует **«Спросить у Gemini»** в контекстное меню выделения текста и **«Отправить в Gemini»** в меню «Поделиться».
6. Включает **интерактивную панель переключателей и дашборд статуса компонентов** (Служба, MiCTS, Shizuku).
7. Сохраняет родное меню выключения / перезагрузки Vivo при повторном зажатии кнопки подряд.
8. Не требует **Root-прав**, сохраняет гарантию, банковские приложения (Mir Pay, Т-Банк, Сбер) и обновления по воздуху (OTA).

---

## ⚡ Главные возможности (v3.3)

| Функция | Описание |
|---|---|
| 🎙 **Оверлей Gemini на кнопку питания** | Удержание кнопки питания 0.5 сек открывает компактный плавающий оверлей Gemini без задержки. |
| 💳 **Двойной клик питания → Circle to Search** | Мгновенно перехватывает китайский кошелек Vivo Wallet и запускает Circle to Search (MiCTS). |
| 📳 **Тактильный виброотклик (Haptic Feedback)** | Короткий тактильный щелчок линейного вибромотора при срабатывании любого жеста. |
| 📝 **«Спросить у Gemini» при выделении текста** | Выделите текст в любом приложении — в меню появится пункт прямого запроса в Gemini. |
| 📤 **«Отправить в Gemini» через «Поделиться»** | Отправляйте фото или текст из любого приложения прямо в Gemini / Google Lens. |
| 📲 **Добавление плиток в шторку в один клик** | Добавляйте плитки Gemini и Circle to Search прямо из приложения через системное API Android 13+. |
| 📊 **Живой дашборд статуса компонентов** | Контроль активности службы спецвозможностей, Circle to Search (MiCTS) и сервера Shizuku. |
| ⚙️ **Интерактивные тумблеры настроек** | Удобное включение/отключение виброотклика, авто-озвучки TTS, жеста кошелька и меню питания. |
| 🗣 **Аппаратный голос «Hi, Jovi»** | Произнесите фразу пробуждения микрофона — откроется Google Gemini и сразу начнет слушать запрос на русском языке. |
| 🔘 **Родное меню выключения** | 2-е зажатие кнопки питания подряд открывает стандартное системное меню выключения/перезагрузки Vivo. |
| 🔋 **Фоновая оптимизация** | Утилита весит всего ~300 КБ, не расходует батарею и мгновенно просыпается при событии кнопки. |
| 🧹 **Встроенная и ПК очистка OriginOS** | Отключение китайского балласта и рекламы доступно прямо на вкладке `Система` через Shizuku (с откатом) или через ПК-скрипт [Debloat_OriginOS.bat](installer/Debloat_OriginOS.bat). |

---

## 📱 Поддерживаемые устройства

Работает на всех смартфонах и планшетах **Vivo** и **iQOO** с китайской версией **OriginOS 4, 5, 6 и 7 (Android 11 – 17)**:
- **Vivo X Series:** X300 Ultra, X300 Pro, X200, X200 Pro, X200 Pro Mini, X100, X100 Pro, X100 Ultra, X90, X80...
- **Vivo X Fold Series:** X Fold 3, X Fold 3 Pro, X Fold 2, X Flip...
- **iQOO Series:** iQOO 13, iQOO 12 / Pro, iQOO 11, iQOO Neo 9 / Pro, Neo 8, Z-серия...
- **Планшеты:** Vivo Pad 3 Pro, Vivo Pad 2, iQOO Pad...

---

## 🚀 Установка

### Способ 1: Автоустановка с ПК за 5 секунд (Рекомендуется)
1. Включите на смартфоне **Отладку по USB** (*Настройки -> Для разработчиков -> Отладка по USB*).
2. Подключите телефон к компьютеру кабелем.
3. Скачайте архив из [Releases](releases/) или папки `installer/`.
4. Запустите файл `Install_Gemini.bat`. Скрипт сам установит APK, выдаст нужные разрешения и переключит кнопку питания в OriginOS.

### Способ 2: Установка прямо на телефоне (Без ПК / Shizuku)
1. Установите [Gemini_by_kaiser_v3.3.2.apk](releases/Gemini_by_kaiser_v3.3.2.apk) (или [Gemini_by_kaiser_v3.2.apk](releases/Gemini_by_kaiser_v3.2.apk)).
2. Если тумблер в *Специальных возможностях* горит серым:
   - Откройте *Настройки -> Приложения -> Gemini by kaiser*.
   - В правом верхнем углу нажмите **3 точки** -> **Разрешить доступ с ограничениями** (Allow restricted settings).
   - Подтвердите паролем блокировки экрана.
3. Включите службу в *Специальных возможностях* -> *Скачанные службы* -> *Gemini by kaiser*.

### 🧹 Безопасная очистка китайского софта (Debloat OriginOS)
В папке `installer/` добавлен скрипт [Debloat_OriginOS.bat](installer/Debloat_OriginOS.bat) (и движок [Debloat_OriginOS.ps1](installer/Debloat_OriginOS.ps1)) с живой Anti-Brick защитой (`sharedUserId` / `PERSISTENT` чекер перед каждым действием, обратимое отключение `disable-user` без запроса пароля аккаунта Vivo и автоматическая заморозка фона для `no-root` сервисов):
- **[0] Сухой аудит** — показывает найденный китайский мусор и текущее потребление ОЗУ, ничего не меняя на телефоне.
- **[1] Безопасная очистка OriginOS** — отключает изолированные виджеты, рекламу (`com.vivo.are`, `com.vivo.nps`), и переводит защищённые без Root системные модули (`hybrid`, `hiboard`, `magazine`, `sdkplugin`, `familycare.local` и др.) в жёсткий фоновый режим (`restricted` + запрет автозапуска/уведомлений) с 0% риска для ядра и Настроек. Триггеры Gemini (`copilot`, `wallet`, `SmartKey`, `vtouch`) и камера Zeiss жёстко защищены.
- **[2] Расширенная очистка** — отключает браузер Vivo, клавиатуры Baidu/Jovi и `V-Appstore` **только** при наличии на устройстве альтернативы (Chrome/Yandex, Gboard/SwiftKey, Google Play/RuStore).
- **[3] Китайские медиа и промо** — выборочное отключение предустановленного/навязанного V-Appstore хлама (Douyin, Kuaishou, Sohu, читалки и др.) без потери пользовательских гаджет-приложений.
- **[4] Откат** — мгновенное включение отключённых пакетов (`pm enable`) и сброс фоновых ограничений из сохранённого бэкапа.

---

## 🇬🇧 About the Project (English)

On Chinese versions of **Vivo** and **iQOO** smartphones running **OriginOS**, the power button and voice trigger are hard-locked to the Chinese assistant **Jovi** (BlueLM Copilot).

**Gemini by kaiser** resolves this limitation safely without Root:
- Rebinds 0.5s power button hold to floating **Google Gemini overlay**.
- Voice-activated mic listening + speech synthesis response.
- Secondary power button hold retains the native Vivo Power Off / Restart menu.
- **Circle to Search** gesture via Double Press Power button (replaces Chinese Vivo Wallet) or Double Back Tap.
- Premium **Haptic click feedback** on linear vibration motor.
- **Process Text** ("Ask Gemini") & **Share Sheet** ("Send to Gemini") system integrations.
- Quick Settings tile request & in-app component health dashboard.
- Preserves full OTA updates, Knox/TEE security, and banking apps.

---

## 📄 Лицензия

Распространяется под свободной лицензией [MIT](LICENSE). Разрешено свободное использование, модификация и распространение.

Автор: **Kaiser** ([@kaiser10669-svg](https://github.com/kaiser10669-svg) • [@Kaiser](https://youtube.com/@KaiserReichDragon))
