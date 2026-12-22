package com.kaiserdev.geminitrigger;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.Files;

public class InstallerArchiveTest {
    private static File cache;
    static final String[] ABI = {"arm64-v8a", "armeabi-v7a"};
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static byte[] zip(byte[] data, String... names) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(data);
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static void stage(byte[] data, String expected, int count, boolean cancel) throws IOException {
        File dir = InstallerArchive.newDir(cache);
        try {
            InstallerArchive a = InstallerArchive.stage(dir, new ByteArrayInputStream(data), ABI, 480, () -> cancel);
            check(expected != null && a.type.equals(expected), "archive not rejected or incorrect type");
            check(a.files.length == count && a.bytes > 0, "parts");
            for (File file : a.files) check(file.getParentFile().equals(dir) && file.isFile(), "private paths");
            check(!new File(dir, "source.bin").exists(), "no duplicate source");
        } catch (IOException e) {
            if (expected != null || (cancel && !(e instanceof InterruptedIOException))) throw e;
        } finally {
            InstallerArchive.clear(dir);
            check(!dir.exists(), "cleanup");
        }
    }

    public static void main(String[] args) throws Exception {
        cache = Files.createTempDirectory("kai-install-test").toFile();
        byte[] apk = zip(new byte[50], "AndroidManifest.xml");
        try {
            stage(apk, "APK", 1, false);
            stage(zip(apk, "base.apk", "manifest.json", "config.arm64_v8a.apk", "config.x86.apk"), "XAPK", 2, false);
            stage(zip(apk, "splits/base-master.apk", "splits/base-ru.apk", "standalones/a.apk"), "APKS", 2, false);
            stage(zip(apk, "universal.apk", "standalones/a.apk"), "APKS", 1, false);
            List<String> choices = InstallerArchive.select(Arrays.asList("base.apk", "a-arm64_v8a.apk",
                    "a-armeabi_v7a.apk", "b-arm64-v8a.apk", "config.xxxhdpi.apk", "config.xxhdpi.apk",
                    "config.hdpi.apk", "config.ru.apk"), ABI, 480);
            check(choices.size() == 5 && choices.containsAll(Arrays.asList("base.apk", "a-arm64_v8a.apk",
                    "b-arm64-v8a.apk", "config.xxhdpi.apk", "config.ru.apk")), "ABI, DPI and modules");
            for (String bad : Arrays.asList("../bad.apk", "/bad.apk", "sub/../bad.apk", "d:\\a.apk",
                    "Base.apk", "config.x86.apk", "game.obb")) stage(zip(apk, "base.apk", bad), null, 0, false);
            stage(zip(apk,"only.txt"), null, 0, false);
            stage(zip(new byte[80],"fake.apk"), null, 0, false);
            stage(new byte[0], null, 0, false);
            stage(apk, null, 0, true);
            List<String> tooMany = new ArrayList<>();
            for (int i = 0; i <= InstallerArchive.MAX_PARTS; i++) tooMany.add(i+".apk");
            try {
                InstallerArchive.select(tooMany, ABI, 320);
                throw new AssertionError("too many parts");
            } catch (IOException expected) {}
            InstallerArchive.clear(cache);
            check(cache.isDirectory(), "never clean unrelated path");
        } finally {
            new File(cache, "kai-installer").delete();
            cache.delete();
        }
        System.out.println("Installer archive checks passed");
    }
}
