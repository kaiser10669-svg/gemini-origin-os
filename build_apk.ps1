param([switch]$SkipInstall)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$buildTools = "C:\Users\kaiser\AppData\Local\Android\Sdk\build-tools\35.0.0"
$androidJar = "C:\Users\kaiser\AppData\Local\Android\Sdk\platforms\android-34\android.jar"
$keystore = "$env:USERPROFILE\.android\debug.keystore"
$adb = "c:\vivo\adb_vivo.cmd"

$outDir = Join-Path $root "build_temp"
if (Test-Path $outDir) { Remove-Item -Recurse -Force $outDir }
New-Item -ItemType Directory -Force -Path "$outDir\classes" | Out-Null
New-Item -ItemType Directory -Force -Path "$outDir\res" | Out-Null

Write-Host "1. AAPT2 compile..."
& "$buildTools\aapt2.exe" compile --dir (Join-Path $root "app\res") -o "$outDir\res.zip"

Write-Host "2. AAPT2 link..."
& "$buildTools\aapt2.exe" link -o "$outDir\unsigned.apk" -I $androidJar "$outDir\res.zip" `
    -0 mp4 `
    --manifest (Join-Path $root "app\AndroidManifest.xml") `
    --java "$outDir\gen" `
    --proguard "$outDir\aapt_rules.pro"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "3. Javac..."
$shizukuJar = Join-Path $root "app\libs\shizuku.jar"
$hiddenApiJar = Join-Path $root "app\libs\hiddenapibypass.jar"
$javaSources = @(Get-ChildItem -Path (Join-Path $root "app\src"), "$outDir\gen" -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName)
javac.exe -source 11 -target 11 -encoding UTF-8 -cp "$androidJar;$shizukuJar;$hiddenApiJar" -d "$outDir\classes" $javaSources
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "4. R8 release optimization & DEX..."
jar.exe cf "$outDir\app_classes.jar" -C "$outDir\classes" .
if ($LASTEXITCODE -ne 0) { throw "jar pack failed" }
& java.exe -cp "$buildTools\lib\d8.jar" com.android.tools.r8.R8 `
    --release `
    --min-api 30 `
    --lib $androidJar `
    --pg-conf "$outDir\aapt_rules.pro" `
    --pg-conf (Join-Path $root "app\proguard-rules.pro") `
    --pg-map-output "$outDir\mapping.txt" `
    --output "$outDir" `
    "$outDir\app_classes.jar" "$shizukuJar" "$hiddenApiJar"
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
    "$outDir\app_classes.jar" "$shizukuJar" "$hiddenApiJar"
if ($LASTEXITCODE -ne 0) { throw "D8 debug DEX failed" }

Write-Host "5. Packaging release & debug APKs..."
Copy-Item "$outDir\unsigned.apk" "$outDir\unsigned_debug.apk" -Force
jar.exe uf "$outDir\unsigned.apk" -C "$outDir" classes.dex
& "$buildTools\zipalign.exe" -f -p 4 "$outDir\unsigned.apk" "$outDir\aligned.apk"

jar.exe uf "$outDir\unsigned_debug.apk" -C "$dbgOut" classes.dex
& "$buildTools\zipalign.exe" -f -p 4 "$outDir\unsigned_debug.apk" "$outDir\aligned_debug.apk"

$relDir = Join-Path $root "releases"
$instDir = Join-Path $root "installer"
$apkRelease = Join-Path $relDir "Gemini_by_kaiser_v3.2.apk"
$apkReleaseV516 = Join-Path $relDir "Gemini_by_kaiser_v5.1.6.apk"
$apkDebugV516 = Join-Path $relDir "Gemini_by_kaiser_v5.1.6_debug.apk"

& "$buildTools\apksigner.bat" sign --v2-signing-enabled true --v3-signing-enabled true --ks $keystore --ks-pass pass:android --key-pass pass:android --out $apkRelease "$outDir\aligned.apk"
& "$buildTools\apksigner.bat" sign --v2-signing-enabled true --v3-signing-enabled true --ks $keystore --ks-pass pass:android --key-pass pass:android --out $apkDebugV516 "$outDir\aligned_debug.apk"

$verTags = @("3.3.0","3.3.1","3.3.2","3.4.0","3.5.0","3.5.1","3.6.0","3.6.1","3.6.2","3.7.0","3.8.0","3.8.1","3.8.2","3.9.0","3.9.1","3.9.2","4.0.0","5.0.0","5.1.0","5.1.1","5.1.2","5.1.3","5.1.4","5.1.5","5.1.6")
foreach ($v in $verTags) {
    Copy-Item $apkRelease (Join-Path $relDir "Gemini_by_kaiser_v$v.apk") -Force
}
foreach ($v in @("3.2","3.9.2","4.0.0","5.0.0","5.1.0","5.1.1","5.1.2","5.1.3","5.1.4","5.1.5","5.1.6")) {
    Copy-Item $apkRelease (Join-Path $instDir "Gemini_by_kaiser_v$v.apk") -Force
}
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v5.1.6_4PDA.apk" -Force

# Auto-generate OTA manifest releases/gemini-latest.json with real SHA-256 and exact APK byte size
$manifestXml = Get-Content (Join-Path $root "app\AndroidManifest.xml") -Raw
$vCode = if ($manifestXml -match 'android:versionCode="(\d+)"') { [int]$matches[1] } else { 39 }
$vName = if ($manifestXml -match 'android:versionName="([^"]+)"') { $matches[1] } else { "5.1.6-by-kaiser" }
$shortVer = ($vName -split '-')[0]
$apkBytes = (Get-Item $apkReleaseV516).Length
$apkSha256 = (Get-FileHash -Path $apkReleaseV516 -Algorithm SHA256).Hash.ToLowerInvariant()
$otaObj = [ordered]@{
    versionCode  = $vCode
    versionName  = $vName
    shortVersion = $shortVer
    apkUrl       = "https://kaistudio.ru/dl/Gemini_by_kaiser_v$shortVer.apk"
    apkSizeBytes = $apkBytes
    sha256       = $apkSha256
    releasedAt   = (Get-Date -Format "yyyy-MM-dd")
    changelog    = @(
        "Добавлен персональный ID поддержки (Support ID) во вкладке «Система» и в «Отчёте 4PDA» — скопируйте его в 1 тап и назовите при обращении, чтобы разработчик сразу видел тех. состояние устройства и быстрее чинил баги",
        "Расширенная диагностика VoiceInteraction, системных прав и уведомлений, ускоренная синхронизация после обновления и улучшения стабильности на OriginOS 6–7 и ColorOS 16–17"
    )
}
$otaJson = $otaObj | ConvertTo-Json -Depth 4
[System.IO.File]::WriteAllText((Join-Path $relDir "gemini-latest.json"), $otaJson, [System.Text.UTF8Encoding]::new($false))
Write-Host "OTA Manifest: v$shortVer (code=$vCode, size=$apkBytes, sha256=$apkSha256)"
Remove-Item -Recurse -Force $outDir

if (-not $SkipInstall) {
    Write-Host "6. Installing onto phone via ADB..."
    & $adb install -r $apkRelease
    if ($LASTEXITCODE -ne 0) { throw "adb install failed" }
}
Write-Host "BUILD COMPLETED SUCCESSFULLY!"
