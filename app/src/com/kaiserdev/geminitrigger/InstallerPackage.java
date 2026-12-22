package com.kaiserdev.geminitrigger;

import android.content.pm.*;
import android.content.pm.Signature;
import android.graphics.drawable.Drawable;
import android.os.Build;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.util.*;

/** Read identity from the APKs Android parsed, never from an archive's JSON or filename. */
final class InstallerPackage {
    final InstallerArchive archive;
    final PackageInfo info, installed;
    final String name, version, previous, blocked;
    final Drawable icon;
    final List<String> permissions = new ArrayList<>();
    final int added;
    private static final int FLAGS = PackageManager.GET_PERMISSIONS | PackageManager.GET_SIGNING_CERTIFICATES;

    InstallerPackage(PackageManager pm, InstallerArchive snapshot) throws IOException {
        archive = snapshot;
        File[] files = archive.files;
        File target = files.length > 1 ? archive.dir : files[0];
        // Android's cluster parser checks package names, versions and split structure.
        // Some ROMs return only the base certificate. Verify each file separately.
        info = pm.getPackageArchiveInfo(target.getAbsolutePath(), FLAGS);
        if (info == null || info.applicationInfo == null || info.signingInfo == null
                || info.signingInfo.getApkContentsSigners() == null || info.signingInfo.getApkContentsSigners().length == 0
                || (info.splitNames == null ? 0 : info.splitNames.length) != files.length - 1) {
            throw new IOException(files.length == 1
                    ? "Android не смог проверить APK. Нужен целый подписанный пакет."
                    : "Android не подтвердил комплект. Проверьте основной APK, версии и подписи частей.");
        }
        Set<Signature> expected = new HashSet<>(Arrays.asList(info.signingInfo.getApkContentsSigners()));
        for (File file : files) verifyPart(file, expected);
        ApplicationInfo app = info.applicationInfo;
        if (files.length == 1) app.sourceDir = app.publicSourceDir = files[0].getPath();
        else {
            // Keep the base first for streaming, independent of the order in the ZIP.
            for (int i=0; i<files.length; i++) {
                if (files[i].getPath().equals(app.sourceDir)) {
                    File first = files[0]; files[0] = files[i]; files[i] = first;
                    break;
                }
            }
        }
        String label = info.packageName;
        Drawable image = null;
        try {
            CharSequence value = app.loadLabel(pm);
            if (value != null) label = clean(value.toString());
            image = app.loadIcon(pm);
        } catch (RuntimeException ignored) {}
        name = label.isEmpty() ? info.packageName : label;
        icon = image;
        version = version(info);
        PackageInfo old = null;
        try { old = pm.getPackageInfo(info.packageName, FLAGS); }
        catch (PackageManager.NameNotFoundException ignored) {}
        installed = old;
        previous = old == null ? "" : version(old);
        if (app.minSdkVersion > Build.VERSION.SDK_INT) blocked = "Требуется более новая версия Android.";
        else if (old != null && !compatible(old.signingInfo, info.signingInfo))
            blocked = "Конфликт подписи. Получите обновление из того же источника, что и установленное приложение.";
        else if (old != null && old.getLongVersionCode() > info.getLongVersionCode())
            blocked = "На телефоне уже есть более новая версия.";
        else blocked = null;

        Set<String> existing = old == null || old.requestedPermissions == null ? Collections.emptySet()
                : new HashSet<>(Arrays.asList(old.requestedPermissions));
        int fresh = 0;
        if (info.requestedPermissions != null) {
            for (String p : new LinkedHashSet<>(Arrays.asList(info.requestedPermissions))) {
                boolean isNew = old != null && !existing.contains(p);
                if (isNew) fresh++;
                String text = clean(p);
                try {
                    PermissionInfo perm = pm.getPermissionInfo(p, 0);
                    if ("android".equals(perm.packageName)) {
                        CharSequence title = perm.loadLabel(pm);
                        if (title != null && !p.contentEquals(title)) text = clean(title.toString()) + "\n" + text;
                    }
                } catch (PackageManager.NameNotFoundException ignored) {}
                permissions.add((isNew ? "+  " : "") + text);
            }
        }
        added = fresh;
    }

    private static void verifyPart(File file, Set<Signature> expected) throws IOException {
        Set<Signature> actual = new HashSet<>();
        try {
            ApkVerifier.Result result = new ApkVerifier.Builder(file)
                    .setMinCheckedPlatformVersion(Build.VERSION.SDK_INT)
                    .setMaxCheckedPlatformVersion(Build.VERSION.SDK_INT)
                    .build().verify();
            if (result.isVerified()) {
                for (java.security.cert.X509Certificate cert : result.getSignerCertificates()) {
                    actual.add(new Signature(cert.getEncoded()));
                }
            }
        } catch (Exception | LinkageError e) {
            throw new IOException("Не удалось проверить подпись APK. Получите файл у разработчика.", e);
        }
        if (actual.isEmpty()) throw new IOException("Подпись APK недействительна или файл повреждён.");
        if (!expected.equals(actual)) throw new IOException("Подписи частей не совпадают. Скачайте полный комплект из одного источника.");
    }

    private static boolean compatible(SigningInfo old, SigningInfo next) {
        if (old == null) return true; // Android will make the final decision.
        Signature[] from = old.getApkContentsSigners(), to = next.getApkContentsSigners();
        if (from == null || from.length == 0) return true;
        if (new HashSet<>(Arrays.asList(from)).equals(new HashSet<>(Arrays.asList(to)))) return true;
        Signature[] history = next.getSigningCertificateHistory();
        return from.length == 1 && history != null && Arrays.asList(history).contains(from[0]);
    }

    private static String version(PackageInfo p) {
        return p.versionName == null ? Long.toString(p.getLongVersionCode())
                : clean(p.versionName) + " (" + p.getLongVersionCode() + ")";
    }

    private static String clean(String s) {
        String shortText = s.substring(0, Math.min(140, s.length()));
        return shortText.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]", "").trim();
    }
}
