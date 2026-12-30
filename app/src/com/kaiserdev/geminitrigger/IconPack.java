package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.net.Uri;
import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;

/** A separate icon pack. Only resources are read, never classes from the downloaded APK. */
enum IconPack {
    AURORA("Aurora 160","ru.kaistudio.aurora",3,9679079,
            "fca987b1aff9f88534fcf0a02818d1a20bdd9c7b8562c9d139dec6ed229f4836"),
    LUMI("Lumi Glass","ru.kaistudio.lumi",1,10240233,
            "a62c27fade5397a527f3eda41cb7017970a115fd5d33d5103f3f0a9e69c85c9d");

    final String name, packageId, sha, url, fileName, sizeLabel;
    final int version, size;
    private volatile boolean verified;
    private volatile int progress = -1;
    private volatile String error;

    IconPack(String name,String packageId,int version,int size,String sha) {
        this.name=name;
        this.packageId=packageId;
        this.version=version;
        this.size=size;
        this.sha=sha;
        String stem=packageId.endsWith(".lumi") ? "Lumi160" : "Aurora160";
        this.url="https://kaiassist.212-22-82-94.sslip.io/dl/"+stem+"-v"+version+"-"+sha.substring(0,12)+".apk";
        this.fileName=stem.toLowerCase(Locale.ROOT)+".apk";
        this.sizeLabel=String.format(Locale.forLanguageTag("ru"),"%.2f МБ",size/1000000.);
    }

    static IconPack byPackage(String value) {
        return LUMI.packageId.equals(value) ? LUMI : AURORA;
    }

    final class Catalog {
        final Resources res;
        final String pkg;
        final ArrayList<Integer> ids = new ArrayList<>();
        final Map<Integer,String> labels = new HashMap<>();
        final Map<Integer,String> terms = new HashMap<>();
        private final Map<String,Integer> components = new HashMap<>();
        private final Map<String,Integer> defaults = new HashMap<>();

        private Catalog(Resources resources, String packageName) throws Exception {
            res = resources;
            pkg = packageName;
            boolean preview=IconPack.this==LUMI && !full();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    res.getAssets().open("aurora_index.txt"),java.nio.charset.StandardCharsets.UTF_8))) {
                for (String line; (line=in.readLine()) != null;) {
                    String[] parts = line.split("[|]",-1);
                    if(preview && ids.size()==8) break;
                    int id = res.getIdentifier(preview ? parts[0].replace("aurora_", "lumi_") : parts[0],"drawable",pkg);
                    if (id == 0 || ids.contains(id)) throw new IOException("Missing icon");
                    ids.add(id);
                    labels.put(id,parts[1]);
                    terms.put(id,line.toLowerCase(Locale.ROOT).replace('_',' '));
                    for (String alias : parts[2].split(" ")) {
                        if (!alias.isEmpty()) defaults.merge(alias,id,(first,next) -> first.equals(next)?first:0);
                    }
                }
            }
            try (XmlResourceParser xml = res.getXml(res.getIdentifier("appfilter","xml",pkg))) {
                while (xml.next() != XmlResourceParser.END_DOCUMENT) {
                    if (xml.getEventType()!=XmlResourceParser.START_TAG || !"item".equals(xml.getName())) continue;
                    String key = xml.getAttributeValue(null,"component");
                    String drawable=xml.getAttributeValue(null,"drawable");
                    if(preview) drawable=drawable.replace("aurora_","lumi_");
                    int id = res.getIdentifier(drawable,"drawable",pkg);
                    if (key != null && id != 0) components.put(key,id);
                }
            }
            if (full() && ids.size() != 160) throw new IOException("Incomplete icon pack");
        }

        boolean full() { return packageId.equals(pkg); }
        int match(ComponentName component) {
            Integer exact = components.get("ComponentInfo{" + component.flattenToString() + "}");
            return exact != null ? exact : defaults.getOrDefault(component.getPackageName(),0);
        }

    }

    File local(Context context) {
        return new File(context.getFilesDir(),fileName);
    }
    Uri uri() {
        return new Uri.Builder().scheme("content").authority(UpdateFileProvider.AUTHORITY).appendPath(fileName).build();
    }

    boolean installed(Context c) {
        PackageManager pm = c.getPackageManager();
        try {
            return pm.getPackageInfo(packageId,0).getLongVersionCode() >= version
                    && pm.checkSignatures(c.getPackageName(),packageId) == PackageManager.SIGNATURE_MATCH;
        } catch (PackageManager.NameNotFoundException | RuntimeException absent) { return false; }
    }

    Catalog open(Context c) {
        PackageManager pm = c.getPackageManager();
        try {
            if (installed(c)) return new Catalog(pm.getResourcesForApplication(packageId),packageId);
        } catch (Exception ignored) {}
        File archive = local(c);
        if (archive.length() == size && verified) {
            try {
                String path = archive.getAbsolutePath();
                PackageInfo info = pm.getPackageArchiveInfo(path,0);
                if (info != null && packageId.equals(info.packageName) && info.applicationInfo != null) {
                    ApplicationInfo app = info.applicationInfo;
                    app.sourceDir = app.publicSourceDir = path;
                    return new Catalog(pm.getResourcesForApplication(app),packageId);
                }
            } catch (Exception ignored) { /* The system installer can still handle an OEM resource restriction. */ }
        }
        try { return new Catalog(c.getResources(),c.getPackageName()); }
        catch (Exception failure) { throw new IllegalStateException("Missing bundled Aurora resources",failure); }
    }

    int progress() { return progress; }
    String error() { return error; }
    boolean ready(Context c) { return verified && local(c).length() == size; }

    // Widget updates also run in a cold process. Read only the pinned local APK on a worker.
    Catalog openForWidget(Context c) {
        if (!installed(c) && !verified && local(c).length()==size) {
            try { verified=check(local(c)); } catch (Exception ignored) {}
        }
        return open(c);
    }

    private boolean check(File file) throws Exception {
        if (file.length()!=size) return false;
        MessageDigest digestor=MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(file)) {
            byte[] buf = new byte[65536];
            for (int n;(n=input.read(buf))!=-1;) digestor.update(buf,0,n);
        }
        byte[] digest = digestor.digest();
        for (int i=0;i<digest.length;i++) {
            if ((digest[i]&255) != Integer.parseInt(this.sha.substring(2*i,2*i+2),16)) return false;
        }
        return true;
    }

    synchronized void start(Context context, boolean download) {
        Context c = context.getApplicationContext();
        if (progress >= 0 || ready(c) || (!download && !local(c).isFile())) return;
        progress = 0;
        error = null;
        new Thread(() -> {
            File dest = local(c);
            File tmp = new File(c.getFilesDir(), fileName+".part");
            HttpsURLConnection conn = null;
            try {
                if (check(dest)) { verified = true; return; }
                if (!download) throw new IOException("Changed file");
                conn = (HttpsURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(18000);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("Accept-Encoding","identity");
                conn.setRequestProperty("User-Agent","KaiAssist-Aurora/1");
                if (conn.getResponseCode()!=200 || (conn.getContentLengthLong()>=0 && conn.getContentLengthLong()!=size)) {
                    throw new IOException("Unexpected response");
                }
                try (InputStream input = conn.getInputStream(); FileOutputStream output = new FileOutputStream(tmp)) {
                    int bytes = 0;
                    byte[] buf = new byte[32768];
                    for (int n;(n=input.read(buf))!=-1;) {
                        bytes += n;
                        if (bytes>size) throw new IOException("Incorrect length");
                        output.write(buf,0,n);
                        progress = bytes*99/size;
                    }
                    output.getFD().sync();
                }
                if (!check(tmp) || !tmp.setReadOnly() || !tmp.renameTo(dest)) throw new IOException("Pack verification failed");
                verified = true;
            } catch (Exception failure) {
                error = download ? "Не удалось получить проверенный набор. Проверьте сеть и повторите загрузку."
                        : "Доступна новая версия Aurora. Скачайте набор заново.";
            } finally {
                if (conn != null) conn.disconnect();
                tmp.delete();
                progress = -1;
            }
        },"IconPack-"+name).start();
    }

    synchronized boolean forget(Context context) {
        if (progress>=0) return false;
        File dest = local(context);
        if (dest.exists() && !dest.delete()) return false;
        verified = false;
        error = null;
        return true;
    }
}
