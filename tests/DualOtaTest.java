package com.kaiserdev.geminitrigger;

import java.util.List;

public final class DualOtaTest {
    private static int checks;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    public static void main(String[] args) {
        final String vpsBase = "https://kaiassist.212-22-82-94.sslip.io/dl/";

        // 1. Manifest order: Moscow VPS primary -> GitHub raw fallback -> legacy kaistudio.ru last.
        String[] fullManifests = AppUpdateManager.manifestUrls(false);
        check(fullManifests.length == 3, "three full manifests");
        check((vpsBase + "gemini-latest.json").equals(fullManifests[0]), "full primary vps");
        check("https://raw.githubusercontent.com/kaiser10669-svg/gemini-origin-os/main/releases/gemini-latest.json"
                .equals(fullManifests[1]), "full fallback github raw");
        check("https://kaistudio.ru/dl/gemini-latest.json".equals(fullManifests[2]), "full legacy kaistudio");

        String[] liteManifests = AppUpdateManager.manifestUrls(true);
        check(liteManifests.length == 3, "three lite manifests");
        check((vpsBase + "gemini-lite-latest.json").equals(liteManifests[0]), "lite primary vps");
        check("https://raw.githubusercontent.com/kaiser10669-svg/gemini-origin-os/main/releases/gemini-lite-latest.json"
                .equals(liteManifests[1]), "lite fallback github raw");
        check("https://kaistudio.ru/dl/gemini-lite-latest.json".equals(liteManifests[2]), "lite legacy kaistudio");

        // 2. Strict APK URL whitelist.
        check(AppUpdateManager.isAllowedApkUrl(vpsBase + "Gemini_by_kaiser_v6.12.11.apk"), "allow vps apk");
        check(AppUpdateManager.isAllowedApkUrl(
                "https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.12.11/Gemini_by_kaiser_v6.12.11.apk"),
                "allow github release apk");
        check(AppUpdateManager.isAllowedApkUrl("https://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.11.apk"), "allow legacy kaistudio apk");
        check(!AppUpdateManager.isAllowedApkUrl("http://kaiassist.212-22-82-94.sslip.io/dl/a.apk"), "reject http vps");
        check(!AppUpdateManager.isAllowedApkUrl("https://evil.212-22-82-94.sslip.io/dl/a.apk"), "reject foreign subdomain");
        check(!AppUpdateManager.isAllowedApkUrl("https://kaistudio.ru.evil.com/dl/a.apk"), "reject lookalike domain");
        check(!AppUpdateManager.isAllowedApkUrl("https://github.com/attacker/repo/releases/download/v1/a.apk"), "reject foreign repo");
        check(!AppUpdateManager.isAllowedApkUrl(vpsBase + "../secret.apk"), "reject path traversal");
        check(!AppUpdateManager.isAllowedApkUrl(vpsBase + "app.apk?x=1"), "reject query smuggling");
        check(!AppUpdateManager.isAllowedApkUrl(vpsBase + "script.bat"), "reject non-apk");

        // 3. Strict HTTPS redirect pinning.
        check(AppUpdateManager.isAllowedRedirectUrl(vpsBase + "a.apk"), "redirect vps");
        check(AppUpdateManager.isAllowedRedirectUrl("https://kaistudio.ru/dl/a.apk"), "redirect kaistudio");
        check(AppUpdateManager.isAllowedRedirectUrl("https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v1/a.apk"), "redirect github");
        check(AppUpdateManager.isAllowedRedirectUrl("https://objects.githubusercontent.com/github-production-release-asset/123?sig=abc"), "redirect objects.githubusercontent");
        check(AppUpdateManager.isAllowedRedirectUrl("https://release-assets.githubusercontent.com/asset/123"), "redirect release-assets");
        check(!AppUpdateManager.isAllowedRedirectUrl("http://objects.githubusercontent.com/123"), "reject http downgrade");
        check(!AppUpdateManager.isAllowedRedirectUrl("https://evil.example.com/a.apk"), "reject untrusted redirect host");
        check(!AppUpdateManager.isAllowedRedirectUrl("https://evilgithubusercontent.com/a.apk"), "reject suffix spoof");

        // 4. Canonical mirror derivation.
        check((vpsBase + "Gemini_by_kaiser_v6.12.11.apk")
                .equals(AppUpdateManager.deriveVpsApkUrl("https://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.11.apk")),
                "derive vps from kaistudio");
        check("https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.12.11/Gemini_by_kaiser_v6.12.11.apk"
                .equals(AppUpdateManager.deriveGithubFallbackApkUrl(vpsBase + "Gemini_by_kaiser_v6.12.11.apk", "6.12.11")),
                "derive github from vps");
        check("https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.12.11/KaiAssist_Lite_v6.12.11.apk"
                .equals(AppUpdateManager.deriveGithubFallbackApkUrl(vpsBase + "KaiAssist_Lite_v6.12.11.apk", "v6.12.11")),
                "derive lite github without double v");
        check(AppUpdateManager.deriveGithubFallbackApkUrl(vpsBase + "a.apk", "../bad").isEmpty(), "reject bad version");

        // 5. Resolution order: Moscow VPS first -> GitHub Releases second -> legacy kaistudio.ru last (if present).
        List<String> vpsAndGithub = AppUpdateManager.resolveApkDownloadUrls(
                vpsBase + "Gemini_by_kaiser_v6.12.11.apk",
                "https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.12.11/Gemini_by_kaiser_v6.12.11.apk",
                "6.12.11");
        check(vpsAndGithub.size() == 2, "clean vps+github pair (no kaistudio)");
        check(vpsAndGithub.get(0).startsWith(vpsBase), "vps first");
        check(vpsAndGithub.get(1).startsWith("https://github.com/"), "github second");

        // Legacy manifest auto-upgrades to VPS -> GitHub -> legacy kaistudio.
        List<String> legacyManifest = AppUpdateManager.resolveApkDownloadUrls(
                "https://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.11.apk", "", "6.12.11");
        check(legacyManifest.size() == 3, "vps + github + legacy kaistudio");
        check(legacyManifest.get(0).equals(vpsBase + "Gemini_by_kaiser_v6.12.11.apk"), "derived vps first");
        check(legacyManifest.get(1).endsWith("/v6.12.11/Gemini_by_kaiser_v6.12.11.apk"), "derived github second");
        check(legacyManifest.get(2).equals("https://kaistudio.ru/dl/Gemini_by_kaiser_v6.12.11.apk"), "legacy kaistudio last");

        // GitHub-only manifest auto-adds VPS first + GitHub second.
        List<String> githubOnly = AppUpdateManager.resolveApkDownloadUrls(
                "https://github.com/kaiser10669-svg/gemini-origin-os/releases/download/v6.13.0/Gemini_by_kaiser_v6.13.0.apk",
                "", "6.13.0");
        check(githubOnly.size() == 2, "vps + github from github-only manifest");
        check(githubOnly.get(0).equals(vpsBase + "Gemini_by_kaiser_v6.13.0.apk"), "vps first");
        check(githubOnly.get(1).startsWith("https://github.com/"), "github second");

        // Untrusted URLs rejected completely.
        check(AppUpdateManager.resolveApkDownloadUrls("https://evil.com/a.apk", "http://kaistudio.ru/dl/a.apk", "6.13.0").isEmpty(),
                "untrusted urls rejected");

        System.out.println("PASS " + checks + " dual OTA checks");
    }
}
