param(
    [ValidateSet('Menu', 'AutoPriority', 'SelectApps', 'AllUserApps', 'AuditOnly', 'Rollback')]
    [string]$Mode = 'Menu',
    [string]$Serial = '',
    [string]$Packages = '',
    [switch]$IncludeOverlay,
    [switch]$DisableNotifications
)

$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
[Console]::InputEncoding  = [System.Text.Encoding]::UTF8
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$script:PlatformToolsUrl = 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip'
$script:WorkDir = Join-Path $env:TEMP 'GeminiByKaiserSetup'
if (-not (Test-Path $script:WorkDir)) {
    New-Item -ItemType Directory -Force -Path $script:WorkDir | Out-Null
}

$script:PriorityPackages = @(
    'com.kaiserdev.geminitrigger',
    # Messengers & Calls
    'org.telegram.messenger', 'org.telegram.messenger.web', 'org.thunderdog.challegram',
    'tw.nekomimi.nekogram', 'xyz.nextalone.nagram', 'com.exteragram.messenger',
    'com.radolyn.ayugram', 'com.whatsapp', 'com.whatsapp.w4b', 'com.viber.voip',
    'com.vkontakte.android', 'com.vk.im', 'ua.itaysonlab.vkx', 'ru.ok.android',
    'com.discord', 'com.maxmessenger', 'com.beint.zangi', 'com.imo.android.imoim',
    'io.element.android.x', 'com.instagram.android', 'com.bitrix24.android',
    'com.google.android.apps.messaging', 'com.google.android.apps.tachyon',
    # Mail & Calendar
    'com.google.android.gm', 'ru.mail.mailapp', 'ru.yandex.mail',
    'com.microsoft.office.outlook', 'com.fsck.k9', 'com.google.android.calendar',
    # Banks & Finance
    'ru.sberbankmobile', 'com.idamob.tinkoff.android', 'ru.alfabank.mobile.android',
    'ru.vtb24.mobilebanking.android', 'ru.gazprombank.android.mobilebank.app',
    'ru.ozon.fintech.finance', 'com.yandex.bank', 'ru.yoo.money', 'ru.raiffeisennews',
    'ru.sovcomcard.halva.v1', 'ru.tinkoff.investing',
    # Delivery, Marketplaces & Taxi
    'ru.ozon.app.android', 'com.wildberries.ru', 'com.avito.android',
    'com.logistic.sdek', 'com.octopod.russianpost.client.android',
    'ru.yandex.taxi', 'ru.foodfox.client', 'com.deliveryclub', 'ru.beru.android',
    # Smart Home & Wearables
    'com.xiaomi.smarthome', 'com.yandex.iot', 'com.tuya.smartlife', 'com.dreame.smartlife',
    'io.homeassistant.companion.android', 'com.samsung.android.oneconnect',
    'com.samsung.android.app.watchmanager', 'com.google.android.wearable.app',
    'com.xiaomi.wearable', 'com.huawei.health', 'com.keenetic.kn',
    # VPN, 2FA, AI & Utilities
    'org.amnezia.vpn', 'org.amnezia.awg', 'com.kaiser.vedavpn', 'app.hiddify.com',
    'com.v2ray.ang', 'com.v2raytun.android', 'com.happproxy', 'su.happ.proxyutility',
    'com.wireguard.android', 'com.adguard.android', 'com.arlosoft.macrodroid',
    'com.google.android.apps.authenticator2', 'authenticator.two.factor.authentication.otp',
    'com.openai.chatgpt', 'com.google.android.apps.bard', 'ai.perplexity.app.android',
    'app.source.getcontact', 'com.turbo.alarm'
)

$script:PrioritySet = New-Object 'System.Collections.Generic.HashSet[string]'
foreach ($p in $script:PriorityPackages) { [void]$script:PrioritySet.Add($p) }

function Write-Header {
    try { Clear-Host } catch {}
    Write-Host '==========================================================================' -ForegroundColor DarkCyan
    Write-Host '   KAIASSIST  ·  PUSH & PERMISSIONS UNLOCKER (OriginOS / ColorOS / HyperOS)' -ForegroundColor Cyan
    Write-Host '   Ультимативная разблокировка уведомлений, фона, сети 24/7 и прав (ADB)  ' -ForegroundColor Gray
    Write-Host '   KAI Studio (kaistudio.ru)  ·  Без Root, безопасно и обратимо           ' -ForegroundColor DarkGray
    Write-Host '==========================================================================' -ForegroundColor DarkCyan
    Write-Host ''
}

function Write-Step([string]$msg) { Write-Host "  [*] $msg" -ForegroundColor Cyan }
function Write-Ok([string]$msg)   { Write-Host "  [OK] $msg" -ForegroundColor Green }
function Write-Warn([string]$msg) { Write-Host "  [!] $msg" -ForegroundColor Yellow }
function Write-Err([string]$msg)  { Write-Host "  [ОШИБКА] $msg" -ForegroundColor Red }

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
        [Parameter(Mandatory = $true)][string[]]$ArgsList,
        [switch]$IgnoreError
    )
    $allArgs = @()
    if ($script:SelectedSerial) { $allArgs += @('-s', $script:SelectedSerial) }
    $allArgs += $ArgsList
    $output = & $script:AdbExe @allArgs 2>&1
    $exitCode = $LASTEXITCODE
    $text = ($output | ForEach-Object { "$_" }) -join "`n"
    if ($exitCode -ne 0 -and -not $IgnoreError) {
        throw "ADB ошибка (код $exitCode): $text"
    }
    return [pscustomobject]@{ Code = $exitCode; Output = $text.Trim() }
}

function Connect-Device {
    Write-Step 'Поиск подключённого Android-смартфона (Отладка по USB)...'
    & $script:AdbExe start-server | Out-Null

    $raw = & $script:AdbExe devices 2>&1
    $lines = @($raw | Select-Object -Skip 1 | Where-Object { $_.Trim() -ne '' })
    $ready = @()
    $unauth = @()
    foreach ($line in $lines) {
        if ($line -match '^(\S+)\s+device\b') { $ready += $matches[1] }
        elseif ($line -match '^(\S+)\s+unauthorized\b') { $unauth += $matches[1] }
    }
    if ($unauth.Count -gt 0 -and $ready.Count -eq 0) {
        throw 'На экране телефона появился запрос "Разрешить отладку по USB?". Подтвердите его и запустите скрипт снова.'
    }
    if ($ready.Count -eq 0) {
        throw 'Смартфон не найден. Включите «Отладка по USB» в меню разработчика и подключите кабель.'
    }
    if ($Serial -and ($ready -contains $Serial)) {
        $script:SelectedSerial = $Serial
    } elseif ($ready.Count -eq 1) {
        $script:SelectedSerial = $ready[0]
    } else {
        Write-Host '  Найдено несколько устройств:' -ForegroundColor Yellow
        for ($i = 0; $i -lt $ready.Count; $i++) {
            Write-Host ("   [{0}] {1}" -f ($i + 1), $ready[$i])
        }
        $pick = Read-Host '  Выберите номер устройства [1]'
        $idx = 0
        if ([int]::TryParse($pick, [ref]$idx) -and $idx -ge 1 -and $idx -le $ready.Count) {
            $script:SelectedSerial = $ready[$idx - 1]
        } else {
            $script:SelectedSerial = $ready[0]
        }
    }

    $brand = (Invoke-Adb @('shell', 'getprop', 'ro.product.manufacturer') -IgnoreError).Output
    $model = (Invoke-Adb @('shell', 'getprop', 'ro.product.model') -IgnoreError).Output
    $ver   = (Invoke-Adb @('shell', 'getprop', 'ro.build.version.release') -IgnoreError).Output
    Write-Ok ("Подключено: {0} {1} (Android {2}) [{3}]" -f $brand, $model, $ver, $script:SelectedSerial)
}

function Get-InstalledAppsAudit {
    Write-Step 'Сканирование приложений, Doze-исключений и белых списков сети...'
    $dozeSet = New-Object 'System.Collections.Generic.HashSet[string]'
    $dozeOut = (Invoke-Adb @('shell', 'cmd', 'deviceidle', 'whitelist') -IgnoreError).Output
    foreach ($line in ($dozeOut -split "`n")) {
        $parts = $line.Trim().Split(',')
        if ($parts.Length -ge 2) { [void]$dozeSet.Add($parts[1].Trim()) }
    }

    $netUids = New-Object 'System.Collections.Generic.HashSet[int]'
    $netOut = (Invoke-Adb @('shell', 'cmd', 'netpolicy', 'list', 'restrict-background-whitelist') -IgnoreError).Output
    foreach ($m in [regex]::Matches($netOut, '\b(\d{5,9})\b')) {
        [void]$netUids.Add([int]$m.Groups[1].Value)
    }

    # Live OriginOS/Vivo Autostart database audit (read-only: currentstate=0 means Autostart ON, 1 means OFF)
    $asMap = New-Object 'System.Collections.Generic.Dictionary[string,bool]'
    $asOut = (Invoke-Adb @('shell', 'content', 'query', '--uri', 'content://com.vivo.permissionmanager.provider.permission/bg_start_up_apps') -IgnoreError).Output
    if ($asOut -and $asOut.Contains('pkgname=')) {
        foreach ($line in ($asOut -split "`n")) {
            if ($line -match 'pkgname=([a-zA-Z0-9._]+).*currentstate=(\d+)') {
                $asMap[$matches[1]] = ($matches[2] -eq '0')
            }
        }
    }

    $apps = New-Object System.Collections.Generic.List[object]
    $seen = New-Object 'System.Collections.Generic.HashSet[string]'

    # 1. All user-installed packages for user 0 (avoids Vivo XSpace user 666 permission noise)
    $uOut = (Invoke-Adb @('shell', 'pm', 'list', 'packages', '--user', '0', '-3', '-U') -IgnoreError).Output
    # 2. System packages that are in our priority push list (Gmail, Google Calendar, Messages, etc.)
    $sOut = (Invoke-Adb @('shell', 'pm', 'list', 'packages', '--user', '0', '-s', '-U') -IgnoreError).Output

    foreach ($chunk in @(@($uOut, $false), @($sOut, $true))) {
        $rawText = $chunk[0]
        $isSys = $chunk[1]
        foreach ($line in ($rawText -split "`n")) {
            if ($line.Trim() -match '^package:([a-zA-Z0-9._]+)\s+uid:(\d+)') {
                $pkg = $matches[1]
                $uid = [int]$matches[2]
                $isPrio = $script:PrioritySet.Contains($pkg)
                if ($isSys -and -not $isPrio) { continue }
                if (-not $seen.Add($pkg)) { continue }
                $dozeOk = $dozeSet.Contains($pkg)
                $netOk  = ($uid -lt 10000) -or $netUids.Contains($uid)
                $asAud  = $asMap.ContainsKey($pkg)
                $asOk   = if ($asAud) { $asMap[$pkg] } else { $true }
                $apps.Add([pscustomobject]@{
                    Pkg      = $pkg
                    Uid      = $uid
                    Priority = $isPrio
                    System   = $isSys
                    DozeOk   = $dozeOk
                    NetOk    = $netOk
                    AsAudit  = $asAud
                    AsOk     = $asOk
                    FullOk   = ($dozeOk -and $netOk -and $asOk)
                })
            }
        }
    }

    # Sort: Priority first -> Sleeping first -> Package name
    $sorted = @($apps | Sort-Object -Property @{Expression = 'Priority'; Descending = $true}, @{Expression = 'FullOk'; Ascending = $true}, @{Expression = 'Pkg'; Ascending = $true})
    return $sorted
}

function Unlock-AppBatch {
    param(
        [AllowEmptyCollection()][AllowNull()][object[]]$Targets = @(),
        [bool]$DoNotifs = $true,
        [bool]$DoBg = $true,
        [bool]$DoNet = $true,
        [bool]$DoOverlay = $false,
        [bool]$DoFcm = $true,
        [bool]$Revert = $false,
        [bool]$MuteNotifsOnRevert = $false
    )
    if (-not $Targets -or $Targets.Count -eq 0) {
        Write-Warn 'Список приложений пуст — выполнять нечего.'
        return
    }

    $batchSize = 6
    $done = 0
    for ($start = 0; $start -lt $Targets.Count; $start += $batchSize) {
        $end = [Math]::Min($Targets.Count, $start + $batchSize)
        $cmds = New-Object System.Text.StringBuilder
        for ($i = $start; $i -lt $end; $i++) {
            $a = $Targets[$i]
            $p = $a.Pkg
            $u = $a.Uid
            if ($p -notmatch '^[a-zA-Z0-9._]+$') { continue }
            if ($Revert) {
                [void]$cmds.Append("cmd deviceidle whitelist -$p >/dev/null 2>&1; ")
                if ($MuteNotifsOnRevert) {
                    [void]$cmds.Append("am set-standby-bucket $p working_set >/dev/null 2>&1; ")
                    [void]$cmds.Append("pm revoke $p android.permission.POST_NOTIFICATIONS >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p POST_NOTIFICATION ignore >/dev/null 2>&1; ")
                } else {
                    # Safe rollback must never lock REASON_MAIN_FORCED_BY_USER working_set (20);
                    # setting active (10) also heals apps previously stuck in working_set.
                    [void]$cmds.Append("am set-standby-bucket $p active >/dev/null 2>&1; ")
                }
                [void]$cmds.Append("cmd appops set $p USE_FULL_SCREEN_INTENT default >/dev/null 2>&1; ")
                [void]$cmds.Append("cmd appops set $p TURN_SCREEN_ON default >/dev/null 2>&1; ")
                [void]$cmds.Append("cmd appops set $p SCHEDULE_EXACT_ALARM default >/dev/null 2>&1; ")
                [void]$cmds.Append("cmd appops set $p RUN_IN_BACKGROUND default >/dev/null 2>&1; ")
                [void]$cmds.Append("cmd appops set $p RUN_ANY_IN_BACKGROUND default >/dev/null 2>&1; ")
                [void]$cmds.Append("cmd appops set $p AUTO_REVOKE_PERMISSIONS_IF_UNUSED default >/dev/null 2>&1; ")
                if ($u -ge 10000) {
                    [void]$cmds.Append("cmd netpolicy remove restrict-background-whitelist $u >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd netpolicy remove app-idle-whitelist $u >/dev/null 2>&1; ")
                }
            } else {
                if ($DoNotifs) {
                    [void]$cmds.Append("cmd appops set --uid $u POST_NOTIFICATION default >/dev/null 2>&1; ")
                    [void]$cmds.Append("pm grant $p android.permission.POST_NOTIFICATIONS >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p POST_NOTIFICATION allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p USE_FULL_SCREEN_INTENT allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p TURN_SCREEN_ON allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p VIBRATE allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1; ")
                }
                if ($DoBg) {
                    [void]$cmds.Append("am set-standby-bucket $p active >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd deviceidle whitelist +$p >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p RUN_IN_BACKGROUND allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p START_FOREGROUND allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p WAKE_LOCK allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd app_hibernation set-state $p false >/dev/null 2>&1; ")
                }
                if ($DoNet -and $u -ge 10000) {
                    [void]$cmds.Append("cmd netpolicy add restrict-background-whitelist $u >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd netpolicy add app-idle-whitelist $u >/dev/null 2>&1; ")
                }
                if ($DoOverlay) {
                    [void]$cmds.Append("cmd appops set $p SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p PICTURE_IN_PICTURE allow >/dev/null 2>&1; ")
                    [void]$cmds.Append("cmd appops set $p ACCESS_RESTRICTED_SETTINGS allow >/dev/null 2>&1; ")
                }
            }
            $done++
        }
        $verb = if ($Revert) { 'Сброс' } else { 'Разблокировка' }
        Write-Step ("{0} ({1}/{2}): {3}..." -f $verb, $end, $Targets.Count, $Targets[$start].Pkg)
        [void](Invoke-Adb @('shell', $cmds.ToString()) -IgnoreError)
    }

    if (-not $Revert -and $DoFcm) {
        Write-Step 'Ускорение канала доставки пушей Google FCM (GMS / GSF)...'
        $fcmRaw = (Invoke-Adb @('shell', 'pm', 'list', 'packages', '--user', '0', '-U') -IgnoreError).Output
        $fcmCmd = New-Object System.Text.StringBuilder
        foreach ($fpkg in @('com.google.android.gms', 'com.google.android.gsf')) {
            if ($fcmRaw -match ("package:{0}\s+uid:(\d+)" -f [regex]::Escape($fpkg))) {
                $fuid = [int]$matches[1]
                [void]$fcmCmd.Append("cmd deviceidle whitelist +$fpkg >/dev/null 2>&1; ")
                [void]$fcmCmd.Append("cmd appops set $fpkg RUN_IN_BACKGROUND allow >/dev/null 2>&1; ")
                [void]$fcmCmd.Append("cmd appops set $fpkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; ")
                [void]$fcmCmd.Append("cmd appops set $fpkg WAKE_LOCK allow >/dev/null 2>&1; ")
                [void]$fcmCmd.Append("cmd app_hibernation set-state $fpkg false >/dev/null 2>&1; ")
                if ($fuid -ge 10000) {
                    [void]$fcmCmd.Append("cmd netpolicy add restrict-background-whitelist $fuid >/dev/null 2>&1; ")
                    [void]$fcmCmd.Append("cmd netpolicy add app-idle-whitelist $fuid >/dev/null 2>&1; ")
                }
            }
        }
        if ($fcmCmd.Length -gt 0) {
            [void](Invoke-Adb @('shell', $fcmCmd.ToString()) -IgnoreError)
        }
    }

    # Full post-apply system readback verification across all targets
    Write-Step 'Проверка подтверждённых системных политик (Doze / Сеть 24/7 / Standby Bucket)...'
    $postDoze = New-Object 'System.Collections.Generic.HashSet[string]'
    foreach ($line in ((Invoke-Adb @('shell', 'cmd', 'deviceidle', 'whitelist') -IgnoreError).Output -split "`n")) {
        $parts = $line.Trim().Split(',')
        if ($parts.Length -ge 2) { [void]$postDoze.Add($parts[1].Trim()) }
    }
    $postNet = New-Object 'System.Collections.Generic.HashSet[int]'
    foreach ($m in [regex]::Matches((Invoke-Adb @('shell', 'cmd', 'netpolicy', 'list', 'restrict-background-whitelist') -IgnoreError).Output, '\b(\d{5,9})\b')) {
        [void]$postNet.Add([int]$m.Groups[1].Value)
    }
    $vDoze = 0; $vNet = 0; $netElig = 0
    foreach ($t in $Targets) {
        if ($postDoze.Contains($t.Pkg)) { $vDoze++ }
        if ($t.Uid -ge 10000) {
            $netElig++
            if ($postNet.Contains($t.Uid)) { $vNet++ }
        }
    }
    $sample = $Targets[0]
    $bucket = (Invoke-Adb @('shell', 'am', 'get-standby-bucket', $sample.Pkg) -IgnoreError).Output
    if ($Revert) {
        Write-Ok ("Сброс подтверждён: снято с Doze {0}/{1}, снято с Сеть 24/7 {2}/{3} ({4}: Bucket={5})." -f ($Targets.Count - $vDoze), $Targets.Count, ($netElig - $vNet), $netElig, $sample.Pkg, $bucket)
        Write-Warn 'OriginOS CN: если ранее в настройках Vivo было включено «Высокое энергопотребление», переключите его Выкл -> Вкл, чтобы сбросить кэш PEM Doze.'
    } else {
        Write-Ok ("Подтверждено системой: Doze {0}/{1} · Сеть 24/7 {2}/{3} · {4} Standby Bucket = {5} (5 = EXEMPTED)." -f $vDoze, $Targets.Count, $vNet, $netElig, $sample.Pkg, $bucket)
        Write-Info 'OriginOS CN: для обхода заморозки Vivo QuickFreezer убедитесь, что у важных мессенджеров включены Автозапуск + Связанный запуск + Высокое энергопотребление.'
    }
    Write-Host ''
    Write-Host '  Совет для китайских ROM (OriginOS / ColorOS):' -ForegroundColor Yellow
    Write-Host '  Если нужно ещё включить фирменный «Автозапуск», откройте KaiAssist -> Пуши и права -> Автозапуск.' -ForegroundColor Gray
}

function Show-AuditSummary([object[]]$Apps) {
    $prio = @($Apps | Where-Object { $_.Priority })
    $sleep = @($Apps | Where-Object { -not $_.FullOk })
    $okCnt = $Apps.Count - $sleep.Count
    Write-Host ''
    Write-Host ("  Найдено приложений: {0}  |  Важных: {1}  |  В сне/ограничено: {2}  |  Полная защита: {3}" -f $Apps.Count, $prio.Count, $sleep.Count, $okCnt) -ForegroundColor White
    Write-Host ''
    Write-Host '  Топ важных приложений (статус сейчас):' -ForegroundColor Cyan
    $idx = 1
    foreach ($a in ($prio | Select-Object -First 20)) {
        if ($a.FullOk) {
            $st = if ($a.AsAudit) { '[OK]  Doze + Сеть + Автозапуск' } else { '[OK]  Doze + Сеть' }
            $col = 'Green'
        } elseif ($a.DozeOk -and $a.NetOk -and $a.AsAudit -and -not $a.AsOk) {
            $st = '[!!]  Doze + Сеть ОК · нет Автозапуска'
            $col = 'Yellow'
        } elseif ($a.DozeOk) {
            $st = if ($a.AsAudit -and -not $a.AsOk) { '[!!]  Нет Сети 24/7 и Автозапуска' } else { '[!!]  Нет Сеть 24/7' }
            $col = 'Yellow'
        } else {
            $st = if ($a.AsAudit -and -not $a.AsOk) { '[СОН] Нет Doze, Сети и Автозапуска' } else { '[СОН] Нет Doze и Сети' }
            $col = 'Red'
        }
        Write-Host ("   {0,2}. {1,-42} {2}" -f $idx, $a.Pkg, $st) -ForegroundColor $col
        $idx++
    }
    if ($prio.Count -gt 20) {
        Write-Host ("   ... и ещё {0} важных приложений." -f ($prio.Count - 20)) -ForegroundColor DarkGray
    }
}

function Select-AppsInteractive([object[]]$Apps) {
    Write-Host ''
    $filter = Read-Host '  Фильтр по названию пакета (Enter = показать все приложения)'
    if ($filter -and $filter.Trim() -ne '') {
        $q = $filter.Trim().ToLowerInvariant()
        $shown = @($Apps | Where-Object { $_.Pkg.ToLowerInvariant().Contains($q) })
    } else {
        $shown = @($Apps)
    }
    if ($shown.Count -eq 0) {
        Write-Warn 'По фильтру ничего не найдено.'
        return @()
    }
    Write-Host ''
    for ($i = 0; $i -lt $shown.Count; $i++) {
        $a = $shown[$i]
        $tag = if ($a.Priority) { '*' } else { ' ' }
        $st = if ($a.FullOk) { 'OK' } elseif ($a.DozeOk) { 'ЧАСТ.' } else { 'СОН' }
        $col = if ($a.FullOk) { 'Green' } elseif ($a.DozeOk) { 'Yellow' } else { 'White' }
        Write-Host ("  [{0,3}]{1} {2,-46} ({3})" -f ($i + 1), $tag, $a.Pkg, $st) -ForegroundColor $col
    }
    Write-Host ''
    Write-Host '  Введите номера через запятую или диапазон (пример: 1,2,5-10 или all):' -ForegroundColor Cyan
    $raw = Read-Host '  Ваш выбор'
    if (-not $raw -or $raw.Trim() -eq '') { return @() }
    if ($raw.Trim().ToLowerInvariant() -eq 'all') { return $shown }

    $picked = New-Object System.Collections.Generic.List[object]
    $seenIdx = New-Object 'System.Collections.Generic.HashSet[int]'
    foreach ($tok in ($raw -split '[,\s]+')) {
        $t = $tok.Trim()
        if ($t -match '^(\d+)-(\d+)$') {
            $a = [int]$matches[1]; $b = [int]$matches[2]
            for ($k = [Math]::Min($a, $b); $k -le [Math]::Max($a, $b); $k++) {
                if ($k -ge 1 -and $k -le $shown.Count -and $seenIdx.Add($k)) { $picked.Add($shown[$k - 1]) }
            }
        } elseif ($t -match '^\d+$') {
            $k = [int]$t
            if ($k -ge 1 -and $k -le $shown.Count -and $seenIdx.Add($k)) { $picked.Add($shown[$k - 1]) }
        }
    }
    return @($picked)
}

try {
    Write-Header
    $script:AdbExe = Resolve-AdbExe
    Connect-Device
    $allApps = Get-InstalledAppsAudit
    Show-AuditSummary $allApps

    if ($Mode -eq 'AuditOnly') {
        exit 0
    }

    if ($Mode -eq 'AutoPriority') {
        $targets = @($allApps | Where-Object { $_.Priority })
        Unlock-AppBatch -Targets $targets -DoOverlay:$IncludeOverlay
        exit 0
    }

    if ($Mode -eq 'AllUserApps') {
        Unlock-AppBatch -Targets $allApps -DoOverlay:$IncludeOverlay
        exit 0
    }

    if ($Mode -eq 'SelectApps') {
        $pkgList = @($Packages -split '[,\s]+' | Where-Object { $_ -ne '' })
        if ($pkgList.Count -gt 0) {
            $picked = @($allApps | Where-Object { $pkgList -contains $_.Pkg })
        } else {
            $picked = @(Select-AppsInteractive $allApps)
        }
        if ($picked.Count -gt 0) {
            Unlock-AppBatch -Targets $picked -DoOverlay:$IncludeOverlay
        } else {
            Write-Warn 'Приложения не выбраны.'
        }
        exit 0
    }

    if ($Mode -eq 'Rollback') {
        $pkgList = @($Packages -split '[,\s]+' | Where-Object { $_ -ne '' })
        if ($pkgList.Count -gt 0) {
            $picked = @($allApps | Where-Object { $pkgList -contains $_.Pkg })
        } else {
            $picked = @(Select-AppsInteractive $allApps)
        }
        if ($picked.Count -gt 0) {
            Unlock-AppBatch -Targets $picked -Revert $true -MuteNotifsOnRevert:$DisableNotifications
        } else {
            Write-Warn 'Приложения не выбраны.'
        }
        exit 0
    }

    # Interactive Menu
    while ($true) {
        Write-Host ''
        Write-Host '  ====================== ВЫБЕРИТЕ ДЕЙСТВИЕ ======================' -ForegroundColor DarkCyan
        Write-Host '   [1] Авто-разблокировка всех ВАЖНЫХ приложений + Google FCM (Рекомендуется)' -ForegroundColor Green
        Write-Host '   [2] Выбрать ЛЮБЫЕ приложения вручную (список + поиск + модули прав)' -ForegroundColor Cyan
        Write-Host '   [3] Разблокировать ВСЕ пользовательские приложения (' -NoNewline -ForegroundColor Yellow
        Write-Host ($allApps.Count) -NoNewline -ForegroundColor White
        Write-Host ' шт.)' -ForegroundColor Yellow
        Write-Host '   [4] Сбросить ограничения обратно на стандартные (выбор приложений)' -ForegroundColor DarkYellow
        Write-Host '   [5] Обновить аудит статуса (Doze / Сеть)' -ForegroundColor Gray
        Write-Host '   [0] Выход' -ForegroundColor DarkGray
        Write-Host '  ===============================================================' -ForegroundColor DarkCyan
        $choice = (Read-Host '  Введите номер [1]').Trim()
        if ($choice -eq '') { $choice = '1' }

        switch ($choice) {
            '1' {
                $ov = (Read-Host '  Выдать также права «Поверх окон / PiP / Спецправа»? [y/N]').Trim().ToLowerInvariant() -eq 'y'
                $targets = @($allApps | Where-Object { $_.Priority })
                Unlock-AppBatch -Targets $targets -DoOverlay:$ov
                $allApps = Get-InstalledAppsAudit
            }
            '2' {
                $picked = @(Select-AppsInteractive $allApps)
                if ($picked.Count -gt 0) {
                    $ov = (Read-Host '  Выдать также права «Поверх окон / PiP / Спецправа»? [y/N]').Trim().ToLowerInvariant() -eq 'y'
                    Unlock-AppBatch -Targets $picked -DoOverlay:$ov
                    $allApps = Get-InstalledAppsAudit
                }
            }
            '3' {
                $confirm = (Read-Host ("  Разблокировать ВСЕ {0} приложений? [y/N]" -f $allApps.Count)).Trim().ToLowerInvariant()
                if ($confirm -eq 'y') {
                    $ov = (Read-Host '  Выдать также права «Поверх окон / PiP / Спецправа»? [y/N]').Trim().ToLowerInvariant() -eq 'y'
                    Unlock-AppBatch -Targets $allApps -DoOverlay:$ov
                    $allApps = Get-InstalledAppsAudit
                }
            }
            '4' {
                $picked = @(Select-AppsInteractive $allApps)
                if ($picked.Count -gt 0) {
                    $muteAns = (Read-Host '  Также полностью отключить уведомления у выбранных? [y/N — по умолчанию НЕТ, увед. сохранятся]').Trim().ToLowerInvariant() -eq 'y'
                    Unlock-AppBatch -Targets $picked -Revert $true -MuteNotifsOnRevert:$muteAns
                    $allApps = Get-InstalledAppsAudit
                }
            }
            '5' {
                $allApps = Get-InstalledAppsAudit
                Show-AuditSummary $allApps
            }
            '0' {
                break
            }
            default {
                Write-Warn 'Неизвестный пункт меню.'
            }
        }
        if ($choice -eq '0') { break }
    }
} catch {
    Write-Err $_.Exception.Message
    exit 1
}
