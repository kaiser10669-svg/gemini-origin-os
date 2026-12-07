param(
    [ValidateSet('Menu', 'FullSetup', 'Repair', 'Diagnostics', 'StartShizuku', 'Debloat', 'Rollback')]
    [string]$Mode = 'Menu',
    [string]$Serial = ''
)

$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
[Console]::InputEncoding  = [System.Text.Encoding]::UTF8
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$script:PackageName = 'com.kaiserdev.geminitrigger'
$script:A11yComponent = 'com.kaiserdev.geminitrigger/com.kaiserdev.geminitrigger.GeminiPowerService'
$script:OtaManifestUrl = 'https://kaistudio.ru/dl/gemini-latest.json'
$script:DebloatScriptUrl = 'https://kaistudio.ru/dl/Debloat_OriginOS.ps1'
$script:PlatformToolsUrl = 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip'
$script:WorkDir = Join-Path $env:TEMP 'GeminiByKaiserSetup'
if (-not (Test-Path $script:WorkDir)) {
    New-Item -ItemType Directory -Force -Path $script:WorkDir | Out-Null
}

function Write-Header {
    Clear-Host
    Write-Host '======================================================================' -ForegroundColor DarkYellow
    Write-Host '   KAIASSIST (KAI Studio)  ·  МАСТЕР УСТАНОВКИ И НАСТРОЙКИ ORIGINOS (ПК)    ' -ForegroundColor Yellow
    Write-Host '   KAI Studio (kaistudio.ru)  ·  Vivo / iQOO / OPPO Android 11-17     ' -ForegroundColor Gray
    Write-Host '   AS IS: на свой страх и риск. Использование = согласие с условиями  ' -ForegroundColor DarkGray
    Write-Host '   и телеметрией: https://kaistudio.ru/legal/gemini/terms             ' -ForegroundColor DarkGray
    Write-Host '======================================================================' -ForegroundColor DarkYellow
    Write-Host ''
}

function Write-Step([string]$msg) {
    Write-Host "  [*] $msg" -ForegroundColor Cyan
}

function Write-Ok([string]$msg) {
    Write-Host "  [OK] $msg" -ForegroundColor Green
}

function Write-Warn([string]$msg) {
    Write-Host "  [!] $msg" -ForegroundColor Yellow
}

function Write-Err([string]$msg) {
    Write-Host "  [ОШИБКА] $msg" -ForegroundColor Red
}

function Resolve-AdbExe {
    $candidates = @(
        (Join-Path $PSScriptRoot 'platform-tools\adb.exe'),
        (Join-Path $script:WorkDir 'platform-tools\adb.exe'),
        (Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe')
    )
    foreach ($c in $candidates) {
        if ($c -and (Test-Path $c)) { return $c }
    }
    $cmd = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }

    Write-Warn 'На компьютере не найден adb.exe (Android Platform-Tools).'
    $ans = Read-Host '  Скачать официальный Google Platform-Tools автоматически (~6 МБ)? [Y/n]'
    if ($ans -and $ans.Trim().ToLowerInvariant() -eq 'n') {
        throw 'Для работы скрипта нужен adb.exe (Android Platform-Tools).'
    }

    $zipPath = Join-Path $script:WorkDir 'platform-tools.zip'
    Write-Step 'Загрузка Google Android Platform-Tools...'
    Invoke-WebRequest -UseBasicParsing -Uri $script:PlatformToolsUrl -OutFile $zipPath
    Write-Step 'Распаковка adb.exe...'
    Expand-Archive -Path $zipPath -DestinationPath $script:WorkDir -Force
    Remove-Item -Force -ErrorAction SilentlyContinue $zipPath
    $extracted = Join-Path $script:WorkDir 'platform-tools\adb.exe'
    if (-not (Test-Path $extracted)) {
        throw 'Не удалось извлечь adb.exe из архива Google Platform-Tools.'
    }
    Write-Ok "Готово: $extracted"
    return $extracted
}

function Invoke-Adb {
    param(
        [Parameter(Mandatory = $true)]
        [string[]]$ArgsList,
        [switch]$IgnoreError
    )
    $allArgs = @()
    if ($script:SelectedSerial) {
        $allArgs += @('-s', $script:SelectedSerial)
    }
    $allArgs += $ArgsList
    $output = & $script:AdbExe @allArgs 2>&1
    $exitCode = $LASTEXITCODE
    $text = ($output | ForEach-Object { "$_" }) -join "`n"
    if ($exitCode -ne 0 -and -not $IgnoreError) {
        throw "ADB ошибка (код $exitCode): $text"
    }
    return [pscustomobject]@{
        Code   = $exitCode
        Output = $text.Trim()
    }
}

function Wait-ForDevice {
    Write-Step 'Поиск подключённого смартфона Vivo / iQOO...'
    & $script:AdbExe start-server | Out-Null

    for ($attempt = 1; $attempt -le 20; $attempt++) {
        $raw = & $script:AdbExe devices 2>&1
        $lines = @($raw | Select-Object -Skip 1 | Where-Object { $_.Trim() -ne '' })
        $ready = @()
        $unauth = @()

        foreach ($line in $lines) {
            if ($line -match '^(\S+)\s+device\b') {
                $ready += $matches[1]
            } elseif ($line -match '^(\S+)\s+unauthorized\b') {
                $unauth += $matches[1]
            }
        }

        if ($ready.Count -gt 0) {
            if ($Serial -and ($ready -contains $Serial)) {
                $script:SelectedSerial = $Serial
            } else {
                $script:SelectedSerial = $ready[0]
            }
            $model = (Invoke-Adb @('shell', 'getprop', 'ro.product.model') -IgnoreError).Output
            $android = (Invoke-Adb @('shell', 'getprop', 'ro.build.version.release') -IgnoreError).Output
            $build = (Invoke-Adb @('shell', 'getprop', 'ro.build.display.id') -IgnoreError).Output
            Write-Ok "Подключено: $model (Android $android · $build) [$($script:SelectedSerial)]"
            return $true
        }

        if ($unauth.Count -gt 0) {
            Write-Warn 'Смартфон обнаружен, но ждёт подтверждения!'
            Write-Host '     → Разблокируйте экран телефона, поставьте галочку «Всегда разрешать» и нажмите «Разрешить».' -ForegroundColor Yellow
        } elseif ($attempt -eq 1) {
            Write-Host ''
            Write-Host '  Как включить «Отладку по USB» на Vivo / iQOO OriginOS:' -ForegroundColor White
            Write-Host '    1. Настройки → О телефоне → Информация о ПО → 7 раз нажмите на «Версия ПО»' -ForegroundColor Gray
            Write-Host '    2. Настройки → Управление системой → Для разработчиков → включите «Отладка по USB»' -ForegroundColor Gray
            Write-Host '    3. Подключите кабель USB к компьютеру (режим передачи файлов) и нажмите «Разрешить»' -ForegroundColor Gray
            Write-Host ''
        }

        Write-Host "`r  Ожидание устройства ($attempt/20)..." -NoNewline -ForegroundColor DarkGray
        Start-Sleep -Seconds 2
    }
    Write-Host ''
    throw 'Смартфон не найден по USB. Проверьте кабель и включите «Отладку по USB».'
}

function Resolve-LatestApk {
    $localCandidates = @(
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_latest.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_latest.apk')
    )
    $newestRel = Get-ChildItem (Join-Path $PSScriptRoot '..\releases\*.apk') -ErrorAction SilentlyContinue | Where-Object { param(
    [ValidateSet('Menu', 'FullSetup', 'Repair', 'Diagnostics', 'StartShizuku', 'Debloat', 'Rollback')]
    [string]$Mode = 'Menu',
    [string]$Serial = ''
)

$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
[Console]::InputEncoding  = [System.Text.Encoding]::UTF8
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$script:PackageName = 'com.kaiserdev.geminitrigger'
$script:A11yComponent = 'com.kaiserdev.geminitrigger/com.kaiserdev.geminitrigger.GeminiPowerService'
$script:OtaManifestUrl = 'https://kaistudio.ru/dl/gemini-latest.json'
$script:DebloatScriptUrl = 'https://kaistudio.ru/dl/Debloat_OriginOS.ps1'
$script:PlatformToolsUrl = 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip'
$script:WorkDir = Join-Path $env:TEMP 'GeminiByKaiserSetup'
if (-not (Test-Path $script:WorkDir)) {
    New-Item -ItemType Directory -Force -Path $script:WorkDir | Out-Null
}

function Write-Header {
    Clear-Host
    Write-Host '======================================================================' -ForegroundColor DarkYellow
    Write-Host '   KAIASSIST (KAI Studio)  ·  МАСТЕР УСТАНОВКИ И НАСТРОЙКИ ORIGINOS (ПК)    ' -ForegroundColor Yellow
    Write-Host '   KAI Studio (kaistudio.ru)  ·  Vivo / iQOO / OPPO Android 11-17     ' -ForegroundColor Gray
    Write-Host '   AS IS: на свой страх и риск. Использование = согласие с условиями  ' -ForegroundColor DarkGray
    Write-Host '   и телеметрией: https://kaistudio.ru/legal/gemini/terms             ' -ForegroundColor DarkGray
    Write-Host '======================================================================' -ForegroundColor DarkYellow
    Write-Host ''
}

function Write-Step([string]$msg) {
    Write-Host "  [*] $msg" -ForegroundColor Cyan
}

function Write-Ok([string]$msg) {
    Write-Host "  [OK] $msg" -ForegroundColor Green
}

function Write-Warn([string]$msg) {
    Write-Host "  [!] $msg" -ForegroundColor Yellow
}

function Write-Err([string]$msg) {
    Write-Host "  [ОШИБКА] $msg" -ForegroundColor Red
}

function Resolve-AdbExe {
    $candidates = @(
        (Join-Path $PSScriptRoot 'platform-tools\adb.exe'),
        (Join-Path $script:WorkDir 'platform-tools\adb.exe'),
        (Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe')
    )
    foreach ($c in $candidates) {
        if ($c -and (Test-Path $c)) { return $c }
    }
    $cmd = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }

    Write-Warn 'На компьютере не найден adb.exe (Android Platform-Tools).'
    $ans = Read-Host '  Скачать официальный Google Platform-Tools автоматически (~6 МБ)? [Y/n]'
    if ($ans -and $ans.Trim().ToLowerInvariant() -eq 'n') {
        throw 'Для работы скрипта нужен adb.exe (Android Platform-Tools).'
    }

    $zipPath = Join-Path $script:WorkDir 'platform-tools.zip'
    Write-Step 'Загрузка Google Android Platform-Tools...'
    Invoke-WebRequest -UseBasicParsing -Uri $script:PlatformToolsUrl -OutFile $zipPath
    Write-Step 'Распаковка adb.exe...'
    Expand-Archive -Path $zipPath -DestinationPath $script:WorkDir -Force
    Remove-Item -Force -ErrorAction SilentlyContinue $zipPath
    $extracted = Join-Path $script:WorkDir 'platform-tools\adb.exe'
    if (-not (Test-Path $extracted)) {
        throw 'Не удалось извлечь adb.exe из архива Google Platform-Tools.'
    }
    Write-Ok "Готово: $extracted"
    return $extracted
}

function Invoke-Adb {
    param(
        [Parameter(Mandatory = $true)]
        [string[]]$ArgsList,
        [switch]$IgnoreError
    )
    $allArgs = @()
    if ($script:SelectedSerial) {
        $allArgs += @('-s', $script:SelectedSerial)
    }
    $allArgs += $ArgsList
    $output = & $script:AdbExe @allArgs 2>&1
    $exitCode = $LASTEXITCODE
    $text = ($output | ForEach-Object { "$_" }) -join "`n"
    if ($exitCode -ne 0 -and -not $IgnoreError) {
        throw "ADB ошибка (код $exitCode): $text"
    }
    return [pscustomobject]@{
        Code   = $exitCode
        Output = $text.Trim()
    }
}

function Wait-ForDevice {
    Write-Step 'Поиск подключённого смартфона Vivo / iQOO...'
    & $script:AdbExe start-server | Out-Null

    for ($attempt = 1; $attempt -le 20; $attempt++) {
        $raw = & $script:AdbExe devices 2>&1
        $lines = @($raw | Select-Object -Skip 1 | Where-Object { $_.Trim() -ne '' })
        $ready = @()
        $unauth = @()

        foreach ($line in $lines) {
            if ($line -match '^(\S+)\s+device\b') {
                $ready += $matches[1]
            } elseif ($line -match '^(\S+)\s+unauthorized\b') {
                $unauth += $matches[1]
            }
        }

        if ($ready.Count -gt 0) {
            if ($Serial -and ($ready -contains $Serial)) {
                $script:SelectedSerial = $Serial
            } else {
                $script:SelectedSerial = $ready[0]
            }
            $model = (Invoke-Adb @('shell', 'getprop', 'ro.product.model') -IgnoreError).Output
            $android = (Invoke-Adb @('shell', 'getprop', 'ro.build.version.release') -IgnoreError).Output
            $build = (Invoke-Adb @('shell', 'getprop', 'ro.build.display.id') -IgnoreError).Output
            Write-Ok "Подключено: $model (Android $android · $build) [$($script:SelectedSerial)]"
            return $true
        }

        if ($unauth.Count -gt 0) {
            Write-Warn 'Смартфон обнаружен, но ждёт подтверждения!'
            Write-Host '     → Разблокируйте экран телефона, поставьте галочку «Всегда разрешать» и нажмите «Разрешить».' -ForegroundColor Yellow
        } elseif ($attempt -eq 1) {
            Write-Host ''
            Write-Host '  Как включить «Отладку по USB» на Vivo / iQOO OriginOS:' -ForegroundColor White
            Write-Host '    1. Настройки → О телефоне → Информация о ПО → 7 раз нажмите на «Версия ПО»' -ForegroundColor Gray
            Write-Host '    2. Настройки → Управление системой → Для разработчиков → включите «Отладка по USB»' -ForegroundColor Gray
            Write-Host '    3. Подключите кабель USB к компьютеру (режим передачи файлов) и нажмите «Разрешить»' -ForegroundColor Gray
            Write-Host ''
        }

        Write-Host "`r  Ожидание устройства ($attempt/20)..." -NoNewline -ForegroundColor DarkGray
        Start-Sleep -Seconds 2
    }
    Write-Host ''
    throw 'Смартфон не найден по USB. Проверьте кабель и включите «Отладку по USB».'
}

function Resolve-LatestApk {
    $localCandidates = @(
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v5.1.5.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v5.1.4.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v5.1.4.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v5.1.3.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v5.1.3.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v5.0.0.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v5.0.0.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v4.0.0.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.9.2.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v3.9.2.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.9.1.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.9.0.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.8.2.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.5.1.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v3.2.apk')
    )
    $localFallback = $null
    foreach ($p in $localCandidates) {
        if (Test-Path $p) {
            $localFallback = (Resolve-Path $p).Path
            break
        }
    }

    Write-Step 'Проверка актуального релиза на https://kaistudio.ru/dl/gemini-latest.json ...'
    try {
        $manifest = Invoke-RestMethod -UseBasicParsing -Uri $script:OtaManifestUrl -TimeoutSec 8
        if ($manifest -and $manifest.apkUrl -and $manifest.sha256) {
            $targetName = "Gemini_by_kaiser_v$($manifest.shortVersion).apk"
            if ($localFallback) {
                $localHash = (Get-FileHash -Path $localFallback -Algorithm SHA256).Hash.ToLowerInvariant()
                if ($localHash -eq $manifest.sha256.ToLowerInvariant()) {
                    Write-Ok "Локальный APK v$($manifest.shortVersion) актуален (SHA-256 совпал)."
                    return $localFallback
                }
            }

            $dlPath = Join-Path $script:WorkDir $targetName
            if (Test-Path $dlPath) {
                $cachedHash = (Get-FileHash -Path $dlPath -Algorithm SHA256).Hash.ToLowerInvariant()
                if ($cachedHash -eq $manifest.sha256.ToLowerInvariant()) {
                    Write-Ok "Используется проверенный кэш $targetName (SHA-256 OK)."
                    return $dlPath
                }
            }

            Write-Step "Загрузка официального APK v$($manifest.shortVersion) с kaistudio.ru..."
            Invoke-WebRequest -UseBasicParsing -Uri $manifest.apkUrl -OutFile $dlPath
            $actualHash = (Get-FileHash -Path $dlPath -Algorithm SHA256).Hash.ToLowerInvariant()
            if ($actualHash -ne $manifest.sha256.ToLowerInvariant()) {
                Remove-Item -Force -ErrorAction SilentlyContinue $dlPath
                throw 'Контрольная сумма SHA-256 загруженного APK не совпала!'
            }
            Write-Ok "APK v$($manifest.shortVersion) загружен и проверен по SHA-256."
            return $dlPath
        }
    } catch {
        Write-Warn "Не удалось связаться с kaistudio.ru: $($_.Exception.Message)"
    }

    if ($localFallback) {
        Write-Ok "Используется локальный APK: $localFallback"
        return $localFallback
    }
    throw 'Не найден ни локальный APK, ни доступ к kaistudio.ru.'
}

function Apply-SystemPermissionsAndBridge {
    Write-Step '[1/3] Выдача системных разрешений и снятие ограничений батареи...'
    Invoke-Adb @('shell', 'pm', 'grant', $script:PackageName, 'android.permission.WRITE_SECURE_SETTINGS') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'pm', 'grant', $script:PackageName, 'android.permission.POST_NOTIFICATIONS') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'cmd', 'appops', 'set', $script:PackageName, 'WRITE_SETTINGS', 'allow') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'cmd', 'appops', 'set', $script:PackageName, 'SYSTEM_ALERT_WINDOW', 'allow') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'cmd', 'appops', 'set', $script:PackageName, 'ACCESS_RESTRICTED_SETTINGS', 'allow') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'dumpsys', 'deviceidle', 'whitelist', "+$($script:PackageName)") -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'dumpsys', 'deviceidle', 'whitelist', '+com.google.android.googlequicksearchbox') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'dumpsys', 'deviceidle', 'whitelist', '+com.google.android.apps.bard') -IgnoreError | Out-Null

    Write-Step '[2/3] Назначение Google системным ассистентом и привязка кнопки питания (OriginOS / ColorOS)...'
    $gsaVis = 'com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService'
    $gsaRec = 'com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService'
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'assistant', $gsaVis) -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'voice_interaction_service', $gsaVis) -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'voice_recognition_service', $gsaRec) -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'assist_structure_enabled', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'assist_screenshot_enabled', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'long_press_power_key', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'global', 'power_button_long_press', '5') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'system', 'vivo_jovi_power_wakeup_switch', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'vivo_jovi_power_wakeup_switch', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'system', 'voicewakeup_switch', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'copilot_voicewakeup_feedback', '0') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'setting_voice_mode', '2') -IgnoreError | Out-Null
    # OPPO / OnePlus / Realme ColorOS China flags (Breeno power-hold trigger)
    Invoke-Adb @('shell', 'settings', 'put', 'system', 'key_long_press_power_enable', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'key_long_press_power_enable', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'system', 'quick_launch_voice_assistant', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'oplus_customize_power_key_long_press', '1') -IgnoreError | Out-Null

    Write-Step '[3/3] Включение службы Спец. возможностей без затирания других служб...'
    $curr = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'enabled_accessibility_services') -IgnoreError).Output
    if ([string]::IsNullOrWhiteSpace($curr) -or $curr -eq 'null') {
        $nextVal = $script:A11yComponent
    } elseif ($curr -like "*$($script:A11yComponent)*") {
        $nextVal = $curr
    } else {
        $nextVal = "$curr`:$($script:A11yComponent)"
    }
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'enabled_accessibility_services', $nextVal) -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'accessibility_enabled', '1') -IgnoreError | Out-Null
    Write-Ok 'Системные права, ассистент Google, кнопка питания и перехват активированы!'
}

function Run-FullSetup {
    Write-Host ''
    $apkPath = Resolve-LatestApk
    Write-Step "Установка приложения на смартфон ($(Split-Path $apkPath -Leaf))..."
    $res = Invoke-Adb @('install', '-r', '-d', $apkPath) -IgnoreError
    if ($res.Code -ne 0) {
        Write-Warn 'Стандартный install вернул ошибку, пробуем установку для --user 0...'
        $res2 = Invoke-Adb @('install', '--user', '0', '-r', '-d', $apkPath) -IgnoreError
        if ($res2.Code -ne 0) {
            throw "Не удалось установить APK. Разблокируйте экран телефона и повторите.`n$($res2.Output)"
        }
    }
    Write-Ok 'Приложение Gemini by kaiser успешно установлено.'

    Apply-SystemPermissionsAndBridge

    Write-Step 'Открытие Gemini by kaiser на экране смартфона...'
    Invoke-Adb @('shell', 'am', 'start', '-n', "$($script:PackageName)/.InfoActivity") -IgnoreError | Out-Null
    Start-Sleep -Seconds 2

    Write-Host ''
    Run-Diagnostics

    Write-Host ''
    Write-Host '======================================================================' -ForegroundColor Green
    Write-Host '   ГОТОВО! ЧТО ОСТАЛОСЬ СДЕЛАТЬ НА ЭКРАНЕ СМАРТФОНА (10 СЕКУНД):      ' -ForegroundColor Green
    Write-Host '======================================================================' -ForegroundColor Green
    Write-Host '  1. В приложении откройте вкладку «Система» → «Google на экране блокировки»' -ForegroundColor White
    Write-Host '     и «Фоновый режим Gemini by kaiser» — включите Автозапуск и Экран блокировки.' -ForegroundColor Gray
    Write-Host '  2. На вкладке «Жесты» выберите удобные способы Circle to Search:' -ForegroundColor White
    Write-Host '     • Двойной клик питания  • Двойной тап по крышке  • Удержание нижней планки' -ForegroundColor Gray
    Write-Host '  3. Зажмите кнопку питания на 0,5 с — откроется голосовой Google Gemini!' -ForegroundColor Yellow
    Write-Host ''
}

function Run-Diagnostics {
    Write-Host '--- ЖИВАЯ ДИАГНОСТИКА ORIGINOS ---' -ForegroundColor Cyan

    $pkgs = (Invoke-Adb @('shell', 'pm', 'list', 'packages') -IgnoreError).Output
    $hasApp = $pkgs -match 'package:com\.kaiserdev\.geminitrigger\b'
    $hasGoogle = $pkgs -match 'package:com\.google\.android\.googlequicksearchbox\b'
    $hasGemini = $pkgs -match 'package:com\.google\.android\.apps\.bard\b'
    $hasShizuku = $pkgs -match 'package:moe\.shizuku\.privileged\.api\b'

    $vis = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'voice_interaction_service') -IgnoreError).Output
    $a11y = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'enabled_accessibility_services') -IgnoreError).Output
    $lppk = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'long_press_power_key') -IgnoreError).Output
    $dump = (Invoke-Adb @('shell', 'dumpsys', 'accessibility') -IgnoreError).Output
    $permDump = (Invoke-Adb @('shell', 'dumpsys', 'package', $script:PackageName) -IgnoreError).Output

    $hasWriteSecure = $permDump -match 'android\.permission\.WRITE_SECURE_SETTINGS: granted=true'
    $svcAlive = ($dump -match 'GeminiPowerService') -or ($dump -match 'Gemini by kaiser')

    function Show-Check([string]$label, [bool]$ok, [string]$detail) {
        if ($ok) {
            Write-Host ("  [ OK ] {0,-34} {1}" -f $label, $detail) -ForegroundColor Green
        } else {
            Write-Host ("  [ !! ] {0,-34} {1}" -f $label, $detail) -ForegroundColor Yellow
        }
    }

    $a11yListed = ($a11y -like "*$($script:A11yComponent)*")
    Show-Check 'Gemini by kaiser установлен' $hasApp $(if ($hasApp) { 'Да' } else { 'Нет — выберите пункт [1]' })
    Show-Check 'Google App установлен' $hasGoogle $(if ($hasGoogle) { 'Да' } else { 'Установите Google из Play Store' })
    Show-Check 'Google Gemini установлен' $hasGemini $(if ($hasGemini) { 'Да' } else { 'Рекомендуется установить Gemini' })
    Show-Check 'Право WRITE_SECURE_SETTINGS' $hasWriteSecure $(if ($hasWriteSecure) { 'Выдано' } else { 'Нет — выберите пункт [2]' })
    Show-Check 'Ассистент по умолчанию' ($vis -like '*googlequicksearchbox*') $vis
    Show-Check 'Служба в enabled_accessibility' $a11yListed $(if ($a11yListed) { 'Прописана' } else { 'Не прописана' })
    Show-Check 'Служба GeminiPowerService жива' $svcAlive $(if ($svcAlive) { 'Работает в памяти' } else { 'Остановлена — проверьте пункт [2]' })
    Show-Check 'Удержание питания (OriginOS)' ($lppk -eq '1') "long_press_power_key=$lppk"
    Show-Check 'Shizuku установлен (опция)' $hasShizuku $(if ($hasShizuku) { 'Да (можно запускать по USB)' } else { 'Не установлен' })
}

function Run-StartShizuku {
    Write-Step 'Поиск установленного Shizuku на смартфоне...'
    $shizukuPath = (Invoke-Adb @('shell', 'pm', 'path', 'moe.shizuku.privileged.api') -IgnoreError).Output
    if ([string]::IsNullOrWhiteSpace($shizukuPath)) {
        Write-Warn 'Приложение Shizuku не установлено на смартфоне. Скачайте его с https://shizuku.rikka.app'
        return
    }
    Write-Step 'Запуск сервера Shizuku через USB ADB...'
    $cmd = 'if [ -f /sdcard/Android/data/moe.shizuku.privileged.api/start.sh ]; then sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh; else LIB=$(pm path moe.shizuku.privileged.api | sed "s/package://" | sed "s/base.apk/lib\/arm64\/libshizuku.so/"); [ -f "$LIB" ] && "$LIB" || echo "NO_SHIZUKU_BIN"; fi'
    $r = Invoke-Adb @('shell', $cmd) -IgnoreError
    Write-Host $r.Output -ForegroundColor Gray
    if ($r.Output -match 'NO_SHIZUKU_BIN') {
        Write-Warn 'Откройте приложение Shizuku на телефоне один раз, затем повторите запуск.'
    } else {
        Write-Ok 'Команда запуска сервера Shizuku выполнена!'
    }
}

function Run-Debloat {
    $localDebloat = Join-Path $PSScriptRoot 'Debloat_OriginOS.ps1'
    if (-not (Test-Path $localDebloat)) {
        Write-Step 'Загрузка модуля безопасной очистки Debloat_OriginOS.ps1 с kaistudio.ru...'
        $localDebloat = Join-Path $script:WorkDir 'Debloat_OriginOS.ps1'
        Invoke-WebRequest -UseBasicParsing -Uri $script:DebloatScriptUrl -OutFile $localDebloat
    }
    & $localDebloat -Mode Menu -Serial $script:SelectedSerial
}

function Run-Rollback {
    Write-Warn 'Сброс привязок Gemini by kaiser к стандартным параметрам OriginOS...'
    $curr = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'enabled_accessibility_services') -IgnoreError).Output
    if ($curr -and $curr -like "*$($script:A11yComponent)*") {
        $parts = @($curr -split ':' | Where-Object { $_ -and $_ -ne $script:A11yComponent })
        $nextVal = $parts -join ':'
        if ([string]::IsNullOrWhiteSpace($nextVal)) {
            Invoke-Adb @('shell', 'settings', 'delete', 'secure', 'enabled_accessibility_services') -IgnoreError | Out-Null
        } else {
            Invoke-Adb @('shell', 'settings', 'put', 'secure', 'enabled_accessibility_services', $nextVal) -IgnoreError | Out-Null
        }
    }
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'copilot_voicewakeup_feedback', '1') -IgnoreError | Out-Null
    Write-Ok 'Служба перехвата отключена. При необходимости приложение можно удалить как обычную программу.'
}

# === ENTRY POINT ===
Write-Header
$script:AdbExe = Resolve-AdbExe
Wait-ForDevice | Out-Null

if ($Mode -ne 'Menu') {
    switch ($Mode) {
        'FullSetup'    { Run-FullSetup }
        'Repair'       { Apply-SystemPermissionsAndBridge; Run-Diagnostics }
        'Diagnostics'  { Run-Diagnostics }
        'StartShizuku' { Run-StartShizuku }
        'Debloat'      { Run-Debloat }
        'Rollback'     { Run-Rollback }
    }
    exit 0
}

while ($true) {
    Write-Host ''
    Write-Host '  Выберите действие:' -ForegroundColor White
    Write-Host '    [1] Полная установка и настройка в 1 клик  (Рекомендуется)' -ForegroundColor Yellow
    Write-Host '    [2] Починить права и службу перехвата      (после OTA OriginOS)' -ForegroundColor White
    Write-Host '    [3] Живая диагностика телефона             (проверить все пункты)' -ForegroundColor White
    Write-Host '    [4] Запустить сервер Shizuku по USB        (без Wi-Fi отладки)' -ForegroundColor White
    Write-Host '    [5] Безопасная Anti-Brick очистка OriginOS (убрать китайщину)' -ForegroundColor White
    Write-Host '    [6] Откат системных привязок к заводским' -ForegroundColor DarkGray
    Write-Host '    [0] Выход' -ForegroundColor DarkGray
    Write-Host ''
    $choice = (Read-Host '  Введите номер [1-6, 0]').Trim()
    switch ($choice) {
        '1' { Run-FullSetup }
        '2' { Apply-SystemPermissionsAndBridge; Write-Host ''; Run-Diagnostics }
        '3' { Write-Host ''; Run-Diagnostics }
        '4' { Write-Host ''; Run-StartShizuku }
        '5' { Write-Host ''; Run-Debloat }
        '6' { Write-Host ''; Run-Rollback }
        '0' { break }
        default { Write-Warn 'Неверный пункт. Введите число от 0 до 6.' }
    }
    if ($choice -eq '0') { break }
}
.Name -notlike '*_debug.apk' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($newestRel) { $localCandidates += $newestRel.FullName },
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v5.1.4.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v5.1.4.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v5.1.3.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v5.1.3.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v5.0.0.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v5.0.0.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v4.0.0.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.9.2.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v3.9.2.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.9.1.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.9.0.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.8.2.apk'),
        (Join-Path $PSScriptRoot '..\releases\Gemini_by_kaiser_v3.5.1.apk'),
        (Join-Path $PSScriptRoot 'Gemini_by_kaiser_v3.2.apk')
    )
    $localFallback = $null
    foreach ($p in $localCandidates) {
        if (Test-Path $p) {
            $localFallback = (Resolve-Path $p).Path
            break
        }
    }

    Write-Step 'Проверка актуального релиза на https://kaistudio.ru/dl/gemini-latest.json ...'
    try {
        $manifest = Invoke-RestMethod -UseBasicParsing -Uri $script:OtaManifestUrl -TimeoutSec 8
        if ($manifest -and $manifest.apkUrl -and $manifest.sha256) {
            $targetName = "Gemini_by_kaiser_v$($manifest.shortVersion).apk"
            if ($localFallback) {
                $localHash = (Get-FileHash -Path $localFallback -Algorithm SHA256).Hash.ToLowerInvariant()
                if ($localHash -eq $manifest.sha256.ToLowerInvariant()) {
                    Write-Ok "Локальный APK v$($manifest.shortVersion) актуален (SHA-256 совпал)."
                    return $localFallback
                }
            }

            $dlPath = Join-Path $script:WorkDir $targetName
            if (Test-Path $dlPath) {
                $cachedHash = (Get-FileHash -Path $dlPath -Algorithm SHA256).Hash.ToLowerInvariant()
                if ($cachedHash -eq $manifest.sha256.ToLowerInvariant()) {
                    Write-Ok "Используется проверенный кэш $targetName (SHA-256 OK)."
                    return $dlPath
                }
            }

            Write-Step "Загрузка официального APK v$($manifest.shortVersion) с kaistudio.ru..."
            Invoke-WebRequest -UseBasicParsing -Uri $manifest.apkUrl -OutFile $dlPath
            $actualHash = (Get-FileHash -Path $dlPath -Algorithm SHA256).Hash.ToLowerInvariant()
            if ($actualHash -ne $manifest.sha256.ToLowerInvariant()) {
                Remove-Item -Force -ErrorAction SilentlyContinue $dlPath
                throw 'Контрольная сумма SHA-256 загруженного APK не совпала!'
            }
            Write-Ok "APK v$($manifest.shortVersion) загружен и проверен по SHA-256."
            return $dlPath
        }
    } catch {
        Write-Warn "Не удалось связаться с kaistudio.ru: $($_.Exception.Message)"
    }

    if ($localFallback) {
        Write-Ok "Используется локальный APK: $localFallback"
        return $localFallback
    }
    throw 'Не найден ни локальный APK, ни доступ к kaistudio.ru.'
}

function Apply-SystemPermissionsAndBridge {
    Write-Step '[1/3] Выдача системных разрешений и снятие ограничений батареи...'
    Invoke-Adb @('shell', 'pm', 'grant', $script:PackageName, 'android.permission.WRITE_SECURE_SETTINGS') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'pm', 'grant', $script:PackageName, 'android.permission.POST_NOTIFICATIONS') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'cmd', 'appops', 'set', $script:PackageName, 'WRITE_SETTINGS', 'allow') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'cmd', 'appops', 'set', $script:PackageName, 'SYSTEM_ALERT_WINDOW', 'allow') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'cmd', 'appops', 'set', $script:PackageName, 'ACCESS_RESTRICTED_SETTINGS', 'allow') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'dumpsys', 'deviceidle', 'whitelist', "+$($script:PackageName)") -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'dumpsys', 'deviceidle', 'whitelist', '+com.google.android.googlequicksearchbox') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'dumpsys', 'deviceidle', 'whitelist', '+com.google.android.apps.bard') -IgnoreError | Out-Null

    Write-Step '[2/3] Назначение Google системным ассистентом и привязка кнопки питания (OriginOS / ColorOS)...'
    $gsaVis = 'com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService'
    $gsaRec = 'com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService'
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'assistant', $gsaVis) -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'voice_interaction_service', $gsaVis) -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'voice_recognition_service', $gsaRec) -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'assist_structure_enabled', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'assist_screenshot_enabled', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'long_press_power_key', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'global', 'power_button_long_press', '5') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'system', 'vivo_jovi_power_wakeup_switch', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'vivo_jovi_power_wakeup_switch', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'system', 'voicewakeup_switch', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'copilot_voicewakeup_feedback', '0') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'setting_voice_mode', '2') -IgnoreError | Out-Null
    # OPPO / OnePlus / Realme ColorOS China flags (Breeno power-hold trigger)
    Invoke-Adb @('shell', 'settings', 'put', 'system', 'key_long_press_power_enable', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'key_long_press_power_enable', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'system', 'quick_launch_voice_assistant', '1') -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'oplus_customize_power_key_long_press', '1') -IgnoreError | Out-Null

    Write-Step '[3/3] Включение службы Спец. возможностей без затирания других служб...'
    $curr = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'enabled_accessibility_services') -IgnoreError).Output
    if ([string]::IsNullOrWhiteSpace($curr) -or $curr -eq 'null') {
        $nextVal = $script:A11yComponent
    } elseif ($curr -like "*$($script:A11yComponent)*") {
        $nextVal = $curr
    } else {
        $nextVal = "$curr`:$($script:A11yComponent)"
    }
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'enabled_accessibility_services', $nextVal) -IgnoreError | Out-Null
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'accessibility_enabled', '1') -IgnoreError | Out-Null
    Write-Ok 'Системные права, ассистент Google, кнопка питания и перехват активированы!'
}

function Run-FullSetup {
    Write-Host ''
    $apkPath = Resolve-LatestApk
    Write-Step "Установка приложения на смартфон ($(Split-Path $apkPath -Leaf))..."
    $res = Invoke-Adb @('install', '-r', '-d', $apkPath) -IgnoreError
    if ($res.Code -ne 0) {
        Write-Warn 'Стандартный install вернул ошибку, пробуем установку для --user 0...'
        $res2 = Invoke-Adb @('install', '--user', '0', '-r', '-d', $apkPath) -IgnoreError
        if ($res2.Code -ne 0) {
            throw "Не удалось установить APK. Разблокируйте экран телефона и повторите.`n$($res2.Output)"
        }
    }
    Write-Ok 'Приложение Gemini by kaiser успешно установлено.'

    Apply-SystemPermissionsAndBridge

    Write-Step 'Открытие Gemini by kaiser на экране смартфона...'
    Invoke-Adb @('shell', 'am', 'start', '-n', "$($script:PackageName)/.InfoActivity") -IgnoreError | Out-Null
    Start-Sleep -Seconds 2

    Write-Host ''
    Run-Diagnostics

    Write-Host ''
    Write-Host '======================================================================' -ForegroundColor Green
    Write-Host '   ГОТОВО! ЧТО ОСТАЛОСЬ СДЕЛАТЬ НА ЭКРАНЕ СМАРТФОНА (10 СЕКУНД):      ' -ForegroundColor Green
    Write-Host '======================================================================' -ForegroundColor Green
    Write-Host '  1. В приложении откройте вкладку «Система» → «Google на экране блокировки»' -ForegroundColor White
    Write-Host '     и «Фоновый режим Gemini by kaiser» — включите Автозапуск и Экран блокировки.' -ForegroundColor Gray
    Write-Host '  2. На вкладке «Жесты» выберите удобные способы Circle to Search:' -ForegroundColor White
    Write-Host '     • Двойной клик питания  • Двойной тап по крышке  • Удержание нижней планки' -ForegroundColor Gray
    Write-Host '  3. Зажмите кнопку питания на 0,5 с — откроется голосовой Google Gemini!' -ForegroundColor Yellow
    Write-Host ''
}

function Run-Diagnostics {
    Write-Host '--- ЖИВАЯ ДИАГНОСТИКА ORIGINOS ---' -ForegroundColor Cyan

    $pkgs = (Invoke-Adb @('shell', 'pm', 'list', 'packages') -IgnoreError).Output
    $hasApp = $pkgs -match 'package:com\.kaiserdev\.geminitrigger\b'
    $hasGoogle = $pkgs -match 'package:com\.google\.android\.googlequicksearchbox\b'
    $hasGemini = $pkgs -match 'package:com\.google\.android\.apps\.bard\b'
    $hasShizuku = $pkgs -match 'package:moe\.shizuku\.privileged\.api\b'

    $vis = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'voice_interaction_service') -IgnoreError).Output
    $a11y = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'enabled_accessibility_services') -IgnoreError).Output
    $lppk = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'long_press_power_key') -IgnoreError).Output
    $dump = (Invoke-Adb @('shell', 'dumpsys', 'accessibility') -IgnoreError).Output
    $permDump = (Invoke-Adb @('shell', 'dumpsys', 'package', $script:PackageName) -IgnoreError).Output

    $hasWriteSecure = $permDump -match 'android\.permission\.WRITE_SECURE_SETTINGS: granted=true'
    $svcAlive = ($dump -match 'GeminiPowerService') -or ($dump -match 'Gemini by kaiser')

    function Show-Check([string]$label, [bool]$ok, [string]$detail) {
        if ($ok) {
            Write-Host ("  [ OK ] {0,-34} {1}" -f $label, $detail) -ForegroundColor Green
        } else {
            Write-Host ("  [ !! ] {0,-34} {1}" -f $label, $detail) -ForegroundColor Yellow
        }
    }

    $a11yListed = ($a11y -like "*$($script:A11yComponent)*")
    Show-Check 'Gemini by kaiser установлен' $hasApp $(if ($hasApp) { 'Да' } else { 'Нет — выберите пункт [1]' })
    Show-Check 'Google App установлен' $hasGoogle $(if ($hasGoogle) { 'Да' } else { 'Установите Google из Play Store' })
    Show-Check 'Google Gemini установлен' $hasGemini $(if ($hasGemini) { 'Да' } else { 'Рекомендуется установить Gemini' })
    Show-Check 'Право WRITE_SECURE_SETTINGS' $hasWriteSecure $(if ($hasWriteSecure) { 'Выдано' } else { 'Нет — выберите пункт [2]' })
    Show-Check 'Ассистент по умолчанию' ($vis -like '*googlequicksearchbox*') $vis
    Show-Check 'Служба в enabled_accessibility' $a11yListed $(if ($a11yListed) { 'Прописана' } else { 'Не прописана' })
    Show-Check 'Служба GeminiPowerService жива' $svcAlive $(if ($svcAlive) { 'Работает в памяти' } else { 'Остановлена — проверьте пункт [2]' })
    Show-Check 'Удержание питания (OriginOS)' ($lppk -eq '1') "long_press_power_key=$lppk"
    Show-Check 'Shizuku установлен (опция)' $hasShizuku $(if ($hasShizuku) { 'Да (можно запускать по USB)' } else { 'Не установлен' })
}

function Run-StartShizuku {
    Write-Step 'Поиск установленного Shizuku на смартфоне...'
    $shizukuPath = (Invoke-Adb @('shell', 'pm', 'path', 'moe.shizuku.privileged.api') -IgnoreError).Output
    if ([string]::IsNullOrWhiteSpace($shizukuPath)) {
        Write-Warn 'Приложение Shizuku не установлено на смартфоне. Скачайте его с https://shizuku.rikka.app'
        return
    }
    Write-Step 'Запуск сервера Shizuku через USB ADB...'
    $cmd = 'if [ -f /sdcard/Android/data/moe.shizuku.privileged.api/start.sh ]; then sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh; else LIB=$(pm path moe.shizuku.privileged.api | sed "s/package://" | sed "s/base.apk/lib\/arm64\/libshizuku.so/"); [ -f "$LIB" ] && "$LIB" || echo "NO_SHIZUKU_BIN"; fi'
    $r = Invoke-Adb @('shell', $cmd) -IgnoreError
    Write-Host $r.Output -ForegroundColor Gray
    if ($r.Output -match 'NO_SHIZUKU_BIN') {
        Write-Warn 'Откройте приложение Shizuku на телефоне один раз, затем повторите запуск.'
    } else {
        Write-Ok 'Команда запуска сервера Shizuku выполнена!'
    }
}

function Run-Debloat {
    $localDebloat = Join-Path $PSScriptRoot 'Debloat_OriginOS.ps1'
    if (-not (Test-Path $localDebloat)) {
        Write-Step 'Загрузка модуля безопасной очистки Debloat_OriginOS.ps1 с kaistudio.ru...'
        $localDebloat = Join-Path $script:WorkDir 'Debloat_OriginOS.ps1'
        Invoke-WebRequest -UseBasicParsing -Uri $script:DebloatScriptUrl -OutFile $localDebloat
    }
    & $localDebloat -Mode Menu -Serial $script:SelectedSerial
}

function Run-Rollback {
    Write-Warn 'Сброс привязок Gemini by kaiser к стандартным параметрам OriginOS...'
    $curr = (Invoke-Adb @('shell', 'settings', 'get', 'secure', 'enabled_accessibility_services') -IgnoreError).Output
    if ($curr -and $curr -like "*$($script:A11yComponent)*") {
        $parts = @($curr -split ':' | Where-Object { $_ -and $_ -ne $script:A11yComponent })
        $nextVal = $parts -join ':'
        if ([string]::IsNullOrWhiteSpace($nextVal)) {
            Invoke-Adb @('shell', 'settings', 'delete', 'secure', 'enabled_accessibility_services') -IgnoreError | Out-Null
        } else {
            Invoke-Adb @('shell', 'settings', 'put', 'secure', 'enabled_accessibility_services', $nextVal) -IgnoreError | Out-Null
        }
    }
    Invoke-Adb @('shell', 'settings', 'put', 'secure', 'copilot_voicewakeup_feedback', '1') -IgnoreError | Out-Null
    Write-Ok 'Служба перехвата отключена. При необходимости приложение можно удалить как обычную программу.'
}

# === ENTRY POINT ===
Write-Header
$script:AdbExe = Resolve-AdbExe
Wait-ForDevice | Out-Null

if ($Mode -ne 'Menu') {
    switch ($Mode) {
        'FullSetup'    { Run-FullSetup }
        'Repair'       { Apply-SystemPermissionsAndBridge; Run-Diagnostics }
        'Diagnostics'  { Run-Diagnostics }
        'StartShizuku' { Run-StartShizuku }
        'Debloat'      { Run-Debloat }
        'Rollback'     { Run-Rollback }
    }
    exit 0
}

while ($true) {
    Write-Host ''
    Write-Host '  Выберите действие:' -ForegroundColor White
    Write-Host '    [1] Полная установка и настройка в 1 клик  (Рекомендуется)' -ForegroundColor Yellow
    Write-Host '    [2] Починить права и службу перехвата      (после OTA OriginOS)' -ForegroundColor White
    Write-Host '    [3] Живая диагностика телефона             (проверить все пункты)' -ForegroundColor White
    Write-Host '    [4] Запустить сервер Shizuku по USB        (без Wi-Fi отладки)' -ForegroundColor White
    Write-Host '    [5] Безопасная Anti-Brick очистка OriginOS (убрать китайщину)' -ForegroundColor White
    Write-Host '    [6] Откат системных привязок к заводским' -ForegroundColor DarkGray
    Write-Host '    [0] Выход' -ForegroundColor DarkGray
    Write-Host ''
    $choice = (Read-Host '  Введите номер [1-6, 0]').Trim()
    switch ($choice) {
        '1' { Run-FullSetup }
        '2' { Apply-SystemPermissionsAndBridge; Write-Host ''; Run-Diagnostics }
        '3' { Write-Host ''; Run-Diagnostics }
        '4' { Write-Host ''; Run-StartShizuku }
        '5' { Write-Host ''; Run-Debloat }
        '6' { Write-Host ''; Run-Rollback }
        '0' { break }
        default { Write-Warn 'Неверный пункт. Введите число от 0 до 6.' }
    }
    if ($choice -eq '0') { break }
}
