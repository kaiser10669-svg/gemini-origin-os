package com.kaiserdev.geminitrigger;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** One private snapshot per selection. No archive path is used as a filesystem path. */
final class InstallerArchive {
    static final int MAX_PARTS = 192;
    static final long MAX_BYTES = 2L << 30;
    private static final long RESERVE = 32L << 20;
    private static final String[] ABI = {"arm64_v8a","armeabi_v7a","armeabi","x86_64","x86","mips64","mips","riscv64"};
    private static final String[] DPI = {"ldpi","mdpi","tvdpi","hdpi","xhdpi","xxhdpi","xxxhdpi"};
    private static final int[] DENSITY = {120,160,213,240,320,480,640};

    final File dir;
    final File[] files;
    final String type;
    final long bytes;
    final int skipped;

    private InstallerArchive(File dir, File[] files, String type, long bytes, int skipped) {
        this.dir = dir;
        this.files = files;
        this.type = type;
        this.bytes = bytes;
        this.skipped = skipped;
    }

    static File newDir(File cache) throws IOException {
        File root = new File(cache, "kai-installer");
        File dir = new File(root, UUID.randomUUID().toString());
        if (!dir.mkdirs()) throw new IOException("Не удалось создать временную папку.");
        File[] old = root.listFiles();
        if (old != null) for (File f : old) {
            if (f.lastModified() < System.currentTimeMillis() - 86400000L) clear(f);
        }
        return dir;
    }

    static void clear(File dir) {
        if (dir == null || dir.getParentFile() == null || !"kai-installer".equals(dir.getParentFile().getName())
                || !dir.getName().matches("[0-9a-f-]{36}")) return;
        File[] children = dir.listFiles();
        if (children != null) for (File child : children) child.delete();
        dir.delete();
    }

    static InstallerArchive stage(File dir, InputStream src, String[] supported, int dpi,
                                  BooleanSupplier cancelled) throws IOException {
        File source = new File(dir, "source.bin");
        long length = write(src, source, Math.min(MAX_BYTES, dir.getUsableSpace() - RESERVE), cancelled);
        if (length < 22) throw new IOException("Файл пуст или повреждён.");
        InstallerArchive packed = null;
        try (ZipFile zip = new ZipFile(source)) {
            if (zip.getEntry("AndroidManifest.xml") == null) {
                packed = unpack(zip, dir, supported, dpi, cancelled);
            }
        } catch (ZipException badZip) {
            throw new IOException("Не удалось прочитать пакет. Проверьте, что файл скачан полностью.");
        }
        if (packed != null) {
            source.delete();
            return packed;
        }
        File base = new File(dir, "base.apk");
        if (!source.renameTo(base)) throw new IOException("Не удалось сохранить APK.");
        return new InstallerArchive(dir, new File[]{base}, "APK", length, 0);
    }

    private static long write(InputStream in, File dest, long limit, BooleanSupplier cancelled) throws IOException {
        long size = 0;
        try (OutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[131072];
            for (int n; (n = in.read(buffer)) != -1;) {
                if (cancelled.getAsBoolean()) throw new InterruptedIOException("Отменено");
                if ((size += n) > limit) throw new IOException("Недостаточно места или объём APK превышает 2 ГБ.");
                out.write(buffer, 0, n);
            }
        }
        return size;
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT).replace('-', '_');
    }

    // Only classify conventional configuration suffixes. Never use a substring
    // such as "arm" or "hdpi" to match a different architecture/density.
    private static int suffix(String name, String[] values) {
        for (int i = 0; i < values.length; i++) {
            if (name.endsWith("." + values[i] + ".apk") || name.endsWith("_" + values[i] + ".apk")
                    || name.equals(values[i] + ".apk")) return i;
        }
        return -1;
    }

    static List<String> select(List<String> names, String[] supported, int dpi) throws IOException {
        boolean hasSplits = false;
        for (String n : names) {
            if (n.equalsIgnoreCase("universal.apk")) return Collections.singletonList(n);
            if (n.startsWith("splits/")) hasSplits = true;
        }
        Map<String,String> abiChoice = new HashMap<>(), dpiChoice = new HashMap<>();
        Map<String,Integer> ranks = new HashMap<>();
        List<String> result = new ArrayList<>();
        for (String n : names) {
            if (hasSplits && !n.startsWith("splits/")) continue;
            String k = key(n);
            int abi = suffix(k, ABI), density = suffix(k, DPI);
            if (abi >= 0) {
                String group = k.substring(0, k.length() - 4 - ABI[abi].length());
                abiChoice.putIfAbsent(group, null);
                for (int i = 0; i < supported.length; i++) {
                    if (key(supported[i]).equals(ABI[abi]) && i < ranks.getOrDefault("a"+group, Integer.MAX_VALUE)) {
                        ranks.put("a"+group, i);
                        abiChoice.put(group, n);
                    }
                }
            } else if (density >= 0) {
                String group = k.substring(0, k.length() - 4 - DPI[density].length());
                int distance = Math.abs(DENSITY[density] - dpi) * 2 + (DENSITY[density] < dpi ? 1 : 0);
                if (distance < ranks.getOrDefault("d"+group, Integer.MAX_VALUE)) {
                    ranks.put("d"+group, distance);
                    dpiChoice.put(group, n);
                }
            } else result.add(n);
        }
        if (abiChoice.containsValue(null)) throw new IOException("В архиве нет APK для процессора телефона.");
        result.addAll(abiChoice.values());
        result.addAll(dpiChoice.values());
        if (result.isEmpty()) throw new IOException("В архиве нет установочных APK.");
        if (result.size() > MAX_PARTS) throw new IOException("В комплекте слишком много частей.");
        return result;
    }

    private static InstallerArchive unpack(ZipFile zip, File dir, String[] supported, int dpi,
                                           BooleanSupplier cancelled) throws IOException {
        if (zip.size() > 4096) throw new IOException("В архиве слишком много файлов.");
        List<String> names = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Enumeration<? extends ZipEntry> it = zip.entries(); it.hasMoreElements();) {
            ZipEntry e = it.nextElement();
            String n = e.getName(), lower = n.toLowerCase(Locale.ROOT);
            if (e.isDirectory()) continue;
            if (lower.endsWith(".obb")) throw new IOException("Для этой игры нужны отдельные данные OBB. Используйте установщик разработчика.");
            if (!lower.endsWith(".apk")) continue;
            if (n.length() > 512 || n.startsWith("/") || n.contains("\\") || n.contains(":")
                    || n.contains("\0") || ("/"+n).contains("/../") || !seen.add(lower)) {
                throw new IOException("Некорректное или повторяющееся имя APK в архиве.");
            }
            names.add(n);
        }
        List<String> selected = select(names, supported, dpi);
        long limit = Math.min(MAX_BYTES, dir.getUsableSpace() - RESERVE);
        long total = 0;
        File[] files = new File[selected.size()];
        for (int i=0; i<files.length; i++) {
            ZipEntry e = zip.getEntry(selected.get(i));
            if (e.getSize() < 22 || e.getSize() > limit - total) throw new IOException("Проверьте размер комплекта и свободное место.");
            File file = files[i] = new File(dir, files.length == 1 ? "base.apk" : "part" + i + ".apk");
            try (InputStream input = zip.getInputStream(e)) {
                if (write(input, file, e.getSize(), cancelled) != e.getSize()) throw new IOException("Неполный APK в архиве.");
            }
            total += file.length();
            try (ZipFile part = new ZipFile(file)) {
                if (part.getEntry("AndroidManifest.xml") == null) throw new IOException("Одна из частей не является APK.");
            }
        }
        return new InstallerArchive(dir, files, zip.getEntry("manifest.json") != null ? "XAPK" : "APKS",
                total, names.size() - selected.size());
    }
}
