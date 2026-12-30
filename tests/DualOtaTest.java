package com.kaiserdev.geminitrigger;

import java.util.List;

public final class DualOtaTest {
    private static int checks;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    public static void main(String[] args) {
        // 1. Manifest order: kaistudio.ru primary, GitHub raw fallback.
        String[] fullManifests = AppUpdateManager.manifestUrls(false);
        check(fullManifests.length == 2, "two full manifests");
        check("https://kaistudio.ru/dl/gemini-latest.json".equals(fullManifests[0]), "full primary kaistudio");
        check("https://raw.githubusercontent.com/kaiser10669-svg/gemini-origin-os/main/releases/gemini-latest.json"
                .equals(fullManifests[1]), "full fallback github raw");

        String[] liteManifests = AppUpdateManager.manifestUrls(true);
        check(liteManifests.length == 2, "two lite manifests");
        check("https://kaistudio.ru/dl/gemini-lite-latest.json".equals(liteManifests[0]), "lite primary kaistudio");
        check("https://raw.githubusercontent.com/kaiser10669-svg/gemini-origin-os/main/releases/gemini-lite-latest.json"
                .equals(liteManifests[1]), "lite fallback github raw");

        // 2. Strict APK URL whitelist.
        check(AppUpdateManager.isAllowedApkUrl("https://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.10.apk"), "allow kaistudio apk");
        check(AppUpdateManager.isAllowedApkUrl(
                "https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.12.10/Gemini_by_kaiser_v6.12.10.apk"),
                "allow github release apk");
        check(!AppUpdateManager.isAllowedApkUrl("http://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.10.apk"), "reject http");
        check(!AppUpdateManager.isAllowedApkUrl("https://kaistudio.ru.evil.com/dl/a.apk"), "reject lookalike domain");
        check(!AppUpdateManager.isAllowedApkUrl("https://github.com/attacker/repo/releases/download/v1/a.apk"), "reject foreign repo");
        check(!AppUpdateManager.isAllowedApkUrl("https://kaistudio.ru/dl/../secret.apk"), "reject path traversal");
        check(!AppUpdateManager.isAllowedApkUrl("https://kaistudio.ru/dl/app.apk?x=1"), "reject query smuggling");
        check(!AppUpdateManager.isAllowedApkUrl("https://kaistudio.ru/dl/script.bat"), "reject non-apk");

        // 3. Strict HTTPS redirect pinning for GitHub 302 -> *.githubusercontent.com.
        check(AppUpdateManager.isAllowedRedirectUrl("https://kaistudio.ru/dl/a.apk"), "redirect kaistudio");
        check(AppUpdateManager.isAllowedRedirectUrl("https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v1/a.apk"), "redirect github");
        check(AppUpdateManager.isAllowedRedirectUrl("https://objects.githubusercontent.com/github-production-release-asset/123?sig=abc"), "redirect objects.githubusercontent");
        check(AppUpdateManager.isAllowedRedirectUrl("https://release-assets.githubusercontent.com/asset/123"), "redirect release-assets");
        check(!AppUpdateManager.isAllowedRedirectUrl("http://objects.githubusercontent.com/123"), "reject http downgrade");
        check(!AppUpdateManager.isAllowedRedirectUrl("https://evil.example.com/a.apk"), "reject untrusted redirect host");
        check(!AppUpdateManager.isAllowedRedirectUrl("https://evilgithubusercontent.com/a.apk"), "reject suffix spoof");

        // 4. Canonical GitHub fallback derivation.
        String derivedFull = AppUpdateManager.deriveGithubFallbackApkUrl(
                "https://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.10.apk", "6.12.10");
        check("https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.12.10/Gemini_by_kaiser_v6.12.10.apk"
                .equals(derivedFull), "derive full github url");
        String derivedLite = AppUpdateManager.deriveGithubFallbackApkUrl(
                "https://kaistudio.ru/dl/KaiAssist_Lite_v6.12.10.apk", "v6.12.10");
        check("https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.12.10/KaiAssist_Lite_v6.12.10.apk"
                .equals(derivedLite), "derive lite github url without double v");
        check(AppUpdateManager.deriveGithubFallbackApkUrl("https://kaistudio.ru/dl/a.apk", "../bad").isEmpty(), "reject bad version");

        // 5. Resolution order: GitHub Releases preferred first (domain-safe), kaistudio.ru automatic fallback.
        List<String> transitional = AppUpdateManager.resolveApkDownloadUrls(
                "https://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.10.apk",
                "https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.12.10/Gemini_by_kaiser_v6.12.10.apk",
                "6.12.10");
        check(transitional.size() == 2, "deduplicated pair");
        check(transitional.get(0).startsWith("https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/"),
                "github preferred first for apk binary");
        check(transitional.get(1).startsWith("https://kaistudio.ru/dl/"),
                "kaistudio kept as fallback");

        // Also works when manifest only contains kaistudio apkUrl (auto-derives GitHub mirror first!).
        List<String> legacyManifest = AppUpdateManager.resolveApkDownloadUrls(
                "https://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.9.apk", "", "6.12.9");
        check(legacyManifest.size() == 2, "auto-derived github + kaistudio");
        check(legacyManifest.get(0).endsWith("/v6.12.9/Gemini_by_kaiser_v6.12.9.apk"), "auto-derived github first");
        check(legacyManifest.get(1).equals("https://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.9.apk"), "kaistudio second");

        // Also works once kaistudio APKs are fully retired (GitHub-only manifest).
        List<String> githubOnly = AppUpdateManager.resolveApkDownloadUrls(
                "https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.13.0/Gemini_by_kaiser_v6.13.0.apk",
                "", "6.13.0");
        check(githubOnly.size() == 1 && githubOnly.get(0).startsWith("https://github.com/"), "github-only manifest works");

        // Rejects untrusted URLs completely.
        check(AppUpdateManager.resolveApkDownloadUrls("https://evil.com/a.apk", "http://kaistudio.ru/dl/a.apk", "6.13.0").isEmpty(),
                "untrusted urls rejected");

        System.out.println("PASS " + checks + " dual OTA checks");
    }
}
