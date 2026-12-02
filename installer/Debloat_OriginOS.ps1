param(
    [ValidateSet('Menu', 'Audit', 'Safe', 'Full', 'Media', 'Restore')]
    [string]$Mode = 'Menu',
    [string]$Serial = '',
    [switch]$IncludeAutoApps,
    [switch]$IncludeThirdPartyChinese
)

$ErrorActionPreference = 'Stop'
[Console]::InputEncoding  = [System.Text.Encoding]::UTF8
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

function Resolve-AdbPath {
    $candidates = @(
        (Join-Path $PSScriptRoot 'platform-tools\adb.exe'),
        (Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe')
    )
    foreach ($c in $candidates) {
        if ($c -and (Test-Path $c)) { return $c }
    }
    $cmd = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw "Не найден adb.exe! Положите platform-tools рядом со скриптом или установите Android Platform-Tools."
}

$script:AdbExe = Resolve-AdbPath
$script:BackupDir = Join-Path $PSScriptRoot 'backups'
if (-not (Test-Path $script:BackupDir)) {
    New-Item -ItemType Directory -Force -Path $script:BackupDir | Out-Null
}

# Железный белый список: эти пакеты НИКОГДА не удаляются, чтобы не сломать OriginOS, камеру и Gemini by kaiser
$script:ProtectedPackages = @(
    'android',
    'com.android.systemui',
    'com.android.settings',
    'com.android.phone',
    'com.android.incallui',
    'com.android.server.telecom',
    'com.android.contacts',
    'com.android.mms',
    'com.android.permissioncontroller',
    'com.android.packageinstaller',
    'com.android.vending',
    'com.google.android.gms',
    'com.google.android.gsf',
    'com.google.android.webview',
    'com.google.android.googlequicksearchbox',
    'com.google.android.apps.bard',
    'com.kaiserdev.geminitrigger',
    'com.parallelc.micts',
    'moe.shizuku.privileged.api',
    # Критический контур Gemini by kaiser (кнопка питания / двойной клик / перехват Jovi)
    'com.vivo.ai.copilot',
    'com.vivo.agent',
    'com.vivo.SmartKey',
    'com.vivo.vtouch',
    'com.vivo.wallet',
    'com.vivo.aiengine',
    'com.vivo.voicewakeup',
    'com.vivo.voicerecognition',
    'com.vivo.ai.gptagent',
    # Критическое ядро OriginOS (разрешения, шторка, лаунчер, камера Zeiss, уведомления, OTA)
    'com.vivo.permissionmanager',
    'com.vivo.safecenter',
    'com.iqoo.secure',
    'com.vivo.daemonService',
    'com.vivo.upslide',
    'com.bbk.launcher2',
    'com.vivo.recents',
    'com.vivo.frameworkui',
    'com.vivo.systemuiplugin',
    'com.vivo.alphacamera',
    'com.android.camera',
    'com.android.cameraextensions',
    'com.vivo.gallery',
    'com.vivo.smartshot',
    'com.vivo.pem',
    'com.vivo.abe',
    'com.vivo.sps',
    'com.vivo.dr',
    'com.vivo.epm',
    'com.vivo.vms',
    'com.vivo.pushservice',
    'com.vivo.secime.service',
    'com.vivo.easyshare',
    'com.bbk.account',
    'com.bbk.updater',
    'com.vivo.findphone',
    'com.vivo.globalsearch',
    'com.vivo.fingerprint',
    'com.vivo.fingerprintui',
    'com.vivo.fingerprintvit',
    'com.vivo.faceunlock',
    'com.vivo.faceui',
    'com.bbk.facewake',
    'com.vivo.networkstate',
    'com.vivo.telephonyapp',
    'com.vivo.smartanswer',
    # Системные/sharedUser/PERSISTENT пакеты OriginOS — защищены от удаления, чтобы телефон не помер!
    'com.android.bbklog',
    'com.vivo.vivokaraoke',
    'com.vivo.gamewatch',
    'com.bbk.iqoo.logsystem',
    'com.vivo.car.networking',
    'com.vivo.doubletimezoneclock',
    'com.vivo.sdkplugin',
    'com.vivo.familycare.local',
    'com.vivo.Tips',
    'com.vivo.space',
    'com.vivo.magazine'
)

# Пакеты со скрытыми системными привязками: НЕ удаляются (0% риска краша), а только глушатся в фоне!
$script:BackgroundMutePackages = [ordered]@{
    'com.vivo.magazine'         = 'Журнал блокировки (глушится в фоне без сноса ради стабильности LockScreen)'
    'com.vivo.sdkplugin'        = 'VivoUnion SDK (глушится в фоне без сноса, на него ссылаются dr/epm)'
    'com.vivo.familycare.local' = 'Family Care Local (глушится в фоне, нужен экрану «Экранное время»)'
    'com.vivo.Tips'             = 'Подсказки OriginOS (глушатся в фоне)'
    'com.vivo.space'            = 'Vivo Space (глушится в фоне)'
}

# Категория 1: Полностью изолированный китайский мусор OriginOS (без sharedUser/PERSISTENT/привязок ядра)
$script:Level1OriginOsBloat = [ordered]@{
    'com.vivo.are'                      = 'Рекомендации приложений (AppRecommendation)'
    'com.vivo.nps'                      = 'Опросы удовлетворённости Vivo (NPS)'
    'com.vivo.hybrid'                   = 'Движок китайских Quick Apps (без установки)'
    'com.vivo.hiboard'                  = 'Китайская левая лента Jovi Home (HiBoard)'
    'com.vivo.puresearch'               = 'Китайский системный поиск PureSearch'
    'com.vivo.cardstore'                = 'Магазин китайских карточек/виджетов'
    'com.vivo.walkietalkie'             = 'Рация Vivo (WalkieTalkie)'
    'com.vivo.remoteassistant'          = 'Китайский удалённый помощник Vivo'
    'com.vivo.smartoffice'              = 'Встроенный офисный пакет Vivo (SmartOffice)'
    'com.vivo.smartLife'                = 'Китайский агрегатор услуг SmartLife'
    'com.vivo.lifeservice'              = 'Китайские бытовые сервисы LifeService'
    'com.vivo.vhome'                    = 'Китайский умный дом VHome'
    'com.vivo.vhomeguide'               = 'Гид по умному дому VHomeGuide'
    'com.vivo.widget.vhome'             = 'Виджет умного дома VHome'
    'com.vivo.widget.iot'               = 'IoT-виджет умного дома Vivo'
    'com.vivo.desktopstickers'          = 'Китайские стикеры на рабочий стол'
    'com.vivo.pcsuite'                  = 'Китайский клиент для ПК (PcSuite)'
    'com.vivo.email'                    = 'Стандартная китайская почта Vivo'
    'com.vivo.musicwidgetmix'           = 'Китайский музыкальный виджет (MusicMix)'
    'com.vivo.browser.novel.widget'     = 'Виджет китайских новелл браузера Vivo'
    'com.vivo.healthcode'               = 'Китайский код здоровья (HealthCode)'
    'com.xtc.originwidget'              = 'Виджет китайских детских часов XTC'
    'com.vivo.sosappwidget'             = 'Виджет SOS (китайский сервис)'
    'com.vivo.familycare.widget'        = 'Виджет Family Care'
    'com.vivo.wallet.appwidget'         = 'Виджет учёта трат Vivo (сама кнопка Wallet остаётся!)'
    'com.vivo.ese.widget'               = 'Виджет транспортных карт Китая (NfcWidget)'
    'com.vivo.video.widget'             = 'Виджет китайского плеера Vivo Video'
    'com.vivo.pay'                      = 'Китайская платёжная служба Vivo Pay'
    'com.vivo.quickpay'                 = 'Китайский сканер быстрой оплаты QuickPay'
    'com.unionpay.tsmservice'           = 'Китайский TSM-сервис UnionPay'
    'com.rongcard.eid'                  = 'Китайский электронный паспорт eID'
    'com.vivo.game'                     = 'Китайский игровой центр Vivo Game Center'
    'com.vivo.gametrain'                = 'Игровой ассистент/тренер Vivo'
    'com.vivo.countdownwidget'          = 'Виджет обратного отсчёта Vivo'
    'com.vivo.card'                     = 'Сервис промо-карточек SuperCard'
    'com.vivo.ai.widget.component'      = 'Китайские AI-виджеты (компонент)'
    'com.vivo.ai.widget.generate'       = 'Генератор китайских AI-виджетов'
}

# Категория 2: Заменимые встроенные компоненты (только при наличии альтернативы!)
$script:Level2Replaceable = [ordered]@{
    'com.vivo.browser'    = 'Китайский браузер Vivo (только если есть Chrome/Yandex/Firefox и др.)'
    'com.baidu.input_vivo' = 'Китайская клавиатура Baidu для Vivo (только при наличии Gboard/SwiftKey/др.)'
    'com.vivo.ai.ime.nex'  = 'Китайская клавиатура Jovi Keyboard (только при наличии альтернативы)'
    'com.bbk.appstore'     = 'Китайский магазин V-Appstore (только при наличии Google Play/RuStore)'
}

$script:Level2AutoPackages = [ordered]@{
    'com.baidu.carlife.vivo' = 'Baidu CarLife для Vivo (китайский авторежим)'
    'com.vivo.carlauncher'   = 'Автолаунчер OriginOS CarLauncher'
}

# Категория 3: Китайские видео, читалки, шоппинг и промо из V-Appstore / preload
$script:Level3ChineseApps = [ordered]@{
    'com.sohu.sohuvideo'                   = 'Sohu Video (китайский видеосервис)'
    'com.tencent.qqlive'                   = 'Tencent Video (китайский видеосервис)'
    'com.ss.android.ugc.aweme'             = 'Douyin (китайский TikTok)'
    'com.ss.android.ugc.livelite'          = 'Douyin Live Lite'
    'com.ss.android.yumme.video'           = 'Yumme Video (китайское видео)'
    'com.kaixinkan.ugc.video.atom'         = 'Kaixinkan Video (предустановленное видео)'
    'com.kuaishou.nebula'                  = 'Kuaishou Lite'
    'com.smile.gifmaker'                   = 'Kuaishou (короткие видео)'
    'com.kwai.hisense'                     = 'Kwai / HiSense Video'
    'com.kwai.theater'                     = 'Kwai Theater (сериалы)'
    'com.kwai.videoeditor'                 = 'Kwai Video Editor'
    'com.chaozh.iReader'                   = 'iReader (китайская читалка из preload)'
    'com.dragon.read'                      = 'Tomato Novel (китайская читалка)'
    'com.kylin.read'                       = 'Kylin Read (китайская читалка)'
    'com.phoenix.read'                     = 'Phoenix Read (китайская читалка)'
    'com.xs.fm'                            = 'Tomato FM (китайские аудиокниги)'
    'com.xs.fm.lite'                       = 'Tomato FM Lite'
    'com.luna.music'                       = 'Luna Music (китайский музыкальный плеер)'
    'com.sankuai.meituan'                  = 'Meituan (китайская доставка и сервисы)'
    'com.baidu.homework'                   = 'Zuoyebang (китайский решебник)'
    'com.kuaiduizuoye.scan'                = 'Kuaiduizuoye Scan (сканер задач Китая)'
    'com.aitutor.hippo'                    = 'Hippo AI Tutor (китайское обучение)'
    'com.telfdby.yrxyfm'                   = 'Стороннее китайское приложение из V-Appstore'
    'com.hnwnkej.android'                  = 'Стороннее китайское приложение из V-Appstore'
    'com.molink.john.hummingbird'          = 'Hummingbird / китайский клиент из V-Appstore'
    'cn.com.omronhealthcare.omronplus.vivo' = 'Omron Health CN (preload из Китая)'
}

function Invoke-Adb {
    param([string[]]$Arguments)
    $allArgs = @()
    if ($script:TargetSerial) {
        $allArgs += @('-s', $script:TargetSerial)
    }
    $allArgs += $Arguments
    $output = & $script:AdbExe @allArgs 2>&1
    return [pscustomobject]@{
        ExitCode = $LASTEXITCODE
        Text     = ($output | Out-String).Trim()
        Lines    = @($output | ForEach-Object { $_.ToString().TrimEnd("`r", "`n") })
    }
}

function Select-TargetDevice {
    if ($Serial) {
        $script:TargetSerial = $Serial
        $state = Invoke-Adb @('get-state')
        if ($state.ExitCode -ne 0 -or $state.Text -notmatch 'device') {
            throw "Устройство '$Serial' не найдено или не авторизовано по ADB."
        }
        return
    }

    $res = & $script:AdbExe devices 2>&1
    $online = @()
    foreach ($line in $res) {
        $s = $line.ToString().Trim()
        if ($s -match '^(\S+)\s+device$') {
            $online += $matches[1]
        }
    }

    if ($online.Count -eq 1) {
        $script:TargetSerial = $online[0]
        return
    }
    if ($online.Count -gt 1) {
        Write-Host "Обнаружено несколько устройств ADB:" -ForegroundColor Yellow
        for ($i = 0; $i -lt $online.Count; $i++) {
            Write-Host ("  [{0}] {1}" -f ($i + 1), $online[$i])
        }
        $pick = Read-Host "Выберите номер устройства"
        $idx = 0
        if ([int]::TryParse($pick, [ref]$idx) -and $idx -ge 1 -and $idx -le $online.Count) {
            $script:TargetSerial = $online[$idx - 1]
            return
        }
        throw "Неверный выбор устройства."
    }

    Write-Host "Устройства ADB не обнаружены. Включите Отладку по USB или введите IP:порт (например 192.168.1.140:5555) для Wi-Fi ADB." -ForegroundColor Yellow
    $addr = Read-Host "Введите IP:порт (или нажмите Enter после подключения USB)"
    if ($addr.Trim()) {
        & $script:AdbExe connect $addr.Trim() | Out-Host
    }
    $res2 = & $script:AdbExe devices 2>&1
    foreach ($line in $res2) {
        $s = $line.ToString().Trim()
        if ($s -match '^(\S+)\s+device$') {
            $script:TargetSerial = $matches[1]
            return
        }
    }
    throw "Смартфон Vivo/iQOO не найден по ADB."
}

function Get-DeviceInventory {
    $pkgRes = Invoke-Adb @('shell', 'pm list packages --user 0')
    if ($pkgRes.ExitCode -ne 0 -and $pkgRes.Text -notmatch 'package:') {
        $pkgRes = Invoke-Adb @('shell', 'pm list packages')
    }
    $installed = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($l in $pkgRes.Lines) {
        if ($l -match '^package:(\S+)$') {
            [void]$installed.Add($matches[1])
        }
    }

    $disRes = Invoke-Adb @('shell', 'pm list packages -d --user 0')
    $disabled = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($l in $disRes.Lines) {
        if ($l -match '^package:(\S+)$') {
            [void]$disabled.Add($matches[1])
        }
    }

    $imeRes = Invoke-Adb @('shell', 'ime list -s')
    $imes = @($imeRes.Lines | Where-Object { $_ -and $_ -notmatch '^Error:' })

    $defImeRes = Invoke-Adb @('shell', 'settings get secure default_input_method')
    $defIme = $defImeRes.Text

    $psRes = Invoke-Adb @('shell', 'ps -A -o RSS,NAME')
    $ramByPkg = @{}
    foreach ($l in $psRes.Lines) {
        if ($l -match '^\s*(\d+)\s+([a-zA-Z0-9_.]+)') {
            $rssKb = [long]$matches[1]
            $proc = $matches[2]
            $basePkg = ($proc -split ':')[0]
            if (-not $ramByPkg.ContainsKey($basePkg)) { $ramByPkg[$basePkg] = 0L }
            $ramByPkg[$basePkg] += $rssKb
        }
    }

    return [pscustomobject]@{
        Installed = $installed
        Disabled  = $disabled
        Imes      = $imes
        DefaultIme = $defIme
        RamByPkg  = $ramByPkg
    }
}

function Get-SafetyContext($inv) {
    $altBrowsers = @('com.android.chrome', 'com.yandex.browser', 'org.mozilla.firefox', 'com.microsoft.emmx', 'com.brave.browser', 'com.opera.browser', 'com.aloha.browser', 'com.vivaldi.browser')
    $foundBrowser = $altBrowsers | Where-Object { $inv.Installed.Contains($_) } | Select-Object -First 1

    $altStores = @('com.android.vending', 'ru.vk.store')
    $foundStore = $altStores | Where-Object { $inv.Installed.Contains($_) } | Select-Object -First 1

    $chineseImes = @('com.baidu.input_vivo', 'com.vivo.ai.ime.nex')
    $altIme = $inv.Imes | Where-Object {
        $imeId = $_
        $pkg = ($imeId -split '/')[0]
        ($chineseImes -notcontains $pkg)
    } | Select-Object -First 1

    return [pscustomobject]@{
        AltBrowser = $foundBrowser
        AltStore   = $foundStore
        AltIme     = $altIme
    }
}

function Save-Snapshot($inv) {
    $safeSerial = ($script:TargetSerial -replace '[^a-zA-Z0-9._-]', '_')
    $stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
    $snapPath = Join-Path $script:BackupDir ("snapshot_{0}_{1}.txt" -f $safeSerial, $stamp)
    $sorted = @($inv.Installed) | Sort-Object
    [System.IO.File]::WriteAllLines($snapPath, $sorted, [System.Text.Encoding]::UTF8)
    return [pscustomobject]@{
        Stamp        = $stamp
        SafeSerial   = $safeSerial
        SnapshotPath = $snapPath
        RemovedPath  = (Join-Path $script:BackupDir ("removed_{0}_{1}.txt" -f $safeSerial, $stamp))
        MutedPath    = (Join-Path $script:BackupDir ("muted_{0}_{1}.txt" -f $safeSerial, $stamp))
    }
}

function Show-Audit($inv, $ctx) {
    Write-Host ""
    Write-Host "================ АУДИТ КИТАЙСКИХ ПАКЕТОВ ORIGINOS ================" -ForegroundColor Cyan

    $totalMb1 = 0.0
    $hit1 = @()
    foreach ($kv in $script:Level1OriginOsBloat.GetEnumerator()) {
        if ($inv.Installed.Contains($kv.Key) -and -not $inv.Disabled.Contains($kv.Key)) {
            $mb = 0.0
            if ($inv.RamByPkg.ContainsKey($kv.Key)) { $mb = [math]::Round($inv.RamByPkg[$kv.Key] / 1024.0, 1) }
            $totalMb1 += $mb
            $hit1 += [pscustomobject]@{ Pkg = $kv.Key; Desc = $kv.Value; RamMb = $mb }
        }
    }
    Write-Host ("[Уровень 1] Изолированный мусор OriginOS: найдено {0} (в ОЗУ сейчас ~{1} МБ)" -f $hit1.Count, [math]::Round($totalMb1, 0)) -ForegroundColor Green
    foreach ($item in $hit1) {
        $ramTag = if ($item.RamMb -gt 0) { ("[{0} МБ в ОЗУ] " -f $item.RamMb) } else { "" }
        Write-Host ("  - {0,-35} {1}{2}" -f $item.Pkg, $ramTag, $item.Desc)
    }

    Write-Host ""
    $totalMbMute = 0.0
    $hitMute = @()
    foreach ($kv in $script:BackgroundMutePackages.GetEnumerator()) {
        if ($inv.Installed.Contains($kv.Key) -and -not $inv.Disabled.Contains($kv.Key)) {
            $mb = 0.0
            if ($inv.RamByPkg.ContainsKey($kv.Key)) { $mb = [math]::Round($inv.RamByPkg[$kv.Key] / 1024.0, 1) }
            $totalMbMute += $mb
            $hitMute += [pscustomobject]@{ Pkg = $kv.Key; Desc = $kv.Value; RamMb = $mb }
        }
    }
    Write-Host ("[Уровень 1B] Ограничение фона (БЕЗ удаления APK, 0% риска): найдено {0} (в ОЗУ ~{1} МБ)" -f $hitMute.Count, [math]::Round($totalMbMute, 0)) -ForegroundColor Cyan
    foreach ($item in $hitMute) {
        $ramTag = if ($item.RamMb -gt 0) { ("[{0} МБ в ОЗУ] " -f $item.RamMb) } else { "" }
        Write-Host ("  - {0,-35} {1}{2}" -f $item.Pkg, $ramTag, $item.Desc)
    }

    Write-Host ""
    Write-Host "[Уровень 2] Заменимые встроенные компоненты (с защитой Anti-Brick):" -ForegroundColor Yellow
    Write-Host ("  Альтернативный браузер : {0}" -f ($(if ($ctx.AltBrowser) { $ctx.AltBrowser } else { "НЕ НАЙДЕН (браузер Vivo защищён!)" })))
    Write-Host ("  Альтернативная клава   : {0}" -f ($(if ($ctx.AltIme) { $ctx.AltIme } else { "НЕ НАЙДЕНА (клавиатуры Vivo защищены!)" })))
    Write-Host ("  Альтернативный стор    : {0}" -f ($(if ($ctx.AltStore) { $ctx.AltStore } else { "НЕ НАЙДЕН (V-Appstore защищён!)" })))

    $totalMb2 = 0.0
    $lines2 = @()
    foreach ($kv in $script:Level2Replaceable.GetEnumerator()) {
        if ($inv.Installed.Contains($kv.Key) -and -not $inv.Disabled.Contains($kv.Key)) {
            $mb = 0.0
            if ($inv.RamByPkg.ContainsKey($kv.Key)) { $mb = [math]::Round($inv.RamByPkg[$kv.Key] / 1024.0, 1) }
            $totalMb2 += $mb
            $ramTag = if ($mb -gt 0) { ("[{0} МБ в ОЗУ] " -f $mb) } else { "" }
            $lines2 += ("  - {0,-35} {1}{2}" -f $kv.Key, $ramTag, $kv.Value)
        }
    }
    Write-Host ("  Итого в ОЗУ (Уровень 2): ~{0} МБ" -f [math]::Round($totalMb2, 0)) -ForegroundColor Yellow
    foreach ($l2 in $lines2) { Write-Host $l2 }

    Write-Host ""
    $hit3 = @()
    foreach ($kv in $script:Level3ChineseApps.GetEnumerator()) {
        if ($inv.Installed.Contains($kv.Key)) {
            $hit3 += [pscustomobject]@{ Pkg = $kv.Key; Desc = $kv.Value }
        }
    }
    Write-Host ("[Уровень 3] Китайские медиа, читалки и промо-приложения: найдено {0}" -f $hit3.Count) -ForegroundColor Magenta
    foreach ($item in $hit3) {
        Write-Host ("  - {0,-40} {1}" -f $item.Pkg, $item.Desc)
    }

    Write-Host ""
    Write-Host ("[Защита] Белый список ядра и Gemini by kaiser защищает {0} критических пакетов." -f $script:ProtectedPackages.Count) -ForegroundColor DarkGray
    Write-Host "=================================================================" -ForegroundColor Cyan
}

function Test-SystemBoundPackage([string]$pkg) {
    $res = Invoke-Adb @('shell', "dumpsys package $pkg | grep -E 'sharedUser=|^[ ]*flags=\[' | head -n 3")
    if ($res.Text -match 'sharedUser=') { return 'SHARED_UID' }
    if ($res.Text -match '\bPERSISTENT\b') { return 'PERSISTENT' }
    return $null
}

function Remove-PackageSafely([string]$pkg, [string]$desc, $backupMeta) {
    if ($script:ProtectedPackages -contains $pkg) {
        Write-Host ("  [ПРОПУСК - ЗАЩИЩЁН] {0}" -f $pkg) -ForegroundColor DarkGray
        return
    }
    $boundReason = Test-SystemBoundPackage -pkg $pkg
    if ($boundReason) {
        Write-Host ("  [ЗАЩИТА - {0,-10}] {1} (пропущено во избежание сбоя)" -f $boundReason, $pkg) -ForegroundColor DarkYellow
        return
    }
    $r1 = Invoke-Adb @('shell', "pm uninstall -k --user 0 $pkg")
    if ($r1.Text -match 'Success') {
        Write-Host ("  [УДАЛЁН]   {0,-38} ({1})" -f $pkg, $desc) -ForegroundColor Green
        Add-Content -Path $backupMeta.RemovedPath -Value $pkg -Encoding UTF8
        return
    }
    $r2 = Invoke-Adb @('shell', "pm disable-user --user 0 $pkg")
    if ($r2.Text -match 'disabled-user|new state') {
        Write-Host ("  [ОТКЛЮЧЁН] {0,-38} ({1})" -f $pkg, $desc) -ForegroundColor Yellow
        Add-Content -Path $backupMeta.RemovedPath -Value $pkg -Encoding UTF8
        return
    }
    Write-Host ("  [ПРОПУСК]  {0,-38} -> {1}" -f $pkg, ($r1.Text -replace "`r|`n", " ")) -ForegroundColor DarkYellow
}

function Silence-BackgroundPackage([string]$pkg, [string]$desc, $backupMeta) {
    [void](Invoke-Adb @('shell', "cmd appops set $pkg RUN_ANY_IN_BACKGROUND ignore"))
    [void](Invoke-Adb @('shell', "cmd appops set $pkg RUN_IN_BACKGROUND ignore"))
    [void](Invoke-Adb @('shell', "cmd appops set $pkg POST_NOTIFICATION ignore"))
    [void](Invoke-Adb @('shell', "am set-standby-bucket $pkg restricted"))
    [void](Invoke-Adb @('shell', "am force-stop $pkg"))
    Write-Host ("  [ПРИГЛУШЁН В ФОНЕ] {0,-32} ({1})" -f $pkg, $desc) -ForegroundColor Cyan
    Add-Content -Path $backupMeta.MutedPath -Value $pkg -Encoding UTF8
}

function Invoke-DebloatLevel([int]$level, $inv, $ctx, $backupMeta, [bool]$interactive) {
    Write-Host ("`nСоздан снимок пакетов: {0}" -f $backupMeta.SnapshotPath) -ForegroundColor DarkCyan

    if ($level -ge 1) {
        Write-Host "`n--- Уровень 1: Изолированный китайский балласт и виджеты OriginOS ---" -ForegroundColor Cyan
        foreach ($kv in $script:Level1OriginOsBloat.GetEnumerator()) {
            if ($inv.Installed.Contains($kv.Key) -and -not $inv.Disabled.Contains($kv.Key)) {
                Remove-PackageSafely -pkg $kv.Key -desc $kv.Value -backupMeta $backupMeta
            }
        }
        Write-Host "`n--- Уровень 1B: Мягкое ограничение фона (APK не удаляются, 0% риска) ---" -ForegroundColor Cyan
        foreach ($kv in $script:BackgroundMutePackages.GetEnumerator()) {
            if ($inv.Installed.Contains($kv.Key) -and -not $inv.Disabled.Contains($kv.Key)) {
                Silence-BackgroundPackage -pkg $kv.Key -desc $kv.Value -backupMeta $backupMeta
            }
        }
    }

    if ($level -ge 2) {
        Write-Host "`n--- Уровень 2: Браузер Vivo, китайские клавиатуры и V-Appstore ---" -ForegroundColor Cyan
        if ($inv.Installed.Contains('com.vivo.browser')) {
            if ($ctx.AltBrowser) {
                Remove-PackageSafely -pkg 'com.vivo.browser' -desc $script:Level2Replaceable['com.vivo.browser'] -backupMeta $backupMeta
            } else {
                Write-Host "  [ЗАЩИТА] Браузер Vivo оставлен — не найдено ни одного другого браузера!" -ForegroundColor DarkYellow
            }
        }

        if ($ctx.AltIme) {
            Write-Host ("  [IME] Активация безопасной клавиатуры по умолчанию: {0}" -f $ctx.AltIme) -ForegroundColor DarkCyan
            [void](Invoke-Adb @('shell', "ime enable $($ctx.AltIme)"))
            $setRes = Invoke-Adb @('shell', "ime set $($ctx.AltIme)")
            if ($setRes.Text -match 'selected') {
                foreach ($imePkg in @('com.baidu.input_vivo', 'com.vivo.ai.ime.nex')) {
                    if ($inv.Installed.Contains($imePkg)) {
                        Remove-PackageSafely -pkg $imePkg -desc $script:Level2Replaceable[$imePkg] -backupMeta $backupMeta
                    }
                }
            } else {
                Write-Host "  [ЗАЩИТА] Не удалось переключить клавиатуру по умолчанию — китайские IME сохранены." -ForegroundColor DarkYellow
            }
        } else {
            Write-Host "  [ЗАЩИТА] Китайские клавиатуры оставлены — не найдена альтернатива (установите Gboard/SwiftKey)." -ForegroundColor DarkYellow
        }

        if ($inv.Installed.Contains('com.bbk.appstore')) {
            if ($ctx.AltStore) {
                Remove-PackageSafely -pkg 'com.bbk.appstore' -desc $script:Level2Replaceable['com.bbk.appstore'] -backupMeta $backupMeta
            } else {
                Write-Host "  [ЗАЩИТА] V-Appstore оставлен — Google Play или RuStore не найдены." -ForegroundColor DarkYellow
            }
        }

        $doAuto = $IncludeAutoApps
        if ($interactive -and -not $doAuto) {
            $autoCandidates = @($script:Level2AutoPackages.Keys | Where-Object { $inv.Installed.Contains($_) })
            if ($autoCandidates.Count -gt 0) {
                $ans = Read-Host "`nУдалить также китайский авторежим (Baidu CarLife / CarLauncher)? [y/N]"
                $doAuto = ($ans -match '^(y|yes|д|да)$')
            }
        }
        if ($doAuto) {
            foreach ($kv in $script:Level2AutoPackages.GetEnumerator()) {
                if ($inv.Installed.Contains($kv.Key)) {
                    Remove-PackageSafely -pkg $kv.Key -desc $kv.Value -backupMeta $backupMeta
                }
            }
        }
    }

    if ($level -eq 3 -or $IncludeThirdPartyChinese) {
        Write-Host "`n--- Уровень 3: Китайские медиа, читалки и промо из V-Appstore / preload ---" -ForegroundColor Cyan
        $candidates = @($script:Level3ChineseApps.GetEnumerator() | Where-Object { $inv.Installed.Contains($_.Key) })
        if ($candidates.Count -eq 0) {
            Write-Host "  Не найдено ни одного китайского медиа/промо пакета из списка." -ForegroundColor Gray
        } elseif ($interactive) {
            Write-Host ("Найдено {0} приложений:" -f $candidates.Count)
            foreach ($c in $candidates) {
                Write-Host ("  • {0,-40} {1}" -f $c.Key, $c.Value)
            }
            $modePick = Read-Host "Выберите: [A] Удалить все из списка  [S] Спрашивать по каждому  [Enter] Отмена"
            if ($modePick -match '^(a|all|в|все)$') {
                foreach ($c in $candidates) {
                    Remove-PackageSafely -pkg $c.Key -desc $c.Value -backupMeta $backupMeta
                }
            } elseif ($modePick -match '^(s|step|п)$') {
                foreach ($c in $candidates) {
                    $q = Read-Host ("  Удалить {0} ({1})? [y/N]" -f $c.Key, $c.Value)
                    if ($q -match '^(y|yes|д|да)$') {
                        Remove-PackageSafely -pkg $c.Key -desc $c.Value -backupMeta $backupMeta
                    }
                }
            } else {
                Write-Host "  Очистка Уровня 3 пропущена." -ForegroundColor Gray
            }
        } else {
            foreach ($c in $candidates) {
                Remove-PackageSafely -pkg $c.Key -desc $c.Value -backupMeta $backupMeta
            }
        }
    }

    if (Test-Path $backupMeta.RemovedPath) {
        Write-Host ("`nСписок удалённых пакетов сохранён: {0}" -f $backupMeta.RemovedPath) -ForegroundColor Green
        Write-Host "Любой системный пакет можно вернуть через пункт [4] Восстановить." -ForegroundColor Gray
    } else {
        Write-Host "`nНи один пакет не был удалён (всё уже чисто)." -ForegroundColor Green
    }
}

function Invoke-RestoreFlow {
    $logs = @(Get-ChildItem -Path $script:BackupDir -Filter 'removed_*.txt' | Sort-Object LastWriteTime -Descending)
    $muteLogs = @(Get-ChildItem -Path $script:BackupDir -Filter 'muted_*.txt' | Sort-Object LastWriteTime -Descending)
    if ($logs.Count -eq 0 -and $muteLogs.Count -eq 0) {
        Write-Host "Нет сохранённых логов removed_*.txt / muted_*.txt в папке backups." -ForegroundColor Yellow
        $manualPkg = Read-Host "Введите имя пакета для восстановления (или Enter для выхода)"
        if ($manualPkg.Trim()) {
            $p = $manualPkg.Trim()
            $r = Invoke-Adb @('shell', "cmd package install-existing $p")
            [void](Invoke-Adb @('shell', "pm enable $p"))
            [void](Invoke-Adb @('shell', "cmd appops set $p RUN_ANY_IN_BACKGROUND allow"))
            [void](Invoke-Adb @('shell', "cmd appops set $p RUN_IN_BACKGROUND allow"))
            [void](Invoke-Adb @('shell', "cmd appops set $p POST_NOTIFICATION allow"))
            [void](Invoke-Adb @('shell', "am set-standby-bucket $p active"))
            Write-Host ("Результат: {0}" -f $r.Text)
        }
        return
    }

    if ($logs.Count -gt 0) {
        Write-Host "`nДоступные бэкапы удалённых пакетов:" -ForegroundColor Cyan
        for ($i = 0; $i -lt [math]::Min($logs.Count, 10); $i++) {
            $count = @(Get-Content $logs[$i].FullName | Where-Object { $_.Trim() }).Count
            Write-Host ("  [{0}] {1} ({2} пакетов)" -f ($i + 1), $logs[$i].Name, $count)
        }
        $pick = Read-Host "Выберите номер бэкапа (или Enter для последнего #1, S — пропустить)"
        if ($pick -notmatch '^(s|skip|п)$') {
            $idx = 1
            if ($pick.Trim()) {
                if (-not ([int]::TryParse($pick, [ref]$idx) -and $idx -ge 1 -and $idx -le $logs.Count)) {
                    throw "Неверный номер бэкапа."
                }
            }
            $targetLog = $logs[$idx - 1].FullName
            $pkgs = @(Get-Content $targetLog | ForEach-Object { $_.Trim() } | Where-Object { $_ } | Select-Object -Unique)
            Write-Host ("`nВосстанавливаю {0} пакетов из {1}..." -f $pkgs.Count, $logs[$idx - 1].Name) -ForegroundColor Cyan
            foreach ($p in $pkgs) {
                $r1 = Invoke-Adb @('shell', "cmd package install-existing $p")
                $r2 = Invoke-Adb @('shell', "pm enable $p")
                if ($r1.Text -match 'installed for user' -or $r2.Text -match 'new state: enabled') {
                    Write-Host ("  [ВОССТАНОВЛЕН] {0}" -f $p) -ForegroundColor Green
                } else {
                    Write-Host ("  [ИНФО]         {0} -> {1} (сторонние APK переустановите из Play/Store)" -f $p, ($r1.Text -replace "`r|`n", " ")) -ForegroundColor DarkYellow
                }
            }
        }
    }

    if ($muteLogs.Count -gt 0) {
        $latestMute = $muteLogs[0].FullName
        $mPkgs = @(Get-Content $latestMute | ForEach-Object { $_.Trim() } | Where-Object { $_ } | Select-Object -Unique)
        if ($mPkgs.Count -gt 0) {
            Write-Host ("`nВозвращаю фоновую активность из {0}..." -f $muteLogs[0].Name) -ForegroundColor Cyan
            foreach ($p in $mPkgs) {
                [void](Invoke-Adb @('shell', "cmd appops set $p RUN_ANY_IN_BACKGROUND allow"))
                [void](Invoke-Adb @('shell', "cmd appops set $p RUN_IN_BACKGROUND allow"))
                [void](Invoke-Adb @('shell', "cmd appops set $p POST_NOTIFICATION allow"))
                [void](Invoke-Adb @('shell', "am set-standby-bucket $p active"))
                Write-Host ("  [ФОН ВКЛЮЧЁН]  {0}" -f $p) -ForegroundColor Green
            }
        }
    }
}

Write-Host "=====================================================================" -ForegroundColor Cyan
Write-Host "     ORIGINOS DEBLOAT BY KAISER - ОЧИСТКА КИТАЙСКОГО БАЛЛАСТА        " -ForegroundColor Cyan
Write-Host "=====================================================================" -ForegroundColor Cyan

Select-TargetDevice
$model = (Invoke-Adb @('shell', 'getprop ro.product.model')).Text
$fw    = (Invoke-Adb @('shell', 'getprop ro.build.display.id')).Text
Write-Host ("Устройство : {0} ({1})" -f $model, $script:TargetSerial) -ForegroundColor White
Write-Host ("Прошивка   : {0}" -f $fw) -ForegroundColor Gray

$inv = Get-DeviceInventory
$ctx = Get-SafetyContext $inv

if ($Mode -eq 'Audit') {
    Show-Audit $inv $ctx
    exit 0
}
if ($Mode -eq 'Restore') {
    Invoke-RestoreFlow
    exit 0
}
if ($Mode -eq 'Safe') {
    $snap = Save-Snapshot $inv
    Invoke-DebloatLevel -level 1 -inv $inv -ctx $ctx -backupMeta $snap -interactive:$false
    exit 0
}
if ($Mode -eq 'Full') {
    $snap = Save-Snapshot $inv
    Invoke-DebloatLevel -level 2 -inv $inv -ctx $ctx -backupMeta $snap -interactive:$false
    exit 0
}
if ($Mode -eq 'Media') {
    $snap = Save-Snapshot $inv
    Invoke-DebloatLevel -level 3 -inv $inv -ctx $ctx -backupMeta $snap -interactive:$false
    exit 0
}

while ($true) {
    Write-Host ""
    Write-Host "Выберите действие:" -ForegroundColor Cyan
    Write-Host "  [0] Сухой аудит (показать всё найденное и нагрузку ОЗУ, ничего не удаляя)"
    Write-Host "  [1] Базовая очистка OriginOS (реклама, Quick Apps, HiBoard, китайские виджеты)"
    Write-Host "  [2] Расширенная очистка (+ браузер Vivo, Baidu/Jovi клавы, V-Appstore с проверками)"
    Write-Host "  [3] Удалить также китайские медиа/читалки/промо из V-Appstore (выборочно)"
    Write-Host "  [4] Откат — восстановить системные пакеты из бэкапа"
    Write-Host "  [Q] Выход"
    $choice = Read-Host "`nВаш выбор"
    switch ($choice.ToUpper()) {
        '0' {
            $inv = Get-DeviceInventory
            $ctx = Get-SafetyContext $inv
            Show-Audit $inv $ctx
        }
        '1' {
            $inv = Get-DeviceInventory
            $ctx = Get-SafetyContext $inv
            $snap = Save-Snapshot $inv
            Invoke-DebloatLevel -level 1 -inv $inv -ctx $ctx -backupMeta $snap -interactive:$true
        }
        '2' {
            $inv = Get-DeviceInventory
            $ctx = Get-SafetyContext $inv
            $snap = Save-Snapshot $inv
            Invoke-DebloatLevel -level 2 -inv $inv -ctx $ctx -backupMeta $snap -interactive:$true
        }
        '3' {
            $inv = Get-DeviceInventory
            $ctx = Get-SafetyContext $inv
            $snap = Save-Snapshot $inv
            Invoke-DebloatLevel -level 3 -inv $inv -ctx $ctx -backupMeta $snap -interactive:$true
        }
        '4' {
            Invoke-RestoreFlow
        }
        'Q' {
            exit 0
        }
        default {
            Write-Host "Неизвестная команда." -ForegroundColor Red
        }
    }
}
