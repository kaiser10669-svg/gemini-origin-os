# Шпаргалка: обновление облачных OEM-профилей KaiAssist (`oem-profiles-v1.json`)

1. **Что правим:** откройте `server_kaistudio/dl/oem-profiles-v1.json` (не меняйте `"schemaVersion": 1`!).
2. **Поднимите версию:** увеличьте `"profileVersion"` (например, `"1.0"` → `"1.1"`) и `"updatedAt"`.
3. **Патч под новую модель или Google App:** добавьте объект в массив `"overrides"`:
   - `match`: `driverId` (`originos_vivo` / `originos_iqoo` / `coloros_oplus` / `generic`), `brand`, `region` (`CN`/`GLOBAL`), `modelRegex`, `apiMin`/`apiMax`, `googleAppMinVersion`.
   - `patch` (для драйвера): `nativeAssistantPackages`, `walletPackages`, `hardwareKeyGuardHints`, `timings`, `featureFlags` (в т.ч. `killSwitchDoublePower`, `killSwitchAssistantIntercept`).
   - `gemini` (глобально для Google App): `micViewIdsAdd`, `listeningKeywordsAdd`, `micWaitMs`, `lockscreenTimeoutMs`, `maxMicClickAttempts`.
4. **Проверка синтаксиса:** убедитесь, что JSON валиден (без висячих запятых); неверные тайминги безопасно зажимаются clamping'ом внутри APK.
5. **Публикация:** загрузите файл в `/domains/kaistudio.ru/public_html/dl/oem-profiles-v1.json` (и продублируйте в `app/assets/oem_profiles_v1.json` для будущих сборок).
6. **Доставка:** клиенты подхватят обновление по `ETag` в фоне (до 6 ч) или мгновенно по кнопке проверки OTA в «Системе» — Hot-Reload без перезапуска службы.
