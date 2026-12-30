param([switch]$SkipInstall, [switch]$LocalOnly, [switch]$Lite, [switch]$AllowDebugSign, [switch]$MiniScreen)
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$buildTools = "C:\Users\kaiser\AppData\Local\Android\Sdk\build-tools\35.0.0"
$androidJar = "C:\Users\kaiser\AppData\Local\Android\Sdk\platforms\android-34\android.jar"
$debugKeystore = "$env:USERPROFILE\.android\debug.keystore"
$adbExe = "C:\Users\kaiser\AppData\Local\Android\Sdk\platform-tools\adb.exe"
$adbCmd = "C:\vivo\adb_vivo.cmd"

$repoRoot = "C:\vivo\gemini-origin-os"

# Load permanent release signing config (never stored in git)
$releasePropsCandidates = @(
    "$env:USERPROFILE\.android\kaiassist_release.properties",
    "$repoRoot\server_kaistudio\PRIVATE_KEEP_SECRET\kaiassist_release.properties"
)
$releaseKs = $null
$releaseAlias = $null
$releaseStorePass = $null
$releaseKeyPass = $null
foreach ($propFile in $releasePropsCandidates) {
    if (Test-Path $propFile) {
        $props = @{}
        foreach ($line in (Get-Content -LiteralPath $propFile -Encoding UTF8)) {
            if ($line -match '^\s*([^#=]+?)\s*=\s*(.+?)\s*$') {
                $props[$matches[1]] = $matches[2]
            }
        }
        if ($props['storeFile'] -and (Test-Path $props['storeFile']) -and $props['storePassword'] -and $props['keyPassword']) {
            $releaseKs = $props['storeFile']
            $releaseAlias = $props['keyAlias']
            $releaseStorePass = $props['storePassword']
            $releaseKeyPass = $props['keyPassword']
            break
        }
    }
}
if (-not $releaseKs -and (-not $AllowDebugSign)) {
    throw "Release keystore config not found ($($releasePropsCandidates -join ' or ')). Refusing to sign release APK with debug.keystore (pass -AllowDebugSign for local dev only)."
}
$manifestPath = "$repoRoot\app\AndroidManifest.xml"
$manifestXml = Get-Content $manifestPath -Raw -Encoding UTF8
$vCode = if ($manifestXml -match 'android:versionCode="(\d+)"') { [int]$matches[1] } else { 50 }
$vName = if ($manifestXml -match 'android:versionName="([^"]+)"') { $matches[1] } else { "5.6.0-by-kaiser" }
$shortVer = ($vName -split '-')[0]
$flavorLabel = if ($Lite) { "KaiAssist Lite" } else { "KaiAssist" }
Write-Host "=== Building $flavorLabel v$shortVer (versionCode=$vCode) ==="

$outDir = "$repoRoot\build_temp"
if ($MiniScreen) {
    # Never publish an optional compatibility build to the regular OTA channels.
    $LocalOnly = $true
    $SkipInstall = $true
    $outDir = Join-Path "$repoRoot\build\miniscreen" ([Guid]::NewGuid().ToString("N"))
    if (Test-Path -LiteralPath $outDir) { throw 'Mini Screen staging directory already exists' }
}
if (Test-Path $outDir) { Remove-Item -Recurse -Force $outDir }
New-Item -ItemType Directory -Force -Path "$outDir\classes" | Out-Null
New-Item -ItemType Directory -Force -Path "$outDir\res" | Out-Null

$effectiveResDir = "$repoRoot\app\res"
$effectiveAssetsDir = "$repoRoot\app\assets"
$effectiveManifest = $manifestPath
if ($Lite) {
    Write-Host "0. Staging Lite resources, assets & manifest (stripping ONNX / AI Studio / Style Studio / Videos)..."
    $effectiveResDir = "$outDir\lite_res"
    $effectiveAssetsDir = "$outDir\lite_assets"
    Copy-Item -Recurse -Force "$repoRoot\app\res" $effectiveResDir
    Copy-Item -Recurse -Force "$repoRoot\app\assets" $effectiveAssetsDir

    # Some releases have different migration advice in Full and Lite.
    $liteNotes = "$repoRoot\app\lite-notes\$shortVer.xml"
    if (Test-Path -LiteralPath $liteNotes) {
        Copy-Item -LiteralPath $liteNotes -Destination "$effectiveResDir\values\release_notes.xml" -Force
    }
    # Remove heavy non-Lite packs, videos, icon-pack PNGs/WebPs, widgets
    if (Test-Path "$effectiveAssetsDir\packs") { Remove-Item -Recurse -Force "$effectiveAssetsDir\packs" }
    foreach ($rmGlob in @(
        "$effectiveResDir\font\manrope_*.ttf",
        "$effectiveResDir\font\jetbrains_mono_*.ttf",
        "$effectiveAssetsDir\gigaam_tokens.txt",
        "$effectiveAssetsDir\super-resolution-10.onnx",
        "$effectiveAssetsDir\model-notices.txt",
        "$effectiveAssetsDir\appfilter.xml",
        "$effectiveAssetsDir\aurora_index.txt",
        "$effectiveResDir\raw\kai_astrolabe_bg.mp4",
        "$effectiveResDir\raw\kai_space_bg.mp4",
        "$effectiveResDir\raw\clip_bpe_pack.bin",
        "$effectiveResDir\drawable-nodpi\bg_astrolabe_static.jpg",
        "$effectiveResDir\drawable-nodpi\bg_space_static.jpg",
        "$effectiveResDir\drawable-nodpi\anime_*.webp",
        "$effectiveResDir\drawable-nodpi\anime_*.png",
        "$effectiveResDir\drawable-nodpi\aurora_*.png",
        "$effectiveResDir\drawable-nodpi\aurora_*.webp",
        "$effectiveResDir\drawable-nodpi\lumi_*.png",
        "$effectiveResDir\drawable-nodpi\lumi_*.webp",
        "$effectiveResDir\drawable-nodpi\glyph_*.png",
        "$effectiveResDir\drawable-nodpi\glyph_*.webp",
        "$effectiveResDir\drawable\lumi_*.xml",
        "$effectiveResDir\layout\lumi_*.xml",
        "$effectiveResDir\xml\lumi_*.xml",
        "$effectiveResDir\xml\appfilter.xml",
        "$effectiveResDir\xml\drawable.xml"
    )) {
        Get-Item -Path $rmGlob -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
    }
    if ((Test-Path "$effectiveResDir\raw") -and (@(Get-ChildItem "$effectiveResDir\raw").Count -eq 0)) {
        Remove-Item -Recurse -Force "$effectiveResDir\raw"
    }

    # Update app_name -> KaiAssist Lite in RU and EN strings
    foreach ($strFile in @("$effectiveResDir\values\strings.xml", "$effectiveResDir\values-en\strings.xml")) {
        if (Test-Path $strFile) {
            $sTxt = Get-Content $strFile -Raw -Encoding UTF8
            $sTxt = $sTxt -replace '<string name="app_name">KaiAssist</string>', '<string name="app_name">KaiAssist Lite</string>'
            [System.IO.File]::WriteAllText($strFile, $sTxt, [System.Text.UTF8Encoding]::new($false))
        }
    }

    # Build clean Lite manifest without heavy non-Lite components
    $liteMan = $manifestXml
    $liteMan = [regex]::Replace($liteMan, '(?s)<activity\s+android:name="\.(AudioNotesActivity|PhotoDetailActivity)".*?</activity>', '')
    $liteMan = $liteMan -replace 'android:versionName="([^"]+)"', ('android:versionName="' + $shortVer + '-lite-by-kaiser"')
    $liteMan = [regex]::Replace($liteMan, '(?s)<activity\s+android:name="\.PersonalizationActivity".*?</activity>', '')
    $liteMan = [regex]::Replace($liteMan, '(?s)<activity\s+android:name="\.AiEraserActivity".*?</activity>', '')
    $liteMan = [regex]::Replace($liteMan, '(?s)<service\s+android:name="\.ModelDownloadService"[^>]*/>', '')
    $liteMan = [regex]::Replace($liteMan, '(?s)<service\s+android:name="\.WakeWordService"[^>]*/>', '')
    $liteMan = [regex]::Replace($liteMan, '(?s)<service\s+android:name="\.DnsToggleTileService".*?</service>', '')
    $liteMan = [regex]::Replace($liteMan, '(?s)<service\s+android:name="\.CaffeineTileService".*?</service>', '')
    $liteMan = [regex]::Replace($liteMan, '(?s)<receiver\s+android:name="\.GlassHome[^"]*".*?</receiver>', '')
    $effectiveManifest = "$outDir\AndroidManifest_lite.xml"
    [System.IO.File]::WriteAllText($effectiveManifest, $liteMan, [System.Text.UTF8Encoding]::new($false))
}

if ($MiniScreen) {
    if (!$Lite) {
        $effectiveResDir = "$outDir\mini_res"
        Copy-Item -Recurse -LiteralPath "$repoRoot\app\res" -Destination $effectiveResDir
    }
    & "$repoRoot\tools\prepare_miniscreen.ps1" -StagingDirectory $effectiveResDir
    $variantXml = [IO.File]::ReadAllText($effectiveManifest).Replace('-by-kaiser"', '-mini-by-kaiser"')
    if (!$variantXml.Contains('-mini-by-kaiser"')) { throw 'Missing Mini Screen version suffix' }
    $effectiveManifest = "$outDir\AndroidManifest_mini.xml"
    [IO.File]::WriteAllText($effectiveManifest, $variantXml, [Text.UTF8Encoding]::new($false))
    $shortVer += '-mini'
}

Write-Host "1. AAPT2 compile..."
& "$buildTools\aapt2.exe" compile --dir $effectiveResDir -o "$outDir\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "2. AAPT2 link..."
& "$buildTools\aapt2.exe" link -o "$outDir\unsigned.apk" -I $androidJar "$outDir\res.zip" `
    -A $effectiveAssetsDir `
    -0 mp4 `
    --manifest $effectiveManifest `
    --java "$outDir\gen" `
    --proguard "$outDir\aapt_rules.pro"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

# Windows aapt2.exe writes literal '\' into subdirectory asset ZIP names (e.g. assets/docs\GUIDE_RU.md),
# causing Android AssetManager.open("docs/GUIDE_RU.md") to throw FileNotFoundException.
# Normalize all ZIP entry paths to POSIX '/' while preserving STORED/DEFLATED compression & CRCs.
$fixZipJava = "$outDir\FixZipSlashes.java"
@'
import java.io.*;
import java.util.*;
import java.util.zip.*;
public class FixZipSlashes {
    public static void main(String[] a) throws Exception {
        File src = new File(a[0]), dst = new File(a[1]);
        int fixed = 0;
        try (ZipFile zf = new ZipFile(src); ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(dst))) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                if (name.indexOf('\\') >= 0) { name = name.replace('\\', '/'); fixed++; }
                ZipEntry ne = new ZipEntry(name);
                ne.setTime(e.getTime());
                ne.setMethod(e.getMethod());
                if (e.getMethod() == ZipEntry.STORED) {
                    ne.setSize(e.getSize());
                    ne.setCompressedSize(e.getSize());
                    ne.setCrc(e.getCrc());
                }
                zos.putNextEntry(ne);
                try (InputStream is = zf.getInputStream(e)) { is.transferTo(zos); }
                zos.closeEntry();
            }
        }
        System.out.println("2b. Normalized backslash ZIP asset paths: " + fixed);
    }
}
'@ | Set-Content -Path $fixZipJava -Encoding ASCII
& java.exe $fixZipJava "$outDir\unsigned.apk" "$outDir\unsigned_fixed.apk"
if ($LASTEXITCODE -ne 0) { throw "FixZipSlashes failed" }
Move-Item -Force "$outDir\unsigned_fixed.apk" "$outDir\unsigned.apk"

Write-Host "3. Javac..."
$shizukuJar = "$repoRoot\app\libs\shizuku.jar"
$hiddenApiJar = "$repoRoot\app\libs\hiddenapibypass.jar"
$onnxJar = "$repoRoot\app\libs\onnxruntime.jar"

if ($Lite) {
    $liteSrc = "$outDir\lite_src\com\kaiserdev\geminitrigger"
    New-Item -ItemType Directory -Force -Path $liteSrc | Out-Null
    @'
package com.kaiserdev.geminitrigger;
public final class BuildFlavor {
    public static final boolean IS_LITE = true;
    private BuildFlavor() {}
}
'@ | Set-Content -Path "$liteSrc\BuildFlavor.java" -Encoding ASCII
    @'
package com.kaiserdev.geminitrigger;
public final class AiModelManager {
    public interface DownloadCallback {
        void onProgress(long done, long total, int speedKb, String stage);
        void onComplete(boolean ok, String message);
    }
    public static boolean isSuiteReady(android.content.Context c) { return false; }
    public static boolean isUltraReady(android.content.Context c) { return false; }
    public static boolean isKwsReady(android.content.Context c) { return false; }
    public static long getMissingKwsBytes(android.content.Context c) { return 0L; }
    public static boolean isDownloading() { return false; }
    public static void cancelDownload() {}
    public static void addDownloadListener(DownloadCallback cb) {}
    public static void removeDownloadListener(DownloadCallback cb) {}
    public static void downloadKwsAsync(android.content.Context c, DownloadCallback cb) {}
    private AiModelManager() {}
}
'@ | Set-Content -Path "$liteSrc\AiModelManager.java" -Encoding ASCII
    @'
package com.kaiserdev.geminitrigger;
public final class CustomWakeWordEngine {
    public static final int SAMPLE_RATE = 16000;
    public static final int VAD_CHUNK_SAMPLES = 512;
    public static final class StreamTelemetry {
        public float vadProb, matchScore, firstHalfScore, secondHalfScore, threshold, bgBaseline;
        public boolean speechActive, triggered, ecoSkippedOnnx, speakerMediaBoosted;
        public long inferMs;
        public int onnxCallsPerSec, activeBatchMs;
    }
    public static java.io.File getTemplatesFile(android.content.Context c) { return new java.io.File(c.getFilesDir(), "wakeword_templates.bin"); }
    public static WakeWordMatcher.TemplateBundle loadSavedTemplates(android.content.Context c) { return null; }
    public boolean initialize(android.content.Context c) { return false; }
    public void resetStream() {}
    public void release() {}
    public static final class EnrollmentSample {
        public float[][] embeddings;
        public float[][] spectralContour;
    }
    public float runVadChunk(short[] p) { return 0f; }
    public EnrollmentSample extractEnrollmentSample(short[] p) { return null; }
    public float[][] extractEnrollmentTemplate(short[] p) { return null; }
}
'@ | Set-Content -Path "$liteSrc\CustomWakeWordEngine.java" -Encoding ASCII
    @'
package com.kaiserdev.geminitrigger;
public class WakeWordService {
    public static final int MODE_ZERO_DRAIN_WINDOW = 0;
    public static final int MODE_HYBRID_SMART = 0;
    public static final int MODE_SCREEN_ON_ONLY = 1;
    public static final int MODE_ALWAYS_24_7 = 2;
    public static final int MODE_SCREEN_ON = 0;
    public static final int MODE_CHARGING_BT = 1;
    public interface LiveListener { void onTelemetry(CustomWakeWordEngine.StreamTelemetry t, String s); }
    public static void setLiveListener(LiveListener l) {}
    public static void setStatusListener(Runnable r) {}
    public static int getLastMicLevelPct() { return 0; }
    public static void setEnrollmentAudioSessionId(int sid) {}
    public static void setEnrollmentPaused(android.content.Context c, boolean p) {}
    public static void onEnrollmentFinished(android.content.Context c, boolean ok) {}
    public static void waitForCaptureStopped(long ms) {}
    public static boolean isRunning() { return false; }
    public static boolean isActivelyListening() { return false; }
    static void pauseForAssistant() {}
    static boolean isLocalVoiceSession(int sessionId) { return false; }
    public static boolean shouldServiceRun(android.content.Context c) { return false; }
    public static boolean isDigitalSilence(short[] pcm, int count) { return true; }
    public static String getLastStatusText() { return "\u041d\u0435\u0434\u043e\u0441\u0442\u0443\u043f\u043d\u043e \u0432 Lite"; }
    public static int getTriggerCount() { return 0; }
    public static boolean hasPendingFalsePositiveSample() { return false; }
    public static boolean markLastTriggerAsFalsePositive(android.content.Context c) { return false; }
    public static void syncState(android.content.Context c) {}
    public static void stopServiceSafe(android.content.Context c) {}
    public static void onScreenStateChanged(boolean on) {}
    public static void onUserUnlocked() {}
    public static void onLauncherEntered() {}
    public static void onVoiceUiOpened() {}
    public static void onForegroundContextChanged() {}
}
'@ | Set-Content -Path "$liteSrc\WakeWordService.java" -Encoding ASCII
    @'
package com.kaiserdev.geminitrigger;
public class AiEraserActivity extends android.app.Activity {
    public static final String EXTRA_INITIAL_TOOL = "extra_initial_tool";
    public static final String TOOL_SMART = "smart";
    public static final String TOOL_PEOPLE = "people";
    public static final String TOOL_PRIVACY = "privacy";
    public static final String TOOL_SCENE = "scene";
}
'@ | Set-Content -Path "$liteSrc\AiEraserActivity.java" -Encoding ASCII
    @'
package com.kaiserdev.geminitrigger;
public class PersonalizationActivity extends android.app.Activity {
    public static final String EXTRA_PAGE = "extra_page";
    public static final String EXTRA_ANIME_PACK = "extra_anime_pack";
    public static final int WALLPAPER = 0;
    public static final int ICONS = 1;
    public static final int LAYOUT = 2;
    public static final int FONTS = 3;
}
'@ | Set-Content -Path "$liteSrc\PersonalizationActivity.java" -Encoding ASCII
    @'
package com.kaiserdev.geminitrigger;
enum IconPack {
    ;
    android.net.Uri uri() { return android.net.Uri.EMPTY; }
    java.io.File local(android.content.Context c) { return null; }
}
'@ | Set-Content -Path "$liteSrc\IconPack.java" -Encoding ASCII
    @'
package com.kaiserdev.geminitrigger;
final class AnimeChibiPack {
    static java.io.File resolveInstallUri(android.content.Context c, android.net.Uri u) { return null; }
    private AnimeChibiPack() {}
}
'@ | Set-Content -Path "$liteSrc\AnimeChibiPack.java" -Encoding ASCII

    @'
package com.kaiserdev.geminitrigger;
import android.content.Context;
public final class LocalCrashLog {
    public static void installCrashHandler(Context c) {}
    public static String getLastCrashSummaryForReport(Context c) { return ""; }
}
'@ | Set-Content -Path "$liteSrc\LocalCrashLog.java" -Encoding ASCII

    $liteExclude = @(
        'LocalCrashLog.java', 'AudioNotesActivity.java', 'AudioDecoder.java', 'RussianSpeech.java', 'PhotoDetailActivity.java',
        'BuildFlavor.java',
        'AiDiffusionUltraEngine.java', 'AiEraserActivity.java', 'AiEraserCanvasView.java',
        'AiEraserEngine.java', 'AiModelManager.java', 'AiPromptPresets.java',
        'AiSmartSegmenter.java', 'ClipBpeTokenizer.java', 'ModelDownloadService.java',
        'OnnxUnetCompatPatcher.java',
        'PersonalizationActivity.java', 'StudioArt.java', 'StudioIcon.java',
        'StudioMedia.java', 'StudioPreview.java', 'StudioStyle.java',
        'AnimeChibiPack.java', 'ExternalIconPack.java', 'IconPack.java',
        'IconRecipe.java', 'GlassHome.java', 'HomeGrid.java',
        'CustomWakeWordEngine.java', 'WakeWordService.java'
    )
    $repoJava = @(Get-ChildItem -Path "$repoRoot\app\src" -Recurse -Filter "*.java" | Where-Object { $liteExclude -notcontains $_.Name } | Select-Object -ExpandProperty FullName)
    $genJava = @(Get-ChildItem -Path "$outDir\gen", "$outDir\lite_src" -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName)
    $javaSources = @($repoJava + $genJava)
    $cp = "$androidJar;$shizukuJar;$hiddenApiJar"
    $r8Inputs = @("$outDir\app_classes.jar", $shizukuJar, $hiddenApiJar)
} else {
    $javaSources = @(Get-ChildItem -Path "$repoRoot\app\src", "$outDir\gen" -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName)
    $cp = "$androidJar;$shizukuJar;$hiddenApiJar;$onnxJar"
    $r8Inputs = @("$outDir\app_classes.jar", $shizukuJar, $hiddenApiJar, $onnxJar)
}

$apkSigJar = "$repoRoot\app\libs\apksig-8.7.2.jar"
$cp += ";$apkSigJar"
$r8Inputs += $apkSigJar
javac.exe -source 11 -target 11 -encoding UTF-8 -cp $cp -d "$outDir\classes" $javaSources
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
    @r8Inputs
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
    @r8Inputs
if ($LASTEXITCODE -ne 0) { throw "D8 debug DEX failed" }

Copy-Item "$outDir\unsigned.apk" "$outDir\unsigned_debug.apk" -Force
jar.exe uf "$outDir\unsigned.apk" -C "$outDir" classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar add classes.dex failed" }
jar.exe uf "$outDir\unsigned_debug.apk" -C "$dbgOut" classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar add debug classes.dex failed" }

if (-not $Lite) {
    Write-Host "5. Packaging release & debug APKs (with ARM64 ONNX Runtime native libs)..."
    $nativeStage = "$outDir\native_stage\lib\arm64-v8a"
    New-Item -ItemType Directory -Force -Path $nativeStage | Out-Null
    Copy-Item "$repoRoot\app\jniLibs\arm64-v8a\*.so" $nativeStage -Force
    jar.exe uf "$outDir\unsigned.apk" -C "$outDir\native_stage" lib
    if ($LASTEXITCODE -ne 0) { throw "jar add native libs failed" }
    jar.exe uf "$outDir\unsigned_debug.apk" -C "$outDir\native_stage" lib
    if ($LASTEXITCODE -ne 0) { throw "jar add debug native libs failed" }
} else {
    Write-Host "5. Packaging ultra-light KaiAssist Lite APKs (zero native ONNX libs)..."
}

& "$buildTools\zipalign.exe" -f -p 4 "$outDir\unsigned.apk" "$outDir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign release failed" }
& "$buildTools\zipalign.exe" -f -p 4 "$outDir\unsigned_debug.apk" "$outDir\aligned_debug.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign debug failed" }

New-Item -ItemType Directory -Force -Path "$repoRoot\releases" | Out-Null
New-Item -ItemType Directory -Force -Path "$repoRoot\server_kaistudio\dl" | Out-Null
New-Item -ItemType Directory -Force -Path "$repoRoot\installer" | Out-Null

if ($Lite) {
    $apkRelease = "$repoRoot\releases\KaiAssist_Lite_v$shortVer.apk"
    $apkDebug   = "$repoRoot\releases\KaiAssist_Lite_v${shortVer}_debug.apk"
    $apkLatest  = "$repoRoot\releases\KaiAssist_Lite_latest.apk"
} else {
    $apkRelease = "$repoRoot\releases\Gemini_by_kaiser_v$shortVer.apk"
    $apkDebug   = "$repoRoot\releases\Gemini_by_kaiser_v${shortVer}_debug.apk"
    $apkLatest  = "$repoRoot\releases\Gemini_by_kaiser_latest.apk"
}

if ($releaseKs) {
    $signArgs = @(
        "sign",
        "--v1-signing-enabled", "true",
        "--v2-signing-enabled", "true",
        "--v3-signing-enabled", "true",
        "--v4-signing-enabled", "false",
        "--ks", $releaseKs,
        "--ks-pass", "pass:$releaseStorePass",
        "--key-pass", "pass:$releaseKeyPass"
    )
    if ($releaseAlias) { $signArgs += @("--ks-key-alias", $releaseAlias) }
    & "$buildTools\apksigner.bat" @signArgs --out $apkRelease "$outDir\aligned.apk"
    if ($LASTEXITCODE -ne 0) { throw "apksigner release failed" }
    $certInfo = & "$buildTools\apksigner.bat" verify --print-certs $apkRelease
    if ($LASTEXITCODE -ne 0) { throw "apksigner verify release failed" }
    if (($certInfo -join "`n") -match 'CN=Android Debug') { throw "Release APK unexpectedly signed with Android Debug key!" }
    Write-Host "Signed release APK with permanent release keystore: $(($certInfo | Where-Object { $_ -like 'Signer #1 certificate DN:*' }) -join '; ')"
} else {
    Write-Warning "Signing release APK with debug.keystore (-AllowDebugSign was specified)!"
    & "$buildTools\apksigner.bat" sign --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false --ks $debugKeystore --ks-pass pass:android --key-pass pass:android --out $apkRelease "$outDir\aligned.apk"
    if ($LASTEXITCODE -ne 0) { throw "apksigner release (debug key) failed" }
}
& "$buildTools\apksigner.bat" sign --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false --ks $debugKeystore --ks-pass pass:android --key-pass pass:android --out $apkDebug "$outDir\aligned_debug.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner debug failed" }

if ($LocalOnly) {
    $localDst = if ($Lite) { "C:\vivo\KaiAssist_Lite_v$shortVer-test.apk" } else { "C:\vivo\KaiAssist_v$shortVer-test.apk" }
    Copy-Item $apkRelease $localDst -Force
    if (Test-Path "$outDir\mapping.txt") {
        $mapDst = if ($Lite) { "$repoRoot\releases\mapping_lite_v$shortVer-test.txt" } else { "$repoRoot\releases\mapping_v$shortVer-test.txt" }
        Copy-Item "$outDir\mapping.txt" $mapDst -Force
    }
    $apkBytes = (Get-Item $apkRelease).Length
    $apkMb = [math]::Round($apkBytes / 1MB, 2)
    Write-Host "Local test build complete ($flavorLabel v$shortVer, $apkMb MB / $apkBytes bytes). OTA files unchanged."
} else {
Copy-Item $apkRelease $apkLatest -Force
if ($Lite) {
    Copy-Item $apkRelease "$repoRoot\server_kaistudio\dl\KaiAssist_Lite_v$shortVer.apk" -Force
    Copy-Item $apkRelease "C:\vivo\KaiAssist_Lite_v${shortVer}_4PDA.apk" -Force
} else {
    Copy-Item $apkRelease "$repoRoot\server_kaistudio\dl\Gemini_by_kaiser_v$shortVer.apk" -Force
    Copy-Item $apkRelease "$repoRoot\installer\Gemini_by_kaiser_latest.apk" -Force
    Copy-Item $apkRelease "C:\vivo\KaiAssist_v${shortVer}_4PDA.apk" -Force
}
if (Test-Path "$outDir\mapping.txt") {
    $mapDst = if ($Lite) { "$repoRoot\releases\mapping_lite_v$shortVer.txt" } else { "$repoRoot\releases\mapping_v$shortVer.txt" }
    Copy-Item "$outDir\mapping.txt" $mapDst -Force
    Write-Host "Saved local R8 mapping: $mapDst"
}

# Auto-generate OTA manifest with real SHA-256 and exact APK byte size
$apkBytes = (Get-Item $apkRelease).Length
$apkMb = [math]::Round($apkBytes / 1MB, 2)
$apkSha256 = (Get-FileHash -Path $apkRelease -Algorithm SHA256).Hash.ToLowerInvariant()
$releaseNotes = [xml](Get-Content -LiteralPath "$effectiveResDir\values\release_notes.xml" -Raw -Encoding UTF8)
# Send only this release's entries, even if an archive is appended to the resource.
$noteCount = [int]$releaseNotes.SelectSingleNode("/resources/integer[@name='current_release_items']").InnerText
$noteItems = $releaseNotes.SelectNodes("/resources/string-array[@name='release_notes']/item")
if ($noteCount -lt 1 -or $noteCount -gt $noteItems.Count) { throw "Invalid current_release_items" }
$currentNotes = @(for ($n = 0; $n -lt $noteCount; $n++) {
    $text = $noteItems[$n].InnerText.Trim()
    if (!$text) { throw "Empty current release note" }
    $text
})
$studioNews = Get-Content -LiteralPath "$repoRoot\app\assets\studio-news.json" -Raw -Encoding UTF8 | ConvertFrom-Json
$otaFileName = if ($Lite) { "gemini-lite-latest.json" } else { "gemini-latest.json" }
$otaApkFileName = if ($Lite) { "KaiAssist_Lite_v$shortVer.apk" } else { "Gemini_by_kaiser_v$shortVer.apk" }
$vpsBase = "https://kaiassist.212-22-82-94.sslip.io/dl"
$ghUrl = "https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v$shortVer/$otaApkFileName"
$otaVName = if ($Lite) { "$shortVer-lite-by-kaiser" } else { $vName }

# 1. Primary manifest (Moscow VPS + GitHub Releases fallback — zero kaistudio.ru dependency)
$otaObj = [ordered]@{
    versionCode    = $vCode
    versionName    = $otaVName
    shortVersion   = $shortVer
    apkUrl         = "$vpsBase/$otaApkFileName"
    apkFallbackUrl = $ghUrl
    apkSizeBytes   = $apkBytes
    sha256         = $apkSha256
    releasedAt     = (Get-Date -Format "yyyy-MM-dd")
    studioNews     = $studioNews
    changelog      = $currentNotes
}
$otaJson = $otaObj | ConvertTo-Json -Depth 8
[System.IO.File]::WriteAllText("$repoRoot\releases\$otaFileName", $otaJson, [System.Text.UTF8Encoding]::new($false))

# 2. Transitional legacy manifest for kaistudio.ru (lets <=6.12.10 clients upgrade into 6.12.11+)
$legacyObj = [ordered]@{
    versionCode    = $vCode
    versionName    = $otaVName
    shortVersion   = $shortVer
    apkUrl         = "https://kaistudio.ru/dl/$otaApkFileName"
    apkFallbackUrl = "$vpsBase/$otaApkFileName"
    apkSizeBytes   = $apkBytes
    sha256         = $apkSha256
    releasedAt     = (Get-Date -Format "yyyy-MM-dd")
    studioNews     = $studioNews
    changelog      = $currentNotes
}
$legacyJson = $legacyObj | ConvertTo-Json -Depth 8
[System.IO.File]::WriteAllText("$repoRoot\server_kaistudio\dl\$otaFileName", $legacyJson, [System.Text.UTF8Encoding]::new($false))
Write-Host "OTA Manifest ($otaFileName): $flavorLabel v$shortVer (code=$vCode, size=$apkMb MB / $apkBytes bytes, sha256=$apkSha256)"
}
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
