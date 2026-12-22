# Run from the repository root. Pack releases use a content-addressed URL,
# and the client pins that build's exact size and SHA-256.
param([switch]$Lumi)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot\..\..").Path
$tools = "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0"
$api = "$env:LOCALAPPDATA\Android\Sdk\platforms\android-34\android.jar"
$brand = if ($Lumi) { 'Lumi160' } else { 'Aurora160' }
$out = "$root\build\"+$brand.ToLowerInvariant()
$family = if ($Lumi) { "$PSScriptRoot\lumi" } else { $PSScriptRoot }
$flag = "-Dkai.lumi=$($Lumi.IsPresent)"
$shader = if ($Lumi) { "$family\lumi.comp" } else { "$family\aurora.comp" }
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
function Assert-AuroraBuild { if ($LASTEXITCODE -ne 0) {throw "Aurora build failed with $LASTEXITCODE"} }
Push-Location $root
try {
    java.exe '-Djava.awt.headless=true' $flag tools\Aurora.java
    Assert-AuroraBuild
$ndk=Join-Path $env:LOCALAPPDATA 'Android\Sdk\ndk\28.2.13676358'
$vcvars='C:\Program Files (x86)\Microsoft Visual Studio\2022\BuildTools\VC\Auxiliary\Build\vcvars64.bat'
$headers=Join-Path $ndk 'toolchains\llvm\prebuilt\windows-x86_64\sysroot\usr\include'
$include="$out\include"
New-Item -ItemType Directory -Force -Path $include | Out-Null
foreach ($dir in 'vulkan','vk_video') {
    if (Test-Path -LiteralPath "$headers\$dir") {
        Copy-Item -LiteralPath "$headers\$dir" -Destination $include -Recurse -Force
    }
}
& "$ndk\shader-tools\windows-x86_64\glslc.exe" -O $shader -o "$out\aurora.spv"
Assert-AuroraBuild
Push-Location $out
try {
    & cmd.exe /d /c ('call "'+$vcvars+'" >nul && cl.exe /nologo /O2 /EHsc /std:c++17 /Iinclude "'+$PSScriptRoot+'\Bake.cpp" /Fe:Bake.exe')
    Assert-AuroraBuild
    & "$out\Bake.exe"
    Assert-AuroraBuild
} finally { Pop-Location }
java.exe '-Djava.awt.headless=true' $flag tools\aurora160\Encode.java
Assert-AuroraBuild
    & "$tools\aapt2.exe" compile --dir "$out\res" -o "$out\res.zip"
    Assert-AuroraBuild
    & "$tools\aapt2.exe" link -I $api --manifest "$family\AndroidManifest.xml" -A "$out\assets" -o "$out\unsigned.apk" "$out\res.zip"
    Assert-AuroraBuild
    javac.exe -encoding UTF-8 -source 11 -target 11 -cp $api -d "$out\classes" "$PSScriptRoot\OpenPack.java"
    Assert-AuroraBuild
    & java.exe -cp "$tools\lib\d8.jar" com.android.tools.r8.D8 --min-api 30 --lib $api --output $out "$out\classes\ru\kaistudio\aurora\OpenPack.class"
    Assert-AuroraBuild
    jar.exe uf "$out\unsigned.apk" -C $out classes.dex
    Assert-AuroraBuild
    & "$tools\zipalign.exe" -f -p 4 "$out\unsigned.apk" "$out\aligned.apk"
    Assert-AuroraBuild
    & "$tools\apksigner.bat" sign --ks "$env:USERPROFILE\.android\debug.keystore" --ks-pass pass:android --key-pass pass:android --v2-signing-enabled true --v3-signing-enabled true --out "$out\pack.apk" "$out\aligned.apk"
    Assert-AuroraBuild
    & "$tools\apksigner.bat" verify "$out\pack.apk"
    Assert-AuroraBuild
    $digest=(Get-FileHash "$out\pack.apk" -Algorithm SHA256).Hash.ToLowerInvariant()
    [xml]$manifest=Get-Content -LiteralPath "$family\AndroidManifest.xml" -Raw
    $code=$manifest.manifest.GetAttribute("versionCode","http://schemas.android.com/apk/res/android")
    if ($code -notmatch '^[1-9][0-9]*$') { throw 'Missing versionCode' }
    $name="$brand-v$code-"+$digest.Substring(0,12)+".apk"
    Copy-Item -LiteralPath "$out\pack.apk" -Destination "$root\server_kaistudio\dl\$name" -Force
    [PSCustomObject]@{name=$name;sha256=$digest;size=(Get-Item "$out\pack.apk").Length} | ConvertTo-Json
} finally {
    Pop-Location
}
