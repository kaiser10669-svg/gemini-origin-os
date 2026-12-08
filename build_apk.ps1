param([switch]$SkipInstall)
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$buildTools = "C:\Users\kaiser\AppData\Local\Android\Sdk\build-tools\35.0.0"
$androidJar = "C:\Users\kaiser\AppData\Local\Android\Sdk\platforms\android-34\android.jar"
$keystore = "$env:USERPROFILE\.android\debug.keystore"
$adbExe = "C:\Users\kaiser\AppData\Local\Android\Sdk\platform-tools\adb.exe"
$adbCmd = "C:\vivo\adb_vivo.cmd"

$repoRoot = "C:\vivo\gemini-origin-os"
$manifestPath = "$repoRoot\app\AndroidManifest.xml"
$manifestXml = Get-Content $manifestPath -Raw -Encoding UTF8
$vCode = if ($manifestXml -match 'android:versionCode="(\d+)"') { [int]$matches[1] } else { 50 }
$vName = if ($manifestXml -match 'android:versionName="([^"]+)"') { $matches[1] } else { "5.6.0-by-kaiser" }
$shortVer = ($vName -split '-')[0]
Write-Host "=== Building KaiAssist v$shortVer (versionCode=$vCode) ==="

$outDir = "$repoRoot\build_temp"
if (Test-Path $outDir) { Remove-Item -Recurse -Force $outDir }
New-Item -ItemType Directory -Force -Path "$outDir\classes" | Out-Null
New-Item -ItemType Directory -Force -Path "$outDir\res" | Out-Null

Write-Host "1. AAPT2 compile..."
& "$buildTools\aapt2.exe" compile --dir "$repoRoot\app\res" -o "$outDir\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "2. AAPT2 link..."
& "$buildTools\aapt2.exe" link -o "$outDir\unsigned.apk" -I $androidJar "$outDir\res.zip" `
    -A "$repoRoot\app\assets" `
    -0 mp4 `
    --manifest $manifestPath `
    --java "$outDir\gen" `
    --proguard "$outDir\aapt_rules.pro"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "3. Javac..."
$shizukuJar = "$repoRoot\app\libs\shizuku.jar"
$hiddenApiJar = "$repoRoot\app\libs\hiddenapibypass.jar"
$onnxJar = "$repoRoot\app\libs\onnxruntime.jar"
$javaSources = @(Get-ChildItem -Path "$repoRoot\app\src", "$outDir\gen" -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName)
javac.exe -source 11 -target 11 -encoding UTF-8 -cp "$androidJar;$shizukuJar;$hiddenApiJar;$onnxJar" -d "$outDir\classes" $javaSources
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "4. R8 release optimization & DEX..."
jar.exe cf "$outDir\app_classes.jar" -C "$outDir\classes" .
if ($LASTEXITCODE -ne 0) { throw "jar pack failed" }
& java.exe -cp "$buildTools\lib\d8.jar" com.android.tools.r8.R8 `
    --release `
    --min-api 30 `
    --lib $androidJar `
    --pg-conf "$outDir\aapt_rules.pro" `
    --pg-conf "$repoRoot\app\proguard-rules.pro" `
    --pg-map-output "$outDir\mapping.txt" `
    --output "$outDir" `
    "$outDir\app_classes.jar" "$shizukuJar" "$hiddenApiJar" "$onnxJar"
if ($LASTEXITCODE -ne 0) { throw "R8 optimization failed" }
if (-not (Test-Path "$outDir\classes.dex")) { throw "classes.dex was not generated" }

Write-Host "4b. D8 debug DEX..."
$dbgOut = "$outDir\debug_dex"
New-Item -ItemType Directory -Force -Path $dbgOut | Out-Null
& java.exe -cp "$buildTools\lib\d8.jar" com.android.tools.r8.D8 `
    --debug `
    --min-api 30 `
    --lib $androidJar `
    --output "$dbgOut" `
    "$outDir\app_classes.jar" "$shizukuJar" "$hiddenApiJar" "$onnxJar"
if ($LASTEXITCODE -ne 0) { throw "D8 debug DEX failed" }

Write-Host "5. Packaging release & debug APKs (with ARM64 ONNX Runtime native libs)..."
$nativeStage = "$outDir\native_stage\lib\arm64-v8a"
New-Item -ItemType Directory -Force -Path $nativeStage | Out-Null
Copy-Item "$repoRoot\app\jniLibs\arm64-v8a\*.so" $nativeStage -Force

Copy-Item "$outDir\unsigned.apk" "$outDir\unsigned_debug.apk" -Force
jar.exe uf "$outDir\unsigned.apk" -C "$outDir" classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar add classes.dex failed" }
jar.exe uf "$outDir\unsigned.apk" -C "$outDir\native_stage" lib
if ($LASTEXITCODE -ne 0) { throw "jar add native libs failed" }
& "$buildTools\zipalign.exe" -f -p 4 "$outDir\unsigned.apk" "$outDir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign release failed" }

jar.exe uf "$outDir\unsigned_debug.apk" -C "$dbgOut" classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar add debug classes.dex failed" }
jar.exe uf "$outDir\unsigned_debug.apk" -C "$outDir\native_stage" lib
if ($LASTEXITCODE -ne 0) { throw "jar add debug native libs failed" }
& "$buildTools\zipalign.exe" -f -p 4 "$outDir\unsigned_debug.apk" "$outDir\aligned_debug.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign debug failed" }

New-Item -ItemType Directory -Force -Path "$repoRoot\releases" | Out-Null
New-Item -ItemType Directory -Force -Path "$repoRoot\server_kaistudio\dl" | Out-Null
New-Item -ItemType Directory -Force -Path "$repoRoot\installer" | Out-Null

$apkRelease = "$repoRoot\releases\Gemini_by_kaiser_v$shortVer.apk"
$apkDebug   = "$repoRoot\releases\Gemini_by_kaiser_v${shortVer}_debug.apk"
$apkLatest  = "$repoRoot\releases\Gemini_by_kaiser_latest.apk"

& "$buildTools\apksigner.bat" sign --v2-signing-enabled true --v3-signing-enabled true --ks $keystore --ks-pass pass:android --key-pass pass:android --out $apkRelease "$outDir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner release failed" }
& "$buildTools\apksigner.bat" sign --v2-signing-enabled true --v3-signing-enabled true --ks $keystore --ks-pass pass:android --key-pass pass:android --out $apkDebug "$outDir\aligned_debug.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner debug failed" }

Copy-Item $apkRelease $apkLatest -Force
Copy-Item $apkRelease "$repoRoot\server_kaistudio\dl\Gemini_by_kaiser_v$shortVer.apk" -Force
Copy-Item $apkRelease "$repoRoot\installer\Gemini_by_kaiser_latest.apk" -Force
Copy-Item $apkRelease "C:\vivo\KaiAssist_v${shortVer}_4PDA.apk" -Force
if (Test-Path "$outDir\mapping.txt") {
    Copy-Item "$outDir\mapping.txt" "$repoRoot\releases\mapping_v$shortVer.txt" -Force
    Write-Host "Saved local R8 mapping: releases\mapping_v$shortVer.txt"
}

# Auto-generate OTA manifest releases/gemini-latest.json with real SHA-256 and exact APK byte size
$apkBytes = (Get-Item $apkRelease).Length
$apkMb = [math]::Round($apkBytes / 1MB, 2)
$apkSha256 = (Get-FileHash -Path $apkRelease -Algorithm SHA256).Hash.ToLowerInvariant()
$otaObj = [ordered]@{
    versionCode  = $vCode
    versionName  = $vName
    shortVersion = $shortVer
    apkUrl       = "https://kaistudio.ru/dl/Gemini_by_kaiser_v$shortVer.apk"
    apkSizeBytes = $apkBytes
    sha256       = $apkSha256
    releasedAt   = (Get-Date -Format "yyyy-MM-dd")
    changelog    = @(
        "Цикл кнопки питания (OriginOS 7): устранён пропуск Jovi и ускорено 3-е удержание поверх меню выключения (~1.1 с быстрее за счёт раннего audio-перехвата и 12 мс sweep без пустого ожидания BACK) + убрана вспышка Jovi на быстром 2-м удержании",
        "Нижняя планка CTS (Vivo / iQOO OriginOS 7): убрано принудительное включение system_navigation_wake_up_switch=1 и добавлена защита по касанию планки — удержание больше не вызывает случайно Gemini или меню перезагрузки; корректное определение iQOO 15 Ultra и CN iQOO через ro.vivo.market.name",
        "Надёжная диагностика и краш-репорты (v6.2.1): добавлен глобальный Application-перехват сбоев с 0-й мс, мгновенная отправка неотправленных крашей и авто-обновление статуса после запуска Accessibility (строго по добровольному согласию 152-ФЗ)",
        "Плавность интерфейса на 120 Гц: вынесено чтение системных датчиков/ОЗУ и проверка Wallet из главного потока, а синхронизация нижней планки переведена на trailing-edge throttle 40 мс без потери финального состояния при закрытии клавиатуры и повороте экрана",
        "OPPO / OnePlus / Realme (ColorOS): умная подсказка-чеклист при выгрузке службы жестов с кнопкой восстановления в 1 тап; Google Pixel / AOSP: fallback через ACTION_ASSIST",
        "Наш официальный Telegram-канал с обновлениями, советами и поддержкой: https://t.me/kaiStudi — вступайте!"
    )
}
$otaJson = $otaObj | ConvertTo-Json -Depth 4
[System.IO.File]::WriteAllText("$repoRoot\releases\gemini-latest.json", $otaJson, [System.Text.UTF8Encoding]::new($false))
[System.IO.File]::WriteAllText("$repoRoot\server_kaistudio\dl\gemini-latest.json", $otaJson, [System.Text.UTF8Encoding]::new($false))
Write-Host "OTA Manifest: KaiAssist v$shortVer (code=$vCode, size=$apkMb MB / $apkBytes bytes, sha256=$apkSha256)"
Remove-Item -Recurse -Force $outDir

if (-not $SkipInstall) {
    Write-Host "6. Detecting active ADB device & installing..."
    $devLines = @(& $adbExe devices | Select-Object -Skip 1 | Where-Object { $_ -match '^\S+\s+device\b' })
    if ($devLines.Count -gt 0) {
        $serial = ($devLines[0] -split '\s+')[0]
        Write-Host "   Target device: $serial"
        & $adbExe -s $serial install -r $apkRelease
        if ($LASTEXITCODE -ne 0) { throw "adb install failed on $serial" }
    } elseif (Test-Path $adbCmd) {
        & $adbCmd install -r $apkRelease
        if ($LASTEXITCODE -ne 0) { throw "adb install failed" }
    } else {
        throw "No online ADB device found. Re-run with -SkipInstall if building offline."
    }
}
Write-Host "BUILD COMPLETED SUCCESSFULLY!"
