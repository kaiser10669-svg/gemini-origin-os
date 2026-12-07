# Деплой лицензионного сервера и моделей на `kaistudio.ru`

Все файлы уже собраны в папке `server_kaistudio/` и работают на обычном российском виртуальном хостинге (PHP 7.4/8.x + PDO SQLite + OpenSSL, без VPS и Docker).

## 1. Что залить на хостинг `kaistudio.ru`

| Локальный путь | Куда положить на `kaistudio.ru` | Назначение |
|---|---|---|
| `server_kaistudio/dl/kaiser_lama_pro_2025.onnx` | `/dl/kaiser_lama_pro_2025.onnx` | Нейросеть LaMa FFC Pro (88.3 МБ, Apache 2.0) |
| `server_kaistudio/dl/kaiser_slimsam_enc_q.onnx` | `/dl/kaiser_slimsam_enc_q.onnx` | SlimSAM-77 умное выделение — энкодер (8.5 МБ, Apache 2.0) |
| `server_kaistudio/dl/kaiser_slimsam_dec_q.onnx` | `/dl/kaiser_slimsam_dec_q.onnx` | SlimSAM-77 умное выделение — декодер (4.7 МБ, Apache 2.0) |
| `server_kaistudio/dl/kaiser_yolox_people_int8.onnx` | `/dl/kaiser_yolox_people_int8.onnx` | YOLOX-s детектор прохожих (8.7 МБ, Apache 2.0) |
| *(Опционально для Ultra 1.23 ГБ)* `realvis51-inpaint-int8-onnx` | `/dl/ultra/{unet,vae_encoder,vae_decoder,text_encoder}/` | Зеркало Ultra-диффузии на `kaistudio.ru` (если не залито — приложение само качает с HuggingFace с докачкой) |
| `server_kaistudio/dl/models-manifest.json` | `/dl/models-manifest.json` | Манифест моделей + SHA-256 |
| `server_kaistudio/api/license/*` | `/api/license/` | Эндпоинты активации, раздачи моделей и админки |
| `server_kaistudio/PRIVATE_KEEP_SECRET/` | **Выше `public_html`** (или рядом с закрытым `.htaccess`) | Приватный ключ подписи ECDSA P-256 (никому не отдавать!) |
| `server_kaistudio/pro/offer_ru.html` | `/pro/index.html` | Страница покупки Pro-доступа + оферта + 152-ФЗ / 156-ФЗ |
| `server_kaistudio/legal/gemini/*` | `/legal/gemini/` | Отдельные правовые страницы: `terms.html`, `privacy.html`, `consent.html` + `.htaccess` (доступны по `/legal/gemini/terms`, `/privacy`, `/consent`) |

## 2. Обязательная настройка после заливки

1. Открой `api/license/config.php`:
   - Замени `admin_token` на длинную случайную строку (64 символа).
   - Если вынес `PRIVATE_KEEP_SECRET/kaiser_pro_ec_private.pem` выше `public_html` (рекомендуется!), поправь `private_key_path`.
2. Проверь права на запись в `api/license/data/` (`chmod 750`), чтобы PHP мог создать `kaiser_licenses.sqlite`.
3. Убедись, что прямой доступ браузера к `/PRIVATE_KEEP_SECRET/kaiser_pro_ec_private.pem` и `/api/license/data/kaiser_licenses.sqlite` возвращает **HTTP 403 Forbidden** (через `.htaccess`).

## 3. Как выдавать ключи покупателям (2 способа)

### Способ А — Мгновенный старт через Telegram (даже без настройки PHP на сервере!)
Покупатель присылает тебе свой «Код устройства» из экрана активации (например `A1B2-C3D4-E5F6`), ты одной командой на ПК генерируешь подписанный офлайн-ключ `KPRO1...`:
```powershell
python server_kaistudio\tools\kaiser_keygen.py sign --device A1B2-C3D4-E5F6
```
Пользователь вставляет строку `KPRO1...` в приложение — Pro активируется **мгновенно и офлайн**!

### Способ Б — Автоматическая выдача после оплаты (ЮKassa / Robokassa / Telegram-бот)
После webhook успешной оплаты твой бот дергает `POST https://kaistudio.ru/api/license/admin.php` с заголовком `X-Admin-Token: <твой_токен>`:
```json
{"action": "create", "count": 1, "max_devices": 3, "note": "YooKassa #1042"}
```
В ответ приходит ключ `KAI-XXXX-XXXX-XXXX`, бот отправляет его покупателю (и пробивает чек НПД 4% / ИП). Покупатель вводит ключ в `Gemini by kaiser`, сервер привязывает устройство и выдаёт подписанный ECDSA-токен.

## 4. Юридическая чистота в РФ (актуализировано под 2025–2026 гг.)
- **281-ФЗ / КоАП 14.3 ч. 18 / 149-ФЗ:** приложение **не содержит VPN, прокси, вшитых SmartDNS-обходов и рекомендаций обхода блокировок**. Переключатель «Частный DNS» управляет только штатной настройкой Android (`Авто` / `Выкл` / `Яндекс DNS` DoT / пользовательский `Свой DoT`).
- **152-ФЗ и 156-ФЗ (отдельное согласие с 01.09.2025):**
  - Обработка фото в AI-Ластике происходит **100% локально на устройстве** (без передачи изображений на сервер).
  - До принятия условий в первом окне приложение **не отправляет** на сервер телеметрию, Support ID и хэш `ANDROID_ID`.
  - Пользовательское соглашение (AS IS) и согласие на техническую телеметрию разделены на **два отдельных чекбокса** и отдельные документы (`/legal/gemini/terms`, `/legal/gemini/privacy`, `/legal/gemini/consent`); согласие на телеметрию добровольное и отзывается в 1 клик на вкладке «Система».
  - В `activate.php` открытые IP-адреса не сохраняются (для rate-limit используется суточный солёный SHA-256 хэш).
  - **Обязательно на вашей стороне:** размещайте хостинг `kaistudio.ru` в ЦОД на территории РФ (ст. 18 152-ФЗ) и подайте бесплатное уведомление оператора ПДн в реестр РКН (ст. 22 152-ФЗ).
- **Налоги и ЗоЗПП (422-ФЗ / 54-ФЗ):** заполните ваши реальные реквизиты самозанятого (НПД 4%) или ИП (ФИО, ИНН, e-mail, Telegram) в `pro/offer_ru.html` и в `legal/gemini/{terms,privacy,consent}.html` до запуска продаж, и пробивайте чек в «Мой налог» на каждую оплату. В оферте честно отражён 48-часовой офлайн-лиз и порядок возврата.
- **Открытые лицензии (ГК РФ ч. 4):** `LaMa`, `SlimSAM-77`, `YOLOX-s`, `Shizuku API`, `AndroidHiddenApiBypass` (Apache 2.0), `ONNX Runtime` (MIT) и опциональный `Realistic Vision 5.1` (CreativeML OpenRAIL-M с уведомлением Attachment A) + дисклеймер товарных знаков встроены прямо в экран «Лицензии ПО и товарные знаки» приложения.
