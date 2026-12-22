param()
$ErrorActionPreference = 'Stop'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (!(Test-Path -LiteralPath $adb)) { $adb = (Get-Command adb.exe).Source }
$report = Join-Path $PSScriptRoot '..\build\gemini-live-ui.txt'
$known = @('com.google.android.apps.bard', 'com.google.android.googlequicksearchbox')
$utf8 = [Text.UTF8Encoding]::new($false)
[Console]::OutputEncoding = $utf8

function Read-GeminiControls([string]$dump) {
    $start = $dump.IndexOf('<hierarchy')
    $end = $dump.LastIndexOf('</hierarchy>')
    if ($start -lt 0 -or $end -lt $start) { return 'UI unavailable' }
    [xml]$xml = $dump.Substring($start, $end + 12 - $start)
    $root = $xml.SelectSingleNode('/hierarchy/node')
    if (!$root) { return 'Empty UI' }
    $pkg = $root.GetAttribute('package')
    if ($pkg -notin $known) {
        if ($pkg -match 'permissioncontroller$|packageinstaller$') {return 'Permission prompt'}
        if ($pkg -match 'inputmethod|keyboard') {return 'Keyboard open'}
        if ($pkg -match 'launcher|systemui') {return 'Home or lock screen'}
        if ($pkg -match 'gemini|bard') {return 'Alternate Gemini app'}
        return 'Other foreground app'
    }
    "Window: $pkg"
    $nodes = $xml.SelectNodes('//node')
    $ids = @()
    $buttons = 0
    $candidates = 0
    foreach ($n in $nodes) {
        if ($n.GetAttribute('package') -ne $pkg) {continue}
        $id = $n.GetAttribute('resource-id')
        $class = $n.GetAttribute('class')
        if ($class -match 'EditText|TextField|WebView') {continue}
        $d = $n.GetAttribute('content-desc').Trim()
        $owner = $n.SelectSingleNode('ancestor-or-self::node[@clickable="true"][1]')
        $key = $id -replace '^.*:id/',''
        if ($key -notmatch '^[a-zA-Z0-9_]{1,100}$') {$key = ''}
        $specific = $key -match 'robin|gemini|bard|voice_chat|live_button'
        if ($specific -and $key -notin $ids) {$ids += $key}
        if ($n.GetAttribute('clickable') -eq 'true') {$buttons++}
        # Inspect action descriptions, never chat text or input fields.
        $named = $d.Length -le 80 -and $d -match '(?i)\blive\b|лайв|разговор|пообща|реальн.+врем|talk with|talk to|voice chat|голосов.+чат|поговор|бесед|实时对话'
        if (!$named -and $key -notmatch 'live|voice_?chat|conversation_button') {continue}
        if (!$owner -and !$specific) {continue}
        $depth = 0
        $p = $n
        while ($p -and $p -ne $owner) { $p = $p.ParentNode; $depth++ }
        if (!$owner) { $depth = -1 }
        $scroll = $null -ne $n.SelectSingleNode('ancestor::node[@scrollable="true"]')
        $safe = if ($named -and $d -match '^[\p{L} ,.…!?()\-]{1,80}$') {$d} else {'-'}
        $class = $class -replace '[^a-zA-Z0-9._]',''
        "Control: id=$key | label=$safe | class=$class | ownerDepth=$depth | scroll=$scroll | enabled=$($n.GetAttribute('enabled'))"
        $candidates++
    }
    "Nodes: $($nodes.Count), clickable: $buttons, candidates: $candidates"
    'Gemini IDs: ' + (($ids | Select-Object -First 45) -join ', ')
}

function Save-GeminiCheck([string[]]$lines) {
    [IO.File]::WriteAllLines($report, $lines, $utf8)
    $lines | ForEach-Object { Write-Host $_ }
}

$result = @('USB check ' + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'))
try {
    $state = & $adb -d get-state 2>$null
    if ($LASTEXITCODE -ne 0 -or $state -ne 'device') { throw 'USB' }
    $result += 'USB: device'
    foreach ($pkg in $known) {
        $v = & $adb -d shell dumpsys package $pkg | Select-String '^\s*versionName=' | Select-Object -First 1
        if ($v) { $result += "$pkg $($v.Line.Trim())" }
    }
    Write-Host 'Откройте пустой чат в приложении Gemini. Скройте клавиатуру. Не нажимайте Live.'
    $last = @()
    for ($i = 1; $i -le 6; $i++) {
        Write-Host "Проверка окна Gemini ($i/6)…"
        $dump = (& $adb -d exec-out uiautomator dump /dev/tty 2>$null | Out-String)
        $last = @(Read-GeminiControls $dump)
        $dump = $null
        if ($last[0] -like 'Window:*' -and ($last -match '^Control:' -or $last -match '^Gemini IDs: .+')) {break}
        if ($i -lt 6) {Start-Sleep -Seconds 2}
    }
    Save-GeminiCheck ($result + $last)
    if ($last[0] -notlike 'Window:*') {
        Write-Host 'Окно Google или Gemini не обнаружено. Оставьте чат на экране и повторите проверку.'
    } elseif (!($last -match '^Control:')) {
        Write-Host 'Окно обнаружено. Сведения о кнопках сохранены для проверки.'
    }
} catch {
    Save-GeminiCheck ($result + 'Check failed at line ' + [string]$_.InvocationInfo.ScriptLineNumber)
    Write-Host 'Проверка не завершена. Проверьте подключение USB и разблокируйте телефон.'
    exit 1
}
Write-Host "Отчёт сохранён в $report"
