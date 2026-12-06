param([switch]$SkipInstall)
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$buildTools = "C:\Users\kaiser\AppData\Local\Android\Sdk\build-tools\35.0.0"
$androidJar = "C:\Users\kaiser\AppData\Local\Android\Sdk\platforms\android-34\android.jar"
$keystore = "$env:USERPROFILE\.android\debug.keystore"
$adb = "c:\vivo\adb_vivo.cmd"

$outDir = "C:\vivo\gemini-origin-os\build_temp"
if (Test-Path $outDir) { Remove-Item -Recurse -Force $outDir }
New-Item -ItemType Directory -Force -Path "$outDir\classes" | Out-Null
New-Item -ItemType Directory -Force -Path "$outDir\res" | Out-Null

Write-Host "1. AAPT2 compile..."
& "$buildTools\aapt2.exe" compile --dir "C:\vivo\gemini-origin-os\app\res" -o "$outDir\res.zip"

Write-Host "2. AAPT2 link..."
& "$buildTools\aapt2.exe" link -o "$outDir\unsigned.apk" -I $androidJar "$outDir\res.zip" `
    -0 mp4 `
    --manifest "C:\vivo\gemini-origin-os\app\AndroidManifest.xml" `
    --java "$outDir\gen" `
    --proguard "$outDir\aapt_rules.pro"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "3. Javac..."
$shizukuJar = "C:\vivo\gemini-origin-os\app\libs\shizuku.jar"
$hiddenApiJar = "C:\vivo\gemini-origin-os\app\libs\hiddenapibypass.jar"
$javaSources = @(Get-ChildItem -Path "C:\vivo\gemini-origin-os\app\src", "$outDir\gen" -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName)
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
    --pg-conf "C:\vivo\gemini-origin-os\app\proguard-rules.pro" `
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

$apkRelease = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.2.apk"
$apkReleaseV330 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.3.0.apk"
$apkReleaseV331 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.3.1.apk"
$apkReleaseV332 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.3.2.apk"
$apkReleaseV340 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.4.0.apk"
$apkReleaseV350 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.5.0.apk"
$apkReleaseV351 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.5.1.apk"
$apkReleaseV360 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.6.0.apk"
$apkReleaseV361 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.6.1.apk"
$apkReleaseV362 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.6.2.apk"
$apkReleaseV370 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.7.0.apk"
$apkReleaseV380 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.8.0.apk"
$apkReleaseV381 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.8.1.apk"
$apkReleaseV382 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.8.2.apk"
$apkReleaseV390 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.9.0.apk"
$apkReleaseV391 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.9.1.apk"
$apkReleaseV392 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v3.9.2.apk"
$apkReleaseV400 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v4.0.0.apk"
$apkReleaseV500 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v5.0.0.apk"
$apkReleaseV510 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v5.1.0.apk"
$apkReleaseV511 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v5.1.1.apk"
$apkReleaseV512 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v5.1.2.apk"
$apkReleaseV513 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v5.1.3.apk"
$apkReleaseV514 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v5.1.4.apk"
$apkReleaseV515 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v5.1.5.apk"
$apkDebugV515 = "C:\vivo\gemini-origin-os\releases\Gemini_by_kaiser_v5.1.5_debug.apk"
& "$buildTools\apksigner.bat" sign --v2-signing-enabled true --v3-signing-enabled true --ks $keystore --ks-pass pass:android --key-pass pass:android --out $apkRelease "$outDir\aligned.apk"
& "$buildTools\apksigner.bat" sign --v2-signing-enabled true --v3-signing-enabled true --ks $keystore --ks-pass pass:android --key-pass pass:android --out $apkDebugV515 "$outDir\aligned_debug.apk"
Copy-Item $apkRelease $apkReleaseV330 -Force
Copy-Item $apkRelease $apkReleaseV331 -Force
Copy-Item $apkRelease $apkReleaseV332 -Force
Copy-Item $apkRelease $apkReleaseV340 -Force
Copy-Item $apkRelease $apkReleaseV350 -Force
Copy-Item $apkRelease $apkReleaseV351 -Force
Copy-Item $apkRelease $apkReleaseV360 -Force
Copy-Item $apkRelease $apkReleaseV361 -Force
Copy-Item $apkRelease $apkReleaseV362 -Force
Copy-Item $apkRelease $apkReleaseV370 -Force
Copy-Item $apkRelease $apkReleaseV380 -Force
Copy-Item $apkRelease $apkReleaseV381 -Force
Copy-Item $apkRelease $apkReleaseV382 -Force
Copy-Item $apkRelease $apkReleaseV390 -Force
Copy-Item $apkRelease $apkReleaseV391 -Force
Copy-Item $apkRelease $apkReleaseV392 -Force
Copy-Item $apkRelease $apkReleaseV400 -Force
Copy-Item $apkRelease $apkReleaseV500 -Force
Copy-Item $apkRelease $apkReleaseV510 -Force
Copy-Item $apkRelease $apkReleaseV511 -Force
Copy-Item $apkRelease $apkReleaseV512 -Force
Copy-Item $apkRelease $apkReleaseV513 -Force
Copy-Item $apkRelease $apkReleaseV514 -Force
Copy-Item $apkRelease $apkReleaseV515 -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v3.2.apk" -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v3.9.2.apk" -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v4.0.0.apk" -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v5.0.0.apk" -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v5.1.0.apk" -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v5.1.1.apk" -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v5.1.2.apk" -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v5.1.3.apk" -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v5.1.4.apk" -Force
Copy-Item $apkRelease "C:\vivo\gemini-origin-os\installer\Gemini_by_kaiser_v5.1.5.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.2_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.3.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.3.1_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.3.2_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.4.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.5.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.5.1_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.6.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.6.1_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.6.2_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.7.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.8.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.8.1_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.8.2_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.9.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.9.1_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v3.9.2_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v4.0.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v5.0.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v5.1.0_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v5.1.1_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v5.1.2_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v5.1.3_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v5.1.4_4PDA.apk" -Force
Copy-Item $apkRelease "C:\vivo\Gemini_by_kaiser_v5.1.5_4PDA.apk" -Force

# Auto-generate OTA manifest releases/gemini-latest.json with real SHA-256 and exact APK byte size
$manifestXml = Get-Content "C:\vivo\gemini-origin-os\app\AndroidManifest.xml" -Raw
$vCode = if ($manifestXml -match 'android:versionCode="(\d+)"') { [int]$matches[1] } else { 38 }
$vName = if ($manifestXml -match 'android:versionName="([^"]+)"') { $matches[1] } else { "5.1.5-by-kaiser" }
$shortVer = ($vName -split '-')[0]
$apkBytes = (Get-Item $apkReleaseV515).Length
$apkSha256 = (Get-FileHash -Path $apkReleaseV515 -Algorithm SHA256).Hash.ToLowerInvariant()
$otaObj = [ordered]@{
    versionCode  = $vCode
    versionName  = $vName
    shortVersion = $shortVer
    apkUrl       = "https://kaistudio.ru/dl/Gemini_by_kaiser_v$shortVer.apk"
    apkSizeBytes = $apkBytes
    sha256       = $apkSha256
    releasedAt   = (Get-Date -Format "yyyy-MM-dd")
    changelog    = @(
        "Найдена и устранена настоящая причина задержки Gemini по удержанию питания на OriginOS: при открытии Vivo Copilot система замораживала процессы Google (cgroup freeze) на ~1,4 с. Теперь приложение мгновенно размораживает Google без Root перед вызовом, а Gemini открывается сразу (проверено на Vivo с OriginOS 7: ~420 мс от нажатия вместо ~1900 мс)",
        "Gemini запускается после закрытия Copilot через короткую паузу и с проверкой активного окна, чтобы вызовы не перекрывались; в «Отчёт 4PDA» добавлена диагностика этого запуска"
    )
}
$otaJson = $otaObj | ConvertTo-Json -Depth 4
[System.IO.File]::WriteAllText("C:\vivo\gemini-origin-os\releases\gemini-latest.json", $otaJson, [System.Text.UTF8Encoding]::new($false))
Write-Host "OTA Manifest: v$shortVer (code=$vCode, size=$apkBytes, sha256=$apkSha256)"
Remove-Item -Recurse -Force $outDir

if (-not $SkipInstall) {
    Write-Host "6. Installing onto phone via ADB..."
    & $adb install -r $apkRelease
    if ($LASTEXITCODE -ne 0) { throw "adb install failed" }
}
Write-Host "BUILD COMPLETED SUCCESSFULLY!"
